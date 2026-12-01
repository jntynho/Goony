package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.ActorStudioTab
import com.example.ui.MainViewModel
import com.example.ui.ScreenState
import com.example.ui.components.AppMotion
import com.example.ui.components.AppTophead
import com.example.ui.components.NavIconType
import com.example.ui.components.SettingsColors
import com.example.ui.components.TopheadSearchActionButton
import com.example.ui.components.rememberRestorableLazyListState
import com.example.ui.components.rememberSettingsColors
import com.example.ui.components.scrollToTopAndReset
import com.example.ui.components.topheadBackground
import com.example.ui.theme.LocalAccentColor
import com.example.ui.theme.LocalVaultPalette
import com.example.ui.theme.icons.AppIconRole
import com.example.ui.theme.icons.appIcon
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/**
 * Unified Directory management screen combining Actors and Studios into a single
 * primary bottom-navigation tab with a synchronized segmented top switcher and
 * horizontal swipeable pager.
 */
@Composable
fun ActorStudioScreen(
    viewModel: MainViewModel,
    modifier: Modifier = Modifier
) {
    val palette = LocalVaultPalette.current
    val accent = LocalAccentColor.current
    val coroutineScope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current

    val currentScreen by viewModel.screenState.collectAsStateWithLifecycle()
    val isActorStudioActive = currentScreen is ScreenState.ActorStudio ||
        currentScreen is ScreenState.Actors ||
        currentScreen is ScreenState.ActorScenes ||
        currentScreen is ScreenState.Studios ||
        currentScreen is ScreenState.StudioScenes

    val viewModelActiveTab by viewModel.actorStudioActiveTab.collectAsStateWithLifecycle()

    // Actors state
    val actors by viewModel.allActors.collectAsStateWithLifecycle()
    val javFilteredActors by viewModel.javFilteredActorsForManagement.collectAsStateWithLifecycle()
    val actorSortOption by viewModel.actorManagementSort.collectAsStateWithLifecycle()
    val actorJavOnly by viewModel.actorManagementJavOnly.collectAsStateWithLifecycle()

    // Studios state
    val studios by viewModel.allStudios.collectAsStateWithLifecycle()
    val sortedStudios by viewModel.sortedStudiosForManagement.collectAsStateWithLifecycle()
    val studioLogoConfigs by viewModel.studioLogoConfigsMap.collectAsStateWithLifecycle()
    val studioSortOption by viewModel.studioManagementSort.collectAsStateWithLifecycle()

    val pagerState = rememberPagerState(
        initialPage = viewModelActiveTab.ordinal,
        pageCount = { ActorStudioTab.entries.size }
    )

    // Sync external tab selection (e.g. deep-links to Actors/Studios) -> HorizontalPager
    LaunchedEffect(viewModelActiveTab) {
        val targetIndex = viewModelActiveTab.ordinal
        if (pagerState.currentPage != targetIndex) {
            if (isActorStudioActive) {
                pagerState.animateScrollToPage(
                    page = targetIndex,
                    animationSpec = tween(durationMillis = 260, easing = AppMotion.SmoothEaseOut)
                )
            } else {
                pagerState.scrollToPage(targetIndex)
            }
        }
    }

    // Sync user swipe -> ViewModel
    LaunchedEffect(pagerState.settledPage) {
        val settledTab = ActorStudioTab.entries.getOrElse(pagerState.settledPage) { ActorStudioTab.ACTORS }
        if (settledTab != viewModelActiveTab) {
            viewModel.setActorStudioActiveTab(settledTab)
        }
    }

    val activePageTab = if (pagerState.currentPage == 0) ActorStudioTab.ACTORS else ActorStudioTab.STUDIOS

    // Independent per-page search queries with shared slide-down tray
    var actorsSearchQuery by rememberSaveable { mutableStateOf("") }
    var studiosSearchQuery by rememberSaveable { mutableStateOf("") }
    var isSearchExpanded by rememberSaveable { mutableStateOf(false) }

    val activeSearchQuery = if (activePageTab == ActorStudioTab.ACTORS) actorsSearchQuery else studiosSearchQuery

    // Modal state
    var showActorsSortSheet by remember { mutableStateOf(false) }
    var showStudiosSortSheet by remember { mutableStateOf(false) }
    var showAddActorDialog by remember { mutableStateOf(false) }
    var showAddStudioDialog by remember { mutableStateOf(false) }

    // Gate BackHandler strictly to when ActorStudio is the active tab
    BackHandler(enabled = isActorStudioActive && isSearchExpanded) {
        if (activeSearchQuery.isNotEmpty()) {
            if (activePageTab == ActorStudioTab.ACTORS) {
                actorsSearchQuery = ""
            } else {
                studiosSearchQuery = ""
            }
        } else {
            isSearchExpanded = false
        }
    }

    val actorsScrollKey = "actor_management_list"
    val actorsListState = rememberRestorableLazyListState(
        scrollKey = actorsScrollKey,
        viewModel = viewModel,
        itemCount = javFilteredActors.size,
        isSearchActive = actorsSearchQuery.isNotBlank(),
        resetKey = "${actorSortOption.name}_$actorJavOnly"
    )

    val studiosScrollKey = "studio_management_list"
    val studiosListState = rememberRestorableLazyListState(
        scrollKey = studiosScrollKey,
        viewModel = viewModel,
        itemCount = sortedStudios.size,
        isSearchActive = studiosSearchQuery.isNotBlank(),
        resetKey = studioSortOption
    )

    LaunchedEffect(actorsListState.isScrollInProgress, studiosListState.isScrollInProgress) {
        if (actorsListState.isScrollInProgress || studiosListState.isScrollInProgress) {
            focusManager.clearFocus()
        }
    }

    // Handle bottom-bar Directory tab reselection: collapse search or scroll active page to top
    LaunchedEffect(Unit) {
        viewModel.scrollToTopEvents.collect { targetTab ->
            if (targetTab == "actor_studio") {
                val isActorsPage = pagerState.currentPage == 0
                val currentQuery = if (isActorsPage) actorsSearchQuery else studiosSearchQuery
                if (isSearchExpanded || currentQuery.isNotEmpty()) {
                    if (isActorsPage) actorsSearchQuery = "" else studiosSearchQuery = ""
                    isSearchExpanded = false
                } else if (isActorsPage) {
                    actorsListState.scrollToTopAndReset(actorsScrollKey, viewModel)
                } else {
                    studiosListState.scrollToTopAndReset(studiosScrollKey, viewModel)
                }
            }
        }
    }

    val filteredActors = remember(javFilteredActors, actorsSearchQuery) {
        if (actorsSearchQuery.isBlank()) javFilteredActors
        else {
            val q = actorsSearchQuery.trim().lowercase()
            javFilteredActors.filter { it.name.lowercase().contains(q) }
        }
    }

    val filteredStudios = remember(sortedStudios, studiosSearchQuery) {
        if (studiosSearchQuery.isBlank()) sortedStudios
        else {
            val q = studiosSearchQuery.trim().lowercase()
            sortedStudios.filter { it.name.lowercase().contains(q) }
        }
    }

    val hasActiveFilterOrSort = if (activePageTab == ActorStudioTab.ACTORS) {
        actorSortOption != ManagementSortOption.NAME_AZ || actorJavOnly
    } else {
        studioSortOption != ManagementSortOption.NAME_AZ
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = palette.bg,
        contentWindowInsets = WindowInsets.statusBars,
        topBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .topheadBackground(showBorder = false)
            ) {
                AppTophead(
                    title = "Directory",
                    navIconType = NavIconType.NONE,
                    searchQuery = activeSearchQuery,
                    onSearchQueryChange = { newValue ->
                        if (activePageTab == ActorStudioTab.ACTORS) {
                            actorsSearchQuery = newValue
                        } else {
                            studiosSearchQuery = newValue
                        }
                    },
                    isSearchExpanded = isSearchExpanded,
                    onSearchExpandedChange = { isSearchExpanded = it },
                    searchPlaceholder = if (activePageTab == ActorStudioTab.ACTORS) {
                        "Search actors..."
                    } else {
                        "Search studios..."
                    },
                    searchTestTag = if (activePageTab == ActorStudioTab.ACTORS) {
                        "search_actors_input"
                    } else {
                        "search_studios_input"
                    },
                    enableBackHandler = false,
                    showBorder = false,
                    actions = {
                        TopheadSearchActionButton(
                            isExpanded = isSearchExpanded || activeSearchQuery.isNotEmpty(),
                            onToggle = {
                                if (isSearchExpanded) {
                                    isSearchExpanded = false
                                    if (activePageTab == ActorStudioTab.ACTORS) {
                                        actorsSearchQuery = ""
                                    } else {
                                        studiosSearchQuery = ""
                                    }
                                } else {
                                    isSearchExpanded = true
                                }
                            },
                            contentDescription = "Search",
                            iconSize = 22.dp,
                            testTag = if (activePageTab == ActorStudioTab.ACTORS) {
                                "search_actors_action_button"
                            } else {
                                "search_studios_action_button"
                            }
                        )

                        IconButton(
                            onClick = {
                                if (activePageTab == ActorStudioTab.ACTORS) {
                                    showActorsSortSheet = true
                                } else {
                                    showStudiosSortSheet = true
                                }
                            },
                            modifier = Modifier.testTag(
                                if (activePageTab == ActorStudioTab.ACTORS) {
                                    "sort_actors_button"
                                } else {
                                    "sort_studios_button"
                                }
                            )
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = appIcon(AppIconRole.SORT),
                                    contentDescription = "Sort",
                                    tint = palette.textPrimary,
                                    modifier = Modifier.size(22.dp)
                                )
                                if (hasActiveFilterOrSort) {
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
                            onClick = {
                                if (activePageTab == ActorStudioTab.ACTORS) {
                                    showAddActorDialog = true
                                } else {
                                    showAddStudioDialog = true
                                }
                            },
                            modifier = Modifier.testTag(
                                if (activePageTab == ActorStudioTab.ACTORS) {
                                    "add_actor_button"
                                } else {
                                    "add_studio_button"
                                }
                            )
                        ) {
                            Icon(
                                imageVector = appIcon(AppIconRole.ADD),
                                contentDescription = if (activePageTab == ActorStudioTab.ACTORS) {
                                    "Add Actor"
                                } else {
                                    "Add Studio"
                                },
                                tint = palette.textPrimary,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                )

                ActorStudioSegmentedSwitcher(
                    actorsCount = javFilteredActors.size,
                    studiosCount = studios.size,
                    pagerProgressProvider = {
                        (pagerState.currentPage + pagerState.currentPageOffsetFraction).coerceIn(0f, 1f)
                    },
                    isPagerScrollInProgress = pagerState.isScrollInProgress,
                    pagerInteractionSource = pagerState.interactionSource,
                    activeTab = activePageTab,
                    onSelectTab = { targetTab ->
                        viewModel.setActorStudioActiveTab(targetTab)
                        coroutineScope.launch {
                            pagerState.animateScrollToPage(
                                page = targetTab.ordinal,
                                animationSpec = spring(
                                    dampingRatio = Spring.DampingRatioNoBouncy,
                                    stiffness = 430f
                                )
                            )
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 10.dp)
                )
            }
        }
    ) { padding ->
        HorizontalPager(
            state = pagerState,
            beyondViewportPageCount = 1,
            modifier = Modifier
                .fillMaxSize()
                .padding(top = padding.calculateTopPadding())
                .testTag("actor_studio_pager")
        ) { page ->
            when (page) {
                0 -> ActorsManagementPageContent(
                    viewModel = viewModel,
                    actors = actors,
                    javFilteredActors = javFilteredActors,
                    filteredActors = filteredActors,
                    sortOption = actorSortOption,
                    javOnly = actorJavOnly,
                    searchQuery = actorsSearchQuery,
                    listState = actorsListState,
                    topPadding = 0.dp,
                    onClearSearch = {
                        actorsSearchQuery = ""
                        isSearchExpanded = false
                    },
                    onOpenAddDialog = { showAddActorDialog = true },
                    modifier = Modifier.fillMaxSize()
                )
                else -> StudiosManagementPageContent(
                    viewModel = viewModel,
                    studios = studios,
                    filteredStudios = filteredStudios,
                    studioLogoConfigs = studioLogoConfigs,
                    sortOption = studioSortOption,
                    searchQuery = studiosSearchQuery,
                    listState = studiosListState,
                    topPadding = 0.dp,
                    onClearSearch = {
                        studiosSearchQuery = ""
                        isSearchExpanded = false
                    },
                    onOpenAddDialog = { showAddStudioDialog = true },
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
    }

    if (showActorsSortSheet) {
        ActorsSortBottomSheet(
            viewModel = viewModel,
            sortOption = actorSortOption,
            javOnly = actorJavOnly,
            onDismiss = { showActorsSortSheet = false }
        )
    }

    if (showStudiosSortSheet) {
        StudiosSortBottomSheet(
            viewModel = viewModel,
            sortOption = studioSortOption,
            onDismiss = { showStudiosSortSheet = false }
        )
    }

    if (showAddActorDialog) {
        AddActorDialog(
            viewModel = viewModel,
            actors = actors,
            onDismiss = { showAddActorDialog = false }
        )
    }

    if (showAddStudioDialog) {
        AddStudioDialog(
            viewModel = viewModel,
            studios = studios,
            onDismiss = { showAddStudioDialog = false }
        )
    }
}

// Matched directly to AppSwitch elastic spring constants for unified tactile stretch & rebound
private val DirectoryElasticSlideSpring = spring<Float>(
    dampingRatio = 0.68f,
    stiffness = 430f,
    visibilityThreshold = 0.001f
)

private val DirectoryElasticPressSpring = spring<Float>(
    dampingRatio = 0.78f,
    stiffness = Spring.StiffnessMedium,
    visibilityThreshold = 0.001f
)

private val DirectoryLabelBounceSpring = spring<Float>(
    dampingRatio = 0.68f,
    stiffness = 430f
)

@Composable
private fun ActorStudioSegmentedSwitcher(
    actorsCount: Int,
    studiosCount: Int,
    pagerProgressProvider: () -> Float,
    isPagerScrollInProgress: Boolean,
    pagerInteractionSource: androidx.compose.foundation.interaction.InteractionSource,
    activeTab: ActorStudioTab,
    onSelectTab: (ActorStudioTab) -> Unit,
    modifier: Modifier = Modifier
) {
    val settingsColors = rememberSettingsColors()
    val haptic = LocalHapticFeedback.current

    val actorsInteraction = remember { MutableInteractionSource() }
    val studiosInteraction = remember { MutableInteractionSource() }
    val isActorsPressed by actorsInteraction.collectIsPressedAsState()
    val isStudiosPressed by studiosInteraction.collectIsPressedAsState()
    val isAnyPressed = isActorsPressed || isStudiosPressed
    val isUserDraggingPager by pagerInteractionSource.collectIsDraggedAsState()

    // Single GPU-driven Animatable matching AppSwitch elastic stretch & rebound physics
    val slideProgress = remember { Animatable(activeTab.ordinal.toFloat()) }
    val pressProgress = remember { Animatable(0f) }
    var tapTargetTab by remember { mutableStateOf<ActorStudioTab?>(null) }

    val effectiveSelectedTab = tapTargetTab ?: activeTab

    // If the user starts manually dragging the pager mid-tap, hand control cleanly to finger tracking
    LaunchedEffect(isUserDraggingPager) {
        if (isUserDraggingPager && tapTargetTab != null) {
            tapTargetTab = null
        }
    }

    // 1. Instant 0ms elastic stretch + rebound when tapping a segment (identical spring to AppSwitch)
    LaunchedEffect(tapTargetTab) {
        val targetTab = tapTargetTab ?: return@LaunchedEffect
        slideProgress.animateTo(
            targetValue = targetTab.ordinal.toFloat(),
            animationSpec = DirectoryElasticSlideSpring
        )
    }

    // Clear tap lock once pager settles on target
    LaunchedEffect(isPagerScrollInProgress, activeTab) {
        if (!isPagerScrollInProgress && tapTargetTab != null && activeTab == tapTargetTab) {
            tapTargetTab = null
        }
    }

    // 2. Real-time 1:1 finger swipe tracking (strictly during manual pager drag)
    LaunchedEffect(isUserDraggingPager, tapTargetTab) {
        if (isUserDraggingPager && tapTargetTab == null) {
            snapshotFlow { pagerProgressProvider() }
                .distinctUntilChanged()
                .collect { progress ->
                    slideProgress.snapTo(progress)
                }
        }
    }

    // 3. Elastic settle rebound after manual swipe release or external tab change
    LaunchedEffect(activeTab, isUserDraggingPager, tapTargetTab) {
        if (!isUserDraggingPager && tapTargetTab == null) {
            val target = activeTab.ordinal.toFloat()
            if (kotlin.math.abs(slideProgress.value - target) > 0.001f) {
                slideProgress.animateTo(
                    targetValue = target,
                    animationSpec = DirectoryElasticSlideSpring
                )
            }
        }
    }

    // Subtle silicone press squeeze/stretch while finger is held on a segment (same spring as AppSwitch)
    LaunchedEffect(isAnyPressed) {
        pressProgress.animateTo(
            targetValue = if (isAnyPressed) 1f else 0f,
            animationSpec = DirectoryElasticPressSpring
        )
    }

    // Flat, borderless Settings-language tonal surfaces
    val trackColor = if (settingsColors.isLight) {
        settingsColors.buttonContainer
    } else {
        settingsColors.cardContainer
    }
    val activePillColor = settingsColors.primaryButtonBg

    Box(
        modifier = modifier
            .height(48.dp)
            .clip(CircleShape)
    ) {
        // GPU-only track + elastic capsule pill (2 drawRoundRect calls per frame, matching AppSwitch math)
        Canvas(modifier = Modifier.fillMaxSize()) {
            val trackW = size.width
            val trackH = size.height
            val inset = 4.dp.toPx()
            val innerW = (trackW - inset * 2f).coerceAtLeast(0f)
            val basePillH = (trackH - inset * 2f).coerceAtLeast(0f)
            val basePillW = innerW * 0.5f
            val maxTravel = (innerW - basePillW).coerceAtLeast(0f)

            val p = slideProgress.value
            val clampedP = p.coerceIn(0f, 1f)
            val press = pressProgress.value.coerceIn(0f, 1f)

            // Smooth parabolic bell curve peaking at 1f mid-flight, 0f at both rest ends (same as AppSwitch)
            val midFlight = (4f * clampedP * (1f - clampedP)).coerceIn(0f, 1f)

            // Elastic horizontal elongation + volume-preserving vertical squash matched to AppSwitch
            val stretchAmount = (midFlight * 0.34f + press * 0.10f) * maxTravel
            val currentPillW = (basePillW + stretchAmount).coerceAtMost(innerW)
            val squashFactor = (1f - midFlight * 0.09f - press * 0.04f).coerceIn(0.84f, 1f)
            val currentPillH = basePillH * squashFactor

            // Position pill with gentle elastic rebound safely bounded inside the capsule (same as AppSwitch)
            val availableTravel = (innerW - currentPillW).coerceAtLeast(0f)
            val rawLeft = inset + availableTravel * p
            val minBound = inset * 0.7f
            val maxBound = (trackW - currentPillW - inset * 0.7f).coerceAtLeast(minBound)
            val pillLeftLtr = rawLeft.coerceIn(minBound, maxBound)
            val pillLeft = if (layoutDirection == LayoutDirection.Rtl) {
                trackW - pillLeftLtr - currentPillW
            } else {
                pillLeftLtr
            }
            val pillTop = (trackH - currentPillH) * 0.5f

            // Subtle silicone track micro-stretch during peak elastic travel (same feel as AppSwitch)
            val trackScaleX = 1f + midFlight * 0.018f
            val trackScaleY = 1f - midFlight * 0.016f

            scale(scaleX = trackScaleX, scaleY = trackScaleY) {
                val trackRadius = trackH * 0.5f
                drawRoundRect(
                    color = trackColor,
                    topLeft = Offset.Zero,
                    size = Size(trackW, trackH),
                    cornerRadius = CornerRadius(trackRadius, trackRadius)
                )

                val pillRadius = currentPillH * 0.5f
                drawRoundRect(
                    color = activePillColor,
                    topLeft = Offset(pillLeft, pillTop),
                    size = Size(currentPillW, currentPillH),
                    cornerRadius = CornerRadius(pillRadius, pillRadius)
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            DirectorySegmentItem(
                label = "Actors",
                count = actorsCount,
                iconRole = AppIconRole.ACTOR,
                selected = effectiveSelectedTab == ActorStudioTab.ACTORS,
                settingsColors = settingsColors,
                interactionSource = actorsInteraction,
                onClick = {
                    if (effectiveSelectedTab != ActorStudioTab.ACTORS) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        tapTargetTab = ActorStudioTab.ACTORS
                        onSelectTab(ActorStudioTab.ACTORS)
                    }
                },
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .testTag("actor_studio_tab_actors")
            )

            DirectorySegmentItem(
                label = "Studios",
                count = studiosCount,
                iconRole = AppIconRole.STUDIO,
                selected = effectiveSelectedTab == ActorStudioTab.STUDIOS,
                settingsColors = settingsColors,
                interactionSource = studiosInteraction,
                onClick = {
                    if (effectiveSelectedTab != ActorStudioTab.STUDIOS) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        tapTargetTab = ActorStudioTab.STUDIOS
                        onSelectTab(ActorStudioTab.STUDIOS)
                    }
                },
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .testTag("actor_studio_tab_studios")
            )
        }
    }
}

@Composable
private fun DirectorySegmentItem(
    label: String,
    count: Int,
    iconRole: AppIconRole,
    selected: Boolean,
    settingsColors: SettingsColors,
    interactionSource: MutableInteractionSource,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val contentColor by animateColorAsState(
        targetValue = if (selected) settingsColors.primaryButtonText else settingsColors.textSecondary,
        animationSpec = tween(durationMillis = 190, easing = AppMotion.SmoothEaseOut),
        label = "directory_segment_content_color"
    )
    val badgeBg by animateColorAsState(
        targetValue = if (selected) {
            settingsColors.primaryButtonText.copy(alpha = 0.13f)
        } else {
            settingsColors.textPrimary.copy(alpha = if (settingsColors.isLight) 0.08f else 0.09f)
        },
        animationSpec = tween(durationMillis = 190, easing = AppMotion.SmoothEaseOut),
        label = "directory_segment_badge_bg"
    )
    val badgeTextColor by animateColorAsState(
        targetValue = if (selected) settingsColors.primaryButtonText else settingsColors.textSecondary,
        animationSpec = tween(durationMillis = 190, easing = AppMotion.SmoothEaseOut),
        label = "directory_segment_badge_text"
    )
    val labelScale by animateFloatAsState(
        targetValue = if (selected) 1.0f else 0.96f,
        animationSpec = DirectoryLabelBounceSpring,
        label = "directory_segment_scale"
    )

    Row(
        modifier = modifier
            .clip(CircleShape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Tab,
                onClick = onClick
            )
            .graphicsLayer {
                scaleX = labelScale
                scaleY = labelScale
            }
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp, Alignment.CenterHorizontally)
    ) {
        Icon(
            imageVector = appIcon(iconRole, isActive = selected),
            contentDescription = label,
            tint = contentColor,
            modifier = Modifier.size(17.dp)
        )
        Text(
            text = label,
            color = contentColor,
            fontSize = 14.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Box(
            modifier = Modifier
                .clip(CircleShape)
                .background(badgeBg)
                .padding(horizontal = 7.dp, vertical = 2.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = count.toString(),
                color = badgeTextColor,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1
            )
        }
    }
}
