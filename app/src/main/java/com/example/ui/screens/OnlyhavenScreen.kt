package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.*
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
import com.example.ui.components.AppTophead
import com.example.ui.components.NavIconType
import com.example.ui.components.OnlyhavenModelRow
import com.example.ui.components.OnlyhavenModelRowSkeleton
import com.example.ui.components.OnlyhavenSortBottomSheet
import com.example.ui.components.ScrollToTopButton
import com.example.ui.components.scrollToTopAndReset
import com.example.ui.theme.LocalAccentColor
import com.example.ui.theme.LocalVaultPalette
import com.example.ui.theme.icons.AppIconRole
import com.example.ui.theme.icons.appIcon
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OnlyhavenScreen(
    viewModel: MainViewModel
) {
    val palette = LocalVaultPalette.current
    val accent = LocalAccentColor.current
    val coroutineScope = rememberCoroutineScope()

    val creators by viewModel.onlyhavenCreators.collectAsStateWithLifecycle()
    val searchQuery by viewModel.onlyhavenSearchQuery.collectAsStateWithLifecycle()
    val currentSort by viewModel.onlyhavenSortMode.collectAsStateWithLifecycle()
    val isCreatorsLoading by viewModel.isOnlyhavenLoading.collectAsStateWithLifecycle()
    val isCreatorsLoadingMore by viewModel.isOnlyhavenLoadingMore.collectAsStateWithLifecycle()
    val creatorsCanLoadMore by viewModel.onlyhavenCanLoadMore.collectAsStateWithLifecycle()
    val creatorsCurrentPage by viewModel.onlyhavenCurrentPage.collectAsStateWithLifecycle()
    val creatorsError by viewModel.onlyhavenErrorMessage.collectAsStateWithLifecycle()
    val savedCreatorKeys by viewModel.savedCreatorKeys.collectAsStateWithLifecycle()

    var showSortMenu by remember { mutableStateOf(false) }
    var isSearchExpanded by remember { mutableStateOf(searchQuery.isNotEmpty()) }
    var isManualRefreshing by remember { mutableStateOf(false) }

    val scrollKey = "onlyhaven_creators_main_list"
    val listState = com.example.ui.components.rememberRestorableLazyListState(
        scrollKey = scrollKey,
        viewModel = viewModel,
        itemCount = creators.size,
        isLoading = isCreatorsLoading,
        isSearchActive = searchQuery.isNotBlank(),
        resetKey = currentSort
    )

    val currentScreen by viewModel.screenState.collectAsStateWithLifecycle()
    val isOnlyhavenScreenActive = currentScreen is ScreenState.Onlyhaven
    val isSearchMode = searchQuery.trim().isNotEmpty()
    val transitionSettledState = com.example.ui.components.LocalScreenTransitionSettledState.current

    // Lazy-load Onlyhaven creators only on first actual visit so startup stays focused on Home feeds
    LaunchedEffect(isOnlyhavenScreenActive) {
        if (isOnlyhavenScreenActive && creators.isEmpty() && !isCreatorsLoading) {
            com.example.ui.components.awaitScreenTransitionSettled(transitionSettledState)
            if (creators.isEmpty() && !isCreatorsLoading) {
                viewModel.loadOnlyhavenCreators(query = searchQuery, page = 1)
            }
        }
    }

    LaunchedEffect(isCreatorsLoading) {
        if (!isCreatorsLoading) {
            isManualRefreshing = false
        }
    }

    LaunchedEffect(Unit) {
        viewModel.scrollToTopEvents.collect { tabId ->
            if (tabId == "onlyhaven") {
                listState.scrollToTopAndReset(scrollKey, viewModel)
            }
        }
    }

    val shouldLoadMore by remember(
        listState,
        creators.size,
        creatorsCanLoadMore,
        isCreatorsLoading,
        isCreatorsLoadingMore
    ) {
        derivedStateOf {
            val layoutInfo = listState.layoutInfo
            val totalItems = layoutInfo.totalItemsCount
            val lastVisibleIndex = layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            creatorsCanLoadMore &&
                !isCreatorsLoading &&
                !isCreatorsLoadingMore &&
                totalItems > 0 &&
                lastVisibleIndex >= totalItems - 5
        }
    }

    LaunchedEffect(shouldLoadMore) {
        if (shouldLoadMore) {
            viewModel.loadOnlyhavenCreators(
                query = searchQuery,
                page = creatorsCurrentPage + 1,
                append = true
            )
        }
    }

    BackHandler(enabled = isOnlyhavenScreenActive && (isSearchExpanded || isSearchMode)) {
        when {
            isSearchMode -> viewModel.setOnlyhavenSearchQuery("")
            else -> isSearchExpanded = false
        }
    }

    val isLight = palette.name.equals("light", ignoreCase = true)
    val circleBorderColor = if (isLight) Color.Black else Color.White
    val pullToRefreshState = rememberPullToRefreshState()

    val visualState = when {
        isCreatorsLoading && creators.isEmpty() -> 0
        creatorsError != null && creators.isEmpty() -> 1
        creators.isEmpty() -> 2
        else -> 3
    }

    Scaffold(
        containerColor = palette.bg,
        contentWindowInsets = WindowInsets.statusBars,
        topBar = {
            AppTophead(
                title = "Onlyhaven",
                navIconType = NavIconType.NONE,
                searchQuery = searchQuery,
                onSearchQueryChange = { viewModel.setOnlyhavenSearchQuery(it) },
                isSearchExpanded = isSearchExpanded,
                onSearchExpandedChange = { isSearchExpanded = it },
                searchPlaceholder = "Search model (e.g. demon_mika)...",
                searchTestTag = "search_models_input",
                showBorder = false,
                actions = {
                    val onlyhavenAccountState by viewModel.onlyhavenAccountState.collectAsStateWithLifecycle()

                    IconButton(
                        onClick = { viewModel.navigateTo(ScreenState.OnlyhavenAccount) },
                        modifier = Modifier.testTag("onlyhaven_account_head_button")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = appIcon(
                                    AppIconRole.ACTOR,
                                    isActive = onlyhavenAccountState.isAuthenticated
                                ),
                                contentDescription = "Onlyhaven Account",
                                tint = if (onlyhavenAccountState.isAuthenticated) accent else palette.textPrimary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    IconButton(
                        onClick = { viewModel.navigateTo(ScreenState.OnlyhavenSavedCreators) },
                        modifier = Modifier.testTag("saved_models_head_button")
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
                        modifier = Modifier.testTag("sort_models_button")
                    ) {
                        Icon(
                            imageVector = appIcon(
                                AppIconRole.SORT,
                                isActive = currentSort != OnlyhavenSortMode.POPULARITY
                            ),
                            contentDescription = "Sort Models",
                            tint = palette.textPrimary
                        )
                    }

                    com.example.ui.components.TopheadSearchActionButton(
                        isExpanded = isSearchExpanded,
                        onToggle = {
                            if (isSearchExpanded) {
                                isSearchExpanded = false
                                viewModel.setOnlyhavenSearchQuery("")
                            } else {
                                isSearchExpanded = true
                            }
                        },
                        contentDescription = "Search",
                        testTag = "search_creators_action_button"
                    )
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
            Crossfade(
                targetState = visualState,
                animationSpec = tween(220),
                label = "onlyhaven_creators_state_fade"
            ) { state ->
                when (state) {
                    0 -> {
                        LazyColumn(
                            userScrollEnabled = false,
                            contentPadding = PaddingValues(top = 4.dp, bottom = 116.dp),
                            modifier = Modifier
                                .fillMaxSize()
                                .testTag("onlyhaven_creators_skeleton_list")
                        ) {
                            items(10, contentType = { "onlyhaven_skeleton_row" }) { idx ->
                                OnlyhavenModelRowSkeleton(
                                    palette = palette,
                                    index = idx,
                                    showDivider = idx < 9
                                )
                            }
                        }
                    }

                    1 -> {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = creatorsError ?: "Failed to connect to Onlyhaven",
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
                    }

                    2 -> {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "No models found",
                                color = palette.textSecondary,
                                fontSize = 16.sp
                            )
                        }
                    }

                    else -> {
                        LazyColumn(
                            state = listState,
                            contentPadding = PaddingValues(top = 4.dp, bottom = 116.dp),
                            modifier = Modifier
                                .fillMaxSize()
                                .testTag("onlyhaven_creators_list")
                        ) {
                            itemsIndexed(
                                items = creators,
                                key = { _, creator -> "creator_row_${creator.service}_${creator.id}" },
                                contentType = { _, _ -> "onlyhaven_creator_row" }
                            ) { index, creator ->
                                val isSaved = savedCreatorKeys.contains("${creator.service}_${creator.id}")
                                OnlyhavenModelRow(
                                    creator = creator,
                                    palette = palette,
                                    accent = accent,
                                    circleBorderColor = circleBorderColor,
                                    isSaved = isSaved,
                                    onToggleSave = { viewModel.toggleSaveOnlyhavenCreator(creator) },
                                    onClick = { viewModel.navigateTo(ScreenState.OnlyhavenCreatorDetails(creator)) },
                                    showDivider = index < creators.lastIndex || isCreatorsLoadingMore,
                                    modifier = Modifier.animateItem()
                                )
                            }

                            if (isCreatorsLoadingMore) {
                                items(
                                    count = 2,
                                    key = { "creator_loading_more_skeleton_$it" },
                                    contentType = { "onlyhaven_skeleton_row" }
                                ) { idx ->
                                    OnlyhavenModelRowSkeleton(
                                        palette = palette,
                                        index = creators.size + idx,
                                        showDivider = idx == 0
                                    )
                                }
                            }
                        }
                    }
                }
            }

            val showScrollToTop by remember {
                derivedStateOf {
                    listState.firstVisibleItemIndex > 2 ||
                        (listState.firstVisibleItemIndex > 0 && listState.firstVisibleItemScrollOffset > 80)
                }
            }

            ScrollToTopButton(
                visible = showScrollToTop,
                onClick = {
                    coroutineScope.launch { listState.scrollToTopAndReset(scrollKey, viewModel) }
                },
                modifier = Modifier.align(Alignment.BottomEnd),
                size = 42.dp,
                bottomPadding = 104.dp,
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
