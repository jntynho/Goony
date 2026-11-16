package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.network.SexMexSortMode
import com.example.ui.CatalogFeedType
import com.example.ui.MainViewModel
import com.example.ui.ScreenState
import com.example.ui.components.AppTophead
import com.example.ui.components.NavIconType
import com.example.ui.theme.LocalAccentColor
import com.example.ui.theme.LocalVaultPalette
import com.example.ui.theme.icons.AppIconRole
import com.example.ui.theme.icons.appIcon

/**
 * Screen displaying catalog results in a 2-column grid with infinite scroll
 * matching the exact card design requested by the user.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CatalogFeedScreen(
    viewModel: MainViewModel,
    catalogType: CatalogFeedType,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalVaultPalette.current
    val accent = LocalAccentColor.current

    BackHandler(onBack = onBack)

    val stashScenes by viewModel.homeStashTrendingScenes.collectAsStateWithLifecycle()
    val isStashLoading by viewModel.isHomeStashLoading.collectAsStateWithLifecycle()
    val isStashLoadingMore by viewModel.isHomeStashLoadingMore.collectAsStateWithLifecycle()
    val stashCanLoadMore by viewModel.homeStashCanLoadMore.collectAsStateWithLifecycle()

    val javStashScenes by viewModel.homeJavStashTrendingScenes.collectAsStateWithLifecycle()
    val isJavStashLoading by viewModel.isHomeJavStashLoading.collectAsStateWithLifecycle()
    val isJavStashLoadingMore by viewModel.isHomeJavStashLoadingMore.collectAsStateWithLifecycle()
    val javStashCanLoadMore by viewModel.homeJavStashCanLoadMore.collectAsStateWithLifecycle()

    val sexMexScenes by viewModel.homeSexMexLatestScenes.collectAsStateWithLifecycle()
    val isSexMexLoading by viewModel.isHomeSexMexLoading.collectAsStateWithLifecycle()
    val isSexMexLoadingMore by viewModel.isHomeSexMexLoadingMore.collectAsStateWithLifecycle()
    val sexMexCanLoadMore by viewModel.homeSexMexCanLoadMore.collectAsStateWithLifecycle()
    val sexMexSortMode by viewModel.homeSexMexSortMode.collectAsStateWithLifecycle()

    val pornhubScenes by viewModel.homePornhubTrendingScenes.collectAsStateWithLifecycle()
    val isPornhubLoading by viewModel.isHomePornhubLoading.collectAsStateWithLifecycle()
    val isPornhubLoadingMore by viewModel.isHomePornhubLoadingMore.collectAsStateWithLifecycle()
    val pornhubCanLoadMore by viewModel.homePornhubCanLoadMore.collectAsStateWithLifecycle()

    val isJavFeed = catalogType == CatalogFeedType.JAVSTASH
    val isSexMexFeed = catalogType == CatalogFeedType.SEXMEX
    var showSexMexSortSheet by remember { mutableStateOf(false) }

    val (scenes, isLoading, isLoadingMore, canLoadMore, onLoadMore) = when (catalogType) {
        CatalogFeedType.STASHDB -> Quintuple(
            stashScenes,
            isStashLoading,
            isStashLoadingMore,
            stashCanLoadMore
        ) { viewModel.loadMoreHomeStashTrending() }

        CatalogFeedType.JAVSTASH -> Quintuple(
            javStashScenes,
            isJavStashLoading,
            isJavStashLoadingMore,
            javStashCanLoadMore
        ) { viewModel.loadMoreHomeJavStashTrending() }

        CatalogFeedType.SEXMEX -> Quintuple(
            sexMexScenes,
            isSexMexLoading,
            isSexMexLoadingMore,
            sexMexCanLoadMore
        ) { viewModel.loadMoreHomeSexMexLatest() }

        CatalogFeedType.PORNHUB -> Quintuple(
            pornhubScenes,
            isPornhubLoading,
            isPornhubLoadingMore,
            pornhubCanLoadMore
        ) { viewModel.loadMoreHomePornhubTrending() }
    }

    val allLinks by viewModel.allLinks.collectAsStateWithLifecycle()
    val savedCatalogScenes by viewModel.savedCatalogScenes.collectAsStateWithLifecycle()
    val savingSceneIds by viewModel.savingHomeSceneIds.collectAsStateWithLifecycle()

    val savedSceneKeys = remember(allLinks, savedCatalogScenes) {
        buildSet {
            for (link in allLinks) {
                link.stashDbId?.trim()?.takeIf { it.isNotEmpty() }?.let {
                    add(it)
                    add(it.lowercase())
                }
                if (link.title.isNotBlank()) {
                    add("title:${link.title.trim().lowercase()}")
                }
            }
            for (scene in savedCatalogScenes) {
                add(scene.id)
                add(scene.id.lowercase())
                if (scene.title.isNotBlank()) {
                    add("title:${scene.title.trim().lowercase()}")
                }
            }
        }
    }

    var activeOverlayCardId by remember { mutableStateOf<String?>(null) }
    val gridState = rememberLazyGridState()

    // Scroll smoothly to top when SexMex sort changes
    LaunchedEffect(sexMexSortMode, catalogType) {
        if (catalogType == CatalogFeedType.SEXMEX) {
            activeOverlayCardId = null
            if (gridState.firstVisibleItemIndex > 0 || gridState.firstVisibleItemScrollOffset > 0) {
                gridState.animateScrollToItem(0)
            }
        }
    }

    // Infinite scroll detection
    val shouldTriggerLoadMore by remember(gridState, scenes.size, canLoadMore, isLoading, isLoadingMore) {
        derivedStateOf {
            if (!canLoadMore || isLoading || isLoadingMore || scenes.isEmpty()) {
                false
            } else {
                val lastVisible = gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                lastVisible >= (scenes.size - 4).coerceAtLeast(0)
            }
        }
    }

    LaunchedEffect(shouldTriggerLoadMore) {
        if (shouldTriggerLoadMore) {
            onLoadMore()
        }
    }

    val headerTitle = if (isSexMexFeed) {
        "SexMex - ${sexMexSortMode.displayName}"
    } else {
        catalogType.title
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = palette.bg,
        topBar = {
            AppTophead(
                title = headerTitle,
                navIconType = NavIconType.BACK,
                onNavClick = onBack,
                showBorder = false,
                actions = {
                    if (isSexMexFeed) {
                        Box(
                            modifier = Modifier
                                .padding(end = 8.dp)
                                .size(48.dp)
                                .clip(CircleShape)
                                .clickable { showSexMexSortSheet = true }
                                .testTag("sexmex_catalog_sort_button"),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = appIcon(AppIconRole.SORT),
                                contentDescription = "Sort SexMex",
                                tint = palette.textPrimary,
                                modifier = Modifier.size(22.dp)
                            )
                        }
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
                isLoading && scenes.isEmpty() -> {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(2),
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 120.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        items(6) {
                            CompactCatalogLinkCardSkeleton(
                                modifier = Modifier.fillMaxWidth(),
                                isJavStash = isJavFeed
                            )
                        }
                    }
                }

                else -> {
                    val gridAlpha by animateFloatAsState(
                        targetValue = if (isLoading && scenes.isNotEmpty()) 0.65f else 1f,
                        animationSpec = tween(durationMillis = 180),
                        label = "catalog_feed_grid_alpha"
                    )
                    LazyVerticalGrid(
                        state = gridState,
                        columns = GridCells.Fixed(2),
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer { alpha = gridAlpha }
                            .testTag("catalog_feed_grid"),
                        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 120.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        items(scenes, key = { it.id }) { scene ->
                            val cardKey = "feed_${scene.id}"
                            val isSaved = remember(savedSceneKeys, scene.id, scene.title) {
                                savedSceneKeys.contains(scene.id) ||
                                    savedSceneKeys.contains(scene.id.lowercase()) ||
                                    savedSceneKeys.contains("title:${scene.title.trim().lowercase()}")
                            }
                            val isSaving = savingSceneIds.contains(scene.id)

                            if (catalogType == CatalogFeedType.PORNHUB) {
                                LaunchedEffect(scene.id) {
                                    viewModel.enrichHomePornhubSceneIfNeeded(scene.id)
                                }
                            }

                            CompactCatalogLinkCard(
                                scene = scene,
                                isDirectVideoSource = catalogType.isDirectVideo,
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
                                    viewModel.openHomeCatalogStudio(scene)
                                },
                                onCardClick = if (!catalogType.isDirectVideo) {
                                    { viewModel.navigateTo(ScreenState.StashSceneDetails(scene)) }
                                } else null,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .animateItem()
                            )
                        }

                        if (isLoadingMore) {
                            items(2) {
                                CompactCatalogLinkCardSkeleton(
                                    modifier = Modifier.fillMaxWidth(),
                                    isJavStash = isJavFeed
                                )
                            }
                        }
                    }
                }
            }

            // Smooth non-blocking progress indicator while switching sort with existing items visible
            androidx.compose.animation.AnimatedVisibility(
                visible = isLoading && scenes.isNotEmpty(),
                enter = fadeIn(tween(180)),
                exit = fadeOut(tween(180)),
                modifier = Modifier.align(Alignment.TopCenter)
            ) {
                LinearProgressIndicator(
                    color = accent,
                    trackColor = accent.copy(alpha = 0.16f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.5.dp)
                )
            }
        }
    }

    if (showSexMexSortSheet && isSexMexFeed) {
        val sortSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showSexMexSortSheet = false },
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
            },
            modifier = Modifier.testTag("sexmex_sort_bottom_sheet")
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
                        text = "Sort by",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = palette.textPrimary
                    )
                    AnimatedVisibility(
                        visible = sexMexSortMode != SexMexSortMode.LEAST,
                        enter = fadeIn(tween(150)),
                        exit = fadeOut(tween(150))
                    ) {
                        Box(
                            modifier = Modifier
                                .height(48.dp)
                                .defaultMinSize(minWidth = 48.dp)
                                .clip(CircleShape)
                                .clickable {
                                    viewModel.setHomeSexMexSortMode(SexMexSortMode.LEAST)
                                }
                                .padding(horizontal = 12.dp)
                                .testTag("sexmex_sort_reset_button"),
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
                    SexMexSortMode.entries.forEach { mode ->
                        val isSelected = sexMexSortMode == mode
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(
                                    if (isSelected) accent.copy(alpha = 0.12f) else Color.Transparent
                                )
                                .clickable {
                                    showSexMexSortSheet = false
                                    if (sexMexSortMode != mode) {
                                        viewModel.setHomeSexMexSortMode(mode)
                                    }
                                }
                                .defaultMinSize(minHeight = 48.dp)
                                .padding(horizontal = 14.dp, vertical = 10.dp)
                                .testTag("sexmex_sort_option_${mode.name.lowercase()}"),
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
            }
        }
    }
}

private data class Quintuple<A, B, C, D, E>(
    val first: A,
    val second: B,
    val third: C,
    val fourth: D,
    val fifth: E
)
