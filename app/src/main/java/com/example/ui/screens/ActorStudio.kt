package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.ActorStudioTab
import com.example.ui.MainViewModel
import com.example.ui.ScreenState
import com.example.ui.components.AppMotion
import com.example.ui.components.AppTophead
import com.example.ui.components.NavIconType
import com.example.ui.components.TopheadSearchActionButton
import com.example.ui.components.rememberRestorableLazyListState
import com.example.ui.components.scrollToTopAndReset
import com.example.ui.components.topheadBackground
import com.example.ui.theme.LocalAccentColor
import com.example.ui.theme.LocalVaultPalette
import com.example.ui.theme.icons.AppIconRole
import com.example.ui.theme.icons.appIcon
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Unified Directory management screen combining Actors and Studios into a single
 * primary bottom-navigation tab with a synchronized segmented top switcher and
 * horizontal swipeable pager.
 */
@Composable
fun ActorStudioScreen(
    viewModel: MainViewModel,
    onOpenDrawer: () -> Unit = {},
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
                    navIconType = NavIconType.DRAWER,
                    onNavClick = onOpenDrawer,
                    navTestTag = "actor_studio_drawer_button",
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
                    pagerProgress = (pagerState.currentPage + pagerState.currentPageOffsetFraction).coerceIn(0f, 1f),
                    activeTab = activePageTab,
                    onSelectTab = { targetTab ->
                        viewModel.setActorStudioActiveTab(targetTab)
                        coroutineScope.launch {
                            pagerState.animateScrollToPage(
                                page = targetTab.ordinal,
                                animationSpec = tween(durationMillis = 260, easing = AppMotion.SmoothEaseOut)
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

@Composable
private fun ActorStudioSegmentedSwitcher(
    actorsCount: Int,
    studiosCount: Int,
    pagerProgress: Float,
    activeTab: ActorStudioTab,
    onSelectTab: (ActorStudioTab) -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalVaultPalette.current
    val accent = LocalAccentColor.current
    val haptic = LocalHapticFeedback.current
    val trackShape = RoundedCornerShape(16.dp)
    val pillShape = RoundedCornerShape(12.dp)

    BoxWithConstraints(
        modifier = modifier
            .height(48.dp)
            .clip(trackShape)
            .background(palette.cardBg)
            .border(1.dp, palette.border.copy(alpha = 0.65f), trackShape)
            .padding(4.dp)
    ) {
        val segmentWidth = maxWidth / 2f

        // Real-time sliding pill synchronized 1:1 with HorizontalPager swipe progress
        Box(
            modifier = Modifier
                .offset {
                    IntOffset(
                        x = (segmentWidth.toPx() * pagerProgress).roundToInt(),
                        y = 0
                    )
                }
                .width(segmentWidth)
                .fillMaxHeight()
                .clip(pillShape)
                .background(accent.copy(alpha = 0.16f))
                .border(1.dp, accent.copy(alpha = 0.38f), pillShape)
        )

        Row(
            modifier = Modifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            DirectorySegmentItem(
                label = "Actors",
                count = actorsCount,
                iconRole = AppIconRole.ACTOR,
                selected = activeTab == ActorStudioTab.ACTORS,
                onClick = {
                    if (activeTab != ActorStudioTab.ACTORS) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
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
                selected = activeTab == ActorStudioTab.STUDIOS,
                onClick = {
                    if (activeTab != ActorStudioTab.STUDIOS) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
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
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalVaultPalette.current
    val accent = LocalAccentColor.current

    val contentColor by animateColorAsState(
        targetValue = if (selected) accent else palette.textSecondary,
        animationSpec = tween(durationMillis = 180, easing = AppMotion.SmoothEaseOut),
        label = "directory_segment_content_color"
    )
    val badgeBg by animateColorAsState(
        targetValue = if (selected) accent.copy(alpha = 0.20f) else palette.surface.copy(alpha = 0.7f),
        animationSpec = tween(durationMillis = 180, easing = AppMotion.SmoothEaseOut),
        label = "directory_segment_badge_bg"
    )
    val badgeTextColor by animateColorAsState(
        targetValue = if (selected) accent else palette.textMuted,
        animationSpec = tween(durationMillis = 180, easing = AppMotion.SmoothEaseOut),
        label = "directory_segment_badge_text"
    )

    Row(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp, Alignment.CenterHorizontally)
    ) {
        Icon(
            imageVector = appIcon(iconRole, isActive = selected),
            contentDescription = label,
            tint = contentColor,
            modifier = Modifier.size(18.dp)
        )
        Text(
            text = label,
            color = contentColor,
            fontSize = 13.5.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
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
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )
        }
    }
}
