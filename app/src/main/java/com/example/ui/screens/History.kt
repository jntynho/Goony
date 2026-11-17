package com.example.ui.screens

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.network.StashDbApiService
import com.example.network.SubtitleCatScraper
import com.example.ui.MainViewModel
import com.example.ui.ScreenState
import com.example.ui.components.AppTophead
import com.example.ui.components.NavIconType
import com.example.ui.theme.LocalAccentColor
import com.example.ui.theme.LocalVaultPalette
import com.example.ui.theme.icons.AppIconRole
import com.example.ui.theme.icons.appIcon

private val HistoryModeTransitionEasing = CubicBezierEasing(0.22f, 1.0f, 0.36f, 1.0f)

enum class HistorySceneSortOption(
    val displayName: String,
    val subtitle: String,
    val iconRole: AppIconRole
) {
    RECENTLY_WATCHED("Recently Watched", "Most recently played scenes first", AppIconRole.HISTORY),
    JAV_ONLY("Jav Only", "Show only watched JAV scenes", AppIconRole.SUBTITLE_CAT),
    PORNHUB_ONLY("PornHub Only", "Show only watched PornHub videos", AppIconRole.VIDEOCAM),
    RELEASE_DATE_NEWEST("Release Date (Newest)", "Newest release date first", AppIconRole.CALENDAR),
    RELEASE_DATE_OLDEST("Release Date (Oldest)", "Oldest release date first", AppIconRole.CALENDAR),
    TITLE_AZ("Title (A - Z)", "Alphabetical order from A to Z", AppIconRole.SORT),
    TITLE_ZA("Title (Z - A)", "Alphabetical order from Z to A", AppIconRole.SORT),
    DURATION("Duration", "Longest scene duration first", AppIconRole.MOVIE)
}

