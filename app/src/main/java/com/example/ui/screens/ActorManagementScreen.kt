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
import androidx.compose.ui.BiasAlignment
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
import com.example.data.local.entity.ActorEntity
import com.example.ui.MainViewModel
import com.example.ui.ScreenState
import com.example.ui.components.AppMotion
import com.example.ui.components.AppSwitch
import com.example.ui.components.GroupedCard
import com.example.ui.components.PasteTrailingIcon
import com.example.ui.components.SceneInputField
import com.example.ui.components.SearchableTophead
import com.example.ui.components.SettingsBottomSheetOptionRow
import com.example.ui.components.SettingsDivider
import com.example.ui.components.SettingsModalBottomSheet
import com.example.ui.components.ShimmerBrush
import com.example.ui.components.VaultDialogShape
import com.example.ui.components.applyActorZoomAndPan
import com.example.ui.components.isAppLightTheme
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

enum class ManagementSortOption {
    NAME_AZ,
    NAME_ZA,
    NEWEST,
    OLDEST
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ActorManagementScreen(
    viewModel: MainViewModel,
    modifier: Modifier = Modifier
) {
    val palette = LocalVaultPalette.current
    val accent = LocalAccentColor.current
    val isLight = isAppLightTheme()
    val circleBorderColor = if (isLight) Color.Black else Color.White

    val currentScreen by viewModel.screenState.collectAsStateWithLifecycle()
    val isActorsScreenActive = currentScreen is ScreenState.Actors || currentScreen is ScreenState.ActorScenes

    val actors by viewModel.allActors.collectAsStateWithLifecycle()
    val javFilteredActors by viewModel.javFilteredActorsForManagement.collectAsStateWithLifecycle()

    var showAddDialog by remember { mutableStateOf(false) }
    val sortOption by viewModel.actorManagementSort.collectAsStateWithLifecycle()
    val javOnly by viewModel.actorManagementJavOnly.collectAsStateWithLifecycle()
    var showSortMenu by remember { mutableStateOf(false) }

    // Search state
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var isSearchExpanded by rememberSaveable { mutableStateOf(false) }

    BackHandler(enabled = isActorsScreenActive && isSearchExpanded) {
        if (searchQuery.isNotEmpty()) {
            searchQuery = ""
        } else {
            isSearchExpanded = false
        }
    }

    val scrollKey = "actor_management_list"
    val listState = com.example.ui.components.rememberRestorableLazyListState(
        scrollKey = scrollKey,
        viewModel = viewModel,
        itemCount = javFilteredActors.size,
        isSearchActive = searchQuery.isNotBlank(),
        resetKey = "${sortOption.name}_$javOnly"
    )

    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    LaunchedEffect(listState.isScrollInProgress) {
        if (listState.isScrollInProgress) {
            focusManager.clearFocus()
        }
    }

    val filteredActors = remember(javFilteredActors, searchQuery) {
        if (searchQuery.isBlank()) javFilteredActors
        else {
            val q = searchQuery.trim().lowercase()
            javFilteredActors.filter { it.name.lowercase().contains(q) }
        }
    }

    Scaffold(
        containerColor = palette.bg,
        contentWindowInsets = WindowInsets.statusBars,
        topBar = {
            SearchableTophead(
                title = "Actors (${javFilteredActors.size})",
                searchQuery = searchQuery,
                onSearchQueryChange = { searchQuery = it },
                isSearchExpanded = isSearchExpanded,
                onSearchExpandedChange = { isSearchExpanded = it },
                placeholder = "Search actors...",
                testTag = "search_actors_input",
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
                        testTag = "search_actors_action_button"
                    )

                    IconButton(
                        onClick = { showSortMenu = true },
                        modifier = Modifier.testTag("sort_actors_button")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = appIcon(AppIconRole.SORT),
                                contentDescription = "Sort",
                                tint = palette.textPrimary,
                                modifier = Modifier.size(22.dp)
                            )
                            if (sortOption != ManagementSortOption.NAME_AZ || javOnly) {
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

                    IconButton(
                        onClick = { showAddDialog = true },
                        modifier = Modifier.testTag("add_actor_button")
                    ) {
                        Icon(
                            imageVector = appIcon(AppIconRole.ADD),
                            contentDescription = "Add Actor",
                            tint = palette.textPrimary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            )
        }
    ) { padding ->
        ActorsManagementPageContent(
            viewModel = viewModel,
            actors = actors,
            javFilteredActors = javFilteredActors,
            filteredActors = filteredActors,
            sortOption = sortOption,
            javOnly = javOnly,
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
        ActorsSortBottomSheet(
            viewModel = viewModel,
            sortOption = sortOption,
            javOnly = javOnly,
            onDismiss = { showSortMenu = false }
        )
    }

    if (showAddDialog) {
        AddActorDialog(
            viewModel = viewModel,
            actors = actors,
            onDismiss = { showAddDialog = false }
        )
    }
}

@Composable
internal fun ActorsManagementPageContent(
    viewModel: MainViewModel,
    actors: List<ActorEntity>,
    javFilteredActors: List<ActorEntity>,
    filteredActors: List<ActorEntity>,
    sortOption: ManagementSortOption,
    javOnly: Boolean,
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
        if (actors.isEmpty()) {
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
                        imageVector = appIcon(AppIconRole.ACTOR),
                        contentDescription = null,
                        tint = palette.textMuted,
                        modifier = Modifier.size(54.dp)
                    )
                    Text("No actors in library", color = palette.textPrimary, fontWeight = FontWeight.Bold)
                    Button(
                        onClick = onOpenAddDialog,
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(containerColor = accent)
                    ) {
                        Text("Add Actor", fontWeight = FontWeight.Bold)
                    }
                }
            }
        } else if (filteredActors.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = topPadding),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(horizontal = 24.dp)
                ) {
                    Icon(
                        imageVector = appIcon(
                            if (searchQuery.isNotBlank()) AppIconRole.SEARCH else AppIconRole.SUBTITLE_CAT
                        ),
                        contentDescription = null,
                        tint = palette.textMuted,
                        modifier = Modifier.size(48.dp)
                    )
                    Text(
                        text = if (searchQuery.isNotBlank()) {
                            "No actors found for \"$searchQuery\""
                        } else {
                            "No JAV actors saved yet"
                        },
                        color = palette.textPrimary,
                        fontWeight = FontWeight.Bold
                    )
                    if (searchQuery.isNotBlank()) {
                        TextButton(onClick = onClearSearch) {
                            Text("Clear Search", color = accent, fontWeight = FontWeight.SemiBold)
                        }
                    } else if (javOnly) {
                        TextButton(
                            onClick = { viewModel.setActorManagementJavOnly(false) },
                            modifier = Modifier.testTag("actors_management_show_all_button")
                        ) {
                            Text("Show All Actors", color = accent, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        } else {
            val activeSortKey = sortOption to javOnly
            AnimatedContent(
                targetState = activeSortKey,
                transitionSpec = {
                    (
                        AppMotion.DefaultFadeIn +
                            scaleIn(
                                initialScale = 0.985f,
                                animationSpec = AppMotion.DefaultFloatSpec
                            )
                        ) togetherWith (
                        AppMotion.DefaultFadeOut +
                            scaleOut(
                                targetScale = 0.992f,
                                animationSpec = AppMotion.DefaultFloatSpec
                            )
                        ) using SizeTransform(clip = false)
                },
                label = "actor_management_sort_transition"
            ) { (renderedSort, renderedJavOnly) ->
                val renderedActors = if (renderedSort == sortOption && renderedJavOnly == javOnly) {
                    filteredActors
                } else {
                    remember(actors, renderedSort, renderedJavOnly, searchQuery) {
                        val sorted = when (renderedSort) {
                            ManagementSortOption.NAME_AZ -> actors.sortedBy { it.name.lowercase() }
                            ManagementSortOption.NAME_ZA -> actors.sortedByDescending { it.name.lowercase() }
                            ManagementSortOption.NEWEST -> actors.sortedByDescending { it.createdAt }
                            ManagementSortOption.OLDEST -> actors.sortedBy { it.createdAt }
                        }
                        val javFiltered = if (renderedJavOnly) sorted.filter { it.isJavStash } else sorted
                        if (searchQuery.isBlank()) javFiltered
                        else {
                            val q = searchQuery.trim().lowercase()
                            javFiltered.filter { it.name.lowercase().contains(q) }
                        }
                    }
                }
                val renderedListState = if (renderedSort == sortOption && renderedJavOnly == javOnly) {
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
                        .testTag("actors_management_list")
                ) {
                    items(
                        items = renderedActors,
                        key = { it.id },
                        contentType = { "actor_management_row" }
                    ) { actor ->
                        val isBetaTest = LocalBetaTestPrivacy.current

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .animateItem(
                                    fadeInSpec = AppMotion.DefaultFloatSpec,
                                    placementSpec = AppMotion.DefaultIntOffsetSpec,
                                    fadeOutSpec = AppMotion.DefaultFloatSpec
                                )
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        if (com.example.network.SexMexScraper.isSexMexActorId(actor.stashDbId)) {
                                            viewModel.openSexMexPerformer(
                                                com.example.network.StashPerformer(
                                                    id = com.example.network.SexMexScraper.extractSexMexActorRef(actor.stashDbId)
                                                        ?: actor.stashDbId.orEmpty(),
                                                    name = com.example.network.SexMexScraper.stripSexMexCatalogSuffix(actor.name),
                                                    imageUrl = actor.imageUrl,
                                                    isJavStash = false
                                                )
                                            )
                                        } else {
                                            viewModel.navigateTo(
                                                ScreenState.HomeActor(
                                                    com.example.network.StashPerformer(
                                                        id = actor.stashDbId ?: actor.id,
                                                        name = actor.name,
                                                        imageUrl = actor.imageUrl,
                                                        isJavStash = actor.isJavStash
                                                    )
                                                )
                                            )
                                        }
                                    }
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    modifier = Modifier.weight(1f),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(56.dp)
                                            .clip(CircleShape)
                                            .background(palette.surface),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        val framing = remember(actor.id, actor.imageUrl, actor.name) {
                                            com.example.data.util.ActorPhotoFraming.resolveFraming(actor)
                                        }
                                        if (framing.imageUrl.isNotEmpty()) {
                                            val context = LocalContext.current
                                            val imageRequest = remember(framing.imageUrl, context) {
                                                ImageRequest.Builder(context)
                                                    .data(framing.imageUrl)
                                                    .size(200, 200)
                                                    .memoryCacheKey("${framing.imageUrl}_200")
                                                    .crossfade(false)
                                                    .build()
                                            }
                                            var isAvatarLoaded by remember(framing.imageUrl) { mutableStateOf(false) }
                                            var isAvatarError by remember(framing.imageUrl) { mutableStateOf(false) }
                                            var wasAvatarCacheHit by remember(framing.imageUrl) { mutableStateOf(false) }
                                            val avatarReveal = com.example.ui.components.rememberSceneCoverRevealState(
                                                isImageLoaded = isAvatarLoaded,
                                                isImageError = isAvatarError,
                                                wasMemoryCacheHit = wasAvatarCacheHit,
                                                label = "actor_row_avatar_reveal"
                                            )

                                            if (avatarReveal.alpha < 0.99f && !isAvatarError) {
                                                val shimmerBrush = ShimmerBrush(targetValue = 700f)
                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxSize()
                                                        .graphicsLayer { alpha = (1f - avatarReveal.alpha).coerceIn(0f, 1f) }
                                                        .background(palette.cardBg)
                                                        .background(shimmerBrush)
                                                )
                                            }

                                            AsyncImage(
                                                model = imageRequest,
                                                contentDescription = actor.name,
                                                contentScale = ContentScale.Crop,
                                                alignment = BiasAlignment(framing.biasX, framing.biasY),
                                                onSuccess = { state ->
                                                    if (state.result.dataSource == coil.decode.DataSource.MEMORY_CACHE) {
                                                        wasAvatarCacheHit = true
                                                    }
                                                    isAvatarLoaded = true
                                                    isAvatarError = false
                                                },
                                                onError = {
                                                    isAvatarLoaded = true
                                                    isAvatarError = true
                                                },
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .graphicsLayer {
                                                        alpha = avatarReveal.alpha
                                                        scaleX = avatarReveal.scale
                                                        scaleY = avatarReveal.scale
                                                        transformOrigin = androidx.compose.ui.graphics.TransformOrigin.Center
                                                    }
                                                    .privacyImageBlur(isBetaTest)
                                                    .applyActorZoomAndPan(framing.zoom, framing.biasX, framing.biasY)
                                            )
                                            if (isBetaTest) {
                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxSize()
                                                        .background(PrivacyScrim)
                                                )
                                            }
                                        } else {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .background(palette.cardBg.copy(alpha = 0.85f)),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(
                                                    imageVector = appIcon(AppIconRole.ACTOR),
                                                    contentDescription = null,
                                                    tint = palette.textSecondary.copy(alpha = 0.9f),
                                                    modifier = Modifier.size(26.dp)
                                                )
                                            }
                                        }

                                        Box(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .border(1.5.dp, circleBorderColor, CircleShape)
                                        )
                                    }

                                    Text(
                                        text = actor.name,
                                        color = palette.textPrimary,
                                        fontSize = 15.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                }

                                IconButton(
                                    onClick = {
                                        viewModel.toggleSaveActor(
                                            com.example.network.StashPerformer(
                                                id = actor.stashDbId ?: actor.id,
                                                name = actor.name,
                                                imageUrl = actor.imageUrl,
                                                isJavStash = actor.isJavStash
                                            )
                                        )
                                    },
                                    modifier = Modifier
                                        .size(48.dp)
                                        .testTag("actor_card_heart_${actor.id}")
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
                                color = palette.border.copy(alpha = 0.35f),
                                thickness = 0.5.dp,
                                modifier = Modifier.padding(start = 86.dp, end = 16.dp)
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
internal fun ActorsSortBottomSheet(
    viewModel: MainViewModel,
    sortOption: ManagementSortOption,
    javOnly: Boolean,
    onDismiss: () -> Unit
) {
    val accent = LocalAccentColor.current
    val sortSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val settingsColors = rememberSettingsColors()
    val actorSortOptions = listOf(
        ManagementSortOption.NAME_AZ to "A - Z",
        ManagementSortOption.NAME_ZA to "Z - A",
        ManagementSortOption.NEWEST to "New",
        ManagementSortOption.OLDEST to "Old"
    )
    SettingsModalBottomSheet(
        title = "Sort & Filter Performers",
        onDismissRequest = onDismiss,
        sheetState = sortSheetState,
        colors = settingsColors,
        trailingAction = if (sortOption != ManagementSortOption.NAME_AZ || javOnly) {
            {
                Box(
                    modifier = Modifier
                        .height(36.dp)
                        .clip(CircleShape)
                        .background(settingsColors.buttonContainer)
                        .clickable {
                            viewModel.setActorManagementSort(ManagementSortOption.NAME_AZ)
                            viewModel.setActorManagementJavOnly(false)
                            onDismiss()
                        }
                        .padding(horizontal = 14.dp)
                        .testTag("actors_management_reset_sort_button"),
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
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            GroupedCard(colors = settingsColors) {
                actorSortOptions.forEachIndexed { index, (option, label) ->
                    if (index > 0) {
                        SettingsDivider(colors = settingsColors)
                    }
                    val isSelected = sortOption == option
                    SettingsBottomSheetOptionRow(
                        title = label,
                        selected = isSelected,
                        colors = settingsColors,
                        modifier = Modifier.testTag("actors_management_sort_${option.name.lowercase()}"),
                        onClick = {
                            viewModel.setActorManagementSort(option)
                            onDismiss()
                        }
                    )
                }
            }

            GroupedCard(colors = settingsColors) {
                SettingsBottomSheetOptionRow(
                    title = "JAV Performers Only",
                    iconRole = AppIconRole.SUBTITLE_CAT,
                    selected = javOnly,
                    colors = settingsColors,
                    modifier = Modifier.testTag("actors_management_sort_jav_actor"),
                    onClick = {
                        viewModel.setActorManagementJavOnly(!javOnly)
                        onDismiss()
                    }
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AddActorDialog(
    viewModel: MainViewModel,
    actors: List<ActorEntity>,
    onDismiss: () -> Unit
) {
    val settingsColors = com.example.ui.components.rememberSettingsColors()
    val isLight = isAppLightTheme()
    val circleBorderColor = if (isLight) Color.Black else Color.White

    var name by remember { mutableStateOf("") }
    var imageUrl by remember { mutableStateOf("") }
    var isJavActor by remember { mutableStateOf(false) }

    val isDuplicate = remember(name, actors) {
        val trimmed = name.trim()
        trimmed.isNotEmpty() && actors.any { it.name.equals(trimmed, ignoreCase = true) }
    }

    SettingsModalBottomSheet(
        title = "Add Actor",
        subtitle = "Save a new actor profile to your directory",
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
                        placeholder = "Actor Name",
                        readOnly = false,
                        trailingIcon = { PasteTrailingIcon(onPaste = { name = it }) },
                        backgroundColor = settingsColors.fieldContainer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("actor_name_input")
                    )

                    com.example.ui.components.SettingsExpandableVisibility(
                        visible = isDuplicate,
                        label = "add_actor_duplicate_error"
                    ) {
                        Text(
                            text = "An actor with this name already exists",
                            color = settingsColors.danger,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(horizontal = 4.dp)
                        )
                    }

                    SceneInputField(
                        value = imageUrl,
                        onValueChange = { imageUrl = it },
                        placeholder = "Profile Image URL",
                        readOnly = false,
                        trailingIcon = { PasteTrailingIcon(onPaste = { imageUrl = it }) },
                        backgroundColor = settingsColors.fieldContainer,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        val isBetaTest = LocalBetaTestPrivacy.current
                        Box(
                            modifier = Modifier
                                .size(54.dp)
                                .clip(CircleShape)
                                .background(settingsColors.buttonContainer)
                                .border(1.5.dp, circleBorderColor, CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            if (imageUrl.trim().isNotEmpty()) {
                                AsyncImage(
                                    model = imageUrl.trim(),
                                    contentDescription = "Preview",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .fillMaxSize()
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
                                    imageVector = appIcon(AppIconRole.ACTOR),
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
                                text = if (imageUrl.trim().isNotEmpty()) "Live actor photo preview" else "No image URL",
                                fontSize = 12.sp,
                                color = settingsColors.textSecondary
                            )
                        }
                    }
                }
            }

            GroupedCard(colors = settingsColors) {
                com.example.ui.components.SettingsRow(
                    title = "Jav Actor",
                    subtitle = "Include in Jav Actor filter",
                    iconRole = AppIconRole.ACTOR,
                    trailing = {
                        AppSwitch(
                            checked = isJavActor,
                            onCheckedChange = { isJavActor = it }
                        )
                    },
                    onClick = { isJavActor = !isJavActor },
                    modifier = Modifier.testTag("add_actor_jav_toggle")
                )
            }

            com.example.ui.components.SettingsBottomSheetActionRow(
                secondaryLabel = "Cancel",
                onSecondaryClick = onDismiss,
                primaryLabel = "Save",
                onPrimaryClick = {
                    if (name.isNotBlank() && !isDuplicate) {
                        val newActor = ActorEntity(
                            id = UUID.randomUUID().toString(),
                            name = name.trim(),
                            imageUrl = imageUrl.trim(),
                            imagePositionX = 50f,
                            imagePositionY = 0f,
                            imageZoom = 1.0f,
                            isJavStash = isJavActor
                        )
                        viewModel.saveActor(newActor)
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
