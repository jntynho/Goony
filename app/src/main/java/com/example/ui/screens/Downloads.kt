package com.example.ui.screens

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.data.local.entity.DownloadEntity
import com.example.data.local.entity.DownloadStatus
import com.example.downloads.DownloadStorage
import com.example.network.StashDbApiService
import com.example.ui.MainViewModel
import com.example.ui.components.AppTophead
import com.example.ui.components.NavIconType
import com.example.ui.components.VaultDialogShape
import com.example.ui.theme.LocalAccentColor
import com.example.ui.theme.LocalBetaTestPrivacy
import com.example.ui.theme.LocalVaultPalette
import com.example.ui.theme.icons.AppIconRole
import com.example.ui.theme.icons.appIcon
import com.example.ui.theme.privacyImageBlur
import kotlinx.coroutines.flow.distinctUntilChanged
import java.util.Locale

enum class DownloadSortOption(
    val displayName: String,
    val subtitle: String
) {
    QUEUE_ACTIVE_FIRST("Queue & Active First", "Active download and sequential queue first"),
    RECENTLY_ADDED("Recently Added", "Newest added downloads first"),
    RECENTLY_COMPLETED("Recently Completed", "Most recently finished scenes first"),
    FILE_SIZE_LARGEST("File Size (Largest)", "Largest offline files first"),
    TITLE_AZ("Title (A - Z)", "Alphabetical order from A to Z"),
    TITLE_ZA("Title (Z - A)", "Alphabetical order from Z to A"),
    COMPLETED_ONLY("Completed Only", "Show offline ready scenes only"),
    ACTIVE_AND_QUEUED("Active & Queued", "Show downloading, queued, and paused scenes"),
    JAV_ONLY("JAV Only", "Show JAVStash scenes only")
}

private object DownloadsFilterEngine {
    private val NON_ALNUM_REGEX = Regex("[^a-z0-9\\s]+")
    private val WHITESPACE_REGEX = Regex("\\s+")

    fun resolveDisplayTitle(item: DownloadEntity): String {
        return if (item.isJavStash) {
            item.javCode?.takeIf { it.isNotBlank() }
                ?: StashDbApiService.extractJavCode(item.javCode, item.title)?.takeIf { it.isNotBlank() }
                ?: item.title
        } else {
            item.title
        }.ifBlank { "Untitled Scene" }
    }

    private fun normalize(raw: String): String {
        return raw.lowercase(Locale.US)
            .replace(NON_ALNUM_REGEX, " ")
            .replace(WHITESPACE_REGEX, " ")
            .trim()
    }

    private fun statusRank(status: String): Int = when (status) {
        DownloadStatus.DOWNLOADING -> 0
        DownloadStatus.RESOLVING_DEBRID -> 1
        DownloadStatus.RESOLVING_SOURCE -> 2
        DownloadStatus.QUEUED -> 3
        DownloadStatus.PAUSED -> 4
        DownloadStatus.FAILED -> 5
        DownloadStatus.COMPLETED -> 6
        else -> 7
    }

