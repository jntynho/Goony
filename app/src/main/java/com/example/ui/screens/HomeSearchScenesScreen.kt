package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.MainViewModel
import com.example.ui.ScreenState
import com.example.ui.components.AppTophead
import com.example.ui.components.NavIconType
import com.example.ui.components.ShimmerBrush
import com.example.ui.theme.LocalAccentColor
import com.example.ui.theme.LocalVaultPalette
import com.example.ui.theme.icons.AppIconRole
import com.example.ui.theme.icons.appIcon

/**
 * Full 2-column grid view for Home Search Scene results (StashDB 16:9 or JAVStash 545:366),
 * mirroring Actor.kt's 2-column grid layout, card overlay interactions, and infinite scroll.
 */
@Composable
fun HomeSearchScenesScreen(
    viewModel: MainViewModel,
    query: String,
    isJavStash: Boolean,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalVaultPalette.current
    val accent = LocalAccentColor.current
    val focusManager = LocalFocusManager.current

    val stashScenes by viewModel.homeSearchScenes.collectAsStateWithLifecycle()
    val javScenes by viewModel.homeSearchJavScenes.collectAsStateWithLifecycle()
    val stashTotalCount by viewModel.homeSearchScenesTotalCount.collectAsStateWithLifecycle()
    val javTotalCount by viewModel.homeSearchJavScenesTotalCount.collectAsStateWithLifecycle()
    val isSearchLoading by viewModel.isHomeSearchLoading.collectAsStateWithLifecycle()

    val isStashLoadingMore by viewModel.isHomeSearchScenesLoadingMore.collectAsStateWithLifecycle()
    val stashCanLoadMore by viewModel.homeSearchScenesCanLoadMore.collectAsStateWithLifecycle()
    val isJavLoadingMore by viewModel.isHomeSearchJavScenesLoadingMore.collectAsStateWithLifecycle()
    val javCanLoadMore by viewModel.homeSearchJavScenesCanLoadMore.collectAsStateWithLifecycle()

    val rawScenes = if (isJavStash) javScenes else stashScenes
    val totalCount = if (isJavStash) javTotalCount else stashTotalCount
    val isLoadingMore = if (isJavStash) isJavLoadingMore else isStashLoadingMore
    val canLoadMore = if (isJavStash) javCanLoadMore else stashCanLoadMore

    val allLinks by viewModel.allLinks.collectAsStateWithLifecycle()
    val savedCatalogScenes by viewModel.savedCatalogScenes.collectAsStateWithLifecycle()
    val savingSceneIds by viewModel.savingHomeSceneIds.collectAsStateWithLifecycle()

    val savedSceneKeys = remember(allLinks, savedCatalogScenes) {
        buildSet {
            for (saved in savedCatalogScenes) {
                val sId = saved.id.trim()
                if (sId.isNotEmpty()) {
                    add(sId)
                    add(sId.lowercase())
                }
                if (saved.title.isNotBlank()) {
                    add("title:${saved.title.trim().lowercase()}")
                }
            }
            for (link in allLinks) {
                link.stashDbId?.trim()?.takeIf { it.isNotEmpty() }?.let {
                    add(it)
                    add(it.lowercase())
                }
            }
        }
    }

    val filterKey = remember(query, isJavStash) {
        "search_scenes_grid_${if (isJavStash) "jav" else "stash"}_${query.trim().lowercase()}"
    }
    var localFilterQuery by rememberSaveable(filterKey) { mutableStateOf("") }
    var isFilterExpanded by rememberSaveable(filterKey) { mutableStateOf(false) }

    val displayedScenes = remember(rawScenes, localFilterQuery) {
        val filter = localFilterQuery.trim().lowercase()
        if (filter.isEmpty()) {
            rawScenes
        } else {
            rawScenes.filter { scene ->
                scene.title.contains(filter, ignoreCase = true) ||
                    (scene.code?.contains(filter, ignoreCase = true) == true) ||
                    (scene.studioName?.contains(filter, ignoreCase = true) == true) ||
                    scene.femalePerformers.any { it.name.contains(filter, ignoreCase = true) }
            }
        }
    }

    var activeOverlayCardId by remember { mutableStateOf<String?>(null) }
    val initialScroll = remember(filterKey) { viewModel.getScrollPosition(filterKey) }
    val gridState = rememberLazyGridState(
        initialFirstVisibleItemIndex = initialScroll.first,
        initialFirstVisibleItemScrollOffset = initialScroll.second
    )

    LaunchedEffect(gridState, displayedScenes.isNotEmpty(), isSearchLoading) {
        if (displayedScenes.isNotEmpty() && !isSearchLoading) {
            snapshotFlow { gridState.firstVisibleItemIndex to gridState.firstVisibleItemScrollOffset }
                .collect { (index, offset) ->
                    viewModel.saveScrollPosition(filterKey, index, offset)
                }
        }
    }

    LaunchedEffect(gridState.isScrollInProgress) {
        if (gridState.isScrollInProgress) {
            focusManager.clearFocus()
        }
    }

    BackHandler {
        when {
            activeOverlayCardId != null -> activeOverlayCardId = null
            isFilterExpanded -> {
                if (localFilterQuery.isNotEmpty()) {
                    localFilterQuery = ""
                } else {
                    isFilterExpanded = false
                }
            }
            else -> onBack()
        }
    }

    val shouldTriggerLoadMore by remember(
        gridState,
        displayedScenes.size,
        canLoadMore,
        isSearchLoading,
        isLoadingMore,
        localFilterQuery
    ) {
        derivedStateOf {
            if (!canLoadMore || isSearchLoading || isLoadingMore || displayedScenes.isEmpty() || localFilterQuery.isNotBlank()) {
                false
            } else {
                val lastVisible = gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                lastVisible >= (displayedScenes.size - 4).coerceAtLeast(0)
            }
        }
    }

    LaunchedEffect(shouldTriggerLoadMore) {
        if (shouldTriggerLoadMore) {
            viewModel.loadMoreHomeSearchScenes(isJav = isJavStash)
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = palette.bg,
        contentWindowInsets = WindowInsets.statusBars,
        topBar = {
            AppTophead(
                title = if (isJavStash) "JAVStash Scenes" else "StashDB Scenes",
                navIconType = NavIconType.BACK,
                onNavClick = {
                    if (isFilterExpanded) {
                        if (localFilterQuery.isNotEmpty()) {
                            localFilterQuery = ""
                        }
                        isFilterExpanded = false
                    } else {
                        onBack()
                    }
                },
                searchQuery = localFilterQuery,
                onSearchQueryChange = { localFilterQuery = it },
                isSearchExpanded = isFilterExpanded,
                onSearchExpandedChange = { isFilterExpanded = it },
                searchPlaceholder = "Filter loaded scenes...",
                searchTestTag = "home_search_scenes_filter_input",
                onSearchSubmit = { focusManager.clearFocus() },
                showBorder = false,
                actions = {
                    IconButton(
                        onClick = { isFilterExpanded = true },
                        modifier = Modifier.testTag("home_search_scenes_filter_button")
                    ) {
                        Icon(
                            imageVector = appIcon(AppIconRole.SEARCH),
                            contentDescription = "Filter Scenes",
                            tint = palette.textPrimary
                        )
                    }
                }
            )
        }
    ) { paddingValues ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
        ) {
            when {
                isSearchLoading && displayedScenes.isEmpty() -> {
                    val sharedShimmer = ShimmerBrush(targetValue = 900f)
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(2),
                        userScrollEnabled = false,
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("home_search_scenes_skeleton_grid"),
                        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 120.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        items(6, key = { "search_grid_init_skel_$it" }) {
                            CompactCatalogLinkCardSkeleton(
                                isJavStash = isJavStash,
                                shimmerBrush = sharedShimmer,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }

                displayedScenes.isEmpty() -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = if (localFilterQuery.isNotBlank()) {
                                    "No scenes match \"$localFilterQuery\""
                                } else {
                                    "No scenes found for \"$query\""
                                },
                                color = palette.textPrimary,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                textAlign = TextAlign.Center
                            )
                            if (localFilterQuery.isNotBlank()) {
                                TextButton(onClick = { localFilterQuery = "" }) {
                                    Text("Clear Filter", color = accent, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }

                else -> {
                    val sharedLoadingMoreShimmer = if (isLoadingMore) ShimmerBrush(targetValue = 900f) else null
                    LazyVerticalGrid(
                        state = gridState,
                        columns = GridCells.Fixed(2),
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("home_search_scenes_grid"),
                        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 120.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        item(
                            key = "search_scenes_summary_header",
                            span = { GridItemSpan(maxLineSpan) }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(palette.cardBg.copy(alpha = 0.72f))
                                    .border(1.dp, palette.border.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                                    .padding(horizontal = 12.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "Search: \"$query\"",
                                    color = palette.textPrimary,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                val headerScenesCount = if (localFilterQuery.isBlank() && totalCount > 0) totalCount else displayedScenes.size
                                Text(
                                    text = "$headerScenesCount scenes",
                                    color = palette.textSecondary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }

                        items(displayedScenes, key = { it.id }) { scene ->
                            val cardKey = "search_grid_${if (isJavStash) "jav" else "stash"}_${scene.id}"
                            val isSaved = remember(savedSceneKeys, scene.id, scene.title) {
                                savedSceneKeys.contains(scene.id) ||
                                    savedSceneKeys.contains(scene.id.lowercase()) ||
                                    savedSceneKeys.contains("title:${scene.title.trim().lowercase()}")
                            }
                            val isSaving = savingSceneIds.contains(scene.id)

                            CompactCatalogLinkCard(
                                scene = scene,
                                isDirectVideoSource = false,
                                isActiveCard = activeOverlayCardId == cardKey,
                                isSaved = isSaved,
                                isSaving = isSaving,
                                onActivate = { activeOverlayCardId = cardKey },
                                onDismissActive = {
                                    if (activeOverlayCardId == cardKey) activeOverlayCardId = null
                                },
                                onPlay = {
                                    activeOverlayCardId = null
                                    viewModel.playHomeCatalogScene(scene)
                                },
                                onSave = {
                                    activeOverlayCardId = null
                                    viewModel.quickSaveHomeCatalogScene(scene)
                                },
                                onActorClick = { perf ->
                                    activeOverlayCardId = null
                                    if (perf != null) {
                                        viewModel.openHomeCatalogActor(scene, perf)
                                    }
                                },
                                onStudioClick = {
                                    activeOverlayCardId = null
                                    viewModel.openHomeCatalogStudio(scene)
                                },
                                onCardClick = {
                                    viewModel.navigateTo(ScreenState.StashSceneDetails(scene))
                                },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        if (isLoadingMore) {
                            item(
                                key = "search_grid_loading_more_footer",
                                span = { GridItemSpan(maxLineSpan) }
                            ) {
                                PaginationLoadingMoreBanner(
                                    modifier = Modifier.testTag("home_search_scenes_loading_more_indicator")
                                )
                            }

                            items(2, key = { "search_grid_more_skel_$it" }) {
                                CompactCatalogLinkCardSkeleton(
                                    isJavStash = isJavStash,
                                    shimmerBrush = sharedLoadingMoreShimmer,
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
