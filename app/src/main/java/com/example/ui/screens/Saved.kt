package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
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
import android.widget.Toast
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.local.entity.LinkEntity
import com.example.network.HosterSourceInspector
import com.example.network.StashDbApiService
import com.example.network.StashScene
import com.example.network.VideoResolvers
import com.example.ui.MainViewModel
import com.example.ui.ScreenState
import com.example.ui.components.AppTophead
import com.example.ui.components.DownloadQualityPickerSheet
import com.example.ui.components.StreamLinksSheetContent
import com.example.ui.components.NavIconType
import com.example.ui.theme.LocalAccentColor
import com.example.ui.theme.LocalVaultPalette
import com.example.ui.theme.icons.AppIconRole
import com.example.ui.theme.icons.appIcon
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val SavedModeTransitionEasing = CubicBezierEasing(0.22f, 1.0f, 0.36f, 1.0f)

enum class SavedSceneSortOption(
    val displayName: String,
    val subtitle: String,
    val iconRole: AppIconRole
) {
    RECENTLY_SAVED("Recently Saved", "Most recently bookmarked scenes first", AppIconRole.BOOKMARK),
    JAV_ONLY("Jav Only", "Show only JAV scenes in your saved collection", AppIconRole.SUBTITLE_CAT),
    ADD_SCENE("Add Scene", "Show manually added scenes only", AppIconRole.ADD_CIRCLE),
    RELEASE_DATE_NEWEST("Release Date (Newest)", "Newest release date first", AppIconRole.CALENDAR),
    RELEASE_DATE_OLDEST("Release Date (Oldest)", "Oldest release date first", AppIconRole.CALENDAR),
    TITLE_AZ("Title (A - Z)", "Alphabetical order from A to Z", AppIconRole.SORT),
    TITLE_ZA("Title (Z - A)", "Alphabetical order from Z to A", AppIconRole.SORT),
    DURATION("Duration", "Longest scene duration first", AppIconRole.MOVIE)
}

object SavedSceneSortEngine {
    private val LEADING_TITLE_NOISE_REGEX = Regex("""^[\s\[\]()【】（）［］{}""''“”‘’\-_:.•·|]+""")
    private val WHITESPACE_REGEX = Regex("""\s+""")

    fun isStrictJavScene(scene: StashScene, link: LinkEntity? = null): Boolean {
        if (StashDbApiService.isExplicitlyNonJavSource(scene)) return false
        if (scene.isJavStash) return true
        if (link?.aspectRatio?.equals("JAV", ignoreCase = true) == true) return true
        return StashDbApiService.isJavScene(scene)
    }

