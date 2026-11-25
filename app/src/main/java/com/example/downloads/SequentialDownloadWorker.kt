package com.example.downloads

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.data.local.AppDatabase
import com.example.data.local.dao.DownloadDao
import com.example.data.local.entity.DownloadEntity
import com.example.data.local.entity.DownloadSourceType
import com.example.data.local.entity.DownloadStatus
import com.example.data.local.entity.SettingsEntity
import com.example.data.local.entity.toStashScene
import com.example.network.NetworkClient
import com.example.network.StashDbApiService
import com.example.network.StreamQuality
import com.example.network.VideoResolvers
import com.example.network.debrid.DebridManager
import com.example.network.debrid.DebridOrder
import com.example.network.debrid.DebridResult
import com.example.network.torrent.DatePatterns
import com.example.network.torrent.MagnetParser
import com.example.network.torrent.QueryBuilder
import com.example.network.torrent.TorrentScraper
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.URI
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Strictly sequential background download engine.
 *
 * Key stability guarantees:
 * 1. Only ONE scene downloads at any time (FIFO by queueOrder, createdAt).
 * 2. Debrid temporary CDN links are NEVER extracted at enqueue time — they are resolved
 *    Just-In-Time right when the item reaches the front of the queue.
 * 3. Streams directly to a `.part` file with HTTP Range resumable offsets (64KB buffer).
 * 4. If a temporary Debrid/CDN URL expires mid-download (HTTP 401/403/404/410 or socket reset),
 *    automatically invalidates Debrid cache, extracts a fresh link, and resumes from the exact byte!
 * 5. Atomic commit (.part -> final file) inside app-private `.nomedia` storage with pre-flight disk check.
 */
class SequentialDownloadWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    companion object {
        private const val TAG = "SequentialDownloadWrk"
        private const val BUFFER_SIZE = 64 * 1024
        private const val PROGRESS_SYNC_INTERVAL_MS = 450L
        private const val MAX_DEBRID_REFRESH_ATTEMPTS = 4
        private val XXXCLUB_DIRECT_URL_REGEX = Regex(
            """https?://(?:www\.)?xxxclub\.to/torrents/details/[^\s"'<>]+""",
            RegexOption.IGNORE_CASE
        )

