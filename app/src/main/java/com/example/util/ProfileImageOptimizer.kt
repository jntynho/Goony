package com.example.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.example.network.NetworkClient
import com.example.network.SupabaseSyncService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class OptimizedProfileImage(
    val sourceUrl: String,
    val localFile: File,
    val width: Int,
    val height: Int,
    val compressedBytes: Long
)

/**
 * Memory-safe image downloader, downsampler, and local compressor for Account Profile & Background URLs.
 * Protects against OOM crashes and UI jank when users paste ultra-high-resolution (4K/8K/12K) images:
 * - Enforces a strict 20 MB streaming download ceiling (no giant in-memory byte arrays)
 * - Uses two-pass BitmapFactory decoding (inJustDecodeBounds + power-of-2 inSampleSize)
 * - Scales cleanly to bounded display dimensions (512x512 for Profile, 1280x720 for Background)
 * - Compresses to lightweight JPEG (~30-140 KB) in internal app storage with LRU pruning
 */
object ProfileImageOptimizer {

    private const val MAX_DOWNLOAD_BYTES = 20L * 1024L * 1024L // 20 MB ceiling
    private const val PROFILE_MAX_EDGE = 512
    private const val BACKGROUND_MAX_WIDTH = 1280
    private const val BACKGROUND_MAX_HEIGHT = 720
    private const val JPEG_QUALITY = 84
    private const val MAX_CACHED_FILES = 16
    private const val CACHE_DIR_NAME = "profile_media"

    private fun mediaDir(context: Context): File {
        val dir = File(context.applicationContext.filesDir, CACHE_DIR_NAME)
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    private fun sha256Short(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return digest.take(16).joinToString("") { "%02x".format(it) }
    }

    fun getCachedFile(context: Context, rawUrl: String, isBackground: Boolean): File? {
        val cleanUrl = SupabaseSyncService.sanitizeAvatarUrl(rawUrl) ?: return null
        val prefix = if (isBackground) "bg" else "pf"
        val file = File(mediaDir(context), "${prefix}_${sha256Short(cleanUrl)}.jpg")
        return if (file.exists() && file.length() > 0L) file else null
    }

    /**
     * Returns the locally compressed File when available for instant zero-jank Coil loading,
     * falling back safely to the sanitized remote URL.
     */
    fun resolveModel(context: Context, rawUrl: String, isBackground: Boolean): Any {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return ""
        return getCachedFile(context, trimmed, isBackground) ?: trimmed
    }

    suspend fun validateAndOptimizeImage(
        context: Context,
        rawUrl: String,
        isBackground: Boolean
    ): Result<OptimizedProfileImage> = withContext(Dispatchers.IO) {
        val cleanUrl = SupabaseSyncService.sanitizeAvatarUrl(rawUrl)
            ?: return@withContext Result.failure(
                IllegalArgumentException("URL must start with https:// or http:// (local files and base64 are disabled).")
            )

        val appContext = context.applicationContext
        val dir = mediaDir(appContext)
        val prefix = if (isBackground) "bg" else "pf"
        val targetFile = File(dir, "${prefix}_${sha256Short(cleanUrl)}.jpg")

        // Fast path: already downloaded, downsampled, and compressed locally
        if (targetFile.exists() && targetFile.length() > 0L) {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(targetFile.absolutePath, bounds)
            if (bounds.outWidth > 0 && bounds.outHeight > 0) {
                targetFile.setLastModified(System.currentTimeMillis())
                return@withContext Result.success(
                    OptimizedProfileImage(
                        sourceUrl = cleanUrl,
                        localFile = targetFile,
                        width = bounds.outWidth,
                        height = bounds.outHeight,
                        compressedBytes = targetFile.length()
                    )
                )
            } else {
                targetFile.delete()
            }
        }

        val tmpDownload = File(appContext.cacheDir, "pm_dl_${System.nanoTime()}.tmp")
        val tmpOutput = File(dir, "${prefix}_${sha256Short(cleanUrl)}.tmp")

        try {
            val request = Request.Builder()
                .url(cleanUrl)
                .header("Accept", "image/*,*/*;q=0.8")
                .header(
                    "User-Agent",
                    "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36"
                )
                .get()
                .build()

            NetworkClient.okHttpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return@withContext Result.failure(
                        IllegalStateException("Could not load image (HTTP ${response.code}). Check the link and try again.")
                    )
                }

                val contentType = response.header("Content-Type").orEmpty().lowercase()
                if (contentType.isNotEmpty() &&
                    !contentType.startsWith("image/") &&
                    !contentType.contains("octet-stream")
                ) {
                    return@withContext Result.failure(
                        IllegalArgumentException("This link does not point to a direct image file.")
                    )
                }

                val declaredLength = response.body?.contentLength() ?: -1L
                if (declaredLength > MAX_DOWNLOAD_BYTES) {
                    return@withContext Result.failure(
                        IllegalArgumentException("Image is too large (max 20 MB). Please use a smaller image link.")
                    )
                }

                val bodyStream = response.body?.byteStream()
                    ?: return@withContext Result.failure(
                        IllegalStateException("Empty image response from server.")
                    )

                var totalRead = 0L
                FileOutputStream(tmpDownload).use { out ->
                    val buffer = ByteArray(16 * 1024)
                    while (true) {
                        val read = bodyStream.read(buffer)
                        if (read == -1) break
                        totalRead += read
                        if (totalRead > MAX_DOWNLOAD_BYTES) {
                            return@withContext Result.failure(
                                IllegalArgumentException("Image exceeds the 20 MB limit. Please use a smaller image link.")
                            )
                        }
                        out.write(buffer, 0, read)
                    }
                    out.flush()
                }
            }

            // Pass 1: Read original dimensions without allocating pixels
            val boundsOpts = BitmapFactory.Options().apply {
                inJustDecodeBounds = true
            }
            BitmapFactory.decodeFile(tmpDownload.absolutePath, boundsOpts)
            val srcWidth = boundsOpts.outWidth
            val srcHeight = boundsOpts.outHeight
            if (srcWidth <= 0 || srcHeight <= 0) {
                return@withContext Result.failure(
                    IllegalArgumentException("Could not decode an image from this URL. Check the link and try again.")
                )
            }

            val reqMaxWidth = if (isBackground) BACKGROUND_MAX_WIDTH else PROFILE_MAX_EDGE
            val reqMaxHeight = if (isBackground) BACKGROUND_MAX_HEIGHT else PROFILE_MAX_EDGE

            val sampleSize = calculatePowerOfTwoSampleSize(
                srcWidth = srcWidth,
                srcHeight = srcHeight,
                maxWidth = reqMaxWidth,
                maxHeight = reqMaxHeight
            )

            // Pass 2: Decode downsampled bitmap safely
            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = if (isBackground) Bitmap.Config.RGB_565 else Bitmap.Config.ARGB_8888
                inDither = true
            }
            val decoded = BitmapFactory.decodeFile(tmpDownload.absolutePath, decodeOpts)
                ?: return@withContext Result.failure(
                    IllegalStateException("Unsupported or corrupted image format.")
                )

