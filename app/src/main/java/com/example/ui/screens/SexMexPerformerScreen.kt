package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.TestDefaults
import com.example.network.SexMexScraper
import com.example.network.StashDbApiService
import com.example.network.StashPerformer
import com.example.network.StashSceneSortMode
import com.example.ui.MainViewModel
import com.example.ui.ScreenState
import com.example.ui.components.ActorDetailsDialog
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/**
 * Actor-parity screen for performers opened from SexMex.
 * Matches [ActorScreen] header, Heart favorite (always saved as a dedicated SexMex catalog),
 * Edit dialog, Sort & Filter sheet, and Search bar, while supporting in-page switching
 * between SexMex (default) and StashDB catalogs.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SexMexPerformerScreen(
    viewModel: MainViewModel,
    performer: StashPerformer,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalVaultPalette.current
    val accent = LocalAccentColor.current
    val focusManager = LocalFocusManager.current
    val coroutineScope = rememberCoroutineScope()

    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val allLinks by viewModel.allLinks.collectAsStateWithLifecycle()
    val savedCatalogScenes by viewModel.savedCatalogScenes.collectAsStateWithLifecycle()
    val savingSceneIds by viewModel.savingHomeSceneIds.collectAsStateWithLifecycle()
    val allActors by viewModel.allActors.collectAsStateWithLifecycle()

    val savedSceneKeys = remember(allLinks, savedCatalogScenes) {
        com.example.data.util.SceneSavePolicy.buildSavedSceneKeys(allLinks, savedCatalogScenes)
    }

    val cleanDisplayName = remember(performer.name) {
        val stripped = SexMexScraper.stripSexMexCatalogSuffix(performer.name)
        SexMexScraper.normalizePerformerName(stripped)
            .ifBlank { cleanPerformerName(stripped) }
            .ifBlank { "Performer" }
    }

    val baseKey = remember(performer.id, cleanDisplayName) {
        "sexmex_perf_${performer.id.trim()}_${cleanDisplayName.lowercase()}"
    }

    // Active source: defaults to SexMex, switchable in-page to StashDB
    var activeSource by rememberSaveable(baseKey) { mutableStateOf(SexMexPerformerSource.SEXMEX) }
    val isSexMexSource = activeSource == SexMexPerformerSource.SEXMEX

    // Saved SexMex actor catalog matching (strictly isolated from StashDB favorites)
    var customEditedActorId by rememberSaveable(baseKey) { mutableStateOf<String?>(null) }
    val matchedSexMexActor by remember(allActors, performer.id, cleanDisplayName, customEditedActorId) {
        derivedStateOf {
            customEditedActorId?.let { id -> allActors.firstOrNull { it.id == id } }
                ?: com.example.data.util.ActorPhotoFraming.findMatchingSexMexActor(
                    actors = allActors,
                    rawPerformerId = performer.id,
                    name = cleanDisplayName
                )
        }
    }
    // Reuse framing/portrait from any saved StashDB record as visual fallback when SexMex actor isn't saved yet
    val fallbackFramingActor by remember(allActors, cleanDisplayName, matchedSexMexActor) {
        derivedStateOf {
            matchedSexMexActor
                ?: com.example.data.util.ActorPhotoFraming.findMatchingSavedActor(
                    actors = allActors,
                    id = null,
                    name = cleanDisplayName
                )
        }
    }
    val isFavorited = matchedSexMexActor != null
    val effectiveDisplayName = matchedSexMexActor?.name
        ?.let { SexMexScraper.stripSexMexCatalogSuffix(it) }
        ?.takeIf { it.isNotBlank() }
        ?: cleanDisplayName

    var showSortMenu by remember { mutableStateOf(false) }
    var showEditDialog by remember { mutableStateOf(false) }
    var activeOverlayCardId by remember { mutableStateOf<String?>(null) }

    // Search query state (filters SexMex scenes in SexMex mode; studio search in StashDB mode)
    var searchQuery by rememberSaveable(baseKey, activeSource) { mutableStateOf("") }
    var debouncedStashStudioQuery by remember(baseKey, activeSource) { mutableStateOf("") }
    var isSearchExpanded by rememberSaveable(baseKey) { mutableStateOf(false) }

    LaunchedEffect(searchQuery, activeSource) {
        if (activeSource == SexMexPerformerSource.STASHDB) {
            if (searchQuery.isBlank()) {
                debouncedStashStudioQuery = ""
            } else if (searchQuery.trim() != debouncedStashStudioQuery) {
                delay(350L)
                debouncedStashStudioQuery = searchQuery.trim()
            }
        }
    }

    // --- SexMex Source State ---
    val sexMexCacheKey = baseKey
    val sexMexScrollKey = remember(sexMexCacheKey) { "sexmex_performer_grid_$sexMexCacheKey" }
    val initialSexMexCache = remember(sexMexCacheKey) { viewModel.getSexMexPerformerCache(sexMexCacheKey) }

    var sexMexScenes by remember(sexMexCacheKey) { mutableStateOf(initialSexMexCache?.scenes ?: emptyList()) }
    var sexMexNextPageUrl by remember(sexMexCacheKey) { mutableStateOf(initialSexMexCache?.nextPageUrl) }
    var resolvedModelUrl by remember(sexMexCacheKey) { mutableStateOf(initialSexMexCache?.resolvedUrl) }
    var isSexMexLoading by remember(sexMexCacheKey) { mutableStateOf(initialSexMexCache == null || initialSexMexCache.scenes.isEmpty()) }
    var isSexMexLoadingMore by remember(sexMexCacheKey) { mutableStateOf(false) }
    var sexMexError by remember(sexMexCacheKey) { mutableStateOf<String?>(null) }
    var sexMexSort by rememberSaveable(sexMexCacheKey) { mutableStateOf(SexMexPerformerSortMode.LATEST) }

    val initialSexMexScroll = remember(sexMexScrollKey) { viewModel.getScrollPosition(sexMexScrollKey) }
    val sexMexGridState = rememberLazyGridState(
        initialFirstVisibleItemIndex = initialSexMexScroll.first,
        initialFirstVisibleItemScrollOffset = initialSexMexScroll.second
    )

    // --- StashDB Source State ---
    val stashCacheKey = remember(cleanDisplayName) { "sexmex_stashdb_${cleanDisplayName.lowercase()}" }
    val stashScrollKey = remember(stashCacheKey) { "sexmex_stashdb_grid_$stashCacheKey" }
    val initialStashCache = remember(stashCacheKey) { viewModel.getActorScreenCache(stashCacheKey) }
    val currentStudioFilterSignature = remember(
        settings.enableStudioFilter,
        settings.blockedStudioNames,
        settings.blockedStudioIds
    ) {
        viewModel.buildStudioFilterSignature(settings)
    }
    val effectiveHideUpcoming = settings.hideUpcomingJavScenes

    var stashSort by rememberSaveable(stashCacheKey) {
        mutableStateOf(initialStashCache?.sortMode ?: viewModel.getActorPreferredSortMode(stashCacheKey))
    }
    var resolvedStashPerformerId by remember(stashCacheKey) {
        mutableStateOf(initialStashCache?.resolvedPerformerId.orEmpty())
    }
    var stashRawScenes by remember(stashCacheKey) {
        mutableStateOf(initialStashCache?.let { it.rawScenes.ifEmpty { it.scenes } } ?: emptyList())
    }
    var stashScenes by remember(stashCacheKey) {
        mutableStateOf(
            (initialStashCache?.scenes ?: emptyList()).filterNot { scene ->
                viewModel.isStudioBlocked(scene.studioId, scene.studioName, settings) ||
                    viewModel.isStudioBlocked(scene.parentStudioId, scene.parentStudioName, settings)
            }
        )
    }
    var isStashLoading by remember(stashCacheKey) { mutableStateOf(initialStashCache == null || stashScenes.isEmpty()) }
    var isStashLoadingMore by remember(stashCacheKey) { mutableStateOf(false) }
    var isStashFetchingPage by remember(stashCacheKey) { mutableStateOf(false) }
    var stashLoadJob by remember(stashCacheKey) { mutableStateOf<Job?>(null) }
    var stashRequestToken by remember(stashCacheKey) { mutableIntStateOf(0) }
    var stashCurrentPage by remember(stashCacheKey) { mutableIntStateOf(initialStashCache?.currentPage ?: 1) }
    var stashCanLoadMore by remember(stashCacheKey) { mutableStateOf(initialStashCache?.canLoadMore ?: false) }
    var stashError by remember(stashCacheKey) { mutableStateOf<String?>(null) }
    var lastRequestedStashNextPage by remember(
        stashCacheKey,
        stashSort,
        debouncedStashStudioQuery,
        effectiveHideUpcoming
    ) {
        mutableIntStateOf(initialStashCache?.currentPage ?: 1)
    }

    val initialStashScroll = remember(stashScrollKey) { viewModel.getScrollPosition(stashScrollKey) }
    val stashGridState = rememberLazyGridState(
        initialFirstVisibleItemIndex = initialStashScroll.first,
        initialFirstVisibleItemScrollOffset = initialStashScroll.second
    )

    // --- Avatar Resolution & Framing (Matches Actor.kt) ---
    val scenePerformerAvatar = remember(stashScenes, cleanDisplayName) {
        stashScenes.firstNotNullOfOrNull { scene ->
            (scene.allPerformers + scene.femalePerformers).firstOrNull { p ->
                cleanPerformerName(p.name).equals(cleanDisplayName, ignoreCase = true)
            }?.imageUrl?.trim()?.takeIf { it.isNotEmpty() && !it.contains("sexmex", ignoreCase = true) }
        }
    }
    val immediateAvatarUrl = remember(fallbackFramingActor?.imageUrl, performer.imageUrl, scenePerformerAvatar) {
        fallbackFramingActor?.imageUrl?.trim()?.takeIf { it.isNotEmpty() }
            ?: performer.imageUrl?.trim()?.takeIf { it.isNotEmpty() && !it.contains("sexmex", ignoreCase = true) }
            ?: scenePerformerAvatar
    }
    var resolvedStashAvatar by remember(baseKey) { mutableStateOf<String?>(null) }
    var isResolvingAvatar by remember(baseKey) { mutableStateOf(false) }

    LaunchedEffect(baseKey, cleanDisplayName, immediateAvatarUrl) {
        if (immediateAvatarUrl.isNullOrBlank() && cleanDisplayName.isNotBlank()) {
            isResolvingAvatar = true
            try {
                val apiKey = settings.stashDbApiKey.ifBlank { TestDefaults.STASHDB_KEY }
                resolvedStashAvatar = StashDbApiService.resolvePerformerAvatarFromStashDb(
                    performerName = cleanDisplayName,
                    apiKey = apiKey,
                    isJavStash = false
                )
            } catch (e: Exception) {
                if (e is CancellationException) throw e
            } finally {
                isResolvingAvatar = false
            }
        } else {
            isResolvingAvatar = false
        }
    }

    val resolvedFraming = remember(fallbackFramingActor, immediateAvatarUrl, resolvedStashAvatar) {
        com.example.data.util.ActorPhotoFraming.resolveFraming(
            savedActor = fallbackFramingActor,
            fallbackImageUrl = immediateAvatarUrl ?: resolvedStashAvatar
        )
    }

    // --- SexMex Loading ---
    suspend fun loadInitialSexMex() {
        isSexMexLoading = true
        sexMexError = null
        try {
            val page = SexMexScraper.scrapePerformerScenes(
                performerName = cleanDisplayName,
                rawPerformerId = performer.id
            )
            sexMexScenes = page.scenes
            sexMexNextPageUrl = page.nextPageUrl
            resolvedModelUrl = page.resolvedUrl
            viewModel.putSexMexPerformerCache(
                sexMexCacheKey,
                MainViewModel.SexMexPerformerCacheEntry(
                    resolvedUrl = page.resolvedUrl,
                    scenes = page.scenes,
                    nextPageUrl = page.nextPageUrl
                )
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            sexMexError = e.localizedMessage ?: "Failed to load SexMex scenes"
        } finally {
            isSexMexLoading = false
        }
    }

    suspend fun loadNextSexMexPage() {
        val targetNextUrl = sexMexNextPageUrl ?: return
        if (isSexMexLoading || isSexMexLoadingMore) return
        isSexMexLoadingMore = true
        try {
            val nextPage = SexMexScraper.scrapeSexMexPageWithPagination(targetNextUrl)
            val merged = (sexMexScenes + nextPage.scenes).distinctBy { it.id }
            sexMexScenes = merged
            sexMexNextPageUrl = nextPage.nextPageUrl?.takeIf { it != targetNextUrl }
            viewModel.putSexMexPerformerCache(
                sexMexCacheKey,
                MainViewModel.SexMexPerformerCacheEntry(
                    resolvedUrl = resolvedModelUrl,
                    scenes = merged,
                    nextPageUrl = sexMexNextPageUrl
                )
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
        } finally {
            isSexMexLoadingMore = false
        }
    }

    LaunchedEffect(sexMexCacheKey) {
        if (initialSexMexCache == null || initialSexMexCache.scenes.isEmpty()) {
            loadInitialSexMex()
        }
    }

    // --- StashDB Loading ---
    suspend fun loadStashPage(startPage: Int, append: Boolean, token: Int) {
        val apiKey = settings.stashDbApiKey.ifBlank { TestDefaults.STASHDB_KEY }
        isStashFetchingPage = true
        if (append) {
            isStashLoadingMore = true
        } else {
            isStashLoading = true
            stashError = null
            lastRequestedStashNextPage = 1
        }
        try {
            var targetId = resolvedStashPerformerId
            if (targetId.isBlank() && cleanDisplayName.isNotBlank()) {
                val searchRes = StashDbApiService.searchPerformers(
                    query = cleanDisplayName,
                    apiKey = apiKey,
                    blockMalePerformers = false,
                    isJavStash = false
                ).getOrNull()
                currentCoroutineContext().ensureActive()
                if (token != stashRequestToken) return
                val matched = searchRes?.firstOrNull {
                    it.name.equals(cleanDisplayName, ignoreCase = true)
                } ?: searchRes?.firstOrNull()
                if (matched != null) {
                    targetId = matched.id
                    resolvedStashPerformerId = matched.id
                    if (!matched.imageUrl.isNullOrBlank() && resolvedStashAvatar.isNullOrBlank()) {
                        resolvedStashAvatar = matched.imageUrl
                    }
                }
            }

            if (targetId.isNotBlank()) {
                val res = StashDbApiService.queryPerformerScenesWithStudioFilter(
                    performerId = targetId,
                    studioQuery = debouncedStashStudioQuery,
                    apiKey = apiKey,
                    page = startPage,
                    perPage = 24,
                    blockMalePerformers = settings.blockMalePerformers,
                    sortMode = stashSort,
                    isJavStash = false,
                    hideCompilations = false,
                    hideVr = false
                )
                currentCoroutineContext().ensureActive()
                if (token != stashRequestToken) return

                val queryResult = res.getOrNull()
                if (queryResult != null) {
                    val rawFetched = queryResult.scenes
                    val filteredFetched = rawFetched.filterNot { scene ->
                        viewModel.isStudioBlocked(scene.studioId, scene.studioName, settings) ||
                            viewModel.isStudioBlocked(scene.parentStudioId, scene.parentStudioName, settings)
                    }
                    val accumulatedRaw = if (append) (stashRawScenes + rawFetched).distinctBy { it.id } else rawFetched
                    val accumulated = if (append) (stashScenes + filteredFetched).distinctBy { it.id } else filteredFetched
                    val rawSize = queryResult.rawFetchedCount
                    val updatedCanLoadMore = rawSize > 0 && (startPage * 24 < queryResult.count || rawSize >= 24)

                    stashRawScenes = accumulatedRaw
                    stashScenes = accumulated
                    stashCurrentPage = startPage
                    lastRequestedStashNextPage = startPage
                    stashCanLoadMore = updatedCanLoadMore

                    viewModel.putActorScreenCache(
                        stashCacheKey,
                        MainViewModel.ActorScreenCacheEntry(
                            resolvedPerformerId = targetId,
                            scenes = accumulated,
                            rawScenes = accumulatedRaw,
                            currentPage = startPage,
                            canLoadMore = updatedCanLoadMore,
                            sortMode = stashSort,
                            studioQuery = debouncedStashStudioQuery,
                            blockMalePerformers = settings.blockMalePerformers,
                            hideCompilations = false,
                            hideVr = false,
                            hideUpcoming = effectiveHideUpcoming,
                            studioFilterSignature = currentStudioFilterSignature
                        )
                    )
                } else if (!append) {
                    stashError = res.exceptionOrNull()?.message ?: "Failed to load StashDB scenes"
                    stashScenes = emptyList()
                    stashCanLoadMore = false
                }
            } else if (!append) {
                stashScenes = emptyList()
                stashCanLoadMore = false
                stashError = "Performer not found on StashDB"
            }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            if (!append && token == stashRequestToken) {
                stashError = e.message ?: "Failed to load StashDB scenes"
            }
        } finally {
            if (token == stashRequestToken) {
                if (lastRequestedStashNextPage > stashCurrentPage) {
                    lastRequestedStashNextPage = stashCurrentPage
                }
                isStashLoading = false
                isStashLoadingMore = false
                isStashFetchingPage = false
            }
        }
    }

    fun triggerStashReload() {
        stashLoadJob?.cancel()
        val token = stashRequestToken + 1
        stashRequestToken = token
        stashLoadJob = coroutineScope.launch {
            loadStashPage(startPage = 1, append = false, token = token)
        }
    }

    LaunchedEffect(
        activeSource,
        stashCacheKey,
        stashSort,
        debouncedStashStudioQuery,
        settings.blockMalePerformers,
        effectiveHideUpcoming,
        currentStudioFilterSignature
    ) {
        if (activeSource == SexMexPerformerSource.STASHDB) {
            val latestCache = viewModel.getActorScreenCache(stashCacheKey)
            val isCacheValid = latestCache != null &&
                latestCache.scenes.isNotEmpty() &&
                latestCache.sortMode == stashSort &&
                latestCache.studioQuery == debouncedStashStudioQuery &&
                latestCache.blockMalePerformers == settings.blockMalePerformers &&
                latestCache.hideUpcoming == effectiveHideUpcoming &&
                latestCache.studioFilterSignature == currentStudioFilterSignature
            if (!isCacheValid) {
                activeOverlayCardId = null
                viewModel.saveScrollPosition(stashScrollKey, 0, 0)
                if (stashScenes.isNotEmpty()) {
                    runCatching { stashGridState.scrollToItem(0) }
                }
                triggerStashReload()
            }
        }
    }

    // --- Filtered & Sorted Displayed Scenes ---
    val displayedSexMexScenes = remember(sexMexScenes, searchQuery, sexMexSort, isSexMexSource) {
        val filter = if (isSexMexSource) searchQuery.trim().lowercase() else ""
        val filtered = if (filter.isEmpty()) {
            sexMexScenes
        } else {
            sexMexScenes.filter { scene ->
                scene.title.contains(filter, ignoreCase = true) ||
                    scene.femalePerformers.any { it.name.contains(filter, ignoreCase = true) }
            }
        }
        when (sexMexSort) {
            SexMexPerformerSortMode.LATEST -> filtered
            SexMexPerformerSortMode.OLDEST -> com.example.data.util.SceneReleasePolicy.sortWithOldestFirst(filtered)
            SexMexPerformerSortMode.TITLE -> filtered.sortedBy { it.title.lowercase() }
        }
    }

    val displayedStashScenes = remember(
        stashScenes,
        searchQuery,
        stashSort,
        isSexMexSource,
        effectiveHideUpcoming,
        settings.enableStudioFilter,
        settings.blockedStudioNames,
        settings.blockedStudioIds
    ) {
        val q = if (!isSexMexSource) searchQuery.trim().lowercase() else ""
        val filtered = stashScenes.filter { scene ->
            val allowed = !viewModel.isStudioBlocked(scene.studioId, scene.studioName, settings) &&
                !viewModel.isStudioBlocked(scene.parentStudioId, scene.parentStudioName, settings)
            val matchesQuery = q.isEmpty() ||
                scene.studioName?.lowercase()?.contains(q) == true ||
                scene.parentStudioName?.lowercase()?.contains(q) == true ||
                scene.title.lowercase().contains(q)
            val matchesUpcoming = !effectiveHideUpcoming || !com.example.data.util.SceneReleasePolicy.isUpcomingScene(scene)
            allowed && matchesQuery && matchesUpcoming
        }
        when (stashSort) {
            StashSceneSortMode.RELEASE_DATE -> com.example.data.util.SceneReleasePolicy.sortWithReleasedFirst(filtered)
            StashSceneSortMode.RELEASE_DATE_ASC -> com.example.data.util.SceneReleasePolicy.sortWithOldestFirst(filtered)
            StashSceneSortMode.TRENDING,
            StashSceneSortMode.POPULARITY -> com.example.data.util.SceneReleasePolicy.demoteUpcomingAfterReleased(filtered)
            else -> filtered
        }
    }

    val activeDisplayedScenes = if (isSexMexSource) displayedSexMexScenes else displayedStashScenes
    val activeIsLoading = if (isSexMexSource) isSexMexLoading else isStashLoading
    val activeIsLoadingMore = if (isSexMexSource) isSexMexLoadingMore else isStashLoadingMore
    val activeError = if (isSexMexSource) sexMexError else stashError
    val activeGridState = if (isSexMexSource) sexMexGridState else stashGridState

    // Persist scroll position per active source
    LaunchedEffect(activeGridState, activeSource, activeDisplayedScenes.isNotEmpty(), activeIsLoading) {
        if (!activeIsLoading && activeDisplayedScenes.isNotEmpty()) {
            val key = if (activeSource == SexMexPerformerSource.SEXMEX) sexMexScrollKey else stashScrollKey
            snapshotFlow {
                val idx = activeGridState.firstVisibleItemIndex
                val off = if (activeGridState.isScrollInProgress) {
                    (activeGridState.firstVisibleItemScrollOffset / 32) * 32
                } else {
                    activeGridState.firstVisibleItemScrollOffset
                }
                idx to off
            }.distinctUntilChanged().collect { (index, offset) ->
                viewModel.saveScrollPosition(key, index, offset)
            }
        }
    }

    LaunchedEffect(activeGridState.isScrollInProgress) {
        if (activeGridState.isScrollInProgress) {
            focusManager.clearFocus()
        }
    }

    // SexMex Infinite Pagination
    val shouldTriggerSexMexMore by remember(
        sexMexGridState,
        displayedSexMexScenes.size,
        sexMexNextPageUrl,
        isSexMexLoading,
        isSexMexLoadingMore,
        searchQuery,
        isSexMexSource
    ) {
        derivedStateOf {
            if (!isSexMexSource || sexMexNextPageUrl.isNullOrBlank() || isSexMexLoading || isSexMexLoadingMore ||
                displayedSexMexScenes.isEmpty() || searchQuery.isNotBlank()
            ) {
                false
            } else {
                val lastVisible = sexMexGridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                lastVisible >= (displayedSexMexScenes.size - 3).coerceAtLeast(0)
            }
        }
    }
    LaunchedEffect(shouldTriggerSexMexMore) {
        if (shouldTriggerSexMexMore) {
            loadNextSexMexPage()
        }
    }

    // StashDB Infinite Pagination
    val currentDisplayedStash by rememberUpdatedState(displayedStashScenes)
    LaunchedEffect(
        stashGridState,
        activeSource,
        stashCacheKey,
        stashSort,
        debouncedStashStudioQuery,
        effectiveHideUpcoming
    ) {
        if (activeSource == SexMexPerformerSource.STASHDB) {
            snapshotFlow {
                val visibleSceneItems = stashGridState.layoutInfo.visibleItemsInfo.filter { info ->
                    val k = info.key.toString()
                    k != "sexmex_profile_header" &&
                        k != "sexmex_source_switcher" &&
                        !k.startsWith("sexmex_perf_skel_") &&
                        !k.startsWith("sexmex_perf_more_skel_") &&
                        !k.startsWith("sexmex_perf_loading_more_")
                }
                val lastVisibleSceneIdx = visibleSceneItems.maxOfOrNull { (it.index - 2).coerceAtLeast(0) } ?: -1
                val count = currentDisplayedStash.size
                val nextPage = stashCurrentPage + 1
                val isNearBottom = !stashGridState.canScrollForward || lastVisibleSceneIdx >= (count - 8).coerceAtLeast(0)
                val shouldFetch = stashCanLoadMore &&
                    !isStashLoading &&
                    !isStashLoadingMore &&
                    !isStashFetchingPage &&
                    (count > 0 || stashScenes.isNotEmpty()) &&
                    isNearBottom &&
                    lastRequestedStashNextPage < nextPage
                if (shouldFetch) nextPage else null
            }.distinctUntilChanged().collect { nextPage ->
                if (nextPage != null && !isStashFetchingPage && lastRequestedStashNextPage < nextPage && stashLoadJob?.isActive != true) {
                    lastRequestedStashNextPage = nextPage
                    val token = stashRequestToken + 1
                    stashRequestToken = token
                    stashLoadJob = coroutineScope.launch {
                        loadStashPage(startPage = nextPage, append = true, token = token)
                    }
                }
            }
        }
    }

    // Heart always saves/unsaves as a dedicated SexMex catalog on Home
    val onToggleFavoriteSexMex: () -> Unit = {
        viewModel.toggleSaveSexMexActor(
            performer = performer.copy(
                name = effectiveDisplayName,
                imageUrl = resolvedFraming.imageUrl.ifBlank { performer.imageUrl },
                isJavStash = false
            ),
            resolvedModelUrl = resolvedModelUrl
        )
    }

    val hasSortOrFilterBadge = activeSource != SexMexPerformerSource.SEXMEX ||
        sexMexSort != SexMexPerformerSortMode.LATEST ||
        stashSort != StashSceneSortMode.RELEASE_DATE ||
        effectiveHideUpcoming

    BackHandler {
        when {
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
                searchPlaceholder = if (isSexMexSource) {
                    "Filter SexMex scenes..."
                } else {
                    "Search studio in $effectiveDisplayName..."
                },
                searchTestTag = "sexmex_performer_filter_input",
                onSearchSubmit = {
                    focusManager.clearFocus()
                    if (!isSexMexSource) {
                        debouncedStashStudioQuery = searchQuery.trim()
                    }
                },
                showBorder = false,
                actions = {
                    if (isFavorited) {
                        IconButton(
                            onClick = { showEditDialog = true },
                            modifier = Modifier.testTag("sexmex_performer_edit_button")
                        ) {
                            Icon(
                                imageVector = appIcon(AppIconRole.EDIT),
                                contentDescription = "Edit Actor",
                                tint = palette.textPrimary
                            )
                        }
                    }

                    IconButton(
                        onClick = { showSortMenu = true },
                        modifier = Modifier.testTag("sexmex_performer_sort_button")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = appIcon(AppIconRole.SORT),
                                contentDescription = "Sort & Filter",
                                tint = palette.textPrimary
                            )
                            if (hasSortOrFilterBadge) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .offset(x = 3.dp, y = (-2).dp)
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(palette.textPrimary)
                                )
                            }
                        }
                    }

                    IconButton(
                        onClick = { isSearchExpanded = true },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("sexmex_performer_filter_button")
                    ) {
                        Icon(
                            imageVector = appIcon(AppIconRole.SEARCH),
                            contentDescription = if (isSexMexSource) "Filter Scenes" else "Search Studio",
                            tint = palette.textPrimary
                        )
                    }
                }
            )
        }
    ) { paddingValues ->
        when {
            !activeIsLoading && activeDisplayedScenes.isEmpty() -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(paddingValues)
                ) {
                    ActorProfileHeader(
                        displayName = effectiveDisplayName,
                        avatarUrl = resolvedFraming.imageUrl,
                        isResolvingAvatar = isResolvingAvatar,
                        posX = resolvedFraming.posX,
                        posY = resolvedFraming.posY,
                        zoom = resolvedFraming.zoom,
                        isFavorited = isFavorited,
                        onAvatarClick = { if (isFavorited) showEditDialog = true },
                        onHeartClick = onToggleFavoriteSexMex,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 14.dp, end = 14.dp, top = 8.dp)
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    SexMexSourceSwitcherBar(
                        activeSource = activeSource,
                        onSelectSource = { selected ->
                            if (activeSource != selected) {
                                activeOverlayCardId = null
                                activeSource = selected
                            }
                        },
                        modifier = Modifier.padding(horizontal = 14.dp)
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
                                    searchQuery.isNotBlank() -> if (isSexMexSource) {
                                        "No SexMex scenes match \"$searchQuery\""
                                    } else {
                                        "No scenes found for studio \"$searchQuery\""
                                    }
                                    !activeError.isNullOrBlank() -> activeError
                                    else -> "No ${activeSource.label} scenes found for $effectiveDisplayName"
                                },
                                color = palette.textPrimary,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                textAlign = TextAlign.Center
                            )
                            if (searchQuery.isNotBlank()) {
                                TextButton(
                                    onClick = { searchQuery = "" },
                                    modifier = Modifier.testTag("sexmex_performer_clear_filter_button")
                                ) {
                                    Text(
                                        text = if (isSexMexSource) "Clear Filter" else "Clear Studio Filter",
                                        color = accent,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            } else {
                                TextButton(
                                    onClick = {
                                        if (isSexMexSource) {
                                            coroutineScope.launch { loadInitialSexMex() }
                                        } else {
                                            triggerStashReload()
                                        }
                                    },
                                    modifier = Modifier.testTag("sexmex_performer_retry_button")
                                ) {
                                    Text("Retry", color = accent, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }

            else -> {
                val sharedShimmer = if (activeIsLoading || activeIsLoadingMore) ShimmerBrush(targetValue = 900f) else null
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(paddingValues)
                ) {
                    LazyVerticalGrid(
                        state = activeGridState,
                        columns = GridCells.Fixed(2),
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("sexmex_performer_scenes_grid"),
                        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 120.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        item(
                            key = "sexmex_profile_header",
                            span = { GridItemSpan(maxLineSpan) }
                        ) {
                            ActorProfileHeader(
                                displayName = effectiveDisplayName,
                                avatarUrl = resolvedFraming.imageUrl,
                                isResolvingAvatar = isResolvingAvatar,
                                posX = resolvedFraming.posX,
                                posY = resolvedFraming.posY,
                                zoom = resolvedFraming.zoom,
                                isFavorited = isFavorited,
                                onAvatarClick = { if (isFavorited) showEditDialog = true },
                                onHeartClick = onToggleFavoriteSexMex,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        item(
                            key = "sexmex_source_switcher",
                            span = { GridItemSpan(maxLineSpan) }
                        ) {
                            SexMexSourceSwitcherBar(
                                activeSource = activeSource,
                                onSelectSource = { selected ->
                                    if (activeSource != selected) {
                                        activeOverlayCardId = null
                                        activeSource = selected
                                    }
                                }
                            )
                        }

                        if (activeIsLoading && activeDisplayedScenes.isEmpty()) {
                            items(8, key = { "sexmex_perf_skel_${activeSource.name}_$it" }) {
                                CompactCatalogLinkCardSkeleton(
                                    isJavStash = false,
                                    shimmerBrush = sharedShimmer,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        } else {
                            items(
                                items = activeDisplayedScenes,
                                key = { "${activeSource.name}_${it.id}" }
                            ) { scene ->
                                val cardKey = "sexmex_perf_${activeSource.name}_${scene.id}"
                                val isSaved = remember(savedSceneKeys, scene.id) {
                                    com.example.data.util.SceneSavePolicy.isSceneKeySaved(savedSceneKeys, scene)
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
                                            if (isSexMexSource) {
                                                viewModel.openSexMexPerformer(perf)
                                            } else if (!perf.name.equals(effectiveDisplayName, ignoreCase = true)) {
                                                viewModel.openHomeCatalogActor(scene, perf)
                                            }
                                        }
                                    },
                                    onStudioClick = {
                                        activeOverlayCardId = null
                                        viewModel.openHomeCatalogStudio(scene)
                                    },
                                    onCardClick = {
                                        viewModel.navigateTo(ScreenState.StashSceneDetails(scene))
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .animateItem()
                                )
                            }

                            if (activeIsLoadingMore) {
                                item(
                                    key = "sexmex_perf_loading_more_${activeSource.name}",
                                    span = { GridItemSpan(maxLineSpan) }
                                ) {
                                    PaginationLoadingMoreBanner(
                                        modifier = Modifier.testTag("sexmex_performer_loading_more_indicator")
                                    )
                                }

                                items(2, key = { "sexmex_perf_more_skel_${activeSource.name}_$it" }) {
                                    CompactCatalogLinkCardSkeleton(
                                        isJavStash = false,
                                        shimmerBrush = sharedShimmer,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }
                        }
                    }

                    if (activeIsLoading && activeDisplayedScenes.isNotEmpty()) {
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

    if (showSortMenu) {
        SexMexPerformerSortFilterSheet(
            activeSource = activeSource,
            sexMexSort = sexMexSort,
            stashSort = stashSort,
            hideUpcoming = effectiveHideUpcoming,
            onDismiss = { showSortMenu = false },
            onSelectSource = { selected ->
                if (activeSource != selected) {
                    activeOverlayCardId = null
                    activeSource = selected
                }
            },
            onSelectSexMexSort = { sexMexSort = it },
            onSelectStashSort = { mode ->
                if (stashSort != mode) {
                    stashSort = mode
                    viewModel.setActorSceneSortMode(stashCacheKey, mode)
                }
            },
            onToggleHideUpcoming = { viewModel.setHideUpcomingJavScenes(it) },
            onReset = {
                activeOverlayCardId = null
                activeSource = SexMexPerformerSource.SEXMEX
                sexMexSort = SexMexPerformerSortMode.LATEST
                if (stashSort != StashSceneSortMode.RELEASE_DATE) {
                    stashSort = StashSceneSortMode.RELEASE_DATE
                    viewModel.setActorSceneSortMode(stashCacheKey, StashSceneSortMode.RELEASE_DATE)
                }
                viewModel.setHideUpcomingJavScenes(false)
            }
        )
    }

    if (showEditDialog && matchedSexMexActor != null) {
        val currentSavedEntity = matchedSexMexActor!!
        val stashApiKey = settings.stashDbApiKey.ifBlank { TestDefaults.STASHDB_KEY }
        val javApiKey = settings.javstashApiKey.ifBlank { TestDefaults.JAVSTASH_KEY }

        val extraPerformerPortraits = remember(stashScenes, cleanDisplayName) {
            stashScenes.asSequence()
                .flatMap { (it.allPerformers + it.femalePerformers).asSequence() }
                .filter { p -> cleanPerformerName(p.name).equals(cleanDisplayName, ignoreCase = true) }
                .flatMap { p -> (listOfNotNull(p.imageUrl) + p.images).asSequence() }
                .map { it.trim() }
                .filter { it.isNotEmpty() && !it.contains("sexmex", ignoreCase = true) }
                .distinct()
                .toList()
        }

        // Present clean display name in dialog and preserve SexMex catalog identity on save
        val dialogActor = currentSavedEntity.copy(
            name = SexMexScraper.stripSexMexCatalogSuffix(currentSavedEntity.name),
            stashDbId = resolvedStashPerformerId.ifBlank { null }
        )

        ActorDetailsDialog(
            actor = dialogActor,
            stashDbApiKey = stashApiKey,
            secondaryApiKey = javApiKey,
            extraCandidateImages = extraPerformerPortraits,
            existingNames = allActors
                .filter { it.id != currentSavedEntity.id }
                .map { SexMexScraper.stripSexMexCatalogSuffix(it.name) },
            showDeleteOption = true,
            onDismiss = { showEditDialog = false },
            onSave = { updated ->
                val preservedSexMexId = currentSavedEntity.stashDbId
                    ?.takeIf { SexMexScraper.isSexMexActorId(it) }
                    ?: SexMexScraper.buildSexMexActorId(resolvedModelUrl ?: performer.id, updated.name)
                val formattedName = SexMexScraper.formatSexMexActorCatalogName(updated.name)
                customEditedActorId = updated.id
                viewModel.saveActor(
                    updated.copy(
                        name = formattedName,
                        stashDbId = preservedSexMexId,
                        isJavStash = false
                    )
                )
            },
            onDeleteCascade = { idToDelete ->
                viewModel.deleteActorWithCascade(idToDelete)
                showEditDialog = false
            }
        )
    }
}
