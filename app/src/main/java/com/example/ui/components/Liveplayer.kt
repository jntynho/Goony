package com.example.ui.components

import android.media.AudioManager
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.zIndex
import androidx.core.app.PictureInPictureModeChangedInfo
import androidx.core.util.Consumer
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.example.network.StreamQuality
import com.example.ui.theme.LocalAccentColor
import com.example.ui.theme.LocalVaultPalette
import com.example.ui.theme.icons.AppIconRole
import com.example.ui.theme.icons.appIcon
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Dedicated High-Stability Media3 ExoPlayer Component for Live Streams (HLS / LL-HLS).
 *
 * Features:
 * - Uses the same Media3 ExoPlayer engine & gesture architecture as the main video player.
 * - Top bar cleanly displays ONLY the Model's Username and the Back button in an organized row.
 * - Bottom bar displays the full Video Player timeline scrubber & action controls (LIVE edge jump,
 *   Settings/Quality, External Player, PiP, Fullscreen).
 * - When controls fade out (auto-hide after 4s or single tap), 100% of overlays disappear
 *   leaving a pure, crystal-clear, unobstructed video stream.
 */
@OptIn(UnstableApi::class)
@Composable
fun Liveplayer(
    username: String,
    qualities: List<StreamQuality>,
    defaultHeaders: Map<String, String> = emptyMap(),
    initialPositionMs: Long = 0L,
    exoPlayer: ExoPlayer? = null,
    enableGestures: Boolean = true,
    lockInlinePortrait: Boolean = true,
    onClose: () -> Unit,
    onFullscreen: (currentPositionMs: Long) -> Unit,
    onFullscreenWithMode: ((currentPositionMs: Long, startInLandscape: Boolean) -> Unit)? = null,
    onEnterPip: ((currentPositionMs: Long) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val configuration = LocalConfiguration.current
    val isLandscape = configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE

    val fallbackPlayer = remember(context, exoPlayer == null) {
        if (exoPlayer == null) PlayerFactory.createPlayer(context) else null
    }
    val activeExoPlayer = exoPlayer ?: fallbackPlayer ?: remember(context) { PlayerFactory.createPlayer(context) }
    val playerSession = remember(activeExoPlayer) {
        PlayerSessionTracker.getOrCreate(activeExoPlayer)
    }

    DisposableEffect(fallbackPlayer) {
        onDispose { fallbackPlayer?.release() }
    }

    var activeQualityIndex by remember(qualities, activeExoPlayer) {
        val savedUrl = playerSession.selectedQualityUrl
        val savedIdx = if (!savedUrl.isNullOrBlank()) {
            qualities.indexOfFirst { it.url == savedUrl }
        } else -1
        val defaultIdx = qualities.indexOfFirst { it.isDefault }
        val resolvedIdx = when {
            savedIdx >= 0 -> savedIdx
            defaultIdx >= 0 -> defaultIdx
            else -> 0
        }
        playerSession.selectedQualityUrl = qualities.getOrNull(resolvedIdx)?.url
        mutableIntStateOf(resolvedIdx)
    }
    val primaryQuality = remember(qualities, activeQualityIndex) {
        qualities.getOrNull(activeQualityIndex) ?: qualities.firstOrNull()
    }

    var switchingQualityLabel by remember { mutableStateOf<String?>(null) }

    var showControls by remember { mutableStateOf(true) }
    var isPlaying by remember { mutableStateOf(true) }
    var isBuffering by remember { mutableStateOf(true) }
    var currentPos by remember {
        val existingPos = activeExoPlayer.currentPosition.coerceAtLeast(0L)
        mutableLongStateOf(if (initialPositionMs > 0L) initialPositionMs else existingPos)
    }
    var duration by remember {
        val d = activeExoPlayer.duration
        mutableLongStateOf(if (d > 0L && d != C.TIME_UNSET) d else 0L)
    }
    var bufferedPos by remember {
        mutableLongStateOf(activeExoPlayer.bufferedPosition.coerceAtLeast(0L))
    }
    var isScrubbing by remember { mutableStateOf(false) }

    val coroutineScope = rememberCoroutineScope()
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var errorDetails by remember { mutableStateOf<String?>(null) }
    var lastSeekTime by remember { mutableLongStateOf(0L) }
    var isGestureSeeking by remember { mutableStateOf(false) }

    val audioManager = remember(context) {
        context.getSystemService(android.content.Context.AUDIO_SERVICE) as AudioManager
    }
    val maxAudioVolume = remember(audioManager) {
        audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
    }

    var gestureVolumePercent by remember { mutableStateOf<Int?>(null) }
    var gestureBrightnessPercent by remember { mutableStateOf<Int?>(null) }
    var volumeHideJob by remember { mutableStateOf<Job?>(null) }
    var brightnessHideJob by remember { mutableStateOf<Job?>(null) }

    var isInPipMode by remember {
        mutableStateOf(activity?.isInPictureInPictureMode == true)
    }

    DisposableEffect(activity) {
        val listener = Consumer<PictureInPictureModeChangedInfo> { info ->
            isInPipMode = info.isInPictureInPictureMode
            if (info.isInPictureInPictureMode) {
                showControls = false
            }
        }
        val compAct = activity as? ComponentActivity
        compAct?.addOnPictureInPictureModeChangedListener(listener)
        onDispose {
            compAct?.removeOnPictureInPictureModeChangedListener(listener)
        }
    }

    // Auto-hide controls after 4 seconds of playback inactivity
    LaunchedEffect(showControls, isPlaying, isScrubbing, isGestureSeeking) {
        if (showControls && isPlaying && !isScrubbing && !isGestureSeeking) {
            delay(4000L)
            showControls = false
        }
    }

    var isRealHdrStream by remember { mutableStateOf(false) }

    ManageFullscreenWindowEffects(
        activity = activity,
        isFullscreen = false,
        isRealHdrStream = isRealHdrStream,
        lockInlinePortrait = lockInlinePortrait
    )

    val lifecycleOwner = LocalLifecycleOwner.current
    BindPlayerLifecycle(lifecycleOwner, activeExoPlayer, activity)

    val activeHeaders = remember(primaryQuality, defaultHeaders) {
        val streamHeaders = primaryQuality?.headers ?: emptyMap()
        defaultHeaders + streamHeaders
    }

    var resolvedPlaybackUrl by remember(primaryQuality) {
        val sessionUrl = if (playerSession.lastRawUrl == primaryQuality?.url) playerSession.lastResolvedStreamUrl else null
        mutableStateOf(sessionUrl ?: primaryQuality?.url)
    }
    var resolvedPlaybackHeaders by remember(primaryQuality, defaultHeaders) {
        val sessionHdrs = if (playerSession.lastRawUrl == primaryQuality?.url && playerSession.lastResolvedHeaders.isNotEmpty()) {
            playerSession.lastResolvedHeaders
        } else {
            activeHeaders
        }
        mutableStateOf(sessionHdrs)
    }
    var retryTrigger by remember { mutableIntStateOf(0) }

    BindPlayerStateListener(
        player = activeExoPlayer,
        onStateChanged = { buffering, playing, dur ->
            isBuffering = buffering
            isPlaying = playing
            if (dur > 0) duration = dur
        },
        onFormatChanged = {
            isRealHdrStream = checkIsVideoRealHdr(activeExoPlayer)
        },
        onError = { errTitle, details ->
            isBuffering = false
            if (activeQualityIndex < qualities.lastIndex &&
                (errTitle.contains("Codec", ignoreCase = true) ||
                    errTitle.contains("Decoder", ignoreCase = true) ||
                    errTitle.contains("Limits", ignoreCase = true) ||
                    errTitle.contains("Unsupported", ignoreCase = true))
            ) {
                val nextIdx = activeQualityIndex + 1
                val nextQuality = qualities[nextIdx]
                val currentQualityLabel = qualities.getOrNull(activeQualityIndex)?.quality ?: "Stream"
                Toast.makeText(
                    context,
                    "$currentQualityLabel exceeds hardware, trying ${nextQuality.quality}...",
                    Toast.LENGTH_SHORT
                ).show()
                activeQualityIndex = nextIdx
            } else {
                errorMessage = errTitle
                errorDetails = details
            }
        },
        onClearError = {
            errorMessage = null
            errorDetails = null
        }
    )

    TrackPlayerPositions(
        player = activeExoPlayer,
        showControls = showControls,
        isScrubbing = isScrubbing,
        isGestureSeeking = isGestureSeeking,
        lastSeekTime = lastSeekTime,
        primaryQuality = primaryQuality,
        onTick = { dur, buf, pos ->
            if (dur > 0) duration = dur
            bufferedPos = buf
            if (pos >= 0) currentPos = pos
        }
    )

    PreparePlayerMediaSource(
        context = context,
        player = activeExoPlayer,
        primaryQuality = primaryQuality,
        subtitles = emptyList(),
        activeHeaders = activeHeaders,
        initialPositionMs = initialPositionMs,
        retryTrigger = retryTrigger,
        episodeHint = username,
        onStreamResolved = { url, hdrs ->
            resolvedPlaybackUrl = url
            resolvedPlaybackHeaders = hdrs
        },
        onBufferingChanged = { isBuffering = it },
        onDurationChanged = { duration = it },
        onPositionChanged = { currentPos = it },
        onError = { errTitle, details ->
            isBuffering = false
            errorMessage = errTitle
            errorDetails = details
        },
        onClearError = {
            errorMessage = null
            errorDetails = null
        }
    )

    val playerGesturesModifier = Modifier.playerTouchGestures(
        duration = duration,
        enableGestures = enableGestures,
        currentPositionProvider = { activeExoPlayer.currentPosition },
        audioManager = audioManager,
        maxAudioVolume = maxAudioVolume,
        activity = activity,
        isScrubbing = isScrubbing,
        onGestureSeekingChanged = { seeking ->
            isGestureSeeking = seeking
            activeExoPlayer.setSeekParameters(if (seeking) SeekParameters.CLOSEST_SYNC else SeekParameters.EXACT)
        },
        onSeekLive = { target ->
            currentPos = target
            lastSeekTime = System.currentTimeMillis()
        },
        onSeekFinal = { target ->
            currentPos = target
            lastSeekTime = System.currentTimeMillis()
            isBuffering = true
            activeExoPlayer.setSeekParameters(SeekParameters.EXACT)
            activeExoPlayer.seekTo(target)
        },
        onVolumeChanged = { percent ->
            if (percent != null) {
                volumeHideJob?.cancel()
                gestureVolumePercent = percent
            } else {
                volumeHideJob?.cancel()
                volumeHideJob = coroutineScope.launch {
                    delay(800)
                    gestureVolumePercent = null
                }
            }
        },
        onBrightnessChanged = { percent ->
            if (percent != null) {
                brightnessHideJob?.cancel()
                gestureBrightnessPercent = percent
            } else {
                brightnessHideJob?.cancel()
                brightnessHideJob = coroutineScope.launch {
                    delay(800)
                    gestureBrightnessPercent = null
                }
            }
        },
        onDoubleTap = { isForward ->
            if (isForward) {
                val target = (activeExoPlayer.currentPosition + 10000).coerceAtMost(duration).coerceAtLeast(0L)
                isBuffering = true
                activeExoPlayer.seekTo(target)
                currentPos = target
            } else {
                val target = (activeExoPlayer.currentPosition - 10000).coerceAtLeast(0L)
                isBuffering = true
                activeExoPlayer.seekTo(target)
                currentPos = target
            }
            lastSeekTime = System.currentTimeMillis()
        },
        onSingleTap = {
            showControls = !showControls
        }
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            .then(playerGesturesModifier)
            .testTag("live_video_player")
    ) {
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    player = activeExoPlayer
                    useController = false
                    keepScreenOn = true
                    resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                    layoutParams = FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                }
            },
            update = { playerView ->
                if (playerView.player != activeExoPlayer) {
                    playerView.player = activeExoPlayer
                }
                playerView.keepScreenOn = true
            },
            onRelease = { playerView ->
                playerView.player = null
            },
            onReset = { playerView ->
                playerView.player = null
            },
            modifier = Modifier.fillMaxSize()
        )

        // Buffering Animation
        if (isBuffering && errorMessage == null) {
            AppLottieLoadingAnimation(
                modifier = Modifier
                    .size(70.dp)
                    .align(Alignment.Center)
            )
        }

        // Error Dialog
        if (errorMessage != null && !isInPipMode) {
            PlayerErrorDialog(
                errorMessage = errorMessage ?: "Live Stream Error",
                errorDetails = errorDetails,
                onRetry = {
                    errorMessage = null
                    errorDetails = null
                    isBuffering = true
                    com.example.network.debrid.DebridManager.invalidateCache(primaryQuality?.url)
                    com.example.network.debrid.DebridManager.invalidateCache(resolvedPlaybackUrl)
                    PlayerSessionTracker.clearSession(activeExoPlayer)
                    retryTrigger++
                },
                onOpenExternal = {
                    openExternalVideoPlayer(
                        context,
                        resolvedPlaybackUrl ?: primaryQuality?.url,
                        username,
                        resolvedPlaybackHeaders
                    )
                }
            )
        }

        // Side Indicators (Volume & Brightness)
        val volumePercent = gestureVolumePercent ?: 0
        VerticalSideBarIndicator(
            visible = gestureVolumePercent != null,
            percent = volumePercent,
            icon = appIcon(if (volumePercent == 0) AppIconRole.VOLUME_MUTE else AppIconRole.VOLUME_UP),
            barHeight = 110.dp,
            sidePadding = 16.dp,
            modifier = Modifier.align(Alignment.CenterStart)
        )

        VerticalSideBarIndicator(
            visible = gestureBrightnessPercent != null,
            percent = gestureBrightnessPercent ?: 0,
            icon = appIcon(AppIconRole.BRIGHTNESS),
            barHeight = 110.dp,
            sidePadding = 16.dp,
            modifier = Modifier.align(Alignment.CenterEnd)
        )

        // Switching Quality Notification Pill
        androidx.compose.animation.AnimatedVisibility(
            visible = switchingQualityLabel != null && !isInPipMode,
            enter = fadeIn(tween(150)) + slideInVertically(tween(150)) { -it },
            exit = fadeOut(tween(200)) + slideOutVertically(tween(200)) { -it },
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 12.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = Color(0xFF0F172A).copy(alpha = 0.90f),
                border = BorderStroke(1.dp, Color(0xFF38BDF8).copy(alpha = 0.7f)),
                shadowElevation = 8.dp
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                ) {
                    AppLottieLoadingAnimation(modifier = Modifier.size(16.dp))
                    Text(
                        text = "Switching to ${switchingQualityLabel ?: ""}...",
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        // Dedicated Live Controls Overlay (Top: Username + Back Button ONLY | Bottom: Full Video Player Bar)
        LivePlayerControlsOverlay(
            visible = showControls && errorMessage == null && !isInPipMode,
            username = username,
            isPlaying = isPlaying,
            currentPos = currentPos,
            bufferedPos = bufferedPos,
            duration = duration,
            isBuffering = isBuffering,
            qualities = qualities,
            selectedQualityIndex = activeQualityIndex,
            onSelectQuality = { newIndex ->
                if (newIndex in qualities.indices && newIndex != activeQualityIndex) {
                    val targetQuality = qualities[newIndex]
                    val targetLabel = formatQualityDisplayLabel(targetQuality.quality)
                    switchingQualityLabel = targetLabel
                    coroutineScope.launch {
                        delay(2200)
                        if (switchingQualityLabel == targetLabel) {
                            switchingQualityLabel = null
                        }
                    }
                    playerSession.selectedQualityUrl = targetQuality.url
                    activeQualityIndex = newIndex
                }
            },
            onBack = onClose,
            onRewind10s = {
                if (duration > 0 && duration != C.TIME_UNSET) {
                    val target = (activeExoPlayer.currentPosition - 10000).coerceAtLeast(0L)
                    isBuffering = true
                    activeExoPlayer.seekTo(target)
                    currentPos = target
                } else {
                    activeExoPlayer.seekBack()
                }
                lastSeekTime = System.currentTimeMillis()
            },
            onTogglePlayPause = {
                if (activeExoPlayer.isPlaying) {
                    activeExoPlayer.pause()
                    isPlaying = false
                    isBuffering = false
                } else {
                    if (activeExoPlayer.playbackState == androidx.media3.common.Player.STATE_ENDED) {
                        activeExoPlayer.seekToDefaultPosition()
                    }
                    activeExoPlayer.play()
                    isPlaying = true
                    if (activeExoPlayer.playbackState != androidx.media3.common.Player.STATE_READY) {
                        isBuffering = true
                    }
                }
            },
            onForward10s = {
                if (duration > 0 && duration != C.TIME_UNSET) {
                    val target = (activeExoPlayer.currentPosition + 10000).coerceAtMost(duration).coerceAtLeast(0L)
                    isBuffering = true
                    activeExoPlayer.seekTo(target)
                    currentPos = target
                } else {
                    activeExoPlayer.seekForward()
                }
                lastSeekTime = System.currentTimeMillis()
            },
            onEnterPip = {
                triggerPipMode(
                    context = context,
                    activity = activity,
                    player = activeExoPlayer,
                    currentPos = currentPos,
                    onCustomPip = onEnterPip,
                    onBeforeEnter = { showControls = false }
                )
            },
            onOpenExternal = {
                openExternalVideoPlayer(
                    context,
                    resolvedPlaybackUrl ?: primaryQuality?.url,
                    username,
                    resolvedPlaybackHeaders
                )
            },
            onToggleFullscreen = {
                if (onFullscreenWithMode != null) {
                    onFullscreenWithMode(currentPos, true)
                } else {
                    onFullscreen(currentPos)
                }
            },
            onScrubbingChanged = { scrubbing ->
                isScrubbing = scrubbing
                activeExoPlayer.setSeekParameters(if (scrubbing) SeekParameters.CLOSEST_SYNC else SeekParameters.EXACT)
            },
            onSeekLive = { target ->
                currentPos = target
                lastSeekTime = System.currentTimeMillis()
            },
            onSeekFinal = { target ->
                currentPos = target
                lastSeekTime = System.currentTimeMillis()
                isBuffering = true
                activeExoPlayer.setSeekParameters(SeekParameters.EXACT)
                activeExoPlayer.seekTo(target)
            },
            onJumpToLive = {
                lastSeekTime = System.currentTimeMillis()
                isBuffering = true
                activeExoPlayer.seekToDefaultPosition()
                activeExoPlayer.play()
            }
        )
    }
}

