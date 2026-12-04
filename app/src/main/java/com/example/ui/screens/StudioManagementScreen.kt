package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutLinearInEasing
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
import androidx.compose.foundation.lazy.rememberLazyListState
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.data.local.entity.StudioEntity
import com.example.data.local.entity.normalizeStudioConfigKey
import com.example.data.local.entity.parseStudioLogoConfigs
import com.example.ui.MainViewModel
import com.example.ui.ScreenState
import com.example.ui.components.GroupedCard
import com.example.ui.components.PasteTrailingIcon
import com.example.ui.components.SceneInputField
import com.example.ui.components.SearchableTophead
import com.example.ui.components.SettingsBottomSheetOptionRow
import com.example.ui.components.SettingsDivider
import com.example.ui.components.SettingsModalBottomSheet
import com.example.ui.components.ShimmerBrush
import com.example.ui.components.VaultDialogShape
import com.example.ui.components.isAppLightTheme
import com.example.ui.components.rememberResolvedStudioCircleBackground
import com.example.ui.components.rememberSettingsColors
import com.example.ui.components.vaultTopGlow
import com.example.ui.theme.LocalAccentColor
import com.example.ui.theme.LocalBetaTestPrivacy
import com.example.ui.theme.LocalVaultPalette
import com.example.ui.theme.icons.AppIconRole
import com.example.ui.theme.icons.appIcon
import com.example.ui.theme.privacyImageBlur
import java.util.UUID

private val PrivacyScrim = Color.Black.copy(alpha = 0.75f)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StudioManagementScreen(
    viewModel: MainViewModel,
    modifier: Modifier = Modifier
) {
    val palette = LocalVaultPalette.current
    val accent = LocalAccentColor.current
    val isLight = isAppLightTheme()
    val circleBorderColor = if (isLight) Color.Black else Color.White

    val currentScreen by viewModel.screenState.collectAsStateWithLifecycle()
    val isStudiosScreenActive = currentScreen is ScreenState.Studios || currentScreen is ScreenState.StudioScenes

    val studios by viewModel.allStudios.collectAsStateWithLifecycle()
    val sortedStudios by viewModel.sortedStudiosForManagement.collectAsStateWithLifecycle()
    val studioLogoConfigs by viewModel.studioLogoConfigsMap.collectAsStateWithLifecycle()

    var showAddDialog by remember { mutableStateOf(false) }
    val sortOption by viewModel.studioManagementSort.collectAsStateWithLifecycle()
    var showSortMenu by remember { mutableStateOf(false) }

    // Search state
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var isSearchExpanded by rememberSaveable { mutableStateOf(false) }

    // BackHandler: Gracefully collapse search bar first on system back gesture
    BackHandler(enabled = isStudiosScreenActive && isSearchExpanded) {
        if (searchQuery.isNotEmpty()) {
            searchQuery = ""
        } else {
            isSearchExpanded = false
        }
    }

    val scrollKey = "studio_management_list"
    val listState = com.example.ui.components.rememberRestorableLazyListState(
        scrollKey = scrollKey,
        viewModel = viewModel,
        itemCount = sortedStudios.size,
        isSearchActive = searchQuery.isNotBlank(),
        resetKey = sortOption
    )

    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    LaunchedEffect(listState.isScrollInProgress) {
        if (listState.isScrollInProgress) {
            focusManager.clearFocus()
        }
    }

    // Instant in-memory search filtering
    val filteredStudios = remember(sortedStudios, searchQuery) {
        if (searchQuery.isBlank()) sortedStudios
        else {
            val q = searchQuery.trim().lowercase()
            sortedStudios.filter { it.name.lowercase().contains(q) }
        }
    }

    Scaffold(
        containerColor = palette.bg,
        contentWindowInsets = WindowInsets.statusBars,
        topBar = {
            SearchableTophead(
                title = "Studios (${studios.size})",
                searchQuery = searchQuery,
                onSearchQueryChange = { searchQuery = it },
                isSearchExpanded = isSearchExpanded,
                onSearchExpandedChange = { isSearchExpanded = it },
                placeholder = "Search studios...",
                testTag = "search_studios_input",
                onBack = { viewModel.navigateBack() },
                showBorder = false,
                actions = {
                    com.example.ui.components.TopheadSearchActionButton(
                        isExpanded = isSearchExpanded,
                        onToggle = {
                            if (isSearchExpanded) {
                                isSearchExpanded = false
                                searchQuery = ""
                            } else {
                                isSearchExpanded = true
                            }
                        },
                        contentDescription = "Search",
                        iconSize = 22.dp,
                        testTag = "search_studios_action_button"
                    )

                    // Sort Menu Button (opens unified BottomSheet)
                    IconButton(
                        onClick = { showSortMenu = true },
                        modifier = Modifier.testTag("sort_studios_button")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = appIcon(AppIconRole.SORT),
                                contentDescription = "Sort",
                                tint = palette.textPrimary,
                                modifier = Modifier.size(22.dp)
                            )
                            if (sortOption != ManagementSortOption.NAME_AZ) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .offset(x = 3.dp, y = (-2).dp)
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(palette.textPrimary)
                                )
                            }
                        }
                    }

                    // Add Studio Button
                    IconButton(
                        onClick = { showAddDialog = true },
                        modifier = Modifier.testTag("add_studio_button")
                    ) {
                        Icon(
                            imageVector = appIcon(AppIconRole.ADD),
                            contentDescription = "Add Studio",
                            tint = palette.textPrimary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            )
        }
    ) { padding ->
        StudiosManagementPageContent(
            viewModel = viewModel,
            studios = studios,
            filteredStudios = filteredStudios,
            studioLogoConfigs = studioLogoConfigs,
            sortOption = sortOption,
            searchQuery = searchQuery,
            listState = listState,
            topPadding = padding.calculateTopPadding(),
            onClearSearch = {
                searchQuery = ""
                isSearchExpanded = false
            },
            onOpenAddDialog = { showAddDialog = true },
            modifier = modifier.fillMaxSize()
        )
    }

    if (showSortMenu) {
        StudiosSortBottomSheet(
            viewModel = viewModel,
            sortOption = sortOption,
            onDismiss = { showSortMenu = false }
        )
    }

    // Add Studio Dialog with Keyboard / IME Scroll Protection
    if (showAddDialog) {
        AddStudioDialog(
            viewModel = viewModel,
            studios = studios,
            onDismiss = { showAddDialog = false }
        )
    }
}

