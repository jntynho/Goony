package com.example.ui.screens

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import coil.request.ImageRequest
import com.example.R
import com.example.data.local.entity.defaultStudioLogoConfigFor
import com.example.data.local.entity.normalizeStudioConfigKey
import com.example.network.PornhubScraper
import com.example.network.StashDbApiService
import com.example.network.StashScene
import com.example.network.XhamsterCatalogScraper
import com.example.ui.MainViewModel
import com.example.ui.ScreenState
import com.example.ui.components.AppTophead
import com.example.ui.components.NavIconType
import com.example.ui.components.ShimmerBrush
import com.example.ui.components.rememberRestorableLazyListState
import com.example.ui.components.rememberSceneCoverRevealAlpha
import com.example.ui.theme.LocalAccentColor
import com.example.ui.theme.LocalBetaTestPrivacy
import com.example.ui.theme.LocalVaultPalette
import com.example.ui.theme.icons.AppIconRole
import com.example.ui.theme.icons.appIcon
import com.example.ui.theme.privacyImageBlur

private val HistoryModeTransitionEasing = CubicBezierEasing(0.22f, 1.0f, 0.36f, 1.0f)

enum class HistorySceneSortOption(
    val displayName: String,
    val subtitle: String,
    val iconRole: AppIconRole
) {
    RECENTLY_WATCHED("Recently Watched", "Most recently played scenes first", AppIconRole.HISTORY),
    JAV_ONLY("Jav Only", "Show only watched JAV scenes", AppIconRole.SUBTITLE_CAT),
    RELEASE_DATE_NEWEST("Release Date (Newest)", "Newest release date first", AppIconRole.CALENDAR),
    RELEASE_DATE_OLDEST("Release Date (Oldest)", "Oldest release date first", AppIconRole.CALENDAR),
    TITLE_AZ("Title (A - Z)", "Alphabetical order from A to Z", AppIconRole.SORT),
    TITLE_ZA("Title (Z - A)", "Alphabetical order from Z to A", AppIconRole.SORT),
    DURATION("Duration", "Longest scene duration first", AppIconRole.MOVIE)
}

