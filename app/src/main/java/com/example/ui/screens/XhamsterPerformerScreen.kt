package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.network.StashPerformer
import com.example.network.XhamsterCatalogScraper
import com.example.network.XhamsterProfileDetails
import com.example.network.XhamsterProfileSort
import com.example.network.XhamsterQualityFilter
import com.example.ui.MainViewModel
import com.example.ui.ScreenState
import com.example.ui.components.AppTophead
import com.example.ui.components.NavIconType
import com.example.ui.components.ShimmerBrush
import com.example.ui.theme.LocalAccentColor
import com.example.ui.theme.LocalVaultPalette
import com.example.ui.theme.icons.AppIconRole
import com.example.ui.theme.icons.appIcon
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/**
 * Dedicated Actor Scene screen for xHamster custom catalogues (Pornstars, Creators, Channels)
 * and performers opened from xHamster scenes.
 * Preserves the exact server-side ordering returned by xHamster across its official Sort modes
 * (Trending, Newest, Best Videos, Views, Comments) and Quality filters (All, 720p+, 1080p+, 2160p+).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun XhamsterPerformerScreen(
    viewModel: MainViewModel,
    performer: StashPerformer,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalVaultPalette.current
    val accent = LocalAccentColor.current
    val focusManager = LocalFocusManager.current
    val coroutineScope = rememberCoroutineScope()

    val allLinks by viewModel.allLinks.collectAsStateWithLifecycle()
    val savedCatalogScenes by viewModel.savedCatalogScenes.collectAsStateWithLifecycle()
    val savingSceneIds by viewModel.savingHomeSceneIds.collectAsStateWithLifecycle()
    val customXhamsterCatalogues by viewModel.customXhamsterCatalogues.collectAsStateWithLifecycle()

    val savedSceneKeys = remember(allLinks, savedCatalogScenes) {
        com.example.data.util.SceneSavePolicy.buildSavedSceneKeys(allLinks, savedCatalogScenes)
    }

    val cleanDisplayName = remember(performer.name) {
        cleanPerformerName(performer.name).ifBlank { "Profile" }
    }

    val xhamsterProfileUrl = remember(performer.id, cleanDisplayName) {
        XhamsterCatalogScraper.extractActorProfileUrl(performer.id)
            ?: XhamsterCatalogScraper.buildSlugProfileUrl(cleanDisplayName, "pornstars")
    }

    val profileKey = remember(xhamsterProfileUrl, cleanDisplayName) {
        XhamsterCatalogScraper.buildProfilePreferenceKey(xhamsterProfileUrl, cleanDisplayName)
    }

    val matchedCatalogue by remember(customXhamsterCatalogues, profileKey, cleanDisplayName) {
        derivedStateOf {
            customXhamsterCatalogues.firstOrNull { cat ->
                XhamsterCatalogScraper.buildProfilePreferenceKey(cat.profileUrl, cat.modelName) == profileKey ||
                    cat.modelName.equals(cleanDisplayName, ignoreCase = true)
            }
        }
    }
    val isFavorited = matchedCatalogue != null

    var currentSort by rememberSaveable(profileKey) {
        mutableStateOf(viewModel.getXhamsterProfileSortMode(xhamsterProfileUrl, cleanDisplayName))
    }
    var currentQuality by rememberSaveable(profileKey) {
        mutableStateOf(viewModel.getXhamsterProfileQualityFilter(xhamsterProfileUrl, cleanDisplayName))
    }

    val filterCacheKey = remember(profileKey, currentSort, currentQuality) {
        "${profileKey}_${currentSort.name}_${currentQuality.name}"
    }
    val scrollKey = remember(filterCacheKey) { "xhamster_performer_grid_$filterCacheKey" }
    val initialCache = remember(filterCacheKey) { viewModel.getXhamsterPerformerCache(filterCacheKey) }

    var resolvedProfileUrl by remember(profileKey) {
        mutableStateOf(initialCache?.resolvedProfileUrl?.takeIf { it.isNotBlank() } ?: xhamsterProfileUrl)
    }
    var profileDetails by remember(profileKey) {
        mutableStateOf<XhamsterProfileDetails?>(initialCache?.profileDetails)
    }
    var scenes by remember(filterCacheKey) {
        mutableStateOf(initialCache?.scenes ?: emptyList())
    }
    var currentPage by remember(filterCacheKey) {
        mutableIntStateOf(initialCache?.currentPage ?: 1)
    }
    var canLoadMore by remember(filterCacheKey) {
        mutableStateOf(initialCache?.canLoadMore ?: false)
    }
    var isLoading by remember(filterCacheKey) {
        mutableStateOf(initialCache == null || initialCache.scenes.isEmpty())
    }
    var isLoadingMore by remember(filterCacheKey) { mutableStateOf(false) }
    var isFetchingPage by remember(filterCacheKey) { mutableStateOf(false) }
    var errorMessage by remember(filterCacheKey) { mutableStateOf<String?>(null) }
    var lastRequestedNextPage by remember(filterCacheKey) {
        mutableIntStateOf(initialCache?.currentPage ?: 1)
    }

    var activeLoadJob by remember(profileKey) { mutableStateOf<Job?>(null) }
    var activeRequestToken by remember(profileKey) { mutableIntStateOf(0) }

    var searchQuery by rememberSaveable(profileKey) { mutableStateOf("") }
    var isSearchExpanded by rememberSaveable(profileKey) { mutableStateOf(false) }
    var showSortQualitySheet by remember { mutableStateOf(false) }
    var activeOverlayCardId by remember { mutableStateOf<String?>(null) }
    var activeSwipeTrailerCardId by remember { mutableStateOf<String?>(null) }

    val effectiveDisplayName = remember(matchedCatalogue?.modelName, profileDetails?.name, cleanDisplayName) {
        matchedCatalogue?.modelName?.trim()?.takeIf { it.isNotEmpty() }
            ?: profileDetails?.name?.trim()?.takeIf { it.isNotEmpty() }
            ?: cleanDisplayName
    }

    val effectiveAvatarUrl = remember(
        matchedCatalogue?.avatarUrl,
        profileDetails?.avatarUrl,
        performer.imageUrl
    ) {
        matchedCatalogue?.avatarUrl?.trim()?.takeIf { it.isNotEmpty() }
            ?: profileDetails?.avatarUrl?.trim()?.takeIf { it.isNotEmpty() }
            ?: performer.imageUrl?.trim()?.takeIf { it.isNotEmpty() }
            ?: ""
    }

    suspend fun loadPage(
        targetSort: XhamsterProfileSort,
        targetQuality: XhamsterQualityFilter,
        targetCacheKey: String,
        startPage: Int,
        append: Boolean,
        requestToken: Int
    ) {
        isFetchingPage = true
        if (append) {
            isLoadingMore = true
        } else {
            isLoading = true
            errorMessage = null
            lastRequestedNextPage = 1
        }
        try {
            val pageData = XhamsterCatalogScraper.fetchProfileVideos(
                profileName = effectiveDisplayName,
                profileUrl = resolvedProfileUrl,
                sort = targetSort,
                quality = targetQuality,
                page = startPage
            )
            currentCoroutineContext().ensureActive()
            if (requestToken != activeRequestToken || targetSort != currentSort || targetQuality != currentQuality) return

            val fetched = pageData.items
                .map { viewModel.mapXhamsterItemToStashScene(it) }
                .distinctBy { it.id }

            pageData.profileDetails?.let { details ->
                profileDetails = details
                if (details.profileUrl.isNotBlank()) {
                    resolvedProfileUrl = details.profileUrl
                }
            }

            // Strictly preserve the exact server-side ordering returned by xHamster
            val accumulated = if (append) {
                (scenes + fetched).distinctBy { it.id }
            } else {
                fetched
            }

            scenes = accumulated
            currentPage = startPage
            lastRequestedNextPage = startPage
            canLoadMore = pageData.hasNextPage && fetched.isNotEmpty()
            if (!append && accumulated.isEmpty()) {
                errorMessage = if (targetQuality != XhamsterQualityFilter.ALL) {
                    "No ${targetQuality.displayName} xHamster videos found for $effectiveDisplayName"
                } else {
                    "No xHamster videos found for $effectiveDisplayName"
                }
            }

            viewModel.putXhamsterPerformerCache(
                targetCacheKey,
                MainViewModel.XhamsterPerformerCacheEntry(
                    resolvedProfileUrl = resolvedProfileUrl,
                    profileDetails = profileDetails,
                    scenes = accumulated,
                    currentPage = startPage,
                    canLoadMore = canLoadMore,
                    sort = targetSort,
                    quality = targetQuality
                )
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            if (requestToken != activeRequestToken) return
            if (!append && scenes.isEmpty()) {
                errorMessage = e.localizedMessage ?: "Failed to load xHamster videos"
            }
            canLoadMore = false
        } finally {
            if (requestToken == activeRequestToken) {
                isLoading = false
                isLoadingMore = false
                isFetchingPage = false
            }
        }
    }

    fun launchFreshLoad(
        targetSort: XhamsterProfileSort,
        targetQuality: XhamsterQualityFilter,
        forceReload: Boolean = false
    ) {
        val targetCacheKey = "${profileKey}_${targetSort.name}_${targetQuality.name}"
        val cached = if (forceReload) null else viewModel.getXhamsterPerformerCache(targetCacheKey)
        activeLoadJob?.cancel()
        val token = activeRequestToken + 1
        activeRequestToken = token

        if (cached != null && cached.scenes.isNotEmpty()) {
            scenes = cached.scenes
            currentPage = cached.currentPage
            lastRequestedNextPage = cached.currentPage
            canLoadMore = cached.canLoadMore
            if (cached.profileDetails != null) {
                profileDetails = cached.profileDetails
            }
            isLoading = false
            isLoadingMore = false
            isFetchingPage = false
            errorMessage = null
            return
        }

        activeLoadJob = coroutineScope.launch {
            loadPage(
                targetSort = targetSort,
                targetQuality = targetQuality,
                targetCacheKey = targetCacheKey,
                startPage = 1,
                append = false,
                requestToken = token
            )
        }
    }

    LaunchedEffect(filterCacheKey) {
        val cached = viewModel.getXhamsterPerformerCache(filterCacheKey)
        if (cached == null || cached.scenes.isEmpty()) {
            launchFreshLoad(currentSort, currentQuality, forceReload = false)
        }
    }

    // Filter loaded scenes by search query ONLY, never re-sorting xHamster's official order
    val displayedScenes = remember(scenes, searchQuery) {
        val filter = searchQuery.trim()
        if (filter.isEmpty()) {
            scenes
        } else {
            scenes.filter { scene ->
                scene.title.contains(filter, ignoreCase = true) ||
                    scene.femalePerformers.any { it.name.contains(filter, ignoreCase = true) }
            }
        }
    }

    // Persist & restore scroll position safely per (profile + sort + quality)
    val gridState = com.example.ui.components.rememberRestorableLazyGridState(
        scrollKey = scrollKey,
        viewModel = viewModel,
        itemCount = displayedScenes.size,
        isLoading = isLoading,
        isSearchActive = searchQuery.isNotBlank()
    )

    LaunchedEffect(gridState.isScrollInProgress) {
        if (gridState.isScrollInProgress) {
            focusManager.clearFocus()
            if (activeSwipeTrailerCardId != null) {
                activeSwipeTrailerCardId = null
            }
        }
    }

    LaunchedEffect(searchQuery) {
        if (activeSwipeTrailerCardId != null) {
            activeSwipeTrailerCardId = null
        }
    }

    // Infinite pagination
    val shouldLoadMore by remember(
        gridState,
        displayedScenes.size,
        canLoadMore,
        isLoading,
        isLoadingMore,
        isFetchingPage,
        searchQuery
    ) {
        derivedStateOf {
            if (!canLoadMore || isLoading || isLoadingMore || isFetchingPage ||
                displayedScenes.isEmpty() || searchQuery.isNotBlank()
            ) {
                false
            } else {
                val lastVisible = gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                lastVisible >= (displayedScenes.size - 3).coerceAtLeast(0)
            }
        }
    }

    LaunchedEffect(shouldLoadMore, currentPage, filterCacheKey) {
        if (shouldLoadMore) {
            val nextPage = currentPage + 1
            if (nextPage > lastRequestedNextPage) {
                lastRequestedNextPage = nextPage
                val token = activeRequestToken
                activeLoadJob = coroutineScope.launch {
                    loadPage(
                        targetSort = currentSort,
                        targetQuality = currentQuality,
                        targetCacheKey = filterCacheKey,
                        startPage = nextPage,
                        append = true,
                        requestToken = token
                    )
                }
            }
        }
    }

    val onToggleCatalogueFavorite: () -> Unit = {
        val badgeType = profileDetails?.badgeType
            ?: matchedCatalogue?.badgeType
            ?: XhamsterCatalogScraper.inferBadgeLabel(resolvedProfileUrl)
        viewModel.toggleCustomXhamsterCatalogueForPerformer(
            name = effectiveDisplayName,
            profileUrl = resolvedProfileUrl,
            avatarUrl = effectiveAvatarUrl,
            badgeType = badgeType
        )
    }

    val onSelectSort: (XhamsterProfileSort) -> Unit = { selectedSort ->
        if (currentSort != selectedSort) {
            activeOverlayCardId = null
            activeSwipeTrailerCardId = null
            currentSort = selectedSort
            viewModel.setXhamsterProfileSortMode(resolvedProfileUrl, effectiveDisplayName, selectedSort)
        }
    }

    val onSelectQuality: (XhamsterQualityFilter) -> Unit = { selectedQuality ->
        if (currentQuality != selectedQuality) {
            activeOverlayCardId = null
            activeSwipeTrailerCardId = null
            currentQuality = selectedQuality
            viewModel.setXhamsterProfileQualityFilter(resolvedProfileUrl, effectiveDisplayName, selectedQuality)
        }
    }

    val onResetFilters: () -> Unit = {
        if (currentSort != XhamsterProfileSort.NEWEST || currentQuality != XhamsterQualityFilter.ALL) {
            activeOverlayCardId = null
            activeSwipeTrailerCardId = null
            currentSort = XhamsterProfileSort.NEWEST
            currentQuality = XhamsterQualityFilter.ALL
            viewModel.resetXhamsterProfileFilters(resolvedProfileUrl, effectiveDisplayName)
        }
    }

    val hasActiveFilterBadge = currentSort != XhamsterProfileSort.NEWEST || currentQuality != XhamsterQualityFilter.ALL

    BackHandler {
        when {
            activeSwipeTrailerCardId != null -> activeSwipeTrailerCardId = null
            activeOverlayCardId != null -> activeOverlayCardId = null
            isSearchExpanded -> {
                if (searchQuery.isNotEmpty()) {
                    searchQuery = ""
                } else {
                    isSearchExpanded = false
                }
            }
            else -> onBack()
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = palette.bg,
        contentWindowInsets = WindowInsets.statusBars,
        topBar = {
            AppTophead(
                title = "Actor Scene",
                navIconType = NavIconType.BACK,
                onNavClick = {
                    if (isSearchExpanded) {
                        if (searchQuery.isNotEmpty()) {
                            searchQuery = ""
                        }
                        isSearchExpanded = false
                    } else {
                        onBack()
                    }
                },
                searchQuery = searchQuery,
                onSearchQueryChange = { searchQuery = it },
                isSearchExpanded = isSearchExpanded,
                onSearchExpandedChange = { isSearchExpanded = it },
                searchPlaceholder = "Filter xHamster videos...",
                searchTestTag = "xhamster_performer_filter_input",
                onSearchSubmit = { focusManager.clearFocus() },
                showBorder = false,
                actions = {
                    IconButton(
                        onClick = { showSortQualitySheet = true },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("xhamster_performer_sort_button")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = appIcon(AppIconRole.SORT),
                                contentDescription = "Sort & Quality Filters",
                                tint = palette.textPrimary
                            )
                            if (hasActiveFilterBadge) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .offset(x = 3.dp, y = (-2).dp)
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(accent)
                                )
                            }
                        }
                    }

                    IconButton(
                        onClick = { isSearchExpanded = true },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("xhamster_performer_filter_button")
                    ) {
                        Icon(
                            imageVector = appIcon(AppIconRole.SEARCH),
                            contentDescription = "Filter Videos",
                            tint = palette.textPrimary
                        )
                    }
                }
            )
        }
    ) { paddingValues ->
        when {
            !isLoading && displayedScenes.isEmpty() -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(paddingValues)
                ) {
                    ActorProfileHeader(
                        displayName = effectiveDisplayName,
                        avatarUrl = effectiveAvatarUrl,
                        isResolvingAvatar = false,
                        posX = 0f,
                        posY = 0f,
                        zoom = 1f,
                        isFavorited = isFavorited,
                        onAvatarClick = {},
                        onHeartClick = onToggleCatalogueFavorite,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 14.dp, end = 14.dp, top = 8.dp)
                    )
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = when {
                                    searchQuery.isNotBlank() -> "No xHamster videos match \"$searchQuery\""
                                    !errorMessage.isNullOrBlank() -> errorMessage!!
                                    else -> "No xHamster videos found for $effectiveDisplayName"
                                },
                                color = palette.textPrimary,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                textAlign = TextAlign.Center
                            )
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (searchQuery.isNotBlank()) {
                                    TextButton(
                                        onClick = { searchQuery = "" },
                                        modifier = Modifier.testTag("xhamster_performer_clear_filter_button")
                                    ) {
                                        Text(
                                            text = "Clear Filter",
                                            color = accent,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                } else {
                                    if (currentQuality != XhamsterQualityFilter.ALL) {
                                        TextButton(
                                            onClick = { onSelectQuality(XhamsterQualityFilter.ALL) },
                                            modifier = Modifier.testTag("xhamster_performer_reset_quality_button")
                                        ) {
                                            Text("Show All Qualities", color = accent, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                    TextButton(
                                        onClick = { launchFreshLoad(currentSort, currentQuality, forceReload = true) },
                                        modifier = Modifier.testTag("xhamster_performer_retry_button")
                                    ) {
                                        Text("Retry", color = accent, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            else -> {
                val sharedShimmer = if (isLoading || isLoadingMore) ShimmerBrush(targetValue = 900f) else null
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(paddingValues)
                ) {
                    LazyVerticalGrid(
                        state = gridState,
                        columns = GridCells.Fixed(2),
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("xhamster_performer_scenes_grid"),
                        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 120.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        item(
                            key = "xhamster_profile_header",
                            span = { GridItemSpan(maxLineSpan) }
                        ) {
                            ActorProfileHeader(
                                displayName = effectiveDisplayName,
                                avatarUrl = effectiveAvatarUrl,
                                isResolvingAvatar = false,
                                posX = 0f,
                                posY = 0f,
                                zoom = 1f,
                                isFavorited = isFavorited,
                                onAvatarClick = {},
                                onHeartClick = onToggleCatalogueFavorite,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        if (isLoading && displayedScenes.isEmpty()) {
                            items(8, key = { "xhamster_perf_skel_$it" }) {
                                CompactCatalogLinkCardSkeleton(
                                    isJavStash = false,
                                    shimmerBrush = sharedShimmer,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        } else {
                            items(
                                items = displayedScenes,
                                key = { "xh_${currentSort.name}_${currentQuality.name}_${it.id}" }
                            ) { scene ->
                                val cardKey = "xhamster_perf_${scene.id}"
                                val isSaved = remember(savedSceneKeys, scene.id) {
                                    com.example.data.util.SceneSavePolicy.isSceneKeySaved(savedSceneKeys, scene)
                                }
                                val isSaving = savingSceneIds.contains(scene.id)

                                CompactCatalogLinkCard(
                                    scene = scene,
                                    isDirectVideoSource = true,
                                    isActiveCard = activeOverlayCardId == cardKey,
                                    isSaved = isSaved,
                                    isSaving = isSaving,
                                    onActivate = {
                                        activeSwipeTrailerCardId = null
                                        activeOverlayCardId = cardKey
                                    },
                                    onDismissActive = {
                                        if (activeOverlayCardId == cardKey) activeOverlayCardId = null
                                    },
                                    onPlay = {
                                        activeSwipeTrailerCardId = null
                                        activeOverlayCardId = null
                                        viewModel.playHomeCatalogScene(scene)
                                    },
                                    onSave = {
                                        activeSwipeTrailerCardId = null
                                        activeOverlayCardId = null
                                        viewModel.quickSaveHomeCatalogScene(scene)
                                    },
                                    onActorClick = { perf ->
                                        activeSwipeTrailerCardId = null
                                        activeOverlayCardId = null
                                        if (perf != null && !perf.name.equals(effectiveDisplayName, ignoreCase = true)) {
                                            viewModel.openHomeCatalogActor(scene, perf)
                                        }
                                    },
                                    onStudioClick = {
                                        activeSwipeTrailerCardId = null
                                        activeOverlayCardId = null
                                        viewModel.openHomeCatalogStudio(scene)
                                    },
                                    onCardClick = {
                                        activeSwipeTrailerCardId = null
                                        viewModel.navigateTo(ScreenState.StashSceneDetails(scene))
                                    },
                                    enableSwipeTrailerPreview = true,
                                    isSwipeTrailerActive = activeSwipeTrailerCardId == cardKey,
                                    onStartSwipeTrailer = {
                                        activeOverlayCardId = null
                                        activeSwipeTrailerCardId = cardKey
                                    },
                                    onStopSwipeTrailer = {
                                        if (activeSwipeTrailerCardId == cardKey) {
                                            activeSwipeTrailerCardId = null
                                        }
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .animateItem()
                                )
                            }

                            if (isLoadingMore) {
                                item(
                                    key = "xhamster_perf_loading_more",
                                    span = { GridItemSpan(maxLineSpan) }
                                ) {
                                    PaginationLoadingMoreBanner(
                                        modifier = Modifier.testTag("xhamster_performer_loading_more_indicator")
                                    )
                                }

                                items(2, key = { "xhamster_perf_more_skel_$it" }) {
                                    CompactCatalogLinkCardSkeleton(
                                        isJavStash = false,
                                        shimmerBrush = sharedShimmer,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }
                        }
                    }

                    if (isLoading && displayedScenes.isNotEmpty()) {
                        LinearProgressIndicator(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(2.dp)
                                .align(Alignment.TopCenter),
                            color = accent,
                            trackColor = accent.copy(alpha = 0.16f)
                        )
                    }
                }
            }
        }
    }

    if (showSortQualitySheet) {
        XhamsterPerformerSortQualitySheet(
            currentSort = currentSort,
            currentQuality = currentQuality,
            onDismiss = { showSortQualitySheet = false },
            onSelectSort = onSelectSort,
            onSelectQuality = onSelectQuality,
            onReset = onResetFilters
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun XhamsterPerformerSortQualitySheet(
    currentSort: XhamsterProfileSort,
    currentQuality: XhamsterQualityFilter,
    onDismiss: () -> Unit,
    onSelectSort: (XhamsterProfileSort) -> Unit,
    onSelectQuality: (XhamsterQualityFilter) -> Unit,
    onReset: () -> Unit
) {
    val palette = LocalVaultPalette.current
    val accent = LocalAccentColor.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val hasNonDefaultState = currentSort != XhamsterProfileSort.NEWEST || currentQuality != XhamsterQualityFilter.ALL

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
                .padding(top = 6.dp, bottom = 22.dp)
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
                    text = "Sort & Quality",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = palette.textPrimary
                )
                AnimatedVisibility(
                    visible = hasNonDefaultState,
                    enter = fadeIn(tween(150)),
                    exit = fadeOut(tween(150))
                ) {
                    Box(
                        modifier = Modifier
                            .height(48.dp)
                            .defaultMinSize(minWidth = 48.dp)
                            .clip(CircleShape)
                            .clickable {
                                onReset()
                                onDismiss()
                            }
                            .padding(horizontal = 12.dp)
                            .testTag("xhamster_performer_reset_filters_button"),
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

            // Quality Section
            Text(
                text = "Quality",
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.textSecondary,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp)
            )

            Spacer(modifier = Modifier.height(4.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                XhamsterQualityFilter.entries.forEach { quality ->
                    val isSelected = currentQuality == quality
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 44.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                if (isSelected) accent.copy(alpha = 0.16f) else palette.cardBg
                            )
                            .border(
                                width = 1.dp,
                                color = if (isSelected) accent else palette.border.copy(alpha = 0.65f),
                                shape = RoundedCornerShape(12.dp)
                            )
                            .clickable {
                                onSelectQuality(quality)
                            }
                            .padding(horizontal = 6.dp, vertical = 10.dp)
                            .testTag("xhamster_quality_option_${quality.name.lowercase()}"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = quality.displayName,
                            fontSize = 13.5.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            color = if (isSelected) accent else palette.textPrimary,
                            maxLines = 1
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Sort Section
            Text(
                text = "Sort",
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.textSecondary,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp)
            )

            Spacer(modifier = Modifier.height(4.dp))

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                XhamsterProfileSort.entries.forEach { mode ->
                    val isSelected = currentSort == mode
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (isSelected) accent.copy(alpha = 0.12f) else Color.Transparent)
                            .clickable {
                                onSelectSort(mode)
                                onDismiss()
                            }
                            .defaultMinSize(minHeight = 48.dp)
                            .padding(horizontal = 14.dp, vertical = 10.dp)
                            .testTag("xhamster_sort_option_${mode.name.lowercase()}"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = mode.displayName,
                            fontSize = 15.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            color = if (isSelected) accent else palette.textPrimary
                        )
                        if (isSelected) {
                            Icon(
                                imageVector = appIcon(AppIconRole.CHECK_BOX, isActive = true),
                                contentDescription = "Selected",
                                tint = accent,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