/**
 * Dedicated Watch History screen navigated from the History icon in the Home top bar or Navigation Drawer.
 * Automatically records scenes only when video playback starts, across StashDB, JAVStash, SexMex, PornHub, and manual links.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryScreen(
    viewModel: MainViewModel,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalVaultPalette.current
    val accent = LocalAccentColor.current
    val focusManager = LocalFocusManager.current
    val context = LocalContext.current

    val historyScenes by viewModel.historyScenes.collectAsStateWithLifecycle()
    val savedCatalogScenes by viewModel.savedCatalogScenes.collectAsStateWithLifecycle()
    val allLinks by viewModel.allLinks.collectAsStateWithLifecycle()
    val savingSceneIds by viewModel.savingHomeSceneIds.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()

    val savedSceneKeys = remember(allLinks, savedCatalogScenes) {
        com.example.data.util.SceneSavePolicy.buildSavedSceneKeys(
            links = allLinks,
            savedCatalogScenes = savedCatalogScenes
        )
    }

    var searchQuery by rememberSaveable { mutableStateOf("") }
    var isSearchExpanded by rememberSaveable { mutableStateOf(false) }
    var currentSort by rememberSaveable { mutableStateOf(HistorySceneSortOption.RECENTLY_WATCHED) }
    var showSortSheet by remember { mutableStateOf(false) }
    var showClearConfirmDialog by remember { mutableStateOf(false) }
    var activeOverlayCardId by remember { mutableStateOf<String?>(null) }

    val scrollKey = "history_scenes_grid"
    val initialScroll = remember { viewModel.getScrollPosition(scrollKey) }
    val gridState = rememberLazyGridState(
        initialFirstVisibleItemIndex = initialScroll.first,
        initialFirstVisibleItemScrollOffset = initialScroll.second
    )

    BackHandler {
        when {
            showSortSheet -> showSortSheet = false
            showClearConfirmDialog -> showClearConfirmDialog = false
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

    LaunchedEffect(gridState.isScrollInProgress) {
        if (gridState.isScrollInProgress) {
            focusManager.clearFocus()
        }
    }

    LaunchedEffect(gridState, searchQuery) {
        snapshotFlow { gridState.firstVisibleItemIndex to gridState.firstVisibleItemScrollOffset }
            .collect { (index, offset) ->
                if (searchQuery.isBlank()) {
                    viewModel.saveScrollPosition(scrollKey, index, offset)
                }
            }
    }

    val searchFilteredScenes = remember(historyScenes, searchQuery, settings.blockMalePerformers) {
        val q = searchQuery.trim().lowercase()
        if (q.isEmpty()) {
            historyScenes
        } else {
            historyScenes.filter { scene ->
                val searchablePerformers = if (settings.blockMalePerformers) {
                    scene.femalePerformers
                } else {
                    scene.allPerformers.ifEmpty { scene.femalePerformers }
                }
                scene.title.lowercase().contains(q) ||
                    scene.code?.lowercase()?.contains(q) == true ||
                    scene.studioName?.lowercase()?.contains(q) == true ||
                    scene.parentStudioName?.lowercase()?.contains(q) == true ||
                    searchablePerformers.any { it.name.lowercase().contains(q) }
            }
        }
    }

    fun isSceneJav(scene: com.example.network.StashScene): Boolean {
        return SavedSceneSortEngine.isStrictJavScene(scene)
    }

    fun isScenePornhub(scene: com.example.network.StashScene): Boolean {
        return scene.id.startsWith("ph_", ignoreCase = true) ||
            scene.studioName.equals("PornHub", ignoreCase = true) ||
            scene.studioId.equals("pornhub", ignoreCase = true)
    }

    var previousSort by rememberSaveable { mutableStateOf(currentSort.name) }
    LaunchedEffect(currentSort) {
        if (previousSort != currentSort.name) {
            previousSort = currentSort.name
            activeOverlayCardId = null
            viewModel.saveScrollPosition(scrollKey, 0, 0)
            runCatching { gridState.scrollToItem(0) }
        }
    }

    var previousSearchQuery by rememberSaveable { mutableStateOf(searchQuery) }
    LaunchedEffect(searchQuery) {
        if (previousSearchQuery != searchQuery) {
            val wasSearching = previousSearchQuery.isNotBlank()
            previousSearchQuery = searchQuery
            if (searchQuery.isNotEmpty()) {
                runCatching { gridState.scrollToItem(0) }
            } else if (wasSearching) {
                val saved = viewModel.getScrollPosition(scrollKey)
                runCatching { gridState.scrollToItem(saved.first, saved.second) }
            }
        }
    }

    if (showClearConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showClearConfirmDialog = false },
            containerColor = palette.dialogBg,
            titleContentColor = palette.textPrimary,
            textContentColor = palette.textMuted,
            title = {
                Text(
                    text = "Clear Watch History?",
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = "This will remove all watched scenes from your History list. Saved scenes in your Vault will not be affected."
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.clearWatchHistory()
                        showClearConfirmDialog = false
                        Toast.makeText(context, "Watch history cleared", Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier.testTag("confirm_clear_history_button")
                ) {
                    Text(
                        text = "Clear All",
                        color = Color(0xFFEF4444),
                        fontWeight = FontWeight.Bold
                    )
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showClearConfirmDialog = false },
                    modifier = Modifier.testTag("cancel_clear_history_button")
                ) {
                    Text(
                        text = "Cancel",
                        color = palette.textMuted
                    )
                }
            }
        )
    }

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .testTag("history_screen"),
        containerColor = palette.bg,
        contentWindowInsets = WindowInsets.statusBars,
        topBar = {
            AppTophead(
                title = "History",
                subtitle = when (currentSort) {
                    HistorySceneSortOption.JAV_ONLY -> "Jav Only"
                    HistorySceneSortOption.PORNHUB_ONLY -> "PornHub Only"
                    else -> null
                },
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
                searchPlaceholder = "Search watch history, actors, studios...",
                searchTestTag = "history_screen_search_input",
                onSearchSubmit = {
                    focusManager.clearFocus()
                },
                showBorder = false,
                actions = {
                    // Clear History Button
                    if (historyScenes.isNotEmpty()) {
                        IconButton(
                            onClick = { showClearConfirmDialog = true },
                            modifier = Modifier.testTag("history_screen_clear_button")
                        ) {
                            Icon(
                                imageVector = appIcon(AppIconRole.DELETE),
                                contentDescription = "Clear Watch History",
                                tint = palette.textPrimary,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }

                    // Sort Button -> Opens ModalBottomSheet
                    IconButton(
                        onClick = { showSortSheet = true },
                        modifier = Modifier.testTag("history_screen_sort_button")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = appIcon(AppIconRole.SORT),
                                contentDescription = "Sort Watch History",
                                tint = palette.textPrimary,
                                modifier = Modifier.size(22.dp)
                            )
                            if (currentSort != HistorySceneSortOption.RECENTLY_WATCHED) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .offset(x = 2.dp, y = (-2).dp)
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(accent)
                                        .border(1.dp, palette.surface, CircleShape)
                                )
                            }
                        }
                    }

                    // Search Button
                    IconButton(
                        onClick = { isSearchExpanded = true },
                        modifier = Modifier.testTag("history_screen_search_button")
                    ) {
                        Icon(
                            imageVector = appIcon(AppIconRole.SEARCH),
                            contentDescription = "Search Watch History",
                            tint = palette.textPrimary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            )
        }
    ) { paddingValues ->
        AnimatedContent(
            targetState = currentSort,
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues),
            transitionSpec = {
                (
                    fadeIn(animationSpec = tween(durationMillis = 280, easing = HistoryModeTransitionEasing)) +
                        scaleIn(
                            initialScale = 0.975f,
                            animationSpec = tween(durationMillis = 300, easing = HistoryModeTransitionEasing)
                        )
                    ) togetherWith (
                    fadeOut(animationSpec = tween(durationMillis = 160, easing = FastOutLinearInEasing)) +
                        scaleOut(
                            targetScale = 0.985f,
                            animationSpec = tween(durationMillis = 160, easing = FastOutLinearInEasing)
                        )
                    ) using SizeTransform(clip = false)
            },
            label = "history_scenes_mode_transition"
        ) { activeSortMode ->
            val modeScenes = remember(searchFilteredScenes, activeSortMode) {
                when (activeSortMode) {
                    HistorySceneSortOption.RECENTLY_WATCHED -> searchFilteredScenes
                    HistorySceneSortOption.JAV_ONLY -> searchFilteredScenes.filter { scene -> isSceneJav(scene) }
                    HistorySceneSortOption.PORNHUB_ONLY -> searchFilteredScenes.filter { scene -> isScenePornhub(scene) }
                    HistorySceneSortOption.RELEASE_DATE_NEWEST -> searchFilteredScenes.sortedByDescending {
                        StashDbApiService.parseDateToMillis(it.date) ?: 0L
                    }
                    HistorySceneSortOption.RELEASE_DATE_OLDEST -> searchFilteredScenes.sortedBy {
                        StashDbApiService.parseDateToMillis(it.date) ?: Long.MAX_VALUE
                    }
                    HistorySceneSortOption.TITLE_AZ -> searchFilteredScenes.sortedBy { it.title.lowercase() }
                    HistorySceneSortOption.TITLE_ZA -> searchFilteredScenes.sortedByDescending { it.title.lowercase() }
                    HistorySceneSortOption.DURATION -> searchFilteredScenes.sortedByDescending { it.durationSeconds ?: 0 }
                }
            }

            if (modeScenes.isEmpty()) {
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
                        Icon(
                            imageVector = appIcon(
                                when (activeSortMode) {
                                    HistorySceneSortOption.JAV_ONLY -> AppIconRole.SUBTITLE_CAT
                                    HistorySceneSortOption.PORNHUB_ONLY -> AppIconRole.VIDEOCAM
                                    else -> AppIconRole.HISTORY
                                }
                            ),
                            contentDescription = null,
                            tint = palette.textMuted,
                            modifier = Modifier.size(48.dp)
                        )
                        Text(
                            text = when {
                                searchQuery.isNotBlank() -> "No watched scenes found for \"$searchQuery\""
                                activeSortMode == HistorySceneSortOption.JAV_ONLY -> "No watched JAV scenes yet"
                                activeSortMode == HistorySceneSortOption.PORNHUB_ONLY -> "No watched PornHub videos yet"
                                else -> "No watch history yet"
                            },
                            color = palette.textPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.Center
                        )
                        when {
                            searchQuery.isNotBlank() -> {
                                TextButton(onClick = { searchQuery = "" }) {
                                    Text("Clear Search", color = accent, fontWeight = FontWeight.Bold)
                                }
                            }
                            activeSortMode != HistorySceneSortOption.RECENTLY_WATCHED -> {
                                TextButton(onClick = { currentSort = HistorySceneSortOption.RECENTLY_WATCHED }) {
                                    Text("Show All Watched Scenes", color = accent, fontWeight = FontWeight.Bold)
                                }
                            }
                            else -> {
                                Text(
                                    text = "Play any scene from Home, Catalog, JAV, or PornHub and it will automatically appear here.",
                                    color = palette.textMuted,
                                    fontSize = 13.sp,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }
                }
            } else {
                LazyVerticalGrid(
                    state = gridState,
                    columns = GridCells.Fixed(2),
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("history_scenes_grid"),
                    contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 120.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    items(modeScenes, key = { it.id }) { scene ->
                        val cardKey = "history_feed_${scene.id}"
                        val isSaved = com.example.data.util.SceneSavePolicy.isSceneKeySaved(
                            savedSceneKeys = savedSceneKeys,
                            scene = scene
                        )
                        val isSaving = savingSceneIds.contains(scene.id)

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .animateItem(
                                    fadeInSpec = tween(durationMillis = 220),
                                    placementSpec = spring(
                                        dampingRatio = Spring.DampingRatioNoBouncy,
                                        stiffness = Spring.StiffnessMediumLow
                                    ),
                                    fadeOutSpec = tween(durationMillis = 150)
                                )
                        ) {
                            CompactCatalogLinkCard(
                                scene = scene,
                                isDirectVideoSource = isScenePornhub(scene),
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
                    }
                }
            }
        }
    }

    if (showSortSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showSortSheet = false },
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
            },
            modifier = Modifier.testTag("history_sort_bottom_sheet")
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
                        text = "Sort & Filter History",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = palette.textPrimary
                    )
                    AnimatedVisibility(
                        visible = currentSort != HistorySceneSortOption.RECENTLY_WATCHED,
                        enter = fadeIn(tween(150)),
                        exit = fadeOut(tween(150))
                    ) {
                        Box(
                            modifier = Modifier
                                .height(48.dp)
                                .defaultMinSize(minWidth = 48.dp)
                                .clip(CircleShape)
                                .clickable {
                                    currentSort = HistorySceneSortOption.RECENTLY_WATCHED
                                }
                                .padding(horizontal = 12.dp)
                                .testTag("history_sort_reset_button"),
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
                    HistorySceneSortOption.entries.forEach { mode ->
                        val isSelected = currentSort == mode
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(
                                    if (isSelected) accent.copy(alpha = 0.12f) else Color.Transparent
                                )
                                .clickable {
                                    showSortSheet = false
                                    if (currentSort != mode) {
                                        currentSort = mode
                                    }
                                }
                                .defaultMinSize(minHeight = 48.dp)
                                .padding(horizontal = 14.dp, vertical = 10.dp)
                                .testTag("history_sort_option_${mode.name.lowercase()}"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = mode.displayName,
                                fontSize = 15.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                color = if (isSelected) accent else palette.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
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
            }
        }
    }
}
