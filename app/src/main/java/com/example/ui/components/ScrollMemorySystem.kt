package com.example.ui.components

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import com.example.ui.MainViewModel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.distinctUntilChanged

/**
 * Thread-safe LRU Scroll Position Store with Pinned Core Key Protection.
 *
 * Replaces the old unordered ConcurrentHashMap + random eviction registry:
 * - True access-order LRU eviction so active/recent screens are preserved.
 * - Pinned primary screen keys are never evicted by transient performer/search/row keys.
 * - Tracks monotonic reset versions per key so ViewModel-triggered resets reliably override
 *   stale SaveableStateHolder scroll states.
 */
class ScrollPositionStore(
    private val maxCapacity: Int = 300
) {
    private val lock = Any()

    private val entries = object : LinkedHashMap<String, Pair<Int, Int>>(maxCapacity, 0.75f, true) {}
    private val resetVersions = HashMap<String, Int>()
    private val _resetEvents = MutableSharedFlow<String>(extraBufferCapacity = 32)
    val resetEvents: SharedFlow<String> = _resetEvents.asSharedFlow()

    private fun isPinnedKey(key: String): Boolean {
        return key == "home_main_vertical" ||
            key.startsWith("saved_") ||
            key.startsWith("history_") ||
            key.startsWith("bookmarks_") ||
            key.startsWith("actor_management_") ||
            key.startsWith("studio_management_") ||
            key.startsWith("downloads_") ||
            key.startsWith("onlyhaven_home_") ||
            key.startsWith("onlyhaven_creators_") ||
            key.startsWith("onlyhaven_popular_") ||
            key.startsWith("onlyhaven_saved_") ||
            key.startsWith("kanime_main_") ||
            key.startsWith("chaturbate_") ||
            key.startsWith("notifications_") ||
            key.startsWith("settings_")
    }

    fun save(key: String, index: Int, offset: Int) {
        val safeIndex = index.coerceAtLeast(0)
        val safeOffset = offset.coerceAtLeast(0)
        synchronized(lock) {
            val current = entries[key]
            if (current != null && current.first == safeIndex && current.second == safeOffset) {
                return
            }
            entries[key] = safeIndex to safeOffset
            trimIfNeededLocked(protectKey = key)
        }
    }

    fun get(key: String): Pair<Int, Int> {
        synchronized(lock) {
            return entries[key] ?: (0 to 0)
        }
    }

    fun reset(key: String) {
        synchronized(lock) {
            entries[key] = 0 to 0
            resetVersions[key] = (resetVersions[key] ?: 0) + 1
        }
        _resetEvents.tryEmit(key)
    }

    fun resetByPrefix(prefix: String) {
        val matching: List<String>
        synchronized(lock) {
            matching = entries.keys.filter { it.startsWith(prefix) }
            for (k in matching) {
                entries[k] = 0 to 0
                resetVersions[k] = (resetVersions[k] ?: 0) + 1
            }
        }
        matching.forEach { _resetEvents.tryEmit(it) }
        _resetEvents.tryEmit("$prefix*")
    }

    fun getResetVersion(key: String): Int {
        synchronized(lock) {
            return resetVersions[key] ?: 0
        }
    }

    fun clear() {
        synchronized(lock) {
            entries.clear()
            resetVersions.clear()
        }
    }

    private fun trimIfNeededLocked(protectKey: String) {
        while (entries.size > maxCapacity) {
            val victim = entries.keys.firstOrNull { it != protectKey && !isPinnedKey(it) }
                ?: entries.keys.firstOrNull { it != protectKey }
                ?: break
            entries.remove(victim)
        }
    }
}

/**
 * Race-free, bounds-safe, search-safe, key-switch-safe LazyListState memory helper.
 */