    fun filterAndSort(
        items: List<DownloadEntity>,
        sortOption: DownloadSortOption,
        searchQuery: String
    ): List<DownloadEntity> {
        val baseFiltered = when (sortOption) {
            DownloadSortOption.COMPLETED_ONLY -> items.filter { it.status == DownloadStatus.COMPLETED }
            DownloadSortOption.ACTIVE_AND_QUEUED -> items.filter {
                DownloadStatus.isPendingOrActive(it.status) || it.status == DownloadStatus.PAUSED || it.status == DownloadStatus.FAILED
            }
            DownloadSortOption.JAV_ONLY -> items.filter { it.isJavStash }
            else -> items
        }

        val normalizedQuery = normalize(searchQuery)
        val searched = if (normalizedQuery.isEmpty()) {
            baseFiltered
        } else {
            val tokens = normalizedQuery.split(' ').filter { it.isNotBlank() }
            val compactQuery = normalizedQuery.replace(" ", "")
            baseFiltered.filter { item ->
                val haystack = normalize(
                    listOfNotNull(
                        item.title,
                        item.javCode,
                        item.studioName,
                        item.performersSummary,
                        item.resolvedQualityLabel,
                        item.status,
                        if (item.isJavStash) "jav javstash" else "stashdb"
                    ).joinToString(" ")
                )
                val compactHaystack = haystack.replace(" ", "")
                tokens.all { token -> haystack.contains(token) } || compactHaystack.contains(compactQuery)
            }
        }

        return when (sortOption) {
            DownloadSortOption.QUEUE_ACTIVE_FIRST,
            DownloadSortOption.ACTIVE_AND_QUEUED -> searched.sortedWith(
                compareBy<DownloadEntity> { statusRank(it.status) }
                    .thenBy { if (it.status == DownloadStatus.QUEUED) it.queueOrder else Long.MAX_VALUE }
                    .thenByDescending { if (it.status == DownloadStatus.COMPLETED) it.completedAt else it.createdAt }
            )

            DownloadSortOption.RECENTLY_ADDED,
            DownloadSortOption.JAV_ONLY -> searched.sortedByDescending { it.createdAt }

            DownloadSortOption.RECENTLY_COMPLETED,
            DownloadSortOption.COMPLETED_ONLY -> searched.sortedWith(
                compareByDescending<DownloadEntity> { it.status == DownloadStatus.COMPLETED }
                    .thenByDescending { if (it.completedAt > 0L) it.completedAt else it.updatedAt }
            )

            DownloadSortOption.FILE_SIZE_LARGEST -> searched.sortedWith(
                compareByDescending<DownloadEntity> { maxOf(it.totalBytes, it.downloadedBytes) }
                    .thenByDescending { it.createdAt }
            )

            DownloadSortOption.TITLE_AZ -> searched.sortedBy {
                normalize(resolveDisplayTitle(it))
            }

            DownloadSortOption.TITLE_ZA -> searched.sortedByDescending {
                normalize(resolveDisplayTitle(it))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DownloadsScreen(
    viewModel: MainViewModel,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val palette = LocalVaultPalette.current
    val accent = LocalAccentColor.current
    val isBetaTest = LocalBetaTestPrivacy.current
    val focusManager = LocalFocusManager.current
    val haptic = LocalHapticFeedback.current

    val allDownloads by viewModel.allDownloads.collectAsStateWithLifecycle()

    var searchQuery by rememberSaveable { mutableStateOf("") }
    var isSearchExpanded by rememberSaveable { mutableStateOf(false) }
    var currentSort by rememberSaveable { mutableStateOf(DownloadSortOption.QUEUE_ACTIVE_FIRST) }
    var showSortSheet by remember { mutableStateOf(false) }
    var activeActionItem by remember { mutableStateOf<DownloadEntity?>(null) }
    var pendingDeleteItem by remember { mutableStateOf<DownloadEntity?>(null) }
    var showClearCompletedDialog by remember { mutableStateOf(false) }

    val visibleDownloads = remember(allDownloads, currentSort, searchQuery) {
        DownloadsFilterEngine.filterAndSort(
            items = allDownloads,
            sortOption = currentSort,
            searchQuery = searchQuery
        )
    }

    val queueIndexById = remember(allDownloads) {
        allDownloads
            .filter { it.status == DownloadStatus.QUEUED }
            .sortedWith(compareBy<DownloadEntity> { it.queueOrder }.thenBy { it.createdAt })
            .mapIndexed { idx, item -> item.id to (idx + 1) }
            .toMap()
    }

    val activeCount = remember(allDownloads) {
        allDownloads.count { DownloadStatus.isInFlight(it.status) }
    }
    val queuedCount = remember(allDownloads) {
        allDownloads.count { it.status == DownloadStatus.QUEUED }
    }
    val pausedCount = remember(allDownloads) {
        allDownloads.count { it.status == DownloadStatus.PAUSED }
    }
    val completedCount = remember(allDownloads) {
        allDownloads.count { it.status == DownloadStatus.COMPLETED }
    }
    val totalOfflineBytes = remember(allDownloads) {
        allDownloads.sumOf {
            if (it.status == DownloadStatus.COMPLETED) it.totalBytes else it.downloadedBytes
        }
    }

    val headerSubtitle = remember(activeCount, queuedCount, completedCount, allDownloads.size) {
        when {
            allDownloads.isEmpty() -> null
            activeCount > 0 && queuedCount > 0 -> "$activeCount active • $queuedCount queued"
            activeCount > 0 -> "$activeCount downloading"
            queuedCount > 0 -> "$queuedCount queued"
            completedCount > 0 -> "$completedCount offline"
            else -> "${allDownloads.size} items"
        }
    }

    val scrollKey = "downloads_main_list"
    val listState = com.example.ui.components.rememberRestorableLazyListState(
        scrollKey = scrollKey,
        viewModel = viewModel,
        itemCount = visibleDownloads.size,
        isSearchActive = searchQuery.isNotBlank(),
        resetKey = currentSort
    )

    LaunchedEffect(listState.isScrollInProgress) {
        if (listState.isScrollInProgress) {
            focusManager.clearFocus()
        }
    }

    BackHandler {
        when {
            pendingDeleteItem != null -> pendingDeleteItem = null
            showClearCompletedDialog -> showClearCompletedDialog = false
            activeActionItem != null -> activeActionItem = null
            showSortSheet -> showSortSheet = false
            isSearchExpanded -> {
                if (searchQuery.isNotEmpty()) {
                    searchQuery = ""
                } else {
                    isSearchExpanded = false
                }
            }
            else -> onBack()
        }
    }

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .testTag("downloads_screen"),
        containerColor = palette.bg,
        contentWindowInsets = WindowInsets.statusBars,
        topBar = {
            AppTophead(
                title = "Downloads",
                subtitle = headerSubtitle,
                navIconType = NavIconType.BACK,
                onNavClick = onBack,
                searchQuery = searchQuery,
                onSearchQueryChange = { searchQuery = it },
                isSearchExpanded = isSearchExpanded,
                onSearchExpandedChange = { isSearchExpanded = it },
                searchPlaceholder = "Search title, code, studio, actor...",
                searchTestTag = "downloads_search_input",
                enableBackHandler = false,
                actions = {
                    val isCustomSort = currentSort != DownloadSortOption.QUEUE_ACTIVE_FIRST
                    IconButton(
                        onClick = { showSortSheet = true },
                        modifier = Modifier.testTag("downloads_sort_button")
                    ) {
                        Icon(
                            imageVector = appIcon(AppIconRole.SORT, isActive = isCustomSort),
                            contentDescription = "Sort Downloads",
                            tint = if (isCustomSort) accent else palette.textPrimary,
                            modifier = Modifier.size(22.dp)
                        )
                    }

                    IconButton(
                        onClick = { isSearchExpanded = true },
                        modifier = Modifier.testTag("downloads_search_button")
                    ) {
                        Icon(
                            imageVector = appIcon(AppIconRole.SEARCH),
                            contentDescription = "Search Downloads",
                            tint = palette.textPrimary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            )
        }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
        ) {
            // Compact summary & sequential queue control bar
            AnimatedVisibility(
                visible = allDownloads.isNotEmpty(),
                enter = fadeIn(),
                exit = fadeOut()
            ) {
                DownloadsQueueSummaryBar(
                    totalBytes = totalOfflineBytes,
                    hasActiveOrQueued = activeCount > 0 || queuedCount > 0,
                    hasPaused = pausedCount > 0,
                    hasCompleted = completedCount > 0,
                    onPauseAll = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        viewModel.pauseAllDownloads()
                    },
                    onResumeAll = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        viewModel.resumeAllDownloads()
                    },
                    onClearCompleted = { showClearCompletedDialog = true }
                )
            }

            if (visibleDownloads.isEmpty()) {
                DownloadsEmptyState(
                    hasAnyDownloads = allDownloads.isNotEmpty(),
                    searchQuery = searchQuery,
                    sortOption = currentSort,
                    onClearFilters = {
                        searchQuery = ""
                        currentSort = DownloadSortOption.QUEUE_ACTIVE_FIRST
                    },
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("downloads_list"),
                    contentPadding = PaddingValues(
                        start = 14.dp,
                        end = 14.dp,
                        top = 10.dp,
                        bottom = 112.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(
                        items = visibleDownloads,
                        key = { it.id }
                    ) { item ->
                        DownloadSceneRowCard(
                            item = item,
                            queuePosition = queueIndexById[item.id],
                            isBetaTest = isBetaTest,
                            onCardClick = {
                                if (item.status == DownloadStatus.COMPLETED) {
                                    viewModel.playDownloadedScene(item) {
                                        Toast.makeText(
                                            context,
                                            "Offline file missing — re-queueing download",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                        viewModel.retryDownload(item.id)
                                    }
                                } else {
                                    activeActionItem = item
                                }
                            },
                            onCardLongClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                activeActionItem = item
                            },
                            onProgressCircleClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                when (item.status) {
                                    DownloadStatus.COMPLETED -> {
                                        viewModel.playDownloadedScene(item) {
                                            Toast.makeText(
                                                context,
                                                "Offline file missing — re-queueing download",
                                                Toast.LENGTH_SHORT
                                            ).show()
                                            viewModel.retryDownload(item.id)
                                        }
                                    }
                                    DownloadStatus.DOWNLOADING,
                                    DownloadStatus.RESOLVING_SOURCE,
                                    DownloadStatus.RESOLVING_DEBRID,
                                    DownloadStatus.QUEUED -> {
                                        viewModel.pauseDownload(item.id)
                                    }
                                    DownloadStatus.PAUSED -> {
                                        viewModel.resumeDownload(item.id)
                                    }
                                    DownloadStatus.FAILED -> {
                                        viewModel.retryDownload(item.id)
                                    }
                                }
                            }
                        )
                    }
                }
            }
        }
    }

    // Sort Options ModalBottomSheet (matching app design language)
    if (showSortSheet) {
        val sortSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showSortSheet = false },
            sheetState = sortSheetState,
            containerColor = palette.dialogBg,
            contentColor = palette.textPrimary,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            dragHandle = {
                Box(
                    modifier = Modifier
                        .padding(top = 12.dp, bottom = 6.dp)
                        .width(38.dp)
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(palette.textSecondary.copy(alpha = 0.35f))
                )
            },
            modifier = Modifier.testTag("downloads_sort_bottom_sheet")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 14.dp)
                    .padding(bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = "Sort Downloads",
                    color = palette.textPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                )
                DownloadSortOption.entries.forEach { option ->
                    val isSelected = currentSort == option
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (isSelected) accent.copy(alpha = 0.12f) else Color.Transparent)
                            .clickable {
                                showSortSheet = false
                                currentSort = option
                            }
                            .defaultMinSize(minHeight = 48.dp)
                            .padding(horizontal = 14.dp, vertical = 10.dp)
                            .testTag("downloads_sort_option_${option.name.lowercase()}"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = option.displayName,
                                fontSize = 15.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                color = if (isSelected) accent else palette.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = option.subtitle,
                                fontSize = 12.sp,
                                color = palette.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (isSelected) {
                            Icon(
                                imageVector = appIcon(AppIconRole.CHECK, isActive = true),
                                contentDescription = "Selected",
                                tint = accent,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }
    }

    // Item Actions ModalBottomSheet
    activeActionItem?.let { target ->
        val latest = allDownloads.firstOrNull { it.id == target.id } ?: target
        val actionSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { activeActionItem = null },
            sheetState = actionSheetState,
            containerColor = palette.dialogBg,
            contentColor = palette.textPrimary,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            dragHandle = {
                Box(
                    modifier = Modifier
                        .padding(top = 12.dp, bottom = 6.dp)
                        .width(38.dp)
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(palette.textSecondary.copy(alpha = 0.35f))
                )
            },
            modifier = Modifier.testTag("download_item_actions_sheet")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 12.dp)
                    .padding(bottom = 18.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = DownloadsFilterEngine.resolveDisplayTitle(latest),
                    color = palette.textSecondary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                )

                if (latest.status == DownloadStatus.COMPLETED) {
                    DownloadActionSheetRow(
                        label = "Play Offline",
                        iconRole = AppIconRole.PLAY,
                        tint = accent,
                        testTag = "download_sheet_play_offline",
                        onClick = {
                            activeActionItem = null
                            viewModel.playDownloadedScene(latest) {
                                Toast.makeText(context, "Offline file missing — re-queueing", Toast.LENGTH_SHORT).show()
                                viewModel.retryDownload(latest.id)
                            }
                        }
                    )
                }

                if (DownloadStatus.isPendingOrActive(latest.status)) {
                    DownloadActionSheetRow(
                        label = "Pause Download",
                        iconRole = AppIconRole.PAUSE,
                        tint = palette.textPrimary,
                        testTag = "download_sheet_pause",
                        onClick = {
                            activeActionItem = null
                            viewModel.pauseDownload(latest.id)
                        }
                    )
                }

                if (latest.status == DownloadStatus.PAUSED) {
                    DownloadActionSheetRow(
                        label = "Resume Download",
                        iconRole = AppIconRole.PLAY,
                        tint = accent,
                        testTag = "download_sheet_resume",
                        onClick = {
                            activeActionItem = null
                            viewModel.resumeDownload(latest.id)
                        }
                    )
                }

                if (latest.status == DownloadStatus.FAILED) {
                    DownloadActionSheetRow(
                        label = "Retry with Fresh Link",
                        iconRole = AppIconRole.REFRESH,
                        tint = accent,
                        testTag = "download_sheet_retry",
                        onClick = {
                            activeActionItem = null
                            viewModel.retryDownload(latest.id)
                        }
                    )
                }

                if (latest.status == DownloadStatus.QUEUED && (queueIndexById[latest.id] ?: 1) > 1) {
                    DownloadActionSheetRow(
                        label = "Move to Top of Queue",
                        iconRole = AppIconRole.SORT,
                        tint = palette.textPrimary,
                        testTag = "download_sheet_move_top",
                        onClick = {
                            activeActionItem = null
                            viewModel.moveDownloadToTop(latest.id)
                            Toast.makeText(context, "Moved to front of queue", Toast.LENGTH_SHORT).show()
                        }
                    )
                }

                DownloadActionSheetRow(
                    label = "Open Scene Details",
                    iconRole = AppIconRole.MOVIE,
                    tint = palette.textPrimary,
                    testTag = "download_sheet_open_details",
                    onClick = {
                        activeActionItem = null
                        viewModel.openDownloadedSceneDetails(latest)
                    }
                )

                HorizontalDivider(
                    color = palette.border.copy(alpha = 0.6f),
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                )

                DownloadActionSheetRow(
                    label = if (latest.status == DownloadStatus.COMPLETED) "Delete Offline File" else "Cancel & Delete",
                    iconRole = AppIconRole.DELETE,
                    tint = MaterialTheme.colorScheme.error,
                    testTag = "download_sheet_delete",
                    onClick = {
                        activeActionItem = null
                        pendingDeleteItem = latest
                    }
                )
            }
        }
    }

