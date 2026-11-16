package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.network.ChaturbateRoomItem
import com.example.ui.MainViewModel
import com.example.ui.components.AppLottieLoadingAnimation
import com.example.ui.components.Liveplayer
import com.example.ui.components.ShimmerBrush
import com.example.ui.components.vaultTopGlow
import com.example.ui.theme.LocalAccentColor
import com.example.ui.theme.LocalBetaTestPrivacy
import com.example.ui.theme.LocalVaultPalette
import com.example.ui.theme.VaultPalette
import com.example.ui.theme.icons.AppIconRole
import com.example.ui.theme.icons.appIcon
import com.example.ui.theme.privacyImageBlur
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.util.Locale
import java.util.UUID

private enum class ChaturbateLiveRoomTab {
    CHAT,
    MORE_ROOMS
}

private enum class RoomsFilterOption(val label: String) {
    ALL("All"),
    TRENDING("Trending"),
    TOP_VIEWERS("Top Viewers"),
    NEW_ROOMS("New")
}

private data class ChatLiveComment(
    val id: String = UUID.randomUUID().toString(),
    val username: String,
    val text: String,
    val isBroadcaster: Boolean = false,
    val isModerator: Boolean = false
)

@Composable
fun ChaturbateLiveRoomView(
    initialRoom: ChaturbateRoomItem,
    allRooms: List<ChaturbateRoomItem>,
    savedUsernames: Set<String>,
    viewModel: MainViewModel,
    onBack: () -> Unit,
    onToggleSave: (ChaturbateRoomItem) -> Unit,
    onTagClick: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val palette = LocalVaultPalette.current
    val accent = LocalAccentColor.current
    val haptic = LocalHapticFeedback.current
    val isBetaTest = LocalBetaTestPrivacy.current
    val isLight = palette.name.equals("light", ignoreCase = true)

    var currentRoom by remember { mutableStateOf(initialRoom) }
    val cardId = remember(currentRoom.username) { "chaturbate_live_room_${currentRoom.username}" }

    val activeInlineVideo by viewModel.activeInlineVideo.collectAsStateWithLifecycle()
    val resolvingCardId by viewModel.resolvingCardId.collectAsStateWithLifecycle()
    val resolvingStatus by viewModel.resolvingVideoStatus.collectAsStateWithLifecycle()
    val videoResolutionError by viewModel.videoResolutionError.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()

    val isCardInlinePlaying = activeInlineVideo?.cardId == cardId
    val isCardResolving = resolvingCardId == cardId
    val isSaved = savedUsernames.contains(currentRoom.username.lowercase(Locale.US))

    var selectedTab by remember { mutableStateOf(ChaturbateLiveRoomTab.CHAT) }
    var showProfileSheet by remember(currentRoom.username) { mutableStateOf(false) }

    // Start video playback when currentRoom changes
    LaunchedEffect(currentRoom.username) {
        viewModel.playChaturbateRoom(
            room = currentRoom,
            cardId = cardId,
            startInFullscreen = false
        )
    }

    // Stop playback when leaving this screen
    DisposableEffect(currentRoom.username) {
        onDispose {
            viewModel.closeInlineVideo(cardId)
        }
    }

    BackHandler {
        viewModel.closeInlineVideo(cardId)
        onBack()
    }

    // Resolve broadcaster avatar (OnlyFans / Instagram / cached file / live snapshot fallback)
    val resolvedAvatarUri = remember(currentRoom.username, currentRoom.avatarUrl, currentRoom.imageUrl) {
        val avatarsDir = File(context.filesDir, "chaturbate_avatars")
        val safeName = currentRoom.username.trim().removePrefix("@").trim('/').lowercase(Locale.US).replace(Regex("[^a-zA-Z0-9_-]"), "_")
        val localFile = File(avatarsDir, "cb_avatar_$safeName.jpg")
        when {
            localFile.exists() && localFile.length() > 1200L -> Uri.fromFile(localFile).toString()
            currentRoom.avatarUrl.isNotBlank() -> currentRoom.avatarUrl
            else -> currentRoom.imageUrl
        }
    }

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .testTag("chaturbate_live_room_view"),
        containerColor = palette.bg,
        contentWindowInsets = WindowInsets.statusBars
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            // -------------------------------------------------------------
            // 1. TOP 16:9 LIVE STREAM VIDEO CONTAINER (Liveplayer)
            // -------------------------------------------------------------
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .background(Color.Black)
                    .clipToBounds()
            ) {
                // Background cover with blur while resolving or error
                if (!isCardInlinePlaying || activeInlineVideo == null) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        if (currentRoom.imageUrl.isNotBlank()) {
                            AsyncImage(
                                model = ImageRequest.Builder(context)
                                    .data(currentRoom.imageUrl)
                                    .crossfade(true)
                                    .build(),
                                contentDescription = currentRoom.username,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .blur(20.dp, edgeTreatment = BlurredEdgeTreatment.Rectangle)
                                    .privacyImageBlur(isBetaTest)
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(
                                        Brush.verticalGradient(
                                            listOf(
                                                Color.Black.copy(alpha = 0.55f),
                                                Color.Black.copy(alpha = 0.82f)
                                            )
                                        )
                                    )
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(palette.surface)
                            )
                        }

                        // Resolving / Loading State
                        if (isCardResolving && resolvingStatus != null) {
                            Column(
                                modifier = Modifier
                                    .align(Alignment.Center)
                                    .padding(horizontal = 24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                AppLottieLoadingAnimation(
                                    modifier = Modifier.size(70.dp)
                                )
                                Text(
                                    text = resolvingStatus ?: "Connecting to live stream...",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = Color.White,
                                    fontWeight = FontWeight.SemiBold,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }

                        // Error State
                        if (videoResolutionError != null && !isCardResolving) {
                            Column(
                                modifier = Modifier
                                    .align(Alignment.Center)
                                    .padding(horizontal = 24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = appIcon(AppIconRole.ERROR),
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(38.dp)
                                )
                                Text(
                                    text = videoResolutionError ?: "Stream connection error",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color.White.copy(alpha = 0.9f),
                                    textAlign = TextAlign.Center,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Button(
                                    onClick = {
                                        viewModel.playChaturbateRoom(
                                            room = currentRoom,
                                            cardId = cardId,
                                            startInFullscreen = false
                                        )
                                    },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = accent,
                                        contentColor = Color.White
                                    ),
                                    shape = RoundedCornerShape(10.dp),
                                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 6.dp)
                                ) {
                                    Icon(
                                        imageVector = appIcon(AppIconRole.REFRESH),
                                        contentDescription = null,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Retry", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }

                        // Clean Top Bar while resolving or in error state: ONLY Back Arrow on the Left
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp)
                                .align(Alignment.TopStart),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null
                                    ) {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        viewModel.closeInlineVideo(cardId)
                                        onBack()
                                    }
                                    .testTag("chaturbate_live_room_back_button"),
                                contentAlignment = Alignment.CenterStart
                            ) {
                                Icon(
                                    imageVector = appIcon(AppIconRole.BACK),
                                    contentDescription = "Back",
                                    tint = Color.White,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }

                // Dedicated Live Stream Video Player (Liveplayer)
                val currentPlayback = activeInlineVideo
                if (isCardInlinePlaying && currentPlayback != null) {
                    val exoPlayer = viewModel.sharedPlayerManager.getPlayer()
                    Liveplayer(
                        username = currentRoom.username,
                        qualities = currentPlayback.qualities,
                        defaultHeaders = currentPlayback.headers,
                        initialPositionMs = currentPlayback.initialPositionMs,
                        exoPlayer = exoPlayer,
                        enableGestures = settings.enableVideoPlayerGestures,
                        lockInlinePortrait = settings.lockInlinePlayerPortrait,
                        onClose = {
                            viewModel.closeInlineVideo(cardId)
                            onBack()
                        },
                        onFullscreen = { currentPos ->
                            viewModel.openFullscreenFromInline(cardId, currentPos, startInLandscape = true)
                        },
                        onFullscreenWithMode = { currentPos, startInLandscape ->
                            viewModel.openFullscreenFromInline(cardId, currentPos, startInLandscape = startInLandscape)
                        },
                        onEnterPip = { currentPos ->
                            viewModel.enterPipFromInline(cardId, currentPos)
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }

            // -------------------------------------------------------------
            // 2. BROADCASTER METADATA & SAVE HEADER (Unified LinkCard + SavedModelCard style)
            // -------------------------------------------------------------
            LiveBroadcasterMetadataBar(
                room = currentRoom,
                avatarUri = resolvedAvatarUri,
                isSaved = isSaved,
                isLight = isLight,
                isBetaTest = isBetaTest,
                palette = palette,
                accent = accent,
                onToggleSave = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onToggleSave(currentRoom)
                },
                onProfileClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    showProfileSheet = true
                }
            )

            // -------------------------------------------------------------
            // 3. UNIFIED TAB SWITCHER ROW (Identical to SavedCreatorsScreen / ChaturbateSavedModelsView)
            // -------------------------------------------------------------
            val moreRoomsCount = remember(allRooms, currentRoom.username) {
                allRooms.count { it.username != currentRoom.username }
            }

            val indicatorBias by animateFloatAsState(
                targetValue = when (selectedTab) {
                    ChaturbateLiveRoomTab.CHAT -> -1f
                    ChaturbateLiveRoomTab.MORE_ROOMS -> 1f
                },
                animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing),
                label = "cb_live_room_tab_indicator_bias"
            )

            val chatTabColor by animateColorAsState(
                targetValue = if (selectedTab == ChaturbateLiveRoomTab.CHAT) accent else palette.textSecondary,
                animationSpec = tween(durationMillis = 180),
                label = "cb_live_chat_tab_color"
            )
            val moreRoomsTabColor by animateColorAsState(
                targetValue = if (selectedTab == ChaturbateLiveRoomTab.MORE_ROOMS) accent else palette.textSecondary,
                animationSpec = tween(durationMillis = 180),
                label = "cb_more_rooms_tab_color"
            )

            Surface(
                color = palette.surface,
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(46.dp)
                ) {
                    Row(modifier = Modifier.fillMaxSize()) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        selectedTab = ChaturbateLiveRoomTab.CHAT
                                    }
                                )
                                .testTag("chaturbate_tab_chat"),
                            contentAlignment = Alignment.Center
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = appIcon(AppIconRole.CHAT, isActive = selectedTab == ChaturbateLiveRoomTab.CHAT),
                                    contentDescription = null,
                                    tint = chatTabColor,
                                    modifier = Modifier.size(15.dp)
                                )
                                Text(
                                    text = "Chat",
                                    fontWeight = if (selectedTab == ChaturbateLiveRoomTab.CHAT) FontWeight.Bold else FontWeight.SemiBold,
                                    color = chatTabColor,
                                    fontSize = 14.sp
                                )
                            }
                        }

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        selectedTab = ChaturbateLiveRoomTab.MORE_ROOMS
                                    }
                                )
                                .testTag("chaturbate_tab_more_rooms"),
                            contentAlignment = Alignment.Center
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = appIcon(AppIconRole.ROOM_GRID, isActive = selectedTab == ChaturbateLiveRoomTab.MORE_ROOMS),
                                    contentDescription = null,
                                    tint = moreRoomsTabColor,
                                    modifier = Modifier.size(15.dp)
                                )
                                Text(
                                    text = if (moreRoomsCount > 0) "More Rooms ($moreRoomsCount)" else "More Rooms",
                                    fontWeight = if (selectedTab == ChaturbateLiveRoomTab.MORE_ROOMS) FontWeight.Bold else FontWeight.SemiBold,
                                    color = moreRoomsTabColor,
                                    fontSize = 14.sp
                                )
                            }
                        }
                    }

                    // Bottom border line + Animated Sliding Accent Indicator
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(1.dp)
                            .align(Alignment.BottomCenter)
                            .background(palette.border.copy(alpha = 0.45f))
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            .align(Alignment.BottomCenter)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(0.5f)
                                .fillMaxHeight()
                                .align(BiasAlignment(indicatorBias, 0f))
                                .background(accent)
                        )
                    }
                }
            }

            // -------------------------------------------------------------
            // 4. ANIMATED TAB CONTENT (Chat vs More Rooms)
            // -------------------------------------------------------------
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .background(palette.bg)
            ) {
                AnimatedContent(
                    targetState = selectedTab,
                    transitionSpec = {
                        val isForward = targetState == ChaturbateLiveRoomTab.MORE_ROOMS
                        (slideInHorizontally(
                            animationSpec = tween(240, easing = FastOutSlowInEasing)
                        ) { if (isForward) it / 5 else -it / 5 } + fadeIn(
                            animationSpec = tween(200, easing = LinearOutSlowInEasing)
                        )).togetherWith(
                            slideOutHorizontally(
                                animationSpec = tween(200, easing = FastOutLinearInEasing)
                            ) { if (isForward) -it / 5 else it / 5 } + fadeOut(
                                animationSpec = tween(160, easing = FastOutLinearInEasing)
                            )
                        ).using(SizeTransform(clip = false))
                    },
                    label = "live_room_tab_content"
                ) { tab ->
                    when (tab) {
                        ChaturbateLiveRoomTab.CHAT -> {
                            VaultLiveChatSection(
                                room = currentRoom,
                                palette = palette,
                                accent = accent
                            )
                        }
                        ChaturbateLiveRoomTab.MORE_ROOMS -> {
                            VaultMoreRoomsSection(
                                currentRoom = currentRoom,
                                allRooms = allRooms,
                                onSelectRoom = { newRoom ->
                                    if (newRoom.username != currentRoom.username) {
                                        viewModel.closeInlineVideo(cardId)
                                        currentRoom = newRoom
                                    }
                                },
                                palette = palette,
                                accent = accent,
                                isBetaTest = isBetaTest
                            )
                        }
                    }
                }
            }
        }
    }

    if (showProfileSheet) {
        ChaturbateModelBioBottomSheet(
            room = currentRoom,
            onDismiss = { showProfileSheet = false }
        )
    }
}

