package com.example.ui.screens

import android.net.Uri
import java.io.File
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridItemScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.network.ChaturbateGenderFilter
import com.example.network.ChaturbateModelBio
import com.example.network.ChaturbateRoomItem
import com.example.network.ChaturbateScraper
import com.example.network.ChaturbateSortMode
import com.example.ui.ActiveInlineVideoPlayback
import com.example.ui.MainViewModel
import com.example.ui.components.ActionCircleButton
import com.example.ui.components.AppLottieLoadingAnimation
import com.example.ui.components.AppTophead
import com.example.ui.components.BtnColors
import com.example.ui.components.InlineCardPlayer
import com.example.ui.components.LocalActionButtonPressed
import com.example.ui.components.LocalActionMenuProgress
import com.example.ui.components.LocalActionsInteractive
import com.example.ui.components.LocalCardEdgeEffectEnabled
import com.example.ui.components.NavIconType
import com.example.ui.components.ScrollToTopButton
import com.example.ui.components.ShimmerBrush
import com.example.ui.components.SkeletonCard
import com.example.ui.components.cardEdgeEffect
import com.example.ui.components.staggeredActionEntrance
import com.example.ui.components.vaultTopGlow
import com.example.ui.theme.LocalAccentColor
import com.example.ui.theme.LocalBetaTestPrivacy
import com.example.ui.theme.LocalVaultPalette
import com.example.ui.theme.VaultPalette
import com.example.ui.theme.VaultScrims
import com.example.ui.theme.icons.AppIconRole
import com.example.ui.theme.icons.appIcon
import com.example.ui.theme.privacyImageBlur
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale

private val SmoothChaturbateTransitionEasing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

private enum class ChaturbateSubViewKey(val depth: Int) {
    FEED(0),
    SAVED_MODELS(1),
    LIVE_ROOM(2)
}

private enum class ChaturbateSavedTab {
    ALL_MODELS,
    LIVE_MODELS
}

