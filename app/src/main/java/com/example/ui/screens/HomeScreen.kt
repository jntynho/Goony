package com.example.ui.screens

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import kotlinx.coroutines.flow.distinctUntilChanged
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
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.R
import com.example.network.StashDbApiService
import com.example.network.StashPerformer
import com.example.network.StashScene
import com.example.ui.MainViewModel
import com.example.ui.ScreenState
import com.example.ui.components.*
import com.example.ui.theme.LocalAccentColor
import com.example.ui.theme.LocalBetaTestPrivacy
import com.example.ui.theme.LocalVaultPalette
import com.example.ui.theme.VaultScrims
import com.example.ui.theme.icons.AppIconRole
import com.example.ui.theme.icons.appIcon
import com.example.ui.theme.privacyImageBlur

private val CompactLinkCardWidth = 224.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    viewModel: MainViewModel,
    screen: ScreenState? = null,
    modifier: Modifier = Modifier
) {
    val currentScreenState by viewModel.screenState.collectAsStateWithLifecycle()
    val currentScreen = screen ?: currentScreenState

    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val palette = LocalVaultPalette.current
    val accent = LocalAccentColor.current

    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    var isSearchExpanded by rememberSaveable { mutableStateOf(searchQuery.isNotEmpty()) }

    val stashScenes by viewModel.homeStashTrendingScenes.collectAsStateWithLifecycle()
    val isStashLoading by viewModel.isHomeStashLoading.collectAsStateWithLifecycle()
    val isStashLoadingMore by viewModel.isHomeStashLoadingMore.collectAsStateWithLifecycle()
    val stashCanLoadMore by viewModel.homeStashCanLoadMore.collectAsStateWithLifecycle()
    val stashError by viewModel.homeStashError.collectAsStateWithLifecycle()

    val javStashScenes by viewModel.homeJavStashTrendingScenes.collectAsStateWithLifecycle()
    val isJavStashLoading by viewModel.isHomeJavStashLoading.collectAsStateWithLifecycle()
    val isJavStashLoadingMore by viewModel.isHomeJavStashLoadingMore.collectAsStateWithLifecycle()
    val javStashCanLoadMore by viewModel.homeJavStashCanLoadMore.collectAsStateWithLifecycle()
    val javStashError by viewModel.homeJavStashError.collectAsStateWithLifecycle()

    val sexMexScenes by viewModel.homeSexMexLatestScenes.collectAsStateWithLifecycle()
    val isSexMexLoading by viewModel.isHomeSexMexLoading.collectAsStateWithLifecycle()
    val isSexMexLoadingMore by viewModel.isHomeSexMexLoadingMore.collectAsStateWithLifecycle()
    val sexMexCanLoadMore by viewModel.homeSexMexCanLoadMore.collectAsStateWithLifecycle()
    val sexMexError by viewModel.homeSexMexError.collectAsStateWithLifecycle()

    val savedActorCatalogs by viewModel.savedActorCatalogs.collectAsStateWithLifecycle()
    val savedStudioCatalogs by viewModel.savedStudioCatalogs.collectAsStateWithLifecycle()
    val customPornhubCatalogues by viewModel.customPornhubCatalogues.collectAsStateWithLifecycle()
    val customPornhubCatalogScenes by viewModel.customPornhubCatalogScenes.collectAsStateWithLifecycle()
    val customPornhubCatalogErrors by viewModel.customPornhubCatalogErrors.collectAsStateWithLifecycle()
    val customXhamsterCatalogues by viewModel.customXhamsterCatalogues.collectAsStateWithLifecycle()
    val customXhamsterCatalogScenes by viewModel.customXhamsterCatalogScenes.collectAsStateWithLifecycle()
    val customXhamsterCatalogErrors by viewModel.customXhamsterCatalogErrors.collectAsStateWithLifecycle()
    val loadingCatalogIds by viewModel.loadingCatalogIds.collectAsStateWithLifecycle()
    val allActors by viewModel.allActors.collectAsStateWithLifecycle()
    val allStudios by viewModel.allStudios.collectAsStateWithLifecycle()

    val allLinks by viewModel.allLinks.collectAsStateWithLifecycle()
    val activeDownloadsCount by viewModel.activeDownloadsCount.collectAsStateWithLifecycle()
    val savingSceneIds by viewModel.savingHomeSceneIds.collectAsStateWithLifecycle()
    val currentSettings by viewModel.settings.collectAsStateWithLifecycle()
    val homeSkeletonBlueprint by viewModel.homeSkeletonBlueprint.collectAsStateWithLifecycle()
    val isHomeCatalogMetadataHydrated by viewModel.isHomeCatalogMetadataHydrated.collectAsStateWithLifecycle()
    val hasStartedInitialSavedCatalogsSync by viewModel.hasStartedInitialSavedCatalogsSync.collectAsStateWithLifecycle()

    val actorsByName = remember(allActors) { allActors.associateBy { it.name } }
    val studiosByName = remember(allStudios) { allStudios.associateBy { it.name } }
    val customPornhubById = remember(customPornhubCatalogues) {
        customPornhubCatalogues.associateBy { it.id }
    }
    val customXhamsterById = remember(customXhamsterCatalogues) {
        customXhamsterCatalogues.associateBy { it.id }
    }
    val blueprintById = remember(homeSkeletonBlueprint) {
        homeSkeletonBlueprint.associateBy { it.catalogId }
    }

    LaunchedEffect(customPornhubCatalogues, currentSettings.disabledCatalogIds) {
        val disabled = currentSettings.disabledCatalogIds.toSet()
        for (phCat in customPornhubCatalogues) {
            if (!disabled.contains(phCat.id)) {
                viewModel.loadScenesForCustomPornhubCatalogue(phCat, forceRefresh = false)
            }
        }
    }

    LaunchedEffect(customXhamsterCatalogues, currentSettings.disabledCatalogIds) {
        val disabled = currentSettings.disabledCatalogIds.toSet()
        for (xhCat in customXhamsterCatalogues) {
            if (!disabled.contains(xhCat.id)) {
                viewModel.loadScenesForCustomXhamsterCatalogue(xhCat, forceRefresh = false)
            }
        }
    }

    val activeCatalogIds = remember(
        currentSettings.catalogOrder,
        currentSettings.disabledCatalogIds,
        allActors,
        allStudios,
        customPornhubCatalogues,
        customXhamsterCatalogues,
        savedActorCatalogs,
        savedStudioCatalogs,
        loadingCatalogIds,
        blueprintById,
        hasStartedInitialSavedCatalogsSync
    ) {
        val disabledSet = currentSettings.disabledCatalogIds.toSet()
        val baseList = mutableListOf<String>()
        if (!disabledSet.contains("STASHDB_TRENDING")) {
            baseList.add("STASHDB_TRENDING")
        }
        if (!disabledSet.contains("JAVSTASH_TRENDING")) {
            baseList.add("JAVSTASH_TRENDING")
        }
        if (!disabledSet.contains("SEXMEX_LATEST")) {
            baseList.add("SEXMEX_LATEST")
        }
        for (phCat in customPornhubCatalogues) {
            if (!disabledSet.contains(phCat.id)) {
                baseList.add(phCat.id)
            }
        }
        for (xhCat in customXhamsterCatalogues) {
            if (!disabledSet.contains(xhCat.id)) {
                baseList.add(xhCat.id)
            }
        }
        for (actor in allActors) {
            val id = "ACTOR:${actor.name}"
            val anchoredFromBlueprint = !hasStartedInitialSavedCatalogsSync && blueprintById.containsKey(id)
            if (!disabledSet.contains(id) &&
                (savedActorCatalogs[actor.name].orEmpty().isNotEmpty() ||
                    loadingCatalogIds.contains(actor.name) ||
                    anchoredFromBlueprint)
            ) {
                baseList.add(id)
            }
        }
        for (studio in allStudios) {
            val id = "STUDIO:${studio.name}"
            val anchoredFromBlueprint = !hasStartedInitialSavedCatalogsSync && blueprintById.containsKey(id)
            if (!disabledSet.contains(id) &&
                (savedStudioCatalogs[studio.name].orEmpty().isNotEmpty() ||
                    loadingCatalogIds.contains(studio.name) ||
                    anchoredFromBlueprint)
            ) {
                baseList.add(id)
            }
        }

        if (currentSettings.catalogOrder.isEmpty()) {
            baseList
        } else {
            val orderMap = currentSettings.catalogOrder.mapIndexed { index, id -> id to index }.toMap()
            baseList.sortedWith(
                compareBy(
                    { orderMap[it] ?: (1000 + baseList.indexOf(it)) },
                    { baseList.indexOf(it) }
                )
            )
        }
    }

    // Keep the persisted cold-start skeleton blueprint synced with actual active catalogs & JAV ratios
    LaunchedEffect(
        isHomeCatalogMetadataHydrated,
        activeCatalogIds,
        actorsByName,
        studiosByName,
        customPornhubById,
        customXhamsterById,
        savedActorCatalogs,
        savedStudioCatalogs
    ) {
        if (!isHomeCatalogMetadataHydrated || activeCatalogIds.isEmpty()) return@LaunchedEffect
        val computedSlots = activeCatalogIds.mapNotNull { catalogId ->
            when {
                catalogId == "STASHDB_TRENDING" -> {
                    com.example.ui.util.HomeSkeletonBlueprint.createSlot(
                        catalogId = catalogId,
                        headerText = "StashDB - Trending",
                        isJavRatio = false
                    )
                }
                catalogId == "JAVSTASH_TRENDING" -> {
                    com.example.ui.util.HomeSkeletonBlueprint.createSlot(
                        catalogId = catalogId,
                        headerText = "JAVStash - trending",
                        isJavRatio = true
                    )
                }
                catalogId == "SEXMEX_LATEST" -> {
                    com.example.ui.util.HomeSkeletonBlueprint.createSlot(
                        catalogId = catalogId,
                        headerText = "SexMex - Latest",
                        isJavRatio = false
                    )
                }
                catalogId.startsWith("ACTOR:") -> {
                    val actorName = catalogId.removePrefix("ACTOR:")
                    val actor = actorsByName[actorName] ?: return@mapNotNull null
                    val isSexMexActor = com.example.network.SexMexScraper.isSexMexActorId(actor.stashDbId)
                    val displayName = if (isSexMexActor) {
                        com.example.network.SexMexScraper.stripSexMexCatalogSuffix(actor.name)
                    } else {
                        actor.name
                    }
                    val isJav = com.example.ui.util.HomeSkeletonBlueprint.resolveIsJavRatio(
                        catalogId = catalogId,
                        loadedFirstSceneIsJav = savedActorCatalogs[actor.name]?.firstOrNull()?.isJavStash,
                        entityIsJavStash = actor.isJavStash,
                        actorStashDbId = actor.stashDbId,
                        previousBlueprintIsJav = blueprintById[catalogId]?.isJavRatio
                    )
                    com.example.ui.util.HomeSkeletonBlueprint.createSlot(
                        catalogId = catalogId,
                        headerText = "$displayName - Latest",
                        isJavRatio = isJav
                    )
                }
                catalogId.startsWith("STUDIO:") -> {
                    val studioName = catalogId.removePrefix("STUDIO:")
                    val studio = studiosByName[studioName] ?: return@mapNotNull null
                    val isJav = com.example.ui.util.HomeSkeletonBlueprint.resolveIsJavRatio(
                        catalogId = catalogId,
                        loadedFirstSceneIsJav = savedStudioCatalogs[studio.name]?.firstOrNull()?.isJavStash,
                        entityIsJavStash = studio.isJavStash,
                        previousBlueprintIsJav = blueprintById[catalogId]?.isJavRatio
                    )
                    com.example.ui.util.HomeSkeletonBlueprint.createSlot(
                        catalogId = catalogId,
                        headerText = "${studio.name} - Latest",
                        isJavRatio = isJav
                    )
                }
                catalogId.startsWith(com.example.network.PornhubScraper.CUSTOM_CATALOGUE_ID_PREFIX) -> {
                    val phCat = customPornhubById[catalogId] ?: return@mapNotNull null
                    com.example.ui.util.HomeSkeletonBlueprint.createSlot(
                        catalogId = catalogId,
                        headerText = "${phCat.modelName} • Latest",
                        isJavRatio = false
                    )
                }
                catalogId.startsWith(com.example.network.XhamsterCatalogScraper.CUSTOM_CATALOGUE_ID_PREFIX) -> {
                    val xhCat = customXhamsterById[catalogId] ?: return@mapNotNull null
                    com.example.ui.util.HomeSkeletonBlueprint.createSlot(
                        catalogId = catalogId,
                        headerText = "${xhCat.modelName} • Latest",
                        isJavRatio = false
                    )
                }
                else -> null
            }
        }
        if (computedSlots.isNotEmpty()) {
            viewModel.updateHomeSkeletonBlueprint(computedSlots)
        }
    }

    val savedCatalogScenes by viewModel.savedCatalogScenes.collectAsStateWithLifecycle()
    val unreadNotificationsCount by viewModel.unreadNotificationsCount.collectAsStateWithLifecycle()

    val savedSceneKeys = remember(allLinks, savedCatalogScenes) {
        com.example.data.util.SceneSavePolicy.buildSavedSceneKeys(allLinks, savedCatalogScenes)
    }

    var activeOverlayCardId by remember { mutableStateOf<String?>(null) }

    val isHomeSearchLoading by viewModel.isHomeSearchLoading.collectAsStateWithLifecycle()
    val homeSearchExecutedQuery by viewModel.homeSearchExecutedQuery.collectAsStateWithLifecycle()
    val homeSearchActors by viewModel.homeSearchActors.collectAsStateWithLifecycle()
    val homeSearchJavActors by viewModel.homeSearchJavActors.collectAsStateWithLifecycle()
    val homeSearchStudios by viewModel.homeSearchStudios.collectAsStateWithLifecycle()
    val homeSearchJavStudios by viewModel.homeSearchJavStudios.collectAsStateWithLifecycle()
    val homeSearchScenes by viewModel.homeSearchScenes.collectAsStateWithLifecycle()
    val homeSearchJavScenes by viewModel.homeSearchJavScenes.collectAsStateWithLifecycle()
    val homeSearchScenesTotalCount by viewModel.homeSearchScenesTotalCount.collectAsStateWithLifecycle()
    val homeSearchJavScenesTotalCount by viewModel.homeSearchJavScenesTotalCount.collectAsStateWithLifecycle()
    val isHomeSearchScenesLoadingMore by viewModel.isHomeSearchScenesLoadingMore.collectAsStateWithLifecycle()
    val homeSearchScenesCanLoadMore by viewModel.homeSearchScenesCanLoadMore.collectAsStateWithLifecycle()
    val isHomeSearchJavScenesLoadingMore by viewModel.isHomeSearchJavScenesLoadingMore.collectAsStateWithLifecycle()
    val homeSearchJavScenesCanLoadMore by viewModel.homeSearchJavScenesCanLoadMore.collectAsStateWithLifecycle()
    val homeSearchError by viewModel.homeSearchError.collectAsStateWithLifecycle()
    val homeSearchStashError by viewModel.homeSearchStashError.collectAsStateWithLifecycle()
    val homeSearchJavError by viewModel.homeSearchJavError.collectAsStateWithLifecycle()

    val isStashCatalogEnabled = !currentSettings.disabledCatalogIds.contains("STASHDB_TRENDING")
    val isJavCatalogEnabled = !currentSettings.disabledCatalogIds.contains("JAVSTASH_TRENDING")

    LaunchedEffect(searchQuery) {
        val trimmed = searchQuery.trim()
        if (trimmed.isEmpty()) {
            viewModel.clearHomeSearchResults()
        } else {
            val isJavCode = StashDbApiService.detectJavSearchCode(trimmed) != null
            delay(if (isJavCode) 60L else if (trimmed.length == 1) 300L else 200L)
            viewModel.searchHomeStashDb(trimmed)
        }
    }

    LaunchedEffect(Unit) {
        viewModel.loadHomeCatalogIfNeeded(forceRefresh = false)
    }

    LaunchedEffect(searchQuery) {
        if (searchQuery.isNotEmpty()) {
            isSearchExpanded = true
        }
        activeOverlayCardId = null
    }

    val isHomeScreenActive = currentScreenState is ScreenState.Home
    BackHandler(enabled = isHomeScreenActive && (activeOverlayCardId != null || isSearchExpanded)) {
        when {
            activeOverlayCardId != null -> activeOverlayCardId = null
            searchQuery.isNotEmpty() -> {
                viewModel.searchQuery.value = ""
                viewModel.clearHomeSearchResults()
            }
            else -> isSearchExpanded = false
        }
    }

    val isSearchMode = searchQuery.trim().isNotEmpty()

    val verticalScrollKey = "home_main_vertical"
    val verticalListState = rememberRestorableLazyListState(
        scrollKey = verticalScrollKey,
        viewModel = viewModel,
        itemCount = activeCatalogIds.size,
        isLoading = activeCatalogIds.isEmpty(),
        isSearchActive = isSearchMode
    )

    LaunchedEffect(verticalListState.isScrollInProgress) {
        if (verticalListState.isScrollInProgress) {
            focusManager.clearFocus()
        }
    }

    LaunchedEffect(Unit) {
        viewModel.scrollToTopEvents.collect { targetTab ->
            if (targetTab == "home") {
                verticalListState.scrollToTopAndReset(verticalScrollKey, viewModel)
            }
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = palette.bg,
        contentWindowInsets = WindowInsets.statusBars,
        topBar = {
            AppTophead(
                title = "Home",
                searchQuery = searchQuery,
                onSearchQueryChange = { viewModel.searchQuery.value = it },
                isSearchExpanded = isSearchExpanded,
                onSearchExpandedChange = { isSearchExpanded = it },
                searchPlaceholder = "Search for performer or scene...",
                searchTestTag = "search_scenes_input",
                onSearchSubmit = {
                    val q = searchQuery.trim()
                    if (q.isNotEmpty()) {
                        viewModel.searchHomeStashDb(q)
                    }
                },
                enableBackHandler = false,
                navIconType = NavIconType.NONE,
                actions = {
                    IconButton(
                        onClick = { viewModel.navigateTo(ScreenState.Notifications) },
                        modifier = Modifier.testTag("home_notifications_button")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = appIcon(AppIconRole.NOTIFICATION),
                                contentDescription = "Notifications",
                                tint = palette.textPrimary,
                                modifier = Modifier.size(22.dp)
                            )
                            if (unreadNotificationsCount > 0) {
                                val badgeText = if (unreadNotificationsCount > 99) "99+" else unreadNotificationsCount.toString()
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .offset(x = 6.dp, y = (-5).dp)
                                        .defaultMinSize(minWidth = 16.dp, minHeight = 16.dp)
                                        .clip(RoundedCornerShape(50))
                                        .background(Color(0xFFEF4444))
                                        .border(1.5.dp, palette.surface, RoundedCornerShape(50))
                                        .padding(horizontal = if (unreadNotificationsCount > 9) 3.5.dp else 2.dp)
                                        .testTag("home_notifications_badge"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = badgeText,
                                        color = Color.White,
                                        fontSize = if (unreadNotificationsCount > 9) 8.5.sp else 9.5.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        lineHeight = 10.sp,
                                        textAlign = TextAlign.Center,
                                        maxLines = 1,
                                        modifier = Modifier.testTag("home_notifications_badge_count")
                                    )
                                }
                            }
                        }
                    }

                    IconButton(
                        onClick = { viewModel.navigateTo(ScreenState.Downloads) },
                        modifier = Modifier.testTag("home_downloads_button")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = appIcon(
                                    AppIconRole.DOWNLOAD,
                                    isActive = activeDownloadsCount > 0
                                ),
                                contentDescription = "Downloads",
                                tint = if (activeDownloadsCount > 0) accent else palette.textPrimary,
                                modifier = Modifier.size(22.dp)
                            )
                            if (activeDownloadsCount > 0) {
                                val dlBadgeText = if (activeDownloadsCount > 99) "99+" else activeDownloadsCount.toString()
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .offset(x = 6.dp, y = (-5).dp)
                                        .defaultMinSize(minWidth = 16.dp, minHeight = 16.dp)
                                        .clip(RoundedCornerShape(50))
                                        .background(accent)
                                        .border(1.5.dp, palette.surface, RoundedCornerShape(50))
                                        .padding(horizontal = if (activeDownloadsCount > 9) 3.5.dp else 2.dp)
                                        .testTag("home_downloads_badge"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = dlBadgeText,
                                        color = Color.White,
                                        fontSize = if (activeDownloadsCount > 9) 8.5.sp else 9.5.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        lineHeight = 10.sp,
                                        textAlign = TextAlign.Center,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }

                    IconButton(
                        onClick = { viewModel.navigateTo(ScreenState.History) },
                        modifier = Modifier.testTag("home_history_button")
                    ) {
                        Icon(
                            imageVector = appIcon(AppIconRole.HISTORY),
                            contentDescription = "Watch History",
                            tint = palette.textPrimary,
                            modifier = Modifier.size(23.5.dp)
                        )
                    }

                    IconButton(
                        onClick = { viewModel.navigateTo(ScreenState.Saved) },
                        modifier = Modifier.testTag("home_saved_scenes_button")
                    ) {
                        Icon(
                            imageVector = appIcon(AppIconRole.BOOKMARK),
                            contentDescription = "Saved Scenes",
                            tint = palette.textPrimary,
                            modifier = Modifier.size(21.5.dp)
                        )
                    }

                    com.example.ui.components.TopheadSearchActionButton(
                        isExpanded = isSearchExpanded,
                        onToggle = {
                            if (isSearchExpanded) {
                                isSearchExpanded = false
                                viewModel.searchQuery.value = ""
                            } else {
                                isSearchExpanded = true
                            }
                        },
                        contentDescription = "Search",
                        iconSize = 21.5.dp,
                        testTag = "search_action_button"
                    )
                }
            )
        }
    ) { paddingValues ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = paddingValues.calculateTopPadding())
        ) {
            // Normal Home Catalog Feed (visible when not searching)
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
                val isAnyHomeSkeletonVisible = !isHomeCatalogMetadataHydrated ||
                    (isStashLoading && stashScenes.isEmpty()) ||
                    (isJavStashLoading && javStashScenes.isEmpty()) ||
                    (isSexMexLoading && sexMexScenes.isEmpty()) ||
                    loadingCatalogIds.isNotEmpty() ||
                    !hasStartedInitialSavedCatalogsSync
                val homeSkeletonWavePhase = rememberHomeSkeletonWavePhase(active = isAnyHomeSkeletonVisible)

                val homeRemoveScope = rememberCoroutineScope()
                val removingCatalogIds = remember { mutableStateMapOf<String, Boolean>() }
                val requestAnimatedRemoveCatalog: (String) -> Unit = { targetCatalogId ->
                    if (targetCatalogId.isNotBlank() && removingCatalogIds[targetCatalogId] != true) {
                        activeOverlayCardId = null
                        removingCatalogIds[targetCatalogId] = true
                        homeRemoveScope.launch {
                            delay(270L)
                            viewModel.deleteManagedCatalogue(targetCatalogId)
                            delay(180L)
                            removingCatalogIds.remove(targetCatalogId)
                        }
                    }
                }

                LazyColumn(
                    state = verticalListState,
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("home_catalog_list"),
                    contentPadding = PaddingValues(top = 12.dp, bottom = 116.dp),
                    verticalArrangement = Arrangement.spacedBy(if (isHomeCatalogMetadataHydrated) 0.dp else 24.dp)
                ) {
                    if (!isHomeCatalogMetadataHydrated) {
                        itemsIndexed(
                            items = homeSkeletonBlueprint,
                            key = { _, slot -> slot.catalogId },
                            contentType = { _, _ -> "home_skeleton_row" }
                        ) { rowIndex, slot ->
                            HomeColdStartCatalogRowSkeleton(
                                slot = slot,
                                rowIndex = rowIndex,
                                wavePhase = homeSkeletonWavePhase,
                                cardWidth = CompactLinkCardWidth
                            )
                        }
                    } else {
                        itemsIndexed(
                            items = activeCatalogIds,
                            key = { _, id -> id },
                            contentType = { _, _ -> "home_catalog_carousel_row" }
                        ) { rowIndex, catalogId ->
                            val blueprintSlot = blueprintById[catalogId]
                            val isRemovingCatalog = removingCatalogIds[catalogId] == true
                            val hasActiveAfter = activeCatalogIds
                                .drop(rowIndex + 1)
                                .any { removingCatalogIds[it] != true }
                            androidx.compose.animation.AnimatedVisibility(
                                visible = !isRemovingCatalog,
                                enter = EnterTransition.None,
                                exit = shrinkVertically(
                                    animationSpec = spring(
                                        dampingRatio = Spring.DampingRatioNoBouncy,
                                        stiffness = 300f
                                    ),
                                    shrinkTowards = Alignment.Top
                                ) + fadeOut(
                                    animationSpec = tween(durationMillis = 180, easing = FastOutLinearInEasing)
                                ) + scaleOut(
                                    targetScale = 0.97f,
                                    animationSpec = tween(durationMillis = 220, easing = CubicBezierEasing(0.22f, 1.0f, 0.36f, 1.0f))
                                ),
                                label = "home_catalog_remove_collapse_$catalogId"
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(bottom = if (hasActiveAfter) 24.dp else 0.dp)
                                ) {
                            when {
                                catalogId == "STASHDB_TRENDING" -> {
                                    HomeCatalogCarouselSection(
                                        catalogId = catalogId,
                                        onRequestRemoveCatalogue = requestAnimatedRemoveCatalog,
                                        title = "StashDB",
                                        subtitle = "Trending",
                                        sectionTag = "home_section_stashdb",
                                        isDirectVideoSource = false,
                                        isJavStash = false,
                                        rowIndex = rowIndex,
                                        wavePhase = homeSkeletonWavePhase,
                                        showStudioBadgeHint = blueprintSlot?.showStudioBadgeHint ?: true,
                                        showDurationHint = blueprintSlot?.showDurationHint ?: true,
                                        scenes = stashScenes,
                                        isLoading = isStashLoading,
                                        isLoadingMore = isStashLoadingMore,
                                        canLoadMore = stashCanLoadMore,
                                        errorMessage = stashError,
                                        activeOverlayCardId = activeOverlayCardId,
                                        savedSceneKeys = savedSceneKeys,
                                        savingSceneIds = savingSceneIds,
                                        onActivateCard = { activeOverlayCardId = it },
                                        onDismissActiveCard = {
                                            if (activeOverlayCardId == it) activeOverlayCardId = null
                                        },
                                        onPlayScene = { scene ->
                                            activeOverlayCardId = null
                                            viewModel.playHomeCatalogScene(scene)
                                        },
                                        onSaveScene = { scene ->
                                            activeOverlayCardId = null
                                            viewModel.quickSaveHomeCatalogScene(scene)
                                        },
                                        onActorClick = { scene, perf ->
                                            activeOverlayCardId = null
                                            viewModel.openHomeCatalogActor(scene, perf)
                                        },
                                        onStudioClick = { scene ->
                                            activeOverlayCardId = null
                                            viewModel.openHomeCatalogStudio(scene)
                                        },
                                        onRefresh = { viewModel.refreshHomeStashSection(force = true) },
                                        onLoadMore = { viewModel.loadMoreHomeStashTrending() },
                                        onHeaderClick = { viewModel.navigateTo(ScreenState.CatalogFeed(com.example.ui.CatalogFeedType.STASHDB)) },
                                        onSceneClick = { scene -> viewModel.navigateTo(ScreenState.StashSceneDetails(scene)) },
                                        initialScroll = viewModel.getScrollPosition("home_row_home_section_stashdb"),
                                        onSaveScroll = { idx, off -> viewModel.saveScrollPosition("home_row_home_section_stashdb", idx, off) }
                                    )
                                }
                                catalogId == "JAVSTASH_TRENDING" -> {
                                    HomeCatalogCarouselSection(
                                        catalogId = catalogId,
                                        onRequestRemoveCatalogue = requestAnimatedRemoveCatalog,
                                        title = "JAVStash",
                                        subtitle = "trending",
                                        sectionTag = "home_section_javstash",
                                        isDirectVideoSource = false,
                                        isJavStash = true,
                                        rowIndex = rowIndex,
                                        wavePhase = homeSkeletonWavePhase,
                                        showStudioBadgeHint = blueprintSlot?.showStudioBadgeHint ?: true,
                                        showDurationHint = blueprintSlot?.showDurationHint ?: true,
                                        scenes = javStashScenes,
                                        isLoading = isJavStashLoading,
                                        isLoadingMore = isJavStashLoadingMore,
                                        canLoadMore = javStashCanLoadMore,
                                        errorMessage = javStashError,
                                        activeOverlayCardId = activeOverlayCardId,
                                        savedSceneKeys = savedSceneKeys,
                                        savingSceneIds = savingSceneIds,
                                        onActivateCard = { activeOverlayCardId = it },
                                        onDismissActiveCard = {
                                            if (activeOverlayCardId == it) activeOverlayCardId = null
                                        },
                                        onPlayScene = { scene ->
                                            activeOverlayCardId = null
                                            viewModel.playHomeCatalogScene(scene)
                                        },
                                        onSaveScene = { scene ->
                                            activeOverlayCardId = null
                                            viewModel.quickSaveHomeCatalogScene(scene)
                                        },
                                        onActorClick = { scene, perf ->
                                            activeOverlayCardId = null
                                            viewModel.openHomeCatalogActor(scene, perf)
                                        },
                                        onStudioClick = { scene ->
                                            activeOverlayCardId = null
                                            viewModel.openHomeCatalogStudio(scene)
                                        },
                                        onRefresh = { viewModel.refreshHomeJavStashSection(force = true) },
                                        onLoadMore = { viewModel.loadMoreHomeJavStashTrending() },
                                        onHeaderClick = { viewModel.navigateTo(ScreenState.CatalogFeed(com.example.ui.CatalogFeedType.JAVSTASH)) },
                                        onSceneClick = { scene -> viewModel.navigateTo(ScreenState.StashSceneDetails(scene)) },
                                        initialScroll = viewModel.getScrollPosition("home_row_home_section_javstash"),
                                        onSaveScroll = { idx, off -> viewModel.saveScrollPosition("home_row_home_section_javstash", idx, off) }
                                    )
                                }
                                catalogId == "SEXMEX_LATEST" -> {
                                    HomeCatalogCarouselSection(
                                        catalogId = catalogId,
                                        onRequestRemoveCatalogue = requestAnimatedRemoveCatalog,
                                        title = "SexMex",
                                        subtitle = "Latest",
                                        sectionTag = "home_section_sexmex",
                                        isDirectVideoSource = false,
                                        isJavStash = false,
                                        rowIndex = rowIndex,
                                        wavePhase = homeSkeletonWavePhase,
                                        showStudioBadgeHint = blueprintSlot?.showStudioBadgeHint ?: true,
                                        showDurationHint = blueprintSlot?.showDurationHint ?: true,
                                        scenes = sexMexScenes,
                                        isLoading = isSexMexLoading,
                                        isLoadingMore = isSexMexLoadingMore,
                                        canLoadMore = sexMexCanLoadMore,
                                        errorMessage = sexMexError,
                                        activeOverlayCardId = activeOverlayCardId,
                                        savedSceneKeys = savedSceneKeys,
                                        savingSceneIds = savingSceneIds,
                                        onActivateCard = { activeOverlayCardId = it },
                                        onDismissActiveCard = {
                                            if (activeOverlayCardId == it) activeOverlayCardId = null
                                        },
                                        onPlayScene = { scene ->
                                            activeOverlayCardId = null
                                            viewModel.playHomeCatalogScene(scene)
                                        },
                                        onSaveScene = { scene ->
                                            activeOverlayCardId = null
                                            viewModel.quickSaveHomeCatalogScene(scene)
                                        },
                                        onActorClick = { scene, perf ->
                                            activeOverlayCardId = null
                                            viewModel.openHomeCatalogActor(scene, perf)
                                        },
                                        onStudioClick = { scene ->
                                            activeOverlayCardId = null
                                            viewModel.openHomeCatalogStudio(scene)
                                        },
                                        onRefresh = { viewModel.refreshHomeSexMexSection(force = true) },
                                        onLoadMore = { viewModel.loadMoreHomeSexMexLatest() },
                                        onHeaderClick = { viewModel.navigateTo(ScreenState.CatalogFeed(com.example.ui.CatalogFeedType.SEXMEX)) },
                                        onSceneClick = { scene -> viewModel.navigateTo(ScreenState.StashSceneDetails(scene)) },
                                        initialScroll = viewModel.getScrollPosition("home_row_home_section_sexmex"),
                                        onSaveScroll = { idx, off -> viewModel.saveScrollPosition("home_row_home_section_sexmex", idx, off) }
                                    )
                                }
                                catalogId.startsWith("ACTOR:") -> {
                                    val actorName = catalogId.removePrefix("ACTOR:")
                                    val actor = actorsByName[actorName]
                                    if (actor != null) {
                                        val isSexMexActor = com.example.network.SexMexScraper.isSexMexActorId(actor.stashDbId)
                                        val actorDisplayTitle = if (isSexMexActor) {
                                            com.example.network.SexMexScraper.stripSexMexCatalogSuffix(actor.name)
                                        } else {
                                            actor.name
                                        }
                                        val actorScenes = savedActorCatalogs[actor.name].orEmpty()
                                        val anchoredPending = !hasStartedInitialSavedCatalogsSync && blueprintSlot != null
                                        val isActorLoading = loadingCatalogIds.contains(actor.name) || (anchoredPending && actorScenes.isEmpty())
                                        val sectionTag = "home_saved_actor_${actor.name.hashCode()}"
                                        val actorSortLabel = if (isSexMexActor) {
                                            "SexMex"
                                        } else {
                                            when (viewModel.getActorSortModeForHome(actor)) {
                                                com.example.network.StashSceneSortMode.RELEASE_DATE_ASC -> "Oldest"
                                                com.example.network.StashSceneSortMode.TRENDING -> "Trending"
                                                com.example.network.StashSceneSortMode.POPULARITY -> "Popular"
                                                com.example.network.StashSceneSortMode.TITLE -> "Title"
                                                com.example.network.StashSceneSortMode.DURATION -> "Duration"
                                                else -> "Latest"
                                            }
                                        }
                                        val actorIsJavRatio = com.example.ui.util.HomeSkeletonBlueprint.resolveIsJavRatio(
                                            catalogId = catalogId,
                                            loadedFirstSceneIsJav = actorScenes.firstOrNull()?.isJavStash,
                                            entityIsJavStash = actor.isJavStash,
                                            actorStashDbId = actor.stashDbId,
                                            previousBlueprintIsJav = blueprintSlot?.isJavRatio
                                        )
                                        HomeCatalogCarouselSection(
                                            catalogId = catalogId,
                                            onRequestRemoveCatalogue = requestAnimatedRemoveCatalog,
                                            title = actorDisplayTitle,
                                            subtitle = actorSortLabel,
                                            sectionTag = sectionTag,
                                            isDirectVideoSource = false,
                                            isJavStash = actorIsJavRatio,
                                            rowIndex = rowIndex,
                                            wavePhase = homeSkeletonWavePhase,
                                            showStudioBadgeHint = blueprintSlot?.showStudioBadgeHint ?: true,
                                            showDurationHint = blueprintSlot?.showDurationHint ?: true,
                                            scenes = actorScenes,
                                            isLoading = isActorLoading,
                                            isLoadingMore = false,
                                            canLoadMore = false,
                                            errorMessage = null,
                                            activeOverlayCardId = activeOverlayCardId,
                                            savedSceneKeys = savedSceneKeys,
                                            savingSceneIds = savingSceneIds,
                                            onActivateCard = { activeOverlayCardId = it },
                                            onDismissActiveCard = {
                                                if (activeOverlayCardId == it) activeOverlayCardId = null
                                            },
                                            onPlayScene = { scene ->
                                                activeOverlayCardId = null
                                                viewModel.playHomeCatalogScene(scene)
                                            },
                                            onSaveScene = { scene ->
                                                activeOverlayCardId = null
                                                viewModel.quickSaveHomeCatalogScene(scene)
                                            },
                                            onActorClick = { scene, perf ->
                                                activeOverlayCardId = null
                                                if (perf != null) {
                                                    if (isSexMexActor) {
                                                        viewModel.openSexMexPerformer(perf)
                                                    } else {
                                                        viewModel.openHomeCatalogActor(scene, perf)
                                                    }
                                                }
                                            },
                                            onStudioClick = { scene ->
                                                activeOverlayCardId = null
                                                viewModel.openHomeCatalogStudio(scene)
                                            },
                                            onRefresh = { viewModel.retrySavedActorCatalog(actor) },
                                            onLoadMore = {},
                                            onHeaderClick = {
                                                if (isSexMexActor) {
                                                    viewModel.openSexMexPerformer(
                                                        StashPerformer(
                                                            id = com.example.network.SexMexScraper.extractSexMexActorRef(actor.stashDbId)
                                                                ?: actor.stashDbId.orEmpty(),
                                                            name = actorDisplayTitle,
                                                            imageUrl = actor.imageUrl,
                                                            isJavStash = false
                                                        )
                                                    )
                                                } else {
                                                    viewModel.navigateTo(
                                                        ScreenState.HomeActor(
                                                            StashPerformer(
                                                                id = actor.stashDbId.orEmpty(),
                                                                name = actor.name,
                                                                imageUrl = actor.imageUrl,
                                                                isJavStash = actor.isJavStash
                                                            )
                                                        )
                                                    )
                                                }
                                            },
                                            onSceneClick = { scene -> viewModel.navigateTo(ScreenState.StashSceneDetails(scene)) },
                                            initialScroll = viewModel.getScrollPosition("home_row_$sectionTag"),
                                            onSaveScroll = { idx, off -> viewModel.saveScrollPosition("home_row_$sectionTag", idx, off) }
                                        )
                                    }
                                }
                                catalogId.startsWith("STUDIO:") -> {
                                    val studioName = catalogId.removePrefix("STUDIO:")
                                    val studio = studiosByName[studioName]
                                    if (studio != null) {
                                        val studioScenes = savedStudioCatalogs[studio.name].orEmpty()
                                        val anchoredPending = !hasStartedInitialSavedCatalogsSync && blueprintSlot != null
                                        val isStudioLoading = loadingCatalogIds.contains(studio.name) || (anchoredPending && studioScenes.isEmpty())
                                        val sectionTag = "home_saved_studio_${studio.name.hashCode()}"
                                        val studioSortLabel = when (viewModel.getStudioSortModeForHome(studio)) {
                                            com.example.network.StashSceneSortMode.RELEASE_DATE_ASC -> "Oldest"
                                            com.example.network.StashSceneSortMode.TRENDING -> "Trending"
                                            com.example.network.StashSceneSortMode.POPULARITY -> "Popular"
                                            com.example.network.StashSceneSortMode.TITLE -> "Title"
                                            com.example.network.StashSceneSortMode.DURATION -> "Duration"
                                            else -> "Latest"
                                        }
                                        val studioIsJavRatio = com.example.ui.util.HomeSkeletonBlueprint.resolveIsJavRatio(
                                            catalogId = catalogId,
                                            loadedFirstSceneIsJav = studioScenes.firstOrNull()?.isJavStash,
                                            entityIsJavStash = studio.isJavStash,
                                            previousBlueprintIsJav = blueprintSlot?.isJavRatio
                                        )
                                        HomeCatalogCarouselSection(
                                            catalogId = catalogId,
                                            onRequestRemoveCatalogue = requestAnimatedRemoveCatalog,
                                            title = studio.name,
                                            subtitle = studioSortLabel,
                                            sectionTag = sectionTag,
                                            isDirectVideoSource = false,
                                            isJavStash = studioIsJavRatio,
                                            rowIndex = rowIndex,
                                            wavePhase = homeSkeletonWavePhase,
                                            showStudioBadgeHint = blueprintSlot?.showStudioBadgeHint ?: true,
                                            showDurationHint = blueprintSlot?.showDurationHint ?: true,
                                            scenes = studioScenes,
                                            isLoading = isStudioLoading,
                                            isLoadingMore = false,
                                            canLoadMore = false,
                                            errorMessage = null,
                                            activeOverlayCardId = activeOverlayCardId,
                                            savedSceneKeys = savedSceneKeys,
                                            savingSceneIds = savingSceneIds,
                                            onActivateCard = { activeOverlayCardId = it },
                                            onDismissActiveCard = {
                                                if (activeOverlayCardId == it) activeOverlayCardId = null
                                            },
                                            onPlayScene = { scene ->
                                                activeOverlayCardId = null
                                                viewModel.playHomeCatalogScene(scene)
                                            },
                                            onSaveScene = { scene ->
                                                activeOverlayCardId = null
                                                viewModel.quickSaveHomeCatalogScene(scene)
                                            },
                                            onActorClick = { scene, perf ->
                                                activeOverlayCardId = null
                                                if (perf != null) viewModel.openHomeCatalogActor(scene, perf)
                                            },
                                            onStudioClick = { scene ->
                                                activeOverlayCardId = null
                                                viewModel.openHomeCatalogStudio(scene)
                                            },
                                            onRefresh = { viewModel.retrySavedStudioCatalog(studio) },
                                            onLoadMore = {},
                                            onHeaderClick = {
                                                viewModel.navigateTo(
                                                    ScreenState.HomeStudio(
                                                        studioId = studio.stashDbId,
                                                        studioName = studio.name,
                                                        isJavStash = studio.isJavStash
                                                    )
                                                )
                                            },
                                            onSceneClick = { scene -> viewModel.navigateTo(ScreenState.StashSceneDetails(scene)) },
                                            initialScroll = viewModel.getScrollPosition("home_row_$sectionTag"),
                                            onSaveScroll = { idx, off -> viewModel.saveScrollPosition("home_row_$sectionTag", idx, off) }
                                        )
                                    }
                                }
                                catalogId.startsWith(com.example.network.PornhubScraper.CUSTOM_CATALOGUE_ID_PREFIX) -> {
                                    val phCat = customPornhubById[catalogId]
                                    if (phCat != null) {
                                        val phScenes = customPornhubCatalogScenes[phCat.id].orEmpty()
                                        val isPhLoading = loadingCatalogIds.contains(phCat.id)
                                        val phError = customPornhubCatalogErrors[phCat.id]
                                        val sectionTag = "home_custom_ph_${phCat.id.hashCode()}"
                                        HomeCatalogCarouselSection(
                                            catalogId = catalogId,
                                            onRequestRemoveCatalogue = requestAnimatedRemoveCatalog,
                                            title = phCat.modelName,
                                            subtitle = "Latest",
                                            separator = " • ",
                                            sectionTag = sectionTag,
                                            isDirectVideoSource = false,
                                            isJavStash = false,
                                            rowIndex = rowIndex,
                                            wavePhase = homeSkeletonWavePhase,
                                            showStudioBadgeHint = blueprintSlot?.showStudioBadgeHint ?: true,
                                            showDurationHint = blueprintSlot?.showDurationHint ?: true,
                                            scenes = phScenes,
                                            isLoading = isPhLoading && phScenes.isEmpty(),
                                            isLoadingMore = false,
                                            canLoadMore = false,
                                            errorMessage = phError,
                                            activeOverlayCardId = activeOverlayCardId,
                                            savedSceneKeys = savedSceneKeys,
                                            savingSceneIds = savingSceneIds,
                                            onActivateCard = { activeOverlayCardId = it },
                                            onDismissActiveCard = {
                                                if (activeOverlayCardId == it) activeOverlayCardId = null
                                            },
                                            onPlayScene = { scene ->
                                                activeOverlayCardId = null
                                                viewModel.playHomeCatalogScene(scene)
                                            },
                                            onSaveScene = { scene ->
                                                activeOverlayCardId = null
                                                viewModel.quickSaveHomeCatalogScene(scene)
                                            },
                                            onActorClick = { scene, perf ->
                                                activeOverlayCardId = null
                                                viewModel.openHomeCatalogActor(scene, perf)
                                            },
                                            onStudioClick = { scene ->
                                                activeOverlayCardId = null
                                                viewModel.openHomeCatalogStudio(scene)
                                            },
                                            onRefresh = { viewModel.loadScenesForCustomPornhubCatalogue(phCat, forceRefresh = true) },
                                            onLoadMore = {},
                                            onHeaderClick = { viewModel.openCustomPornhubCatalogue(phCat) },
                                            onSceneClick = { scene -> viewModel.navigateTo(ScreenState.StashSceneDetails(scene)) },
                                            initialScroll = viewModel.getScrollPosition("home_row_$sectionTag"),
                                            onSaveScroll = { idx, off -> viewModel.saveScrollPosition("home_row_$sectionTag", idx, off) }
                                        )
                                    }
                                }
                                catalogId.startsWith(com.example.network.XhamsterCatalogScraper.CUSTOM_CATALOGUE_ID_PREFIX) -> {
                                    val xhCat = customXhamsterById[catalogId]
                                    if (xhCat != null) {
                                        val xhScenes = customXhamsterCatalogScenes[xhCat.id].orEmpty()
                                        val isXhLoading = loadingCatalogIds.contains(xhCat.id)
                                        val xhError = customXhamsterCatalogErrors[xhCat.id]
                                        val sectionTag = "home_custom_xh_${xhCat.id.hashCode()}"
                                        HomeCatalogCarouselSection(
                                            catalogId = catalogId,
                                            onRequestRemoveCatalogue = requestAnimatedRemoveCatalog,
                                            title = xhCat.modelName,
                                            subtitle = "Latest",
                                            separator = " • ",
                                            sectionTag = sectionTag,
                                            isDirectVideoSource = false,
                                            isJavStash = false,
                                            rowIndex = rowIndex,
                                            wavePhase = homeSkeletonWavePhase,
                                            showStudioBadgeHint = blueprintSlot?.showStudioBadgeHint ?: true,
                                            showDurationHint = blueprintSlot?.showDurationHint ?: true,
                                            scenes = xhScenes,
                                            isLoading = isXhLoading && xhScenes.isEmpty(),
                                            isLoadingMore = false,
                                            canLoadMore = false,
                                            errorMessage = xhError,
                                            activeOverlayCardId = activeOverlayCardId,
                                            savedSceneKeys = savedSceneKeys,
                                            savingSceneIds = savingSceneIds,
                                            onActivateCard = { activeOverlayCardId = it },
                                            onDismissActiveCard = {
                                                if (activeOverlayCardId == it) activeOverlayCardId = null
                                            },
                                            onPlayScene = { scene ->
                                                activeOverlayCardId = null
                                                viewModel.playHomeCatalogScene(scene)
                                            },
                                            onSaveScene = { scene ->
                                                activeOverlayCardId = null
                                                viewModel.quickSaveHomeCatalogScene(scene)
                                            },
                                            onActorClick = { scene, perf ->
                                                activeOverlayCardId = null
                                                viewModel.openHomeCatalogActor(scene, perf)
                                            },
                                            onStudioClick = { scene ->
                                                activeOverlayCardId = null
                                                viewModel.openHomeCatalogStudio(scene)
                                            },
                                            onRefresh = { viewModel.loadScenesForCustomXhamsterCatalogue(xhCat, forceRefresh = true) },
                                            onLoadMore = {},
                                            onHeaderClick = { viewModel.openCustomXhamsterCatalogue(xhCat) },
                                            onSceneClick = { scene -> viewModel.navigateTo(ScreenState.StashSceneDetails(scene)) },
                                            initialScroll = viewModel.getScrollPosition("home_row_$sectionTag"),
                                            onSaveScroll = { idx, off -> viewModel.saveScrollPosition("home_row_$sectionTag", idx, off) }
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

            // Downward Expansion Search Results (StashDB + JAVStash.org Performers & Scenes)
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
                val trimmedQuery = searchQuery.trim()
                val lastRenderedQuery = remember { mutableStateOf("") }
                if (trimmedQuery.isNotEmpty()) {
                    lastRenderedQuery.value = trimmedQuery
                }
                val displaySearchQuery = trimmedQuery.ifEmpty { lastRenderedQuery.value }
                val isPendingDebounce = trimmedQuery.isNotEmpty() &&
                    !homeSearchExecutedQuery.equals(trimmedQuery, ignoreCase = true)
                val searchResetKey = remember(homeSearchExecutedQuery) {
                    homeSearchExecutedQuery.trim().lowercase()
                }
                val searchResultSectionsCount =
                    (if (homeSearchActors.isNotEmpty()) 1 else 0) +
                        (if (homeSearchJavActors.isNotEmpty()) 1 else 0) +
                        (if (homeSearchStudios.isNotEmpty()) 1 else 0) +
                        (if (homeSearchJavStudios.isNotEmpty()) 1 else 0) +
                        (if (homeSearchScenes.isNotEmpty()) 1 else 0) +
                        (if (homeSearchJavScenes.isNotEmpty()) 1 else 0)

                val searchVerticalListState = rememberRestorableLazyListState(
                    scrollKey = "home_search_vertical",
                    viewModel = viewModel,
                    itemCount = searchResultSectionsCount.coerceAtLeast(if (homeSearchExecutedQuery.isNotEmpty()) 1 else 0),
                    isLoading = isHomeSearchLoading || isPendingDebounce || homeSearchExecutedQuery.isEmpty(),
                    resetKey = searchResetKey
                )
                val searchActorRowState = rememberRestorableLazyListState(
                    scrollKey = "home_search_row_actor",
                    viewModel = viewModel,
                    itemCount = homeSearchActors.size,
                    isLoading = isHomeSearchLoading || isPendingDebounce,
                    resetKey = searchResetKey
                )
                val searchJavActorRowState = rememberRestorableLazyListState(
                    scrollKey = "home_search_row_jav_actor",
                    viewModel = viewModel,
                    itemCount = homeSearchJavActors.size,
                    isLoading = isHomeSearchLoading || isPendingDebounce,
                    resetKey = searchResetKey
                )
                val searchStudioRowState = rememberRestorableLazyListState(
                    scrollKey = "home_search_row_studio",
                    viewModel = viewModel,
                    itemCount = homeSearchStudios.size,
                    isLoading = isHomeSearchLoading || isPendingDebounce,
                    resetKey = searchResetKey
                )
                val searchJavStudioRowState = rememberRestorableLazyListState(
                    scrollKey = "home_search_row_jav_studio",
                    viewModel = viewModel,
                    itemCount = homeSearchJavStudios.size,
                    isLoading = isHomeSearchLoading || isPendingDebounce,
                    resetKey = searchResetKey
                )
                val searchSceneRowState = rememberRestorableLazyListState(
                    scrollKey = "home_search_row_scene",
                    viewModel = viewModel,
                    itemCount = homeSearchScenes.size,
                    isLoading = isHomeSearchLoading || isPendingDebounce,
                    resetKey = searchResetKey
                )
                val searchJavSceneRowState = rememberRestorableLazyListState(
                    scrollKey = "home_search_row_jav_scene",
                    viewModel = viewModel,
                    itemCount = homeSearchJavScenes.size,
                    isLoading = isHomeSearchLoading || isPendingDebounce,
                    resetKey = searchResetKey
                )

                LaunchedEffect(searchVerticalListState.isScrollInProgress) {
                    if (searchVerticalListState.isScrollInProgress) {
                        focusManager.clearFocus()
                    }
                }

                val shouldLoadMoreStashRow by remember(
                    searchSceneRowState,
                    homeSearchScenes.size,
                    homeSearchScenesCanLoadMore,
                    isHomeSearchLoading,
                    isHomeSearchScenesLoadingMore
                ) {
                    derivedStateOf {
                        if (!homeSearchScenesCanLoadMore || isHomeSearchLoading || isHomeSearchScenesLoadingMore || homeSearchScenes.isEmpty()) {
                            false
                        } else {
                            val lastVisible = searchSceneRowState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                            lastVisible >= (homeSearchScenes.size - 4).coerceAtLeast(0)
                        }
                    }
                }
                LaunchedEffect(shouldLoadMoreStashRow) {
                    if (shouldLoadMoreStashRow) {
                        viewModel.loadMoreHomeSearchScenes(isJav = false)
                    }
                }

                val shouldLoadMoreJavRow by remember(
                    searchJavSceneRowState,
                    homeSearchJavScenes.size,
                    homeSearchJavScenesCanLoadMore,
                    isHomeSearchLoading,
                    isHomeSearchJavScenesLoadingMore
                ) {
                    derivedStateOf {
                        if (!homeSearchJavScenesCanLoadMore || isHomeSearchLoading || isHomeSearchJavScenesLoadingMore || homeSearchJavScenes.isEmpty()) {
                            false
                        } else {
                            val lastVisible = searchJavSceneRowState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                            lastVisible >= (homeSearchJavScenes.size - 4).coerceAtLeast(0)
                        }
                    }
                }
                LaunchedEffect(shouldLoadMoreJavRow) {
                    if (shouldLoadMoreJavRow) {
                        viewModel.loadMoreHomeSearchScenes(isJav = true)
                    }
                }

                val searchCardWidth = 198.dp
                val detectedJavCodeSpec = remember(displaySearchQuery) {
                    StashDbApiService.detectJavSearchCode(displaySearchQuery)
                }
                val isJavCodeSearch = detectedJavCodeSpec != null
                val hasAnySearchResults = if (isJavCodeSearch) {
                    homeSearchJavScenes.isNotEmpty()
                } else {
                    homeSearchActors.isNotEmpty() ||
                        homeSearchJavActors.isNotEmpty() ||
                        homeSearchStudios.isNotEmpty() ||
                        homeSearchJavStudios.isNotEmpty() ||
                        homeSearchScenes.isNotEmpty() ||
                        homeSearchJavScenes.isNotEmpty()
                }
                val activeProviderLabel = remember(isJavCodeSearch, isStashCatalogEnabled, isJavCatalogEnabled) {
                    when {
                        isJavCodeSearch -> "JAVStash"
                        isStashCatalogEnabled && isJavCatalogEnabled -> "StashDB & JAVStash"
                        isStashCatalogEnabled -> "StashDB"
                        isJavCatalogEnabled -> "JAVStash"
                        else -> "catalog"
                    }
                }

                LazyColumn(
                    state = searchVerticalListState,
                    modifier = Modifier
                        .fillMaxSize()
                        .background(palette.bg)
                        .testTag("home_search_results_container"),
                    contentPadding = PaddingValues(top = 8.dp, bottom = 116.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    if ((isHomeSearchLoading || isPendingDebounce) && !hasAnySearchResults) {
                        item(key = "search_loading_state") {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 40.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(14.dp)
                                ) {
                                    AppCircularLoadingIndicator(
                                        modifier = Modifier.size(36.dp),
                                        strokeWidth = 3.dp
                                    )
                                    Text(
                                        text = "Searching $activeProviderLabel for \"$displaySearchQuery\"...",
                                        color = palette.textSecondary,
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.Medium,
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier.padding(horizontal = 24.dp)
                                    )
                                }
                            }
                        }
                    } else if (isSearchMode && !isHomeSearchLoading && !isPendingDebounce && !hasAnySearchResults) {
                        item(key = "search_empty_state") {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 60.dp, start = 24.dp, end = 24.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    if (homeSearchError != null) {
                                        Icon(
                                            imageVector = appIcon(AppIconRole.ERROR),
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.error,
                                            modifier = Modifier.size(48.dp)
                                        )
                                    } else {
                                        Icon(
                                            imageVector = appIcon(AppIconRole.SEARCH),
                                            contentDescription = null,
                                            tint = palette.textMuted,
                                            modifier = Modifier.size(48.dp)
                                        )
                                    }
                                    Text(
                                        text = homeSearchError ?: "No results found for \"$displaySearchQuery\"",
                                        color = palette.textPrimary,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        textAlign = TextAlign.Center
                                    )
                                    Text(
                                        text = if (homeSearchError != null) {
                                            "Check your internet connection or API key settings and try again"
                                        } else {
                                            "Try searching for a different performer, studio, or scene"
                                        },
                                        color = palette.textSecondary,
                                        fontSize = 13.sp,
                                        textAlign = TextAlign.Center
                                    )
                                    if (homeSearchError != null && isSearchMode) {
                                        Spacer(modifier = Modifier.height(6.dp))
                                        TextButton(
                                            onClick = {
                                                viewModel.searchHomeStashDb(trimmedQuery, forceRefresh = true)
                                            },
                                            shape = CircleShape,
                                            colors = ButtonDefaults.textButtonColors(contentColor = accent),
                                            modifier = Modifier.testTag("home_search_retry_button")
                                        ) {
                                            Text(
                                                text = "Retry",
                                                fontSize = 13.5.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                        if (isHomeSearchLoading || isPendingDebounce) {
                            item(key = "search_streaming_progress") {
                                LinearProgressIndicator(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(2.dp),
                                    color = accent,
                                    trackColor = accent.copy(alpha = 0.14f)
                                )
                            }
                        }

                        // 1. StashDb Actor (hidden during explicit JAV code search)
                        if (!isJavCodeSearch && homeSearchActors.isNotEmpty()) {
                            item(key = "search_catalogue_stash_actor") {
                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = "StashDb Actor (${homeSearchActors.size})",
                                        color = palette.textPrimary,
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 16.dp)
                                    )
                                    LazyRow(
                                        state = searchActorRowState,
                                        contentPadding = PaddingValues(horizontal = 16.dp),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .horizontalFadeEdge(24.dp)
                                    ) {
                                        items(homeSearchActors, key = { "stash_actor_${it.id}" }) { performer ->
                                            HorizontalActorCircleItem(
                                                performer = performer,
                                                isSelected = false,
                                                onClick = {
                                                    viewModel.navigateTo(ScreenState.HomeActor(performer))
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // 2. JAVStash Actor (hidden during explicit JAV code search)
                        if (!isJavCodeSearch && homeSearchJavActors.isNotEmpty()) {
                            item(key = "search_catalogue_jav_actor") {
                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = "JAVStash Actor (${homeSearchJavActors.size})",
                                        color = palette.textPrimary,
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 16.dp)
                                    )
                                    LazyRow(
                                        state = searchJavActorRowState,
                                        contentPadding = PaddingValues(horizontal = 16.dp),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .horizontalFadeEdge(24.dp)
                                    ) {
                                        items(homeSearchJavActors, key = { "jav_actor_${it.id}" }) { performer ->
                                            HorizontalActorCircleItem(
                                                performer = performer,
                                                isSelected = false,
                                                onClick = {
                                                    viewModel.navigateTo(ScreenState.HomeActor(performer))
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // 3. StashDb Studio (hidden during explicit JAV code search)
                        if (!isJavCodeSearch && homeSearchStudios.isNotEmpty()) {
                            item(key = "search_catalogue_stash_studio") {
                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = "StashDb Studio (${homeSearchStudios.size})",
                                        color = palette.textPrimary,
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 16.dp)
                                    )
                                    LazyRow(
                                        state = searchStudioRowState,
                                        contentPadding = PaddingValues(horizontal = 16.dp),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .horizontalFadeEdge(24.dp)
                                            .testTag("home_search_stash_studios_row")
                                    ) {
                                        items(homeSearchStudios, key = { "stash_studio_${it.id}" }) { studio ->
                                            HorizontalStudioCircleItem(
                                                studio = studio,
                                                isSelected = false,
                                                onClick = {
                                                    viewModel.navigateTo(
                                                        ScreenState.HomeStudio(
                                                            studioId = studio.id,
                                                            studioName = studio.name,
                                                            isJavStash = false
                                                        )
                                                    )
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // 4. JAVStash Studio (hidden during explicit JAV code search)
                        if (!isJavCodeSearch && homeSearchJavStudios.isNotEmpty()) {
                            item(key = "search_catalogue_jav_studio") {
                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = "JAVStash Studio (${homeSearchJavStudios.size})",
                                        color = palette.textPrimary,
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 16.dp)
                                    )
                                    LazyRow(
                                        state = searchJavStudioRowState,
                                        contentPadding = PaddingValues(horizontal = 16.dp),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .horizontalFadeEdge(24.dp)
                                            .testTag("home_search_jav_studios_row")
                                    ) {
                                        items(homeSearchJavStudios, key = { "jav_studio_${it.id}" }) { studio ->
                                            HorizontalStudioCircleItem(
                                                studio = studio,
                                                isSelected = false,
                                                onClick = {
                                                    viewModel.navigateTo(
                                                        ScreenState.HomeStudio(
                                                            studioId = studio.id,
                                                            studioName = studio.name,
                                                            isJavStash = true
                                                        )
                                                    )
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // 5. StashDb Scene (16:9 cards — hidden during explicit JAV code search)
                        if (!isJavCodeSearch && homeSearchScenes.isNotEmpty()) {
                            item(key = "search_catalogue_stash_scene") {
                                val stashScenesDisplayCount = if (homeSearchScenesTotalCount > 0) homeSearchScenesTotalCount else homeSearchScenes.size
                                val showViewAllArrow = homeSearchScenes.size > 2 || homeSearchScenesCanLoadMore
                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    HomeSearchScenesSectionHeader(
                                        title = "StashDb Scene ($stashScenesDisplayCount)",
                                        showArrow = showViewAllArrow,
                                        testTag = "home_search_stash_scenes_header_button",
                                        onArrowClick = {
                                            viewModel.navigateTo(
                                                ScreenState.HomeSearchScenes(
                                                    query = displaySearchQuery,
                                                    isJavStash = false
                                                )
                                            )
                                        }
                                    )
                                    LazyRow(
                                        state = searchSceneRowState,
                                        contentPadding = PaddingValues(horizontal = 16.dp),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .horizontalFadeEdge(24.dp)
                                    ) {
                                        items(homeSearchScenes, key = { "stash_scene_${it.id}" }) { scene ->
                                            val cardKey = "home_search_scene_${scene.id}"
                                            val isSaved = com.example.data.util.SceneSavePolicy.isSceneKeySaved(savedSceneKeys, scene)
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
                                                modifier = Modifier.width(searchCardWidth)
                                            )
                                        }
                                        if (isHomeSearchScenesLoadingMore) {
                                            item(key = "stash_scene_loading_more") {
                                                CompactCatalogLinkCardSkeleton(
                                                    modifier = Modifier.width(searchCardWidth),
                                                    isJavStash = false,
                                                    shimmerBrush = ShimmerBrush(targetValue = 900f)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // 4. JAVStash Scene (545:366 cards)
                        if (homeSearchJavScenes.isNotEmpty()) {
                            item(key = "search_catalogue_jav_scene") {
                                val javScenesDisplayCount = if (homeSearchJavScenesTotalCount > 0) homeSearchJavScenesTotalCount else homeSearchJavScenes.size
                                val showViewAllArrow = homeSearchJavScenes.size > 2 || homeSearchJavScenesCanLoadMore
                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    HomeSearchScenesSectionHeader(
                                        title = "JAVStash Scene ($javScenesDisplayCount)",
                                        showArrow = showViewAllArrow,
                                        testTag = "home_search_jav_scenes_header_button",
                                        onArrowClick = {
                                            viewModel.navigateTo(
                                                ScreenState.HomeSearchScenes(
                                                    query = displaySearchQuery,
                                                    isJavStash = true
                                                )
                                            )
                                        }
                                    )
                                    LazyRow(
                                        state = searchJavSceneRowState,
                                        contentPadding = PaddingValues(horizontal = 16.dp),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .horizontalFadeEdge(24.dp)
                                    ) {
                                        items(homeSearchJavScenes, key = { "jav_scene_${it.id}" }) { scene ->
                                            val cardKey = "home_search_jav_scene_${scene.id}"
                                            val isSaved = com.example.data.util.SceneSavePolicy.isSceneKeySaved(savedSceneKeys, scene)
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
                                                modifier = Modifier.width(searchCardWidth)
                                            )
                                        }
                                        if (isHomeSearchJavScenesLoadingMore) {
                                            item(key = "jav_scene_loading_more") {
                                                CompactCatalogLinkCardSkeleton(
                                                    modifier = Modifier.width(searchCardWidth),
                                                    isJavStash = true,
                                                    shimmerBrush = ShimmerBrush(targetValue = 900f)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // Partial provider error notice (if one catalog succeeded and the other failed)
                        val partialProviderErrors = buildList {
                            if (!isJavCodeSearch &&
                                isStashCatalogEnabled &&
                                homeSearchStashError != null &&
                                homeSearchActors.isEmpty() &&
                                homeSearchStudios.isEmpty() &&
                                homeSearchScenes.isEmpty()
                            ) {
                                add("StashDB: $homeSearchStashError")
                            }
                            if ((isJavCodeSearch || isJavCatalogEnabled) &&
                                homeSearchJavError != null &&
                                (isJavCodeSearch || (homeSearchJavActors.isEmpty() && homeSearchJavStudios.isEmpty())) &&
                                homeSearchJavScenes.isEmpty()
                            ) {
                                add("JAVStash: $homeSearchJavError")
                            }
                        }
                        if (!isHomeSearchLoading && partialProviderErrors.isNotEmpty() && isSearchMode) {
                            item(key = "search_partial_error_notice") {
                                Card(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp)
                                        .border(1.dp, palette.border, RoundedCornerShape(14.dp)),
                                    shape = RoundedCornerShape(14.dp),
                                    colors = CardDefaults.cardColors(containerColor = palette.cardBg)
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 14.dp, vertical = 12.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = partialProviderErrors.joinToString("\n"),
                                            color = palette.textSecondary,
                                            fontSize = 12.5.sp,
                                            modifier = Modifier.weight(1f),
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        TextButton(
                                            onClick = {
                                                viewModel.searchHomeStashDb(trimmedQuery, forceRefresh = true)
                                            },
                                            colors = ButtonDefaults.textButtonColors(contentColor = accent)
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
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeCatalogCarouselSection(
    catalogId: String? = null,
    onRequestRemoveCatalogue: ((String) -> Unit)? = null,
    title: String,
    subtitle: String,
    sectionTag: String,
    isDirectVideoSource: Boolean,
    isJavStash: Boolean = false,
    separator: String = " - ",
    rowIndex: Int = 0,
    wavePhase: Float = 0f,
    showStudioBadgeHint: Boolean = true,
    showDurationHint: Boolean = true,
    scenes: List<StashScene>,
    isLoading: Boolean,
    isLoadingMore: Boolean,
    canLoadMore: Boolean,
    errorMessage: String?,
    activeOverlayCardId: String?,
    savedSceneKeys: Set<String>,
    savingSceneIds: Set<String>,
    onActivateCard: (String) -> Unit,
    onDismissActiveCard: (String) -> Unit,
    onPlayScene: (StashScene) -> Unit,
    onSaveScene: (StashScene) -> Unit,
    onActorClick: (StashScene, StashPerformer?) -> Unit,
    onStudioClick: (StashScene) -> Unit,
    onItemVisible: ((StashScene) -> Unit)? = null,
    onRefresh: () -> Unit,
    onLoadMore: () -> Unit,
    onHeaderClick: () -> Unit,
    onSceneClick: ((StashScene) -> Unit)? = null,
    initialScroll: Pair<Int, Int> = Pair(0, 0),
    onSaveScroll: ((Int, Int) -> Unit)? = null
) {
    val palette = LocalVaultPalette.current
    val accent = LocalAccentColor.current
    val rowState = rememberLazyListState(
        initialFirstVisibleItemIndex = initialScroll.first,
        initialFirstVisibleItemScrollOffset = initialScroll.second
    )
    val latestOnSaveScroll by rememberUpdatedState(onSaveScroll)
    val latestScenesSize by rememberUpdatedState(scenes.size)
    val latestIsLoading by rememberUpdatedState(isLoading)
    var restoredSectionTag by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(sectionTag, scenes.isNotEmpty(), isLoading) {
        if (restoredSectionTag != sectionTag && !isLoading && scenes.isNotEmpty()) {
            val clampedIdx = initialScroll.first.coerceIn(0, scenes.lastIndex)
            val clampedOff = if (clampedIdx == initialScroll.first) initialScroll.second.coerceAtLeast(0) else 0
            if (rowState.firstVisibleItemIndex != clampedIdx ||
                rowState.firstVisibleItemScrollOffset != clampedOff
            ) {
                runCatching { rowState.scrollToItem(clampedIdx, clampedOff) }
            }
            restoredSectionTag = sectionTag
        }
    }

    if (onSaveScroll != null) {
        LaunchedEffect(rowState, sectionTag, restoredSectionTag == sectionTag, isLoading, scenes.isNotEmpty()) {
            if (restoredSectionTag == sectionTag && !isLoading && scenes.isNotEmpty()) {
                snapshotFlow {
                    val idx = rowState.firstVisibleItemIndex
                    val off = if (rowState.isScrollInProgress) {
                        (rowState.firstVisibleItemScrollOffset / 32) * 32
                    } else {
                        rowState.firstVisibleItemScrollOffset
                    }
                    idx to off
                }.distinctUntilChanged().collect { (index, offset) ->
                    if (!latestIsLoading && latestScenesSize > 0) {
                        latestOnSaveScroll?.invoke(index, offset)
                    }
                }
            }
        }

        DisposableEffect(sectionTag) {
            onDispose {
                if (restoredSectionTag == sectionTag && !latestIsLoading && latestScenesSize > 0) {
                    latestOnSaveScroll?.invoke(
                        rowState.firstVisibleItemIndex,
                        rowState.firstVisibleItemScrollOffset
                    )
                }
            }
        }
    }

    val shouldTriggerLoadMore by remember(rowState, scenes.size, canLoadMore, isLoading, isLoadingMore) {
        derivedStateOf {
            if (!canLoadMore || isLoading || isLoadingMore || scenes.isEmpty()) {
                false
            } else {
                val lastVisible = rowState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                lastVisible >= (scenes.size - 3).coerceAtLeast(0)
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
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Section Header matching exact 34.dp height of HomeCatalogHeaderSkeleton (Zero Layout Shift)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 34.dp)
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            val headerTitle = if (subtitle.isNotBlank()) "$title$separator$subtitle" else title
            Text(
                text = headerTitle,
                color = palette.textPrimary,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f, fill = false)
                    .clickable(onClick = onHeaderClick)
            )

            val isLight = isAppLightTheme()
            val arrowBgColor = if (isLight) Color.Black.copy(alpha = 0.06f) else Color.White.copy(alpha = 0.08f)

            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(arrowBgColor)
                    .clickable(onClick = onHeaderClick)
                    .testTag("${sectionTag}_header_button"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = appIcon(AppIconRole.CHEVRON_FORWARD),
                    contentDescription = "View all $title",
                    tint = palette.textPrimary.copy(alpha = 0.85f),
                    modifier = Modifier.size(13.dp)
                )
            }
        }

        // Prevent frame-0 flash of Empty/Retry card before initial load triggers
        val effectiveIsJavStash = scenes.firstOrNull()?.isJavStash ?: isJavStash
        var hasCompletedInitialCheck by remember(sectionTag) {
            mutableStateOf(scenes.isNotEmpty() || errorMessage != null)
        }
        LaunchedEffect(isLoading, scenes.size, errorMessage) {
            if (isLoading || scenes.isNotEmpty() || errorMessage != null) {
                if (!isLoading) hasCompletedInitialCheck = true
            } else {
                delay(280L)
                hasCompletedInitialCheck = true
            }
        }

        val carouselVisualState = when {
            (isLoading || !hasCompletedInitialCheck) && scenes.isEmpty() -> 0
            scenes.isEmpty() -> 1
            else -> 2
        }

        // Horizontal Compact LinkCards Carousel
        Crossfade(
            targetState = carouselVisualState,
            animationSpec = tween(
                durationMillis = 320,
                easing = CubicBezierEasing(0.22f, 1.0f, 0.36f, 1.0f)
            ),
            label = "${sectionTag}_content_fade"
        ) { visualState ->
            when (visualState) {
                0 -> {
                    LazyRow(
                        userScrollEnabled = false,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("${sectionTag}_skeleton_row"),
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        items(4, key = { "${sectionTag}_skeleton_$it" }) { cardIdx ->
                            val cardShimmer = rememberPhaseShiftedShimmerBrush(
                                wavePhase = wavePhase,
                                staggerIndex = rowIndex + cardIdx
                            )
                            AdvancedCatalogLinkCardSkeleton(
                                modifier = Modifier.width(CompactLinkCardWidth),
                                isJavStash = effectiveIsJavStash,
                                cardIndex = cardIdx,
                                showStudioBadgeHint = showStudioBadgeHint,
                                showDurationHint = showDurationHint,
                                shimmerBrush = cardShimmer
                            )
                        }
                    }
                }

                1 -> {
                    LazyRow(
                        userScrollEnabled = false,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("${sectionTag}_failed_row"),
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        items(4, key = { "${sectionTag}_failed_$it" }) { cardIdx ->
                            FailedCatalogPlaceholderCard(
                                catalogTitle = title,
                                onClick = onRefresh,
                                isJavStash = effectiveIsJavStash,
                                cardIndex = cardIdx,
                                modifier = Modifier
                                    .width(CompactLinkCardWidth)
                                    .testTag("${sectionTag}_failed_card_$cardIdx")
                            )
                        }
                    }
                }

                else -> {
                    val loadMoreShimmer = if (isLoadingMore) ShimmerBrush(targetValue = 900f) else null
                    LazyRow(
                        state = rowState,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("${sectionTag}_row"),
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        items(
                            items = scenes,
                            key = { it.id },
                            contentType = { "compact_catalog_link_card" }
                        ) { scene ->
                            val cardKey = "${sectionTag}_${scene.id}"
                            val isSaved = remember(savedSceneKeys, scene.id) {
                                com.example.data.util.SceneSavePolicy.isSceneKeySaved(savedSceneKeys, scene)
                            }
                            val isSaving = savingSceneIds.contains(scene.id)

                            if (onItemVisible != null) {
                                LaunchedEffect(scene.id) {
                                    onItemVisible(scene)
                                }
                            }

                            CompactCatalogLinkCard(
                                scene = scene,
                                isDirectVideoSource = isDirectVideoSource,
                                isActiveCard = activeOverlayCardId == cardKey,
                                isSaved = isSaved,
                                isSaving = isSaving,
                                onActivate = { onActivateCard(cardKey) },
                                onDismissActive = { onDismissActiveCard(cardKey) },
                                onPlay = { onPlayScene(scene) },
                                onSave = { onSaveScene(scene) },
                                onActorClick = { perf -> onActorClick(scene, perf) },
                                onStudioClick = { onStudioClick(scene) },
                                onCardClick = onSceneClick?.let { onClick -> { onClick(scene) } },
                                quickActionCatalogId = catalogId,
                                quickActionCatalogTitle = title,
                                onRequestRemoveCatalogue = onRequestRemoveCatalogue,
                                modifier = Modifier.width(CompactLinkCardWidth)
                            )
                        }

                        if (isLoadingMore) {
                            item(
                                key = "${sectionTag}_loading_more",
                                contentType = "compact_catalog_card_skeleton"
                            ) {
                                CompactCatalogLinkCardSkeleton(
                                    modifier = Modifier.width(CompactLinkCardWidth),
                                    isJavStash = effectiveIsJavStash,
                                    shimmerBrush = loadMoreShimmer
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
private fun HomeSearchScenesSectionHeader(
    title: String,
    showArrow: Boolean,
    testTag: String,
    onArrowClick: () -> Unit
) {
    val palette = LocalVaultPalette.current
    val isLight = isAppLightTheme()
    val arrowBgColor = if (isLight) Color.Black.copy(alpha = 0.06f) else Color.White.copy(alpha = 0.08f)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            color = palette.textPrimary,
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f, fill = false)
                .then(if (showArrow) Modifier.clickable(onClick = onArrowClick) else Modifier)
        )

        if (showArrow) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(arrowBgColor)
                    .clickable(onClick = onArrowClick)
                    .testTag(testTag),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = appIcon(AppIconRole.CHEVRON_FORWARD),
                    contentDescription = "View all $title",
                    tint = palette.textPrimary.copy(alpha = 0.85f),
                    modifier = Modifier.size(13.dp)
                )
            }
        }
    }
}

/**
 * Compact version of LinkCard designed for horizontal 16:9 catalog carousels.
 * Shares 100% of LinkCard's visual structure:
 * 1. Top 16:9 Cover with ShimmerBrush, smooth image reveal, and blurred ActionCircleButton overlay / ActorsActionMenu.
 * 2. Bottom 2-Row Metadata surface:
 *    - Row 1: Top-Left (Actor in accent color + multi-actor icon) | Top-Right (Studio)
 *    - Row 2: Bottom-Left (Scene Title) | Bottom-Right (Formatted Date)
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CompactCatalogLinkCard(
    scene: StashScene,
    isDirectVideoSource: Boolean,
    showLiveBadge: Boolean = false,
    isActiveCard: Boolean,
    isSaved: Boolean,
    isSaving: Boolean,
    onActivate: () -> Unit,
    onDismissActive: () -> Unit,
    onPlay: () -> Unit,
    onSave: () -> Unit,
    onActorClick: (StashPerformer?) -> Unit,
    onStudioClick: () -> Unit,
    onCardClick: (() -> Unit)? = null,
    onLongPressOverride: (() -> Unit)? = null,
    isMultiSelectMode: Boolean = false,
    isSelectedInMultiSelect: Boolean = false,
    preferCatalogueNativeAvatars: Boolean = false,
    onPeekCatalogueNativeAvatar: ((StashPerformer) -> String?)? = null,
    onResolveCatalogueNativeAvatar: (suspend (StashPerformer) -> String?)? = null,
    enableSwipeTrailerPreview: Boolean = false,
    isSwipeTrailerActive: Boolean = false,
    onStartSwipeTrailer: (() -> Unit)? = null,
    onStopSwipeTrailer: (() -> Unit)? = null,
    quickActionCatalogId: String? = null,
    quickActionCatalogTitle: String? = null,
    onRequestRemoveCatalogue: ((String) -> Unit)? = null,
    onRequestSexMexCoverRefresh: ((StashScene) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val palette = LocalVaultPalette.current
    val accent = LocalAccentColor.current
    val haptic = LocalHapticFeedback.current
    val isBetaTest = LocalBetaTestPrivacy.current

    val isSexMexCard = remember(scene.id, scene.studioId, scene.studioName, scene.studioUrl) {
        com.example.util.SexMexCoverCache.isSexMexScene(scene)
    }
    val localSexMexCoverFile = remember(scene.id, isSexMexCard, scene.coverUrl) {
        if (isSexMexCard) com.example.util.SexMexCoverCache.getCachedCoverFile(context, scene.id) else null
    }
    val primaryCoverUrl = scene.coverUrl?.trim().orEmpty()
    val fallbackCoverUrl = scene.fallbackCoverUrl?.trim().orEmpty()
    var useFallbackCover by remember(scene.id, primaryCoverUrl, fallbackCoverUrl) {
        mutableStateOf(false)
    }
    var useLocalSexMexCache by remember(scene.id, primaryCoverUrl) {
        mutableStateOf(isSexMexCard && primaryCoverUrl.isEmpty() && localSexMexCoverFile != null)
    }
    var triggeredSexMexRefreshForUrl by remember(scene.id, primaryCoverUrl) {
        mutableStateOf(false)
    }
    val coverUrl = if (useFallbackCover && fallbackCoverUrl.isNotEmpty()) {
        fallbackCoverUrl
    } else {
        primaryCoverUrl.ifEmpty { fallbackCoverUrl }
    }
    val effectiveCoverData: Any? = when {
        useLocalSexMexCache && localSexMexCoverFile != null -> localSexMexCoverFile
        coverUrl.isNotEmpty() -> coverUrl
        isSexMexCard && localSexMexCoverFile != null -> localSexMexCoverFile
        else -> null
    }
    val effectiveCoverKey = remember(effectiveCoverData, localSexMexCoverFile?.lastModified()) {
        when (effectiveCoverData) {
            is java.io.File -> "file:${effectiveCoverData.absolutePath}:${effectiveCoverData.lastModified()}"
            is String -> effectiveCoverData
            else -> ""
        }
    }
    var isImageLoaded by remember(effectiveCoverKey) { mutableStateOf(false) }
    var isImageError by remember(effectiveCoverKey) { mutableStateOf(false) }
    var wasMemoryCacheHit by remember(effectiveCoverKey) { mutableStateOf(false) }
    var isAnyActionButtonPressed by remember { mutableStateOf(false) }
    var isActorsMenuMode by remember(scene.id) { mutableStateOf(false) }

    LaunchedEffect(scene.id, isSexMexCard, primaryCoverUrl) {
        if (isSexMexCard && primaryCoverUrl.isEmpty() && onRequestSexMexCoverRefresh != null && !triggeredSexMexRefreshForUrl) {
            triggeredSexMexRefreshForUrl = true
            onRequestSexMexCoverRefresh(scene)
        }
    }

    LaunchedEffect(isActiveCard) {
        if (!isActiveCard) {
            isActorsMenuMode = false
            isAnyActionButtonPressed = false
        }
    }

    val savedActorIndex = LocalSavedActorIndex.current
    val performers = scene.femalePerformers
    val primaryActor = performers.firstOrNull()
    val useCatalogueNativeAvatarOnly = remember(preferCatalogueNativeAvatars, scene.id, scene.studioId, scene.studioName, scene.studioUrl) {
        preferCatalogueNativeAvatars && com.example.network.isPornhubOrXhamsterCatalogScene(scene)
    }

    var resolvedStashAvatars by remember(scene.id, performers, useCatalogueNativeAvatarOnly) {
        mutableStateOf<Map<String, String>>(emptyMap())
    }

    LaunchedEffect(isActiveCard, performers, savedActorIndex, useCatalogueNativeAvatarOnly) {
        if (performers.isEmpty()) return@LaunchedEffect
        if (useCatalogueNativeAvatarOnly) {
            if (isActiveCard && onResolveCatalogueNativeAvatar != null) {
                val map = mutableMapOf<String, String>()
                for (perf in performers) {
                    val peeked = onPeekCatalogueNativeAvatar?.invoke(perf)
                        ?: perf.imageUrl?.trim()?.takeIf { it.isNotEmpty() && !com.example.network.isStashDbOrJavStashAvatarUrl(it) }
                    if (!peeked.isNullOrBlank()) {
                        map[perf.name] = peeked
                    } else {
                        val fetched = onResolveCatalogueNativeAvatar.invoke(perf)
                        if (!fetched.isNullOrBlank()) {
                            map[perf.name] = fetched
                        }
                    }
                }
                if (map.isNotEmpty()) {
                    resolvedStashAvatars = map
                }
            }
            return@LaunchedEffect
        }
        if (isActiveCard) {
            val map = mutableMapOf<String, String>()
            for (perf in performers) {
                val savedEntity = savedActorIndex.find(id = perf.id, name = perf.name)
                if (!savedEntity?.imageUrl.isNullOrBlank()) continue
                val rawImg = perf.imageUrl?.trim().orEmpty()
                if (rawImg.isEmpty() || rawImg.contains("sexmex", ignoreCase = true)) {
                    val stashImg = StashDbApiService.resolvePerformerAvatarFromStashDb(perf.name)
                    if (!stashImg.isNullOrBlank()) {
                        map[perf.name] = stashImg
                    }
                }
            }
            if (map.isNotEmpty()) {
                resolvedStashAvatars = map
            }
        }
    }

    val preparedActors = remember(performers, resolvedStashAvatars, savedActorIndex, useCatalogueNativeAvatarOnly) {
        performers.mapIndexed { idx, perf ->
            if (useCatalogueNativeAvatarOnly) {
                val nativeUrl = resolvedStashAvatars[perf.name]
                    ?: onPeekCatalogueNativeAvatar?.invoke(perf)
                    ?: perf.imageUrl?.trim()?.takeIf { it.isNotEmpty() && !com.example.network.isStashDbOrJavStashAvatarUrl(it) }
                    ?: ""
                PreparedCardActor(
                    realId = "$idx:${perf.id}",
                    name = perf.name,
                    img = nativeUrl,
                    zoom = com.example.data.util.ActorPhotoFraming.DEFAULT_ZOOM,
                    biasX = 0f,
                    biasY = -1f
                )
            } else {
                val savedEntity = savedActorIndex.find(id = perf.id, name = perf.name)
                val rawImg = perf.imageUrl?.trim().orEmpty()
                val cleanApiImg = if (rawImg.contains("sexmex", ignoreCase = true)) {
                    resolvedStashAvatars[perf.name].orEmpty()
                } else {
                    rawImg.ifEmpty { resolvedStashAvatars[perf.name].orEmpty() }
                }
                val framing = com.example.data.util.ActorPhotoFraming.resolveFraming(
                    savedActor = savedEntity,
                    fallbackImageUrl = cleanApiImg
                )
                PreparedCardActor(
                    realId = "$idx:${perf.id}",
                    name = savedEntity?.name?.takeIf { it.isNotBlank() } ?: perf.name,
                    img = framing.imageUrl,
                    zoom = framing.zoom,
                    biasX = framing.biasX,
                    biasY = framing.biasY
                )
            }
        }
    }

    val displayDate = remember(scene.date) {
        val raw = scene.date?.trim().orEmpty()
        if (raw.isEmpty()) {
            ""
        } else {
            val millis = StashDbApiService.parseDateToMillis(raw)
            formatDisplayDate(millis).ifBlank { raw }
        }
    }
    val isUpcoming = remember(scene.date) {
        com.example.data.util.SceneReleasePolicy.isUpcomingScene(scene)
    }

    val menuProgress by animateFloatAsState(
        targetValue = if (isActiveCard) 1f else 0f,
        animationSpec = if (isActiveCard) {
            tween(durationMillis = 360, easing = CubicBezierEasing(0.16f, 1.0f, 0.3f, 1.0f))
        } else {
            tween(durationMillis = 220, easing = FastOutLinearInEasing)
        },
        label = "compact_link_card_menu_progress"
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
        label = "compact_link_card_zoom"
    )

    val coverReveal = com.example.ui.components.rememberSceneCoverRevealState(
        isImageLoaded = isImageLoaded,
        isImageError = isImageError,
        wasMemoryCacheHit = wasMemoryCacheHit,
        label = "compact_link_card_reveal"
    )

    val edgeEffectEnabled = LocalCardEdgeEffectEnabled.current

    val cardAspectRatio = if (scene.isJavStash) {
        StashDbApiService.JAVSTASH_COVER_ASPECT_RATIO
    } else {
        16f / 9f
    }
    val cardShape = remember { RoundedCornerShape(10.dp) }

    val displayTitle = remember(scene.isJavStash, scene.code, scene.title) {
        if (scene.isJavStash) {
            StashDbApiService.extractJavCode(scene.code, scene.title)
                ?.takeIf { it.isNotBlank() }
                ?: scene.title
        } else {
            scene.title
        }
    }
    val firstActorName = primaryActor?.name?.trim().orEmpty()
    val actorText = firstActorName.ifEmpty { scene.studioName.orEmpty() }

    val landscapeLogoState = LocalLandscapeLogoState.current
    val rawStudioName = remember(scene.studioName, scene.parentStudioName, scene.studioId, scene.id) {
        scene.studioName?.trim().orEmpty()
            .ifEmpty { scene.parentStudioName?.trim().orEmpty() }
            .ifEmpty {
                if (scene.studioId.equals("sexmex", ignoreCase = true) || scene.id.contains("sexmex", ignoreCase = true)) {
                    "SexMex"
                } else {
                    ""
                }
            }
    }
    val studioKey = remember(rawStudioName) {
        com.example.data.local.entity.normalizeStudioConfigKey(rawStudioName)
    }
    val parentKey = remember(scene.parentStudioName) {
        com.example.data.local.entity.normalizeStudioConfigKey(scene.parentStudioName.orEmpty())
    }
    val isParentCustomized = remember(landscapeLogoState.configs, studioKey, parentKey) {
        !landscapeLogoState.configs.containsKey(studioKey) &&
            parentKey.isNotEmpty() &&
            landscapeLogoState.configs.containsKey(parentKey)
    }
    val logoConfig = remember(landscapeLogoState.configs, studioKey, parentKey) {
        landscapeLogoState.configs[studioKey]
            ?: landscapeLogoState.configs[parentKey]
            ?: com.example.data.local.entity.defaultStudioLogoConfigFor(studioKey)
    }

    val immediateLogoUrl = remember(
        scene.studioLogo,
        scene.studioId,
        landscapeLogoState.studioLogosByName,
        studioKey,
        parentKey,
        rawStudioName,
        isParentCustomized
    ) {
        val isPornhubCard = rawStudioName.equals("PornHub", ignoreCase = true) ||
            scene.studioId.equals("pornhub", ignoreCase = true)
        val isXhamsterCard = rawStudioName.equals("xHamster", ignoreCase = true) ||
            scene.studioId.equals("xhamster", ignoreCase = true)
        val directFallbackLogo = when {
            isPornhubCard -> com.example.network.PornhubScraper.PORNHUB_LANDSCAPE_LOGO_URL
            isXhamsterCard -> com.example.network.XhamsterCatalogScraper.XHAMSTER_LOGO_URL
            else -> null
        }
        if (isParentCustomized) {
            landscapeLogoState.studioLogosByName[parentKey]
                ?: StashDbApiService.getCachedStudioLogo(scene.parentStudioName.orEmpty())
                ?: scene.studioLogo?.trim()?.takeIf { it.isNotEmpty() }
                ?: landscapeLogoState.studioLogosByName[studioKey]
                ?: StashDbApiService.getCachedStudioLogo(rawStudioName)
                ?: directFallbackLogo
        } else {
            scene.studioLogo?.trim()?.takeIf { it.isNotEmpty() }
                ?: landscapeLogoState.studioLogosByName[studioKey]
                ?: landscapeLogoState.studioLogosByName[parentKey]
                ?: StashDbApiService.getCachedStudioLogo(rawStudioName)
                ?: directFallbackLogo
        }
    }
    var fetchedStudioLogoUrl by remember(rawStudioName, immediateLogoUrl) {
        mutableStateOf<String?>(null)
    }

    val canOpenQuickActions = landscapeLogoState.onRequestSceneCardActions != null ||
        (rawStudioName.isNotBlank() && landscapeLogoState.onRequestEditStudioLandscapeLogo != null)
    val triggerStudioLogoLongPress: () -> Unit = {
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        if (isActiveCard) {
            isActorsMenuMode = false
            onDismissActive()
        }
        val targetStudioName = if (isParentCustomized && !scene.parentStudioName.isNullOrBlank()) {
            scene.parentStudioName.trim()
        } else {
            rawStudioName
        }
        val logoForEdit = immediateLogoUrl
            ?: StashDbApiService.getCachedStudioLogo(targetStudioName)
            ?: fetchedStudioLogoUrl
        val actionsCallback = landscapeLogoState.onRequestSceneCardActions
        if (actionsCallback != null) {
            actionsCallback.invoke(
                SceneCardQuickActionRequest(
                    scene = scene,
                    studioId = scene.studioId,
                    studioName = rawStudioName,
                    logoStudioName = targetStudioName,
                    logoUrl = logoForEdit,
                    coverUrl = coverUrl.ifBlank { null },
                    isJavStash = scene.isJavStash,
                    cardAspectRatio = cardAspectRatio,
                    catalogId = quickActionCatalogId,
                    catalogTitle = quickActionCatalogTitle,
                    onRequestRemoveCatalogue = onRequestRemoveCatalogue
                )
            )
        } else if (targetStudioName.isNotBlank()) {
            landscapeLogoState.onRequestEditStudioLandscapeLogo?.invoke(
                targetStudioName,
                logoForEdit,
                coverUrl.ifBlank { null },
                scene.isJavStash,
                cardAspectRatio
            )
        }
    }

    val effectiveLongClick: (() -> Unit)? = when {
        isMultiSelectMode -> null
        onLongPressOverride != null -> {
            {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                onLongPressOverride()
            }
        }
        canOpenQuickActions -> triggerStudioLogoLongPress
        else -> null
    }

    Column(
        modifier = modifier.testTag("catalog_link_card_${scene.id}")
    ) {
        // 1. Cover Box (16:9 for StashDB, 545:366 for JAVStash.org)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(cardAspectRatio)
                .clip(cardShape)
                .background(palette.cardBg)
                .then(
                    if (isMultiSelectMode && isSelectedInMultiSelect) {
                        Modifier.border(2.2.dp, accent, cardShape)
                    } else {
                        Modifier.cardEdgeEffect(enabled = edgeEffectEnabled, cornerRadiusDp = 10f)
                    }
                )
                .then(
                    if (enableSwipeTrailerPreview && !isMultiSelectMode) {
                        val currentIsSwipeTrailerActive by rememberUpdatedState(isSwipeTrailerActive)
                        val currentIsActiveCard by rememberUpdatedState(isActiveCard)
                        val currentOnStartSwipeTrailer by rememberUpdatedState(onStartSwipeTrailer)
                        val currentOnStopSwipeTrailer by rememberUpdatedState(onStopSwipeTrailer)
                        val currentOnDismissActive by rememberUpdatedState(onDismissActive)
                        Modifier.pointerInput(scene.id, enableSwipeTrailerPreview) {
                            val startThresholdPx = 28.dp.toPx()
                            val stopThresholdPx = -24.dp.toPx()
                            var totalDragX = 0f
                            var gestureTriggered = false
                            detectHorizontalDragGestures(
                                onDragStart = {
                                    totalDragX = 0f
                                    gestureTriggered = false
                                },
                                onHorizontalDrag = { change, dragAmount ->
                                    totalDragX += dragAmount
                                    if (!gestureTriggered) {
                                        if (totalDragX >= startThresholdPx) {
                                            gestureTriggered = true
                                            change.consume()
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            if (currentIsActiveCard) {
                                                isActorsMenuMode = false
                                                currentOnDismissActive()
                                            }
                                            currentOnStartSwipeTrailer?.invoke()
                                        } else if (currentIsSwipeTrailerActive && totalDragX <= stopThresholdPx) {
                                            gestureTriggered = true
                                            change.consume()
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            currentOnStopSwipeTrailer?.invoke()
                                        }
                                    } else {
                                        change.consume()
                                    }
                                }
                            )
                        }
                    } else {
                        Modifier
                    }
                )
                .combinedClickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        if (isMultiSelectMode) {
                            onCardClick?.invoke()
                        } else if (isActiveCard) {
                            isActorsMenuMode = false
                            onDismissActive()
                        } else if (onCardClick != null) {
                            if (isSwipeTrailerActive) {
                                onStopSwipeTrailer?.invoke()
                            }
                            onCardClick()
                        } else {
                            if (isSwipeTrailerActive) {
                                onStopSwipeTrailer?.invoke()
                            }
                            isActorsMenuMode = false
                            onActivate()
                        }
                    },
                    onLongClick = effectiveLongClick
                )
        ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                transformOrigin = TransformOrigin.Center
                                scaleX = coverZoomScale
                                scaleY = coverZoomScale
                            }
                    ) {
                        if (coverReveal.alpha < 0.99f && effectiveCoverData != null && !isImageError) {
                            val shimmerBrush = ShimmerBrush(targetValue = 900f)
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .graphicsLayer { alpha = (1f - coverReveal.alpha).coerceIn(0f, 1f) }
                                    .background(palette.cardBg)
                                    .background(shimmerBrush)
                            )
                        }

                        if (effectiveCoverData != null && !isImageError) {
                            val coverImageRequest = remember(context, effectiveCoverKey, scene.isJavStash) {
                                ImageRequest.Builder(context)
                                    .data(effectiveCoverData)
                                    .crossfade(false)
                                    .size(960, if (scene.isJavStash) 645 else 540)
                                    .precision(coil.size.Precision.INEXACT)
                                    .allowHardware(true)
                                    .memoryCacheKey(effectiveCoverKey)
                                    .diskCacheKey(effectiveCoverKey)
                                    .build()
                            }
                            AsyncImage(
                                model = coverImageRequest,
                                contentDescription = scene.title,
                                contentScale = ContentScale.Crop,
                                onSuccess = { state ->
                                    if (state.result.dataSource == coil.decode.DataSource.MEMORY_CACHE) {
                                        wasMemoryCacheHit = true
                                    }
                                    isImageLoaded = true
                                    isImageError = false
                                },
                                onError = {
                                    if (!useFallbackCover &&
                                        fallbackCoverUrl.isNotEmpty() &&
                                        fallbackCoverUrl != coverUrl
                                    ) {
                                        useFallbackCover = true
                                        isImageLoaded = false
                                        isImageError = false
                                    } else if (isSexMexCard && !useLocalSexMexCache && localSexMexCoverFile != null) {
                                        useLocalSexMexCache = true
                                        isImageLoaded = false
                                        isImageError = false
                                        if (!triggeredSexMexRefreshForUrl) {
                                            triggeredSexMexRefreshForUrl = true
                                            onRequestSexMexCoverRefresh?.invoke(scene)
                                        }
                                    } else {
                                        if (isSexMexCard && !triggeredSexMexRefreshForUrl) {
                                            triggeredSexMexRefreshForUrl = true
                                            onRequestSexMexCoverRefresh?.invoke(scene)
                                        }
                                        isImageLoaded = true
                                        isImageError = true
                                    }
                                },
                                modifier = Modifier
                                    .fillMaxSize()
                                    .graphicsLayer {
                                        alpha = coverReveal.alpha
                                        scaleX = coverReveal.scale
                                        scaleY = coverReveal.scale
                                        transformOrigin = TransformOrigin.Center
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
                                    modifier = Modifier.size(36.dp)
                                )
                            }
                        }
                    }

                    // Swipe Left-to-Right Inline Muted Trailer Preview Layer
                    if (isSwipeTrailerActive) {
                        CardSwipeMutedTrailerPreview(
                            scene = scene,
                            onStopAndPurge = { onStopSwipeTrailer?.invoke() }
                        )
                    }

                    // Thumbnail Badges (native TopStart position)
                    if (showLiveBadge) {
                        val badgeCoverReadyAlpha = if (coverUrl.isEmpty() || isImageError) 1f else coverReveal.alpha
                        val badgeAlpha = (1f - menuProgress).coerceIn(0f, 1f) * badgeCoverReadyAlpha
                        Row(
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(8.dp)
                                .graphicsLayer { alpha = badgeAlpha },
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(Color(0xFFE50914))
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = "LIVE",
                                    color = Color.White,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    letterSpacing = 0.5.sp
                                )
                            }
                        }
                    }

                    // Studio Logo on Landscape Card (when enabled in Catalogues Management)
                    if (landscapeLogoState.enabled && logoConfig.enabled) {
                        LaunchedEffect(rawStudioName, scene.studioId, immediateLogoUrl, isParentCustomized) {
                            val isDirectPlatformCard = rawStudioName.equals("PornHub", ignoreCase = true) ||
                                scene.studioId.equals("pornhub", ignoreCase = true) ||
                                rawStudioName.equals("xHamster", ignoreCase = true) ||
                                scene.studioId.equals("xhamster", ignoreCase = true)
                            if (!isDirectPlatformCard && immediateLogoUrl.isNullOrBlank() && rawStudioName.isNotBlank()) {
                                val lookupName = if (isParentCustomized && !scene.parentStudioName.isNullOrBlank()) {
                                    scene.parentStudioName
                                } else {
                                    rawStudioName
                                }
                                fetchedStudioLogoUrl = StashDbApiService.resolveStudioLogoFromStashDb(
                                    studioName = lookupName,
                                    apiKey = if (scene.isJavStash) landscapeLogoState.javstashApiKey else landscapeLogoState.stashDbApiKey,
                                    isJavStash = scene.isJavStash
                                )
                            }
                        }

                        val effectiveLogoUrl = immediateLogoUrl ?: fetchedStudioLogoUrl
                        val fallbackRes = if (effectiveLogoUrl.isNullOrBlank() && rawStudioName.equals("SexMex", ignoreCase = true)) {
                            R.drawable.ic_sexmex
                        } else {
                            null
                        }
                        val coverReadyAlpha = if (coverUrl.isEmpty() || isImageError) 1f else coverReveal.alpha

                        LandscapeCardStudioLogoBadge(
                            studioLogoUrl = effectiveLogoUrl,
                            fallbackDrawableRes = fallbackRes,
                            studioName = rawStudioName,
                            config = logoConfig,
                            alphaMultiplier = (1f - menuProgress).coerceIn(0f, 1f) * coverReadyAlpha,
                            modifier = Modifier.fillMaxSize()
                        )
                    }

                    // LinkCard Action Menu Scrim & Buttons Layer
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
                                    .padding(horizontal = 6.dp, vertical = 4.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                if (isActorsMenuMode) {
                                    ActorsActionMenu(
                                        actors = preparedActors,
                                        onActorClick = { rawId ->
                                            val idx = rawId.substringBefore(':').toIntOrNull() ?: 0
                                            val perf = performers.getOrNull(idx) ?: primaryActor
                                            isActorsMenuMode = false
                                            onDismissActive()
                                            onActorClick(perf)
                                        }
                                    )
                                } else {
                                    val totalButtons = 3
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .horizontalScroll(rememberScrollState())
                                            .padding(horizontal = 6.dp, vertical = 2.dp),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        // 1. Play / Magnet
                                        ActionCircleButton(
                                            label = if (isDirectVideoSource) "Play" else "Magnet",
                                            color = if (isDirectVideoSource) BtnColors.Url else BtnColors.Magnet,
                                            iconVector = appIcon(
                                                role = if (isDirectVideoSource) AppIconRole.PLAY else AppIconRole.MAGNET
                                            ),
                                            onClick = onPlay,
                                            modifier = Modifier.staggeredActionEntrance(menuProgress, 0, totalButtons)
                                        )

                                        // 2. Save to Goony / Vault
                                        ActionCircleButton(
                                            label = when {
                                                isSaving -> "Saving"
                                                isSaved -> "Saved"
                                                else -> "Save"
                                            },
                                            color = if (isSaved) BtnColors.Edit else BtnColors.Save,
                                            iconVector = appIcon(AppIconRole.BOOKMARK, isActive = isSaved),
                                            enabled = !isSaving,
                                            onClick = onSave,
                                            modifier = Modifier.staggeredActionEntrance(menuProgress, 1, totalButtons)
                                        )

                                        // 3. Actor / Creator
                                        ActionCircleButton(
                                            label = "Actor",
                                            color = BtnColors.Hd,
                                            iconVector = appIcon(AppIconRole.ACTOR),
                                            enabled = primaryActor != null || isDirectVideoSource,
                                            onClick = { onActorClick(primaryActor) },
                                            modifier = Modifier.staggeredActionEntrance(menuProgress, 2, totalButtons)
                                        )
                                    }
                                }
                            }
                        }
                    }
                    if (isMultiSelectMode) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    if (isSelectedInMultiSelect) accent.copy(alpha = 0.16f)
                                    else Color.Black.copy(alpha = 0.12f)
                                )
                        )
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(7.dp)
                                .size(24.dp)
                                .clip(CircleShape)
                                .background(
                                    if (isSelectedInMultiSelect) accent else Color.Black.copy(alpha = 0.50f)
                                )
                                .border(
                                    width = if (isSelectedInMultiSelect) 0.dp else 1.5.dp,
                                    color = if (isSelectedInMultiSelect) Color.Transparent else Color.White.copy(alpha = 0.85f),
                                    shape = CircleShape
                                )
                                .testTag("saved_card_select_badge_${scene.id}"),
                            contentAlignment = Alignment.Center
                        ) {
                            if (isSelectedInMultiSelect) {
                                Icon(
                                    imageVector = appIcon(AppIconRole.CHECK, isActive = true),
                                    contentDescription = "Selected",
                                    tint = Color.White,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                    }
        }

            Spacer(modifier = Modifier.height(7.dp))

            // Line 1: Title
            Text(
                text = displayTitle,
                color = palette.textPrimary,
                fontSize = 14.sp,
                lineHeight = 19.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 19.dp)
                    .combinedClickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {
                            if (onCardClick != null) {
                                onCardClick()
                            } else {
                                onPlay()
                            }
                        },
                        onLongClick = effectiveLongClick
                    )
            )

            Spacer(modifier = Modifier.height(3.dp))

            // Line 2: Actor & Date Row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = actorText,
                    color = palette.textSecondary,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .clickable(enabled = primaryActor != null || !scene.studioName.isNullOrBlank()) {
                            if (primaryActor != null) {
                                onActorClick(primaryActor)
                            } else {
                                onStudioClick()
                            }
                        }
                )

                if (displayDate.isNotBlank()) {
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = displayDate,
                        color = if (isUpcoming) accent else palette.textMuted,
                        fontSize = 11.5.sp,
                        lineHeight = 16.sp,
                        fontWeight = if (isUpcoming) FontWeight.SemiBold else FontWeight.Normal,
                        maxLines = 1
                    )
                }
            }
    }
}

@Composable
fun CompactCatalogLinkCardSkeleton(
    modifier: Modifier = Modifier,
    isJavStash: Boolean = false,
    shimmerBrush: Brush? = null,
    cardIndex: Int = 0,
    showStudioBadgeHint: Boolean = true,
    showDurationHint: Boolean = true
) {
    AdvancedCatalogLinkCardSkeleton(
        modifier = modifier,
        isJavStash = isJavStash,
        cardIndex = cardIndex,
        showStudioBadgeHint = showStudioBadgeHint,
        showDurationHint = showDurationHint,
        shimmerBrush = shimmerBrush
    )
}

@Composable
fun LandscapeCardStudioLogoBadge(
    studioLogoUrl: String?,
    fallbackDrawableRes: Int? = null,
    studioName: String?,
    config: com.example.data.local.entity.StudioLogoConfig,
    alphaMultiplier: Float = 1f,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val cleanUrl = studioLogoUrl?.trim().orEmpty()

    val asyncPainter = coil.compose.rememberAsyncImagePainter(
        model = remember(context, cleanUrl) {
            ImageRequest.Builder(context)
                .data(cleanUrl.ifEmpty { null })
                .crossfade(false)
                .size(512, 256)
                .precision(coil.size.Precision.INEXACT)
                .allowHardware(true)
                .memoryCacheKey("studio_logo_$cleanUrl")
                .diskCacheKey("studio_logo_$cleanUrl")
                .build()
        }
    )

    val painterState = asyncPainter.state
    val isAsyncSuccess = cleanUrl.isNotEmpty() && painterState is coil.compose.AsyncImagePainter.State.Success
    val isAsyncError = cleanUrl.isNotEmpty() && painterState is coil.compose.AsyncImagePainter.State.Error

    val fallbackPainter = if (fallbackDrawableRes != null) painterResource(id = fallbackDrawableRes) else null
    val useFallback = (cleanUrl.isEmpty() || isAsyncError) && fallbackPainter != null
    val activePainter = when {
        isAsyncSuccess -> asyncPainter
        useFallback -> fallbackPainter
        else -> null
    }

    val isReadyToShow = activePainter != null && config.enabled

    // Track whether the logo was already ready in memory on initial composition so scrolling doesn't re-trigger zoom animations
    val wasReadyInitially = remember(cleanUrl, fallbackDrawableRes) { isReadyToShow }
    val revealProgress by animateFloatAsState(
        targetValue = if (isReadyToShow) 1f else 0f,
        animationSpec = if (wasReadyInitially) {
            androidx.compose.animation.core.snap()
        } else {
            tween(
                durationMillis = 260,
                easing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
            )
        },
        label = "studio_logo_reveal_progress"
    )

    val effectiveAlpha = (alphaMultiplier * revealProgress).coerceIn(0f, 1f)
    if (!isReadyToShow && effectiveAlpha <= 0.001f) return

    val clampedX = config.xPos.coerceIn(0f, 1f)
    val clampedY = config.yPos.coerceIn(0f, 1f)

    val cornerTransformOrigin = remember(clampedX, clampedY) {
        androidx.compose.ui.graphics.TransformOrigin(clampedX, clampedY)
    }

    val clampedScale = config.scale.coerceIn(0.01f, 1.6f)
    val clampedShadowIntensity = config.shadowIntensity.coerceIn(0f, 1f)

    val intrinsic = when {
        painterState is coil.compose.AsyncImagePainter.State.Success -> painterState.painter.intrinsicSize
        useFallback -> fallbackPainter?.intrinsicSize ?: androidx.compose.ui.geometry.Size.Unspecified
        else -> androidx.compose.ui.geometry.Size.Unspecified
    }
    val effectiveAspectRatio = if (intrinsic != androidx.compose.ui.geometry.Size.Unspecified && intrinsic.width > 0f && intrinsic.height > 0f) {
        (intrinsic.width / intrinsic.height).coerceIn(0.4f, 10.0f)
    } else {
        2.5f
    }

    val haloPassAlpha = (0.38f * clampedShadowIntensity).coerceIn(0.05f, 0.48f)
    val haloColorFilter = remember(haloPassAlpha) {
        androidx.compose.ui.graphics.ColorFilter.tint(
            color = Color.Black.copy(alpha = haloPassAlpha),
            blendMode = androidx.compose.ui.graphics.BlendMode.SrcIn
        )
    }

    val contactAlpha = (0.80f * clampedShadowIntensity).coerceIn(0.06f, 0.92f)
    val contactColorFilter = remember(contactAlpha) {
        androidx.compose.ui.graphics.ColorFilter.tint(
            color = Color.Black.copy(alpha = contactAlpha),
            blendMode = androidx.compose.ui.graphics.BlendMode.SrcIn
        )
    }

    Box(
        modifier = modifier.clipToBounds()
    ) {
        Box(
            modifier = Modifier
                .layout { measurable, constraints ->
                    val cardW = constraints.maxWidth.toFloat()
                    val cardH = constraints.maxHeight.toFloat()
                    val padH = cardW * 0.032f
                    val padV = cardH * 0.038f
                    val minInnerPx = 10.dp.toPx()
                    val innerW = (cardW - padH * 2f).coerceAtLeast(minInnerPx)
                    val innerH = (cardH - padV * 2f).coerceAtLeast(minInnerPx)

                    val maxAllowedW = innerW * 0.70f
                    val maxAllowedH = innerH * 0.55f
                    val minTargetPx = 2.dp.toPx()
                    val targetMaxW = (innerW * 0.32f * clampedScale).coerceIn(minTargetPx, maxAllowedW)
                    val targetMaxH = (innerH * 0.25f * clampedScale).coerceIn(minTargetPx, maxAllowedH)
                    val minFittedPx = 1.dp.toPx()

                    val fittedW: Float
                    val fittedH: Float
                    if (targetMaxW / effectiveAspectRatio <= targetMaxH) {
                        fittedW = targetMaxW
                        fittedH = (targetMaxW / effectiveAspectRatio).coerceAtLeast(minFittedPx)
                    } else {
                        fittedH = targetMaxH
                        fittedW = (targetMaxH * effectiveAspectRatio).coerceAtLeast(minFittedPx)
                    }

                    val wInt = fittedW.toInt().coerceAtLeast(1)
                    val hInt = fittedH.toInt().coerceAtLeast(1)
                    val placeable = measurable.measure(androidx.compose.ui.unit.Constraints.fixed(wInt, hInt))
                    val x = (padH + (innerW - wInt) * clampedX).toInt()
                    val y = (padV + (innerH - hInt) * clampedY).toInt()
                    layout(constraints.maxWidth, constraints.maxHeight) {
                        placeable.placeRelative(x, y)
                    }
                }
                .graphicsLayer {
                    val entranceScale = if (wasReadyInitially) 1f else (0.94f + (0.06f * revealProgress))
                    alpha = effectiveAlpha
                    scaleX = entranceScale
                    scaleY = entranceScale
                    transformOrigin = cornerTransformOrigin
                    compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen
                },
            contentAlignment = Alignment.Center
        ) {
            if (activePainter != null) {
                if (clampedShadowIntensity > 0.01f) {
                    // 1. Blurred PNG Silhouette Halo (4-pass instead of 8-pass, zero BoxWithConstraints subcomposition)
                    androidx.compose.foundation.Canvas(
                        modifier = Modifier
                            .layout { measurable, constraints ->
                                val fittedHeightDp = constraints.maxHeight.toDp().value
                                val sizeScaleFactor = (fittedHeightDp / 26f).coerceIn(0.10f, 1.35f)
                                val spreadDp = ((0.7f + (2.0f * clampedShadowIntensity)) * sizeScaleFactor).dp
                                val blurRadiusDp = ((2.0f + (6.5f * clampedShadowIntensity)) * sizeScaleFactor).dp
                                val shadowBleedPx = (blurRadiusDp + spreadDp + 4.dp).coerceAtLeast(4.dp).roundToPx()
                                val totalW = (constraints.maxWidth + shadowBleedPx * 2).coerceAtLeast(1)
                                val totalH = (constraints.maxHeight + shadowBleedPx * 2).coerceAtLeast(1)
                                val placeable = measurable.measure(androidx.compose.ui.unit.Constraints.fixed(totalW, totalH))
                                layout(constraints.maxWidth, constraints.maxHeight) {
                                    placeable.place(-shadowBleedPx, -shadowBleedPx)
                                }
                            }
                            .graphicsLayer {
                                // Estimate sizeScaleFactor from canvas height minus bleed
                                val approxScale = ((size.height / density) / 36f).coerceIn(0.10f, 1.35f)
                                val blurPx = (((2.0f + (6.5f * clampedShadowIntensity)) * approxScale) * density).coerceAtLeast(0.8f)
                                renderEffect = androidx.compose.ui.graphics.BlurEffect(
                                    radiusX = blurPx,
                                    radiusY = blurPx,
                                    edgeTreatment = androidx.compose.ui.graphics.TileMode.Decal
                                )
                            }
                    ) {
                        // Compute exact logoW / logoH from canvas size
                        // Note: bleedPx matches layout calculation
                        val approxScale = ((size.height / density) / 36f).coerceIn(0.10f, 1.35f)
                        val spreadDp = ((0.7f + (2.0f * clampedShadowIntensity)) * approxScale).dp
                        val blurRadiusDp = ((2.0f + (6.5f * clampedShadowIntensity)) * approxScale).dp
                        val bleedPx = (blurRadiusDp + spreadDp + 4.dp).coerceAtLeast(4.dp).roundToPx().toFloat()
                        val logoW = (size.width - bleedPx * 2f).coerceAtLeast(1f)
                        val logoH = (size.height - bleedPx * 2f).coerceAtLeast(1f)
                        val dgPx = spreadDp.toPx() * 0.82f

                        val pIntrinsic = activePainter.intrinsicSize
                        val (drawW, drawH) = if (pIntrinsic != androidx.compose.ui.geometry.Size.Unspecified && pIntrinsic.width > 0f && pIntrinsic.height > 0f) {
                            val srcRatio = pIntrinsic.width / pIntrinsic.height
                            if (logoW / srcRatio <= logoH) {
                                logoW to (logoW / srcRatio)
                            } else {
                                (logoH * srcRatio) to logoH
                            }
                        } else {
                            logoW to logoH
                        }
                        val baseLeft = bleedPx + (logoW - drawW) / 2f
                        val baseTop = bleedPx + (logoH - drawH) / 2f
                        val drawSize = androidx.compose.ui.geometry.Size(drawW, drawH)

                        val offsets = arrayOf(
                            -dgPx to -dgPx,
                            dgPx to -dgPx,
                            -dgPx to dgPx,
                            dgPx to dgPx
                        )
                        for ((dx, dy) in offsets) {
                            drawContext.canvas.save()
                            drawContext.canvas.translate(baseLeft + dx, baseTop + dy)
                            with(activePainter) {
                                draw(size = drawSize, alpha = 1f, colorFilter = haloColorFilter)
                            }
                            drawContext.canvas.restore()
                        }
                    }
                }

                // 2. Contact Drop Shadow + Foreground Crisp Original PNG Logo in a single Canvas pass
                androidx.compose.foundation.Canvas(
                    modifier = Modifier.fillMaxSize()
                ) {
                    val logoW = size.width
                    val logoH = size.height
                    val pIntrinsic = activePainter.intrinsicSize
                    val (drawW, drawH) = if (pIntrinsic != androidx.compose.ui.geometry.Size.Unspecified && pIntrinsic.width > 0f && pIntrinsic.height > 0f) {
                        val srcRatio = pIntrinsic.width / pIntrinsic.height
                        if (logoW / srcRatio <= logoH) {
                            logoW to (logoW / srcRatio)
                        } else {
                            (logoH * srcRatio) to logoH
                        }
                    } else {
                        logoW to logoH
                    }
                    val baseLeft = (logoW - drawW) / 2f
                    val baseTop = (logoH - drawH) / 2f
                    val drawSize = androidx.compose.ui.geometry.Size(drawW, drawH)

                    if (clampedShadowIntensity > 0.01f) {
                        val sizeScaleFactor = ((logoH / density) / 26f).coerceIn(0.10f, 1.35f)
                        val dropOffsetYPx = ((0.6f + (1.4f * clampedShadowIntensity)) * sizeScaleFactor).dp.toPx()
                        drawContext.canvas.save()
                        drawContext.canvas.translate(baseLeft, baseTop + dropOffsetYPx)
                        with(activePainter) {
                            draw(size = drawSize, alpha = 1f, colorFilter = contactColorFilter)
                        }
                        drawContext.canvas.restore()
                    }

                    drawContext.canvas.save()
                    drawContext.canvas.translate(baseLeft, baseTop)
                    with(activePainter) {
                        draw(size = drawSize, alpha = 1f)
                    }
                    drawContext.canvas.restore()
                }
            }
        }
    }
}

