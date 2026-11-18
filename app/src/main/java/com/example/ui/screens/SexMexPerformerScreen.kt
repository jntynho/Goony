package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.R
import com.example.network.SexMexScraper
import com.example.network.StashPerformer
import com.example.network.StashScene
import com.example.ui.MainViewModel
import com.example.ui.ScreenState
import com.example.ui.components.AppTophead
import com.example.ui.components.NavIconType
import com.example.ui.components.ShimmerBrush
import com.example.ui.components.applyActorZoomAndPan
import com.example.ui.theme.LocalAccentColor
import com.example.ui.theme.LocalBetaTestPrivacy
import com.example.ui.theme.LocalVaultPalette
import com.example.ui.theme.icons.AppIconRole
import com.example.ui.theme.icons.appIcon
import com.example.ui.theme.privacyImageBlur
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/**
 * Dedicated screen displaying a performer's scenes scraped directly from SexMex.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SexMexPerformerScreen(
    viewModel: MainViewModel,
    performer: StashPerformer,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val palette = LocalVaultPalette.current
    val accent = LocalAccentColor.current
    val focusManager = LocalFocusManager.current
    val isBetaTest = LocalBetaTestPrivacy.current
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
        SexMexScraper.normalizePerformerName(performer.name)
            .ifBlank { cleanPerformerName(performer.name) }
            .ifBlank { "Performer" }
    }

    val cacheKey = remember(performer.id, cleanDisplayName) {
        "sexmex_perf_${performer.id.trim()}_${cleanDisplayName.lowercase()}"
    }
    val scrollKey = remember(cacheKey) { "sexmex_performer_grid_$cacheKey" }
    val initialCache = remember(cacheKey) { viewModel.getSexMexPerformerCache(cacheKey) }

    val matchingActor = remember(allActors, performer.id, cleanDisplayName) {
        com.example.data.util.ActorPhotoFraming.findMatchingSavedActor(
            actors = allActors,
            id = performer.id,
            name = cleanDisplayName
        )
    }
    val savedCustomAvatar = matchingActor?.imageUrl?.trim()?.takeIf { it.isNotEmpty() }
    var resolvedStashAvatar by remember(performer.id, cleanDisplayName, performer.imageUrl) {
        val raw = performer.imageUrl?.trim().orEmpty()
        mutableStateOf(if (raw.contains("sexmex", ignoreCase = true)) "" else raw)
    }
    LaunchedEffect(cleanDisplayName, savedCustomAvatar, resolvedStashAvatar) {
        if (savedCustomAvatar == null && resolvedStashAvatar.isEmpty() && cleanDisplayName.isNotBlank()) {
            val apiKey = settings.stashDbApiKey.ifBlank { com.example.data.TestDefaults.STASHDB_KEY }
            val fetched = com.example.network.StashDbApiService.resolvePerformerAvatarFromStashDb(
                performerName = cleanDisplayName,
                apiKey = apiKey,
                isJavStash = false
            )
            if (!fetched.isNullOrBlank()) {
                resolvedStashAvatar = fetched
            }
        }
    }
    val framing = remember(matchingActor, resolvedStashAvatar) {
        com.example.data.util.ActorPhotoFraming.resolveFraming(
            savedActor = matchingActor,
            fallbackImageUrl = resolvedStashAvatar
        )
    }
    val avatarUrl = framing.imageUrl

    var scenes by remember(cacheKey) { mutableStateOf(initialCache?.scenes ?: emptyList()) }
    var nextPageUrl by remember(cacheKey) { mutableStateOf(initialCache?.nextPageUrl) }
    var resolvedModelUrl by remember(cacheKey) { mutableStateOf(initialCache?.resolvedUrl) }
    var isLoading by remember(cacheKey) { mutableStateOf(initialCache == null || initialCache.scenes.isEmpty()) }
    var isLoadingMore by remember(cacheKey) { mutableStateOf(false) }
    var errorMessage by remember(cacheKey) { mutableStateOf<String?>(null) }

    var localFilterQuery by rememberSaveable(cacheKey) { mutableStateOf("") }
    var isFilterExpanded by rememberSaveable(cacheKey) { mutableStateOf(false) }
    var activeOverlayCardId by remember { mutableStateOf<String?>(null) }

    val initialScroll = remember(scrollKey) { viewModel.getScrollPosition(scrollKey) }
    val gridState = rememberLazyGridState(
        initialFirstVisibleItemIndex = initialScroll.first,
        initialFirstVisibleItemScrollOffset = initialScroll.second
    )

    val displayedScenes = remember(scenes, localFilterQuery) {
        val filter = localFilterQuery.trim().lowercase()
        if (filter.isEmpty()) {
            scenes
        } else {
            scenes.filter { scene ->
                scene.title.contains(filter, ignoreCase = true) ||
                    scene.femalePerformers.any { it.name.contains(filter, ignoreCase = true) }
            }
        }
    }

    suspend fun loadInitial() {
        isLoading = true
        errorMessage = null
        try {
            val page = SexMexScraper.scrapePerformerScenes(
                performerName = cleanDisplayName,
                rawPerformerId = performer.id
            )
            scenes = page.scenes
            nextPageUrl = page.nextPageUrl
            resolvedModelUrl = page.resolvedUrl
            viewModel.putSexMexPerformerCache(
                cacheKey,
                MainViewModel.SexMexPerformerCacheEntry(
                    resolvedUrl = page.resolvedUrl,
                    scenes = page.scenes,
                    nextPageUrl = page.nextPageUrl
                )
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            errorMessage = e.localizedMessage ?: "Failed to load SexMex scenes"
        } finally {
            isLoading = false
        }
    }

    suspend fun loadNextPage() {
        val targetNextUrl = nextPageUrl ?: return
        if (isLoading || isLoadingMore) return
        isLoadingMore = true
        try {
            val nextPage = SexMexScraper.scrapeSexMexPageWithPagination(targetNextUrl)
            val merged = (scenes + nextPage.scenes).distinctBy { it.id }
            scenes = merged
            nextPageUrl = nextPage.nextPageUrl?.takeIf { it != targetNextUrl }
            viewModel.putSexMexPerformerCache(
                cacheKey,
                MainViewModel.SexMexPerformerCacheEntry(
                    resolvedUrl = resolvedModelUrl,
                    scenes = merged,
                    nextPageUrl = nextPageUrl
                )
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            // Keep existing scenes if pagination fails transiently
        } finally {
            isLoadingMore = false
        }
    }

    LaunchedEffect(cacheKey) {
        if (initialCache == null || initialCache.scenes.isEmpty()) {
            loadInitial()
        }
    }

    LaunchedEffect(gridState, displayedScenes.isNotEmpty(), isLoading) {
        if (displayedScenes.isNotEmpty() && !isLoading) {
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

    LaunchedEffect(gridState.isScrollInProgress) {
        if (gridState.isScrollInProgress) {
            focusManager.clearFocus()
        }
    }

    val shouldTriggerLoadMore by remember(
        gridState,
        displayedScenes.size,
        nextPageUrl,
        isLoading,
        isLoadingMore,
        localFilterQuery
    ) {
        derivedStateOf {
            if (nextPageUrl.isNullOrBlank() || isLoading || isLoadingMore || displayedScenes.isEmpty() || localFilterQuery.isNotBlank()) {
                false
            } else {
                val lastVisible = gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                lastVisible >= (displayedScenes.size - 4).coerceAtLeast(0)
            }
        }
    }

    LaunchedEffect(shouldTriggerLoadMore) {
        if (shouldTriggerLoadMore) {
            loadNextPage()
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

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = palette.bg,
        contentWindowInsets = WindowInsets.statusBars,
        topBar = {
            AppTophead(
                title = "$cleanDisplayName - SexMex",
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
                searchPlaceholder = "Filter SexMex scenes...",
                searchTestTag = "sexmex_performer_filter_input",
                onSearchSubmit = { focusManager.clearFocus() },
                showBorder = false,
                actions = {
                    IconButton(
                        onClick = { isFilterExpanded = true },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("sexmex_performer_filter_button")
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
                isLoading && displayedScenes.isEmpty() -> {
                    val sharedShimmer = ShimmerBrush(targetValue = 900f)
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(2),
                        userScrollEnabled = false,
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("sexmex_performer_skeleton_grid"),
                        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 120.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        item(
                            key = "sexmex_perf_loading_header",
                            span = { GridItemSpan(maxLineSpan) }
                        ) {
                            SexMexPerformerSummaryCard(
                                displayName = cleanDisplayName,
                                avatarUrl = avatarUrl,
                                framing = framing,
                                sceneCount = 0,
                                isLoading = true,
                                isBetaTest = isBetaTest
                            )
                        }
                        items(6, key = { "sexmex_perf_skel_$it" }) {
                            CompactCatalogLinkCardSkeleton(
                                isJavStash = false,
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
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(
                                imageVector = appIcon(AppIconRole.VIDEO_LIBRARY),
                                contentDescription = null,
                                tint = palette.textSecondary.copy(alpha = 0.6f),
                                modifier = Modifier.size(44.dp)
                            )
                            Text(
                                text = when {
                                    localFilterQuery.isNotBlank() -> "No scenes match \"$localFilterQuery\""
                                    !errorMessage.isNullOrBlank() -> errorMessage!!
                                    else -> "No SexMex scenes found for $cleanDisplayName"
                                },
                                color = palette.textPrimary,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                textAlign = TextAlign.Center
                            )
                            if (localFilterQuery.isNotBlank()) {
                                Button(
                                    onClick = { localFilterQuery = "" },
                                    colors = ButtonDefaults.buttonColors(containerColor = accent),
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("sexmex_performer_clear_filter_button")
                                ) {
                                    Text("Clear Filter", fontWeight = FontWeight.SemiBold)
                                }
                            } else {
                                Button(
                                    onClick = { coroutineScope.launch { loadInitial() } },
                                    colors = ButtonDefaults.buttonColors(containerColor = accent),
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("sexmex_performer_retry_button")
                                ) {
                                    Text("Retry", fontWeight = FontWeight.SemiBold)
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
                            .testTag("sexmex_performer_scenes_grid"),
                        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 120.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        item(
                            key = "sexmex_perf_summary_header",
                            span = { GridItemSpan(maxLineSpan) }
                        ) {
                            SexMexPerformerSummaryCard(
                                displayName = cleanDisplayName,
                                avatarUrl = avatarUrl,
                                framing = framing,
                                sceneCount = displayedScenes.size,
                                isLoading = false,
                                isBetaTest = isBetaTest
                            )
                        }

                        items(displayedScenes, key = { it.id }) { scene ->
                            val cardKey = "sexmex_perf_${scene.id}"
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
                                        viewModel.openSexMexPerformer(perf)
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

                        if (isLoadingMore) {
                            item(
                                key = "sexmex_perf_loading_more_footer",
                                span = { GridItemSpan(maxLineSpan) }
                            ) {
                                PaginationLoadingMoreBanner(
                                    modifier = Modifier.testTag("sexmex_performer_loading_more_indicator")
                                )
                            }

                            items(2, key = { "sexmex_perf_more_skel_$it" }) {
                                CompactCatalogLinkCardSkeleton(
                                    isJavStash = false,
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

@Composable
private fun SexMexPerformerSummaryCard(
    displayName: String,
    avatarUrl: String,
    framing: com.example.data.util.ActorPhotoFraming.ActorFraming,
    sceneCount: Int,
    isLoading: Boolean,
    isBetaTest: Boolean
) {
    val palette = LocalVaultPalette.current
    val context = LocalContext.current

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(palette.cardBg.copy(alpha = 0.85f))
            .border(1.dp, palette.border.copy(alpha = 0.55f), RoundedCornerShape(16.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp)
            .testTag("sexmex_performer_summary_card"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(52.dp)
                .clip(CircleShape)
                .background(palette.surface)
                .border(1.dp, palette.border.copy(alpha = 0.6f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            if (avatarUrl.isNotEmpty()) {
                val request = remember(avatarUrl, context) {
                    ImageRequest.Builder(context)
                        .data(avatarUrl)
                        .size(160, 160)
                        .crossfade(true)
                        .build()
                }
                AsyncImage(
                    model = request,
                    contentDescription = displayName,
                    contentScale = ContentScale.Crop,
                    alignment = BiasAlignment(framing.biasX, framing.biasY),
                    modifier = Modifier
                        .fillMaxSize()
                        .privacyImageBlur(isBetaTest)
                        .applyActorZoomAndPan(framing.zoom, framing.biasX, framing.biasY)
                )
            } else {
                Icon(
                    imageVector = appIcon(AppIconRole.ACTOR),
                    contentDescription = displayName,
                    tint = palette.textSecondary.copy(alpha = 0.6f),
                    modifier = Modifier.size(26.dp)
                )
            }
        }

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = displayName,
                color = palette.textPrimary,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(2.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Image(
                    painter = painterResource(id = R.drawable.ic_sexmex),
                    contentDescription = "SexMex",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .size(16.dp)
                        .clip(RoundedCornerShape(4.dp))
                )
                Text(
                    text = if (isLoading) {
                        "Loading SexMex scenes..."
                    } else {
                        "SexMex • $sceneCount ${if (sceneCount == 1) "scene" else "scenes"}"
                    },
                    color = palette.textSecondary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