private enum class ChaturbateSavedSortOption(val displayName: String) {
    LIVE_FIRST("Live First"),
    A_Z("A-z"),
    Z_A("Z-a"),
    RECENTLY_ADDED("Recently Added"),
    OLDEST_ADDED("Oldest Added")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChaturbateScreen(
    viewModel: MainViewModel,
    onOpenDrawer: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val palette = LocalVaultPalette.current
    val accent = LocalAccentColor.current
    val focusManager = LocalFocusManager.current

    val rooms by viewModel.chaturbateRooms.collectAsStateWithLifecycle()
    val isInitialDataLoaded by viewModel.isChaturbateInitialDataLoaded.collectAsStateWithLifecycle()
    val isLoading by viewModel.isChaturbateLoading.collectAsStateWithLifecycle()
    val isLoadingMore by viewModel.isChaturbateLoadingMore.collectAsStateWithLifecycle()
    val error by viewModel.chaturbateError.collectAsStateWithLifecycle()
    val canLoadMore by viewModel.chaturbateCanLoadMore.collectAsStateWithLifecycle()
    val currentGender by viewModel.chaturbateGenderFilter.collectAsStateWithLifecycle()
    val currentSearchQuery by viewModel.chaturbateSearchQuery.collectAsStateWithLifecycle()
    val currentSortMode by viewModel.chaturbateSortMode.collectAsStateWithLifecycle()
    val isShowingSavedOnly by viewModel.isChaturbateShowingSavedOnly.collectAsStateWithLifecycle()
    val savedModels by viewModel.savedChaturbateModels.collectAsStateWithLifecycle()
    val savedUsernames by viewModel.savedChaturbateUsernames.collectAsStateWithLifecycle()
    val isCheckingSavedStatus by viewModel.isCheckingSavedChaturbateStatus.collectAsStateWithLifecycle()

    val activeInlineVideo by viewModel.activeInlineVideo.collectAsStateWithLifecycle()
    val resolvingCardId by viewModel.resolvingCardId.collectAsStateWithLifecycle()
    val resolvingStatus by viewModel.resolvingVideoStatus.collectAsStateWithLifecycle()
    val videoResolutionError by viewModel.videoResolutionError.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()

    val scrollKey = remember(currentGender) { "chaturbate_feed_${currentGender.name}" }
    val initialScroll = remember(scrollKey) { viewModel.getScrollPosition(scrollKey) }
    val gridState = rememberLazyGridState(
        initialFirstVisibleItemIndex = initialScroll.first,
        initialFirstVisibleItemScrollOffset = initialScroll.second
    )

    LaunchedEffect(gridState, scrollKey) {
        snapshotFlow { gridState.firstVisibleItemIndex to gridState.firstVisibleItemScrollOffset }
            .collect { (index, offset) ->
                if (rooms.isNotEmpty()) {
                    viewModel.saveScrollPosition(scrollKey, index, offset)
                }
            }
    }

    LaunchedEffect(gridState.isScrollInProgress) {
        if (gridState.isScrollInProgress) {
            focusManager.clearFocus()
        }
    }

    // Live Snapshot Auto-Refresh Ticker (every 18 seconds, zero flicker)
    var snapshotTick by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(18_000L)
            snapshotTick++
        }
    }

    var isSearchExpanded by rememberSaveable { mutableStateOf(currentSearchQuery.isNotEmpty()) }
    var searchInput by remember { mutableStateOf(currentSearchQuery) }
    var showSortMenu by remember { mutableStateOf(false) }
    var activeOverlayCardId by remember { mutableStateOf<String?>(null) }
    var activeBioModalRoom by remember { mutableStateOf<ChaturbateRoomItem?>(null) }
    val activeLiveRoom by viewModel.activeChaturbateLiveRoom.collectAsStateWithLifecycle()
    val scrollToTopTrigger by viewModel.scrollToTopTrigger.collectAsStateWithLifecycle()
    var lastHandledScrollTrigger by remember { mutableIntStateOf(scrollToTopTrigger) }

    LaunchedEffect(scrollToTopTrigger) {
        if (scrollToTopTrigger != lastHandledScrollTrigger) {
            lastHandledScrollTrigger = scrollToTopTrigger
            if (rooms.isNotEmpty()) {
                gridState.animateScrollToItem(0)
            }
        }
    }

    LaunchedEffect(currentSearchQuery) {
        searchInput = currentSearchQuery
        if (currentSearchQuery.isNotEmpty()) {
            isSearchExpanded = true
        }
    }

    LaunchedEffect(Unit) {
        viewModel.loadChaturbateRooms()
    }

    var lastGender by remember { mutableStateOf(currentGender) }
    var lastQuery by remember { mutableStateOf(currentSearchQuery) }
    var lastSort by remember { mutableStateOf(currentSortMode) }
    LaunchedEffect(currentGender, currentSearchQuery, currentSortMode) {
        if (lastGender != currentGender || lastQuery != currentSearchQuery || lastSort != currentSortMode) {
            lastGender = currentGender
            lastQuery = currentSearchQuery
            lastSort = currentSortMode
            activeOverlayCardId = null
            viewModel.saveScrollPosition(scrollKey, 0, 0)
            gridState.scrollToItem(0, 0)
        }
    }

    // Stop inline video when scrolled off-screen or when another card overlay opens
    LaunchedEffect(gridState.firstVisibleItemIndex, gridState.layoutInfo.visibleItemsInfo.size, activeOverlayCardId, isShowingSavedOnly) {
        val currentInline = viewModel.activeInlineVideo.value
        if (currentInline != null && currentInline.cardId.startsWith("chaturbate_card_")) {
            if (isShowingSavedOnly || (activeOverlayCardId != null && activeOverlayCardId != currentInline.cardId)) {
                viewModel.closeInlineVideo(currentInline.cardId)
            } else {
                val isVisible = gridState.layoutInfo.visibleItemsInfo.any {
                    "chaturbate_card_${it.key}" == currentInline.cardId || it.key == currentInline.cardId
                }
                if (!isVisible && gridState.layoutInfo.visibleItemsInfo.isNotEmpty()) {
                    viewModel.closeInlineVideo(currentInline.cardId)
                }
            }
        }
    }

    BackHandler(
        enabled = activeLiveRoom != null ||
            activeBioModalRoom != null ||
            activeOverlayCardId != null ||
            isSearchExpanded ||
            isShowingSavedOnly ||
            currentSearchQuery.isNotEmpty()
    ) {
        when {
            activeLiveRoom != null -> {
                viewModel.closeInlineVideo("chaturbate_live_room_${activeLiveRoom?.username}")
                viewModel.setActiveChaturbateLiveRoom(null)
            }
            activeBioModalRoom != null -> {
                activeBioModalRoom = null
            }
            activeOverlayCardId != null -> {
                activeOverlayCardId = null
            }
            isShowingSavedOnly -> {
                viewModel.setChaturbateShowingSavedOnly(false)
            }
            isSearchExpanded -> {
                if (searchInput.isNotEmpty() || currentSearchQuery.isNotEmpty()) {
                    searchInput = ""
                    viewModel.setChaturbateSearchQuery("")
                } else {
                    isSearchExpanded = false
                }
            }
            currentSearchQuery.isNotEmpty() -> {
                searchInput = ""
                viewModel.setChaturbateSearchQuery("")
            }
        }
    }

    val shouldLoadMore by remember(isShowingSavedOnly) {
        derivedStateOf {
            if (isShowingSavedOnly) return@derivedStateOf false
            val totalItems = gridState.layoutInfo.totalItemsCount
            val lastVisibleIndex = gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            totalItems > 0 && lastVisibleIndex >= totalItems - 6
        }
    }

    LaunchedEffect(shouldLoadMore) {
        if (shouldLoadMore && !isLoading && !isLoadingMore && canLoadMore && !isShowingSavedOnly) {
            viewModel.loadMoreChaturbateRooms()
        }
    }

    var lastNonNullLiveRoom by remember { mutableStateOf(activeLiveRoom) }
    LaunchedEffect(activeLiveRoom) {
        if (activeLiveRoom != null) {
            lastNonNullLiveRoom = activeLiveRoom
        }
    }
    val currentSubView = when {
        activeLiveRoom != null -> ChaturbateSubViewKey.LIVE_ROOM
        isShowingSavedOnly -> ChaturbateSubViewKey.SAVED_MODELS
        else -> ChaturbateSubViewKey.FEED
    }

    AnimatedContent(
        targetState = currentSubView,
        modifier = modifier
            .fillMaxSize()
            .clipToBounds(),
        transitionSpec = {
            val isBack = targetState.depth < initialState.depth
            if (isBack) {
                (slideInHorizontally(
                    animationSpec = tween(300, easing = SmoothChaturbateTransitionEasing)
                ) { width -> -(width * 0.28f).toInt() } +
                    fadeIn(animationSpec = tween(220, easing = LinearOutSlowInEasing)) +
                    scaleIn(
                        initialScale = 0.98f,
                        animationSpec = tween(300, easing = SmoothChaturbateTransitionEasing)
                    ))
                    .togetherWith(
                        slideOutHorizontally(
                            animationSpec = tween(280, easing = SmoothChaturbateTransitionEasing)
                        ) { width -> width } +
                            fadeOut(animationSpec = tween(210, easing = FastOutLinearInEasing))
                    ).apply {
                        targetContentZIndex = 0f
                    }
            } else {
                (slideInHorizontally(
                    animationSpec = tween(300, easing = SmoothChaturbateTransitionEasing)
                ) { width -> width } +
                    fadeIn(animationSpec = tween(220, easing = LinearOutSlowInEasing)))
                    .togetherWith(
                        slideOutHorizontally(
                            animationSpec = tween(300, easing = SmoothChaturbateTransitionEasing)
                        ) { width -> -(width * 0.28f).toInt() } +
                            fadeOut(animationSpec = tween(220, easing = FastOutLinearInEasing)) +
                            scaleOut(
                                targetScale = 0.98f,
                                animationSpec = tween(300, easing = SmoothChaturbateTransitionEasing)
                            )
                    ).apply {
                        targetContentZIndex = 1f
                    }
            }
        },
        label = "chaturbate_subview_transition"
    ) { subView ->
        when (subView) {
            ChaturbateSubViewKey.LIVE_ROOM -> {
                val roomToRender = activeLiveRoom ?: lastNonNullLiveRoom
                if (roomToRender != null) {
                    ChaturbateLiveRoomView(
                        initialRoom = roomToRender,
                        allRooms = rooms,
                        viewModel = viewModel,
                        onBack = {
                            viewModel.closeInlineVideo("chaturbate_live_room_${roomToRender.username}")
                            viewModel.setActiveChaturbateLiveRoom(null)
                        },
                        onToggleSave = { model -> viewModel.toggleSaveChaturbateModel(model) },
                        onTagClick = { tag ->
                            viewModel.closeInlineVideo("chaturbate_live_room_${roomToRender.username}")
                            viewModel.setActiveChaturbateLiveRoom(null)
                            val tagQuery = "#$tag"
                            searchInput = tagQuery
                            viewModel.setChaturbateSearchQuery(tagQuery)
                        },
                        savedUsernames = savedUsernames,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }

            ChaturbateSubViewKey.SAVED_MODELS -> {
                ChaturbateSavedModelsView(
                    savedModels = savedModels,
                    savedUsernames = savedUsernames,
                    isCheckingSavedStatus = isCheckingSavedStatus,
                    onBack = { viewModel.setChaturbateShowingSavedOnly(false) },
                    onRefreshStatus = { viewModel.refreshSavedChaturbateModelsLiveStatus(force = true) },
                    onAutoRefreshIfStale = { viewModel.refreshSavedChaturbateModelsLiveStatus(force = false) },
                    onToggleSave = { model -> viewModel.toggleSaveChaturbateModel(model) },
                    onModelClick = { model -> activeBioModalRoom = model },
                    modifier = Modifier.fillMaxSize()
                )
            }

            ChaturbateSubViewKey.FEED -> {
                val headerTitle = if (currentGender != ChaturbateGenderFilter.FEMALE) {
                    "Live • ${currentGender.displayName}"
                } else {
                    "Live"
                }

                val isDeepMode = currentSearchQuery.isNotEmpty() || onOpenDrawer == null

                Scaffold(
                    modifier = Modifier.fillMaxSize(),
            containerColor = palette.bg,
            contentWindowInsets = WindowInsets.statusBars,
            topBar = {
                AppTophead(
                    title = headerTitle,
                    searchQuery = searchInput,
                    onSearchQueryChange = { query ->
                        searchInput = query
                        if (query.isEmpty() && currentSearchQuery.isNotEmpty()) {
                            viewModel.setChaturbateSearchQuery("")
                        }
                    },
                    isSearchExpanded = isSearchExpanded,
                    onSearchExpandedChange = { expanded ->
                        isSearchExpanded = expanded
                        if (!expanded && currentSearchQuery.isNotEmpty()) {
                            searchInput = ""
                            viewModel.setChaturbateSearchQuery("")
                        }
                    },
                    onSearchSubmit = {
                        viewModel.setChaturbateSearchQuery(searchInput)
                    },
                    searchPlaceholder = "Search models, rooms, or #tags...",
                    searchTestTag = "chaturbate_search_input",
                    navIconType = if (isDeepMode) NavIconType.BACK else NavIconType.DRAWER,
                    onNavClick = {
                        when {
                            currentSearchQuery.isNotEmpty() -> {
                                searchInput = ""
                                viewModel.setChaturbateSearchQuery("")
                                isSearchExpanded = false
                            }
                            onOpenDrawer != null -> onOpenDrawer()
                            else -> viewModel.navigateBack()
                        }
                    },
                    actions = {
                        // Search Action
                        IconButton(
                            onClick = { isSearchExpanded = true },
                            modifier = Modifier.testTag("chaturbate_open_search_button")
                        ) {
                            Icon(
                                imageVector = appIcon(AppIconRole.SEARCH, isActive = currentSearchQuery.isNotEmpty()),
                                contentDescription = "Search",
                                tint = palette.textPrimary
                            )
                        }

                        // Sort & Category Action
                        IconButton(
                            onClick = { showSortMenu = true },
                            modifier = Modifier.testTag("chaturbate_sort_menu_button")
                        ) {
                            Icon(
                                imageVector = appIcon(
                                    AppIconRole.SORT,
                                    isActive = currentSortMode != ChaturbateSortMode.FEATURED || currentGender != ChaturbateGenderFilter.FEMALE
                                ),
                                contentDescription = "Sort & Category",
                                tint = palette.textPrimary
                            )
                        }

                        // Saved Models Action (opens Onlyhaven-style Saved Models screen)
                        IconButton(
                            onClick = {
                                activeOverlayCardId = null
                                viewModel.setChaturbateShowingSavedOnly(true)
                            },
                            modifier = Modifier.testTag("chaturbate_saved_models_button")
                        ) {
                            Icon(
                                imageVector = appIcon(AppIconRole.BOOKMARK, isActive = savedUsernames.isNotEmpty()),
                                contentDescription = "Saved Models",
                                tint = palette.textPrimary
                            )
                        }
                    }
                )
            }
        ) { paddingValues ->
            val pullToRefreshState = rememberPullToRefreshState()
            PullToRefreshBox(
                isRefreshing = isLoading && rooms.isNotEmpty(),
                onRefresh = {
                    activeOverlayCardId = null
                    viewModel.loadChaturbateRooms(forceRefresh = true)
                },
                state = pullToRefreshState,
                indicator = {
                    PullToRefreshDefaults.Indicator(
                        state = pullToRefreshState,
                        isRefreshing = isLoading && rooms.isNotEmpty(),
                        containerColor = palette.cardBg,
                        color = accent,
                        modifier = Modifier.align(Alignment.TopCenter)
                    )
                },
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = paddingValues.calculateTopPadding())
            ) {
                when {
                    isInitialDataLoaded && !isLoading && error != null && rooms.isEmpty() -> {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(32.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Icon(
                                    imageVector = appIcon(AppIconRole.ERROR),
                                    contentDescription = null,
                                    tint = palette.textMuted,
                                    modifier = Modifier.size(56.dp)
                                )
                                Text(
                                    text = error ?: "Failed to load Chaturbate rooms",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = palette.textSecondary,
                                    textAlign = TextAlign.Center
                                )
                                Button(
                                    onClick = { viewModel.loadChaturbateRooms(forceRefresh = true) },
                                    colors = ButtonDefaults.buttonColors(containerColor = accent),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.testTag("chaturbate_retry_button")
                                ) {
                                    Text("Retry", fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                    isInitialDataLoaded && !isLoading && rooms.isEmpty() -> {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(32.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Icon(
                                    imageVector = appIcon(AppIconRole.VIDEO_LIBRARY),
                                    contentDescription = null,
                                    tint = palette.textMuted,
                                    modifier = Modifier.size(60.dp)
                                )
                                Text(
                                    text = if (currentSearchQuery.isNotEmpty()) {
                                        "No results for '$currentSearchQuery'"
                                    } else {
                                        "No Live Rooms"
                                    },
                                    style = MaterialTheme.typography.titleMedium,
                                    color = palette.textPrimary,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = if (currentSearchQuery.isNotEmpty()) {
                                        "Try searching with different keywords or #hashtags."
                                    } else {
                                        "Pull down to refresh live rooms."
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = palette.textSecondary,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }
                    else -> {
                        LazyVerticalGrid(
                            state = gridState,
                            columns = GridCells.Fixed(2),
                            modifier = Modifier
                                .fillMaxSize()
                                .testTag("chaturbate_rooms_list"),
                            contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 120.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            if ((!isInitialDataLoaded || isLoading) && rooms.isEmpty()) {
                                items(12, key = { "init_skel_$it" }) {
                                    ChaturbateLinkCardSkeleton(
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            } else {
                                items(
                                    items = rooms,
                                    key = { it.username }
                                ) { room ->
                                    val cardId = "chaturbate_card_${room.username}"
                                    ChaturbateLinkCard(
                                        room = room,
                                        cardId = cardId,
                                        snapshotTick = snapshotTick,
                                        onOpenLiveRoom = { targetRoom ->
                                            activeOverlayCardId = null
                                            viewModel.setActiveChaturbateLiveRoom(targetRoom)
                                        },
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }

                                if (isLoadingMore) {
                                    item(
                                        key = "chaturbate_loading_more_banner",
                                        span = { GridItemSpan(maxLineSpan) }
                                    ) {
                                        PaginationLoadingMoreBanner()
                                    }
                                    items(2, key = { "more_cb_skel_$it" }) {
                                        ChaturbateLinkCardSkeleton(
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        if (showSortMenu) {
            ChaturbateSortAndCategoryBottomSheet(
                currentSortMode = currentSortMode,
                currentGender = currentGender,
                onDismiss = { showSortMenu = false },
                onSelectSort = { mode ->
                    viewModel.setChaturbateSortMode(mode)
                    showSortMenu = false
                },
                onSelectGender = { gender ->
                    viewModel.setChaturbateGenderFilter(gender)
                    showSortMenu = false
                },
                    onReset = {
                        viewModel.setChaturbateSortMode(ChaturbateSortMode.FEATURED)
                        viewModel.setChaturbateGenderFilter(ChaturbateGenderFilter.FEMALE)
                        showSortMenu = false
                    }
                )
            }
        }
    }
    }

    // Model Bio & Room Details Bottom Sheet
    activeBioModalRoom?.let { bioRoom ->
        ChaturbateModelBioBottomSheet(
            room = bioRoom,
            onDismiss = { activeBioModalRoom = null }
        )
    }
}

/**
 * ChaturbateSavedModelsView — Styled identically to Onlyhaven's SavedCreatorsScreen ("Saved").
 * Uses circular 64.dp model avatars (extracted from the model's real non-video photos in biocontext
 * or cached live snapshot), @username handle, live status/viewer count, and heart save button.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChaturbateSavedModelsView(
    savedModels: List<ChaturbateRoomItem>,
    savedUsernames: Set<String>,
    isCheckingSavedStatus: Boolean,
    onBack: () -> Unit,
    onRefreshStatus: () -> Unit,
    onAutoRefreshIfStale: () -> Unit,
    onToggleSave: (ChaturbateRoomItem) -> Unit,
    onModelClick: (ChaturbateRoomItem) -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalVaultPalette.current
    val accent = LocalAccentColor.current
    val coroutineScope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        onAutoRefreshIfStale()
    }

    val allGridState = rememberLazyGridState()
    val liveGridState = rememberLazyGridState()

    var selectedTab by remember { mutableStateOf(ChaturbateSavedTab.ALL_MODELS) }
    val currentGridState = when (selectedTab) {
        ChaturbateSavedTab.ALL_MODELS -> allGridState
        ChaturbateSavedTab.LIVE_MODELS -> liveGridState
    }

    var sortOption by remember { mutableStateOf(ChaturbateSavedSortOption.LIVE_FIRST) }
    var showSortMenu by remember { mutableStateOf(false) }

    val sortedModels = remember(savedModels, sortOption) {
        when (sortOption) {
            ChaturbateSavedSortOption.LIVE_FIRST -> savedModels.sortedWith(
                compareByDescending<ChaturbateRoomItem> { it.isOnline }
                    .thenByDescending { it.numUsers }
                    .thenByDescending { it.savedAt }
            )
            ChaturbateSavedSortOption.A_Z -> savedModels.sortedBy {
                (it.realName.ifBlank { it.username }).lowercase(Locale.US)
            }
            ChaturbateSavedSortOption.Z_A -> savedModels.sortedByDescending {
                (it.realName.ifBlank { it.username }).lowercase(Locale.US)
            }
            ChaturbateSavedSortOption.RECENTLY_ADDED -> savedModels.sortedByDescending { it.savedAt }
            ChaturbateSavedSortOption.OLDEST_ADDED -> savedModels.sortedBy { it.savedAt }
        }
    }

    val liveModels = remember(sortedModels) {
        sortedModels.filter { it.isOnline }
    }

    val isLight = palette.name.equals("light", ignoreCase = true)
    val circleBorderColor = if (isLight) Color.Black else Color.White

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = palette.bg,
        contentWindowInsets = WindowInsets.statusBars,
        topBar = {
            Column(modifier = Modifier.fillMaxWidth()) {
                AppTophead(
                    title = "Saved",
                    navIconType = NavIconType.BACK,
                    onNavClick = onBack,
                    showBorder = false,
                    actions = {
                        IconButton(
                            onClick = { showSortMenu = true },
                            modifier = Modifier.testTag("sort_saved_chaturbate_button")
                        ) {
                            Icon(
                                imageVector = appIcon(AppIconRole.SORT, isActive = sortOption != ChaturbateSavedSortOption.LIVE_FIRST),
                                contentDescription = "Sort",
                                tint = palette.textPrimary
                            )
                        }
                    }
                )

                // Tab Switcher Row (Model vs Live Now) — matches SavedCreatorsScreen
                val indicatorBias by animateFloatAsState(
                    targetValue = when (selectedTab) {
                        ChaturbateSavedTab.ALL_MODELS -> -1f
                        ChaturbateSavedTab.LIVE_MODELS -> 1f
                    },
                    animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing),
                    label = "cb_saved_tab_indicator_bias"
                )

                val allTabColor by animateColorAsState(
                    targetValue = if (selectedTab == ChaturbateSavedTab.ALL_MODELS) accent else palette.textSecondary,
                    animationSpec = tween(durationMillis = 180),
                    label = "cb_all_tab_color"
                )
                val liveTabColor by animateColorAsState(
                    targetValue = if (selectedTab == ChaturbateSavedTab.LIVE_MODELS) accent else palette.textSecondary,
                    animationSpec = tween(durationMillis = 180),
                    label = "cb_live_tab_color"
                )

                Column(modifier = Modifier.fillMaxWidth()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                    ) {
                        Row(modifier = Modifier.fillMaxSize()) {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null,
                                        onClick = { selectedTab = ChaturbateSavedTab.ALL_MODELS }
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "Model (${savedModels.size})",
                                    fontWeight = if (selectedTab == ChaturbateSavedTab.ALL_MODELS) FontWeight.Bold else FontWeight.SemiBold,
                                    color = allTabColor,
                                    fontSize = 14.sp
                                )
                            }

                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null,
                                        onClick = { selectedTab = ChaturbateSavedTab.LIVE_MODELS }
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "Live (${liveModels.size})",
                                    fontWeight = if (selectedTab == ChaturbateSavedTab.LIVE_MODELS) FontWeight.Bold else FontWeight.SemiBold,
                                    color = liveTabColor,
                                    fontSize = 14.sp
                                )
                            }
                        }

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(3.dp)
                                .align(Alignment.BottomCenter)
                        ) {
                            HorizontalDivider(
                                modifier = Modifier.align(Alignment.BottomCenter),
                                thickness = 0.75.dp,
                                color = palette.border.copy(alpha = 0.45f)
                            )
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
            }
        }
    ) { padding ->
        val savedPullState = rememberPullToRefreshState()
        PullToRefreshBox(
            isRefreshing = isCheckingSavedStatus,
            onRefresh = onRefreshStatus,
            state = savedPullState,
            indicator = {
                PullToRefreshDefaults.Indicator(
                    state = savedPullState,
                    isRefreshing = isCheckingSavedStatus,
                    containerColor = palette.cardBg,
                    color = accent,
                    modifier = Modifier.align(Alignment.TopCenter)
                )
            },
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .clipToBounds()
        ) {
            Crossfade(
                targetState = selectedTab,
                animationSpec = tween(durationMillis = 180),
                label = "cb_saved_tab_crossfade"
            ) { activeTab ->
                val activeList = when (activeTab) {
                    ChaturbateSavedTab.ALL_MODELS -> sortedModels
                    ChaturbateSavedTab.LIVE_MODELS -> liveModels
                }
                val tabGridState = when (activeTab) {
                    ChaturbateSavedTab.ALL_MODELS -> allGridState
                    ChaturbateSavedTab.LIVE_MODELS -> liveGridState
                }

                if (activeList.isEmpty()) {
                    BoxWithConstraints(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = maxHeight)
                                .padding(horizontal = 24.dp, vertical = 32.dp)
                                .padding(bottom = 84.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            if (activeTab == ChaturbateSavedTab.LIVE_MODELS && savedModels.isNotEmpty()) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(64.dp)
                                            .clip(CircleShape)
                                            .background(palette.cardBg)
                                            .border(1.dp, palette.border.copy(alpha = 0.6f), CircleShape),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = appIcon(AppIconRole.LIVE),
                                            contentDescription = null,
                                            tint = accent,
                                            modifier = Modifier.size(28.dp)
                                        )
                                    }
                                    Text(
                                        text = "No models live right now",
                                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                        color = palette.textPrimary,
                                        fontSize = 18.sp,
                                        textAlign = TextAlign.Center
                                    )
                                    Text(
                                        text = "Pull down to refresh live status",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = palette.textSecondary,
                                        fontSize = 13.5.sp,
                                        textAlign = TextAlign.Center
                                    )
                                }
                            } else {
                                EmptySavedState(
                                    itemType = if (activeTab == ChaturbateSavedTab.LIVE_MODELS) "Live Model" else "Model",
                                    palette = palette
                                )
                            }
                        }
                    }
                } else {
                    LazyVerticalGrid(
                        state = tabGridState,
                        columns = GridCells.Fixed(1),
                        contentPadding = PaddingValues(top = 14.dp, bottom = 116.dp, start = 14.dp, end = 14.dp),
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(activeList, key = { "saved_cb_${it.username}" }) { model ->
                            val isSaved = savedUsernames.contains(model.username.lowercase(Locale.US))
                            ChaturbateSavedModelCard(
                                model = model,
                                palette = palette,
                                accent = accent,
                                isLight = isLight,
                                circleBorderColor = circleBorderColor,
                                isSaved = isSaved,
                                onToggleSave = { onToggleSave(model) },
                                onClick = { onModelClick(model) }
                            )
                        }
                    }
                }
            }

            AnimatedVisibility(
                visible = isCheckingSavedStatus,
                enter = fadeIn(tween(150)),
                exit = fadeOut(tween(150)),
                modifier = Modifier.align(Alignment.TopCenter)
            ) {
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.dp),
                    color = accent,
                    trackColor = accent.copy(alpha = 0.14f)
                )
            }

            val showScrollToTop by remember(currentGridState) {
                derivedStateOf {
                    currentGridState.firstVisibleItemIndex > 2 ||
                        (currentGridState.firstVisibleItemIndex > 0 && currentGridState.firstVisibleItemScrollOffset > 80)
                }
            }

            ScrollToTopButton(
                visible = showScrollToTop,
                onClick = {
                    coroutineScope.launch {
                        currentGridState.animateScrollToItem(0)
                    }
                },
                modifier = Modifier.align(Alignment.BottomEnd),
                bottomPadding = 96.dp,
                endPadding = 16.dp
            )
        }
    }

    if (showSortMenu) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showSortMenu = false },
            sheetState = sheetState,
            containerColor = palette.dialogBg,
            contentColor = palette.textPrimary,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            dragHandle = {
                Box(
                    modifier = Modifier
                        .padding(top = 12.dp, bottom = 4.dp)
                        .width(36.dp)
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(palette.border.copy(alpha = 0.85f))
                )
            }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp)
                    .padding(top = 6.dp, bottom = 20.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Sort by",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = palette.textPrimary
                    )
                    AnimatedVisibility(
                        visible = sortOption != ChaturbateSavedSortOption.LIVE_FIRST,
                        enter = fadeIn(tween(150)),
                        exit = fadeOut(tween(150))
                    ) {
                        Box(
                            modifier = Modifier
                                .height(48.dp)
                                .defaultMinSize(minWidth = 48.dp)
                                .clip(CircleShape)
                                .clickable {
                                    sortOption = ChaturbateSavedSortOption.LIVE_FIRST
                                }
                                .padding(horizontal = 12.dp)
                                .testTag("cb_saved_sort_reset_button"),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "Reset",
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = accent
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    ChaturbateSavedSortOption.entries.forEach { option ->
                        val isSelected = sortOption == option
                        ChaturbateSheetOptionRow(
                            label = option.displayName,
                            isSelected = isSelected,
                            testTag = "cb_saved_sort_${option.name.lowercase()}",
                            onClick = {
                                sortOption = option
                                showSortMenu = false
                            }
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChaturbateSortAndCategoryBottomSheet(
    currentSortMode: ChaturbateSortMode,
    currentGender: ChaturbateGenderFilter,
    onDismiss: () -> Unit,
    onSelectSort: (ChaturbateSortMode) -> Unit,
    onSelectGender: (ChaturbateGenderFilter) -> Unit,
    onReset: () -> Unit
) {
    val palette = LocalVaultPalette.current
    val accent = LocalAccentColor.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val isCustomized = currentSortMode != ChaturbateSortMode.FEATURED ||
        currentGender != ChaturbateGenderFilter.FEMALE

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = palette.dialogBg,
        contentColor = palette.textPrimary,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 12.dp, bottom = 4.dp)
                    .width(36.dp)
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(palette.border.copy(alpha = 0.85f))
            )
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(top = 6.dp, bottom = 20.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Sort & Category",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = palette.textPrimary
                )
                if (isCustomized) {
                    TextButton(
                        onClick = onReset,
                        modifier = Modifier.testTag("chaturbate_sort_reset_button")
                    ) {
                        Text(
                            text = "Reset",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = accent
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = "SORT BY",
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.8.sp,
                color = palette.textMuted,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)
            )

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                ChaturbateSortMode.entries.forEach { mode ->
                    ChaturbateSheetOptionRow(
                        label = mode.displayName,
                        isSelected = mode == currentSortMode,
                        testTag = "chaturbate_sort_${mode.name.lowercase()}",
                        onClick = { onSelectSort(mode) }
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))
            HorizontalDivider(
                thickness = 0.75.dp,
                color = palette.border.copy(alpha = 0.45f)
            )
            Spacer(modifier = Modifier.height(12.dp))

            Text(
                text = "CATEGORY",
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.8.sp,
                color = palette.textMuted,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)
            )

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                ChaturbateGenderFilter.entries.forEach { gender ->
                    ChaturbateSheetOptionRow(
                        label = gender.displayName,
                        isSelected = gender == currentGender,
                        testTag = "chaturbate_gender_${gender.name.lowercase()}",
                        onClick = { onSelectGender(gender) }
                    )
                }
            }
        }
    }
}

@Composable
private fun ChaturbateSheetOptionRow(
    label: String,
    isSelected: Boolean,
    testTag: String,
    onClick: () -> Unit
) {
    val palette = LocalVaultPalette.current
    val accent = LocalAccentColor.current

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(if (isSelected) accent.copy(alpha = 0.12f) else Color.Transparent)
            .clickable(onClick = onClick)
            .defaultMinSize(minHeight = 48.dp)
            .padding(horizontal = 14.dp, vertical = 10.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            fontSize = 15.sp,
            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
            color = if (isSelected) accent else palette.textPrimary
        )
        if (isSelected) {
            Icon(
                imageVector = appIcon(AppIconRole.CHECK, isActive = true),
                contentDescription = "Selected",
                tint = accent,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

/**
 * ChaturbateSavedModelCard — Direct visual twin of OnlyhavenModelCard.
 * Displays the model's 64.dp circular avatar (extracted from the first real non-video photo
 * in her biocontext "Photos and Videos" or cached live snapshot), display name, @username,
 * live status / viewer stats, and heart toggle button.
 */
@Composable
private fun LazyGridItemScope.ChaturbateSavedModelCard(
    model: ChaturbateRoomItem,
    palette: VaultPalette,
    accent: Color,
    isLight: Boolean,
    circleBorderColor: Color,
    isSaved: Boolean,
    onToggleSave: () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val isBetaTest = LocalBetaTestPrivacy.current

    val liveGreen = if (isLight) Color(0xFF00A854) else Color(0xFF00E676)

    // Use real profile photo extracted from biocontext (or cached file), falling back to live thumbnail
    val displayAvatarUrl = remember(model.username, model.avatarUrl, model.imageUrl, model.isOnline) {
        val avatarsDir = File(context.filesDir, "chaturbate_avatars")
        val safeName = model.username.trim().removePrefix("@").trim('/').lowercase().replace(Regex("[^a-zA-Z0-9_-]"), "_")
        val localFile = File(avatarsDir, "cb_avatar_$safeName.jpg")
        when {
            localFile.exists() && localFile.length() > 1200L -> Uri.fromFile(localFile).toString()
            model.avatarUrl.isNotBlank() -> model.avatarUrl
            model.isOnline && model.imageUrl.isNotBlank() -> model.imageUrl
            else -> ""
        }
    }

    var primaryAvatarFailed by remember(displayAvatarUrl) { mutableStateOf(false) }
    val resolvedDisplayAvatarUrl = if (primaryAvatarFailed && model.isOnline && model.imageUrl.isNotBlank() && model.imageUrl != displayAvatarUrl) {
        model.imageUrl
    } else if (primaryAvatarFailed) {
        ""
    } else {
        displayAvatarUrl
    }

    val avatarRequest = remember(resolvedDisplayAvatarUrl) {
        ImageRequest.Builder(context)
            .data(resolvedDisplayAvatarUrl)
            .size(192, 192)
            .crossfade(250)
            .build()
    }

    var isPopAnimating by remember { mutableStateOf(false) }
    val heartScale by animateFloatAsState(
        targetValue = if (isPopAnimating) 1.14f else 1f,
        animationSpec = tween(
            durationMillis = 150,
            easing = FastOutSlowInEasing
        ),
        label = "cb_heart_soft_pulse",
        finishedListener = { isPopAnimating = false }
    )
    val animatedHeartTint by animateColorAsState(
        targetValue = if (isSaved) Color(0xFFFF3B5C) else palette.textSecondary,
        animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
        label = "cb_heart_soft_tint"
    )

    Card(
        modifier = modifier
            .animateItem()
            .fillMaxWidth()
            .vaultTopGlow(cornerRadius = 16.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .testTag("cb_saved_model_row_${model.username}"),
        elevation = CardDefaults.cardElevation(
            defaultElevation = if (isLight) 2.5.dp else 1.dp
        ),
        border = BorderStroke(
            width = 0.75.dp,
            color = if (model.isOnline) {
                liveGreen.copy(alpha = 0.42f)
            } else {
                palette.border.copy(alpha = 0.45f)
            }
        ),
        colors = CardDefaults.cardColors(containerColor = palette.cardBg)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // 1. 64.dp Circular Model Avatar with graceful fallback & privacy blur
            var avatarLoaded by remember(resolvedDisplayAvatarUrl) { mutableStateOf(false) }
            Box(
                modifier = Modifier.size(64.dp),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(CircleShape)
                        .background(palette.surface),
                    contentAlignment = Alignment.Center
                ) {
                    if (!avatarLoaded || resolvedDisplayAvatarUrl.isBlank()) {
                        Icon(
                            imageVector = appIcon(AppIconRole.ACTOR),
                            contentDescription = model.username,
                            tint = palette.textSecondary,
                            modifier = Modifier.size(32.dp)
                        )
                    }

                    if (resolvedDisplayAvatarUrl.isNotBlank()) {
                        AsyncImage(
                            model = avatarRequest,
                            contentDescription = model.username,
                            contentScale = ContentScale.Crop,
                            onSuccess = { avatarLoaded = true },
                            onError = {
                                avatarLoaded = false
                                primaryAvatarFailed = true
                            },
                            modifier = Modifier
                                .fillMaxSize()
                                .privacyImageBlur(isBetaTest)
                        )
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .border(
                                width = if (model.isOnline) 1.75.dp else 1.2.dp,
                                color = if (model.isOnline) liveGreen else palette.border,
                                shape = CircleShape
                            )
                    )
                }

                // Live indicator dot on bottom-right of avatar when online
                if (model.isOnline) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .offset(x = (-2).dp, y = (-2).dp)
                            .size(13.dp)
                            .clip(CircleShape)
                            .background(palette.cardBg)
                            .padding(2.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(CircleShape)
                                .background(liveGreen)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.width(16.dp))

            // 2. Model Name, @Handle & Live/Follower Stats (matches OnlyhavenModelCard)
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                val label = model.realName.ifBlank { model.username }
                Text(
                    text = label,
                    color = palette.textPrimary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Text(
                    text = "@${model.username}",
                    color = palette.textSecondary,
                    fontSize = 13.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                val statsAnnotated = remember(model.isOnline, model.numUsers, model.numFollowers, model.secondsOnline, liveGreen, palette.textSecondary) {
                    buildAnnotatedString {
                        if (model.isOnline) {
                            withStyle(SpanStyle(color = liveGreen, fontWeight = FontWeight.Bold)) {
                                append("LIVE")
                            }
                            if (model.numUsers > 0) {
                                withStyle(SpanStyle(color = palette.textSecondary, fontWeight = FontWeight.Medium)) {
                                    append(" • ${formatCompactCount(model.numUsers)} viewers")
                                }
                            }
                            val up = formatUptime(model.secondsOnline)
                            if (up.isNotEmpty()) {
                                withStyle(SpanStyle(color = palette.textSecondary, fontWeight = FontWeight.Medium)) {
                                    append(" • $up")
                                }
                            }
                        } else {
                            append("Offline")
                            if (model.numFollowers > 0) {
                                append(" • ${formatCompactCount(model.numFollowers)} followers")
                            }
                        }
                    }
                }

                Text(
                    text = statsAnnotated,
                    color = palette.textSecondary.copy(alpha = 0.85f),
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(modifier = Modifier.width(8.dp))

            // 3. Heart Save Button (48.dp touch target)
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .graphicsLayer {
                        scaleX = heartScale
                        scaleY = heartScale
                    }
                    .clickable {
                        isPopAnimating = true
                        onToggleSave()
                    }
                    .testTag("toggle_save_cb_model_${model.username}"),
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
 * ChaturbateLinkCard — Built with the exact 2-column appearance and typography
 * of CompactCatalogLinkCard in Actor.kt & Studio.kt:
 * - Rounded 16:9 cover thumbnail (12.dp)
 * - Line 1: Room Title (14.sp, FontWeight.SemiBold, palette.textPrimary)
 * - Line 2: Username on the left (12.sp, FontWeight.Medium, palette.textSecondary)
 *           and Viewer Count on the right (11.5.sp, FontWeight.Normal, palette.textMuted)
 */
@Composable
private fun ChaturbateLinkCard(
    room: ChaturbateRoomItem,
    cardId: String,
    snapshotTick: Int,
    onOpenLiveRoom: (ChaturbateRoomItem) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val palette = LocalVaultPalette.current
    val haptic = LocalHapticFeedback.current
    val isBetaTest = LocalBetaTestPrivacy.current

    var lastClickTime by remember { mutableLongStateOf(0L) }
    val debouncedClick: (() -> Unit) -> Unit = remember {
        { action ->
            val now = System.currentTimeMillis()
            if (now - lastClickTime >= 150L) {
                lastClickTime = now
                action()
            }
        }
    }

    val liveSnapshotUrl = remember(room.imageUrl, snapshotTick, room.isOnline) {
        if (!room.isOnline || snapshotTick == 0 || room.imageUrl.isBlank()) {
            room.imageUrl
        } else {
            val sep = if (room.imageUrl.contains("?")) "&" else "?"
            "${room.imageUrl}${sep}_cb_t=$snapshotTick"
        }
    }

    var activeSlot by remember(room.username) { mutableIntStateOf(0) }
    var topSlot by remember(room.username) { mutableIntStateOf(0) }
    var slot0Url by remember(room.username) { mutableStateOf(liveSnapshotUrl) }
    var slot1Url by remember(room.username) { mutableStateOf("") }
    var hasLoadedAny by remember(room.username) { mutableStateOf(false) }
    var hasInitialError by remember(room.username) { mutableStateOf(false) }
    var hasCrossfadedOnce by remember(room.username) { mutableStateOf(false) }
    var transitionTicket by remember(room.username) { mutableIntStateOf(0) }
    var pendingTransitionSlot by remember(room.username) { mutableIntStateOf(0) }

    val slot0Alpha = remember(room.username) { Animatable(0f) }
    val slot1Alpha = remember(room.username) { Animatable(0f) }

    val coverRevealScale by animateFloatAsState(
        targetValue = if (hasLoadedAny && !hasInitialError) 1f else 0.985f,
        animationSpec = tween(
            durationMillis = 380,
            easing = CubicBezierEasing(0.22f, 1.0f, 0.36f, 1.0f)
        ),
        label = "chaturbate_cover_reveal_scale"
    )

    LaunchedEffect(liveSnapshotUrl) {
        if (liveSnapshotUrl.isBlank()) return@LaunchedEffect
        val currentDisplayedUrl = if (activeSlot == 0) slot0Url else slot1Url
        if (!hasLoadedAny) {
            hasInitialError = false
            slot0Url = liveSnapshotUrl
        } else if (liveSnapshotUrl != currentDisplayedUrl) {
            val inactiveSlot = 1 - activeSlot
            if (inactiveSlot == 0) {
                slot0Alpha.snapTo(0f)
                slot0Url = liveSnapshotUrl
            } else {
                slot1Alpha.snapTo(0f)
                slot1Url = liveSnapshotUrl
            }
        }
    }

    LaunchedEffect(transitionTicket) {
        if (transitionTicket == 0) return@LaunchedEffect
        val targetSlot = pendingTransitionSlot
        val isInitialReveal = !hasLoadedAny
        hasLoadedAny = true
        hasInitialError = false
        if (!isInitialReveal) {
            hasCrossfadedOnce = true
        }
        activeSlot = targetSlot
        topSlot = targetSlot

        val targetAlpha = if (targetSlot == 0) slot0Alpha else slot1Alpha
        val otherAlpha = if (targetSlot == 0) slot1Alpha else slot0Alpha
        targetAlpha.snapTo(0f)
        targetAlpha.animateTo(
            targetValue = 1f,
            animationSpec = tween(
                durationMillis = if (isInitialReveal) 360 else 680,
                easing = CubicBezierEasing(0.22f, 1.0f, 0.36f, 1.0f)
            )
        )
        otherAlpha.snapTo(0f)
    }

    val viewersCountLabel = remember(room.numUsers) {
        formatCompactCount(room.numUsers)
    }

    val edgeEffectEnabled = LocalCardEdgeEffectEnabled.current
    val displayTitle = room.subject.ifBlank { room.username }
    val cardShape = remember { RoundedCornerShape(10.dp) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) {
                debouncedClick {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onOpenLiveRoom(room)
                }
            }
            .testTag("chaturbate_room_card_${room.username}")
    ) {
        // 1. Cover Image Box
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(cardShape)
                .background(palette.surface)
                .cardEdgeEffect(enabled = edgeEffectEnabled, cornerRadiusDp = 10f)
        ) {
            val showInitialShimmer = room.imageUrl.isNotEmpty() &&
                !hasInitialError &&
                !hasCrossfadedOnce &&
                (!hasLoadedAny || slot0Alpha.value < 0.99f)

            if (showInitialShimmer) {
                val isLightTheme = palette.name.equals("light", ignoreCase = true)
                val shimmerBase = if (isLightTheme) palette.skeletonBg else palette.cardBg
                val shimmerBrush = ShimmerBrush(targetValue = 900f)
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            alpha = if (!hasLoadedAny) 1f else (1f - slot0Alpha.value).coerceIn(0f, 1f)
                        }
                        .background(shimmerBase)
                        .background(shimmerBrush)
                )
            }

            if (room.imageUrl.isNotEmpty() && !hasInitialError) {
                if (slot0Url.isNotEmpty()) {
                    AsyncImage(
                        model = ImageRequest.Builder(context)
                            .data(slot0Url)
                            .crossfade(false)
                            .allowHardware(true)
                            .memoryCacheKey(slot0Url)
                            .build(),
                        contentDescription = room.username,
                        contentScale = ContentScale.Crop,
                        onSuccess = {
                            if (!hasLoadedAny || (activeSlot != 0 && slot0Url == liveSnapshotUrl)) {
                                pendingTransitionSlot = 0
                                transitionTicket++
                            }
                        },
                        onError = {
                            if (!hasLoadedAny) {
                                hasInitialError = true
                            }
                        },
                        modifier = Modifier
                            .fillMaxSize()
                            .zIndex(if (topSlot == 0) 1f else 0f)
                            .graphicsLayer {
                                alpha = slot0Alpha.value
                                scaleX = coverRevealScale
                                scaleY = coverRevealScale
                            }
                            .privacyImageBlur(isBetaTest)
                    )
                }

                if (slot1Url.isNotEmpty()) {
                    AsyncImage(
                        model = ImageRequest.Builder(context)
                            .data(slot1Url)
                            .crossfade(false)
                            .allowHardware(true)
                            .memoryCacheKey(slot1Url)
                            .build(),
                        contentDescription = room.username,
                        contentScale = ContentScale.Crop,
                        onSuccess = {
                            if (activeSlot != 1 && slot1Url == liveSnapshotUrl) {
                                pendingTransitionSlot = 1
                                transitionTicket++
                            }
                        },
                        onError = {
                            if (!hasLoadedAny) {
                                hasInitialError = true
                            }
                        },
                        modifier = Modifier
                            .fillMaxSize()
                            .zIndex(if (topSlot == 1) 1f else 0f)
                            .graphicsLayer {
                                alpha = slot1Alpha.value
                                scaleX = coverRevealScale
                                scaleY = coverRevealScale
                            }
                            .privacyImageBlur(isBetaTest)
                    )
                }

                if (isBetaTest) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .zIndex(2f)
                            .background(Color.Black.copy(alpha = 0.28f))
                    )
                }
            } else {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = appIcon(AppIconRole.IMAGE),
                        contentDescription = "No Cover Image",
                        tint = palette.textSecondary.copy(alpha = 0.35f),
                        modifier = Modifier.size(36.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(7.dp))

        // 2. Line 1: Room Title
        Text(
            text = displayTitle,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            color = palette.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            lineHeight = 18.sp,
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(modifier = Modifier.height(3.dp))

        // 3. Line 2: Username + Viewer Count
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = room.username,
                fontSize = 12.sp,
                lineHeight = 16.sp,
                fontWeight = FontWeight.Medium,
                color = palette.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )

            Spacer(modifier = Modifier.width(6.dp))

            Text(
                text = viewersCountLabel,
                fontSize = 11.5.sp,
                lineHeight = 16.sp,
                fontWeight = FontWeight.Normal,
                color = palette.textMuted,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun ChaturbateLinkCardSkeleton(
    modifier: Modifier = Modifier
) {
    val palette = LocalVaultPalette.current
    val density = LocalDensity.current
    val edgeEffectEnabled = LocalCardEdgeEffectEnabled.current
    val isLightTheme = palette.name.equals("light", ignoreCase = true)
    val skeletonBaseColor = if (isLightTheme) palette.skeletonBg else palette.cardBg
    val shimmerBrush = ShimmerBrush(targetValue = 900f)
    val cardShape = remember { RoundedCornerShape(10.dp) }

    val titleRowHeight = with(density) { 18.sp.toDp() }
    val titleBarHeight = with(density) { 13.sp.toDp() }
    val metaRowHeight = with(density) { 16.sp.toDp() }
    val usernameBarHeight = with(density) { 11.5.sp.toDp() }
    val viewersBarHeight = with(density) { 11.sp.toDp() }

    Column(modifier = modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(cardShape)
                .background(skeletonBaseColor)
                .background(shimmerBrush)
                .cardEdgeEffect(enabled = edgeEffectEnabled, cornerRadiusDp = 10f)
        )
        Spacer(modifier = Modifier.height(7.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(titleRowHeight),
            contentAlignment = Alignment.CenterStart
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.84f)
                    .height(titleBarHeight)
                    .clip(RoundedCornerShape(5.dp))
                    .background(skeletonBaseColor)
                    .background(shimmerBrush)
            )
        }
        Spacer(modifier = Modifier.height(3.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(metaRowHeight),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .width(82.dp)
                    .height(usernameBarHeight)
                    .clip(RoundedCornerShape(4.dp))
                    .background(skeletonBaseColor)
                    .background(shimmerBrush)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Box(
                modifier = Modifier
                    .width(36.dp)
                    .height(viewersBarHeight)
                    .clip(RoundedCornerShape(4.dp))
                    .background(skeletonBaseColor)
                    .background(shimmerBrush)
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ChaturbateModelBioBottomSheet(
    room: ChaturbateRoomItem,
    onDismiss: () -> Unit
) {
    val palette = LocalVaultPalette.current
    val accent = LocalAccentColor.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var bio by remember(room.username) { mutableStateOf<ChaturbateModelBio?>(null) }
    var isLoadingBio by remember(room.username) { mutableStateOf(true) }

    LaunchedEffect(room.username) {
        isLoadingBio = true
        bio = try {
            ChaturbateScraper.getModelBio(room.username, includeMediaAndSocial = false)
        } catch (_: Exception) {
            null
        }
        isLoadingBio = false
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = palette.dialogBg,
        contentColor = palette.textPrimary,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 12.dp, bottom = 4.dp)
                    .width(36.dp)
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(palette.border.copy(alpha = 0.85f))
            )
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(top = 6.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = bio?.realName?.takeIf { it.isNotBlank() }
                        ?: room.realName.ifBlank { room.username },
                    color = palette.textPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Text(
                    text = "@${room.username}",
                    color = palette.textSecondary,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                val followers = bio?.followerCount?.takeIf { it > 0 } ?: room.numFollowers
                if (followers > 0 || !isLoadingBio) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = appIcon(AppIconRole.HEART, isActive = true),
                            contentDescription = null,
                            tint = Color(0xFFE91E63),
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = "${formatCompactCount(followers)} followers",
                            color = palette.textSecondary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            if (isLoadingBio) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 16.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(
                        color = accent,
                        strokeWidth = 2.5.dp,
                        modifier = Modifier.size(26.dp)
                    )
                }
            } else {
                val detailPairs = bio?.let { b ->
                    buildList {
                        if (b.bodyType.isNotBlank()) add("Body Type" to b.bodyType)
                        if (b.bodyDecorations.isNotBlank()) add("Decorations" to b.bodyDecorations)
                        if (b.smokeDrink.isNotBlank()) add("Smoke / Drink" to b.smokeDrink)
                        if (b.lastBroadcast.isNotBlank()) add("Last Broadcast" to b.lastBroadcast)
                    }
                }.orEmpty()
                val aboutMeText = bio?.aboutMe.orEmpty()

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = palette.cardBg,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "MODEL BIO & DETAILS",
                            color = accent,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = 0.8.sp
                        )

                        if (detailPairs.isEmpty() && aboutMeText.isBlank()) {
                            Text(
                                text = "No bio details available",
                                color = palette.textSecondary,
                                fontSize = 12.5.sp
                            )
                        } else {
                            detailPairs.forEach { (label, value) ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = label,
                                        color = palette.textSecondary,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Medium
                                    )
                                    Text(
                                        text = value,
                                        color = palette.textPrimary,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(start = 12.dp)
                                    )
                                }
                            }

                            if (aboutMeText.isNotBlank()) {
                                if (detailPairs.isNotEmpty()) {
                                    HorizontalDivider(color = palette.border.copy(alpha = 0.5f))
                                }
                                Text(
                                    text = aboutMeText,
                                    color = palette.textPrimary.copy(alpha = 0.9f),
                                    fontSize = 12.5.sp,
                                    lineHeight = 18.sp
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun formatCompactCount(count: Int): String {
    return when {
        count >= 1_000_000 -> String.format(Locale.US, "%.1fM", count / 1_000_000f)
        count >= 1_000 -> String.format(Locale.US, "%.1fk", count / 1_000f)
        else -> count.toString()
    }
}

private fun formatUptime(seconds: Int): String {
    if (seconds <= 0) return ""
    val hours = seconds / 3600
    val minutes = (seconds % 3600) / 60
    return when {
        hours > 0 -> "${hours}h ${minutes}m"
        minutes > 0 -> "${minutes}m"
        else -> "${seconds}s"
    }
}
