package com.example.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.media.ExifInterface
import android.os.Build
import coil.Coil
import coil.memory.MemoryCache
import coil.request.CachePolicy
import coil.request.ImageRequest
import coil.size.Precision
import com.example.network.NetworkClient
import com.example.network.SupabaseSyncService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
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
 * Memory-safe image downloader, downsampler, and local compressor for Account Profile/Background
 * and Saved Actor Photos:
 * - Enforces a strict 20 MB streaming download ceiling (no giant in-memory byte arrays)
 * - Uses two-pass BitmapFactory decoding (inJustDecodeBounds + power-of-2 inSampleSize)
 * - Actor photos: preserves <= 1280x720 (portrait or landscape) bit-for-bit without re-encoding,
 *   scales larger photos cleanly to 1280x720 bounds, and deletes any temporary or Coil-cached originals
 */
object ProfileImageOptimizer {

    private const val MAX_DOWNLOAD_BYTES = 20L * 1024L * 1024L // 20 MB ceiling
    private const val PROFILE_MAX_EDGE = 512
    private const val BACKGROUND_MAX_WIDTH = 1280
    private const val BACKGROUND_MAX_HEIGHT = 720
    private const val ACTOR_MAX_LONG_EDGE = 1280
    private const val ACTOR_MAX_SHORT_EDGE = 720
    private const val JPEG_QUALITY = 84
    private const val ACTOR_JPEG_QUALITY = 85
    private const val MAX_CACHED_FILES = 16
    private const val ACTOR_MAX_CACHED_FILES = 300
    private const val ACTOR_MAX_TOTAL_BYTES = 45L * 1024L * 1024L
    private const val CACHE_DIR_NAME = "profile_media"
    private const val ACTOR_CACHE_DIR_NAME = "actor_media"

    private val actorCacheIndex = ConcurrentHashMap<String, File>()
    private val actorInFlightKeys = ConcurrentHashMap.newKeySet<String>()
    @Volatile
    private var isActorIndexWarmed = false
    private val _actorMediaVersion = MutableStateFlow(0)
    val actorMediaVersion: StateFlow<Int> = _actorMediaVersion.asStateFlow()