@Composable
fun rememberRestorableLazyListState(
    scrollKey: String,
    viewModel: MainViewModel,
    itemCount: Int,
    isLoading: Boolean = false,
    isSearchActive: Boolean = false,
    resetKey: Any? = null
): LazyListState {
    val initial = remember(scrollKey) { viewModel.getScrollPosition(scrollKey) }
    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = initial.first,
        initialFirstVisibleItemScrollOffset = initial.second
    )

    val latestItemCount by rememberUpdatedState(itemCount)
    val latestIsLoading by rememberUpdatedState(isLoading)
    val latestIsSearchActive by rememberUpdatedState(isSearchActive)

    var restoredKey by remember { mutableStateOf<String?>(null) }
    var isRestoring by remember { mutableStateOf(false) }
    var previousSearchActive by remember(scrollKey) { mutableStateOf(isSearchActive) }
    var previousResetKey by remember(scrollKey) { mutableStateOf(resetKey) }
    var lastAppliedExternalReset by remember(scrollKey) {
        mutableStateOf(viewModel.getScrollResetVersion(scrollKey))
    }

    // 1. Restore whenever scrollKey changes OR when items first arrive (prevents zero-overwrite race)
    LaunchedEffect(scrollKey, itemCount > 0, isLoading) {
        val currentExternalReset = viewModel.getScrollResetVersion(scrollKey)
        val externalResetOccurred = currentExternalReset != lastAppliedExternalReset
        val needsRestore = (restoredKey != scrollKey) || externalResetOccurred

        if (needsRestore && !isLoading && itemCount > 0 && !isSearchActive) {
            isRestoring = true
            val (savedIdx, savedOff) = viewModel.getScrollPosition(scrollKey)
            val clampedIdx = savedIdx.coerceIn(0, (itemCount - 1).coerceAtLeast(0))
            val clampedOff = if (clampedIdx == savedIdx) savedOff.coerceAtLeast(0) else 0
            if (listState.firstVisibleItemIndex != clampedIdx ||
                listState.firstVisibleItemScrollOffset != clampedOff
            ) {
                runCatching { listState.scrollToItem(clampedIdx, clampedOff) }
            }
            restoredKey = scrollKey
            lastAppliedExternalReset = currentExternalReset
            isRestoring = false
        }
    }

    // 1b. React immediately to external ViewModel resetScrollPosition() while mounted
    LaunchedEffect(scrollKey, viewModel) {
        viewModel.scrollResetEvents.collect { target ->
            val matches = target == scrollKey ||
                (target.endsWith("*") && scrollKey.startsWith(target.removeSuffix("*")))
            if (matches) {
                val version = viewModel.getScrollResetVersion(scrollKey)
                if (version != lastAppliedExternalReset) {
                    isRestoring = true
                    runCatching { listState.scrollToItem(0, 0) }
                    lastAppliedExternalReset = version
                    restoredKey = scrollKey
                    isRestoring = false
                }
            }
        }
    }

    // 2. Clean reset when sort/filter key changes
    LaunchedEffect(scrollKey, resetKey) {
        if (previousResetKey != resetKey) {
            previousResetKey = resetKey
            isRestoring = true
            viewModel.resetScrollPosition(scrollKey)
            lastAppliedExternalReset = viewModel.getScrollResetVersion(scrollKey)
            runCatching { listState.scrollToItem(0, 0) }
            restoredKey = scrollKey
            isRestoring = false
        }
    }

    // 3. Unified search-mode contract: browse position never wiped while searching, restored cleanly on exit
    LaunchedEffect(scrollKey, isSearchActive) {
        if (previousSearchActive != isSearchActive) {
            val wasSearching = previousSearchActive
            previousSearchActive = isSearchActive
            if (isSearchActive) {
                isRestoring = true
                runCatching { listState.scrollToItem(0, 0) }
                isRestoring = false
            } else if (wasSearching) {
                isRestoring = true
                val (savedIdx, savedOff) = viewModel.getScrollPosition(scrollKey)
                val count = latestItemCount
                if (count > 0) {
                    val clampedIdx = savedIdx.coerceIn(0, count - 1)
                    val clampedOff = if (clampedIdx == savedIdx) savedOff.coerceAtLeast(0) else 0
                    runCatching { listState.scrollToItem(clampedIdx, clampedOff) }
                }
                restoredKey = scrollKey
                isRestoring = false
            }
        }
    }

    // 4. Throttled scroll saving (ONLY after restore completed & data present & not searching)
    val canSave = restoredKey == scrollKey && !isRestoring && !isSearchActive && !isLoading && itemCount > 0
    LaunchedEffect(listState, scrollKey, canSave) {
        if (!canSave) return@LaunchedEffect
        snapshotFlow {
            val idx = listState.firstVisibleItemIndex
            val off = if (listState.isScrollInProgress) {
                (listState.firstVisibleItemScrollOffset / 32) * 32
            } else {
                listState.firstVisibleItemScrollOffset
            }
            idx to off
        }.distinctUntilChanged().collect { (idx, off) ->
            if (!isRestoring && !latestIsSearchActive && !latestIsLoading && latestItemCount > 0) {
                viewModel.saveScrollPosition(scrollKey, idx, off)
            }
        }
    }

    // 5. Exact unquantized capture on screen/key disposal
    DisposableEffect(scrollKey) {
        onDispose {
            if (restoredKey == scrollKey && !isRestoring && !latestIsSearchActive && !latestIsLoading && latestItemCount > 0) {
                viewModel.saveScrollPosition(
                    scrollKey,
                    listState.firstVisibleItemIndex,
                    listState.firstVisibleItemScrollOffset
                )
            }
        }
    }

    return listState
}