    fun normalizeSavedScene(scene: StashScene, link: LinkEntity? = null): StashScene {
        val isJav = isStrictJavScene(scene, link)
        val strictCode = if (isJav) {
            StashDbApiService.extractStrictJavCode(scene) ?: scene.code?.takeIf { it.isNotBlank() }
        } else {
            scene.code
        }
        val resolvedDate = scene.date?.takeIf { it.isNotBlank() } ?: link?.assignedDate?.takeIf { it > 0L }?.let {
            SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(it))
        }
        return if (scene.isJavStash != isJav || scene.code != strictCode || scene.date != resolvedDate) {
            scene.copy(
                isJavStash = isJav,
                code = strictCode,
                date = resolvedDate
            )
        } else {
            scene
        }
    }

    fun resolveDisplayedCardTitle(scene: StashScene): String {
        return if (scene.isJavStash) {
            StashDbApiService.extractStrictJavCode(scene)
                ?: StashDbApiService.extractJavCode(scene.code, scene.title)?.takeIf { it.isNotBlank() }
                ?: scene.title
        } else {
            scene.title
        }
    }

    fun normalizeTitleSortKey(rawTitle: String?): String {
        val trimmed = rawTitle?.trim().orEmpty()
        if (trimmed.isEmpty()) return ""
        val stripped = trimmed.replace(LEADING_TITLE_NOISE_REGEX, "").trim()
        val effective = stripped.ifEmpty { trimmed }
        return effective.replace(WHITESPACE_REGEX, " ").lowercase(Locale.US)
    }

    fun compareNaturalStrings(a: String, b: String): Int {
        var ia = 0
        var ib = 0
        val na = a.length
        val nb = b.length
        while (ia < na && ib < nb) {
            val ca = a[ia]
            val cb = b[ib]
            if (ca.isDigit() && cb.isDigit()) {
                var za = ia
                while (za < na && a[za] == '0') za++
                var zb = ib
                while (zb < nb && b[zb] == '0') zb++

                var ea = za
                while (ea < na && a[ea].isDigit()) ea++
                var eb = zb
                while (eb < nb && b[eb].isDigit()) eb++

                val lenA = ea - za
                val lenB = eb - zb
                if (lenA != lenB) return lenA.compareTo(lenB)

                for (k in 0 until lenA) {
                    val diff = a[za + k].compareTo(b[zb + k])
                    if (diff != 0) return diff
                }

                val rawLenA = ea - ia
                val rawLenB = eb - ib
                if (rawLenA != rawLenB) return rawLenA.compareTo(rawLenB)

                ia = ea
                ib = eb
            } else {
                if (ca != cb) return ca.compareTo(cb)
                ia++
                ib++
            }
        }
        return (na - ia).compareTo(nb - ib)
    }

    fun resolveReleaseDateMillis(scene: StashScene, link: LinkEntity? = null): Long? {
        val rawDate = scene.date?.trim().orEmpty()
        if (rawDate.isNotEmpty()) {
            StashDbApiService.parseDateToMillis(rawDate)?.takeIf { it > 0L }?.let { return it }
            VideoResolvers.parsePornhubDateToMillis(rawDate)?.takeIf { it > 0L }?.let { return it }
        }
        return link?.assignedDate?.takeIf { it > 0L }
    }

    fun sortAndFilterSavedScenes(
        savedScenes: List<StashScene>,
        allLinks: List<LinkEntity>,
        sortOption: SavedSceneSortOption,
        searchQuery: String = "",
        blockMalePerformers: Boolean = false
    ): List<StashScene> {
        val linksByKey = HashMap<String, LinkEntity>(allLinks.size * 2)
        val manualCreatedAtByKey = HashMap<String, Long>()
        for (link in allLinks) {
            val idKey = link.id.trim().lowercase(Locale.US)
            if (idKey.isNotEmpty()) {
                linksByKey[idKey] = link
            }
            val stashKey = link.stashDbId?.trim()?.lowercase(Locale.US).orEmpty()
            if (stashKey.isNotEmpty()) {
                linksByKey[stashKey] = link
            } else if (idKey.isNotEmpty()) {
                manualCreatedAtByKey[idKey] = link.createdAt
            }
        }

        val normalizedScenes = savedScenes.map { scene ->
            val key = scene.id.trim().lowercase(Locale.US)
            normalizeSavedScene(scene, linksByKey[key])
        }

        val q = searchQuery.trim().lowercase(Locale.US)
        val searchFiltered = if (q.isEmpty()) {
            normalizedScenes
        } else {
            normalizedScenes.filter { scene ->
                val searchablePerformers = if (blockMalePerformers) {
                    scene.femalePerformers
                } else {
                    scene.allPerformers.ifEmpty { scene.femalePerformers }
                }
                val displayedTitle = resolveDisplayedCardTitle(scene).lowercase(Locale.US)
                scene.title.lowercase(Locale.US).contains(q) ||
                    displayedTitle.contains(q) ||
                    scene.rawTitle?.lowercase(Locale.US)?.contains(q) == true ||
                    scene.code?.lowercase(Locale.US)?.contains(q) == true ||
                    scene.studioName?.lowercase(Locale.US)?.contains(q) == true ||
                    scene.parentStudioName?.lowercase(Locale.US)?.contains(q) == true ||
                    searchablePerformers.any { it.name.lowercase(Locale.US).contains(q) }
            }
        }

        val indexedScenes = searchFiltered.withIndex().toList()

        return when (sortOption) {
            SavedSceneSortOption.RECENTLY_SAVED -> searchFiltered

            SavedSceneSortOption.JAV_ONLY -> searchFiltered.filter { scene ->
                val key = scene.id.trim().lowercase(Locale.US)
                isStrictJavScene(scene, linksByKey[key])
            }

            SavedSceneSortOption.ADD_SCENE -> indexedScenes
                .filter { (_, scene) ->
                    scene.id.trim().lowercase(Locale.US) in manualCreatedAtByKey
                }
                .sortedWith { a, b ->
                    val timeA = manualCreatedAtByKey[a.value.id.trim().lowercase(Locale.US)] ?: 0L
                    val timeB = manualCreatedAtByKey[b.value.id.trim().lowercase(Locale.US)] ?: 0L
                    val cmp = timeB.compareTo(timeA)
                    if (cmp != 0) cmp else a.index.compareTo(b.index)
                }
                .map { it.value }

            SavedSceneSortOption.RELEASE_DATE_NEWEST -> {
                val todayDateKey = com.example.data.util.SceneReleasePolicy.currentLocalDateKey()
                val utcTz = java.util.TimeZone.getTimeZone("UTC")
                indexedScenes
                    .sortedWith { a, b ->
                        val linkA = linksByKey[a.value.id.trim().lowercase(Locale.US)]
                        val linkB = linksByKey[b.value.id.trim().lowercase(Locale.US)]
                        val dateA = resolveReleaseDateMillis(a.value, linkA)
                        val dateB = resolveReleaseDateMillis(b.value, linkB)
                        val keyA = com.example.data.util.SceneReleasePolicy.parseDateKey(a.value.date)
                            ?: dateA?.let { com.example.data.util.SceneReleasePolicy.currentLocalDateKey(utcTz, it) }
                        val keyB = com.example.data.util.SceneReleasePolicy.parseDateKey(b.value.date)
                            ?: dateB?.let { com.example.data.util.SceneReleasePolicy.currentLocalDateKey(utcTz, it) }
                        val bucketA = when {
                            keyA == null -> 2
                            keyA > todayDateKey -> 1
                            else -> 0
                        }
                        val bucketB = when {
                            keyB == null -> 2
                            keyB > todayDateKey -> 1
                            else -> 0
                        }
                        when {
                            bucketA != bucketB -> bucketA.compareTo(bucketB)
                            bucketA == 0 && dateA != null && dateB != null && dateA != dateB -> dateB.compareTo(dateA)
                            bucketA == 1 && dateA != null && dateB != null && dateA != dateB -> dateA.compareTo(dateB)
                            else -> a.index.compareTo(b.index)
                        }
                    }
                    .map { it.value }
            }

            SavedSceneSortOption.RELEASE_DATE_OLDEST -> indexedScenes
                .sortedWith { a, b ->
                    val linkA = linksByKey[a.value.id.trim().lowercase(Locale.US)]
                    val linkB = linksByKey[b.value.id.trim().lowercase(Locale.US)]
                    val dateA = resolveReleaseDateMillis(a.value, linkA)
                    val dateB = resolveReleaseDateMillis(b.value, linkB)
                    when {
                        dateA == null && dateB == null -> a.index.compareTo(b.index)
                        dateA == null -> 1
                        dateB == null -> -1
                        dateA != dateB -> dateA.compareTo(dateB)
                        else -> a.index.compareTo(b.index)
                    }
                }
                .map { it.value }

            SavedSceneSortOption.TITLE_AZ -> indexedScenes
                .sortedWith { a, b ->
                    val keyA = normalizeTitleSortKey(resolveDisplayedCardTitle(a.value))
                    val keyB = normalizeTitleSortKey(resolveDisplayedCardTitle(b.value))
                    when {
                        keyA.isEmpty() && keyB.isEmpty() -> a.index.compareTo(b.index)
                        keyA.isEmpty() -> 1
                        keyB.isEmpty() -> -1
                        else -> {
                            val cmp = compareNaturalStrings(keyA, keyB)
                            if (cmp != 0) cmp else a.index.compareTo(b.index)
                        }
                    }
                }
                .map { it.value }

            SavedSceneSortOption.TITLE_ZA -> indexedScenes
                .sortedWith { a, b ->
                    val keyA = normalizeTitleSortKey(resolveDisplayedCardTitle(a.value))
                    val keyB = normalizeTitleSortKey(resolveDisplayedCardTitle(b.value))
                    when {
                        keyA.isEmpty() && keyB.isEmpty() -> a.index.compareTo(b.index)
                        keyA.isEmpty() -> 1
                        keyB.isEmpty() -> -1
                        else -> {
                            val cmp = compareNaturalStrings(keyB, keyA)
                            if (cmp != 0) cmp else a.index.compareTo(b.index)
                        }
                    }
                }
                .map { it.value }

            SavedSceneSortOption.DURATION -> indexedScenes
                .sortedWith { a, b ->
                    val durA = a.value.durationSeconds?.takeIf { it > 0 }
                    val durB = b.value.durationSeconds?.takeIf { it > 0 }
                    when {
                        durA == null && durB == null -> a.index.compareTo(b.index)
                        durA == null -> 1
                        durB == null -> -1
                        durA != durB -> durB.compareTo(durA)
                        else -> a.index.compareTo(b.index)
                    }
                }
                .map { it.value }
        }
    }
}

