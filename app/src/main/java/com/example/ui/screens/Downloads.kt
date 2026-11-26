package com.example.ui.screens

import android.media.MediaMetadataRetriever
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.togetherWith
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
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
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
import com.example.data.local.entity.DownloadSourceType
import com.example.data.local.entity.DownloadStatus
import com.example.data.local.entity.toStashScene
import com.example.downloads.DownloadStorage
import com.example.network.HosterSourceInspector
import com.example.network.StashDbApiService
import com.example.ui.MainViewModel
import com.example.ui.ScreenState
import com.example.ui.components.AppTophead
import com.example.ui.components.NavIconType
import com.example.ui.components.VaultDialogShape
import com.example.ui.theme.LocalAccentColor
import com.example.ui.theme.LocalBetaTestPrivacy
import com.example.ui.theme.LocalVaultPalette
import com.example.ui.theme.icons.AppIconRole
import com.example.ui.theme.icons.appIcon
import com.example.ui.theme.privacyImageBlur
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.URLDecoder
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.cos
import kotlin.math.sin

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

private data class PerformerDisplayInfo(
    val primaryName: String,
    val remainingCount: Int
)

private object DownloadsFilterEngine {
    private val NON_ALNUM_REGEX = Regex("[^a-z0-9\\s]+")
    private val WHITESPACE_REGEX = Regex("\\s+")
    private val VR_TOKEN_REGEX = Regex(
        """(?i)(\bvr\b|vr180|vr360|virtualreality|\bsbs\b|sidebyside|3630p|4096p|5400p|2880p|3600p|2700p|3840x1920|4096x2048|5760x2880|7260x3630|7680x3840|8192x4096)"""
    )
    private val VR_RES_P_REGEX = Regex(
        """(?i)\b(5400|4320|4096|3840|3630|3600|3200|3000|2880|2700|2160|1920|1440|1080)\s*p\b"""
    )
    private val VR_RES_DIM_REGEX = Regex(
        """(?i)\b\d{4,5}\s*x\s*(5400|4320|4096|3840|3630|3600|3200|3000|2880|2700|2160|1920)\b"""
    )

    private val probedDurationCache = ConcurrentHashMap<String, Int>()

    fun getCachedDurationSeconds(downloadId: String): Int? = probedDurationCache[downloadId]

    fun cacheProbedDurationSeconds(downloadId: String, seconds: Int) {
        if (seconds > 0) {
            probedDurationCache[downloadId] = seconds
        }
    }

    fun resolveDisplayTitle(item: DownloadEntity): String {
        val rawTitle = item.title.trim()
        return if (item.isJavStash) {
            val code = item.javCode?.trim()?.takeIf { it.isNotEmpty() }
                ?: StashDbApiService.extractJavCode(item.javCode, rawTitle)?.takeIf { it.isNotBlank() }
            when {
                !code.isNullOrBlank() && rawTitle.isNotEmpty() && !rawTitle.equals(code, ignoreCase = true) -> {
                    if (rawTitle.startsWith(code, ignoreCase = true)) {
                        rawTitle
                    } else {
                        "$code • $rawTitle"
                    }
                }
                !code.isNullOrBlank() -> code
                else -> rawTitle
            }
        } else {
            rawTitle
        }.ifBlank { "Untitled Scene" }
    }

    fun resolvePerformerDisplayInfo(item: DownloadEntity): PerformerDisplayInfo {
        val parsedScene = runCatching { item.toStashScene() }.getOrNull()
        val femaleNames = parsedScene?.femalePerformers
            ?.map { it.name.trim() }
            ?.filter { it.isNotEmpty() }
            ?.distinct()
            .orEmpty()
        val allSceneNames = if (femaleNames.isNotEmpty()) {
            femaleNames
        } else {
            parsedScene?.allPerformers
                ?.map { it.name.trim() }
                ?.filter { it.isNotEmpty() }
                ?.distinct()
                .orEmpty()
        }
        val summaryNames = item.performersSummary
            .split(",")
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()

        val performers = if (allSceneNames.isNotEmpty()) allSceneNames else summaryNames
        if (performers.isNotEmpty()) {
            return PerformerDisplayInfo(
                primaryName = performers.first(),
                remainingCount = (performers.size - 1).coerceAtLeast(0)
            )
        }

        val fallbackStudio = item.studioName?.trim().orEmpty()
        return PerformerDisplayInfo(
            primaryName = fallbackStudio,
            remainingCount = 0
        )
    }