/**
 * Race-free, bounds-safe, search-safe, key-switch-safe LazyGridState memory helper.
 */
@Composable
fun rememberRestorableLazyGridState(
    scrollKey: String,
    viewModel: MainViewModel,
    itemCount: Int,
    isLoading: Boolean = false,
    isSearchActive: Boolean = false,
    resetKey: Any? = null
): LazyGridState {
    val initial = remember(scrollKey) { viewModel.getScrollPosition(scrollKey) }
    val gridState = rememberLazyGridState(
        initialFirstVisibleItemIndex = initial.first,
        initialFirstVisibleItemScrollOffset = initial.second
    )

    val latestItemCount by rememberUpdatedState(itemCount)
    val latestIsLoading by rememberUpdatedState(isLoading)
    val latestIsSearchActive by rememberUpdatedState(isSearchActive)

    var restoredKey by remember { mutableStateOf<String?>(null) }
    var isRestoring by remember { mutableStateOf(false) }
    var previousSearchActive by remember(scrollKey) { mutableStateOf(isSearchActive) }
    var previousResetKey by remember(scrollKey) { mutableStateOf(resetKey) }
    var lastAppliedExternalReset by remember(scrollKey) {
        mutableStateOf(viewModel.getScrollResetVersion(scrollKey))
    }

    // 1. Restore whenever scrollKey changes OR when items first arrive (prevents cross-key & zero-overwrite races)
    LaunchedEffect(scrollKey, itemCount > 0, isLoading) {
        val currentExternalReset = viewModel.getScrollResetVersion(scrollKey)
        val externalResetOccurred = currentExternalReset != lastAppliedExternalReset
        val needsRestore = (restoredKey != scrollKey) || externalResetOccurred

        if (needsRestore && !isLoading && itemCount > 0 && !isSearchActive) {
            isRestoring = true
            val (savedIdx, savedOff) = viewModel.getScrollPosition(scrollKey)
            val clampedIdx = savedIdx.coerceIn(0, (itemCount - 1).coerceAtLeast(0))
            val clampedOff = if (clampedIdx == savedIdx) savedOff.coerceAtLeast(0) else 0
            if (gridState.firstVisibleItemIndex != clampedIdx ||
                gridState.firstVisibleItemScrollOffset != clampedOff
            ) {
                runCatching { gridState.scrollToItem(clampedIdx, clampedOff) }
            }
            restoredKey = scrollKey
            lastAppliedExternalReset = currentExternalReset
            isRestoring = false
        }
    }

    // 1b. React immediately to external ViewModel resetScrollPosition() while mounted
    LaunchedEffect(scrollKey, viewModel) {
        viewModel.scrollResetEvents.collect { target ->
            val matches = target == scrollKey ||
                (target.endsWith("*") && scrollKey.startsWith(target.removeSuffix("*")))
            if (matches) {
                val version = viewModel.getScrollResetVersion(scrollKey)
                if (version != lastAppliedExternalReset) {
                    isRestoring = true
                    runCatching { gridState.scrollToItem(0, 0) }
                    lastAppliedExternalReset = version
                    restoredKey = scrollKey
                    isRestoring = false
                }
            }
        }
    }

    // 2. Clean reset when sort/filter key changes
    LaunchedEffect(scrollKey, resetKey) {
        if (previousResetKey != resetKey) {
            previousResetKey = resetKey
            isRestoring = true
            viewModel.resetScrollPosition(scrollKey)
            lastAppliedExternalReset = viewModel.getScrollResetVersion(scrollKey)
            runCatching { gridState.scrollToItem(0, 0) }
            restoredKey = scrollKey
            isRestoring = false
        }
    }

    // 3. Unified search-mode contract
    LaunchedEffect(scrollKey, isSearchActive) {
        if (previousSearchActive != isSearchActive) {
            val wasSearching = previousSearchActive
            previousSearchActive = isSearchActive
            if (isSearchActive) {
                isRestoring = true
                runCatching { gridState.scrollToItem(0, 0) }
                isRestoring = false
            } else if (wasSearching) {
                isRestoring = true
                val (savedIdx, savedOff) = viewModel.getScrollPosition(scrollKey)
                val count = latestItemCount
                if (count > 0) {
                    val clampedIdx = savedIdx.coerceIn(0, count - 1)
                    val clampedOff = if (clampedIdx == savedIdx) savedOff.coerceAtLeast(0) else 0
                    runCatching { gridState.scrollToItem(clampedIdx, clampedOff) }
                }
                restoredKey = scrollKey
                isRestoring = false
            }
        }
    }

    // 4. Throttled scroll saving
    val canSave = restoredKey == scrollKey && !isRestoring && !isSearchActive && !isLoading && itemCount > 0
    LaunchedEffect(gridState, scrollKey, canSave) {
        if (!canSave) return@LaunchedEffect
        snapshotFlow {
            val idx = gridState.firstVisibleItemIndex
            val off = if (gridState.isScrollInProgress) {
                (gridState.firstVisibleItemScrollOffset / 32) * 32
            } else {
                gridState.firstVisibleItemScrollOffset
            }
            idx to off
        }.distinctUntilChanged().collect { (idx, off) ->
            if (!isRestoring && !latestIsSearchActive && !latestIsLoading && latestItemCount > 0) {
                viewModel.saveScrollPosition(scrollKey, idx, off)
            }
        }
    }

    // 5. Exact unquantized capture on screen/key disposal
    DisposableEffect(scrollKey) {
        onDispose {
            if (restoredKey == scrollKey && !isRestoring && !latestIsSearchActive && !latestIsLoading && latestItemCount > 0) {
                viewModel.saveScrollPosition(
                    scrollKey,
                    gridState.firstVisibleItemIndex,
                    gridState.firstVisibleItemScrollOffset
                )
            }
        }
    }

    return gridState
}

