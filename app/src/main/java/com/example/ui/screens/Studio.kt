package com.example.ui.screens

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImagePainter
import coil.compose.rememberAsyncImagePainter
import coil.request.ImageRequest
import com.example.R
import com.example.data.TestDefaults
import com.example.data.local.entity.StudioEntity
import com.example.data.local.entity.normalizeStudioConfigKey
import com.example.data.local.entity.parseStudioLogoConfigs
import com.example.network.SexMexScraper
import com.example.network.StashDbApiService
import com.example.network.StashScene
import com.example.network.StashSceneSortMode
import com.example.ui.MainViewModel
import com.example.ui.ScreenState
import com.example.ui.components.AppTophead
import com.example.ui.components.NavIconType
import com.example.ui.components.PrivacyScrim
import com.example.ui.components.ShimmerBrush
import com.example.ui.components.StudioDetailsDialog
import com.example.ui.components.StudioLogoBackgroundDialog
import com.example.ui.components.VaultDialogShape
import com.example.ui.components.isAppLightTheme
import com.example.ui.components.rememberResolvedStudioCircleBackground
import com.example.ui.components.vaultTopGlow
import com.example.ui.theme.LocalAccentColor
import com.example.ui.theme.LocalBetaTestPrivacy
import com.example.ui.theme.LocalVaultPalette
import com.example.ui.theme.icons.AppIconRole
import com.example.ui.theme.icons.appIcon
import com.example.ui.theme.privacyImageBlur
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/**
 * Dedicated Studio scenes screen navigated from Home / Details.
 * Displays studio scenes in a 2-column grid (2 results per row),
 * with StashDB's 7 sort modes and a search bar to filter/search by Performer.
 */