private enum class LivePlayerPanelMenu {
    MAIN,
    QUALITY
}

private fun liveQualityTierRank(label: String): Int = when (label) {
    "VR 360" -> 2880
    "2160p" -> 2160
    "1440p" -> 1440
    "1080p 48fps" -> 1085
    "1080p" -> 1080
    "720p" -> 720
    else -> 0
}

@Composable
private fun LivePlayerControlsOverlay(
    visible: Boolean,
    username: String,
    isPlaying: Boolean,
    currentPos: Long,
    bufferedPos: Long,
    duration: Long,
    isBuffering: Boolean,
    qualities: List<StreamQuality>,
    selectedQualityIndex: Int,
    onSelectQuality: (Int) -> Unit,
    onBack: () -> Unit,
    onRewind10s: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onForward10s: () -> Unit,
    onEnterPip: () -> Unit,
    onOpenExternal: () -> Unit,
    onToggleFullscreen: () -> Unit,
    onScrubbingChanged: (Boolean) -> Unit,
    onSeekLive: (targetMs: Long) -> Unit,
    onSeekFinal: (targetMs: Long) -> Unit,
    onJumpToLive: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalVaultPalette.current
    val accent = LocalAccentColor.current
    val isLight = palette.name.equals("light", ignoreCase = true)

    var showSettingsPanel by remember { mutableStateOf(false) }
    var currentPanelMenu by remember { mutableStateOf(LivePlayerPanelMenu.MAIN) }

    BackHandler(enabled = showSettingsPanel) {
        if (currentPanelMenu != LivePlayerPanelMenu.MAIN) {
            currentPanelMenu = LivePlayerPanelMenu.MAIN
        } else {
            showSettingsPanel = false
        }
    }

    val cleanQualities = remember(qualities, selectedQualityIndex) {
        val rawList = if (qualities.isNotEmpty()) qualities else listOf(StreamQuality(quality = "1080p", url = ""))
        val validPairs = rawList.mapIndexedNotNull { idx, q ->
            val label = resolveAllowedQualityLabel(q.quality, q.url)
            if (label != null) idx to label else null
        }.ifEmpty {
            val fallbackIdx = selectedQualityIndex.coerceIn(0, rawList.lastIndex)
            listOf(fallbackIdx to "1080p")
        }

        validPairs
            .groupBy { it.second }
            .map { (label, group) ->
                val chosenIdx = group.firstOrNull { it.first == selectedQualityIndex }?.first
                    ?: group.first().first
                chosenIdx to label
            }
            .sortedByDescending { liveQualityTierRank(it.second) }
    }

    androidx.compose.animation.AnimatedVisibility(
        visible = visible || showSettingsPanel,
        enter = fadeIn(tween(180)),
        exit = fadeOut(tween(180)),
        modifier = modifier.fillMaxSize()
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(
                            Color.Black.copy(alpha = 0.72f),
                            Color.Transparent,
                            Color.Black.copy(alpha = 0.85f)
                        )
                    )
                )
        ) {
            if (showSettingsPanel) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .zIndex(15f)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {
                            showSettingsPanel = false
                        }
                )
            }

            // -----------------------------------------------------------------
            // TOP LEVEL: ONLY Back Arrow Button on the Left (no username)
            // -----------------------------------------------------------------
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp)
                    .align(Alignment.TopStart),
                contentAlignment = Alignment.CenterStart
            ) {
                LiveShadowedBackArrowButton(
                    onClick = onBack,
                    testTag = "chaturbate_live_room_back_button"
                )
            }

            // -----------------------------------------------------------------
            // CENTER CONTROLS: 10s Rewind, Play/Pause, 10s Forward
            // -----------------------------------------------------------------
            androidx.compose.animation.AnimatedVisibility(
                visible = !isBuffering,
                enter = fadeIn(tween(200)),
                exit = fadeOut(tween(150)),
                modifier = Modifier.align(Alignment.Center)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(18.dp)
                ) {
                    IconButton(
                        onClick = onRewind10s,
                        modifier = Modifier.size(42.dp)
                    ) {
                        Icon(
                            imageVector = appIcon(AppIconRole.REWIND_10),
                            contentDescription = "Rewind 10s",
                            tint = Color.White,
                            modifier = Modifier.size(28.dp)
                        )
                    }

                    IconButton(
                        onClick = onTogglePlayPause,
                        modifier = Modifier
                            .size(42.dp)
                            .testTag("inline_play_pause_button")
                    ) {
                        Icon(
                            imageVector = appIcon(
                                role = if (isPlaying) AppIconRole.PAUSE else AppIconRole.PLAY,
                                isActive = false
                            ),
                            contentDescription = if (isPlaying) "Pause" else "Play",
                            tint = Color.White,
                            modifier = Modifier.size(30.dp)
                        )
                    }

                    IconButton(
                        onClick = onForward10s,
                        modifier = Modifier.size(42.dp)
                    ) {
                        Icon(
                            imageVector = appIcon(AppIconRole.FORWARD_10),
                            contentDescription = "Forward 10s",
                            tint = Color.White,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                }
            }

            // -----------------------------------------------------------------
            // BOTTOM VIDEO PLAYER BAR: Scrubber + Actions
            // -----------------------------------------------------------------
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp)
                    .align(Alignment.BottomCenter)
            ) {
                PlayerTimelineScrubber(
                    currentPos = currentPos,
                    bufferedPos = bufferedPos,
                    duration = duration,
                    isFullscreen = false,
                    onScrubbingChanged = onScrubbingChanged,
                    onSeekLive = onSeekLive,
                    onSeekFinal = onSeekFinal,
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(2.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Left: Duration / Seek to Live Edge
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = formatPlayerDuration(currentPos),
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.clickable { onJumpToLive() }
                        )
                    }

                    // Right: Standard Video Player Bar Actions (Settings -> External -> PiP -> Fullscreen)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        LiveOverlayActionButton(
                            onClick = {
                                if (!showSettingsPanel) {
                                    currentPanelMenu = LivePlayerPanelMenu.MAIN
                                }
                                showSettingsPanel = !showSettingsPanel
                            },
                            iconRole = AppIconRole.SETTINGS,
                            contentDescription = "Settings",
                            testTag = "settings_inline_button"
                        )

                        LiveOverlayActionButton(
                            onClick = onOpenExternal,
                            iconRole = AppIconRole.EXTERNAL_PLAYER,
                            contentDescription = "Open External",
                            testTag = "external_player_inline_button"
                        )

                        LiveOverlayActionButton(
                            onClick = onEnterPip,
                            iconRole = AppIconRole.PIP,
                            contentDescription = "Picture in Picture",
                            testTag = "popup_inline_button"
                        )

                        LiveOverlayActionButton(
                            onClick = onToggleFullscreen,
                            iconRole = AppIconRole.FULLSCREEN,
                            contentDescription = "Fullscreen Mode",
                            testTag = "chaturbate_live_room_fullscreen_button"
                        )
                    }
                }
            }

            // Left Slide Panel for Stream Quality Selection
            androidx.compose.animation.AnimatedVisibility(
                visible = showSettingsPanel,
                enter = slideInHorizontally(
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioLowBouncy,
                        stiffness = Spring.StiffnessMediumLow
                    )
                ) { -it } + fadeIn(tween(180)),
                exit = slideOutHorizontally(
                    animationSpec = tween(180, easing = FastOutLinearInEasing)
                ) { -it } + fadeOut(tween(140)),
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .zIndex(20f)
            ) {
                val fixedPanelWidth = 220.dp
                val panelBgColor = palette.bg
                val itemSurfaceColor = if (isLight) {
                    palette.textPrimary.copy(alpha = 0.06f)
                } else {
                    palette.cardBg.copy(alpha = 0.75f)
                }
                val itemSubtleSurfaceColor = if (isLight) {
                    palette.textPrimary.copy(alpha = 0.05f)
                } else {
                    palette.cardBg.copy(alpha = 0.55f)
                }

                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .width(fixedPanelWidth)
                        .drawBehind {
                            val bleedPx = 72.dp.toPx()
                            drawRect(
                                color = panelBgColor,
                                topLeft = Offset(-bleedPx, 0f),
                                size = Size(bleedPx + 4.dp.toPx(), size.height)
                            )
                        }
                ) {
                    Surface(
                        shape = RoundedCornerShape(topEnd = 16.dp, bottomEnd = 16.dp),
                        color = panelBgColor,
                        shadowElevation = 16.dp,
                        modifier = Modifier.fillMaxSize()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 12.dp, vertical = 14.dp)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            AnimatedContent(
                                targetState = currentPanelMenu,
                                transitionSpec = {
                                    val isForward = targetState != LivePlayerPanelMenu.MAIN
                                    (slideInHorizontally(
                                        animationSpec = tween(220, easing = FastOutSlowInEasing)
                                    ) { if (isForward) it / 6 else -it / 6 } + fadeIn(
                                        animationSpec = tween(200, easing = FastOutSlowInEasing)
                                    )).togetherWith(
                                        slideOutHorizontally(
                                            animationSpec = tween(160, easing = FastOutSlowInEasing)
                                        ) { if (isForward) -it / 6 else it / 6 } + fadeOut(
                                            animationSpec = tween(140, easing = FastOutSlowInEasing)
                                        )
                                    ).using(SizeTransform(clip = false))
                                },
                                label = "LiveSettingsSlidePanelContent"
                            ) { menu ->
                                when (menu) {
                                    LivePlayerPanelMenu.MAIN -> {
                                        Column(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clip(CircleShape)
                                                    .background(itemSurfaceColor)
                                                    .clickable {
                                                        currentPanelMenu = LivePlayerPanelMenu.QUALITY
                                                    }
                                                    .padding(horizontal = 14.dp, vertical = 11.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.SpaceBetween
                                            ) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = appIcon(AppIconRole.SETTINGS_DISPLAY),
                                                        contentDescription = null,
                                                        tint = accent,
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                    Text(
                                                        text = "Quality",
                                                        color = palette.textPrimary,
                                                        fontSize = 13.sp,
                                                        fontWeight = FontWeight.SemiBold
                                                    )
                                                }

                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                ) {
                                                    val currentLabel = cleanQualities.find { it.first == selectedQualityIndex }?.second
                                                        ?: cleanQualities.firstOrNull()?.second
                                                        ?: "1080p"
                                                    Text(
                                                        text = currentLabel,
                                                        color = accent,
                                                        fontSize = 11.5.sp,
                                                        fontWeight = FontWeight.SemiBold
                                                    )

                                                    Icon(
                                                        imageVector = appIcon(AppIconRole.CHEVRON_FORWARD),
                                                        contentDescription = "Open Quality Options",
                                                        tint = palette.textSecondary,
                                                        modifier = Modifier.size(13.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    LivePlayerPanelMenu.QUALITY -> {
                                        Column(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clip(CircleShape)
                                                    .clickable { currentPanelMenu = LivePlayerPanelMenu.MAIN }
                                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                Icon(
                                                    imageVector = appIcon(AppIconRole.BACK),
                                                    contentDescription = "Back",
                                                    tint = palette.textPrimary,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                                Text(
                                                    text = "Quality",
                                                    color = palette.textPrimary,
                                                    fontSize = 13.sp,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }

                                            Column(
                                                modifier = Modifier.fillMaxWidth(),
                                                verticalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                cleanQualities.forEach { (originalIdx, label) ->
                                                    val isSelected = originalIdx == selectedQualityIndex
                                                    val rowBg by animateColorAsState(
                                                        targetValue = if (isSelected) accent.copy(alpha = if (isLight) 0.16f else 0.22f) else itemSubtleSurfaceColor,
                                                        animationSpec = tween(180, easing = FastOutSlowInEasing),
                                                        label = "live_quality_row_bg"
                                                    )
                                                    val rowTextColor by animateColorAsState(
                                                        targetValue = if (isSelected) accent else palette.textPrimary,
                                                        animationSpec = tween(180, easing = FastOutSlowInEasing),
                                                        label = "live_quality_row_text"
                                                    )
                                                    Row(
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .clip(CircleShape)
                                                            .background(rowBg)
                                                            .clickable {
                                                                onSelectQuality(originalIdx)
                                                                showSettingsPanel = false
                                                            }
                                                            .padding(horizontal = 16.dp, vertical = 9.dp),
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.SpaceBetween
                                                    ) {
                                                        Text(
                                                            text = label,
                                                            color = rowTextColor,
                                                            fontSize = 12.sp,
                                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                                                        )

                                                        if (isSelected) {
                                                            Icon(
                                                                imageVector = appIcon(AppIconRole.CHECK_BOX, isActive = true),
                                                                contentDescription = "Selected",
                                                                tint = accent,
                                                                modifier = Modifier.size(18.dp)
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LiveShadowedBackArrowButton(
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    val iconSize = 20.dp

    Box(
        modifier = modifier
            .size(36.dp)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
            .testTag(testTag),
        contentAlignment = Alignment.CenterStart
    ) {
        Box(contentAlignment = Alignment.Center) {
            val backIcon = appIcon(AppIconRole.BACK)
            Icon(
                imageVector = backIcon,
                contentDescription = null,
                tint = Color.Black.copy(alpha = 0.65f),
                modifier = Modifier
                    .size(iconSize)
                    .offset(x = 0.5.dp, y = 1.5.dp)
                    .blur(radius = 2.5.dp, edgeTreatment = BlurredEdgeTreatment.Unbounded)
            )
            Icon(
                imageVector = backIcon,
                contentDescription = "Back",
                tint = Color.White,
                modifier = Modifier.size(iconSize)
            )
        }
    }
}

private fun livePlayerOpticalScale(role: AppIconRole): Float = when (role) {
    AppIconRole.PIP,
    AppIconRole.EXTERNAL_PLAYER,
    AppIconRole.FULLSCREEN_EXIT -> 0.94f
    else -> 1.0f
}

@Composable
private fun LiveOverlayActionButton(
    onClick: () -> Unit,
    iconRole: AppIconRole,
    contentDescription: String,
    testTag: String,
    modifier: Modifier = Modifier
) {
    val opticalIconSize = 18.dp * livePlayerOpticalScale(iconRole)
    CompositionLocalProvider(LocalContentColor provides Color.White) {
        Box(
            modifier = modifier
                .size(30.dp)
                .clip(CircleShape)
                .clickable(onClick = onClick)
                .testTag(testTag),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = appIcon(iconRole, isActive = false),
                contentDescription = contentDescription,
                tint = Color.White,
                modifier = Modifier.size(opticalIconSize)
            )
        }
    }
}