@Composable
internal fun StudiosManagementPageContent(
    viewModel: MainViewModel,
    studios: List<StudioEntity>,
    filteredStudios: List<StudioEntity>,
    studioLogoConfigs: Map<String, com.example.data.local.entity.StudioLogoConfig>,
    sortOption: ManagementSortOption,
    searchQuery: String,
    listState: androidx.compose.foundation.lazy.LazyListState,
    topPadding: androidx.compose.ui.unit.Dp,
    onClearSearch: () -> Unit,
    onOpenAddDialog: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalVaultPalette.current
    val accent = LocalAccentColor.current
    val isLight = isAppLightTheme()
    val circleBorderColor = if (isLight) Color.Black else Color.White

    Box(modifier = modifier) {
        if (studios.isEmpty()) {
            // Empty Library State
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = topPadding),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = appIcon(AppIconRole.STUDIO),
                        contentDescription = null,
                        tint = palette.textMuted,
                        modifier = Modifier.size(54.dp)
                    )
                    Text("No studios in library", color = palette.textPrimary, fontWeight = FontWeight.Bold)
                    Button(
                        onClick = onOpenAddDialog,
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(containerColor = accent)
                    ) {
                        Text("Add Studio", fontWeight = FontWeight.Bold)
                    }
                }
            }
        } else if (filteredStudios.isEmpty()) {
            // Search Results Empty State
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = topPadding),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = appIcon(AppIconRole.SEARCH),
                        contentDescription = null,
                        tint = palette.textMuted,
                        modifier = Modifier.size(48.dp)
                    )
                    Text(
                        text = "No studios found for \"$searchQuery\"",
                        color = palette.textPrimary,
                        fontWeight = FontWeight.Bold
                    )
                    TextButton(onClick = onClearSearch) {
                        Text("Clear Search", color = accent, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        } else {
            // Sleek Vertical List Layout with smooth sort-switch transition
            AnimatedContent(
                targetState = sortOption,
                transitionSpec = {
                    (
                        com.example.ui.components.AppMotion.DefaultFadeIn +
                            scaleIn(
                                initialScale = 0.985f,
                                animationSpec = com.example.ui.components.AppMotion.DefaultFloatSpec
                            )
                        ) togetherWith (
                        com.example.ui.components.AppMotion.DefaultFadeOut +
                            scaleOut(
                                targetScale = 0.992f,
                                animationSpec = com.example.ui.components.AppMotion.DefaultFloatSpec
                            )
                        ) using SizeTransform(clip = false)
                },
                label = "studio_management_sort_transition"
            ) { renderedSort ->
                val renderedStudios = if (renderedSort == sortOption) {
                    filteredStudios
                } else {
                    remember(studios, renderedSort, searchQuery) {
                        val sorted = when (renderedSort) {
                            ManagementSortOption.NAME_AZ -> studios.sortedBy { it.name.lowercase() }
                            ManagementSortOption.NAME_ZA -> studios.sortedByDescending { it.name.lowercase() }
                            ManagementSortOption.NEWEST -> studios.sortedByDescending { it.createdAt }
                            ManagementSortOption.OLDEST -> studios.sortedBy { it.createdAt }
                        }
                        if (searchQuery.isBlank()) sorted
                        else {
                            val q = searchQuery.trim().lowercase()
                            sorted.filter { it.name.lowercase().contains(q) }
                        }
                    }
                }
                val renderedListState = if (renderedSort == sortOption) {
                    listState
                } else {
                    rememberLazyListState()
                }
                LazyColumn(
                    state = renderedListState,
                    contentPadding = PaddingValues(
                        top = topPadding + 8.dp,
                        bottom = 116.dp
                    ),
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("studio_management_list")
                ) {
                    items(
                        items = renderedStudios,
                        key = { it.id },
                        contentType = { "studio_management_row" }
                    ) { studio ->
                        val isBetaTest = LocalBetaTestPrivacy.current
                        val manualBgHex = remember(studio.logoBgColor, studio.name, studioLogoConfigs) {
                            studio.logoBgColor?.trim()?.takeIf { it.isNotEmpty() }
                                ?: studioLogoConfigs[normalizeStudioConfigKey(studio.name)]?.circleBgColorHex?.trim()?.takeIf { it.isNotEmpty() }
                        }
                        val effectiveLogoUrl = remember(studio.logoUrl, studio.imageUrl, studio.name) {
                            studio.logoUrl?.trim()?.takeIf { it.isNotEmpty() }
                                ?: studio.imageUrl?.trim()?.takeIf { it.isNotEmpty() }
                                ?: if (studio.name.trim().equals("SexMex", ignoreCase = true)) {
                                    com.example.network.SexMexScraper.SEXMEX_LOGO_URL
                                } else {
                                    null
                                }
                        }
                        val studioCustomBg = rememberResolvedStudioCircleBackground(
                            logoUrl = effectiveLogoUrl,
                            manualBgColorHex = manualBgHex
                        ).color

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .animateItem(
                                    fadeInSpec = com.example.ui.components.AppMotion.DefaultFloatSpec,
                                    placementSpec = com.example.ui.components.AppMotion.DefaultIntOffsetSpec,
                                    fadeOutSpec = com.example.ui.components.AppMotion.DefaultFloatSpec
                                )
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        viewModel.navigateTo(
                                            ScreenState.HomeStudio(
                                                studioId = studio.stashDbId ?: studio.id,
                                                studioName = studio.name
                                            )
                                        )
                                    }
                                    .padding(horizontal = 16.dp, vertical = 10.dp)
                                    .testTag("studio_list_row_${studio.id}"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                // Circular Studio Logo
                                if (!effectiveLogoUrl.isNullOrEmpty()) {
                                    val context = LocalContext.current
                                    val imageRequest = remember(effectiveLogoUrl, context) {
                                        ImageRequest.Builder(context)
                                            .data(effectiveLogoUrl)
                                            .size(200, 200)
                                            .memoryCacheKey("${effectiveLogoUrl}_200")
                                            .crossfade(false)
                                            .build()
                                    }
                                    var isLogoLoaded by remember(effectiveLogoUrl) { mutableStateOf(false) }
                                    var isLogoError by remember(effectiveLogoUrl) { mutableStateOf(false) }
                                    var wasLogoCacheHit by remember(effectiveLogoUrl) { mutableStateOf(false) }
                                    val logoReveal = com.example.ui.components.rememberSceneCoverRevealState(
                                        isImageLoaded = isLogoLoaded,
                                        isImageError = isLogoError,
                                        wasMemoryCacheHit = wasLogoCacheHit,
                                        label = "studio_row_logo_reveal"
                                    )

                                    Box(
                                        modifier = Modifier
                                            .size(56.dp)
                                            .clip(CircleShape)
                                            .background(studioCustomBg)
                                            .border(1.5.dp, circleBorderColor, CircleShape),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (logoReveal.alpha < 0.99f && !isLogoError) {
                                            val shimmerBrush = ShimmerBrush(targetValue = 700f)
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .graphicsLayer { alpha = (1f - logoReveal.alpha).coerceIn(0f, 1f) }
                                                    .background(palette.cardBg)
                                                    .background(shimmerBrush)
                                            )
                                        }

                                        AsyncImage(
                                            model = imageRequest,
                                            contentDescription = studio.name,
                                            contentScale = ContentScale.Fit,
                                            onSuccess = { state ->
                                                if (state.result.dataSource == coil.decode.DataSource.MEMORY_CACHE) {
                                                    wasLogoCacheHit = true
                                                }
                                                isLogoLoaded = true
                                                isLogoError = false
                                            },
                                            onError = {
                                                isLogoLoaded = true
                                                isLogoError = true
                                            },
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .padding(6.dp)
                                                .graphicsLayer {
                                                    alpha = logoReveal.alpha
                                                    scaleX = logoReveal.scale
                                                    scaleY = logoReveal.scale
                                                    transformOrigin = androidx.compose.ui.graphics.TransformOrigin.Center
                                                }
                                                .privacyImageBlur(isBetaTest)
                                        )
                                        if (isBetaTest) {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .background(PrivacyScrim)
                                            )
                                        }
                                    }
                                } else {
                                    Box(
                                        modifier = Modifier
                                            .size(56.dp)
                                            .clip(CircleShape)
                                            .background(palette.cardBg.copy(alpha = 0.85f))
                                            .border(1.5.dp, circleBorderColor, CircleShape),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = appIcon(AppIconRole.STUDIO),
                                            contentDescription = null,
                                            tint = palette.textMuted,
                                            modifier = Modifier.size(28.dp)
                                        )
                                    }
                                }

                                // Studio Name
                                Text(
                                    text = studio.name,
                                    color = palette.textPrimary,
                                    fontSize = 15.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )

                                // Heart Action Button
                                IconButton(
                                    onClick = {
                                        viewModel.toggleSaveStudio(
                                            studioId = studio.stashDbId ?: studio.id,
                                            studioName = studio.name,
                                            studioLogo = studio.logoUrl ?: studio.imageUrl
                                        )
                                    },
                                    modifier = Modifier
                                        .size(48.dp)
                                        .testTag("studio_card_heart_${studio.id}")
                                ) {
                                    Icon(
                                        imageVector = appIcon(AppIconRole.HEART, isActive = true),
                                        contentDescription = "Saved in Management",
                                        tint = Color.White,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }

                            HorizontalDivider(
                                modifier = Modifier.padding(start = 86.dp, end = 16.dp),
                                thickness = 0.5.dp,
                                color = palette.border.copy(alpha = 0.35f)
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun StudiosSortBottomSheet(
    viewModel: MainViewModel,
    sortOption: ManagementSortOption,
    onDismiss: () -> Unit
) {
    val accent = LocalAccentColor.current
    val sortSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val settingsColors = rememberSettingsColors()
    val studioSortOptions = listOf(
        ManagementSortOption.NAME_AZ to "A - Z",
        ManagementSortOption.NAME_ZA to "Z - A",
        ManagementSortOption.NEWEST to "New",
        ManagementSortOption.OLDEST to "Old"
    )
    SettingsModalBottomSheet(
        title = "Sort Studios",
        onDismissRequest = onDismiss,
        sheetState = sortSheetState,
        colors = settingsColors,
        trailingAction = if (sortOption != ManagementSortOption.NAME_AZ) {
            {
                Box(
                    modifier = Modifier
                        .height(36.dp)
                        .clip(CircleShape)
                        .background(settingsColors.buttonContainer)
                        .clickable {
                            viewModel.setStudioManagementSort(ManagementSortOption.NAME_AZ)
                            onDismiss()
                        }
                        .padding(horizontal = 14.dp)
                        .testTag("studios_management_reset_sort_button"),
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
        } else {
            null
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
        ) {
            GroupedCard(colors = settingsColors) {
                studioSortOptions.forEachIndexed { index, (option, label) ->
                    if (index > 0) {
                        SettingsDivider(colors = settingsColors)
                    }
                    val isSelected = sortOption == option
                    SettingsBottomSheetOptionRow(
                        title = label,
                        selected = isSelected,
                        colors = settingsColors,
                        modifier = Modifier.testTag("studios_management_sort_${option.name.lowercase()}"),
                        onClick = {
                            viewModel.setStudioManagementSort(option)
                            onDismiss()
                        }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AddStudioDialog(
    viewModel: MainViewModel,
    studios: List<StudioEntity>,
    onDismiss: () -> Unit
) {
    val settingsColors = com.example.ui.components.rememberSettingsColors()
    val isLight = isAppLightTheme()
    val circleBorderColor = if (isLight) Color.Black else Color.White

    var name by remember { mutableStateOf("") }
    var logoUrl by remember { mutableStateOf("") }

    val isDuplicate = remember(name, studios) {
        val trimmed = name.trim()
        trimmed.isNotEmpty() && studios.any { it.name.equals(trimmed, ignoreCase = true) }
    }

    SettingsModalBottomSheet(
        title = "Add Studio",
        subtitle = "Save a new studio profile to your directory",
        onDismissRequest = onDismiss,
        colors = settingsColors
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            GroupedCard(
                colors = settingsColors,
                contentPadding = PaddingValues(16.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SceneInputField(
                        value = name,
                        onValueChange = { name = it },
                        placeholder = "Studio Name",
                        readOnly = false,
                        trailingIcon = { PasteTrailingIcon(onPaste = { name = it }) },
                        backgroundColor = settingsColors.fieldContainer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("studio_name_input")
                    )

                    com.example.ui.components.SettingsExpandableVisibility(
                        visible = isDuplicate,
                        label = "add_studio_duplicate_error"
                    ) {
                        Text(
                            text = "A studio with this name already exists",
                            color = settingsColors.danger,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(horizontal = 4.dp)
                        )
                    }

                    SceneInputField(
                        value = logoUrl,
                        onValueChange = { logoUrl = it },
                        placeholder = "Logo Image URL",
                        readOnly = false,
                        trailingIcon = { PasteTrailingIcon(onPaste = { logoUrl = it }) },
                        backgroundColor = settingsColors.fieldContainer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("studio_logo_url_input")
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        val isBetaTest = LocalBetaTestPrivacy.current
                        val previewBgColor = rememberResolvedStudioCircleBackground(
                            logoUrl = logoUrl.trim().ifEmpty { null }
                        ).color
                        Box(
                            modifier = Modifier
                                .size(54.dp)
                                .clip(CircleShape)
                                .background(if (logoUrl.trim().isNotEmpty()) previewBgColor else settingsColors.buttonContainer)
                                .border(1.5.dp, circleBorderColor, CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            if (logoUrl.trim().isNotEmpty()) {
                                AsyncImage(
                                    model = logoUrl.trim(),
                                    contentDescription = "Preview",
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(6.dp)
                                        .privacyImageBlur(isBetaTest)
                                )
                                if (isBetaTest) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .background(PrivacyScrim)
                                    )
                                }
                            } else {
                                Icon(
                                    imageVector = appIcon(AppIconRole.STUDIO),
                                    contentDescription = null,
                                    tint = settingsColors.textSecondary,
                                    modifier = Modifier.size(28.dp)
                                )
                            }
                        }
                        Column {
                            Text(
                                text = "Preview",
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 14.sp,
                                color = settingsColors.textPrimary
                            )
                            Text(
                                text = if (logoUrl.trim().isNotEmpty()) "Live studio logo preview" else "No logo URL",
                                fontSize = 12.sp,
                                color = settingsColors.textSecondary
                            )
                        }
                    }
                }
            }

            com.example.ui.components.SettingsBottomSheetActionRow(
                secondaryLabel = "Cancel",
                onSecondaryClick = onDismiss,
                primaryLabel = "Save",
                onPrimaryClick = {
                    if (name.isNotBlank() && !isDuplicate) {
                        val newStudio = StudioEntity(
                            id = UUID.randomUUID().toString(),
                            name = name.trim(),
                            logoUrl = logoUrl.trim().ifEmpty { null }
                        )
                        viewModel.saveStudio(newStudio)
                        onDismiss()
                    }
                },
                primaryEnabled = name.isNotBlank() && !isDuplicate,
                useAccentPrimary = true,
                colors = settingsColors
            )
        }
    }
}
