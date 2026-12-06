package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.network.OnlyhavenCreator
import com.example.network.OnlyhavenSavedPost
import com.example.ui.MainViewModel
import com.example.ui.ScreenState
import com.example.ui.components.AppMotion
import com.example.ui.components.GroupedCard
import com.example.ui.components.LocalBottomSheetDismiss
import com.example.ui.components.OnlyhavenMediaGridItem
import com.example.ui.components.OnlyhavenModelRow
import com.example.ui.components.OnlyhavenPreviewOverlay
import com.example.ui.components.ScrollToTopButton
import com.example.ui.components.SettingsBottomSheetOptionRow
import com.example.ui.components.SettingsDivider
import com.example.ui.components.SettingsModalBottomSheet
import com.example.ui.components.SettingsSectionHeader
import com.example.ui.components.SettingsTokens
import com.example.ui.components.rememberRestorableLazyGridState
import com.example.ui.components.rememberRestorableLazyListState
import com.example.ui.components.rememberSettingsColors
import com.example.ui.components.scrollToTopAndReset
import com.example.ui.theme.LocalAccentColor
import com.example.ui.theme.LocalVaultPalette
import com.example.ui.theme.icons.AppIconRole
import com.example.ui.theme.icons.appIcon
import kotlinx.coroutines.launch

