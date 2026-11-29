package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import com.example.ui.ScreenState
import com.example.ui.components.scrollToTopAndReset
import kotlinx.coroutines.flow.distinctUntilChanged
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.network.KanimeSortOrder
import com.example.network.KstreamMediaItem
import com.example.ui.MainViewModel
import com.example.ui.components.AppLottieLoadingAnimation
import com.example.ui.components.AppTophead
import com.example.ui.components.LocalCardEdgeEffectEnabled
import com.example.ui.components.NavIconType
import com.example.ui.components.ShimmerBrush
import com.example.ui.components.cardEdgeEffect
import com.example.ui.components.vaultTopGlow
import com.example.ui.theme.LocalAccentColor
import com.example.ui.theme.LocalBetaTestPrivacy
import com.example.ui.theme.LocalVaultPalette
import com.example.ui.theme.icons.AppIconRole
import com.example.ui.theme.icons.appIcon
import com.example.ui.theme.privacyImageBlur

internal const val KANIME_POSTER_ASPECT_RATIO = 268f / 394f
internal val KANIME_POSTER_CORNER_RADIUS = 12.dp
internal val KANIME_POSTER_TITLE_GAP = 6.dp
internal val KANIME_POSTER_TITLE_SLOT_HEIGHT = 20.dp
private val KANIME_CAROUSEL_CARD_WIDTH = 134.dp