    private fun mediaDir(context: Context): File {
        val dir = File(context.applicationContext.filesDir, CACHE_DIR_NAME)
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    private fun actorMediaDir(context: Context): File {
        val dir = File(context.applicationContext.filesDir, ACTOR_CACHE_DIR_NAME)
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    private fun sha256Short(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return digest.take(16).joinToString("") { "%02x".format(it) }
    }

    fun warmActorIndexAsync(context: Context) {
        if (isActorIndexWarmed) return
        runCatching {
            val dir = File(context.applicationContext.filesDir, ACTOR_CACHE_DIR_NAME)
            if (dir.exists()) {
                dir.listFiles { f -> f.isFile && f.name.startsWith("act_") && f.name.endsWith(".img") && f.length() > 0L }
                    ?.forEach { file ->
                        val key = file.name.removePrefix("act_").removeSuffix(".img")
                        if (key.isNotEmpty()) actorCacheIndex[key] = file
                    }
            }
            isActorIndexWarmed = true
        }
    }

    fun getCachedActorFile(context: Context, rawUrl: String): File? {
        val cleanUrl = SupabaseSyncService.sanitizeAvatarUrl(rawUrl) ?: return null
        val key = sha256Short(cleanUrl)
        actorCacheIndex[key]?.let { indexed ->
            if (indexed.length() > 0L) return indexed
            actorCacheIndex.remove(key)
        }
        if (isActorIndexWarmed) return null
        val file = File(actorMediaDir(context), "act_${key}.img")
        return if (file.exists() && file.length() > 0L) {
            actorCacheIndex[key] = file
            file
        } else null
    }

    fun hasCachedActorImage(context: Context, rawUrl: String): Boolean =
        getCachedActorFile(context, rawUrl) != null

    fun resolveActorModel(context: Context, rawUrl: String): Any {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return ""
        return getCachedActorFile(context, trimmed) ?: trimmed
    }

    fun buildActorImageRequest(
        context: Context,
        rawUrl: String,
        sizePx: Int = 256,
        crossfadeMs: Int = 0,
        memoryKeySuffix: String = ""
    ): ImageRequest {
        val cleanUrl = rawUrl.trim()
        val model = resolveActorModel(context, cleanUrl)
        return ImageRequest.Builder(context)
            .data(model)
            .size(sizePx, sizePx)
            .precision(Precision.INEXACT)
            .allowHardware(true)
            .apply {
                if (model is File) {
                    // Local compressed copy already lives in filesDir/actor_media — avoid duplicating in Coil disk cache
                    diskCachePolicy(CachePolicy.DISABLED)
                    memoryCacheKey("${model.absolutePath}_${model.length()}_$memoryKeySuffix")
                } else {
                    diskCachePolicy(CachePolicy.ENABLED)
                    diskCacheKey(cleanUrl)
                    memoryCacheKey(if (memoryKeySuffix.isNotEmpty()) "${cleanUrl}_$memoryKeySuffix" else cleanUrl)
                }
                if (crossfadeMs > 0) crossfade(crossfadeMs) else crossfade(false)
            }
            .build()
    }

    fun evictCoilCacheForUrl(context: Context, rawUrl: String?) {
        val trimmed = rawUrl?.trim()?.takeIf { it.isNotEmpty() } ?: return
        runCatching {
            val loader = Coil.imageLoader(context.applicationContext)
            loader.diskCache?.remove(trimmed)
            loader.memoryCache?.apply {
                remove(MemoryCache.Key(trimmed))
                remove(MemoryCache.Key("${trimmed}_200"))
                remove(MemoryCache.Key("${trimmed}_256"))
            }
        }
    }

    fun deleteCachedActorImage(context: Context, rawUrl: String?) {
        val cleanUrl = SupabaseSyncService.sanitizeAvatarUrl(rawUrl)
        if (cleanUrl != null) {
            val key = sha256Short(cleanUrl)
            val removed = actorCacheIndex.remove(key)
            runCatching {
                removed?.delete()
                val file = File(actorMediaDir(context), "act_${key}.img")
                if (file.exists()) file.delete()
            }
        }
        evictCoilCacheForUrl(context, rawUrl)
        _actorMediaVersion.update { it + 1 }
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

    suspend fun ensureActorImageCached(context: Context, rawUrl: String): File? = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        if (!isActorIndexWarmed) warmActorIndexAsync(appContext)
        val cleanUrl = SupabaseSyncService.sanitizeAvatarUrl(rawUrl) ?: return@withContext null
        getCachedActorFile(appContext, cleanUrl)?.let { return@withContext it }

        val key = sha256Short(cleanUrl)
        if (!actorInFlightKeys.add(key)) return@withContext getCachedActorFile(appContext, cleanUrl)

        val dir = actorMediaDir(appContext)
        val targetFile = File(dir, "act_${key}.img")
        val tmpDownload = File(appContext.cacheDir, "act_dl_${System.nanoTime()}.tmp")
        val tmpOutput = File(dir, "act_${key}.tmp")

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

            var contentType = ""
            NetworkClient.okHttpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@withContext null
                contentType = response.header("Content-Type").orEmpty().lowercase()
                if (contentType.isNotEmpty() &&
                    !contentType.startsWith("image/") &&
                    !contentType.contains("octet-stream")
                ) {
                    return@withContext null
                }
                val declaredLength = response.body?.contentLength() ?: -1L
                if (declaredLength > MAX_DOWNLOAD_BYTES) return@withContext null
                val bodyStream = response.body?.byteStream() ?: return@withContext null
                var totalRead = 0L
                FileOutputStream(tmpDownload).use { out ->
                    val buffer = ByteArray(16 * 1024)
                    while (true) {
                        val read = bodyStream.read(buffer)
                        if (read == -1) break
                        totalRead += read
                        if (totalRead > MAX_DOWNLOAD_BYTES) return@withContext null
                        out.write(buffer, 0, read)
                    }
                    out.flush()
                }
            }

            if (contentType.contains("svg")) {
                moveTempIntoTarget(tmpDownload, targetFile)
                finalizeActorCacheEntry(appContext, dir, key, cleanUrl, targetFile)
                return@withContext targetFile
            }

            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(tmpDownload.absolutePath, boundsOpts)
            val rawW = boundsOpts.outWidth
            val rawH = boundsOpts.outHeight
            if (rawW <= 0 || rawH <= 0) return@withContext null

            val exifOrientation = readExifOrientation(tmpDownload)
            val isSwapped = exifOrientation == ExifInterface.ORIENTATION_ROTATE_90 ||
                exifOrientation == ExifInterface.ORIENTATION_ROTATE_270 ||
                exifOrientation == ExifInterface.ORIENTATION_TRANSPOSE ||
                exifOrientation == ExifInterface.ORIENTATION_TRANSVERSE
            val effW = if (isSwapped) rawH else rawW
            val effH = if (isSwapped) rawW else rawH

            // Keep image intact as-is if already <= 1280x720 (portrait or landscape)
            if (max(effW, effH) <= ACTOR_MAX_LONG_EDGE && min(effW, effH) <= ACTOR_MAX_SHORT_EDGE) {
                moveTempIntoTarget(tmpDownload, targetFile)
                finalizeActorCacheEntry(appContext, dir, key, cleanUrl, targetFile)
                return@withContext targetFile
            }

            // Larger than 1280x720: scale proportionally inside 1280x720 (or 720x1280) and delete original
            val targetMaxW = if (effW >= effH) ACTOR_MAX_LONG_EDGE else ACTOR_MAX_SHORT_EDGE
            val targetMaxH = if (effW >= effH) ACTOR_MAX_SHORT_EDGE else ACTOR_MAX_LONG_EDGE
            val scale = min(targetMaxW.toFloat() / effW.toFloat(), targetMaxH.toFloat() / effH.toFloat())
            val dstW = max(1, (effW * scale).roundToInt())
            val dstH = max(1, (effH * scale).roundToInt())

            val mimeLower = boundsOpts.outMimeType?.lowercase().orEmpty()
            val isHeifOrAvif = mimeLower.contains("heif") || mimeLower.contains("heic") || mimeLower.contains("avif")
            var finalBitmap = decodeScaledActorBitmap(
                file = tmpDownload,
                rawW = rawW,
                rawH = rawH,
                dstW = dstW,
                dstH = dstH,
                exifOrientation = exifOrientation,
                isHeifOrAvif = isHeifOrAvif
            ) ?: return@withContext null

            try {
                FileOutputStream(tmpOutput).use { out ->
                    val compressed = if (finalBitmap.hasAlpha()) {
                        @Suppress("DEPRECATION")
                        val webpFmt = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                            Bitmap.CompressFormat.WEBP_LOSSY
                        } else {
                            Bitmap.CompressFormat.WEBP
                        }
                        finalBitmap.compress(webpFmt, 86, out)
                    } else {
                        finalBitmap.compress(Bitmap.CompressFormat.JPEG, ACTOR_JPEG_QUALITY, out)
                    }
                    if (!compressed) return@withContext null
                    out.flush()
                }
                moveTempIntoTarget(tmpOutput, targetFile)
                finalizeActorCacheEntry(appContext, dir, key, cleanUrl, targetFile)
                return@withContext targetFile
            } finally {
                if (!finalBitmap.isRecycled) finalBitmap.recycle()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: OutOfMemoryError) {
            return@withContext null
        } catch (_: Exception) {
            return@withContext null
        } finally {
            actorInFlightKeys.remove(key)
            // Always delete original downloaded temp file & any unfinished temp output
            runCatching { if (tmpDownload.exists()) tmpDownload.delete() }
            runCatching { if (tmpOutput.exists()) tmpOutput.delete() }
        }
    }