        private val downloadHttpClient: OkHttpClient by lazy {
            NetworkClient.okHttpClient.newBuilder()
                .connectTimeout(20, TimeUnit.SECONDS)
                .readTimeout(45, TimeUnit.SECONDS)
                .writeTimeout(30, TimeUnit.SECONDS)
                .callTimeout(0, TimeUnit.SECONDS) // Allow multi-gigabyte streaming transfers
                .followRedirects(true)
                .followSslRedirects(true)
                .retryOnConnectionFailure(true)
                .build()
        }
    }

    private data class ResolvedTransferTarget(
        val url: String,
        val headers: Map<String, String>,
        val suggestedFilename: String?,
        val expectedSizeBytes: Long?,
        val qualityLabel: String,
        val isHlsPlaylist: Boolean
    )

    private sealed class TransferOutcome {
        data class Completed(val finalFile: File, val finalBytes: Long, val mimeType: String) : TransferOutcome()
        object PausedOrRemoved : TransferOutcome()
        data class ExpiredLinkRetry(val reason: String) : TransferOutcome()
        data class Failed(val message: String) : TransferOutcome()
    }

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val db = AppDatabase.getInstance(applicationContext)
        val downloadDao = db.downloadDao()

        // Recover any previously in-flight download interrupted by process death or reboot
        downloadDao.recoverInterruptedDownloads()

        runCatching {
            setForeground(
                DownloadNotificationHelper.buildForegroundInfo(
                    context = applicationContext,
                    title = "Preparing downloads...",
                    subtitle = "Checking download queue",
                    progressPercent = 0,
                    indeterminate = true
                )
            )
        }.onFailure { err ->
            Log.w(TAG, "Initial foreground promotion warning: ${err.message}")
        }

        try {
            while (!isStopped) {
                val nextItem = downloadDao.getNextQueuedOnce() ?: break
                processSingleDownload(
                    item = nextItem,
                    downloadDao = downloadDao,
                    settingsProvider = { db.settingsDao().getSettingsOnce() ?: SettingsEntity() }
                )
            }
            Result.success()
        } catch (ce: CancellationException) {
            // Worker cancelled by OS/constraints — leave in-flight items recoverable for next run
            downloadDao.recoverInterruptedDownloads()
            throw ce
        } catch (t: Throwable) {
            Log.e(TAG, "Unexpected sequential worker failure: ${t.message}", t)
            downloadDao.recoverInterruptedDownloads()
            Result.retry()
        }
    }

    private suspend fun processSingleDownload(
        item: DownloadEntity,
        downloadDao: DownloadDao,
        settingsProvider: suspend () -> SettingsEntity
    ) {
        val displayTitle = resolveDisplayTitle(item)
        var currentItem = item

        // Verify item wasn't paused or deleted before we start
        if (!isStillRunnable(downloadDao, currentItem.id)) return

        // Phase 1: Ensure we have a durable source URI (magnet or direct page/file URL)
        if (currentItem.durableSourceUri.isBlank()) {
            downloadDao.updateStatus(
                id = currentItem.id,
                status = DownloadStatus.RESOLVING_SOURCE,
                statusDetail = "Finding torrent source..."
            )
            updateForegroundNotification(
                title = displayTitle,
                subtitle = "Finding torrent source...",
                progress = currentItem.progressPercent,
                indeterminate = true
            )

            val discovered = discoverDurableTorrentForScene(currentItem)
            if (!isStillRunnable(downloadDao, currentItem.id)) return

            if (discovered == null) {
                downloadDao.markFailed(
                    id = currentItem.id,
                    errorMessage = "No downloadable torrent or stream source found for this scene."
                )
                return
            }

            downloadDao.updateResolvedSource(
                id = currentItem.id,
                durableSourceUri = discovered.first,
                backupSourceUri = discovered.second,
                sourceType = DownloadSourceType.DEBRID_MAGNET,
                resolvedQualityLabel = discovered.third
            )
            currentItem = downloadDao.getById(currentItem.id) ?: return
        }

        // Phase 2 + 3: Just-In-Time Debrid/Direct resolution + Resumable Transfer with Expiry Recovery
        var attempt = 0
        var useBackupSource = false

        while (attempt < MAX_DEBRID_REFRESH_ATTEMPTS && !isStopped) {
            if (!isStillRunnable(downloadDao, currentItem.id)) return
            attempt++

            val sourceUri = if (useBackupSource && currentItem.backupSourceUri.isNotBlank()) {
                currentItem.backupSourceUri.trim()
            } else {
                currentItem.durableSourceUri.trim()
            }

            if (sourceUri.isBlank()) {
                downloadDao.markFailed(currentItem.id, "Missing source link for download.")
                return
            }

            val isDebridSource = currentItem.sourceType == DownloadSourceType.DEBRID_MAGNET ||
                MagnetParser.parseHash(sourceUri) != null

            downloadDao.updateStatus(
                id = currentItem.id,
                status = DownloadStatus.RESOLVING_DEBRID,
                statusDetail = if (attempt == 1) {
                    if (isDebridSource) "Extracting fresh Debrid link..." else "Extracting stream link..."
                } else {
                    "Refreshing temporary link (attempt $attempt/$MAX_DEBRID_REFRESH_ATTEMPTS)..."
                }
            )
            updateForegroundNotification(
                title = displayTitle,
                subtitle = if (isDebridSource) "Extracting Debrid link..." else "Preparing stream...",
                progress = currentItem.progressPercent,
                indeterminate = true
            )

            if (attempt > 1) {
                DebridManager.invalidateCache(sourceUri)
            }

            val settings = settingsProvider()
            val resolvedResult = resolveFreshTransferTarget(
                item = currentItem,
                sourceUri = sourceUri,
                settings = settings,
                onStatusUpdate = { msg ->
                    downloadDao.updateStatus(
                        id = currentItem.id,
                        status = DownloadStatus.RESOLVING_DEBRID,
                        statusDetail = msg
                    )
                }
            )

            if (!isStillRunnable(downloadDao, currentItem.id)) return

            if (resolvedResult.isFailure) {
                val errMsg = resolvedResult.exceptionOrNull()?.message ?: "Failed to extract download link."
                // Try backup quality (e.g., 4K <-> 1080p) once if available
                if (!useBackupSource && currentItem.backupSourceUri.isNotBlank()) {
                    useBackupSource = true
                    continue
                }
                if (attempt < MAX_DEBRID_REFRESH_ATTEMPTS && isTransientResolveError(errMsg)) {
                    delay(2000L * attempt)
                    continue
                }
                downloadDao.markFailed(currentItem.id, errMsg)
                return
            }

            val target = resolvedResult.getOrThrow()

            // Switch to DOWNLOADING state
            downloadDao.updateStatus(
                id = currentItem.id,
                status = DownloadStatus.DOWNLOADING,
                statusDetail = "Connecting..."
            )

            val outcome = if (target.isHlsPlaylist) {
                downloadHlsStreamToLocalFile(
                    item = currentItem,
                    displayTitle = displayTitle,
                    target = target,
                    downloadDao = downloadDao
                )
            } else {
                downloadProgressiveWithResume(
                    item = currentItem,
                    displayTitle = displayTitle,
                    target = target,
                    downloadDao = downloadDao
                )
            }

            when (outcome) {
                is TransferOutcome.Completed -> {
                    downloadDao.markCompleted(
                        id = currentItem.id,
                        localFilePath = outcome.finalFile.absolutePath,
                        finalSizeBytes = outcome.finalBytes,
                        mimeType = outcome.mimeType
                    )
                    DownloadNotificationHelper.showCompletedNotification(
                        context = applicationContext,
                        downloadId = currentItem.id,
                        title = displayTitle,
                        sizeBytes = outcome.finalBytes
                    )
                    return
                }

                TransferOutcome.PausedOrRemoved -> {
                    // User paused or deleted this item; immediately exit so worker advances to next queued scene
                    return
                }

                is TransferOutcome.ExpiredLinkRetry -> {
                    Log.w(TAG, "Refreshing expired/interrupted link for ${currentItem.id}: ${outcome.reason}")
                    DebridManager.invalidateCache(sourceUri)
                    DebridManager.invalidateCache(target.url)
                    if (attempt >= MAX_DEBRID_REFRESH_ATTEMPTS) {
                        downloadDao.markFailed(
                            currentItem.id,
                            "Download interrupted after $MAX_DEBRID_REFRESH_ATTEMPTS refreshes: ${outcome.reason}"
                        )
                        return
                    }
                    delay(1500L * attempt)
                    currentItem = downloadDao.getById(currentItem.id) ?: return
                }

                is TransferOutcome.Failed -> {
                    downloadDao.markFailed(currentItem.id, outcome.message)
                    return
                }
            }
        }
    }

    private suspend fun discoverDurableTorrentForScene(item: DownloadEntity): Triple<String, String, String>? {
        val scene = item.toStashScene()
        val effectiveCode = item.javCode?.takeIf { it.isNotBlank() }
            ?: StashDbApiService.extractJavCode(scene.code, scene.title)
        val searchTitle = if (!effectiveCode.isNullOrBlank() && !scene.title.contains(effectiveCode, ignoreCase = true)) {
            "$effectiveCode ${scene.title}".trim()
        } else {
            scene.title
        }

        val directExtractCandidate = listOf(searchTitle, scene.studioUrl.orEmpty())
            .firstOrNull { it.contains("xxxclub.to/torrents/details/", ignoreCase = true) }

        val torrentResult = when {
            directExtractCandidate != null -> {
                val matched = XXXCLUB_DIRECT_URL_REGEX.find(directExtractCandidate)?.value ?: directExtractCandidate
                TorrentScraper.directExtract(matched, applicationContext)
            }

            QueryBuilder.extractJavMatch(searchTitle) != null -> {
                val javMatch = QueryBuilder.extractJavMatch(searchTitle)!!
                TorrentScraper.searchSukebei(javMatch, applicationContext).takeIf { it.hasResult }
            }

            else -> {
                val performers = (scene.femalePerformers.ifEmpty { scene.allPerformers })
                    .map { it.name.trim() }
                    .filter { it.isNotEmpty() }
                val studios = listOfNotNull(scene.studioName?.trim()?.takeIf { it.isNotEmpty() })
                val parsedDate = StashDbApiService.parseDateToMillis(scene.date)
                val dateStr = DatePatterns.formatDateStr(parsedDate)
                val datePatterns = DatePatterns.generatePatterns(
                    dateStr = dateStr,
                    targetDateMs = parsedDate
                )
                val queries = QueryBuilder.buildCascadeQueries(
                    title = searchTitle,
                    actors = performers,
                    studios = studios,
                    dateStr = dateStr,
                    extraSearchText = ""
                )
                TorrentScraper.executeQueriesLoop(
                    queries = queries,
                    datePatterns = datePatterns,
                    studios = studios,
                    actors = performers,
                    context = applicationContext
                )?.takeIf { it.hasResult }
            }
        } ?: return null

        val hdTarget = torrentResult.magnet1080p?.takeIf { it.isNotBlank() }
            ?: torrentResult.url1080p?.takeIf { it.isNotBlank() }
        val fourKTarget = torrentResult.magnet2160p?.takeIf { it.isNotBlank() }
            ?: torrentResult.url2160p?.takeIf { it.isNotBlank() }

        val (primary, backup, qualityLabel) = when (item.preferredQuality.uppercase(Locale.US)) {
            "4K", "2160P" -> Triple(
                fourKTarget ?: hdTarget.orEmpty(),
                hdTarget.takeIf { it != (fourKTarget ?: hdTarget) }.orEmpty(),
                if (!fourKTarget.isNullOrBlank()) "4K" else "1080p"
            )
            else -> Triple(
                hdTarget ?: fourKTarget.orEmpty(),
                fourKTarget.takeIf { it != (hdTarget ?: fourKTarget) }.orEmpty(),
                if (!hdTarget.isNullOrBlank()) "1080p" else "4K"
            )
        }

        if (primary.isBlank()) return null
        return Triple(primary, backup, qualityLabel)
    }

    private suspend fun resolveFreshTransferTarget(
        item: DownloadEntity,
        sourceUri: String,
        settings: SettingsEntity,
        onStatusUpdate: suspend (String) -> Unit
    ): kotlin.Result<ResolvedTransferTarget> {
        val orderEnum = when (settings.debridOrder) {
            "REAL_DEBRID_FIRST" -> DebridOrder.REAL_DEBRID_FIRST
            "TORBOX_FIRST" -> DebridOrder.TORBOX_FIRST
            else -> DebridOrder.AUTO
        }

        val isMagnet = MagnetParser.parseHash(sourceUri) != null
        if (isMagnet) {
            val debridManager = DebridManager(
                torboxKeyProvider = { settings.torboxApiKey },
                realDebridKeyProvider = { settings.realDebridApiKey },
                debridOrderProvider = { orderEnum }
            )
            val result = debridManager.resolve(
                queryOrMagnet = sourceUri,
                episodeHint = item.title.takeIf { it.isNotBlank() }
            )
            return when (result) {
                is DebridResult.Success -> {
                    val url = result.streamUrl.trim()
                    if (url.isBlank()) {
                        kotlin.Result.failure(IOException("Debrid returned an empty download URL."))
                    } else {
                        val quality = item.resolvedQualityLabel.ifBlank {
                            inferQualityFromName(result.filename, item.preferredQuality)
                        }
                        kotlin.Result.success(
                            ResolvedTransferTarget(
                                url = url,
                                headers = result.headers,
                                suggestedFilename = result.filename,
                                expectedSizeBytes = result.sizeBytes,
                                qualityLabel = quality,
                                isHlsPlaylist = url.contains(".m3u8", ignoreCase = true)
                            )
                        )
                    }
                }
                is DebridResult.Error -> kotlin.Result.failure(IOException(result.message))
            }
        }

        // Direct link or supported web video URL (PornHub, xHamster, direct MP4, Debrid hoster)
        return runCatching {
            val resolved = VideoResolvers.resolve(
                rawUrl = sourceUri,
                torboxApiKey = settings.torboxApiKey,
                realDebridApiKey = settings.realDebridApiKey,
                debridOrder = orderEnum,
                episodeHint = item.title.takeIf { it.isNotBlank() },
                onProgressUpdate = { /* status updated cleanly at phase boundaries */ }
            )

            val allCandidates = buildList {
                resolved.qualities.forEach { q ->
                    add(q)
                    addAll(q.fallbackCandidates)
                }
            }.filter { it.url.isNotBlank() }

            if (allCandidates.isEmpty()) {
                throw IOException("No downloadable video streams were returned.")
            }

            // Strongly prefer direct progressive MP4/MKV/WEBM over HLS for exact Range resume & fast download
            val progressiveCandidates = allCandidates.filter { !isHlsQuality(it) }
            val chosen = if (progressiveCandidates.isNotEmpty()) {
                pickBestQuality(progressiveCandidates, item.preferredQuality)
            } else {
                pickBestQuality(allCandidates, item.preferredQuality)
            }

            val mergedHeaders = LinkedHashMap<String, String>().apply {
                putAll(resolved.headers)
                putAll(chosen.headers)
            }

            onStatusUpdate("Starting transfer (${chosen.quality})...")
            ResolvedTransferTarget(
                url = chosen.url.trim(),
                headers = mergedHeaders,
                suggestedFilename = null,
                expectedSizeBytes = null,
                qualityLabel = chosen.quality.ifBlank { item.resolvedQualityLabel.ifBlank { "HD" } },
                isHlsPlaylist = isHlsQuality(chosen)
            )
        }
    }

    private suspend fun downloadProgressiveWithResume(
        item: DownloadEntity,
        displayTitle: String,
        target: ResolvedTransferTarget,
        downloadDao: DownloadDao
    ): TransferOutcome {
        val partFile = if (item.tempFilePath.isNotBlank()) {
            File(item.tempFilePath)
        } else {
            DownloadStorage.getPartFile(applicationContext, item.id)
        }
        partFile.parentFile?.mkdirs()

        var existingBytes = if (partFile.exists()) partFile.length() else 0L

        val reqBuilder = Request.Builder()
            .url(target.url)
            .header("User-Agent", NetworkClient.DEFAULT_BROWSER_UA)
            .header("Accept", "*/*")
            .header("Accept-Encoding", "identity")

        target.headers.forEach { (k, v) ->
            if (!k.equals("Range", ignoreCase = true) && !k.equals("Accept-Encoding", ignoreCase = true)) {
                reqBuilder.header(k, v)
            }
        }
        if (existingBytes > 0L) {
            reqBuilder.header("Range", "bytes=$existingBytes-")
        }

        val call = downloadHttpClient.newCall(reqBuilder.build())

        return try {
            call.execute().use { response ->
                val code = response.code

                // Expired temporary Debrid/CDN URL -> trigger instant fresh link extraction & resume!
                if (code == 401 || code == 403 || code == 404 || code == 410 || code == 429) {
                    return TransferOutcome.ExpiredLinkRetry("HTTP $code")
                }

                // 416 Range Not Satisfiable: check if file is already 100% downloaded, else restart cleanly
                if (code == 416) {
                    val contentRangeTotal = parseTotalFromContentRange(response.header("Content-Range"))
                    if (contentRangeTotal != null && existingBytes >= contentRangeTotal && existingBytes > 0L) {
                        val ext = DownloadStorage.detectExtension(target.suggestedFilename, target.url, response.header("Content-Type"))
                        val finalFile = DownloadStorage.getFinalFile(applicationContext, item.id, ext)
                        if (DownloadStorage.commitPartToFinal(partFile, finalFile)) {
                            return TransferOutcome.Completed(
                                finalFile = finalFile,
                                finalBytes = finalFile.length(),
                                mimeType = DownloadStorage.mimeTypeForExtension(ext)
                            )
                        }
                    }
                    partFile.delete()
                    return TransferOutcome.ExpiredLinkRetry("Range reset (HTTP 416)")
                }

                if (!response.isSuccessful) {
                    return TransferOutcome.Failed("Server returned HTTP $code")
                }

                val contentType = response.header("Content-Type").orEmpty()
                if (contentType.contains("text/html", ignoreCase = true)) {
                    return TransferOutcome.ExpiredLinkRetry("Received HTML instead of video stream")
                }

                val body = response.body ?: return TransferOutcome.ExpiredLinkRetry("Empty response body")
                val isResuming = code == 206 && existingBytes > 0L
                val contentLength = body.contentLength().takeIf { it > 0L } ?: -1L

                val totalBytes = when {
                    isResuming -> parseTotalFromContentRange(response.header("Content-Range"))
                        ?: if (contentLength > 0L) existingBytes + contentLength else (target.expectedSizeBytes ?: 0L)
                    contentLength > 0L -> contentLength
                    else -> target.expectedSizeBytes ?: 0L
                }

                if (!isResuming && existingBytes > 0L) {
                    // Server ignored Range and returned 200 OK -> start cleanly from 0 to avoid corruption
                    existingBytes = 0L
                }

                val remainingNeeded = if (totalBytes > existingBytes) totalBytes - existingBytes else 0L
                if (!DownloadStorage.hasEnoughDiskSpace(applicationContext, remainingNeeded)) {
                    return TransferOutcome.Failed("Not enough free storage space on device.")
                }

                val ext = DownloadStorage.detectExtension(target.suggestedFilename, target.url, contentType)
                val mimeType = DownloadStorage.mimeTypeForExtension(ext)

                var downloaded = existingBytes
                var lastReportedPercent = if (totalBytes > 0L) ((downloaded * 100L) / totalBytes).toInt().coerceIn(0, 99) else 0
                var lastSyncTime = 0L
                var lastSpeedSampleTime = System.currentTimeMillis()
                var bytesSinceLastSample = 0L
                var smoothedSpeed = 0L

                val buffer = ByteArray(BUFFER_SIZE)
                body.byteStream().use { input ->
                    FileOutputStream(partFile, isResuming).use { output ->
                        while (true) {
                            if (isStopped) {
                                output.flush()
                                return TransferOutcome.PausedOrRemoved
                            }

                            val read = input.read(buffer)
                            if (read == -1) break

                            output.write(buffer, 0, read)
                            downloaded += read
                            bytesSinceLastSample += read

                            val now = System.currentTimeMillis()
                            val percent = if (totalBytes > 0L) {
                                ((downloaded * 100L) / totalBytes).toInt().coerceIn(0, 99)
                            } else {
                                0
                            }

                            val elapsed = now - lastSyncTime
                            if (elapsed >= PROGRESS_SYNC_INTERVAL_MS || percent > lastReportedPercent) {
                                // Check if user paused or deleted the item
                                val liveStatus = downloadDao.getStatusById(item.id)
                                if (liveStatus == null || liveStatus == DownloadStatus.PAUSED) {
                                    output.flush()
                                    if (liveStatus == null) {
                                        partFile.delete()
                                    }
                                    return TransferOutcome.PausedOrRemoved
                                }

                                val sampleElapsedMs = (now - lastSpeedSampleTime).coerceAtLeast(1L)
                                val instantSpeed = (bytesSinceLastSample * 1000L) / sampleElapsedMs
                                smoothedSpeed = if (smoothedSpeed == 0L) {
                                    instantSpeed
                                } else {
                                    ((smoothedSpeed * 7L) + (instantSpeed * 3L)) / 10L
                                }
                                lastSpeedSampleTime = now
                                bytesSinceLastSample = 0L
                                lastSyncTime = now
                                lastReportedPercent = percent

                                val detail = buildProgressSubtitle(downloaded, totalBytes, smoothedSpeed)
                                downloadDao.updateProgress(
                                    id = item.id,
                                    downloadedBytes = downloaded,
                                    totalBytes = totalBytes,
                                    progressPercent = percent,
                                    speedBytesPerSec = smoothedSpeed,
                                    tempFilePath = partFile.absolutePath,
                                    resolvedQualityLabel = target.qualityLabel,
                                    statusDetail = detail
                                )
                                updateForegroundNotification(
                                    title = displayTitle,
                                    subtitle = detail,
                                    progress = percent,
                                    indeterminate = totalBytes <= 0L
                                )
                            }
                        }
                        output.flush()
                    }
                }

                // Guard against truncated transfers if server advertised an exact Content-Length
                if (totalBytes > 0L && downloaded < totalBytes) {
                    return TransferOutcome.ExpiredLinkRetry("Connection closed early (${DownloadStorage.formatBytes(downloaded)} / ${DownloadStorage.formatBytes(totalBytes)})")
                }

                if (downloaded <= 0L) {
                    return TransferOutcome.ExpiredLinkRetry("Zero bytes downloaded")
                }

                val finalFile = DownloadStorage.getFinalFile(applicationContext, item.id, ext)
                if (!DownloadStorage.commitPartToFinal(partFile, finalFile)) {
                    return TransferOutcome.Failed("Failed to save completed video file to storage.")
                }

                TransferOutcome.Completed(
                    finalFile = finalFile,
                    finalBytes = finalFile.length(),
                    mimeType = mimeType
                )
            }
        } catch (ce: CancellationException) {
            call.cancel()
            throw ce
        } catch (io: IOException) {
            TransferOutcome.ExpiredLinkRetry(io.message ?: "Network interrupted")
        }
    }

    /**
     * Clean sequential HLS (.m3u8) fallback for direct web sources that only expose HLS streams.
     * Fetches the highest media playlist and concatenates TS segments into a local `.ts` file.
     */
    private suspend fun downloadHlsStreamToLocalFile(
        item: DownloadEntity,
        displayTitle: String,
        target: ResolvedTransferTarget,
        downloadDao: DownloadDao
    ): TransferOutcome {
        return try {
            val playlistText = fetchText(target.url, target.headers)
                ?: return TransferOutcome.ExpiredLinkRetry("Could not load HLS playlist")

            val mediaPlaylistUrl: String
            val mediaPlaylistText: String
            if (playlistText.contains("#EXT-X-STREAM-INF", ignoreCase = true)) {
                val variantUrl = pickBestHlsVariantUrl(target.url, playlistText)
                    ?: return TransferOutcome.Failed("No playable HLS variant found.")
                mediaPlaylistUrl = variantUrl
                mediaPlaylistText = fetchText(variantUrl, target.headers)
                    ?: return TransferOutcome.ExpiredLinkRetry("Could not load HLS media playlist")
            } else {
                mediaPlaylistUrl = target.url
                mediaPlaylistText = playlistText
            }

            if (mediaPlaylistText.contains("#EXT-X-KEY", ignoreCase = true) &&
                !mediaPlaylistText.contains("METHOD=NONE", ignoreCase = true)
            ) {
                return TransferOutcome.Failed("Encrypted HLS streams are not supported for offline download.")
            }

            val segments = mediaPlaylistText
                .lineSequence()
                .map { it.trim() }
                .filter { it.isNotEmpty() && !it.startsWith("#") }
                .map { resolveRelativeUrl(mediaPlaylistUrl, it) }
                .toList()

            if (segments.isEmpty()) {
                return TransferOutcome.Failed("HLS playlist contained no downloadable segments.")
            }

            if (!DownloadStorage.hasEnoughDiskSpace(applicationContext, 0L)) {
                return TransferOutcome.Failed("Not enough free storage space on device.")
            }

            val partFile = DownloadStorage.getPartFile(applicationContext, item.id)
            partFile.parentFile?.mkdirs()

            var downloadedBytes = 0L
            var lastSyncTime = 0L
            var lastSpeedSampleTime = System.currentTimeMillis()
            var bytesSinceSample = 0L
            var smoothedSpeed = 0L
            val buffer = ByteArray(BUFFER_SIZE)

            FileOutputStream(partFile, false).use { output ->
                for ((idx, segUrl) in segments.withIndex()) {
                    if (isStopped) {
                        output.flush()
                        return TransferOutcome.PausedOrRemoved
                    }
                    val liveStatus = downloadDao.getStatusById(item.id)
                    if (liveStatus == null || liveStatus == DownloadStatus.PAUSED) {
                        output.flush()
                        if (liveStatus == null) partFile.delete()
                        return TransferOutcome.PausedOrRemoved
                    }

                    val reqBuilder = Request.Builder()
                        .url(segUrl)
                        .header("User-Agent", NetworkClient.DEFAULT_BROWSER_UA)
                    target.headers.forEach { (k, v) -> reqBuilder.header(k, v) }

                    downloadHttpClient.newCall(reqBuilder.build()).execute().use { resp ->
                        if (resp.code in listOf(401, 403, 404, 410)) {
                            return TransferOutcome.ExpiredLinkRetry("HLS segment HTTP ${resp.code}")
                        }
                        if (!resp.isSuccessful) {
                            return TransferOutcome.Failed("HLS segment failed (HTTP ${resp.code})")
                        }
                        val body = resp.body ?: return TransferOutcome.ExpiredLinkRetry("Empty HLS segment")
                        body.byteStream().use { input ->
                            while (true) {
                                val read = input.read(buffer)
                                if (read == -1) break
                                output.write(buffer, 0, read)
                                downloadedBytes += read
                                bytesSinceSample += read
                            }
                        }
                    }

                    val now = System.currentTimeMillis()
                    val percent = (((idx + 1) * 100L) / segments.size).toInt().coerceIn(0, 99)
                    if (now - lastSyncTime >= PROGRESS_SYNC_INTERVAL_MS || idx == segments.lastIndex) {
                        val elapsed = (now - lastSpeedSampleTime).coerceAtLeast(1L)
                        val instantSpeed = (bytesSinceSample * 1000L) / elapsed
                        smoothedSpeed = if (smoothedSpeed == 0L) instantSpeed else ((smoothedSpeed * 7L) + (instantSpeed * 3L)) / 10L
                        lastSpeedSampleTime = now
                        bytesSinceSample = 0L
                        lastSyncTime = now

                        val speedStr = DownloadStorage.formatSpeed(smoothedSpeed)
                        val detail = buildString {
                            append(DownloadStorage.formatBytes(downloadedBytes))
                            if (speedStr.isNotEmpty()) append(" • $speedStr")
                        }
                        downloadDao.updateProgress(
                            id = item.id,
                            downloadedBytes = downloadedBytes,
                            totalBytes = 0L,
                            progressPercent = percent,
                            speedBytesPerSec = smoothedSpeed,
                            tempFilePath = partFile.absolutePath,
                            resolvedQualityLabel = target.qualityLabel,
                            statusDetail = detail
                        )
                        updateForegroundNotification(
                            title = displayTitle,
                            subtitle = detail,
                            progress = percent,
                            indeterminate = false
                        )
                    }
                }
                output.flush()
            }

            val finalFile = DownloadStorage.getFinalFile(applicationContext, item.id, "ts")
            if (!DownloadStorage.commitPartToFinal(partFile, finalFile)) {
                return TransferOutcome.Failed("Failed to save completed HLS video file.")
            }

            TransferOutcome.Completed(
                finalFile = finalFile,
                finalBytes = finalFile.length(),
                mimeType = "video/mp2t"
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (io: IOException) {
            TransferOutcome.ExpiredLinkRetry(io.message ?: "HLS download interrupted")
        }
    }

    private fun fetchText(url: String, headers: Map<String, String>): String? {
        val reqBuilder = Request.Builder()
            .url(url)
            .header("User-Agent", NetworkClient.DEFAULT_BROWSER_UA)
        headers.forEach { (k, v) -> reqBuilder.header(k, v) }
        return runCatching {
            downloadHttpClient.newCall(reqBuilder.build()).execute().use { resp ->
                if (!resp.isSuccessful) null else resp.body?.string()
            }
        }.getOrNull()
    }

    private fun pickBestHlsVariantUrl(masterUrl: String, masterPlaylist: String): String? {
        val lines = masterPlaylist.lines().map { it.trim() }
        var bestBandwidth = -1L
        var bestUrl: String? = null
        var pendingBandwidth = 0L
        val bwRegex = Regex("""BANDWIDTH=(\d+)""", RegexOption.IGNORE_CASE)
        for (line in lines) {
            if (line.startsWith("#EXT-X-STREAM-INF", ignoreCase = true)) {
                pendingBandwidth = bwRegex.find(line)?.groupValues?.getOrNull(1)?.toLongOrNull() ?: 0L
            } else if (line.isNotEmpty() && !line.startsWith("#")) {
                if (pendingBandwidth >= bestBandwidth) {
                    bestBandwidth = pendingBandwidth
                    bestUrl = resolveRelativeUrl(masterUrl, line)
                }
                pendingBandwidth = 0L
            }
        }
        return bestUrl
    }

    private fun resolveRelativeUrl(baseUrl: String, relative: String): String {
        if (relative.startsWith("http://", ignoreCase = true) || relative.startsWith("https://", ignoreCase = true)) {
            return relative
        }
        return runCatching { URI(baseUrl).resolve(relative).toString() }.getOrDefault(relative)
    }

    private suspend fun isStillRunnable(downloadDao: DownloadDao, id: String): Boolean {
        val status = downloadDao.getStatusById(id) ?: return false
        return status != DownloadStatus.PAUSED && status != DownloadStatus.COMPLETED
    }

    private suspend fun updateForegroundNotification(
        title: String,
        subtitle: String,
        progress: Int,
        indeterminate: Boolean
    ) {
        runCatching {
            setForeground(
                DownloadNotificationHelper.buildForegroundInfo(
                    context = applicationContext,
                    title = title,
                    subtitle = subtitle,
                    progressPercent = progress,
                    indeterminate = indeterminate
                )
            )
        }
    }

    private fun resolveDisplayTitle(item: DownloadEntity): String {
        return if (item.isJavStash) {
            item.javCode?.takeIf { it.isNotBlank() } ?: item.title
        } else {
            item.title
        }.ifBlank { "Scene Download" }
    }

    private fun buildProgressSubtitle(downloaded: Long, total: Long, speed: Long): String {
        val dlText = DownloadStorage.formatBytes(downloaded)
        val speedText = DownloadStorage.formatSpeed(speed)
        return buildString {
            append(dlText)
            if (total > 0L) {
                append(" / ")
                append(DownloadStorage.formatBytes(total))
            }
            if (speedText.isNotEmpty()) {
                append(" • ")
                append(speedText)
            }
        }
    }

    private fun parseTotalFromContentRange(header: String?): Long? {
        if (header.isNullOrBlank()) return null
        val slash = header.substringAfter('/', "").trim()
        if (slash.isEmpty() || slash == "*") return null
        return slash.toLongOrNull()?.takeIf { it > 0L }
    }

    private fun isHlsQuality(q: StreamQuality): Boolean {
        return q.format.equals("HLS", ignoreCase = true) ||
            q.url.contains(".m3u8", ignoreCase = true)
    }

    private fun pickBestQuality(candidates: List<StreamQuality>, preferredQuality: String): StreamQuality {
        if (candidates.size == 1) return candidates.first()
        val pref = preferredQuality.uppercase(Locale.US)
        if (pref == "4K" || pref == "2160P") {
            candidates.firstOrNull { it.quality.contains("4k", ignoreCase = true) || it.quality.contains("2160") }
                ?.let { return it }
        }
        return candidates.maxByOrNull { q ->
            val label = q.quality.lowercase(Locale.US)
            when {
                label.contains("2160") || label.contains("4k") -> if (pref == "4K") 5000 else 1800
                label.contains("1440") -> 1440
                label.contains("1080") -> 2200
                label.contains("720") -> 720
                label.contains("480") -> 480
                q.isDefault -> 1500
                else -> 600
            }
        } ?: candidates.first()
    }

    private fun inferQualityFromName(filename: String?, preferredQuality: String): String {
        val lower = filename.orEmpty().lowercase(Locale.US)
        return when {
            lower.contains("2160") || lower.contains("4k") -> "4K"
            lower.contains("1080") -> "1080p"
            lower.contains("720") -> "720p"
            preferredQuality.equals("4K", ignoreCase = true) -> "4K"
            preferredQuality.equals("1080p", ignoreCase = true) -> "1080p"
            else -> "HD"
        }
    }

    private fun isTransientResolveError(message: String): Boolean {
        val lower = message.lowercase(Locale.US)
        return lower.contains("timeout") ||
            lower.contains("network") ||
            lower.contains("temporarily") ||
            lower.contains("rate limit") ||
            lower.contains("502") ||
            lower.contains("503") ||
            lower.contains("504")
    }
}