    /**
     * Enforces strict cover quality badge rules:
     * - Standard scenes: ONLY "1080p" or "2160p" (never 720p, HD, hoster names, or JAV).
     * - VR scenes: "<detected_res> VR" (e.g., "3630p VR", "4096p VR") from magnet/metadata, or "VR" if no resolution is detected.
     */
    fun resolveStrictCoverQualityBadge(item: DownloadEntity): String? {
        val decodedDurable = runCatching {
            URLDecoder.decode(item.durableSourceUri, "UTF-8")
        }.getOrDefault(item.durableSourceUri)
        val decodedBackup = runCatching {
            URLDecoder.decode(item.backupSourceUri, "UTF-8")
        }.getOrDefault(item.backupSourceUri)

        val parsedScene = runCatching { item.toStashScene() }.getOrNull()
        val isSceneVr = parsedScene != null && StashDbApiService.isVrScene(parsedScene)

        val combinedSources = listOf(
            item.resolvedQualityLabel,
            item.preferredQuality,
            decodedDurable,
            decodedBackup,
            item.title
        ).joinToString(" ")

        val isVr = isSceneVr ||
            item.preferredQuality.contains("vr", ignoreCase = true) ||
            item.resolvedQualityLabel.contains("vr", ignoreCase = true) ||
            VR_TOKEN_REGEX.containsMatchIn(combinedSources)

        if (isVr) {
            val resNumber = VR_RES_P_REGEX.find(combinedSources)?.groupValues?.getOrNull(1)
                ?: VR_RES_DIM_REGEX.find(combinedSources)?.groupValues?.getOrNull(1)
            return if (!resNumber.isNullOrBlank()) {
                "${resNumber}p VR"
            } else {
                "VR"
            }
        }

        val lower = combinedSources.lowercase(Locale.US)
        return when {
            lower.contains("2160p") || lower.contains("2160") || lower.contains("4k") || lower.contains("uhd") -> "2160p"
            lower.contains("1080p") || lower.contains("1080") || lower.contains("fhd") || lower.contains("fullhd") -> "1080p"
            else -> null
        }
    }