    private fun finalizeActorCacheEntry(
        appContext: Context,
        dir: File,
        key: String,
        cleanUrl: String,
        targetFile: File
    ) {
        targetFile.setLastModified(System.currentTimeMillis())
        actorCacheIndex[key] = targetFile
        // Delete any previously cached uncompressed original copy held by Coil
        evictCoilCacheForUrl(appContext, cleanUrl)
        pruneActorCache(dir)
        _actorMediaVersion.update { it + 1 }
    }

    private fun moveTempIntoTarget(src: File, dst: File) {
        if (dst.exists()) dst.delete()
        if (!src.renameTo(dst)) {
            src.copyTo(dst, overwrite = true)
            src.delete()
        }
    }

    private fun readExifOrientation(file: File): Int = runCatching {
        ExifInterface(file.absolutePath).getAttributeInt(
            ExifInterface.TAG_ORIENTATION,
            ExifInterface.ORIENTATION_NORMAL
        )
    }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

    private fun decodeScaledActorBitmap(
        file: File,
        rawW: Int,
        rawH: Int,
        dstW: Int,
        dstH: Int,
        exifOrientation: Int,
        isHeifOrAvif: Boolean
    ): Bitmap? {
        if (isHeifOrAvif && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            return ImageDecoder.decodeBitmap(ImageDecoder.createSource(file)) { decoder, _, _ ->
                decoder.setTargetSize(dstW, dstH)
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
        }
        val sampleSize = if (isHeifOrAvif) 1 else calculatePowerOfTwoSampleSize(rawW, rawH, max(dstW, dstH), max(dstW, dstH))
        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inScaled = false
            inPreferredConfig = Bitmap.Config.ARGB_8888
            inDither = true
        }
        var current = BitmapFactory.decodeFile(file.absolutePath, decodeOpts) ?: return null
        val matrix = Matrix()
        when (exifOrientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> { matrix.postRotate(90f); matrix.postScale(-1f, 1f) }
            ExifInterface.ORIENTATION_TRANSVERSE -> { matrix.postRotate(270f); matrix.postScale(-1f, 1f) }
        }
        if (!matrix.isIdentity) {
            val rotated = Bitmap.createBitmap(current, 0, 0, current.width, current.height, matrix, true)
            if (rotated !== current) {
                current.recycle()
                current = rotated
            }
        }
        if (current.width > dstW || current.height > dstH) {
            val scaled = Bitmap.createScaledBitmap(current, dstW, dstH, true)
            if (scaled !== current) {
                current.recycle()
                current = scaled
            }
        }
        return current
    }

    private fun pruneActorCache(dir: File) {
        runCatching {
            val files = dir.listFiles { f -> f.isFile && f.name.startsWith("act_") && f.name.endsWith(".img") } ?: return
            var totalBytes = files.sumOf { it.length() }
            if (files.size <= ACTOR_MAX_CACHED_FILES && totalBytes <= ACTOR_MAX_TOTAL_BYTES) return
            val sortedOldestFirst = files.sortedBy { it.lastModified() }
            var remainingCount = files.size
            for (file in sortedOldestFirst) {
                if (remainingCount <= ACTOR_MAX_CACHED_FILES && totalBytes <= ACTOR_MAX_TOTAL_BYTES) break
                val size = file.length()
                if (file.delete()) {
                    actorCacheIndex.remove(file.name.removePrefix("act_").removeSuffix(".img"))
                    totalBytes -= size
                    remainingCount--
                }
            }
        }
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

                moveTempIntoTarget(tmpOutput, targetFile)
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