/**
 * Dedicated Watch History screen navigated from the History icon in the Home top bar or Navigation Drawer.
 * Displays watched scenes in a frameless Downloads-style vertical list with quick per-item removal.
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
    val isBetaTest = LocalBetaTestPrivacy.current

    val historyScenes by viewModel.historyScenes.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()

    var searchQuery by rememberSaveable { mutableStateOf("") }
    var isSearchExpanded by rememberSaveable { mutableStateOf(false) }
    var currentSort by rememberSaveable { mutableStateOf(HistorySceneSortOption.RECENTLY_WATCHED) }
    var showSortSheet by remember { mutableStateOf(false) }
    var showClearConfirmDialog by remember { mutableStateOf(false) }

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

    fun isSceneJav(scene: StashScene): Boolean {
        return SavedSceneSortEngine.isStrictJavScene(scene)
    }

    val scrollKey = "history_scenes_list"
    val listState = rememberRestorableLazyListState(
        scrollKey = scrollKey,
        viewModel = viewModel,
        itemCount = searchFilteredScenes.size,
        isSearchActive = searchQuery.isNotBlank(),
        resetKey = currentSort
    )

    BackHandler {
        when {
            showSortSheet -> showSortSheet = false
            showClearConfirmDialog -> showClearConfirmDialog = false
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

    LaunchedEffect(listState.isScrollInProgress) {
        if (listState.isScrollInProgress) {
            focusManager.clearFocus()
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
                                    text = "Play any scene from Home, Catalog, or JAV and it will automatically appear here.",
                                    color = palette.textMuted,
                                    fontSize = 13.sp,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("history_scenes_list"),
                    contentPadding = PaddingValues(start = 14.dp, end = 10.dp, top = 8.dp, bottom = 120.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    items(modeScenes, key = { it.id }) { scene ->
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .animateItem(
                                    fadeInSpec = tween(durationMillis = 220),
                                    placementSpec = spring(
                                        dampingRatio = Spring.DampingRatioNoBouncy,
                                        stiffness = Spring.StiffnessMediumLow
                                    ),
                                    fadeOutSpec = tween(durationMillis = 160)
                                )
                        ) {
                            HistorySceneListRow(
                                scene = scene,
                                isJav = isSceneJav(scene),
                                blockMalePerformers = settings.blockMalePerformers,
                                isBetaTest = isBetaTest,
                                onClick = {
                                    viewModel.navigateTo(ScreenState.StashSceneDetails(scene))
                                },
                                onRemoveClick = {
                                    viewModel.removeSceneFromHistory(scene.id)
                                }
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
}

@Composable
private fun HistorySceneListRow(
    scene: StashScene,
    isJav: Boolean,
    blockMalePerformers: Boolean,
    isBetaTest: Boolean,
    onClick: () -> Unit,
    onRemoveClick: () -> Unit
) {
    val context = LocalContext.current
    val palette = LocalVaultPalette.current
    val landscapeLogoState = LocalLandscapeLogoState.current

    val coverAspectRatio = if (isJav) {
        StashDbApiService.JAVSTASH_COVER_ASPECT_RATIO
    } else {
        16f / 9f
    }
    // Matches Downloads row geometry so JAVStash (545:366) and standard 16:9 covers align along the left column.
    val thumbnailWidth = 138.dp
    val thumbnailHeight = if (isJav) {
        thumbnailWidth * (366f / 545f)
    } else {
        thumbnailWidth * (9f / 16f)
    }

    val displayTitle = remember(scene.id, isJav, scene.code, scene.title) {
        if (isJav) {
            StashDbApiService.extractJavCode(scene.code, scene.title)
                ?.takeIf { it.isNotBlank() }
                ?: scene.title
        } else {
            scene.title
        }
    }

    val performersList = remember(scene.id, scene.femalePerformers, scene.allPerformers, blockMalePerformers) {
        val raw = if (blockMalePerformers) {
            scene.femalePerformers
        } else {
            scene.allPerformers.ifEmpty { scene.femalePerformers }
        }
        raw.map { cleanPerformerName(it.name).trim() }
            .filter { it.isNotEmpty() }
            .distinct()
    }
    val primaryPerformer = performersList.firstOrNull().orEmpty()
    val remainingPerformersCount = (performersList.size - 1).coerceAtLeast(0)

    val rawStudioName = remember(scene.studioName, scene.parentStudioName, scene.studioId, scene.id) {
        scene.studioName?.trim().orEmpty()
            .ifEmpty { scene.parentStudioName?.trim().orEmpty() }
            .ifEmpty {
                if (scene.studioId.equals("sexmex", ignoreCase = true) ||
                    scene.id.contains("sexmex", ignoreCase = true)
                ) {
                    "SexMex"
                } else {
                    ""
                }
            }
    }
    val parentStudioName = scene.parentStudioName?.trim().orEmpty()
    val studioId = scene.studioId?.trim().orEmpty()
    val studioKey = remember(rawStudioName) { normalizeStudioConfigKey(rawStudioName) }
    val parentKey = remember(parentStudioName) { normalizeStudioConfigKey(parentStudioName) }
    val isParentCustomized = remember(landscapeLogoState.configs, studioKey, parentKey) {
        !landscapeLogoState.configs.containsKey(studioKey) &&
            parentKey.isNotEmpty() &&
            landscapeLogoState.configs.containsKey(parentKey)
    }
    val logoConfig = remember(landscapeLogoState.configs, studioKey, parentKey) {
        landscapeLogoState.configs[studioKey]
            ?: landscapeLogoState.configs[parentKey]
            ?: defaultStudioLogoConfigFor(studioKey)
    }
    val immediateLogoUrl = remember(
        scene.studioLogo,
        studioId,
        landscapeLogoState.studioLogosByName,
        studioKey,
        parentKey,
        rawStudioName,
        parentStudioName,
        isParentCustomized
    ) {
        val isPornhubCard = rawStudioName.equals("PornHub", ignoreCase = true) ||
            studioId.equals("pornhub", ignoreCase = true)
        val isXhamsterCard = rawStudioName.equals("xHamster", ignoreCase = true) ||
            studioId.equals("xhamster", ignoreCase = true)
        val directFallbackLogo = when {
            isPornhubCard -> PornhubScraper.PORNHUB_LANDSCAPE_LOGO_URL
            isXhamsterCard -> XhamsterCatalogScraper.XHAMSTER_LOGO_URL
            else -> null
        }
        val sceneStudioLogo = scene.studioLogo?.trim()?.takeIf { it.isNotEmpty() }
        if (isParentCustomized) {
            landscapeLogoState.studioLogosByName[parentKey]
                ?: StashDbApiService.getCachedStudioLogo(parentStudioName)
                ?: sceneStudioLogo
                ?: landscapeLogoState.studioLogosByName[studioKey]
                ?: StashDbApiService.getCachedStudioLogo(rawStudioName)
                ?: directFallbackLogo
        } else {
            sceneStudioLogo
                ?: landscapeLogoState.studioLogosByName[studioKey]
                ?: landscapeLogoState.studioLogosByName[parentKey]
                ?: StashDbApiService.getCachedStudioLogo(rawStudioName)
                ?: directFallbackLogo
        }
    }
    var fetchedStudioLogoUrl by remember(rawStudioName, immediateLogoUrl) {
        mutableStateOf<String?>(null)
    }

    val metadataText = remember(rawStudioName, scene.durationSeconds, scene.date) {
        val parts = mutableListOf<String>()
        if (rawStudioName.isNotEmpty()) {
            parts.add(rawStudioName)
        }
        val durationSec = scene.durationSeconds ?: 0
        if (durationSec > 0) {
            val h = durationSec / 3600
            val m = (durationSec % 3600) / 60
            val s = durationSec % 60
            val formattedDuration = if (h > 0) {
                String.format(java.util.Locale.US, "%d:%02d:%02d", h, m, s)
            } else {
                String.format(java.util.Locale.US, "%d:%02d", m, s)
            }
            parts.add(formattedDuration)
        } else {
            val cleanDate = scene.date?.trim().orEmpty()
            if (cleanDate.isNotEmpty()) {
                parts.add(cleanDate)
            }
        }
        parts.joinToString(" • ")
    }

    val primaryCoverUrl = remember(scene.coverUrl, scene.fallbackCoverUrl) {
        val rawPrimary = scene.coverUrl?.trim()?.replace("http://", "https://").orEmpty()
        rawPrimary.ifEmpty {
            scene.fallbackCoverUrl?.trim()?.replace("http://", "https://").orEmpty()
        }
    }
    val fallbackCoverUrl = remember(scene.fallbackCoverUrl) {
        scene.fallbackCoverUrl?.trim()?.replace("http://", "https://").orEmpty()
    }

    // Frameless scene row matching Downloads list aesthetic
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(thumbnailHeight)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .testTag("history_item_row_${scene.id}"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // LEFT: Scene Cover Card with exact aspect ratio & unified zero-scale skeleton reveal
        Box(
            modifier = Modifier
                .width(thumbnailWidth)
                .height(thumbnailHeight)
                .aspectRatio(coverAspectRatio)
                .clip(RoundedCornerShape(10.dp))
                .background(palette.surface)
                .border(
                    width = 0.8.dp,
                    color = palette.border.copy(alpha = 0.65f),
                    shape = RoundedCornerShape(10.dp)
                )
        ) {
            var useFallback by remember(scene.id, primaryCoverUrl, fallbackCoverUrl) { mutableStateOf(false) }
            val effectiveUrl = if (useFallback && fallbackCoverUrl.isNotEmpty()) {
                fallbackCoverUrl
            } else {
                primaryCoverUrl
            }
            var isCoverLoaded by remember(effectiveUrl) { mutableStateOf(effectiveUrl.isEmpty()) }
            var isCoverError by remember(effectiveUrl) { mutableStateOf(false) }
            var wasMemoryCacheHit by remember(effectiveUrl) { mutableStateOf(false) }

            val coverImageAlpha = rememberSceneCoverRevealAlpha(
                isImageLoaded = isCoverLoaded,
                isImageError = isCoverError,
                wasMemoryCacheHit = wasMemoryCacheHit,
                label = "history_cover_alpha"
            )

            if (coverImageAlpha < 0.99f && effectiveUrl.isNotEmpty() && !isCoverError) {
                val shimmerBrush = ShimmerBrush(targetValue = 900f)
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = 1f - coverImageAlpha }
                        .background(palette.cardBg)
                        .background(shimmerBrush)
                )
            }

            if (effectiveUrl.isNotEmpty() && !isCoverError) {
                val imgRequest = remember(effectiveUrl, context, isJav) {
                    ImageRequest.Builder(context)
                        .data(effectiveUrl)
                        .size(if (isJav) 552 else 520, if (isJav) 372 else 292)
                        .crossfade(false)
                        .allowHardware(true)
                        .memoryCacheKey(effectiveUrl)
                        .diskCacheKey(effectiveUrl)
                        .build()
                }
                AsyncImage(
                    model = imgRequest,
                    contentDescription = displayTitle,
                    contentScale = ContentScale.Crop,
                    onSuccess = { state ->
                        if (state.result.dataSource == coil.decode.DataSource.MEMORY_CACHE) {
                            wasMemoryCacheHit = true
                        }
                        isCoverLoaded = true
                        isCoverError = false
                    },
                    onError = {
                        if (!useFallback && fallbackCoverUrl.isNotEmpty() && fallbackCoverUrl != effectiveUrl) {
                            useFallback = true
                            isCoverLoaded = false
                            isCoverError = false
                        } else {
                            isCoverLoaded = true
                            isCoverError = true
                        }
                    },
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = coverImageAlpha }
                        .privacyImageBlur(isBetaTest)
                )
            } else {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = appIcon(AppIconRole.MOVIE),
                        contentDescription = null,
                        tint = palette.textSecondary.copy(alpha = 0.5f),
                        modifier = Modifier.size(24.dp)
                    )
                }
            }

            // Studio Logo on Landscape Card (reuses exact per-studio config)
            if (landscapeLogoState.enabled && logoConfig.enabled && rawStudioName.isNotBlank()) {
                LaunchedEffect(rawStudioName, studioId, immediateLogoUrl, isParentCustomized) {
                    val isDirectPlatformCard = rawStudioName.equals("PornHub", ignoreCase = true) ||
                        studioId.equals("pornhub", ignoreCase = true) ||
                        rawStudioName.equals("xHamster", ignoreCase = true) ||
                        studioId.equals("xhamster", ignoreCase = true)
                    if (!isDirectPlatformCard && immediateLogoUrl.isNullOrBlank()) {
                        val lookupName = if (isParentCustomized && parentStudioName.isNotBlank()) {
                            parentStudioName
                        } else {
                            rawStudioName
                        }
                        fetchedStudioLogoUrl = StashDbApiService.resolveStudioLogoFromStashDb(
                            studioName = lookupName,
                            apiKey = if (isJav) landscapeLogoState.javstashApiKey else landscapeLogoState.stashDbApiKey,
                            isJavStash = isJav
                        )
                    }
                }

                val effectiveLogoUrl = immediateLogoUrl ?: fetchedStudioLogoUrl
                val fallbackRes = if (effectiveLogoUrl.isNullOrBlank() && rawStudioName.equals("SexMex", ignoreCase = true)) {
                    R.drawable.ic_sexmex
                } else {
                    null
                }
                val logoAlpha by animateFloatAsState(
                    targetValue = if (isCoverLoaded) 1f else 0f,
                    animationSpec = tween(durationMillis = 220),
                    label = "history_card_studio_logo_alpha"
                )

                LandscapeCardStudioLogoBadge(
                    studioLogoUrl = effectiveLogoUrl,
                    fallbackDrawableRes = fallbackRes,
                    studioName = rawStudioName,
                    config = logoConfig,
                    alphaMultiplier = logoAlpha,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        Spacer(modifier = Modifier.width(12.dp))

        // MIDDLE: Title + Primary Performer (+N) + Studio • Duration/Date
        Column(
            modifier = Modifier
                .weight(1f)
                .height(thumbnailHeight)
                .padding(vertical = if (isJav) 4.dp else 1.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = displayTitle,
                color = palette.textPrimary,
                fontSize = if (isJav) 14.5.sp else 13.5.sp,
                fontWeight = FontWeight.Bold,
                lineHeight = if (isJav) 18.5.sp else 16.5.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("history_item_title_${scene.id}")
            )

            if (primaryPerformer.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Text(
                        text = primaryPerformer,
                        color = palette.textSecondary.copy(alpha = 0.92f),
                        fontSize = if (isJav) 12.5.sp else 11.5.sp,
                        lineHeight = if (isJav) 15.sp else 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .testTag("history_item_performer_${scene.id}")
                    )

                    if (remainingPerformersCount > 0) {
                        Text(
                            text = "+$remainingPerformersCount",
                            color = palette.textSecondary.copy(alpha = 0.85f),
                            fontSize = if (isJav) 12.sp else 11.sp,
                            lineHeight = if (isJav) 14.sp else 13.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }
                }
            }

            if (metadataText.isNotEmpty()) {
                Text(
                    text = metadataText,
                    color = palette.textSecondary.copy(alpha = 0.82f),
                    fontSize = if (isJav) 12.sp else 11.sp,
                    lineHeight = if (isJav) 15.sp else 14.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("history_item_meta_${scene.id}")
                )
            }
        }

        // FAR RIGHT: Quick single-item delete button (48.dp minimum touch target)
        IconButton(
            onClick = onRemoveClick,
            modifier = Modifier
                .size(48.dp)
                .testTag("history_remove_item_${scene.id}")
        ) {
            Icon(
                imageVector = appIcon(AppIconRole.DELETE),
                contentDescription = "Remove from Watch History",
                tint = palette.textSecondary.copy(alpha = 0.82f),
                modifier = Modifier.size(20.dp)
            )
        }
    }
}