/**
 * LiveBroadcasterMetadataBar:
 * Displays ONLY the model's circular avatar and username on the left,
 * and the Heart save toggle button on the right (without any circular background layer underneath it).
 */
@Composable
private fun LiveBroadcasterMetadataBar(
    room: ChaturbateRoomItem,
    avatarUri: String,
    isSaved: Boolean,
    isLight: Boolean,
    isBetaTest: Boolean,
    palette: VaultPalette,
    accent: Color,
    onToggleSave: () -> Unit,
    onProfileClick: () -> Unit
) {
    val context = LocalContext.current
    val circleBorderColor = if (isLight) Color.Black.copy(alpha = 0.2f) else Color.White.copy(alpha = 0.22f)

    var isPopAnimating by remember { mutableStateOf(false) }
    val heartScale by animateFloatAsState(
        targetValue = if (isPopAnimating) 1.18f else 1f,
        animationSpec = tween(durationMillis = 150, easing = FastOutSlowInEasing),
        label = "live_room_heart_pulse",
        finishedListener = { isPopAnimating = false }
    )
    val animatedHeartTint by animateColorAsState(
        targetValue = if (isSaved) Color(0xFFFF3B5C) else palette.textSecondary,
        animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
        label = "live_room_heart_tint"
    )

    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = palette.surface
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = 48.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(onClick = onProfileClick)
                    .padding(vertical = 2.dp, horizontal = 2.dp)
                    .testTag("chaturbate_live_room_profile_button"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Circular Universal Female Avatar Icon
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .background(palette.cardBg)
                        .border(1.dp, circleBorderColor, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = appIcon(AppIconRole.ACTOR),
                        contentDescription = room.username,
                        tint = palette.textSecondary,
                        modifier = Modifier.size(25.dp)
                    )
                }

                // Username ONLY
                Text(
                    text = room.username,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.5.sp,
                        letterSpacing = 0.15.sp
                    ),
                    color = palette.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
            }

            Spacer(modifier = Modifier.width(10.dp))

            // Heart Save Toggle Button WITHOUT any circular background or border layer underneath
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .scale(heartScale)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) {
                        isPopAnimating = true
                        onToggleSave()
                    }
                    .testTag("chaturbate_live_room_save_button"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = appIcon(AppIconRole.HEART, isActive = isSaved),
                    contentDescription = if (isSaved) "Unsave Model" else "Save Model",
                    tint = animatedHeartTint,
                    modifier = Modifier.size(23.dp)
                )
            }
        }
    }
}