            var finalBitmap = decoded
            try {
                // Exact downscale pass if still larger than bounded target
                if (decoded.width > reqMaxWidth || decoded.height > reqMaxHeight) {
                    val scale = min(
                        reqMaxWidth.toFloat() / decoded.width.toFloat(),
                        reqMaxHeight.toFloat() / decoded.height.toFloat()
                    )
                    val dstW = max(1, (decoded.width * scale).roundToInt())
                    val dstH = max(1, (decoded.height * scale).roundToInt())
                    val scaled = Bitmap.createScaledBitmap(decoded, dstW, dstH, true)
                    if (scaled !== decoded) {
                        decoded.recycle()
                        finalBitmap = scaled
                    }
                }

                // Atomic compressed JPEG write
                FileOutputStream(tmpOutput).use { out ->
                    val ok = finalBitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
                    if (!ok) {
                        return@withContext Result.failure(
                            IllegalStateException("Failed to optimize image.")
                        )
                    }
                    out.flush()
                }

                if (targetFile.exists()) targetFile.delete()
                if (!tmpOutput.renameTo(targetFile)) {
                    tmpOutput.copyTo(targetFile, overwrite = true)
                    tmpOutput.delete()
                }
                targetFile.setLastModified(System.currentTimeMillis())

                val outW = finalBitmap.width
                val outH = finalBitmap.height
                pruneCache(dir)

                Result.success(
                    OptimizedProfileImage(
                        sourceUrl = cleanUrl,
                        localFile = targetFile,
                        width = outW,
                        height = outH,
                        compressedBytes = targetFile.length()
                    )
                )
            } finally {
                if (!finalBitmap.isRecycled) {
                    finalBitmap.recycle()
                }
            }
        } catch (e: OutOfMemoryError) {
            Result.failure(
                IllegalStateException("Image resolution is too large for device memory. Try a smaller image URL.")
            )
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Result.failure(
                IllegalStateException(e.message?.takeIf { it.isNotBlank() } ?: "Could not load image from this URL.")
            )
        } finally {
            runCatching { if (tmpDownload.exists()) tmpDownload.delete() }
            runCatching { if (tmpOutput.exists()) tmpOutput.delete() }
        }
    }

    /**
     * Silently optimizes a synced remote URL into the local cache if not already cached.
     */
    suspend fun ensureCachedInBackground(
        context: Context,
        rawUrl: String,
        isBackground: Boolean
    ): File? {
        val clean = SupabaseSyncService.sanitizeAvatarUrl(rawUrl) ?: return null
        getCachedFile(context, clean, isBackground)?.let { return it }
        return validateAndOptimizeImage(context, clean, isBackground).getOrNull()?.localFile
    }

    private fun calculatePowerOfTwoSampleSize(
        srcWidth: Int,
        srcHeight: Int,
        maxWidth: Int,
        maxHeight: Int
    ): Int {
        var inSampleSize = 1
        // Keep at least 1x target so Bitmap.createScaledBitmap produces crisp filtered edges
        while ((srcWidth / (inSampleSize * 2)) >= maxWidth ||
            (srcHeight / (inSampleSize * 2)) >= maxHeight
        ) {
            inSampleSize *= 2
        }
        return max(1, inSampleSize)
    }

    private fun pruneCache(dir: File) {
        runCatching {
            val files = dir.listFiles { f -> f.isFile && f.name.endsWith(".jpg") } ?: return
            if (files.size <= MAX_CACHED_FILES) return
            files.sortedByDescending { it.lastModified() }
                .drop(MAX_CACHED_FILES)
                .forEach { it.delete() }
        }
    }
}
