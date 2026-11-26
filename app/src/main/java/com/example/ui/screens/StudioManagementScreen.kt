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
import com.example.ui.components.SearchableTophead
import com.example.ui.components.VaultDialogShape
import com.example.ui.components.isAppLightTheme
import com.example.ui.components.rememberResolvedStudioCircleBackground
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

    val studios by viewModel.allStudios.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val studioLogoConfigs = remember(settings.studioLogoConfigsJson) {
        parseStudioLogoConfigs(settings.studioLogoConfigsJson)
    }

    var showAddDialog by remember { mutableStateOf(false) }
    val sortOption by viewModel.studioManagementSort.collectAsStateWithLifecycle()
    var showSortMenu by remember { mutableStateOf(false) }

    // Search state
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var isSearchExpanded by rememberSaveable { mutableStateOf(false) }

    // BackHandler: Gracefully collapse search bar first on system back gesture
    BackHandler(enabled = isSearchExpanded) {
        if (searchQuery.isNotEmpty()) {
            searchQuery = ""
        } else {
            isSearchExpanded = false
        }
    }

    val sortedStudios = remember(studios, sortOption) {
        when (sortOption) {
            ManagementSortOption.NAME_AZ -> studios.sortedBy { it.name.lowercase() }
            ManagementSortOption.NAME_ZA -> studios.sortedByDescending { it.name.lowercase() }
            ManagementSortOption.NEWEST -> studios.sortedByDescending { it.createdAt }
            ManagementSortOption.OLDEST -> studios.sortedBy { it.createdAt }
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
                    // Search Button
                    IconButton(
                        onClick = { isSearchExpanded = true },
                        modifier = Modifier.testTag("search_studios_action_button")
                    ) {
                        Icon(
                            imageVector = appIcon(AppIconRole.SEARCH),
                            contentDescription = "Search",
                            tint = palette.textPrimary,
                            modifier = Modifier.size(22.dp)
                        )
                    }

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
        if (studios.isEmpty()) {
            // Empty Library State
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = padding.calculateTopPadding()),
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
                        onClick = { showAddDialog = true },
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
                    .padding(top = padding.calculateTopPadding()),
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
                    TextButton(
                        onClick = {
                            searchQuery = ""
                            isSearchExpanded = false
                        }
                    ) {
                        Text("Clear Search", color = accent, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        } else {
            // Sleek Vertical List Layout with smooth sort-switch transition
            AnimatedContent(
                targetState = sortOption,
                transitionSpec = {
                    val easeOut = CubicBezierEasing(0.22f, 1.0f, 0.36f, 1.0f)
                    (
                        fadeIn(tween(durationMillis = 240, delayMillis = 30, easing = easeOut)) +
                            scaleIn(
                                initialScale = 0.985f,
                                animationSpec = tween(durationMillis = 260, easing = easeOut)
                            )
                        ) togetherWith (
                        fadeOut(tween(durationMillis = 140, easing = FastOutLinearInEasing)) +
                            scaleOut(
                                targetScale = 0.992f,
                                animationSpec = tween(durationMillis = 140, easing = FastOutLinearInEasing)
                            )
                        ) using SizeTransform(clip = false)
                },
                label = "studio_management_sort_transition"
            ) { renderedSort ->
                val renderedStudios = remember(studios, renderedSort, searchQuery) {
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
                val renderedListState = if (renderedSort == sortOption) {
                    listState
                } else {
                    rememberLazyListState()
                }
                LazyColumn(
                    state = renderedListState,
                    contentPadding = PaddingValues(
                        top = padding.calculateTopPadding() + 8.dp,
                        bottom = 116.dp
                    ),
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("studio_management_list")
                ) {
                    items(renderedStudios, key = { it.id }) { studio ->
                        val isBetaTest = LocalBetaTestPrivacy.current
                        val manualBgHex = remember(studio.logoBgColor, studio.name, studioLogoConfigs) {
                            studio.logoBgColor?.trim()?.takeIf { it.isNotEmpty() }
                                ?: studioLogoConfigs[normalizeStudioConfigKey(studio.name)]?.circleBgColorHex?.trim()?.takeIf { it.isNotEmpty() }
                        }
                        val effectiveLogoUrl = remember(studio.logoUrl, studio.name) {
                            studio.logoUrl?.trim()?.takeIf { it.isNotEmpty() }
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
                                .animateItem()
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
                                        .crossfade(150)
                                        .build()
                                }

                                Box(
                                    modifier = Modifier
                                        .size(56.dp)
                                        .clip(CircleShape)
                                        .background(studioCustomBg)
                                        .border(1.5.dp, circleBorderColor, CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    AsyncImage(
                                        model = imageRequest,
                                        contentDescription = studio.name,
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

    if (showSortMenu) {
        val sortSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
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
                        text = "Sort",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = palette.textPrimary
                    )
                    AnimatedVisibility(
                        visible = sortOption != ManagementSortOption.NAME_AZ,
                        enter = fadeIn(tween(150)),
                        exit = fadeOut(tween(150))
                    ) {
                        Box(
                            modifier = Modifier
                                .height(48.dp)
                                .defaultMinSize(minWidth = 48.dp)
                                .clip(CircleShape)
                                .clickable {
                                    viewModel.setStudioManagementSort(ManagementSortOption.NAME_AZ)
                                    showSortMenu = false
                                }
                                .padding(horizontal = 12.dp)
                                .testTag("studios_management_reset_sort_button"),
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

                val studioSortOptions = listOf(
                    ManagementSortOption.NAME_AZ to "A - Z",
                    ManagementSortOption.NAME_ZA to "Z - A",
                    ManagementSortOption.NEWEST to "New",
                    ManagementSortOption.OLDEST to "Old"
                )
                Column(
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    studioSortOptions.forEach { (option, label) ->
                        val isSelected = sortOption == option
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(
                                    if (isSelected) accent.copy(alpha = 0.12f) else Color.Transparent
                                )
                                .clickable {
                                    viewModel.setStudioManagementSort(option)
                                    showSortMenu = false
                                }
                                .defaultMinSize(minHeight = 48.dp)
                                .padding(horizontal = 14.dp, vertical = 10.dp)
                                .testTag("studios_management_sort_${option.name.lowercase()}"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = label,
                                fontSize = 15.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                color = if (isSelected) accent else palette.textPrimary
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

    // Add Studio Dialog with Keyboard / IME Scroll Protection
    if (showAddDialog) {
        var name by remember { mutableStateOf("") }
        var logoUrl by remember { mutableStateOf("") }

        val isDuplicate = remember(name, studios) {
            val trimmed = name.trim()
            trimmed.isNotEmpty() && studios.any { it.name.equals(trimmed, ignoreCase = true) }
        }

        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            modifier = Modifier.vaultTopGlow(),
            shape = VaultDialogShape,
            containerColor = palette.dialogBg,
            title = {
                Text(
                    text = "Add Studio",
                    color = palette.textPrimary,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Studio Name") },
                        isError = isDuplicate,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = Color.Transparent,
                            unfocusedContainerColor = Color.Transparent,
                            disabledContainerColor = Color.Transparent,
                            errorContainerColor = Color.Transparent
                        ),
                        supportingText = {
                            if (isDuplicate) {
                                Text(
                                    text = "A studio with this name already exists",
                                    color = MaterialTheme.colorScheme.error,
                                    fontSize = 12.sp
                                )
                            }
                        },
                        shape = RoundedCornerShape(32.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("studio_name_input")
                    )

                    OutlinedTextField(
                        value = logoUrl,
                        onValueChange = { logoUrl = it },
                        label = { Text("Logo Image URL") },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = Color.Transparent,
                            unfocusedContainerColor = Color.Transparent,
                            disabledContainerColor = Color.Transparent,
                            errorContainerColor = Color.Transparent
                        ),
                        shape = RoundedCornerShape(32.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("studio_logo_url_input")
                    )

                    // Live Circular Preview Section
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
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
                                .background(if (logoUrl.trim().isNotEmpty()) previewBgColor else palette.cardBg.copy(alpha = 0.85f))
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
                                    tint = palette.textMuted,
                                    modifier = Modifier.size(30.dp)
                                )
                            }
                        }
                        Column {
                            Text(
                                text = "Preview",
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.5.sp,
                                color = palette.textPrimary
                            )
                            Text(
                                text = if (logoUrl.trim().isNotEmpty()) "Live studio logo preview" else "No logo URL",
                                fontSize = 11.5.sp,
                                color = palette.textMuted
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (name.isNotBlank() && !isDuplicate) {
                            val newStudio = StudioEntity(
                                id = UUID.randomUUID().toString(),
                                name = name.trim(),
                                logoUrl = logoUrl.trim().ifEmpty { null }
                            )
                            viewModel.saveStudio(newStudio)
                            showAddDialog = false
                        }
                    },
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(containerColor = accent),
                    enabled = name.isNotBlank() && !isDuplicate
                ) {
                    Text("Save", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showAddDialog = false },
                    shape = CircleShape
                ) {
                    Text("Cancel", color = palette.textSecondary, fontWeight = FontWeight.Medium)
                }
            }
        )
    }
}
