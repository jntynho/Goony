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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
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
import com.example.R
import com.example.data.local.entity.DownloadEntity
import com.example.data.local.entity.DownloadSourceType
import com.example.data.local.entity.DownloadStatus
import com.example.data.local.entity.defaultStudioLogoConfigFor
import com.example.data.local.entity.normalizeStudioConfigKey
import com.example.data.local.entity.toStashScene
import com.example.downloads.DownloadStorage
import com.example.network.HosterSourceInspector
import com.example.network.PornhubScraper
import com.example.network.StashDbApiService
import com.example.network.XhamsterCatalogScraper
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
    val landscapeLogoState = LocalLandscapeLogoState.current

    val isJav = item.isJavStash
    val coverAspectRatio = if (isJav) {
        StashDbApiService.JAVSTASH_COVER_ASPECT_RATIO
    } else {
        16f / 9f
    }
    // Unified cover width so JAVStash and 16:9 cards align identically along the left column,
    // while each preserves its authentic cover aspect ratio (545:366 for JAVStash vs 16:9).
    val thumbnailWidth = 138.dp
    val thumbnailHeight = if (isJav) {
        thumbnailWidth * (366f / 545f)
    } else {
        thumbnailWidth * (9f / 16f)
    }

    val parsedScene = remember(item.id, item.sceneJson) {
        runCatching { item.toStashScene() }.getOrNull()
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

    // Studio Logo on Landscape resolution (honors exact per-studio position, scale, and shadow settings)
    val rawStudioName = remember(
        parsedScene?.studioName,
        parsedScene?.parentStudioName,
        parsedScene?.studioId,
        item.studioName,
        item.sceneId
    ) {
        parsedScene?.studioName?.trim().orEmpty()
            .ifEmpty { item.studioName?.trim().orEmpty() }
            .ifEmpty { parsedScene?.parentStudioName?.trim().orEmpty() }
            .ifEmpty {
                if (parsedScene?.studioId.equals("sexmex", ignoreCase = true) ||
                    item.sceneId.contains("sexmex", ignoreCase = true)
                ) {
                    "SexMex"
                } else {
                    ""
                }
            }
    }
    val parentStudioName = parsedScene?.parentStudioName?.trim().orEmpty()
    val studioId = parsedScene?.studioId?.trim().orEmpty()
    val studioKey = remember(rawStudioName) {
        normalizeStudioConfigKey(rawStudioName)
    }
    val parentKey = remember(parentStudioName) {
        normalizeStudioConfigKey(parentStudioName)
    }
    val isParentCustomized = remember(landscapeLogoState.configs, studioKey, parentKey) {
        !landscapeLogoState.configs.containsKey(studioKey) &&
            parentKey.isNotEmpty() &&
            landscapeLogoState.configs.containsKey(parentKey)
    }
    val logoConfig = remember(landscapeLogoState.configs, studioKey, parentKey) {
        landscapeLogoState.configs[studioKey]
            ?: landscapeLogoState.configs[parentKey]
            ?: defaultStudioLogoConfigFor(studioKey)
    }
    val immediateLogoUrl = remember(
        parsedScene?.studioLogo,
        studioId,
        landscapeLogoState.studioLogosByName,
        studioKey,
        parentKey,
        rawStudioName,
        parentStudioName,
        isParentCustomized
    ) {
        val isPornhubCard = rawStudioName.equals("PornHub", ignoreCase = true) ||
            studioId.equals("pornhub", ignoreCase = true)
        val isXhamsterCard = rawStudioName.equals("xHamster", ignoreCase = true) ||
            studioId.equals("xhamster", ignoreCase = true)
        val directFallbackLogo = when {
            isPornhubCard -> PornhubScraper.PORNHUB_LANDSCAPE_LOGO_URL
            isXhamsterCard -> XhamsterCatalogScraper.XHAMSTER_LOGO_URL
            else -> null
        }
        val sceneStudioLogo = parsedScene?.studioLogo?.trim()?.takeIf { it.isNotEmpty() }
        if (isParentCustomized) {
            landscapeLogoState.studioLogosByName[parentKey]
                ?: StashDbApiService.getCachedStudioLogo(parentStudioName)
                ?: sceneStudioLogo
                ?: landscapeLogoState.studioLogosByName[studioKey]
                ?: StashDbApiService.getCachedStudioLogo(rawStudioName)
                ?: directFallbackLogo
        } else {
            sceneStudioLogo
                ?: landscapeLogoState.studioLogosByName[studioKey]
                ?: landscapeLogoState.studioLogosByName[parentKey]
                ?: StashDbApiService.getCachedStudioLogo(rawStudioName)
                ?: directFallbackLogo
        }
    }
    var fetchedStudioLogoUrl by remember(rawStudioName, immediateLogoUrl) {
        mutableStateOf<String?>(null)
    }

    // Resolve video duration (from metadata or probed asynchronously from completed local file)
    var resolvedDurationSeconds by remember(item.id, item.durationSeconds) {
        val initial = item.durationSeconds?.takeIf { it > 0 }
            ?: DownloadsFilterEngine.getCachedDurationSeconds(item.id)
            ?: parsedScene?.durationSeconds?.takeIf { it > 0 }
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
        item.progressPercent,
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
                "$posLabel • Waiting"
            }
            DownloadStatus.RESOLVING_SOURCE -> item.statusDetail.ifBlank {
                if (!detectedHosterLabel.isNullOrBlank()) "Preparing $detectedHosterLabel..." else "Finding source..."
            }
            DownloadStatus.RESOLVING_DEBRID -> item.statusDetail.ifBlank {
                if (!detectedHosterLabel.isNullOrBlank()) "Extracting $detectedHosterLabel..." else "Extracting link..."
            }
            DownloadStatus.DOWNLOADING -> {
                if (item.statusDetail.isNotBlank()) {
                    item.statusDetail
                } else {
                    val pct = item.progressPercent.coerceIn(0, 100)
                    val dl = DownloadStorage.formatBytes(item.downloadedBytes)
                    val total = if (item.totalBytes > 0L) " / ${DownloadStorage.formatBytes(item.totalBytes)}" else ""
                    val spd = DownloadStorage.formatSpeed(item.speedBytesPerSec)
                    buildString {
                        if (pct > 0) {
                            append("$pct% • ")
                        }
                        append(dl)
                        append(total)
                        if (spd.isNotEmpty()) append(" • $spd")
                    }
                }
            }
            DownloadStatus.PAUSED -> {
                val pct = item.progressPercent.coerceIn(0, 100)
                if (item.downloadedBytes > 0L) {
                    val total = if (item.totalBytes > 0L) " / ${DownloadStorage.formatBytes(item.totalBytes)}" else ""
                    if (pct > 0) {
                        "Paused $pct% • ${DownloadStorage.formatBytes(item.downloadedBytes)}$total"
                    } else {
                        "Paused • ${DownloadStorage.formatBytes(item.downloadedBytes)}$total"
                    }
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
        DownloadStatus.RESOLVING_SOURCE -> palette.textPrimary.copy(alpha = 0.84f)
        DownloadStatus.COMPLETED -> palette.textSecondary.copy(alpha = 0.88f)
        DownloadStatus.FAILED -> MaterialTheme.colorScheme.error
        else -> palette.textSecondary.copy(alpha = 0.78f)
    }

    val isCompleted = item.status == DownloadStatus.COMPLETED
    val showInlineQuality = !strictQualityBadge.isNullOrBlank() && item.status != DownloadStatus.FAILED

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
                    color = palette.border.copy(alpha = 0.65f),
                    shape = RoundedCornerShape(10.dp)
                )
        ) {
            val primaryUrl = item.coverUrl.trim()
            val fallbackUrl = item.fallbackCoverUrl.trim()
            var useFallback by remember(item.id, primaryUrl, fallbackUrl) { mutableStateOf(false) }
            val effectiveUrl = if (useFallback && fallbackUrl.isNotEmpty()) fallbackUrl else primaryUrl.ifEmpty { fallbackUrl }
            var isCoverLoaded by remember(effectiveUrl) { mutableStateOf(effectiveUrl.isEmpty()) }
            var isCoverError by remember(effectiveUrl) { mutableStateOf(false) }
            var wasMemoryCacheHit by remember(effectiveUrl) { mutableStateOf(false) }

            val coverImageAlpha = com.example.ui.components.rememberSceneCoverRevealAlpha(
                isImageLoaded = isCoverLoaded,
                isImageError = isCoverError,
                wasMemoryCacheHit = wasMemoryCacheHit,
                label = "download_cover_alpha"
            )

            if (coverImageAlpha < 0.99f && effectiveUrl.isNotEmpty() && !isCoverError) {
                val shimmerBrush = com.example.ui.components.ShimmerBrush(targetValue = 900f)
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = 1f - coverImageAlpha }
                        .background(palette.cardBg)
                        .background(shimmerBrush)
                )
            }

            if (effectiveUrl.isNotEmpty() && !isCoverError) {
                val imgRequest = remember(effectiveUrl, context, isJav) {
                    ImageRequest.Builder(context)
                        .data(effectiveUrl)
                        .size(if (isJav) 552 else 520, if (isJav) 372 else 292)
                        .crossfade(false)
                        .allowHardware(true)
                        .memoryCacheKey(effectiveUrl)
                        .diskCacheKey(effectiveUrl)
                        .build()
                }
                AsyncImage(
                    model = imgRequest,
                    contentDescription = displayTitle,
                    contentScale = ContentScale.Crop,
                    onSuccess = { state ->
                        if (state.result.dataSource == coil.decode.DataSource.MEMORY_CACHE) {
                            wasMemoryCacheHit = true
                        }
                        isCoverLoaded = true
                        isCoverError = false
                    },
                    onError = {
                        if (!useFallback && fallbackUrl.isNotEmpty() && fallbackUrl != effectiveUrl) {
                            useFallback = true
                            isCoverLoaded = false
                            isCoverError = false
                        } else {
                            isCoverLoaded = true
                            isCoverError = true
                        }
                    },
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = coverImageAlpha }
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

            // Studio Logo on Landscape Card (reuses exact per-studio position, scale, and shadow config)
            if (landscapeLogoState.enabled && logoConfig.enabled && rawStudioName.isNotBlank()) {
                LaunchedEffect(rawStudioName, studioId, immediateLogoUrl, isParentCustomized) {
                    val isDirectPlatformCard = rawStudioName.equals("PornHub", ignoreCase = true) ||
                        studioId.equals("pornhub", ignoreCase = true) ||
                        rawStudioName.equals("xHamster", ignoreCase = true) ||
                        studioId.equals("xhamster", ignoreCase = true)
                    if (!isDirectPlatformCard && immediateLogoUrl.isNullOrBlank()) {
                        val lookupName = if (isParentCustomized && parentStudioName.isNotBlank()) {
                            parentStudioName
                        } else {
                            rawStudioName
                        }
                        fetchedStudioLogoUrl = StashDbApiService.resolveStudioLogoFromStashDb(
                            studioName = lookupName,
                            apiKey = if (isJav) landscapeLogoState.javstashApiKey else landscapeLogoState.stashDbApiKey,
                            isJavStash = isJav
                        )
                    }
                }

                val effectiveLogoUrl = immediateLogoUrl ?: fetchedStudioLogoUrl
                val fallbackRes = if (effectiveLogoUrl.isNullOrBlank() && rawStudioName.equals("SexMex", ignoreCase = true)) {
                    R.drawable.ic_sexmex
                } else {
                    null
                }
                val logoAlpha by animateFloatAsState(
                    targetValue = if (isCoverLoaded) 1f else 0f,
                    animationSpec = tween(durationMillis = 220),
                    label = "download_card_studio_logo_alpha"
                )

                LandscapeCardStudioLogoBadge(
                    studioLogoUrl = effectiveLogoUrl,
                    fallbackDrawableRes = fallbackRes,
                    studioName = rawStudioName,
                    config = logoConfig,
                    alphaMultiplier = logoAlpha,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        Spacer(modifier = Modifier.width(12.dp))

        // MIDDLE (Right of the cover card): Title + Actress Name (+N) + Size • Duration • Quality
        // Strictly locked to thumbnailHeight with tailored vertical proportions for JAVStash vs 16:9
        Column(
            modifier = Modifier
                .weight(1f)
                .height(thumbnailHeight)
                .padding(vertical = if (isJav) 4.dp else 1.dp)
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
                fontSize = if (isJav) 14.5.sp else 13.5.sp,
                fontWeight = FontWeight.Bold,
                lineHeight = if (isJav) 18.5.sp else 16.5.sp,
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
                        fontSize = if (isJav) 12.5.sp else 11.5.sp,
                        lineHeight = if (isJav) 15.sp else 14.sp,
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
                            fontSize = if (isJav) 12.sp else 11.sp,
                            lineHeight = if (isJav) 14.sp else 13.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = statusText,
                    color = statusColor,
                    fontSize = if (isJav) 12.sp else 11.sp,
                    lineHeight = if (isJav) 15.sp else 14.sp,
                    fontWeight = if (isActiveHighlight || isCompleted) {
                        FontWeight.SemiBold
                    } else {
                        FontWeight.Medium
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .testTag("download_item_status_${item.sceneId}")
                )

                if (showInlineQuality) {
                    Text(
                        text = " • ",
                        color = palette.textSecondary.copy(alpha = 0.6f),
                        fontSize = if (isJav) 12.sp else 11.sp,
                        lineHeight = if (isJav) 15.sp else 14.sp,
                        maxLines = 1
                    )
                    Text(
                        text = strictQualityBadge.orEmpty(),
                        color = palette.textPrimary.copy(alpha = 0.80f),
                        fontSize = if (isJav) 12.sp else 11.sp,
                        lineHeight = if (isJav) 15.sp else 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.testTag("download_item_quality_badge_${item.sceneId}")
                    )
                }
            }
        }

        // FAR RIGHT: Simple, Soft Circular Progress & Pause/Resume Control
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
                initialScale = 0.86f,
                animationSpec = tween(220, easing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f))
            ),
            exit = fadeOut(
                animationSpec = tween(240, easing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f))
            ) + shrinkHorizontally(
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMediumLow
                ),
                shrinkTowards = Alignment.End
            ) + scaleOut(
                targetScale = 0.84f,
                animationSpec = tween(220)
            )
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Spacer(modifier = Modifier.width(8.dp))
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
 * Simple, calm, non-glowing circular download progress & pause/resume button.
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
    val errorColor = MaterialTheme.colorScheme.error

    val animatedProgress by animateFloatAsState(
        targetValue = when (status) {
            DownloadStatus.COMPLETED -> 1f
            DownloadStatus.DOWNLOADING,
            DownloadStatus.PAUSED -> (progressPercent / 100f).coerceIn(0f, 1f)
            else -> 0f
        },
        animationSpec = tween(
            durationMillis = 320,
            easing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
        ),
        label = "download_progress_sweep"
    )

    val isIndeterminate = status == DownloadStatus.RESOLVING_SOURCE || status == DownloadStatus.RESOLVING_DEBRID
    val infiniteTransition = rememberInfiniteTransition(label = "download_soft_ring_transition")
    val spinAngle by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "download_spin_angle"
    )

    val surfaceFill = palette.surface.copy(alpha = 0.90f)
    val trackColor = palette.border.copy(alpha = 0.55f)
    val progressColor = when (status) {
        DownloadStatus.DOWNLOADING,
        DownloadStatus.RESOLVING_DEBRID,
        DownloadStatus.RESOLVING_SOURCE -> palette.textPrimary.copy(alpha = 0.78f)
        DownloadStatus.PAUSED -> palette.textSecondary.copy(alpha = 0.52f)
        DownloadStatus.FAILED -> errorColor.copy(alpha = 0.82f)
        else -> palette.textSecondary.copy(alpha = 0.42f)
    }

    Box(
        modifier = modifier
            .size(48.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(40.dp)) {
            val centerOffset = Offset(size.width / 2f, size.height / 2f)
            val strokePx = 2.1.dp.toPx()
            val inset = strokePx / 2f
            val arcDiameter = size.minDimension - strokePx
            val arcTopLeft = Offset(inset, inset)
            val arcSize = Size(arcDiameter, arcDiameter)

            // Soft, flat circular base (no radial glow or pulsing halos)
            drawCircle(
                color = surfaceFill,
                radius = (size.minDimension / 2f) - inset,
                center = centerOffset
            )

            // Subtle circular track
            drawArc(
                color = trackColor,
                startAngle = 0f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = arcTopLeft,
                size = arcSize,
                style = Stroke(width = strokePx, cap = StrokeCap.Round)
            )

            if (isIndeterminate) {
                drawArc(
                    color = progressColor,
                    startAngle = spinAngle - 90f,
                    sweepAngle = 96f,
                    useCenter = false,
                    topLeft = arcTopLeft,
                    size = arcSize,
                    style = Stroke(width = strokePx, cap = StrokeCap.Round)
                )
            } else if (animatedProgress > 0.005f) {
                drawArc(
                    color = progressColor,
                    startAngle = -90f,
                    sweepAngle = 360f * animatedProgress,
                    useCenter = false,
                    topLeft = arcTopLeft,
                    size = arcSize,
                    style = Stroke(width = strokePx, cap = StrokeCap.Round)
                )
            }
        }

        // Clean center icon/state with gentle morph transition
        AnimatedContent(
            targetState = status,
            transitionSpec = {
                (fadeIn(tween(180)) + scaleIn(initialScale = 0.85f, animationSpec = tween(180))) togetherWith
                    (fadeOut(tween(140)) + scaleOut(targetScale = 0.85f, animationSpec = tween(140)))
            },
            label = "download_soft_control_icon"
        ) { targetStatus ->
            when (targetStatus) {
                DownloadStatus.DOWNLOADING -> {
                    Icon(
                        imageVector = appIcon(AppIconRole.PAUSE, isActive = false),
                        contentDescription = "Pause Download",
                        tint = palette.textPrimary.copy(alpha = 0.88f),
                        modifier = Modifier.size(16.dp)
                    )
                }

                DownloadStatus.RESOLVING_SOURCE,
                DownloadStatus.RESOLVING_DEBRID -> {
                    Icon(
                        imageVector = appIcon(AppIconRole.PAUSE, isActive = false),
                        contentDescription = "Pause Download",
                        tint = palette.textSecondary.copy(alpha = 0.82f),
                        modifier = Modifier.size(15.dp)
                    )
                }

                DownloadStatus.QUEUED -> {
                    Text(
                        text = queuePosition?.let { "#$it" } ?: "Q",
                        color = palette.textSecondary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        textAlign = TextAlign.Center
                    )
                }

                DownloadStatus.PAUSED -> {
                    Icon(
                        imageVector = appIcon(AppIconRole.PLAY, isActive = true),
                        contentDescription = "Resume Download",
                        tint = palette.textPrimary.copy(alpha = 0.88f),
                        modifier = Modifier.size(16.dp)
                    )
                }

                DownloadStatus.FAILED -> {
                    Icon(
                        imageVector = appIcon(AppIconRole.REFRESH),
                        contentDescription = "Retry Download",
                        tint = errorColor.copy(alpha = 0.88f),
                        modifier = Modifier.size(16.dp)
                    )
                }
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
