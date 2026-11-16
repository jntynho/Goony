package com.example.ui.screens

import androidx.activity.compose.BackHandler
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

    val scrollKey = "management_actors"
    val initialScroll = remember { viewModel.getScrollPosition(scrollKey) }
    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = initialScroll.first,
        initialFirstVisibleItemScrollOffset = initialScroll.second
    )

    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    LaunchedEffect(listState.isScrollInProgress) {
        if (listState.isScrollInProgress) {
            focusManager.clearFocus()
        }
    }

    LaunchedEffect(listState, searchQuery) {
        snapshotFlow { listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset }
            .collect { (index, offset) ->
                if (searchQuery.isBlank()) {
                    viewModel.saveScrollPosition(scrollKey, index, offset)
                }
            }
    }

    var previousSort by rememberSaveable { mutableStateOf(sortOption.name) }
    LaunchedEffect(sortOption) {
        if (previousSort != sortOption.name) {
            previousSort = sortOption.name
            viewModel.saveScrollPosition(scrollKey, 0, 0)
            listState.scrollToItem(0)
        }
    }

    var previousSearchQuery by rememberSaveable { mutableStateOf(searchQuery) }
    LaunchedEffect(searchQuery) {
        if (previousSearchQuery != searchQuery) {
            val wasSearching = previousSearchQuery.isNotBlank()
            previousSearchQuery = searchQuery
            if (searchQuery.isNotEmpty()) {
                listState.scrollToItem(0)
            } else if (wasSearching) {
                val saved = viewModel.getScrollPosition(scrollKey)
                listState.scrollToItem(saved.first, saved.second)
            }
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

    val filteredActors = remember(sortedActors, searchQuery) {
        if (searchQuery.isBlank()) sortedActors
        else {
            val q = searchQuery.trim().lowercase()
            sortedActors.filter { it.name.lowercase().contains(q) }
        }
    }

    Scaffold(
        containerColor = palette.bg,
        contentWindowInsets = WindowInsets.statusBars,
        topBar = {
            SearchableTophead(
                title = "Actors (${actors.size})",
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

                    Box {
                        IconButton(
                            onClick = { showSortMenu = true },
                            modifier = Modifier.testTag("sort_actors_button")
                        ) {
                            Icon(
                                imageVector = appIcon(AppIconRole.SORT),
                                contentDescription = "Sort",
                                tint = palette.textPrimary,
                                modifier = Modifier.size(22.dp)
                            )
                        }

                        com.example.ui.components.VaultSortDropdownMenu(
                            expanded = showSortMenu,
                            onDismissRequest = { showSortMenu = false }
                        ) {
                            val actorSortOptions = listOf(
                                ManagementSortOption.NAME_AZ to "A - Z",
                                ManagementSortOption.NAME_ZA to "Z - A",
                                ManagementSortOption.NEWEST to "New",
                                ManagementSortOption.OLDEST to "Old"
                            )
                            actorSortOptions.forEach { (option, label) ->
                                com.example.ui.components.VaultSortDropdownItem(
                                    label = label,
                                    isSelected = sortOption == option,
                                    onClick = {
                                        viewModel.actorManagementSort.value = option
                                        showSortMenu = false
                                    }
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
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = appIcon(AppIconRole.SEARCH),
                        contentDescription = null,
                        tint = palette.textMuted,
                        modifier = Modifier.size(48.dp)
                    )
                    Text(
                        text = "No actors found for \"$searchQuery\"",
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
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(
                    top = padding.calculateTopPadding() + 8.dp,
                    bottom = 116.dp
                ),
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("actors_management_list")
            ) {
                items(filteredActors, key = { it.id }) { actor ->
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
                                    if (actor.imageUrl.isNotEmpty()) {
                                        val context = LocalContext.current
                                        val imageRequest = remember(actor.imageUrl, context) {
                                            ImageRequest.Builder(context)
                                                .data(actor.imageUrl)
                                                .size(200, 200)
                                                .crossfade(150)
                                                .build()
                                        }
                                        val z = actor.imageZoom.coerceIn(1f, 3f)
                                        val biasX = (actor.imagePositionX.coerceIn(0f, 100f) - 50f) / 50f
                                        val biasY = (actor.imagePositionY.coerceIn(0f, 100f) - 50f) / 50f

                                        AsyncImage(
                                            model = imageRequest,
                                            contentDescription = actor.name,
                                            contentScale = ContentScale.Crop,
                                            alignment = BiasAlignment(biasX, biasY),
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .privacyImageBlur(isBetaTest)
                                                .then(
                                                    if (z > 1.02f) {
                                                        Modifier.graphicsLayer {
                                                            val maxX = size.width * (z - 1f) / 2f
                                                            val maxY = size.height * (z - 1f) / 2f
                                                            scaleX = z
                                                            scaleY = z
                                                            translationX = -biasX * maxX
                                                            translationY = -biasY * maxY
                                                        }
                                                    } else Modifier
                                                )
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

    if (showAddDialog) {
        var name by remember { mutableStateOf("") }
        var imageUrl by remember { mutableStateOf("") }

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
                                imageZoom = 1.0f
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