/**
 * Dedicated Saved Scenes screen navigated from the Bookmark icon in the Home top bar.
 * Displays saved catalog scenes and manual Add Scene entries in a 2-column grid matching Actor.kt's exact design language,
 * with Add (+), Sort (ModalBottomSheet with Jav Only), and Search actions in the top head.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SavedScreen(
    viewModel: MainViewModel,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val palette = LocalVaultPalette.current
    val accent = LocalAccentColor.current
    val focusManager = LocalFocusManager.current

    val savedCatalogScenes by viewModel.savedCatalogScenes.collectAsStateWithLifecycle()
    val allLinks by viewModel.allLinks.collectAsStateWithLifecycle()
    val savingSceneIds by viewModel.savingHomeSceneIds.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val downloadPreparationState by viewModel.downloadPreparationState.collectAsStateWithLifecycle()

    var searchQuery by rememberSaveable { mutableStateOf("") }
    var isSearchExpanded by rememberSaveable { mutableStateOf(false) }
    var currentSort by rememberSaveable { mutableStateOf(SavedSceneSortOption.RECENTLY_SAVED) }
    var showSortSheet by remember { mutableStateOf(false) }
    var activeOverlayCardId by remember { mutableStateOf<String?>(null) }

    var isSelectionMode by rememberSaveable { mutableStateOf(false) }
    var selectedSceneIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var longPressedScene by remember { mutableStateOf<StashScene?>(null) }
    var downloadTargetScene by remember { mutableStateOf<StashScene?>(null) }
    var pendingDeleteScenes by remember { mutableStateOf<List<StashScene>>(emptyList()) }

    val activeVisibleScenes = remember(
        savedCatalogScenes,
        allLinks,
        currentSort,
        searchQuery,
        settings.blockMalePerformers
    ) {
        SavedSceneSortEngine.sortAndFilterSavedScenes(
            savedScenes = savedCatalogScenes,
            allLinks = allLinks,
            sortOption = currentSort,
            searchQuery = searchQuery,
            blockMalePerformers = settings.blockMalePerformers
        )
    }

    LaunchedEffect(savedCatalogScenes) {
        if (selectedSceneIds.isNotEmpty()) {
            val validIds = savedCatalogScenes.mapTo(HashSet()) { it.id }
            val pruned = selectedSceneIds.filterTo(HashSet()) { it in validIds }
            if (pruned.size != selectedSceneIds.size) {
                selectedSceneIds = pruned
            }
        }
        if (savedCatalogScenes.isEmpty() && isSelectionMode) {
            isSelectionMode = false
            selectedSceneIds = emptySet()
        }
    }

    val scrollKey = "saved_scenes_grid"
    val gridState = com.example.ui.components.rememberRestorableLazyGridState(
        scrollKey = scrollKey,
        viewModel = viewModel,
        itemCount = activeVisibleScenes.size,
        isSearchActive = searchQuery.isNotBlank(),
        resetKey = currentSort
    )

    BackHandler {
        when {
            pendingDeleteScenes.isNotEmpty() -> pendingDeleteScenes = emptyList()
            downloadTargetScene != null -> {
                downloadTargetScene = null
                viewModel.cancelDownloadPreparation()
            }
            longPressedScene != null -> longPressedScene = null
            showSortSheet -> showSortSheet = false
            isSelectionMode -> {
                isSelectionMode = false
                selectedSceneIds = emptySet()
            }
            activeOverlayCardId != null -> activeOverlayCardId = null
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

    LaunchedEffect(gridState.isScrollInProgress) {
        if (gridState.isScrollInProgress) {
            focusManager.clearFocus()
        }
    }

    LaunchedEffect(currentSort) {
        activeOverlayCardId = null
    }

    val allVisibleSelected = remember(activeVisibleScenes, selectedSceneIds) {
        activeVisibleScenes.isNotEmpty() && activeVisibleScenes.all { it.id in selectedSceneIds }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = palette.bg,
        contentWindowInsets = WindowInsets.statusBars,
        topBar = {
            if (isSelectionMode) {
                AppTophead(
                    title = if (selectedSceneIds.isEmpty()) "Select Scenes" else "${selectedSceneIds.size} Selected",
                    subtitle = null,
                    navIconType = NavIconType.CLOSE,
                    navContentDescription = "Exit Multi-Select",
                    navTestTag = "saved_multi_select_close_button",
                    onNavClick = {
                        isSelectionMode = false
                        selectedSceneIds = emptySet()
                    },
                    showBorder = false,
                    actions = {
                        IconButton(
                            onClick = {
                                selectedSceneIds = if (allVisibleSelected) {
                                    emptySet()
                                } else {
                                    activeVisibleScenes.mapTo(LinkedHashSet()) { it.id }
                                }
                            },
                            enabled = activeVisibleScenes.isNotEmpty(),
                            modifier = Modifier.testTag("saved_screen_select_all_button")
                        ) {
                            Icon(
                                imageVector = appIcon(AppIconRole.CHECK_CIRCLE, isActive = allVisibleSelected),
                                contentDescription = if (allVisibleSelected) "Deselect All" else "Select All",
                                tint = if (allVisibleSelected) accent else palette.textPrimary,
                                modifier = Modifier.size(22.dp)
                            )
                        }

                        IconButton(
                            onClick = {
                                val targets = savedCatalogScenes.filter { it.id in selectedSceneIds }
                                if (targets.isNotEmpty()) {
                                    pendingDeleteScenes = targets
                                }
                            },
                            enabled = selectedSceneIds.isNotEmpty(),
                            modifier = Modifier.testTag("saved_screen_delete_selected_button")
                        ) {
                            Icon(
                                imageVector = appIcon(AppIconRole.DELETE),
                                contentDescription = "Delete Selected Scenes",
                                tint = if (selectedSceneIds.isNotEmpty()) {
                                    MaterialTheme.colorScheme.error
                                } else {
                                    palette.textMuted.copy(alpha = 0.45f)
                                },
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                )
            } else {
                AppTophead(
                    title = "Saved",
                    subtitle = null,
                    navIconType = NavIconType.BACK,
                    onNavClick = {
                        if (isSearchExpanded) {
                            if (searchQuery.isNotEmpty()) {
                                searchQuery = ""
                            }
                            isSearchExpanded = false
                        } else {
                            onBack()
                        }
                    },
                    searchQuery = searchQuery,
                    onSearchQueryChange = { searchQuery = it },
                    isSearchExpanded = isSearchExpanded,
                    onSearchExpandedChange = { isSearchExpanded = it },
                    searchPlaceholder = "Search saved scenes, actors, studios...",
                    searchTestTag = "saved_screen_search_input",
                    onSearchSubmit = {
                        focusManager.clearFocus()
                    },
                    showBorder = false,
                    actions = {
                        // Multi-Select Button
                        IconButton(
                            onClick = {
                                activeOverlayCardId = null
                                isSearchExpanded = false
                                isSelectionMode = true
                                selectedSceneIds = emptySet()
                            },
                            enabled = savedCatalogScenes.isNotEmpty(),
                            modifier = Modifier.testTag("saved_screen_multi_select_button")
                        ) {
                            Icon(
                                imageVector = appIcon(AppIconRole.MULTI_SELECT),
                                contentDescription = "Multi-Select Saved Scenes",
                                tint = if (savedCatalogScenes.isNotEmpty()) {
                                    palette.textPrimary
                                } else {
                                    palette.textMuted.copy(alpha = 0.45f)
                                },
                                modifier = Modifier.size(22.dp)
                            )
                        }

                        // Add Scene (+) Button - unified visual size (22.dp) with balanced vector
                        IconButton(
                            onClick = {
                                viewModel.navigateTo(ScreenState.AddEditLink(linkId = null))
                            },
                            modifier = Modifier.testTag("saved_screen_add_scene_button")
                        ) {
                            Icon(
                                imageVector = appIcon(AppIconRole.ADD),
                                contentDescription = "Add Scene",
                                tint = palette.textPrimary,
                                modifier = Modifier.size(22.dp)
                            )
                        }

                        // Sort Button -> Opens ModalBottomSheet
                        IconButton(
                            onClick = { showSortSheet = true },
                            modifier = Modifier.testTag("saved_screen_sort_button")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = appIcon(AppIconRole.SORT),
                                    contentDescription = "Sort Saved Scenes",
                                    tint = palette.textPrimary,
                                    modifier = Modifier.size(22.dp)
                                )
                                if (currentSort != SavedSceneSortOption.RECENTLY_SAVED) {
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .offset(x = 2.dp, y = (-2).dp)
                                            .size(7.dp)
                                            .clip(CircleShape)
                                            .background(accent)
                                            .border(1.dp, palette.surface, CircleShape)
                                    )
                                }
                            }
                        }

                        // Search Button
                        IconButton(
                            onClick = { isSearchExpanded = true },
                            modifier = Modifier.testTag("saved_screen_search_button")
                        ) {
                            Icon(
                                imageVector = appIcon(AppIconRole.SEARCH),
                                contentDescription = "Search Saved Scenes",
                                tint = palette.textPrimary,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                )
            }
        }
    ) { paddingValues ->
        AnimatedContent(
            targetState = currentSort,
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues),
            transitionSpec = {
                (
                    fadeIn(animationSpec = tween(durationMillis = 280, easing = SavedModeTransitionEasing)) +
                        scaleIn(
                            initialScale = 0.975f,
                            animationSpec = tween(durationMillis = 300, easing = SavedModeTransitionEasing)
                        )
                    ) togetherWith (
                    fadeOut(animationSpec = tween(durationMillis = 160, easing = FastOutLinearInEasing)) +
                        scaleOut(
                            targetScale = 0.985f,
                            animationSpec = tween(durationMillis = 160, easing = FastOutLinearInEasing)
                        )
                    ) using SizeTransform(clip = false)
            },
            label = "saved_scenes_mode_transition"
        ) { activeSortMode ->
            val modeScenes = remember(
                savedCatalogScenes,
                allLinks,
                activeSortMode,
                searchQuery,
                settings.blockMalePerformers
            ) {
                SavedSceneSortEngine.sortAndFilterSavedScenes(
                    savedScenes = savedCatalogScenes,
                    allLinks = allLinks,
                    sortOption = activeSortMode,
                    searchQuery = searchQuery,
                    blockMalePerformers = settings.blockMalePerformers
                )
            }

            if (modeScenes.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = appIcon(
                                if (activeSortMode == SavedSceneSortOption.JAV_ONLY) {
                                    AppIconRole.SUBTITLE_CAT
                                } else {
                                    AppIconRole.BOOKMARK
                                }
                            ),
                            contentDescription = null,
                            tint = palette.textMuted,
                            modifier = Modifier.size(48.dp)
                        )
                        Text(
                            text = when {
                                searchQuery.isNotBlank() -> "No saved scenes found for \"$searchQuery\""
                                activeSortMode == SavedSceneSortOption.JAV_ONLY -> "No saved JAV scenes yet"
                                activeSortMode == SavedSceneSortOption.ADD_SCENE -> "No manually added scenes yet"
                                else -> "No saved scenes yet"
                            },
                            color = palette.textPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.Center
                        )
                        when {
                            searchQuery.isNotBlank() -> {
                                TextButton(onClick = { searchQuery = "" }) {
                                    Text("Clear Search", color = accent, fontWeight = FontWeight.Bold)
                                }
                            }
                            activeSortMode != SavedSceneSortOption.RECENTLY_SAVED -> {
                                TextButton(onClick = { currentSort = SavedSceneSortOption.RECENTLY_SAVED }) {
                                    Text("Show All Saved Scenes", color = accent, fontWeight = FontWeight.Bold)
                                }
                            }
                            else -> {
                                Text(
                                    text = "Tap the Bookmark icon on any scene in Home or Scene Details to save it here.",
                                    color = palette.textMuted,
                                    fontSize = 13.sp,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }
                }
            } else {
                LazyVerticalGrid(
                    state = gridState,
                    columns = GridCells.Fixed(2),
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("saved_scenes_grid"),
                    contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 120.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    items(modeScenes, key = { it.id }) { scene ->
                        val cardKey = "saved_feed_${scene.id}"
                        val isSaving = savingSceneIds.contains(scene.id)

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .animateItem(
                                    fadeInSpec = tween(durationMillis = 220),
                                    placementSpec = spring(
                                        dampingRatio = Spring.DampingRatioNoBouncy,
                                        stiffness = Spring.StiffnessMediumLow
                                    ),
                                    fadeOutSpec = tween(durationMillis = 150)
                                )
                        ) {
                            val isSelected = selectedSceneIds.contains(scene.id)
                            CompactCatalogLinkCard(
                                scene = scene,
                                isDirectVideoSource = false,
                                isActiveCard = !isSelectionMode && activeOverlayCardId == cardKey,
                                isSaved = true,
                                isSaving = isSaving,
                                onActivate = {
                                    if (!isSelectionMode) {
                                        activeOverlayCardId = cardKey
                                    }
                                },
                                onDismissActive = {
                                    if (activeOverlayCardId == cardKey) activeOverlayCardId = null
                                },
                                onPlay = {
                                    activeOverlayCardId = null
                                    viewModel.playHomeCatalogScene(scene)
                                },
                                onSave = {
                                    activeOverlayCardId = null
                                    viewModel.quickSaveHomeCatalogScene(scene)
                                },
                                onActorClick = { perf ->
                                    activeOverlayCardId = null
                                    if (perf != null) {
                                        viewModel.openHomeCatalogActor(scene, perf)
                                    }
                                },
                                onStudioClick = {
                                    activeOverlayCardId = null
                                    viewModel.openHomeCatalogStudio(scene)
                                },
                                onCardClick = {
                                    if (isSelectionMode) {
                                        selectedSceneIds = if (isSelected) {
                                            selectedSceneIds - scene.id
                                        } else {
                                            selectedSceneIds + scene.id
                                        }
                                    } else {
                                        viewModel.navigateTo(ScreenState.StashSceneDetails(scene))
                                    }
                                },
                                onLongPressOverride = {
                                    activeOverlayCardId = null
                                    longPressedScene = scene
                                },
                                isMultiSelectMode = isSelectionMode,
                                isSelectedInMultiSelect = isSelected,
                                preferCatalogueNativeAvatars = true,
                                onPeekCatalogueNativeAvatar = { perf ->
                                    viewModel.peekCatalogueNativePerformerAvatar(scene, perf)
                                },
                                onResolveCatalogueNativeAvatar = { perf ->
                                    viewModel.resolveCatalogueNativePerformerAvatar(scene, perf)
                                },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }
        }
    }

    if (showSortSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showSortSheet = false },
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
            },
            modifier = Modifier.testTag("saved_sort_bottom_sheet")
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
                        text = "Sort by",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = palette.textPrimary
                    )
                    AnimatedVisibility(
                        visible = currentSort != SavedSceneSortOption.RECENTLY_SAVED,
                        enter = fadeIn(tween(150)),
                        exit = fadeOut(tween(150))
                    ) {
                        Box(
                            modifier = Modifier
                                .height(48.dp)
                                .defaultMinSize(minWidth = 48.dp)
                                .clip(CircleShape)
                                .clickable {
                                    currentSort = SavedSceneSortOption.RECENTLY_SAVED
                                }
                                .padding(horizontal = 12.dp)
                                .testTag("saved_sort_reset_button"),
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

                Column(
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    SavedSceneSortOption.entries.forEach { mode ->
                        val isSelected = currentSort == mode
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(
                                    if (isSelected) accent.copy(alpha = 0.12f) else Color.Transparent
                                )
                                .clickable {
                                    showSortSheet = false
                                    if (currentSort != mode) {
                                        currentSort = mode
                                    }
                                }
                                .defaultMinSize(minHeight = 48.dp)
                                .padding(horizontal = 14.dp, vertical = 10.dp)
                                .testTag("saved_sort_option_${mode.name.lowercase()}"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = mode.displayName,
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
    }

    longPressedScene?.let { targetScene ->
        val actionSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { longPressedScene = null },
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
            modifier = Modifier.testTag("saved_scene_actions_bottom_sheet")
        ) {
            val sceneDisplayTitle = remember(targetScene) {
                SavedSceneSortEngine.resolveDisplayedCardTitle(targetScene).ifBlank { "Saved Scene" }
            }
            val matchedLink = remember(targetScene.id, allLinks) {
                val targetKey = targetScene.id.trim().lowercase(Locale.US)
                allLinks.firstOrNull { link ->
                    link.id.trim().lowercase(Locale.US) == targetKey ||
                        link.stashDbId?.trim()?.lowercase(Locale.US) == targetKey
                }
            }
            val attachedSourceHint = remember(matchedLink) {
                val urls = listOfNotNull(
                    matchedLink?.urlHD?.takeIf { it.isNotBlank() },
                    matchedLink?.url4K?.takeIf { it.isNotBlank() },
                    matchedLink?.urlVR?.takeIf { it.isNotBlank() }
                )
                val firstHoster = urls.firstNotNullOfOrNull { HosterSourceInspector.detectHosterLabel(it) }
                when {
                    !firstHoster.isNullOrBlank() -> firstHoster
                    !matchedLink?.magnet.isNullOrBlank() ||
                        !matchedLink?.magnet4K.isNullOrBlank() ||
                        !matchedLink?.magnetVR.isNullOrBlank() -> "Magnet"
                    else -> null
                }
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 12.dp)
                    .padding(top = 2.dp, bottom = 18.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = sceneDisplayTitle,
                    color = palette.textSecondary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable {
                            val chosen = targetScene
                            longPressedScene = null
                            downloadTargetScene = chosen
                            viewModel.prepareSceneDownloadOptions(chosen)
                        }
                        .padding(horizontal = 16.dp, vertical = 14.dp)
                        .testTag("saved_sheet_download_scene_option"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Icon(
                        imageVector = appIcon(AppIconRole.DOWNLOAD, isActive = true),
                        contentDescription = "Download Scene",
                        tint = accent,
                        modifier = Modifier.size(22.dp)
                    )
                    Text(
                        text = "Download Scene",
                        color = palette.textPrimary,
                        fontSize = 15.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f)
                    )
                    if (!attachedSourceHint.isNullOrBlank()) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(accent.copy(alpha = 0.14f))
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                        ) {
                            Text(
                                text = attachedSourceHint,
                                color = accent,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable {
                            val chosen = targetScene
                            longPressedScene = null
                            pendingDeleteScenes = listOf(chosen)
                        }
                        .padding(horizontal = 16.dp, vertical = 14.dp)
                        .testTag("saved_sheet_delete_scene_option"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Icon(
                        imageVector = appIcon(AppIconRole.DELETE),
                        contentDescription = "Delete Scene",
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(22.dp)
                    )
                    Text(
                        text = "Delete Scene",
                        color = MaterialTheme.colorScheme.error,
                        fontSize = 15.5.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.weight(1f)
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable {
                            val chosenId = targetScene.id
                            longPressedScene = null
                            isSearchExpanded = false
                            isSelectionMode = true
                            selectedSceneIds = setOf(chosenId)
                        }
                        .padding(horizontal = 16.dp, vertical = 14.dp)
                        .testTag("saved_sheet_multi_select_option"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Icon(
                        imageVector = appIcon(AppIconRole.MULTI_SELECT),
                        contentDescription = "Select Multiple",
                        tint = accent,
                        modifier = Modifier.size(22.dp)
                    )
                    Text(
                        text = "Select Multiple",
                        color = palette.textPrimary,
                        fontSize = 15.5.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }

    downloadTargetScene?.let { targetScene ->
        val matchedManualLinkId = remember(targetScene.id, allLinks) {
            val targetKey = targetScene.id.trim().lowercase(Locale.US)
            allLinks.firstOrNull { link ->
                link.stashDbId.isNullOrBlank() && link.id.trim().lowercase(Locale.US) == targetKey
            }?.id
        }
        DownloadQualityPickerSheet(
            sceneTitle = SavedSceneSortEngine.resolveDisplayedCardTitle(targetScene).ifBlank { targetScene.title },
            preparationState = downloadPreparationState,
            onDismiss = {
                downloadTargetScene = null
                viewModel.cancelDownloadPreparation()
            },
            onRetry = {
                viewModel.prepareSceneDownloadOptions(targetScene)
            },
            onOpenStreamLinks = {
                val target = targetScene
                downloadTargetScene = null
                viewModel.cancelDownloadPreparation()
                if (!matchedManualLinkId.isNullOrBlank()) {
                    viewModel.navigateTo(ScreenState.AddEditLink(linkId = matchedManualLinkId))
                } else {
                    viewModel.navigateTo(ScreenState.StashSceneDetails(target))
                }
            },
            onOpenSettings = {
                downloadTargetScene = null
                viewModel.cancelDownloadPreparation()
                viewModel.navigateTo(ScreenState.Settings)
            },
            onConfirmDownload = { selectedOption, allOptions ->
                val target = targetScene
                downloadTargetScene = null
                viewModel.cancelDownloadPreparation()
                viewModel.enqueuePreparedDownload(
                    scene = target,
                    selectedOption = selectedOption,
                    allOptions = allOptions
                ) { outcome ->
                    val label = if (!selectedOption.isMagnet && !selectedOption.hosterName.isNullOrBlank()) {
                        selectedOption.hosterName
                    } else {
                        selectedOption.qualityKey
                    }
                    val msg = when (outcome) {
                        MainViewModel.EnqueueDownloadOutcome.QUEUED -> "Queued $label download"
                        MainViewModel.EnqueueDownloadOutcome.REQUEUED -> "Resumed $label download"
                        MainViewModel.EnqueueDownloadOutcome.ALREADY_IN_QUEUE -> "Already in Downloads queue"
                        MainViewModel.EnqueueDownloadOutcome.ALREADY_COMPLETED -> "Already downloaded offline"
                    }
                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                }
            },
            onConfirmAlbumClips = { parentOption, selectedClips ->
                val target = targetScene
                downloadTargetScene = null
                viewModel.cancelDownloadPreparation()
                viewModel.enqueueAlbumClipsDownload(
                    scene = target,
                    parentOption = parentOption,
                    selectedClips = selectedClips
                ) { queuedCount, skippedCount ->
                    val msg = when {
                        queuedCount == 0 -> "Selected clips are already in Downloads"
                        queuedCount == 1 && skippedCount == 0 -> "Queued 1 clip for sequential download"
                        skippedCount > 0 -> "Queued $queuedCount clip(s) ($skippedCount already in Downloads)"
                        else -> "Queued $queuedCount clips sequentially"
                    }
                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                }
            },
            inlineStreamLinksContent = if (matchedManualLinkId.isNullOrBlank()) {
                { onClose ->
                    val currentStreams = remember(targetScene, allLinks) {
                        viewModel.getEmbeddedStreamsForScene(targetScene)
                    }
                    var draftMagnetHD by remember(targetScene.id) { mutableStateOf(currentStreams.magnetHD) }
                    var draftMagnet4K by remember(targetScene.id) { mutableStateOf(currentStreams.magnet4K) }
                    var draftUrlHD by remember(targetScene.id) { mutableStateOf(currentStreams.urlHD) }
                    var draftUrl4K by remember(targetScene.id) { mutableStateOf(currentStreams.url4K) }
                    var draftMagnetVR by remember(targetScene.id) { mutableStateOf(currentStreams.magnetVR) }
                    var draftUrlVR by remember(targetScene.id) { mutableStateOf(currentStreams.urlVR) }

                    StreamLinksSheetContent(
                        magnetHD = draftMagnetHD,
                        onMagnetHDChange = { draftMagnetHD = it },
                        magnet4K = draftMagnet4K,
                        onMagnet4KChange = { draftMagnet4K = it },
                        urlHD = draftUrlHD,
                        onUrlHDChange = { draftUrlHD = it },
                        url4K = draftUrl4K,
                        onUrl4KChange = { draftUrl4K = it },
                        magnetVR = draftMagnetVR,
                        onMagnetVRChange = { draftMagnetVR = it },
                        urlVR = draftUrlVR,
                        onUrlVRChange = { draftUrlVR = it },
                        onCancel = onClose,
                        onSave = {
                            val updated = com.example.ui.EmbeddedSceneStreams(
                                magnetHD = draftMagnetHD.trim(),
                                magnet4K = draftMagnet4K.trim(),
                                urlHD = draftUrlHD.trim(),
                                url4K = draftUrl4K.trim(),
                                magnetVR = draftMagnetVR.trim(),
                                urlVR = draftUrlVR.trim()
                            )
                            viewModel.saveSceneWithEmbeddedStreams(targetScene, updated)
                            onClose()
                            Toast.makeText(context, "Stream links saved", Toast.LENGTH_SHORT).show()
                        }
                    )
                }
            } else null
        )
    }

    if (pendingDeleteScenes.isNotEmpty()) {
        val deleteTargets = pendingDeleteScenes
        val isBatch = deleteTargets.size > 1
        val singleTitle = remember(deleteTargets) {
            deleteTargets.firstOrNull()?.let { SavedSceneSortEngine.resolveDisplayedCardTitle(it) }.orEmpty()
        }
        AlertDialog(
            onDismissRequest = { pendingDeleteScenes = emptyList() },
            containerColor = palette.dialogBg,
            shape = RoundedCornerShape(24.dp),
            title = {
                Text(
                    text = if (isBatch) "Delete ${deleteTargets.size} Scenes?" else "Delete Scene?",
                    color = palette.textPrimary,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = if (isBatch) {
                        "Remove ${deleteTargets.size} selected scenes from Saved?"
                    } else {
                        "Remove \"$singleTitle\" from Saved?"
                    },
                    color = palette.textSecondary,
                    fontSize = 14.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        pendingDeleteScenes = emptyList()
                        viewModel.deleteSavedScenes(deleteTargets) { removedCount ->
                            if (isSelectionMode) {
                                isSelectionMode = false
                                selectedSceneIds = emptySet()
                            }
                            val msg = if (removedCount == 1) {
                                "Scene removed from Saved"
                            } else {
                                "Removed $removedCount scenes from Saved"
                            }
                            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = Color.White
                    ),
                    shape = CircleShape,
                    modifier = Modifier.testTag("saved_confirm_delete_button")
                ) {
                    Text("Delete", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { pendingDeleteScenes = emptyList() },
                    shape = CircleShape,
                    modifier = Modifier.testTag("saved_cancel_delete_button")
                ) {
                    Text("Cancel", color = palette.textSecondary)
                }
            },
            modifier = Modifier.testTag("saved_delete_confirm_dialog")
        )
    }
}