@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun StudioScreen(
    viewModel: MainViewModel,
    studioId: String?,
    studioName: String,
    isJavStash: Boolean = false,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val palette = LocalVaultPalette.current
    val accent = LocalAccentColor.current
    val focusManager = LocalFocusManager.current
    val haptic = LocalHapticFeedback.current
    val coroutineScope = rememberCoroutineScope()

    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val allLinks by viewModel.allLinks.collectAsStateWithLifecycle()
    val savingSceneIds by viewModel.savingHomeSceneIds.collectAsStateWithLifecycle()

    val savedCatalogScenes by viewModel.savedCatalogScenes.collectAsStateWithLifecycle()

    val savedSceneKeys = remember(allLinks, savedCatalogScenes) {
        com.example.data.util.SceneSavePolicy.buildSavedSceneKeys(allLinks, savedCatalogScenes)
    }

    val allStudios by viewModel.allStudios.collectAsStateWithLifecycle()
    val displayStudioTitle = studioName.trim().ifBlank { "Studio" }

    val effectiveIsJavStash = remember(isJavStash, allStudios, studioId, studioName) {
        if (isJavStash) {
            true
        } else {
            val sId = studioId?.trim().orEmpty()
            val rawName = studioName.trim()
            allStudios.any { studio ->
                studio.isJavStash && (
                    studio.name.trim().equals(rawName, ignoreCase = true) ||
                        (sId.isNotBlank() && studio.stashDbId == sId) ||
                        (sId.isNotBlank() && studio.id == sId)
                    )
            }
        }
    }
    val hideJavCompilations by viewModel.hideJavCompilations.collectAsStateWithLifecycle()
    val hideJavVr by viewModel.hideJavVr.collectAsStateWithLifecycle()
    val effectiveHideCompilations = effectiveIsJavStash && hideJavCompilations
    val effectiveHideVr = effectiveIsJavStash && hideJavVr
    val effectiveHideUpcoming = settings.hideUpcomingJavScenes
    val currentStudioFilterSignature = remember(
        settings.enableStudioFilter,
        settings.blockedStudioNames,
        settings.blockedStudioIds
    ) {
        viewModel.buildStudioFilterSignature(settings)
    }

    val screenKey = remember(studioId, studioName, effectiveIsJavStash) {
        "${if (effectiveIsJavStash) "jav" else "stash"}_${studioId.orEmpty().trim()}_${studioName.trim().lowercase()}"
    }
    val scrollKey = remember(screenKey) { "studio_screen_grid_$screenKey" }
    val initialCache = remember(screenKey) { viewModel.getStudioScreenCache(screenKey) }

    var customEditedStudioId by rememberSaveable(screenKey) { mutableStateOf<String?>(null) }

    val matchedStudioEntity by remember(allStudios, displayStudioTitle, studioId, studioName, effectiveIsJavStash, customEditedStudioId) {
        derivedStateOf {
            val sId = studioId?.trim().orEmpty()
            val rawName = studioName.trim()
            allStudios.firstOrNull { studio ->
                (customEditedStudioId != null && studio.id == customEditedStudioId) ||
                    (studio.isJavStash == effectiveIsJavStash && (
                        (sId.isNotBlank() &&
                            !sId.equals("sexmex", ignoreCase = true) &&
                            !studio.stashDbId.isNullOrBlank() &&
                            studio.stashDbId == sId) ||
                            (sId.isNotBlank() && studio.id.isNotBlank() && studio.id == sId) ||
                            studio.name.trim().equals(displayStudioTitle, ignoreCase = true) ||
                            studio.name.trim().equals(rawName, ignoreCase = true)
                        ))
            }
        }
    }
    val isFavorited = matchedStudioEntity != null
    val effectiveStudioTitle = matchedStudioEntity?.name?.trim()?.takeIf { it.isNotEmpty() } ?: displayStudioTitle

    var performerSearchQuery by rememberSaveable(screenKey) { mutableStateOf(initialCache?.performerQuery ?: "") }
    var debouncedPerformerQuery by remember(screenKey) { mutableStateOf(performerSearchQuery.trim()) }
    var isSearchExpanded by rememberSaveable(screenKey) { mutableStateOf(performerSearchQuery.isNotEmpty()) }
    var currentSort by rememberSaveable(screenKey) {
        mutableStateOf(initialCache?.sortMode ?: viewModel.getStudioPreferredSortMode(screenKey))
    }
    var showSortMenu by remember { mutableStateOf(false) }
    var showBlockConfirmDialog by remember { mutableStateOf(false) }
    var showEditDialog by remember { mutableStateOf(false) }
    var showBgGradientDialog by remember { mutableStateOf(false) }

    var resolvedStudioId by remember(screenKey) {
        val cachedId = initialCache?.resolvedStudioId.orEmpty()
        if (cachedId.isNotBlank()) {
            mutableStateOf(cachedId)
        } else {
            val rawId = studioId?.trim().orEmpty()
            val isStashUuid = rawId.isNotEmpty() &&
                !rawId.equals("sexmex", ignoreCase = true) &&
                !rawId.equals("pornhub", ignoreCase = true) &&
                !rawId.startsWith("http", ignoreCase = true) &&
                !rawId.startsWith("studio_", ignoreCase = true) &&
                (rawId.matches(Regex("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$")) || rawId.length >= 32)
            mutableStateOf(if (isStashUuid) rawId else "")
        }
    }
    var resolvedChildIds by remember(screenKey) { mutableStateOf(initialCache?.resolvedChildIds) }

    var scenes by remember(screenKey) { mutableStateOf(initialCache?.scenes ?: emptyList()) }
    var isLoading by remember(screenKey) { mutableStateOf(initialCache == null || initialCache.scenes.isEmpty()) }
    var isLoadingMore by remember(screenKey) { mutableStateOf(false) }
    var isFetchingPage by remember(screenKey) { mutableStateOf(false) }
    var currentPage by remember(screenKey) { mutableIntStateOf(initialCache?.currentPage ?: 1) }
    var canLoadMore by remember(screenKey) { mutableStateOf(initialCache?.canLoadMore ?: false) }
    var errorMessage by remember(screenKey) { mutableStateOf<String?>(null) }
    var sexMexNextPageUrl by remember(screenKey) { mutableStateOf(initialCache?.sexMexNextPageUrl) }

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
                if (performerSearchQuery.isNotEmpty()) {
                    performerSearchQuery = ""
                } else {
                    isSearchExpanded = false
                }
            }
            else -> onBack()
        }
    }

    LaunchedEffect(performerSearchQuery) {
        if (performerSearchQuery.isBlank()) {
            debouncedPerformerQuery = ""
        } else if (performerSearchQuery.trim() != debouncedPerformerQuery) {
            delay(350L)
            debouncedPerformerQuery = performerSearchQuery.trim()
        }
    }

    LaunchedEffect(gridState.isScrollInProgress) {
        if (gridState.isScrollInProgress) {
            focusManager.clearFocus()
        }
    }

    var lastRequestedNextPage by remember(
        screenKey,
        currentSort,
        debouncedPerformerQuery,
        effectiveHideCompilations,
        effectiveHideVr,
        effectiveHideUpcoming,
        currentStudioFilterSignature
    ) {
        mutableIntStateOf(initialCache?.currentPage ?: 1)
    }

    suspend fun loadPage(startPage: Int, append: Boolean) {
        if (isFetchingPage) return
        val apiKey = if (effectiveIsJavStash) {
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
            var targetId = resolvedStudioId
            if (targetId.isBlank() && studioName.isNotBlank()) {
                val studiosRes = StashDbApiService.searchStudios(
                    query = studioName.trim(),
                    apiKey = apiKey,
                    isJavStash = effectiveIsJavStash
                ).getOrNull()
                val matched = studiosRes?.firstOrNull {
                    it.name.equals(studioName.trim(), ignoreCase = true)
                } ?: studiosRes?.firstOrNull()
                if (matched != null) {
                    targetId = matched.id
                    resolvedStudioId = matched.id
                    resolvedChildIds = matched.childIds
                }
            }

            if (targetId.isNotBlank()) {
                var pageToFetch = startPage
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
                val localPerfQuery = performerSearchQuery.trim().lowercase()

                while (true) {
                    val res = StashDbApiService.queryStudioScenesWithPerformerFilter(
                        studioId = targetId,
                        performerQuery = debouncedPerformerQuery,
                        apiKey = apiKey,
                        page = pageToFetch,
                        perPage = 24,
                        providedChildIds = resolvedChildIds,
                        blockMalePerformers = settings.blockMalePerformers,
                        sortMode = currentSort,
                        isJavStash = effectiveIsJavStash
                    )
                    val queryResult = res.getOrNull()
                    if (queryResult != null) {
                        val fetched = queryResult.scenes.filterNot { scene ->
                            viewModel.isStudioBlocked(scene.studioId, scene.studioName, settings) ||
                                viewModel.isStudioBlocked(scene.parentStudioId, scene.parentStudioName, settings)
                        }
                        val beforeIds = if (append || extraPagesFetched > 0) {
                            accumulatedScenes.mapTo(HashSet(accumulatedScenes.size)) { it.id }
                        } else {
                            emptySet()
                        }
                        val newlyAddedScenes = if (beforeIds.isEmpty()) fetched else fetched.filter { it.id !in beforeIds }
                        accumulatedScenes = if (append || extraPagesFetched > 0) {
                            (accumulatedScenes + fetched).distinctBy { it.id }
                        } else {
                            fetched
                        }
                        val updatedCanLoadMore = queryResult.scenes.isNotEmpty() &&
                            (pageToFetch * 24 < queryResult.count || queryResult.scenes.size >= 24)
                        scenes = accumulatedScenes
                        currentPage = pageToFetch
                        lastRequestedNextPage = pageToFetch
                        canLoadMore = updatedCanLoadMore
                        viewModel.putStudioScreenCache(
                            screenKey,
                            MainViewModel.StudioScreenCacheEntry(
                                resolvedStudioId = targetId,
                                resolvedChildIds = resolvedChildIds,
                                scenes = accumulatedScenes,
                                currentPage = pageToFetch,
                                canLoadMore = updatedCanLoadMore,
                                sexMexNextPageUrl = sexMexNextPageUrl,
                                sortMode = currentSort,
                                performerQuery = debouncedPerformerQuery,
                                blockMalePerformers = settings.blockMalePerformers,
                                hideCompilations = effectiveHideCompilations,
                                hideVr = effectiveHideVr,
                                hideUpcoming = effectiveHideUpcoming,
                                studioFilterSignature = currentStudioFilterSignature
                            )
                        )

                        val visibleAccumulatedCount = accumulatedScenes.count { scene ->
                            val matchesPerf = localPerfQuery.isEmpty() ||
                                (if (settings.blockMalePerformers) scene.femalePerformers else scene.allPerformers.ifEmpty { scene.femalePerformers })
                                    .any { it.name.lowercase().contains(localPerfQuery) } ||
                                scene.title.lowercase().contains(localPerfQuery)
                            val matchesComp = !effectiveHideCompilations || !StashDbApiService.isCompilationScene(scene)
                            val matchesVr = !effectiveHideVr || !StashDbApiService.isVrScene(scene)
                            val matchesUpcoming = !effectiveHideUpcoming || !com.example.data.util.SceneReleasePolicy.isUpcomingScene(scene)
                            matchesPerf && matchesComp && matchesVr && matchesUpcoming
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
                            errorMessage = res.exceptionOrNull()?.message ?: "Failed to load studio scenes"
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
                    errorMessage = if (effectiveIsJavStash) "Studio not found on JAVStash" else "Studio not found on StashDB"
                }
            }
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            if (!append) {
                errorMessage = e.message ?: "Failed to load studio scenes"
            }
        } finally {
            if (lastRequestedNextPage > currentPage) {
                lastRequestedNextPage = currentPage
            }
            isLoading = false
            isLoadingMore = false
            isFetchingPage = false
        }
    }

    LaunchedEffect(
        screenKey,
        currentSort,
        debouncedPerformerQuery,
        settings.blockMalePerformers,
        effectiveHideCompilations,
        effectiveHideVr,
        effectiveHideUpcoming,
        currentStudioFilterSignature
    ) {
        val latestCache = viewModel.getStudioScreenCache(screenKey)
        val isCacheValid = latestCache != null &&
            latestCache.scenes.isNotEmpty() &&
            latestCache.sortMode == currentSort &&
            latestCache.performerQuery == debouncedPerformerQuery &&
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
            coroutineScope.launch {
                loadPage(startPage = 1, append = false)
            }
        }
    }

    // Instant client-side performer, release-visibility & JAVStash filtering + released-first ordering
    val displayedScenes = remember(
        scenes,
        performerSearchQuery,
        currentSort,
        settings.blockMalePerformers,
        effectiveHideCompilations,
        effectiveHideVr,
        effectiveHideUpcoming,
        settings.enableStudioFilter,
        settings.blockedStudioNames,
        settings.blockedStudioIds
    ) {
        val q = performerSearchQuery.trim().lowercase()
        val filtered = scenes.filter { scene ->
            val isAllowedStudio = !viewModel.isStudioBlocked(scene.studioId, scene.studioName, settings) &&
                !viewModel.isStudioBlocked(scene.parentStudioId, scene.parentStudioName, settings)
            val matchesComp = !effectiveHideCompilations || !StashDbApiService.isCompilationScene(scene)
            val matchesVr = !effectiveHideVr || !StashDbApiService.isVrScene(scene)
            val matchesUpcoming = !effectiveHideUpcoming || !com.example.data.util.SceneReleasePolicy.isUpcomingScene(scene)
            val matchesPerformer = q.isEmpty() || run {
                val searchablePerformers = if (settings.blockMalePerformers) {
                    scene.femalePerformers
                } else {
                    scene.allPerformers.ifEmpty { scene.femalePerformers }
                }
                searchablePerformers.any { it.name.lowercase().contains(q) } ||
                    scene.title.lowercase().contains(q)
            }
            isAllowedStudio && matchesComp && matchesVr && matchesUpcoming && matchesPerformer
        }
        when (currentSort) {
            StashSceneSortMode.RELEASE_DATE -> com.example.data.util.SceneReleasePolicy.sortWithReleasedFirst(filtered)
            StashSceneSortMode.RELEASE_DATE_ASC -> com.example.data.util.SceneReleasePolicy.sortWithOldestFirst(filtered)
            StashSceneSortMode.TRENDING,
            StashSceneSortMode.POPULARITY -> com.example.data.util.SceneReleasePolicy.demoteUpcomingAfterReleased(filtered)
            else -> filtered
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
        screenKey,
        currentSort,
        debouncedPerformerQuery,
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
            if (nextPageToLoad != null && !isFetchingPage && lastRequestedNextPage < nextPageToLoad) {
                lastRequestedNextPage = nextPageToLoad
                coroutineScope.launch {
                    loadPage(startPage = nextPageToLoad, append = true)
                }
            }
        }
    }

    val sceneStudioLogo = remember(scenes) {
        scenes.firstNotNullOfOrNull { it.studioLogo?.trim()?.takeIf(String::isNotEmpty) }
    }
    val cachedStudioLogo = remember(effectiveStudioTitle, displayStudioTitle) {
        StashDbApiService.getCachedStudioLogo(effectiveStudioTitle)
            ?: StashDbApiService.getCachedStudioLogo(displayStudioTitle)
    }
    val immediateLogoUrl = remember(
        matchedStudioEntity?.logoUrl,
        matchedStudioEntity?.imageUrl,
        cachedStudioLogo,
        sceneStudioLogo,
        effectiveStudioTitle,
        displayStudioTitle
    ) {
        matchedStudioEntity?.logoUrl?.trim()?.takeIf { it.isNotEmpty() }
            ?: matchedStudioEntity?.imageUrl?.trim()?.takeIf { it.isNotEmpty() }
            ?: cachedStudioLogo
            ?: sceneStudioLogo
            ?: if (effectiveStudioTitle.equals("SexMex", ignoreCase = true) || displayStudioTitle.equals("SexMex", ignoreCase = true)) {
                SexMexScraper.SEXMEX_LOGO_URL
            } else {
                null
            }
    }
    var resolvedLogoUrl by remember(screenKey) { mutableStateOf<String?>(null) }
    var isResolvingLogo by remember(screenKey) { mutableStateOf(false) }

    LaunchedEffect(screenKey, displayStudioTitle, effectiveIsJavStash, immediateLogoUrl) {
        if (immediateLogoUrl.isNullOrBlank() && displayStudioTitle.isNotBlank()) {
            isResolvingLogo = true
            try {
                val apiKey = if (effectiveIsJavStash) {
                    settings.javstashApiKey.ifBlank { TestDefaults.JAVSTASH_KEY }
                } else {
                    settings.stashDbApiKey.ifBlank { TestDefaults.STASHDB_KEY }
                }
                resolvedLogoUrl = StashDbApiService.resolveStudioLogoFromStashDb(
                    studioName = displayStudioTitle,
                    apiKey = apiKey,
                    isJavStash = effectiveIsJavStash
                )
            } catch (e: Exception) {
                if (e is CancellationException) throw e
            } finally {
                isResolvingLogo = false
            }
        } else {
            isResolvingLogo = false
        }
    }

    val effectiveLogoUrl = immediateLogoUrl ?: resolvedLogoUrl.orEmpty()
    val studioLogoConfigs = remember(settings.studioLogoConfigsJson) {
        parseStudioLogoConfigs(settings.studioLogoConfigsJson)
    }
    val manualBgHex = remember(
        matchedStudioEntity?.logoBgColor,
        studioLogoConfigs,
        effectiveStudioTitle,
        displayStudioTitle
    ) {
        matchedStudioEntity?.logoBgColor?.trim()?.takeIf { it.isNotEmpty() }
            ?: studioLogoConfigs[normalizeStudioConfigKey(effectiveStudioTitle)]?.circleBgColorHex?.trim()?.takeIf { it.isNotEmpty() }
            ?: studioLogoConfigs[normalizeStudioConfigKey(displayStudioTitle)]?.circleBgColorHex?.trim()?.takeIf { it.isNotEmpty() }
    }
    val isSexMexFallback = effectiveLogoUrl.isBlank() && effectiveStudioTitle.equals("SexMex", ignoreCase = true)
    val bgResolution = rememberResolvedStudioCircleBackground(
        logoUrl = effectiveLogoUrl,
        fallbackDrawableRes = if (isSexMexFallback) R.drawable.ic_sexmex else null,
        manualBgColorHex = manualBgHex
    )
    val studioBgColor = bgResolution.color
    val onToggleFavoriteStudio: () -> Unit = {
        viewModel.toggleSaveStudio(
            studioId = matchedStudioEntity?.stashDbId ?: resolvedStudioId.ifBlank { studioId },
            studioName = effectiveStudioTitle,
            studioLogo = effectiveLogoUrl.ifBlank { null },
            isJavStash = effectiveIsJavStash
        )
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = palette.bg,
        contentWindowInsets = WindowInsets.statusBars,
        topBar = {
            AppTophead(
                title = "Studio Scene",
                customTitleContent = {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .combinedClickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = {},
                                onLongClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    showBlockConfirmDialog = true
                                }
                            )
                            .defaultMinSize(minHeight = 48.dp)
                            .padding(vertical = 4.dp, horizontal = 2.dp)
                            .testTag("studio_screen_header_title"),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        Text(
                            text = "Studio Scene",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.titleLarge.copy(
                                fontWeight = FontWeight.Bold,
                                letterSpacing = (-0.5).sp
                            ),
                            color = palette.textPrimary
                        )
                    }
                },
                navIconType = NavIconType.BACK,
                onNavClick = {
                    if (isSearchExpanded) {
                        if (performerSearchQuery.isNotEmpty()) {
                            performerSearchQuery = ""
                        }
                        isSearchExpanded = false
                    } else {
                        onBack()
                    }
                },
                searchQuery = performerSearchQuery,
                onSearchQueryChange = { performerSearchQuery = it },
                isSearchExpanded = isSearchExpanded,
                onSearchExpandedChange = { isSearchExpanded = it },
                searchPlaceholder = "Search performer in $effectiveStudioTitle...",
                searchTestTag = "studio_screen_performer_search_input",
                onSearchSubmit = {
                    focusManager.clearFocus()
                    debouncedPerformerQuery = performerSearchQuery.trim()
                },
                showBorder = false,
                actions = {
                    // Edit Button (Opens StudioDetailsDialog for studio name/logo/background customization)
                    IconButton(
                        onClick = { showEditDialog = true },
                        modifier = Modifier.testTag("studio_screen_edit_button")
                    ) {
                        Icon(
                            imageVector = appIcon(AppIconRole.EDIT),
                            contentDescription = "Edit Studio",
                            tint = palette.textPrimary
                        )
                    }

                    // Sort & Filter Button (Opens clean BottomSheet)
                    IconButton(
                        onClick = { showSortMenu = true },
                        modifier = Modifier.testTag("studio_screen_sort_button")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = appIcon(AppIconRole.SORT),
                                contentDescription = "Sort Scenes",
                                tint = palette.textPrimary
                            )
                            if (currentSort != StashSceneSortMode.RELEASE_DATE || effectiveHideCompilations || effectiveHideVr || effectiveHideUpcoming) {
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

                    // Search Button (for searching Performers within Studio scenes)
                    IconButton(
                        onClick = { isSearchExpanded = true },
                        modifier = Modifier.testTag("studio_screen_search_button")
                    ) {
                        Icon(
                            imageVector = appIcon(AppIconRole.SEARCH),
                            contentDescription = "Search Performer",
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
                    StudioProfileHeader(
                        displayName = effectiveStudioTitle,
                        logoUrl = effectiveLogoUrl,
                        logoBgColor = studioBgColor,
                        isResolvingLogo = isResolvingLogo,
                        isFavorited = isFavorited,
                        onLogoClick = { showEditDialog = true },
                        onLogoLongClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            showBgGradientDialog = true
                        },
                        onNameLongClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            showBlockConfirmDialog = true
                        },
                        onHeartClick = onToggleFavoriteStudio,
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
                                text = if (performerSearchQuery.isNotBlank()) {
                                    "No scenes found for performer \"$performerSearchQuery\""
                                } else {
                                    errorMessage ?: "No scenes found for $effectiveStudioTitle"
                                },
                                color = palette.textPrimary,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                textAlign = TextAlign.Center
                            )
                            if (performerSearchQuery.isNotBlank()) {
                                TextButton(onClick = { performerSearchQuery = "" }) {
                                    Text("Clear Performer Filter", color = accent, fontWeight = FontWeight.Bold)
                                }
                            } else {
                                TextButton(
                                    onClick = {
                                        coroutineScope.launch { loadPage(startPage = 1, append = false) }
                                    }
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
                            .testTag("studio_scenes_grid"),
                        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 120.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        item(
                            key = "profile_header",
                            span = { GridItemSpan(maxLineSpan) }
                        ) {
                            StudioProfileHeader(
                                displayName = effectiveStudioTitle,
                                logoUrl = effectiveLogoUrl,
                                logoBgColor = studioBgColor,
                                isResolvingLogo = isResolvingLogo,
                                isFavorited = isFavorited,
                                onLogoClick = { showEditDialog = true },
                                onLogoLongClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    showBgGradientDialog = true
                                },
                                onNameLongClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    showBlockConfirmDialog = true
                                },
                                onHeartClick = onToggleFavoriteStudio,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        if (isLoading && displayedScenes.isEmpty()) {
                            items(8, key = { "init_skel_$it" }) {
                                CompactCatalogLinkCardSkeleton(
                                    isJavStash = effectiveIsJavStash,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        } else {
                            items(displayedScenes, key = { it.id }) { scene ->
                                val cardKey = "studio_feed_${scene.id}"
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
                                        viewModel.openHomeCatalogActor(scene, perf)
                                    },
                                    onStudioClick = {
                                        activeOverlayCardId = null
                                        if (!scene.studioName.isNullOrBlank() && !scene.studioName.equals(studioName, ignoreCase = true)) {
                                            viewModel.openHomeCatalogStudio(scene)
                                        }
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
                                        modifier = Modifier.testTag("studio_loading_more_indicator")
                                    )
                                }

                                items(2, key = { "more_skel_${currentPage}_$it" }) {
                                    CompactCatalogLinkCardSkeleton(
                                        isJavStash = effectiveIsJavStash,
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

    if (showBlockConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showBlockConfirmDialog = false },
            modifier = Modifier.vaultTopGlow(glowColor = MaterialTheme.colorScheme.error),
            shape = VaultDialogShape,
            containerColor = palette.dialogBg,
            title = {
                Text(
                    text = "Block $effectiveStudioTitle?",
                    color = palette.textPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = "Are you sure you want to permanently block \"$effectiveStudioTitle\"? All scenes from this studio will be hidden from your feeds.",
                    color = palette.textSecondary,
                    fontSize = 13.5.sp,
                    lineHeight = 19.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.blockStudio(
                            studioId = resolvedStudioId.ifBlank { studioId },
                            studioName = effectiveStudioTitle
                        )
                        showBlockConfirmDialog = false
                        Toast.makeText(context, "$effectiveStudioTitle permanently blocked", Toast.LENGTH_SHORT).show()
                        onBack()
                    },
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = Color.White
                    ),
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp),
                    modifier = Modifier.testTag("studio_confirm_block_button")
                ) {
                    Text("Block Studio", fontWeight = FontWeight.Bold, fontSize = 12.5.sp)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showBlockConfirmDialog = false },
                    shape = CircleShape,
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                    modifier = Modifier.testTag("studio_cancel_block_button")
                ) {
                    Text("Cancel", color = palette.textSecondary, fontWeight = FontWeight.Medium)
                }
            }
        )
    }

    if (showEditDialog) {
        val currentSavedEntity = matchedStudioEntity
        val targetEntity = currentSavedEntity?.let {
            if (it.logoBgColor.isNullOrBlank() && manualBgHex != null) it.copy(logoBgColor = manualBgHex) else it
        } ?: remember(
            studioId,
            resolvedStudioId,
            displayStudioTitle,
            effectiveLogoUrl,
            manualBgHex,
            effectiveIsJavStash
        ) {
            val cleanStashDbId = resolvedStudioId.ifBlank {
                studioId?.takeIf {
                    it.isNotBlank() &&
                        !it.equals("sexmex", ignoreCase = true) &&
                        !it.startsWith("http", ignoreCase = true)
                }.orEmpty()
            }.ifBlank { null }
            StudioEntity(
                id = UUID.randomUUID().toString(),
                stashDbId = cleanStashDbId,
                name = displayStudioTitle,
                imageUrl = effectiveLogoUrl.ifBlank { null },
                logoUrl = effectiveLogoUrl.ifBlank { null },
                logoBgColor = manualBgHex,
                isJavStash = effectiveIsJavStash
            )
        }
        StudioDetailsDialog(
            studio = targetEntity,
            existingNames = allStudios.map { it.name },
            showDeleteOption = currentSavedEntity != null,
            onDismiss = { showEditDialog = false },
            onSave = { updated ->
                customEditedStudioId = updated.id
                viewModel.saveStudio(updated)
            },
            onDeleteCascade = { idToDelete ->
                viewModel.deleteStudioWithCascade(idToDelete)
                showEditDialog = false
            }
        )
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
                        visible = currentSort != StashSceneSortMode.RELEASE_DATE || (effectiveIsJavStash && (effectiveHideCompilations || effectiveHideVr)) || effectiveHideUpcoming,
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
                                        viewModel.setStudioSceneSortMode(screenKey, StashSceneSortMode.RELEASE_DATE)
                                    }
                                    viewModel.setJavHideCompilations(false)
                                    viewModel.setJavHideVr(false)
                                    viewModel.setHideUpcomingJavScenes(false)
                                }
                                .padding(horizontal = 12.dp)
                                .testTag("studio_javstash_reset_filters_button"),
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
                                        viewModel.setStudioSceneSortMode(screenKey, mode)
                                    }
                                }
                                .defaultMinSize(minHeight = 48.dp)
                                .padding(horizontal = 14.dp, vertical = 10.dp)
                                .testTag("studio_sort_option_${mode.name.lowercase()}"),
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
                    text = if (effectiveIsJavStash) "JAVStash Filters" else "Release Filters",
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
                    if (effectiveIsJavStash) {
                        StudioSheetToggleRow(
                            label = "Hide Compilations",
                            checked = hideJavCompilations,
                            onCheckedChange = { viewModel.setJavHideCompilations(it) },
                            accent = accent,
                            textColor = palette.textPrimary,
                            trackOffColor = palette.surface,
                            borderOffColor = palette.border,
                            testTag = "studio_javstash_toggle_hide_compilations"
                        )

                        StudioSheetToggleRow(
                            label = "Hide VR",
                            checked = hideJavVr,
                            onCheckedChange = { viewModel.setJavHideVr(it) },
                            accent = accent,
                            textColor = palette.textPrimary,
                            trackOffColor = palette.surface,
                            borderOffColor = palette.border,
                            testTag = "studio_javstash_toggle_hide_vr"
                        )
                    }

                    StudioSheetToggleRow(
                        label = "Hide Upcoming",
                        checked = effectiveHideUpcoming,
                        onCheckedChange = { viewModel.setHideUpcomingJavScenes(it) },
                        accent = accent,
                        textColor = palette.textPrimary,
                        trackOffColor = palette.surface,
                        borderOffColor = palette.border,
                        testTag = "studio_javstash_toggle_hide_upcoming"
                    )
                }
            }
        }
    }

    if (showBgGradientDialog) {
        StudioLogoBackgroundDialog(
            studioName = effectiveStudioTitle,
            logoUrl = effectiveLogoUrl.ifBlank { null },
            fallbackDrawableRes = if (isSexMexFallback) R.drawable.ic_sexmex else null,
            initialManualHex = manualBgHex,
            onDismiss = { showBgGradientDialog = false },
            onSave = { selectedHex ->
                viewModel.setStudioCircleBgColor(effectiveStudioTitle, selectedHex)
            }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun StudioProfileHeader(
    displayName: String,
    logoUrl: String,
    logoBgColor: Color,
    isResolvingLogo: Boolean,
    isFavorited: Boolean,
    onLogoClick: () -> Unit,
    onLogoLongClick: () -> Unit,
    onNameLongClick: () -> Unit,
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
        val cleanUrl = logoUrl.trim()
        val fallbackSexMex = cleanUrl.isEmpty() && displayName.equals("SexMex", ignoreCase = true)

        Box(
            modifier = Modifier
                .size(72.dp)
                .clip(CircleShape)
                .background(if (cleanUrl.isNotEmpty() || fallbackSexMex) logoBgColor else palette.cardBg.copy(alpha = 0.85f))
                .combinedClickable(
                    onClick = onLogoClick,
                    onLongClick = onLogoLongClick
                )
                .testTag("studio_profile_logo"),
            contentAlignment = Alignment.Center
        ) {
                when {
                    cleanUrl.isNotEmpty() -> {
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
                            label = "studio_logo_reveal"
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
                            Image(
                                painter = painter,
                                contentDescription = displayName,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(10.dp)
                                    .graphicsLayer { alpha = imageAlpha }
                                    .privacyImageBlur(isBetaTest)
                            )
                            if (isBetaTest && !isPainterLoading) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(PrivacyScrim)
                                )
                            }
                        } else if (displayName.equals("SexMex", ignoreCase = true)) {
                            Image(
                                painter = painterResource(id = R.drawable.ic_sexmex),
                                contentDescription = displayName,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(10.dp)
                                    .privacyImageBlur(isBetaTest)
                            )
                        } else {
                            Icon(
                                imageVector = appIcon(AppIconRole.STUDIO),
                                contentDescription = null,
                                tint = palette.textMuted,
                                modifier = Modifier.size(32.dp)
                            )
                        }
                    }

                    isResolvingLogo -> {
                        val shimmerBrush = ShimmerBrush(targetValue = 900f)
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(palette.cardBg)
                                .background(shimmerBrush)
                        )
                    }

                    fallbackSexMex -> {
                        Image(
                            painter = painterResource(id = R.drawable.ic_sexmex),
                            contentDescription = displayName,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(10.dp)
                                .privacyImageBlur(isBetaTest)
                        )
                        if (isBetaTest) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(PrivacyScrim)
                            )
                        }
                    }

                    else -> {
                        Icon(
                            imageVector = appIcon(AppIconRole.STUDIO),
                            contentDescription = null,
                            tint = palette.textMuted,
                            modifier = Modifier.size(32.dp)
                        )
                    }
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
                    .clip(RoundedCornerShape(8.dp))
                    .combinedClickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {},
                        onLongClick = onNameLongClick
                    )
                    .padding(vertical = 4.dp)
                    .testTag("studio_profile_name")
            )

            IconButton(
                onClick = onHeartClick,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("studio_screen_heart_button")
            ) {
                Icon(
                    imageVector = appIcon(AppIconRole.HEART, isActive = isFavorited),
                    contentDescription = if (isFavorited) "Remove Studio from Saved" else "Save Studio Catalog",
                    tint = heartTint,
                    modifier = Modifier.size(25.dp)
                )
            }
    }
}

@Composable
private fun StudioSheetToggleRow(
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
