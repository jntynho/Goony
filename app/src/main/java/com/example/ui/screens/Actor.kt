package com.example.ui.screens

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.compose.AsyncImagePainter
import coil.compose.rememberAsyncImagePainter
import coil.request.ImageRequest
import com.example.data.TestDefaults
import com.example.data.local.entity.ActorEntity
import com.example.network.PornhubProfileSort
import com.example.network.PornhubScraper
import com.example.network.SexMexScraper
import com.example.network.StashDbApiService
import com.example.network.StashPerformer
import com.example.network.StashScene
import com.example.network.StashSceneSortMode
import com.example.ui.MainViewModel
import com.example.ui.ScreenState
import com.example.ui.components.ActorDetailsDialog
import com.example.ui.components.AppTophead
import com.example.ui.components.NavIconType
import com.example.ui.components.PrivacyScrim
import com.example.ui.components.ShimmerBrush
import com.example.ui.components.applyActorZoomAndPan
import com.example.ui.components.isAppLightTheme
import com.example.ui.theme.LocalAccentColor
import com.example.ui.theme.LocalBetaTestPrivacy
import com.example.ui.theme.LocalVaultPalette
import com.example.ui.theme.icons.AppIconRole
import com.example.ui.theme.icons.appIcon
import com.example.ui.theme.privacyImageBlur
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/**
 * Dedicated Actor scenes screen navigated from Home / Details.
 * Displays performer scenes in a 2-column grid (2 results per row),
 * with StashDB's 7 sort modes and a search bar to filter/search by Studio.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ActorScreen(
    viewModel: MainViewModel,
    performer: StashPerformer,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val palette = LocalVaultPalette.current
    val accent = LocalAccentColor.current
    val focusManager = LocalFocusManager.current
    val coroutineScope = rememberCoroutineScope()

    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val allLinks by viewModel.allLinks.collectAsStateWithLifecycle()
    val savingSceneIds by viewModel.savingHomeSceneIds.collectAsStateWithLifecycle()

    val savedCatalogScenes by viewModel.savedCatalogScenes.collectAsStateWithLifecycle()

    val savedSceneKeys = remember(allLinks, savedCatalogScenes) {
        com.example.data.util.SceneSavePolicy.buildSavedSceneKeys(allLinks, savedCatalogScenes)
    }

    val allActors by viewModel.allActors.collectAsStateWithLifecycle()
    val cleanDisplayName = remember(performer.name) {
        cleanPerformerName(performer.name).ifBlank { "Actor" }
    }

    val pornhubProfileUrl = remember(performer.id) {
        PornhubScraper.extractActorProfileUrl(performer.id)
    }
    var isJavActorMode by rememberSaveable(performer.id, performer.name, performer.isJavStash) {
        mutableStateOf(performer.isJavStash)
    }
    val isJavStash = isJavActorMode
    val isPornhubMode = pornhubProfileUrl != null && !isJavStash
    val hideJavCompilations by viewModel.hideJavCompilations.collectAsStateWithLifecycle()
    val hideJavVr by viewModel.hideJavVr.collectAsStateWithLifecycle()
    val effectiveHideCompilations = isJavStash && hideJavCompilations
    val effectiveHideVr = isJavStash && hideJavVr
    val effectiveHideUpcoming = settings.hideUpcomingJavScenes

    val actorCacheKey = remember(performer.id, cleanDisplayName, isJavStash, isPornhubMode) {
        val sourcePrefix = when {
            isJavStash -> "jav"
            isPornhubMode -> "ph"
            else -> "stash"
        }
        "${sourcePrefix}_${performer.id.trim()}_${cleanDisplayName.lowercase()}"
    }
    val scrollKey = remember(actorCacheKey) { "actor_screen_grid_$actorCacheKey" }
    val initialCache = remember(actorCacheKey) { viewModel.getActorScreenCache(actorCacheKey) }

    var customEditedActorId by rememberSaveable(actorCacheKey) { mutableStateOf<String?>(null) }

    val matchedActorEntity by remember(allActors, cleanDisplayName, performer.id, performer.name, customEditedActorId) {
        derivedStateOf {
            customEditedActorId?.let { id -> allActors.firstOrNull { it.id == id } }
                ?: com.example.data.util.ActorPhotoFraming.findMatchingNonSexMexActor(
                    actors = allActors,
                    id = performer.id,
                    name = cleanDisplayName.ifBlank { performer.name }
                )
        }
    }
    val isFavorited = matchedActorEntity != null
    val effectiveDisplayName = matchedActorEntity?.name?.trim()?.takeIf { it.isNotEmpty() } ?: cleanDisplayName

    var studioSearchQuery by rememberSaveable(actorCacheKey) { mutableStateOf(initialCache?.studioQuery ?: "") }
    var debouncedStudioQuery by remember(actorCacheKey) { mutableStateOf(studioSearchQuery.trim()) }
    var isSearchExpanded by rememberSaveable(actorCacheKey) { mutableStateOf(studioSearchQuery.isNotEmpty()) }
    var currentSort by rememberSaveable(actorCacheKey) {
        mutableStateOf(initialCache?.sortMode ?: viewModel.getActorPreferredSortMode(actorCacheKey))
    }
    var showSortMenu by remember { mutableStateOf(false) }
    var showEditDialog by remember { mutableStateOf(false) }

    var resolvedPerformerId by remember(actorCacheKey) {
        val cachedId = initialCache?.resolvedPerformerId.orEmpty()
        if (cachedId.isNotBlank()) {
            mutableStateOf(cachedId)
        } else if (isPornhubMode) {
            mutableStateOf(pornhubProfileUrl.orEmpty())
        } else if (isJavStash != performer.isJavStash) {
            // Source switched between StashDB and JAVStash: resolve the ID against the active source
            mutableStateOf("")
        } else {
            val rawId = performer.id.trim()
            val isStashUuid = rawId.isNotEmpty() &&
                !rawId.startsWith("sexmex:", ignoreCase = true) &&
                !rawId.startsWith("ph_profile:", ignoreCase = true) &&
                !rawId.startsWith("http", ignoreCase = true) &&
                !rawId.startsWith("actor_", ignoreCase = true) &&
                (rawId.matches(Regex("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$")) || rawId.length >= 32)
            mutableStateOf(if (isStashUuid) rawId else "")
        }
    }

    val currentStudioFilterSignature = remember(
        settings.enableStudioFilter,
        settings.blockedStudioNames,
        settings.blockedStudioIds
    ) {
        viewModel.buildStudioFilterSignature(settings)
    }

    var rawScenes by remember(actorCacheKey) {
        mutableStateOf(initialCache?.let { it.rawScenes.ifEmpty { it.scenes } } ?: emptyList())
    }
    var scenes by remember(actorCacheKey) {
        mutableStateOf(
            (initialCache?.scenes ?: emptyList()).filterNot { scene ->
                viewModel.isStudioBlocked(scene.studioId, scene.studioName, settings) ||
                    viewModel.isStudioBlocked(scene.parentStudioId, scene.parentStudioName, settings)
            }
        )
    }
    var isLoading by remember(actorCacheKey) { mutableStateOf(initialCache == null || scenes.isEmpty()) }
    var isLoadingMore by remember(actorCacheKey) { mutableStateOf(false) }
    var isFetchingPage by remember(actorCacheKey) { mutableStateOf(false) }
    var activeLoadJob by remember(actorCacheKey) { mutableStateOf<Job?>(null) }
    var activeRequestToken by remember(actorCacheKey) { mutableIntStateOf(0) }
    var currentPage by remember(actorCacheKey) { mutableIntStateOf(initialCache?.currentPage ?: 1) }
    var canLoadMore by remember(actorCacheKey) { mutableStateOf(initialCache?.canLoadMore ?: false) }
    var errorMessage by remember(actorCacheKey) { mutableStateOf<String?>(null) }
    var resolvedAvatarUrl by remember(actorCacheKey) { mutableStateOf<String?>(null) }
    var isResolvingAvatar by remember(actorCacheKey) { mutableStateOf(false) }

    var activeOverlayCardId by remember { mutableStateOf<String?>(null) }
    val initialScroll = remember(scrollKey) { viewModel.getScrollPosition(scrollKey) }
    val gridState = rememberLazyGridState(
        initialFirstVisibleItemIndex = initialScroll.first,
        initialFirstVisibleItemScrollOffset = initialScroll.second
    )

    BackHandler {
        when {
            activeOverlayCardId != null -> activeOverlayCardId = null
            isSearchExpanded -> {
                if (studioSearchQuery.isNotEmpty()) {
                    studioSearchQuery = ""
                } else {
                    isSearchExpanded = false
                }
            }
            else -> onBack()
        }
    }

    LaunchedEffect(studioSearchQuery) {
        if (studioSearchQuery.isBlank()) {
            debouncedStudioQuery = ""
        } else if (studioSearchQuery.trim() != debouncedStudioQuery) {
            delay(350L)
            debouncedStudioQuery = studioSearchQuery.trim()
        }
    }

    LaunchedEffect(gridState.isScrollInProgress) {
        if (gridState.isScrollInProgress) {
            focusManager.clearFocus()
        }
    }

    var lastRequestedNextPage by remember(
        actorCacheKey,
        currentSort,
        debouncedStudioQuery,
        effectiveHideCompilations,
        effectiveHideVr,
        effectiveHideUpcoming
    ) {
        mutableIntStateOf(initialCache?.currentPage ?: 1)
    }

    suspend fun loadPage(startPage: Int, append: Boolean, requestToken: Int) {
        if (isPornhubMode) {
            isFetchingPage = true
            if (append) {
                isLoadingMore = true
            } else {
                isLoading = true
                errorMessage = null
                lastRequestedNextPage = 1
            }
            try {
                val phSort = when (currentSort) {
                    StashSceneSortMode.POPULARITY,
                    StashSceneSortMode.TRENDING -> PornhubProfileSort.MOST_VIEWED
                    StashSceneSortMode.DURATION -> PornhubProfileSort.LONGEST
                    else -> PornhubProfileSort.MOST_RECENT
                }
                val pageData = PornhubScraper.fetchProfileVideos(
                    profileName = cleanDisplayName,
                    profileUrl = pornhubProfileUrl,
                    sort = phSort,
                    page = startPage
                )
                currentCoroutineContext().ensureActive()
                if (requestToken != activeRequestToken) return

                val fetched = pageData.items
                    .map { viewModel.mapPornhubItemToStashScene(it) }
                    .distinctBy { it.id }

                val fetchedAvatar = pageData.profileDetails?.avatarUrl?.trim().orEmpty()
                if (fetchedAvatar.isNotBlank() && resolvedAvatarUrl.isNullOrBlank()) {
                    resolvedAvatarUrl = fetchedAvatar
                }

                val accumulated = if (append) {
                    (scenes + fetched).distinctBy { it.id }
                } else {
                    fetched
                }

                rawScenes = accumulated
                scenes = accumulated
                currentPage = startPage
                lastRequestedNextPage = startPage
                canLoadMore = pageData.hasNextPage && fetched.isNotEmpty()
                if (!append && accumulated.isEmpty()) {
                    errorMessage = "No scenes found for $effectiveDisplayName"
                }

                viewModel.putActorScreenCache(
                    actorCacheKey,
                    MainViewModel.ActorScreenCacheEntry(
                        resolvedPerformerId = pornhubProfileUrl.orEmpty(),
                        scenes = accumulated,
                        rawScenes = accumulated,
                        currentPage = startPage,
                        canLoadMore = canLoadMore,
                        sortMode = currentSort,
                        studioQuery = debouncedStudioQuery,
                        blockMalePerformers = settings.blockMalePerformers,
                        hideCompilations = false,
                        hideVr = false,
                        hideUpcoming = effectiveHideUpcoming,
                        studioFilterSignature = currentStudioFilterSignature
                    )
                )
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                if (!append && requestToken == activeRequestToken) {
                    errorMessage = e.message ?: "Failed to load Pornhub scenes"
                }
            } finally {
                if (requestToken == activeRequestToken) {
                    if (lastRequestedNextPage > currentPage) {
                        lastRequestedNextPage = currentPage
                    }
                    isLoading = false
                    isLoadingMore = false
                    isFetchingPage = false
                }
            }
            return
        }

        val apiKey = if (isJavStash) {
            settings.javstashApiKey.ifBlank { TestDefaults.JAVSTASH_KEY }
        } else {
            settings.stashDbApiKey.ifBlank { TestDefaults.STASHDB_KEY }
        }
        isFetchingPage = true
        if (append) {
            isLoadingMore = true
        } else {
            isLoading = true
            errorMessage = null
            lastRequestedNextPage = 1
        }

        try {
            var targetId = resolvedPerformerId
            if (targetId.isBlank() && performer.name.isNotBlank()) {
                val cleanName = cleanPerformerName(performer.name)
                val searchRes = StashDbApiService.searchPerformers(
                    query = cleanName,
                    apiKey = apiKey,
                    blockMalePerformers = false,
                    isJavStash = isJavStash
                ).getOrNull()
                currentCoroutineContext().ensureActive()
                if (requestToken != activeRequestToken) return
                val matched = searchRes?.firstOrNull {
                    it.name.equals(cleanName, ignoreCase = true)
                } ?: searchRes?.firstOrNull()
                if (matched != null) {
                    targetId = matched.id
                    resolvedPerformerId = matched.id
                    if (!matched.imageUrl.isNullOrBlank() && resolvedAvatarUrl.isNullOrBlank()) {
                        resolvedAvatarUrl = matched.imageUrl
                    }
                }
            }

            if (targetId.isNotBlank()) {
                var pageToFetch = startPage
                var accumulatedRawScenes = if (append) rawScenes else emptyList()
                var accumulatedScenes = if (append) scenes else emptyList()
                var extraPagesFetched = 0
                val hasStudioFilter = settings.enableStudioFilter &&
                    (settings.blockedStudioNames.isNotEmpty() || settings.blockedStudioIds.isNotEmpty())
                val maxExtraAutoPages = if (
                    effectiveHideCompilations ||
                    effectiveHideVr ||
                    effectiveHideUpcoming ||
                    hasStudioFilter
                ) 4 else 0
                val localStudioQuery = studioSearchQuery.trim().lowercase()

                while (true) {
                    currentCoroutineContext().ensureActive()
                    if (requestToken != activeRequestToken) return

                    val res = StashDbApiService.queryPerformerScenesWithStudioFilter(
                        performerId = targetId,
                        studioQuery = debouncedStudioQuery,
                        apiKey = apiKey,
                        page = pageToFetch,
                        perPage = 24,
                        blockMalePerformers = settings.blockMalePerformers,
                        sortMode = currentSort,
                        isJavStash = isJavStash,
                        hideCompilations = effectiveHideCompilations,
                        hideVr = effectiveHideVr
                    )
                    currentCoroutineContext().ensureActive()
                    if (requestToken != activeRequestToken) return

                    val queryResult = res.getOrNull()
                    if (queryResult != null) {
                        val rawFetched = queryResult.scenes
                        val fetched = rawFetched.filterNot { scene ->
                            viewModel.isStudioBlocked(scene.studioId, scene.studioName, settings) ||
                                viewModel.isStudioBlocked(scene.parentStudioId, scene.parentStudioName, settings)
                        }
                        val beforeIds = if (append || extraPagesFetched > 0) {
                            accumulatedScenes.mapTo(HashSet(accumulatedScenes.size)) { it.id }
                        } else {
                            emptySet()
                        }
                        val newlyAddedScenes = if (beforeIds.isEmpty()) fetched else fetched.filter { it.id !in beforeIds }
                        accumulatedRawScenes = if (append || extraPagesFetched > 0) {
                            (accumulatedRawScenes + rawFetched).distinctBy { it.id }
                        } else {
                            rawFetched
                        }
                        accumulatedScenes = if (append || extraPagesFetched > 0) {
                            (accumulatedScenes + fetched).distinctBy { it.id }
                        } else {
                            fetched
                        }

                        val rawSize = queryResult.rawFetchedCount
                        val updatedCanLoadMore = rawSize > 0 &&
                            (pageToFetch * 24 < queryResult.count || rawSize >= 24)

                        rawScenes = accumulatedRawScenes
                        scenes = accumulatedScenes
                        currentPage = pageToFetch
                        lastRequestedNextPage = pageToFetch
                        canLoadMore = updatedCanLoadMore

                        viewModel.putActorScreenCache(
                            actorCacheKey,
                            MainViewModel.ActorScreenCacheEntry(
                                resolvedPerformerId = targetId,
                                scenes = accumulatedScenes,
                                rawScenes = accumulatedRawScenes,
                                currentPage = pageToFetch,
                                canLoadMore = updatedCanLoadMore,
                                sortMode = currentSort,
                                studioQuery = debouncedStudioQuery,
                                blockMalePerformers = settings.blockMalePerformers,
                                hideCompilations = effectiveHideCompilations,
                                hideVr = effectiveHideVr,
                                hideUpcoming = effectiveHideUpcoming,
                                studioFilterSignature = currentStudioFilterSignature
                            )
                        )

                        val visibleAccumulatedCount = accumulatedScenes.count { scene ->
                            val matchesStudio = localStudioQuery.isEmpty() ||
                                scene.studioName?.lowercase()?.contains(localStudioQuery) == true ||
                                scene.parentStudioName?.lowercase()?.contains(localStudioQuery) == true ||
                                scene.title.lowercase().contains(localStudioQuery)
                            val matchesComp = !effectiveHideCompilations || !StashDbApiService.isCompilationScene(scene)
                            val matchesVr = !effectiveHideVr || !StashDbApiService.isVrScene(scene)
                            val matchesUpcoming = !effectiveHideUpcoming || !com.example.data.util.SceneReleasePolicy.isUpcomingScene(scene)
                            matchesStudio && matchesComp && matchesVr && matchesUpcoming
                        }

                        val shouldAutoFetchMore = (
                            effectiveHideCompilations ||
                                effectiveHideVr ||
                                effectiveHideUpcoming ||
                                hasStudioFilter
                            ) &&
                            updatedCanLoadMore &&
                            extraPagesFetched < maxExtraAutoPages &&
                            ((!append && visibleAccumulatedCount < 10) || (append && newlyAddedScenes.isEmpty()))

                        if (shouldAutoFetchMore) {
                            extraPagesFetched++
                            pageToFetch++
                        } else {
                            break
                        }
                    } else {
                        if (!append && extraPagesFetched == 0) {
                            errorMessage = res.exceptionOrNull()?.message ?: "Failed to load scenes"
                            scenes = emptyList()
                            canLoadMore = false
                        }
                        break
                    }
                }
            } else {
                if (!append) {
                    scenes = emptyList()
                    canLoadMore = false
                    errorMessage = if (isJavStash) "Performer not found on JAVStash" else "Performer not found on StashDB"
                }
            }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            if (!append && requestToken == activeRequestToken) {
                errorMessage = e.message ?: "Failed to load performer scenes"
            }
        } finally {
            if (requestToken == activeRequestToken) {
                if (lastRequestedNextPage > currentPage) {
                    lastRequestedNextPage = currentPage
                }
                isLoading = false
                isLoadingMore = false
                isFetchingPage = false
            }
        }
    }

    fun triggerReload() {
        activeLoadJob?.cancel()
        val token = activeRequestToken + 1
        activeRequestToken = token
        activeLoadJob = coroutineScope.launch {
            loadPage(startPage = 1, append = false, requestToken = token)
        }
    }

    LaunchedEffect(actorCacheKey, currentStudioFilterSignature) {
        val base = rawScenes.ifEmpty { scenes }
        if (base.isNotEmpty()) {
            val filtered = base.filterNot { scene ->
                viewModel.isStudioBlocked(scene.studioId, scene.studioName, settings) ||
                    viewModel.isStudioBlocked(scene.parentStudioId, scene.parentStudioName, settings)
            }
            if (filtered != scenes) {
                scenes = filtered
                activeOverlayCardId = null
            }
        }
    }

    LaunchedEffect(
        actorCacheKey,
        currentSort,
        debouncedStudioQuery,
        settings.blockMalePerformers,
        effectiveHideCompilations,
        effectiveHideVr,
        effectiveHideUpcoming,
        currentStudioFilterSignature
    ) {
        val latestCache = viewModel.getActorScreenCache(actorCacheKey)
        val isCacheValid = latestCache != null &&
            latestCache.scenes.isNotEmpty() &&
            latestCache.sortMode == currentSort &&
            latestCache.studioQuery == debouncedStudioQuery &&
            latestCache.blockMalePerformers == settings.blockMalePerformers &&
            latestCache.hideCompilations == effectiveHideCompilations &&
            latestCache.hideVr == effectiveHideVr &&
            latestCache.hideUpcoming == effectiveHideUpcoming &&
            latestCache.studioFilterSignature == currentStudioFilterSignature
        if (!isCacheValid) {
            activeOverlayCardId = null
            viewModel.saveScrollPosition(scrollKey, 0, 0)
            if (scenes.isNotEmpty()) {
                gridState.scrollToItem(0)
            }
            triggerReload()
        }
    }

    // Instant client-side studio block + search + release/JAVStash filtering & natural ordering
    val displayedScenes = remember(
        scenes,
        studioSearchQuery,
        currentSort,
        isPornhubMode,
        effectiveHideCompilations,
        effectiveHideVr,
        effectiveHideUpcoming,
        settings.enableStudioFilter,
        settings.blockedStudioNames,
        settings.blockedStudioIds
    ) {
        val q = studioSearchQuery.trim().lowercase()
        val filtered = scenes.filter { scene ->
            if (isPornhubMode) {
                q.isEmpty() ||
                    scene.title.lowercase().contains(q) ||
                    scene.studioName?.lowercase()?.contains(q) == true ||
                    scene.allPerformers.any { it.name.lowercase().contains(q) }
            } else {
                val isAllowedStudio = !viewModel.isStudioBlocked(scene.studioId, scene.studioName, settings) &&
                    !viewModel.isStudioBlocked(scene.parentStudioId, scene.parentStudioName, settings)
                val matchesStudio = q.isEmpty() ||
                    scene.studioName?.lowercase()?.contains(q) == true ||
                    scene.parentStudioName?.lowercase()?.contains(q) == true ||
                    scene.title.lowercase().contains(q)
                val matchesComp = !effectiveHideCompilations || !StashDbApiService.isCompilationScene(scene)
                val matchesVr = !effectiveHideVr || !StashDbApiService.isVrScene(scene)
                val matchesUpcoming = !effectiveHideUpcoming || !com.example.data.util.SceneReleasePolicy.isUpcomingScene(scene)
                isAllowedStudio && matchesStudio && matchesComp && matchesVr && matchesUpcoming
            }
        }
        if (isPornhubMode) {
            when (currentSort) {
                StashSceneSortMode.TITLE -> filtered.sortedBy { it.title.lowercase() }
                StashSceneSortMode.DURATION -> filtered.sortedByDescending { it.durationSeconds ?: 0 }
                StashSceneSortMode.RELEASE_DATE_ASC -> com.example.data.util.SceneReleasePolicy.sortWithOldestFirst(filtered)
                else -> filtered
            }
        } else {
            when (currentSort) {
                StashSceneSortMode.RELEASE_DATE -> com.example.data.util.SceneReleasePolicy.sortWithReleasedFirst(filtered)
                StashSceneSortMode.RELEASE_DATE_ASC -> com.example.data.util.SceneReleasePolicy.sortWithOldestFirst(filtered)
                StashSceneSortMode.TRENDING,
                StashSceneSortMode.POPULARITY -> com.example.data.util.SceneReleasePolicy.demoteUpcomingAfterReleased(filtered)
                else -> filtered
            }
        }
    }

    val currentDisplayedScenes by rememberUpdatedState(displayedScenes)

    // Persist scroll position when browsing
    LaunchedEffect(gridState, isLoading, displayedScenes.isNotEmpty()) {
        if (!isLoading && displayedScenes.isNotEmpty()) {
            snapshotFlow {
                val idx = gridState.firstVisibleItemIndex
                val off = if (gridState.isScrollInProgress) {
                    (gridState.firstVisibleItemScrollOffset / 32) * 32
                } else {
                    gridState.firstVisibleItemScrollOffset
                }
                idx to off
            }.distinctUntilChanged().collect { (index, offset) ->
                viewModel.saveScrollPosition(scrollKey, index, offset)
            }
        }
    }

    // Smart infinite scroll: observe layout + updated displayedScenes state inside snapshotFlow and launch loadPage
    // in coroutineScope so setting isLoadingMore/isFetchingPage never cancels the in-flight request.
    LaunchedEffect(
        gridState,
        actorCacheKey,
        currentSort,
        debouncedStudioQuery,
        effectiveHideCompilations,
        effectiveHideVr,
        effectiveHideUpcoming
    ) {
        snapshotFlow {
            val visibleSceneItems = gridState.layoutInfo.visibleItemsInfo.filter { info ->
                val k = info.key.toString()
                k != "profile_header" &&
                    !k.startsWith("more_skel_") &&
                    !k.startsWith("init_skel_") &&
                    !k.startsWith("loading_more_footer_")
            }
            val lastVisibleSceneIdx = visibleSceneItems.maxOfOrNull { (it.index - 1).coerceAtLeast(0) } ?: -1
            val count = currentDisplayedScenes.size
            val nextPage = currentPage + 1
            val isNearBottom = !gridState.canScrollForward || lastVisibleSceneIdx >= (count - 8).coerceAtLeast(0)
            val shouldFetchNext = canLoadMore &&
                !isLoading &&
                !isLoadingMore &&
                !isFetchingPage &&
                (count > 0 || scenes.isNotEmpty()) &&
                isNearBottom &&
                lastRequestedNextPage < nextPage
            if (shouldFetchNext) nextPage else null
        }.distinctUntilChanged().collect { nextPageToLoad ->
            if (nextPageToLoad != null && !isFetchingPage && lastRequestedNextPage < nextPageToLoad && activeLoadJob?.isActive != true) {
                lastRequestedNextPage = nextPageToLoad
                val token = activeRequestToken + 1
                activeRequestToken = token
                activeLoadJob = coroutineScope.launch {
                    loadPage(startPage = nextPageToLoad, append = true, requestToken = token)
                }
            }
        }
    }

    val scenePerformerAvatar = remember(scenes, performer.id, cleanDisplayName) {
        scenes.firstNotNullOfOrNull { scene ->
            (scene.allPerformers + scene.femalePerformers).firstOrNull { p ->
                (performer.id.isNotBlank() && p.id.equals(performer.id, ignoreCase = true)) ||
                    cleanPerformerName(p.name).equals(cleanDisplayName, ignoreCase = true)
            }?.imageUrl?.trim()?.takeIf { it.isNotEmpty() && !it.contains("sexmex", ignoreCase = true) }
        }
    }
    val immediateAvatarUrl = remember(matchedActorEntity?.imageUrl, performer.imageUrl, scenePerformerAvatar) {
        matchedActorEntity?.imageUrl?.trim()?.takeIf { it.isNotEmpty() }
            ?: performer.imageUrl?.trim()?.takeIf { it.isNotEmpty() && !it.contains("sexmex", ignoreCase = true) }
            ?: scenePerformerAvatar
    }
    LaunchedEffect(actorCacheKey, cleanDisplayName, isJavStash, isPornhubMode, immediateAvatarUrl) {
        if (!isPornhubMode && immediateAvatarUrl.isNullOrBlank() && cleanDisplayName.isNotBlank()) {
            isResolvingAvatar = true
            try {
                val apiKey = if (isJavStash) {
                    settings.javstashApiKey.ifBlank { TestDefaults.JAVSTASH_KEY }
                } else {
                    settings.stashDbApiKey.ifBlank { TestDefaults.STASHDB_KEY }
                }
                resolvedAvatarUrl = StashDbApiService.resolvePerformerAvatarFromStashDb(
                    performerName = cleanDisplayName,
                    apiKey = apiKey,
                    isJavStash = isJavStash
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

    val resolvedFraming = remember(matchedActorEntity, immediateAvatarUrl, resolvedAvatarUrl) {
        com.example.data.util.ActorPhotoFraming.resolveFraming(
            savedActor = matchedActorEntity,
            fallbackImageUrl = immediateAvatarUrl ?: resolvedAvatarUrl
        )
    }
    val effectiveAvatarUrl = resolvedFraming.imageUrl
    val effectivePosX = resolvedFraming.posX
    val effectivePosY = resolvedFraming.posY
    val effectiveZoom = resolvedFraming.zoom

    val onToggleFavoriteActor: () -> Unit = {
        viewModel.toggleSaveActor(
            performer.copy(
                id = matchedActorEntity?.stashDbId ?: resolvedPerformerId.ifBlank { performer.id },
                name = effectiveDisplayName,
                imageUrl = effectiveAvatarUrl.ifBlank { performer.imageUrl },
                isJavStash = isJavStash
            )
        )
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
                        if (studioSearchQuery.isNotEmpty()) {
                            studioSearchQuery = ""
                        }
                        isSearchExpanded = false
                    } else {
                        onBack()
                    }
                },
                searchQuery = studioSearchQuery,
                onSearchQueryChange = { studioSearchQuery = it },
                isSearchExpanded = isSearchExpanded,
                onSearchExpandedChange = { isSearchExpanded = it },
                searchPlaceholder = if (isPornhubMode) {
                    "Search in $effectiveDisplayName..."
                } else {
                    "Search studio in $effectiveDisplayName..."
                },
                searchTestTag = "actor_screen_studio_search_input",
                onSearchSubmit = {
                    focusManager.clearFocus()
                    debouncedStudioQuery = studioSearchQuery.trim()
                },
                showBorder = false,
                actions = {
                    // Edit Button (Opens ActorDetailsDialog for favorited actors only)
                    if (isFavorited) {
                        IconButton(
                            onClick = { showEditDialog = true },
                            modifier = Modifier.testTag("actor_screen_edit_button")
                        ) {
                            Icon(
                                imageVector = appIcon(AppIconRole.EDIT),
                                contentDescription = "Edit Actor",
                                tint = palette.textPrimary
                            )
                        }
                    }

                    // Sort & Filter Button (Opens clean BottomSheet)
                    IconButton(
                        onClick = { showSortMenu = true },
                        modifier = Modifier.testTag("actor_screen_sort_button")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = appIcon(AppIconRole.SORT),
                                contentDescription = "Sort Scenes",
                                tint = palette.textPrimary
                            )
                            if (currentSort != StashSceneSortMode.RELEASE_DATE ||
                                isJavActorMode != performer.isJavStash ||
                                effectiveHideCompilations ||
                                effectiveHideVr ||
                                effectiveHideUpcoming
                            ) {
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

                    // Search Button (for searching Studio within Actor scenes)
                    IconButton(
                        onClick = { isSearchExpanded = true },
                        modifier = Modifier.testTag("actor_screen_search_button")
                    ) {
                        Icon(
                            imageVector = appIcon(AppIconRole.SEARCH),
                            contentDescription = "Search Studio",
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
                        isResolvingAvatar = isResolvingAvatar,
                        posX = effectivePosX,
                        posY = effectivePosY,
                        zoom = effectiveZoom,
                        isFavorited = isFavorited,
                        onAvatarClick = { showEditDialog = true },
                        onHeartClick = onToggleFavoriteActor,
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
                                text = if (studioSearchQuery.isNotBlank()) {
                                    if (isPornhubMode) {
                                        "No scenes found for \"$studioSearchQuery\""
                                    } else {
                                        "No scenes found for studio \"$studioSearchQuery\""
                                    }
                                } else {
                                    errorMessage ?: "No scenes found for $effectiveDisplayName"
                                },
                                color = palette.textPrimary,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                textAlign = TextAlign.Center
                            )
                            if (studioSearchQuery.isNotBlank()) {
                                TextButton(onClick = { studioSearchQuery = "" }) {
                                    Text(
                                        text = if (isPornhubMode) "Clear Search" else "Clear Studio Filter",
                                        color = accent,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            } else {
                                TextButton(
                                    onClick = { triggerReload() }
                                ) {
                                    Text("Retry", color = accent, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }

            else -> {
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
                            .testTag("actor_scenes_grid"),
                        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 120.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        item(
                            key = "profile_header",
                            span = { GridItemSpan(maxLineSpan) }
                        ) {
                            ActorProfileHeader(
                                displayName = effectiveDisplayName,
                                avatarUrl = effectiveAvatarUrl,
                                isResolvingAvatar = isResolvingAvatar,
                                posX = effectivePosX,
                                posY = effectivePosY,
                                zoom = effectiveZoom,
                                isFavorited = isFavorited,
                                onAvatarClick = { showEditDialog = true },
                                onHeartClick = onToggleFavoriteActor,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        if (isLoading && displayedScenes.isEmpty()) {
                            items(8, key = { "init_skel_$it" }) {
                                CompactCatalogLinkCardSkeleton(
                                    isJavStash = isJavStash,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        } else {
                            items(displayedScenes, key = { it.id }) { scene ->
                                val cardKey = "actor_feed_${scene.id}"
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
                                        if (perf != null && !perf.id.equals(performer.id, ignoreCase = true) && !perf.name.equals(performer.name, ignoreCase = true)) {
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
                                    key = "loading_more_footer_$currentPage",
                                    span = { GridItemSpan(maxLineSpan) }
                                ) {
                                    PaginationLoadingMoreBanner(
                                        modifier = Modifier.testTag("actor_loading_more_indicator")
                                    )
                                }

                                items(2, key = { "more_skel_${currentPage}_$it" }) {
                                    CompactCatalogLinkCardSkeleton(
                                        isJavStash = isJavStash,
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

    if (showSortMenu) {
        val sortSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showSortMenu = false },
            sheetState = sortSheetState,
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
                        text = "Sort & Filter",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = palette.textPrimary
                    )
                    AnimatedVisibility(
                        visible = currentSort != StashSceneSortMode.RELEASE_DATE ||
                            isJavActorMode != performer.isJavStash ||
                            (isJavStash && (effectiveHideCompilations || effectiveHideVr)) ||
                            effectiveHideUpcoming,
                        enter = fadeIn(tween(150)),
                        exit = fadeOut(tween(150))
                    ) {
                        Box(
                            modifier = Modifier
                                .height(48.dp)
                                .defaultMinSize(minWidth = 48.dp)
                                .clip(CircleShape)
                                .clickable {
                                    if (currentSort != StashSceneSortMode.RELEASE_DATE) {
                                        currentSort = StashSceneSortMode.RELEASE_DATE
                                        viewModel.setActorSceneSortMode(actorCacheKey, StashSceneSortMode.RELEASE_DATE)
                                    }
                                    if (isJavActorMode != performer.isJavStash) {
                                        activeLoadJob?.cancel()
                                        isJavActorMode = performer.isJavStash
                                    }
                                    viewModel.setJavHideCompilations(false)
                                    viewModel.setJavHideVr(false)
                                    viewModel.setHideUpcomingJavScenes(false)
                                }
                                .padding(horizontal = 12.dp)
                                .testTag("javstash_reset_filters_button"),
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

                Column(
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    StashSceneSortMode.entries.forEach { mode ->
                        val isSelected = currentSort == mode
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(
                                    if (isSelected) accent.copy(alpha = 0.12f) else Color.Transparent
                                )
                                .clickable {
                                    showSortMenu = false
                                    if (currentSort != mode) {
                                        currentSort = mode
                                        viewModel.setActorSceneSortMode(actorCacheKey, mode)
                                    }
                                }
                                .defaultMinSize(minHeight = 48.dp)
                                .padding(horizontal = 14.dp, vertical = 10.dp)
                                .testTag("actor_sort_option_${mode.name.lowercase()}"),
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
                                    imageVector = appIcon(AppIconRole.CHECK, isActive = true),
                                    contentDescription = "Selected",
                                    tint = accent,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }

                HorizontalDivider(
                    color = palette.border.copy(alpha = 0.4f),
                    modifier = Modifier.padding(vertical = 14.dp)
                )

                Text(
                    text = if (isJavStash) "JAVStash Filters" else "Source & Filters",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.textMuted,
                    letterSpacing = 0.4.sp,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp)
                )

                Spacer(modifier = Modifier.height(4.dp))

                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    ActorSheetToggleRow(
                        label = "Jav Actor",
                        checked = isJavActorMode,
                        onCheckedChange = { enabled ->
                            if (isJavActorMode != enabled) {
                                activeLoadJob?.cancel()
                                activeOverlayCardId = null
                                isJavActorMode = enabled
                            }
                        },
                        accent = accent,
                        textColor = palette.textPrimary,
                        trackOffColor = palette.surface,
                        borderOffColor = palette.border,
                        testTag = "actor_toggle_jav_actor"
                    )

                    if (isJavStash) {
                        ActorSheetToggleRow(
                            label = "Hide Compilations",
                            checked = hideJavCompilations,
                            onCheckedChange = { viewModel.setJavHideCompilations(it) },
                            accent = accent,
                            textColor = palette.textPrimary,
                            trackOffColor = palette.surface,
                            borderOffColor = palette.border,
                            testTag = "javstash_toggle_hide_compilations"
                        )

                        ActorSheetToggleRow(
                            label = "Hide VR",
                            checked = hideJavVr,
                            onCheckedChange = { viewModel.setJavHideVr(it) },
                            accent = accent,
                            textColor = palette.textPrimary,
                            trackOffColor = palette.surface,
                            borderOffColor = palette.border,
                            testTag = "javstash_toggle_hide_vr"
                        )
                    }

                    if (!isPornhubMode) {
                        ActorSheetToggleRow(
                            label = "Hide Upcoming",
                            checked = effectiveHideUpcoming,
                            onCheckedChange = { viewModel.setHideUpcomingJavScenes(it) },
                            accent = accent,
                            textColor = palette.textPrimary,
                            trackOffColor = palette.surface,
                            borderOffColor = palette.border,
                            testTag = "javstash_toggle_hide_upcoming"
                        )
                    }
                }
            }
        }
    }

    if (showEditDialog && matchedActorEntity != null) {
        val currentSavedEntity = matchedActorEntity!!
        val effectiveIsJavStash = isJavStash || currentSavedEntity.isJavStash
        val cleanFallbackStashDbId = resolvedPerformerId.ifBlank {
            performer.id.takeIf {
                it.isNotBlank() &&
                    !it.startsWith("sexmex:", ignoreCase = true) &&
                    !it.startsWith("http", ignoreCase = true) &&
                    !it.startsWith("actor_", ignoreCase = true)
            }.orEmpty()
        }.ifBlank { null }

        val targetEntity = currentSavedEntity.copy(
            stashDbId = currentSavedEntity.stashDbId?.takeIf { it.isNotBlank() } ?: cleanFallbackStashDbId,
            isJavStash = effectiveIsJavStash
        )

        val javApiKey = settings.javstashApiKey.ifBlank { TestDefaults.JAVSTASH_KEY }
        val stashApiKey = settings.stashDbApiKey.ifBlank { TestDefaults.STASHDB_KEY }
        val activeApiKey = if (effectiveIsJavStash) javApiKey else stashApiKey
        val secondaryApiKey = if (effectiveIsJavStash) stashApiKey else javApiKey

        val extraPerformerPortraits = remember(scenes, cleanDisplayName, resolvedPerformerId, performer.id) {
            val targetIds = setOfNotNull(
                resolvedPerformerId.takeIf { it.isNotBlank() },
                performer.id.takeIf { it.isNotBlank() }
            )
            scenes.asSequence()
                .flatMap { (it.allPerformers + it.femalePerformers).asSequence() }
                .filter { p ->
                    (p.id.isNotBlank() && p.id in targetIds) ||
                        cleanPerformerName(p.name).equals(cleanDisplayName, ignoreCase = true)
                }
                .flatMap { p -> (listOfNotNull(p.imageUrl) + p.images).asSequence() }
                .map { it.trim() }
                .filter { it.isNotEmpty() && !it.contains("sexmex", ignoreCase = true) }
                .distinct()
                .toList()
        }

        ActorDetailsDialog(
            actor = targetEntity,
            stashDbApiKey = activeApiKey,
            secondaryApiKey = secondaryApiKey,
            extraCandidateImages = extraPerformerPortraits,
            existingNames = allActors.map { it.name },
            showDeleteOption = true,
            onDismiss = { showEditDialog = false },
            onSave = { updated ->
                customEditedActorId = updated.id
                viewModel.saveActor(updated)
            },
            onDeleteCascade = { idToDelete ->
                viewModel.deleteActorWithCascade(idToDelete)
                showEditDialog = false
            }
        )
    }
}

@Composable
internal fun ActorProfileHeader(
    displayName: String,
    avatarUrl: String,
    isResolvingAvatar: Boolean,
    posX: Float,
    posY: Float,
    zoom: Float,
    isFavorited: Boolean,
    onAvatarClick: () -> Unit,
    onHeartClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val palette = LocalVaultPalette.current
    val isBetaTest = LocalBetaTestPrivacy.current
    val isLight = isAppLightTheme()
    val circleBorderColor = if (isLight) Color.Black else Color.White

    val heartTint = palette.textPrimary

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Box(
            modifier = Modifier
                .size(72.dp)
                .clip(CircleShape)
                .background(palette.surface)
                .clickable(onClick = onAvatarClick)
                .testTag("actor_profile_avatar"),
            contentAlignment = Alignment.Center
        ) {
                val cleanUrl = avatarUrl.trim()
                if (cleanUrl.isNotEmpty()) {
                    val imageRequest = remember(cleanUrl, context) {
                        ImageRequest.Builder(context)
                            .data(cleanUrl)
                            .size(256, 256)
                            .precision(coil.size.Precision.INEXACT)
                            .allowHardware(true)
                            .memoryCacheKey(cleanUrl)
                            .diskCacheKey(cleanUrl)
                            .crossfade(180)
                            .build()
                    }
                    val painter = rememberAsyncImagePainter(model = imageRequest)
                    val isPainterLoading = painter.state is AsyncImagePainter.State.Loading
                    val isPainterError = painter.state is AsyncImagePainter.State.Error
                    val imageAlpha by animateFloatAsState(
                        targetValue = if (painter.state is AsyncImagePainter.State.Success) 1f else 0f,
                        animationSpec = tween(durationMillis = 220, easing = LinearOutSlowInEasing),
                        label = "actor_avatar_reveal"
                    )

                    if (isPainterLoading) {
                        val shimmerBrush = ShimmerBrush(targetValue = 900f)
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(palette.cardBg)
                                .background(shimmerBrush)
                        )
                    }

                    if (!isPainterError) {
                        val z = zoom.coerceIn(1f, 3f)
                        val biasX = (posX.coerceIn(0f, 100f) - 50f) / 50f
                        val biasY = (posY.coerceIn(0f, 100f) - 50f) / 50f

                        Image(
                            painter = painter,
                            contentDescription = displayName,
                            contentScale = ContentScale.Crop,
                            alignment = BiasAlignment(biasX, biasY),
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer { alpha = imageAlpha }
                                .privacyImageBlur(isBetaTest)
                                .applyActorZoomAndPan(z, biasX, biasY)
                        )

                        if (isBetaTest && !isPainterLoading) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(PrivacyScrim)
                            )
                        }
                    } else {
                        Icon(
                            imageVector = appIcon(AppIconRole.ACTOR),
                            contentDescription = null,
                            tint = palette.textSecondary.copy(alpha = 0.85f),
                            modifier = Modifier.size(32.dp)
                        )
                    }
                } else if (isResolvingAvatar) {
                    val shimmerBrush = ShimmerBrush(targetValue = 900f)
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(palette.cardBg)
                            .background(shimmerBrush)
                    )
                } else {
                    Icon(
                        imageVector = appIcon(AppIconRole.ACTOR),
                        contentDescription = null,
                        tint = palette.textSecondary.copy(alpha = 0.85f),
                        modifier = Modifier.size(32.dp)
                    )
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .border(1.75.dp, circleBorderColor, CircleShape)
                )
            }

            Text(
                text = displayName,
                color = palette.textPrimary,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .testTag("actor_profile_name")
            )

            IconButton(
                onClick = onHeartClick,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("actor_screen_heart_button")
            ) {
                Icon(
                    imageVector = appIcon(AppIconRole.HEART, isActive = isFavorited),
                    contentDescription = if (isFavorited) "Remove Actor from Saved" else "Save Actor Catalog",
                    tint = heartTint,
                    modifier = Modifier.size(25.dp)
                )
            }
    }
}

@Composable
internal fun ActorSheetToggleRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    accent: Color,
    textColor: Color,
    trackOffColor: Color,
    borderOffColor: Color,
    testTag: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable { onCheckedChange(!checked) }
            .defaultMinSize(minHeight = 52.dp)
            .padding(horizontal = 14.dp, vertical = 8.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium,
            color = textColor,
            modifier = Modifier.weight(1f)
        )
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = accent,
                uncheckedThumbColor = Color.White.copy(alpha = 0.85f),
                uncheckedTrackColor = trackOffColor,
                uncheckedBorderColor = borderOffColor
            )
        )
    }
}

@Composable
internal fun PaginationLoadingMoreBanner(
    modifier: Modifier = Modifier
) {
    val palette = LocalVaultPalette.current
    val accent = LocalAccentColor.current
    val infiniteTransition = rememberInfiniteTransition(label = "pagination_loading_pulse")
    val pulseScale by infiniteTransition.animateFloat(
        initialValue = 0.96f,
        targetValue = 1.03f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 720, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pagination_pulse_scale"
    )
    val pulseAlpha by infiniteTransition.animateFloat(
        initialValue = 0.72f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 720, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pagination_pulse_alpha"
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = Modifier.graphicsLayer {
                scaleX = pulseScale
                scaleY = pulseScale
                alpha = pulseAlpha
            },
            shape = RoundedCornerShape(50),
            color = palette.cardBg,
            border = BorderStroke(1.dp, accent.copy(alpha = 0.38f)),
            tonalElevation = 2.dp
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    color = accent,
                    strokeWidth = 2.2.dp
                )
                Text(
                    text = "Loading more results...",
                    color = palette.textPrimary,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

