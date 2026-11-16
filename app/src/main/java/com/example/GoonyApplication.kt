package com.example

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.decode.SvgDecoder
import coil.disk.DiskCache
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
        SceneNotificationHelper.ensureChannelCreated(this)
        NotificationSyncScheduler.ensurePeriodicSyncScheduled(this)
    }

    override fun newImageLoader(): ImageLoader {
        return ImageLoader.Builder(applicationContext)
            .okHttpClient(NetworkClient.okHttpClient)
            .diskCache {
                DiskCache.Builder()
                    .directory(applicationContext.cacheDir.resolve("image_cache_v2"))
                    .build()
            }
            .components {
                add(HeifAvifGuardDecoderFactory())
                add(SvgDecoder.Factory())
            }
            .build()
    }
}