    // Confirm Single Delete Dialog
    pendingDeleteItem?.let { itemToDelete ->
        AlertDialog(
            onDismissRequest = { pendingDeleteItem = null },
            shape = VaultDialogShape,
            containerColor = palette.surface,
            title = {
                Text(
                    text = "Delete Download?",
                    color = palette.textPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = "This removes \"${DownloadsFilterEngine.resolveDisplayTitle(itemToDelete)}\" and frees its local storage immediately.",
                    color = palette.textSecondary,
                    fontSize = 13.5.sp,
                    lineHeight = 19.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val id = itemToDelete.id
                        pendingDeleteItem = null
                        viewModel.deleteDownload(id)
                    },
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = Color.White
                    ),
                    modifier = Modifier.testTag("download_confirm_delete_button")
                ) {
                    Text("Delete", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = { pendingDeleteItem = null },
                    shape = CircleShape,
                    border = BorderStroke(1.dp, palette.border),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = palette.textSecondary)
                ) {
                    Text("Cancel", fontWeight = FontWeight.SemiBold)
                }
            }
        )
    }

    // Confirm Clear Completed Dialog
    if (showClearCompletedDialog) {
        AlertDialog(
            onDismissRequest = { showClearCompletedDialog = false },
            shape = VaultDialogShape,
            containerColor = palette.surface,
            title = {
                Text(
                    text = "Clear Completed Downloads?",
                    color = palette.textPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = "This permanently deletes all $completedCount completed offline video files from app storage.",
                    color = palette.textSecondary,
                    fontSize = 13.5.sp,
                    lineHeight = 19.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showClearCompletedDialog = false
                        viewModel.clearCompletedDownloads()
                    },
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = Color.White
                    )
                ) {
                    Text("Delete All", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = { showClearCompletedDialog = false },
                    shape = CircleShape,
                    border = BorderStroke(1.dp, palette.border),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = palette.textSecondary)
                ) {
                    Text("Cancel", fontWeight = FontWeight.SemiBold)
                }
            }
        )
    }
}

