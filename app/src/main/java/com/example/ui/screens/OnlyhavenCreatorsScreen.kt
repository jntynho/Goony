package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.network.OnlyhavenSortMode
import com.example.ui.MainViewModel
import com.example.ui.ScreenState
import com.example.ui.components.AppLottieLoadingAnimation
import com.example.ui.components.OnlyhavenModelCard
import com.example.ui.components.OnlyhavenSortBottomSheet
import com.example.ui.components.ScrollToTopButton
import com.example.ui.components.SearchableTophead
import com.example.ui.theme.LocalAccentColor
import com.example.ui.theme.LocalVaultPalette
import com.example.ui.theme.icons.AppIconRole
import com.example.ui.theme.icons.appIcon
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OnlyhavenCreatorsScreen(
    viewModel: MainViewModel,
    onBack: () -> Unit = { viewModel.navigateBack() },
    modifier: Modifier = Modifier
) {
    val palette = LocalVaultPalette.current
    val accent = LocalAccentColor.current
    val coroutineScope = rememberCoroutineScope()

    val creators by viewModel.onlyhavenCreators.collectAsStateWithLifecycle()
    val searchQuery by viewModel.onlyhavenSearchQuery.collectAsStateWithLifecycle()
    val currentSort by viewModel.onlyhavenSortMode.collectAsStateWithLifecycle()
    val isLoading by viewModel.isOnlyhavenLoading.collectAsStateWithLifecycle()
    val isLoadingMore by viewModel.isOnlyhavenLoadingMore.collectAsStateWithLifecycle()
    val canLoadMore by viewModel.onlyhavenCanLoadMore.collectAsStateWithLifecycle()
    val currentPage by viewModel.onlyhavenCurrentPage.collectAsStateWithLifecycle()
    val errorMessage by viewModel.onlyhavenErrorMessage.collectAsStateWithLifecycle()
    val savedCreatorKeys by viewModel.savedCreatorKeys.collectAsStateWithLifecycle()

    var showSortMenu by remember { mutableStateOf(false) }
    var isSearchExpanded by remember { mutableStateOf(false) }
    var isManualRefreshing by remember { mutableStateOf(false) }

    val scrollKey = "onlyhaven_creators_full"
    val initialScroll = remember(scrollKey) { viewModel.getScrollPosition(scrollKey) }
    val gridState = rememberLazyGridState(
        initialFirstVisibleItemIndex = initialScroll.first,
        initialFirstVisibleItemScrollOffset = initialScroll.second
    )
    val pullToRefreshState = rememberPullToRefreshState()

    LaunchedEffect(gridState, scrollKey) {
        snapshotFlow { gridState.firstVisibleItemIndex to gridState.firstVisibleItemScrollOffset }
            .collect { (index, offset) ->
                if (creators.isNotEmpty()) {
                    viewModel.saveScrollPosition(scrollKey, index, offset)
                }
            }
    }

    var previousQuery by rememberSaveable { mutableStateOf(searchQuery) }
    var previousSort by rememberSaveable { mutableStateOf(currentSort.name) }
    var needsScrollToTop by remember { mutableStateOf(false) }

    LaunchedEffect(searchQuery) {
        if (previousQuery != searchQuery) {
            previousQuery = searchQuery
            needsScrollToTop = true
            viewModel.saveScrollPosition(scrollKey, 0, 0)
            gridState.scrollToItem(0, 0)
        }
    }

    LaunchedEffect(currentSort) {
        if (previousSort != currentSort.name) {
            previousSort = currentSort.name
            needsScrollToTop = true
            viewModel.saveScrollPosition(scrollKey, 0, 0)
            gridState.scrollToItem(0, 0)
        }
    }

    LaunchedEffect(creators) {
        if (needsScrollToTop && creators.isNotEmpty()) {
            gridState.scrollToItem(0, 0)
            viewModel.saveScrollPosition(scrollKey, 0, 0)
            needsScrollToTop = false
        }
    }

    LaunchedEffect(Unit) {
        if (creators.isEmpty() && !isLoading) {
            viewModel.loadOnlyhavenCreators(query = searchQuery, page = 1)
        }
    }

    LaunchedEffect(isLoading) {
        if (!isLoading) {
            isManualRefreshing = false
        }
    }

    val shouldLoadMore = remember {
        derivedStateOf {
            val layoutInfo = gridState.layoutInfo
            val totalItems = layoutInfo.totalItemsCount
            val lastVisibleItemIndex = layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            totalItems > 0 && lastVisibleItemIndex >= totalItems - 4
        }
    }

    LaunchedEffect(shouldLoadMore.value) {
        if (shouldLoadMore.value && !isLoading && !isLoadingMore && canLoadMore) {
            viewModel.loadOnlyhavenCreators(query = searchQuery, page = currentPage + 1, append = true)
        }
    }

    BackHandler {
        if (isSearchExpanded) {
            isSearchExpanded = false
        } else {
            onBack()
        }
    }

    val isLight = palette.name.equals("light", ignoreCase = true)
    val circleBorderColor = if (isLight) Color.Black else Color.White
    val navBottomPadding = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = palette.bg,
        contentWindowInsets = WindowInsets.statusBars,
        topBar = {
            SearchableTophead(
                title = "Creators",
                searchQuery = searchQuery,
                onSearchQueryChange = { viewModel.setOnlyhavenSearchQuery(it) },
                isSearchExpanded = isSearchExpanded,
                onSearchExpandedChange = { isSearchExpanded = it },
                placeholder = "Search model (e.g. demon_mika)...",
                testTag = "onlyhaven_creators_search_input",
                onBack = onBack,
                showBorder = false,
                actions = {
                    IconButton(
                        onClick = { viewModel.navigateTo(ScreenState.OnlyhavenSavedCreators) },
                        modifier = Modifier.testTag("creators_saved_models_button")
                    ) {
                        Icon(
                            imageVector = appIcon(AppIconRole.HEART, isActive = true),
                            contentDescription = "Saved Models",
                            tint = palette.textPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    IconButton(
                        onClick = { showSortMenu = true },
                        modifier = Modifier.testTag("creators_sort_models_button")
                    ) {
                        Icon(
                            imageVector = appIcon(AppIconRole.SORT, isActive = currentSort != OnlyhavenSortMode.POPULARITY),
                            contentDescription = "Sort Models",
                            tint = palette.textPrimary
                        )
                    }

                    IconButton(
                        onClick = { isSearchExpanded = true },
                        modifier = Modifier.testTag("creators_search_action_button")
                    ) {
                        Icon(
                            imageVector = appIcon(AppIconRole.SEARCH),
                            contentDescription = "Search",
                            tint = palette.textPrimary
                        )
                    }
                }
            )
        }
    ) { padding ->
        PullToRefreshBox(
            isRefreshing = isManualRefreshing,
            onRefresh = {
                isManualRefreshing = true
                viewModel.loadOnlyhavenCreators(query = searchQuery, page = 1, append = false)
            },
            state = pullToRefreshState,
            indicator = {
                PullToRefreshDefaults.Indicator(
                    state = pullToRefreshState,
                    isRefreshing = isManualRefreshing,
                    color = accent,
                    containerColor = palette.cardBg,
                    modifier = Modifier.align(Alignment.TopCenter)
                )
            },
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            if (isLoading && creators.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    AppLottieLoadingAnimation(modifier = Modifier.size(64.dp))
                }
            } else if (errorMessage != null && creators.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = errorMessage ?: "Failed to connect to Onlyhaven",
                            color = palette.textSecondary,
                            fontSize = 15.sp
                        )
                        Spacer(modifier = Modifier.height(14.dp))
                        Button(
                            onClick = { viewModel.loadOnlyhavenCreators(query = searchQuery, page = 1) },
                            colors = ButtonDefaults.buttonColors(containerColor = accent)
                        ) {
                            Text("Retry", color = Color.White)
                        }
                    }
                }
            } else if (creators.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("No models found", color = palette.textSecondary, fontSize = 16.sp)
                }
            } else {
                LazyVerticalGrid(
                    state = gridState,
                    columns = GridCells.Fixed(1),
                    contentPadding = PaddingValues(
                        top = 12.dp,
                        bottom = navBottomPadding + 28.dp,
                        start = 14.dp,
                        end = 14.dp
                    ),
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(creators, key = { "full_row_${it.service}_${it.id}" }) { creator ->
                        val isSaved = savedCreatorKeys.contains("${creator.service}_${creator.id}")
                        OnlyhavenModelCard(
                            creator = creator,
                            palette = palette,
                            accent = accent,
                            isLight = isLight,
                            circleBorderColor = circleBorderColor,
                            isSaved = isSaved,
                            onToggleSave = { viewModel.toggleSaveOnlyhavenCreator(creator) },
                            onClick = { viewModel.navigateTo(ScreenState.OnlyhavenCreatorDetails(creator)) }
                        )
                    }

                    if (isLoadingMore) {
                        item {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                AppLottieLoadingAnimation(modifier = Modifier.size(36.dp))
                            }
                        }
                    }
                }
            }

            val showScrollToTop by remember {
                derivedStateOf {
                    gridState.firstVisibleItemIndex > 2 ||
                        (gridState.firstVisibleItemIndex > 0 && gridState.firstVisibleItemScrollOffset > 80)
                }
            }

            ScrollToTopButton(
                visible = showScrollToTop,
                onClick = {
                    coroutineScope.launch { gridState.animateScrollToItem(0) }
                },
                modifier = Modifier.align(Alignment.BottomEnd),
                size = 42.dp,
                bottomPadding = navBottomPadding + 20.dp,
                endPadding = 18.dp
            )
        }
    }

    if (showSortMenu) {
        OnlyhavenSortBottomSheet(
            currentSort = currentSort,
            onSelectSort = { mode ->
                viewModel.setOnlyhavenSortMode(mode)
            },
            onDismiss = { showSortMenu = false }
        )
    }
}