/**
 * VaultLiveChatSection:
 * Displays only the live chat messages smoothly and softly without input field, tokens, or emojis.
 */
@Composable
private fun VaultLiveChatSection(
    room: ChaturbateRoomItem,
    palette: VaultPalette,
    accent: Color
) {
    val listState = rememberLazyListState()

    val comments = remember(room.username) {
        mutableStateListOf(
            ChatLiveComment(
                username = "System",
                text = "Welcome to ${room.username}'s live room. Be respectful and enjoy the stream.",
                isModerator = true
            ),
            ChatLiveComment(
                username = room.username,
                text = "Hey everyone! Welcome in, thanks for joining the stream!",
                isBroadcaster = true
            ),
            ChatLiveComment(
                username = "CryptoKing",
                text = "Amazing stream tonight! Looking great as always"
            ),
            ChatLiveComment(
                username = "LucasR",
                text = "Greetings from Montreal! Great vibe and music"
            ),
            ChatLiveComment(
                username = "Bella_x",
                text = "So happy to catch your live broadcast today"
            )
        )
    }

    val candidateMessages = remember {
        listOf(
            "Beautiful smile and great energy!",
            "You look stunning tonight",
            "Love the music playlist today",
            "Hello from California!",
            "Great camera quality and lighting!",
            "Such a relaxing and fun stream",
            "Can you say hi to Alex in chat?",
            "Always a pleasure watching your room",
            "Such awesome vibes here",
            "Best stream on right now",
            "Good evening from London!",
            "Love your outfit today"
        )
    }

    val candidateUsernames = remember {
        listOf(
            "Alex_V", "StarLord99", "NeoMatrix", "LunaLove", "FalconX",
            "Mimi_Cute", "WolfPack7", "SilverFox", "AlphaGuy", "ElenaRose",
            "ShadowHunter", "Phoenix9", "Viper23", "SweetDreamer"
        )
    }

    LaunchedEffect(room.username) {
        var msgIndex = 0
        while (true) {
            delay((2000L..3400L).random())
            val user = candidateUsernames.random()
            val text = candidateMessages[msgIndex % candidateMessages.size]
            msgIndex++
            val shouldAutoScroll = !listState.isScrollInProgress &&
                (listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) >= (comments.size - 3).coerceAtLeast(0)

            comments.add(
                ChatLiveComment(
                    username = user,
                    text = text
                )
            )
            if (comments.size > 80) comments.removeAt(0)
            if (shouldAutoScroll && comments.isNotEmpty()) {
                listState.animateScrollToItem(comments.size - 1)
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .navigationBarsPadding()
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp)
                .testTag("chaturbate_live_chat_list"),
            contentPadding = PaddingValues(top = 12.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(
                items = comments,
                key = { it.id }
            ) { comment ->
                VaultChatCommentRow(
                    comment = comment,
                    palette = palette,
                    accent = accent
                )
            }
        }
    }
}

/**
 * VaultChatCommentRow:
 * Clean, lightweight, layer-free live chat row sitting directly on the screen background
 * without any card box or border layer underneath.
 */
@Composable
private fun VaultChatCommentRow(
    comment: ChatLiveComment,
    palette: VaultPalette,
    accent: Color
) {
    val isHighlighted = comment.isBroadcaster

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Initial Avatar Circle
        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(CircleShape)
                .background(if (isHighlighted) accent.copy(alpha = 0.18f) else palette.surface)
                .border(
                    width = 1.dp,
                    color = if (isHighlighted) accent.copy(alpha = 0.45f) else palette.border.copy(alpha = 0.45f),
                    shape = CircleShape
                ),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = comment.username.take(1).uppercase(Locale.US),
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Bold,
                color = if (isHighlighted) accent else palette.textSecondary
            )
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = comment.username,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (isHighlighted) accent else palette.textSecondary
                )

                if (comment.isBroadcaster) {
                    VaultRoleBadge(text = "MODEL", color = accent)
                } else if (comment.isModerator) {
                    VaultRoleBadge(text = "MOD", color = palette.textSecondary)
                }
            }

            Text(
                text = comment.text,
                fontSize = 13.5.sp,
                color = palette.textPrimary,
                fontWeight = FontWeight.Normal,
                lineHeight = 18.sp
            )
        }
    }
}

