package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.network.OnlyhavenCreator
import com.example.network.OnlyhavenMediaItem
import com.example.network.OnlyhavenPopularPeriod
import com.example.network.OnlyhavenPopularPost
import com.example.network.OnlyhavenPostTypeFilter
import com.example.network.OnlyhavenServiceFilter
import com.example.ui.MainViewModel
import com.example.ui.ScreenState
import com.example.ui.components.AppLottieLoadingAnimation
import com.example.ui.components.AppTophead
import com.example.ui.components.NavIconType
import com.example.ui.components.OnlyhavenPopularPostCard
import com.example.ui.components.OnlyhavenPreviewOverlay
import com.example.ui.components.ScrollToTopButton
import com.example.ui.components.scrollToTopAndReset
import com.example.ui.components.ShimmerBrush
import com.example.ui.theme.LocalAccentColor
import com.example.ui.theme.LocalVaultPalette
import com.example.ui.theme.icons.AppIconRole
import com.example.ui.theme.icons.appIcon
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OnlyhavenPopularPostsScreen(
    viewModel: MainViewModel,
    onBack: () -> Unit = { viewModel.navigateBack() },
    modifier: Modifier = Modifier
) {
    val palette = LocalVaultPalette.current
    val accent = LocalAccentColor.current
    val coroutineScope = rememberCoroutineScope()

    val posts by viewModel.onlyhavenPopularPosts.collectAsStateWithLifecycle()
    val isLoading by viewModel.isOnlyhavenPopularLoading.collectAsStateWithLifecycle()
    val isLoadingMore by viewModel.isOnlyhavenPopularLoadingMore.collectAsStateWithLifecycle()
    val canLoadMore by viewModel.onlyhavenPopularCanLoadMore.collectAsStateWithLifecycle()
    val currentPage by viewModel.onlyhavenPopularCurrentPage.collectAsStateWithLifecycle()
    val errorMessage by viewModel.onlyhavenPopularErrorMessage.collectAsStateWithLifecycle()
    val period by viewModel.onlyhavenPopularPeriod.collectAsStateWithLifecycle()
    val serviceFilter by viewModel.onlyhavenPopularService.collectAsStateWithLifecycle()
    val typeFilter by viewModel.onlyhavenPopularType.collectAsStateWithLifecycle()
    val activeDate by viewModel.onlyhavenPopularDate.collectAsStateWithLifecycle()
    val minDate by viewModel.onlyhavenPopularMinDate.collectAsStateWithLifecycle()
    val maxDate by viewModel.onlyhavenPopularMaxDate.collectAsStateWithLifecycle()
    val savedPostKeys by viewModel.savedPostKeys.collectAsStateWithLifecycle()

    var showFilterSheet by remember { mutableStateOf(false) }
    var isManualRefreshing by remember { mutableStateOf(false) }
    var selectedPreviewPost by remember { mutableStateOf<OnlyhavenPopularPost?>(null) }
    var initialPreviewIndex by remember { mutableIntStateOf(0) }

    val scrollKey = "onlyhaven_popular_posts_grid"
    val gridState = com.example.ui.components.rememberRestorableLazyGridState(
        scrollKey = scrollKey,
        viewModel = viewModel,
        itemCount = posts.size,
        isLoading = isLoading,
        resetKey = listOf(period, serviceFilter, typeFilter, activeDate)
    )
    val pullToRefreshState = rememberPullToRefreshState()

    LaunchedEffect(Unit) {
        if (posts.isEmpty() && !isLoading) {
            viewModel.loadOnlyhavenPopularPosts(page = 1, append = false)
        }
    }

    LaunchedEffect(isLoading) {
        if (!isLoading) {
            isManualRefreshing = false
        }
    }

    val shouldLoadMore = remember {
        derivedStateOf {
            val layoutInfo = gridState.layoutInfo
            val totalItems = layoutInfo.totalItemsCount
            val lastVisible = layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            totalItems > 0 && lastVisible >= totalItems - 6
        }
    }

    LaunchedEffect(shouldLoadMore.value) {
        if (shouldLoadMore.value && !isLoading && !isLoadingMore && canLoadMore) {
            viewModel.loadOnlyhavenPopularPosts(page = currentPage + 1, append = true)
        }
    }

    BackHandler {
        if (selectedPreviewPost != null) {
            selectedPreviewPost = null
        } else {
            onBack()
        }
    }

    val isFilterCustomized = period != OnlyhavenPopularPeriod.DAY ||
        serviceFilter != OnlyhavenServiceFilter.ALL ||
        typeFilter != OnlyhavenPostTypeFilter.ALL

    val todayUtcStr = remember {
        SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }.format(Date())
    }
    val effectiveMaxDate = maxDate ?: todayUtcStr
    val effectiveCurrentDate = activeDate.ifBlank { effectiveMaxDate }

    val canStepPrev = remember(effectiveCurrentDate, period, minDate) {
        canStepPopularDate(effectiveCurrentDate, period, -1, minDate, effectiveMaxDate)
    }
    val canStepNext = remember(effectiveCurrentDate, period, effectiveMaxDate) {
        canStepPopularDate(effectiveCurrentDate, period, +1, minDate, effectiveMaxDate)
    }
    val formattedPeriodLabel = remember(effectiveCurrentDate, period, effectiveMaxDate) {
        formatPopularDateLabel(effectiveCurrentDate, period, effectiveMaxDate)
    }

    val navBottomPadding = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    Box(modifier = modifier.fillMaxSize()) {
        Scaffold(
            containerColor = palette.bg,
            contentWindowInsets = WindowInsets.statusBars,
            topBar = {
                AppTophead(
                    title = "Posts Popular",
                    navIconType = NavIconType.BACK,
                    onNavClick = onBack,
                    showBorder = false,
                    actions = {
                        IconButton(
                            onClick = { showFilterSheet = true },
                            modifier = Modifier.testTag("popular_posts_filter_button")
                        ) {
                            Box {
                                Icon(
                                    imageVector = appIcon(AppIconRole.SORT),
                                    contentDescription = "Sort and Filter",
                                    tint = if (isFilterCustomized) accent else palette.textPrimary
                                )
                                if (isFilterCustomized) {
                                    Box(
                                        modifier = Modifier
                                            .size(8.dp)
                                            .clip(CircleShape)
                                            .background(accent)
                                            .align(Alignment.TopEnd)
                                    )
                                }
                            }
                        }
                    }
                )
            }
        ) { padding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
            ) {
                // Site-inspired Date & Active Filters Strip
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    IconButton(
                        onClick = { viewModel.stepOnlyhavenPopularDate(-1) },
                        enabled = canStepPrev && !isLoading,
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(palette.cardBg)
                            .border(0.75.dp, palette.border.copy(alpha = 0.55f), CircleShape)
                            .testTag("popular_posts_prev_period_button")
                    ) {
                        Icon(
                            imageVector = appIcon(AppIconRole.CHEVRON_FORWARD),
                            contentDescription = "Previous period",
                            tint = if (canStepPrev) palette.textPrimary else palette.textMuted.copy(alpha = 0.4f),
                            modifier = Modifier
                                .size(15.dp)
                                .rotate(180f)
                        )
                    }

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 48.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(palette.cardBg)
                            .border(0.75.dp, palette.border.copy(alpha = 0.55f), RoundedCornerShape(14.dp))
                            .clickable { showFilterSheet = true }
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text(
                            text = formattedPeriodLabel,
                            color = palette.textPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val activeFilterSubtitle = buildString {
                            append(period.displayName)
                            if (serviceFilter != OnlyhavenServiceFilter.ALL) {
                                append(" • ")
                                append(serviceFilter.displayName)
                            }
                            if (typeFilter != OnlyhavenPostTypeFilter.ALL) {
                                append(" • ")
                                append(typeFilter.displayName)
                            }
                        }
                        Text(
                            text = activeFilterSubtitle,
                            color = if (isFilterCustomized) accent else palette.textSecondary,
                            fontSize = 11.sp,
                            fontWeight = if (isFilterCustomized) FontWeight.SemiBold else FontWeight.Normal,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    IconButton(
                        onClick = { viewModel.stepOnlyhavenPopularDate(+1) },
                        enabled = canStepNext && !isLoading,
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(palette.cardBg)
                            .border(0.75.dp, palette.border.copy(alpha = 0.55f), CircleShape)
                            .testTag("popular_posts_next_period_button")
                    ) {
                        Icon(
                            imageVector = appIcon(AppIconRole.CHEVRON_FORWARD),
                            contentDescription = "Next period",
                            tint = if (canStepNext) palette.textPrimary else palette.textMuted.copy(alpha = 0.4f),
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }

                PullToRefreshBox(
                    isRefreshing = isManualRefreshing,
                    onRefresh = {
                        isManualRefreshing = true
                        viewModel.loadOnlyhavenPopularPosts(page = 1, append = false)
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
                        .weight(1f)
                ) {
                    if (isLoading && posts.isEmpty()) {
                        val shimmer = ShimmerBrush(targetValue = 900f)
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(2),
                            userScrollEnabled = false,
                            contentPadding = PaddingValues(
                                start = 12.dp,
                                end = 12.dp,
                                top = 8.dp,
                                bottom = navBottomPadding + 24.dp
                            ),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            items(8) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .aspectRatio(4f / 5f)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(palette.cardBg)
                                        .background(shimmer)
                                )
                            }
                        }
                    } else if (errorMessage != null && posts.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = errorMessage ?: "Failed to load popular posts",
                                    color = palette.textSecondary,
                                    fontSize = 15.sp
                                )
                                Spacer(modifier = Modifier.height(14.dp))
                                Button(
                                    onClick = { viewModel.loadOnlyhavenPopularPosts(page = 1, append = false) },
                                    colors = ButtonDefaults.buttonColors(containerColor = accent)
                                ) {
                                    Text("Retry", color = Color.White)
                                }
                            }
                        }
                    } else if (posts.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = "No popular posts found for these filters",
                                    color = palette.textSecondary,
                                    fontSize = 15.sp
                                )
                                if (isFilterCustomized) {
                                    Spacer(modifier = Modifier.height(12.dp))
                                    TextButton(
                                        onClick = { viewModel.resetOnlyhavenPopularFilters() },
                                        colors = ButtonDefaults.textButtonColors(contentColor = accent)
                                    ) {
                                        Text("Reset filters", fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    } else {
                        LazyVerticalGrid(
                            state = gridState,
                            columns = GridCells.Fixed(2),
                            contentPadding = PaddingValues(
                                start = 12.dp,
                                end = 12.dp,
                                top = 8.dp,
                                bottom = navBottomPadding + 28.dp
                            ),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            items(
                                items = posts,
                                key = { item -> "popular_${item.creator.service}_${item.mediaItem.postId}" }
                            ) { post ->
                                val attachments = post.mediaItem.postAttachments.ifEmpty { listOf(post.mediaItem) }
                                val matchIndex = when (typeFilter) {
                                    OnlyhavenPostTypeFilter.PHOTOS -> {
                                        val idx = attachments.indexOfFirst { it.kind == "image" || it.kind == "gif" }
                                        if (idx >= 0) idx else 0
                                    }
                                    OnlyhavenPostTypeFilter.VIDEOS -> {
                                        val idx = attachments.indexOfFirst { it.kind == "video" }
                                        if (idx >= 0) idx else 0
                                    }
                                    OnlyhavenPostTypeFilter.ALL -> 0
                                }
                                val targetAttachment = attachments.getOrElse(matchIndex) { post.mediaItem }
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
                                        initialPreviewIndex = matchIndex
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
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }

                            if (isLoadingMore) {
                                item(span = { GridItemSpan(2) }) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(16.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        AppLottieLoadingAnimation(modifier = Modifier.size(36.dp))
                                    }
                                }
                            }
                        }
                    }

                    val showScrollToTop by remember {
                        derivedStateOf {
                            gridState.firstVisibleItemIndex > 2 ||
                                (gridState.firstVisibleItemIndex > 0 && gridState.firstVisibleItemScrollOffset > 80)
                        }
                    }

                    ScrollToTopButton(
                        visible = showScrollToTop,
                        onClick = {
                            coroutineScope.launch { gridState.scrollToTopAndReset(scrollKey, viewModel) }
                        },
                        modifier = Modifier.align(Alignment.BottomEnd),
                        size = 42.dp,
                        bottomPadding = navBottomPadding + 20.dp,
                        endPadding = 18.dp
                    )
                }
            }
        }
    }

    // Full-Screen Preview Overlay with Creator Jump Chip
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

    // Filter & Sort Bottom Sheet (Gender omitted from UI and locked to Women by default)
    if (showFilterSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showFilterSheet = false },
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
                        text = "Sort & Filter",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = palette.textPrimary
                    )
                    AnimatedVisibility(
                        visible = isFilterCustomized || activeDate != effectiveMaxDate,
                        enter = fadeIn(tween(150)),
                        exit = fadeOut(tween(150))
                    ) {
                        Box(
                            modifier = Modifier
                                .height(48.dp)
                                .defaultMinSize(minWidth = 48.dp)
                                .clip(CircleShape)
                                .clickable {
                                    viewModel.resetOnlyhavenPopularFilters()
                                    showFilterSheet = false
                                }
                                .padding(horizontal = 12.dp)
                                .testTag("popular_posts_reset_filters_button"),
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

                // 1. Period Section (Day: Today / Week / Month)
                Text(
                    text = "POPULAR BY",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.8.sp,
                    color = palette.textMuted,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OnlyhavenPopularPeriod.entries.forEach { option ->
                        val isSelected = period == option
                        val shortLabel = when (option) {
                            OnlyhavenPopularPeriod.DAY -> "Today"
                            OnlyhavenPopularPeriod.WEEK -> "Week"
                            OnlyhavenPopularPeriod.MONTH -> "Month"
                        }
                        FilterOptionChip(
                            label = shortLabel,
                            isSelected = isSelected,
                            accent = accent,
                            palette = palette,
                            testTag = "popular_period_${option.apiValue}",
                            onClick = {
                                viewModel.setOnlyhavenPopularPeriod(option)
                                showFilterSheet = false
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))
                HorizontalDivider(thickness = 0.75.dp, color = palette.border.copy(alpha = 0.45f))
                Spacer(modifier = Modifier.height(12.dp))

                // 2. Service Section (All / OnlyFans / Fansly / Patreon)
                Text(
                    text = "SERVICE",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.8.sp,
                    color = palette.textMuted,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)
                )

                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    OnlyhavenServiceFilter.entries.forEach { option ->
                        FilterSheetRow(
                            label = option.displayName,
                            isSelected = serviceFilter == option,
                            accent = accent,
                            palette = palette,
                            testTag = "popular_service_${option.name.lowercase()}",
                            onClick = {
                                viewModel.setOnlyhavenPopularService(option)
                                showFilterSheet = false
                            }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))
                HorizontalDivider(thickness = 0.75.dp, color = palette.border.copy(alpha = 0.45f))
                Spacer(modifier = Modifier.height(12.dp))

                // 3. Type Section (All / Photos / Videos)
                Text(
                    text = "TYPE",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.8.sp,
                    color = palette.textMuted,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OnlyhavenPostTypeFilter.entries.forEach { option ->
                        FilterOptionChip(
                            label = option.displayName,
                            isSelected = typeFilter == option,
                            accent = accent,
                            palette = palette,
                            testTag = "popular_type_${option.apiValue}",
                            onClick = {
                                viewModel.setOnlyhavenPopularType(option)
                                showFilterSheet = false
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FilterOptionChip(
    label: String,
    isSelected: Boolean,
    accent: Color,
    palette: com.example.ui.theme.VaultPalette,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(if (isSelected) accent.copy(alpha = 0.14f) else palette.cardBg)
            .border(
                width = 1.dp,
                color = if (isSelected) accent else palette.border.copy(alpha = 0.6f),
                shape = RoundedCornerShape(14.dp)
            )
            .clickable(onClick = onClick)
            .defaultMinSize(minHeight = 48.dp)
            .padding(horizontal = 10.dp, vertical = 10.dp)
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontSize = 14.sp,
            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
            color = if (isSelected) accent else palette.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun FilterSheetRow(
    label: String,
    isSelected: Boolean,
    accent: Color,
    palette: com.example.ui.theme.VaultPalette,
    testTag: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(if (isSelected) accent.copy(alpha = 0.12f) else Color.Transparent)
            .clickable(onClick = onClick)
            .defaultMinSize(minHeight = 48.dp)
            .padding(horizontal = 14.dp, vertical = 10.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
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

private fun canStepPopularDate(
    currentDateStr: String,
    period: OnlyhavenPopularPeriod,
    delta: Int,
    minDate: String?,
    maxDate: String
): Boolean {
    return try {
        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        val current = sdf.parse(currentDateStr) ?: return false
        val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { time = current }
        when (period) {
            OnlyhavenPopularPeriod.DAY -> cal.add(Calendar.DAY_OF_MONTH, delta)
            OnlyhavenPopularPeriod.WEEK -> cal.add(Calendar.DAY_OF_MONTH, delta * 7)
            OnlyhavenPopularPeriod.MONTH -> {
                cal.set(Calendar.DAY_OF_MONTH, 1)
                cal.add(Calendar.MONTH, delta)
            }
        }
        val nextStr = sdf.format(cal.time)
        if (delta > 0) {
            nextStr <= maxDate
        } else {
            if (minDate == null) true
            else {
                val endCal = (cal.clone() as Calendar).apply {
                    when (period) {
                        OnlyhavenPopularPeriod.DAY -> add(Calendar.DAY_OF_MONTH, 1)
                        OnlyhavenPopularPeriod.WEEK -> add(Calendar.DAY_OF_MONTH, 7)
                        OnlyhavenPopularPeriod.MONTH -> add(Calendar.MONTH, 1)
                    }
                }
                val minParsed = sdf.parse(minDate) ?: return true
                endCal.time.after(minParsed)
            }
        }
    } catch (_: Exception) {
        false
    }
}

private fun formatPopularDateLabel(
    dateStr: String,
    period: OnlyhavenPopularPeriod,
    maxDate: String
): String {
    return try {
        val parser = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        val parsed = parser.parse(dateStr) ?: return dateStr
        val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { time = parsed }
        when (period) {
            OnlyhavenPopularPeriod.DAY -> {
                val fmt = SimpleDateFormat("MMM d, yyyy", Locale.US).apply {
                    timeZone = TimeZone.getTimeZone("UTC")
                }
                if (dateStr == maxDate) "Today • ${fmt.format(parsed)}" else fmt.format(parsed)
            }
            OnlyhavenPopularPeriod.WEEK -> {
                val startFmt = SimpleDateFormat("MMM d", Locale.US).apply {
                    timeZone = TimeZone.getTimeZone("UTC")
                }
                val endFmt = SimpleDateFormat("MMM d, yyyy", Locale.US).apply {
                    timeZone = TimeZone.getTimeZone("UTC")
                }
                val endCal = (cal.clone() as Calendar).apply { add(Calendar.DAY_OF_MONTH, 6) }
                "${startFmt.format(cal.time)} – ${endFmt.format(endCal.time)}"
            }
            OnlyhavenPopularPeriod.MONTH -> {
                val monthFmt = SimpleDateFormat("MMMM yyyy", Locale.US).apply {
                    timeZone = TimeZone.getTimeZone("UTC")
                }
                monthFmt.format(parsed)
            }
        }
    } catch (_: Exception) {
        dateStr
    }
}