    fun formatVideoDuration(totalSeconds: Int?): String {
        val secs = totalSeconds ?: return ""
        if (secs <= 0) return ""
        val hours = secs / 3600
        val minutes = (secs % 3600) / 60
        val seconds = secs % 60
        return if (hours > 0) {
            String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.US, "%02d:%02d", minutes, seconds)
        }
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
            if (it.status == DownloadStatus.COMPLETED) {
                maxOf(it.totalBytes, it.downloadedBytes)
            } else {
                it.downloadedBytes
            }
        }
    }

    // Always display Private Storage with total formatted size below Downloads in the header
    val headerSubtitle = remember(totalOfflineBytes) {
        "Private Storage • ${DownloadStorage.formatBytes(totalOfflineBytes)}"
    }

    val hasActiveOrQueued = activeCount > 0 || queuedCount > 0
    val hasQueueToggleControl = hasActiveOrQueued || pausedCount > 0
    val clearDoneRed = Color(0xFFEF4444)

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
                searchPlaceholder = "Search title, code, actress...",
                searchTestTag = "downloads_search_input",
                enableBackHandler = false,
                actions = {
                    // 1. Clear Done (Red Trash Icon)
                    AnimatedVisibility(
                        visible = completedCount > 0,
                        enter = fadeIn(tween(220)) + scaleIn(tween(220), initialScale = 0.84f),
                        exit = fadeOut(tween(180)) + scaleOut(tween(180), targetScale = 0.84f)
                    ) {
                        IconButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                showClearCompletedDialog = true
                            },
                            modifier = Modifier.testTag("downloads_clear_completed_chip")
                        ) {
                            Icon(
                                imageVector = appIcon(AppIconRole.DELETE),
                                contentDescription = "Clear Done",
                                tint = clearDoneRed,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }

                    // 2. Smooth Morphing Pause All / Resume All Icon Button (Neutral tint, no accent interaction)
                    AnimatedVisibility(
                        visible = hasQueueToggleControl,
                        enter = fadeIn(tween(220)) + scaleIn(tween(220), initialScale = 0.84f),
                        exit = fadeOut(tween(180)) + scaleOut(tween(180), targetScale = 0.84f)
                    ) {
                        val isPauseAllMode = hasActiveOrQueued
                        IconButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                if (isPauseAllMode) {
                                    viewModel.pauseAllDownloads()
                                } else {
                                    viewModel.resumeAllDownloads()
                                }
                            },
                            modifier = Modifier.testTag(
                                if (isPauseAllMode) "downloads_pause_all_chip" else "downloads_resume_all_chip"
                            )
                        ) {
                            AnimatedContent(
                                targetState = isPauseAllMode,
                                transitionSpec = {
                                    (fadeIn(
                                        animationSpec = tween(
                                            durationMillis = 240,
                                            easing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
                                        )
                                    ) + scaleIn(
                                        initialScale = 0.78f,
                                        animationSpec = spring(
                                            dampingRatio = Spring.DampingRatioNoBouncy,
                                            stiffness = Spring.StiffnessMedium
                                        )
                                    )) togetherWith (fadeOut(
                                        animationSpec = tween(durationMillis = 150)
                                    ) + scaleOut(
                                        targetScale = 0.78f,
                                        animationSpec = tween(durationMillis = 150)
                                    ))
                                },
                                label = "downloads_header_pause_resume_morph"
                            ) { pauseMode ->
                                Icon(
                                    imageVector = appIcon(
                                        if (pauseMode) AppIconRole.PAUSE else AppIconRole.PLAY,
                                        isActive = false
                                    ),
                                    contentDescription = if (pauseMode) "Pause All" else "Resume All",
                                    tint = palette.textPrimary,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                    }

                    // 3. Sort Button (Strictly neutral palette.textPrimary, no accent color interaction)
                    IconButton(
                        onClick = { showSortSheet = true },
                        modifier = Modifier.testTag("downloads_sort_button")
                    ) {
                        Icon(
                            imageVector = appIcon(AppIconRole.SORT, isActive = false),
                            contentDescription = "Sort Downloads",
                            tint = palette.textPrimary,
                            modifier = Modifier.size(22.dp)
                        )
                    }

                    // 4. Search Button (Strictly neutral palette.textPrimary)
                    IconButton(
                        onClick = { isSearchExpanded = true },
                        modifier = Modifier.testTag("downloads_search_button")
                    ) {
                        Icon(
                            imageVector = appIcon(AppIconRole.SEARCH, isActive = false),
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
                        start = 16.dp,
                        end = 16.dp,
                        top = 12.dp,
                        bottom = 112.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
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

    // Sort Options ModalBottomSheet (Title-only rows without subtitle description)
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
                            .padding(horizontal = 14.dp, vertical = 12.dp)
                            .testTag("downloads_sort_option_${option.name.lowercase()}"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = option.displayName,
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
                    val fullError = latest.errorMessage?.trim().orEmpty()
                    if (fullError.isNotEmpty()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(MaterialTheme.colorScheme.error.copy(alpha = 0.11f))
                                .border(
                                    1.dp,
                                    MaterialTheme.colorScheme.error.copy(alpha = 0.30f),
                                    RoundedCornerShape(14.dp)
                                )
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "Failure Reason",
                                color = MaterialTheme.colorScheme.error,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = fullError,
                                color = palette.textPrimary,
                                fontSize = 12.5.sp,
                                lineHeight = 17.5.sp
                            )
                        }
                    }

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

                    val isDebridAccountIssue = fullError.contains("Debrid", ignoreCase = true) ||
                        fullError.contains("permission", ignoreCase = true) ||
                        fullError.contains("token", ignoreCase = true) ||
                        fullError.contains("premium", ignoreCase = true) ||
                        fullError.contains("API key", ignoreCase = true)
                    if (isDebridAccountIssue) {
                        DownloadActionSheetRow(
                            label = "Open Debrid Settings",
                            iconRole = AppIconRole.SETTINGS,
                            tint = palette.textPrimary,
                            testTag = "download_sheet_open_settings",
                            onClick = {
                                activeActionItem = null
                                viewModel.navigateTo(ScreenState.Settings)
                            }
                        )
                    }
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
    // Exact cover card dimensions & height lock so right-hand elements never exceed cover bounds
    val thumbnailWidth = if (isJav) 130.dp else 138.dp
    val thumbnailHeight = if (isJav) {
        thumbnailWidth * (366f / 545f)
    } else {
        thumbnailWidth * (9f / 16f)
    }

    val displayTitle = remember(item.id, item.isJavStash, item.javCode, item.title) {
        DownloadsFilterEngine.resolveDisplayTitle(item)
    }

    val performerInfo = remember(item.id, item.sceneJson, item.performersSummary, item.studioName) {
        DownloadsFilterEngine.resolvePerformerDisplayInfo(item)
    }

    val strictQualityBadge = remember(
        item.id,
        item.resolvedQualityLabel,
        item.preferredQuality,
        item.durableSourceUri,
        item.backupSourceUri,
        item.title,
        item.sceneJson
    ) {
        DownloadsFilterEngine.resolveStrictCoverQualityBadge(item)
    }

    // Resolve video duration (from metadata or probed asynchronously from completed local file)
    var resolvedDurationSeconds by remember(item.id, item.durationSeconds) {
        val initial = item.durationSeconds?.takeIf { it > 0 }
            ?: DownloadsFilterEngine.getCachedDurationSeconds(item.id)
            ?: runCatching { item.toStashScene().durationSeconds?.takeIf { it > 0 } }.getOrNull()
            ?: 0
        mutableIntStateOf(initial)
    }

    LaunchedEffect(item.id, item.status, item.localFilePath, resolvedDurationSeconds) {
        if (resolvedDurationSeconds <= 0 &&
            item.status == DownloadStatus.COMPLETED &&
            item.localFilePath.isNotBlank()
        ) {
            val probed = withContext(Dispatchers.IO) {
                runCatching {
                    val file = File(item.localFilePath)
                    if (!file.exists()) return@runCatching 0
                    val retriever = MediaMetadataRetriever()
                    try {
                        retriever.setDataSource(file.absolutePath)
                        val durMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                        (durMs / 1000L).toInt()
                    } finally {
                        runCatching { retriever.release() }
                    }
                }.getOrDefault(0)
            }
            if (probed > 0) {
                DownloadsFilterEngine.cacheProbedDurationSeconds(item.id, probed)
                resolvedDurationSeconds = probed
            }
        }
    }

    val detectedHosterLabel = remember(item.sourceType, item.durableSourceUri) {
        if (item.sourceType == DownloadSourceType.HOSTER_URL || item.sourceType == DownloadSourceType.DIRECT_URL) {
            HosterSourceInspector.detectHosterLabel(item.durableSourceUri)
        } else {
            null
        }
    }

    val statusText = remember(
        item.status,
        item.statusDetail,
        item.downloadedBytes,
        item.totalBytes,
        item.speedBytesPerSec,
        item.errorMessage,
        detectedHosterLabel,
        queuePosition,
        resolvedDurationSeconds
    ) {
        when (item.status) {
            DownloadStatus.QUEUED -> {
                val posLabel = queuePosition?.let { "#$it in queue" } ?: "Queued"
                "$posLabel • Waiting for previous"
            }
            DownloadStatus.RESOLVING_SOURCE -> item.statusDetail.ifBlank {
                if (!detectedHosterLabel.isNullOrBlank()) "Preparing $detectedHosterLabel source..." else "Finding torrent source..."
            }
            DownloadStatus.RESOLVING_DEBRID -> item.statusDetail.ifBlank {
                if (!detectedHosterLabel.isNullOrBlank()) "Extracting fresh $detectedHosterLabel link..." else "Extracting fresh Debrid link..."
            }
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
                val effectiveBytes = maxOf(item.totalBytes, item.downloadedBytes)
                val sizeStr = DownloadStorage.formatBytes(effectiveBytes)
                val durationStr = DownloadsFilterEngine.formatVideoDuration(resolvedDurationSeconds)
                if (durationStr.isNotEmpty()) {
                    "$sizeStr • $durationStr"
                } else {
                    sizeStr
                }
            }
            DownloadStatus.FAILED -> item.errorMessage?.takeIf { it.isNotBlank() } ?: "Download failed • Tap to retry"
            else -> item.statusDetail
        }
    }

    val isActiveHighlight = DownloadStatus.isInFlight(item.status)
    val statusColor = when (item.status) {
        DownloadStatus.DOWNLOADING,
        DownloadStatus.RESOLVING_DEBRID,
        DownloadStatus.RESOLVING_SOURCE -> accent
        DownloadStatus.COMPLETED -> palette.textSecondary.copy(alpha = 0.88f)
        DownloadStatus.FAILED -> MaterialTheme.colorScheme.error
        else -> palette.textSecondary.copy(alpha = 0.78f)
    }

    val isCompleted = item.status == DownloadStatus.COMPLETED

    // Frameless scene row: NO outer card background or border around the item
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(thumbnailHeight)
            .clip(RoundedCornerShape(10.dp))
            .combinedClickable(
                onClick = onCardClick,
                onLongClick = onCardLongClick
            )
            .testTag("download_item_card_${item.sceneId}"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // LEFT: Scene Cover Card honoring StashDB (16:9) vs JAVStash (545:366) exact aspect ratio
        Box(
            modifier = Modifier
                .width(thumbnailWidth)
                .height(thumbnailHeight)
                .aspectRatio(coverAspectRatio)
                .clip(RoundedCornerShape(10.dp))
                .background(palette.surface)
                .border(
                    width = 0.8.dp,
                    color = if (isActiveHighlight) accent.copy(alpha = 0.55f) else palette.border.copy(alpha = 0.65f),
                    shape = RoundedCornerShape(10.dp)
                )
        ) {
            val primaryUrl = item.coverUrl.trim()
            val fallbackUrl = item.fallbackCoverUrl.trim()
            var useFallback by remember(item.id, primaryUrl, fallbackUrl) { mutableStateOf(false) }
            val effectiveUrl = if (useFallback && fallbackUrl.isNotEmpty()) fallbackUrl else primaryUrl.ifEmpty { fallbackUrl }

            if (effectiveUrl.isNotEmpty()) {
                val imgRequest = remember(effectiveUrl, context, isJav) {
                    ImageRequest.Builder(context)
                        .data(effectiveUrl)
                        .size(520, if (isJav) 350 else 292)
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

            // Strict quality badge (ONLY 1080p, 2160p, <res> VR, or VR)
            if (!strictQualityBadge.isNullOrBlank()) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(6.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(Color.Black.copy(alpha = 0.76f))
                        .border(0.5.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(5.dp))
                        .padding(horizontal = 5.5.dp, vertical = 2.dp)
                        .testTag("download_item_quality_badge_${item.sceneId}")
                ) {
                    Text(
                        text = strictQualityBadge,
                        color = Color.White,
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        lineHeight = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        Spacer(modifier = Modifier.width(12.dp))

        // MIDDLE (Right of the cover card): Title + Actress Name (+N) + Status / Size • Duration
        // Strictly locked to thumbnailHeight so text never overflows above or below the cover card
        Column(
            modifier = Modifier
                .weight(1f)
                .height(thumbnailHeight)
                .padding(vertical = if (isJav) 2.5.dp else 1.dp)
                .animateContentSize(
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioNoBouncy,
                        stiffness = Spring.StiffnessMediumLow
                    )
                ),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = displayTitle,
                color = palette.textPrimary,
                fontSize = if (isJav) 14.sp else 13.5.sp,
                fontWeight = FontWeight.Bold,
                lineHeight = if (isJav) 17.5.sp else 16.5.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("download_item_title_${item.sceneId}")
            )

            if (performerInfo.primaryName.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Text(
                        text = performerInfo.primaryName,
                        color = palette.textSecondary.copy(alpha = 0.92f),
                        fontSize = if (isJav) 12.sp else 11.5.sp,
                        lineHeight = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .testTag("download_item_performer_${item.sceneId}")
                    )

                    if (performerInfo.remainingCount > 0) {
                        Text(
                            text = "+${performerInfo.remainingCount}",
                            color = palette.textSecondary.copy(alpha = 0.85f),
                            fontSize = if (isJav) 11.5.sp else 11.sp,
                            lineHeight = 13.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }
                }
            }

            Text(
                text = statusText,
                color = statusColor,
                fontSize = if (isJav) 11.5.sp else 11.sp,
                lineHeight = 14.sp,
                fontWeight = if (isActiveHighlight || isCompleted) {
                    FontWeight.SemiBold
                } else {
                    FontWeight.Medium
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("download_item_status_${item.sceneId}")
            )
        }

        // FAR RIGHT: Glowing Double-Ring Glassmorphic Progress Badge
        // Smoothly fades & collapses out when download completes so title & metadata expand into the space
        AnimatedVisibility(
            visible = !isCompleted,
            enter = fadeIn(tween(240)) + expandHorizontally(
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMediumLow
                ),
                expandFrom = Alignment.End
            ) + scaleIn(
                initialScale = 0.82f,
                animationSpec = tween(240, easing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f))
            ),
            exit = fadeOut(
                animationSpec = tween(260, easing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f))
            ) + shrinkHorizontally(
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMediumLow
                ),
                shrinkTowards = Alignment.End
            ) + scaleOut(
                targetScale = 0.78f,
                animationSpec = tween(240)
            )
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Spacer(modifier = Modifier.width(10.dp))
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
}

/**
 * Glowing Double-Ring Glassmorphic Circular Download Indicator with prominent percentage typography.
 */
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
    val errorColor = MaterialTheme.colorScheme.error

    val animatedProgress by animateFloatAsState(
        targetValue = when (status) {
            DownloadStatus.COMPLETED -> 1f
            DownloadStatus.DOWNLOADING,
            DownloadStatus.PAUSED -> (progressPercent / 100f).coerceIn(0f, 1f)
            else -> 0f
        },
        animationSpec = tween(
            durationMillis = 360,
            easing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
        ),
        label = "download_progress_sweep"
    )

    val isIndeterminate = status == DownloadStatus.RESOLVING_SOURCE || status == DownloadStatus.RESOLVING_DEBRID
    val infiniteTransition = rememberInfiniteTransition(label = "download_double_ring_transition")
    val spinAngle by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1150, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "download_spin_angle"
    )
    val glowPulse by infiniteTransition.animateFloat(
        initialValue = 0.16f,
        targetValue = 0.30f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1400, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "download_glow_pulse"
    )

    val ringColor = when (status) {
        DownloadStatus.DOWNLOADING,
        DownloadStatus.RESOLVING_DEBRID,
        DownloadStatus.RESOLVING_SOURCE -> accent
        DownloadStatus.PAUSED -> accent.copy(alpha = 0.70f)
        DownloadStatus.FAILED -> errorColor
        else -> palette.textSecondary.copy(alpha = 0.55f)
    }

    val isActive = status == DownloadStatus.DOWNLOADING || isIndeterminate
    val effectiveGlowAlpha = if (isActive) glowPulse else 0.12f
    val glassCoreBg = palette.cardBg.copy(alpha = 0.78f)
    val outerRingColor = if (isActive || status == DownloadStatus.PAUSED || status == DownloadStatus.FAILED) {
        ringColor.copy(alpha = 0.30f)
    } else {
        palette.border.copy(alpha = 0.55f)
    }
    val innerTrackColor = palette.border.copy(alpha = 0.42f)

    Box(
        modifier = modifier
            .size(48.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(46.dp)) {
            val centerOffset = Offset(size.width / 2f, size.height / 2f)
            val fullRadius = size.minDimension / 2f

            // 1. Glassmorphic disc base + soft radial ambient glow
            drawCircle(
                color = glassCoreBg,
                radius = fullRadius - 1.dp.toPx(),
                center = centerOffset
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        ringColor.copy(alpha = effectiveGlowAlpha),
                        ringColor.copy(alpha = effectiveGlowAlpha * 0.35f),
                        Color.Transparent
                    ),
                    center = centerOffset,
                    radius = fullRadius
                ),
                radius = fullRadius - 1.dp.toPx(),
                center = centerOffset
            )

            // 2. Outer Ring (Ring #1 of the Double-Ring design)
            val outerStroke = 1.15.dp.toPx()
            val outerInset = outerStroke / 2f
            drawArc(
                color = outerRingColor,
                startAngle = 0f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = Offset(outerInset, outerInset),
                size = Size(size.width - outerStroke, size.height - outerStroke),
                style = Stroke(width = outerStroke, cap = StrokeCap.Round)
            )

            // 3. Inner Ring Track + Glowing Progress Sweep (Ring #2 of the Double-Ring design)
            val innerStroke = 3.1.dp.toPx()
            val glowStroke = 6.2.dp.toPx()
            val ringGap = 3.4.dp.toPx()
            val innerInset = outerStroke + ringGap + (innerStroke / 2f)
            val innerArcDiameter = size.width - (innerInset * 2f)
            val innerTopLeft = Offset(innerInset, innerInset)
            val innerArcSize = Size(innerArcDiameter, innerArcDiameter)
            val innerRadius = innerArcDiameter / 2f

            drawArc(
                color = innerTrackColor,
                startAngle = 0f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = innerTopLeft,
                size = innerArcSize,
                style = Stroke(width = innerStroke, cap = StrokeCap.Round)
            )

            if (isIndeterminate) {
                val startDeg = spinAngle - 90f
                val sweepDeg = 104f
                // Soft glow halo behind the spinning arc
                drawArc(
                    color = ringColor.copy(alpha = 0.24f),
                    startAngle = startDeg,
                    sweepAngle = sweepDeg,
                    useCenter = false,
                    topLeft = innerTopLeft,
                    size = innerArcSize,
                    style = Stroke(width = glowStroke, cap = StrokeCap.Round)
                )
                // Main crisp spinning arc
                drawArc(
                    color = ringColor,
                    startAngle = startDeg,
                    sweepAngle = sweepDeg,
                    useCenter = false,
                    topLeft = innerTopLeft,
                    size = innerArcSize,
                    style = Stroke(width = innerStroke, cap = StrokeCap.Round)
                )
            } else if (animatedProgress > 0.005f) {
                val sweepDeg = 360f * animatedProgress
                // Soft luminous halo behind active progress arc
                drawArc(
                    color = ringColor.copy(alpha = 0.25f),
                    startAngle = -90f,
                    sweepAngle = sweepDeg,
                    useCenter = false,
                    topLeft = innerTopLeft,
                    size = innerArcSize,
                    style = Stroke(width = glowStroke, cap = StrokeCap.Round)
                )
                // Main crisp progress arc
                drawArc(
                    color = ringColor,
                    startAngle = -90f,
                    sweepAngle = sweepDeg,
                    useCenter = false,
                    topLeft = innerTopLeft,
                    size = innerArcSize,
                    style = Stroke(width = innerStroke, cap = StrokeCap.Round)
                )

                // Glowing leading tip dot on the progress arc
                val endAngleRad = Math.toRadians((-90f + sweepDeg).toDouble())
                val tipX = centerOffset.x + (innerRadius * cos(endAngleRad)).toFloat()
                val tipY = centerOffset.y + (innerRadius * sin(endAngleRad)).toFloat()
                val tipOffset = Offset(tipX, tipY)
                drawCircle(
                    color = ringColor.copy(alpha = 0.35f),
                    radius = 4.2.dp.toPx(),
                    center = tipOffset
                )
                drawCircle(
                    color = Color.White.copy(alpha = 0.92f),
                    radius = 1.45.dp.toPx(),
                    center = tipOffset
                )
            }
        }

        // Center content inside the glassmorphic double-ring
        when (status) {
            DownloadStatus.DOWNLOADING -> {
                Text(
                    text = "${progressPercent.coerceIn(0, 100)}%",
                    color = palette.textPrimary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = (-0.3).sp,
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
                    modifier = Modifier.size(16.dp)
                )
            }

            DownloadStatus.QUEUED -> {
                Text(
                    text = queuePosition?.let { "#$it" } ?: "Q",
                    color = palette.textSecondary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1
                )
            }

            DownloadStatus.PAUSED -> {
                if (progressPercent > 0) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = appIcon(AppIconRole.PLAY, isActive = true),
                            contentDescription = "Resume Download",
                            tint = accent,
                            modifier = Modifier.size(12.dp)
                        )
                        Text(
                            text = "$progressPercent%",
                            color = palette.textPrimary.copy(alpha = 0.9f),
                            fontSize = 8.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = (-0.2).sp,
                            lineHeight = 9.sp
                        )
                    }
                } else {
                    Icon(
                        imageVector = appIcon(AppIconRole.PLAY, isActive = true),
                        contentDescription = "Resume Download",
                        tint = accent,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            DownloadStatus.FAILED -> {
                Icon(
                    imageVector = appIcon(AppIconRole.REFRESH),
                    contentDescription = "Retry Download",
                    tint = errorColor,
                    modifier = Modifier.size(17.dp)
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