enum class SavedSortOption(val label: String) {
    RECENTLY_ADDED("Recently Added"),
    OLDEST_ADDED("Oldest Added"),
    NAME_ASC("Name (A–Z)"),
    NAME_DESC("Name (Z–A)"),
    MOST_POSTS("Most Posts")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SavedCreatorsScreen(
    viewModel: MainViewModel
) {
    val palette = LocalVaultPalette.current
    val accent = LocalAccentColor.current
    val settingsColors = rememberSettingsColors()
    val coroutineScope = rememberCoroutineScope()

    val allSavedCreators by viewModel.savedOnlyhavenCreators.collectAsStateWithLifecycle()
    val allSavedPosts by viewModel.savedOnlyhavenPosts.collectAsStateWithLifecycle()
    val savedCreators = remember(allSavedCreators) {
        allSavedCreators.filterNot { com.example.network.PawchiveScraper.isPawchiveCreator(it) }
    }
    val savedPosts = remember(allSavedPosts) {
        allSavedPosts.filterNot { com.example.network.PawchiveScraper.isPawchiveSavedPost(it) }
    }
    val currentSort by viewModel.savedSortOption.collectAsStateWithLifecycle()

    var selectedTab by remember { mutableIntStateOf(0) } // 0 = Model, 1 = Image, 2 = Video
    var searchQuery by remember { mutableStateOf("") }
    var isSearchExpanded by remember { mutableStateOf(false) }
    var showSortSheet by remember { mutableStateOf(false) }

    val filteredCreators = remember(savedCreators, searchQuery, currentSort) {
        val base = if (searchQuery.isBlank()) {
            savedCreators
        } else {
            val q = searchQuery.trim().lowercase()
            savedCreators.filter {
                it.name.lowercase().contains(q) ||
                    it.displayName.lowercase().contains(q) ||
                    it.service.lowercase().contains(q)
            }
        }
        when (currentSort) {
            SavedSortOption.RECENTLY_ADDED -> base.sortedByDescending { it.savedAt }
            SavedSortOption.OLDEST_ADDED -> base.sortedBy { it.savedAt }
            SavedSortOption.NAME_ASC -> base.sortedBy { it.displayName.ifBlank { it.name }.lowercase() }
            SavedSortOption.NAME_DESC -> base.sortedByDescending { it.displayName.ifBlank { it.name }.lowercase() }
            SavedSortOption.MOST_POSTS -> base.sortedByDescending { it.postCount }
        }
    }

    val filteredImages = remember(savedPosts, searchQuery, currentSort) {
        val base = savedPosts.filter { post ->
            val attachments = post.mediaItem.postAttachments.ifEmpty { listOf(post.mediaItem) }
            attachments.any { it.kind == "image" || it.kind == "gif" }
        }.let { list ->
            if (searchQuery.isBlank()) list else {
                val q = searchQuery.trim().lowercase()
                list.filter { post ->
                    post.creatorName.lowercase().contains(q) ||
                        post.creatorDisplayName.lowercase().contains(q) ||
                        post.mediaItem.postCaption.orEmpty().lowercase().contains(q) ||
                        post.mediaItem.originalFilename.lowercase().contains(q)
                }
            }
        }
        when (currentSort) {
            SavedSortOption.RECENTLY_ADDED -> base.sortedByDescending { it.savedAt }
            SavedSortOption.OLDEST_ADDED -> base.sortedBy { it.savedAt }
            SavedSortOption.NAME_ASC -> base.sortedBy { it.creatorDisplayName.ifBlank { it.creatorName }.lowercase() }
            SavedSortOption.NAME_DESC -> base.sortedByDescending { it.creatorDisplayName.ifBlank { it.creatorName }.lowercase() }
            SavedSortOption.MOST_POSTS -> base.sortedByDescending { it.mediaItem.totalAttachmentsCount }
        }
    }

    val filteredVideos = remember(savedPosts, searchQuery, currentSort) {
        val base = savedPosts.filter { post ->
            val attachments = post.mediaItem.postAttachments.ifEmpty { listOf(post.mediaItem) }
            attachments.any { it.kind == "video" }
        }.let { list ->
            if (searchQuery.isBlank()) list else {
                val q = searchQuery.trim().lowercase()
                list.filter { post ->
                    post.creatorName.lowercase().contains(q) ||
                        post.creatorDisplayName.lowercase().contains(q) ||
                        post.mediaItem.postCaption.orEmpty().lowercase().contains(q) ||
                        post.mediaItem.originalFilename.lowercase().contains(q)
                }
            }
        }
        when (currentSort) {
            SavedSortOption.RECENTLY_ADDED -> base.sortedByDescending { it.savedAt }
            SavedSortOption.OLDEST_ADDED -> base.sortedBy { it.savedAt }
            SavedSortOption.NAME_ASC -> base.sortedBy { it.creatorDisplayName.ifBlank { it.creatorName }.lowercase() }
            SavedSortOption.NAME_DESC -> base.sortedByDescending { it.creatorDisplayName.ifBlank { it.creatorName }.lowercase() }
            SavedSortOption.MOST_POSTS -> base.sortedByDescending { it.mediaItem.totalAttachmentsCount }
        }
    }

    val creatorsScrollKey = remember(searchQuery, currentSort) {
        "onlyhaven_saved_models_${currentSort.name}_${searchQuery.trim()}"
    }
    val creatorsListState = rememberRestorableLazyListState(
        scrollKey = creatorsScrollKey,
        viewModel = viewModel,
        itemCount = filteredCreators.size
    )
    val imagesScrollKey = remember(searchQuery, currentSort) {
        "onlyhaven_saved_images_${currentSort.name}_${searchQuery.trim()}"
    }
    val imagesGridState = rememberRestorableLazyGridState(
        scrollKey = imagesScrollKey,
        viewModel = viewModel,
        itemCount = filteredImages.size
    )
    val videosScrollKey = remember(searchQuery, currentSort) {
        "onlyhaven_saved_videos_${currentSort.name}_${searchQuery.trim()}"
    }
    val videosGridState = rememberRestorableLazyGridState(
        scrollKey = videosScrollKey,
        viewModel = viewModel,
        itemCount = filteredVideos.size
    )

    var selectedPreviewPost by remember { mutableStateOf<OnlyhavenSavedPost?>(null) }

    val selectedPreviewCreator = remember(selectedPreviewPost, savedCreators) {
        val post = selectedPreviewPost ?: return@remember null
        savedCreators.find { it.service == post.creatorService && it.id == post.creatorId }
            ?: OnlyhavenCreator(
                id = post.creatorId,
                name = post.creatorName,
                displayName = post.creatorDisplayName.ifBlank { post.creatorName },
                service = post.creatorService,
                profileUrl = "",
                avatarUrl = post.creatorAvatarUrl,
                headerUrl = ""
            )
    }

    BackHandler {
        when {
            selectedPreviewPost != null -> selectedPreviewPost = null
            isSearchExpanded || searchQuery.isNotEmpty() -> {
                searchQuery = ""
                isSearchExpanded = false
            }
            else -> viewModel.navigateBack()
        }
    }

    val statusBarTopPadding = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

    Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            containerColor = settingsColors.background,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            topBar = {
                val searchPlaceholder = when (selectedTab) {
                    0 -> "Search saved creators..."
                    1 -> "Search saved images..."
                    else -> "Search saved videos..."
                }
                OnlyhavenSettingsTopBar(
                    title = "Saved",
                    statusBarTopPadding = statusBarTopPadding,
                    isSearchExpanded = isSearchExpanded,
                    searchQuery = searchQuery,
                    onSearchQueryChange = { searchQuery = it },
                    onToggleSearch = {
                        if (isSearchExpanded) {
                            searchQuery = ""
                            isSearchExpanded = false
                        } else {
                            isSearchExpanded = true
                        }
                    },
                    onOpenSort = { showSortSheet = true },
                    onBack = { viewModel.navigateBack() },
                    searchPlaceholder = searchPlaceholder,
                    searchToggleTestTag = "saved_onlyhaven_search_toggle_button",
                    searchInputTestTag = "saved_onlyhaven_search_input",
                    colors = settingsColors
                )
            }
        ) { padding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(settingsColors.background)
                    .padding(padding),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Settings-styled 3-way segmented pill switcher (Model / Image / Video)
                val indicatorBias by animateFloatAsState(
                    targetValue = when (selectedTab) {
                        0 -> -1f
                        1 -> 0f
                        else -> 1f
                    },
                    animationSpec = AppMotion.DefaultFloatSpec,
                    label = "saved_onlyhaven_tab_bias"
                )

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 600.dp)
                        .padding(
                            start = SettingsTokens.PageGutter,
                            end = SettingsTokens.PageGutter,
                            top = 4.dp,
                            bottom = 12.dp
                        )
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(44.dp)
                            .clip(CircleShape)
                            .background(settingsColors.cardContainer)
                            .padding(4.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(1f / 3f)
                                .fillMaxHeight()
                                .align(BiasAlignment(indicatorBias, 0f))
                                .clip(CircleShape)
                                .background(settingsColors.buttonContainer)
                        )