@Composable
private fun VaultRoleBadge(
    text: String,
    color: Color
) {
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(color.copy(alpha = 0.16f))
            .border(1.dp, color.copy(alpha = 0.45f), CircleShape)
            .padding(horizontal = 7.dp, vertical = 1.5.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            fontSize = 9.5.sp,
            fontWeight = FontWeight.ExtraBold,
            color = color,
            letterSpacing = 0.4.sp
        )
    }
}

/**
 * VaultMoreRoomsSection:
 * Uses the exact same visual language as ChaturbateLinkCard and SelectorOptionRow chips.
 */
@Composable
private fun VaultMoreRoomsSection(
    currentRoom: ChaturbateRoomItem,
    allRooms: List<ChaturbateRoomItem>,
    onSelectRoom: (ChaturbateRoomItem) -> Unit,
    palette: VaultPalette,
    accent: Color,
    isBetaTest: Boolean
) {
    val haptic = LocalHapticFeedback.current
    var selectedFilter by remember { mutableStateOf(RoomsFilterOption.ALL) }

    val filteredRooms = remember(allRooms, currentRoom.username, selectedFilter) {
        val listWithoutCurrent = allRooms.filter { it.username != currentRoom.username }
        when (selectedFilter) {
            RoomsFilterOption.ALL -> listWithoutCurrent
            RoomsFilterOption.TRENDING -> listWithoutCurrent.sortedByDescending { it.numUsers }
            RoomsFilterOption.TOP_VIEWERS -> listWithoutCurrent.filter { it.numUsers > 500 }.sortedByDescending { it.numUsers }
            RoomsFilterOption.NEW_ROOMS -> listWithoutCurrent.filter { it.isNew || (it.secondsOnline < 3600) }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .navigationBarsPadding()
    ) {
        // Unified Filter Chips Row (SELECT-UNIFY styling: accent.copy(alpha = 0.12f) + 1.dp accent.copy(alpha = 0.45f))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            RoomsFilterOption.entries.forEach { option ->
                val isSelected = option == selectedFilter
                val chipBg by animateColorAsState(
                    targetValue = if (isSelected) accent.copy(alpha = 0.14f) else palette.cardBg,
                    animationSpec = tween(180),
                    label = "more_rooms_chip_bg"
                )
                val chipBorder by animateColorAsState(
                    targetValue = if (isSelected) accent.copy(alpha = 0.5f) else palette.border.copy(alpha = 0.5f),
                    animationSpec = tween(180),
                    label = "more_rooms_chip_border"
                )
                val chipText by animateColorAsState(
                    targetValue = if (isSelected) accent else palette.textSecondary,
                    animationSpec = tween(180),
                    label = "more_rooms_chip_text"
                )

                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(chipBg)
                        .border(1.dp, chipBorder, CircleShape)
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            selectedFilter = option
                        }
                        .padding(horizontal = 14.dp, vertical = 7.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = option.label,
                        fontSize = 12.5.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                        color = chipText
                    )
                }
            }
        }

        if (filteredRooms.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(32.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "No rooms matching this filter.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.textSecondary,
                    textAlign = TextAlign.Center
                )
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("chaturbate_more_rooms_grid"),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 4.dp, bottom = 28.dp)
            ) {
                items(
                    items = filteredRooms,
                    key = { it.username }
                ) { room ->
                    VaultDiscoverRoomCard(
                        room = room,
                        onSelect = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSelectRoom(room)
                        },
                        palette = palette,
                        accent = accent,
                        isBetaTest = isBetaTest
                    )
                }
            }
        }
    }
}

