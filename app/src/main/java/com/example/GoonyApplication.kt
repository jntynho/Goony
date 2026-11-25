package com.example

import android.app.Application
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

class GoonyApplication : Application(), ImageLoaderFactory {

    override fun onCreate() {
        super.onCreate()
        StashDbApiService.initialize(this)
        NotificationSyncMetadata.initialize(this)
        Thread {
            runCatching {
                SceneNotificationHelper.ensureChannelCreated(this)
                NotificationSyncScheduler.ensurePeriodicSyncScheduled(this)
                com.example.downloads.DownloadNotificationHelper.ensureChannelCreated(this)
                com.example.downloads.DownloadQueueController.recoverInterruptedDownloadsOnLaunch(this)
            }
        }.start()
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
}
