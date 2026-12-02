package com.example

import android.app.Application
import android.content.ComponentCallbacks2
import android.content.Context
import coil.Coil
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.decode.SvgDecoder
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.example.data.util.SceneNotificationHelper
import com.example.network.NetworkClient
import com.example.network.StashDbApiService
import com.example.notifications.NotificationSyncMetadata
import com.example.notifications.NotificationSyncScheduler
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Lightweight process-wide memory pressure monitor driven by [Application.onTrimMemory].
 * Post-launch idle warmup loops observe [isMemoryConstrained] to pause and yield cleanly
 * whenever Android signals memory pressure or background eviction.
 */
object AppMemoryGuard {
    private val _isMemoryConstrained = MutableStateFlow(false)
    val isMemoryConstrained: StateFlow<Boolean> = _isMemoryConstrained.asStateFlow()

    fun onMemoryTrim(level: Int) {
        @Suppress("DEPRECATION")
        val constrained = level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_MODERATE ||
            level == ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN ||
            level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND
        if (constrained) {
            _isMemoryConstrained.value = true
        }
    }

    fun onForegroundResumed() {
        _isMemoryConstrained.value = false
    }
}

class GoonyApplication : Application(), ImageLoaderFactory {

    override fun onCreate() {
        super.onCreate()
        StashDbApiService.initialize(this)
        NotificationSyncMetadata.initialize(this)
        Thread {
            runCatching {
                // One-time cleanup of legacy pre-v2 Coil cache folder (avoids touching disk on every cold start)
                val prefs = getSharedPreferences("vault_prefs", Context.MODE_PRIVATE)
                if (!prefs.getBoolean(KEY_LEGACY_IMAGE_CACHE_PURGED, false)) {
                    val legacyDir = applicationContext.cacheDir.resolve("image_cache")
                    if (legacyDir.exists()) {
                        legacyDir.deleteRecursively()
                    }
                    prefs.edit().putBoolean(KEY_LEGACY_IMAGE_CACHE_PURGED, true).apply()
                }
                SceneNotificationHelper.ensureChannelCreated(this)
                NotificationSyncScheduler.ensurePeriodicSyncScheduled(this)
                com.example.downloads.DownloadNotificationHelper.ensureChannelCreated(this)
                com.example.downloads.DownloadQueueController.recoverInterruptedDownloadsOnLaunch(this)
            }
        }.start()
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        AppMemoryGuard.onMemoryTrim(level)
        @Suppress("DEPRECATION")
        if (level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW ||
            level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND
        ) {
            runCatching {
                Coil.imageLoader(this).memoryCache?.trimMemory(level)
            }
        }
    }

    override fun onLowMemory() {
        super.onLowMemory()
        AppMemoryGuard.onMemoryTrim(ComponentCallbacks2.TRIM_MEMORY_COMPLETE)
        runCatching {
            Coil.imageLoader(this).memoryCache?.clear()
        }
    }

    override fun newImageLoader(): ImageLoader {
        return ImageLoader.Builder(applicationContext)
            .okHttpClient(NetworkClient.okHttpClient)
            .memoryCache {
                MemoryCache.Builder(applicationContext)
                    .maxSizePercent(0.20)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(applicationContext.cacheDir.resolve("image_cache_v2"))
                    .maxSizeBytes(150L * 1024L * 1024L)
                    .build()
            }
            .allowRgb565(true)
            .allowHardware(true)
            .respectCacheHeaders(false)
            .bitmapFactoryMaxParallelism(4)
            .components {
                add(HeifAvifGuardDecoderFactory())
                add(SvgDecoder.Factory())
            }
            .build()
    }

    companion object {
        private const val KEY_LEGACY_IMAGE_CACHE_PURGED = "legacy_image_cache_purged_v1"
    }
}