/**
 * Race-free, bounds-safe LazyStaggeredGridState memory helper (e.g. Photoset).
 */
@Composable
fun rememberRestorableLazyStaggeredGridState(
    scrollKey: String,
    viewModel: MainViewModel,
    itemCount: Int,
    isLoading: Boolean = false
): LazyStaggeredGridState {
    val initial = remember(scrollKey) { viewModel.getScrollPosition(scrollKey) }
    val staggeredState = rememberLazyStaggeredGridState(
        initialFirstVisibleItemIndex = initial.first,
        initialFirstVisibleItemScrollOffset = initial.second
    )

    val latestItemCount by rememberUpdatedState(itemCount)
    val latestIsLoading by rememberUpdatedState(isLoading)
    var restoredKey by remember { mutableStateOf<String?>(null) }
    var isRestoring by remember { mutableStateOf(false) }

    LaunchedEffect(scrollKey, itemCount > 0, isLoading) {
        if (restoredKey != scrollKey && !isLoading && itemCount > 0) {
            isRestoring = true
            val (savedIdx, savedOff) = viewModel.getScrollPosition(scrollKey)
            val clampedIdx = savedIdx.coerceIn(0, (itemCount - 1).coerceAtLeast(0))
            val clampedOff = if (clampedIdx == savedIdx) savedOff.coerceAtLeast(0) else 0
            if (staggeredState.firstVisibleItemIndex != clampedIdx ||
                staggeredState.firstVisibleItemScrollOffset != clampedOff
            ) {
                runCatching { staggeredState.scrollToItem(clampedIdx, clampedOff) }
            }
            restoredKey = scrollKey
            isRestoring = false
        }
    }

    val canSave = restoredKey == scrollKey && !isRestoring && !isLoading && itemCount > 0
    LaunchedEffect(staggeredState, scrollKey, canSave) {
        if (!canSave) return@LaunchedEffect
        snapshotFlow {
            val idx = staggeredState.firstVisibleItemIndex
            val off = if (staggeredState.isScrollInProgress) {
                (staggeredState.firstVisibleItemScrollOffset / 32) * 32
            } else {
                staggeredState.firstVisibleItemScrollOffset
            }
            idx to off
        }.distinctUntilChanged().collect { (idx, off) ->
            if (!isRestoring && !latestIsLoading && latestItemCount > 0) {
                viewModel.saveScrollPosition(scrollKey, idx, off)
            }
        }
    }

    DisposableEffect(scrollKey) {
        onDispose {
            if (restoredKey == scrollKey && !isRestoring && !latestIsLoading && latestItemCount > 0) {
                viewModel.saveScrollPosition(
                    scrollKey,
                    staggeredState.firstVisibleItemIndex,
                    staggeredState.firstVisibleItemScrollOffset
                )
            }
        }
    }

    return staggeredState
}