internal fun KanimeSortOrder.iconRole(): AppIconRole = when (this) {
    KanimeSortOrder.RECENTLY_UPLOADED -> AppIconRole.UPLOAD
    KanimeSortOrder.RECENTLY_RELEASED -> AppIconRole.CALENDAR
    KanimeSortOrder.OLDEST_UPLOADS -> AppIconRole.HISTORY
    KanimeSortOrder.OLDEST_RELEASES -> AppIconRole.COMPRESS
    KanimeSortOrder.VIEW_COUNT -> AppIconRole.VISIBILITY
    KanimeSortOrder.AZ -> AppIconRole.SORT_ASC
    KanimeSortOrder.ZA -> AppIconRole.SORT_DESC
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun KanimeScreen(
    viewModel: MainViewModel,
    onOpenDrawer: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val palette = LocalVaultPalette.current
    val accent = LocalAccentColor.current

    val currentScreen by viewModel.screenState.collectAsStateWithLifecycle()
    val isKanimeActive = currentScreen is ScreenState.Kanime

    val catalogStates by viewModel.kanimeCatalogStates.collectAsStateWithLifecycle()
    val searchFeed by viewModel.kanimeFeed.collectAsStateWithLifecycle()
    val isSearchLoading by viewModel.isKanimeLoading.collectAsStateWithLifecycle()
    val isSearchLoadingMore by viewModel.isKanimeLoadingMore.collectAsStateWithLifecycle()
    val searchError by viewModel.kanimeError.collectAsStateWithLifecycle()
    val searchCanLoadMore by viewModel.kanimeCanLoadMore.collectAsStateWithLifecycle()
    val currentSearchQuery by viewModel.kanimeSearchQuery.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()

    var isSearchExpanded by remember { mutableStateOf(false) }
    var searchInput by remember { mutableStateOf(currentSearchQuery) }
    var isManualRefreshing by remember { mutableStateOf(false) }
    var hasRequestedInitialLoad by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(currentSearchQuery) {
        searchInput = currentSearchQuery
    }

    val transitionSettledState = com.example.ui.components.LocalScreenTransitionSettledState.current

    // Lazy-load Kanime catalogues on first actual visit to this tab so app startup stays lightweight
    LaunchedEffect(isKanimeActive) {
        if (isKanimeActive && !hasRequestedInitialLoad) {
            com.example.ui.components.awaitScreenTransitionSettled(transitionSettledState)
            hasRequestedInitialLoad = true
            viewModel.loadAllKanimeCatalogs(forceRefresh = false)
        }
    }

    val anyCatalogLoading = remember(catalogStates) {
        KanimeSortOrder.entries.any { catalogStates[it]?.isLoading == true }
    }
    LaunchedEffect(anyCatalogLoading) {
        if (!anyCatalogLoading) {
            isManualRefreshing = false
        }
    }

    // Handle back button strictly when Kanime tab is active
    BackHandler(enabled = isKanimeActive && (isSearchExpanded || currentSearchQuery.isNotEmpty())) {
        if (isSearchExpanded) {
            isSearchExpanded = false
            searchInput = currentSearchQuery
        } else if (currentSearchQuery.isNotEmpty()) {
            searchInput = ""
            viewModel.setKanimeSearchQuery("")
        }
    }

    val isSearchMode = currentSearchQuery.isNotBlank()
    val navBottomPadding = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val bottomBarClearancePadding = 108.dp + navBottomPadding

    val verticalScrollKey = "kanime_catalogs_vertical"
    val verticalListState = com.example.ui.components.rememberRestorableLazyListState(
        scrollKey = verticalScrollKey,
        viewModel = viewModel,
        itemCount = KanimeSortOrder.entries.size
    )

    val searchScrollKey = "kanime_search_grid"
    val searchGridState = com.example.ui.components.rememberRestorableLazyGridState(
        scrollKey = searchScrollKey,
        viewModel = viewModel,
        itemCount = searchFeed.size,
        isLoading = isSearchLoading,
        resetKey = currentSearchQuery.trim().lowercase()
    )

    LaunchedEffect(Unit) {
        viewModel.scrollToTopEvents.collect { targetTab ->
            if (targetTab == "kanime") {
                if (isSearchExpanded) {
                    isSearchExpanded = false
                    searchInput = currentSearchQuery
                } else if (viewModel.kanimeSearchQuery.value.isNotBlank()) {
                    searchGridState.scrollToTopAndReset(searchScrollKey, viewModel)
                } else {
                    verticalListState.scrollToTopAndReset(verticalScrollKey, viewModel)
                }
            }
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = palette.bg,
        contentWindowInsets = WindowInsets.statusBars,
        topBar = {
            AppTophead(
                title = if (isSearchMode) "Kanime: \"$currentSearchQuery\"" else "Kanime",
                navIconType = NavIconType.DRAWER,
                onNavClick = onOpenDrawer,
                navTestTag = "kanime_drawer_button",
                searchQuery = searchInput,
                onSearchQueryChange = { newText ->
                    searchInput = newText
                    if (!isSearchExpanded && newText.isEmpty() && currentSearchQuery.isNotEmpty()) {
                        viewModel.setKanimeSearchQuery("")
                    }
                },
                isSearchExpanded = isSearchExpanded,
                onSearchExpandedChange = { expanded ->
                    isSearchExpanded = expanded
                    if (!expanded && searchInput.isEmpty() && currentSearchQuery.isNotEmpty()) {
                        viewModel.setKanimeSearchQuery("")
                    }
                },
                searchPlaceholder = "Search Kanime...",
                searchTestTag = "kanime_header_search_input",
                onSearchSubmit = {
                    isSearchExpanded = false
                    viewModel.setKanimeSearchQuery(searchInput)
                },
                enableBackHandler = false,
                showBorder = false,
                actions = {
                    if (isSearchMode) {
                        IconButton(
                            onClick = {
                                searchInput = ""
                                viewModel.setKanimeSearchQuery("")
                            },
                            modifier = Modifier.testTag("kanime_clear_active_search_button")
                        ) {
                            Icon(
                                imageVector = appIcon(AppIconRole.CANCEL_CLOSE),
                                contentDescription = "Clear active search",
                                tint = palette.textSecondary
                            )
                        }
                    }

                    com.example.ui.components.TopheadSearchActionButton(
                        isExpanded = isSearchExpanded || isSearchMode,
                        onToggle = {
                            if (isSearchExpanded) {
                                isSearchExpanded = false
                                searchInput = currentSearchQuery
                            } else {
                                isSearchExpanded = true
                            }
                        },
                        contentDescription = "Search Kanime",
                        testTag = "kanime_search_action_button"
                    )
                }
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = innerPadding.calculateTopPadding())
        ) {
            // Catalogues Carousels Feed (visible when not searching)
            AnimatedVisibility(
                visible = !isSearchMode,
                enter = expandVertically(
                    animationSpec = spring(
                        stiffness = Spring.StiffnessMediumLow,
                        dampingRatio = Spring.DampingRatioNoBouncy
                    ),
                    expandFrom = Alignment.Top
                ) + fadeIn(tween(220)),
                exit = shrinkVertically(
                    animationSpec = spring(
                        stiffness = Spring.StiffnessMediumLow,
                        dampingRatio = Spring.DampingRatioNoBouncy
                    ),
                    shrinkTowards = Alignment.Top
                ) + fadeOut(tween(180))
            ) {
                val pullRefreshState = rememberPullToRefreshState()
                PullToRefreshBox(
                    state = pullRefreshState,
                    isRefreshing = isManualRefreshing,
                    onRefresh = {
                        isManualRefreshing = true
                        viewModel.loadAllKanimeCatalogs(forceRefresh = true)
                    },
                    indicator = {
                        PullToRefreshDefaults.Indicator(
                            state = pullRefreshState,
                            isRefreshing = isManualRefreshing,
                            containerColor = palette.dialogBg,
                            color = accent,
                            modifier = Modifier.align(Alignment.TopCenter)
                        )
                    },
                    modifier = Modifier.fillMaxSize()
                ) {
                    LazyColumn(
                        state = verticalListState,
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("kanime_catalog_list"),
                        contentPadding = PaddingValues(
                            top = 12.dp,
                            bottom = bottomBarClearancePadding
                        ),
                        verticalArrangement = Arrangement.spacedBy(24.dp)
                    ) {
                        items(KanimeSortOrder.entries, key = { it.name }) { order ->
                            val state = catalogStates[order]
                                ?: MainViewModel.KanimeCatalogFeedState(isLoading = true)
                            val rowScrollKey = "kanime_catalog_row_${order.name}"

                            KanimeCatalogCarouselSection(
                                order = order,
                                state = state,
                                showCatalogIcons = settings.showKanimeCatalogIcons,
                                onHeaderClick = { viewModel.openKanimeCatalog(order) },
                                onItemClick = { item -> viewModel.openKanimeItem(item) },
                                onLoadMore = { viewModel.loadMoreKanimeCatalog(order) },
                                onRetry = { viewModel.loadKanimeCatalog(order = order, forceRefresh = true) },
                                initialScroll = viewModel.getScrollPosition(rowScrollKey),
                                onSaveScroll = { idx, off ->
                                    viewModel.saveScrollPosition(rowScrollKey, idx, off)
                                }
                            )
                        }
                    }
                }
            }

            // Search Results 2-Column Grid (visible when a search query is active)
            AnimatedVisibility(
                visible = isSearchMode,
                enter = expandVertically(
                    animationSpec = spring(
                        stiffness = Spring.StiffnessMediumLow,
                        dampingRatio = Spring.DampingRatioNoBouncy
                    ),
                    expandFrom = Alignment.Top
                ) + fadeIn(tween(220)),
                exit = shrinkVertically(
                    animationSpec = spring(
                        stiffness = Spring.StiffnessMediumLow,
                        dampingRatio = Spring.DampingRatioNoBouncy
                    ),
                    shrinkTowards = Alignment.Top
                ) + fadeOut(tween(180))
            ) {
                val shouldLoadMoreSearch by remember(
                    searchGridState,
                    searchFeed.size,
                    searchCanLoadMore,
                    isSearchLoading,
                    isSearchLoadingMore
                ) {
                    derivedStateOf {
                        if (!searchCanLoadMore || isSearchLoading || isSearchLoadingMore || searchFeed.isEmpty()) {
                            false
                        } else {
                            val totalItems = searchGridState.layoutInfo.totalItemsCount
                            val lastVisibleIndex = searchGridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                            totalItems > 0 && lastVisibleIndex >= totalItems - 4
                        }
                    }
                }

                LaunchedEffect(shouldLoadMoreSearch) {
                    if (shouldLoadMoreSearch) {
                        viewModel.loadMoreKanime()
                    }
                }

                when {
                    isSearchLoading && searchFeed.isEmpty() -> {
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(2),
                            userScrollEnabled = false,
                            modifier = Modifier
                                .fillMaxSize()
                                .testTag("kanime_search_skeleton_grid"),
                            contentPadding = PaddingValues(
                                start = 12.dp,
                                end = 12.dp,
                                top = 12.dp,
                                bottom = bottomBarClearancePadding
                            ),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            items(6, key = { "kanime_search_skel_$it" }) {
                                KanimePosterCardSkeleton(modifier = Modifier.fillMaxWidth())
                            }
                        }
                    }

                    searchError != null && searchFeed.isEmpty() -> {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Text(
                                text = searchError ?: "Failed to load search results",
                                color = MaterialTheme.colorScheme.error,
                                fontSize = 14.sp,
                                textAlign = TextAlign.Center
                            )
                            Spacer(modifier = Modifier.height(16.dp))
                            Button(
                                onClick = { viewModel.loadKanimeFeed(forceRefresh = true) },
                                colors = ButtonDefaults.buttonColors(containerColor = accent)
                            ) {
                                Text("Retry", fontWeight = FontWeight.Bold)
                            }
                        }
                    }

                    searchFeed.isEmpty() -> {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "No results found for \"$currentSearchQuery\"",
                                color = palette.textSecondary,
                                fontSize = 14.sp,
                                textAlign = TextAlign.Center
                            )
                        }
                    }

                    else -> {
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(2),
                            state = searchGridState,
                            modifier = Modifier
                                .fillMaxSize()
                                .testTag("kanime_search_results_grid"),
                            contentPadding = PaddingValues(
                                start = 12.dp,
                                end = 12.dp,
                                top = 12.dp,
                                bottom = bottomBarClearancePadding
                            ),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            items(searchFeed, key = { it.id }) { item ->
                                Box(
                                    modifier = Modifier.animateItem(
                                        fadeInSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
                                        fadeOutSpec = tween(durationMillis = 150, easing = FastOutSlowInEasing),
                                        placementSpec = spring(
                                            dampingRatio = Spring.DampingRatioLowBouncy,
                                            stiffness = Spring.StiffnessLow
                                        )
                                    )
                                ) {
                                    KanimeCleanPosterCard(
                                        item = item,
                                        onClick = { viewModel.openKanimeItem(item) },
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }

                            if (isSearchLoadingMore) {
                                val trailingCount = if (searchFeed.size % 2 == 0) 2 else 3
                                items(trailingCount, key = { "kanime_search_more_skel_$it" }) {
                                    KanimePosterCardSkeleton(modifier = Modifier.fillMaxWidth())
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
private fun KanimeCatalogCarouselSection(
    order: KanimeSortOrder,
    state: MainViewModel.KanimeCatalogFeedState,
    showCatalogIcons: Boolean,
    onHeaderClick: () -> Unit,
    onItemClick: (KstreamMediaItem) -> Unit,
    onLoadMore: () -> Unit,
    onRetry: () -> Unit,
    initialScroll: Pair<Int, Int>,
    onSaveScroll: (Int, Int) -> Unit
) {
    val palette = LocalVaultPalette.current
    val accent = LocalAccentColor.current
    val sectionTag = "kanime_section_${order.name.lowercase()}"

    val rowState = rememberLazyListState(
        initialFirstVisibleItemIndex = initialScroll.first,
        initialFirstVisibleItemScrollOffset = initialScroll.second
    )
    val latestOnSaveScroll by rememberUpdatedState(onSaveScroll)
    val latestItemsSize by rememberUpdatedState(state.items.size)
    val latestIsLoading by rememberUpdatedState(state.isLoading)
    var restoredOrder by remember { mutableStateOf<KanimeSortOrder?>(null) }

    LaunchedEffect(order, state.items.isNotEmpty(), state.isLoading) {
        if (restoredOrder != order && !state.isLoading && state.items.isNotEmpty()) {
            val clampedIdx = initialScroll.first.coerceIn(0, state.items.lastIndex)
            val clampedOff = if (clampedIdx == initialScroll.first) initialScroll.second.coerceAtLeast(0) else 0
            if (rowState.firstVisibleItemIndex != clampedIdx ||
                rowState.firstVisibleItemScrollOffset != clampedOff
            ) {
                runCatching { rowState.scrollToItem(clampedIdx, clampedOff) }
            }
            restoredOrder = order
        }
    }

    LaunchedEffect(rowState, order, restoredOrder == order, state.isLoading, state.items.isNotEmpty()) {
        if (restoredOrder == order && !state.isLoading && state.items.isNotEmpty()) {
            snapshotFlow {
                val idx = rowState.firstVisibleItemIndex
                val off = if (rowState.isScrollInProgress) {
                    (rowState.firstVisibleItemScrollOffset / 32) * 32
                } else {
                    rowState.firstVisibleItemScrollOffset
                }
                idx to off
            }.distinctUntilChanged().collect { (index, offset) ->
                if (!latestIsLoading && latestItemsSize > 0) {
                    latestOnSaveScroll(index, offset)
                }
            }
        }
    }

    DisposableEffect(order) {
        onDispose {
            if (restoredOrder == order && !latestIsLoading && latestItemsSize > 0) {
                latestOnSaveScroll(rowState.firstVisibleItemIndex, rowState.firstVisibleItemScrollOffset)
            }
        }
    }

    val shouldTriggerLoadMore by remember(
        rowState,
        state.items.size,
        state.canLoadMore,
        state.isLoading,
        state.isLoadingMore
    ) {
        derivedStateOf {
            if (!state.canLoadMore || state.isLoading || state.isLoadingMore || state.items.isEmpty()) {
                false
            } else {
                val lastVisible = rowState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                lastVisible >= (state.items.size - 3).coerceAtLeast(0)
            }
        }
    }

    LaunchedEffect(shouldTriggerLoadMore) {
        if (shouldTriggerLoadMore) {
            onLoadMore()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(sectionTag),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Section Header (fixed 48dp height; real title stays visible while cards shimmer below)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .padding(start = 16.dp, end = 9.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .clickable(onClick = onHeaderClick),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (showCatalogIcons) {
                    Icon(
                        imageVector = appIcon(order.iconRole()),
                        contentDescription = null,
                        tint = palette.textPrimary,
                        modifier = Modifier
                            .size(18.dp)
                            .testTag("${sectionTag}_icon")
                    )
                }
                Text(
                    text = order.displayName,
                    color = palette.textPrimary,
                    fontSize = 18.sp,
                    lineHeight = 22.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onHeaderClick)
                    .testTag("${sectionTag}_header_button"),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(palette.textPrimary.copy(alpha = 0.08f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = appIcon(AppIconRole.CHEVRON_FORWARD),
                        contentDescription = "View all ${order.displayName}",
                        tint = palette.textPrimary.copy(alpha = 0.85f),
                        modifier = Modifier.size(13.dp)
                    )
                }
            }
        }

        when {
            state.isLoading && state.items.isEmpty() -> {
                LazyRow(
                    userScrollEnabled = false,
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(5, key = { "${sectionTag}_skeleton_$it" }) {
                        KanimePosterCardSkeleton(
                            modifier = Modifier.width(KANIME_CAROUSEL_CARD_WIDTH)
                        )
                    }
                }
            }

            state.items.isEmpty() -> {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .border(1.dp, palette.border, RoundedCornerShape(16.dp))
                        .vaultTopGlow(cornerRadius = 16.dp),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = palette.cardBg)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 18.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = state.error ?: "No titles available in ${order.displayName}",
                                color = palette.textPrimary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "Tap retry to reload ${order.displayName}",
                                color = palette.textMuted,
                                fontSize = 11.5.sp
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        TextButton(
                            onClick = onRetry,
                            shape = CircleShape,
                            colors = ButtonDefaults.textButtonColors(contentColor = accent),
                            modifier = Modifier.testTag("${sectionTag}_retry_button")
                        ) {
                            Text(
                                text = "Retry",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            else -> {
                LazyRow(
                    state = rowState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("${sectionTag}_row"),
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(state.items, key = { it.id }) { item ->
                        KanimeCleanPosterCard(
                            item = item,
                            onClick = { onItemClick(item) },
                            modifier = Modifier.width(KANIME_CAROUSEL_CARD_WIDTH)
                        )
                    }

                    if (state.isLoadingMore) {
                        item(key = "${sectionTag}_loading_more") {
                            KanimePosterCardSkeleton(
                                modifier = Modifier.width(KANIME_CAROUSEL_CARD_WIDTH)
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Clean Poster Card:
 * Poster image matching the 268:394 portrait ratio with ShimmerBrush loading reveal,
 * optional Edge Effect highlight, and single-line title below the card.
 */
@Composable
internal fun KanimeCleanPosterCard(
    item: KstreamMediaItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalVaultPalette.current
    val context = LocalContext.current
    val isBetaTest = LocalBetaTestPrivacy.current
    val edgeEffectEnabled = LocalCardEdgeEffectEnabled.current

    var isImageLoaded by remember(item.posterUrl) { mutableStateOf(false) }
    var isImageError by remember(item.posterUrl) { mutableStateOf(false) }
    var wasMemoryCacheHit by remember(item.posterUrl) { mutableStateOf(false) }

    val imageAlpha = com.example.ui.components.rememberSceneCoverRevealAlpha(
        isImageLoaded = isImageLoaded,
        isImageError = isImageError,
        wasMemoryCacheHit = wasMemoryCacheHit,
        label = "poster_alpha"
    )

    Column(
        modifier = modifier
            .clickable(onClick = onClick)
            .testTag("kanime_poster_card_${item.id}")
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(KANIME_POSTER_ASPECT_RATIO)
                .clip(RoundedCornerShape(KANIME_POSTER_CORNER_RADIUS))
                .background(palette.cardBg)
                .cardEdgeEffect(enabled = edgeEffectEnabled, cornerRadiusDp = 12f),
            contentAlignment = Alignment.Center
        ) {
            if (imageAlpha < 0.99f && !isImageError) {
                val shimmerBrush = ShimmerBrush(targetValue = 900f)
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = 1f - imageAlpha }
                        .background(palette.cardBg)
                        .background(shimmerBrush)
                )
            }

            if (!isImageError) {
                AsyncImage(
                    model = ImageRequest.Builder(context)
                        .data(item.posterUrl)
                        .crossfade(false)
                        .build(),
                    contentDescription = item.title,
                    contentScale = ContentScale.Crop,
                    onSuccess = { state ->
                        if (state.result.dataSource == coil.decode.DataSource.MEMORY_CACHE) {
                            wasMemoryCacheHit = true
                        }
                        isImageLoaded = true
                        isImageError = false
                    },
                    onError = {
                        isImageLoaded = true
                        isImageError = true
                    },
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = imageAlpha }
                        .privacyImageBlur(isBetaTest)
                )
            } else {
                Icon(
                    imageVector = appIcon(AppIconRole.IMAGE),
                    contentDescription = "Image Error",
                    tint = palette.textSecondary.copy(alpha = 0.35f),
                    modifier = Modifier.size(36.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(KANIME_POSTER_TITLE_GAP))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(KANIME_POSTER_TITLE_SLOT_HEIGHT),
            contentAlignment = Alignment.CenterStart
        ) {
            Text(
                text = item.title,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = palette.textPrimary,
                fontSize = 13.sp,
                lineHeight = 18.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
internal fun KanimePosterCardSkeleton(
    modifier: Modifier = Modifier
) {
    val palette = LocalVaultPalette.current
    val shimmerBrush = ShimmerBrush(targetValue = 900f)

    Column(modifier = modifier) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(KANIME_POSTER_ASPECT_RATIO)
                .clip(RoundedCornerShape(KANIME_POSTER_CORNER_RADIUS))
                .background(palette.cardBg)
                .background(shimmerBrush)
        )
        Spacer(modifier = Modifier.height(KANIME_POSTER_TITLE_GAP))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(KANIME_POSTER_TITLE_SLOT_HEIGHT),
            contentAlignment = Alignment.CenterStart
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.76f)
                    .height(12.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(palette.cardBg)
                    .background(shimmerBrush)
            )
        }
    }
}
