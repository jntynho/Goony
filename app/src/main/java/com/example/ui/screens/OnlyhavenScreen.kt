package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.network.OnlyhavenCreator
import com.example.network.OnlyhavenPopularPeriod
import com.example.network.OnlyhavenPopularPost
import com.example.network.OnlyhavenPostTypeFilter
import com.example.network.OnlyhavenServiceFilter
import com.example.network.OnlyhavenSortMode
import com.example.ui.MainViewModel
import com.example.ui.ScreenState
import com.example.ui.components.AppLottieLoadingAnimation
import com.example.ui.components.OnlyhavenCreatorCarouselCard
import com.example.ui.components.OnlyhavenModelCard
import com.example.ui.components.OnlyhavenPopularPostCard
import com.example.ui.components.OnlyhavenPreviewOverlay
import com.example.ui.components.OnlyhavenSortBottomSheet
import com.example.ui.components.SearchableTophead
import com.example.ui.components.ShimmerBrush
import com.example.ui.components.vaultTopGlow
import com.example.ui.theme.LocalAccentColor
import com.example.ui.theme.LocalVaultPalette
import com.example.ui.theme.icons.AppIconRole
import com.example.ui.theme.icons.appIcon

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OnlyhavenScreen(
    viewModel: MainViewModel,
    onOpenDrawer: () -> Unit = {}
) {
    val palette = LocalVaultPalette.current
    val accent = LocalAccentColor.current

    // Creators catalogue state
    val creators by viewModel.onlyhavenCreators.collectAsStateWithLifecycle()
    val searchQuery by viewModel.onlyhavenSearchQuery.collectAsStateWithLifecycle()
    val currentSort by viewModel.onlyhavenSortMode.collectAsStateWithLifecycle()
    val isCreatorsLoading by viewModel.isOnlyhavenLoading.collectAsStateWithLifecycle()
    val isCreatorsLoadingMore by viewModel.isOnlyhavenLoadingMore.collectAsStateWithLifecycle()
    val creatorsCanLoadMore by viewModel.onlyhavenCanLoadMore.collectAsStateWithLifecycle()
    val creatorsCurrentPage by viewModel.onlyhavenCurrentPage.collectAsStateWithLifecycle()
    val creatorsError by viewModel.onlyhavenErrorMessage.collectAsStateWithLifecycle()
    val savedCreatorKeys by viewModel.savedCreatorKeys.collectAsStateWithLifecycle()

    // Posts Popular catalogue state
    val popularPosts by viewModel.onlyhavenPopularPosts.collectAsStateWithLifecycle()
    val isPopularLoading by viewModel.isOnlyhavenPopularLoading.collectAsStateWithLifecycle()
    val isPopularLoadingMore by viewModel.isOnlyhavenPopularLoadingMore.collectAsStateWithLifecycle()
    val popularCanLoadMore by viewModel.onlyhavenPopularCanLoadMore.collectAsStateWithLifecycle()
    val popularCurrentPage by viewModel.onlyhavenPopularCurrentPage.collectAsStateWithLifecycle()
    val popularError by viewModel.onlyhavenPopularErrorMessage.collectAsStateWithLifecycle()
    val popularPeriod by viewModel.onlyhavenPopularPeriod.collectAsStateWithLifecycle()
    val popularService by viewModel.onlyhavenPopularService.collectAsStateWithLifecycle()
    val popularType by viewModel.onlyhavenPopularType.collectAsStateWithLifecycle()
    val savedPostKeys by viewModel.savedPostKeys.collectAsStateWithLifecycle()

    var showSortMenu by remember { mutableStateOf(false) }
    var isSearchExpanded by remember { mutableStateOf(searchQuery.isNotEmpty()) }
    var isManualRefreshing by remember { mutableStateOf(false) }

    var selectedPreviewPost by remember { mutableStateOf<OnlyhavenPopularPost?>(null) }
    var initialPreviewIndex by remember { mutableIntStateOf(0) }

    LaunchedEffect(Unit) {
        if (creators.isEmpty() && !isCreatorsLoading) {
            viewModel.loadOnlyhavenCreators(query = searchQuery, page = 1)
        }
        if (popularPosts.isEmpty() && !isPopularLoading) {
            viewModel.loadOnlyhavenPopularPosts(page = 1)
        }
    }

    LaunchedEffect(isCreatorsLoading, isPopularLoading) {
        if (!isCreatorsLoading && !isPopularLoading) {
            isManualRefreshing = false
        }
    }

    val isSearchMode = searchQuery.trim().isNotEmpty()

    BackHandler(enabled = selectedPreviewPost != null || isSearchExpanded || isSearchMode) {
        when {
            selectedPreviewPost != null -> selectedPreviewPost = null
            isSearchMode -> viewModel.setOnlyhavenSearchQuery("")
            else -> isSearchExpanded = false
        }
    }

    val isLight = palette.name.equals("light", ignoreCase = true)
    val circleBorderColor = if (isLight) Color.Black else Color.White
    val pullToRefreshState = rememberPullToRefreshState()

    val creatorsRowState = com.example.ui.components.rememberRestorableCarouselState(
        scrollKey = "onlyhaven_home_creators_row",
        viewModel = viewModel,
        itemCount = creators.size,
        isLoading = isCreatorsLoading
    )
    val popularRowState = com.example.ui.components.rememberRestorableCarouselState(
        scrollKey = "onlyhaven_home_popular_row",
        viewModel = viewModel,
        itemCount = popularPosts.size,
        isLoading = isPopularLoading
    )

    // Horizontal pagination inside Creators carousel
    val shouldLoadMoreCreators by remember(creatorsRowState, creators.size, creatorsCanLoadMore, isCreatorsLoading, isCreatorsLoadingMore) {
        derivedStateOf {
            !isSearchMode && creatorsCanLoadMore && !isCreatorsLoading && !isCreatorsLoadingMore && creators.isNotEmpty() &&
                (creatorsRowState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) >= (creators.size - 4).coerceAtLeast(0)
        }
    }
    LaunchedEffect(shouldLoadMoreCreators) {
        if (shouldLoadMoreCreators) {
            viewModel.loadOnlyhavenCreators(query = searchQuery, page = creatorsCurrentPage + 1, append = true)
        }
    }

    // Horizontal pagination inside Posts Popular carousel
    val shouldLoadMorePopular by remember(popularRowState, popularPosts.size, popularCanLoadMore, isPopularLoading, isPopularLoadingMore) {
        derivedStateOf {
            popularCanLoadMore && !isPopularLoading && !isPopularLoadingMore && popularPosts.isNotEmpty() &&
                (popularRowState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) >= (popularPosts.size - 4).coerceAtLeast(0)
        }
    }
    LaunchedEffect(shouldLoadMorePopular) {
        if (shouldLoadMorePopular) {
            viewModel.loadOnlyhavenPopularPosts(page = popularCurrentPage + 1, append = true)
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            containerColor = palette.bg,
            contentWindowInsets = WindowInsets.statusBars,
            topBar = {
                SearchableTophead(
                    title = "Onlyhaven",
                    searchQuery = searchQuery,
                    onSearchQueryChange = { viewModel.setOnlyhavenSearchQuery(it) },
                    isSearchExpanded = isSearchExpanded,
                    onSearchExpandedChange = { isSearchExpanded = it },
                    placeholder = "Search model (e.g. demon_mika)...",
                    testTag = "search_models_input",
                    onBack = { viewModel.navigateBack() },
                    showBorder = false,
                    actions = {
                        IconButton(
                            onClick = { viewModel.navigateTo(ScreenState.OnlyhavenSavedCreators) },
                            modifier = Modifier.testTag("saved_models_head_button")
                        ) {
                            Icon(
                                imageVector = appIcon(AppIconRole.HEART, isActive = true),
                                contentDescription = "Saved Models",
                                tint = palette.textPrimary,
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        IconButton(
                            onClick = { showSortMenu = true },
                            modifier = Modifier.testTag("sort_models_button")
                        ) {
                            Icon(
                                imageVector = appIcon(AppIconRole.SORT, isActive = currentSort != OnlyhavenSortMode.POPULARITY),
                                contentDescription = "Sort Models",
                                tint = palette.textPrimary
                            )
                        }

                        IconButton(
                            onClick = { isSearchExpanded = true },
                            modifier = Modifier.testTag("search_creators_action_button")
                        ) {
                            Icon(
                                imageVector = appIcon(AppIconRole.SEARCH),
                                contentDescription = "Search",
                                tint = palette.textPrimary
                            )
                        }
                    }
                )
            }
        ) { padding ->
            PullToRefreshBox(
                isRefreshing = isManualRefreshing,
                onRefresh = {
                    isManualRefreshing = true
                    viewModel.loadOnlyhavenCreators(query = searchQuery, page = 1, append = false)
                    if (!isSearchMode) {
                        viewModel.loadOnlyhavenPopularPosts(page = 1, append = false)
                    }
                },
                state = pullToRefreshState,
                indicator = {
                    PullToRefreshDefaults.Indicator(
                        state = pullToRefreshState,
                        isRefreshing = isManualRefreshing,
                        color = accent,
                        containerColor = palette.cardBg,
                        modifier = Modifier.align(Alignment.TopCenter)
                    )
                },
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
            ) {
                if (isSearchMode) {
                    // Instant search results list for Creators
                    if (isCreatorsLoading && creators.isEmpty()) {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            AppLottieLoadingAnimation(modifier = Modifier.size(64.dp))
                        }
                    } else if (creatorsError != null && creators.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = creatorsError ?: "Failed to connect to Onlyhaven",
                                    color = palette.textSecondary,
                                    fontSize = 15.sp
                                )
                                Spacer(modifier = Modifier.height(14.dp))
                                Button(
                                    onClick = { viewModel.loadOnlyhavenCreators(query = searchQuery, page = 1) },
                                    colors = ButtonDefaults.buttonColors(containerColor = accent)
                                ) {
                                    Text("Retry", color = Color.White)
                                }
                            }
                        }
                    } else if (creators.isEmpty()) {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text("No models found", color = palette.textSecondary, fontSize = 16.sp)
                        }
                    } else {
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(1),
                            contentPadding = PaddingValues(top = 12.dp, bottom = 116.dp, start = 14.dp, end = 14.dp),
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            items(creators, key = { "search_row_${it.service}_${it.id}" }) { creator ->
                                val isSaved = savedCreatorKeys.contains("${creator.service}_${creator.id}")
                                OnlyhavenModelCard(
                                    creator = creator,
                                    palette = palette,
                                    accent = accent,
                                    isLight = isLight,
                                    circleBorderColor = circleBorderColor,
                                    isSaved = isSaved,
                                    onToggleSave = { viewModel.toggleSaveOnlyhavenCreator(creator) },
                                    onClick = { viewModel.navigateTo(ScreenState.OnlyhavenCreatorDetails(creator)) }
                                )
                            }
                        }
                    }
                } else {
                    // Dual Catalogues Hub: 1. Creators  2. Posts Popular
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(top = 14.dp, bottom = 116.dp),
                        verticalArrangement = Arrangement.spacedBy(24.dp)
                    ) {
                        // Catalogue 1: Creators
                        item(key = "onlyhaven_catalogue_creators") {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("onlyhaven_creators_catalogue_section"),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                OnlyhavenSectionHeader(
                                    title = "Creators",
                                    subtitle = "Women",
                                    isLight = isLight,
                                    palette = palette,
                                    headerButtonTag = "onlyhaven_creators_catalog_header_button",
                                    onClick = {
                                        viewModel.navigateTo(ScreenState.OnlyhavenCreatorsFeed)
                                    }
                                )

                                val creatorsVisualState = when {
                                    isCreatorsLoading && creators.isEmpty() -> 0
                                    creators.isEmpty() -> 1
                                    else -> 2
                                }

                                Crossfade(
                                    targetState = creatorsVisualState,
                                    animationSpec = tween(220),
                                    label = "onlyhaven_creators_carousel_fade"
                                ) { state ->
                                    when (state) {
                                        0 -> {
                                            val shimmer = ShimmerBrush(targetValue = 900f)
                                            LazyRow(
                                                userScrollEnabled = false,
                                                contentPadding = PaddingValues(horizontal = 16.dp),
                                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                                            ) {
                                                items(4) {
                                                    Box(
                                                        modifier = Modifier
                                                            .width(164.dp)
                                                            .height(166.dp)
                                                            .clip(RoundedCornerShape(16.dp))
                                                            .background(palette.cardBg)
                                                            .background(shimmer)
                                                    )
                                                }
                                            }
                                        }
                                        1 -> {
                                            OnlyhavenCatalogRetryCard(
                                                message = creatorsError ?: "No creators available",
                                                palette = palette,
                                                accent = accent,
                                                onRetry = { viewModel.loadOnlyhavenCreators(query = searchQuery, page = 1) }
                                            )
                                        }
                                        else -> {
                                            LazyRow(
                                                state = creatorsRowState,
                                                contentPadding = PaddingValues(horizontal = 16.dp),
                                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                items(
                                                    items = creators,
                                                    key = { "carousel_${it.service}_${it.id}" }
                                                ) { creator ->
                                                    val isSaved = savedCreatorKeys.contains("${creator.service}_${creator.id}")
                                                    OnlyhavenCreatorCarouselCard(
                                                        creator = creator,
                                                        palette = palette,
                                                        accent = accent,
                                                        isLight = isLight,
                                                        circleBorderColor = circleBorderColor,
                                                        isSaved = isSaved,
                                                        onToggleSave = { viewModel.toggleSaveOnlyhavenCreator(creator) },
                                                        onClick = { viewModel.navigateTo(ScreenState.OnlyhavenCreatorDetails(creator)) }
                                                    )
                                                }

                                                if (isCreatorsLoadingMore) {
                                                    item(key = "creators_carousel_loading_more") {
                                                        Box(
                                                            modifier = Modifier
                                                                .width(72.dp)
                                                                .height(166.dp),
                                                            contentAlignment = Alignment.Center
                                                        ) {
                                                            AppLottieLoadingAnimation(modifier = Modifier.size(32.dp))
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // Catalogue 2: Posts Popular
                        item(key = "onlyhaven_catalogue_popular_posts") {
                            val popularSubtitle = buildString {
                                append(
                                    when (popularPeriod) {
                                        OnlyhavenPopularPeriod.DAY -> "Today"
                                        OnlyhavenPopularPeriod.WEEK -> "Week"
                                        OnlyhavenPopularPeriod.MONTH -> "Month"
                                    }
                                )
                                if (popularService != OnlyhavenServiceFilter.ALL) {
                                    append(" • ")
                                    append(popularService.displayName)
                                }
                                if (popularType != OnlyhavenPostTypeFilter.ALL) {
                                    append(" • ")
                                    append(popularType.displayName)
                                }
                            }

                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("onlyhaven_popular_posts_catalogue_section"),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                OnlyhavenSectionHeader(
                                    title = "Posts Popular",
                                    subtitle = popularSubtitle,
                                    isLight = isLight,
                                    palette = palette,
                                    headerButtonTag = "onlyhaven_popular_posts_header_button",
                                    onClick = {
                                        viewModel.navigateTo(ScreenState.OnlyhavenPopularPosts)
                                    }
                                )

                                val popularVisualState = when {
                                    isPopularLoading && popularPosts.isEmpty() -> 0
                                    popularPosts.isEmpty() -> 1
                                    else -> 2
                                }

                                Crossfade(
                                    targetState = popularVisualState,
                                    animationSpec = tween(220),
                                    label = "onlyhaven_popular_carousel_fade"
                                ) { state ->
                                    when (state) {
                                        0 -> {
                                            val shimmer = ShimmerBrush(targetValue = 900f)
                                            LazyRow(
                                                userScrollEnabled = false,
                                                contentPadding = PaddingValues(horizontal = 16.dp),
                                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                                            ) {
                                                items(4) {
                                                    Box(
                                                        modifier = Modifier
                                                            .width(156.dp)
                                                            .aspectRatio(4f / 5f)
                                                            .clip(RoundedCornerShape(14.dp))
                                                            .background(palette.cardBg)
                                                            .background(shimmer)
                                                    )
                                                }
                                            }
                                        }
                                        1 -> {
                                            OnlyhavenCatalogRetryCard(
                                                message = popularError ?: "No popular posts available",
                                                palette = palette,
                                                accent = accent,
                                                onRetry = { viewModel.loadOnlyhavenPopularPosts(page = 1) }
                                            )
                                        }
                                        else -> {
                                            LazyRow(
                                                state = popularRowState,
                                                contentPadding = PaddingValues(horizontal = 16.dp),
                                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                items(
                                                    items = popularPosts,
                                                    key = { "pop_carousel_${it.creator.service}_${it.mediaItem.postId}" }
                                                ) { post ->
                                                    val attachments = post.mediaItem.postAttachments.ifEmpty { listOf(post.mediaItem) }
                                                    val matchIdx = when (popularType) {
                                                        OnlyhavenPostTypeFilter.PHOTOS -> {
                                                            val i = attachments.indexOfFirst { it.kind == "image" || it.kind == "gif" }
                                                            if (i >= 0) i else 0
                                                        }
                                                        OnlyhavenPostTypeFilter.VIDEOS -> {
                                                            val i = attachments.indexOfFirst { it.kind == "video" }
                                                            if (i >= 0) i else 0
                                                        }
                                                        OnlyhavenPostTypeFilter.ALL -> 0
                                                    }
                                                    val targetAttachment = attachments.getOrElse(matchIdx) { post.mediaItem }
                                                    val pid = post.mediaItem.postId.ifEmpty { post.mediaItem.id }
                                                    val isSaved = savedPostKeys.contains("${post.creator.service}_$pid") ||
                                                        savedPostKeys.contains(pid) ||
                                                        viewModel.isPostSaved(post.mediaItem, post.creator.service)

                                                    OnlyhavenPopularPostCard(
                                                        post = post,
                                                        targetAttachment = targetAttachment,
                                                        palette = palette,
                                                        accent = accent,
                                                        isSaved = isSaved,
                                                        onClick = {
                                                            initialPreviewIndex = matchIdx
                                                            selectedPreviewPost = post
                                                        },
                                                        onCreatorClick = {
                                                            viewModel.navigateTo(ScreenState.OnlyhavenCreatorDetails(post.creator))
                                                        },
                                                        onToggleSave = {
                                                            viewModel.toggleSaveOnlyhavenPost(
                                                                mediaItem = post.mediaItem,
                                                                creator = post.creator
                                                            )
                                                        },
                                                        modifier = Modifier.width(156.dp)
                                                    )
                                                }

                                                if (isPopularLoadingMore) {
                                                    item(key = "popular_carousel_loading_more") {
                                                        Box(
                                                            modifier = Modifier
                                                                .width(72.dp)
                                                                .height(195.dp),
                                                            contentAlignment = Alignment.Center
                                                        ) {
                                                            AppLottieLoadingAnimation(modifier = Modifier.size(32.dp))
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
            }
        }
    }

    OnlyhavenPreviewOverlay(
        parentPost = selectedPreviewPost?.mediaItem,
        creator = selectedPreviewPost?.creator ?: OnlyhavenCreator(
            id = "",
            name = "",
            displayName = "",
            service = "",
            profileUrl = "",
            avatarUrl = "",
            headerUrl = ""
        ),
        initialIndex = initialPreviewIndex,
        onDismiss = { selectedPreviewPost = null },
        viewModel = viewModel,
        onCreatorClick = { targetCreator ->
            viewModel.navigateTo(ScreenState.OnlyhavenCreatorDetails(targetCreator))
        }
    )

    if (showSortMenu) {
        OnlyhavenSortBottomSheet(
            currentSort = currentSort,
            onSelectSort = { mode ->
                viewModel.setOnlyhavenSortMode(mode)
            },
            onDismiss = { showSortMenu = false }
        )
    }
}

@Composable
private fun OnlyhavenSectionHeader(
    title: String,
    subtitle: String,
    isLight: Boolean,
    palette: com.example.ui.theme.VaultPalette,
    headerButtonTag: String,
    onClick: () -> Unit
) {
    val arrowBgColor = if (isLight) Color.Black.copy(alpha = 0.06f) else Color.White.copy(alpha = 0.08f)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        val headerText = if (subtitle.isNotBlank()) "$title - $subtitle" else title
        Text(
            text = headerText,
            color = palette.textPrimary,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f, fill = false)
                .clickable(onClick = onClick)
        )

        Spacer(modifier = Modifier.width(12.dp))

        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(CircleShape)
                .clickable(onClick = onClick)
                .testTag(headerButtonTag),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(arrowBgColor),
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

@Composable
private fun OnlyhavenCatalogRetryCard(
    message: String,
    palette: com.example.ui.theme.VaultPalette,
    accent: Color,
    onRetry: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .border(1.dp, palette.border, RoundedCornerShape(16.dp))
            .vaultTopGlow(cornerRadius = 16.dp),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = palette.cardBg)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 18.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = message,
                color = palette.textSecondary,
                fontSize = 13.5.sp,
                modifier = Modifier.weight(1f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.width(12.dp))
            TextButton(
                onClick = onRetry,
                shape = CircleShape,
                colors = ButtonDefaults.textButtonColors(contentColor = accent)
            ) {
                Text(
                    text = "Retry",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}