/**
 * Race-free ScrollState memory helper for non-lazy verticalScroll screens
 * (StashSceneDetailsScreen, Notifications, SettingsScreen, CataloguesManagement).
 */
@Composable
fun rememberRestorableScrollState(
    scrollKey: String,
    viewModel: MainViewModel,
    isReady: Boolean = true
): ScrollState {
    val initialOffset = remember(scrollKey) { viewModel.getScrollPosition(scrollKey).first }
    val scrollState = rememberScrollState(initial = initialOffset)

    val latestIsReady by rememberUpdatedState(isReady)
    var restoredKey by remember { mutableStateOf<String?>(null) }
    var isRestoring by remember { mutableStateOf(false) }

    LaunchedEffect(scrollKey, isReady, scrollState.maxValue) {
        if (restoredKey != scrollKey && isReady) {
            isRestoring = true
            val savedPx = viewModel.getScrollPosition(scrollKey).first.coerceAtLeast(0)
            if (savedPx > 0 && scrollState.maxValue > 0) {
                runCatching { scrollState.scrollTo(savedPx.coerceAtMost(scrollState.maxValue)) }
                restoredKey = scrollKey
            } else if (savedPx == 0 || scrollState.maxValue > 0) {
                restoredKey = scrollKey
            }
            isRestoring = false
        }
    }

    val canSave = restoredKey == scrollKey && !isRestoring && isReady
    LaunchedEffect(scrollState, scrollKey, canSave) {
        if (!canSave) return@LaunchedEffect
        snapshotFlow {
            if (scrollState.isScrollInProgress) (scrollState.value / 32) * 32 else scrollState.value
        }.distinctUntilChanged().collect { px ->
            if (!isRestoring && latestIsReady) {
                viewModel.saveScrollPosition(scrollKey, px, 0)
            }
        }
    }

    DisposableEffect(scrollKey) {
        onDispose {
            if (restoredKey == scrollKey && !isRestoring && latestIsReady) {
                viewModel.saveScrollPosition(scrollKey, scrollState.value, 0)
            }
        }
    }

    return scrollState
}

/**
 * Safe horizontal carousel helper for LazyRow inside a vertical LazyColumn (HomeScreen, KanimeScreen, OnlyhavenScreen).
 * Guards against recycled row slots writing stale closures to the wrong scrollKey.
 */
@Composable
fun rememberRestorableCarouselState(
    scrollKey: String,
    viewModel: MainViewModel,
    itemCount: Int,
    isLoading: Boolean = false
): LazyListState = rememberRestorableLazyListState(
    scrollKey = scrollKey,
    viewModel = viewModel,
    itemCount = itemCount,
    isLoading = isLoading
)

/**
 * Atomically resets scroll memory to (0, 0) and animates a LazyListState to top.
 */
suspend fun LazyListState.scrollToTopAndReset(scrollKey: String, viewModel: MainViewModel) {
    viewModel.resetScrollPosition(scrollKey)
    runCatching { animateScrollToItem(0) }
    viewModel.saveScrollPosition(scrollKey, 0, 0)
}

/**
 * Atomically resets scroll memory to (0, 0) and animates a LazyGridState to top.
 */
suspend fun LazyGridState.scrollToTopAndReset(scrollKey: String, viewModel: MainViewModel) {
    viewModel.resetScrollPosition(scrollKey)
    runCatching { animateScrollToItem(0) }
    viewModel.saveScrollPosition(scrollKey, 0, 0)
}
