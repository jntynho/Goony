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
import com.example.ui.components.SearchableTophead
import com.example.ui.components.VaultDialogShape
import com.example.ui.components.applyActorZoomAndPan
import com.example.ui.components.isAppLightTheme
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

    val actors by viewModel.allActors.collectAsStateWithLifecycle()

    var showAddDialog by remember { mutableStateOf(false) }
    val sortOption by viewModel.actorManagementSort.collectAsStateWithLifecycle()
    val javOnly by viewModel.actorManagementJavOnly.collectAsStateWithLifecycle()
    var showSortMenu by remember { mutableStateOf(false) }

    // Search state
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var isSearchExpanded by rememberSaveable { mutableStateOf(false) }

    BackHandler(enabled = isSearchExpanded) {
        if (searchQuery.isNotEmpty()) {
            searchQuery = ""
        } else {
            isSearchExpanded = false
        }
    }

    val sortedActors = remember(actors, sortOption) {
        when (sortOption) {
            ManagementSortOption.NAME_AZ -> actors.sortedBy { it.name.lowercase() }
            ManagementSortOption.NAME_ZA -> actors.sortedByDescending { it.name.lowercase() }
            ManagementSortOption.NEWEST -> actors.sortedByDescending { it.createdAt }
            ManagementSortOption.OLDEST -> actors.sortedBy { it.createdAt }
        }
    }

    val javFilteredActors = remember(sortedActors, javOnly) {
        if (javOnly) sortedActors.filter { it.isJavStash } else sortedActors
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
                    IconButton(
                        onClick = { isSearchExpanded = true },
                        modifier = Modifier.testTag("search_actors_action_button")
                    ) {
                        Icon(
                            imageVector = appIcon(AppIconRole.SEARCH),
                            contentDescription = "Search",
                            tint = palette.textPrimary,
                            modifier = Modifier.size(22.dp)
                        )
                    }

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
        if (actors.isEmpty()) {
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
                        imageVector = appIcon(AppIconRole.ACTOR),
                        contentDescription = null,
                        tint = palette.textMuted,
                        modifier = Modifier.size(54.dp)
                    )
                    Text("No actors in library", color = palette.textPrimary, fontWeight = FontWeight.Bold)
                    Button(
                        onClick = { showAddDialog = true },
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
                    .padding(top = padding.calculateTopPadding()),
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
                        TextButton(
                            onClick = {
                                searchQuery = ""
                                isSearchExpanded = false
                            }
                        ) {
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
                label = "actor_management_sort_transition"
            ) { (renderedSort, renderedJavOnly) ->
                val renderedActors = remember(actors, renderedSort, renderedJavOnly, searchQuery) {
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
                val renderedListState = if (renderedSort == sortOption && renderedJavOnly == javOnly) {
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
                        .testTag("actors_management_list")
                ) {
                    items(renderedActors, key = { it.id }) { actor ->
                        val isBetaTest = LocalBetaTestPrivacy.current

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .animateItem()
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
                                    val framing = com.example.data.util.ActorPhotoFraming.resolveFraming(actor)
                                    if (framing.imageUrl.isNotEmpty()) {
                                        val context = LocalContext.current
                                        val imageRequest = remember(framing.imageUrl, context) {
                                            ImageRequest.Builder(context)
                                                .data(framing.imageUrl)
                                                .size(200, 200)
                                                .crossfade(150)
                                                .build()
                                        }

                                        AsyncImage(
                                            model = imageRequest,
                                            contentDescription = actor.name,
                                            contentScale = ContentScale.Crop,
                                            alignment = BiasAlignment(framing.biasX, framing.biasY),
                                            modifier = Modifier
                                                .fillMaxSize()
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
                                    .size(44.dp)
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
                        visible = sortOption != ManagementSortOption.NAME_AZ || javOnly,
                        enter = fadeIn(tween(150)),
                        exit = fadeOut(tween(150))
                    ) {
                        Box(
                            modifier = Modifier
                                .height(48.dp)
                                .defaultMinSize(minWidth = 48.dp)
                                .clip(CircleShape)
                                .clickable {
                                    viewModel.setActorManagementSort(ManagementSortOption.NAME_AZ)
                                    viewModel.setActorManagementJavOnly(false)
                                    showSortMenu = false
                                }
                                .padding(horizontal = 12.dp)
                                .testTag("actors_management_reset_sort_button"),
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

                val actorSortOptions = listOf(
                    ManagementSortOption.NAME_AZ to "A - Z",
                    ManagementSortOption.NAME_ZA to "Z - A",
                    ManagementSortOption.NEWEST to "New",
                    ManagementSortOption.OLDEST to "Old"
                )
                Column(
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    actorSortOptions.forEach { (option, label) ->
                        val isSelected = sortOption == option
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(
                                    if (isSelected) accent.copy(alpha = 0.12f) else Color.Transparent
                                )
                                .clickable {
                                    viewModel.setActorManagementSort(option)
                                    showSortMenu = false
                                }
                                .defaultMinSize(minHeight = 48.dp)
                                .padding(horizontal = 14.dp, vertical = 10.dp)
                                .testTag("actors_management_sort_${option.name.lowercase()}"),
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

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(
                                if (javOnly) accent.copy(alpha = 0.12f) else Color.Transparent
                            )
                            .clickable {
                                viewModel.setActorManagementJavOnly(!javOnly)
                                showSortMenu = false
                            }
                            .defaultMinSize(minHeight = 48.dp)
                            .padding(horizontal = 14.dp, vertical = 10.dp)
                            .testTag("actors_management_sort_jav_actor"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Jav Actor",
                            fontSize = 15.sp,
                            fontWeight = if (javOnly) FontWeight.Bold else FontWeight.Medium,
                            color = if (javOnly) accent else palette.textPrimary
                        )
                        if (javOnly) {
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

    if (showAddDialog) {
        var name by remember { mutableStateOf("") }
        var imageUrl by remember { mutableStateOf("") }
        var isJavActor by remember { mutableStateOf(false) }

        val isDuplicate = remember(name, actors) {
            val trimmed = name.trim()
            trimmed.isNotEmpty() && actors.any { it.name.equals(trimmed, ignoreCase = true) }
        }

        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            modifier = Modifier.vaultTopGlow(),
            shape = VaultDialogShape,
            containerColor = palette.dialogBg,
            title = {
                Text(
                    text = "Add Actor",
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
                        label = { Text("Actor Name") },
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
                                    text = "An actor with this name already exists",
                                    color = MaterialTheme.colorScheme.error,
                                    fontSize = 12.sp
                                )
                            }
                        },
                        shape = RoundedCornerShape(32.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("actor_name_input")
                    )

                    OutlinedTextField(
                        value = imageUrl,
                        onValueChange = { imageUrl = it },
                        label = { Text("Profile Image URL") },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = Color.Transparent,
                            unfocusedContainerColor = Color.Transparent,
                            disabledContainerColor = Color.Transparent,
                            errorContainerColor = Color.Transparent
                        ),
                        shape = RoundedCornerShape(32.dp),
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        val isBetaTest = LocalBetaTestPrivacy.current
                        Box(
                            modifier = Modifier
                                .size(54.dp)
                                .clip(CircleShape)
                                .background(palette.surface)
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
                                text = if (imageUrl.trim().isNotEmpty()) "Live actor photo preview" else "No image URL",
                                fontSize = 11.5.sp,
                                color = palette.textMuted
                            )
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(palette.surface.copy(alpha = 0.6f))
                            .clickable { isJavActor = !isJavActor }
                            .defaultMinSize(minHeight = 48.dp)
                            .padding(horizontal = 14.dp, vertical = 6.dp)
                            .testTag("add_actor_jav_toggle"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Jav Actor",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.textPrimary
                            )
                            Text(
                                text = "Include in Jav Actor filter",
                                fontSize = 11.5.sp,
                                color = palette.textMuted
                            )
                        }
                        Switch(
                            checked = isJavActor,
                            onCheckedChange = { isJavActor = it },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color.White,
                                checkedTrackColor = accent,
                                uncheckedThumbColor = palette.textMuted,
                                uncheckedTrackColor = palette.surface,
                                uncheckedBorderColor = palette.border
                            )
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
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