                        Row(modifier = Modifier.fillMaxSize()) {
                            val tabs = listOf(
                                Triple(0, "Creator", AppIconRole.ACTOR),
                                Triple(1, "Image", AppIconRole.GALLERY),
                                Triple(2, "Video", AppIconRole.VIDEOCAM)
                            )
                            tabs.forEach { (index, label, iconRole) ->
                                val isSelected = selectedTab == index
                                val contentColor by animateColorAsState(
                                    targetValue = if (isSelected) settingsColors.textPrimary else settingsColors.textSecondary,
                                    animationSpec = AppMotion.DefaultColorSpec,
                                    label = "saved_tab_color_$index"
                                )
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight()
                                        .clip(CircleShape)
                                        .clickable(
                                            interactionSource = remember { MutableInteractionSource() },
                                            indication = null,
                                            onClick = { selectedTab = index }
                                        )
                                        .testTag("saved_tab_${label.lowercase()}"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(
                                            imageVector = appIcon(iconRole, isActive = isSelected),
                                            contentDescription = null,
                                            tint = contentColor,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Text(
                                            text = label,
                                            color = contentColor,
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                                            fontSize = 13.5.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Tab Content Area
                Box(modifier = Modifier.fillMaxSize()) {
                    AnimatedContent(
                        targetState = selectedTab,
                        transitionSpec = {
                            AppMotion.DefaultFadeIn togetherWith AppMotion.DefaultFadeOut
                        },
                        label = "saved_onlyhaven_tab_content",
                        modifier = Modifier.fillMaxSize()
                    ) { tab ->
                        when (tab) {
                            0 -> {
                                if (filteredCreators.isEmpty()) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .padding(horizontal = SettingsTokens.PageGutter, vertical = 20.dp),
                                        contentAlignment = Alignment.TopCenter
                                    ) {
                                        DirectoryEmptyStateCard(
                                            icon = appIcon(AppIconRole.HEART),
                                            title = if (searchQuery.isNotBlank()) "No matching saved creators" else "No saved creators yet",
                                            subtitle = if (searchQuery.isNotBlank()) {
                                                "Try searching with a different creator name or handle."
                                            } else {
                                                "Tap the heart button on any Onlyhaven creator to save them here."
                                            },
                                            colors = settingsColors,
                                            modifier = Modifier
                                                .widthIn(max = 600.dp)
                                                .testTag("saved_creators_empty_card")
                                        )
                                    }
                                } else {
                                    LazyColumn(
                                        state = creatorsListState,
                                        contentPadding = PaddingValues(
                                            start = SettingsTokens.PageGutter,
                                            end = SettingsTokens.PageGutter,
                                            top = 4.dp,
                                            bottom = 96.dp
                                        ),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .testTag("saved_creators_list")
                                    ) {
                                        item(key = "saved_models_header") {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .widthIn(max = 600.dp)
                                            ) {
                                                SettingsSectionHeader(
                                                    text = "Saved Creators (${filteredCreators.size}) · ${currentSort.label}"
                                                )
                                            }
                                        }

                                        itemsIndexed(
                                            items = filteredCreators,
                                            key = { _, creator -> "saved_${creator.service}_${creator.id}" }
                                        ) { index, creator ->
                                            OnlyhavenModelRow(
                                                creator = creator,
                                                palette = palette,
                                                accent = accent,
                                                circleBorderColor = settingsColors.divider,
                                                isSaved = true,
                                                onToggleSave = { viewModel.toggleSaveOnlyhavenCreator(creator) },
                                                onClick = { viewModel.navigateTo(ScreenState.OnlyhavenCreatorDetails(creator)) },
                                                itemShape = directoryGroupedItemShape(index, filteredCreators.size),
                                                colors = settingsColors,
                                                showDivider = index < filteredCreators.lastIndex,
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .widthIn(max = 600.dp)
                                                    .animateItem(
                                                        fadeInSpec = AppMotion.DefaultFloatSpec,
                                                        placementSpec = AppMotion.DefaultIntOffsetSpec,
                                                        fadeOutSpec = AppMotion.DefaultFloatSpec
                                                    )
                                            )
                                        }
                                    }
                                }
                            }

                            1 -> {
                                if (filteredImages.isEmpty()) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .padding(horizontal = SettingsTokens.PageGutter, vertical = 20.dp),
                                        contentAlignment = Alignment.TopCenter
                                    ) {
                                        DirectoryEmptyStateCard(
                                            icon = appIcon(AppIconRole.GALLERY),
                                            title = if (searchQuery.isNotBlank()) "No matching saved images" else "No saved images yet",
                                            subtitle = if (searchQuery.isNotBlank()) {
                                                "Try a different search query."
                                            } else {
                                                "Images you save from creator profiles will appear here."
                                            },
                                            colors = settingsColors,
                                            modifier = Modifier
                                                .widthIn(max = 600.dp)
                                                .testTag("saved_images_empty_card")
                                        )
                                    }
                                } else {
                                    LazyVerticalGrid(
                                        state = imagesGridState,
                                        columns = GridCells.Fixed(3),
                                        contentPadding = PaddingValues(top = 4.dp, bottom = 96.dp),
                                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                                        verticalArrangement = Arrangement.spacedBy(2.dp),
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .testTag("saved_images_grid")
                                    ) {
                                        items(
                                            items = filteredImages,
                                            key = { "saved_img_${it.id}" }
                                        ) { savedPost ->
                                            val attachments = savedPost.mediaItem.postAttachments.ifEmpty {
                                                listOf(savedPost.mediaItem)
                                            }
                                            val targetImg = attachments.firstOrNull {
                                                it.kind == "image" || it.kind == "gif"
                                            } ?: savedPost.mediaItem

                                            OnlyhavenMediaGridItem(
                                                mediaItem = savedPost.mediaItem,
                                                targetAttachment = targetImg,
                                                palette = palette,
                                                onClick = { selectedPreviewPost = savedPost },
                                                modifier = Modifier.testTag("saved_image_cell_${savedPost.id}")
                                            )
                                        }
                                    }
                                }
                            }

                            2 -> {
                                if (filteredVideos.isEmpty()) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .padding(horizontal = SettingsTokens.PageGutter, vertical = 20.dp),
                                        contentAlignment = Alignment.TopCenter
                                    ) {
                                        DirectoryEmptyStateCard(
                                            icon = appIcon(AppIconRole.VIDEOCAM),
                                            title = if (searchQuery.isNotBlank()) "No matching saved videos" else "No saved videos yet",
                                            subtitle = if (searchQuery.isNotBlank()) {
                                                "Try a different search query."
                                            } else {
                                                "Videos you save from creator profiles will appear here."
                                            },
                                            colors = settingsColors,
                                            modifier = Modifier
                                                .widthIn(max = 600.dp)
                                                .testTag("saved_videos_empty_card")
                                        )
                                    }
                                } else {
                                    LazyVerticalGrid(
                                        state = videosGridState,
                                        columns = GridCells.Fixed(3),
                                        contentPadding = PaddingValues(top = 4.dp, bottom = 96.dp),
                                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                                        verticalArrangement = Arrangement.spacedBy(2.dp),
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .testTag("saved_videos_grid")
                                    ) {
                                        items(
                                            items = filteredVideos,
                                            key = { "saved_vid_${it.id}" }
                                        ) { savedPost ->
                                            val attachments = savedPost.mediaItem.postAttachments.ifEmpty {
                                                listOf(savedPost.mediaItem)
                                            }
                                            val targetVid = attachments.firstOrNull {
                                                it.kind == "video"
                                            } ?: savedPost.mediaItem

                                            OnlyhavenMediaGridItem(
                                                mediaItem = savedPost.mediaItem,
                                                targetAttachment = targetVid,
                                                palette = palette,
                                                onClick = { selectedPreviewPost = savedPost },
                                                modifier = Modifier.testTag("saved_video_cell_${savedPost.id}")
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    val showScrollToTop by remember {
                        derivedStateOf {
                            when (selectedTab) {
                                0 -> creatorsListState.firstVisibleItemIndex > 2 ||
                                    (creatorsListState.firstVisibleItemIndex > 0 && creatorsListState.firstVisibleItemScrollOffset > 80)
                                1 -> imagesGridState.firstVisibleItemIndex > 5
                                else -> videosGridState.firstVisibleItemIndex > 5
                            }
                        }
                    }

                    ScrollToTopButton(
                        visible = showScrollToTop,
                        onClick = {
                            coroutineScope.launch {
                                when (selectedTab) {
                                    0 -> creatorsListState.scrollToTopAndReset(creatorsScrollKey, viewModel)
                                    1 -> imagesGridState.scrollToTopAndReset(imagesScrollKey, viewModel)
                                    else -> videosGridState.scrollToTopAndReset(videosScrollKey, viewModel)
                                }
                            }
                        },
                        modifier = Modifier.align(Alignment.BottomEnd),
                        size = 42.dp,
                        bottomPadding = 28.dp,
                        endPadding = 18.dp
                    )
                }
            }
        }

        if (selectedPreviewCreator != null && selectedPreviewPost != null) {
            val postItem = selectedPreviewPost!!.mediaItem
            val postAttachments = postItem.postAttachments.ifEmpty { listOf(postItem) }
            val initialAttachmentIndex = when (selectedTab) {
                1 -> postAttachments.indexOfFirst { it.kind == "image" || it.kind == "gif" }.coerceAtLeast(0)
                2 -> postAttachments.indexOfFirst { it.kind == "video" }.coerceAtLeast(0)
                else -> 0
            }
            OnlyhavenPreviewOverlay(
                parentPost = postItem,
                creator = selectedPreviewCreator,
                initialIndex = initialAttachmentIndex,
                onDismiss = { selectedPreviewPost = null },
                viewModel = viewModel,
                onCreatorClick = { targetCreator ->
                    selectedPreviewPost = null
                    viewModel.navigateTo(ScreenState.OnlyhavenCreatorDetails(targetCreator))
                }
            )
        }

        if (showSortSheet) {
            val sortSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
            SettingsModalBottomSheet(
                title = "Sort Saved",
                onDismissRequest = { showSortSheet = false },
                sheetState = sortSheetState,
                colors = settingsColors,
                trailingAction = if (currentSort != SavedSortOption.RECENTLY_ADDED) {
                    {
                        val animatedDismiss = LocalBottomSheetDismiss.current ?: { showSortSheet = false }
                        Box(
                            modifier = Modifier
                                .height(36.dp)
                                .clip(CircleShape)
                                .background(settingsColors.buttonContainer)
                                .clickable {
                                    viewModel.savedSortOption.value = SavedSortOption.RECENTLY_ADDED
                                    animatedDismiss()
                                }
                                .padding(horizontal = 14.dp)
                                .testTag("saved_onlyhaven_sort_reset_button"),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "Reset",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = accent
                            )
                        }
                    }
                } else null,
                modifier = Modifier.testTag("saved_onlyhaven_sort_bottom_sheet")
            ) {
                val animatedDismiss = LocalBottomSheetDismiss.current ?: { showSortSheet = false }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                ) {
                    GroupedCard(colors = settingsColors) {
                        SavedSortOption.entries.forEachIndexed { index, option ->
                            if (index > 0) {
                                SettingsDivider(colors = settingsColors)
                            }
                            SettingsBottomSheetOptionRow(
                                title = option.label,
                                selected = currentSort == option,
                                colors = settingsColors,
                                modifier = Modifier.testTag("saved_sort_option_${option.name.lowercase()}"),
                                onClick = {
                                    viewModel.savedSortOption.value = option
                                    animatedDismiss()
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}