/**
 * VaultDiscoverRoomCard:
 * Matches Actor.kt / Studio.kt (CompactCatalogLinkCard) visual appearance:
 * - Clean 16:9 rounded cover (`RoundedCornerShape(12.dp)`)
 * - Line 1: Room title (`room.subject`)
 * - Line 2: Username on the left, Viewer count on the right
 */
@Composable
private fun VaultDiscoverRoomCard(
    room: ChaturbateRoomItem,
    onSelect: () -> Unit,
    palette: VaultPalette,
    accent: Color,
    isBetaTest: Boolean
) {
    val context = LocalContext.current

    var isImageLoaded by remember(room.username, room.imageUrl) { mutableStateOf(false) }
    var isImageError by remember(room.username, room.imageUrl) { mutableStateOf(false) }

    val coverImageAlpha by animateFloatAsState(
        targetValue = if (isImageLoaded && !isImageError) 1f else 0f,
        animationSpec = tween(
            durationMillis = 340,
            easing = CubicBezierEasing(0.22f, 1.0f, 0.36f, 1.0f)
        ),
        label = "discover_room_cover_alpha"
    )

    val coverRevealScale by animateFloatAsState(
        targetValue = if (isImageLoaded && !isImageError) 1f else 0.985f,
        animationSpec = tween(
            durationMillis = 360,
            easing = CubicBezierEasing(0.22f, 1.0f, 0.36f, 1.0f)
        ),
        label = "discover_room_cover_scale"
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onSelect
            )
            .testTag("chaturbate_more_room_item_${room.username}")
    ) {
        // 1. 16:9 Cover Image matching Actor.kt / Studio.kt
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(12.dp))
                .background(palette.cardBg)
        ) {
            if (coverImageAlpha < 0.99f && room.imageUrl.isNotBlank() && !isImageError) {
                val shimmerBrush = ShimmerBrush(targetValue = 900f)
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = 1f - coverImageAlpha }
                        .background(palette.cardBg)
                        .background(shimmerBrush)
                )
            }

            if (room.imageUrl.isNotBlank() && !isImageError) {
                AsyncImage(
                    model = ImageRequest.Builder(context)
                        .data(room.imageUrl)
                        .crossfade(false)
                        .allowHardware(true)
                        .build(),
                    contentDescription = room.username,
                    contentScale = ContentScale.Crop,
                    onSuccess = {
                        isImageLoaded = true
                        isImageError = false
                    },
                    onError = {
                        isImageLoaded = true
                        isImageError = true
                    },
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            alpha = coverImageAlpha
                            scaleX = coverRevealScale
                            scaleY = coverRevealScale
                        }
                        .privacyImageBlur(isBetaTest)
                )
            } else {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = appIcon(AppIconRole.IMAGE),
                        contentDescription = null,
                        tint = palette.textSecondary.copy(alpha = 0.35f),
                        modifier = Modifier.size(32.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(7.dp))

        // Line 1: Title ONLY
        Text(
            text = room.subject.ifBlank { room.username },
            color = palette.textPrimary,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(modifier = Modifier.height(3.dp))

        // Line 2: Username on left, Viewer count on right
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = room.username,
                color = palette.textSecondary,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )

            Spacer(modifier = Modifier.width(8.dp))

            Text(
                text = formatViewerCount(room.numUsers),
                color = palette.textMuted,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Normal,
                maxLines = 1
            )
        }
    }
}

private fun formatViewerCount(count: Int): String {
    return when {
        count >= 1_000_000 -> String.format(Locale.US, "%.1fM", count / 1_000_000f)
        count >= 1_000 -> String.format(Locale.US, "%.1fk", count / 1_000f)
        else -> count.toString()
    }
}
