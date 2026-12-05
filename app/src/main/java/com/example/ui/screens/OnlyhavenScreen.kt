package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.ui.MainViewModel
import com.example.ui.ScreenState
import com.example.ui.components.AppMotion
import com.example.ui.components.OnlyhavenModelRow
import com.example.ui.components.OnlyhavenModelRowSkeleton
import com.example.ui.components.OnlyhavenSortBottomSheet
import com.example.ui.components.ScrollToTopButton
import com.example.ui.components.SettingsCapsuleTextField
import com.example.ui.components.SettingsCircleIconButton
import com.example.ui.components.SettingsColors
import com.example.ui.components.SettingsSectionHeader
import com.example.ui.components.SettingsTokens
import com.example.ui.components.rememberRestorableLazyListState
import com.example.ui.components.rememberSettingsColors
import com.example.ui.components.scrollToTopAndReset
import com.example.ui.theme.LocalAccentColor
import com.example.ui.theme.LocalVaultPalette
import com.example.ui.theme.icons.AppIconRole
import com.example.ui.theme.icons.appIcon
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OnlyhavenScreen(
    viewModel: MainViewModel
) {
    val palette = LocalVaultPalette.current
    val accent = LocalAccentColor.current
    val settingsColors = rememberSettingsColors()
    val coroutineScope = rememberCoroutineScope()

    val creators by viewModel.onlyhavenCreators.collectAsStateWithLifecycle()
    val isCreatorsLoading by viewModel.isOnlyhavenLoading.collectAsStateWithLifecycle()
    val isCreatorsLoadingMore by viewModel.isOnlyhavenLoadingMore.collectAsStateWithLifecycle()
    val canLoadMore by viewModel.onlyhavenCanLoadMore.collectAsStateWithLifecycle()
    val currentPage by viewModel.onlyhavenCurrentPage.collectAsStateWithLifecycle()
    val creatorsError by viewModel.onlyhavenErrorMessage.collectAsStateWithLifecycle()
    val searchQuery by viewModel.onlyhavenSearchQuery.collectAsStateWithLifecycle()
    val currentSort by viewModel.onlyhavenSortMode.collectAsStateWithLifecycle()
    val savedCreators by viewModel.savedOnlyhavenCreators.collectAsStateWithLifecycle()
    val savedCreatorKeys = remember(savedCreators) {
        savedCreators.map { "${it.service}_${it.id}" }.toSet()
    }

    val scrollKey = remember(currentSort, searchQuery) {
        "onlyhaven_creators_${currentSort.name}_${searchQuery.trim()}"
    }
    val listState = rememberRestorableLazyListState(
        scrollKey = scrollKey,
        viewModel = viewModel,
        itemCount = creators.size,
        isLoading = isCreatorsLoading
    )
    var showSortMenu by remember { mutableStateOf(false) }
    var isSearchExpanded by remember { mutableStateOf(searchQuery.isNotEmpty()) }

    BackHandler(enabled = isSearchExpanded || searchQuery.isNotEmpty()) {
        if (searchQuery.isNotEmpty()) {
            viewModel.setOnlyhavenSearchQuery("")
        }
        isSearchExpanded = false
    }

    val transitionSettledState = com.example.ui.components.LocalScreenTransitionSettledState.current

    // Initial load after screen transition settles
    LaunchedEffect(Unit) {
        if (creators.isEmpty() && !isCreatorsLoading) {
            com.example.ui.components.awaitScreenTransitionSettled(transitionSettledState)
            viewModel.loadOnlyhavenCreators(page = 1)
        }
    }

    // Infinite scroll detection
    val shouldLoadMore = remember {
        derivedStateOf {
            val layoutInfo = listState.layoutInfo
            val totalItems = layoutInfo.totalItemsCount
            val lastVisibleItemIndex = layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            totalItems > 0 && lastVisibleItemIndex >= totalItems - 5
        }
    }

    LaunchedEffect(shouldLoadMore.value, canLoadMore, isCreatorsLoading, isCreatorsLoadingMore, currentPage) {
        if (shouldLoadMore.value && canLoadMore && !isCreatorsLoading && !isCreatorsLoadingMore) {
            viewModel.loadOnlyhavenCreators(
                query = searchQuery,
                sort = currentSort.apiValue,
                page = currentPage + 1,
                append = true
            )
        }
    }

    val statusBarTopPadding = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

    Scaffold(
        containerColor = settingsColors.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            OnlyhavenSettingsTopBar(
                title = stringResource(id = R.string.nav_onlyhaven),
                statusBarTopPadding = statusBarTopPadding,
                isSearchExpanded = isSearchExpanded,
                searchQuery = searchQuery,
                onSearchQueryChange = { viewModel.setOnlyhavenSearchQuery(it) },
                onToggleSearch = {
                    if (isSearchExpanded) {
                        if (searchQuery.isNotEmpty()) {
                            viewModel.setOnlyhavenSearchQuery("")
                        }
                        isSearchExpanded = false
                    } else {
                        isSearchExpanded = true
                    }
                },
                onOpenSort = { showSortMenu = true },
                onOpenPawchive = { viewModel.navigateTo(ScreenState.Pawchive) },
                onOpenSaved = { viewModel.navigateTo(ScreenState.OnlyhavenSavedCreators) },
                colors = settingsColors
            )
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(settingsColors.background)
                .padding(padding)
        ) {
            val contentState = when {
                isCreatorsLoading && creators.isEmpty() -> 0 // Initial Skeleton
                creatorsError != null && creators.isEmpty() -> 1 // Error
                creators.isEmpty() -> 2 // Empty
                else -> 3 // Loaded List
            }

            AnimatedContent(
                targetState = contentState,
                transitionSpec = {
                    AppMotion.DefaultFadeIn togetherWith AppMotion.DefaultFadeOut
                },
                label = "onlyhaven_creators_content_state",
                modifier = Modifier.fillMaxSize()
            ) { state ->
                when (state) {
                    0 -> {
                        LazyColumn(
                            contentPadding = PaddingValues(
                                start = SettingsTokens.PageGutter,
                                end = SettingsTokens.PageGutter,
                                top = 8.dp,
                                bottom = 116.dp
                            ),
                            userScrollEnabled = false,
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .fillMaxSize()
                                .testTag("onlyhaven_creators_skeleton_list")
                        ) {
                            item(key = "onlyhaven_skeleton_header") {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .widthIn(max = 600.dp)
                                ) {
                                    SettingsSectionHeader(text = "Models")
                                }
                            }
                            items(
                                count = 10,
                                key = { "creator_skeleton_$it" }
                            ) { idx ->
                                OnlyhavenModelRowSkeleton(
                                    palette = palette,
                                    index = idx,
                                    itemShape = directoryGroupedItemShape(idx, 10),
                                    colors = settingsColors,
                                    showDivider = idx < 9,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .widthIn(max = 600.dp)
                                )
                            }
                        }
                    }

                    1 -> {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = SettingsTokens.PageGutter, vertical = 24.dp),
                            contentAlignment = Alignment.TopCenter
                        ) {
                            DirectoryEmptyStateCard(
                                icon = appIcon(AppIconRole.ERROR),
                                title = "Connection issue",
                                subtitle = creatorsError ?: "Failed to connect to Onlyhaven",
                                actionLabel = "Retry",
                                onActionClick = { viewModel.loadOnlyhavenCreators(query = searchQuery, page = 1) },
                                colors = settingsColors,
                                modifier = Modifier
                                    .widthIn(max = 600.dp)
                                    .testTag("onlyhaven_error_card")
                            )
                        }
                    }

                    2 -> {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = SettingsTokens.PageGutter, vertical = 24.dp),
                            contentAlignment = Alignment.TopCenter
                        ) {
                            DirectoryEmptyStateCard(
                                icon = appIcon(AppIconRole.ACTOR),
                                title = "No models found",
                                subtitle = if (searchQuery.isNotBlank()) {
                                    "Try a different name or handle."
                                } else {
                                    "No models available right now."
                                },
                                colors = settingsColors,
                                modifier = Modifier
                                    .widthIn(max = 600.dp)
                                    .testTag("onlyhaven_empty_card")
                            )
                        }
                    }

                    else -> {
                        val totalGroupedRows = creators.size + if (isCreatorsLoadingMore) 2 else 0
                        LazyColumn(
                            state = listState,
                            contentPadding = PaddingValues(
                                start = SettingsTokens.PageGutter,
                                end = SettingsTokens.PageGutter,
                                top = 8.dp,
                                bottom = 116.dp
                            ),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .fillMaxSize()
                                .testTag("onlyhaven_creators_list")
                        ) {
                            item(key = "onlyhaven_section_header") {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .widthIn(max = 600.dp)
                                ) {
                                    SettingsSectionHeader(
                                        text = if (searchQuery.isNotBlank()) {
                                            "Results (${creators.size})"
                                        } else {
                                            "Models · ${currentSort.displayName}"
                                        }
                                    )
                                }
                            }

                            itemsIndexed(
                                items = creators,
                                key = { _, creator -> "creator_row_${creator.service}_${creator.id}" },
                                contentType = { _, _ -> "onlyhaven_creator_row" }
                            ) { index, creator ->
                                val isSaved = savedCreatorKeys.contains("${creator.service}_${creator.id}")
                                OnlyhavenModelRow(
                                    creator = creator,
                                    palette = palette,
                                    accent = accent,
                                    circleBorderColor = settingsColors.divider,
                                    isSaved = isSaved,
                                    onToggleSave = { viewModel.toggleSaveOnlyhavenCreator(creator) },
                                    onClick = { viewModel.navigateTo(ScreenState.OnlyhavenCreatorDetails(creator)) },
                                    itemShape = directoryGroupedItemShape(index, totalGroupedRows),
                                    colors = settingsColors,
                                    showDivider = index < totalGroupedRows - 1,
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

                            if (isCreatorsLoadingMore) {
                                items(
                                    count = 2,
                                    key = { "creator_loading_more_skeleton_$it" },
                                    contentType = { "onlyhaven_skeleton_row" }
                                ) { idx ->
                                    val rowIndex = creators.size + idx
                                    OnlyhavenModelRowSkeleton(
                                        palette = palette,
                                        index = rowIndex,
                                        itemShape = directoryGroupedItemShape(rowIndex, totalGroupedRows),
                                        colors = settingsColors,
                                        showDivider = rowIndex < totalGroupedRows - 1,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .widthIn(max = 600.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            val showScrollToTop by remember {
                derivedStateOf {
                    listState.firstVisibleItemIndex > 2 ||
                        (listState.firstVisibleItemIndex > 0 && listState.firstVisibleItemScrollOffset > 80)
                }
            }

            ScrollToTopButton(
                visible = showScrollToTop,
                onClick = {
                    coroutineScope.launch { listState.scrollToTopAndReset(scrollKey, viewModel) }
                },
                modifier = Modifier.align(Alignment.BottomEnd),
                size = 42.dp,
                bottomPadding = 104.dp,
                endPadding = 18.dp
            )
        }
    }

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
internal fun OnlyhavenSettingsTopBar(
    title: String,
    statusBarTopPadding: Dp,
    isSearchExpanded: Boolean,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    onToggleSearch: () -> Unit,
    onOpenSort: (() -> Unit)? = null,
    onOpenPawchive: (() -> Unit)? = null,
    onOpenSaved: (() -> Unit)? = null,
    onBack: (() -> Unit)? = null,
    searchPlaceholder: String = "Search models...",
    searchToggleTestTag: String = "onlyhaven_search_toggle_button",
    searchInputTestTag: String = "onlyhaven_search_input",
    colors: SettingsColors = rememberSettingsColors()
) {
    val totalHeight = statusBarTopPadding + SettingsTokens.TopBarHeight
    val focusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current

    LaunchedEffect(isSearchExpanded) {
        if (isSearchExpanded) {
            delay(AppMotion.HeaderSearchFocusDelayMs)
            runCatching {
                focusRequester.requestFocus()
                keyboardController?.show()
            }
        } else {
            focusManager.clearFocus()
            keyboardController?.hide()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(totalHeight)
            .background(colors.background)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = statusBarTopPadding)
                .height(SettingsTokens.TopBarHeight)
                .padding(horizontal = 12.dp),
            contentAlignment = Alignment.Center
        ) {
            AnimatedContent(
                targetState = isSearchExpanded,
                transitionSpec = {
                    val enterSpec = tween<androidx.compose.ui.unit.IntOffset>(
                        durationMillis = AppMotion.HeaderSearchEnterMs,
                        easing = AppMotion.SmoothEaseOut
                    )
                    val exitSpec = tween<androidx.compose.ui.unit.IntOffset>(
                        durationMillis = AppMotion.HeaderSearchExitMs,
                        easing = AppMotion.FadeOutEasing
                    )
                    if (targetState) {
                        (fadeIn(tween(AppMotion.HeaderSearchFadeInMs, easing = AppMotion.SmoothEaseOut)) +
                            slideInHorizontally(enterSpec) { (it * AppMotion.HeaderSearchSlideOffsetFraction).toInt() }) togetherWith
                            (fadeOut(tween(AppMotion.HeaderSearchFadeOutMs, easing = AppMotion.FadeOutEasing)) +
                                slideOutHorizontally(exitSpec) { -(it * AppMotion.HeaderSearchCounterSlideFraction).toInt() })
                    } else {
                        (fadeIn(tween(AppMotion.HeaderSearchFadeInMs, easing = AppMotion.SmoothEaseOut)) +
                            slideInHorizontally(enterSpec) { -(it * AppMotion.HeaderSearchCounterSlideFraction).toInt() }) togetherWith
                            (fadeOut(tween(AppMotion.HeaderSearchFadeOutMs, easing = AppMotion.FadeOutEasing)) +
                                slideOutHorizontally(exitSpec) { (it * AppMotion.HeaderSearchSlideOffsetFraction).toInt() })
                    }
                },
                label = "onlyhaven_topbar_search_switch",
                modifier = Modifier.fillMaxSize()
            ) { searchOpen ->
                if (searchOpen) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SettingsCircleIconButton(
                            icon = appIcon(AppIconRole.BACK),
                            contentDescription = "Close search",
                            onClick = onToggleSearch,
                            colors = colors,
                            modifier = Modifier.testTag(searchToggleTestTag)
                        )

                        SettingsCapsuleTextField(
                            value = searchQuery,
                            onValueChange = onSearchQueryChange,
                            placeholder = searchPlaceholder,
                            colors = colors,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(
                                onSearch = {
                                    focusManager.clearFocus()
                                    keyboardController?.hide()
                                }
                            ),
                            leadingIcon = {
                                Icon(
                                    imageVector = appIcon(AppIconRole.SEARCH),
                                    contentDescription = null,
                                    tint = colors.textSecondary,
                                    modifier = Modifier.size(18.dp)
                                )
                            },
                            trailingIcon = if (searchQuery.isNotEmpty()) {
                                {
                                    Box(
                                        modifier = Modifier
                                            .size(28.dp)
                                            .clip(CircleShape)
                                            .background(colors.buttonContainer)
                                            .clickable(
                                                role = Role.Button,
                                                onClick = { onSearchQueryChange("") }
                                            )
                                            .testTag("${searchInputTestTag}_clear"),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = appIcon(AppIconRole.CANCEL_CLOSE),
                                            contentDescription = "Clear search",
                                            tint = colors.textPrimary,
                                            modifier = Modifier.size(14.dp)
                                        )
                                    }
                                }
                            } else null,
                            modifier = Modifier
                                .weight(1f)
                                .focusRequester(focusRequester)
                                .testTag(searchInputTestTag)
                        )
                    }
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            if (onBack != null) {
                                SettingsCircleIconButton(
                                    icon = appIcon(AppIconRole.BACK),
                                    contentDescription = "Back",
                                    onClick = onBack,
                                    colors = colors,
                                    modifier = Modifier.testTag("back_button")
                                )
                            } else {
                                Spacer(modifier = Modifier.width(8.dp))
                            }

                            Text(
                                text = title,
                                style = MaterialTheme.typography.titleLarge.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 20.sp,
                                    lineHeight = 24.sp
                                ),
                                color = colors.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            SettingsCircleIconButton(
                                icon = appIcon(AppIconRole.SEARCH),
                                contentDescription = "Search",
                                onClick = onToggleSearch,
                                colors = colors,
                                modifier = Modifier.testTag(searchToggleTestTag)
                            )

                            if (onOpenPawchive != null) {
                                SettingsCircleIconButton(
                                    icon = appIcon(AppIconRole.PAW),
                                    contentDescription = "Pawchive",
                                    onClick = onOpenPawchive,
                                    colors = colors,
                                    modifier = Modifier.testTag("onlyhaven_pawchive_button")
                                )
                            }

                            if (onOpenSort != null) {
                                SettingsCircleIconButton(
                                    icon = appIcon(AppIconRole.SORT),
                                    contentDescription = "Sort Creators",
                                    onClick = onOpenSort,
                                    colors = colors,
                                    modifier = Modifier.testTag("onlyhaven_sort_button")
                                )
                            }

                            if (onOpenSaved != null) {
                                SettingsCircleIconButton(
                                    icon = appIcon(AppIconRole.BOOKMARK),
                                    contentDescription = "Saved Models & Media",
                                    onClick = onOpenSaved,
                                    colors = colors,
                                    modifier = Modifier.testTag("onlyhaven_saved_button")
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