@Composable
private fun DownloadsQueueSummaryBar(
    totalBytes: Long,
    hasActiveOrQueued: Boolean,
    hasPaused: Boolean,
    hasCompleted: Boolean,
    onPauseAll: () -> Unit,
    onResumeAll: () -> Unit,
    onClearCompleted: () -> Unit
) {
    val palette = LocalVaultPalette.current
    val accent = LocalAccentColor.current

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Surface(
            color = palette.cardBg,
            shape = CircleShape,
            border = BorderStroke(1.dp, palette.border.copy(alpha = 0.7f))
        ) {
            Text(
                text = "Private Storage • ${DownloadStorage.formatBytes(totalBytes)}",
                color = palette.textSecondary,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
            )
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (hasActiveOrQueued) {
                Surface(
                    onClick = onPauseAll,
                    color = palette.cardBg,
                    shape = CircleShape,
                    border = BorderStroke(1.dp, palette.border),
                    modifier = Modifier.testTag("downloads_pause_all_chip")
                ) {
                    Text(
                        text = "Pause All",
                        color = palette.textPrimary,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            } else if (hasPaused) {
                Surface(
                    onClick = onResumeAll,
                    color = accent.copy(alpha = 0.14f),
                    shape = CircleShape,
                    border = BorderStroke(1.dp, accent.copy(alpha = 0.45f)),
                    modifier = Modifier.testTag("downloads_resume_all_chip")
                ) {
                    Text(
                        text = "Resume All",
                        color = accent,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            } else if (hasCompleted) {
                Surface(
                    onClick = onClearCompleted,
                    color = palette.cardBg,
                    shape = CircleShape,
                    border = BorderStroke(1.dp, palette.border),
                    modifier = Modifier.testTag("downloads_clear_completed_chip")
                ) {
                    Text(
                        text = "Clear Done",
                        color = palette.textSecondary,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DownloadSceneRowCard(
    item: DownloadEntity,
    queuePosition: Int?,
    isBetaTest: Boolean,
    onCardClick: () -> Unit,
    onCardLongClick: () -> Unit,
    onProgressCircleClick: () -> Unit
) {
    val context = LocalContext.current
    val palette = LocalVaultPalette.current
    val accent = LocalAccentColor.current

    val isJav = item.isJavStash
    val coverAspectRatio = if (isJav) {
        StashDbApiService.JAVSTASH_COVER_ASPECT_RATIO
    } else {
        16f / 9f
    }
    // Keep visual row height balanced while honoring exact StashDB (16:9) vs JAVStash (545:366) card proportions
    val thumbnailWidth = if (isJav) 118.dp else 132.dp

    val displayTitle = remember(item.id, item.isJavStash, item.javCode, item.title) {
        DownloadsFilterEngine.resolveDisplayTitle(item)
    }

    val statusText = remember(
        item.status,
        item.statusDetail,
        item.downloadedBytes,
        item.totalBytes,
        item.speedBytesPerSec,
        item.errorMessage,
        queuePosition
    ) {
        when (item.status) {
            DownloadStatus.QUEUED -> {
                val posLabel = queuePosition?.let { "#$it in queue" } ?: "Queued"
                "$posLabel • Waiting for previous"
            }
            DownloadStatus.RESOLVING_SOURCE -> item.statusDetail.ifBlank { "Finding torrent source..." }
            DownloadStatus.RESOLVING_DEBRID -> item.statusDetail.ifBlank { "Extracting fresh Debrid link..." }
            DownloadStatus.DOWNLOADING -> {
                if (item.statusDetail.isNotBlank()) {
                    item.statusDetail
                } else {
                    val dl = DownloadStorage.formatBytes(item.downloadedBytes)
                    val total = if (item.totalBytes > 0L) " / ${DownloadStorage.formatBytes(item.totalBytes)}" else ""
                    val spd = DownloadStorage.formatSpeed(item.speedBytesPerSec)
                    buildString {
                        append(dl)
                        append(total)
                        if (spd.isNotEmpty()) append(" • $spd")
                    }
                }
            }
            DownloadStatus.PAUSED -> {
                if (item.downloadedBytes > 0L) {
                    val total = if (item.totalBytes > 0L) " / ${DownloadStorage.formatBytes(item.totalBytes)}" else ""
                    "Paused • ${DownloadStorage.formatBytes(item.downloadedBytes)}$total"
                } else {
                    "Paused"
                }
            }
            DownloadStatus.COMPLETED -> {
                val sizeStr = DownloadStorage.formatBytes(item.totalBytes)
                "Offline Ready • $sizeStr"
            }
            DownloadStatus.FAILED -> item.errorMessage?.takeIf { it.isNotBlank() } ?: "Download failed • Tap to retry"
            else -> item.statusDetail
        }
    }

    val statusColor = when (item.status) {
        DownloadStatus.DOWNLOADING,
        DownloadStatus.RESOLVING_DEBRID,
        DownloadStatus.RESOLVING_SOURCE -> accent
        DownloadStatus.COMPLETED -> Color(0xFF22C55E)
        DownloadStatus.FAILED -> MaterialTheme.colorScheme.error
        else -> palette.textSecondary
    }

    val isActiveHighlight = DownloadStatus.isInFlight(item.status)
    val cardBorderColor = if (isActiveHighlight) {
        accent.copy(alpha = 0.45f)
    } else {
        palette.border.copy(alpha = 0.75f)
    }

    Surface(
        color = palette.cardBg,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, cardBorderColor),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .combinedClickable(
                onClick = onCardClick,
                onLongClick = onCardLongClick
            )
            .testTag("download_item_card_${item.sceneId}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // LEFT: Scene Cover Card honoring StashDB (16:9) vs JAVStash (545:366) exact aspect ratio
            Box(
                modifier = Modifier
                    .width(thumbnailWidth)
                    .aspectRatio(coverAspectRatio)
                    .clip(RoundedCornerShape(11.dp))
                    .background(palette.surface)
                    .border(0.8.dp, palette.border.copy(alpha = 0.6f), RoundedCornerShape(11.dp))
            ) {
                val primaryUrl = item.coverUrl.trim()
                val fallbackUrl = item.fallbackCoverUrl.trim()
                var useFallback by remember(item.id, primaryUrl, fallbackUrl) { mutableStateOf(false) }
                val effectiveUrl = if (useFallback && fallbackUrl.isNotEmpty()) fallbackUrl else primaryUrl.ifEmpty { fallbackUrl }

                if (effectiveUrl.isNotEmpty()) {
                    val imgRequest = remember(effectiveUrl, context, isJav) {
                        ImageRequest.Builder(context)
                            .data(effectiveUrl)
                            .size(480, if (isJav) 324 else 270)
                            .crossfade(true)
                            .build()
                    }
                    AsyncImage(
                        model = imgRequest,
                        contentDescription = displayTitle,
                        contentScale = ContentScale.Crop,
                        onError = {
                            if (!useFallback && fallbackUrl.isNotEmpty() && fallbackUrl != effectiveUrl) {
                                useFallback = true
                            }
                        },
                        modifier = Modifier
                            .fillMaxSize()
                            .privacyImageBlur(isBetaTest)
                    )
                } else {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = appIcon(AppIconRole.MOVIE),
                            contentDescription = null,
                            tint = palette.textSecondary.copy(alpha = 0.5f),
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }

                // Subtle quality or source badge at bottom-start of the cover
                val pillLabel = item.resolvedQualityLabel.takeIf { it.isNotBlank() }
                    ?: if (isJav) "JAV" else null
                if (!pillLabel.isNullOrBlank()) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(5.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color.Black.copy(alpha = 0.72f))
                            .padding(horizontal = 5.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = pillLabel,
                            color = Color.White,
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.Bold,
                            lineHeight = 11.sp,
                            maxLines = 1
                        )
                    }
                }
            }

            // MIDDLE (Right of the cover card): Title + Studio/Metadata + Live Status
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(vertical = 2.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = displayTitle,
                    color = palette.textPrimary,
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.Bold,
                    lineHeight = 19.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag("download_item_title_${item.sceneId}")
                )

                val metaLine = remember(item.studioName, item.isJavStash, item.title, displayTitle) {
                    val studio = item.studioName?.trim().orEmpty()
                    when {
                        studio.isNotEmpty() -> studio
                        item.isJavStash && item.title.isNotBlank() && !item.title.equals(displayTitle, ignoreCase = true) -> item.title
                        else -> ""
                    }
                }
                if (metaLine.isNotEmpty()) {
                    Text(
                        text = metaLine,
                        color = palette.textSecondary.copy(alpha = 0.85f),
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Text(
                    text = statusText,
                    color = statusColor,
                    fontSize = 11.5.sp,
                    fontWeight = if (isActiveHighlight || item.status == DownloadStatus.COMPLETED) {
                        FontWeight.SemiBold
                    } else {
                        FontWeight.Normal
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag("download_item_status_${item.sceneId}")
                )
            }

            // FAR RIGHT: Circular Progress Ring with live percentage inside
            DownloadProgressRingBadge(
                status = item.status,
                progressPercent = item.progressPercent,
                queuePosition = queuePosition,
                onClick = onProgressCircleClick,
                modifier = Modifier.testTag("download_item_progress_${item.sceneId}")
            )
        }
    }
}

@Composable
private fun DownloadProgressRingBadge(
    status: String,
    progressPercent: Int,
    queuePosition: Int?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalVaultPalette.current
    val accent = LocalAccentColor.current
    val successGreen = Color(0xFF22C55E)
    val errorColor = MaterialTheme.colorScheme.error

    val animatedProgress by animateFloatAsState(
        targetValue = when (status) {
            DownloadStatus.COMPLETED -> 1f
            DownloadStatus.DOWNLOADING,
            DownloadStatus.PAUSED -> (progressPercent / 100f).coerceIn(0f, 1f)
            else -> 0f
        },
        animationSpec = tween(durationMillis = 320),
        label = "download_progress_sweep"
    )

    val isIndeterminate = status == DownloadStatus.RESOLVING_SOURCE || status == DownloadStatus.RESOLVING_DEBRID
    val infiniteTransition = rememberInfiniteTransition(label = "download_indeterminate_spin")
    val spinAngle by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1050, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "download_spin_angle"
    )

    val ringColor = when (status) {
        DownloadStatus.DOWNLOADING,
        DownloadStatus.RESOLVING_DEBRID,
        DownloadStatus.RESOLVING_SOURCE -> accent
        DownloadStatus.PAUSED -> accent.copy(alpha = 0.55f)
        DownloadStatus.COMPLETED -> successGreen
        DownloadStatus.FAILED -> errorColor
        else -> palette.textSecondary.copy(alpha = 0.45f)
    }

    val trackColor = palette.border.copy(alpha = 0.55f)

    Box(
        modifier = modifier
            .size(50.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(46.dp)) {
            val strokeWidth = 3.4.dp.toPx()
            val inset = strokeWidth / 2f
            val arcSize = Size(size.width - strokeWidth, size.height - strokeWidth)
            val topLeft = Offset(inset, inset)

            // Base circular track
            drawArc(
                color = trackColor,
                startAngle = 0f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
            )

            if (isIndeterminate) {
                drawArc(
                    color = ringColor,
                    startAngle = spinAngle - 90f,
                    sweepAngle = 95f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                )
            } else if (animatedProgress > 0f) {
                drawArc(
                    color = ringColor,
                    startAngle = -90f,
                    sweepAngle = 360f * animatedProgress,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                )
            }
        }

        // Center content inside the circle
        when (status) {
            DownloadStatus.DOWNLOADING -> {
                Text(
                    text = "${progressPercent.coerceIn(0, 100)}%",
                    color = palette.textPrimary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                    textAlign = TextAlign.Center
                )
            }

            DownloadStatus.RESOLVING_SOURCE,
            DownloadStatus.RESOLVING_DEBRID -> {
                Icon(
                    imageVector = appIcon(AppIconRole.CLOUD_DOWNLOAD),
                    contentDescription = "Extracting Link",
                    tint = accent,
                    modifier = Modifier.size(18.dp)
                )
            }

            DownloadStatus.QUEUED -> {
                Text(
                    text = queuePosition?.let { "#$it" } ?: "Q",
                    color = palette.textSecondary,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
            }

            DownloadStatus.PAUSED -> {
                if (progressPercent > 0) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = appIcon(AppIconRole.PLAY, isActive = true),
                            contentDescription = "Resume Download",
                            tint = accent,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = "$progressPercent%",
                            color = palette.textSecondary,
                            fontSize = 8.5.sp,
                            fontWeight = FontWeight.Bold,
                            lineHeight = 9.sp
                        )
                    }
                } else {
                    Icon(
                        imageVector = appIcon(AppIconRole.PLAY, isActive = true),
                        contentDescription = "Resume Download",
                        tint = accent,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            DownloadStatus.COMPLETED -> {
                Icon(
                    imageVector = appIcon(AppIconRole.PLAY, isActive = true),
                    contentDescription = "Play Offline",
                    tint = successGreen,
                    modifier = Modifier
                        .size(19.dp)
                        .padding(start = 1.dp)
                )
            }

            DownloadStatus.FAILED -> {
                Icon(
                    imageVector = appIcon(AppIconRole.REFRESH),
                    contentDescription = "Retry Download",
                    tint = errorColor,
                    modifier = Modifier.size(19.dp)
                )
            }
        }
    }
}

@Composable
private fun DownloadActionSheetRow(
    label: String,
    iconRole: AppIconRole,
    tint: Color,
    testTag: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Icon(
            imageVector = appIcon(iconRole),
            contentDescription = label,
            tint = tint,
            modifier = Modifier.size(22.dp)
        )
        Text(
            text = label,
            color = tint,
            fontSize = 15.5.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun DownloadsEmptyState(
    hasAnyDownloads: Boolean,
    searchQuery: String,
    sortOption: DownloadSortOption,
    onClearFilters: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalVaultPalette.current
    val accent = LocalAccentColor.current

    Box(
        modifier = modifier.padding(horizontal = 32.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .clip(CircleShape)
                    .background(palette.cardBg)
                    .border(1.dp, palette.border, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = appIcon(AppIconRole.DOWNLOAD),
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(32.dp)
                )
            }

            Text(
                text = if (hasAnyDownloads) "No matching downloads" else "No Downloads Yet",
                color = palette.textPrimary,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )

            Text(
                text = if (hasAnyDownloads) {
                    if (searchQuery.isNotBlank()) {
                        "No downloads matched \"$searchQuery\"."
                    } else {
                        "No downloads found under ${sortOption.displayName}."
                    }
                } else {
                    "Tap the download icon in any Scene Details header to queue scenes. Debrid links are extracted fresh one-by-one in the background."
                },
                color = palette.textSecondary,
                fontSize = 13.5.sp,
                lineHeight = 19.sp,
                textAlign = TextAlign.Center
            )

            if (hasAnyDownloads) {
                Spacer(modifier = Modifier.height(4.dp))
                OutlinedButton(
                    onClick = onClearFilters,
                    shape = CircleShape,
                    border = BorderStroke(1.dp, accent.copy(alpha = 0.6f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = accent)
                ) {
                    Text("Reset Filter", fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}
