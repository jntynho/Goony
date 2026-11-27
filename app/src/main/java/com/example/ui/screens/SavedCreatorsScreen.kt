package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.network.OnlyhavenCreator
import com.example.network.OnlyhavenSavedPost
import com.example.ui.MainViewModel
import com.example.ui.ScreenState
import com.example.ui.components.AppTophead
import com.example.ui.components.NavIconType
import com.example.ui.components.OnlyhavenMediaGridItem
import com.example.ui.components.OnlyhavenModelRow
import com.example.ui.components.OnlyhavenPreviewOverlay
import com.example.ui.components.ScrollToTopButton
import com.example.ui.components.scrollToTopAndReset
import com.example.ui.components.vaultTopGlow
import com.example.ui.theme.LocalAccentColor
import com.example.ui.theme.LocalVaultPalette
import com.example.ui.theme.icons.AppIconRole
import com.example.ui.theme.icons.appIcon
import kotlinx.coroutines.launch

enum class SavedTab {
    MODELS,
    IMAGES,
    VIDEOS;

    companion object {
        val CREATORS get() = MODELS
    }
}

enum class SavedSortOption(val displayName: String) {
    A_Z("A-z"),
    Z_A("Z-a"),
    RECENTLY_ADDED("Recently Added"),
    OLDEST_ADDED("Oldest Added")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SavedCreatorsScreen(
    viewModel: MainViewModel,
    modifier: Modifier = Modifier
) {
    val palette = LocalVaultPalette.current
    val accent = LocalAccentColor.current
    val savedCreators by viewModel.savedOnlyhavenCreators.collectAsStateWithLifecycle()
    val savedKeys by viewModel.savedCreatorKeys.collectAsStateWithLifecycle()
    val savedPosts by viewModel.savedOnlyhavenPosts.collectAsStateWithLifecycle()
    val coroutineScope = rememberCoroutineScope()
    var selectedTab by remember { mutableStateOf(SavedTab.MODELS) }
    val sortOption by viewModel.savedSortOption.collectAsStateWithLifecycle()
    var showSortMenu by remember { mutableStateOf(false) }

    // Fallback: If switching from Model with A-z or Z-a to Image/Video, reset to Recently Added
    LaunchedEffect(selectedTab) {
        if ((selectedTab == SavedTab.IMAGES || selectedTab == SavedTab.VIDEOS) &&
            (sortOption == SavedSortOption.A_Z || sortOption == SavedSortOption.Z_A)
        ) {
            viewModel.savedSortOption.value = SavedSortOption.RECENTLY_ADDED
        }
    }

    // Filter Images and Videos from savedPosts
    val savedImages = remember(savedPosts) {
        savedPosts.filter { post ->
            post.mediaItem.kind == "image" || post.mediaItem.postAttachments.any { it.kind == "image" }
        }
    }

    val savedVideos = remember(savedPosts) {
        savedPosts.filter { post ->
            post.mediaItem.kind == "video" || post.mediaItem.postAttachments.any { it.kind == "video" }
        }
    }

    val modelsListState = com.example.ui.components.rememberRestorableLazyListState(
        scrollKey = "onlyhaven_saved_models_list",
        viewModel = viewModel,
        itemCount = savedCreators.size,
        resetKey = sortOption
    )
    val imagesGridState = com.example.ui.components.rememberRestorableLazyGridState(
        scrollKey = "onlyhaven_saved_images_grid",
        viewModel = viewModel,
        itemCount = savedImages.size,
        resetKey = sortOption
    )
    val videosGridState = com.example.ui.components.rememberRestorableLazyGridState(
        scrollKey = "onlyhaven_saved_videos_grid",
        viewModel = viewModel,
        itemCount = savedVideos.size,
        resetKey = sortOption
    )

    // Sort Models
    val sortedCreators = remember(savedCreators, sortOption) {
        when (sortOption) {
            SavedSortOption.A_Z -> savedCreators.sortedBy { (it.displayName.ifBlank { it.name }).lowercase() }
            SavedSortOption.Z_A -> savedCreators.sortedByDescending { (it.displayName.ifBlank { it.name }).lowercase() }
            SavedSortOption.RECENTLY_ADDED -> savedCreators.sortedByDescending { it.savedAt }
            SavedSortOption.OLDEST_ADDED -> savedCreators.sortedBy { it.savedAt }
        }
    }

    // Sort Images
    val sortedImages = remember(savedImages, sortOption) {
        when (sortOption) {
            SavedSortOption.OLDEST_ADDED -> savedImages.sortedBy { it.savedAt }
            else -> savedImages.sortedByDescending { it.savedAt }
        }
    }

    // Sort Videos
    val sortedVideos = remember(savedVideos, sortOption) {
        when (sortOption) {
            SavedSortOption.OLDEST_ADDED -> savedVideos.sortedBy { it.savedAt }
            else -> savedVideos.sortedByDescending { it.savedAt }
        }
    }

    // Preview state for saved posts
    var selectedPreviewPost by remember { mutableStateOf<OnlyhavenSavedPost?>(null) }
    var initialPreviewIndex by remember { mutableIntStateOf(0) }

    BackHandler {
        if (selectedPreviewPost != null) {
            selectedPreviewPost = null
        } else {
            viewModel.navigateBack()
        }
    }

    val isLight = palette.name.equals("light", ignoreCase = true)
    val circleBorderColor = if (isLight) Color.Black else Color.White

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = palette.bg,
        contentWindowInsets = WindowInsets.statusBars,
        topBar = {
            Column(modifier = Modifier.fillMaxWidth()) {
                AppTophead(
                    title = "Saved",
                    navIconType = NavIconType.BACK,
                    onNavClick = { viewModel.navigateBack() },
                    showBorder = false,
                    actions = {
                        IconButton(
                            onClick = { showSortMenu = true },
                            modifier = Modifier.testTag("sort_saved_button")
                        ) {
                            Icon(
                                imageVector = appIcon(AppIconRole.SORT),
                                contentDescription = "Sort",
                                tint = palette.textPrimary
                            )
                        }
                    }
                )

                // Tab Switcher Row (Model vs Image vs Video)
                val indicatorBias by animateFloatAsState(
                    targetValue = when (selectedTab) {
                        SavedTab.MODELS -> -1f
                        SavedTab.IMAGES -> 0f
                        SavedTab.VIDEOS -> 1f
                    },
                    animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing),
                    label = "saved_tab_indicator_bias"
                )

                val modelsTabColor by animateColorAsState(
                    targetValue = if (selectedTab == SavedTab.MODELS) accent else palette.textSecondary,
                    animationSpec = tween(durationMillis = 180),
                    label = "models_tab_color"
                )
                val imagesTabColor by animateColorAsState(
                    targetValue = if (selectedTab == SavedTab.IMAGES) accent else palette.textSecondary,
                    animationSpec = tween(durationMillis = 180),
                    label = "images_tab_color"
                )
                val videosTabColor by animateColorAsState(
                    targetValue = if (selectedTab == SavedTab.VIDEOS) accent else palette.textSecondary,
                    animationSpec = tween(durationMillis = 180),
                    label = "videos_tab_color"
                )

                Column(modifier = Modifier.fillMaxWidth()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                    ) {
                        Row(modifier = Modifier.fillMaxSize()) {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null,
                                        onClick = { selectedTab = SavedTab.MODELS }
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "Model (${savedCreators.size})",
                                    fontWeight = if (selectedTab == SavedTab.MODELS) FontWeight.Bold else FontWeight.SemiBold,
                                    color = modelsTabColor,
                                    fontSize = 14.sp
                                )
                            }

                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null,
                                        onClick = { selectedTab = SavedTab.IMAGES }
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "Image (${savedImages.size})",
                                    fontWeight = if (selectedTab == SavedTab.IMAGES) FontWeight.Bold else FontWeight.SemiBold,
                                    color = imagesTabColor,
                                    fontSize = 14.sp
                                )
                            }

                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null,
                                        onClick = { selectedTab = SavedTab.VIDEOS }
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "Video (${savedVideos.size})",
                                    fontWeight = if (selectedTab == SavedTab.VIDEOS) FontWeight.Bold else FontWeight.SemiBold,
                                    color = videosTabColor,
                                    fontSize = 14.sp
                                )
                            }
                        }

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(3.dp)
                                .align(Alignment.BottomCenter)
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(1f / 3f)
                                    .fillMaxHeight()
                                    .align(BiasAlignment(indicatorBias, 0f))
                                    .background(accent)
                            )
                        }
                    }
                }
            }
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            Crossfade(
                targetState = selectedTab,
                animationSpec = tween(durationMillis = 180),
                label = "saved_creators_tab_crossfade"
            ) { activeTab ->
                when (activeTab) {
                    SavedTab.MODELS -> {
                        if (sortedCreators.isEmpty()) {
                            EmptySavedState(itemType = "Model", palette = palette)
                        } else {
                            LazyColumn(
                                state = modelsListState,
                                contentPadding = PaddingValues(top = 6.dp, bottom = 116.dp),
                                modifier = Modifier.fillMaxSize()
                            ) {
                                itemsIndexed(
                                    items = sortedCreators,
                                    key = { _, creator -> "saved_${creator.service}_${creator.id}" }
                                ) { index, creator ->
                                    val isSaved = savedKeys.contains("${creator.service}_${creator.id}")
                                    OnlyhavenModelRow(
                                        creator = creator,
                                        palette = palette,
                                        accent = accent,
                                        circleBorderColor = circleBorderColor,
                                        isSaved = isSaved,
                                        onToggleSave = { viewModel.toggleSaveOnlyhavenCreator(creator) },
                                        onClick = { viewModel.navigateTo(ScreenState.OnlyhavenCreatorDetails(creator)) },
                                        showDivider = index < sortedCreators.lastIndex,
                                        modifier = Modifier.animateItem()
                                    )
                                }
                            }
                        }
                    }
                    SavedTab.IMAGES -> {
                        if (sortedImages.isEmpty()) {
                            EmptySavedState(itemType = "Image", palette = palette)
                        } else {
                            LazyVerticalGrid(
                                state = imagesGridState,
                                columns = GridCells.Fixed(3),
                                contentPadding = PaddingValues(top = 8.dp, bottom = 116.dp, start = 2.dp, end = 2.dp),
                                horizontalArrangement = Arrangement.spacedBy(2.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                                modifier = Modifier.fillMaxSize()
                            ) {
                                items(sortedImages, key = { "saved_img_${it.id}" }) { post ->
                                    OnlyhavenMediaGridItem(
                                        mediaItem = post.mediaItem,
                                        targetAttachment = post.mediaItem,
                                        palette = palette,
                                        onClick = {
                                            initialPreviewIndex = 0
                                            selectedPreviewPost = post
                                        }
                                    )
                                }
                            }
                        }
                    }
                    SavedTab.VIDEOS -> {
                        if (sortedVideos.isEmpty()) {
                            EmptySavedState(itemType = "Video", palette = palette)
                        } else {
                            LazyVerticalGrid(
                                state = videosGridState,
                                columns = GridCells.Fixed(3),
                                contentPadding = PaddingValues(top = 8.dp, bottom = 116.dp, start = 2.dp, end = 2.dp),
                                horizontalArrangement = Arrangement.spacedBy(2.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                                modifier = Modifier.fillMaxSize()
                            ) {
                                items(sortedVideos, key = { "saved_vid_${it.id}" }) { post ->
                                    OnlyhavenMediaGridItem(
                                        mediaItem = post.mediaItem,
                                        targetAttachment = post.mediaItem,
                                        palette = palette,
                                        onClick = {
                                            initialPreviewIndex = 0
                                            selectedPreviewPost = post
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            val showScrollToTop by remember(selectedTab, modelsListState, imagesGridState, videosGridState) {
                derivedStateOf {
                    when (selectedTab) {
                        SavedTab.MODELS -> modelsListState.firstVisibleItemIndex > 2 ||
                            (modelsListState.firstVisibleItemIndex > 0 && modelsListState.firstVisibleItemScrollOffset > 80)
                        SavedTab.IMAGES -> imagesGridState.firstVisibleItemIndex > 2 ||
                            (imagesGridState.firstVisibleItemIndex > 0 && imagesGridState.firstVisibleItemScrollOffset > 80)
                        SavedTab.VIDEOS -> videosGridState.firstVisibleItemIndex > 2 ||
                            (videosGridState.firstVisibleItemIndex > 0 && videosGridState.firstVisibleItemScrollOffset > 80)
                    }
                }
            }

            ScrollToTopButton(
                visible = showScrollToTop,
                onClick = {
                    coroutineScope.launch {
                        when (selectedTab) {
                            SavedTab.MODELS -> modelsListState.scrollToTopAndReset("onlyhaven_saved_models_list", viewModel)
                            SavedTab.IMAGES -> imagesGridState.scrollToTopAndReset("onlyhaven_saved_images_grid", viewModel)
                            SavedTab.VIDEOS -> videosGridState.scrollToTopAndReset("onlyhaven_saved_videos_grid", viewModel)
                        }
                    }
                },
                modifier = Modifier.align(Alignment.BottomEnd),
                bottomPadding = 96.dp,
                endPadding = 16.dp
            )
        }
    }

    // Full-Screen Preview Overlay for Saved Posts
    OnlyhavenPreviewOverlay(
        parentPost = selectedPreviewPost?.mediaItem,
        creator = OnlyhavenCreator(
            id = selectedPreviewPost?.creatorId ?: "",
            name = selectedPreviewPost?.creatorName ?: "",
            displayName = selectedPreviewPost?.creatorDisplayName ?: selectedPreviewPost?.creatorName ?: "",
            service = selectedPreviewPost?.creatorService ?: "",
            profileUrl = "",
            avatarUrl = selectedPreviewPost?.creatorAvatarUrl ?: "",
            headerUrl = ""
        ),
        initialIndex = initialPreviewIndex,
        onDismiss = { selectedPreviewPost = null },
        viewModel = viewModel
    )

    if (showSortMenu) {
        val sortSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        val defaultSortForTab = if (selectedTab == SavedTab.MODELS) SavedSortOption.A_Z else SavedSortOption.RECENTLY_ADDED
        val savedOptions = if (selectedTab == SavedTab.MODELS) {
            listOf(
                SavedSortOption.A_Z,
                SavedSortOption.Z_A,
                SavedSortOption.RECENTLY_ADDED,
                SavedSortOption.OLDEST_ADDED
            )
        } else {
            listOf(
                SavedSortOption.RECENTLY_ADDED,
                SavedSortOption.OLDEST_ADDED
            )
        }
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
                        text = "Sort by",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = palette.textPrimary
                    )
                    AnimatedVisibility(
                        visible = sortOption != defaultSortForTab,
                        enter = fadeIn(tween(150)),
                        exit = fadeOut(tween(150))
                    ) {
                        Box(
                            modifier = Modifier
                                .height(48.dp)
                                .defaultMinSize(minWidth = 48.dp)
                                .clip(CircleShape)
                                .clickable {
                                    viewModel.savedSortOption.value = defaultSortForTab
                                }
                                .padding(horizontal = 12.dp)
                                .testTag("saved_creators_sort_reset_button"),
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
                    savedOptions.forEach { mode ->
                        val isSelected = sortOption == mode
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(
                                    if (isSelected) accent.copy(alpha = 0.12f) else Color.Transparent
                                )
                                .clickable {
                                    showSortMenu = false
                                    if (sortOption != mode) {
                                        viewModel.savedSortOption.value = mode
                                    }
                                }
                                .defaultMinSize(minHeight = 48.dp)
                                .padding(horizontal = 14.dp, vertical = 10.dp)
                                .testTag("saved_creators_sort_option_${mode.name.lowercase()}"),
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
fun EmptySavedState(
    itemType: String,
    palette: com.example.ui.theme.VaultPalette
) {
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = "No saved yet",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = palette.textPrimary,
                fontSize = 18.sp
            )
            Text(
                text = itemType,
                style = MaterialTheme.typography.bodyMedium,
                color = palette.textSecondary,
                fontSize = 14.sp
            )
        }
    }
}


