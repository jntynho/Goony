package com.example.data.util

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.local.entity.NotificationEntity
import com.example.network.NetworkClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import kotlin.math.max
import kotlin.math.min

data class PendingSystemNotification(
    val notification: NotificationEntity,
    val actorPositionX: Float = 50f,
    val actorPositionY: Float = 0f,
    val actorZoom: Float = 1.0f,
    val studioBgColorHex: String? = null
)

object SceneNotificationHelper {
    const val CHANNEL_ID = "new_scenes_channel"
    const val CHANNEL_NAME = "New Actor & Studio Scenes"
    const val EXTRA_NOTIFICATION_ID = "extra_notification_id"
    const val EXTRA_NOTIFICATION_SCENE_ID = "extra_notification_scene_id"
    private const val GROUP_KEY_SCENE_ALERTS = "com.example.GOONY_SCENE_ALERTS"
    private const val SUMMARY_NOTIFICATION_ID = 900_001

    fun ensureChannelCreated(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            val existing = manager.getNotificationChannel(CHANNEL_ID)
            if (existing == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    CHANNEL_NAME,
                    NotificationManager.IMPORTANCE_DEFAULT
                ).apply {
                    description = "Alerts when saved Actors or Studios release a new scene"
                    enableVibration(true)
                }
                manager.createNotificationChannel(channel)
            }
        }
    }

    fun hasNotificationPermission(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return false
        }
        return NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    suspend fun postNewSceneSystemNotification(
        context: Context,
        notification: NotificationEntity,
        hidePreviewImage: Boolean = false,
        actorPositionX: Float = 50f,
        actorPositionY: Float = 0f,
        actorZoom: Float = 1.0f,
        studioBgColorHex: String? = null
    ) {
        postNotificationBatch(
            context = context,
            items = listOf(
                PendingSystemNotification(
                    notification = notification,
                    actorPositionX = actorPositionX,
                    actorPositionY = actorPositionY,
                    actorZoom = actorZoom,
                    studioBgColorHex = studioBgColorHex
                )
            ),
            hidePreviewImage = hidePreviewImage
        )
    }

    suspend fun postNotificationBatch(
        context: Context,
        items: List<PendingSystemNotification>,
        hidePreviewImage: Boolean = false
    ) {
        if (items.isEmpty()) return
        ensureChannelCreated(context)
        if (!hasNotificationPermission(context)) return

        val manager = NotificationManagerCompat.from(context)
        val useGroupSummary = items.size > 1
        val childAlertBehavior = if (useGroupSummary) {
            NotificationCompat.GROUP_ALERT_SUMMARY
        } else {
            NotificationCompat.GROUP_ALERT_ALL
        }

        for (item in items) {
            val notification = item.notification
            val isActorSource = notification.sourceType.equals("ACTOR", ignoreCase = true)
            val isLiveModelSource = notification.sourceType.equals("LIVE_MODEL", ignoreCase = true)
            val isPersonAvatar = isActorSource || isLiveModelSource
            val avatarUrl = notification.sourceImageUrl.ifBlank {
                if (!isPersonAvatar) notification.studioLogo.orEmpty() else ""
            }

            // Load only the lightweight Actor/Model/Studio thumbnail (never the full 16:9 scene cover)
            val avatarBitmap = if (!hidePreviewImage && avatarUrl.isNotBlank()) {
                loadStyledSourceAvatarBitmap(
                    context = context,
                    url = avatarUrl,
                    isActor = isPersonAvatar,
                    actorPositionX = item.actorPositionX,
                    actorPositionY = item.actorPositionY,
                    actorZoom = item.actorZoom,
                    studioBgColorHex = item.studioBgColorHex
                )
            } else {
                null
            }

            val tapIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(EXTRA_NOTIFICATION_ID, notification.id)
                putExtra(EXTRA_NOTIFICATION_SCENE_ID, notification.sceneId)
            }
            val pendingFlags = PendingIntent.FLAG_UPDATE_CURRENT or
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0
            val pendingIntent = PendingIntent.getActivity(
                context,
                notification.id.hashCode(),
                tapIntent,
                pendingFlags
            )

            val sourceLabel = when {
                isLiveModelSource -> "Live Model"
                isActorSource -> "Saved Actor"
                else -> "Saved Studio"
            }
            val titleText = if (isLiveModelSource) {
                "${notification.sourceName} is LIVE"
            } else {
                "New Scene • ${notification.sourceName}"
            }
            val bodyText = buildString {
                append(notification.sceneTitle)
                if (!isLiveModelSource && !notification.sceneDate.isNullOrBlank()) {
                    append(" (")
                    append(notification.sceneDate)
                    append(")")
                }
            }

            val builder = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_notification_bell)
                .setContentTitle(titleText)
                .setContentText(bodyText)
                .setSubText(sourceLabel)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .setCategory(NotificationCompat.CATEGORY_RECOMMENDATION)
                .setAutoCancel(true)
                .setContentIntent(pendingIntent)
                .setGroup(GROUP_KEY_SCENE_ALERTS)
                .setGroupAlertBehavior(childAlertBehavior)
                .setStyle(
                    NotificationCompat.BigTextStyle()
                        .setBigContentTitle(titleText)
                        .bigText(bodyText)
                        .setSummaryText(sourceLabel)
                )

            if (avatarBitmap != null) {
                builder.setLargeIcon(avatarBitmap)
            }

            try {
                manager.notify(notification.id.hashCode(), builder.build())
            } catch (_: SecurityException) {
                return
            }
        }

        if (useGroupSummary) {
            val summaryTapIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(EXTRA_NOTIFICATION_ID, items.last().notification.id)
                putExtra(EXTRA_NOTIFICATION_SCENE_ID, items.last().notification.sceneId)
            }
            val pendingFlags = PendingIntent.FLAG_UPDATE_CURRENT or
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0
            val summaryPendingIntent = PendingIntent.getActivity(
                context,
                SUMMARY_NOTIFICATION_ID,
                summaryTapIntent,
                pendingFlags
            )

            val inboxStyle = NotificationCompat.InboxStyle()
                .setBigContentTitle("${items.size} new alerts")
            items.takeLast(5).reversed().forEach { item ->
                val n = item.notification
                inboxStyle.addLine("${n.sourceName}: ${n.sceneTitle}")
            }
            if (items.size > 5) {
                inboxStyle.setSummaryText("+${items.size - 5} more alerts")
            }

            val summaryBuilder = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_notification_bell)
                .setContentTitle("${items.size} new alerts")
                .setContentText(items.joinToString(", ") { it.notification.sourceName })
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .setCategory(NotificationCompat.CATEGORY_RECOMMENDATION)
                .setAutoCancel(true)
                .setContentIntent(summaryPendingIntent)
                .setGroup(GROUP_KEY_SCENE_ALERTS)
                .setGroupSummary(true)
                .setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_SUMMARY)
                .setStyle(inboxStyle)

            try {
                manager.notify(SUMMARY_NOTIFICATION_ID, summaryBuilder.build())
            } catch (_: SecurityException) {
                // Ignored if permission was revoked at runtime
            }
        }
    }

    private suspend fun decodeUrlToBitmapViaCoilOrOkHttp(
        context: Context,
        rawUrl: String
    ): Bitmap? = withContext(Dispatchers.IO) {
        val cleanUrl = rawUrl.trim().replace("http://", "https://")
        if (cleanUrl.isBlank()) return@withContext null

        // 1. Primary path: Use global Coil ImageLoader (supports SVG studio logos via SvgDecoder, AVIF/HEIF guard, and disk cache)
        try {
            val request = coil.request.ImageRequest.Builder(context)
                .data(cleanUrl)
                .size(240, 240)
                .allowHardware(false)
                .build()
            val result = coil.Coil.imageLoader(context).execute(request)
            val drawable = result.drawable
            if (drawable != null) {
                if (drawable is android.graphics.drawable.BitmapDrawable && drawable.bitmap != null) {
                    return@withContext drawable.bitmap
                }
                val w = drawable.intrinsicWidth.takeIf { it > 0 } ?: 200
                val h = drawable.intrinsicHeight.takeIf { it > 0 } ?: 200
                val bmp = Bitmap.createBitmap(w.coerceIn(64, 512), h.coerceIn(64, 512), Bitmap.Config.ARGB_8888)
                val c = Canvas(bmp)
                drawable.setBounds(0, 0, c.width, c.height)
                drawable.draw(c)
                return@withContext bmp
            }
        } catch (_: Exception) {
            // Fallback to direct OkHttp decode below
        }

        // 2. Fallback path: Direct OkHttp + BitmapFactory
        try {
            val request = Request.Builder()
                .url(cleanUrl)
                .header("Accept", "image/jpeg,image/png,image/webp;q=0.9,*/*;q=0.8")
                .build()
            NetworkClient.okHttpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@withContext null
                val bytes = response.body?.bytes() ?: return@withContext null
                val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, boundsOpts)
                var sampleSize = 1
                val maxDim = max(boundsOpts.outWidth, boundsOpts.outHeight)
                while (maxDim / (sampleSize * 2) >= 192) {
                    sampleSize *= 2
                }
                val decodeOpts = BitmapFactory.Options().apply {
                    inSampleSize = sampleSize
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts)
            }
        } catch (_: Exception) {
            null
        }
    }

    private suspend fun loadStyledSourceAvatarBitmap(
        context: Context,
        url: String,
        isActor: Boolean,
        actorPositionX: Float,
        actorPositionY: Float,
        actorZoom: Float,
        studioBgColorHex: String?
    ): Bitmap? = withContext(Dispatchers.IO) {
        try {
            val rawBitmap = decodeUrlToBitmapViaCoilOrOkHttp(context, url) ?: return@withContext null

            val targetSize = 160
            val outBitmap = Bitmap.createBitmap(targetSize, targetSize, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(outBitmap)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

            if (isActor) {
                val srcW = rawBitmap.width.toFloat().coerceAtLeast(1f)
                val srcH = rawBitmap.height.toFloat().coerceAtLeast(1f)
                val z = actorZoom.coerceIn(1f, 3f)
                val biasX = (actorPositionX.coerceIn(0f, 100f) - 50f) / 50f
                val biasY = (actorPositionY.coerceIn(0f, 100f) - 50f) / 50f

                // ContentScale.Crop + BiasAlignment(biasX, biasY) + zoom around center with bias translation
                val baseScale = max(targetSize / srcW, targetSize / srcH)
                val scaledW = srcW * baseScale
                val scaledH = srcH * baseScale
                val baseLeft = (targetSize - scaledW) / 2f * (1f + biasX)
                val baseTop = (targetSize - scaledH) / 2f * (1f + biasY)

                val matrix = Matrix().apply {
                    postScale(baseScale, baseScale)
                    postTranslate(baseLeft, baseTop)
                    if (z > 1.02f) {
                        val center = targetSize / 2f
                        postScale(z, z, center, center)
                        val maxX = targetSize * (z - 1f) / 2f
                        val maxY = targetSize * (z - 1f) / 2f
                        postTranslate(-biasX * maxX, -biasY * maxY)
                    }
                }
                canvas.drawBitmap(rawBitmap, matrix, paint)
            } else {
                val bgColorInt = parseAndroidHexColor(studioBgColorHex, android.graphics.Color.BLACK)
                canvas.drawColor(bgColorInt)
                val padding = targetSize * 0.12f
                val avail = targetSize - padding * 2f
                val srcW = rawBitmap.width.toFloat().coerceAtLeast(1f)
                val srcH = rawBitmap.height.toFloat().coerceAtLeast(1f)
                val fitScale = min(avail / srcW, avail / srcH)
                val drawW = srcW * fitScale
                val drawH = srcH * fitScale
                val left = (targetSize - drawW) / 2f
                val top = (targetSize - drawH) / 2f
                canvas.drawBitmap(rawBitmap, null, RectF(left, top, left + drawW, top + drawH), paint)
            }
            outBitmap
        } catch (_: Exception) {
            null
        }
    }

    private fun parseAndroidHexColor(hex: String?, fallback: Int): Int {
        if (hex.isNullOrBlank()) return fallback
        return try {
            val clean = if (hex.startsWith("#")) hex else "#$hex"
            android.graphics.Color.parseColor(clean)
        } catch (_: Exception) {
            fallback
        }
    }
}
