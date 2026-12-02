package com.example

import android.graphics.Color
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.ImageLoader
import com.example.ui.MainViewModel
import com.example.ui.ScreenState
import com.example.ui.components.AppLockScreen
import com.example.ui.components.AppMotion
import com.example.ui.screens.LoadingScreen
import com.example.ui.screens.MainAppShell
import com.example.ui.theme.GoonyTheme

enum class AppRootState {
    LOCKED,
    AUTHENTICATED
}

class MainActivity : ComponentActivity() {
    private val currentIntentState = mutableStateOf<android.content.Intent?>(null)

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        currentIntentState.value = intent
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        currentIntentState.value = intent

        // Note: Global tuned Coil ImageLoader (20% MemoryCache, 150MB DiskCache, RGB_565,
        // HeifAvifGuardDecoderFactory, SvgDecoder) and one-time legacy cache cleanup are
        // provided by GoonyApplication (ImageLoaderFactory). No duplicate loader created here.

        // Pure Transparent Edge-To-Edge for both Status Bar and Navigation Bar
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT)
        )

        // Disable system-enforced scrim / black background behind Gesture Navigation Bar on Android 10 (Q) and newer
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }

        setContent {
            val viewModel: MainViewModel = viewModel()
            val settings by viewModel.settings.collectAsStateWithLifecycle()
            val latestIntent by currentIntentState

            val activityLifecycleOwner = LocalLifecycleOwner.current
            DisposableEffect(activityLifecycleOwner, viewModel) {
                val observer = LifecycleEventObserver { _, event ->
                    when (event) {
                        Lifecycle.Event.ON_START -> {
                            AppMemoryGuard.onForegroundResumed()
                            viewModel.setAppInForeground(true)
                        }
                        Lifecycle.Event.ON_STOP -> viewModel.setAppInForeground(false)
                        else -> Unit
                    }
                }
                activityLifecycleOwner.lifecycle.addObserver(observer)
                onDispose {
                    activityLifecycleOwner.lifecycle.removeObserver(observer)
                }
            }

            val startupWarmupState by viewModel.startupWarmupState.collectAsStateWithLifecycle()
            val isAppResourcesLoading by viewModel.isAppResourcesLoading.collectAsStateWithLifecycle()
            val isBackendWarmupReady by viewModel.isBackendWarmupReady.collectAsStateWithLifecycle()
            val isAppLocked by viewModel.isAppLocked.collectAsStateWithLifecycle()

            // Gate deep-link / notification navigation until LoadingScreen is dismissed and unlocked
            LaunchedEffect(latestIntent, isAppResourcesLoading, isAppLocked) {
                if (isAppResourcesLoading || isAppLocked) return@LaunchedEffect
                val activeIntent = latestIntent ?: return@LaunchedEffect
                val startScreen = activeIntent.getStringExtra("start_screen")
                if (startScreen == "settings") {
                    val startSection = activeIntent.getStringExtra("start_section")
                    viewModel.initialSettingsSection = startSection
                    viewModel.navigateTo(ScreenState.Settings)
                    activeIntent.removeExtra("start_screen")
                }
                val openInbox = activeIntent.getBooleanExtra(
                    com.example.data.util.SceneNotificationHelper.EXTRA_OPEN_NOTIFICATIONS_INBOX,
                    false
                )
                val notifId = activeIntent.getStringExtra(com.example.data.util.SceneNotificationHelper.EXTRA_NOTIFICATION_ID)
                val notifSceneId = activeIntent.getStringExtra(com.example.data.util.SceneNotificationHelper.EXTRA_NOTIFICATION_SCENE_ID)
                if (openInbox || !notifId.isNullOrBlank() || !notifSceneId.isNullOrBlank()) {
                    viewModel.handleNotificationIntent(
                        notificationId = notifId,
                        sceneId = notifSceneId,
                        openInbox = openInbox
                    )
                    activeIntent.removeExtra(com.example.data.util.SceneNotificationHelper.EXTRA_OPEN_NOTIFICATIONS_INBOX)
                    activeIntent.removeExtra(com.example.data.util.SceneNotificationHelper.EXTRA_NOTIFICATION_ID)
                    activeIntent.removeExtra(com.example.data.util.SceneNotificationHelper.EXTRA_NOTIFICATION_SCENE_ID)
                }
            }

            // Synchronized reveal choreography: Layer 0 subtly scales from 0.985f -> 1.0f and
            // rises from alpha 0.92f -> 1.0f in lockstep with LoadingScreen's fadeOut + scaleOut(1.04f).
            val revealProgress by animateFloatAsState(
                targetValue = if (isAppResourcesLoading) 0f else 1f,
                animationSpec = tween(durationMillis = 320, easing = AppMotion.SmoothEaseOut),
                label = "startup_shell_reveal"
            )

            GoonyTheme(
                paletteName = settings.currentTheme,
                accentColorHex = settings.accentColorHex,
                betaTestPrivacy = settings.betaTestPrivacy,
                iconStyle = settings.iconStyle
            ) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        // Layer 0: Once backend & security passcode verification are complete (isBackendWarmupReady),
                        // pre-compose the verified destination (AppLockScreen or MainAppShell) UNDERNEATH the
                        // opaque LoadingScreen curtain so all 5 tabs complete layout & GPU draw passes before reveal.
                        // Zero-Leak Security Guarantee: MainAppShell is NEVER composed while isAppLocked is true
                        // or before the security gate finishes.
                        if (isBackendWarmupReady || !isAppResourcesLoading) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .graphicsLayer {
                                        if (revealProgress < 0.999f) {
                                            val s = 0.985f + (0.015f * revealProgress)
                                            scaleX = s
                                            scaleY = s
                                            alpha = 0.92f + (0.08f * revealProgress)
                                        }
                                    }
                            ) {
                                AnimatedContent(
                                    targetState = if (isAppLocked) AppRootState.LOCKED else AppRootState.AUTHENTICATED,
                                    transitionSpec = {
                                        if (initialState == AppRootState.LOCKED && targetState == AppRootState.AUTHENTICATED) {
                                            (fadeIn(animationSpec = tween(320, easing = AppMotion.SmoothEaseOut)) +
                                                scaleIn(initialScale = 0.96f, animationSpec = tween(320, easing = AppMotion.SmoothEaseOut)))
                                                .togetherWith(
                                                    fadeOut(animationSpec = tween(200, easing = FastOutLinearInEasing)) +
                                                        scaleOut(targetScale = 1.04f, animationSpec = tween(200))
                                                )
                                        } else {
                                            fadeIn(animationSpec = tween(240)) togetherWith fadeOut(animationSpec = tween(240))
                                        }
                                    },
                                    label = "RootSecurityTransition"
                                ) { state ->
                                    when (state) {
                                        AppRootState.LOCKED -> {
                                            AppLockScreen(
                                                onUnlock = { pin ->
                                                    viewModel.unlockApp(pin)
                                                }
                                            )
                                        }
                                        AppRootState.AUTHENTICATED -> {
                                            MainAppShell(viewModel = viewModel)
                                        }
                                    }
                                }
                            }
                        }

                        // Layer 1: Opaque LoadingScreen curtain hosting the full-viewport warmup sandbox.
                        // Exits with synchronized fadeOut + subtle zoom-out (1.04f) and immediately unmounts
                        // the warmup sandbox when invisible.
                        AnimatedVisibility(
                            visible = isAppResourcesLoading,
                            enter = fadeIn(animationSpec = tween(160)),
                            exit = fadeOut(animationSpec = tween(320, easing = AppMotion.SmoothEaseOut)) +
                                scaleOut(targetScale = 1.04f, animationSpec = tween(320, easing = AppMotion.SmoothEaseOut))
                        ) {
                            LoadingScreen(
                                progress = startupWarmupState.progress,
                                stageLabel = startupWarmupState.stageLabel,
                                settings = settings,
                                onWarmupProgress = viewModel::updateWarmupProgress,
                                onWarmupComplete = viewModel::markUiEngineWarmupComplete
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Custom Coil Decoder.Factory that intercepts ISOBMFF (HEIF / HEIC / AVIF) streams before
 * Coil's default BitmapFactoryDecoder runs with `inSampleSize > 1`.
 *
 * In Android's Skia (`SkHeifCodec::onGetScaledDimensions`), passing `inSampleSize > 1`
 * invokes `HeifDecoderImpl::getSize()`, which is unimplemented in AOSP's `libheif` and
 * logs `E/HeifDecoderImpl: getSize: not supported!`. By decoding ISOBMFF streams with
 * `inSampleSize = 1` and `inScaled = false` and scaling the resulting Bitmap in Kotlin,
 * `HeifDecoderImpl::getSize()` is never called.
 */
internal class HeifAvifGuardDecoderFactory : coil.decode.Decoder.Factory {
    override fun create(
        result: coil.fetch.SourceResult,
        options: coil.request.Options,
        imageLoader: ImageLoader
    ): coil.decode.Decoder? {
        val mime = result.mimeType?.lowercase().orEmpty()
        val isHeifOrAvifMime = mime.contains("heif") || mime.contains("heic") || mime.contains("avif")
        if (!isHeifOrAvifMime && !isIsoBmffContainer(result.source.source())) {
            return null
        }
        return coil.decode.Decoder {
            val bytes = result.source.source().use { it.readByteArray() }
            val decodeOpts = android.graphics.BitmapFactory.Options().apply {
                inSampleSize = 1
                inScaled = false
                inPreferredConfig = android.graphics.Bitmap.Config.ARGB_8888
            }
            val rawBitmap = android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts)
                ?: android.graphics.Bitmap.createBitmap(1, 1, android.graphics.Bitmap.Config.ARGB_8888)

            coil.decode.DecodeResult(
                drawable = android.graphics.drawable.BitmapDrawable(options.context.resources, rawBitmap),
                isSampled = false
            )
        }
    }

    private fun isIsoBmffContainer(source: okio.BufferedSource): Boolean {
        return try {
            val peek = source.peek()
            if (!peek.request(12)) return false
            val header = peek.readByteArray(12)
            // Bytes 4..7 == 'f', 't', 'y', 'p'
            header[4] == 'f'.code.toByte() &&
                header[5] == 't'.code.toByte() &&
                header[6] == 'y'.code.toByte() &&
                header[7] == 'p'.code.toByte()
        } catch (_: Exception) {
            false
        }
    }
}
