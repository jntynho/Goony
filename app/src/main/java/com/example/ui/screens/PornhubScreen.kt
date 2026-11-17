package com.example.ui.screens

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.network.PornhubProfileDetails
import com.example.network.PornhubProfileSort
import com.example.network.PornhubSortOption
import com.example.network.PornhubTimeFilter
import com.example.network.PornhubVideoItem
import com.example.ui.ActiveInlineVideoPlayback
import com.example.ui.MainViewModel
import com.example.ui.components.*
import com.example.ui.theme.LocalAccentColor
import com.example.ui.theme.LocalBetaTestPrivacy
import com.example.ui.theme.LocalVaultPalette
import com.example.ui.theme.VaultScrims
import com.example.ui.theme.icons.AppIconRole
import com.example.ui.theme.icons.appIcon
import com.example.ui.theme.privacyImageBlur

@Composable
fun PornhubScreen(
    viewModel: MainViewModel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val palette = LocalVaultPalette.current
    val accent = LocalAccentColor.current
    val focusManager = LocalFocusManager.current
    val clipboardManager = LocalClipboardManager.current

    val videos by viewModel.pornhubVideos.collectAsStateWithLifecycle()
    val isLoading by viewModel.isPornhubLoading.collectAsStateWithLifecycle()
    val isLoadingMore by viewModel.isPornhubLoadingMore.collectAsStateWithLifecycle()
    val canLoadMore by viewModel.pornhubCanLoadMore.collectAsStateWithLifecycle()
    val errorText by viewModel.pornhubError.collectAsStateWithLifecycle()
    val searchQuery by viewModel.pornhubSearchQuery.collectAsStateWithLifecycle()
    val selectedSort by viewModel.pornhubSelectedSort.collectAsStateWithLifecycle()
    val timeFilter by viewModel.pornhubTimeFilter.collectAsStateWithLifecycle()
    val searchSuggestions by viewModel.pornhubSearchSuggestions.collectAsStateWithLifecycle()
    val activeProfileName by viewModel.pornhubActiveProfileName.collectAsStateWithLifecycle()
    val activeProfileDetails by viewModel.pornhubActiveProfileDetails.collectAsStateWithLifecycle()
    val profileSort by viewModel.pornhubProfileSort.collectAsStateWithLifecycle()
    val relatedSource by viewModel.pornhubRelatedVideoSource.collectAsStateWithLifecycle()
    val restoredScrollPos by viewModel.pornhubRestoredScrollPosition.collectAsStateWithLifecycle()
    val savingIds by viewModel.savingPornhubVideoIds.collectAsStateWithLifecycle()
    val savedIds by viewModel.savedPornhubVideoIds.collectAsStateWithLifecycle()

    val resolvingStatus by viewModel.resolvingVideoStatus.collectAsStateWithLifecycle()
    val resolvingCardId by viewModel.resolvingCardId.collectAsStateWithLifecycle()
    val videoResolutionError by viewModel.videoResolutionError.collectAsStateWithLifecycle()
    val activeInlineVideo by viewModel.activeInlineVideo.collectAsStateWithLifecycle()
    val currentSettings by viewModel.settings.collectAsStateWithLifecycle()
    val scrollToTopTrigger by viewModel.scrollToTopTrigger.collectAsStateWithLifecycle()

    var isSearchExpanded by rememberSaveable { mutableStateOf(false) }
    var activeMenuCardId by rememberSaveable { mutableStateOf<String?>(null) }
    var isProfileHeaderVisible by remember { mutableStateOf(true) }

    val listState = rememberLazyListState()

    val nestedScrollConnection = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                val delta = available.y
                if (delta < -14f && isProfileHeaderVisible) {
                    isProfileHeaderVisible = false
                } else if (delta > 14f && !isProfileHeaderVisible) {
                    isProfileHeaderVisible = true
                }
                return Offset.Zero
            }
        }
    }

    val isAtTop by remember {
        derivedStateOf {
            listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset <= 8
        }
    }

    LaunchedEffect(isAtTop, activeProfileName) {
        if (isAtTop || activeProfileName != null) {
            if (isAtTop) isProfileHeaderVisible = true
        }
    }

    LaunchedEffect(activeProfileName) {
        isProfileHeaderVisible = true
    }

    // Initial load when entering Pornhub screen
    LaunchedEffect(Unit) {
        if (videos.isEmpty() && !isLoading) {
            viewModel.loadPornhubFeed(forceRefresh = false)
        }
    }

    // Track scroll position in ViewModel so snapshot restoration returns to the exact item & offset
    LaunchedEffect(listState) {
        snapshotFlow { listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset }
            .collect { (index, offset) ->
                viewModel.updatePornhubScrollPosition(index, offset)
            }
    }

    // Restore exact scroll position when popping back from Performer profile or Related Videos
    LaunchedEffect(restoredScrollPos, videos.size) {
        val target = restoredScrollPos
        if (target != null && videos.isNotEmpty()) {
            val safeIndex = target.first.coerceIn(0, (videos.size - 1).coerceAtLeast(0))
            listState.scrollToItem(safeIndex, target.second)
            viewModel.consumePornhubRestoredScrollPosition()
        }
    }

    // Scroll to top when triggered
    LaunchedEffect(scrollToTopTrigger) {
        if (scrollToTopTrigger > 0) {
            listState.animateScrollToItem(0)
        }
    }

    // Dismiss active card menu and soft keyboard on scroll
    LaunchedEffect(listState.isScrollInProgress) {
        if (listState.isScrollInProgress) {
            if (activeMenuCardId != null) {
                activeMenuCardId = null
            }
            focusManager.clearFocus()
        }
    }

    // Automatically close inline video if user opens action menu on a DIFFERENT card
    LaunchedEffect(activeMenuCardId) {
        val currentInline = activeInlineVideo
        if (activeMenuCardId != null &&
            currentInline != null &&
            currentInline.cardId.startsWith("pornhub_") &&
            currentInline.cardId != "pornhub_$activeMenuCardId"
        ) {
            viewModel.closeInlineVideo(currentInline.cardId)
        }
    }

    // Automatically stop inline video when its card scrolls completely out of viewport
    val activeInlineCardId = activeInlineVideo?.cardId
    val isInlineCardVisible by remember(activeInlineCardId) {
        derivedStateOf {
            if (activeInlineCardId == null || !activeInlineCardId.startsWith("pornhub_")) {
                true
            } else {
                val targetItemId = activeInlineCardId.removePrefix("pornhub_")
                listState.layoutInfo.visibleItemsInfo.any { info ->
                    info.key == targetItemId
                }
            }
        }
    }

    LaunchedEffect(activeInlineCardId, isInlineCardVisible) {
        if (activeInlineCardId != null &&
            activeInlineCardId.startsWith("pornhub_") &&
            !isInlineCardVisible &&
            listState.layoutInfo.visibleItemsInfo.isNotEmpty()
        ) {
            viewModel.closeInlineVideo(activeInlineCardId)
        }
    }

    // Trigger pagination when reaching near bottom of feed
    val shouldLoadMore by remember {
        derivedStateOf {
            val layoutInfo = listState.layoutInfo
            val totalItems = layoutInfo.totalItemsCount
            val lastVisibleIndex = layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            totalItems > 0 && lastVisibleIndex >= totalItems - 4
        }
    }

    LaunchedEffect(shouldLoadMore, canLoadMore, isLoading, isLoadingMore) {
        if (shouldLoadMore && canLoadMore && !isLoading && !isLoadingMore && videos.isNotEmpty()) {
            viewModel.loadMorePornhubVideos()
        }
    }

    // Clean, non-destructive BackHandler:
    // 1. Close active card overlay
    // 2. Collapse expanded search input (preserving active search results)
    // 3. Pop Performer / Related Videos snapshot (instant restore with scroll position)
    // 4. Clear active search filter back to main feed
    // 5. Navigate back to previous app screen
    BackHandler {
        when {
            activeMenuCardId != null -> activeMenuCardId = null
            isSearchExpanded -> {
                isSearchExpanded = false
                viewModel.clearPornhubSearchSuggestions()
                focusManager.clearFocus()
            }
            viewModel.hasPornhubSubViewHistory() -> {
                viewModel.popPornhubSubView()
            }
            searchQuery.isNotBlank() -> {
                viewModel.submitPornhubSearch("")
            }
            else -> viewModel.navigateBack()
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            val currentInline = viewModel.activeInlineVideo.value
            if (currentInline != null && currentInline.cardId.startsWith("pornhub_")) {
                viewModel.closeInlineVideo(currentInline.cardId)
            }
        }
    }

    val isProfileViewActive = activeProfileName != null
    val isSubViewActive = isProfileViewActive || relatedSource != null

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(palette.bg)
            .statusBarsPadding()
            .nestedScroll(nestedScrollConnection)
    ) {
        // Top Header & Filter Controls
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(palette.bg)
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            val searchFocusRequester = remember { FocusRequester() }
            val headerEaseOut = remember { CubicBezierEasing(0.22f, 1.0f, 0.36f, 1.0f) }

            LaunchedEffect(isSearchExpanded) {
                if (isSearchExpanded) {
                    withFrameNanos { }
                    runCatching { searchFocusRequester.requestFocus() }
                } else {
                    focusManager.clearFocus()
                }
            }

            AnimatedContent(
                targetState = isSearchExpanded,
                modifier = Modifier
                    .fillMaxWidth()
                    .clipToBounds(),
                transitionSpec = {
                    if (targetState) {
                        (
                            fadeIn(tween(240, delayMillis = 30, easing = headerEaseOut)) +
                                slideInHorizontally(tween(260, easing = headerEaseOut)) { w ->
                                    (w / 10).coerceAtLeast(24)
                                } +
                                scaleIn(initialScale = 0.97f, animationSpec = tween(250, easing = headerEaseOut))
                            ) togetherWith (
                            fadeOut(tween(150, easing = FastOutLinearInEasing)) +
                                slideOutHorizontally(tween(160, easing = FastOutLinearInEasing)) { w ->
                                    -(w / 14).coerceAtLeast(16)
                                }
                            )
                    } else {
                        (
                            fadeIn(tween(230, delayMillis = 35, easing = headerEaseOut)) +
                                slideInHorizontally(tween(250, easing = headerEaseOut)) { w ->
                                    -(w / 14).coerceAtLeast(16)
                                }
                            ) togetherWith (
                            fadeOut(tween(150, easing = FastOutLinearInEasing)) +
                                slideOutHorizontally(tween(160, easing = FastOutLinearInEasing)) { w ->
                                    (w / 10).coerceAtLeast(24)
                                }
                            )
                    }.using(SizeTransform(clip = false))
                },
                label = "pornhub_header_search_anim"
            ) { searchExpanded ->
                if (searchExpanded) {
                    // Entire Header Transforms into Search Bar (matching HomeScreen / Tophead DNA)
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(palette.cardBg)
                                .border(1.dp, palette.border, RoundedCornerShape(16.dp))
                                .padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .clickable {
                                        isSearchExpanded = false
                                        viewModel.clearPornhubSearchSuggestions()
                                        focusManager.clearFocus()
                                    }
                                    .testTag("pornhub_search_collapse_button"),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = appIcon(AppIconRole.BACK),
                                    contentDescription = "Collapse Search",
                                    tint = palette.textPrimary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }

                            Icon(
                                imageVector = appIcon(AppIconRole.SEARCH),
                                contentDescription = null,
                                tint = palette.textSecondary,
                                modifier = Modifier.size(19.dp)
                            )

                            Box(modifier = Modifier.weight(1f)) {
                                if (searchQuery.isEmpty()) {
                                    Text(
                                        text = "Search videos, actors, viewkey...",
                                        color = palette.textMuted,
                                        fontSize = 13.5.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                BasicTextField(
                                    value = searchQuery,
                                    onValueChange = { viewModel.setPornhubSearchQuery(it) },
                                    singleLine = true,
                                    textStyle = TextStyle(
                                        color = palette.textPrimary,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Medium
                                    ),
                                    cursorBrush = SolidColor(palette.textPrimary),
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                    keyboardActions = KeyboardActions(
                                        onSearch = {
                                            focusManager.clearFocus()
                                            isSearchExpanded = false
                                            viewModel.submitPornhubSearch(searchQuery)
                                        }
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .focusRequester(searchFocusRequester)
                                        .testTag("pornhub_search_input")
                                )
                            }

                            // Quick Paste URL / Viewkey Chip
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(palette.surface)
                                    .border(0.75.dp, palette.border, RoundedCornerShape(8.dp))
                                    .clickable {
                                        val clipText = clipboardManager.getText()?.text?.trim().orEmpty()
                                        if (clipText.isNotEmpty()) {
                                            isSearchExpanded = false
                                            focusManager.clearFocus()
                                            viewModel.submitPornhubSearch(clipText)
                                        } else {
                                            Toast.makeText(context, "Clipboard is empty", Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                    .padding(horizontal = 7.dp, vertical = 4.dp)
                                    .testTag("pornhub_paste_url_chip"),
                                contentAlignment = Alignment.Center
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Icon(
                                        imageVector = appIcon(AppIconRole.URL_LINK),
                                        contentDescription = "Paste URL",
                                        tint = palette.textPrimary,
                                        modifier = Modifier.size(12.dp)
                                    )
                                    Text(
                                        text = "Paste",
                                        color = palette.textSecondary,
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }

                            AnimatedVisibility(
                                visible = searchQuery.isNotEmpty(),
                                enter = fadeIn(tween(160)) + scaleIn(initialScale = 0.85f, animationSpec = tween(160)),
                                exit = fadeOut(tween(120)) + scaleOut(targetScale = 0.85f, animationSpec = tween(120))
                            ) {
                                Icon(
                                    imageVector = appIcon(AppIconRole.CANCEL_CLOSE),
                                    contentDescription = "Clear Search",
                                    tint = palette.textSecondary,
                                    modifier = Modifier
                                        .size(22.dp)
                                        .clip(CircleShape)
                                        .clickable {
                                            viewModel.submitPornhubSearch("")
                                            focusManager.clearFocus()
                                        }
                                        .padding(2.dp)
                                )
                            }
                        }

                        // Live Search Autocomplete Suggestions (Performers/Channels & Queries)
                        AnimatedVisibility(
                            visible = !searchSuggestions.isEmpty,
                            enter = expandVertically(animationSpec = tween(220, easing = headerEaseOut)) +
                                fadeIn(animationSpec = tween(180)),
                            exit = shrinkVertically(animationSpec = tween(160)) +
                                fadeOut(animationSpec = tween(120))
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(palette.cardBg)
                                    .border(1.dp, palette.border, RoundedCornerShape(16.dp))
                                    .padding(vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                if (searchSuggestions.performers.isNotEmpty()) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .horizontalScroll(rememberScrollState())
                                            .padding(horizontal = 12.dp, vertical = 2.dp),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        searchSuggestions.performers.forEach { (perfName, perfUrl) ->
                                            Box(
                                                modifier = Modifier
                                                    .clip(CircleShape)
                                                    .background(palette.surface)
                                                    .border(1.dp, palette.border, CircleShape)
                                                    .clickable {
                                                        isSearchExpanded = false
                                                        focusManager.clearFocus()
                                                        viewModel.openPornhubProfile(perfName, perfUrl)
                                                    }
                                                    .padding(horizontal = 11.dp, vertical = 5.dp)
                                            ) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = appIcon(AppIconRole.ACTOR),
                                                        contentDescription = null,
                                                        tint = palette.textPrimary,
                                                        modifier = Modifier.size(13.dp)
                                                    )
                                                    Text(
                                                        text = perfName,
                                                        color = palette.textPrimary,
                                                        fontSize = 12.sp,
                                                        fontWeight = FontWeight.Bold
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }

                                searchSuggestions.queries.forEach { suggestionText ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                isSearchExpanded = false
                                                focusManager.clearFocus()
                                                viewModel.submitPornhubSearch(suggestionText)
                                            }
                                            .padding(horizontal = 14.dp, vertical = 7.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Icon(
                                            imageVector = appIcon(AppIconRole.SEARCH),
                                            contentDescription = null,
                                            tint = palette.textMuted,
                                            modifier = Modifier.size(15.dp)
                                        )
                                        Text(
                                            text = suggestionText,
                                            color = palette.textPrimary,
                                            fontSize = 13.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                } else {
                    // Normal Top Header Bar (Clean, no HUB badge, no MOD badge, no refresh button)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(palette.cardBg)
                                    .border(1.dp, palette.border, CircleShape)
                                    .clickable {
                                        when {
                                            viewModel.hasPornhubSubViewHistory() -> viewModel.popPornhubSubView()
                                            searchQuery.isNotBlank() -> viewModel.submitPornhubSearch("")
                                            else -> viewModel.navigateBack()
                                        }
                                    }
                                    .testTag("pornhub_back_button"),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = appIcon(AppIconRole.BACK),
                                    contentDescription = "Back",
                                    tint = palette.textPrimary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }

                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = when {
                                        isProfileViewActive -> activeProfileDetails?.name ?: activeProfileName.orEmpty()
                                        relatedSource != null -> "Related Videos"
                                        else -> "Pornhub"
                                    },
                                    color = palette.textPrimary,
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                when {
                                    relatedSource != null -> {
                                        Text(
                                            text = relatedSource!!.title,
                                            color = palette.textSecondary,
                                            fontSize = 11.5.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    !isProfileViewActive && searchQuery.isNotBlank() -> {
                                        Text(
                                            text = "Search: \"$searchQuery\"",
                                            color = palette.textSecondary,
                                            fontSize = 11.5.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }

                        // Search Toggle Button (Tapping transforms entire header into search bar)
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(palette.cardBg)
                                .border(
                                    1.dp,
                                    palette.border,
                                    CircleShape
                                )
                                .clickable {
                                    isSearchExpanded = true
                                }
                                .testTag("pornhub_search_toggle"),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = appIcon(AppIconRole.SEARCH, isActive = searchQuery.isNotBlank()),
                                contentDescription = "Search Pornhub",
                                tint = palette.textPrimary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }

            // Sort / Category Filter Chips Row + Timeframe Sub-Filter Row (collapses smoothly on scroll down)
            if (!isSubViewActive) {
                AnimatedVisibility(
                    visible = isProfileHeaderVisible || isAtTop,
                    enter = expandVertically(animationSpec = tween(220)) + fadeIn(animationSpec = tween(180)),
                    exit = shrinkVertically(animationSpec = tween(200)) + fadeOut(animationSpec = tween(150))
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            PornhubSortOption.entries.forEach { option ->
                                val isSelected = selectedSort == option
                                Box(
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(if (isSelected) accent else palette.cardBg)
                                    .border(
                                        width = 1.dp,
                                        color = if (isSelected) accent else palette.border,
                                        shape = CircleShape
                                    )
                                    .clickable {
                                        activeMenuCardId = null
                                        viewModel.setPornhubSortOption(option)
                                    }
                                    .padding(horizontal = 14.dp, vertical = 7.dp)
                                    .testTag("pornhub_sort_${option.name.lowercase()}"),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = option.displayName,
                                    color = if (isSelected) Color.White else palette.textSecondary,
                                    fontSize = 12.5.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                                )
                            }
                        }
                    }

                    // Timeframe Filter Chips (Today / This Week / This Month / All Time) for Most Viewed & Top Rated
                    AnimatedVisibility(
                        visible = selectedSort.supportsTimeFilter,
                        enter = expandVertically(animationSpec = tween(200)) + fadeIn(animationSpec = tween(160)),
                        exit = shrinkVertically(animationSpec = tween(180)) + fadeOut(animationSpec = tween(140))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            PornhubTimeFilter.entries.forEach { tf ->
                                val isTimeSelected = timeFilter == tf
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(
                                            if (isTimeSelected) accent.copy(alpha = 0.18f) else palette.surface
                                        )
                                        .border(
                                            width = 0.85.dp,
                                            color = if (isTimeSelected) accent else palette.border,
                                            shape = RoundedCornerShape(10.dp)
                                        )
                                        .clickable {
                                            activeMenuCardId = null
                                            viewModel.setPornhubTimeFilter(tf)
                                        }
                                        .padding(horizontal = 11.dp, vertical = 5.dp)
                                        .testTag("pornhub_time_${tf.name.lowercase()}"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = tf.displayName,
                                        color = if (isTimeSelected) accent else palette.textSecondary,
                                        fontSize = 11.5.sp,
                                        fontWeight = if (isTimeSelected) FontWeight.Bold else FontWeight.Medium
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

        // Dedicated Collapsible Actor / Creator Profile Header (matching CreatorDetailsScreen DNA)
        if (isProfileViewActive) {
            PornhubActorProfileHeader(
                profileName = activeProfileDetails?.name ?: activeProfileName.orEmpty(),
                details = activeProfileDetails,
                loadedVideosCount = videos.size,
                isHeaderExpanded = isProfileHeaderVisible,
                selectedSort = profileSort,
                onSelectSort = { sort ->
                    activeMenuCardId = null
                    viewModel.setPornhubProfileSort(sort)
                }
            )
        }

        HorizontalDivider(color = palette.border.copy(alpha = 0.6f), thickness = 0.75.dp)

        // Main Content Area
        Box(modifier = Modifier.fillMaxSize()) {
            val itemSpacing = 0.dp

            when {
                isLoading && videos.isEmpty() -> {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("pornhub_skeleton_list"),
                        contentPadding = PaddingValues(top = 4.dp, bottom = 36.dp),
                        verticalArrangement = Arrangement.spacedBy(itemSpacing),
                        userScrollEnabled = false
                    ) {
                        items(4) {
                            SkeletonCard()
                        }
                    }
                }

                errorText != null && videos.isEmpty() -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(28.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(
                                imageVector = appIcon(AppIconRole.ERROR),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(44.dp)
                            )
                            Text(
                                text = errorText ?: "Failed to load videos",
                                color = palette.textPrimary,
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                textAlign = TextAlign.Center
                            )
                            Button(
                                onClick = { viewModel.loadPornhubFeed(forceRefresh = true) },
                                colors = ButtonDefaults.buttonColors(containerColor = accent),
                                shape = CircleShape
                            ) {
                                Text("Try Again", fontWeight = FontWeight.Bold, color = Color.White)
                            }
                        }
                    }
                }

                else -> {
                    val navBottomPadding = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("pornhub_video_list"),
                        contentPadding = PaddingValues(top = 4.dp, bottom = 48.dp + navBottomPadding),
                        verticalArrangement = Arrangement.spacedBy(itemSpacing)
                    ) {
                        items(
                            items = videos,
                            key = { it.id }
                        ) { item ->
                            val cardKey = "pornhub_${item.id}"
                            val isActive = activeMenuCardId == item.id
                            val isResolvingThisCard = resolvingCardId == cardKey
                            val inlineForThisCard = activeInlineVideo?.takeIf { it.cardId == cardKey }
                            val isSaving = item.id.lowercase() in savingIds
                            val isSaved = item.id.lowercase() in savedIds

                            LaunchedEffect(item.id, item.isMetadataEnriched) {
                                if (!item.isMetadataEnriched) {
                                    viewModel.enrichPornhubVideoCardIfNeeded(item)
                                }
                            }

                            PornhubVideoCard(
                                item = item,
                                isActiveCard = isActive,
                                isSaved = isSaved,
                                isSaving = isSaving,
                                onActivate = { activeMenuCardId = item.id },
                                onDismissActive = {
                                    if (activeMenuCardId == item.id) {
                                        activeMenuCardId = null
                                    }
                                },
                                onPlayInline = {
                                    activeMenuCardId = null
                                    viewModel.playPornhubVideo(item, startInFullscreen = false)
                                },
                                onPlayFullscreen = {
                                    activeMenuCardId = null
                                    viewModel.playPornhubVideo(item, startInFullscreen = true)
                                },
                                onQuickSaveToVault = {
                                    activeMenuCardId = null
                                    viewModel.quickSavePornhubVideoToVault(item) { _, msg ->
                                        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                    }
                                },
                                onUploaderClick = {
                                    activeMenuCardId = null
                                    viewModel.openPornhubCreatorFromCard(item)
                                },
                                onPerformerClick = { perfName, perfUrl, perfAvatar ->
                                    activeMenuCardId = null
                                    viewModel.openPornhubProfile(perfName, perfUrl, perfAvatar)
                                },
                                onRelatedClick = {
                                    activeMenuCardId = null
                                    viewModel.openPornhubRelatedVideos(item)
                                },
                                resolvingStatus = if (isResolvingThisCard) resolvingStatus else null,
                                isResolvingThisCard = isResolvingThisCard,
                                resolutionError = if (isResolvingThisCard) videoResolutionError else null,
                                onDismissResolutionError = { viewModel.dismissVideoError() },
                                inlinePlayback = inlineForThisCard,
                                onCloseInlineVideo = { viewModel.closeInlineVideo(cardKey) },
                                onFullscreenInlineVideo = { posMs ->
                                    viewModel.openFullscreenFromInline(cardKey, posMs, startInLandscape = true)
                                },
                                onFullscreenInlineVideoWithMode = { posMs, landscape ->
                                    viewModel.openFullscreenFromInline(cardKey, posMs, startInLandscape = landscape)
                                },
                                onEnterPipInlineVideo = { posMs ->
                                    viewModel.enterPipFromInline(cardKey, posMs)
                                },
                                exoPlayer = viewModel.sharedPlayerManager.getPlayer(),
                                enableVideoPlayerGestures = currentSettings.enableVideoPlayerGestures,
                                lockInlinePlayerPortrait = currentSettings.lockInlinePlayerPortrait
                            )
                        }

                        if (isLoadingMore) {
                            item(key = "pornhub_loading_more") {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 18.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    HorizontalBubbleLoadingAnimation(
                                        bubbleColor = accent,
                                        bubbleCount = 4,
                                        bubbleSize = 10.dp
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

@Composable
private fun PornhubActorProfileHeader(
    profileName: String,
    details: PornhubProfileDetails?,
    loadedVideosCount: Int,
    isHeaderExpanded: Boolean,
    selectedSort: PornhubProfileSort,
    onSelectSort: (PornhubProfileSort) -> Unit
) {
    val context = LocalContext.current
    val palette = LocalVaultPalette.current
    val accent = LocalAccentColor.current
    val isBetaTest = LocalBetaTestPrivacy.current

    val avatarUrl = details?.avatarUrl?.trim().orEmpty()
    val displayTitle = details?.name?.takeIf { it.isNotBlank() } ?: profileName.ifBlank { "Creator" }

    Surface(
        color = palette.bg,
        shadowElevation = 0.dp,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("pornhub_actor_profile_header")
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            AnimatedVisibility(
                visible = isHeaderExpanded,
                enter = expandVertically(
                    animationSpec = spring(
                        stiffness = Spring.StiffnessMediumLow,
                        dampingRatio = Spring.DampingRatioNoBouncy
                    )
                ) + fadeIn(animationSpec = tween(160)),
                exit = shrinkVertically(
                    animationSpec = spring(
                        stiffness = Spring.StiffnessMediumLow,
                        dampingRatio = Spring.DampingRatioNoBouncy
                    )
                ) + fadeOut(animationSpec = tween(140))
            ) {
                // Actor scenes style: Horizontal Row with circular avatar on left & clean name on right
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(84.dp)
                            .clip(CircleShape)
                            .border(2.dp, accent, CircleShape)
                            .background(palette.cardBg),
                        contentAlignment = Alignment.Center
                    ) {
                        if (avatarUrl.isNotEmpty()) {
                            AsyncImage(
                                model = ImageRequest.Builder(context)
                                    .data(avatarUrl)
                                    .crossfade(150)
                                    .allowHardware(true)
                                    .build(),
                                contentDescription = displayTitle,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .privacyImageBlur(isBetaTest)
                            )
                        } else {
                            Text(
                                text = displayTitle.take(2).uppercase(),
                                color = accent,
                                fontWeight = FontWeight.Bold,
                                fontSize = 24.sp
                            )
                        }
                    }

                    Spacer(modifier = Modifier.width(18.dp))

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text(
                            text = displayTitle,
                            style = MaterialTheme.typography.titleLarge.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 22.sp
                            ),
                            color = palette.textPrimary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // Profile Video Sort Chips Row (Newest / Most Viewed / Top Rated / Longest)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                PornhubProfileSort.entries.forEach { sortOption ->
                    val isSelected = selectedSort == sortOption
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(if (isSelected) accent else palette.cardBg)
                            .border(
                                width = 1.dp,
                                color = if (isSelected) accent else palette.border,
                                shape = CircleShape
                            )
                            .clickable { onSelectSort(sortOption) }
                            .padding(horizontal = 14.dp, vertical = 6.dp)
                            .testTag("pornhub_profile_sort_${sortOption.name.lowercase()}"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = sortOption.displayName,
                            color = if (isSelected) Color.White else palette.textSecondary,
                            fontSize = 12.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PornhubVideoCard(
    item: PornhubVideoItem,
    isActiveCard: Boolean,
    isSaved: Boolean,
    isSaving: Boolean,
    onActivate: () -> Unit,
    onDismissActive: () -> Unit,
    onPlayInline: () -> Unit,
    onPlayFullscreen: () -> Unit,
    onQuickSaveToVault: () -> Unit,
    onUploaderClick: () -> Unit,
    onPerformerClick: (name: String, profileUrl: String?, avatarUrl: String?) -> Unit,
    onRelatedClick: () -> Unit,
    resolvingStatus: String?,
    isResolvingThisCard: Boolean,
    resolutionError: String?,
    onDismissResolutionError: () -> Unit,
    inlinePlayback: ActiveInlineVideoPlayback?,
    onCloseInlineVideo: () -> Unit,
    onFullscreenInlineVideo: (positionMs: Long) -> Unit,
    onFullscreenInlineVideoWithMode: (positionMs: Long, startInLandscape: Boolean) -> Unit,
    onEnterPipInlineVideo: (positionMs: Long) -> Unit,
    exoPlayer: androidx.media3.exoplayer.ExoPlayer?,
    enableVideoPlayerGestures: Boolean,
    lockInlinePlayerPortrait: Boolean,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val palette = LocalVaultPalette.current
    val accent = LocalAccentColor.current
    val haptic = LocalHapticFeedback.current
    val isBetaTest = LocalBetaTestPrivacy.current

    val candidateUrls = remember(item.coverUrl, item.fallbackCoverUrl) {
        com.example.network.CoverImageResolver.buildCoverFallbackChain(
            primaryUrl = item.coverUrl,
            fallbackUrl = item.fallbackCoverUrl
        )
    }
    var candidateIndex by remember(item.id, item.coverUrl) { androidx.compose.runtime.mutableIntStateOf(0) }
    val activeCoverUrl = candidateUrls.getOrNull(candidateIndex) ?: item.coverUrl

    var isImageLoaded by remember(activeCoverUrl) { mutableStateOf(false) }
    var isImageError by remember(activeCoverUrl) { mutableStateOf(false) }
    var isAnyActionButtonPressed by remember { mutableStateOf(false) }
    var isActorsMenuMode by remember(item.id) { mutableStateOf(false) }
    var isPreviewTrailerActive by remember(item.id) { mutableStateOf(false) }

    if (isActiveCard || inlinePlayback != null || isResolvingThisCard) {
        if (isPreviewTrailerActive) isPreviewTrailerActive = false
    }

    LaunchedEffect(isActiveCard, inlinePlayback, isResolvingThisCard) {
        if (!isActiveCard) {
            isActorsMenuMode = false
            isAnyActionButtonPressed = false
        }
        if (isActiveCard || inlinePlayback != null || isResolvingThisCard) {
            isPreviewTrailerActive = false
        }
    }

    val namedPerformers = remember(item.performers, item.uploaderName, item.uploaderUrl) {
        val fromChips = item.performers.filter {
            it.name.isNotBlank() && !it.name.equals("PornHub", ignoreCase = true)
        }
        if (fromChips.isNotEmpty()) {
            fromChips
        } else {
            val validUploader = item.uploaderName.trim().takeIf {
                it.isNotBlank() && !it.equals("PornHub", ignoreCase = true)
            }
            if (validUploader != null) {
                listOf(
                    com.example.network.PornhubPerformerChip(
                        name = validUploader,
                        profileUrl = item.uploaderUrl
                    )
                )
            } else {
                emptyList()
            }
        }
    }

    val primaryActor = namedPerformers.firstOrNull()
    val savedActorIndex = com.example.ui.components.LocalSavedActorIndex.current

    val preparedActors = remember(namedPerformers, savedActorIndex) {
        namedPerformers.mapIndexed { idx, chip ->
            val savedEntity = savedActorIndex.find(name = chip.name)
            val framing = com.example.data.util.ActorPhotoFraming.resolveFraming(
                savedActor = savedEntity,
                fallbackImageUrl = chip.avatarUrl
            )
            PreparedCardActor(
                realId = "$idx:${chip.name}",
                name = chip.name,
                img = framing.imageUrl,
                zoom = framing.zoom,
                biasX = framing.biasX,
                biasY = framing.biasY
            )
        }
    }

    val menuProgress by animateFloatAsState(
        targetValue = if (isActiveCard) 1f else 0f,
        animationSpec = if (isActiveCard) {
            tween(durationMillis = 380, easing = CubicBezierEasing(0.16f, 1.0f, 0.3f, 1.0f))
        } else {
            tween(durationMillis = 240, easing = FastOutLinearInEasing)
        },
        label = "pornhub_card_menu_progress"
    )

    val isOverlayVisible by remember {
        derivedStateOf { menuProgress > 0.001f }
    }

    val coverZoomScale by animateFloatAsState(
        targetValue = when {
            !isActiveCard -> 1.0f
            isAnyActionButtonPressed -> 1.075f
            else -> 1.05f
        },
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessLow
        ),
        label = "pornhub_cover_zoom"
    )

    val coverImageAlpha by animateFloatAsState(
        targetValue = if (isImageLoaded && !isImageError) 1f else 0f,
        animationSpec = tween(
            durationMillis = 360,
            easing = CubicBezierEasing(0.22f, 1.0f, 0.36f, 1.0f)
        ),
        label = "pornhub_cover_alpha"
    )

    val coverRevealScale by animateFloatAsState(
        targetValue = if (isImageLoaded && !isImageError) 1f else 0.985f,
        animationSpec = tween(
            durationMillis = 380,
            easing = CubicBezierEasing(0.22f, 1.0f, 0.36f, 1.0f)
        ),
        label = "pornhub_cover_scale"
    )

    val inlinePlayerAlpha by animateFloatAsState(
        targetValue = if (inlinePlayback != null) 1f else 0f,
        animationSpec = tween(
            durationMillis = if (inlinePlayback != null) 280 else 220,
            easing = FastOutSlowInEasing
        ),
        label = "pornhub_inline_player_alpha"
    )

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clipToBounds()
            .testTag("pornhub_card_${item.id}")
    ) {
        // 1. 16:9 Unobstructed Cover & Inline Video Container (matching LinkCard DNA)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .background(palette.surface)
                .clipToBounds()
                .pointerInput(item.id, item.previewVideoUrl, inlinePlayback, isResolvingThisCard, isActiveCard, isPreviewTrailerActive) {
                    if (inlinePlayback != null || isResolvingThisCard) return@pointerInput
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        var totalDragX = 0f
                        var totalDragY = 0f
                        var isHorizontalGesture = false
                        var isVerticalGesture = false

                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break

                            if (!change.pressed) {
                                // Finger lifted - if no directional drag occurred, handle as a clean tap
                                if (!isHorizontalGesture && !isVerticalGesture) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    if (isPreviewTrailerActive) {
                                        isPreviewTrailerActive = false
                                    } else if (isActiveCard) {
                                        isActorsMenuMode = false
                                        onDismissActive()
                                    } else {
                                        isActorsMenuMode = false
                                        onActivate()
                                    }
                                }
                                break
                            }

                            val deltaX = change.position.x - change.previousPosition.x
                            val deltaY = change.position.y - change.previousPosition.y
                            totalDragX += deltaX
                            totalDragY += deltaY

                            if (!isHorizontalGesture && !isVerticalGesture) {
                                val absX = kotlin.math.abs(totalDragX)
                                val absY = kotlin.math.abs(totalDragY)
                                // Dominant horizontal swipe (from right to left or left to right)
                                if (absX > 20f && absX > absY * 1.2f) {
                                    isHorizontalGesture = true
                                    change.consume()
                                    if (!item.previewVideoUrl.isNullOrBlank() && !isPreviewTrailerActive) {
                                        isPreviewTrailerActive = true
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    }
                                } else if (absY > 20f && absY > absX) {
                                    isVerticalGesture = true
                                    // Vertical scroll detected - leave unconsumed for smooth LazyColumn scrolling
                                }
                            } else if (isHorizontalGesture) {
                                change.consume()
                                if (!item.previewVideoUrl.isNullOrBlank() && !isPreviewTrailerActive) {
                                    val absX = kotlin.math.abs(totalDragX)
                                    if (absX > 20f) {
                                        isPreviewTrailerActive = true
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    }
                                }
                            }
                        }
                    }
                }
        ) {
            if (inlinePlayback == null && !isResolvingThisCard) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            transformOrigin = TransformOrigin.Center
                            scaleX = coverZoomScale
                            scaleY = coverZoomScale
                        }
                ) {
                    if (coverImageAlpha < 0.99f && activeCoverUrl.isNotEmpty() && !isImageError) {
                        val shimmerBrush = ShimmerBrush(targetValue = 900f)
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer { alpha = 1f - coverImageAlpha }
                                .background(palette.cardBg)
                                .background(shimmerBrush)
                        )
                    }

                    if (activeCoverUrl.isNotEmpty() && !isImageError) {
                        AsyncImage(
                            model = ImageRequest.Builder(context)
                                .data(activeCoverUrl)
                                .crossfade(false)
                                .allowHardware(true)
                                .memoryCacheKey(activeCoverUrl)
                                .diskCacheKey(activeCoverUrl)
                                .build(),
                            contentDescription = item.title,
                            contentScale = ContentScale.Crop,
                            onSuccess = {
                                isImageLoaded = true
                                isImageError = false
                            },
                            onError = {
                                if (candidateIndex + 1 < candidateUrls.size) {
                                    candidateIndex++
                                } else {
                                    isImageLoaded = true
                                    isImageError = true
                                }
                            },
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    alpha = coverImageAlpha
                                    scaleX = coverRevealScale
                                    scaleY = coverRevealScale
                                }
                                .privacyImageBlur(isBetaTest)
                                .then(
                                    if (menuProgress > 0.01f) {
                                        Modifier.blur(
                                            radius = (8f * menuProgress).dp,
                                            edgeTreatment = BlurredEdgeTreatment.Rectangle
                                        )
                                    } else Modifier
                                )
                        )
                        if (isBetaTest) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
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
                                modifier = Modifier.size(48.dp)
                            )
                        }
                    }
                }
            }

            // Staggered Circle Action Overlay or Multi-Actor Overlay when Card is Tapped
            if (inlinePlayback == null) {
                if (menuProgress > 0.001f) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer { alpha = menuProgress }
                            .background(VaultScrims.Overlay)
                            .clickable(
                                enabled = isActiveCard,
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                isActorsMenuMode = false
                                onDismissActive()
                            }
                    )
                }

                if (isOverlayVisible) {
                    CompositionLocalProvider(
                        LocalActionsInteractive provides isActiveCard,
                        LocalActionMenuProgress provides menuProgress,
                        LocalActionButtonPressed provides { pressed -> isAnyActionButtonPressed = pressed }
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .align(Alignment.Center)
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            if (isActorsMenuMode && preparedActors.size > 1) {
                                ActorsActionMenu(
                                    actors = preparedActors,
                                    onActorClick = { actorKey ->
                                        val idx = actorKey.substringBefore(':').toIntOrNull() ?: 0
                                        val chip = namedPerformers.getOrNull(idx) ?: primaryActor
                                        isActorsMenuMode = false
                                        onDismissActive()
                                        if (chip != null) {
                                            onPerformerClick(chip.name, chip.profileUrl, chip.avatarUrl)
                                        }
                                    }
                                )
                            } else {
                                val totalButtons = 5
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState())
                                        .padding(horizontal = 8.dp, vertical = 4.dp),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    // 1. Inline Play
                                    ActionCircleButton(
                                        label = "Play",
                                        color = BtnColors.Url,
                                        iconVector = appIcon(AppIconRole.PLAY),
                                        onClick = onPlayInline,
                                        modifier = Modifier.staggeredActionEntrance(menuProgress, 0, totalButtons)
                                    )

                                    // 2. Fullscreen Play
                                    ActionCircleButton(
                                        label = "Full",
                                        color = BtnColors.Magnet,
                                        text = "HD",
                                        onClick = onPlayFullscreen,
                                        modifier = Modifier.staggeredActionEntrance(menuProgress, 1, totalButtons)
                                    )

                                    // 3. One-Tap Save to Vault
                                    ActionCircleButton(
                                        label = when {
                                            isSaving -> "Saving"
                                            isSaved -> "Saved"
                                            else -> "Save"
                                        },
                                        color = if (isSaved) BtnColors.Edit else BtnColors.Save,
                                        iconVector = appIcon(AppIconRole.BOOKMARK, isActive = isSaved),
                                        enabled = !isSaving,
                                        onClick = onQuickSaveToVault,
                                        modifier = Modifier.staggeredActionEntrance(menuProgress, 2, totalButtons)
                                    )

                                    // 4. Open Performer / Channel Profile
                                    ActionCircleButton(
                                        label = "Creator",
                                        color = BtnColors.Hd,
                                        iconVector = appIcon(AppIconRole.ACTOR),
                                        onClick = onUploaderClick,
                                        modifier = Modifier.staggeredActionEntrance(menuProgress, 3, totalButtons)
                                    )

                                    // 5. Related Videos for this Scene
                                    ActionCircleButton(
                                        label = "Related",
                                        color = BtnColors.K4,
                                        iconVector = appIcon(AppIconRole.VIDEO_LIBRARY),
                                        onClick = onRelatedClick,
                                        modifier = Modifier.staggeredActionEntrance(menuProgress, 4, totalButtons)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Lightweight Looping Trailer Player Layer (Horizontal Swipe Gesture on Cover)
            if (isPreviewTrailerActive && !item.previewVideoUrl.isNullOrBlank() && inlinePlayback == null && !isResolvingThisCard) {
                PornhubTrailerPlayer(
                    previewUrl = item.previewVideoUrl,
                    modifier = Modifier.fillMaxSize()
                )
            }

            // Inline Video Player Layer
            if (inlinePlayback != null) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = inlinePlayerAlpha }
                ) {
                    InlineCardPlayer(
                        title = inlinePlayback.title,
                        qualities = inlinePlayback.qualities,
                        subtitles = inlinePlayback.subtitles,
                        defaultHeaders = inlinePlayback.headers,
                        initialPositionMs = inlinePlayback.initialPositionMs,
                        exoPlayer = exoPlayer,
                        enableGestures = enableVideoPlayerGestures,
                        lockInlinePortrait = lockInlinePlayerPortrait,
                        onClose = onCloseInlineVideo,
                        onFullscreen = onFullscreenInlineVideo,
                        onFullscreenWithMode = onFullscreenInlineVideoWithMode,
                        onEnterPip = onEnterPipInlineVideo,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }

            // Inline Resolution Loading / Error Layer
            if (isResolvingThisCard && resolvingStatus != null) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(palette.surface)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {}
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    AppLottieLoadingAnimation(
                        modifier = Modifier
                            .size(70.dp)
                            .align(Alignment.Center)
                    )
                    if (resolvingStatus.isNotBlank()) {
                        Text(
                            text = resolvingStatus,
                            color = palette.textPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.Center,
                            lineHeight = 16.sp,
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .padding(bottom = 12.dp, start = 16.dp, end = 16.dp)
                        )
                    }
                }
            } else if (isResolvingThisCard && resolutionError != null) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(palette.surface)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {}
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.padding(20.dp)
                    ) {
                        Icon(
                            imageVector = appIcon(AppIconRole.ERROR),
                            contentDescription = "Resolution Error",
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(36.dp)
                        )
                        Text(
                            text = resolutionError,
                            color = palette.textPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            textAlign = TextAlign.Center,
                            lineHeight = 16.sp,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis
                        )
                        Button(
                            onClick = onDismissResolutionError,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = accent,
                                contentColor = Color.White
                            ),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp)
                        ) {
                            Text("OK", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        // 2. Two-Row Metadata Container (100% identical to LinkCard on HomeScreen: Actor | Studio: PornHub / Title | Date)
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = palette.surface
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 13.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    // Row 1: Top-Left (Actor + Multi-Actor Button) | Top-Right (Studio : PornHub)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (primaryActor == null) {
                            Text(
                                text = "Scene",
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 0.15.sp
                                ),
                                color = palette.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .weight(1f, fill = false)
                                    .clip(RoundedCornerShape(4.dp))
                                    .clickable {
                                        isActorsMenuMode = false
                                        onDismissActive()
                                        onUploaderClick()
                                    }
                                    .padding(horizontal = 2.dp, vertical = 2.dp)
                                    .testTag("pornhub_actor_${item.id}")
                            )
                        } else {
                            Row(
                                modifier = Modifier.weight(1f, fill = false),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = primaryActor.name,
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        fontWeight = FontWeight.Bold,
                                        letterSpacing = 0.15.sp
                                    ),
                                    color = accent,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier
                                        .clickable {
                                            isActorsMenuMode = false
                                            onDismissActive()
                                            onPerformerClick(
                                                primaryActor.name,
                                                primaryActor.profileUrl ?: item.uploaderUrl,
                                                primaryActor.avatarUrl
                                            )
                                        }
                                        .padding(horizontal = 2.dp, vertical = 2.dp)
                                        .weight(1f, fill = false)
                                        .testTag("pornhub_actor_${item.id}")
                                )

                                if (namedPerformers.size > 1) {
                                    Spacer(modifier = Modifier.width(4.dp))

                                    Box(
                                        modifier = Modifier
                                            .size(36.dp)
                                            .clip(CircleShape)
                                            .clickable {
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                if (isActiveCard && isActorsMenuMode) {
                                                    isActorsMenuMode = false
                                                    onDismissActive()
                                                } else {
                                                    isActorsMenuMode = true
                                                    onActivate()
                                                }
                                            }
                                            .testTag("pornhub_more_actors_${item.id}"),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = appIcon(AppIconRole.USER_GROUP),
                                            contentDescription = "More Actors",
                                            tint = accent,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.width(12.dp))

                        val studioText = item.studioName.ifBlank { "PornHub" }
                        Text(
                            text = studioText,
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontWeight = FontWeight.Normal,
                                letterSpacing = 0.2.sp
                            ),
                            color = palette.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.End,
                            modifier = Modifier
                                .weight(1f, fill = false)
                                .padding(horizontal = 2.dp, vertical = 2.dp)
                        )
                    }

                    // Row 2: Bottom-Left (Title) | Bottom-Right (Date)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = item.title,
                            style = MaterialTheme.typography.bodyLarge.copy(
                                fontWeight = FontWeight.Normal,
                                lineHeight = 20.sp
                            ),
                            color = palette.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )

                        val displayDate = item.formattedDate.ifBlank {
                            com.example.network.PornhubScraper.formatRawPornhubDate(item.uploadDateText).second
                        }
                        if (displayDate.isNotEmpty()) {
                            Spacer(modifier = Modifier.width(12.dp))

                            Text(
                                text = displayDate,
                                style = MaterialTheme.typography.bodySmall.copy(
                                    letterSpacing = 0.25.sp
                                ),
                                color = palette.textSecondary,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun PornhubTrailerPlayer(
    previewUrl: String,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var isReady by remember { mutableStateOf(false) }

    val exoPlayer = remember(previewUrl) {
        val mediaSource = PlayerFactory.buildMediaSource(
            context = context,
            rawUrl = previewUrl,
            headers = mapOf(
                "Referer" to "https://www.pornhub.com/",
                "Origin" to "https://www.pornhub.com"
            )
        )
        PlayerFactory.createPlayer(context).apply {
            volume = 0f // Muted for preview playback
            repeatMode = Player.REPEAT_MODE_ALL
            setMediaSource(mediaSource)
            prepare()
            playWhenReady = true
        }
    }

    var playerViewRef by remember { mutableStateOf<PlayerView?>(null) }

    DisposableEffect(exoPlayer, lifecycleOwner) {
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_READY) {
                    isReady = true
                }
            }
        }
        val lifecycleObserver = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> exoPlayer.pause()
                Lifecycle.Event.ON_RESUME -> exoPlayer.play()
                else -> {}
            }
        }
        exoPlayer.addListener(listener)
        lifecycleOwner.lifecycle.addObserver(lifecycleObserver)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(lifecycleObserver)
            exoPlayer.removeListener(listener)
            playerViewRef?.player = null
            exoPlayer.playWhenReady = false
            exoPlayer.stop()
            exoPlayer.clearVideoSurface()
            exoPlayer.release()
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    player = exoPlayer
                    useController = false
                    setKeepContentOnPlayerReset(false)
                    resizeMode = AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                    layoutParams = FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                    playerViewRef = this
                }
            },
            update = { view ->
                playerViewRef = view
                if (view.player !== exoPlayer) {
                    view.player = exoPlayer
                }
            },
            modifier = Modifier.fillMaxSize()
        )

        if (!isReady) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.35f)),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(26.dp),
                    color = Color.White,
                    strokeWidth = 2.dp
                )
            }
        }
    }
}
