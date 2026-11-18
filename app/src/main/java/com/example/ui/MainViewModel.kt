package com.example.ui

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.AppDatabase
import com.example.data.local.entity.*
import com.example.data.repository.VaultRepository
import com.example.network.*
import com.example.data.util.CloudSyncSafetyEngine
import com.example.data.util.CloudUploadSafetyDecision
import com.example.data.util.SupabaseSyncConflictPrompt
import com.example.data.util.VaultSnapshotEntry
import com.example.data.util.VaultSnapshotReason
import com.example.data.util.VaultSnapshotStore
import com.example.notifications.BackgroundSyncState
import com.example.notifications.NotificationSyncEngine
import com.example.notifications.NotificationSyncMetadata
import com.example.notifications.NotificationSyncScheduler
import com.example.ui.player.SharedPlayerManager
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.util.Collections
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

enum class SortMode {
    CARD_NEWEST,      // New (Card Date - Newest)
    CARD_OLDEST,      // Old (Card Date - Oldest)
    RECENTLY_ADDED,   // Recently Added (Added to app date - Newest)
    OLDEST_ADDED,     // Oldest Added (Added to app date - Oldest)
    NEWEST,           // Backward compatibility (maps to CARD_NEWEST)
    OLDEST,           // Backward compatibility (maps to CARD_OLDEST)
    TITLE_AZ,
    TITLE_ZA
}

enum class SettingsSection {
    MAIN_MENU,
    PROFILE,
    DISPLAY,
    CAPTIONS,
    PRIVACY,
    NOTIFICATIONS,
    INTEGRATIONS,
    FILTER,
    SAMPLE_DATA,
    CATALOGUES_MANAGEMENT
}

sealed class ScreenState {
    object Home : ScreenState()
    object Bookmarks : ScreenState()
    data class AddEditLink(val linkId: String? = null) : ScreenState()
    object Actors : ScreenState()
    data class ActorScenes(val actorId: String) : ScreenState()
    object Studios : ScreenState()
    data class StudioScenes(val studioId: String) : ScreenState()
    object Onlyhaven : ScreenState()
    object OnlyhavenCreatorsFeed : ScreenState()
    object OnlyhavenPopularPosts : ScreenState()
    data class OnlyhavenCreatorDetails(val creator: com.example.network.OnlyhavenCreator) : ScreenState()
    object OnlyhavenSavedCreators : ScreenState()
    object Settings : ScreenState()
    object Kanime : ScreenState()
    data class KanimeCatalog(val order: com.example.network.KanimeSortOrder) : ScreenState()
    data class KanimeEpisodes(val item: com.example.network.KstreamMediaItem) : ScreenState()
    object Chaturbate : ScreenState()
    object Pornhub : ScreenState()
    data class CatalogFeed(val type: CatalogFeedType) : ScreenState()
    data class StashSceneDetails(val scene: StashScene) : ScreenState()
    data class Photoset(
        val sceneId: String,
        val title: String,
        val items: List<com.example.network.ViperPhotosetItem>,
        val initialPreviewIndex: Int? = null
    ) : ScreenState()
    data class HomeActor(val performer: StashPerformer) : ScreenState()
    data class SexMexPerformer(val performer: StashPerformer) : ScreenState()
    data class HomeStudio(val studioId: String?, val studioName: String, val isJavStash: Boolean = false) : ScreenState()
    data class HomeSearchScenes(val query: String, val isJavStash: Boolean) : ScreenState()
    object Saved : ScreenState()
    object History : ScreenState()
    object Notifications : ScreenState()
}

enum class CatalogFeedType(val title: String, val isDirectVideo: Boolean) {
    STASHDB("StashDB - Trending", false),
    JAVSTASH("JAVStash - trending", false),
    SEXMEX("SexMex - Latest", false),
    PORNHUB("Pornhub - Trending", true)
}

data class ActiveVideoPlayback(
    val title: String,
    val qualities: List<StreamQuality>,
    val subtitles: List<SubtitleTrack> = emptyList(),
    val headers: Map<String, String> = emptyMap(),
    val initialPositionMs: Long = 0L,
    val startInLandscape: Boolean = false,
    val startInVrMode: Boolean = false
)

data class ActiveInlineVideoPlayback(
    val cardId: String,
    val title: String,
    val qualities: List<StreamQuality>,
    val subtitles: List<SubtitleTrack> = emptyList(),
    val headers: Map<String, String> = emptyMap(),
    val initialPositionMs: Long = 0L
)

data class EmbeddedSceneStreams(
    val magnetHD: String = "",
    val magnet4K: String = "",
    val urlHD: String = "",
    val url4K: String = ""
) {
    val hasAnyStream: Boolean
        get() = magnetHD.isNotBlank() || magnet4K.isNotBlank() || urlHD.isNotBlank() || url4K.isNotBlank()
}

data class GitHubSyncUiState(
    val isConnected: Boolean = false,
    val username: String = "",
    val avatarUrl: String = "",
    val gistId: String = "",
    val gistHtmlUrl: String = "",
    val oauthClientId: String = "",
    val autoSyncEnabled: Boolean = false,
    val isConnecting: Boolean = false,
    val isSyncing: Boolean = false,
    val isRestoring: Boolean = false,
    val deviceCodeInfo: GitHubDeviceCodeInfo? = null,
    val lastCloudSyncAt: Long = 0L,
    val lastEstimatedLegacyBytes: Int = 0,
    val lastMinifiedBytes: Int = 0,
    val lastCompressedBytes: Int = 0,
    val lastSavingsPercent: Int = 0,
    val lastStrippedImagesCount: Int = 0,
    val statusMessage: String? = null,
    val isError: Boolean = false
)

data class SupabaseSyncUiState(
    val isAuthenticated: Boolean = false,
    val email: String = "",
    val username: String = "",
    val userId: String = "",
    val avatarUrl: String = "",
    val avatarPosX: Float = 50f,
    val avatarPosY: Float = 50f,
    val avatarZoom: Float = 1.0f,
    val isUpdatingAvatar: Boolean = false,
    val isDeletingCloudData: Boolean = false,
    val isDeletingAccount: Boolean = false,
    val isEmailConfirmed: Boolean = true,
    val awaitingEmailConfirmation: Boolean = false,
    val pendingConfirmationEmail: String = "",
    val hasPendingConfirmationPassword: Boolean = false,
    val isLoadingAuth: Boolean = false,
    val isSyncing: Boolean = false,
    val isRestoring: Boolean = false,
    val autoSyncEnabled: Boolean = true,
    val lastSyncAt: Long = 0L,
    val uploadedCompressedBytes: Int = 0,
    val uploadedRawBytes: Int = 0,
    val localCompressedBytes: Int = 0,
    val localRawBytes: Int = 0,
    val localMinifiedBytes: Int = 0,
    val savingsPercent: Int = 0,
    val totalItemsCount: Int = 0,
    val linksCount: Int = 0,
    val savedScenesCount: Int = 0,
    val actorsCount: Int = 0,
    val studiosCount: Int = 0,
    val bookmarksCount: Int = 0,
    val liveModelsCount: Int = 0,
    val settingsIncluded: Boolean = true,
    val storageBackend: String = "user_vault_sync",
    val lastPayloadHash: String = "",
    val cloudItemsCount: Int = 0,
    val localRealItemsCount: Int = 0,
    val isCloudHydrated: Boolean = false,
    val isSyncBlockedByProtection: Boolean = false,
    val protectionBannerMessage: String? = null,
    val pendingConflictPrompt: SupabaseSyncConflictPrompt? = null,
    val availableSnapshots: List<VaultSnapshotEntry> = emptyList(),
    val isLoadingSnapshots: Boolean = false,
    val projectUrl: String = com.example.network.SupabaseSyncService.DEFAULT_PROJECT_URL,
    val publishableKey: String = com.example.network.SupabaseSyncService.DEFAULT_PUBLISHABLE_KEY,
    val statusMessage: String? = null,
    val isError: Boolean = false
)

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val repository: VaultRepository

    // App Initial Resource & UI Engine Pre-Warmup States
    private val _isAppResourcesLoading = MutableStateFlow(true)
    val isAppResourcesLoading: StateFlow<Boolean> = _isAppResourcesLoading.asStateFlow()

    private val _isBackendWarmupReady = MutableStateFlow(false)
    val isBackendWarmupReady: StateFlow<Boolean> = _isBackendWarmupReady.asStateFlow()

    private val _isUiEngineWarmupReady = MutableStateFlow(false)
    val isUiEngineWarmupReady: StateFlow<Boolean> = _isUiEngineWarmupReady.asStateFlow()

    private val _resourceLoadingStatus = MutableStateFlow("Checking and preparing resources...")
    val resourceLoadingStatus: StateFlow<String> = _resourceLoadingStatus.asStateFlow()

    fun updateWarmupStatus(status: String) {
        _resourceLoadingStatus.value = status
    }

    fun markUiEngineWarmupComplete() {
        _isUiEngineWarmupReady.value = true
    }

    fun triggerReloadResources() {
        seedInitialDataIfEmpty()
    }

    // Saved Onlyhaven Creators
    private val _savedOnlyhavenCreators = MutableStateFlow<List<OnlyhavenCreator>>(emptyList())
    val savedOnlyhavenCreators: StateFlow<List<OnlyhavenCreator>> = _savedOnlyhavenCreators.asStateFlow()

    private val _savedCreatorKeys = MutableStateFlow<Set<String>>(emptySet())
    val savedCreatorKeys: StateFlow<Set<String>> = _savedCreatorKeys.asStateFlow()

    // Saved Onlyhaven Posts
    private val _savedOnlyhavenPosts = MutableStateFlow<List<OnlyhavenSavedPost>>(emptyList())
    val savedOnlyhavenPosts: StateFlow<List<OnlyhavenSavedPost>> = _savedOnlyhavenPosts.asStateFlow()

    private val _savedPostKeys = MutableStateFlow<Set<String>>(emptySet())
    val savedPostKeys: StateFlow<Set<String>> = _savedPostKeys.asStateFlow()

    // Saved Catalog Scenes (for Saved.kt screen)
    private val _savedCatalogScenes = MutableStateFlow<List<StashScene>>(emptyList())
    val savedCatalogScenes: StateFlow<List<StashScene>> = _savedCatalogScenes.asStateFlow()

    // Watch History Scenes (for History.kt screen — ordered most recently played first)
    private val _historyScenes = MutableStateFlow<List<StashScene>>(emptyList())
    val historyScenes: StateFlow<List<StashScene>> = _historyScenes.asStateFlow()

    // Session-level embedded streams for scenes (supports "Watch Only" without saving scene to Vault)
    private val _sessionSceneStreams = MutableStateFlow<Map<String, EmbeddedSceneStreams>>(emptyMap())
    val sessionSceneStreams: StateFlow<Map<String, EmbeddedSceneStreams>> = _sessionSceneStreams.asStateFlow()

    // GitHub Private Gist Sync State & Operations (declared before init so startup hydration never hits uninitialized state)
    private val _gitHubSyncState = MutableStateFlow(GitHubSyncUiState())
    val gitHubSyncState: StateFlow<GitHubSyncUiState> = _gitHubSyncState.asStateFlow()

    // Supabase Account & Cloud Sync State (declared before init so startup hydration never hits uninitialized state)
    private val _supabaseSyncState = MutableStateFlow(SupabaseSyncUiState())
    val supabaseSyncState: StateFlow<SupabaseSyncUiState> = _supabaseSyncState.asStateFlow()

    // Startup readiness signals to avoid reading empty in-memory collections before disk hydration finishes
    private val initialSeedReadySignal = CompletableDeferred<Unit>()
    private val savedCatalogHydratedSignal = CompletableDeferred<Unit>()
    private val historyHydratedSignal = CompletableDeferred<Unit>()
    private val chaturbateHydratedSignal = CompletableDeferred<Unit>()
    private val onlyhavenCreatorsHydratedSignal = CompletableDeferred<Unit>()
    private val onlyhavenPostsHydratedSignal = CompletableDeferred<Unit>()

    init {
        val db = AppDatabase.getInstance(application)
        repository = VaultRepository(db)
    }

    private fun seedInitialDataIfEmpty() {
        viewModelScope.launch(Dispatchers.IO) {
            _isAppResourcesLoading.value = true
            _isBackendWarmupReady.value = false
            _isUiEngineWarmupReady.value = false
            _resourceLoadingStatus.value = "Initializing local database..."
            delay(350L)

            val existingLinks = repository.allLinks.first()
            _resourceLoadingStatus.value = "Verifying links, scenes, and resources..."

            // Clean obsolete test & demo scenes
            val demoLinksToDelete = existingLinks.filter {
                it.id.startsWith("demo_") || it.id.startsWith("test_scene_") || it.id.startsWith("scene_raissa_")
            }
            demoLinksToDelete.forEach { repository.deleteLinkById(it.id) }

            // Seed default API Keys ONLY ONCE on first install using defaultKeysSeeded flag (and seed javstashApiKey on upgrade)
            val currentSett = repository.settings.first() ?: SettingsEntity()
            if (!currentSett.defaultKeysSeeded || currentSett.javstashApiKey.isBlank()) {
                var updatedSett = currentSett.copy(defaultKeysSeeded = true)
                if (updatedSett.realDebridApiKey.isBlank()) {
                    updatedSett = updatedSett.copy(realDebridApiKey = com.example.data.TestDefaults.RD_KEY)
                }
                if (updatedSett.stashDbApiKey.isBlank()) {
                    updatedSett = updatedSett.copy(stashDbApiKey = com.example.data.TestDefaults.STASHDB_KEY)
                }
                if (updatedSett.javstashApiKey.isBlank()) {
                    updatedSett = updatedSett.copy(javstashApiKey = com.example.data.TestDefaults.JAVSTASH_KEY)
                }
                repository.updateSettings(updatedSett)
            }

            // Insert sample test dataset scenes, actors, and studios atomically if empty
            val existingLinkIds = existingLinks.map { it.id }.toSet()
            val existingActors = repository.allActors.first()
            if (existingActors.isEmpty()) {
                repository.insertActors(com.example.data.util.SampleTestDataset.sampleActors)
            } else {
                // Auto-repair any previously saved concatenated or all-caps SexMex actor names (e.g. HILARYRHODES -> Hilary Rhodes)
                val repairedActors = existingActors.mapNotNull { actor ->
                    val raw = actor.name.trim()
                    if (!raw.contains(" ") || raw == raw.uppercase()) {
                        val normalized = com.example.network.SexMexScraper.normalizePerformerName(raw)
                        if (normalized.isNotBlank() && normalized != raw) {
                            actor.copy(name = normalized)
                        } else null
                    } else null
                }
                if (repairedActors.isNotEmpty()) {
                    repository.insertActors(repairedActors)
                }
            }
            val existingStudios = repository.allStudios.first()
            if (existingStudios.isEmpty()) {
                repository.insertStudios(com.example.data.util.SampleTestDataset.sampleStudios)
            }
            val missingSampleScenes = com.example.data.util.SampleTestDataset.sampleScenes.filter { it.id !in existingLinkIds }
            if (missingSampleScenes.isNotEmpty()) {
                repository.insertLinks(missingSampleScenes)
            }
            initialSeedReadySignal.complete(Unit)

            // 1. Background ExoPlayer & MediaCodec Pre-Warming
            launch {
                try {
                    com.example.ui.components.PlayerFactory.prewarmPlayerPipeline(getApplication())
                } catch (e: Exception) {
                    if (e is kotlinx.coroutines.CancellationException) throw e
                }
            }

            // 2. Silent Debrid Handshake & TLS Connection Pre-Warming (Real-Debrid, TorBox, StashDB, JAVStash)
            launch {
                try {
                    com.example.network.StashDbApiService.prewarmConnections()
                    com.example.network.Vipercrape.prewarmConnection()
                    val activeSett = repository.settings.first() ?: currentSett
                    val rdKey = activeSett.realDebridApiKey.trim()
                    if (rdKey.isNotEmpty()) {
                        val pingReq = okhttp3.Request.Builder()
                            .url("https://api.real-debrid.com/rest/1.0/user")
                            .header("Authorization", "Bearer $rdKey")
                            .build()
                        com.example.network.NetworkClient.apiClient.newCall(pingReq).enqueue(object : okhttp3.Callback {
                            override fun onFailure(call: okhttp3.Call, e: java.io.IOException) {}
                            override fun onResponse(call: okhttp3.Call, response: okhttp3.Response) {
                                response.close()
                            }
                        })
                    }
                    val tbKey = activeSett.torboxApiKey.trim()
                    if (tbKey.isNotEmpty()) {
                        val tbPingReq = okhttp3.Request.Builder()
                            .url("https://api.torbox.app/v1/api/user/me")
                            .header("Authorization", "Bearer $tbKey")
                            .build()
                        com.example.network.NetworkClient.apiClient.newCall(tbPingReq).enqueue(object : okhttp3.Callback {
                            override fun onFailure(call: okhttp3.Call, e: java.io.IOException) {}
                            override fun onResponse(call: okhttp3.Call, response: okhttp3.Response) {
                                response.close()
                            }
                        })
                    }
                } catch (e: Exception) {
                    if (e is kotlinx.coroutines.CancellationException) throw e
                }
            }

            // 3. Priority Bitmap Pre-Decoding into Coil Memory Cache (Reusing in-memory instances)
            try {
                val context = getApplication<Application>()
                val imageLoader = coil.Coil.imageLoader(context)
                val allLinksSample = if (missingSampleScenes.isNotEmpty()) existingLinks + missingSampleScenes else existingLinks
                val allActorsSample = if (existingActors.isEmpty()) com.example.data.util.SampleTestDataset.sampleActors else existingActors
                val allStudiosSample = if (existingStudios.isEmpty()) com.example.data.util.SampleTestDataset.sampleStudios else existingStudios

                val urlsToCache = mutableListOf<String>()
                allLinksSample.take(20).forEach { link ->
                    if (link.coverImage.isNotBlank()) urlsToCache.add(link.coverImage)
                    if (link.galleryUrls.isNotEmpty()) urlsToCache.addAll(link.galleryUrls.take(2))
                }
                allActorsSample.take(15).forEach { actor ->
                    if (actor.imageUrl.isNotBlank()) urlsToCache.add(actor.imageUrl)
                }
                allStudiosSample.take(15).forEach { studio ->
                    studio.logoUrl?.takeIf { it.isNotBlank() }?.let { urlsToCache.add(it) }
                    studio.imageUrl?.takeIf { it.isNotBlank() }?.let { urlsToCache.add(it) }
                }

                urlsToCache.distinct().forEach { url ->
                    val request = coil.request.ImageRequest.Builder(context)
                        .data(url)
                        .memoryCachePolicy(coil.request.CachePolicy.ENABLED)
                        .diskCachePolicy(coil.request.CachePolicy.ENABLED)
                        .build()
                    imageLoader.enqueue(request)
                }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
            }

            // 4. Silent Orphaned Cache Cleanup
            launch {
                try {
                    val context = getApplication<Application>()
                    val cacheDir = context.cacheDir
                    val now = System.currentTimeMillis()
                    cacheDir.listFiles()?.forEach { file ->
                        if (file.isFile && file.name.startsWith("temp_") && (now - file.lastModified() > 24 * 3600 * 1000L)) {
                            file.delete()
                        }
                    }
                } catch (e: Exception) {
                    if (e is kotlinx.coroutines.CancellationException) throw e
                }
            }

            // 5. Security Gate: Verify passcode status BEFORE pre-composing or dismissing loading screen to prevent any UI leakage
            try {
                val latestSettings = repository.settings.first() ?: SettingsEntity()
                if (latestSettings.isPasscodeEnabled && latestSettings.passcodeHash.isNotBlank()) {
                    if (!_hasUnlockedThisSession) {
                        _isAppLocked.value = true
                    }
                }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
            }

            // 6. Signal that backend & security gate are verified so MainActivity can pre-compose
            // the target screen (MainAppShell or AppLockScreen) underneath the opaque LoadingScreen curtain.
            _isBackendWarmupReady.value = true

            // 7. Wait for the 5-stage UI, JIT, & GPU Shader Warm-up Sandbox inside LoadingScreen to finish
            // taking its full time, with a safe upper bound for headless test environments.
            kotlinx.coroutines.withTimeoutOrNull(3500L) {
                _isUiEngineWarmupReady.first { it }
            }

            // 8. Allow the pre-composed MainAppShell / HomeScreen underneath the curtain to settle its
            // initial layout and GPU render passes before fading out the LoadingScreen.
            delay(320L)
            _isAppResourcesLoading.value = false
            initialSeedReadySignal.complete(Unit)
        }
    }

    // Navigation Stack / Current Screen & Direction
    enum class NavigationDirection { FORWARD, BACK }

    private val _navDirection = MutableStateFlow(NavigationDirection.FORWARD)
    val navDirection: StateFlow<NavigationDirection> = _navDirection.asStateFlow()

    private val _screenState = MutableStateFlow<ScreenState>(ScreenState.Home)
    val screenState: StateFlow<ScreenState> = _screenState.asStateFlow()

    private val screenStack = Collections.synchronizedList(mutableListOf<ScreenState>(ScreenState.Home))

    // Feed / Home Screen Scroll to Top Trigger (e.g., when active Home tab is reselected)
    private val _scrollToTopTrigger = MutableStateFlow(0)
    val scrollToTopTrigger: StateFlow<Int> = _scrollToTopTrigger.asStateFlow()

    fun triggerScrollToTop() {
        _scrollToTopTrigger.value++
    }

    // App Lock State (PIN Security)
    private val _isAppLocked = MutableStateFlow(false)
    val isAppLocked: StateFlow<Boolean> = _isAppLocked.asStateFlow()

    private var _hasUnlockedThisSession = false

    fun unlockApp(enteredPin: String): Boolean {
        val currentSettings = settings.value ?: return false
        if (!currentSettings.isPasscodeEnabled || currentSettings.passcodeHash.isBlank()) {
            _isAppLocked.value = false
            _hasUnlockedThisSession = true
            return true
        }
        val isValid = com.example.util.PasscodeManager.verifyPasscode(enteredPin, currentSettings.passcodeHash)
        if (isValid) {
            _hasUnlockedThisSession = true
            _isAppLocked.value = false
        }
        return isValid
    }

    fun lockApp() {
        val currentSettings = settings.value ?: return
        if (currentSettings.isPasscodeEnabled && currentSettings.passcodeHash.isNotBlank()) {
            _hasUnlockedThisSession = false
            _isAppLocked.value = true
        }
    }

    fun enablePasscode(newPin: String) {
        val hash = com.example.util.PasscodeManager.hashPasscode(newPin)
        val current = settings.value ?: SettingsEntity()
        updateSettings(current.copy(isPasscodeEnabled = true, passcodeHash = hash))
        _hasUnlockedThisSession = true
        _isAppLocked.value = false
    }

    fun disablePasscode() {
        val current = settings.value ?: SettingsEntity()
        updateSettings(current.copy(isPasscodeEnabled = false, passcodeHash = ""))
        _hasUnlockedThisSession = true
        _isAppLocked.value = false
    }

    fun changePasscode(newPin: String) {
        val hash = com.example.util.PasscodeManager.hashPasscode(newPin)
        val current = settings.value ?: SettingsEntity()
        updateSettings(current.copy(isPasscodeEnabled = true, passcodeHash = hash))
    }

    // Multi-Key Scroll Position Memory Registry
    private val scrollPositionRegistry = ConcurrentHashMap<String, Pair<Int, Int>>()

    fun saveScrollPosition(key: String, index: Int, offset: Int) {
        val current = scrollPositionRegistry[key]
        if (current != null && current.first == index && current.second == offset) return
        scrollPositionRegistry[key] = Pair(index, offset)
    }

    fun getScrollPosition(key: String): Pair<Int, Int> = scrollPositionRegistry[key] ?: Pair(0, 0)

    data class ActorScreenCacheEntry(
        val resolvedPerformerId: String = "",
        val scenes: List<StashScene> = emptyList(),
        val rawScenes: List<StashScene> = emptyList(),
        val currentPage: Int = 1,
        val canLoadMore: Boolean = false,
        val sortMode: StashSceneSortMode = StashSceneSortMode.RELEASE_DATE,
        val studioQuery: String = "",
        val blockMalePerformers: Boolean = true,
        val hideCompilations: Boolean = false,
        val hideVr: Boolean = false,
        val hideUpcoming: Boolean = false,
        val studioFilterSignature: String = ""
    )

    data class StudioScreenCacheEntry(
        val resolvedStudioId: String = "",
        val resolvedChildIds: List<String>? = null,
        val scenes: List<StashScene> = emptyList(),
        val currentPage: Int = 1,
        val canLoadMore: Boolean = false,
        val sexMexNextPageUrl: String? = null,
        val sortMode: StashSceneSortMode = StashSceneSortMode.RELEASE_DATE,
        val performerQuery: String = "",
        val blockMalePerformers: Boolean = true,
        val hideCompilations: Boolean = false,
        val hideVr: Boolean = false,
        val hideUpcoming: Boolean = false,
        val studioFilterSignature: String = ""
    )

    data class SexMexPerformerCacheEntry(
        val resolvedUrl: String? = null,
        val scenes: List<StashScene> = emptyList(),
        val nextPageUrl: String? = null
    )

    private val actorScreenCache = ConcurrentHashMap<String, ActorScreenCacheEntry>()
    private val studioScreenCache = ConcurrentHashMap<String, StudioScreenCacheEntry>()
    private val sexMexPerformerCache = ConcurrentHashMap<String, SexMexPerformerCacheEntry>()
    private val resolvedSceneMetadataMap = ConcurrentHashMap<String, StashScene>()

    fun updateResolvedSceneMetadata(scene: StashScene) {
        if (scene.id.isNotBlank()) {
            resolvedSceneMetadataMap[scene.id] = scene
        }
    }

    fun getActorScreenCache(key: String): ActorScreenCacheEntry? = actorScreenCache[key]

    fun putActorScreenCache(key: String, entry: ActorScreenCacheEntry) {
        actorScreenCache[key] = entry
    }

    fun getStudioScreenCache(key: String): StudioScreenCacheEntry? = studioScreenCache[key]

    fun putStudioScreenCache(key: String, entry: StudioScreenCacheEntry) {
        studioScreenCache[key] = entry
    }

    fun getSexMexPerformerCache(key: String): SexMexPerformerCacheEntry? = sexMexPerformerCache[key]

    fun putSexMexPerformerCache(key: String, entry: SexMexPerformerCacheEntry) {
        sexMexPerformerCache[key] = entry
    }

    private val _actorSceneSortMode = MutableStateFlow(StashSceneSortMode.RELEASE_DATE)
    val actorSceneSortMode: StateFlow<StashSceneSortMode> = _actorSceneSortMode.asStateFlow()

    private val _studioSceneSortMode = MutableStateFlow(StashSceneSortMode.RELEASE_DATE)
    val studioSceneSortMode: StateFlow<StashSceneSortMode> = _studioSceneSortMode.asStateFlow()

    private val perEntitySceneSortModes = ConcurrentHashMap<String, StashSceneSortMode>()

    fun getActorPreferredSortMode(actorCacheKey: String): StashSceneSortMode {
        return actorScreenCache[actorCacheKey]?.sortMode
            ?: perEntitySceneSortModes[actorCacheKey]
            ?: _actorSceneSortMode.value
    }

    fun getStudioPreferredSortMode(screenKey: String): StashSceneSortMode {
        return studioScreenCache[screenKey]?.sortMode
            ?: perEntitySceneSortModes[screenKey]
            ?: _studioSceneSortMode.value
    }

    fun getActorSortModeForHome(actor: ActorEntity): StashSceneSortMode {
        val prefix = if (actor.isJavStash) "jav_" else "stash_"
        val candidateKey = "${prefix}${actor.stashDbId.orEmpty().trim()}_${actor.name.trim().lowercase()}"
        return actorScreenCache[candidateKey]?.sortMode
            ?: perEntitySceneSortModes[candidateKey]
            ?: actorScreenCache[actor.stashDbId.orEmpty().ifBlank { actor.name }]?.sortMode
            ?: _actorSceneSortMode.value
    }

    fun getStudioSortModeForHome(studio: StudioEntity): StashSceneSortMode {
        val prefix = if (studio.isJavStash) "jav_" else "stash_"
        val candidateKey = "${prefix}${studio.stashDbId.orEmpty().trim()}_${studio.name.trim().lowercase()}"
        return studioScreenCache[candidateKey]?.sortMode
            ?: perEntitySceneSortModes[candidateKey]
            ?: studioScreenCache[studio.stashDbId.orEmpty().ifBlank { studio.name }]?.sortMode
            ?: _studioSceneSortMode.value
    }

    fun setActorSceneSortMode(actorCacheKey: String, sortMode: StashSceneSortMode) {
        val prevPerEntity = perEntitySceneSortModes.put(actorCacheKey, sortMode)
        val prevGlobal = _actorSceneSortMode.value
        _actorSceneSortMode.value = sortMode
        if (prevPerEntity != sortMode || prevGlobal != sortMode) {
            persistUiPreferencesToDisk()
            scheduleAutoCloudSync()
        }
    }

    fun setStudioSceneSortMode(screenKey: String, sortMode: StashSceneSortMode) {
        val prevPerEntity = perEntitySceneSortModes.put(screenKey, sortMode)
        val prevGlobal = _studioSceneSortMode.value
        _studioSceneSortMode.value = sortMode
        if (prevPerEntity != sortMode || prevGlobal != sortMode) {
            persistUiPreferencesToDisk()
            scheduleAutoCloudSync()
        }
    }

    var initialSettingsSection: String? = null

    data class PendingLandscapeLogoEditTarget(
        val studioName: String,
        val logoUrl: String? = null,
        val previewCoverUrl: String? = null,
        val isJavStash: Boolean = false
    )

    private val _pendingLandscapeLogoEditTarget = MutableStateFlow<PendingLandscapeLogoEditTarget?>(null)
    val pendingLandscapeLogoEditTarget: StateFlow<PendingLandscapeLogoEditTarget?> = _pendingLandscapeLogoEditTarget.asStateFlow()

    fun consumePendingLandscapeLogoEditTarget(): PendingLandscapeLogoEditTarget? {
        val current = _pendingLandscapeLogoEditTarget.value
        _pendingLandscapeLogoEditTarget.value = null
        return current
    }

    fun openStudioLogoOnLandscapeCustomizer(
        studioName: String,
        logoUrl: String? = null,
        previewCoverUrl: String? = null,
        isJavStash: Boolean = false
    ) {
        val cleanName = studioName.trim()
        if (cleanName.isBlank()) return
        val current = settings.value
        if (!current.logoOnLandscape) {
            updateSettings(current.copy(logoOnLandscape = true))
        }
        initialSettingsSection = "CATALOGUES_MANAGEMENT"
        _pendingLandscapeLogoEditTarget.value = PendingLandscapeLogoEditTarget(
            studioName = cleanName,
            logoUrl = logoUrl?.trim()?.takeIf { it.isNotEmpty() },
            previewCoverUrl = previewCoverUrl?.trim()?.takeIf { it.isNotEmpty() },
            isJavStash = isJavStash
        )
        navigateTo(ScreenState.Settings)
    }

    private val _activeSettingsSection = MutableStateFlow(SettingsSection.MAIN_MENU)
    val activeSettingsSection: StateFlow<SettingsSection> = _activeSettingsSection.asStateFlow()

    fun setActiveSettingsSection(section: SettingsSection) {
        _activeSettingsSection.value = section
    }

    private fun onScreenChanged(previous: ScreenState, next: ScreenState) {
        if (previous != next) {
            closeInlineVideo()
            if (_resolvingCardId.value != null) {
                cancelVideoResolution()
            }
            val isHomeSubFlow = previous is ScreenState.AddEditLink ||
                next is ScreenState.AddEditLink ||
                previous is ScreenState.StashSceneDetails ||
                next is ScreenState.StashSceneDetails ||
                previous is ScreenState.Photoset ||
                next is ScreenState.Photoset ||
                previous is ScreenState.HomeActor ||
                next is ScreenState.HomeActor ||
                previous is ScreenState.SexMexPerformer ||
                next is ScreenState.SexMexPerformer ||
                previous is ScreenState.HomeStudio ||
                next is ScreenState.HomeStudio ||
                previous is ScreenState.HomeSearchScenes ||
                next is ScreenState.HomeSearchScenes ||
                previous is ScreenState.Saved ||
                next is ScreenState.Saved ||
                previous is ScreenState.CatalogFeed ||
                next is ScreenState.CatalogFeed
            if (!isHomeSubFlow && searchQuery.value.isNotEmpty()) {
                searchQuery.value = ""
            }
        }
    }

    fun openScenePhotoset(
        scene: StashScene,
        items: List<com.example.network.ViperPhotosetItem>,
        initialPreviewIndex: Int? = null
    ) {
        if (items.isEmpty()) return
        val displayTitle = if (scene.isJavStash) {
            StashDbApiService.extractJavCode(scene.code, scene.title)
                ?.takeIf { it.isNotBlank() }
                ?: scene.title.ifBlank { "Photoset" }
        } else {
            scene.title.ifBlank {
                StashDbApiService.extractStrictJavCode(scene) ?: "Photoset"
            }
        }
        navigateTo(
            ScreenState.Photoset(
                sceneId = scene.id,
                title = displayTitle,
                items = items,
                initialPreviewIndex = initialPreviewIndex
            )
        )
    }

    fun navigateTo(screen: ScreenState) {
        val previous = _screenState.value
        if (screen == previous) return
        onScreenChanged(previous, screen)
        synchronized(screenStack) {
            _navDirection.value = NavigationDirection.FORWARD
            val existingIndex = screenStack.indexOf(screen)
            if (existingIndex >= 0) {
                screenStack.removeAt(existingIndex)
            }
            screenStack.add(screen)
        }
        _screenState.value = screen
    }

    fun navigateBack(): Boolean {
        val previous = _screenState.value
        synchronized(screenStack) {
            if (screenStack.size > 1) {
                _navDirection.value = NavigationDirection.BACK
                screenStack.removeAt(screenStack.size - 1)
                val target = screenStack.last()
                onScreenChanged(previous, target)
                _screenState.value = target
                return true
            } else if (previous != ScreenState.Home) {
                _navDirection.value = NavigationDirection.BACK
                screenStack.clear()
                screenStack.add(ScreenState.Home)
                onScreenChanged(previous, ScreenState.Home)
                _screenState.value = ScreenState.Home
                return true
            }
        }
        return false
    }

    // Video Player Overlay & Inline State
    private val _activeVideo = MutableStateFlow<ActiveVideoPlayback?>(null)
    val activeVideo: StateFlow<ActiveVideoPlayback?> = _activeVideo.asStateFlow()

    private val _activeInlineVideo = MutableStateFlow<ActiveInlineVideoPlayback?>(null)
    val activeInlineVideo: StateFlow<ActiveInlineVideoPlayback?> = _activeInlineVideo.asStateFlow()

    val sharedPlayerManager by lazy { SharedPlayerManager(application) }
    private var lastInlineCardId: String? = null

    private val _resolvingCardId = MutableStateFlow<String?>(null)
    val resolvingCardId: StateFlow<String?> = _resolvingCardId.asStateFlow()

    private val _resolvingVideoStatus = MutableStateFlow<String?>(null)
    val resolvingVideoStatus: StateFlow<String?> = _resolvingVideoStatus.asStateFlow()

    private val _videoResolutionError = MutableStateFlow<String?>(null)
    val videoResolutionError: StateFlow<String?> = _videoResolutionError.asStateFlow()

    private var resolveVideoJob: Job? = null

    fun playVideo(
        rawUrl: String,
        title: String = "Media Stream",
        cardId: String? = null,
        initialPositionMs: Long = 0L,
        startInLandscape: Boolean = false,
        scene: com.example.data.local.entity.LinkEntity? = null,
        subtitles: List<SubtitleTrack> = emptyList(),
        javCodeHint: String? = null
    ) {
        resolveVideoJob?.cancel()
        _videoResolutionError.value = null
        _resolvingCardId.value = cardId

        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) {
            _videoResolutionError.value = "Cannot play empty stream URL."
            _resolvingCardId.value = null
            return
        }

        if (scene != null) {
            val topHistoryId = _historyScenes.value.firstOrNull()?.id
            val candidateId = scene.stashDbId?.trim()?.takeIf { it.isNotEmpty() } ?: scene.id.trim()
            if (candidateId.isNotEmpty() && !candidateId.equals(topHistoryId, ignoreCase = true)) {
                val actorsMap = allActors.value.associateBy { it.id }
                val studiosMap = allStudios.value.associateBy { it.id }
                recordWatchedScene(linkToSavedStashScene(scene, actorsMap, studiosMap))
            }
        }

        resolveVideoJob = viewModelScope.launch(Dispatchers.IO) {
            _resolvingVideoStatus.value = if (com.example.network.torrent.MagnetParser.parseHash(trimmed) != null) {
                "Resolving torrent magnet via Debrid..."
            } else {
                "Resolving media stream..."
            }

            try {
                val settingsEntity = repository.getSettingsOnce()
                val orderEnum = when (settingsEntity.debridOrder) {
                    "REAL_DEBRID_FIRST" -> com.example.network.debrid.DebridOrder.REAL_DEBRID_FIRST
                    "TORBOX_FIRST" -> com.example.network.debrid.DebridOrder.TORBOX_FIRST
                    else -> com.example.network.debrid.DebridOrder.AUTO
                }

                val episodeHint = scene?.title?.takeIf { it.isNotBlank() }
                    ?: title.takeIf { it.isNotBlank() && it != "Media Stream" }

                val resolved = withTimeout(95_000L) {
                    VideoResolvers.resolve(
                        rawUrl = trimmed,
                        torboxApiKey = settingsEntity.torboxApiKey,
                        realDebridApiKey = settingsEntity.realDebridApiKey,
                        debridOrder = orderEnum,
                        episodeHint = episodeHint,
                        onProgressUpdate = { liveStatus ->
                            _resolvingVideoStatus.value = liveStatus
                        }
                    )
                }

                val combinedQualities = resolved.qualities.toMutableList()

                val vrCandidate = scene?.urlVR?.trim()?.takeIf { it.isNotBlank() }
                    ?: scene?.magnetVR?.trim()?.takeIf { it.isNotBlank() }
                    ?: scene?.torrentUrlVR?.trim()?.takeIf { it.isNotBlank() }

                val isVrSelection = scene != null && (
                    trimmed == scene.urlVR?.trim() ||
                    trimmed == scene.magnetVR?.trim() ||
                    trimmed == scene.torrentUrlVR?.trim()
                )

                if (isVrSelection) {
                    for (i in combinedQualities.indices) {
                        val q = combinedQualities[i]
                        if (!q.quality.contains("vr", ignoreCase = true)) {
                            combinedQualities[i] = q.copy(quality = "VR 360")
                        }
                    }
                }

                if (scene != null) {
                    val fourKCandidate = scene.url4K?.trim()?.takeIf { it.isNotBlank() }
                        ?: scene.magnet4K?.trim()?.takeIf { it.isNotBlank() }
                        ?: scene.torrentUrl4K?.trim()?.takeIf { it.isNotBlank() }

                    val hdCandidate = scene.urlHD?.trim()?.takeIf { it.isNotBlank() }
                        ?: scene.magnet?.trim()?.takeIf { it.isNotBlank() }
                        ?: scene.torrentUrlHD?.trim()?.takeIf { it.isNotBlank() }

                    if (trimmed == hdCandidate && combinedQualities.size == 1) {
                        combinedQualities[0] = combinedQualities[0].copy(quality = "1080p", isDefault = true)
                    } else if (trimmed == fourKCandidate && combinedQualities.size == 1) {
                        combinedQualities[0] = combinedQualities[0].copy(quality = "2160p", isDefault = true)
                    }

                    // 1. Check for 4K / 2160p candidate
                    if (fourKCandidate != null && trimmed != fourKCandidate && combinedQualities.none { it.quality.contains("2160") || it.quality.contains("4k", ignoreCase = true) }) {
                        combinedQualities.add(
                            StreamQuality(
                                quality = "2160p",
                                url = fourKCandidate,
                                format = if (fourKCandidate.contains(".m3u8")) "HLS" else "MP4",
                                isDefault = false
                            )
                        )
                    }

                    // 2. Check for HD / 1080p candidate
                    if (hdCandidate != null && trimmed != hdCandidate && combinedQualities.none { it.quality.contains("1080") || it.quality.equals("hd", ignoreCase = true) }) {
                        combinedQualities.add(
                            StreamQuality(
                                quality = "1080p",
                                url = hdCandidate,
                                format = if (hdCandidate.contains(".m3u8")) "HLS" else "MP4",
                                isDefault = false
                            )
                        )
                    }

                    // 3. Check for VR candidate
                    if (vrCandidate != null && !isVrSelection && combinedQualities.none { it.quality.contains("vr", ignoreCase = true) }) {
                        combinedQualities.add(
                            StreamQuality(
                                quality = "VR 360",
                                url = vrCandidate,
                                format = if (vrCandidate.contains(".m3u8")) "HLS" else "MP4",
                                isDefault = false
                            )
                        )
                    }
                }

                // Normalize, filter to allowed tiers (VR 360, 2160p, 1440p, 1080p, 720p), deduplicate, and sort descending
                val finalQualities = normalizeAndSortQualities(combinedQualities)

                if (finalQualities.isEmpty()) {
                    _videoResolutionError.value = "No playable media qualities found for this source."
                    _resolvingVideoStatus.value = null
                    return@launch
                }

                val primaryQuality = finalQualities.firstOrNull { it.isDefault } ?: finalQualities.first()
                val isTrustedFastStream = com.example.network.torrent.MagnetParser.parseHash(trimmed) != null ||
                    VideoResolvers.isHosterUrl(trimmed) ||
                    GofileScraper.isGofileUrl(trimmed) ||
                    CyberFileScraper.isCyberfileUrl(trimmed) ||
                    VideoResolvers.isPornhubUrl(trimmed) ||
                    com.example.network.Scraping.isSupportedUrl(trimmed) ||
                    primaryQuality.url.contains("real-debrid.com", ignoreCase = true) ||
                    primaryQuality.url.contains("rdeb.io", ignoreCase = true) ||
                    primaryQuality.url.contains("rdb.so", ignoreCase = true) ||
                    primaryQuality.url.contains("torbox.app", ignoreCase = true) ||
                    primaryQuality.url.contains("tb-cdn.st", ignoreCase = true) ||
                    primaryQuality.format.equals("HLS", ignoreCase = true) ||
                    primaryQuality.format.equals("DASH", ignoreCase = true)

                val displayTitle = if (resolved.title.isNotBlank() && resolved.title != "Media Stream") resolved.title else title
                val isVrModeLaunch = isVrSelection || primaryQuality.quality.contains("vr", ignoreCase = true)
                val shouldPlayInline = cardId != null && !isVrModeLaunch

                val subtitleCatTracks = if (settingsEntity.enableSubtitleCat) {
                    val detectedJavCode = com.example.network.SubtitleCatScraper.extractFirstJavCode(
                        javCodeHint,
                        scene?.title,
                        title,
                        resolved.title,
                        trimmed,
                        primaryQuality.url
                    )
                    if (!detectedJavCode.isNullOrBlank()) {
                        _resolvingVideoStatus.value = "Fetching JAV subtitles ($detectedJavCode)..."
                        runCatching {
                            withTimeout(12_000L) {
                                com.example.network.SubtitleCatScraper.resolveSubtitlesForJav(
                                    context = getApplication(),
                                    preferredLanguage = settingsEntity.preferredCaptionLang,
                                    enableAiFallback = false,
                                    detectedJavCode,
                                    scene?.title,
                                    title,
                                    resolved.title,
                                    trimmed
                                )
                            }
                        }.getOrDefault(emptyList())
                    } else {
                        emptyList()
                    }
                } else {
                    emptyList()
                }

                val combinedSubtitles = (subtitleCatTracks + resolved.subtitles + subtitles).distinctBy { it.url }

                withContext(Dispatchers.Main) {
                    val player = sharedPlayerManager.getPlayer()
                    com.example.ui.components.PlayerSessionTracker.clearSession(player)
                    player.playWhenReady = true
                }

                fun launchTargetPlayer() {
                    if (shouldPlayInline) {
                        _activeInlineVideo.value = ActiveInlineVideoPlayback(
                            cardId = cardId!!,
                            title = displayTitle,
                            qualities = finalQualities,
                            subtitles = combinedSubtitles,
                            headers = resolved.headers,
                            initialPositionMs = initialPositionMs
                        )
                    } else {
                        if (cardId != null) {
                            _activeInlineVideo.value = null
                            lastInlineCardId = null
                        }
                        _activeVideo.value = ActiveVideoPlayback(
                            title = displayTitle,
                            qualities = finalQualities,
                            subtitles = combinedSubtitles,
                            headers = resolved.headers,
                            initialPositionMs = initialPositionMs,
                            startInLandscape = startInLandscape || isVrModeLaunch,
                            startInVrMode = isVrModeLaunch
                        )
                    }
                }

                if (isTrustedFastStream) {
                    // Instant playback for verified Debrid/CDN/HLS streams: bypass redundant network probing
                    launchTargetPlayer()
                } else {
                    _resolvingVideoStatus.value = "Verifying media stream..."

                    val validation = MediaUrlValidator.validate(
                        primaryQuality.url,
                        resolved.headers + primaryQuality.headers
                    )

                    when (validation) {
                        is ValidatedMediaResult.Valid -> {
                            launchTargetPlayer()
                        }
                        is ValidatedMediaResult.Invalid -> {
                            val reason = validation.reason
                            val isDefinitiveFailure = reason.contains("HTML", ignoreCase = true) ||
                                reason.contains("HTTP 404", ignoreCase = true) ||
                                reason.contains("HTTP 410", ignoreCase = true) ||
                                reason.contains("HTTP 401", ignoreCase = true)
                            if (!isDefinitiveFailure &&
                                (primaryQuality.url.startsWith("http://", ignoreCase = true) ||
                                    primaryQuality.url.startsWith("https://", ignoreCase = true))
                            ) {
                                launchTargetPlayer()
                            } else {
                                _videoResolutionError.value = reason
                            }
                        }
                    }
                }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                _videoResolutionError.value = e.message ?: "Failed to resolve media stream"
            } finally {
                _resolvingVideoStatus.value = null
                _resolvingCardId.value = null
            }
        }
    }

    fun playLocalVideo(uri: android.net.Uri) {
        resolveVideoJob?.cancel()
        _videoResolutionError.value = null
        _resolvingVideoStatus.value = null
        _resolvingCardId.value = null
        _activeInlineVideo.value = null
        lastInlineCardId = null

        viewModelScope.launch {
            val context = getApplication<Application>()
            try {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (_: Exception) {}

            val displayTitle = withContext(Dispatchers.IO) {
                var name: String? = null
                try {
                    context.contentResolver.query(
                        uri,
                        arrayOf(android.provider.OpenableColumns.DISPLAY_NAME),
                        null,
                        null,
                        null
                    )?.use { cursor ->
                        if (cursor.moveToFirst()) {
                            val idx = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                            if (idx >= 0) {
                                name = cursor.getString(idx)
                            }
                        }
                    }
                } catch (_: Exception) {}
                val rawName = name?.takeIf { it.isNotBlank() }
                    ?: uri.lastPathSegment?.substringAfterLast('/')
                    ?: "Local Video"
                rawName.substringBeforeLast('.').ifBlank { rawName }
            }

            com.example.ui.components.PlayerSessionTracker.clearSession(sharedPlayerManager.getPlayer())

            val lowerTitle = displayTitle.lowercase()
            val isVrLocal = lowerTitle.contains("vr180") ||
                lowerTitle.contains("vr360") ||
                lowerTitle.contains("180x180") ||
                lowerTitle.contains("360x180") ||
                Regex("""\b(vr|3d|sbs|180_sbs|360_tb)\b""").containsMatchIn(lowerTitle)

            _activeVideo.value = ActiveVideoPlayback(
                title = displayTitle,
                qualities = listOf(
                    StreamQuality(
                        quality = if (isVrLocal) "VR 360" else "Local",
                        url = uri.toString(),
                        format = "LOCAL",
                        isDefault = true
                    )
                ),
                subtitles = emptyList(),
                headers = emptyMap(),
                initialPositionMs = 0L,
                startInLandscape = true,
                startInVrMode = isVrLocal
            )
        }
    }

    fun dismissVideoError() {
        _videoResolutionError.value = null
        _resolvingCardId.value = null
    }

    fun closeVideo() {
        val currentVideo = _activeVideo.value
        val inlineId = lastInlineCardId
        val resumePosMs = sharedPlayerManager.getPlayer().currentPosition.coerceAtLeast(0L)
        _activeVideo.value = null

        if (inlineId != null && currentVideo != null) {
            _activeInlineVideo.value = ActiveInlineVideoPlayback(
                cardId = inlineId,
                title = currentVideo.title,
                qualities = currentVideo.qualities,
                subtitles = currentVideo.subtitles,
                headers = currentVideo.headers,
                initialPositionMs = resumePosMs
            )
            lastInlineCardId = null
        } else {
            sharedPlayerManager.stopPlayer()
        }
    }

    fun closeInlineVideo(cardId: String? = null) {
        if (cardId == null || _activeInlineVideo.value?.cardId == cardId) {
            _activeInlineVideo.value = null
            lastInlineCardId = null
            sharedPlayerManager.stopPlayer()
        }
    }

    fun terminateAllVideoPlayback() {
        _activeVideo.value = null
        _activeInlineVideo.value = null
        lastInlineCardId = null
        enteredPipFromInlineCard = false
        sharedPlayerManager.stopPlayer()
    }

    var enteredPipFromInlineCard: Boolean = false
        private set

    fun enterPipFromInline(cardId: String, currentPositionMs: Long = 0L) {
        enteredPipFromInlineCard = true
        openFullscreenFromInline(cardId, currentPositionMs, startInLandscape = false)
    }

    fun returnToInlineFromPip() {
        if (enteredPipFromInlineCard) {
            enteredPipFromInlineCard = false
            closeVideo()
        }
    }

    fun openFullscreenFromInline(cardId: String, currentPositionMs: Long = 0L, startInLandscape: Boolean = true) {
        val inline = _activeInlineVideo.value ?: return
        if (inline.cardId == cardId) {
            lastInlineCardId = cardId
            _activeInlineVideo.value = null
            _activeVideo.value = ActiveVideoPlayback(
                title = inline.title,
                qualities = inline.qualities,
                subtitles = inline.subtitles,
                headers = inline.headers,
                initialPositionMs = currentPositionMs,
                startInLandscape = startInLandscape
            )
        }
    }

    override fun onCleared() {
        super.onCleared()
        sharedPlayerManager.release()
    }

    // ==========================================
    // SHARED CONTENT FILTERS & SEARCH SCORING
    // ==========================================
    private val _hideJavCompilations = MutableStateFlow(
        application.getSharedPreferences("vault_prefs", Context.MODE_PRIVATE)
            .getBoolean("jav_hide_compilations", false)
    )
    val hideJavCompilations: StateFlow<Boolean> = _hideJavCompilations.asStateFlow()

    private val _hideJavVr = MutableStateFlow(
        application.getSharedPreferences("vault_prefs", Context.MODE_PRIVATE)
            .getBoolean("jav_hide_vr", false)
    )
    val hideJavVr: StateFlow<Boolean> = _hideJavVr.asStateFlow()

    fun setJavHideCompilations(enabled: Boolean) {
        if (_hideJavCompilations.value == enabled) return
        _hideJavCompilations.value = enabled
        getApplication<Application>().getSharedPreferences("vault_prefs", Context.MODE_PRIVATE)
            .edit()
            .putBoolean("jav_hide_compilations", enabled)
            .apply()
        refreshHomeSearchFilter()
        scheduleAutoCloudSync()
    }

    fun setJavHideVr(enabled: Boolean) {
        if (_hideJavVr.value == enabled) return
        _hideJavVr.value = enabled
        getApplication<Application>().getSharedPreferences("vault_prefs", Context.MODE_PRIVATE)
            .edit()
            .putBoolean("jav_hide_vr", enabled)
            .apply()
        refreshHomeSearchFilter()
        scheduleAutoCloudSync()
    }

    fun setHideUpcomingJavScenes(enabled: Boolean) {
        val current = settings.value
        if (current.hideUpcomingJavScenes == enabled) return
        updateSettings(current.copy(hideUpcomingJavScenes = enabled))
    }

    private val blockedStudioNameIdMap = ConcurrentHashMap<String, String>()

    private fun scoreSearchMatch(name: String, aliases: List<String>, query: String): Int {
        val q = query.trim().lowercase().replace(Regex("\\s+"), " ")
        if (q.isEmpty()) return 10
        val n = name.trim().lowercase().replace(Regex("\\s+"), " ")
        val a = aliases.map { it.trim().lowercase().replace(Regex("\\s+"), " ") }
        val qTokens = q.split(Regex("[\\s\\-_]+")).filter { it.length >= 2 }

        fun tokenMatchScore(candidate: String): Int {
            if (qTokens.size < 2) return 0
            val cTokens = candidate.split(Regex("[\\s\\-_(),]+")).filter { it.isNotEmpty() }
            if (cTokens.isEmpty()) return 0
            val matchedTokens = qTokens.count { qt ->
                cTokens.any { ct -> ct == qt || ct.startsWith(qt) }
            }
            return when {
                matchedTokens == qTokens.size && cTokens.size == qTokens.size -> 92
                matchedTokens == qTokens.size -> 76
                matchedTokens > 0 -> 25 + ((matchedTokens * 20) / qTokens.size)
                else -> 0
            }
        }

        val nameTokenScore = tokenMatchScore(n)
        val bestAliasTokenScore = a.maxOfOrNull { tokenMatchScore(it) } ?: 0

        return maxOf(
            when {
                n == q -> 100
                a.contains(q) -> 90
                n.startsWith(q) -> 80
                a.any { it.startsWith(q) } -> 70
                n.contains(q) -> 60
                a.any { it.contains(q) } -> 50
                else -> 10
            },
            nameTokenScore,
            if (bestAliasTokenScore >= 92) 86 else bestAliasTokenScore
        )
    }

    private val sexmexCoverRefreshTimestamps = ConcurrentHashMap<String, Long>()
    private val sexmexRefreshSemaphore = kotlinx.coroutines.sync.Semaphore(2)

    fun autoRefreshSexMexCoverIfNeeded(link: LinkEntity) {
        val sceneUrl = link.stashDbId?.trim() ?: return
        if (!sceneUrl.contains("sexmex.xxx", ignoreCase = true) && !sceneUrl.contains("sexmex.com", ignoreCase = true)) {
            return
        }

        val now = System.currentTimeMillis()
        val lastAttempt = sexmexCoverRefreshTimestamps[link.id] ?: 0L
        if (now - lastAttempt < 10 * 60 * 1000L) return
        sexmexCoverRefreshTimestamps[link.id] = now

        viewModelScope.launch(Dispatchers.IO) {
            sexmexRefreshSemaphore.acquire()
            try {
                val freshUrl = com.example.network.SexMexScraper.fetchFreshCoverUrl(sceneUrl)
                if (!freshUrl.isNullOrBlank() && freshUrl != link.coverImage) {
                    repository.updateLink(link.copy(coverImage = freshUrl))
                }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                android.util.Log.e("MainViewModel", "Failed to auto-refresh SexMex cover for ${link.id}", e)
            } finally {
                sexmexRefreshSemaphore.release()
            }
        }
    }

    fun updateLinkCoverIfChanged(linkId: String, workingCoverUrl: String) {
        val cleanUrl = workingCoverUrl.trim()
        if (cleanUrl.isBlank()) return
        viewModelScope.launch(Dispatchers.IO) {
            val link = repository.getLinkById(linkId) ?: return@launch
            if (link.coverImage != cleanUrl) {
                val updatedGallery = (listOf(link.coverImage) + link.galleryUrls)
                    .filter { it.isNotBlank() && it != cleanUrl }
                    .distinct()
                repository.updateLink(link.copy(coverImage = cleanUrl, galleryUrls = updatedGallery))
            }
        }
    }

    fun buildStudioFilterSignature(currentSettings: SettingsEntity = settings.value): String {
        val blockedNames = currentSettings.blockedStudioNames
            .map { it.trim().lowercase() }
            .filter { it.isNotEmpty() }
            .sorted()
            .joinToString(",")
        val blockedIds = currentSettings.blockedStudioIds
            .map { it.trim().lowercase() }
            .filter { it.isNotEmpty() }
            .sorted()
            .joinToString(",")
        return "${currentSettings.enableStudioFilter}|$blockedNames|$blockedIds"
    }

    fun isStudioBlocked(
        studioId: String?,
        studioName: String?,
        currentSettings: SettingsEntity = settings.value
    ): Boolean {
        if (!currentSettings.enableStudioFilter) return false
        val sName = studioName?.trim()
        val sId = studioId?.trim()
        if (!sName.isNullOrBlank()) {
            if (!sId.isNullOrBlank()) {
                blockedStudioNameIdMap[sName.lowercase()] = sId
            }
            if (currentSettings.blockedStudioNames.any { it.equals(sName, ignoreCase = true) }) return true
        }
        if (!sId.isNullOrBlank() && currentSettings.blockedStudioIds.any { it.equals(sId, ignoreCase = true) }) {
            return true
        }
        return false
    }

    private fun applyStudioFilter(
        rawScenes: List<StashScene>,
        currentSettings: SettingsEntity = settings.value
    ): List<StashScene> {
        rawScenes.forEach { scene ->
            val sName = scene.studioName?.trim()
            val sId = scene.studioId?.trim()
            if (!sName.isNullOrBlank() && !sId.isNullOrBlank()) {
                blockedStudioNameIdMap[sName.lowercase()] = sId
            }
            val pName = scene.parentStudioName?.trim()
            val pId = scene.parentStudioId?.trim()
            if (!pName.isNullOrBlank() && !pId.isNullOrBlank()) {
                blockedStudioNameIdMap[pName.lowercase()] = pId
            }
        }
        return if (currentSettings.enableStudioFilter) {
            rawScenes.filterNot { scene ->
                isStudioBlocked(scene.studioId, scene.studioName, currentSettings) ||
                    isStudioBlocked(scene.parentStudioId, scene.parentStudioName, currentSettings)
            }.distinctBy { it.id }
        } else {
            rawScenes.distinctBy { it.id }
        }
    }

    private fun applySceneFilters(
        rawScenes: List<StashScene>,
        currentSettings: SettingsEntity = settings.value
    ): List<StashScene> {
        return applyStudioFilter(rawScenes, currentSettings).map { scene ->
            StashDbApiService.applyBlockMalePerformersToScene(scene, currentSettings.blockMalePerformers)
        }
    }

    private fun applyHomeFeedFiltersAndOrder(
        rawScenes: List<StashScene>,
        currentSettings: SettingsEntity = settings.value,
        isLatestSorted: Boolean = false
    ): List<StashScene> {
        val filtered = applySceneFilters(rawScenes, currentSettings).let { base ->
            if (currentSettings.hideUpcomingJavScenes) {
                val todayKey = com.example.data.util.SceneReleasePolicy.currentLocalDateKey()
                base.filterNot { com.example.data.util.SceneReleasePolicy.isUpcomingScene(it, todayKey) }
            } else {
                base
            }
        }
        return if (isLatestSorted) {
            com.example.data.util.SceneReleasePolicy.sortWithReleasedFirst(filtered)
        } else {
            com.example.data.util.SceneReleasePolicy.demoteUpcomingAfterReleased(filtered)
        }
    }

    private fun refreshActorScreenCaches(currentSettings: SettingsEntity = settings.value) {
        val newSignature = buildStudioFilterSignature(currentSettings)
        val keys = actorScreenCache.keys.toList()
        for (key in keys) {
            val entry = actorScreenCache[key] ?: continue
            val baseRaw = entry.rawScenes.ifEmpty { entry.scenes }
            val filtered = applySceneFilters(baseRaw, currentSettings)
            if (filtered.isEmpty() && entry.canLoadMore) {
                actorScreenCache.remove(key)
            } else {
                actorScreenCache[key] = entry.copy(
                    scenes = filtered,
                    rawScenes = baseRaw,
                    blockMalePerformers = currentSettings.blockMalePerformers,
                    hideUpcoming = currentSettings.hideUpcomingJavScenes,
                    studioFilterSignature = newSignature
                )
            }
        }
    }

    private fun refreshStudioScreenCaches(currentSettings: SettingsEntity = settings.value) {
        val newSignature = buildStudioFilterSignature(currentSettings)
        val keys = studioScreenCache.keys.toList()
        for (key in keys) {
            val entry = studioScreenCache[key] ?: continue
            val filtered = applySceneFilters(entry.scenes, currentSettings)
            if (filtered.isEmpty() && entry.canLoadMore) {
                studioScreenCache.remove(key)
            } else {
                studioScreenCache[key] = entry.copy(
                    scenes = filtered,
                    blockMalePerformers = currentSettings.blockMalePerformers,
                    hideUpcoming = currentSettings.hideUpcomingJavScenes,
                    studioFilterSignature = newSignature
                )
            }
        }
    }

    private fun isSceneFromBlockedStudio(scene: StashScene, currentSettings: SettingsEntity): Boolean {
        val enriched = resolvedSceneMetadataMap[scene.id]
        val candidates = if (enriched != null && enriched !== scene) listOf(scene, enriched) else listOf(scene)
        return candidates.any { s ->
            isStudioBlocked(s.studioId, s.studioName, currentSettings) ||
                isStudioBlocked(s.parentStudioId, s.parentStudioName, currentSettings)
        }
    }

    private fun pruneBlockedStudioScreensFromBackStack(currentSettings: SettingsEntity) {
        if (!currentSettings.enableStudioFilter) return
        synchronized(screenStack) {
            if (screenStack.size <= 1) return
            val currentTop = screenStack.last()
            val blockedSceneIds = mutableSetOf<String>()
            val keptPrefix = mutableListOf<ScreenState>()
            for (i in 0 until screenStack.size - 1) {
                val entry = screenStack[i]
                val shouldRemove = when (entry) {
                    is ScreenState.StashSceneDetails -> {
                        val blocked = isSceneFromBlockedStudio(entry.scene, currentSettings)
                        if (blocked) blockedSceneIds.add(entry.scene.id)
                        blocked
                    }
                    is ScreenState.HomeStudio -> {
                        isStudioBlocked(entry.studioId, entry.studioName, currentSettings)
                    }
                    is ScreenState.Photoset -> {
                        entry.sceneId in blockedSceneIds ||
                            resolvedSceneMetadataMap[entry.sceneId]?.let { isSceneFromBlockedStudio(it, currentSettings) } == true
                    }
                    else -> false
                }
                if (!shouldRemove && (keptPrefix.isEmpty() || keptPrefix.last() != entry)) {
                    keptPrefix.add(entry)
                }
            }
            screenStack.clear()
            screenStack.addAll(keptPrefix)
            screenStack.add(currentTop)
        }
    }

    fun blockStudio(studioId: String?, studioName: String?) {
        val name = studioName?.trim() ?: return
        if (name.isBlank()) return
        val sId = studioId?.trim()?.takeIf { it.isNotBlank() }
        if (sId != null) {
            blockedStudioNameIdMap[name.lowercase()] = sId
        }
        val current = settings.value
        val updatedNames = (current.blockedStudioNames + name).distinctBy { it.lowercase() }
        val updatedIds = if (sId != null) (current.blockedStudioIds + sId).distinctBy { it.lowercase() } else current.blockedStudioIds
        val updatedSettings = current.copy(
            enableStudioFilter = true,
            blockedStudioNames = updatedNames,
            blockedStudioIds = updatedIds
        )
        updateSettings(updatedSettings)
        refreshHomeCatalogFilter(updatedSettings)
        refreshHomeSearchFilter(updatedSettings)
        refreshActorScreenCaches(updatedSettings)
        pruneBlockedStudioScreensFromBackStack(updatedSettings)
    }

    fun unblockStudio(studioName: String) {
        val name = studioName.trim()
        val current = settings.value
        val updatedNames = current.blockedStudioNames.filterNot { it.equals(name, ignoreCase = true) }
        val allStudiosList = allStudios.value
        val unblockedIds = mutableSetOf<String>()
        blockedStudioNameIdMap.remove(name.lowercase())?.let { unblockedIds.add(it.lowercase()) }
        allStudiosList.filter { it.name.trim().equals(name, ignoreCase = true) }.forEach { studio ->
            unblockedIds.add(studio.id.lowercase())
            studio.stashDbId?.let { unblockedIds.add(it.lowercase()) }
        }
        val updatedIds = current.blockedStudioIds.filterNot { it.lowercase() in unblockedIds }
        val updatedSettings = current.copy(blockedStudioNames = updatedNames, blockedStudioIds = updatedIds)
        updateSettings(updatedSettings)
        refreshHomeCatalogFilter(updatedSettings)
        refreshHomeSearchFilter(updatedSettings)
        refreshActorScreenCaches(updatedSettings)
    }

    fun clearAllBlockedStudios() {
        val current = settings.value
        blockedStudioNameIdMap.clear()
        val updatedSettings = current.copy(blockedStudioNames = emptyList(), blockedStudioIds = emptyList())
        updateSettings(updatedSettings)
        refreshHomeCatalogFilter(updatedSettings)
        refreshHomeSearchFilter(updatedSettings)
        refreshActorScreenCaches(updatedSettings)
    }

    // Batch save progress state
    private val _isSavingWithProgress = MutableStateFlow(false)
    val isSavingWithProgress: StateFlow<Boolean> = _isSavingWithProgress.asStateFlow()

    private val _saveProgressCurrent = MutableStateFlow(0)
    val saveProgressCurrent: StateFlow<Int> = _saveProgressCurrent.asStateFlow()

    private val _saveProgressTotal = MutableStateFlow(0)
    val saveProgressTotal: StateFlow<Int> = _saveProgressTotal.asStateFlow()

    private val _saveCurrentTitle = MutableStateFlow("")
    val saveCurrentTitle: StateFlow<String> = _saveCurrentTitle.asStateFlow()

    private val _saveCurrentPhase = MutableStateFlow("")
    val saveCurrentPhase: StateFlow<String> = _saveCurrentPhase.asStateFlow()

    private val _saveSavedWithTorrentsCount = MutableStateFlow(0)
    val saveSavedWithTorrentsCount: StateFlow<Int> = _saveSavedWithTorrentsCount.asStateFlow()

    private var batchSaveJob: Job? = null

    fun cancelBatchSave() {
        batchSaveJob?.cancel()
        _isSavingWithProgress.value = false
    }

    // Search and Sort
    val searchQuery = MutableStateFlow("")
    val sortMode = MutableStateFlow(SortMode.CARD_NEWEST)
    val bookmarksSortMode = MutableStateFlow(SortMode.CARD_NEWEST)
    val savedSortOption = MutableStateFlow(com.example.ui.screens.SavedSortOption.RECENTLY_ADDED)
    val bookmarkedIds = MutableStateFlow<Set<String>>(emptySet())

    private fun loadBookmarkedIds() {
        try {
            val prefs = getApplication<Application>().getSharedPreferences("vault_bookmarks_prefs", Context.MODE_PRIVATE)
            val savedSet = prefs.getStringSet("bookmarked_scene_ids", emptySet()).orEmpty()
            if (savedSet.isNotEmpty()) {
                bookmarkedIds.value = savedSet.toSet()
            }
        } catch (e: Exception) {
            android.util.Log.e("MainViewModel", "Error loading bookmarked IDs", e)
        }
    }

    private fun persistBookmarkedIds(ids: Set<String>) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val prefs = getApplication<Application>().getSharedPreferences("vault_bookmarks_prefs", Context.MODE_PRIVATE)
                prefs.edit().putStringSet("bookmarked_scene_ids", ids).apply()
            } catch (e: Exception) {
                android.util.Log.e("MainViewModel", "Error saving bookmarked IDs", e)
            }
        }
    }

    fun toggleBookmark(id: String) {
        val curr = bookmarkedIds.value
        val updated = if (curr.contains(id)) curr - id else curr + id
        bookmarkedIds.value = updated
        persistBookmarkedIds(updated)
        scheduleAutoCloudSync()
    }

    fun removeBookmark(id: String) {
        val curr = bookmarkedIds.value
        if (curr.contains(id)) {
            val updated = curr - id
            bookmarkedIds.value = updated
            persistBookmarkedIds(updated)
            scheduleAutoCloudSync()
        }
    }

    // Data Flows
    val allLinks = repository.allLinks.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val allActors = repository.allActors.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val allStudios = repository.allStudios.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val allNotifications = repository.allNotifications.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val unreadNotificationsCount = repository.unreadNotificationsCount.stateIn(viewModelScope, SharingStarted.Eagerly, 0)

    val isInitialDataLoaded: StateFlow<Boolean> = repository.allLinks
        .map { true }
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    val actorSceneCounts: StateFlow<Map<String, Int>> = allLinks
        .map { links ->
            withContext(Dispatchers.Default) {
                links.flatMap { it.actorIds }.groupingBy { it }.eachCount()
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    val studioSceneCounts: StateFlow<Map<String, Int>> = allLinks
        .map { links ->
            withContext(Dispatchers.Default) {
                links.flatMap { it.studioIds }.groupingBy { it }.eachCount()
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    val settings: StateFlow<SettingsEntity> = repository.settings
        .map { it ?: SettingsEntity() }
        .stateIn(viewModelScope, SharingStarted.Eagerly, SettingsEntity())

    // Management Sort States (persisted across navigation & synced with cloud backup)
    val actorManagementSort = MutableStateFlow(com.example.ui.screens.ManagementSortOption.NAME_AZ)
    val studioManagementSort = MutableStateFlow(com.example.ui.screens.ManagementSortOption.NAME_AZ)

    fun setActorManagementSort(option: com.example.ui.screens.ManagementSortOption) {
        if (actorManagementSort.value == option) return
        actorManagementSort.value = option
        persistUiPreferencesToDisk()
        scheduleAutoCloudSync()
    }

    fun setStudioManagementSort(option: com.example.ui.screens.ManagementSortOption) {
        if (studioManagementSort.value == option) return
        studioManagementSort.value = option
        persistUiPreferencesToDisk()
        scheduleAutoCloudSync()
    }

    private fun loadUiPreferencesFromDisk() {
        try {
            val prefs = getApplication<Application>().getSharedPreferences("vault_prefs", Context.MODE_PRIVATE)
            _hideJavCompilations.value = prefs.getBoolean("jav_hide_compilations", false)
            _hideJavVr.value = prefs.getBoolean("jav_hide_vr", false)

            prefs.getString("actor_mgmt_sort", null)?.let { raw ->
                runCatching { com.example.ui.screens.ManagementSortOption.valueOf(raw) }
                    .getOrNull()?.let { actorManagementSort.value = it }
            }
            prefs.getString("studio_mgmt_sort", null)?.let { raw ->
                runCatching { com.example.ui.screens.ManagementSortOption.valueOf(raw) }
                    .getOrNull()?.let { studioManagementSort.value = it }
            }
            prefs.getString("actor_scene_sort", null)?.let { raw ->
                _actorSceneSortMode.value = StashSceneSortMode.fromNameOrDefault(raw)
            }
            prefs.getString("studio_scene_sort", null)?.let { raw ->
                _studioSceneSortMode.value = StashSceneSortMode.fromNameOrDefault(raw)
            }
            prefs.getString("vault_sort_mode", null)?.let { raw ->
                runCatching { SortMode.valueOf(raw) }.getOrNull()?.let { sortMode.value = it }
            }
            prefs.getString("bookmarks_sort_mode", null)?.let { raw ->
                runCatching { SortMode.valueOf(raw) }.getOrNull()?.let { bookmarksSortMode.value = it }
            }
            prefs.getString("saved_sort_option", null)?.let { raw ->
                runCatching { com.example.ui.screens.SavedSortOption.valueOf(raw) }
                    .getOrNull()?.let { savedSortOption.value = it }
            }
            prefs.getString("per_entity_scene_sorts_json", null)?.takeIf { it.isNotBlank() }?.let { jsonStr ->
                val obj = JSONObject(jsonStr)
                val keys = obj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val v = obj.optString(k, "")
                    if (k.isNotBlank() && v.isNotBlank()) {
                        perEntitySceneSortModes[k] = StashSceneSortMode.fromNameOrDefault(v)
                    }
                }
            }
            prefs.getString("custom_pornhub_catalogues_json", null)?.takeIf { it.isNotBlank() }?.let { jsonStr ->
                val arr = JSONArray(jsonStr)
                val loadedList = mutableListOf<CustomPornhubCatalogue>()
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val modelName = obj.optString("modelName", "").trim()
                    if (modelName.isBlank()) continue
                    val profileUrl = obj.optString("profileUrl", "").trim()
                    val catId = obj.optString("id", "").trim()
                        .ifBlank { PornhubScraper.buildCustomCatalogueId(modelName, profileUrl) }
                    loadedList.add(
                        CustomPornhubCatalogue(
                            id = catId,
                            modelName = modelName,
                            profileUrl = profileUrl,
                            avatarUrl = obj.optString("avatarUrl", "").trim(),
                            badgeType = obj.optString("badgeType", "Pornstar").ifBlank { "Pornstar" },
                            addedAt = obj.optLong("addedAt", System.currentTimeMillis())
                        )
                    )
                }
                _customPornhubCatalogues.value = loadedList.distinctBy { it.id.lowercase() }
            }
        } catch (e: Exception) {
            android.util.Log.e("MainViewModel", "Error loading UI preferences", e)
        }
    }

    private fun captureCurrentUiPreferences(): com.example.util.VaultUiPreferences {
        val perEntityStrings = perEntitySceneSortModes.entries
            .take(200)
            .associate { it.key to it.value.name }
        return com.example.util.VaultUiPreferences(
            javHideCompilations = _hideJavCompilations.value,
            javHideVr = _hideJavVr.value,
            actorManagementSort = actorManagementSort.value.name,
            studioManagementSort = studioManagementSort.value.name,
            actorSceneSortMode = _actorSceneSortMode.value.name,
            studioSceneSortMode = _studioSceneSortMode.value.name,
            perEntitySceneSortModes = perEntityStrings,
            vaultSortMode = sortMode.value.name,
            bookmarksSortMode = bookmarksSortMode.value.name,
            savedCreatorsSortOption = savedSortOption.value.name,
            customPornhubCatalogues = _customPornhubCatalogues.value
        )
    }

    private fun persistUiPreferencesToDisk() {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val snap = captureCurrentUiPreferences()
                val prefs = getApplication<Application>().getSharedPreferences("vault_prefs", Context.MODE_PRIVATE)
                val perEntityJson = JSONObject()
                snap.perEntitySceneSortModes.forEach { (k, v) ->
                    if (k.isNotBlank() && v.isNotBlank()) {
                        perEntityJson.put(k, v)
                    }
                }
                val phCataloguesArr = JSONArray()
                snap.customPornhubCatalogues.forEach { cat ->
                    phCataloguesArr.put(
                        JSONObject().apply {
                            put("id", cat.id)
                            put("modelName", cat.modelName)
                            put("profileUrl", cat.profileUrl)
                            put("avatarUrl", cat.avatarUrl)
                            put("badgeType", cat.badgeType)
                            put("addedAt", cat.addedAt)
                        }
                    )
                }
                prefs.edit()
                    .putBoolean("jav_hide_compilations", snap.javHideCompilations)
                    .putBoolean("jav_hide_vr", snap.javHideVr)
                    .putString("actor_mgmt_sort", snap.actorManagementSort)
                    .putString("studio_mgmt_sort", snap.studioManagementSort)
                    .putString("actor_scene_sort", snap.actorSceneSortMode)
                    .putString("studio_scene_sort", snap.studioSceneSortMode)
                    .putString("vault_sort_mode", snap.vaultSortMode)
                    .putString("bookmarks_sort_mode", snap.bookmarksSortMode)
                    .putString("saved_sort_option", snap.savedCreatorsSortOption)
                    .putString("per_entity_scene_sorts_json", perEntityJson.toString())
                    .putString("custom_pornhub_catalogues_json", phCataloguesArr.toString())
                    .apply()
            } catch (e: Exception) {
                android.util.Log.e("MainViewModel", "Error persisting UI preferences", e)
            }
        }
    }

    private fun applyRestoredUiPreferences(
        uiPrefs: com.example.util.VaultUiPreferences,
        replaceAll: Boolean
    ) {
        _hideJavCompilations.value = uiPrefs.javHideCompilations
        _hideJavVr.value = uiPrefs.javHideVr
        runCatching { com.example.ui.screens.ManagementSortOption.valueOf(uiPrefs.actorManagementSort) }
            .getOrNull()?.let { actorManagementSort.value = it }
        runCatching { com.example.ui.screens.ManagementSortOption.valueOf(uiPrefs.studioManagementSort) }
            .getOrNull()?.let { studioManagementSort.value = it }
        _actorSceneSortMode.value = StashSceneSortMode.fromNameOrDefault(uiPrefs.actorSceneSortMode)
        _studioSceneSortMode.value = StashSceneSortMode.fromNameOrDefault(uiPrefs.studioSceneSortMode)
        runCatching { SortMode.valueOf(uiPrefs.vaultSortMode) }
            .getOrNull()?.let { sortMode.value = it }
        runCatching { SortMode.valueOf(uiPrefs.bookmarksSortMode) }
            .getOrNull()?.let { bookmarksSortMode.value = it }
        runCatching { com.example.ui.screens.SavedSortOption.valueOf(uiPrefs.savedCreatorsSortOption) }
            .getOrNull()?.let { savedSortOption.value = it }
        if (replaceAll) {
            perEntitySceneSortModes.clear()
        }
        uiPrefs.perEntitySceneSortModes.forEach { (k, v) ->
            if (k.isNotBlank() && v.isNotBlank()) {
                val parsed = StashSceneSortMode.fromNameOrDefault(v)
                perEntitySceneSortModes[k] = parsed
                actorScreenCache[k]?.let { cached ->
                    if (cached.sortMode != parsed) {
                        actorScreenCache.remove(k)
                    }
                }
                studioScreenCache[k]?.let { cached ->
                    if (cached.sortMode != parsed) {
                        studioScreenCache.remove(k)
                    }
                }
            }
        }
        val combinedCatalogues = if (replaceAll) {
            uiPrefs.customPornhubCatalogues
        } else {
            val map = LinkedHashMap<String, CustomPornhubCatalogue>()
            (_customPornhubCatalogues.value + uiPrefs.customPornhubCatalogues).forEach { cat ->
                val key = cat.id.trim().lowercase()
                if (key.isNotEmpty() && !map.containsKey(key)) {
                    map[key] = cat
                }
            }
            map.values.toList()
        }.distinctBy { it.id.lowercase() }
        _customPornhubCatalogues.value = combinedCatalogues
        persistUiPreferencesToDisk()
        combinedCatalogues.forEach { cat ->
            if (!_customPornhubCatalogScenes.value.containsKey(cat.id)) {
                loadScenesForCustomPornhubCatalogue(cat, forceRefresh = false)
            }
        }
    }

    // High performance filtered & sorted scenes with debounced search (only filters local Vault on local-vault screens)
    @OptIn(kotlinx.coroutines.FlowPreview::class)
    val filteredLinks: StateFlow<List<LinkEntity>> = combine(
        combine(
            allLinks,
            searchQuery.debounce(100),
            allActors,
            allStudios,
            sortMode
        ) { links, query, actors, studios, sort ->
            Triple(links, query, Triple(actors, studios, sort))
        },
        screenState
    ) { packed, screen ->
        val links = packed.first
        val query = packed.second
        val (actors, studios, sort) = packed.third
        val shouldApplyLocalQuery = query.isNotBlank() && (
            screen is ScreenState.ActorScenes ||
                screen is ScreenState.StudioScenes
            )
        withContext(Dispatchers.Default) {
            val searchedLinks = if (shouldApplyLocalQuery) {
                val q = query.trim().lowercase()
                val matchingActorIds = HashSet<String>(actors.size)
                for (a in actors) {
                    if (a.name.lowercase().contains(q)) {
                        matchingActorIds.add(a.id)
                        a.stashDbId?.let { matchingActorIds.add(it) }
                        matchingActorIds.add(a.name.lowercase())
                    }
                }
                val matchingStudioIds = HashSet<String>(studios.size)
                for (s in studios) {
                    if (s.name.lowercase().contains(q)) {
                        matchingStudioIds.add(s.id)
                        s.stashDbId?.let { matchingStudioIds.add(it) }
                        matchingStudioIds.add(s.name.lowercase())
                    }
                }
                links.filter { link ->
                    link.title.lowercase().contains(q) ||
                    link.actorIds.any { it in matchingActorIds || it.lowercase() in matchingActorIds } ||
                    link.studioIds.any { it in matchingStudioIds || it.lowercase() in matchingStudioIds }
                }
            } else links

            when (sort) {
                SortMode.CARD_NEWEST, SortMode.NEWEST -> searchedLinks.sortedByDescending { it.assignedDate ?: it.createdAt }
                SortMode.CARD_OLDEST, SortMode.OLDEST -> searchedLinks.sortedBy { it.assignedDate ?: it.createdAt }
                SortMode.RECENTLY_ADDED -> searchedLinks.sortedByDescending { it.createdAt }
                SortMode.OLDEST_ADDED -> searchedLinks.sortedBy { it.createdAt }
                SortMode.TITLE_AZ -> searchedLinks.sortedBy { it.title.lowercase() }
                SortMode.TITLE_ZA -> searchedLinks.sortedByDescending { it.title.lowercase() }
            }
        }
    }.distinctUntilChanged()
    .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    fun filterAndSortScenes(
        links: List<LinkEntity>,
        query: String,
        actors: List<ActorEntity>,
        studios: List<StudioEntity>,
        sort: SortMode
    ): List<LinkEntity> {
        val searchedLinks = if (query.isNotBlank()) {
            val q = query.trim().lowercase()
            val matchingActorIds = HashSet<String>(actors.size * 3)
            for (a in actors) {
                if (a.name.lowercase().contains(q)) {
                    matchingActorIds.add(a.id)
                    a.stashDbId?.let { matchingActorIds.add(it) }
                    matchingActorIds.add(a.name.lowercase())
                }
            }
            val matchingStudioIds = HashSet<String>(studios.size * 3)
            for (s in studios) {
                if (s.name.lowercase().contains(q)) {
                    matchingStudioIds.add(s.id)
                    s.stashDbId?.let { matchingStudioIds.add(it) }
                    matchingStudioIds.add(s.name.lowercase())
                }
            }
            links.filter { link ->
                link.title.lowercase().contains(q) ||
                link.actorIds.any { it in matchingActorIds || it.lowercase() in matchingActorIds } ||
                link.studioIds.any { it in matchingStudioIds || it.lowercase() in matchingStudioIds }
            }
        } else links

        return when (sort) {
            SortMode.CARD_NEWEST, SortMode.NEWEST -> searchedLinks.sortedByDescending { it.assignedDate ?: it.createdAt }
            SortMode.CARD_OLDEST, SortMode.OLDEST -> searchedLinks.sortedBy { it.assignedDate ?: it.createdAt }
            SortMode.RECENTLY_ADDED -> searchedLinks.sortedByDescending { it.createdAt }
            SortMode.OLDEST_ADDED -> searchedLinks.sortedBy { it.createdAt }
            SortMode.TITLE_AZ -> searchedLinks.sortedBy { it.title.lowercase() }
            SortMode.TITLE_ZA -> searchedLinks.sortedByDescending { it.title.lowercase() }
        }
    }

    fun buildActorLookupMaps(actors: List<ActorEntity>): Pair<Map<String, String>, Map<String, ActorEntity>> {
        val nameMap = HashMap<String, String>(actors.size * 6)
        val entityMap = HashMap<String, ActorEntity>(actors.size * 6)
        for (actor in actors) {
            val lowerName = actor.name.trim().lowercase()
            val cleanLower = com.example.data.util.ActorPhotoFraming.cleanActorNameForLookup(actor.name).lowercase()
            nameMap[actor.id] = actor.name
            nameMap[actor.name] = actor.name
            if (lowerName.isNotEmpty()) {
                nameMap.putIfAbsent(lowerName, actor.name)
                entityMap.putIfAbsent(lowerName, actor)
            }
            if (cleanLower.isNotEmpty()) {
                nameMap.putIfAbsent(cleanLower, actor.name)
                entityMap.putIfAbsent(cleanLower, actor)
            }
            entityMap[actor.id] = actor
            entityMap[actor.name] = actor
            if (!actor.stashDbId.isNullOrBlank()) {
                val stashId = actor.stashDbId.trim()
                val stashIdLower = stashId.lowercase()
                nameMap[stashId] = actor.name
                entityMap[stashId] = actor
                nameMap.putIfAbsent(stashIdLower, actor.name)
                entityMap.putIfAbsent(stashIdLower, actor)
            }
        }
        return nameMap to entityMap
    }

    fun buildStudioLookupMap(studios: List<StudioEntity>): Map<String, String> {
        val map = HashMap<String, String>(studios.size * 4)
        for (studio in studios) {
            map[studio.id] = studio.name
            map[studio.name] = studio.name
            map[studio.name.trim().lowercase()] = studio.name
            if (!studio.stashDbId.isNullOrBlank()) {
                map[studio.stashDbId] = studio.name
            }
        }
        return map
    }

    private fun linkToSavedStashScene(
        link: LinkEntity,
        actorsMap: Map<String, ActorEntity>,
        studiosMap: Map<String, StudioEntity>
    ): StashScene {
        val sceneId = link.stashDbId?.trim()?.takeIf { it.isNotEmpty() } ?: link.id.trim()
        val perfs = link.actorIds.mapNotNull { aId ->
            actorsMap[aId]?.let { actor ->
                StashPerformer(
                    id = actor.stashDbId ?: actor.id,
                    name = actor.name,
                    imageUrl = actor.imageUrl.ifBlank { null },
                    isJavStash = actor.isJavStash
                )
            }
        }
        val firstStudio = link.studioIds.firstNotNullOfOrNull { studiosMap[it] }
        val isPornhubLegacy = firstStudio == null && link.stashDbId?.startsWith("ph_", ignoreCase = true) == true
        val resolvedStudioId = firstStudio?.stashDbId ?: firstStudio?.id ?: if (isPornhubLegacy) "pornhub" else null
        val resolvedStudioName = firstStudio?.name ?: if (isPornhubLegacy) "PornHub" else null
        val dateStr = link.assignedDate?.let {
            java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date(it))
        }
        val directUrls = link.urlHD?.trim()?.takeIf { it.startsWith("http", ignoreCase = true) }?.let { url ->
            listOf(com.example.network.StashSceneLink(url = url, type = if (isPornhubLegacy) "PornHub" else "Video"))
        } ?: emptyList()

        val baseScene = StashScene(
            id = sceneId,
            title = link.title,
            date = dateStr,
            studioId = resolvedStudioId,
            studioName = resolvedStudioName,
            studioLogo = firstStudio?.logoUrl ?: firstStudio?.imageUrl,
            coverUrl = link.coverImage.ifBlank { null },
            femalePerformers = perfs,
            allPerformers = perfs,
            sceneUrls = directUrls,
            isJavStash = !isPornhubLegacy && (
                firstStudio?.isJavStash == true ||
                    perfs.any { it.isJavStash } ||
                    link.aspectRatio.equals("JAV", ignoreCase = true)
                )
        )
        val strictJavCode = StashDbApiService.extractStrictJavCode(baseScene)
        val isJav = !StashDbApiService.isExplicitlyNonJavSource(baseScene) && (
            baseScene.isJavStash ||
                strictJavCode != null ||
                StashDbApiService.isKnownJavStudioName(resolvedStudioName)
            )
        return baseScene.copy(
            code = strictJavCode ?: baseScene.code,
            isJavStash = isJav
        )
    }

    // CRUD operations
    fun saveLink(link: LinkEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.insertLink(link)
            val actorsMap = repository.allActors.first().associateBy { it.id }
            val studiosMap = repository.allStudios.first().associateBy { it.id }
            val convertedScene = linkToSavedStashScene(link, actorsMap, studiosMap)
            val currentList = _savedCatalogScenes.value
            val targetKeys = setOfNotNull(
                link.id.trim().lowercase().takeIf { it.isNotEmpty() },
                link.stashDbId?.trim()?.lowercase()?.takeIf { it.isNotEmpty() },
                convertedScene.id.trim().lowercase().takeIf { it.isNotEmpty() }
            )
            val existingIdx = currentList.indexOfFirst { it.id.trim().lowercase() in targetKeys }
            val updatedList = if (existingIdx >= 0) {
                currentList.toMutableList().apply {
                    val prev = this[existingIdx]
                    val merged = convertedScene.copy(
                        rawTitle = prev.rawTitle,
                        code = convertedScene.code ?: prev.code,
                        details = prev.details,
                        studioId = convertedScene.studioId ?: prev.studioId,
                        studioName = convertedScene.studioName ?: prev.studioName,
                        studioLogo = convertedScene.studioLogo ?: prev.studioLogo,
                        parentStudioId = prev.parentStudioId,
                        parentStudioName = prev.parentStudioName,
                        femalePerformers = convertedScene.femalePerformers.ifEmpty { prev.femalePerformers },
                        allPerformers = convertedScene.allPerformers.ifEmpty { prev.allPerformers },
                        durationSeconds = prev.durationSeconds,
                        director = prev.director,
                        studioUrl = prev.studioUrl,
                        sceneUrls = convertedScene.sceneUrls.ifEmpty { prev.sceneUrls },
                        tagNames = prev.tagNames,
                        isJavStash = convertedScene.isJavStash || (prev.isJavStash && !StashDbApiService.isExplicitlyNonJavSource(convertedScene))
                    )
                    this[existingIdx] = merged
                }
            } else {
                listOf(convertedScene) + currentList
            }.distinctBy { it.id }
            _savedCatalogScenes.value = updatedList
            persistSavedCatalogScenes(updatedList)
            scheduleAutoCloudSync()
        }
    }

    fun deleteLink(id: String) {
        removeBookmark(id)
        val trimmedKey = id.trim().lowercase()
        val updatedSaved = _savedCatalogScenes.value.filterNot { it.id.trim().lowercase() == trimmedKey }
        if (updatedSaved.size != _savedCatalogScenes.value.size) {
            _savedCatalogScenes.value = updatedSaved
        }
        com.example.data.util.SceneSavePolicy.extractPornhubViewKey(id)?.let { phKey ->
            _recentlySavedPornhubIds.value = _recentlySavedPornhubIds.value - phKey
        }
        viewModelScope.launch(Dispatchers.IO) {
            persistSavedCatalogScenes(_savedCatalogScenes.value)
            val matchingLinks = repository.allLinks.first().filter {
                it.id.trim().equals(id.trim(), ignoreCase = true) ||
                    (!it.stashDbId.isNullOrBlank() && it.stashDbId.trim().equals(id.trim(), ignoreCase = true))
            }
            if (matchingLinks.isEmpty()) {
                repository.deleteLinkById(id)
            } else {
                matchingLinks.forEach { repository.deleteLinkById(it.id) }
            }
            scheduleAutoCloudSync()
        }
    }

    fun findSavedLinkForScene(
        scene: StashScene,
        links: List<LinkEntity> = allLinks.value
    ): LinkEntity? = com.example.data.util.SceneSavePolicy.findMatchingSavedLink(scene, links)

    fun getEmbeddedStreamsForScene(
        scene: StashScene,
        links: List<LinkEntity> = allLinks.value,
        sessionMap: Map<String, EmbeddedSceneStreams> = _sessionSceneStreams.value
    ): EmbeddedSceneStreams {
        val sessionEntry = sessionMap[scene.id.trim().lowercase()]
        val dbLink = findSavedLinkForScene(scene, links)
        return EmbeddedSceneStreams(
            magnetHD = sessionEntry?.magnetHD?.takeIf { it.isNotBlank() } ?: dbLink?.magnet.orEmpty(),
            magnet4K = sessionEntry?.magnet4K?.takeIf { it.isNotBlank() } ?: dbLink?.magnet4K.orEmpty(),
            urlHD = sessionEntry?.urlHD?.takeIf { it.isNotBlank() } ?: dbLink?.urlHD.orEmpty(),
            url4K = sessionEntry?.url4K?.takeIf { it.isNotBlank() } ?: dbLink?.url4K.orEmpty()
        )
    }

    fun attachStreamsForWatchOnly(
        scene: StashScene,
        streams: EmbeddedSceneStreams
    ) {
        val cleaned = EmbeddedSceneStreams(
            magnetHD = streams.magnetHD.trim(),
            magnet4K = streams.magnet4K.trim(),
            urlHD = streams.urlHD.trim(),
            url4K = streams.url4K.trim()
        )
        val sceneKey = scene.id.trim().lowercase()
        _sessionSceneStreams.value = _sessionSceneStreams.value.toMutableMap().apply {
            if (cleaned.hasAnyStream) {
                put(sceneKey, cleaned)
            } else {
                remove(sceneKey)
            }
        }
        // If this scene already exists in the local database, also keep its saved stream links updated
        val existingLink = findSavedLinkForScene(scene)
        if (existingLink != null) {
            viewModelScope.launch(Dispatchers.IO) {
                repository.insertLink(
                    existingLink.copy(
                        magnet = cleaned.magnetHD.ifEmpty { null },
                        magnet4K = cleaned.magnet4K.ifEmpty { null },
                        urlHD = cleaned.urlHD.ifEmpty { null },
                        url4K = cleaned.url4K.ifEmpty { null }
                    )
                )
                scheduleAutoCloudSync()
            }
        }
    }

    fun saveSceneWithEmbeddedStreams(
        scene: StashScene,
        streams: EmbeddedSceneStreams
    ) {
        val cleaned = EmbeddedSceneStreams(
            magnetHD = streams.magnetHD.trim(),
            magnet4K = streams.magnet4K.trim(),
            urlHD = streams.urlHD.trim(),
            url4K = streams.url4K.trim()
        )
        val sceneKey = scene.id.trim().lowercase()
        _sessionSceneStreams.value = _sessionSceneStreams.value.toMutableMap().apply {
            if (cleaned.hasAnyStream) {
                put(sceneKey, cleaned)
            } else {
                remove(sceneKey)
            }
        }

        val isJav = StashDbApiService.isJavScene(scene)
        val normalizedScene = if (isJav) {
            scene.copy(
                isJavStash = true,
                code = scene.code?.takeIf { it.isNotBlank() } ?: StashDbApiService.extractStrictJavCode(scene)
            )
        } else {
            scene
        }
        val currentSavedList = _savedCatalogScenes.value
        val updatedSaved = (
            listOf(normalizedScene) +
                currentSavedList.filterNot { it.id.trim().equals(scene.id.trim(), ignoreCase = true) }
            ).distinctBy { it.id }
        _savedCatalogScenes.value = updatedSaved

        viewModelScope.launch(Dispatchers.IO) {
            persistSavedCatalogScenes(updatedSaved)
            val allExistingActors = repository.allActors.first()
            val allExistingStudios = repository.allStudios.first()
            val allExistingLinks = repository.allLinks.first()

            val existingLink = findSavedLinkForScene(normalizedScene, allExistingLinks)
            val actorIds = mutableListOf<String>()
            val performersSource = if (normalizedScene.femalePerformers.isNotEmpty()) normalizedScene.femalePerformers else normalizedScene.allPerformers
            for (perf in performersSource) {
                val pName = perf.name.trim()
                if (pName.isBlank()) continue
                val existingActor = allExistingActors.find {
                    (perf.id.isNotBlank() && it.stashDbId == perf.id) ||
                        it.name.trim().equals(pName, ignoreCase = true)
                }
                if (existingActor != null) {
                    actorIds.add(existingActor.id)
                }
            }

            // Link only studios that are already saved by the user; do not auto-save studios on scene save
            val studioIds = mutableListOf<String>()
            val rawSName = normalizedScene.studioName?.trim().orEmpty()
            if (rawSName.isNotBlank()) {
                val existingStudio = allExistingStudios.find {
                    (!normalizedScene.studioId.isNullOrBlank() && it.stashDbId == normalizedScene.studioId) ||
                        it.name.trim().equals(rawSName, ignoreCase = true)
                }
                if (existingStudio != null) {
                    studioIds.add(existingStudio.id)
                }
            }

            val assignedDate = StashDbApiService.parseDateToMillis(normalizedScene.date) ?: System.currentTimeMillis()
            val linkToSave = if (existingLink != null) {
                existingLink.copy(
                    aspectRatio = if (isJav) "JAV" else existingLink.aspectRatio,
                    magnet = cleaned.magnetHD.ifEmpty { existingLink.magnet },
                    magnet4K = cleaned.magnet4K.ifEmpty { existingLink.magnet4K },
                    urlHD = cleaned.urlHD.ifEmpty { existingLink.urlHD },
                    url4K = cleaned.url4K.ifEmpty { existingLink.url4K }
                )
            } else {
                LinkEntity(
                    id = java.util.UUID.randomUUID().toString(),
                    stashDbId = normalizedScene.id,
                    title = normalizedScene.title,
                    coverImage = normalizedScene.coverUrl.orEmpty(),
                    aspectRatio = if (isJav) "JAV" else "16:9",
                    magnet = cleaned.magnetHD.ifEmpty { null },
                    magnet4K = cleaned.magnet4K.ifEmpty { null },
                    urlHD = cleaned.urlHD.ifEmpty { null },
                    url4K = cleaned.url4K.ifEmpty { null },
                    actorIds = actorIds.distinct(),
                    studioIds = studioIds.distinct(),
                    assignedDate = assignedDate
                )
            }
            repository.insertLink(linkToSave)
            scheduleAutoCloudSync()
        }
    }

    fun saveActor(actor: ActorEntity) {
        viewModelScope.launch {
            repository.insertActor(actor)
            loadScenesForSavedActor(actor)
            scheduleAutoCloudSync()
        }
    }

    fun deleteActorWithCascade(actorId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val allKnownActors = repository.allActors.first()
                val targetActor = allKnownActors.firstOrNull { it.id == actorId }
                val remainingActors = allKnownActors.filterNot { it.id == actorId }
                val targetKeys = mutableSetOf(actorId.trim().lowercase())
                targetActor?.let {
                    targetKeys.add(it.id.trim().lowercase())
                    it.stashDbId?.trim()?.takeIf { sid -> sid.isNotEmpty() }?.let { sid ->
                        targetKeys.add(sid.lowercase())
                    }
                    targetKeys.add(it.name.trim().lowercase())
                    _rawSavedActorCatalogs.value = _rawSavedActorCatalogs.value - it.name
                    _savedActorCatalogs.value = _savedActorCatalogs.value - it.name
                    repository.deleteBaselineByKey(actorBaselineKey(it.name))
                    repository.deletePendingUpcomingBySourceKey(actorBaselineKey(it.name))
                }

                val links = repository.allLinks.first()
                val currentSavedScenes = _savedCatalogScenes.value
                val savedByKey = currentSavedScenes.associateBy { it.id.trim().lowercase() }
                val deletedSceneKeys = mutableSetOf<String>()
                val linksToUpdate = mutableListOf<LinkEntity>()

                links.forEach { link ->
                    val linkSceneKey = (link.stashDbId?.trim()?.takeIf { it.isNotEmpty() } ?: link.id.trim()).lowercase()
                    val matchedSavedScene = savedByKey[linkSceneKey] ?: currentSavedScenes.firstOrNull {
                        com.example.data.util.SceneSavePolicy.doesLinkMatchCatalogScene(link, it)
                    }
                    val decision = com.example.data.util.SceneSavePolicy.evaluateActorCascadeForScene(
                        deletedActorKeysLower = targetKeys,
                        link = link,
                        savedScene = matchedSavedScene,
                        remainingSavedActors = remainingActors
                    )
                    if (decision.shouldDeleteScene) {
                        repository.deleteLinkById(link.id)
                        deletedSceneKeys.add(link.id.trim().lowercase())
                        link.stashDbId?.trim()?.takeIf { it.isNotEmpty() }?.let {
                            deletedSceneKeys.add(it.lowercase())
                        }
                        matchedSavedScene?.id?.trim()?.takeIf { it.isNotEmpty() }?.let {
                            deletedSceneKeys.add(it.lowercase())
                        }
                        com.example.data.util.SceneSavePolicy.extractPornhubViewKey(link.stashDbId)?.let { phKey ->
                            _recentlySavedPornhubIds.value = _recentlySavedPornhubIds.value - phKey
                        }
                    } else if (decision.updatedLinkActorIds != link.actorIds) {
                        linksToUpdate.add(link.copy(actorIds = decision.updatedLinkActorIds))
                    }
                }
                if (linksToUpdate.isNotEmpty()) {
                    repository.insertLinks(linksToUpdate)
                }

                // Also evaluate Saved catalog scenes that may not have a corresponding Room LinkEntity
                val updatedSavedScenes = currentSavedScenes.filterNot { saved ->
                    val sKey = saved.id.trim().lowercase()
                    if (sKey in deletedSceneKeys) {
                        com.example.data.util.SceneSavePolicy.extractPornhubViewKey(saved.id)?.let { phKey ->
                            _recentlySavedPornhubIds.value = _recentlySavedPornhubIds.value - phKey
                        }
                        true
                    } else {
                        val linkedRoom = links.firstOrNull {
                            com.example.data.util.SceneSavePolicy.doesLinkMatchCatalogScene(it, saved)
                        }
                        val decision = com.example.data.util.SceneSavePolicy.evaluateActorCascadeForScene(
                            deletedActorKeysLower = targetKeys,
                            link = linkedRoom,
                            savedScene = saved,
                            remainingSavedActors = remainingActors
                        )
                        if (decision.shouldDeleteScene) {
                            com.example.data.util.SceneSavePolicy.extractPornhubViewKey(saved.id)?.let { phKey ->
                                _recentlySavedPornhubIds.value = _recentlySavedPornhubIds.value - phKey
                            }
                            true
                        } else {
                            false
                        }
                    }
                }
                if (updatedSavedScenes.size != currentSavedScenes.size) {
                    _savedCatalogScenes.value = updatedSavedScenes
                    persistSavedCatalogScenes(updatedSavedScenes)
                }

                repository.deleteActorById(actorId)
                scheduleAutoCloudSync()
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                repository.deleteActorById(actorId)
            }
        }
    }

    fun saveStudio(studio: StudioEntity) {
        viewModelScope.launch {
            repository.insertStudio(studio)
            syncStudioCircleBgToSettings(studio.name, studio.logoBgColor)
            loadScenesForSavedStudio(studio)
            scheduleAutoCloudSync()
        }
    }

    fun setStudioCircleBgColor(studioName: String, bgColorHex: String?) {
        val cleanName = studioName.trim()
        if (cleanName.isBlank()) return
        val normalizedHex = bgColorHex?.trim()?.takeIf { it.isNotEmpty() }
        viewModelScope.launch(Dispatchers.IO) {
            syncStudioCircleBgToSettings(cleanName, normalizedHex)
            val normKey = com.example.data.local.entity.normalizeStudioConfigKey(cleanName)
            val matchingStudios = repository.allStudios.first().filter {
                com.example.data.local.entity.normalizeStudioConfigKey(it.name) == normKey ||
                    it.name.trim().equals(cleanName, ignoreCase = true)
            }
            matchingStudios.forEach { saved ->
                if (saved.logoBgColor != normalizedHex) {
                    repository.insertStudio(saved.copy(logoBgColor = normalizedHex))
                }
            }
            scheduleAutoCloudSync()
        }
    }

    private suspend fun syncStudioCircleBgToSettings(studioName: String, bgColorHex: String?) {
        val studioKey = com.example.data.local.entity.normalizeStudioConfigKey(studioName)
        if (studioKey.isEmpty()) return
        val current = repository.getSettingsOnce() ?: settings.value
        val updatedMap = com.example.data.local.entity.parseStudioLogoConfigs(current.studioLogoConfigsJson).toMutableMap()
        val existing = updatedMap[studioKey] ?: com.example.data.local.entity.StudioLogoConfig()
        val next = existing.copy(circleBgColorHex = bgColorHex?.trim()?.takeIf { it.isNotEmpty() })
        if (next.isDefault()) {
            updatedMap.remove(studioKey)
        } else {
            updatedMap[studioKey] = next
        }
        val nextJson = com.example.data.local.entity.serializeStudioLogoConfigs(updatedMap)
        if (nextJson != current.studioLogoConfigsJson) {
            repository.updateSettings(current.copy(studioLogoConfigsJson = nextJson))
        }
    }

    fun deleteStudioWithCascade(studioId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val allKnownStudios = repository.allStudios.first()
                val targetStudio = allKnownStudios.firstOrNull { it.id == studioId }
                val targetKeys = mutableSetOf(studioId.trim().lowercase())
                targetStudio?.let {
                    targetKeys.add(it.id.trim().lowercase())
                    it.stashDbId?.trim()?.takeIf { sid -> sid.isNotEmpty() }?.let { sid ->
                        targetKeys.add(sid.lowercase())
                    }
                    targetKeys.add(it.name.trim().lowercase())
                    _rawSavedStudioCatalogs.value = _rawSavedStudioCatalogs.value - it.name
                    _savedStudioCatalogs.value = _savedStudioCatalogs.value - it.name
                    repository.deleteBaselineByKey(studioBaselineKey(it.name))
                    repository.deletePendingUpcomingBySourceKey(studioBaselineKey(it.name))
                }

                val links = repository.allLinks.first()
                val currentSavedScenes = _savedCatalogScenes.value
                val savedByKey = currentSavedScenes.associateBy { it.id.trim().lowercase() }
                val deletedSceneKeys = mutableSetOf<String>()

                links.forEach { link ->
                    val linkSceneKey = (link.stashDbId?.trim()?.takeIf { it.isNotEmpty() } ?: link.id.trim()).lowercase()
                    val matchedSaved = savedByKey[linkSceneKey] ?: currentSavedScenes.firstOrNull {
                        com.example.data.util.SceneSavePolicy.doesLinkMatchCatalogScene(link, it)
                    }
                    val linkStudioMatches = link.studioIds.any { it.trim().lowercase() in targetKeys }
                    val savedStudioMatches = matchedSaved != null &&
                        com.example.data.util.SceneSavePolicy.doesStudioMatchKeys(
                            studioId = matchedSaved.studioId,
                            studioName = matchedSaved.studioName,
                            targetKeysLower = targetKeys
                        )
                    if (linkStudioMatches || savedStudioMatches) {
                        repository.deleteLinkById(link.id)
                        deletedSceneKeys.add(link.id.trim().lowercase())
                        link.stashDbId?.trim()?.takeIf { it.isNotEmpty() }?.let { deletedSceneKeys.add(it.lowercase()) }
                        matchedSaved?.id?.trim()?.takeIf { it.isNotEmpty() }?.let { deletedSceneKeys.add(it.lowercase()) }
                        com.example.data.util.SceneSavePolicy.extractPornhubViewKey(link.stashDbId)?.let { phKey ->
                            _recentlySavedPornhubIds.value = _recentlySavedPornhubIds.value - phKey
                        }
                    }
                }

                val updatedSavedScenes = currentSavedScenes.filterNot { saved ->
                    val sKey = saved.id.trim().lowercase()
                    val shouldDelete = (sKey in deletedSceneKeys) ||
                        com.example.data.util.SceneSavePolicy.doesStudioMatchKeys(
                            studioId = saved.studioId,
                            studioName = saved.studioName,
                            targetKeysLower = targetKeys
                        )
                    if (shouldDelete) {
                        com.example.data.util.SceneSavePolicy.extractPornhubViewKey(saved.id)?.let { phKey ->
                            _recentlySavedPornhubIds.value = _recentlySavedPornhubIds.value - phKey
                        }
                    }
                    shouldDelete
                }
                if (updatedSavedScenes.size != currentSavedScenes.size) {
                    _savedCatalogScenes.value = updatedSavedScenes
                    persistSavedCatalogScenes(updatedSavedScenes)
                }

                repository.deleteStudioById(studioId)
                scheduleAutoCloudSync()
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                repository.deleteStudioById(studioId)
            }
        }
    }

    fun updateSettings(newSettings: SettingsEntity) {
        val prev = settings.value
        if (prev.realDebridApiKey != newSettings.realDebridApiKey ||
            prev.torboxApiKey != newSettings.torboxApiKey ||
            prev.debridOrder != newSettings.debridOrder
        ) {
            com.example.network.debrid.DebridManager.clearAllCaches()
        }
        viewModelScope.launch { repository.updateSettings(newSettings) }
        scheduleAutoCloudSync()
        val studioFilterChanged = prev.enableStudioFilter != newSettings.enableStudioFilter ||
            prev.blockedStudioNames != newSettings.blockedStudioNames ||
            prev.blockedStudioIds != newSettings.blockedStudioIds
        val releaseFilterChanged = prev.hideUpcomingJavScenes != newSettings.hideUpcomingJavScenes
        if (prev.blockMalePerformers != newSettings.blockMalePerformers || studioFilterChanged || releaseFilterChanged) {
            refreshHomeCatalogFilter(newSettings)
            refreshHomeSearchFilter(newSettings)
            refreshActorScreenCaches(newSettings)
            refreshStudioScreenCaches(newSettings)
            if (studioFilterChanged && newSettings.enableStudioFilter) {
                pruneBlockedStudioScreensFromBackStack(newSettings)
            }
            lastCompletedHomeSearchSignature = ""
            if (prev.blockMalePerformers != newSettings.blockMalePerformers && !newSettings.blockMalePerformers) {
                val activeHomeQuery = _homeSearchExecutedQuery.value.trim()
                if (activeHomeQuery.isNotEmpty()) {
                    searchHomeStashDb(activeHomeQuery, forceRefresh = true)
                }
            }
        }
    }

    private var githubDevicePollJob: Job? = null
    private var autoCloudSyncJob: Job? = null
    private val supabaseSyncMutex = Mutex()

    private fun githubPrefs() =
        getApplication<Application>().getSharedPreferences("github_sync_prefs", Context.MODE_PRIVATE)

    private fun supabasePrefs() =
        getApplication<Application>().getSharedPreferences("supabase_sync_prefs", Context.MODE_PRIVATE)

    private suspend fun awaitAllLocalDataReady() {
        withTimeoutOrNull(4000L) {
            initialSeedReadySignal.await()
            savedCatalogHydratedSignal.await()
            historyHydratedSignal.await()
            chaturbateHydratedSignal.await()
            onlyhavenCreatorsHydratedSignal.await()
            onlyhavenPostsHydratedSignal.await()
        }
    }

    private fun hydrateSupabaseSyncPrefsSynchronously(): Boolean {
        return try {
            val p = supabasePrefs()
            val projectUrl = p.getString("sb_project_url", com.example.network.SupabaseSyncService.DEFAULT_PROJECT_URL)
                ?.takeIf { it.isNotBlank() } ?: com.example.network.SupabaseSyncService.DEFAULT_PROJECT_URL
            val publishableKey = p.getString("sb_publishable_key", com.example.network.SupabaseSyncService.DEFAULT_PUBLISHABLE_KEY)
                ?.takeIf { it.isNotBlank() } ?: com.example.network.SupabaseSyncService.DEFAULT_PUBLISHABLE_KEY
            val accessToken = p.getString("sb_access_token", "").orEmpty()
            val refreshToken = p.getString("sb_refresh_token", "").orEmpty()
            val userId = p.getString("sb_user_id", "").orEmpty()
            val email = p.getString("sb_email", "").orEmpty()
            val username = p.getString("sb_username", "").orEmpty()
            val avatarUrl = p.getString("sb_avatar_url", "").orEmpty()
            val avatarPosX = p.getFloat("sb_avatar_pos_x", 50f).coerceIn(0f, 100f)
            val avatarPosY = p.getFloat("sb_avatar_pos_y", 50f).coerceIn(0f, 100f)
            val avatarZoom = p.getFloat("sb_avatar_zoom", 1.0f).coerceIn(1.0f, 3.0f)
            val autoSync = p.getBoolean("sb_auto_sync", true)
            val lastSyncAt = p.getLong("sb_last_sync_at", 0L)
            val uploadedCompressed = p.getInt("sb_uploaded_compressed_bytes", 0)
            val uploadedRaw = p.getInt("sb_uploaded_raw_bytes", 0)
            val lastHash = p.getString("sb_last_hash", "").orEmpty()
            val cloudItemsCount = p.getInt("sb_cloud_items_count", 0)
            val hydratedUserId = p.getString("sb_hydrated_user_id", "").orEmpty()
            val syncBlocked = p.getBoolean("sb_sync_blocked", false)
            val awaitingConfirm = p.getBoolean("sb_awaiting_confirm", false)
            val pendingEmail = p.getString("sb_pending_email", "").orEmpty()
            val hasPendingPwd = p.getString("sb_pending_pwd", "").orEmpty().isNotBlank()
            val storageBackend = p.getString("sb_storage_backend", "user_vault_sync").orEmpty().ifBlank { "user_vault_sync" }

            val isAuth = (accessToken.isNotBlank() || refreshToken.isNotBlank()) && userId.isNotBlank()
            val isHydrated = isAuth && hydratedUserId.isNotBlank() && hydratedUserId == userId
            val snapshots = VaultSnapshotStore.loadForUser(getApplication(), if (isAuth) userId else "")
            _supabaseSyncState.update {
                it.copy(
                    isAuthenticated = isAuth,
                    email = if (isAuth) email else "",
                    username = if (isAuth) username else "",
                    userId = if (isAuth) userId else "",
                    avatarUrl = if (isAuth) avatarUrl else "",
                    avatarPosX = if (isAuth) avatarPosX else 50f,
                    avatarPosY = if (isAuth) avatarPosY else 50f,
                    avatarZoom = if (isAuth) avatarZoom else 1.0f,
                    awaitingEmailConfirmation = !isAuth && awaitingConfirm,
                    pendingConfirmationEmail = if (!isAuth) pendingEmail else "",
                    hasPendingConfirmationPassword = !isAuth && awaitingConfirm && hasPendingPwd,
                    autoSyncEnabled = autoSync,
                    lastSyncAt = if (isAuth) lastSyncAt else 0L,
                    uploadedCompressedBytes = if (isAuth) uploadedCompressed else 0,
                    uploadedRawBytes = if (isAuth) uploadedRaw else 0,
                    lastPayloadHash = if (isAuth) lastHash else "",
                    cloudItemsCount = if (isAuth) cloudItemsCount else 0,
                    isCloudHydrated = isHydrated,
                    isSyncBlockedByProtection = isAuth && (syncBlocked || !isHydrated),
                    availableSnapshots = snapshots,
                    storageBackend = storageBackend,
                    projectUrl = projectUrl,
                    publishableKey = publishableKey
                )
            }
            isAuth
        } catch (_: Exception) {
            false
        }
    }

    private fun loadSupabaseSyncPrefs() {
        val isAuth = hydrateSupabaseSyncPrefsSynchronously()
        viewModelScope.launch(Dispatchers.IO) {
            try {
                awaitAllLocalDataReady()
                refreshBackupSizeEstimate()

                if (isAuth) {
                    verifyCloudAndAutoRestoreIfNeeded(reason = "STARTUP")
                }
            } catch (_: Exception) {
            }
        }
    }

    private suspend fun getValidSupabaseAccessToken(): String? {
        val p = supabasePrefs()
        val currentAccess = p.getString("sb_access_token", "").orEmpty()
        val currentRefresh = p.getString("sb_refresh_token", "").orEmpty()
        val expiresAt = p.getLong("sb_expires_at", 0L)
        val projectUrl = _supabaseSyncState.value.projectUrl
        val pubKey = _supabaseSyncState.value.publishableKey

        if (currentAccess.isBlank() && currentRefresh.isBlank()) return null
        val nowSec = System.currentTimeMillis() / 1000L
        val needsRefresh = currentAccess.isBlank() || (expiresAt in 1L..(nowSec + 90L))
        if (needsRefresh && currentRefresh.isNotBlank()) {
            val refreshed = com.example.network.SupabaseSyncService.refreshSession(
                projectUrl = projectUrl,
                apiKey = pubKey,
                refreshToken = currentRefresh
            )
            if (refreshed.isSuccess) {
                val s = refreshed.getOrThrow()
                saveSupabaseSessionToPrefs(s, preserveAvatarIfBlank = true)
                return s.accessToken
            }
        }
        return currentAccess.takeIf { it.isNotBlank() }
    }

    private fun saveSupabaseSessionToPrefs(
        session: com.example.network.SupabaseSession,
        preserveAvatarIfBlank: Boolean = false
    ) {
        val p = supabasePrefs()
        val nowSec = System.currentTimeMillis() / 1000L
        val exp = if (session.expiresAtEpochSec > 0L) session.expiresAtEpochSec else (nowSec + 3600L)
        val resolvedUserId = session.userId.ifBlank { p.getString("sb_user_id", "").orEmpty() }
        val resolvedEmail = session.email.ifBlank { p.getString("sb_email", "").orEmpty() }
        val resolvedRefresh = session.refreshToken.ifBlank { p.getString("sb_refresh_token", "").orEmpty() }
        p.edit()
            .putString("sb_access_token", session.accessToken)
            .putString("sb_refresh_token", resolvedRefresh)
            .putString("sb_user_id", resolvedUserId)
            .putString("sb_email", resolvedEmail)
            .apply {
                if (session.username.isNotBlank() || !preserveAvatarIfBlank) {
                    val resolvedUsername = session.username.ifBlank { p.getString("sb_username", "").orEmpty() }
                    putString("sb_username", resolvedUsername)
                }
                if (session.avatarUrl.isNotBlank() || !preserveAvatarIfBlank) {
                    putString("sb_avatar_url", session.avatarUrl)
                    putFloat("sb_avatar_pos_x", session.avatarPosX.coerceIn(0f, 100f))
                    putFloat("sb_avatar_pos_y", session.avatarPosY.coerceIn(0f, 100f))
                    putFloat("sb_avatar_zoom", session.avatarZoom.coerceIn(1.0f, 3.0f))
                }
            }
            .putLong("sb_expires_at", exp)
            .putBoolean("sb_awaiting_confirm", false)
            .remove("sb_pending_pwd")
            .apply()
    }

    private suspend fun captureCurrentLocalDecodedData(): com.example.util.DecodedBackupData = withContext(Dispatchers.IO) {
        val links = repository.allLinks.first()
        val actors = repository.allActors.first()
        val studios = repository.allStudios.first()
        val bookmarks = bookmarkedIds.value
        val savedScenes = _savedCatalogScenes.value
        val savedLive = _savedChaturbateModels.value
        val watchedHistory = _historyScenes.value
        val savedCreators = _savedOnlyhavenCreators.value
        val savedPosts = _savedOnlyhavenPosts.value
        val currentSett = repository.settings.first() ?: settings.value
        com.example.util.DecodedBackupData(
            links = links,
            actors = actors,
            studios = studios,
            bookmarkedIds = bookmarks,
            savedCatalogScenes = savedScenes,
            savedChaturbateModels = savedLive,
            historyScenes = watchedHistory,
            savedOnlyhavenCreators = savedCreators,
            savedOnlyhavenPosts = savedPosts,
            settings = currentSett,
            uiPrefs = captureCurrentUiPreferences()
        )
    }

    private suspend fun computeLocalRealUserItemsCount(): Int = withContext(Dispatchers.IO) {
        val links = repository.allLinks.first()
        val actors = repository.allActors.first()
        val studios = repository.allStudios.first()
        CloudSyncSafetyEngine.computeRealUserItemsCount(
            links = links,
            actors = actors,
            studios = studios,
            bookmarkedIds = bookmarkedIds.value,
            savedCatalogScenes = _savedCatalogScenes.value,
            savedChaturbateModels = _savedChaturbateModels.value,
            historyScenes = _historyScenes.value,
            savedOnlyhavenCreators = _savedOnlyhavenCreators.value,
            savedOnlyhavenPosts = _savedOnlyhavenPosts.value,
            customPornhubCataloguesCount = _customPornhubCatalogues.value.size
        )
    }

    private suspend fun saveLocalSafetySnapshot(
        reason: String,
        source: String = "LOCAL",
        encodedOverride: com.example.util.BackupEncodingResult? = null,
        createdAtMs: Long = System.currentTimeMillis()
    ) = withContext(Dispatchers.IO) {
        val encoded = encodedOverride ?: buildCompressedBackup()
        val uid = _supabaseSyncState.value.userId
        val updated = VaultSnapshotStore.saveSnapshot(
            context = getApplication(),
            userId = uid,
            reason = reason,
            source = source,
            payload = encoded.payload,
            payloadHash = encoded.payloadHash,
            compressedBytes = encoded.compressedBytes,
            itemsCount = encoded.totalItemsCount,
            linksCount = encoded.linksCount,
            actorsCount = encoded.actorsCount,
            studiosCount = encoded.studiosCount,
            savedScenesCount = encoded.savedScenesCount,
            historyCount = encoded.historyScenesCount,
            createdAtMs = createdAtMs
        )
        _supabaseSyncState.update { it.copy(availableSnapshots = updated) }
    }

    private suspend fun applyDecodedVaultData(
        merged: com.example.util.DecodedBackupData,
        replaceAll: Boolean
    ) = withContext(Dispatchers.IO) {
        if (replaceAll) {
            repository.deleteAllLinks()
            repository.deleteAllActors()
            repository.deleteAllStudios()
            bookmarkedIds.value = emptySet()
            persistBookmarkedIds(emptySet())
            _savedCatalogScenes.value = emptyList()
            persistSavedCatalogScenes(emptyList())
            _savedChaturbateModels.value = emptyList()
            _savedChaturbateUsernames.value = emptySet()
            persistSavedChaturbateModels(emptyList())
            _historyScenes.value = emptyList()
            persistHistoryScenes(emptyList())
        }

        if (merged.actors.isNotEmpty()) {
            repository.insertActors(merged.actors)
        }
        if (merged.studios.isNotEmpty()) {
            repository.insertStudios(merged.studios)
        }
        if (merged.links.isNotEmpty()) {
            repository.insertLinks(merged.links)
        }
        if (merged.bookmarkedIds.isNotEmpty() || replaceAll) {
            bookmarkedIds.value = merged.bookmarkedIds
            persistBookmarkedIds(merged.bookmarkedIds)
        }
        if (merged.savedCatalogScenes.isNotEmpty() || replaceAll) {
            val sortedDistinct = merged.savedCatalogScenes.distinctBy { it.id }
            _savedCatalogScenes.value = sortedDistinct
            persistSavedCatalogScenes(sortedDistinct)
        }
        if (merged.savedChaturbateModels.isNotEmpty() || replaceAll) {
            val distinctLive = merged.savedChaturbateModels.distinctBy { it.username.lowercase() }
            _savedChaturbateModels.value = distinctLive
            _savedChaturbateUsernames.value = distinctLive.map { it.username.lowercase() }.toSet()
            persistSavedChaturbateModels(distinctLive)
        }
        if (merged.historyScenes.isNotEmpty() || replaceAll) {
            val distinctHistory = merged.historyScenes
                .distinctBy { it.id.lowercase() }
                .take(MAX_WATCH_HISTORY_SCENES)
            _historyScenes.value = distinctHistory
            persistHistoryScenes(distinctHistory)
        }
        if (replaceAll) {
            _savedOnlyhavenCreators.value = emptyList()
            _savedCreatorKeys.value = emptySet()
            persistSavedOnlyhavenCreators(emptyList())
            _savedOnlyhavenPosts.value = emptyList()
            _savedPostKeys.value = emptySet()
            persistSavedOnlyhavenPosts(emptyList())
        }
        if (merged.savedOnlyhavenCreators.isNotEmpty() || replaceAll) {
            val distinctCreators = merged.savedOnlyhavenCreators.distinctBy { "${it.service.lowercase()}_${it.id.lowercase()}" }
            _savedOnlyhavenCreators.value = distinctCreators
            _savedCreatorKeys.value = distinctCreators.map { "${it.service}_${it.id}" }.toSet()
            persistSavedOnlyhavenCreators(distinctCreators)
        }
        if (merged.savedOnlyhavenPosts.isNotEmpty() || replaceAll) {
            val distinctPosts = merged.savedOnlyhavenPosts.distinctBy { post ->
                val s = post.creatorService.lowercase()
                val pid = post.mediaItem.postId.ifEmpty { post.mediaItem.id }.lowercase()
                if (s.isNotEmpty()) "${s}_$pid" else pid.ifEmpty { post.id.lowercase() }
            }
            _savedOnlyhavenPosts.value = distinctPosts
            _savedPostKeys.value = distinctPosts.flatMap { post ->
                val s = post.creatorService
                val pid = post.mediaItem.postId.ifEmpty { post.mediaItem.id }
                val id = post.mediaItem.id
                listOfNotNull(
                    if (s.isNotEmpty()) "${s}_$pid" else null,
                    pid,
                    id,
                    if (s.isNotEmpty()) "${s}_$id" else null,
                    post.id
                )
            }.toSet()
            persistSavedOnlyhavenPosts(distinctPosts)
        }
        merged.uiPrefs?.let { restoredUi ->
            applyRestoredUiPreferences(restoredUi, replaceAll = replaceAll)
        }
        merged.settings?.let { finalSett ->
            val currentSett = repository.settings.first() ?: settings.value
            val preservedSett = finalSett.copy(
                id = 1,
                isPasscodeEnabled = currentSett.isPasscodeEnabled,
                passcodeHash = currentSett.passcodeHash,
                realDebridApiKey = finalSett.realDebridApiKey.ifBlank { currentSett.realDebridApiKey },
                torboxApiKey = finalSett.torboxApiKey.ifBlank { currentSett.torboxApiKey },
                stashDbApiKey = finalSett.stashDbApiKey.ifBlank { currentSett.stashDbApiKey },
                javstashApiKey = finalSett.javstashApiKey.ifBlank { currentSett.javstashApiKey },
                geminiApiKey = finalSett.geminiApiKey.ifBlank { currentSett.geminiApiKey },
                defaultKeysSeeded = true
            )
            repository.updateSettings(preservedSett)
        }
    }

    private suspend fun smartMergeRemoteBackupIntoLocal(
        remoteData: com.example.util.DecodedBackupData,
        preferCloudSettingsWhenLocalUnchanged: Boolean
    ): com.example.data.util.MergedVaultResult = withContext(Dispatchers.IO) {
        val localData = captureCurrentLocalDecodedData()
        val mergeResult = CloudSyncSafetyEngine.smartMergeBackup(
            local = localData,
            remote = remoteData,
            preferCloudSettingsWhenLocalUnchanged = preferCloudSettingsWhenLocalUnchanged,
            maxHistoryCount = MAX_WATCH_HISTORY_SCENES
        )
        applyDecodedVaultData(mergeResult.mergedData, replaceAll = false)
        mergeResult
    }

    private suspend fun verifyCloudAndAutoRestoreIfNeeded(reason: String) {
        awaitAllLocalDataReady()
        supabaseSyncMutex.withLock {
            val state = _supabaseSyncState.value
            if (!state.isAuthenticated || state.userId.isBlank()) return@withLock

            var activeToken = getValidSupabaseAccessToken()
            if (activeToken.isNullOrBlank()) {
                _supabaseSyncState.update {
                    it.copy(
                        isCloudHydrated = false,
                        isSyncBlockedByProtection = true,
                        protectionBannerMessage = "Auto Sync paused: session needs refresh before syncing."
                    )
                }
                return@withLock
            }

            var activeUserId = state.userId
            var metaRes = com.example.network.SupabaseSyncService.fetchCloudVaultMeta(
                projectUrl = state.projectUrl,
                apiKey = state.publishableKey,
                accessToken = activeToken,
                userId = activeUserId
            )
            if (metaRes.isFailure) {
                val refreshTok = supabasePrefs().getString("sb_refresh_token", "").orEmpty()
                if (refreshTok.isNotBlank()) {
                    val refreshed = com.example.network.SupabaseSyncService.refreshSession(
                        projectUrl = state.projectUrl,
                        apiKey = state.publishableKey,
                        refreshToken = refreshTok
                    )
                    if (refreshed.isSuccess) {
                        val newSession = refreshed.getOrThrow()
                        saveSupabaseSessionToPrefs(newSession, preserveAvatarIfBlank = true)
                        activeToken = newSession.accessToken
                        activeUserId = newSession.userId.ifBlank { activeUserId }
                        metaRes = com.example.network.SupabaseSyncService.fetchCloudVaultMeta(
                            projectUrl = state.projectUrl,
                            apiKey = state.publishableKey,
                            accessToken = activeToken,
                            userId = activeUserId
                        )
                    }
                }
            }

            val profileRes = com.example.network.SupabaseSyncService.fetchUserProfile(
                projectUrl = state.projectUrl,
                apiKey = state.publishableKey,
                accessToken = activeToken
            )
            if (profileRes.isSuccess) {
                val cloudProfile = profileRes.getOrNull() ?: com.example.network.SupabaseUserProfile()
                val resolvedUsername = cloudProfile.username.ifBlank { _supabaseSyncState.value.username }
                val resolvedAvatarUrl = cloudProfile.avatarUrl.ifBlank { _supabaseSyncState.value.avatarUrl }
                supabasePrefs().edit()
                    .putString("sb_username", resolvedUsername)
                    .putString("sb_avatar_url", resolvedAvatarUrl)
                    .putFloat("sb_avatar_pos_x", cloudProfile.avatarPosX)
                    .putFloat("sb_avatar_pos_y", cloudProfile.avatarPosY)
                    .putFloat("sb_avatar_zoom", cloudProfile.avatarZoom)
                    .apply()
                _supabaseSyncState.update {
                    it.copy(
                        username = resolvedUsername,
                        avatarUrl = resolvedAvatarUrl,
                        avatarPosX = cloudProfile.avatarPosX,
                        avatarPosY = cloudProfile.avatarPosY,
                        avatarZoom = cloudProfile.avatarZoom
                    )
                }
            }

            // Refresh rolling cloud snapshots list
            val cloudSnapshotsRes = com.example.network.SupabaseSyncService.fetchCloudSnapshots(
                projectUrl = state.projectUrl,
                apiKey = state.publishableKey,
                accessToken = activeToken
            )
            if (cloudSnapshotsRes.isSuccess) {
                val mergedSnapshots = VaultSnapshotStore.mergeRemoteSnapshots(
                    context = getApplication(),
                    userId = activeUserId,
                    remoteSnapshots = cloudSnapshotsRes.getOrDefault(emptyList())
                )
                _supabaseSyncState.update { it.copy(availableSnapshots = mergedSnapshots) }
            }

            if (metaRes.isFailure) {
                // Critical protection: never unlock Auto Sync when cloud state could not be verified!
                val errMsg = metaRes.exceptionOrNull()?.message ?: "Network error"
                supabasePrefs().edit().putBoolean("sb_sync_blocked", true).apply()
                _supabaseSyncState.update {
                    it.copy(
                        isCloudHydrated = false,
                        isSyncBlockedByProtection = true,
                        protectionBannerMessage = "Auto Sync paused: could not verify cloud backup ($errMsg).",
                        statusMessage = if (reason == "STARTUP") it.statusMessage else "Auto Sync paused to protect your cloud data: $errMsg",
                        isError = reason != "STARTUP"
                    )
                }
                return@withLock
            }

            val meta = metaRes.getOrNull()
            if (meta == null || meta.compressedBytes <= 0) {
                // Account genuinely has no backup uploaded yet -> safe to unlock Auto Sync
                supabasePrefs().edit()
                    .putString("sb_hydrated_user_id", activeUserId)
                    .putBoolean("sb_sync_blocked", false)
                    .putInt("sb_cloud_items_count", 0)
                    .remove("sb_uploaded_compressed_bytes")
                    .remove("sb_uploaded_raw_bytes")
                    .remove("sb_last_hash")
                    .remove("sb_last_sync_at")
                    .apply()
                _supabaseSyncState.update {
                    it.copy(
                        uploadedCompressedBytes = 0,
                        uploadedRawBytes = 0,
                        cloudItemsCount = 0,
                        lastSyncAt = 0L,
                        lastPayloadHash = "",
                        isCloudHydrated = true,
                        isSyncBlockedByProtection = false,
                        protectionBannerMessage = null
                    )
                }
                return@withLock
            }

            val syncedAt = if (meta.updatedAtEpochMs > 0L) meta.updatedAtEpochMs else _supabaseSyncState.value.lastSyncAt
            supabasePrefs().edit()
                .putInt("sb_uploaded_compressed_bytes", meta.compressedBytes)
                .putInt("sb_uploaded_raw_bytes", meta.rawBytes)
                .putInt("sb_cloud_items_count", meta.itemsCount)
                .putString("sb_storage_backend", meta.storageBackend)
                .apply { if (syncedAt > 0L) putLong("sb_last_sync_at", syncedAt) }
                .apply()
            _supabaseSyncState.update {
                it.copy(
                    uploadedCompressedBytes = meta.compressedBytes,
                    uploadedRawBytes = meta.rawBytes,
                    cloudItemsCount = meta.itemsCount,
                    lastSyncAt = syncedAt,
                    storageBackend = meta.storageBackend
                )
            }

            val localEncoded = buildCompressedBackup()
            val localRealItems = computeLocalRealUserItemsCount()
            val prevHydratedUid = supabasePrefs().getString("sb_hydrated_user_id", "").orEmpty()
            val prevKnownHash = supabasePrefs().getString("sb_last_hash", "").orEmpty()

            if (meta.payloadHash.isNotBlank() && meta.payloadHash == localEncoded.payloadHash) {
                // Device matches cloud bit-for-bit -> unlock immediately
                supabasePrefs().edit()
                    .putString("sb_hydrated_user_id", activeUserId)
                    .putBoolean("sb_sync_blocked", false)
                    .putString("sb_last_hash", meta.payloadHash)
                    .apply()
                _supabaseSyncState.update {
                    it.copy(
                        lastPayloadHash = meta.payloadHash,
                        isCloudHydrated = true,
                        isSyncBlockedByProtection = false,
                        protectionBannerMessage = null,
                        localRealItemsCount = localRealItems
                    )
                }
                return@withLock
            }

            val shouldAutoRestoreAndMerge = (prevHydratedUid != activeUserId) ||
                reason == "SIGN_IN" ||
                reason == "RETRY" ||
                (prevKnownHash.isNotBlank() && meta.payloadHash.isNotBlank() && meta.payloadHash != prevKnownHash) ||
                localRealItems == 0

            if (!shouldAutoRestoreAndMerge) {
                supabasePrefs().edit()
                    .putString("sb_hydrated_user_id", activeUserId)
                    .putBoolean("sb_sync_blocked", false)
                    .apply()
                _supabaseSyncState.update {
                    it.copy(
                        lastPayloadHash = meta.payloadHash,
                        isCloudHydrated = true,
                        isSyncBlockedByProtection = false,
                        protectionBannerMessage = null,
                        localRealItemsCount = localRealItems
                    )
                }
                return@withLock
            }

            // Automatically restore & smart-merge cloud backup BEFORE allowing any Auto Sync upload!
            _supabaseSyncState.update {
                it.copy(
                    isRestoring = true,
                    statusMessage = "Restoring & merging your cloud backup...",
                    isError = false
                )
            }

            if (localRealItems > 0) {
                saveLocalSafetySnapshot(
                    reason = VaultSnapshotReason.BEFORE_RESTORE,
                    source = "LOCAL",
                    encodedOverride = localEncoded
                )
            }

            val downloadRes = com.example.network.SupabaseSyncService.downloadVaultBackup(
                projectUrl = state.projectUrl,
                apiKey = state.publishableKey,
                accessToken = activeToken,
                userId = activeUserId
            )

            if (downloadRes.isFailure) {
                val dlErr = downloadRes.exceptionOrNull()?.message ?: "Download failed"
                supabasePrefs().edit().putBoolean("sb_sync_blocked", true).apply()
                _supabaseSyncState.update {
                    it.copy(
                        isRestoring = false,
                        isCloudHydrated = false,
                        isSyncBlockedByProtection = true,
                        protectionBannerMessage = "Auto Sync paused until cloud restore succeeds.",
                        statusMessage = "Could not auto-restore cloud backup: $dlErr",
                        isError = true
                    )
                }
                return@withLock
            }

            val downloaded = downloadRes.getOrThrow()
            val decodedRes = com.example.util.CloudBackupCodec.decode(downloaded.payload)
            if (decodedRes.isFailure) {
                supabasePrefs().edit().putBoolean("sb_sync_blocked", true).apply()
                _supabaseSyncState.update {
                    it.copy(
                        isRestoring = false,
                        isCloudHydrated = false,
                        isSyncBlockedByProtection = true,
                        protectionBannerMessage = "Auto Sync paused: cloud backup format check failed.",
                        statusMessage = decodedRes.exceptionOrNull()?.message ?: "Invalid cloud backup format",
                        isError = true
                    )
                }
                return@withLock
            }

            val decodedCloud = decodedRes.getOrThrow()
            if (downloaded.remoteSnapshots.isNotEmpty()) {
                VaultSnapshotStore.mergeRemoteSnapshots(
                    context = getApplication(),
                    userId = activeUserId,
                    remoteSnapshots = downloaded.remoteSnapshots
                )
            }
            VaultSnapshotStore.saveSnapshot(
                context = getApplication(),
                userId = activeUserId,
                reason = VaultSnapshotReason.CLOUD_PREVIOUS,
                source = "CLOUD",
                payload = downloaded.payload,
                payloadHash = downloaded.payloadHash,
                compressedBytes = downloaded.compressedBytes,
                itemsCount = decodedCloud.totalItemCount,
                linksCount = decodedCloud.links.size,
                actorsCount = decodedCloud.actors.size,
                studiosCount = decodedCloud.studios.size,
                savedScenesCount = decodedCloud.savedCatalogScenes.size,
                historyCount = decodedCloud.historyScenes.size,
                createdAtMs = downloaded.updatedAtEpochMs.takeIf { it > 0L } ?: System.currentTimeMillis()
            )

            val mergeRes = smartMergeRemoteBackupIntoLocal(
                remoteData = decodedCloud,
                preferCloudSettingsWhenLocalUnchanged = (localRealItems == 0)
            )

            // Unlock sync for this user now that cloud data is safely merged onto the device
            val now = System.currentTimeMillis()
            var finalCloudHash = downloaded.payloadHash
            var finalCloudBytes = downloaded.compressedBytes
            var finalCloudRaw = downloaded.rawBytes
            var finalCloudCount = decodedCloud.totalItemCount.coerceAtLeast(meta.itemsCount)

            // If local device also had unique user items added before signing in, push the unified merged backup
            if (localRealItems > 0 && mergeRes.preservedLocalCount > 0) {
                val mergedEncoded = buildCompressedBackup()
                if (mergedEncoded.payloadHash != downloaded.payloadHash &&
                    mergedEncoded.totalItemsCount >= finalCloudCount
                ) {
                    val pushRes = com.example.network.SupabaseSyncService.uploadVaultBackup(
                        projectUrl = state.projectUrl,
                        apiKey = state.publishableKey,
                        accessToken = activeToken,
                        userId = activeUserId,
                        encoded = mergedEncoded,
                        forceUpload = false,
                        savePreviousSnapshot = true
                    )
                    if (pushRes.isSuccess) {
                        val upMeta = pushRes.getOrThrow()
                        finalCloudHash = upMeta.payloadHash
                        finalCloudBytes = upMeta.compressedBytes
                        finalCloudRaw = upMeta.rawBytes
                        finalCloudCount = upMeta.itemsCount
                    }
                }
            }

            val updatedSnaps = VaultSnapshotStore.loadForUser(getApplication(), activeUserId)
            supabasePrefs().edit()
                .putString("sb_hydrated_user_id", activeUserId)
                .putBoolean("sb_sync_blocked", false)
                .putLong("sb_last_sync_at", now)
                .putInt("sb_uploaded_compressed_bytes", finalCloudBytes)
                .putInt("sb_uploaded_raw_bytes", finalCloudRaw)
                .putInt("sb_cloud_items_count", finalCloudCount)
                .putString("sb_last_hash", finalCloudHash)
                .putString("sb_storage_backend", downloaded.storageBackend)
                .apply()

            _supabaseSyncState.update {
                it.copy(
                    isRestoring = false,
                    lastSyncAt = now,
                    uploadedCompressedBytes = finalCloudBytes,
                    uploadedRawBytes = finalCloudRaw,
                    cloudItemsCount = finalCloudCount,
                    lastPayloadHash = finalCloudHash,
                    storageBackend = downloaded.storageBackend,
                    isCloudHydrated = true,
                    isSyncBlockedByProtection = false,
                    protectionBannerMessage = null,
                    pendingConflictPrompt = null,
                    availableSnapshots = updatedSnaps,
                    statusMessage = "Restored & merged ${decodedCloud.totalItemCount} cloud items safely",
                    isError = false
                )
            }
            refreshBackupSizeEstimate()
        }
    }

    private fun loadGitHubSyncPrefs() {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val p = githubPrefs()
                val token = p.getString("gh_token", "").orEmpty()
                val username = p.getString("gh_username", "").orEmpty()
                val avatar = p.getString("gh_avatar_url", "").orEmpty()
                val gistId = p.getString("gh_gist_id", "").orEmpty()
                val gistHtmlUrl = p.getString("gh_gist_html_url", "").orEmpty()
                val clientId = p.getString("gh_oauth_client_id", "").orEmpty()
                val autoSync = p.getBoolean("gh_auto_sync", false)
                val lastSync = p.getLong("gh_last_sync_at", 0L)
                val lastLegacyBytes = p.getInt("gh_last_legacy_bytes", 0)
                val lastMinifiedBytes = p.getInt("gh_last_minified_bytes", 0)
                val lastCompressedBytes = p.getInt("gh_last_compressed_bytes", 0)
                val lastSavings = p.getInt("gh_last_savings_pct", 0)

                _gitHubSyncState.value = GitHubSyncUiState(
                    isConnected = token.isNotBlank() && username.isNotBlank(),
                    username = username,
                    avatarUrl = avatar,
                    gistId = gistId,
                    gistHtmlUrl = gistHtmlUrl,
                    oauthClientId = clientId,
                    autoSyncEnabled = autoSync,
                    lastCloudSyncAt = lastSync,
                    lastEstimatedLegacyBytes = lastLegacyBytes,
                    lastMinifiedBytes = lastMinifiedBytes,
                    lastCompressedBytes = lastCompressedBytes,
                    lastSavingsPercent = lastSavings
                )
            } catch (_: Exception) {
            }
        }
    }

    suspend fun buildCompressedBackup(): com.example.util.BackupEncodingResult = withContext(Dispatchers.IO) {
        val links = repository.allLinks.first()
        val actors = repository.allActors.first()
        val studios = repository.allStudios.first()
        val bookmarks = bookmarkedIds.value
        val savedScenes = _savedCatalogScenes.value
        val savedLive = _savedChaturbateModels.value
        val watchedHistory = _historyScenes.value
        val savedCreators = _savedOnlyhavenCreators.value
        val savedPosts = _savedOnlyhavenPosts.value
        val currentSett = repository.settings.first() ?: settings.value

        com.example.util.CloudBackupCodec.encode(
            links = links,
            actors = actors,
            studios = studios,
            bookmarkedIds = bookmarks,
            savedCatalogScenes = savedScenes,
            savedChaturbateModels = savedLive,
            settings = currentSett,
            compress = true,
            historyScenes = watchedHistory,
            savedOnlyhavenCreators = savedCreators,
            savedOnlyhavenPosts = savedPosts,
            uiPrefs = captureCurrentUiPreferences()
        )
    }

    fun refreshBackupSizeEstimate() {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val links = repository.allLinks.first()
                val actors = repository.allActors.first()
                val studios = repository.allStudios.first()
                val bookmarks = bookmarkedIds.value
                val savedScenes = _savedCatalogScenes.value
                val savedLive = _savedChaturbateModels.value
                val watchedHistory = _historyScenes.value
                val savedCreators = _savedOnlyhavenCreators.value
                val savedPosts = _savedOnlyhavenPosts.value
                val currentSett = repository.settings.first() ?: settings.value

                val stats = com.example.util.CloudBackupCodec.encode(
                    links = links,
                    actors = actors,
                    studios = studios,
                    bookmarkedIds = bookmarks,
                    savedCatalogScenes = savedScenes,
                    savedChaturbateModels = savedLive,
                    settings = currentSett,
                    compress = true,
                    historyScenes = watchedHistory,
                    savedOnlyhavenCreators = savedCreators,
                    savedOnlyhavenPosts = savedPosts,
                    uiPrefs = captureCurrentUiPreferences()
                )
                val realItems = CloudSyncSafetyEngine.computeRealUserItemsCount(
                    links = links,
                    actors = actors,
                    studios = studios,
                    bookmarkedIds = bookmarks,
                    savedCatalogScenes = savedScenes,
                    savedChaturbateModels = savedLive,
                    historyScenes = watchedHistory,
                    savedOnlyhavenCreators = savedCreators,
                    savedOnlyhavenPosts = savedPosts,
                    customPornhubCataloguesCount = _customPornhubCatalogues.value.size
                )
                _gitHubSyncState.update {
                    it.copy(
                        lastEstimatedLegacyBytes = stats.legacyEstimatedBytes,
                        lastMinifiedBytes = stats.minifiedJsonBytes,
                        lastCompressedBytes = stats.compressedBytes,
                        lastSavingsPercent = stats.savingsPercent,
                        lastStrippedImagesCount = stats.strippedEmbeddedImagesCount
                    )
                }
                _supabaseSyncState.update {
                    it.copy(
                        localRawBytes = stats.legacyEstimatedBytes,
                        localMinifiedBytes = stats.minifiedJsonBytes,
                        localCompressedBytes = stats.compressedBytes,
                        savingsPercent = stats.savingsPercent,
                        totalItemsCount = stats.totalItemsCount,
                        localRealItemsCount = realItems,
                        linksCount = links.size,
                        savedScenesCount = savedScenes.size,
                        actorsCount = actors.size,
                        studiosCount = studios.size,
                        bookmarksCount = bookmarks.size,
                        liveModelsCount = savedLive.size,
                        settingsIncluded = true
                    )
                }
            } catch (_: Exception) {
            }
        }
    }

    fun connectGitHubWithToken(rawToken: String) {
        val token = rawToken.trim()
        if (token.isEmpty()) {
            _gitHubSyncState.update { it.copy(statusMessage = "Please enter your GitHub token", isError = true) }
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            _gitHubSyncState.update { it.copy(isConnecting = true, statusMessage = "Verifying GitHub token...", isError = false) }
            val result = GitHubGistSyncService.verifyToken(token)
            if (result.isSuccess) {
                val profile = result.getOrThrow()
                githubPrefs().edit()
                    .putString("gh_token", token)
                    .putString("gh_username", profile.login)
                    .putString("gh_avatar_url", profile.avatarUrl.orEmpty())
                    .apply()
                _gitHubSyncState.update {
                    it.copy(
                        isConnected = true,
                        username = profile.login,
                        avatarUrl = profile.avatarUrl.orEmpty(),
                        isConnecting = false,
                        deviceCodeInfo = null,
                        statusMessage = "Connected as @${profile.login}",
                        isError = false
                    )
                }
                refreshBackupSizeEstimate()
            } else {
                _gitHubSyncState.update {
                    it.copy(
                        isConnecting = false,
                        statusMessage = result.exceptionOrNull()?.message ?: "Failed to verify GitHub token",
                        isError = true
                    )
                }
            }
        }
    }

    fun startGitHubDeviceLogin(clientIdInput: String) {
        val clientId = clientIdInput.trim()
        if (clientId.isEmpty()) {
            _gitHubSyncState.update {
                it.copy(
                    statusMessage = "Enter a GitHub OAuth App Client ID (or use 1-Tap Quick Token above).",
                    isError = true
                )
            }
            return
        }
        githubDevicePollJob?.cancel()
        githubDevicePollJob = viewModelScope.launch(Dispatchers.IO) {
            githubPrefs().edit().putString("gh_oauth_client_id", clientId).apply()
            _gitHubSyncState.update {
                it.copy(
                    oauthClientId = clientId,
                    isConnecting = true,
                    deviceCodeInfo = null,
                    statusMessage = "Requesting GitHub device code...",
                    isError = false
                )
            }
            val codeResult = GitHubGistSyncService.requestDeviceCode(clientId)
            if (codeResult.isFailure) {
                _gitHubSyncState.update {
                    it.copy(
                        isConnecting = false,
                        statusMessage = codeResult.exceptionOrNull()?.message ?: "Device login failed",
                        isError = true
                    )
                }
                return@launch
            }
            val deviceInfo = codeResult.getOrThrow()
            _gitHubSyncState.update {
                it.copy(
                    deviceCodeInfo = deviceInfo,
                    statusMessage = "Open GitHub and enter code ${deviceInfo.userCode}",
                    isError = false
                )
            }
            val tokenResult = GitHubGistSyncService.pollForDeviceAccessToken(clientId, deviceInfo)
            if (tokenResult.isFailure) {
                _gitHubSyncState.update {
                    it.copy(
                        isConnecting = false,
                        deviceCodeInfo = null,
                        statusMessage = tokenResult.exceptionOrNull()?.message ?: "Device authorization failed",
                        isError = true
                    )
                }
                return@launch
            }
            val accessToken = tokenResult.getOrThrow()
            val profileResult = GitHubGistSyncService.verifyToken(accessToken)
            if (profileResult.isSuccess) {
                val profile = profileResult.getOrThrow()
                githubPrefs().edit()
                    .putString("gh_token", accessToken)
                    .putString("gh_username", profile.login)
                    .putString("gh_avatar_url", profile.avatarUrl.orEmpty())
                    .apply()
                _gitHubSyncState.update {
                    it.copy(
                        isConnected = true,
                        username = profile.login,
                        avatarUrl = profile.avatarUrl.orEmpty(),
                        isConnecting = false,
                        deviceCodeInfo = null,
                        statusMessage = "Signed in as @${profile.login}",
                        isError = false
                    )
                }
                refreshBackupSizeEstimate()
            } else {
                _gitHubSyncState.update {
                    it.copy(
                        isConnecting = false,
                        deviceCodeInfo = null,
                        statusMessage = profileResult.exceptionOrNull()?.message ?: "Unable to verify GitHub session",
                        isError = true
                    )
                }
            }
        }
    }

    fun cancelGitHubDeviceLogin() {
        githubDevicePollJob?.cancel()
        _gitHubSyncState.update {
            it.copy(
                isConnecting = false,
                deviceCodeInfo = null,
                statusMessage = null,
                isError = false
            )
        }
    }

    fun setGitHubAutoSync(enabled: Boolean) {
        githubPrefs().edit().putBoolean("gh_auto_sync", enabled).apply()
        _gitHubSyncState.update { it.copy(autoSyncEnabled = enabled) }
        if (enabled && _gitHubSyncState.value.isConnected) {
            scheduleAutoCloudSync()
        }
    }

    fun disconnectGitHub() {
        githubDevicePollJob?.cancel()
        autoCloudSyncJob?.cancel()
        githubPrefs().edit()
            .remove("gh_token")
            .remove("gh_username")
            .remove("gh_avatar_url")
            .remove("gh_gist_id")
            .remove("gh_gist_html_url")
            .putBoolean("gh_auto_sync", false)
            .apply()
        _gitHubSyncState.update {
            GitHubSyncUiState(oauthClientId = it.oauthClientId)
        }
    }

    private fun scheduleAutoCloudSync(immediate: Boolean = false) {
        val ghState = _gitHubSyncState.value
        val sbState = _supabaseSyncState.value
        val shouldSyncGh = ghState.isConnected && ghState.autoSyncEnabled
        val shouldSyncSb = sbState.isAuthenticated &&
            sbState.autoSyncEnabled &&
            sbState.isCloudHydrated &&
            !sbState.isSyncBlockedByProtection
        if (!shouldSyncGh && !shouldSyncSb) return

        autoCloudSyncJob?.cancel()
        autoCloudSyncJob = viewModelScope.launch(Dispatchers.IO) {
            delay(if (immediate) 250L else 2000L)
            refreshBackupSizeEstimate()
            val latestSb = _supabaseSyncState.value
            val latestGh = _gitHubSyncState.value
            if (latestSb.isAuthenticated &&
                latestSb.autoSyncEnabled &&
                latestSb.isCloudHydrated &&
                !latestSb.isSyncBlockedByProtection &&
                !latestSb.isRestoring &&
                !latestSb.isDeletingCloudData &&
                !latestSb.isDeletingAccount
            ) {
                backupToSupabaseInternal(
                    silentOnSuccess = true,
                    forceUpload = false,
                    allowDestructiveOverwrite = false
                )
            }
            if (latestGh.isConnected && latestGh.autoSyncEnabled) {
                backupToGitHubInternal(silentOnSuccess = true)
            }
        }
    }

    // =========================================================================
    // SUPABASE AUTHENTICATION (Email & Password + Email Confirmation) & SYNC
    // =========================================================================

    fun updateSupabaseProjectConfig(rawUrl: String, rawPublishableKey: String) {
        val cleanUrl = rawUrl.trim().removeSuffix("/").ifBlank { com.example.network.SupabaseSyncService.DEFAULT_PROJECT_URL }
        val cleanKey = rawPublishableKey.trim().ifBlank { com.example.network.SupabaseSyncService.DEFAULT_PUBLISHABLE_KEY }
        supabasePrefs().edit()
            .putString("sb_project_url", cleanUrl)
            .putString("sb_publishable_key", cleanKey)
            .apply()
        _supabaseSyncState.update {
            it.copy(
                projectUrl = cleanUrl,
                publishableKey = cleanKey,
                statusMessage = "Supabase server configuration saved.",
                isError = false
            )
        }
    }

    fun supabaseSignUp(rawUsername: String, rawEmail: String, rawPassword: String) {
        val cleanUsername = com.example.network.SupabaseSyncService.sanitizeUsername(rawUsername)
        val email = rawEmail.trim()
        val password = rawPassword
        if (cleanUsername == null) {
            _supabaseSyncState.update {
                it.copy(
                    statusMessage = "Username must be 3-24 characters (letters, numbers, '.', '_', '-').",
                    isError = true
                )
            }
            return
        }
        if (email.isBlank() || !email.contains("@")) {
            _supabaseSyncState.update {
                it.copy(statusMessage = "Please enter a valid email address.", isError = true)
            }
            return
        }
        if (password.length < 6) {
            _supabaseSyncState.update {
                it.copy(statusMessage = "Password must be at least 6 characters.", isError = true)
            }
            return
        }

        viewModelScope.launch(Dispatchers.IO) {
            val state = _supabaseSyncState.value
            _supabaseSyncState.update {
                it.copy(
                    isLoadingAuth = true,
                    statusMessage = "Creating account & sending confirmation email...",
                    isError = false
                )
            }
            val result = com.example.network.SupabaseSyncService.signUpWithEmail(
                projectUrl = state.projectUrl,
                apiKey = state.publishableKey,
                email = email,
                password = password,
                username = cleanUsername
            )
            if (result.isSuccess) {
                when (val authRes = result.getOrThrow()) {
                    is com.example.network.SupabaseAuthResult.ConfirmationRequired -> {
                        supabasePrefs().edit()
                            .putBoolean("sb_awaiting_confirm", true)
                            .putString("sb_pending_email", authRes.email.ifBlank { email })
                            .putString("sb_pending_pwd", password)
                            .apply()
                        _supabaseSyncState.update {
                            it.copy(
                                isLoadingAuth = false,
                                isAuthenticated = false,
                                awaitingEmailConfirmation = true,
                                pendingConfirmationEmail = authRes.email.ifBlank { email },
                                hasPendingConfirmationPassword = password.isNotBlank(),
                                statusMessage = null,
                                isError = false
                            )
                        }
                    }
                    is com.example.network.SupabaseAuthResult.Authenticated -> {
                        val session = authRes.session
                        saveSupabaseSessionToPrefs(session)
                        supabasePrefs().edit()
                            .putString("sb_hydrated_user_id", session.userId)
                            .putBoolean("sb_sync_blocked", false)
                            .apply()
                        _supabaseSyncState.update {
                            it.copy(
                                isLoadingAuth = false,
                                isAuthenticated = true,
                                email = session.email,
                                username = session.username.ifBlank { cleanUsername },
                                userId = session.userId,
                                avatarUrl = session.avatarUrl,
                                avatarPosX = session.avatarPosX,
                                avatarPosY = session.avatarPosY,
                                avatarZoom = session.avatarZoom,
                                isEmailConfirmed = session.emailConfirmed,
                                awaitingEmailConfirmation = false,
                                pendingConfirmationEmail = "",
                                hasPendingConfirmationPassword = false,
                                isCloudHydrated = true,
                                isSyncBlockedByProtection = false,
                                protectionBannerMessage = null,
                                availableSnapshots = VaultSnapshotStore.loadForUser(getApplication(), session.userId),
                                statusMessage = null,
                                isError = false
                            )
                        }
                        verifyCloudAndAutoRestoreIfNeeded(reason = "SIGN_UP")
                        if (_supabaseSyncState.value.cloudItemsCount == 0) {
                            backupToSupabaseInternal(silentOnSuccess = false, forceUpload = false)
                        }
                    }
                }
            } else {
                val errMsg = result.exceptionOrNull()?.message ?: "Sign up failed"
                _supabaseSyncState.update {
                    it.copy(
                        isLoadingAuth = false,
                        statusMessage = errMsg,
                        isError = true
                    )
                }
            }
        }
    }

    fun supabaseSignIn(rawIdentifier: String, rawPassword: String) {
        val state = _supabaseSyncState.value
        val identifier = rawIdentifier.trim().ifBlank { state.pendingConfirmationEmail }
        val password = rawPassword.ifBlank { supabasePrefs().getString("sb_pending_pwd", "").orEmpty() }

        if (identifier.isBlank()) {
            _supabaseSyncState.update {
                it.copy(statusMessage = "Please enter your username or email address.", isError = true)
            }
            return
        }
        if (password.isBlank()) {
            _supabaseSyncState.update {
                it.copy(statusMessage = "Please enter your password above to sign in.", isError = true)
            }
            return
        }

        viewModelScope.launch(Dispatchers.IO) {
            _supabaseSyncState.update {
                it.copy(
                    isLoadingAuth = true,
                    statusMessage = null,
                    isError = false
                )
            }
            val result = com.example.network.SupabaseSyncService.signInWithIdentifier(
                projectUrl = state.projectUrl,
                apiKey = state.publishableKey,
                identifier = identifier,
                password = password
            )
            if (result.isSuccess) {
                when (val authRes = result.getOrThrow()) {
                    is com.example.network.SupabaseAuthResult.ConfirmationRequired -> {
                        val pendingEmail = authRes.email.ifBlank {
                            if (identifier.contains("@")) identifier else ""
                        }
                        supabasePrefs().edit()
                            .putBoolean("sb_awaiting_confirm", true)
                            .putString("sb_pending_email", pendingEmail)
                            .putString("sb_pending_pwd", password)
                            .apply()
                        _supabaseSyncState.update {
                            it.copy(
                                isLoadingAuth = false,
                                isAuthenticated = false,
                                awaitingEmailConfirmation = true,
                                pendingConfirmationEmail = pendingEmail,
                                hasPendingConfirmationPassword = password.isNotBlank(),
                                statusMessage = null,
                                isError = false
                            )
                        }
                    }
                    is com.example.network.SupabaseAuthResult.Authenticated -> {
                        val session = authRes.session
                        autoCloudSyncJob?.cancel()
                        val alreadyHydratedSameUser =
                            supabasePrefs().getString("sb_hydrated_user_id", "").orEmpty() == session.userId
                        saveSupabaseSessionToPrefs(session)
                        if (!alreadyHydratedSameUser) {
                            supabasePrefs().edit()
                                .remove("sb_hydrated_user_id")
                                .putBoolean("sb_sync_blocked", true)
                                .apply()
                        }
                        _supabaseSyncState.update {
                            it.copy(
                                isLoadingAuth = false,
                                isAuthenticated = true,
                                email = session.email,
                                username = session.username,
                                userId = session.userId,
                                avatarUrl = session.avatarUrl,
                                avatarPosX = session.avatarPosX,
                                avatarPosY = session.avatarPosY,
                                avatarZoom = session.avatarZoom,
                                isEmailConfirmed = session.emailConfirmed,
                                awaitingEmailConfirmation = false,
                                pendingConfirmationEmail = "",
                                hasPendingConfirmationPassword = false,
                                isCloudHydrated = alreadyHydratedSameUser,
                                isSyncBlockedByProtection = !alreadyHydratedSameUser,
                                protectionBannerMessage = if (!alreadyHydratedSameUser) {
                                    "Checking cloud backup before enabling Auto Sync..."
                                } else null,
                                availableSnapshots = VaultSnapshotStore.loadForUser(getApplication(), session.userId),
                                statusMessage = null,
                                isError = false
                            )
                        }
                        refreshBackupSizeEstimate()
                        verifyCloudAndAutoRestoreIfNeeded(reason = "SIGN_IN")
                    }
                }
            } else {
                val errMsg = result.exceptionOrNull()?.message ?: "Sign in failed"
                val isUnconfirmed = errMsg.contains("Email not confirmed", ignoreCase = true) ||
                    errMsg.contains("email_not_confirmed", ignoreCase = true)
                if (isUnconfirmed && identifier.contains("@")) {
                    supabasePrefs().edit()
                        .putBoolean("sb_awaiting_confirm", true)
                        .putString("sb_pending_email", identifier)
                        .putString("sb_pending_pwd", password)
                        .apply()
                }
                _supabaseSyncState.update {
                    it.copy(
                        isLoadingAuth = false,
                        awaitingEmailConfirmation = isUnconfirmed || it.awaitingEmailConfirmation,
                        pendingConfirmationEmail = if (isUnconfirmed && identifier.contains("@")) identifier else it.pendingConfirmationEmail,
                        hasPendingConfirmationPassword = if (isUnconfirmed) password.isNotBlank() else it.hasPendingConfirmationPassword,
                        statusMessage = if (isUnconfirmed) null else errMsg,
                        isError = !isUnconfirmed
                    )
                }
            }
        }
    }

    fun supabaseVerifyEmailOtp(rawEmail: String, rawOtp: String) {
        val state = _supabaseSyncState.value
        val email = rawEmail.trim().ifBlank { state.pendingConfirmationEmail }
        val otp = rawOtp.trim()
        if (email.isBlank() || !email.contains("@")) {
            _supabaseSyncState.update {
                it.copy(statusMessage = "Please enter a valid email address.", isError = true)
            }
            return
        }
        if (otp.length < 6) {
            _supabaseSyncState.update {
                it.copy(statusMessage = "Please enter the 6-digit verification code from your email.", isError = true)
            }
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            _supabaseSyncState.update {
                it.copy(
                    isLoadingAuth = true,
                    statusMessage = null,
                    isError = false
                )
            }
            val result = com.example.network.SupabaseSyncService.verifyEmailOtp(
                projectUrl = state.projectUrl,
                apiKey = state.publishableKey,
                email = email,
                otpToken = otp
            )
            if (result.isSuccess) {
                val session = result.getOrThrow()
                if (session.accessToken.isNotBlank()) {
                    autoCloudSyncJob?.cancel()
                    val alreadyHydratedSameUser =
                        supabasePrefs().getString("sb_hydrated_user_id", "").orEmpty() == session.userId
                    saveSupabaseSessionToPrefs(session)
                    if (!alreadyHydratedSameUser) {
                        supabasePrefs().edit()
                            .remove("sb_hydrated_user_id")
                            .putBoolean("sb_sync_blocked", true)
                            .apply()
                    }
                    _supabaseSyncState.update {
                        it.copy(
                            isLoadingAuth = false,
                            isAuthenticated = true,
                            email = session.email,
                            username = session.username,
                            userId = session.userId,
                            avatarUrl = session.avatarUrl,
                            avatarPosX = session.avatarPosX,
                            avatarPosY = session.avatarPosY,
                            avatarZoom = session.avatarZoom,
                            isEmailConfirmed = true,
                            awaitingEmailConfirmation = false,
                            pendingConfirmationEmail = "",
                            hasPendingConfirmationPassword = false,
                            isCloudHydrated = alreadyHydratedSameUser,
                            isSyncBlockedByProtection = !alreadyHydratedSameUser,
                            protectionBannerMessage = if (!alreadyHydratedSameUser) {
                                "Checking cloud backup before enabling Auto Sync..."
                            } else null,
                            availableSnapshots = VaultSnapshotStore.loadForUser(getApplication(), session.userId),
                            statusMessage = null,
                            isError = false
                        )
                    }
                    refreshBackupSizeEstimate()
                    verifyCloudAndAutoRestoreIfNeeded(reason = "SIGN_IN")
                } else {
                    val savedPwd = supabasePrefs().getString("sb_pending_pwd", "").orEmpty()
                    if (savedPwd.isNotBlank()) {
                        val signInRes = com.example.network.SupabaseSyncService.signInWithEmail(
                            projectUrl = state.projectUrl,
                            apiKey = state.publishableKey,
                            email = email,
                            password = savedPwd
                        )
                        if (signInRes.isSuccess && signInRes.getOrThrow() is com.example.network.SupabaseAuthResult.Authenticated) {
                            val authSession = (signInRes.getOrThrow() as com.example.network.SupabaseAuthResult.Authenticated).session
                            autoCloudSyncJob?.cancel()
                            val alreadyHydratedSameUser =
                                supabasePrefs().getString("sb_hydrated_user_id", "").orEmpty() == authSession.userId
                            saveSupabaseSessionToPrefs(authSession)
                            if (!alreadyHydratedSameUser) {
                                supabasePrefs().edit()
                                    .remove("sb_hydrated_user_id")
                                    .putBoolean("sb_sync_blocked", true)
                                    .apply()
                            }
                            _supabaseSyncState.update {
                                it.copy(
                                    isLoadingAuth = false,
                                    isAuthenticated = true,
                                    email = authSession.email,
                                    username = authSession.username,
                                    userId = authSession.userId,
                                    avatarUrl = authSession.avatarUrl,
                                    avatarPosX = authSession.avatarPosX,
                                    avatarPosY = authSession.avatarPosY,
                                    avatarZoom = authSession.avatarZoom,
                                    isEmailConfirmed = true,
                                    awaitingEmailConfirmation = false,
                                    pendingConfirmationEmail = "",
                                    hasPendingConfirmationPassword = false,
                                    isCloudHydrated = alreadyHydratedSameUser,
                                    isSyncBlockedByProtection = !alreadyHydratedSameUser,
                                    protectionBannerMessage = if (!alreadyHydratedSameUser) {
                                        "Checking cloud backup before enabling Auto Sync..."
                                    } else null,
                                    availableSnapshots = VaultSnapshotStore.loadForUser(getApplication(), authSession.userId),
                                    statusMessage = null,
                                    isError = false
                                )
                            }
                            refreshBackupSizeEstimate()
                            verifyCloudAndAutoRestoreIfNeeded(reason = "SIGN_IN")
                            return@launch
                        }
                    }
                    supabasePrefs().edit()
                        .putBoolean("sb_awaiting_confirm", false)
                        .remove("sb_pending_pwd")
                        .apply()
                    _supabaseSyncState.update {
                        it.copy(
                            isLoadingAuth = false,
                            awaitingEmailConfirmation = false,
                            hasPendingConfirmationPassword = false,
                            statusMessage = "Email verified! You can now sign in with your password.",
                            isError = false
                        )
                    }
                }
            } else {
                _supabaseSyncState.update {
                    it.copy(
                        isLoadingAuth = false,
                        statusMessage = result.exceptionOrNull()?.message ?: "Invalid or expired verification code",
                        isError = true
                    )
                }
            }
        }
    }

    fun supabaseResendConfirmation(rawEmail: String) {
        val state = _supabaseSyncState.value
        val email = rawEmail.trim().ifBlank { state.pendingConfirmationEmail }
        if (email.isBlank() || !email.contains("@")) {
            _supabaseSyncState.update {
                it.copy(statusMessage = "Enter a valid email address to resend confirmation.", isError = true)
            }
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            _supabaseSyncState.update {
                it.copy(
                    isLoadingAuth = true,
                    statusMessage = null,
                    isError = false
                )
            }
            val res = com.example.network.SupabaseSyncService.resendConfirmationEmail(
                projectUrl = state.projectUrl,
                apiKey = state.publishableKey,
                email = email
            )
            _supabaseSyncState.update {
                if (res.isSuccess) {
                    it.copy(
                        isLoadingAuth = false,
                        awaitingEmailConfirmation = true,
                        pendingConfirmationEmail = email,
                        statusMessage = "Confirmation email resent to $email! Check your inbox or spam folder.",
                        isError = false
                    )
                } else {
                    it.copy(
                        isLoadingAuth = false,
                        statusMessage = res.exceptionOrNull()?.message ?: "Failed to resend confirmation email",
                        isError = true
                    )
                }
            }
        }
    }

    fun supabaseDismissConfirmationBanner() {
        supabasePrefs().edit()
            .putBoolean("sb_awaiting_confirm", false)
            .remove("sb_pending_email")
            .remove("sb_pending_pwd")
            .apply()
        _supabaseSyncState.update {
            it.copy(
                awaitingEmailConfirmation = false,
                pendingConfirmationEmail = "",
                hasPendingConfirmationPassword = false,
                statusMessage = null,
                isError = false
            )
        }
    }

    fun clearSupabaseStatus() {
        _supabaseSyncState.update {
            it.copy(statusMessage = null, isError = false)
        }
    }

    fun setSupabaseAutoSync(enabled: Boolean) {
        supabasePrefs().edit().putBoolean("sb_auto_sync", enabled).apply()
        _supabaseSyncState.update { it.copy(autoSyncEnabled = enabled) }
        if (!enabled) {
            autoCloudSyncJob?.cancel()
        } else if (_supabaseSyncState.value.isAuthenticated) {
            val sb = _supabaseSyncState.value
            if (!sb.isCloudHydrated || sb.isSyncBlockedByProtection) {
                viewModelScope.launch(Dispatchers.IO) {
                    verifyCloudAndAutoRestoreIfNeeded(reason = "RETRY")
                }
            } else {
                scheduleAutoCloudSync(immediate = true)
            }
        }
    }

    fun updateSupabaseAvatarProfile(
        rawUrl: String,
        posX: Float = 50f,
        posY: Float = 50f,
        zoom: Float = 1.0f
    ) {
        val trimmed = rawUrl.trim()
        if (trimmed.isNotEmpty() && com.example.network.SupabaseSyncService.sanitizeAvatarUrl(trimmed) == null) {
            _supabaseSyncState.update {
                it.copy(
                    statusMessage = "Enter a valid HTTP/HTTPS image URL (full file uploads are not supported).",
                    isError = true
                )
            }
            return
        }

        viewModelScope.launch(Dispatchers.IO) {
            val state = _supabaseSyncState.value
            val accessToken = getValidSupabaseAccessToken()
            if (accessToken.isNullOrBlank() || state.userId.isBlank()) {
                _supabaseSyncState.update {
                    it.copy(
                        isAuthenticated = false,
                        isUpdatingAvatar = false,
                        statusMessage = "Please sign in to your account first.",
                        isError = true
                    )
                }
                return@launch
            }

            _supabaseSyncState.update {
                it.copy(
                    isUpdatingAvatar = true,
                    statusMessage = null,
                    isError = false
                )
            }

            var res = com.example.network.SupabaseSyncService.updateUserProfileAvatar(
                projectUrl = state.projectUrl,
                apiKey = state.publishableKey,
                accessToken = accessToken,
                avatarUrl = trimmed,
                posX = posX,
                posY = posY,
                zoom = zoom
            )

            if (res.isFailure) {
                val refreshTok = supabasePrefs().getString("sb_refresh_token", "").orEmpty()
                if (refreshTok.isNotBlank()) {
                    val refreshed = com.example.network.SupabaseSyncService.refreshSession(
                        projectUrl = state.projectUrl,
                        apiKey = state.publishableKey,
                        refreshToken = refreshTok
                    )
                    if (refreshed.isSuccess) {
                        val newSession = refreshed.getOrThrow()
                        saveSupabaseSessionToPrefs(newSession, preserveAvatarIfBlank = true)
                        res = com.example.network.SupabaseSyncService.updateUserProfileAvatar(
                            projectUrl = state.projectUrl,
                            apiKey = state.publishableKey,
                            accessToken = newSession.accessToken,
                            avatarUrl = trimmed,
                            posX = posX,
                            posY = posY,
                            zoom = zoom
                        )
                    }
                }
            }

            if (res.isSuccess) {
                val savedProfile = res.getOrDefault(
                    com.example.network.SupabaseUserProfile(
                        avatarUrl = trimmed,
                        avatarPosX = posX,
                        avatarPosY = posY,
                        avatarZoom = zoom
                    )
                )
                supabasePrefs().edit()
                    .putString("sb_avatar_url", savedProfile.avatarUrl)
                    .putFloat("sb_avatar_pos_x", savedProfile.avatarPosX)
                    .putFloat("sb_avatar_pos_y", savedProfile.avatarPosY)
                    .putFloat("sb_avatar_zoom", savedProfile.avatarZoom)
                    .apply()
                _supabaseSyncState.update {
                    it.copy(
                        isUpdatingAvatar = false,
                        avatarUrl = savedProfile.avatarUrl,
                        avatarPosX = savedProfile.avatarPosX,
                        avatarPosY = savedProfile.avatarPosY,
                        avatarZoom = savedProfile.avatarZoom,
                        statusMessage = null,
                        isError = false
                    )
                }
            } else {
                _supabaseSyncState.update {
                    it.copy(
                        isUpdatingAvatar = false,
                        statusMessage = res.exceptionOrNull()?.message ?: "Failed to update profile photo",
                        isError = true
                    )
                }
            }
        }
    }

    suspend fun verifySupabaseAccountPassword(password: String): Result<Unit> = withContext(Dispatchers.IO) {
        val state = _supabaseSyncState.value
        val res = com.example.network.SupabaseSyncService.verifyPasswordForSession(
            projectUrl = state.projectUrl,
            apiKey = state.publishableKey,
            email = state.email,
            password = password
        )
        if (res.isSuccess) {
            val verifiedSession = res.getOrThrow()
            saveSupabaseSessionToPrefs(verifiedSession, preserveAvatarIfBlank = true)
            Result.success(Unit)
        } else {
            Result.failure(res.exceptionOrNull() ?: IllegalArgumentException("Password verification failed"))
        }
    }

    fun deleteAllSupabaseCloudData(verifiedPassword: String) {
        autoCloudSyncJob?.cancel()
        viewModelScope.launch(Dispatchers.IO) {
            supabaseSyncMutex.withLock {
                val state = _supabaseSyncState.value
                _supabaseSyncState.update {
                    it.copy(
                        isDeletingCloudData = true,
                        statusMessage = null,
                        isError = false
                    )
                }

                val verifyRes = com.example.network.SupabaseSyncService.verifyPasswordForSession(
                    projectUrl = state.projectUrl,
                    apiKey = state.publishableKey,
                    email = state.email,
                    password = verifiedPassword
                )
                if (verifyRes.isFailure) {
                    _supabaseSyncState.update {
                        it.copy(
                            isDeletingCloudData = false,
                            statusMessage = verifyRes.exceptionOrNull()?.message ?: "Incorrect account password",
                            isError = true
                        )
                    }
                    return@withLock
                }

                val session = verifyRes.getOrThrow()
                saveSupabaseSessionToPrefs(session, preserveAvatarIfBlank = true)

                val deleteRes = com.example.network.SupabaseSyncService.deleteAllCloudVaultData(
                    projectUrl = state.projectUrl,
                    apiKey = state.publishableKey,
                    accessToken = session.accessToken,
                    userId = session.userId.ifBlank { state.userId }
                )

                if (deleteRes.isSuccess) {
                    val activeUid = session.userId.ifBlank { state.userId }
                    supabasePrefs().edit()
                        .remove("sb_last_sync_at")
                        .remove("sb_uploaded_compressed_bytes")
                        .remove("sb_uploaded_raw_bytes")
                        .remove("sb_last_hash")
                        .putInt("sb_cloud_items_count", 0)
                        .putString("sb_hydrated_user_id", activeUid)
                        .putBoolean("sb_sync_blocked", false)
                        .apply()

                    _supabaseSyncState.update {
                        it.copy(
                            isDeletingCloudData = false,
                            lastSyncAt = 0L,
                            uploadedCompressedBytes = 0,
                            uploadedRawBytes = 0,
                            cloudItemsCount = 0,
                            lastPayloadHash = "",
                            isCloudHydrated = true,
                            isSyncBlockedByProtection = false,
                            protectionBannerMessage = null,
                            pendingConflictPrompt = null,
                            statusMessage = "All uploaded cloud data has been deleted.",
                            isError = false
                        )
                    }
                } else {
                    _supabaseSyncState.update {
                        it.copy(
                            isDeletingCloudData = false,
                            statusMessage = deleteRes.exceptionOrNull()?.message ?: "Failed to delete cloud data",
                            isError = true
                        )
                    }
                }
            }
        }
    }

    fun deleteSupabaseAccount(verifiedPassword: String) {
        autoCloudSyncJob?.cancel()
        viewModelScope.launch(Dispatchers.IO) {
            supabaseSyncMutex.withLock {
                val state = _supabaseSyncState.value
                _supabaseSyncState.update {
                    it.copy(
                        isDeletingAccount = true,
                        statusMessage = null,
                        isError = false
                    )
                }

                val verifyRes = com.example.network.SupabaseSyncService.verifyPasswordForSession(
                    projectUrl = state.projectUrl,
                    apiKey = state.publishableKey,
                    email = state.email,
                    password = verifiedPassword
                )
                if (verifyRes.isFailure) {
                    _supabaseSyncState.update {
                        it.copy(
                            isDeletingAccount = false,
                            statusMessage = verifyRes.exceptionOrNull()?.message ?: "Incorrect account password",
                            isError = true
                        )
                    }
                    return@withLock
                }

                val session = verifyRes.getOrThrow()
                val deleteRes = com.example.network.SupabaseSyncService.deleteOwnAccount(
                    projectUrl = state.projectUrl,
                    apiKey = state.publishableKey,
                    accessToken = session.accessToken
                )

                if (deleteRes.isSuccess) {
                    supabasePrefs().edit()
                        .remove("sb_access_token")
                        .remove("sb_refresh_token")
                        .remove("sb_user_id")
                        .remove("sb_email")
                        .remove("sb_username")
                        .remove("sb_avatar_url")
                        .remove("sb_avatar_pos_x")
                        .remove("sb_avatar_pos_y")
                        .remove("sb_avatar_zoom")
                        .remove("sb_expires_at")
                        .remove("sb_pending_pwd")
                        .remove("sb_pending_email")
                        .remove("sb_last_sync_at")
                        .remove("sb_uploaded_compressed_bytes")
                        .remove("sb_uploaded_raw_bytes")
                        .remove("sb_last_hash")
                        .remove("sb_cloud_items_count")
                        .remove("sb_hydrated_user_id")
                        .remove("sb_sync_blocked")
                        .remove("sb_storage_backend")
                        .putBoolean("sb_awaiting_confirm", false)
                        .apply()

                    val remainingSnaps = VaultSnapshotStore.loadForUser(getApplication(), "")
                    _supabaseSyncState.update {
                        it.copy(
                            isAuthenticated = false,
                            email = "",
                            username = "",
                            userId = "",
                            avatarUrl = "",
                            avatarPosX = 50f,
                            avatarPosY = 50f,
                            avatarZoom = 1.0f,
                            isUpdatingAvatar = false,
                            isDeletingCloudData = false,
                            isDeletingAccount = false,
                            isEmailConfirmed = false,
                            awaitingEmailConfirmation = false,
                            pendingConfirmationEmail = "",
                            hasPendingConfirmationPassword = false,
                            lastSyncAt = 0L,
                            uploadedCompressedBytes = 0,
                            uploadedRawBytes = 0,
                            cloudItemsCount = 0,
                            lastPayloadHash = "",
                            isCloudHydrated = false,
                            isSyncBlockedByProtection = false,
                            protectionBannerMessage = null,
                            pendingConflictPrompt = null,
                            availableSnapshots = remainingSnaps,
                            storageBackend = "user_vault_sync",
                            statusMessage = "Your account has been permanently deleted.",
                            isError = false
                        )
                    }
                } else {
                    _supabaseSyncState.update {
                        it.copy(
                            isDeletingAccount = false,
                            statusMessage = deleteRes.exceptionOrNull()?.message ?: "Failed to delete account",
                            isError = true
                        )
                    }
                }
            }
        }
    }

    fun supabaseSignOut() {
        autoCloudSyncJob?.cancel()
        val state = _supabaseSyncState.value
        val token = supabasePrefs().getString("sb_access_token", "").orEmpty()
        viewModelScope.launch(Dispatchers.IO) {
            if (token.isNotBlank()) {
                com.example.network.SupabaseSyncService.signOut(
                    projectUrl = state.projectUrl,
                    apiKey = state.publishableKey,
                    accessToken = token
                )
            }
            supabasePrefs().edit()
                .remove("sb_access_token")
                .remove("sb_refresh_token")
                .remove("sb_user_id")
                .remove("sb_email")
                .remove("sb_username")
                .remove("sb_avatar_url")
                .remove("sb_avatar_pos_x")
                .remove("sb_avatar_pos_y")
                .remove("sb_avatar_zoom")
                .remove("sb_expires_at")
                .remove("sb_pending_pwd")
                .remove("sb_pending_email")
                .remove("sb_last_sync_at")
                .remove("sb_uploaded_compressed_bytes")
                .remove("sb_uploaded_raw_bytes")
                .remove("sb_last_hash")
                .remove("sb_cloud_items_count")
                .remove("sb_hydrated_user_id")
                .remove("sb_sync_blocked")
                .remove("sb_storage_backend")
                .putBoolean("sb_awaiting_confirm", false)
                .apply()

            val localSnaps = VaultSnapshotStore.loadForUser(getApplication(), "")
            _supabaseSyncState.update {
                it.copy(
                    isAuthenticated = false,
                    email = "",
                    username = "",
                    userId = "",
                    avatarUrl = "",
                    avatarPosX = 50f,
                    avatarPosY = 50f,
                    avatarZoom = 1.0f,
                    isUpdatingAvatar = false,
                    isDeletingCloudData = false,
                    isDeletingAccount = false,
                    isEmailConfirmed = false,
                    awaitingEmailConfirmation = false,
                    pendingConfirmationEmail = "",
                    hasPendingConfirmationPassword = false,
                    lastSyncAt = 0L,
                    uploadedCompressedBytes = 0,
                    uploadedRawBytes = 0,
                    cloudItemsCount = 0,
                    lastPayloadHash = "",
                    isCloudHydrated = false,
                    isSyncBlockedByProtection = false,
                    protectionBannerMessage = null,
                    pendingConflictPrompt = null,
                    availableSnapshots = localSnaps,
                    storageBackend = "user_vault_sync",
                    statusMessage = "Signed out of Supabase.",
                    isError = false
                )
            }
        }
    }

    fun requestManualSupabaseUpload() {
        syncToSupabaseNow(forceUpload = true, allowDestructiveOverwrite = false)
    }

    fun syncToSupabaseNow(forceUpload: Boolean = true, allowDestructiveOverwrite: Boolean = false) {
        viewModelScope.launch(Dispatchers.IO) {
            backupToSupabaseInternal(
                silentOnSuccess = false,
                forceUpload = forceUpload,
                allowDestructiveOverwrite = allowDestructiveOverwrite
            )
        }
    }

    fun dismissSupabaseConflictPrompt() {
        _supabaseSyncState.update { it.copy(pendingConflictPrompt = null) }
    }

    fun resolveSupabaseConflictRestore() {
        _supabaseSyncState.update { it.copy(pendingConflictPrompt = null) }
        restoreFromSupabaseNow()
    }

    fun resolveSupabaseConflictOverwrite() {
        _supabaseSyncState.update { it.copy(pendingConflictPrompt = null) }
        syncToSupabaseNow(forceUpload = true, allowDestructiveOverwrite = true)
    }

    fun resolveSupabaseConflictSmartMerge() {
        _supabaseSyncState.update { it.copy(pendingConflictPrompt = null) }
        viewModelScope.launch(Dispatchers.IO) {
            awaitAllLocalDataReady()
            supabaseSyncMutex.withLock {
                val state = _supabaseSyncState.value
                var activeToken = getValidSupabaseAccessToken()
                if (activeToken.isNullOrBlank() || state.userId.isBlank()) {
                    _supabaseSyncState.update {
                        it.copy(
                            isAuthenticated = false,
                            statusMessage = "Please sign in to your Supabase account first.",
                            isError = true
                        )
                    }
                    return@withLock
                }
                val activeUserId = state.userId
                _supabaseSyncState.update {
                    it.copy(
                        isSyncing = true,
                        isRestoring = true,
                        statusMessage = "Smart merging cloud and local data...",
                        isError = false
                    )
                }

                var downloadRes = com.example.network.SupabaseSyncService.downloadVaultBackup(
                    projectUrl = state.projectUrl,
                    apiKey = state.publishableKey,
                    accessToken = activeToken,
                    userId = activeUserId
                )
                if (downloadRes.isFailure) {
                    val refreshTok = supabasePrefs().getString("sb_refresh_token", "").orEmpty()
                    if (refreshTok.isNotBlank()) {
                        val refreshed = com.example.network.SupabaseSyncService.refreshSession(
                            projectUrl = state.projectUrl,
                            apiKey = state.publishableKey,
                            refreshToken = refreshTok
                        )
                        if (refreshed.isSuccess) {
                            val newSession = refreshed.getOrThrow()
                            saveSupabaseSessionToPrefs(newSession, preserveAvatarIfBlank = true)
                            activeToken = newSession.accessToken
                            downloadRes = com.example.network.SupabaseSyncService.downloadVaultBackup(
                                projectUrl = state.projectUrl,
                                apiKey = state.publishableKey,
                                accessToken = activeToken,
                                userId = activeUserId
                            )
                        }
                    }
                }
                if (downloadRes.isFailure) {
                    _supabaseSyncState.update {
                        it.copy(
                            isSyncing = false,
                            isRestoring = false,
                            statusMessage = downloadRes.exceptionOrNull()?.message ?: "Failed to download cloud backup for merge",
                            isError = true
                        )
                    }
                    return@withLock
                }

                val downloaded = downloadRes.getOrThrow()
                val decodedRes = com.example.util.CloudBackupCodec.decode(downloaded.payload)
                if (decodedRes.isFailure) {
                    _supabaseSyncState.update {
                        it.copy(
                            isSyncing = false,
                            isRestoring = false,
                            statusMessage = decodedRes.exceptionOrNull()?.message ?: "Invalid cloud backup format",
                            isError = true
                        )
                    }
                    return@withLock
                }
                val decodedCloud = decodedRes.getOrThrow()
                val localRealItems = computeLocalRealUserItemsCount()
                if (localRealItems > 0) {
                    saveLocalSafetySnapshot(
                        reason = VaultSnapshotReason.BEFORE_SMART_MERGE,
                        source = "LOCAL"
                    )
                }
                if (downloaded.remoteSnapshots.isNotEmpty()) {
                    VaultSnapshotStore.mergeRemoteSnapshots(getApplication(), activeUserId, downloaded.remoteSnapshots)
                }
                VaultSnapshotStore.saveSnapshot(
                    context = getApplication(),
                    userId = activeUserId,
                    reason = VaultSnapshotReason.CLOUD_PREVIOUS,
                    source = "CLOUD",
                    payload = downloaded.payload,
                    payloadHash = downloaded.payloadHash,
                    compressedBytes = downloaded.compressedBytes,
                    itemsCount = decodedCloud.totalItemCount,
                    linksCount = decodedCloud.links.size,
                    actorsCount = decodedCloud.actors.size,
                    studiosCount = decodedCloud.studios.size,
                    savedScenesCount = decodedCloud.savedCatalogScenes.size,
                    historyCount = decodedCloud.historyScenes.size,
                    createdAtMs = downloaded.updatedAtEpochMs.takeIf { it > 0L } ?: System.currentTimeMillis()
                )

                val mergeOutcome = smartMergeRemoteBackupIntoLocal(
                    remoteData = decodedCloud,
                    preferCloudSettingsWhenLocalUnchanged = (localRealItems == 0)
                )
                val mergedEncoded = buildCompressedBackup()
                val uploadRes = com.example.network.SupabaseSyncService.uploadVaultBackup(
                    projectUrl = state.projectUrl,
                    apiKey = state.publishableKey,
                    accessToken = activeToken,
                    userId = activeUserId,
                    encoded = mergedEncoded,
                    forceUpload = true,
                    savePreviousSnapshot = true
                )
                if (uploadRes.isSuccess) {
                    val meta = uploadRes.getOrThrow()
                    val now = System.currentTimeMillis()
                    val updatedSnaps = VaultSnapshotStore.loadForUser(getApplication(), activeUserId)
                    supabasePrefs().edit()
                        .putString("sb_hydrated_user_id", activeUserId)
                        .putBoolean("sb_sync_blocked", false)
                        .putLong("sb_last_sync_at", now)
                        .putInt("sb_uploaded_compressed_bytes", meta.compressedBytes)
                        .putInt("sb_uploaded_raw_bytes", meta.rawBytes)
                        .putInt("sb_cloud_items_count", meta.itemsCount)
                        .putString("sb_last_hash", meta.payloadHash)
                        .putString("sb_storage_backend", meta.storageBackend)
                        .apply()

                    _supabaseSyncState.update {
                        it.copy(
                            isSyncing = false,
                            isRestoring = false,
                            lastSyncAt = now,
                            uploadedCompressedBytes = meta.compressedBytes,
                            uploadedRawBytes = meta.rawBytes,
                            cloudItemsCount = meta.itemsCount,
                            localCompressedBytes = mergedEncoded.compressedBytes,
                            localRawBytes = mergedEncoded.legacyEstimatedBytes,
                            localMinifiedBytes = mergedEncoded.minifiedJsonBytes,
                            savingsPercent = mergedEncoded.savingsPercent,
                            totalItemsCount = mergedEncoded.totalItemsCount,
                            lastPayloadHash = meta.payloadHash,
                            storageBackend = meta.storageBackend,
                            isCloudHydrated = true,
                            isSyncBlockedByProtection = false,
                            protectionBannerMessage = null,
                            pendingConflictPrompt = null,
                            availableSnapshots = updatedSnaps,
                            statusMessage = "Smart merged (+${mergeOutcome.addedFromRemoteCount} cloud, ${mergeOutcome.preservedLocalCount} local kept) & synced.",
                            isError = false
                        )
                    }
                    refreshBackupSizeEstimate()
                } else {
                    _supabaseSyncState.update {
                        it.copy(
                            isSyncing = false,
                            isRestoring = false,
                            statusMessage = uploadRes.exceptionOrNull()?.message ?: "Merged locally, but cloud upload failed.",
                            isError = true
                        )
                    }
                    refreshBackupSizeEstimate()
                }
            }
        }
    }

    fun retryCloudVerificationAndSync() {
        viewModelScope.launch(Dispatchers.IO) {
            _supabaseSyncState.update {
                it.copy(
                    statusMessage = "Verifying cloud backup...",
                    isError = false
                )
            }
            verifyCloudAndAutoRestoreIfNeeded(reason = "RETRY")
        }
    }

    fun createManualSnapshotNow() {
        viewModelScope.launch(Dispatchers.IO) {
            awaitAllLocalDataReady()
            saveLocalSafetySnapshot(reason = VaultSnapshotReason.MANUAL, source = "LOCAL")
            _supabaseSyncState.update {
                it.copy(
                    statusMessage = "Saved a manual restore snapshot on this device.",
                    isError = false
                )
            }
            refreshBackupSizeEstimate()
        }
    }

    fun restoreSnapshotById(snapshotId: String, smartMerge: Boolean = true) {
        viewModelScope.launch(Dispatchers.IO) {
            awaitAllLocalDataReady()
            supabaseSyncMutex.withLock {
                val entry = VaultSnapshotStore.getById(getApplication(), snapshotId)
                if (entry == null) {
                    _supabaseSyncState.update {
                        it.copy(statusMessage = "Selected snapshot could not be found.", isError = true)
                    }
                    return@withLock
                }
                val decodedRes = com.example.util.CloudBackupCodec.decode(entry.payload)
                if (decodedRes.isFailure) {
                    _supabaseSyncState.update {
                        it.copy(
                            statusMessage = decodedRes.exceptionOrNull()?.message ?: "Invalid snapshot data.",
                            isError = true
                        )
                    }
                    return@withLock
                }
                val decoded = decodedRes.getOrThrow()
                val localRealItems = computeLocalRealUserItemsCount()
                if (localRealItems > 0) {
                    saveLocalSafetySnapshot(
                        reason = VaultSnapshotReason.BEFORE_RESTORE,
                        source = "LOCAL"
                    )
                }

                _supabaseSyncState.update {
                    it.copy(
                        isRestoring = true,
                        statusMessage = if (smartMerge) "Smart merging snapshot..." else "Restoring snapshot...",
                        isError = false
                    )
                }

                if (smartMerge) {
                    val merged = smartMergeRemoteBackupIntoLocal(
                        remoteData = decoded,
                        preferCloudSettingsWhenLocalUnchanged = (localRealItems == 0)
                    )
                    _supabaseSyncState.update {
                        it.copy(
                            isRestoring = false,
                            pendingConflictPrompt = null,
                            statusMessage = "Smart merged snapshot (${decoded.totalItemCount} items; +${merged.addedFromRemoteCount} restored).",
                            isError = false
                        )
                    }
                } else {
                    applyDecodedVaultData(decoded, replaceAll = true)
                    _supabaseSyncState.update {
                        it.copy(
                            isRestoring = false,
                            pendingConflictPrompt = null,
                            statusMessage = "Restored exact snapshot (${decoded.totalItemCount} items).",
                            isError = false
                        )
                    }
                }
                refreshBackupSizeEstimate()
            }
        }
    }

    fun deleteSnapshotById(snapshotId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val uid = _supabaseSyncState.value.userId
            val remaining = VaultSnapshotStore.deleteById(
                context = getApplication(),
                snapshotId = snapshotId,
                userId = uid
            )
            _supabaseSyncState.update {
                it.copy(
                    availableSnapshots = remaining,
                    statusMessage = "Snapshot removed.",
                    isError = false
                )
            }
        }
    }

    private suspend fun backupToSupabaseInternal(
        silentOnSuccess: Boolean,
        forceUpload: Boolean,
        allowDestructiveOverwrite: Boolean = false
    ) {
        awaitAllLocalDataReady()
        supabaseSyncMutex.withLock {
            val state = _supabaseSyncState.value
            if (silentOnSuccess && (
                    !state.isAuthenticated ||
                        !state.autoSyncEnabled ||
                        state.isRestoring ||
                        state.isDeletingCloudData ||
                        state.isDeletingAccount ||
                        !state.isCloudHydrated ||
                        state.isSyncBlockedByProtection
                    )
            ) {
                return
            }

            var accessToken = getValidSupabaseAccessToken()
            if (accessToken.isNullOrBlank() || state.userId.isBlank()) {
                if (!silentOnSuccess) {
                    _supabaseSyncState.update {
                        it.copy(
                            isAuthenticated = false,
                            statusMessage = "Please sign in to your Supabase account first.",
                            isError = true
                        )
                    }
                }
                return
            }
            val activeUserId = state.userId

            _supabaseSyncState.update {
                it.copy(
                    isSyncing = true,
                    statusMessage = if (silentOnSuccess) it.statusMessage else null,
                    isError = false
                )
            }

            var encoded = buildCompressedBackup()
            var localRealItems = computeLocalRealUserItemsCount()
            val lastKnownCloudHash = supabasePrefs().getString("sb_last_hash", "").orEmpty()
            val lastKnownCloudItems = supabasePrefs().getInt("sb_cloud_items_count", 0)
            val hydratedUid = supabasePrefs().getString("sb_hydrated_user_id", "").orEmpty()
            val isHydratedForUser = hydratedUid == activeUserId && _supabaseSyncState.value.isCloudHydrated

            if (silentOnSuccess &&
                isHydratedForUser &&
                !_supabaseSyncState.value.isSyncBlockedByProtection &&
                lastKnownCloudHash.isNotBlank() &&
                encoded.payloadHash == lastKnownCloudHash &&
                _supabaseSyncState.value.uploadedCompressedBytes > 0
            ) {
                _supabaseSyncState.update {
                    it.copy(
                        isSyncing = false,
                        localCompressedBytes = encoded.compressedBytes,
                        localRawBytes = encoded.legacyEstimatedBytes,
                        localMinifiedBytes = encoded.minifiedJsonBytes,
                        savingsPercent = encoded.savingsPercent,
                        totalItemsCount = encoded.totalItemsCount,
                        localRealItemsCount = localRealItems
                    )
                }
                return
            }

            // Always inspect live cloud metadata before allowing any overwrite
            var metaRes = com.example.network.SupabaseSyncService.fetchCloudVaultMeta(
                projectUrl = state.projectUrl,
                apiKey = state.publishableKey,
                accessToken = accessToken,
                userId = activeUserId
            )
            if (metaRes.isFailure) {
                val refreshTok = supabasePrefs().getString("sb_refresh_token", "").orEmpty()
                if (refreshTok.isNotBlank()) {
                    val refreshed = com.example.network.SupabaseSyncService.refreshSession(
                        projectUrl = state.projectUrl,
                        apiKey = state.publishableKey,
                        refreshToken = refreshTok
                    )
                    if (refreshed.isSuccess) {
                        val newSession = refreshed.getOrThrow()
                        saveSupabaseSessionToPrefs(newSession, preserveAvatarIfBlank = true)
                        accessToken = newSession.accessToken
                        metaRes = com.example.network.SupabaseSyncService.fetchCloudVaultMeta(
                            projectUrl = state.projectUrl,
                            apiKey = state.publishableKey,
                            accessToken = accessToken,
                            userId = activeUserId
                        )
                    }
                }
            }

            val remoteMeta = metaRes.getOrNull()
            val decision = CloudSyncSafetyEngine.evaluateUploadSafety(
                isAutoSync = silentOnSuccess,
                allowDestructiveOverwrite = allowDestructiveOverwrite,
                isHydratedForUser = isHydratedForUser,
                localTotalItemsCount = encoded.totalItemsCount,
                localRealUserItemsCount = localRealItems,
                localPayloadHash = encoded.payloadHash,
                lastSyncedCloudHash = lastKnownCloudHash,
                lastKnownCloudItemsCount = lastKnownCloudItems,
                remoteMeta = remoteMeta,
                remoteFetchSucceeded = metaRes.isSuccess
            )

            when (decision) {
                is CloudUploadSafetyDecision.SkipIdentical -> {
                    val syncedAt = remoteMeta?.updatedAtEpochMs?.takeIf { it > 0L } ?: System.currentTimeMillis()
                    val remoteItems = remoteMeta?.itemsCount ?: encoded.totalItemsCount
                    supabasePrefs().edit()
                        .putString("sb_hydrated_user_id", activeUserId)
                        .putBoolean("sb_sync_blocked", false)
                        .putInt("sb_cloud_items_count", remoteItems)
                        .putString("sb_last_hash", encoded.payloadHash)
                        .apply()
                    _supabaseSyncState.update {
                        it.copy(
                            isSyncing = false,
                            lastSyncAt = syncedAt,
                            uploadedCompressedBytes = remoteMeta?.compressedBytes ?: encoded.compressedBytes,
                            uploadedRawBytes = remoteMeta?.rawBytes ?: encoded.legacyEstimatedBytes,
                            cloudItemsCount = remoteItems,
                            localCompressedBytes = encoded.compressedBytes,
                            localRawBytes = encoded.legacyEstimatedBytes,
                            localMinifiedBytes = encoded.minifiedJsonBytes,
                            savingsPercent = encoded.savingsPercent,
                            totalItemsCount = encoded.totalItemsCount,
                            localRealItemsCount = localRealItems,
                            lastPayloadHash = encoded.payloadHash,
                            isCloudHydrated = true,
                            isSyncBlockedByProtection = false,
                            protectionBannerMessage = null,
                            statusMessage = if (silentOnSuccess) it.statusMessage else "Cloud backup is already up to date.",
                            isError = false
                        )
                    }
                    return
                }

                is CloudUploadSafetyDecision.BlockSilentWipeRisk -> {
                    supabasePrefs().edit().putBoolean("sb_sync_blocked", true).apply()
                    _supabaseSyncState.update {
                        it.copy(
                            isSyncing = false,
                            cloudItemsCount = decision.remoteItemsCount,
                            localRealItemsCount = localRealItems,
                            isSyncBlockedByProtection = true,
                            protectionBannerMessage = decision.reason,
                            statusMessage = if (silentOnSuccess) it.statusMessage else decision.reason,
                            isError = !silentOnSuccess
                        )
                    }
                    return
                }

                is CloudUploadSafetyDecision.RequireUserConfirmation -> {
                    _supabaseSyncState.update {
                        it.copy(
                            isSyncing = false,
                            cloudItemsCount = decision.conflict.remoteItemsCount,
                            localRealItemsCount = localRealItems,
                            pendingConflictPrompt = decision.conflict
                        )
                    }
                    return
                }

                is CloudUploadSafetyDecision.PullMergeBeforeUpload -> {
                    val downloadRes = com.example.network.SupabaseSyncService.downloadVaultBackup(
                        projectUrl = state.projectUrl,
                        apiKey = state.publishableKey,
                        accessToken = accessToken,
                        userId = activeUserId
                    )
                    val downloaded = downloadRes.getOrNull()
                    val decodedCloud = downloaded?.let { com.example.util.CloudBackupCodec.decode(it.payload).getOrNull() }
                    if (downloaded == null || decodedCloud == null) {
                        val pauseReason = "Auto Sync paused: could not download newer cloud changes before syncing."
                        supabasePrefs().edit().putBoolean("sb_sync_blocked", true).apply()
                        _supabaseSyncState.update {
                            it.copy(
                                isSyncing = false,
                                isSyncBlockedByProtection = true,
                                protectionBannerMessage = pauseReason
                            )
                        }
                        return
                    }
                    if (localRealItems > 0) {
                        saveLocalSafetySnapshot(
                            reason = VaultSnapshotReason.BEFORE_SMART_MERGE,
                            source = "LOCAL",
                            encodedOverride = encoded
                        )
                    }
                    if (downloaded.remoteSnapshots.isNotEmpty()) {
                        VaultSnapshotStore.mergeRemoteSnapshots(getApplication(), activeUserId, downloaded.remoteSnapshots)
                    }
                    VaultSnapshotStore.saveSnapshot(
                        context = getApplication(),
                        userId = activeUserId,
                        reason = VaultSnapshotReason.CLOUD_PREVIOUS,
                        source = "CLOUD",
                        payload = downloaded.payload,
                        payloadHash = downloaded.payloadHash,
                        compressedBytes = downloaded.compressedBytes,
                        itemsCount = decodedCloud.totalItemCount,
                        linksCount = decodedCloud.links.size,
                        actorsCount = decodedCloud.actors.size,
                        studiosCount = decodedCloud.studios.size,
                        savedScenesCount = decodedCloud.savedCatalogScenes.size,
                        historyCount = decodedCloud.historyScenes.size,
                        createdAtMs = downloaded.updatedAtEpochMs.takeIf { it > 0L } ?: System.currentTimeMillis()
                    )
                    smartMergeRemoteBackupIntoLocal(
                        remoteData = decodedCloud,
                        preferCloudSettingsWhenLocalUnchanged = (localRealItems == 0)
                    )
                    encoded = buildCompressedBackup()
                    localRealItems = computeLocalRealUserItemsCount()
                }

                is CloudUploadSafetyDecision.AllowUpload -> Unit
            }

            if (localRealItems > 0) {
                saveLocalSafetySnapshot(
                    reason = VaultSnapshotReason.BEFORE_UPLOAD,
                    source = "LOCAL",
                    encodedOverride = encoded
                )
            }

            var uploadRes = com.example.network.SupabaseSyncService.uploadVaultBackup(
                projectUrl = state.projectUrl,
                apiKey = state.publishableKey,
                accessToken = accessToken,
                userId = activeUserId,
                encoded = encoded,
                forceUpload = forceUpload || allowDestructiveOverwrite,
                savePreviousSnapshot = true
            )

            // If 401 token expired, attempt refresh once
            if (uploadRes.isFailure) {
                val refreshTok = supabasePrefs().getString("sb_refresh_token", "").orEmpty()
                if (refreshTok.isNotBlank()) {
                    val refreshed = com.example.network.SupabaseSyncService.refreshSession(
                        projectUrl = state.projectUrl,
                        apiKey = state.publishableKey,
                        refreshToken = refreshTok
                    )
                    if (refreshed.isSuccess) {
                        val newSession = refreshed.getOrThrow()
                        saveSupabaseSessionToPrefs(newSession, preserveAvatarIfBlank = true)
                        uploadRes = com.example.network.SupabaseSyncService.uploadVaultBackup(
                            projectUrl = state.projectUrl,
                            apiKey = state.publishableKey,
                            accessToken = newSession.accessToken,
                            userId = newSession.userId.ifBlank { activeUserId },
                            encoded = encoded,
                            forceUpload = forceUpload || allowDestructiveOverwrite,
                            savePreviousSnapshot = true
                        )
                    }
                }
            }

            if (uploadRes.isSuccess) {
                val meta = uploadRes.getOrThrow()
                val prevPayload = meta.previousRemotePayload
                if (!prevPayload.isNullOrBlank()) {
                    val decodedPrev = com.example.util.CloudBackupCodec.decode(prevPayload).getOrNull()
                    VaultSnapshotStore.saveSnapshot(
                        context = getApplication(),
                        userId = activeUserId,
                        reason = VaultSnapshotReason.CLOUD_PREVIOUS,
                        source = "CLOUD",
                        payload = prevPayload,
                        payloadHash = meta.previousRemoteHash,
                        compressedBytes = prevPayload.length,
                        itemsCount = decodedPrev?.totalItemCount ?: meta.previousRemoteItemsCount,
                        linksCount = decodedPrev?.links?.size ?: 0,
                        actorsCount = decodedPrev?.actors?.size ?: 0,
                        studiosCount = decodedPrev?.studios?.size ?: 0,
                        savedScenesCount = decodedPrev?.savedCatalogScenes?.size ?: 0,
                        historyCount = decodedPrev?.historyScenes?.size ?: 0,
                        createdAtMs = meta.previousRemoteUpdatedAtMs.takeIf { it > 0L } ?: System.currentTimeMillis()
                    )
                }

                val now = System.currentTimeMillis()
                val updatedSnaps = VaultSnapshotStore.loadForUser(getApplication(), activeUserId)
                supabasePrefs().edit()
                    .putString("sb_hydrated_user_id", activeUserId)
                    .putBoolean("sb_sync_blocked", false)
                    .putLong("sb_last_sync_at", now)
                    .putInt("sb_uploaded_compressed_bytes", meta.compressedBytes)
                    .putInt("sb_uploaded_raw_bytes", meta.rawBytes)
                    .putInt("sb_cloud_items_count", meta.itemsCount)
                    .putString("sb_last_hash", meta.payloadHash)
                    .putString("sb_storage_backend", meta.storageBackend)
                    .apply()

                val sizeLabel = com.example.util.CloudBackupCodec.formatByteSize(meta.compressedBytes)
                _supabaseSyncState.update {
                    it.copy(
                        isSyncing = false,
                        lastSyncAt = now,
                        uploadedCompressedBytes = meta.compressedBytes,
                        uploadedRawBytes = meta.rawBytes,
                        cloudItemsCount = meta.itemsCount,
                        localCompressedBytes = encoded.compressedBytes,
                        localRawBytes = encoded.legacyEstimatedBytes,
                        localMinifiedBytes = encoded.minifiedJsonBytes,
                        savingsPercent = encoded.savingsPercent,
                        totalItemsCount = encoded.totalItemsCount,
                        localRealItemsCount = localRealItems,
                        lastPayloadHash = meta.payloadHash,
                        storageBackend = meta.storageBackend,
                        isCloudHydrated = true,
                        isSyncBlockedByProtection = false,
                        protectionBannerMessage = null,
                        pendingConflictPrompt = null,
                        availableSnapshots = updatedSnaps,
                        statusMessage = if (silentOnSuccess) it.statusMessage else "Uploaded ${meta.itemsCount} items ($sizeLabel)",
                        isError = false
                    )
                }
            } else {
                _supabaseSyncState.update {
                    it.copy(
                        isSyncing = false,
                        statusMessage = if (silentOnSuccess) it.statusMessage else (uploadRes.exceptionOrNull()?.message ?: "Supabase upload failed"),
                        isError = if (silentOnSuccess) it.isError else true
                    )
                }
            }
        }
    }

    fun restoreFromSupabaseNow() {
        viewModelScope.launch(Dispatchers.IO) {
            awaitAllLocalDataReady()
            supabaseSyncMutex.withLock {
                val state = _supabaseSyncState.value
                val accessToken = getValidSupabaseAccessToken()
                if (accessToken.isNullOrBlank() || state.userId.isBlank()) {
                    _supabaseSyncState.update {
                        it.copy(
                            isAuthenticated = false,
                            statusMessage = "Please sign in to your Supabase account first.",
                            isError = true
                        )
                    }
                    return@withLock
                }
                val activeUserId = state.userId

                _supabaseSyncState.update {
                    it.copy(
                        isRestoring = true,
                        statusMessage = "Downloading backup from cloud...",
                        isError = false
                    )
                }

                var downloadRes = com.example.network.SupabaseSyncService.downloadVaultBackup(
                    projectUrl = state.projectUrl,
                    apiKey = state.publishableKey,
                    accessToken = accessToken,
                    userId = activeUserId
                )

                if (downloadRes.isFailure) {
                    val refreshTok = supabasePrefs().getString("sb_refresh_token", "").orEmpty()
                    if (refreshTok.isNotBlank()) {
                        val refreshed = com.example.network.SupabaseSyncService.refreshSession(
                            projectUrl = state.projectUrl,
                            apiKey = state.publishableKey,
                            refreshToken = refreshTok
                        )
                        if (refreshed.isSuccess) {
                            val newSession = refreshed.getOrThrow()
                            saveSupabaseSessionToPrefs(newSession, preserveAvatarIfBlank = true)
                            downloadRes = com.example.network.SupabaseSyncService.downloadVaultBackup(
                                projectUrl = state.projectUrl,
                                apiKey = state.publishableKey,
                                accessToken = newSession.accessToken,
                                userId = newSession.userId.ifBlank { activeUserId }
                            )
                        }
                    }
                }

                if (downloadRes.isFailure) {
                    _supabaseSyncState.update {
                        it.copy(
                            isRestoring = false,
                            statusMessage = downloadRes.exceptionOrNull()?.message ?: "Failed to download cloud backup",
                            isError = true
                        )
                    }
                    return@withLock
                }

                val downloaded = downloadRes.getOrThrow()
                val decodedRes = com.example.util.CloudBackupCodec.decode(downloaded.payload)
                if (decodedRes.isFailure) {
                    _supabaseSyncState.update {
                        it.copy(
                            isRestoring = false,
                            statusMessage = decodedRes.exceptionOrNull()?.message ?: "Invalid cloud backup format",
                            isError = true
                        )
                    }
                    return@withLock
                }

                val decodedCloud = decodedRes.getOrThrow()
                val localRealItems = computeLocalRealUserItemsCount()
                if (localRealItems > 0) {
                    saveLocalSafetySnapshot(
                        reason = VaultSnapshotReason.BEFORE_RESTORE,
                        source = "LOCAL"
                    )
                }
                if (downloaded.remoteSnapshots.isNotEmpty()) {
                    VaultSnapshotStore.mergeRemoteSnapshots(getApplication(), activeUserId, downloaded.remoteSnapshots)
                }
                VaultSnapshotStore.saveSnapshot(
                    context = getApplication(),
                    userId = activeUserId,
                    reason = VaultSnapshotReason.CLOUD_PREVIOUS,
                    source = "CLOUD",
                    payload = downloaded.payload,
                    payloadHash = downloaded.payloadHash,
                    compressedBytes = downloaded.compressedBytes,
                    itemsCount = decodedCloud.totalItemCount,
                    linksCount = decodedCloud.links.size,
                    actorsCount = decodedCloud.actors.size,
                    studiosCount = decodedCloud.studios.size,
                    savedScenesCount = decodedCloud.savedCatalogScenes.size,
                    historyCount = decodedCloud.historyScenes.size,
                    createdAtMs = downloaded.updatedAtEpochMs.takeIf { it > 0L } ?: System.currentTimeMillis()
                )

                val mergeRes = smartMergeRemoteBackupIntoLocal(
                    remoteData = decodedCloud,
                    preferCloudSettingsWhenLocalUnchanged = (localRealItems == 0)
                )

                val now = System.currentTimeMillis()
                val updatedSnaps = VaultSnapshotStore.loadForUser(getApplication(), activeUserId)
                supabasePrefs().edit()
                    .putString("sb_hydrated_user_id", activeUserId)
                    .putBoolean("sb_sync_blocked", false)
                    .putLong("sb_last_sync_at", now)
                    .putInt("sb_uploaded_compressed_bytes", downloaded.compressedBytes)
                    .putInt("sb_uploaded_raw_bytes", downloaded.rawBytes)
                    .putInt("sb_cloud_items_count", decodedCloud.totalItemCount.coerceAtLeast(downloaded.itemsCount))
                    .putString("sb_last_hash", downloaded.payloadHash)
                    .putString("sb_storage_backend", downloaded.storageBackend)
                    .apply()

                val sizeLabel = com.example.util.CloudBackupCodec.formatByteSize(downloaded.compressedBytes)
                _supabaseSyncState.update {
                    it.copy(
                        isRestoring = false,
                        lastSyncAt = now,
                        uploadedCompressedBytes = downloaded.compressedBytes,
                        uploadedRawBytes = downloaded.rawBytes,
                        cloudItemsCount = decodedCloud.totalItemCount.coerceAtLeast(downloaded.itemsCount),
                        lastPayloadHash = downloaded.payloadHash,
                        storageBackend = downloaded.storageBackend,
                        isCloudHydrated = true,
                        isSyncBlockedByProtection = false,
                        protectionBannerMessage = null,
                        pendingConflictPrompt = null,
                        availableSnapshots = updatedSnaps,
                        statusMessage = "Restored & smart-merged ${decodedCloud.totalItemCount} cloud items ($sizeLabel, +${mergeRes.addedFromRemoteCount} added)",
                        isError = false
                    )
                }
                refreshBackupSizeEstimate()
            }
        }
    }

    fun backupToGitHubNow() {
        viewModelScope.launch(Dispatchers.IO) {
            backupToGitHubInternal(silentOnSuccess = false)
        }
    }

    private suspend fun backupToGitHubInternal(silentOnSuccess: Boolean) {
        val token = githubPrefs().getString("gh_token", "").orEmpty()
        if (token.isBlank()) {
            _gitHubSyncState.update {
                it.copy(isConnected = false, statusMessage = "Connect GitHub first", isError = true)
            }
            return
        }
        val existingGistId = githubPrefs().getString("gh_gist_id", "").orEmpty()
        _gitHubSyncState.update {
            it.copy(
                isSyncing = true,
                statusMessage = if (silentOnSuccess) it.statusMessage else "Compressing URLs & uploading to Private Gist...",
                isError = false
            )
        }
        val encoded = buildCompressedBackup()
        val uploadResult = GitHubGistSyncService.uploadBackup(
            rawToken = token,
            existingGistId = existingGistId,
            payload = encoded.payload
        )
        if (uploadResult.isSuccess) {
            val res = uploadResult.getOrThrow()
            val now = System.currentTimeMillis()
            githubPrefs().edit()
                .putString("gh_gist_id", res.gistId)
                .putString("gh_gist_html_url", res.htmlUrl)
                .putLong("gh_last_sync_at", now)
                .putInt("gh_last_legacy_bytes", encoded.legacyEstimatedBytes)
                .putInt("gh_last_minified_bytes", encoded.minifiedJsonBytes)
                .putInt("gh_last_compressed_bytes", encoded.compressedBytes)
                .putInt("gh_last_savings_pct", encoded.savingsPercent)
                .apply()

            val sizeLabel = com.example.util.CloudBackupCodec.formatByteSize(encoded.compressedBytes)
            _gitHubSyncState.update {
                it.copy(
                    isSyncing = false,
                    gistId = res.gistId,
                    gistHtmlUrl = res.htmlUrl,
                    lastCloudSyncAt = now,
                    lastEstimatedLegacyBytes = encoded.legacyEstimatedBytes,
                    lastMinifiedBytes = encoded.minifiedJsonBytes,
                    lastCompressedBytes = encoded.compressedBytes,
                    lastSavingsPercent = encoded.savingsPercent,
                    lastStrippedImagesCount = encoded.strippedEmbeddedImagesCount,
                    statusMessage = "Synced $sizeLabel (-${encoded.savingsPercent}% via URL-Only GZIP)",
                    isError = false
                )
            }
        } else {
            _gitHubSyncState.update {
                it.copy(
                    isSyncing = false,
                    statusMessage = uploadResult.exceptionOrNull()?.message ?: "Cloud backup failed",
                    isError = true
                )
            }
        }
    }

    fun restoreFromGitHubNow() {
        viewModelScope.launch(Dispatchers.IO) {
            val token = githubPrefs().getString("gh_token", "").orEmpty()
            if (token.isBlank()) {
                _gitHubSyncState.update {
                    it.copy(isConnected = false, statusMessage = "Connect GitHub first", isError = true)
                }
                return@launch
            }
            val existingGistId = githubPrefs().getString("gh_gist_id", "").orEmpty()
            _gitHubSyncState.update {
                it.copy(isRestoring = true, statusMessage = "Downloading Private Gist backup...", isError = false)
            }
            val downloadResult = GitHubGistSyncService.downloadBackup(token, existingGistId)
            if (downloadResult.isFailure) {
                _gitHubSyncState.update {
                    it.copy(
                        isRestoring = false,
                        statusMessage = downloadResult.exceptionOrNull()?.message ?: "Restore failed",
                        isError = true
                    )
                }
                return@launch
            }

            val downloaded = downloadResult.getOrThrow()
            val importRes = importJsonData(downloaded.content)
            if (importRes.isSuccess) {
                val restoredCount = importRes.getOrDefault(0)
                githubPrefs().edit().putString("gh_gist_id", downloaded.gistId).apply()
                _gitHubSyncState.update {
                    it.copy(
                        isRestoring = false,
                        gistId = downloaded.gistId,
                        statusMessage = "Restored $restoredCount items from Private Gist",
                        isError = false
                    )
                }
                refreshBackupSizeEstimate()
            } else {
                _gitHubSyncState.update {
                    it.copy(
                        isRestoring = false,
                        statusMessage = importRes.exceptionOrNull()?.message ?: "Invalid cloud backup format",
                        isError = true
                    )
                }
            }
        }
    }

    // Ultra-compact URL-Only + GZIP level-9 backup export (valid JSON envelope: {"gv":3,"mode":"url_only_gzip","gz":"..."})
    suspend fun exportDataJson(): String = withContext(Dispatchers.IO) {
        val result = buildCompressedBackup()
        _gitHubSyncState.update {
            it.copy(
                lastEstimatedLegacyBytes = result.legacyEstimatedBytes,
                lastMinifiedBytes = result.minifiedJsonBytes,
                lastCompressedBytes = result.compressedBytes,
                lastSavingsPercent = result.savingsPercent,
                lastStrippedImagesCount = result.strippedEmbeddedImagesCount
            )
        }
        result.payload
    }

    suspend fun importJsonData(
        jsonString: String,
        triggerAutoSync: Boolean = true
    ): Result<Int> = withContext(Dispatchers.IO) {
        try {
            val decodedResult = com.example.util.CloudBackupCodec.decode(jsonString)
            if (decodedResult.isFailure) {
                return@withContext Result.failure(
                    decodedResult.exceptionOrNull() ?: IllegalArgumentException("Invalid backup format")
                )
            }
            val data = decodedResult.getOrThrow()

            if (data.actors.isNotEmpty()) {
                repository.insertActors(data.actors)
            }
            if (data.studios.isNotEmpty()) {
                repository.insertStudios(data.studios)
            }
            if (data.links.isNotEmpty()) {
                repository.insertLinks(data.links)
            }
            if (data.bookmarkedIds.isNotEmpty()) {
                val merged = bookmarkedIds.value + data.bookmarkedIds
                bookmarkedIds.value = merged
                persistBookmarkedIds(merged)
            }
            if (data.savedCatalogScenes.isNotEmpty()) {
                val existingIds = _savedCatalogScenes.value.map { it.id }.toSet()
                val newOnes = data.savedCatalogScenes.filter { it.id !in existingIds }
                val mergedScenes = (_savedCatalogScenes.value + newOnes).distinctBy { it.id }
                _savedCatalogScenes.value = mergedScenes
                persistSavedCatalogScenes(mergedScenes)
            }
            if (data.savedChaturbateModels.isNotEmpty()) {
                val existingNames = _savedChaturbateModels.value.map { it.username.lowercase() }.toSet()
                val newModels = data.savedChaturbateModels.filter { it.username.lowercase() !in existingNames }
                val mergedModels = _savedChaturbateModels.value + newModels
                _savedChaturbateModels.value = mergedModels
                _savedChaturbateUsernames.value = mergedModels.map { it.username.lowercase() }.toSet()
                persistSavedChaturbateModels(mergedModels)
            }
            if (data.historyScenes.isNotEmpty()) {
                val existingIds = _historyScenes.value.map { it.id.lowercase() }.toSet()
                val newHistory = data.historyScenes.filter { it.id.lowercase() !in existingIds }
                val mergedHistory = (_historyScenes.value + newHistory)
                    .distinctBy { it.id.lowercase() }
                    .take(MAX_WATCH_HISTORY_SCENES)
                _historyScenes.value = mergedHistory
                persistHistoryScenes(mergedHistory)
            }
            if (data.savedOnlyhavenCreators.isNotEmpty()) {
                val existingCreatorKeys = _savedOnlyhavenCreators.value.map { "${it.service.lowercase()}_${it.id.lowercase()}" }.toSet()
                val newCreators = data.savedOnlyhavenCreators.filter { "${it.service.lowercase()}_${it.id.lowercase()}" !in existingCreatorKeys }
                val mergedCreators = (_savedOnlyhavenCreators.value + newCreators)
                    .distinctBy { "${it.service.lowercase()}_${it.id.lowercase()}" }
                _savedOnlyhavenCreators.value = mergedCreators
                _savedCreatorKeys.value = mergedCreators.map { "${it.service}_${it.id}" }.toSet()
                persistSavedOnlyhavenCreators(mergedCreators)
            }
            if (data.savedOnlyhavenPosts.isNotEmpty()) {
                fun postKey(p: OnlyhavenSavedPost): String {
                    val s = p.creatorService.lowercase()
                    val pid = p.mediaItem.postId.ifEmpty { p.mediaItem.id }.lowercase()
                    return if (s.isNotEmpty()) "${s}_$pid" else pid.ifEmpty { p.id.lowercase() }
                }
                val existingPostKeys = _savedOnlyhavenPosts.value.map { postKey(it) }.toSet()
                val newPosts = data.savedOnlyhavenPosts.filter { postKey(it) !in existingPostKeys }
                val mergedPosts = (_savedOnlyhavenPosts.value + newPosts).distinctBy { postKey(it) }
                _savedOnlyhavenPosts.value = mergedPosts
                _savedPostKeys.value = mergedPosts.flatMap { post ->
                    val s = post.creatorService
                    val pid = post.mediaItem.postId.ifEmpty { post.mediaItem.id }
                    val id = post.mediaItem.id
                    listOfNotNull(
                        if (s.isNotEmpty()) "${s}_$pid" else null,
                        pid,
                        id,
                        if (s.isNotEmpty()) "${s}_$id" else null,
                        post.id
                    )
                }.toSet()
                persistSavedOnlyhavenPosts(mergedPosts)
            }
            data.uiPrefs?.let { importedUiPrefs ->
                applyRestoredUiPreferences(importedUiPrefs, replaceAll = false)
            }
            data.settings?.let { importedSett ->
                val currentSett = repository.settings.first() ?: settings.value
                val mergedSett = importedSett.copy(
                    id = 1,
                    isPasscodeEnabled = currentSett.isPasscodeEnabled,
                    passcodeHash = currentSett.passcodeHash,
                    realDebridApiKey = importedSett.realDebridApiKey.ifBlank { currentSett.realDebridApiKey },
                    torboxApiKey = importedSett.torboxApiKey.ifBlank { currentSett.torboxApiKey },
                    stashDbApiKey = importedSett.stashDbApiKey.ifBlank { currentSett.stashDbApiKey },
                    javstashApiKey = importedSett.javstashApiKey.ifBlank { currentSett.javstashApiKey },
                    geminiApiKey = importedSett.geminiApiKey.ifBlank { currentSett.geminiApiKey },
                    defaultKeysSeeded = true
                )
                repository.updateSettings(mergedSett)
            }

            refreshBackupSizeEstimate()
            if (triggerAutoSync) {
                scheduleAutoCloudSync()
            }
            Result.success(data.totalItemCount)
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            Result.failure(e)
        }
    }

    fun importSampleDataset(onDone: (Int) -> Unit) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.insertActors(com.example.data.util.SampleTestDataset.sampleActors)
            repository.insertStudios(com.example.data.util.SampleTestDataset.sampleStudios)
            repository.insertLinks(com.example.data.util.SampleTestDataset.sampleScenes)
            withContext(Dispatchers.Main) {
                onDone(com.example.data.util.SampleTestDataset.sampleScenes.size)
            }
        }
    }

    fun clearSampleDataset(onDone: (Int) -> Unit) {
        viewModelScope.launch(Dispatchers.IO) {
            val sceneIds = com.example.data.util.SampleTestDataset.sampleScenes.map { it.id }
            var count = 0
            sceneIds.forEach { id ->
                repository.deleteLinkById(id)
                count++
            }
            withContext(Dispatchers.Main) {
                onDone(count)
            }
        }
    }

    // Torrent Magnet Fetching
    private val _isFetchingMagnet = MutableStateFlow(false)
    val isFetchingMagnet: StateFlow<Boolean> = _isFetchingMagnet.asStateFlow()

    private var fetchMagnetJob: Job? = null

    fun cancelMagnetFetch() {
        fetchMagnetJob?.cancel()
        _isFetchingMagnet.value = false
    }

    suspend fun fetchMagnetInternal(
        title: String,
        selectedActors: List<ActorEntity>,
        selectedStudios: List<StudioEntity>,
        assignedDate: Long?,
        urlHD: String = "",
        url4K: String = ""
    ): com.example.network.torrent.TorrentSearchResult? {
        val cleanTitle = com.example.network.torrent.QueryBuilder.cleanTitle(title)
        val javMatch = com.example.network.torrent.QueryBuilder.extractJavMatch(title)

        val directExtractCandidate = listOf(title, urlHD, url4K)
            .firstOrNull { it.contains("xxxclub.to/torrents/details/", ignoreCase = true) }

        if (directExtractCandidate == null &&
            selectedActors.isEmpty() &&
            selectedStudios.isEmpty() &&
            assignedDate == null &&
            cleanTitle.isBlank() &&
            javMatch == null
        ) return null

        // Step 1: Direct extract shortcut
        if (directExtractCandidate != null) {
            val directUrlMatch = Regex("https?://[^\\s<>\"']*(?:xxxclub\\.to/torrents/details/\\d+[^\\s<>\"']*)")
                .find(directExtractCandidate)?.value ?: directExtractCandidate
            val directRes = com.example.network.torrent.TorrentScraper.directExtract(directUrlMatch, getApplication())
            if (directRes != null && directRes.hasResult) return directRes
        }

        // Step 2: JAV mode
        if (javMatch != null) {
            val sukebeiRes = com.example.network.torrent.TorrentScraper.searchSukebei(javMatch, getApplication())
            return if (sukebeiRes.hasResult) sukebeiRes else null
        }

        // Step 3: XXXClub smart search (western)
        val actorNames = selectedActors.map { it.name }
        val studioNames = selectedStudios.map { it.name }
        val dateStr = com.example.network.torrent.DatePatterns.formatDateStr(assignedDate)
        val datePatterns = com.example.network.torrent.DatePatterns.generatePatterns(
            dateStr = dateStr,
            targetDateMs = assignedDate
        )
        val queries = com.example.network.torrent.QueryBuilder.buildCascadeQueries(
            title = title,
            actors = actorNames,
            studios = studioNames,
            dateStr = dateStr,
            extraSearchText = "$urlHD $url4K".trim()
        )

        val searchRes = com.example.network.torrent.TorrentScraper.executeQueriesLoop(
            queries = queries,
            datePatterns = datePatterns,
            studios = studioNames,
            actors = actorNames,
            context = getApplication()
        )

        return if (searchRes != null && searchRes.hasResult) searchRes else null
    }

    fun fetchMagnet(
        title: String,
        selectedActors: List<ActorEntity>,
        selectedStudios: List<StudioEntity>,
        assignedDate: Long?,
        urlHD: String,
        url4K: String,
        onSuccess: (com.example.network.torrent.TorrentSearchResult) -> Unit,
        onNoResult: () -> Unit,
        onError: (String) -> Unit
    ) {
        fetchMagnetJob?.cancel()

        val cleanTitle = com.example.network.torrent.QueryBuilder.cleanTitle(title)
        val javMatch = com.example.network.torrent.QueryBuilder.extractJavMatch(title)
        val directExtractCandidate = listOf(title, urlHD, url4K)
            .firstOrNull { it.contains("xxxclub.to/torrents/details/", ignoreCase = true) }

        if (directExtractCandidate == null &&
            selectedActors.isEmpty() &&
            selectedStudios.isEmpty() &&
            assignedDate == null &&
            cleanTitle.isBlank() &&
            javMatch == null
        ) {
            onError("Please select a studio, actor, date, or enter a title to search")
            return
        }

        fetchMagnetJob = viewModelScope.launch(Dispatchers.IO) {
            _isFetchingMagnet.value = true
            try {
                val res = fetchMagnetInternal(
                    title = title,
                    selectedActors = selectedActors,
                    selectedStudios = selectedStudios,
                    assignedDate = assignedDate,
                    urlHD = urlHD,
                    url4K = url4K
                )
                withContext(Dispatchers.Main) {
                    if (res != null && res.hasResult) {
                        onSuccess(res)
                    } else {
                        onNoResult()
                    }
                }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                withContext(Dispatchers.Main) {
                    onError("Torrent search failed: ${e.message}")
                }
            } finally {
                _isFetchingMagnet.value = false
            }
        }
    }

    data class CapturedPornhubFormMetadata(
        val title: String?,
        val coverUrl: String?,
        val assignedDateMillis: Long?,
        val firstActorId: String?,
        val firstActorName: String?,
        val studioId: String?,
        val studioName: String = "PornHub"
    )

    fun capturePornhubSceneMetadata(
        url: String,
        onSuccess: (CapturedPornhubFormMetadata) -> Unit,
        onError: (String) -> Unit
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            val isXhamster = com.example.network.XhamsterScraper.isXhamsterUrl(url)
            val sourceLabel = if (isXhamster) "xHamster" else "PornHub"
            try {
                val meta = if (isXhamster) {
                    com.example.network.XhamsterScraper.extractMetadata(url)
                } else {
                    VideoResolvers.extractPornhubMetadata(url)
                }
                if (meta == null || (meta.title.isNullOrBlank() && meta.coverUrl.isNullOrBlank())) {
                    withContext(Dispatchers.Main) {
                        onError("Could not extract metadata from this $sourceLabel link.")
                    }
                    return@launch
                }

                val targetStudioName = meta.studioName.ifBlank { sourceLabel }
                val cleanPerformerName = meta.firstPerformerName?.trim()?.takeIf { it.isNotBlank() }

                // Link only studios/actors already saved by the user; never auto-insert on scene capture
                val currentStudios = repository.allStudios.first()
                val currentActors = repository.allActors.first()
                val resolvedLinks = com.example.data.util.SceneSavePolicy.resolveExistingActorAndStudioForCapture(
                    targetStudioName = targetStudioName,
                    firstPerformerName = cleanPerformerName,
                    existingStudios = currentStudios,
                    existingActors = currentActors
                )

                val result = CapturedPornhubFormMetadata(
                    title = meta.title,
                    coverUrl = meta.coverUrl,
                    assignedDateMillis = meta.uploadDateMillis,
                    firstActorId = resolvedLinks.existingActorId,
                    firstActorName = cleanPerformerName,
                    studioId = resolvedLinks.existingStudioId,
                    studioName = targetStudioName
                )
                withContext(Dispatchers.Main) {
                    onSuccess(result)
                }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                withContext(Dispatchers.Main) {
                    onError("Failed to capture $sourceLabel metadata: ${e.message ?: "Network error"}")
                }
            }
        }
    }

    // Onlyhaven State & Pagination
    private val _onlyhavenCreators = MutableStateFlow<List<OnlyhavenCreator>>(emptyList())
    val onlyhavenCreators: StateFlow<List<OnlyhavenCreator>> = _onlyhavenCreators.asStateFlow()

    private val _onlyhavenSearchQuery = MutableStateFlow("")
    val onlyhavenSearchQuery: StateFlow<String> = _onlyhavenSearchQuery.asStateFlow()

    private val _isOnlyhavenLoading = MutableStateFlow(false)
    val isOnlyhavenLoading: StateFlow<Boolean> = _isOnlyhavenLoading.asStateFlow()

    private val _isOnlyhavenLoadingMore = MutableStateFlow(false)
    val isOnlyhavenLoadingMore: StateFlow<Boolean> = _isOnlyhavenLoadingMore.asStateFlow()

    private val _onlyhavenCanLoadMore = MutableStateFlow(true)
    val onlyhavenCanLoadMore: StateFlow<Boolean> = _onlyhavenCanLoadMore.asStateFlow()

    private val _onlyhavenCurrentPage = MutableStateFlow(1)
    val onlyhavenCurrentPage: StateFlow<Int> = _onlyhavenCurrentPage.asStateFlow()

    private val _onlyhavenErrorMessage = MutableStateFlow<String?>(null)
    val onlyhavenErrorMessage: StateFlow<String?> = _onlyhavenErrorMessage.asStateFlow()

    private val _onlyhavenSortMode = MutableStateFlow(OnlyhavenSortMode.POPULARITY)
    val onlyhavenSortMode: StateFlow<OnlyhavenSortMode> = _onlyhavenSortMode.asStateFlow()

    private var onlyhavenSearchJob: Job? = null

    fun setOnlyhavenSortMode(sortMode: OnlyhavenSortMode) {
        if (_onlyhavenSortMode.value != sortMode) {
            _onlyhavenSortMode.value = sortMode
            _onlyhavenCreators.value = emptyList()
            loadOnlyhavenCreators(
                query = _onlyhavenSearchQuery.value,
                sort = sortMode.apiValue,
                page = 1,
                append = false
            )
        }
    }

    fun setOnlyhavenSearchQuery(query: String) {
        _onlyhavenSearchQuery.value = query
        loadOnlyhavenCreators(query = query, page = 1, append = false, isUserTyping = true)
    }

    fun loadOnlyhavenCreators(
        query: String = _onlyhavenSearchQuery.value,
        sort: String = _onlyhavenSortMode.value.apiValue,
        page: Int = 1,
        append: Boolean = false,
        isUserTyping: Boolean = false
    ) {
        if (!append) {
            onlyhavenSearchJob?.cancel()
        }
        onlyhavenSearchJob = viewModelScope.launch(Dispatchers.IO) {
            if (isUserTyping && query.isNotBlank()) {
                delay(350L) // Debounce rapid keystrokes
            }
            if (append) {
                _isOnlyhavenLoadingMore.value = true
            } else {
                _isOnlyhavenLoading.value = true
                _onlyhavenErrorMessage.value = null
            }

            try {
                val results = OnlyhavenScraper.getCreators(
                    page = page,
                    query = query,
                    sort = sort,
                    gender = OnlyhavenScraper.DEFAULT_GENDER
                )
                if (append) {
                    val existingIds = _onlyhavenCreators.value.map { "${it.service}_${it.id}" }.toSet()
                    val newUnique = results.filter { "${it.service}_${it.id}" !in existingIds }
                    _onlyhavenCreators.value = _onlyhavenCreators.value + newUnique
                } else {
                    _onlyhavenCreators.value = results
                }
                _onlyhavenCurrentPage.value = page
                _onlyhavenCanLoadMore.value = results.isNotEmpty()
                _onlyhavenErrorMessage.value = null
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                android.util.Log.e("MainViewModel", "Error fetching Onlyhaven creators", e)
                if (!append) {
                    _onlyhavenErrorMessage.value = e.message ?: "Failed to connect to Onlyhaven"
                }
            } finally {
                _isOnlyhavenLoading.value = false
                _isOnlyhavenLoadingMore.value = false
            }
        }
    }

    // Onlyhaven Popular Posts State & Pagination (Gender defaults to Women silently per site filter)
    private val _onlyhavenPopularPosts = MutableStateFlow<List<OnlyhavenPopularPost>>(emptyList())
    val onlyhavenPopularPosts: StateFlow<List<OnlyhavenPopularPost>> = _onlyhavenPopularPosts.asStateFlow()

    private val _isOnlyhavenPopularLoading = MutableStateFlow(false)
    val isOnlyhavenPopularLoading: StateFlow<Boolean> = _isOnlyhavenPopularLoading.asStateFlow()

    private val _isOnlyhavenPopularLoadingMore = MutableStateFlow(false)
    val isOnlyhavenPopularLoadingMore: StateFlow<Boolean> = _isOnlyhavenPopularLoadingMore.asStateFlow()

    private val _onlyhavenPopularCanLoadMore = MutableStateFlow(true)
    val onlyhavenPopularCanLoadMore: StateFlow<Boolean> = _onlyhavenPopularCanLoadMore.asStateFlow()

    private val _onlyhavenPopularCurrentPage = MutableStateFlow(1)
    val onlyhavenPopularCurrentPage: StateFlow<Int> = _onlyhavenPopularCurrentPage.asStateFlow()

    private val _onlyhavenPopularErrorMessage = MutableStateFlow<String?>(null)
    val onlyhavenPopularErrorMessage: StateFlow<String?> = _onlyhavenPopularErrorMessage.asStateFlow()

    private val _onlyhavenPopularPeriod = MutableStateFlow(OnlyhavenPopularPeriod.DAY)
    val onlyhavenPopularPeriod: StateFlow<OnlyhavenPopularPeriod> = _onlyhavenPopularPeriod.asStateFlow()

    private val _onlyhavenPopularService = MutableStateFlow(OnlyhavenServiceFilter.ALL)
    val onlyhavenPopularService: StateFlow<OnlyhavenServiceFilter> = _onlyhavenPopularService.asStateFlow()

    private val _onlyhavenPopularType = MutableStateFlow(OnlyhavenPostTypeFilter.ALL)
    val onlyhavenPopularType: StateFlow<OnlyhavenPostTypeFilter> = _onlyhavenPopularType.asStateFlow()

    private val _onlyhavenPopularDate = MutableStateFlow("")
    val onlyhavenPopularDate: StateFlow<String> = _onlyhavenPopularDate.asStateFlow()

    private val _onlyhavenPopularMinDate = MutableStateFlow<String?>(null)
    val onlyhavenPopularMinDate: StateFlow<String?> = _onlyhavenPopularMinDate.asStateFlow()

    private val _onlyhavenPopularMaxDate = MutableStateFlow<String?>(null)
    val onlyhavenPopularMaxDate: StateFlow<String?> = _onlyhavenPopularMaxDate.asStateFlow()

    private val _onlyhavenPopularTotalCount = MutableStateFlow(0)
    val onlyhavenPopularTotalCount: StateFlow<Int> = _onlyhavenPopularTotalCount.asStateFlow()

    private val _onlyhavenPopularUncappedCount = MutableStateFlow(0)
    val onlyhavenPopularUncappedCount: StateFlow<Int> = _onlyhavenPopularUncappedCount.asStateFlow()

    private var onlyhavenPopularJob: Job? = null

    fun setOnlyhavenPopularPeriod(period: OnlyhavenPopularPeriod) {
        if (_onlyhavenPopularPeriod.value != period) {
            _onlyhavenPopularPeriod.value = period
            _onlyhavenPopularDate.value = ""
            _onlyhavenPopularPosts.value = emptyList()
            loadOnlyhavenPopularPosts(page = 1, append = false)
        }
    }

    fun setOnlyhavenPopularService(service: OnlyhavenServiceFilter) {
        if (_onlyhavenPopularService.value != service) {
            _onlyhavenPopularService.value = service
            _onlyhavenPopularPosts.value = emptyList()
            loadOnlyhavenPopularPosts(page = 1, append = false)
        }
    }

    fun setOnlyhavenPopularType(type: OnlyhavenPostTypeFilter) {
        if (_onlyhavenPopularType.value != type) {
            _onlyhavenPopularType.value = type
            _onlyhavenPopularPosts.value = emptyList()
            loadOnlyhavenPopularPosts(page = 1, append = false)
        }
    }

    fun resetOnlyhavenPopularFilters() {
        val alreadyDefault = _onlyhavenPopularPeriod.value == OnlyhavenPopularPeriod.DAY &&
            _onlyhavenPopularService.value == OnlyhavenServiceFilter.ALL &&
            _onlyhavenPopularType.value == OnlyhavenPostTypeFilter.ALL &&
            _onlyhavenPopularDate.value.isEmpty()
        _onlyhavenPopularPeriod.value = OnlyhavenPopularPeriod.DAY
        _onlyhavenPopularService.value = OnlyhavenServiceFilter.ALL
        _onlyhavenPopularType.value = OnlyhavenPostTypeFilter.ALL
        _onlyhavenPopularDate.value = ""
        if (!alreadyDefault) {
            _onlyhavenPopularPosts.value = emptyList()
            loadOnlyhavenPopularPosts(page = 1, append = false)
        }
    }

    fun stepOnlyhavenPopularDate(delta: Int) {
        val currentRaw = _onlyhavenPopularDate.value.ifBlank {
            _onlyhavenPopularMaxDate.value ?: currentUtcDateString()
        }
        val nextDate = computeSteppedPopularDate(
            currentDateStr = currentRaw,
            period = _onlyhavenPopularPeriod.value,
            delta = delta
        ) ?: return
        val minBound = _onlyhavenPopularMinDate.value
        val maxBound = _onlyhavenPopularMaxDate.value ?: currentUtcDateString()
        if (delta < 0 && minBound != null && nextDate < minBound && !isPeriodInRangeForMin(nextDate, _onlyhavenPopularPeriod.value, minBound)) {
            return
        }
        if (delta > 0 && nextDate > maxBound) {
            return
        }
        _onlyhavenPopularDate.value = nextDate
        _onlyhavenPopularPosts.value = emptyList()
        loadOnlyhavenPopularPosts(page = 1, append = false)
    }

    private fun currentUtcDateString(): String {
        val sdf = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US)
        sdf.timeZone = java.util.TimeZone.getTimeZone("UTC")
        return sdf.format(java.util.Date())
    }

    private fun isPeriodInRangeForMin(periodStartStr: String, period: OnlyhavenPopularPeriod, minStr: String): Boolean {
        return try {
            val sdf = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US)
            sdf.timeZone = java.util.TimeZone.getTimeZone("UTC")
            val start = sdf.parse(periodStartStr) ?: return false
            val min = sdf.parse(minStr) ?: return false
            val cal = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC"))
            cal.time = start
            when (period) {
                OnlyhavenPopularPeriod.DAY -> cal.add(java.util.Calendar.DAY_OF_MONTH, 1)
                OnlyhavenPopularPeriod.WEEK -> cal.add(java.util.Calendar.DAY_OF_MONTH, 7)
                OnlyhavenPopularPeriod.MONTH -> cal.add(java.util.Calendar.MONTH, 1)
            }
            cal.time.after(min)
        } catch (_: Exception) {
            false
        }
    }

    private fun computeSteppedPopularDate(
        currentDateStr: String,
        period: OnlyhavenPopularPeriod,
        delta: Int
    ): String? {
        return try {
            val sdf = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US)
            sdf.timeZone = java.util.TimeZone.getTimeZone("UTC")
            val date = sdf.parse(currentDateStr) ?: return null
            val cal = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC"))
            cal.time = date
            when (period) {
                OnlyhavenPopularPeriod.DAY -> cal.add(java.util.Calendar.DAY_OF_MONTH, delta)
                OnlyhavenPopularPeriod.WEEK -> cal.add(java.util.Calendar.DAY_OF_MONTH, delta * 7)
                OnlyhavenPopularPeriod.MONTH -> {
                    cal.set(java.util.Calendar.DAY_OF_MONTH, 1)
                    cal.add(java.util.Calendar.MONTH, delta)
                }
            }
            sdf.format(cal.time)
        } catch (_: Exception) {
            null
        }
    }

    fun loadOnlyhavenPopularPosts(
        page: Int = 1,
        append: Boolean = false
    ) {
        if (!append) {
            onlyhavenPopularJob?.cancel()
        }
        onlyhavenPopularJob = viewModelScope.launch(Dispatchers.IO) {
            if (append) {
                _isOnlyhavenPopularLoadingMore.value = true
            } else {
                _isOnlyhavenPopularLoading.value = true
                _onlyhavenPopularErrorMessage.value = null
            }

            try {
                val result = OnlyhavenScraper.getPopularPosts(
                    page = page,
                    limit = 40,
                    period = _onlyhavenPopularPeriod.value,
                    service = _onlyhavenPopularService.value,
                    type = _onlyhavenPopularType.value,
                    date = _onlyhavenPopularDate.value,
                    gender = OnlyhavenScraper.DEFAULT_GENDER
                )
                if (append) {
                    val existingKeys = _onlyhavenPopularPosts.value.map { "${it.creator.service}_${it.mediaItem.postId}" }.toSet()
                    val newUnique = result.posts.filter { "${it.creator.service}_${it.mediaItem.postId}" !in existingKeys }
                    _onlyhavenPopularPosts.value = _onlyhavenPopularPosts.value + newUnique
                } else {
                    _onlyhavenPopularPosts.value = result.posts.distinctBy { "${it.creator.service}_${it.mediaItem.postId}" }
                }
                _onlyhavenPopularCurrentPage.value = page
                _onlyhavenPopularTotalCount.value = result.total
                _onlyhavenPopularUncappedCount.value = result.uncapped
                if (result.date.isNotBlank()) {
                    _onlyhavenPopularDate.value = result.date
                }
                if (result.minDate != null) {
                    _onlyhavenPopularMinDate.value = result.minDate
                }
                if (result.maxDate != null) {
                    _onlyhavenPopularMaxDate.value = result.maxDate
                }
                _onlyhavenPopularCanLoadMore.value = result.posts.isNotEmpty() && _onlyhavenPopularPosts.value.size < result.total
                _onlyhavenPopularErrorMessage.value = null
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                android.util.Log.e("MainViewModel", "Error fetching Onlyhaven popular posts", e)
                if (!append) {
                    _onlyhavenPopularErrorMessage.value = e.message ?: "Failed to load popular posts"
                }
            } finally {
                _isOnlyhavenPopularLoading.value = false
                _isOnlyhavenPopularLoadingMore.value = false
            }
        }
    }

    // In-memory cache for Onlyhaven Creator Details so rotating or navigating back/forth is instant
    private val onlyhavenCreatorMediaCache = ConcurrentHashMap<String, Pair<OnlyhavenCreator, List<OnlyhavenMediaItem>>>()

    fun getCachedOnlyhavenCreatorDetails(creatorKey: String): Pair<OnlyhavenCreator, List<OnlyhavenMediaItem>>? {
        return onlyhavenCreatorMediaCache[creatorKey]
    }

    fun putCachedOnlyhavenCreatorDetails(
        creatorKey: String,
        creator: OnlyhavenCreator,
        mediaItems: List<OnlyhavenMediaItem>
    ) {
        onlyhavenCreatorMediaCache[creatorKey] = creator to mediaItems
    }

    // Saved Onlyhaven Creators

    private fun loadSavedOnlyhavenCreators() {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val prefs = getApplication<Application>().getSharedPreferences("onlyhaven_saved_creators_prefs", Context.MODE_PRIVATE)
                val jsonStr = prefs.getString("saved_creators_json", null)
                if (!jsonStr.isNullOrBlank()) {
                    val jsonArray = JSONArray(jsonStr)
                    val list = mutableListOf<OnlyhavenCreator>()
                    for (i in 0 until jsonArray.length()) {
                        val obj = jsonArray.getJSONObject(i)
                        list.add(
                            OnlyhavenCreator(
                                id = obj.optString("id"),
                                name = obj.optString("name"),
                                displayName = obj.optString("displayName"),
                                service = obj.optString("service"),
                                profileUrl = obj.optString("profileUrl"),
                                avatarUrl = obj.optString("avatarUrl"),
                                headerUrl = obj.optString("headerUrl"),
                                postCount = obj.optInt("postCount", 0),
                                videoCount = obj.optInt("videoCount", 0),
                                imageCount = obj.optInt("imageCount", 0),
                                savedAt = obj.optLong("savedAt", System.currentTimeMillis() - i * 1000L)
                            )
                        )
                    }
                    _savedOnlyhavenCreators.value = list
                    _savedCreatorKeys.value = list.map { "${it.service}_${it.id}" }.toSet()
                }
            } catch (e: Exception) {
                android.util.Log.e("MainViewModel", "Error loading saved creators", e)
            } finally {
                onlyhavenCreatorsHydratedSignal.complete(Unit)
            }
        }
    }

    private fun persistSavedOnlyhavenCreators(list: List<OnlyhavenCreator>) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val prefs = getApplication<Application>().getSharedPreferences("onlyhaven_saved_creators_prefs", Context.MODE_PRIVATE)
                val jsonArray = JSONArray()
                for (c in list) {
                    val obj = JSONObject()
                    obj.put("id", c.id)
                    obj.put("name", c.name)
                    obj.put("displayName", c.displayName)
                    obj.put("service", c.service)
                    obj.put("profileUrl", c.profileUrl)
                    obj.put("avatarUrl", c.avatarUrl)
                    obj.put("headerUrl", c.headerUrl)
                    obj.put("postCount", c.postCount)
                    obj.put("videoCount", c.videoCount)
                    obj.put("imageCount", c.imageCount)
                    obj.put("savedAt", c.savedAt)
                    jsonArray.put(obj)
                }
                prefs.edit().putString("saved_creators_json", jsonArray.toString()).apply()
            } catch (e: Exception) {
                android.util.Log.e("MainViewModel", "Error saving creators", e)
            }
        }
    }

    fun toggleSaveOnlyhavenCreator(creator: OnlyhavenCreator) {
        val key = "${creator.service}_${creator.id}"
        val current = _savedOnlyhavenCreators.value
        val exists = current.any { "${it.service}_${it.id}" == key || (it.id == creator.id && it.service == creator.service) }
        val updated = if (exists) {
            current.filterNot { "${it.service}_${it.id}" == key || (it.id == creator.id && it.service == creator.service) }
        } else {
            val entry = creator.copy(savedAt = System.currentTimeMillis())
            listOf(entry) + current
        }
        _savedOnlyhavenCreators.value = updated
        _savedCreatorKeys.value = updated.map { "${it.service}_${it.id}" }.toSet()
        persistSavedOnlyhavenCreators(updated)
        scheduleAutoCloudSync()
    }

    fun isCreatorSaved(creator: OnlyhavenCreator): Boolean {
        val key = "${creator.service}_${creator.id}"
        return _savedCreatorKeys.value.contains(key) || _savedOnlyhavenCreators.value.any { it.id == creator.id && it.service == creator.service }
    }

    private fun loadSavedOnlyhavenPosts() {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val prefs = getApplication<Application>().getSharedPreferences("onlyhaven_saved_posts_prefs", Context.MODE_PRIVATE)
                val jsonStr = prefs.getString("saved_posts_json", null)
                if (!jsonStr.isNullOrBlank()) {
                    val jsonArray = JSONArray(jsonStr)
                    val list = mutableListOf<OnlyhavenSavedPost>()
                    for (i in 0 until jsonArray.length()) {
                        val obj = jsonArray.getJSONObject(i)
                        val mediaObj = obj.optJSONObject("mediaItem") ?: continue
                        val mediaItem = jsonToMediaItem(mediaObj)
                        list.add(
                            OnlyhavenSavedPost(
                                id = obj.optString("id", mediaItem.id),
                                mediaItem = mediaItem,
                                creatorId = obj.optString("creatorId"),
                                creatorName = obj.optString("creatorName"),
                                creatorDisplayName = obj.optString("creatorDisplayName"),
                                creatorService = obj.optString("creatorService"),
                                creatorAvatarUrl = obj.optString("creatorAvatarUrl"),
                                savedAt = obj.optLong("savedAt", System.currentTimeMillis())
                            )
                        )
                    }
                    _savedOnlyhavenPosts.value = list
                    _savedPostKeys.value = list.flatMap { post ->
                        val s = post.creatorService
                        val pid = post.mediaItem.postId.ifEmpty { post.mediaItem.id }
                        val id = post.mediaItem.id
                        listOfNotNull(
                            if (s.isNotEmpty()) "${s}_$pid" else null,
                            pid,
                            id,
                            if (s.isNotEmpty()) "${s}_$id" else null,
                            post.id
                        )
                    }.toSet()
                }
            } catch (e: Exception) {
                android.util.Log.e("MainViewModel", "Error loading saved posts", e)
            } finally {
                onlyhavenPostsHydratedSignal.complete(Unit)
            }
        }
    }

    private fun persistSavedOnlyhavenPosts(list: List<OnlyhavenSavedPost>) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val prefs = getApplication<Application>().getSharedPreferences("onlyhaven_saved_posts_prefs", Context.MODE_PRIVATE)
                val jsonArray = JSONArray()
                for (p in list) {
                    val obj = JSONObject()
                    obj.put("id", p.id)
                    obj.put("creatorId", p.creatorId)
                    obj.put("creatorName", p.creatorName)
                    obj.put("creatorDisplayName", p.creatorDisplayName)
                    obj.put("creatorService", p.creatorService)
                    obj.put("creatorAvatarUrl", p.creatorAvatarUrl)
                    obj.put("savedAt", p.savedAt)
                    obj.put("mediaItem", mediaItemToJson(p.mediaItem))
                    jsonArray.put(obj)
                }
                prefs.edit().putString("saved_posts_json", jsonArray.toString()).apply()
            } catch (e: Exception) {
                android.util.Log.e("MainViewModel", "Error saving posts", e)
            }
        }
    }

    fun toggleSaveOnlyhavenPost(mediaItem: OnlyhavenMediaItem, creator: OnlyhavenCreator? = null) {
        val service = creator?.service ?: ""
        val postId = mediaItem.postId.ifEmpty { mediaItem.id }
        val targetKey = if (service.isNotEmpty()) "${service}_$postId" else postId

        val current = _savedOnlyhavenPosts.value
        val exists = current.any {
            val s = it.creatorService
            val pid = it.mediaItem.postId.ifEmpty { it.mediaItem.id }
            val k = if (s.isNotEmpty()) "${s}_$pid" else pid
            k == targetKey || pid == postId || it.id == targetKey || it.id == postId
        }

        val updated = if (exists) {
            current.filterNot {
                val s = it.creatorService
                val pid = it.mediaItem.postId.ifEmpty { it.mediaItem.id }
                val k = if (s.isNotEmpty()) "${s}_$pid" else pid
                k == targetKey || pid == postId || it.id == targetKey || it.id == postId
            }
        } else {
            val newEntry = OnlyhavenSavedPost(
                id = targetKey,
                mediaItem = mediaItem,
                creatorId = creator?.id ?: "",
                creatorName = creator?.name ?: "",
                creatorDisplayName = creator?.displayName ?: creator?.name ?: "",
                creatorService = creator?.service ?: "",
                creatorAvatarUrl = creator?.avatarUrl ?: "",
                savedAt = System.currentTimeMillis()
            )
            listOf(newEntry) + current
        }

        _savedOnlyhavenPosts.value = updated
        _savedPostKeys.value = updated.flatMap { post ->
            val s = post.creatorService
            val pid = post.mediaItem.postId.ifEmpty { post.mediaItem.id }
            val id = post.mediaItem.id
            listOfNotNull(
                if (s.isNotEmpty()) "${s}_$pid" else null,
                pid,
                id,
                if (s.isNotEmpty()) "${s}_$id" else null,
                post.id
            )
        }.toSet()
        persistSavedOnlyhavenPosts(updated)
        scheduleAutoCloudSync()
    }

    fun isPostSaved(mediaItem: OnlyhavenMediaItem, service: String = ""): Boolean {
        val postId = mediaItem.postId.ifEmpty { mediaItem.id }
        val key = if (service.isNotEmpty()) "${service}_$postId" else postId
        val idKey = if (service.isNotEmpty()) "${service}_${mediaItem.id}" else mediaItem.id
        return _savedPostKeys.value.contains(key) ||
                _savedPostKeys.value.contains(postId) ||
                _savedPostKeys.value.contains(idKey) ||
                _savedPostKeys.value.contains(mediaItem.id) ||
                _savedOnlyhavenPosts.value.any {
                    val s = it.creatorService
                    val pid = it.mediaItem.postId.ifEmpty { it.mediaItem.id }
                    (if (s.isNotEmpty()) "${s}_$pid" else pid) == key || pid == postId || it.mediaItem.id == mediaItem.id || it.id == key
                }
    }

    private fun mediaItemToJson(item: OnlyhavenMediaItem): JSONObject {
        val obj = JSONObject()
        obj.put("id", item.id)
        obj.put("sha256", item.sha256)
        obj.put("kind", item.kind)
        obj.put("mimeType", item.mimeType)
        obj.put("originalFilename", item.originalFilename)
        obj.put("width", item.width)
        obj.put("height", item.height)
        if (item.durationMs != null) obj.put("durationMs", item.durationMs)
        obj.put("thumbnailUrl", item.thumbnailUrl)
        obj.put("originalUrl", item.originalUrl)
        if (item.postCaption != null) obj.put("postCaption", item.postCaption)
        obj.put("postId", item.postId)
        if (item.postAttachments.isNotEmpty()) {
            val arr = JSONArray()
            for (att in item.postAttachments) {
                val attObj = JSONObject()
                attObj.put("id", att.id)
                attObj.put("sha256", att.sha256)
                attObj.put("kind", att.kind)
                attObj.put("mimeType", att.mimeType)
                attObj.put("originalFilename", att.originalFilename)
                attObj.put("width", att.width)
                attObj.put("height", att.height)
                if (att.durationMs != null) attObj.put("durationMs", att.durationMs)
                attObj.put("thumbnailUrl", att.thumbnailUrl)
                attObj.put("originalUrl", att.originalUrl)
                arr.put(attObj)
            }
            obj.put("postAttachments", arr)
        }
        return obj
    }

    private fun jsonToMediaItem(obj: JSONObject): OnlyhavenMediaItem {
        val attList = mutableListOf<OnlyhavenMediaItem>()
        val arr = obj.optJSONArray("postAttachments")
        if (arr != null) {
            for (i in 0 until arr.length()) {
                val a = arr.getJSONObject(i)
                attList.add(
                    OnlyhavenMediaItem(
                        id = a.optString("id"),
                        sha256 = a.optString("sha256"),
                        kind = a.optString("kind", "image"),
                        mimeType = a.optString("mimeType", "image/jpeg"),
                        originalFilename = a.optString("originalFilename"),
                        width = a.optInt("width", 0),
                        height = a.optInt("height", 0),
                        durationMs = if (a.has("durationMs") && !a.isNull("durationMs")) a.optLong("durationMs") else null,
                        thumbnailUrl = a.optString("thumbnailUrl"),
                        originalUrl = a.optString("originalUrl").replace("e1.cum.st", "cdn.cum.st")
                    )
                )
            }
        }
        return OnlyhavenMediaItem(
            id = obj.optString("id"),
            sha256 = obj.optString("sha256"),
            kind = obj.optString("kind", "image"),
            mimeType = obj.optString("mimeType", "image/jpeg"),
            originalFilename = obj.optString("originalFilename"),
            width = obj.optInt("width", 0),
            height = obj.optInt("height", 0),
            durationMs = if (obj.has("durationMs") && !obj.isNull("durationMs")) obj.optLong("durationMs") else null,
            thumbnailUrl = obj.optString("thumbnailUrl"),
            originalUrl = obj.optString("originalUrl").replace("e1.cum.st", "cdn.cum.st"),
            postCaption = if (obj.has("postCaption") && !obj.isNull("postCaption")) obj.optString("postCaption") else null,
            postId = obj.optString("postId"),
            postAttachments = attList
        )
    }

    // ==========================================
    // KANIME / HSTREAM STATE & ACTIONS
    // ==========================================
    data class KanimeCatalogFeedState(
        val items: List<com.example.network.KstreamMediaItem> = emptyList(),
        val isLoading: Boolean = false,
        val isLoadingMore: Boolean = false,
        val error: String? = null,
        val currentPage: Int = 1,
        val canLoadMore: Boolean = true
    )

    private val _kanimeCatalogStates = MutableStateFlow<Map<com.example.network.KanimeSortOrder, KanimeCatalogFeedState>>(emptyMap())
    val kanimeCatalogStates: StateFlow<Map<com.example.network.KanimeSortOrder, KanimeCatalogFeedState>> = _kanimeCatalogStates.asStateFlow()

    private val _kanimeFeed = MutableStateFlow<List<com.example.network.KstreamMediaItem>>(emptyList())
    val kanimeFeed: StateFlow<List<com.example.network.KstreamMediaItem>> = _kanimeFeed.asStateFlow()

    private val _kanimeSortOrder = MutableStateFlow(com.example.network.KanimeSortOrder.RECENTLY_UPLOADED)
    val kanimeSortOrder: StateFlow<com.example.network.KanimeSortOrder> = _kanimeSortOrder.asStateFlow()

    private val _kanimeSearchQuery = MutableStateFlow("")
    val kanimeSearchQuery: StateFlow<String> = _kanimeSearchQuery.asStateFlow()

    private val _isKanimeLoading = MutableStateFlow(false)
    val isKanimeLoading: StateFlow<Boolean> = _isKanimeLoading.asStateFlow()

    private val _isKanimeLoadingMore = MutableStateFlow(false)
    val isKanimeLoadingMore: StateFlow<Boolean> = _isKanimeLoadingMore.asStateFlow()

    private val _kanimeError = MutableStateFlow<String?>(null)
    val kanimeError: StateFlow<String?> = _kanimeError.asStateFlow()

    private val _kanimeCurrentPage = MutableStateFlow(1)

    private val _kanimeCanLoadMore = MutableStateFlow(true)
    val kanimeCanLoadMore: StateFlow<Boolean> = _kanimeCanLoadMore.asStateFlow()

    private val kanimeCatalogJobs = ConcurrentHashMap<com.example.network.KanimeSortOrder, Job>()
    private val kanimeCatalogLoadMoreJobs = ConcurrentHashMap<com.example.network.KanimeSortOrder, Job>()
    private var kanimeJob: Job? = null
    private var kanimeLoadMoreJob: Job? = null
    private var kanimeStreamJob: Job? = null

    private fun updateKanimeCatalogState(
        order: com.example.network.KanimeSortOrder,
        transform: (KanimeCatalogFeedState) -> KanimeCatalogFeedState
    ) {
        _kanimeCatalogStates.update { currentMap ->
            val current = currentMap[order] ?: KanimeCatalogFeedState()
            currentMap + (order to transform(current))
        }
    }

    fun loadAllKanimeCatalogs(forceRefresh: Boolean = false) {
        com.example.network.KanimeSortOrder.entries.forEach { order ->
            loadKanimeCatalog(order = order, forceRefresh = forceRefresh)
        }
    }

    fun loadKanimeCatalog(
        order: com.example.network.KanimeSortOrder,
        forceRefresh: Boolean = false
    ) {
        val current = _kanimeCatalogStates.value[order] ?: KanimeCatalogFeedState()
        if (!forceRefresh && (current.items.isNotEmpty() || current.isLoading)) return

        kanimeCatalogJobs[order]?.cancel()
        kanimeCatalogLoadMoreJobs[order]?.cancel()
        updateKanimeCatalogState(order) {
            it.copy(
                isLoading = true,
                isLoadingMore = false,
                error = null,
                currentPage = 1,
                canLoadMore = true
            )
        }

        kanimeCatalogJobs[order] = viewModelScope.launch(Dispatchers.IO) {
            try {
                val items = com.example.network.kstreamScraper.getFeed(
                    page = 1,
                    query = "",
                    order = order.apiValue
                )
                val seenIds = mutableSetOf<String>()
                val seenKeys = mutableSetOf<String>()
                val deduped = items.filter { item ->
                    seenIds.add(item.id) && seenKeys.add(normalizeKanimeDedupeKey(item))
                }
                updateKanimeCatalogState(order) {
                    it.copy(
                        items = deduped,
                        isLoading = false,
                        error = if (deduped.isEmpty()) "No content available" else null,
                        currentPage = 1,
                        canLoadMore = items.isNotEmpty()
                    )
                }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                updateKanimeCatalogState(order) {
                    it.copy(
                        isLoading = false,
                        error = e.message ?: "Failed to load ${order.displayName}"
                    )
                }
            }
        }
    }

    fun loadMoreKanimeCatalog(order: com.example.network.KanimeSortOrder) {
        val current = _kanimeCatalogStates.value[order] ?: return
        if (current.isLoading || current.isLoadingMore || !current.canLoadMore) return

        updateKanimeCatalogState(order) { it.copy(isLoadingMore = true) }

        kanimeCatalogLoadMoreJobs[order] = viewModelScope.launch(Dispatchers.IO) {
            try {
                var candidatePage = current.currentPage + 1
                var attempts = 0
                val maxAttempts = 3

                while (attempts < maxAttempts) {
                    attempts++
                    val newItems = com.example.network.kstreamScraper.getFeed(
                        page = candidatePage,
                        query = "",
                        order = order.apiValue
                    )
                    if (newItems.isEmpty()) {
                        updateKanimeCatalogState(order) {
                            it.copy(canLoadMore = false, isLoadingMore = false)
                        }
                        return@launch
                    }

                    val latestItems = _kanimeCatalogStates.value[order]?.items.orEmpty()
                    val existingIds = latestItems.map { it.id }.toMutableSet()
                    val existingTitleKeys = latestItems.map { normalizeKanimeDedupeKey(it) }.toMutableSet()
                    val filtered = newItems.filter { item ->
                        existingIds.add(item.id) && existingTitleKeys.add(normalizeKanimeDedupeKey(item))
                    }

                    if (filtered.isNotEmpty()) {
                        updateKanimeCatalogState(order) { state ->
                            val ids = state.items.map { it.id }.toMutableSet()
                            val keys = state.items.map { normalizeKanimeDedupeKey(it) }.toMutableSet()
                            val uniqueToAppend = newItems.filter { item ->
                                ids.add(item.id) && keys.add(normalizeKanimeDedupeKey(item))
                            }
                            state.copy(
                                items = state.items + uniqueToAppend,
                                currentPage = candidatePage,
                                isLoadingMore = false,
                                canLoadMore = true
                            )
                        }
                        return@launch
                    } else {
                        updateKanimeCatalogState(order) { it.copy(currentPage = candidatePage) }
                        candidatePage++
                    }
                }
                updateKanimeCatalogState(order) { it.copy(isLoadingMore = false) }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                android.util.Log.e("MainViewModel", "Failed to load more Kanime (${order.displayName}): ${e.message}", e)
                updateKanimeCatalogState(order) { it.copy(isLoadingMore = false) }
            }
        }
    }

    fun openKanimeCatalog(order: com.example.network.KanimeSortOrder) {
        loadKanimeCatalog(order = order, forceRefresh = false)
        navigateTo(ScreenState.KanimeCatalog(order))
    }

    fun setKanimeSortOrder(order: com.example.network.KanimeSortOrder) {
        if (_kanimeSortOrder.value == order) return
        _kanimeSortOrder.value = order
        loadKanimeFeed(forceRefresh = true)
    }

    fun setKanimeSearchQuery(query: String) {
        val clean = query.trim()
        if (_kanimeSearchQuery.value == clean) return
        _kanimeSearchQuery.value = clean
        if (clean.isEmpty()) {
            kanimeJob?.cancel()
            kanimeLoadMoreJob?.cancel()
            _kanimeFeed.value = emptyList()
            _isKanimeLoading.value = false
            _isKanimeLoadingMore.value = false
            _kanimeError.value = null
            _kanimeCurrentPage.value = 1
            _kanimeCanLoadMore.value = true
        } else {
            loadKanimeFeed(forceRefresh = true)
        }
    }

    fun loadKanimeFeed(forceRefresh: Boolean = false) {
        if (!forceRefresh && _kanimeFeed.value.isNotEmpty()) return

        kanimeJob?.cancel()
        kanimeLoadMoreJob?.cancel()
        _isKanimeLoading.value = true
        _kanimeError.value = null
        _kanimeCurrentPage.value = 1
        _kanimeCanLoadMore.value = true

        val order = _kanimeSortOrder.value.apiValue
        val query = _kanimeSearchQuery.value

        kanimeJob = viewModelScope.launch(Dispatchers.IO) {
            try {
                val items = com.example.network.kstreamScraper.getFeed(
                    page = 1,
                    query = query,
                    order = order
                )
                val seenIds = mutableSetOf<String>()
                val seenKeys = mutableSetOf<String>()
                val deduped = items.filter { item ->
                    seenIds.add(item.id) && seenKeys.add(normalizeKanimeDedupeKey(item))
                }
                _kanimeFeed.value = deduped
                _kanimeCanLoadMore.value = items.isNotEmpty()
                _isKanimeLoading.value = false
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                _kanimeError.value = e.message ?: "Failed to load Kanime feed"
                _isKanimeLoading.value = false
            }
        }
    }

    private fun normalizeKanimeDedupeKey(item: com.example.network.KstreamMediaItem): String {
        val cleanTitle = item.title
            .replace(Regex("""\s*-\s*Episode\s*\d+.*$""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""\s+Episode\s*\d+.*$""", RegexOption.IGNORE_CASE), "")
            .lowercase()
            .replace(Regex("""[^a-z0-9]+"""), "")
        val epNum = com.example.network.kstreamScraper.extractEpNumber(item.episodeUrl)
        return "${cleanTitle}_ep_$epNum"
    }

    fun loadMoreKanime() {
        if (_isKanimeLoading.value || _isKanimeLoadingMore.value || !_kanimeCanLoadMore.value) return

        val order = _kanimeSortOrder.value.apiValue
        val query = _kanimeSearchQuery.value
        _isKanimeLoadingMore.value = true

        kanimeLoadMoreJob = viewModelScope.launch(Dispatchers.IO) {
            try {
                var candidatePage = _kanimeCurrentPage.value + 1
                var attempts = 0
                val maxAttempts = 3

                while (attempts < maxAttempts) {
                    attempts++
                    val newItems = com.example.network.kstreamScraper.getFeed(
                        page = candidatePage,
                        query = query,
                        order = order
                    )
                    if (newItems.isEmpty()) {
                        _kanimeCanLoadMore.value = false
                        break
                    }

                    val existingIds = _kanimeFeed.value.map { it.id }.toMutableSet()
                    val existingTitleKeys = _kanimeFeed.value.map { normalizeKanimeDedupeKey(it) }.toMutableSet()
                    val filtered = newItems.filter { item ->
                        existingIds.add(item.id) && existingTitleKeys.add(normalizeKanimeDedupeKey(item))
                    }

                    _kanimeCurrentPage.value = candidatePage
                    if (filtered.isNotEmpty()) {
                        _kanimeFeed.value = _kanimeFeed.value + filtered
                        break
                    } else {
                        candidatePage++
                    }
                }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                android.util.Log.e("MainViewModel", "Failed to load more Kanime: ${e.message}", e)
            } finally {
                _isKanimeLoadingMore.value = false
            }
        }
    }

    fun openKanimeItem(item: com.example.network.KstreamMediaItem) {
        navigateTo(ScreenState.KanimeEpisodes(item))
    }

    fun cancelVideoResolution() {
        resolveVideoJob?.cancel()
        resolveVideoJob = null
        kanimeStreamJob?.cancel()
        kanimeStreamJob = null
        chaturbateStreamJob?.cancel()
        chaturbateStreamJob = null
        _resolvingCardId.value = null
        _resolvingVideoStatus.value = null
    }

    fun playKanimeEpisode(episode: com.example.network.KanimeEpisodeItem, cardId: String? = null) {
        resolveVideoJob?.cancel()
        kanimeStreamJob?.cancel()
        // If another inline video was playing, close it cleanly before resolving this episode
        val currentInline = _activeInlineVideo.value
        if (currentInline != null && currentInline.cardId != cardId) {
            closeInlineVideo(currentInline.cardId)
        }
        _videoResolutionError.value = null
        _resolvingCardId.value = cardId
        _resolvingVideoStatus.value = "Resolving stream for ${episode.title}..."
        kanimeStreamJob = viewModelScope.launch(Dispatchers.IO) {
            try {
                val resolved = com.example.network.kstreamScraper.resolveStream(episode.episodeUrl)
                if (resolved != null && resolved.qualities.isNotEmpty()) {
                    val streamTitle = if (resolved.title.isNotBlank()) resolved.title else episode.title
                    val cleanEpisodeQualities = normalizeAndSortQualities(resolved.qualities)
                    withContext(Dispatchers.Main) {
                        com.example.ui.components.PlayerSessionTracker.clearSession(sharedPlayerManager.getPlayer())
                    }
                    val primaryReferer = cleanEpisodeQualities.firstOrNull { it.isDefault }?.headers?.get("Referer")
                        ?: cleanEpisodeQualities.firstOrNull()?.headers?.get("Referer")
                        ?: resolved.qualities.firstOrNull()?.headers?.get("Referer")
                        ?: "https://hstream.moe/"
                    val streamHeaders = mapOf(
                        "Referer" to primaryReferer,
                        "User-Agent" to com.example.ui.components.PlayerFactory.DEFAULT_UA
                    )
                    if (cardId != null) {
                        _activeInlineVideo.value = ActiveInlineVideoPlayback(
                            cardId = cardId,
                            title = streamTitle,
                            qualities = cleanEpisodeQualities,
                            subtitles = resolved.subtitles,
                            headers = streamHeaders,
                            initialPositionMs = 0L
                        )
                    } else {
                        _activeVideo.value = ActiveVideoPlayback(
                            title = streamTitle,
                            qualities = cleanEpisodeQualities,
                            subtitles = resolved.subtitles,
                            headers = streamHeaders,
                            startInLandscape = true
                        )
                    }
                    _resolvingCardId.value = null
                } else {
                    _videoResolutionError.value = "Failed to extract video stream from episode."
                }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) {
                    _resolvingCardId.value = null
                    throw e
                }
                _videoResolutionError.value = e.message ?: "Failed to extract video stream."
            } finally {
                _resolvingVideoStatus.value = null
            }
        }
    }

    private fun normalizeAndSortQualities(rawQualities: List<StreamQuality>): List<StreamQuality> {
        if (rawQualities.isEmpty()) return emptyList()

        val mapped = rawQualities.mapNotNull { q ->
            val tierLabel = com.example.ui.components.resolveAllowedQualityLabel(q.quality, q.url)
            if (tierLabel != null) {
                q.copy(quality = tierLabel)
            } else {
                null
            }
        }

        val candidates = if (mapped.isNotEmpty()) {
            mapped
        } else {
            val bestFallback = rawQualities.firstOrNull { it.isDefault } ?: rawQualities.first()
            listOf(bestFallback.copy(quality = "720p", isDefault = true))
        }

        val deduplicated = candidates
            .groupBy { it.quality }
            .map { (tierLabel, group) ->
                val hasDefault = group.any { it.isDefault }
                val primary = group.firstOrNull { it.isDefault && it.format.equals("HLS", ignoreCase = true) }
                    ?: group.firstOrNull { it.format.equals("HLS", ignoreCase = true) }
                    ?: group.firstOrNull { it.isDefault }
                    ?: group.first()
                primary.copy(quality = tierLabel, isDefault = hasDefault)
            }
            .sortedByDescending { q ->
                when (q.quality) {
                    "VR 360" -> 2880
                    "2160p" -> 2160
                    "1440p" -> 1440
                    "1080p 48fps" -> 1085
                    "1080p" -> 1080
                    "720p" -> 720
                    else -> 0
                }
            }

        return if (deduplicated.any { it.isDefault }) {
            deduplicated
        } else {
            val targetDefaultIdx = deduplicated.indexOfFirst { !it.quality.contains("vr", ignoreCase = true) }
                .let { if (it != -1) it else 0 }
            deduplicated.mapIndexed { index, item ->
                if (index == targetDefaultIdx) item.copy(isDefault = true) else item
            }
        }
    }

    // ==========================================
    // CHATURBATE LIVE CAM PROXY STATE & ACTIONS
    // ==========================================
    private val _rawChaturbateRooms = MutableStateFlow<List<ChaturbateRoomItem>>(emptyList())

    private val _chaturbateRooms = MutableStateFlow<List<ChaturbateRoomItem>>(emptyList())
    val chaturbateRooms: StateFlow<List<ChaturbateRoomItem>> = _chaturbateRooms.asStateFlow()

    private val _chaturbateTotalCount = MutableStateFlow(0)
    val chaturbateTotalCount: StateFlow<Int> = _chaturbateTotalCount.asStateFlow()

    private val _chaturbateGenderFilter = MutableStateFlow(ChaturbateGenderFilter.FEMALE)
    val chaturbateGenderFilter: StateFlow<ChaturbateGenderFilter> = _chaturbateGenderFilter.asStateFlow()

    private val _chaturbateSortMode = MutableStateFlow(ChaturbateSortMode.FEATURED)
    val chaturbateSortMode: StateFlow<ChaturbateSortMode> = _chaturbateSortMode.asStateFlow()

    private val _isChaturbateGridLayout = MutableStateFlow(false)
    val isChaturbateGridLayout: StateFlow<Boolean> = _isChaturbateGridLayout.asStateFlow()

    private val _isChaturbateShowingSavedOnly = MutableStateFlow(false)
    val isChaturbateShowingSavedOnly: StateFlow<Boolean> = _isChaturbateShowingSavedOnly.asStateFlow()

    private val _activeChaturbateLiveRoom = MutableStateFlow<ChaturbateRoomItem?>(null)
    val activeChaturbateLiveRoom: StateFlow<ChaturbateRoomItem?> = _activeChaturbateLiveRoom.asStateFlow()

    fun setActiveChaturbateLiveRoom(room: ChaturbateRoomItem?) {
        _activeChaturbateLiveRoom.value = room
    }

    private val _savedChaturbateModels = MutableStateFlow<List<ChaturbateRoomItem>>(emptyList())
    val savedChaturbateModels: StateFlow<List<ChaturbateRoomItem>> = _savedChaturbateModels.asStateFlow()

    private val _savedChaturbateUsernames = MutableStateFlow<Set<String>>(emptySet())
    val savedChaturbateUsernames: StateFlow<Set<String>> = _savedChaturbateUsernames.asStateFlow()

    private val _isCheckingSavedChaturbateStatus = MutableStateFlow(false)
    val isCheckingSavedChaturbateStatus: StateFlow<Boolean> = _isCheckingSavedChaturbateStatus.asStateFlow()

    private val _chaturbateSearchQuery = MutableStateFlow("")
    val chaturbateSearchQuery: StateFlow<String> = _chaturbateSearchQuery.asStateFlow()

    private val _isChaturbateInitialDataLoaded = MutableStateFlow(false)
    val isChaturbateInitialDataLoaded: StateFlow<Boolean> = _isChaturbateInitialDataLoaded.asStateFlow()

    private val _isChaturbateLoading = MutableStateFlow(true)
    val isChaturbateLoading: StateFlow<Boolean> = _isChaturbateLoading.asStateFlow()

    private val _isChaturbateLoadingMore = MutableStateFlow(false)
    val isChaturbateLoadingMore: StateFlow<Boolean> = _isChaturbateLoadingMore.asStateFlow()

    private val _chaturbateError = MutableStateFlow<String?>(null)
    val chaturbateError: StateFlow<String?> = _chaturbateError.asStateFlow()

    private val _chaturbateCurrentOffset = MutableStateFlow(0)

    private val _chaturbateCanLoadMore = MutableStateFlow(true)
    val chaturbateCanLoadMore: StateFlow<Boolean> = _chaturbateCanLoadMore.asStateFlow()

    private var chaturbateJob: Job? = null
    private var chaturbateLoadMoreJob: Job? = null
    private var chaturbateStreamJob: Job? = null
    private var chaturbateSavedStatusJob: Job? = null

    private val chaturbatePageLimit = 60

    private fun applyChaturbateSort(
        list: List<ChaturbateRoomItem>,
        sort: ChaturbateSortMode
    ): List<ChaturbateRoomItem> {
        return when (sort) {
            ChaturbateSortMode.FEATURED -> list
            ChaturbateSortMode.MOST_VIEWERS -> list.sortedByDescending { it.numUsers }
            ChaturbateSortMode.NEWLY_ONLINE -> list.sortedWith(
                compareBy<ChaturbateRoomItem> { if (it.secondsOnline > 0) it.secondsOnline else Int.MAX_VALUE }
                    .thenByDescending { it.numUsers }
            )
            ChaturbateSortMode.NEW_MODELS -> list.sortedWith(
                compareByDescending<ChaturbateRoomItem> { it.isNew }
                    .thenByDescending { it.numUsers }
            )
            ChaturbateSortMode.HD_ONLY -> list.filter { it.isHd }
        }
    }

    fun setChaturbateSortMode(mode: ChaturbateSortMode) {
        if (_chaturbateSortMode.value == mode) return
        _chaturbateSortMode.value = mode
        _chaturbateRooms.value = applyChaturbateSort(_rawChaturbateRooms.value, mode)
    }

    fun toggleChaturbateLayout() {
        val next = !_isChaturbateGridLayout.value
        if (next) {
            closeInlineVideo()
        }
        _isChaturbateGridLayout.value = next
    }

    fun setChaturbateShowingSavedOnly(showSaved: Boolean) {
        if (_isChaturbateShowingSavedOnly.value == showSaved) return
        _isChaturbateShowingSavedOnly.value = showSaved
        if (showSaved) {
            refreshSavedChaturbateModelsLiveStatus()
        }
    }

    fun setChaturbateGenderFilter(filter: ChaturbateGenderFilter) {
        if (_chaturbateGenderFilter.value == filter && !_isChaturbateShowingSavedOnly.value) return
        _isChaturbateShowingSavedOnly.value = false
        _chaturbateGenderFilter.value = filter
        _rawChaturbateRooms.value = emptyList()
        _chaturbateRooms.value = emptyList()
        loadChaturbateRooms(forceRefresh = true)
    }

    fun setChaturbateSearchQuery(query: String) {
        val clean = query.trim()
        if (_chaturbateSearchQuery.value == clean) return
        _chaturbateSearchQuery.value = clean
        _rawChaturbateRooms.value = emptyList()
        _chaturbateRooms.value = emptyList()
        loadChaturbateRooms(forceRefresh = true)
    }

    private fun loadSavedChaturbateModels() {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val list = NotificationSyncEngine.loadSavedChaturbateModelsFromPrefs(getApplication())
                if (list.isNotEmpty()) {
                    _savedChaturbateModels.value = list
                    _savedChaturbateUsernames.value = list.map { it.username.lowercase() }.toSet()
                }
            } catch (_: Exception) {
            } finally {
                chaturbateHydratedSignal.complete(Unit)
            }
        }
    }

    @Volatile
    private var lastSavedChaturbateRefreshMs: Long = 0L

    private fun deserializeChaturbateRoomFromNotification(notification: NotificationEntity): ChaturbateRoomItem =
        NotificationSyncEngine.deserializeChaturbateRoomFromNotification(notification)

    private suspend fun handleSavedModelOnlineTransition(
        model: ChaturbateRoomItem,
        wasOnline: Boolean,
        isNowOnline: Boolean,
        emitIfTransitioned: Boolean = true
    ): Int = NotificationSyncEngine.handleSingleModelOnlineTransition(
        context = getApplication(),
        model = model,
        wasOnline = wasOnline,
        isNowOnline = isNowOnline,
        emitIfTransitioned = emitIfTransitioned
    )

    private val enrichedLiveAvatarAttempts = java.util.Collections.synchronizedSet(mutableSetOf<String>())

    private suspend fun checkSavedLiveModelsForNotifications(): Int {
        val (newNotifs, updated) = NotificationSyncEngine.syncSavedLiveModelsOnly(
            context = getApplication(),
            inMemorySaved = _savedChaturbateModels.value,
            activeLiveFeed = _rawChaturbateRooms.value
        )
        if (updated != null) {
            _savedChaturbateModels.value = updated
            lastSavedChaturbateRefreshMs = System.currentTimeMillis()
            updated.filter { it.avatarUrl.isBlank() && enrichedLiveAvatarAttempts.add(it.username.lowercase()) }
                .forEach { enrichSavedChaturbateModelAvatar(it) }
        }
        return newNotifs
    }

    private fun persistSavedChaturbateModels(list: List<ChaturbateRoomItem>) {
        viewModelScope.launch(Dispatchers.IO) {
            NotificationSyncEngine.persistSavedChaturbateModels(getApplication(), list)
        }
    }

    private fun enrichSavedChaturbateModelAvatar(room: ChaturbateRoomItem) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val avatarsDir = java.io.File(getApplication<Application>().filesDir, "chaturbate_avatars")
                val (resolvedAvatar, bio) = ChaturbateScraper.resolveAndCacheModelAvatar(
                    username = room.username,
                    liveSnapshotUrl = room.thumbnailUrl,
                    avatarsDir = avatarsDir
                )
                if (resolvedAvatar.isBlank() && bio == null) return@launch

                val current = _savedChaturbateModels.value
                var changed = false
                val updated = current.map { item ->
                    if (item.username.equals(room.username, ignoreCase = true)) {
                        changed = true
                        item.copy(
                            avatarUrl = resolvedAvatar.ifBlank { item.avatarUrl },
                            realName = bio?.realName?.takeIf { it.isNotBlank() } ?: item.realName,
                            numFollowers = if ((bio?.followerCount ?: 0) > 0) bio!!.followerCount else item.numFollowers,
                            location = bio?.location?.takeIf { it.isNotBlank() } ?: item.location
                        )
                    } else {
                        item
                    }
                }
                if (changed) {
                    _savedChaturbateModels.value = updated
                    persistSavedChaturbateModels(updated)
                }
            } catch (_: Exception) {}
        }
    }

    fun toggleSaveChaturbateModel(room: ChaturbateRoomItem) {
        val current = _savedChaturbateModels.value
        val key = room.username.trim().lowercase()
        val exists = current.any { it.username.equals(room.username, ignoreCase = true) }
        var addedEntry: ChaturbateRoomItem? = null
        val updated = if (exists) {
            NotificationSyncEngine.clearLiveNotificationPrefsFor(getApplication(), room.username)
            current.filterNot { it.username.equals(room.username, ignoreCase = true) }
        } else {
            val newEntry = room.copy(savedAt = System.currentTimeMillis(), isOnline = room.isOnline)
            addedEntry = newEntry
            NotificationSyncEngine.markLiveNotificationSeeded(getApplication(), room.username, room.isOnline)
            listOf(newEntry) + current
        }
        _savedChaturbateModels.value = updated
        _savedChaturbateUsernames.value = updated.map { it.username.lowercase() }.toSet()
        persistSavedChaturbateModels(updated)
        if (addedEntry != null) {
            enrichSavedChaturbateModelAvatar(addedEntry)
        }
        scheduleAutoCloudSync()
    }

    fun refreshSavedChaturbateModelsLiveStatus(force: Boolean = true) {
        val saved = _savedChaturbateModels.value
        if (saved.isEmpty()) return
        if (!force) {
            if (chaturbateSavedStatusJob?.isActive == true) return
            if (System.currentTimeMillis() - lastSavedChaturbateRefreshMs < 20_000L) return
        }

        chaturbateSavedStatusJob?.cancel()
        _isCheckingSavedChaturbateStatus.value = true

        chaturbateSavedStatusJob = viewModelScope.launch(Dispatchers.IO) {
            try {
                checkSavedLiveModelsForNotifications()
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
            } finally {
                _isCheckingSavedChaturbateStatus.value = false
            }
        }
    }

    private fun syncSavedModelsWithLoadedRooms(loadedRooms: List<ChaturbateRoomItem>) {
        val currentSaved = _savedChaturbateModels.value
        if (currentSaved.isEmpty() || loadedRooms.isEmpty()) return
        val loadedByUsername = loadedRooms.associateBy { it.username.lowercase() }
        var changed = false
        val newlyOnlinePairs = mutableListOf<Pair<ChaturbateRoomItem, Boolean>>()
        val updated = currentSaved.map { saved ->
            val fresh = loadedByUsername[saved.username.lowercase()]
            if (fresh != null) {
                changed = true
                val merged = fresh.copy(
                    savedAt = saved.savedAt,
                    isOnline = true,
                    avatarUrl = saved.avatarUrl,
                    realName = saved.realName,
                    numFollowers = maxOf(fresh.numFollowers, saved.numFollowers)
                )
                newlyOnlinePairs.add(merged to saved.isOnline)
                merged
            } else {
                saved
            }
        }
        if (changed) {
            _savedChaturbateModels.value = updated.sortedWith(
                compareByDescending<ChaturbateRoomItem> { it.isOnline }
                    .thenByDescending { it.numUsers }
                    .thenByDescending { it.savedAt }
            )
            persistSavedChaturbateModels(_savedChaturbateModels.value)
            if (newlyOnlinePairs.isNotEmpty()) {
                viewModelScope.launch(Dispatchers.IO) {
                    for ((merged, prevOnline) in newlyOnlinePairs) {
                        handleSavedModelOnlineTransition(
                            model = merged,
                            wasOnline = prevOnline,
                            isNowOnline = true,
                            emitIfTransitioned = true
                        )
                    }
                }
            }
        }
    }

    fun loadChaturbateRooms(forceRefresh: Boolean = false) {
        if (!forceRefresh && _rawChaturbateRooms.value.isNotEmpty()) return

        chaturbateJob?.cancel()
        chaturbateLoadMoreJob?.cancel()
        _isChaturbateLoading.value = true
        _isChaturbateLoadingMore.value = false
        _chaturbateError.value = null
        _chaturbateCurrentOffset.value = 0
        _chaturbateCanLoadMore.value = true

        val gender = _chaturbateGenderFilter.value
        val query = _chaturbateSearchQuery.value

        chaturbateJob = viewModelScope.launch(Dispatchers.IO) {
            try {
                val page = ChaturbateScraper.getRooms(
                    offset = 0,
                    limit = chaturbatePageLimit,
                    gender = gender,
                    query = query
                )
                _rawChaturbateRooms.value = page.rooms
                _chaturbateRooms.value = applyChaturbateSort(page.rooms, _chaturbateSortMode.value)
                _chaturbateTotalCount.value = page.totalCount
                _chaturbateCurrentOffset.value = page.rooms.size
                _chaturbateCanLoadMore.value = page.rooms.isNotEmpty() && page.rooms.size < page.totalCount
                syncSavedModelsWithLoadedRooms(page.rooms)
                _isChaturbateInitialDataLoaded.value = true
                _isChaturbateLoading.value = false
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                _chaturbateError.value = e.message ?: "Failed to load Chaturbate live rooms"
                _isChaturbateInitialDataLoaded.value = true
                _isChaturbateLoading.value = false
            }
        }
    }

    fun loadMoreChaturbateRooms() {
        if (_isChaturbateLoading.value || _isChaturbateLoadingMore.value || !_chaturbateCanLoadMore.value) return

        val offset = _chaturbateCurrentOffset.value
        val gender = _chaturbateGenderFilter.value
        val query = _chaturbateSearchQuery.value
        _isChaturbateLoadingMore.value = true

        chaturbateLoadMoreJob = viewModelScope.launch(Dispatchers.IO) {
            try {
                val page = ChaturbateScraper.getRooms(
                    offset = offset,
                    limit = chaturbatePageLimit,
                    gender = gender,
                    query = query
                )
                if (page.rooms.isEmpty()) {
                    _chaturbateCanLoadMore.value = false
                } else {
                    val existingUsers = _rawChaturbateRooms.value.map { it.username.lowercase() }.toSet()
                    val uniqueNew = page.rooms.filter { it.username.lowercase() !in existingUsers }
                    val combinedRaw = _rawChaturbateRooms.value + uniqueNew
                    _rawChaturbateRooms.value = combinedRaw
                    _chaturbateRooms.value = applyChaturbateSort(combinedRaw, _chaturbateSortMode.value)
                    _chaturbateTotalCount.value = maxOf(_chaturbateTotalCount.value, page.totalCount)
                    val nextOffset = offset + page.rooms.size
                    _chaturbateCurrentOffset.value = nextOffset
                    _chaturbateCanLoadMore.value = nextOffset < page.totalCount
                    syncSavedModelsWithLoadedRooms(uniqueNew)
                }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                android.util.Log.e("MainViewModel", "Failed to load more Chaturbate rooms: ${e.message}", e)
            } finally {
                _isChaturbateLoadingMore.value = false
            }
        }
    }

    fun playChaturbateRoom(
        room: ChaturbateRoomItem,
        cardId: String? = null,
        startInFullscreen: Boolean = false
    ) {
        resolveVideoJob?.cancel()
        kanimeStreamJob?.cancel()
        chaturbateStreamJob?.cancel()
        _videoResolutionError.value = null
        _resolvingCardId.value = if (startInFullscreen) null else cardId
        _resolvingVideoStatus.value = "Connecting to ${room.username}'s live stream..."

        chaturbateStreamJob = viewModelScope.launch(Dispatchers.IO) {
            try {
                val resolved = ChaturbateScraper.resolveRoomStream(
                    username = room.username,
                    cacheDir = getApplication<Application>().cacheDir,
                    onProgressUpdate = { status ->
                        _resolvingVideoStatus.value = status
                    }
                )
                if (resolved.qualities.isNotEmpty()) {
                    val streamTitle = "${room.username} • LIVE"
                    withContext(Dispatchers.Main) {
                        com.example.ui.components.PlayerSessionTracker.clearSession(sharedPlayerManager.getPlayer())
                    }
                    if (cardId != null && !startInFullscreen) {
                        _activeInlineVideo.value = ActiveInlineVideoPlayback(
                            cardId = cardId,
                            title = streamTitle,
                            qualities = resolved.qualities,
                            subtitles = emptyList(),
                            headers = resolved.headers,
                            initialPositionMs = 0L
                        )
                    } else {
                        _activeInlineVideo.value = null
                        lastInlineCardId = null
                        _activeVideo.value = ActiveVideoPlayback(
                            title = streamTitle,
                            qualities = resolved.qualities,
                            subtitles = emptyList(),
                            headers = resolved.headers,
                            initialPositionMs = 0L,
                            startInLandscape = true
                        )
                    }
                    _resolvingCardId.value = null
                } else {
                    _videoResolutionError.value = "No live video qualities available for ${room.username}."
                }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) {
                    _resolvingCardId.value = null
                    throw e
                }
                _videoResolutionError.value = e.message ?: "Failed to connect to live stream."
            } finally {
                _resolvingVideoStatus.value = null
            }
        }
    }

    // ==========================================
    // PORNHUB NATIVE CLIENT / PROXY STATE & ACTIONS
    // ==========================================
    private data class PornhubFeedSnapshot(
        val videos: List<PornhubVideoItem>,
        val currentPage: Int,
        val canLoadMore: Boolean,
        val searchQuery: String,
        val selectedSort: PornhubSortOption,
        val timeFilter: PornhubTimeFilter,
        val activeProfileName: String?,
        val activeProfileUrl: String?,
        val activeProfileDetails: PornhubProfileDetails?,
        val profileSort: PornhubProfileSort,
        val relatedVideoSource: PornhubVideoItem?,
        val scrollIndex: Int,
        val scrollOffset: Int
    )

    private val pornhubHistoryStack = Collections.synchronizedList(mutableListOf<PornhubFeedSnapshot>())

    private val _pornhubVideos = MutableStateFlow<List<PornhubVideoItem>>(emptyList())
    val pornhubVideos: StateFlow<List<PornhubVideoItem>> = _pornhubVideos.asStateFlow()

    private val _isPornhubLoading = MutableStateFlow(false)
    val isPornhubLoading: StateFlow<Boolean> = _isPornhubLoading.asStateFlow()

    private val _isPornhubLoadingMore = MutableStateFlow(false)
    val isPornhubLoadingMore: StateFlow<Boolean> = _isPornhubLoadingMore.asStateFlow()

    private val _pornhubCanLoadMore = MutableStateFlow(true)
    val pornhubCanLoadMore: StateFlow<Boolean> = _pornhubCanLoadMore.asStateFlow()

    private val _pornhubCurrentPage = MutableStateFlow(1)
    val pornhubCurrentPage: StateFlow<Int> = _pornhubCurrentPage.asStateFlow()

    private val _pornhubError = MutableStateFlow<String?>(null)
    val pornhubError: StateFlow<String?> = _pornhubError.asStateFlow()

    private val _pornhubSearchQuery = MutableStateFlow("")
    val pornhubSearchQuery: StateFlow<String> = _pornhubSearchQuery.asStateFlow()

    private val _pornhubSelectedSort = MutableStateFlow(PornhubSortOption.HOTTEST)
    val pornhubSelectedSort: StateFlow<PornhubSortOption> = _pornhubSelectedSort.asStateFlow()

    private val _pornhubTimeFilter = MutableStateFlow(PornhubTimeFilter.WEEKLY)
    val pornhubTimeFilter: StateFlow<PornhubTimeFilter> = _pornhubTimeFilter.asStateFlow()

    private val _pornhubSearchSuggestions = MutableStateFlow(PornhubSearchSuggestions())
    val pornhubSearchSuggestions: StateFlow<PornhubSearchSuggestions> = _pornhubSearchSuggestions.asStateFlow()

    private val _pornhubActiveProfileName = MutableStateFlow<String?>(null)
    val pornhubActiveProfileName: StateFlow<String?> = _pornhubActiveProfileName.asStateFlow()

    private val _pornhubActiveProfileUrl = MutableStateFlow<String?>(null)
    val pornhubActiveProfileUrl: StateFlow<String?> = _pornhubActiveProfileUrl.asStateFlow()

    private val _pornhubActiveProfileDetails = MutableStateFlow<PornhubProfileDetails?>(null)
    val pornhubActiveProfileDetails: StateFlow<PornhubProfileDetails?> = _pornhubActiveProfileDetails.asStateFlow()

    private val _pornhubProfileSort = MutableStateFlow(PornhubProfileSort.MOST_RECENT)
    val pornhubProfileSort: StateFlow<PornhubProfileSort> = _pornhubProfileSort.asStateFlow()

    private val _pornhubRelatedVideoSource = MutableStateFlow<PornhubVideoItem?>(null)
    val pornhubRelatedVideoSource: StateFlow<PornhubVideoItem?> = _pornhubRelatedVideoSource.asStateFlow()

    private val _pornhubRestoredScrollPosition = MutableStateFlow<Pair<Int, Int>?>(null)
    val pornhubRestoredScrollPosition: StateFlow<Pair<Int, Int>?> = _pornhubRestoredScrollPosition.asStateFlow()

    private var currentPornhubScrollIndex: Int = 0
    private var currentPornhubScrollOffset: Int = 0

    fun updatePornhubScrollPosition(index: Int, offset: Int) {
        currentPornhubScrollIndex = index
        currentPornhubScrollOffset = offset
    }

    fun consumePornhubRestoredScrollPosition() {
        _pornhubRestoredScrollPosition.value = null
    }

    private val _savingPornhubVideoIds = MutableStateFlow<Set<String>>(emptySet())
    val savingPornhubVideoIds: StateFlow<Set<String>> = _savingPornhubVideoIds.asStateFlow()

    private val _recentlySavedPornhubIds = MutableStateFlow<Set<String>>(emptySet())

    val savedPornhubVideoIds: StateFlow<Set<String>> = combine(
        allLinks,
        _savedCatalogScenes,
        _recentlySavedPornhubIds
    ) { links, savedScenes, recentIds ->
        val fromDb = HashSet<String>()
        for (link in links) {
            link.stashDbId?.takeIf { it.startsWith("ph_", ignoreCase = true) }?.let {
                fromDb.add(it.removePrefix("ph_").lowercase())
            }
            val hdKey = link.urlHD?.let { PornhubScraper.extractViewKey(it) }
            if (hdKey != null) fromDb.add(hdKey.lowercase())
            val fourKKey = link.url4K?.let { PornhubScraper.extractViewKey(it) }
            if (fourKKey != null) fromDb.add(fourKKey.lowercase())
        }
        for (saved in savedScenes) {
            com.example.data.util.SceneSavePolicy.extractPornhubViewKey(saved.id)?.let {
                fromDb.add(it)
            }
        }
        fromDb + recentIds.map { it.lowercase() }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptySet())

    private var pornhubFetchJob: Job? = null
    private var pornhubLoadMoreJob: Job? = null
    private var pornhubSuggestionsJob: Job? = null

    private fun pushCurrentPornhubSnapshot() {
        if (_pornhubVideos.value.isEmpty()) return
        pornhubHistoryStack.add(
            PornhubFeedSnapshot(
                videos = _pornhubVideos.value,
                currentPage = _pornhubCurrentPage.value,
                canLoadMore = _pornhubCanLoadMore.value,
                searchQuery = _pornhubSearchQuery.value,
                selectedSort = _pornhubSelectedSort.value,
                timeFilter = _pornhubTimeFilter.value,
                activeProfileName = _pornhubActiveProfileName.value,
                activeProfileUrl = _pornhubActiveProfileUrl.value,
                activeProfileDetails = _pornhubActiveProfileDetails.value,
                profileSort = _pornhubProfileSort.value,
                relatedVideoSource = _pornhubRelatedVideoSource.value,
                scrollIndex = currentPornhubScrollIndex,
                scrollOffset = currentPornhubScrollOffset
            )
        )
    }

    fun hasPornhubSubViewHistory(): Boolean {
        return pornhubHistoryStack.isNotEmpty() ||
            _pornhubActiveProfileName.value != null ||
            _pornhubRelatedVideoSource.value != null
    }

    fun popPornhubSubView(): Boolean {
        closeInlineVideo()
        synchronized(pornhubHistoryStack) {
            if (pornhubHistoryStack.isNotEmpty()) {
                pornhubFetchJob?.cancel()
                pornhubLoadMoreJob?.cancel()
                val snapshot = pornhubHistoryStack.removeAt(pornhubHistoryStack.size - 1)
                _isPornhubLoading.value = false
                _isPornhubLoadingMore.value = false
                _pornhubError.value = null
                _pornhubVideos.value = snapshot.videos
                _pornhubCurrentPage.value = snapshot.currentPage
                _pornhubCanLoadMore.value = snapshot.canLoadMore
                _pornhubSearchQuery.value = snapshot.searchQuery
                _pornhubSelectedSort.value = snapshot.selectedSort
                _pornhubTimeFilter.value = snapshot.timeFilter
                _pornhubActiveProfileName.value = snapshot.activeProfileName
                _pornhubActiveProfileUrl.value = snapshot.activeProfileUrl
                _pornhubActiveProfileDetails.value = snapshot.activeProfileDetails
                _pornhubProfileSort.value = snapshot.profileSort
                _pornhubRelatedVideoSource.value = snapshot.relatedVideoSource
                _pornhubRestoredScrollPosition.value = snapshot.scrollIndex to snapshot.scrollOffset
                return true
            }
        }
        if (_pornhubActiveProfileName.value != null || _pornhubRelatedVideoSource.value != null) {
            _pornhubActiveProfileName.value = null
            _pornhubActiveProfileUrl.value = null
            _pornhubActiveProfileDetails.value = null
            _pornhubRelatedVideoSource.value = null
            loadPornhubFeed(forceRefresh = true)
            return true
        }
        return false
    }

    fun loadPornhubFeed(forceRefresh: Boolean = false) {
        if (!forceRefresh && _pornhubVideos.value.isNotEmpty() && _pornhubError.value == null) return

        pornhubFetchJob?.cancel()
        pornhubLoadMoreJob?.cancel()
        closeInlineVideo()
        _isPornhubLoading.value = true
        _isPornhubLoadingMore.value = false
        _pornhubError.value = null
        _pornhubCurrentPage.value = 1
        if (forceRefresh) {
            _pornhubVideos.value = emptyList()
        }

        val relatedSource = _pornhubRelatedVideoSource.value
        val activeProfileName = _pornhubActiveProfileName.value
        val activeProfileUrl = _pornhubActiveProfileUrl.value
        val profileSort = _pornhubProfileSort.value
        val activeQuery = _pornhubSearchQuery.value.trim()
        val sort = _pornhubSelectedSort.value
        val timeFilter = _pornhubTimeFilter.value

        pornhubFetchJob = viewModelScope.launch(Dispatchers.IO) {
            try {
                val pageResult = when {
                    relatedSource != null -> {
                        PornhubScraper.fetchRelatedVideos(viewKey = relatedSource.id)
                    }
                    !activeProfileName.isNullOrBlank() -> {
                        PornhubScraper.fetchProfileVideos(
                            profileName = activeProfileName,
                            profileUrl = activeProfileUrl,
                            sort = profileSort,
                            page = 1
                        )
                    }
                    activeQuery.isNotEmpty() -> {
                        PornhubScraper.searchVideos(
                            query = activeQuery,
                            sort = sort,
                            timeFilter = timeFilter,
                            page = 1
                        )
                    }
                    else -> {
                        PornhubScraper.fetchFeed(
                            sort = sort,
                            timeFilter = timeFilter,
                            page = 1
                        )
                    }
                }
                if (pageResult.profileDetails != null) {
                    val existingAvatar = _pornhubActiveProfileDetails.value?.avatarUrl.orEmpty()
                    _pornhubActiveProfileDetails.value = if (pageResult.profileDetails.avatarUrl.isBlank() && existingAvatar.isNotBlank()) {
                        pageResult.profileDetails.copy(avatarUrl = existingAvatar)
                    } else {
                        pageResult.profileDetails
                    }
                    if (!pageResult.profileDetails.name.isBlank()) {
                        _pornhubActiveProfileName.value = pageResult.profileDetails.name
                    }
                }
                _pornhubVideos.value = applyCachedPornhubEnrichment(pageResult.items)
                _pornhubCanLoadMore.value = pageResult.hasNextPage && pageResult.items.isNotEmpty()
                if (pageResult.items.isEmpty()) {
                    _pornhubError.value = when {
                        relatedSource != null -> "No related videos found for this scene."
                        !activeProfileName.isNullOrBlank() -> "No videos found for $activeProfileName."
                        activeQuery.isNotEmpty() -> "No videos found matching \"$activeQuery\""
                        else -> "No videos found right now. Try refreshing."
                    }
                }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                _pornhubError.value = e.message ?: "Failed to load Pornhub feed"
            } finally {
                _isPornhubLoading.value = false
            }
        }
    }

    fun loadMorePornhubVideos() {
        if (_isPornhubLoading.value || _isPornhubLoadingMore.value || !_pornhubCanLoadMore.value) return
        if (_pornhubRelatedVideoSource.value != null) return

        val nextPage = _pornhubCurrentPage.value + 1
        val activeProfileName = _pornhubActiveProfileName.value
        val activeProfileUrl = _pornhubActiveProfileUrl.value
        val profileSort = _pornhubProfileSort.value
        val activeQuery = _pornhubSearchQuery.value.trim()
        val sort = _pornhubSelectedSort.value
        val timeFilter = _pornhubTimeFilter.value
        _isPornhubLoadingMore.value = true

        pornhubLoadMoreJob = viewModelScope.launch(Dispatchers.IO) {
            try {
                val pageResult = when {
                    !activeProfileName.isNullOrBlank() -> {
                        PornhubScraper.fetchProfileVideos(
                            profileName = activeProfileName,
                            profileUrl = activeProfileUrl,
                            sort = profileSort,
                            page = nextPage
                        )
                    }
                    activeQuery.isNotEmpty() -> {
                        PornhubScraper.searchVideos(
                            query = activeQuery,
                            sort = sort,
                            timeFilter = timeFilter,
                            page = nextPage
                        )
                    }
                    else -> {
                        PornhubScraper.fetchFeed(
                            sort = sort,
                            timeFilter = timeFilter,
                            page = nextPage
                        )
                    }
                }
                if (pageResult.items.isEmpty()) {
                    _pornhubCanLoadMore.value = false
                } else {
                    val existingIds = _pornhubVideos.value.map { it.id.lowercase() }.toSet()
                    val newUnique = applyCachedPornhubEnrichment(
                        pageResult.items.filter { it.id.lowercase() !in existingIds }
                    )
                    if (newUnique.isEmpty()) {
                        _pornhubCanLoadMore.value = false
                    } else {
                        _pornhubVideos.value = _pornhubVideos.value + newUnique
                        _pornhubCurrentPage.value = nextPage
                        _pornhubCanLoadMore.value = pageResult.hasNextPage
                    }
                }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
            } finally {
                _isPornhubLoadingMore.value = false
            }
        }
    }

    fun setPornhubSearchQuery(query: String) {
        _pornhubSearchQuery.value = query
        pornhubSuggestionsJob?.cancel()
        val trimmed = query.trim()
        if (trimmed.length < 2 || PornhubScraper.extractViewKey(trimmed) != null) {
            _pornhubSearchSuggestions.value = PornhubSearchSuggestions()
            return
        }
        pornhubSuggestionsJob = viewModelScope.launch(Dispatchers.IO) {
            delay(240L)
            val suggestions = PornhubScraper.fetchSearchSuggestions(trimmed)
            _pornhubSearchSuggestions.value = suggestions
        }
    }

    fun clearPornhubSearchSuggestions() {
        pornhubSuggestionsJob?.cancel()
        _pornhubSearchSuggestions.value = PornhubSearchSuggestions()
    }

    fun submitPornhubSearch(query: String = _pornhubSearchQuery.value) {
        clearPornhubSearchSuggestions()
        pornhubHistoryStack.clear()
        _pornhubSearchQuery.value = query
        _pornhubActiveProfileName.value = null
        _pornhubActiveProfileUrl.value = null
        _pornhubActiveProfileDetails.value = null
        _pornhubRelatedVideoSource.value = null
        currentPornhubScrollIndex = 0
        currentPornhubScrollOffset = 0
        loadPornhubFeed(forceRefresh = true)
    }

    fun setPornhubSortOption(sort: PornhubSortOption) {
        if (_pornhubSelectedSort.value == sort &&
            _pornhubActiveProfileName.value == null &&
            _pornhubRelatedVideoSource.value == null
        ) return
        clearPornhubSearchSuggestions()
        pornhubHistoryStack.clear()
        _pornhubSelectedSort.value = sort
        _pornhubActiveProfileName.value = null
        _pornhubActiveProfileUrl.value = null
        _pornhubActiveProfileDetails.value = null
        _pornhubRelatedVideoSource.value = null
        currentPornhubScrollIndex = 0
        currentPornhubScrollOffset = 0
        loadPornhubFeed(forceRefresh = true)
    }

    fun setPornhubTimeFilter(filter: PornhubTimeFilter) {
        if (_pornhubTimeFilter.value == filter) return
        _pornhubTimeFilter.value = filter
        currentPornhubScrollIndex = 0
        currentPornhubScrollOffset = 0
        loadPornhubFeed(forceRefresh = true)
    }

    fun setPornhubProfileSort(sort: PornhubProfileSort) {
        if (_pornhubProfileSort.value == sort) return
        _pornhubProfileSort.value = sort
        currentPornhubScrollIndex = 0
        currentPornhubScrollOffset = 0
        loadPornhubFeed(forceRefresh = true)
    }

    fun openPornhubProfile(
        name: String,
        profileUrl: String?,
        avatarHint: String? = null
    ) {
        val cleanName = name.trim()
        if (cleanName.isBlank()) return
        clearPornhubSearchSuggestions()
        pushCurrentPornhubSnapshot()
        currentPornhubScrollIndex = 0
        currentPornhubScrollOffset = 0
        _pornhubRelatedVideoSource.value = null
        _pornhubProfileSort.value = PornhubProfileSort.MOST_RECENT

        val effectiveUrl = profileUrl?.trim()?.takeIf { it.isNotBlank() }
            ?: PornhubScraper.buildSlugProfileUrl(cleanName, "/pornstar/")

        _pornhubActiveProfileName.value = cleanName
        _pornhubActiveProfileUrl.value = effectiveUrl
        _pornhubActiveProfileDetails.value = PornhubProfileDetails(
            name = cleanName,
            handleOrType = when {
                effectiveUrl.contains("/channels/", ignoreCase = true) -> "CHANNEL"
                effectiveUrl.contains("/model/", ignoreCase = true) -> "MODEL"
                effectiveUrl.contains("/user", ignoreCase = true) -> "USER"
                else -> "PORNSTAR"
            },
            profileUrl = effectiveUrl,
            avatarUrl = avatarHint?.trim().orEmpty()
        )
        loadPornhubFeed(forceRefresh = true)
    }

    fun openPornhubCreatorFromCard(item: PornhubVideoItem) {
        val firstChip = item.performers.firstOrNull {
            it.name.isNotBlank() && !it.name.equals("PornHub", ignoreCase = true)
        }
        val validUploaderName = item.uploaderName.trim().takeIf {
            it.isNotBlank() && !it.equals("PornHub", ignoreCase = true)
        }

        if (firstChip != null) {
            openPornhubProfile(
                name = firstChip.name,
                profileUrl = firstChip.profileUrl ?: item.uploaderUrl,
                avatarHint = firstChip.avatarUrl
            )
            return
        }

        if (validUploaderName != null || !item.uploaderUrl.isNullOrBlank()) {
            openPornhubProfile(
                name = validUploaderName ?: "Creator",
                profileUrl = item.uploaderUrl
            )
            return
        }

        // If the card listing HTML had neither actor name nor uploader URL (only generic "PornHub"),
        // resolve the video's performers on-the-fly from its scene page and open their profile!
        clearPornhubSearchSuggestions()
        pushCurrentPornhubSnapshot()
        currentPornhubScrollIndex = 0
        currentPornhubScrollOffset = 0
        _pornhubRelatedVideoSource.value = null
        _pornhubProfileSort.value = PornhubProfileSort.MOST_RECENT
        _pornhubActiveProfileName.value = "Loading Profile..."
        _pornhubActiveProfileDetails.value = PornhubProfileDetails(
            name = "Loading Profile...",
            handleOrType = "PORNSTAR",
            profileUrl = item.videoUrl
        )
        pornhubFetchJob?.cancel()
        pornhubLoadMoreJob?.cancel()
        closeInlineVideo()
        _isPornhubLoading.value = true
        _pornhubError.value = null
        _pornhubVideos.value = emptyList()

        pornhubFetchJob = viewModelScope.launch(Dispatchers.IO) {
            try {
                val meta = VideoResolvers.extractPornhubMetadata(item.videoUrl)
                val resolvedActorName = meta?.firstPerformerName?.trim()?.takeIf { it.isNotBlank() }
                val resolvedAvatar = meta?.firstPerformerAvatarUrl?.trim()
                if (resolvedActorName != null) {
                    val slugUrl = PornhubScraper.buildSlugProfileUrl(resolvedActorName, "/pornstar/")
                    _pornhubActiveProfileName.value = resolvedActorName
                    _pornhubActiveProfileUrl.value = slugUrl
                    _pornhubActiveProfileDetails.value = PornhubProfileDetails(
                        name = resolvedActorName,
                        handleOrType = "PORNSTAR",
                        profileUrl = slugUrl,
                        avatarUrl = resolvedAvatar.orEmpty()
                    )
                    val pageResult = PornhubScraper.fetchProfileVideos(
                        profileName = resolvedActorName,
                        profileUrl = slugUrl,
                        sort = PornhubProfileSort.MOST_RECENT,
                        page = 1
                    )
                    if (pageResult.profileDetails != null) {
                        _pornhubActiveProfileDetails.value = pageResult.profileDetails.copy(
                            avatarUrl = pageResult.profileDetails.avatarUrl.ifBlank { resolvedAvatar.orEmpty() }
                        )
                    }
                    _pornhubVideos.value = pageResult.items
                    _pornhubCanLoadMore.value = pageResult.hasNextPage && pageResult.items.isNotEmpty()
                } else {
                    // Fallback to related videos if the video is an anonymous upload with no named actor
                    _pornhubActiveProfileName.value = null
                    _pornhubActiveProfileUrl.value = null
                    _pornhubActiveProfileDetails.value = null
                    _pornhubRelatedVideoSource.value = item
                    val related = PornhubScraper.fetchRelatedVideos(item.id)
                    _pornhubVideos.value = related.items
                    _pornhubCanLoadMore.value = false
                }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                _pornhubError.value = e.message ?: "Failed to load creator profile"
            } finally {
                _isPornhubLoading.value = false
            }
        }
    }

    fun openPornhubRelatedVideos(item: PornhubVideoItem) {
        clearPornhubSearchSuggestions()
        pushCurrentPornhubSnapshot()
        currentPornhubScrollIndex = 0
        currentPornhubScrollOffset = 0
        _pornhubActiveProfileName.value = null
        _pornhubActiveProfileUrl.value = null
        _pornhubActiveProfileDetails.value = null
        _pornhubRelatedVideoSource.value = item
        loadPornhubFeed(forceRefresh = true)
    }

    private val pornhubSceneMetaCache = ConcurrentHashMap<String, com.example.network.PornhubSceneMetadata>()
    private val pornhubEnrichInFlight = ConcurrentHashMap.newKeySet<String>()
    private val pornhubEnrichSemaphore = kotlinx.coroutines.sync.Semaphore(3)

    private fun applyCachedPornhubEnrichment(items: List<PornhubVideoItem>): List<PornhubVideoItem> {
        val activeProfName = _pornhubActiveProfileName.value?.trim()
        val activeProfUrl = _pornhubActiveProfileUrl.value?.trim()
        val activeProfAvatar = _pornhubActiveProfileDetails.value?.avatarUrl?.trim()
        return items.map { item ->
            val cached = pornhubSceneMetaCache[item.id.lowercase()] ?: return@map item
            mergeSceneMetaIntoCard(item, cached, activeProfName, activeProfUrl, activeProfAvatar)
        }
    }

    private fun mergeSceneMetaIntoCard(
        item: PornhubVideoItem,
        meta: com.example.network.PornhubSceneMetadata,
        activeProfileName: String?,
        activeProfileUrl: String?,
        activeProfileAvatar: String?
    ): PornhubVideoItem {
        val mergedChips = buildList {
            if (!activeProfileName.isNullOrBlank()) {
                val matchingChip = meta.performerChips.find {
                    it.name.equals(activeProfileName, ignoreCase = true)
                } ?: item.performers.find {
                    it.name.equals(activeProfileName, ignoreCase = true)
                }
                add(
                    matchingChip ?: com.example.network.PornhubPerformerChip(
                        name = activeProfileName,
                        profileUrl = activeProfileUrl,
                        avatarUrl = activeProfileAvatar
                    )
                )
            }
            meta.performerChips.forEach { chip ->
                if (none { it.name.equals(chip.name, ignoreCase = true) }) {
                    add(chip)
                }
            }
            item.performers.forEach { chip ->
                if (none { it.name.equals(chip.name, ignoreCase = true) }) {
                    add(chip)
                }
            }
        }
        val primaryChip = mergedChips.firstOrNull()
        val resolvedMillis = meta.uploadDateMillis ?: item.uploadDateMillis
        val resolvedDateStr = PornhubScraper.formatMillisToCardDate(resolvedMillis)
            .ifBlank { item.formattedDate }
            .ifBlank { PornhubScraper.formatRawPornhubDate(item.uploadDateText).second }

        return item.copy(
            uploaderName = primaryChip?.name
                ?: meta.firstPerformerName?.takeIf { it.isNotBlank() }
                ?: item.uploaderName,
            uploaderUrl = primaryChip?.profileUrl ?: item.uploaderUrl,
            performers = mergedChips,
            uploadDateMillis = resolvedMillis,
            formattedDate = resolvedDateStr,
            studioName = "PornHub",
            previewVideoUrl = item.previewVideoUrl?.takeIf { it.isNotBlank() } ?: meta.previewVideoUrl,
            isMetadataEnriched = true
        )
    }

    fun enrichPornhubVideoCardIfNeeded(item: PornhubVideoItem) {
        val key = item.id.lowercase()
        if (item.isMetadataEnriched) return

        val cached = pornhubSceneMetaCache[key]
        if (cached != null) {
            val activeProfName = _pornhubActiveProfileName.value?.trim()
            val activeProfUrl = _pornhubActiveProfileUrl.value?.trim()
            val activeProfAvatar = _pornhubActiveProfileDetails.value?.avatarUrl?.trim()
            _pornhubVideos.value = _pornhubVideos.value.map { current ->
                if (current.id.equals(item.id, ignoreCase = true)) {
                    mergeSceneMetaIntoCard(current, cached, activeProfName, activeProfUrl, activeProfAvatar)
                } else {
                    current
                }
            }
            return
        }

        if (!pornhubEnrichInFlight.add(key)) return

        viewModelScope.launch(Dispatchers.IO) {
            pornhubEnrichSemaphore.acquire()
            try {
                val meta = VideoResolvers.extractPornhubMetadata(item.videoUrl)
                if (meta != null) {
                    pornhubSceneMetaCache[key] = meta
                    val activeProfName = _pornhubActiveProfileName.value?.trim()
                    val activeProfUrl = _pornhubActiveProfileUrl.value?.trim()
                    val activeProfAvatar = _pornhubActiveProfileDetails.value?.avatarUrl?.trim()
                    _pornhubVideos.value = _pornhubVideos.value.map { current ->
                        if (current.id.equals(item.id, ignoreCase = true)) {
                            mergeSceneMetaIntoCard(current, meta, activeProfName, activeProfUrl, activeProfAvatar)
                        } else {
                            current
                        }
                    }
                } else {
                    _pornhubVideos.value = _pornhubVideos.value.map { current ->
                        if (current.id.equals(item.id, ignoreCase = true)) {
                            current.copy(isMetadataEnriched = true)
                        } else {
                            current
                        }
                    }
                }
            } catch (_: Exception) {
            } finally {
                pornhubEnrichSemaphore.release()
                pornhubEnrichInFlight.remove(key)
            }
        }
    }

    fun clearPornhubProfileFilter() {
        popPornhubSubView()
    }

    fun playPornhubVideo(
        item: PornhubVideoItem,
        startInFullscreen: Boolean = false
    ) {
        val watchedScene = mapPornhubItemToStashScene(item)
        recordWatchedScene(watchedScene)
        val cardId = if (startInFullscreen) null else "pornhub_${item.id}"
        playVideo(
            rawUrl = item.videoUrl,
            title = item.title,
            cardId = cardId,
            startInLandscape = startInFullscreen
        )
    }

    fun quickSavePornhubVideoToVault(
        item: PornhubVideoItem,
        onResult: (Boolean, String) -> Unit
    ) {
        val itemKey = item.id.lowercase()
        if (itemKey in _savingPornhubVideoIds.value) return

        _savingPornhubVideoIds.value = _savingPornhubVideoIds.value + itemKey

        viewModelScope.launch(Dispatchers.IO) {
            try {
                val richMeta = try {
                    VideoResolvers.extractPornhubMetadata(item.videoUrl)
                } catch (_: Exception) {
                    null
                }

                val finalTitle = richMeta?.title?.takeIf { it.isNotBlank() } ?: item.title
                val finalCover = richMeta?.coverUrl?.takeIf { it.isNotBlank() } ?: item.coverUrl
                val finalDateMillis = richMeta?.uploadDateMillis
                    ?: VideoResolvers.parsePornhubDateToMillis(item.uploadDateText)
                    ?: System.currentTimeMillis()

                val extractedPerformers: List<Pair<String, String?>> = when {
                    !richMeta?.performers.isNullOrEmpty() -> richMeta!!.performers
                    !richMeta?.firstPerformerName.isNullOrBlank() -> listOf(
                        richMeta!!.firstPerformerName!! to richMeta.firstPerformerAvatarUrl
                    )
                    item.uploaderName.isNotBlank() && !item.uploaderName.equals("PornHub", ignoreCase = true) -> listOf(
                        item.uploaderName.trim() to null
                    )
                    else -> emptyList()
                }

                // 1. Link "PornHub" Studio only if already saved by the user; do not auto-save studios on scene save
                val currentStudios = repository.allStudios.first()
                val existingStudio = currentStudios.firstOrNull {
                    it.name.trim().equals("PornHub", ignoreCase = true)
                }
                val studioIds = if (existingStudio != null) listOf(existingStudio.id) else emptyList()

                // 2. Link only performers that are already saved by the user; do not auto-save performers on scene save
                val actorIds = mutableListOf<String>()
                if (extractedPerformers.isNotEmpty()) {
                    val currentActors = repository.allActors.first()
                    for ((perfNameRaw, _) in extractedPerformers) {
                        val perfName = perfNameRaw.trim()
                        if (perfName.isBlank()) continue
                        val existingActor = currentActors.firstOrNull {
                            it.name.trim().equals(perfName, ignoreCase = true)
                        }
                        if (existingActor != null && existingActor.id !in actorIds) {
                            actorIds.add(existingActor.id)
                        }
                    }
                }

                // 3. Insert or update LinkEntity in Vault & sync StashScene metadata in Saved without inserting studio/actors
                val stashTag = "ph_${item.id}"
                val existingLinks = repository.allLinks.first()
                val existingLink = existingLinks.firstOrNull {
                    it.stashDbId.equals(stashTag, ignoreCase = true) ||
                        it.urlHD?.contains(item.id, ignoreCase = true) == true
                }

                val backupCovers = listOfNotNull(
                    item.fallbackCoverUrl,
                    item.coverUrl.takeIf { it != finalCover },
                    richMeta?.coverUrl?.takeIf { it != finalCover }
                ).filter { it.isNotBlank() }.distinct()

                val linkToSave = if (existingLink != null) {
                    existingLink.copy(
                        title = finalTitle,
                        coverImage = finalCover.ifBlank { existingLink.coverImage },
                        galleryUrls = (backupCovers + existingLink.galleryUrls).distinct(),
                        urlHD = item.videoUrl,
                        actorIds = (actorIds + existingLink.actorIds).distinct(),
                        studioIds = (studioIds + existingLink.studioIds).distinct(),
                        assignedDate = existingLink.assignedDate ?: finalDateMillis
                    )
                } else {
                    LinkEntity(
                        id = UUID.randomUUID().toString(),
                        stashDbId = stashTag,
                        title = finalTitle,
                        coverImage = finalCover,
                        galleryUrls = backupCovers,
                        urlHD = item.videoUrl,
                        actorIds = actorIds,
                        studioIds = studioIds,
                        assignedDate = finalDateMillis
                    )
                }

                repository.insertLink(linkToSave)

                val savedPerformers = extractedPerformers.mapNotNull { (perfNameRaw, perfAvatar) ->
                    val perfName = perfNameRaw.trim()
                    if (perfName.isBlank()) return@mapNotNull null
                    StashPerformer(
                        id = "ph_perf_${perfName.lowercase().replace(Regex("[^a-z0-9]"), "_")}",
                        name = perfName,
                        imageUrl = perfAvatar?.takeIf { it.isNotBlank() }
                    )
                }
                val dateIso = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US)
                    .format(java.util.Date(finalDateMillis))
                val savedPhScene = StashScene(
                    id = stashTag,
                    title = finalTitle,
                    date = dateIso,
                    studioId = "pornhub",
                    studioName = "PornHub",
                    coverUrl = finalCover.ifBlank { null },
                    femalePerformers = savedPerformers,
                    allPerformers = savedPerformers,
                    durationSeconds = StashDbApiService.parseDurationToSeconds(item.duration),
                    studioUrl = item.uploaderUrl?.takeIf { it.isNotBlank() },
                    sceneUrls = listOf(com.example.network.StashSceneLink(url = item.videoUrl, type = "PornHub")),
                    isJavStash = false
                )
                val currentSaved = _savedCatalogScenes.value
                val updatedSaved = (
                    listOf(savedPhScene) +
                        currentSaved.filterNot { it.id.equals(stashTag, ignoreCase = true) }
                    ).distinctBy { it.id }
                _savedCatalogScenes.value = updatedSaved
                persistSavedCatalogScenes(updatedSaved)
                _recentlySavedPornhubIds.value = _recentlySavedPornhubIds.value + itemKey
                scheduleAutoCloudSync()

                withContext(Dispatchers.Main) {
                    onResult(true, "Saved to Vault: $finalTitle")
                }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                withContext(Dispatchers.Main) {
                    onResult(false, "Failed to save scene: ${e.message ?: "Error"}")
                }
            } finally {
                _savingPornhubVideoIds.value = _savingPornhubVideoIds.value - itemKey
            }
        }
    }

    // =========================================================================
    // Home Catalog State & Actions (StashDB Trending, SexMex Latest, Pornhub Trending)
    // =========================================================================

    private val _rawHomeStashScenes = MutableStateFlow<List<StashScene>>(emptyList())
    private val _homeStashTrendingScenes = MutableStateFlow<List<StashScene>>(emptyList())
    val homeStashTrendingScenes: StateFlow<List<StashScene>> = _homeStashTrendingScenes.asStateFlow()

    private val _isHomeStashLoading = MutableStateFlow(false)
    val isHomeStashLoading: StateFlow<Boolean> = _isHomeStashLoading.asStateFlow()

    private val _isHomeStashLoadingMore = MutableStateFlow(false)
    val isHomeStashLoadingMore: StateFlow<Boolean> = _isHomeStashLoadingMore.asStateFlow()

    private val _homeStashCanLoadMore = MutableStateFlow(false)
    val homeStashCanLoadMore: StateFlow<Boolean> = _homeStashCanLoadMore.asStateFlow()

    private val _homeStashError = MutableStateFlow<String?>(null)
    val homeStashError: StateFlow<String?> = _homeStashError.asStateFlow()

    private var homeStashCurrentPage = 1
    private var homeStashTotalCount = 0
    private var homeStashJob: Job? = null
    private var homeStashLoadMoreJob: Job? = null

    private val _rawHomeJavStashScenes = MutableStateFlow<List<StashScene>>(emptyList())
    private val _homeJavStashTrendingScenes = MutableStateFlow<List<StashScene>>(emptyList())
    val homeJavStashTrendingScenes: StateFlow<List<StashScene>> = _homeJavStashTrendingScenes.asStateFlow()

    private val _isHomeJavStashLoading = MutableStateFlow(false)
    val isHomeJavStashLoading: StateFlow<Boolean> = _isHomeJavStashLoading.asStateFlow()

    private val _isHomeJavStashLoadingMore = MutableStateFlow(false)
    val isHomeJavStashLoadingMore: StateFlow<Boolean> = _isHomeJavStashLoadingMore.asStateFlow()

    private val _homeJavStashCanLoadMore = MutableStateFlow(false)
    val homeJavStashCanLoadMore: StateFlow<Boolean> = _homeJavStashCanLoadMore.asStateFlow()

    private val _homeJavStashError = MutableStateFlow<String?>(null)
    val homeJavStashError: StateFlow<String?> = _homeJavStashError.asStateFlow()

    private var homeJavStashCurrentPage = 1
    private var homeJavStashTotalCount = 0
    private var homeJavStashJob: Job? = null
    private var homeJavStashLoadMoreJob: Job? = null

    private val _homeSexMexSortMode = MutableStateFlow(com.example.network.SexMexSortMode.LEAST)
    val homeSexMexSortMode: StateFlow<com.example.network.SexMexSortMode> = _homeSexMexSortMode.asStateFlow()

    private val _rawHomeSexMexScenes = MutableStateFlow<List<StashScene>>(emptyList())
    private val _homeSexMexLatestScenes = MutableStateFlow<List<StashScene>>(emptyList())
    val homeSexMexLatestScenes: StateFlow<List<StashScene>> = _homeSexMexLatestScenes.asStateFlow()

    private val _isHomeSexMexLoading = MutableStateFlow(false)
    val isHomeSexMexLoading: StateFlow<Boolean> = _isHomeSexMexLoading.asStateFlow()

    private val _isHomeSexMexLoadingMore = MutableStateFlow(false)
    val isHomeSexMexLoadingMore: StateFlow<Boolean> = _isHomeSexMexLoadingMore.asStateFlow()

    private val _homeSexMexCanLoadMore = MutableStateFlow(false)
    val homeSexMexCanLoadMore: StateFlow<Boolean> = _homeSexMexCanLoadMore.asStateFlow()

    private val _homeSexMexError = MutableStateFlow<String?>(null)
    val homeSexMexError: StateFlow<String?> = _homeSexMexError.asStateFlow()

    private var homeSexMexNextPageUrl: String? = null
    private var homeSexMexJob: Job? = null
    private var homeSexMexLoadMoreJob: Job? = null

    fun setHomeSexMexSortMode(mode: com.example.network.SexMexSortMode) {
        if (_homeSexMexSortMode.value == mode && _rawHomeSexMexScenes.value.isNotEmpty() && !_isHomeSexMexLoading.value) return
        homeSexMexJob?.cancel()
        homeSexMexLoadMoreJob?.cancel()
        _homeSexMexSortMode.value = mode
        refreshHomeSexMexSection(force = true)
    }

    private val _homePornhubItemsMap = java.util.concurrent.ConcurrentHashMap<String, PornhubVideoItem>()
    private val _homePornhubTrendingScenes = MutableStateFlow<List<StashScene>>(emptyList())
    val homePornhubTrendingScenes: StateFlow<List<StashScene>> = _homePornhubTrendingScenes.asStateFlow()

    private val _isHomePornhubLoading = MutableStateFlow(false)
    val isHomePornhubLoading: StateFlow<Boolean> = _isHomePornhubLoading.asStateFlow()

    private val _isHomePornhubLoadingMore = MutableStateFlow(false)
    val isHomePornhubLoadingMore: StateFlow<Boolean> = _isHomePornhubLoadingMore.asStateFlow()

    private val _homePornhubCanLoadMore = MutableStateFlow(false)
    val homePornhubCanLoadMore: StateFlow<Boolean> = _homePornhubCanLoadMore.asStateFlow()

    private val _homePornhubError = MutableStateFlow<String?>(null)
    val homePornhubError: StateFlow<String?> = _homePornhubError.asStateFlow()

    private var homePornhubCurrentPage = 1
    private var homePornhubJob: Job? = null
    private var homePornhubLoadMoreJob: Job? = null

    private val _homeSelectedSceneIds = MutableStateFlow<Set<String>>(emptySet())
    val homeSelectedSceneIds: StateFlow<Set<String>> = _homeSelectedSceneIds.asStateFlow()

    private val _customPornhubCatalogues = MutableStateFlow<List<CustomPornhubCatalogue>>(emptyList())
    val customPornhubCatalogues: StateFlow<List<CustomPornhubCatalogue>> = _customPornhubCatalogues.asStateFlow()

    private val _customPornhubCatalogScenes = MutableStateFlow<Map<String, List<StashScene>>>(emptyMap())
    val customPornhubCatalogScenes: StateFlow<Map<String, List<StashScene>>> = _customPornhubCatalogScenes.asStateFlow()

    private val _customPornhubCatalogErrors = MutableStateFlow<Map<String, String>>(emptyMap())
    val customPornhubCatalogErrors: StateFlow<Map<String, String>> = _customPornhubCatalogErrors.asStateFlow()

    private val _phPerformerSearchQuery = MutableStateFlow("")
    val phPerformerSearchQuery: StateFlow<String> = _phPerformerSearchQuery.asStateFlow()

    private val _phPerformerSearchResults = MutableStateFlow<List<PornhubPerformerSearchResult>>(emptyList())
    val phPerformerSearchResults: StateFlow<List<PornhubPerformerSearchResult>> = _phPerformerSearchResults.asStateFlow()

    private val _isPhPerformerSearching = MutableStateFlow(false)
    val isPhPerformerSearching: StateFlow<Boolean> = _isPhPerformerSearching.asStateFlow()

    private val _phPerformerSearchError = MutableStateFlow<String?>(null)
    val phPerformerSearchError: StateFlow<String?> = _phPerformerSearchError.asStateFlow()

    private var phPerformerSearchJob: Job? = null
    private val customPornhubJobs = ConcurrentHashMap<String, Job>()

    fun updatePornhubPerformerSearchQuery(query: String, immediate: Boolean = false) {
        _phPerformerSearchQuery.value = query
        phPerformerSearchJob?.cancel()
        val trimmed = query.trim()
        if (trimmed.length < 2) {
            _phPerformerSearchResults.value = emptyList()
            _isPhPerformerSearching.value = false
            _phPerformerSearchError.value = null
            return
        }
        _isPhPerformerSearching.value = true
        _phPerformerSearchError.value = null
        phPerformerSearchJob = viewModelScope.launch(Dispatchers.IO) {
            try {
                if (!immediate) delay(340L)
                val results = PornhubScraper.searchPerformers(trimmed)
                _phPerformerSearchResults.value = results
                _phPerformerSearchError.value = if (results.isEmpty()) {
                    "No performers found on Pornhub for \"$trimmed\""
                } else null
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                _phPerformerSearchError.value = e.message ?: "Failed to search Pornhub performers"
            } finally {
                _isPhPerformerSearching.value = false
            }
        }
    }

    fun resetPornhubPerformerSearch() {
        phPerformerSearchJob?.cancel()
        _phPerformerSearchQuery.value = ""
        _phPerformerSearchResults.value = emptyList()
        _isPhPerformerSearching.value = false
        _phPerformerSearchError.value = null
    }

    fun addCustomPornhubCatalogue(performer: PornhubPerformerSearchResult): CustomPornhubCatalogue {
        val catId = PornhubScraper.buildCustomCatalogueId(performer.name, performer.profileUrl)
        val newEntry = CustomPornhubCatalogue(
            id = catId,
            modelName = performer.name.trim(),
            profileUrl = performer.profileUrl.trim(),
            avatarUrl = performer.avatarUrl.trim(),
            badgeType = performer.badgeType.ifBlank { "Pornstar" },
            addedAt = System.currentTimeMillis()
        )
        val existingList = _customPornhubCatalogues.value
        val existingIdx = existingList.indexOfFirst { it.id.equals(catId, ignoreCase = true) }
        val updatedList = if (existingIdx >= 0) {
            existingList.toMutableList().apply {
                val cur = this[existingIdx]
                this[existingIdx] = cur.copy(
                    profileUrl = newEntry.profileUrl.ifBlank { cur.profileUrl },
                    avatarUrl = newEntry.avatarUrl.ifBlank { cur.avatarUrl },
                    badgeType = newEntry.badgeType.ifBlank { cur.badgeType }
                )
            }
        } else {
            existingList + newEntry
        }
        _customPornhubCatalogues.value = updatedList
        persistUiPreferencesToDisk()

        viewModelScope.launch(Dispatchers.IO) {
            val currentSett = repository.settings.first() ?: settings.value
            val updatedOrder = if (currentSett.catalogOrder.contains(catId)) {
                currentSett.catalogOrder
            } else {
                currentSett.catalogOrder + catId
            }
            val updatedDisabled = currentSett.disabledCatalogIds.filterNot { it == catId }
            val nextSettings = currentSett.copy(
                catalogOrder = updatedOrder,
                disabledCatalogIds = updatedDisabled
            )
            repository.updateSettings(nextSettings)
            scheduleAutoCloudSync()
        }
        loadScenesForCustomPornhubCatalogue(newEntry, forceRefresh = true)
        return newEntry
    }

    fun deleteCustomPornhubCatalogue(catalogueId: String) {
        customPornhubJobs.remove(catalogueId)?.cancel()
        _customPornhubCatalogues.value = _customPornhubCatalogues.value.filterNot {
            it.id.equals(catalogueId, ignoreCase = true)
        }
        _customPornhubCatalogScenes.value = _customPornhubCatalogScenes.value - catalogueId
        _customPornhubCatalogErrors.value = _customPornhubCatalogErrors.value - catalogueId
        _loadingCatalogIds.update { it - catalogueId }
        persistUiPreferencesToDisk()

        viewModelScope.launch(Dispatchers.IO) {
            val currentSett = repository.settings.first() ?: settings.value
            val nextSettings = currentSett.copy(
                catalogOrder = currentSett.catalogOrder.filterNot { it.equals(catalogueId, ignoreCase = true) },
                disabledCatalogIds = currentSett.disabledCatalogIds.filterNot { it.equals(catalogueId, ignoreCase = true) }
            )
            repository.updateSettings(nextSettings)
            scheduleAutoCloudSync()
        }
    }

    fun loadScenesForCustomPornhubCatalogue(
        catalogue: CustomPornhubCatalogue,
        forceRefresh: Boolean = false
    ) {
        if (!forceRefresh && _customPornhubCatalogScenes.value[catalogue.id].orEmpty().isNotEmpty()) {
            return
        }
        customPornhubJobs[catalogue.id]?.cancel()
        val job = viewModelScope.launch(Dispatchers.IO) {
            _loadingCatalogIds.update { it + catalogue.id }
            _customPornhubCatalogErrors.update { it - catalogue.id }
            try {
                val pageData = PornhubScraper.fetchProfileVideos(
                    profileName = catalogue.modelName,
                    profileUrl = catalogue.profileUrl,
                    sort = PornhubProfileSort.MOST_RECENT,
                    page = 1
                )
                val mapped = pageData.items
                    .map { mapPornhubItemToStashScene(it) }
                    .distinctBy { it.id }
                _customPornhubCatalogScenes.update { it + (catalogue.id to mapped) }
                if (mapped.isEmpty()) {
                    _customPornhubCatalogErrors.update {
                        it + (catalogue.id to "No videos found for ${catalogue.modelName}")
                    }
                }
                // Update avatar if missing and profile details returned a richer avatar
                val fetchedAvatar = pageData.profileDetails?.avatarUrl?.trim().orEmpty()
                if (catalogue.avatarUrl.isBlank() && fetchedAvatar.isNotBlank()) {
                    _customPornhubCatalogues.update { list ->
                        list.map {
                            if (it.id == catalogue.id && it.avatarUrl.isBlank()) {
                                it.copy(avatarUrl = fetchedAvatar)
                            } else it
                        }
                    }
                    persistUiPreferencesToDisk()
                }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                _customPornhubCatalogErrors.update {
                    it + (catalogue.id to (e.message ?: "Failed to load ${catalogue.modelName}"))
                }
            } finally {
                _loadingCatalogIds.update { it - catalogue.id }
            }
        }
        customPornhubJobs[catalogue.id] = job
    }

    fun openCustomPornhubCatalogue(catalogue: CustomPornhubCatalogue) {
        navigateTo(ScreenState.Pornhub)
        openPornhubProfile(
            name = catalogue.modelName,
            profileUrl = catalogue.profileUrl,
            avatarHint = catalogue.avatarUrl
        )
    }

    private var hasInitializedHomeCatalog = false

    private fun mapPornhubItemToStashScene(item: PornhubVideoItem): StashScene {
        val enriched = applyCachedPornhubEnrichment(listOf(item)).firstOrNull() ?: item
        val chipPerformers = enriched.performers
            .filter { it.name.isNotBlank() && !it.name.equals("PornHub", ignoreCase = true) }
            .map { chip ->
                StashPerformer(
                    id = chip.profileUrl?.takeIf { it.isNotBlank() } ?: "ph_performer_${chip.name.lowercase()}",
                    name = chip.name,
                    gender = "FEMALE",
                    imageUrl = chip.avatarUrl
                )
            }
        val performers = if (chipPerformers.isNotEmpty()) {
            chipPerformers
        } else if (enriched.uploaderName.isNotBlank() && !enriched.uploaderName.equals("PornHub", ignoreCase = true)) {
            listOf(
                StashPerformer(
                    id = enriched.uploaderUrl?.takeIf { it.isNotBlank() } ?: "ph_performer_${enriched.uploaderName.lowercase()}",
                    name = enriched.uploaderName,
                    gender = "FEMALE",
                    imageUrl = null
                )
            )
        } else {
            emptyList()
        }
        val formattedDateStr = enriched.formattedDate.ifBlank {
            PornhubScraper.formatRawPornhubDate(enriched.uploadDateText).second
        }
        val dateLabel = when {
            formattedDateStr.isNotBlank() -> formattedDateStr
            enriched.duration.isNotBlank() -> enriched.duration
            else -> null
        }
        val sceneId = if (enriched.id.startsWith("ph_", ignoreCase = true)) enriched.id else "ph_${enriched.id}"
        _homePornhubItemsMap[sceneId] = enriched
        StudioTrailerExtractor.seedTrailerCacheIfPresent(
            sceneId = sceneId,
            previewUrl = enriched.previewVideoUrl,
            pageUrl = enriched.videoUrl
        )
        val parsedDur = enriched.duration.split(":").mapNotNull { it.trim().toIntOrNull() }.let { parts ->
            when (parts.size) {
                2 -> parts[0] * 60 + parts[1]
                3 -> parts[0] * 3600 + parts[1] * 60 + parts[2]
                else -> null
            }
        }
        return StashScene(
            id = sceneId,
            title = enriched.title,
            date = dateLabel,
            coverUrl = enriched.coverUrl,
            studioId = "pornhub",
            studioName = "PornHub",
            studioLogo = PornhubScraper.PORNHUB_LANDSCAPE_LOGO_URL,
            femalePerformers = performers,
            allPerformers = performers,
            durationSeconds = parsedDur,
            studioUrl = enriched.uploaderUrl?.takeIf { it.isNotBlank() } ?: enriched.videoUrl,
            sceneUrls = listOf(com.example.network.StashSceneLink(url = enriched.videoUrl, type = "PornHub"))
        )
    }

    fun enrichHomePornhubSceneIfNeeded(sceneId: String) {
        val item = _homePornhubItemsMap[sceneId] ?: return
        if (item.isMetadataEnriched) return
        val key = item.id.lowercase()
        val cached = pornhubSceneMetaCache[key]
        if (cached != null) {
            val updatedItem = mergeSceneMetaIntoCard(item, cached, null, null, null)
            val updatedScene = mapPornhubItemToStashScene(updatedItem)
            _homePornhubTrendingScenes.value = _homePornhubTrendingScenes.value.map {
                if (it.id == sceneId) updatedScene else it
            }
            return
        }
        if (!pornhubEnrichInFlight.add(key)) return
        viewModelScope.launch(Dispatchers.IO) {
            pornhubEnrichSemaphore.acquire()
            try {
                val meta = VideoResolvers.extractPornhubMetadata(item.videoUrl)
                if (meta != null) {
                    pornhubSceneMetaCache[key] = meta
                    val updatedItem = mergeSceneMetaIntoCard(item, meta, null, null, null)
                    val updatedScene = mapPornhubItemToStashScene(updatedItem)
                    _homePornhubTrendingScenes.value = _homePornhubTrendingScenes.value.map {
                        if (it.id == sceneId) updatedScene else it
                    }
                }
            } catch (_: Exception) {
            } finally {
                pornhubEnrichSemaphore.release()
                pornhubEnrichInFlight.remove(key)
            }
        }
    }

    // Home StashDB + JAVStash.org Unified Search States ("Search for performer or scene...")
    private val homeSearchScenesPerPage = 40

    private val _isHomeSearchLoading = MutableStateFlow(false)
    val isHomeSearchLoading: StateFlow<Boolean> = _isHomeSearchLoading.asStateFlow()

    private val _homeSearchExecutedQuery = MutableStateFlow("")
    val homeSearchExecutedQuery: StateFlow<String> = _homeSearchExecutedQuery.asStateFlow()

    private val _rawHomeSearchActors = MutableStateFlow<List<StashPerformer>>(emptyList())
    private val _homeSearchActors = MutableStateFlow<List<StashPerformer>>(emptyList())
    val homeSearchActors: StateFlow<List<StashPerformer>> = _homeSearchActors.asStateFlow()

    private val _rawHomeSearchJavActors = MutableStateFlow<List<StashPerformer>>(emptyList())
    private val _homeSearchJavActors = MutableStateFlow<List<StashPerformer>>(emptyList())
    val homeSearchJavActors: StateFlow<List<StashPerformer>> = _homeSearchJavActors.asStateFlow()

    private val _rawHomeSearchStudios = MutableStateFlow<List<StashStudio>>(emptyList())
    private val _homeSearchStudios = MutableStateFlow<List<StashStudio>>(emptyList())
    val homeSearchStudios: StateFlow<List<StashStudio>> = _homeSearchStudios.asStateFlow()

    private val _rawHomeSearchJavStudios = MutableStateFlow<List<StashStudio>>(emptyList())
    private val _homeSearchJavStudios = MutableStateFlow<List<StashStudio>>(emptyList())
    val homeSearchJavStudios: StateFlow<List<StashStudio>> = _homeSearchJavStudios.asStateFlow()

    private val _rawHomeSearchScenes = MutableStateFlow<List<StashScene>>(emptyList())
    private val _homeSearchScenes = MutableStateFlow<List<StashScene>>(emptyList())
    val homeSearchScenes: StateFlow<List<StashScene>> = _homeSearchScenes.asStateFlow()

    private val _rawHomeSearchJavScenes = MutableStateFlow<List<StashScene>>(emptyList())
    private val _homeSearchJavScenes = MutableStateFlow<List<StashScene>>(emptyList())
    val homeSearchJavScenes: StateFlow<List<StashScene>> = _homeSearchJavScenes.asStateFlow()

    private val _homeSearchScenesTotalCount = MutableStateFlow(0)
    val homeSearchScenesTotalCount: StateFlow<Int> = _homeSearchScenesTotalCount.asStateFlow()

    private val _homeSearchJavScenesTotalCount = MutableStateFlow(0)
    val homeSearchJavScenesTotalCount: StateFlow<Int> = _homeSearchJavScenesTotalCount.asStateFlow()

    private val _homeSearchError = MutableStateFlow<String?>(null)
    val homeSearchError: StateFlow<String?> = _homeSearchError.asStateFlow()

    private val _homeSearchStashError = MutableStateFlow<String?>(null)
    val homeSearchStashError: StateFlow<String?> = _homeSearchStashError.asStateFlow()

    private val _homeSearchJavError = MutableStateFlow<String?>(null)
    val homeSearchJavError: StateFlow<String?> = _homeSearchJavError.asStateFlow()

    private val _isHomeSearchScenesLoadingMore = MutableStateFlow(false)
    val isHomeSearchScenesLoadingMore: StateFlow<Boolean> = _isHomeSearchScenesLoadingMore.asStateFlow()

    private val _homeSearchScenesCanLoadMore = MutableStateFlow(false)
    val homeSearchScenesCanLoadMore: StateFlow<Boolean> = _homeSearchScenesCanLoadMore.asStateFlow()

    private val _isHomeSearchJavScenesLoadingMore = MutableStateFlow(false)
    val isHomeSearchJavScenesLoadingMore: StateFlow<Boolean> = _isHomeSearchJavScenesLoadingMore.asStateFlow()

    private val _homeSearchJavScenesCanLoadMore = MutableStateFlow(false)
    val homeSearchJavScenesCanLoadMore: StateFlow<Boolean> = _homeSearchJavScenesCanLoadMore.asStateFlow()

    private var rawHomeSearchScenesServerCount = 0
    private var rawHomeSearchJavScenesServerCount = 0
    private var homeSearchScenePage = 1
    private var homeSearchJavScenePage = 1
    private var homeSearchStashLoadMoreJob: Job? = null
    private var homeSearchJavLoadMoreJob: Job? = null

    private var homeSearchJob: Job? = null
    private var lastStartedHomeSearchSignature: String = ""
    private var lastCompletedHomeSearchSignature: String = ""
    private var lastExecutedHomeSearchNormalizedQuery: String = ""

    private fun buildHomeSearchSignature(
        query: String,
        currentSettings: SettingsEntity = settings.value,
        hideCompilations: Boolean = _hideJavCompilations.value,
        hideVr: Boolean = _hideJavVr.value
    ): String {
        val disabledCatalogs = currentSettings.disabledCatalogIds
            .filter { it == "STASHDB_TRENDING" || it == "JAVSTASH_TRENDING" }
            .sorted()
            .joinToString(",")
        val blockedNames = currentSettings.blockedStudioNames.map { it.trim().lowercase() }.sorted().joinToString(",")
        val blockedIds = currentSettings.blockedStudioIds.map { it.trim() }.sorted().joinToString(",")
        return listOf(
            query.trim().lowercase(),
            currentSettings.blockMalePerformers.toString(),
            currentSettings.enableStudioFilter.toString(),
            blockedNames,
            blockedIds,
            disabledCatalogs,
            currentSettings.stashDbApiKey.hashCode().toString(),
            currentSettings.javstashApiKey.hashCode().toString(),
            hideCompilations.toString(),
            hideVr.toString(),
            currentSettings.hideUpcomingJavScenes.toString()
        ).joinToString("|")
    }

    private fun computeEffectiveSearchScenesCount(
        serverCount: Int,
        rawLoadedCount: Int,
        filteredLoadedCount: Int,
        canLoadMore: Boolean
    ): Int {
        if (!canLoadMore) return filteredLoadedCount
        val droppedByLocalFilters = (rawLoadedCount - filteredLoadedCount).coerceAtLeast(0)
        val baseTotal = maxOf(serverCount, rawLoadedCount)
        return (baseTotal - droppedByLocalFilters).coerceAtLeast(filteredLoadedCount)
    }

    private fun applyHomeSearchSceneFilters(
        rawScenes: List<StashScene>,
        isJav: Boolean,
        currentSettings: SettingsEntity = settings.value,
        hideCompilations: Boolean = _hideJavCompilations.value,
        hideVr: Boolean = _hideJavVr.value,
        isExplicitJavCodeQuery: Boolean = StashDbApiService.detectJavSearchCode(
            _homeSearchExecutedQuery.value.trim().ifBlank { searchQuery.value.trim() }
        ) != null
    ): List<StashScene> {
        val filtered = applySceneFilters(rawScenes, currentSettings)
        // When user explicitly searches by a JAV code (including VR, compilation, or upcoming codes),
        // never hide or reorder exact matching code results.
        if (isExplicitJavCodeQuery) return filtered

        val javFiltered = if (isJav && (hideCompilations || hideVr)) {
            filtered.filterNot { scene ->
                (hideCompilations && StashDbApiService.isCompilationScene(scene)) ||
                    (hideVr && StashDbApiService.isVrScene(scene))
            }
        } else {
            filtered
        }

        val todayKey = com.example.data.util.SceneReleasePolicy.currentLocalDateKey()
        val upcomingFiltered = if (currentSettings.hideUpcomingJavScenes) {
            javFiltered.filterNot { com.example.data.util.SceneReleasePolicy.isUpcomingScene(it, todayKey) }
        } else {
            javFiltered
        }
        return com.example.data.util.SceneReleasePolicy.demoteUpcomingAfterReleased(upcomingFiltered, todayKey)
    }

    internal data class HomeSearchRouting(
        val isJavCodeQuery: Boolean,
        val isStashEnabled: Boolean,
        val isJavEnabled: Boolean,
        val includeStashStudios: Boolean,
        val includeJavActors: Boolean,
        val includeJavStudios: Boolean
    )

    internal fun resolveHomeSearchRouting(
        query: String,
        currentSettings: SettingsEntity = settings.value
    ): HomeSearchRouting {
        val isJavCodeQuery = StashDbApiService.detectJavSearchCode(query.trim()) != null
        val isStashEnabled = !isJavCodeQuery && !currentSettings.disabledCatalogIds.contains("STASHDB_TRENDING")
        val isJavEnabled = isJavCodeQuery || !currentSettings.disabledCatalogIds.contains("JAVSTASH_TRENDING")
        val includeJavActors = isJavEnabled && !isJavCodeQuery
        val includeJavStudios = isJavEnabled && !isJavCodeQuery
        return HomeSearchRouting(
            isJavCodeQuery = isJavCodeQuery,
            isStashEnabled = isStashEnabled,
            isJavEnabled = isJavEnabled,
            includeStashStudios = isStashEnabled,
            includeJavActors = includeJavActors,
            includeJavStudios = includeJavStudios
        )
    }

    private fun isSearchStudioAllowed(studio: StashStudio, currentSettings: SettingsEntity): Boolean {
        if (isStudioBlocked(studio.id, studio.name, currentSettings)) return false
        val parentName = studio.parentName?.trim()
        if (!parentName.isNullOrBlank() && isStudioBlocked(null, parentName, currentSettings)) return false
        return true
    }

    private fun sortAndFilterHomeSearchStudios(
        rawStudios: List<StashStudio>,
        query: String,
        currentSettings: SettingsEntity = settings.value
    ): List<StashStudio> {
        return rawStudios
            .filter { isSearchStudioAllowed(it, currentSettings) }
            .sortedWith(
                compareByDescending<StashStudio> { scoreSearchMatch(it.name, emptyList(), query) }
                    .thenByDescending { if (!it.logoUrl.isNullOrBlank()) 1 else 0 }
                    .thenBy { it.name.lowercase() }
            )
    }

    @Suppress("SENSELESS_COMPARISON")
    private fun refreshHomeSearchFilter(
        currentSettings: SettingsEntity = settings.value,
        hideCompilations: Boolean = _hideJavCompilations.value,
        hideVr: Boolean = _hideJavVr.value
    ) {
        if (_rawHomeSearchActors == null || _rawHomeSearchScenes == null) return
        val activeQuery = _homeSearchExecutedQuery.value.trim().ifBlank { searchQuery.value.trim() }
        val routing = resolveHomeSearchRouting(activeQuery, currentSettings)
        val isJavCodeQuery = routing.isJavCodeQuery
        val isStashEnabled = routing.isStashEnabled
        val isJavEnabled = routing.isJavEnabled

        if (!isStashEnabled) {
            _homeSearchActors.value = emptyList()
            _homeSearchStudios.value = emptyList()
            _homeSearchScenes.value = emptyList()
            _homeSearchScenesTotalCount.value = 0
            _homeSearchScenesCanLoadMore.value = false
            _homeSearchStashError.value = null
        } else {
            val rawActors = _rawHomeSearchActors.value.ifEmpty { _homeSearchActors.value }
            if (rawActors.isNotEmpty() || _homeSearchActors.value.isNotEmpty()) {
                _homeSearchActors.value = rawActors.filter {
                    StashDbApiService.isPerformerAllowed(it, currentSettings.blockMalePerformers)
                }
            }
            val rawStudios = _rawHomeSearchStudios.value.ifEmpty { _homeSearchStudios.value }
            if (rawStudios.isNotEmpty() || _homeSearchStudios.value.isNotEmpty()) {
                _homeSearchStudios.value = sortAndFilterHomeSearchStudios(
                    rawStudios = rawStudios,
                    query = activeQuery,
                    currentSettings = currentSettings
                )
            }
            if (_rawHomeSearchScenes.value.isNotEmpty() || _homeSearchScenes.value.isNotEmpty()) {
                val filtered = applyHomeSearchSceneFilters(
                    rawScenes = _rawHomeSearchScenes.value,
                    isJav = false,
                    currentSettings = currentSettings,
                    hideCompilations = hideCompilations,
                    hideVr = hideVr,
                    isExplicitJavCodeQuery = false
                )
                _homeSearchScenes.value = filtered
                _homeSearchScenesTotalCount.value = computeEffectiveSearchScenesCount(
                    serverCount = rawHomeSearchScenesServerCount,
                    rawLoadedCount = _rawHomeSearchScenes.value.size,
                    filteredLoadedCount = filtered.size,
                    canLoadMore = _homeSearchScenesCanLoadMore.value
                )
            }
        }

        if (!isJavEnabled) {
            _homeSearchJavActors.value = emptyList()
            _homeSearchJavStudios.value = emptyList()
            _homeSearchJavScenes.value = emptyList()
            _homeSearchJavScenesTotalCount.value = 0
            _homeSearchJavScenesCanLoadMore.value = false
            _homeSearchJavError.value = null
        } else {
            if (isJavCodeQuery) {
                _homeSearchJavActors.value = emptyList()
                _homeSearchJavStudios.value = emptyList()
            } else {
                val rawJavActors = _rawHomeSearchJavActors.value.ifEmpty { _homeSearchJavActors.value }
                if (rawJavActors.isNotEmpty() || _homeSearchJavActors.value.isNotEmpty()) {
                    _homeSearchJavActors.value = rawJavActors.filter {
                        StashDbApiService.isPerformerAllowed(it, currentSettings.blockMalePerformers)
                    }
                }
                val rawJavStudios = _rawHomeSearchJavStudios.value.ifEmpty { _homeSearchJavStudios.value }
                if (rawJavStudios.isNotEmpty() || _homeSearchJavStudios.value.isNotEmpty()) {
                    _homeSearchJavStudios.value = sortAndFilterHomeSearchStudios(
                        rawStudios = rawJavStudios,
                        query = activeQuery,
                        currentSettings = currentSettings
                    )
                }
            }
            if (_rawHomeSearchJavScenes.value.isNotEmpty() || _homeSearchJavScenes.value.isNotEmpty()) {
                val filtered = applyHomeSearchSceneFilters(
                    rawScenes = _rawHomeSearchJavScenes.value,
                    isJav = true,
                    currentSettings = currentSettings,
                    hideCompilations = hideCompilations,
                    hideVr = hideVr,
                    isExplicitJavCodeQuery = isJavCodeQuery
                )
                _homeSearchJavScenes.value = filtered
                _homeSearchJavScenesTotalCount.value = computeEffectiveSearchScenesCount(
                    serverCount = rawHomeSearchJavScenesServerCount,
                    rawLoadedCount = _rawHomeSearchJavScenes.value.size,
                    filteredLoadedCount = filtered.size,
                    canLoadMore = _homeSearchJavScenesCanLoadMore.value
                )
            }
        }
    }

    fun searchHomeStashDb(query: String, forceRefresh: Boolean = false) {
        val q = query.trim()
        if (q.isEmpty()) {
            clearHomeSearchResults()
            return
        }

        val currentSettings = settings.value
        val hideCompilations = _hideJavCompilations.value
        val hideVr = _hideJavVr.value
        val javCodeSpec = StashDbApiService.detectJavSearchCode(q)
        val isJavCodeQuery = javCodeSpec != null
        val normalizedQueryKey = (javCodeSpec?.canonicalCode ?: q).lowercase()
        val requestSignature = buildHomeSearchSignature(normalizedQueryKey, currentSettings, hideCompilations, hideVr)

        // Prevent duplicate/self-cancelling launches from debounce + IME submit or returning with identical settings
        if (!forceRefresh) {
            if (_isHomeSearchLoading.value && requestSignature == lastStartedHomeSearchSignature) {
                _homeSearchExecutedQuery.value = q
                return
            }
            if (!_isHomeSearchLoading.value && requestSignature == lastCompletedHomeSearchSignature) {
                _homeSearchExecutedQuery.value = q
                return
            }
        }

        // Route explicit JAV code queries exclusively to JAVStash scenes (even if JAVStash catalog is hidden on Home),
        // while general queries search enabled StashDB and JAVStash catalogs (actors + scenes).
        val routing = resolveHomeSearchRouting(q, currentSettings)
        val isStashEnabled = routing.isStashEnabled
        val isJavEnabled = routing.isJavEnabled

        if (!isStashEnabled && !isJavEnabled) {
            homeSearchJob?.cancel()
            lastStartedHomeSearchSignature = requestSignature
            lastCompletedHomeSearchSignature = requestSignature
            lastExecutedHomeSearchNormalizedQuery = normalizedQueryKey
            _homeSearchExecutedQuery.value = q
            _isHomeSearchLoading.value = false
            _homeSearchActors.value = emptyList()
            _homeSearchJavActors.value = emptyList()
            _rawHomeSearchStudios.value = emptyList()
            _homeSearchStudios.value = emptyList()
            _rawHomeSearchJavStudios.value = emptyList()
            _homeSearchJavStudios.value = emptyList()
            _rawHomeSearchScenes.value = emptyList()
            _homeSearchScenes.value = emptyList()
            _homeSearchScenesTotalCount.value = 0
            rawHomeSearchScenesServerCount = 0
            _rawHomeSearchJavScenes.value = emptyList()
            _homeSearchJavScenes.value = emptyList()
            _homeSearchJavScenesTotalCount.value = 0
            rawHomeSearchJavScenesServerCount = 0
            _homeSearchStashError.value = null
            _homeSearchJavError.value = null
            _homeSearchError.value = "Both StashDB and JAVStash catalogs are disabled in Catalogues Management (or paste a JAV code to search JAVStash)"
            return
        }

        homeSearchJob?.cancel()
        homeSearchStashLoadMoreJob?.cancel()
        homeSearchJavLoadMoreJob?.cancel()
        _isHomeSearchScenesLoadingMore.value = false
        _isHomeSearchJavScenesLoadingMore.value = false
        lastStartedHomeSearchSignature = requestSignature
        val isNewNormalizedQuery = !normalizedQueryKey.equals(lastExecutedHomeSearchNormalizedQuery, ignoreCase = true)
        lastExecutedHomeSearchNormalizedQuery = normalizedQueryKey
        _homeSearchExecutedQuery.value = q

        homeSearchJob = viewModelScope.launch(Dispatchers.IO) {
            _isHomeSearchLoading.value = true
            _homeSearchError.value = null
            _homeSearchStashError.value = null
            _homeSearchJavError.value = null
            val stashApiKey = currentSettings.stashDbApiKey.ifBlank { com.example.data.TestDefaults.STASHDB_KEY }
            val javApiKey = currentSettings.javstashApiKey.ifBlank { com.example.data.TestDefaults.JAVSTASH_KEY }

            try {
                // Reset scroll and clear old rows immediately when transitioning to a genuinely different query
                if (isNewNormalizedQuery || forceRefresh) {
                    _rawHomeSearchActors.value = emptyList()
                    _homeSearchActors.value = emptyList()
                    _rawHomeSearchJavActors.value = emptyList()
                    _homeSearchJavActors.value = emptyList()
                    _rawHomeSearchStudios.value = emptyList()
                    _homeSearchStudios.value = emptyList()
                    _rawHomeSearchJavStudios.value = emptyList()
                    _homeSearchJavStudios.value = emptyList()
                    _rawHomeSearchScenes.value = emptyList()
                    _homeSearchScenes.value = emptyList()
                    _homeSearchScenesTotalCount.value = 0
                    rawHomeSearchScenesServerCount = 0
                    _rawHomeSearchJavScenes.value = emptyList()
                    _homeSearchJavScenes.value = emptyList()
                    _homeSearchJavScenesTotalCount.value = 0
                    rawHomeSearchJavScenesServerCount = 0
                    homeSearchScenePage = 1
                    homeSearchJavScenePage = 1
                    _homeSearchScenesCanLoadMore.value = false
                    _homeSearchJavScenesCanLoadMore.value = false
                    saveScrollPosition("home_search_vertical", 0, 0)
                    saveScrollPosition("home_search_row_actor", 0, 0)
                    saveScrollPosition("home_search_row_jav_actor", 0, 0)
                    saveScrollPosition("home_search_row_studio", 0, 0)
                    saveScrollPosition("home_search_row_jav_studio", 0, 0)
                    saveScrollPosition("home_search_row_scene", 0, 0)
                    saveScrollPosition("home_search_row_jav_scene", 0, 0)
                } else {
                    if (!isStashEnabled) {
                        _rawHomeSearchActors.value = emptyList()
                        _homeSearchActors.value = emptyList()
                        _rawHomeSearchStudios.value = emptyList()
                        _homeSearchStudios.value = emptyList()
                        _rawHomeSearchScenes.value = emptyList()
                        _homeSearchScenes.value = emptyList()
                        _homeSearchScenesTotalCount.value = 0
                        rawHomeSearchScenesServerCount = 0
                        _homeSearchScenesCanLoadMore.value = false
                    }
                    if (!isJavEnabled) {
                        _rawHomeSearchJavActors.value = emptyList()
                        _homeSearchJavActors.value = emptyList()
                        _rawHomeSearchJavStudios.value = emptyList()
                        _homeSearchJavStudios.value = emptyList()
                        _rawHomeSearchJavScenes.value = emptyList()
                        _homeSearchJavScenes.value = emptyList()
                        _homeSearchJavScenesTotalCount.value = 0
                        rawHomeSearchJavScenesServerCount = 0
                        _homeSearchJavScenesCanLoadMore.value = false
                    }
                }

                data class ProviderSearchStatus(
                    val hadAnySuccess: Boolean,
                    val errorMessage: String?
                )

                suspend fun runProviderSearch(
                    isJav: Boolean,
                    includeActors: Boolean,
                    includeStudios: Boolean,
                    apiKey: String,
                    rawActorsTarget: MutableStateFlow<List<StashPerformer>>,
                    actorsTarget: MutableStateFlow<List<StashPerformer>>,
                    rawStudiosTarget: MutableStateFlow<List<StashStudio>>,
                    studiosTarget: MutableStateFlow<List<StashStudio>>,
                    rawScenesTarget: MutableStateFlow<List<StashScene>>,
                    scenesTarget: MutableStateFlow<List<StashScene>>,
                    scenesCountTarget: MutableStateFlow<Int>,
                    canLoadMoreTarget: MutableStateFlow<Boolean>,
                    errorTarget: MutableStateFlow<String?>
                ): ProviderSearchStatus = coroutineScope {
                    val statusLock = Any()
                    var anySuccess = false
                    val errors = mutableListOf<String>()

                    // 1. Direct Scene search matching StashDB / JAVStash searchScenes engine & exact count
                    val scenesJob = launch {
                        val res = StashDbApiService.queryScenesByTerm(
                            query = q,
                            apiKey = apiKey,
                            page = 1,
                            perPage = homeSearchScenesPerPage,
                            blockMalePerformers = currentSettings.blockMalePerformers,
                            isJavStash = isJav,
                            lightweight = true
                        )
                        val queryResult = res.getOrNull()
                        val fetched = queryResult?.scenes.orEmpty()
                        val serverCount = queryResult?.count ?: 0
                        val hasMorePages = fetched.isNotEmpty() && if (serverCount > 0) {
                            homeSearchScenesPerPage < serverCount
                        } else {
                            fetched.size >= homeSearchScenesPerPage
                        }
                        if (isJav) {
                            homeSearchJavScenePage = 1
                            rawHomeSearchJavScenesServerCount = serverCount
                        } else {
                            homeSearchScenePage = 1
                            rawHomeSearchScenesServerCount = serverCount
                        }
                        canLoadMoreTarget.value = hasMorePages

                        synchronized(statusLock) {
                            if (res.isSuccess) anySuccess = true else res.exceptionOrNull()?.message?.let { errors.add(it) }
                        }

                        rawScenesTarget.value = fetched
                        val latestSettings = settings.value
                        val filtered = applyHomeSearchSceneFilters(
                            rawScenes = fetched,
                            isJav = isJav,
                            currentSettings = latestSettings,
                            hideCompilations = _hideJavCompilations.value,
                            hideVr = _hideJavVr.value,
                            isExplicitJavCodeQuery = isJavCodeQuery
                        )
                        scenesTarget.value = filtered
                        scenesCountTarget.value = computeEffectiveSearchScenesCount(
                            serverCount = serverCount,
                            rawLoadedCount = fetched.size,
                            filteredLoadedCount = filtered.size,
                            canLoadMore = hasMorePages
                        )
                    }

                    // 2. Direct Performer search (skipped for explicit JAV scene code lookups)
                    val actorsJob = if (includeActors) {
                        launch {
                            val res = StashDbApiService.searchPerformers(
                                query = q,
                                apiKey = apiKey,
                                blockMalePerformers = currentSettings.blockMalePerformers,
                                isJavStash = isJav
                            )
                            synchronized(statusLock) {
                                if (res.isSuccess) anySuccess = true else res.exceptionOrNull()?.message?.let { errors.add(it) }
                            }
                            val rawActors = res.getOrDefault(emptyList())
                            val sortedActors = rawActors
                                .filter { StashDbApiService.isPerformerAllowed(it, settings.value.blockMalePerformers) }
                                .sortedWith(
                                    compareByDescending<StashPerformer> { scoreSearchMatch(it.name, it.aliases, q) }
                                        .thenByDescending { if (!it.imageUrl.isNullOrBlank()) 1 else 0 }
                                        .thenBy { it.name.lowercase() }
                                )
                            rawActorsTarget.value = sortedActors
                            actorsTarget.value = sortedActors
                        }
                    } else {
                        rawActorsTarget.value = emptyList()
                        actorsTarget.value = emptyList()
                        null
                    }

                    // 3. Direct Studio search (skipped for explicit JAV scene code lookups)
                    val studiosJob = if (includeStudios) {
                        launch {
                            val res = StashDbApiService.searchStudios(
                                query = q,
                                apiKey = apiKey,
                                isJavStash = isJav
                            )
                            synchronized(statusLock) {
                                if (res.isSuccess) anySuccess = true else res.exceptionOrNull()?.message?.let { errors.add(it) }
                            }
                            val rawStudios = res.getOrDefault(emptyList())
                            rawStudiosTarget.value = rawStudios
                            studiosTarget.value = sortAndFilterHomeSearchStudios(
                                rawStudios = rawStudios,
                                query = q,
                                currentSettings = settings.value
                            )
                        }
                    } else {
                        rawStudiosTarget.value = emptyList()
                        studiosTarget.value = emptyList()
                        null
                    }

                    scenesJob.join()
                    actorsJob?.join()
                    studiosJob?.join()

                    val finalError = synchronized(statusLock) {
                        if (!anySuccess && errors.isNotEmpty()) {
                            errors.first()
                        } else {
                            null
                        }
                    }
                    errorTarget.value = finalError
                    ProviderSearchStatus(
                        hadAnySuccess = anySuccess,
                        errorMessage = finalError
                    )
                }

                var stashStatus: ProviderSearchStatus? = null
                var javStatus: ProviderSearchStatus? = null

                coroutineScope {
                    val stashDeferred = if (isStashEnabled) {
                        async {
                            runProviderSearch(
                                isJav = false,
                                includeActors = true,
                                includeStudios = routing.includeStashStudios,
                                apiKey = stashApiKey,
                                rawActorsTarget = _rawHomeSearchActors,
                                actorsTarget = _homeSearchActors,
                                rawStudiosTarget = _rawHomeSearchStudios,
                                studiosTarget = _homeSearchStudios,
                                rawScenesTarget = _rawHomeSearchScenes,
                                scenesTarget = _homeSearchScenes,
                                scenesCountTarget = _homeSearchScenesTotalCount,
                                canLoadMoreTarget = _homeSearchScenesCanLoadMore,
                                errorTarget = _homeSearchStashError
                            )
                        }
                    } else null

                    val javDeferred = if (isJavEnabled) {
                        async {
                            runProviderSearch(
                                isJav = true,
                                includeActors = routing.includeJavActors,
                                includeStudios = routing.includeJavStudios,
                                apiKey = javApiKey,
                                rawActorsTarget = _rawHomeSearchJavActors,
                                actorsTarget = _homeSearchJavActors,
                                rawStudiosTarget = _rawHomeSearchJavStudios,
                                studiosTarget = _homeSearchJavStudios,
                                rawScenesTarget = _rawHomeSearchJavScenes,
                                scenesTarget = _homeSearchJavScenes,
                                scenesCountTarget = _homeSearchJavScenesTotalCount,
                                canLoadMoreTarget = _homeSearchJavScenesCanLoadMore,
                                errorTarget = _homeSearchJavError
                            )
                        }
                    } else null

                    stashStatus = stashDeferred?.await()
                    javDeferred?.await()?.let { javStatus = it }
                }

                val enabledStatuses = listOfNotNull(stashStatus, javStatus)
                val allEnabledFailed = enabledStatuses.isNotEmpty() && enabledStatuses.none { it.hadAnySuccess }
                if (allEnabledFailed) {
                    _homeSearchError.value = enabledStatuses.firstNotNullOfOrNull { it.errorMessage }
                        ?: "Network request failed. Check your connection or API keys."
                    // Do not mark a full failure as completed so returning retries automatically
                    lastCompletedHomeSearchSignature = ""
                } else {
                    lastCompletedHomeSearchSignature = requestSignature
                }
                _isHomeSearchLoading.value = false
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                lastCompletedHomeSearchSignature = ""
                _homeSearchError.value = e.message ?: "Failed to perform search"
                _isHomeSearchLoading.value = false
            }
        }
    }

    fun loadMoreHomeSearchScenes(isJav: Boolean) {
        val q = _homeSearchExecutedQuery.value.trim().ifBlank { searchQuery.value.trim() }
        if (q.isEmpty() || _isHomeSearchLoading.value) return
        val loadingMoreFlow = if (isJav) _isHomeSearchJavScenesLoadingMore else _isHomeSearchScenesLoadingMore
        val canLoadMoreFlow = if (isJav) _homeSearchJavScenesCanLoadMore else _homeSearchScenesCanLoadMore
        if (loadingMoreFlow.value || !canLoadMoreFlow.value) return

        val currentSettings = settings.value
        val apiKey = if (isJav) {
            currentSettings.javstashApiKey.ifBlank { com.example.data.TestDefaults.JAVSTASH_KEY }
        } else {
            currentSettings.stashDbApiKey.ifBlank { com.example.data.TestDefaults.STASHDB_KEY }
        }
        if (apiKey.isBlank()) {
            canLoadMoreFlow.value = false
            return
        }

        loadingMoreFlow.value = true
        val nextPage = if (isJav) homeSearchJavScenePage + 1 else homeSearchScenePage + 1
        val job = viewModelScope.launch(Dispatchers.IO) {
            try {
                val res = StashDbApiService.queryScenesByTerm(
                    query = q,
                    apiKey = apiKey,
                    page = nextPage,
                    perPage = homeSearchScenesPerPage,
                    blockMalePerformers = settings.value.blockMalePerformers,
                    isJavStash = isJav,
                    lightweight = true
                )
                res.onSuccess { queryResult ->
                    val fetched = queryResult.scenes
                    val serverCount = maxOf(
                        queryResult.count,
                        if (isJav) rawHomeSearchJavScenesServerCount else rawHomeSearchScenesServerCount
                    )
                    if (isJav) {
                        homeSearchJavScenePage = nextPage
                        rawHomeSearchJavScenesServerCount = serverCount
                    } else {
                        homeSearchScenePage = nextPage
                        rawHomeSearchScenesServerCount = serverCount
                    }
                    val rawTarget = if (isJav) _rawHomeSearchJavScenes else _rawHomeSearchScenes
                    val filteredTarget = if (isJav) _homeSearchJavScenes else _homeSearchScenes
                    val totalCountTarget = if (isJav) _homeSearchJavScenesTotalCount else _homeSearchScenesTotalCount
                    val mergedRaw = (rawTarget.value + fetched).distinctBy { it.id }
                    rawTarget.value = mergedRaw
                    val filtered = applyHomeSearchSceneFilters(
                        rawScenes = mergedRaw,
                        isJav = isJav,
                        currentSettings = settings.value,
                        hideCompilations = _hideJavCompilations.value,
                        hideVr = _hideJavVr.value
                    )
                    filteredTarget.value = filtered
                    val hasMore = fetched.isNotEmpty() && if (serverCount > 0) {
                        nextPage * homeSearchScenesPerPage < serverCount
                    } else {
                        fetched.size >= homeSearchScenesPerPage
                    }
                    canLoadMoreFlow.value = hasMore
                    totalCountTarget.value = computeEffectiveSearchScenesCount(
                        serverCount = serverCount,
                        rawLoadedCount = mergedRaw.size,
                        filteredLoadedCount = filtered.size,
                        canLoadMore = hasMore
                    )
                }.onFailure {
                    canLoadMoreFlow.value = false
                }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
            } finally {
                loadingMoreFlow.value = false
            }
        }
        if (isJav) {
            homeSearchJavLoadMoreJob = job
        } else {
            homeSearchStashLoadMoreJob = job
        }
    }

    fun clearHomeSearchResults() {
        homeSearchJob?.cancel()
        homeSearchStashLoadMoreJob?.cancel()
        homeSearchJavLoadMoreJob?.cancel()
        lastStartedHomeSearchSignature = ""
        lastCompletedHomeSearchSignature = ""
        lastExecutedHomeSearchNormalizedQuery = ""
        homeSearchScenePage = 1
        homeSearchJavScenePage = 1
        rawHomeSearchScenesServerCount = 0
        rawHomeSearchJavScenesServerCount = 0
        _homeSearchExecutedQuery.value = ""
        _isHomeSearchLoading.value = false
        _isHomeSearchScenesLoadingMore.value = false
        _isHomeSearchJavScenesLoadingMore.value = false
        _homeSearchScenesCanLoadMore.value = false
        _homeSearchJavScenesCanLoadMore.value = false
        _rawHomeSearchActors.value = emptyList()
        _homeSearchActors.value = emptyList()
        _rawHomeSearchJavActors.value = emptyList()
        _homeSearchJavActors.value = emptyList()
        _rawHomeSearchStudios.value = emptyList()
        _homeSearchStudios.value = emptyList()
        _rawHomeSearchJavStudios.value = emptyList()
        _homeSearchJavStudios.value = emptyList()
        _rawHomeSearchScenes.value = emptyList()
        _homeSearchScenes.value = emptyList()
        _homeSearchScenesTotalCount.value = 0
        _rawHomeSearchJavScenes.value = emptyList()
        _homeSearchJavScenes.value = emptyList()
        _homeSearchJavScenesTotalCount.value = 0
        _homeSearchError.value = null
        _homeSearchStashError.value = null
        _homeSearchJavError.value = null
    }

    @Suppress("SENSELESS_COMPARISON")
    private fun refreshHomeCatalogFilter(currentSettings: SettingsEntity = settings.value) {
        if (_rawHomeStashScenes != null && _rawHomeStashScenes.value.isNotEmpty()) {
            _homeStashTrendingScenes.value = applyHomeFeedFiltersAndOrder(
                _rawHomeStashScenes.value,
                currentSettings,
                isLatestSorted = false
            )
        }
        if (_rawHomeJavStashScenes != null && _rawHomeJavStashScenes.value.isNotEmpty()) {
            _homeJavStashTrendingScenes.value = applyHomeFeedFiltersAndOrder(
                _rawHomeJavStashScenes.value,
                currentSettings,
                isLatestSorted = false
            )
        }
        if (_rawHomeSexMexScenes != null && _rawHomeSexMexScenes.value.isNotEmpty()) {
            _homeSexMexLatestScenes.value = applyHomeFeedFiltersAndOrder(
                _rawHomeSexMexScenes.value,
                currentSettings,
                isLatestSorted = false
            )
        }
        val actorSource = if (_rawSavedActorCatalogs != null && _rawSavedActorCatalogs.value.isNotEmpty()) {
            _rawSavedActorCatalogs.value
        } else {
            _savedActorCatalogs?.value.orEmpty()
        }
        if (actorSource.isNotEmpty()) {
            _savedActorCatalogs.value = actorSource.mapValues { (_, list) ->
                applyHomeFeedFiltersAndOrder(list, currentSettings, isLatestSorted = true)
            }
        }
        val studioSource = if (_rawSavedStudioCatalogs != null && _rawSavedStudioCatalogs.value.isNotEmpty()) {
            _rawSavedStudioCatalogs.value
        } else {
            _savedStudioCatalogs?.value.orEmpty()
        }
        if (studioSource.isNotEmpty()) {
            _savedStudioCatalogs.value = studioSource.mapValues { (_, list) ->
                applyHomeFeedFiltersAndOrder(list, currentSettings, isLatestSorted = true)
            }
        }
        if (_savedCatalogScenes != null && _savedCatalogScenes.value.isNotEmpty()) {
            _savedCatalogScenes.value = _savedCatalogScenes.value.map { scene ->
                StashDbApiService.applyBlockMalePerformersToScene(scene, currentSettings.blockMalePerformers)
            }
        }
        if (_historyScenes != null && _historyScenes.value.isNotEmpty()) {
            _historyScenes.value = _historyScenes.value.map { scene ->
                StashDbApiService.applyBlockMalePerformersToScene(scene, currentSettings.blockMalePerformers)
            }
        }
    }

    // Dynamic Saved Home Catalogs for Actors and Studios (raw cache preserves upcoming scenes when toggling Hide Upcoming)
    private val _rawSavedActorCatalogs = MutableStateFlow<Map<String, List<StashScene>>>(emptyMap())
    private val _savedActorCatalogs = MutableStateFlow<Map<String, List<StashScene>>>(emptyMap())
    val savedActorCatalogs: StateFlow<Map<String, List<StashScene>>> = _savedActorCatalogs.asStateFlow()

    private val _rawSavedStudioCatalogs = MutableStateFlow<Map<String, List<StashScene>>>(emptyMap())
    private val _savedStudioCatalogs = MutableStateFlow<Map<String, List<StashScene>>>(emptyMap())
    val savedStudioCatalogs: StateFlow<Map<String, List<StashScene>>> = _savedStudioCatalogs.asStateFlow()

    private val _loadingCatalogIds = MutableStateFlow<Set<String>>(emptySet())
    val loadingCatalogIds: StateFlow<Set<String>> = _loadingCatalogIds.asStateFlow()

    private val _isCheckingNotifications = MutableStateFlow(false)
    val isCheckingNotifications: StateFlow<Boolean> = _isCheckingNotifications.asStateFlow()

    private val _lastNotificationCheckTime = MutableStateFlow(0L)
    val lastNotificationCheckTime: StateFlow<Long> = _lastNotificationCheckTime.asStateFlow()

    val backgroundSyncState: StateFlow<BackgroundSyncState> = NotificationSyncMetadata.state

    val isPeriodicBackgroundSyncScheduled: StateFlow<Boolean> =
        NotificationSyncScheduler.observePeriodicWorkScheduled(getApplication())
            .stateIn(viewModelScope, SharingStarted.Eagerly, true)

    private val _isAppInForeground = MutableStateFlow(true)

    fun setAppInForeground(inForeground: Boolean) {
        _isAppInForeground.value = inForeground
    }

    fun setSmartPowerGuardEnabled(enabled: Boolean) {
        NotificationSyncMetadata.setSmartPowerGuardEnabled(getApplication(), enabled)
    }

    fun isBatteryOptimizationIgnored(): Boolean =
        NotificationSyncMetadata.isBatteryOptimizationIgnored(getApplication())

    fun openBatteryOptimizationSettings() {
        NotificationSyncMetadata.openBatteryOptimizationSettings(getApplication())
    }

    private fun actorBaselineKey(actorName: String): String =
        NotificationSyncEngine.actorBaselineKey(actorName)

    private fun studioBaselineKey(studioName: String): String =
        NotificationSyncEngine.studioBaselineKey(studioName)

    fun toggleSaveActor(performer: StashPerformer) {
        val cleanName = com.example.ui.screens.cleanPerformerName(performer.name).ifBlank { performer.name.trim() }
        viewModelScope.launch(Dispatchers.IO) {
            val existing = repository.allActors.first().find {
                it.name.trim().equals(cleanName, ignoreCase = true) ||
                    (!performer.id.startsWith("sexmex:", ignoreCase = true) && !it.stashDbId.isNullOrBlank() && it.stashDbId == performer.id)
            }
            if (existing != null) {
                repository.deleteActorById(existing.id)
                repository.deleteBaselineByKey(actorBaselineKey(cleanName))
                repository.deletePendingUpcomingBySourceKey(actorBaselineKey(cleanName))
                _rawSavedActorCatalogs.value = _rawSavedActorCatalogs.value - cleanName
                _savedActorCatalogs.value = _savedActorCatalogs.value - cleanName
            } else {
                val newActor = ActorEntity(
                    id = UUID.randomUUID().toString(),
                    stashDbId = performer.id.takeIf { !it.startsWith("sexmex:", ignoreCase = true) && !it.startsWith("http", ignoreCase = true) },
                    name = cleanName,
                    imageUrl = performer.imageUrl.orEmpty(),
                    originalImageUrl = performer.imageUrl,
                    isJavStash = performer.isJavStash
                )
                repository.insertActor(newActor)
                loadScenesForSavedActor(newActor)
            }
        }
    }

    fun toggleSaveStudio(studioId: String?, studioName: String, studioLogo: String? = null, isJavStash: Boolean = false) {
        val cleanName = studioName.trim()
        if (cleanName.isBlank()) return
        viewModelScope.launch(Dispatchers.IO) {
            val existing = repository.allStudios.first().find {
                it.name.trim().equals(cleanName, ignoreCase = true) ||
                    (!studioId.isNullOrBlank() && !it.stashDbId.isNullOrBlank() && it.stashDbId == studioId)
            }
            if (existing != null) {
                repository.deleteStudioById(existing.id)
                repository.deleteBaselineByKey(studioBaselineKey(cleanName))
                repository.deletePendingUpcomingBySourceKey(studioBaselineKey(cleanName))
                _rawSavedStudioCatalogs.value = _rawSavedStudioCatalogs.value - cleanName
                _savedStudioCatalogs.value = _savedStudioCatalogs.value - cleanName
            } else {
                val currentSettingsSnapshot = repository.getSettingsOnce() ?: settings.value
                val globalConfigHex = com.example.data.local.entity
                    .parseStudioLogoConfigs(currentSettingsSnapshot.studioLogoConfigsJson)[
                    com.example.data.local.entity.normalizeStudioConfigKey(cleanName)
                ]?.circleBgColorHex
                val effectiveStudioLogo = studioLogo?.trim()?.takeIf { it.isNotEmpty() }
                    ?: if (cleanName.equals("SexMex", ignoreCase = true)) {
                        com.example.network.SexMexScraper.SEXMEX_LOGO_URL
                    } else {
                        null
                    }
                val newStudio = StudioEntity(
                    id = UUID.randomUUID().toString(),
                    stashDbId = studioId?.takeIf { !it.equals("sexmex", ignoreCase = true) && !it.startsWith("http", ignoreCase = true) },
                    name = cleanName,
                    imageUrl = effectiveStudioLogo,
                    logoUrl = effectiveStudioLogo,
                    logoBgColor = globalConfigHex,
                    isJavStash = isJavStash
                )
                repository.insertStudio(newStudio)
                loadScenesForSavedStudio(newStudio)
            }
        }
    }

    private val catalogSyncSemaphore = kotlinx.coroutines.sync.Semaphore(3)

    private suspend fun fetchAndSyncSavedActorInternal(actor: ActorEntity): Int {
        _loadingCatalogIds.update { it + actor.name }
        return try {
            catalogSyncSemaphore.acquire()
            val (delta, fetched) = try {
                NotificationSyncEngine.syncSingleActor(getApplication(), actor)
            } finally {
                catalogSyncSemaphore.release()
            }
            if (fetched.isNotEmpty()) {
                val filtered = applyHomeFeedFiltersAndOrder(fetched, settings.value, isLatestSorted = true)
                _rawSavedActorCatalogs.update { it + (actor.name to fetched) }
                _savedActorCatalogs.update { it + (actor.name to filtered) }
            }
            delta
        } finally {
            _loadingCatalogIds.update { it - actor.name }
        }
    }

    private suspend fun fetchAndSyncSavedStudioInternal(studio: StudioEntity): Int {
        _loadingCatalogIds.update { it + studio.name }
        return try {
            catalogSyncSemaphore.acquire()
            val (delta, fetched) = try {
                NotificationSyncEngine.syncSingleStudio(getApplication(), studio)
            } finally {
                catalogSyncSemaphore.release()
            }
            if (fetched.isNotEmpty()) {
                val filtered = applyHomeFeedFiltersAndOrder(fetched, settings.value, isLatestSorted = true)
                _rawSavedStudioCatalogs.update { it + (studio.name to fetched) }
                _savedStudioCatalogs.update { it + (studio.name to filtered) }
            }
            delta
        } finally {
            _loadingCatalogIds.update { it - studio.name }
        }
    }

    private fun loadScenesForSavedActor(actor: ActorEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            fetchAndSyncSavedActorInternal(actor)
        }
    }

    private fun loadScenesForSavedStudio(studio: StudioEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            fetchAndSyncSavedStudioInternal(studio)
        }
    }

    fun syncSavedCatalogsOnStartup(forceCheckAll: Boolean = false) {
        viewModelScope.launch(Dispatchers.IO) {
            val actors = repository.allActors.first()
            val studios = repository.allStudios.first()
            actors.forEach { actor ->
                if (forceCheckAll || !_savedActorCatalogs.value.containsKey(actor.name)) {
                    loadScenesForSavedActor(actor)
                }
            }
            studios.forEach { studio ->
                if (forceCheckAll || !_savedStudioCatalogs.value.containsKey(studio.name)) {
                    loadScenesForSavedStudio(studio)
                }
            }
            _customPornhubCatalogues.value.forEach { phCat ->
                if (forceCheckAll || !_customPornhubCatalogScenes.value.containsKey(phCat.id)) {
                    loadScenesForCustomPornhubCatalogue(phCat, forceRefresh = forceCheckAll)
                }
            }
            if (_savedChaturbateModels.value.isNotEmpty()) {
                checkSavedLiveModelsForNotifications()
            }
            _lastNotificationCheckTime.value = System.currentTimeMillis()
        }
    }

    fun checkNewScenesForNotifications(onComplete: ((Int) -> Unit)? = null) {
        if (_isCheckingNotifications.value) return
        viewModelScope.launch(Dispatchers.IO) {
            _isCheckingNotifications.value = true
            var totalNewFound = 0
            try {
                val result = NotificationSyncEngine.runFullSync(
                    context = getApplication(),
                    triggerSource = if (onComplete != null) "MANUAL" else "FOREGROUND",
                    force = true,
                    activeLiveFeed = _rawChaturbateRooms.value,
                    onSourceStarted = { name -> _loadingCatalogIds.value = _loadingCatalogIds.value + name },
                    onSourceFinished = { name -> _loadingCatalogIds.value = _loadingCatalogIds.value - name }
                )
                totalNewFound = result.newNotificationsCount
                if (result.actorCatalogUpdates.isNotEmpty()) {
                    _rawSavedActorCatalogs.value = _rawSavedActorCatalogs.value + result.actorCatalogUpdates
                    val latestSettings = settings.value
                    _savedActorCatalogs.value = _savedActorCatalogs.value + result.actorCatalogUpdates.mapValues { (_, list) ->
                        applyHomeFeedFiltersAndOrder(list, latestSettings, isLatestSorted = true)
                    }
                }
                if (result.studioCatalogUpdates.isNotEmpty()) {
                    _rawSavedStudioCatalogs.value = _rawSavedStudioCatalogs.value + result.studioCatalogUpdates
                    val latestSettings = settings.value
                    _savedStudioCatalogs.value = _savedStudioCatalogs.value + result.studioCatalogUpdates.mapValues { (_, list) ->
                        applyHomeFeedFiltersAndOrder(list, latestSettings, isLatestSorted = true)
                    }
                }
                result.updatedLiveModels?.let { updated ->
                    _savedChaturbateModels.value = updated
                    lastSavedChaturbateRefreshMs = result.timestampMs
                    updated.filter { it.avatarUrl.isBlank() && enrichedLiveAvatarAttempts.add(it.username.lowercase()) }
                        .forEach { enrichSavedChaturbateModelAvatar(it) }
                }
                _lastNotificationCheckTime.value = result.timestampMs
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
            } finally {
                _isCheckingNotifications.value = false
                if (onComplete != null) {
                    withContext(Dispatchers.Main) {
                        onComplete(totalNewFound)
                    }
                }
            }
        }
    }

    private fun startPeriodicNotificationMonitor() {
        NotificationSyncMetadata.initialize(getApplication())
        val persistedLastSync = NotificationSyncMetadata.state.value.lastSyncAtMs
        if (persistedLastSync > 0L) {
            _lastNotificationCheckTime.value = persistedLastSync
        }
        NotificationSyncScheduler.ensurePeriodicSyncScheduled(getApplication())

        viewModelScope.launch(Dispatchers.IO) {
            com.example.data.util.SceneNotificationHelper.ensureChannelCreated(getApplication())
            // Initial check shortly after startup while app is active in foreground
            kotlinx.coroutines.delay(8_000L)
            _isAppInForeground.first { it }
            checkNewScenesForNotifications()
            while (true) {
                // Pause foreground timer cleanly when backgrounded so WorkManager owns background delivery
                kotlinx.coroutines.delay(15 * 60 * 1000L)
                _isAppInForeground.first { it }
                checkNewScenesForNotifications()
            }
        }
        // Fast live broadcast polling runs only while app is open in foreground (every 3 minutes)
        viewModelScope.launch(Dispatchers.IO) {
            kotlinx.coroutines.delay(3 * 60 * 1000L)
            while (true) {
                _isAppInForeground.first { it }
                if (_savedChaturbateModels.value.isNotEmpty() && !_isCheckingNotifications.value) {
                    runCatching { checkSavedLiveModelsForNotifications() }
                }
                kotlinx.coroutines.delay(3 * 60 * 1000L)
            }
        }
    }

    fun markNotificationAsRead(notificationId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.markNotificationAsRead(notificationId)
        }
    }

    fun markSceneNotificationsAsRead(sceneId: String) {
        if (sceneId.isBlank()) return
        viewModelScope.launch(Dispatchers.IO) {
            repository.markSceneNotificationsAsRead(sceneId.trim())
        }
    }

    fun markAllNotificationsAsRead() {
        viewModelScope.launch(Dispatchers.IO) {
            repository.markAllNotificationsAsRead()
        }
    }

    fun deleteNotification(notificationId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.deleteNotificationById(notificationId)
        }
    }

    fun clearAllNotifications() {
        viewModelScope.launch(Dispatchers.IO) {
            repository.clearAllNotifications()
        }
    }

    fun backfillNotificationSourceImage(
        notification: NotificationEntity,
        resolvedImageUrl: String,
        matchedActor: ActorEntity? = null,
        matchedStudio: StudioEntity? = null
    ) {
        val cleanUrl = resolvedImageUrl.trim()
        if (cleanUrl.isBlank()) return
        viewModelScope.launch(Dispatchers.IO) {
            if (notification.sourceImageUrl != cleanUrl) {
                repository.updateNotificationSourceImageUrl(notification.id, cleanUrl)
            }
            if (matchedActor != null && matchedActor.imageUrl.isBlank()) {
                repository.insertActor(matchedActor.copy(imageUrl = cleanUrl))
            }
            if (matchedStudio != null && matchedStudio.logoUrl.isNullOrBlank()) {
                repository.insertStudio(
                    matchedStudio.copy(
                        logoUrl = cleanUrl,
                        imageUrl = matchedStudio.imageUrl ?: cleanUrl
                    )
                )
            }
        }
    }

    fun openNotificationScene(notification: NotificationEntity) {
        markNotificationAsRead(notification.id)
        if (notification.sourceType.equals("LIVE_MODEL", ignoreCase = true) ||
            notification.sceneId.startsWith("cb_live:", ignoreCase = true)
        ) {
            val targetUsername = notification.sourceId.trim().removePrefix("@").ifBlank {
                notification.sceneId.removePrefix("cb_live:").trim()
            }
            val liveRoom = _rawChaturbateRooms.value.firstOrNull {
                it.username.equals(targetUsername, ignoreCase = true)
            } ?: _savedChaturbateModels.value.firstOrNull {
                it.username.equals(targetUsername, ignoreCase = true)
            } ?: deserializeChaturbateRoomFromNotification(notification)
            _isChaturbateShowingSavedOnly.value = false
            _activeChaturbateLiveRoom.value = liveRoom
            navigateTo(ScreenState.Chaturbate)
            return
        }
        val scene = deserializeStashSceneFromNotification(notification)
        navigateTo(ScreenState.StashSceneDetails(scene))
    }

    fun handleNotificationIntent(notificationId: String?, sceneId: String?) {
        if (notificationId.isNullOrBlank() && sceneId.isNullOrBlank()) return
        viewModelScope.launch(Dispatchers.IO) {
            val matched = when {
                !notificationId.isNullOrBlank() -> repository.getNotificationById(notificationId)
                !sceneId.isNullOrBlank() -> repository.getNotificationBySceneId(sceneId)
                else -> null
            }
            if (matched != null) {
                repository.markNotificationAsRead(matched.id)
                if (matched.sourceType.equals("LIVE_MODEL", ignoreCase = true) ||
                    matched.sceneId.startsWith("cb_live:", ignoreCase = true)
                ) {
                    val targetUsername = matched.sourceId.trim().removePrefix("@").ifBlank {
                        matched.sceneId.removePrefix("cb_live:").trim()
                    }
                    val liveRoom = _rawChaturbateRooms.value.firstOrNull {
                        it.username.equals(targetUsername, ignoreCase = true)
                    } ?: _savedChaturbateModels.value.firstOrNull {
                        it.username.equals(targetUsername, ignoreCase = true)
                    } ?: deserializeChaturbateRoomFromNotification(matched)
                    withContext(Dispatchers.Main) {
                        _isChaturbateShowingSavedOnly.value = false
                        _activeChaturbateLiveRoom.value = liveRoom
                        navigateTo(ScreenState.Chaturbate)
                    }
                } else {
                    val scene = deserializeStashSceneFromNotification(matched)
                    withContext(Dispatchers.Main) {
                        navigateTo(ScreenState.StashSceneDetails(scene))
                    }
                }
            }
        }
    }

    private val _isSendingTestNotification = MutableStateFlow(false)
    val isSendingTestNotification: StateFlow<Boolean> = _isSendingTestNotification.asStateFlow()

    fun sendRandomTestNotification(onComplete: (NotificationEntity?) -> Unit = {}) {
        if (_isSendingTestNotification.value) return
        viewModelScope.launch(Dispatchers.IO) {
            _isSendingTestNotification.value = true
            var createdEntity: NotificationEntity? = null
            try {
                val actors = repository.allActors.first()
                val studios = repository.allStudios.first()
                val existingNotifiedSceneIds = repository.allNotifications.first().map { it.sceneId }.toHashSet()

                data class CandidateItem(
                    val scene: StashScene,
                    val sourceType: String,
                    val sourceId: String,
                    val sourceName: String,
                    val sourceImageUrl: String
                )

                val candidates = mutableListOf<CandidateItem>()

                // 1. Collect from saved Actor catalogs
                for ((actorName, scenes) in _savedActorCatalogs.value) {
                    val actorEntity = actors.firstOrNull { it.name.equals(actorName, ignoreCase = true) }
                    for (s in scenes) {
                        candidates.add(
                            CandidateItem(
                                scene = s,
                                sourceType = "ACTOR",
                                sourceId = actorEntity?.stashDbId ?: actorEntity?.id ?: actorName,
                                sourceName = actorName,
                                sourceImageUrl = actorEntity?.imageUrl.orEmpty()
                            )
                        )
                    }
                }

                // 2. Collect from saved Studio catalogs
                for ((studioName, scenes) in _savedStudioCatalogs.value) {
                    val studioEntity = studios.firstOrNull { it.name.equals(studioName, ignoreCase = true) }
                    for (s in scenes) {
                        candidates.add(
                            CandidateItem(
                                scene = s,
                                sourceType = "STUDIO",
                                sourceId = studioEntity?.stashDbId ?: studioEntity?.id ?: studioName,
                                sourceName = studioName,
                                sourceImageUrl = (studioEntity?.logoUrl ?: studioEntity?.imageUrl).orEmpty()
                            )
                        )
                    }
                }

                // 3. Collect from Home StashDB / JAVStash feeds
                val homePool = (_rawHomeStashScenes.value + _rawHomeJavStashScenes.value).distinctBy { it.id }
                val blockMales = settings.value.blockMalePerformers
                for (rawScene in homePool) {
                    val s = StashDbApiService.applyBlockMalePerformersToScene(rawScene, blockMales)
                    val perf = s.femalePerformers.firstOrNull()
                        ?: if (!blockMales) s.allPerformers.firstOrNull() else null
                    if (perf != null && kotlin.random.Random.nextBoolean()) {
                        candidates.add(
                            CandidateItem(
                                scene = s,
                                sourceType = "ACTOR",
                                sourceId = perf.id,
                                sourceName = perf.name,
                                sourceImageUrl = perf.imageUrl.orEmpty()
                            )
                        )
                    } else {
                        val stName = s.studioName?.takeIf { it.isNotBlank() } ?: perf?.name ?: "StashDB"
                        val isStudio = !s.studioName.isNullOrBlank()
                        candidates.add(
                            CandidateItem(
                                scene = s,
                                sourceType = if (isStudio) "STUDIO" else "ACTOR",
                                sourceId = (if (isStudio) s.studioId else perf?.id) ?: s.id,
                                sourceName = stName,
                                sourceImageUrl = (if (isStudio) s.studioLogo else perf?.imageUrl).orEmpty()
                            )
                        )
                    }
                }

                // 4. If no scenes are cached in memory yet, fetch a fresh page from StashDB
                if (candidates.isEmpty()) {
                    val apiKey = settings.value.stashDbApiKey.ifBlank { com.example.data.TestDefaults.STASHDB_KEY }
                    val randomPage = (1..5).random()
                    val fetched = StashDbApiService.queryTrendingScenes(
                        apiKey = apiKey,
                        page = randomPage,
                        perPage = 20,
                        blockMalePerformers = blockMales,
                        isJavStash = false
                    ).getOrNull()?.scenes.orEmpty()

                    for (s in fetched) {
                        val perf = s.femalePerformers.firstOrNull()
                            ?: if (!blockMales) s.allPerformers.firstOrNull() else null
                        val useActor = perf != null && (s.studioName.isNullOrBlank() || kotlin.random.Random.nextBoolean())
                        candidates.add(
                            CandidateItem(
                                scene = s,
                                sourceType = if (useActor) "ACTOR" else "STUDIO",
                                sourceId = (if (useActor) perf?.id else s.studioId) ?: s.id,
                                sourceName = (if (useActor) perf?.name else s.studioName) ?: "StashDB",
                                sourceImageUrl = (if (useActor) perf?.imageUrl else s.studioLogo).orEmpty()
                            )
                        )
                    }
                }

                if (candidates.isNotEmpty()) {
                    val unnotifiedPool = candidates.filter { it.scene.id !in existingNotifiedSceneIds }
                    val chosen = (if (unnotifiedPool.isNotEmpty()) unnotifiedPool else candidates).random()
                    val scene = chosen.scene
                    val matchedActor = if (chosen.sourceType == "ACTOR") {
                        com.example.data.util.ActorPhotoFraming.findMatchingSavedActor(
                            actors = actors,
                            id = chosen.sourceId,
                            name = chosen.sourceName
                        )
                    } else null
                    val matchedStudio = if (chosen.sourceType == "STUDIO") {
                        studios.firstOrNull {
                            it.id == chosen.sourceId ||
                                it.stashDbId == chosen.sourceId ||
                                it.name.equals(chosen.sourceName, ignoreCase = true)
                        }
                    } else null

                    val lookupApiKey = if (scene.isJavStash) {
                        settings.value.javstashApiKey.ifBlank { com.example.data.TestDefaults.JAVSTASH_KEY }
                    } else {
                        settings.value.stashDbApiKey.ifBlank { com.example.data.TestDefaults.STASHDB_KEY }
                    }

                    val resolvedSourceImageUrl = when {
                        chosen.sourceType == "ACTOR" -> {
                            matchedActor?.imageUrl?.takeIf { it.isNotBlank() }
                                ?: chosen.sourceImageUrl.takeIf { it.isNotBlank() }
                                ?: (scene.allPerformers + scene.femalePerformers).firstOrNull {
                                    it.id == chosen.sourceId || it.name.equals(chosen.sourceName, ignoreCase = true)
                                }?.imageUrl?.takeIf { it.isNotBlank() }
                                ?: StashDbApiService.resolvePerformerAvatarFromStashDb(
                                    performerName = chosen.sourceName,
                                    apiKey = lookupApiKey,
                                    isJavStash = scene.isJavStash
                                ).orEmpty()
                        }
                        else -> {
                            matchedStudio?.logoUrl?.takeIf { it.isNotBlank() }
                                ?: matchedStudio?.imageUrl?.takeIf { it.isNotBlank() }
                                ?: chosen.sourceImageUrl.takeIf { it.isNotBlank() }
                                ?: scene.studioLogo?.takeIf { it.isNotBlank() }
                                ?: StashDbApiService.getCachedStudioLogo(chosen.sourceName)
                                ?: StashDbApiService.resolveStudioLogoFromStashDb(
                                    studioName = chosen.sourceName,
                                    apiKey = lookupApiKey,
                                    isJavStash = scene.isJavStash
                                ).orEmpty()
                        }
                    }

                    val notificationId = "TEST_${System.currentTimeMillis()}_${scene.id.trim()}"
                    val entity = NotificationEntity(
                        id = notificationId,
                        sceneId = scene.id.trim(),
                        sceneTitle = scene.title.ifBlank { scene.code ?: "New Scene" },
                        sceneCode = scene.code,
                        sceneCoverUrl = scene.coverUrl.orEmpty(),
                        sceneDate = scene.date,
                        studioId = scene.studioId,
                        studioName = scene.studioName ?: if (chosen.sourceType == "STUDIO") chosen.sourceName else null,
                        studioLogo = scene.studioLogo ?: if (chosen.sourceType == "STUDIO") resolvedSourceImageUrl.ifBlank { null } else null,
                        durationSeconds = scene.durationSeconds,
                        sourceType = chosen.sourceType,
                        sourceId = chosen.sourceId,
                        sourceName = chosen.sourceName,
                        sourceImageUrl = resolvedSourceImageUrl,
                        isJavStash = scene.isJavStash,
                        isRead = false,
                        createdAt = System.currentTimeMillis(),
                        sceneJson = serializeStashSceneForNotification(scene)
                    )
                    repository.insertNotification(entity)
                    val hidePreview = settings.value.blurCovers || settings.value.betaTestPrivacy
                    com.example.data.util.SceneNotificationHelper.postNewSceneSystemNotification(
                        context = getApplication(),
                        notification = entity,
                        hidePreviewImage = hidePreview,
                        actorPositionX = matchedActor?.imagePositionX ?: 50f,
                        actorPositionY = matchedActor?.imagePositionY ?: 0f,
                        actorZoom = matchedActor?.imageZoom ?: 1.0f,
                        studioBgColorHex = matchedStudio?.logoBgColor
                    )
                    createdEntity = entity
                }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
            } finally {
                _isSendingTestNotification.value = false
                withContext(Dispatchers.Main) {
                    onComplete(createdEntity)
                }
            }
        }
    }

    fun loadHomeCatalogIfNeeded(forceRefresh: Boolean = false) {
        if (forceRefresh || !hasInitializedHomeCatalog) {
            hasInitializedHomeCatalog = true
            refreshHomeStashSection(force = true)
            refreshHomeJavStashSection(force = true)
            refreshHomeSexMexSection(force = true)
            syncSavedCatalogsOnStartup(forceCheckAll = forceRefresh)
        } else {
            if (_rawHomeStashScenes.value.isEmpty() && !_isHomeStashLoading.value) {
                refreshHomeStashSection(force = true)
            }
            if (_rawHomeJavStashScenes.value.isEmpty() && !_isHomeJavStashLoading.value) {
                refreshHomeJavStashSection(force = true)
            }
            if (_rawHomeSexMexScenes.value.isEmpty() && !_isHomeSexMexLoading.value) {
                refreshHomeSexMexSection(force = true)
            }
            syncSavedCatalogsOnStartup(forceCheckAll = false)
        }
    }

    fun refreshHomeStashSection(force: Boolean = true) {
        if (!force && (_isHomeStashLoading.value || _rawHomeStashScenes.value.isNotEmpty())) return
        homeStashJob?.cancel()
        homeStashLoadMoreJob?.cancel()
        _isHomeStashLoadingMore.value = false
        _isHomeStashLoading.value = true
        _homeStashError.value = null
        homeStashCurrentPage = 1

        homeStashJob = viewModelScope.launch(Dispatchers.IO) {
            val currentSettings = settings.value
            val apiKey = currentSettings.stashDbApiKey
            if (apiKey.isBlank()) {
                _rawHomeStashScenes.value = emptyList()
                _homeStashTrendingScenes.value = emptyList()
                _homeStashCanLoadMore.value = false
                _homeStashError.value = "Set your StashDB API Key in Settings → Integrations"
                _isHomeStashLoading.value = false
                return@launch
            }

            val res = StashDbApiService.queryTrendingScenes(
                apiKey = apiKey,
                page = 1,
                perPage = 24,
                blockMalePerformers = currentSettings.blockMalePerformers,
                isJavStash = false
            )
            res.onSuccess { queryResult ->
                homeStashCurrentPage = 1
                homeStashTotalCount = queryResult.count
                val distinct = queryResult.scenes.distinctBy { it.id }
                _rawHomeStashScenes.value = distinct
                _homeStashTrendingScenes.value = applyHomeFeedFiltersAndOrder(distinct, settings.value, isLatestSorted = false)
                _homeStashCanLoadMore.value = distinct.isNotEmpty() && (homeStashCurrentPage * 24 < homeStashTotalCount)
                _homeStashError.value = null
                _isHomeStashLoading.value = false
            }.onFailure { err ->
                _rawHomeStashScenes.value = emptyList()
                _homeStashTrendingScenes.value = emptyList()
                _homeStashCanLoadMore.value = false
                _homeStashError.value = err.message ?: "Failed to load StashDB trending scenes"
                _isHomeStashLoading.value = false
            }
        }
    }

    fun loadMoreHomeStashTrending() {
        if (_isHomeStashLoading.value || _isHomeStashLoadingMore.value || !_homeStashCanLoadMore.value) return
        val apiKey = settings.value.stashDbApiKey
        if (apiKey.isBlank()) return

        _isHomeStashLoadingMore.value = true
        val nextPage = homeStashCurrentPage + 1
        homeStashLoadMoreJob = viewModelScope.launch(Dispatchers.IO) {
            val res = StashDbApiService.queryTrendingScenes(
                apiKey = apiKey,
                page = nextPage,
                perPage = 24,
                blockMalePerformers = settings.value.blockMalePerformers,
                isJavStash = false
            )
            res.onSuccess { queryResult ->
                homeStashCurrentPage = nextPage
                homeStashTotalCount = queryResult.count
                val mergedRaw = (_rawHomeStashScenes.value + queryResult.scenes).distinctBy { it.id }
                _rawHomeStashScenes.value = mergedRaw
                _homeStashTrendingScenes.value = applyHomeFeedFiltersAndOrder(mergedRaw, settings.value, isLatestSorted = false)
                _homeStashCanLoadMore.value = queryResult.scenes.isNotEmpty() && (homeStashCurrentPage * 24 < homeStashTotalCount)
                _isHomeStashLoadingMore.value = false
            }.onFailure {
                _isHomeStashLoadingMore.value = false
            }
        }
    }

    fun refreshHomeJavStashSection(force: Boolean = true) {
        if (!force && (_isHomeJavStashLoading.value || _rawHomeJavStashScenes.value.isNotEmpty())) return
        homeJavStashJob?.cancel()
        homeJavStashLoadMoreJob?.cancel()
        _isHomeJavStashLoadingMore.value = false
        _isHomeJavStashLoading.value = true
        _homeJavStashError.value = null
        homeJavStashCurrentPage = 1

        homeJavStashJob = viewModelScope.launch(Dispatchers.IO) {
            val currentSettings = settings.value
            val apiKey = currentSettings.javstashApiKey.ifBlank { com.example.data.TestDefaults.JAVSTASH_KEY }
            if (apiKey.isBlank()) {
                _rawHomeJavStashScenes.value = emptyList()
                _homeJavStashTrendingScenes.value = emptyList()
                _homeJavStashCanLoadMore.value = false
                _homeJavStashError.value = "Set your JAVStash.org API Key in Settings → Integrations"
                _isHomeJavStashLoading.value = false
                return@launch
            }

            val res = StashDbApiService.queryTrendingScenes(
                apiKey = apiKey,
                page = 1,
                perPage = 24,
                blockMalePerformers = currentSettings.blockMalePerformers,
                isJavStash = true
            )
            res.onSuccess { queryResult ->
                homeJavStashCurrentPage = 1
                homeJavStashTotalCount = queryResult.count
                val distinct = queryResult.scenes.distinctBy { it.id }
                _rawHomeJavStashScenes.value = distinct
                _homeJavStashTrendingScenes.value = applyHomeFeedFiltersAndOrder(distinct, settings.value, isLatestSorted = false)
                _homeJavStashCanLoadMore.value = distinct.isNotEmpty() && (homeJavStashCurrentPage * 24 < homeStashTotalCount)
                _homeJavStashError.value = null
                _isHomeJavStashLoading.value = false
            }.onFailure { err ->
                _rawHomeJavStashScenes.value = emptyList()
                _homeJavStashTrendingScenes.value = emptyList()
                _homeJavStashCanLoadMore.value = false
                _homeJavStashError.value = err.message ?: "Failed to load JAVStash.org trending scenes"
                _isHomeJavStashLoading.value = false
            }
        }
    }

    fun loadMoreHomeJavStashTrending() {
        if (_isHomeJavStashLoading.value || _isHomeJavStashLoadingMore.value || !_homeJavStashCanLoadMore.value) return
        val apiKey = settings.value.javstashApiKey.ifBlank { com.example.data.TestDefaults.JAVSTASH_KEY }
        if (apiKey.isBlank()) return

        _isHomeJavStashLoadingMore.value = true
        val nextPage = homeJavStashCurrentPage + 1
        homeJavStashLoadMoreJob = viewModelScope.launch(Dispatchers.IO) {
            val res = StashDbApiService.queryTrendingScenes(
                apiKey = apiKey,
                page = nextPage,
                perPage = 24,
                blockMalePerformers = settings.value.blockMalePerformers,
                isJavStash = true
            )
            res.onSuccess { queryResult ->
                homeJavStashCurrentPage = nextPage
                homeJavStashTotalCount = queryResult.count
                val mergedRaw = (_rawHomeJavStashScenes.value + queryResult.scenes).distinctBy { it.id }
                _rawHomeJavStashScenes.value = mergedRaw
                _homeJavStashTrendingScenes.value = applyHomeFeedFiltersAndOrder(mergedRaw, settings.value, isLatestSorted = false)
                _homeJavStashCanLoadMore.value = queryResult.scenes.isNotEmpty() && (homeJavStashCurrentPage * 24 < homeJavStashTotalCount)
                _isHomeJavStashLoadingMore.value = false
            }.onFailure {
                _isHomeJavStashLoadingMore.value = false
            }
        }
    }

    fun refreshHomeSexMexSection(force: Boolean = true) {
        if (!force && (_isHomeSexMexLoading.value || _rawHomeSexMexScenes.value.isNotEmpty())) return
        homeSexMexJob?.cancel()
        homeSexMexLoadMoreJob?.cancel()
        _isHomeSexMexLoadingMore.value = false
        _isHomeSexMexLoading.value = true
        _homeSexMexError.value = null
        homeSexMexNextPageUrl = null

        val activeSortMode = _homeSexMexSortMode.value
        homeSexMexJob = viewModelScope.launch(Dispatchers.IO) {
            try {
                val pageResult = com.example.network.SexMexScraper.getSexMexScenesWithPagination(activeSortMode)
                if (_homeSexMexSortMode.value != activeSortMode) return@launch
                val distinct = pageResult.scenes.distinctBy { it.id }
                homeSexMexNextPageUrl = pageResult.nextPageUrl
                _rawHomeSexMexScenes.value = distinct
                _homeSexMexLatestScenes.value = applyHomeFeedFiltersAndOrder(distinct, settings.value, isLatestSorted = false)
                _homeSexMexCanLoadMore.value = distinct.isNotEmpty() && !pageResult.nextPageUrl.isNullOrBlank()
                _homeSexMexError.value = if (distinct.isEmpty()) "No SexMex scenes found" else null
                _isHomeSexMexLoading.value = false

                // Resolve performer avatars exclusively from StashDB in background
                if (distinct.isNotEmpty()) {
                    val apiKey = settings.value.stashDbApiKey.ifBlank { com.example.data.TestDefaults.STASHDB_KEY }
                    val enriched = StashDbApiService.enrichScenesPerformersFromStashDb(distinct, apiKey)
                    if (_homeSexMexSortMode.value != activeSortMode) return@launch
                    _rawHomeSexMexScenes.value = enriched
                    _homeSexMexLatestScenes.value = applyHomeFeedFiltersAndOrder(enriched, settings.value, isLatestSorted = false)
                }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                if (_homeSexMexSortMode.value != activeSortMode) return@launch
                _rawHomeSexMexScenes.value = emptyList()
                _homeSexMexLatestScenes.value = emptyList()
                _homeSexMexCanLoadMore.value = false
                _homeSexMexError.value = e.message ?: "Failed to load SexMex latest scenes"
                _isHomeSexMexLoading.value = false
            }
        }
    }

    fun loadMoreHomeSexMexLatest() {
        val nextUrl = homeSexMexNextPageUrl
        if (_isHomeSexMexLoading.value || _isHomeSexMexLoadingMore.value || !_homeSexMexCanLoadMore.value || nextUrl.isNullOrBlank()) return

        val activeSortMode = _homeSexMexSortMode.value
        _isHomeSexMexLoadingMore.value = true
        homeSexMexLoadMoreJob = viewModelScope.launch(Dispatchers.IO) {
            try {
                val pageResult = com.example.network.SexMexScraper.scrapeSexMexPageWithPagination(nextUrl)
                if (_homeSexMexSortMode.value != activeSortMode) return@launch
                homeSexMexNextPageUrl = pageResult.nextPageUrl
                val mergedRaw = (_rawHomeSexMexScenes.value + pageResult.scenes).distinctBy { it.id }
                _rawHomeSexMexScenes.value = mergedRaw
                _homeSexMexLatestScenes.value = applyHomeFeedFiltersAndOrder(mergedRaw, settings.value, isLatestSorted = false)
                _homeSexMexCanLoadMore.value = pageResult.scenes.isNotEmpty() && !pageResult.nextPageUrl.isNullOrBlank()
                _isHomeSexMexLoadingMore.value = false

                if (pageResult.scenes.isNotEmpty()) {
                    val apiKey = settings.value.stashDbApiKey.ifBlank { com.example.data.TestDefaults.STASHDB_KEY }
                    val enrichedNew = StashDbApiService.enrichScenesPerformersFromStashDb(pageResult.scenes, apiKey)
                    if (_homeSexMexSortMode.value != activeSortMode) return@launch
                    val enrichedById = enrichedNew.associateBy { it.id }
                    val updatedAll = _rawHomeSexMexScenes.value.map { enrichedById[it.id] ?: it }
                    _rawHomeSexMexScenes.value = updatedAll
                    _homeSexMexLatestScenes.value = applyHomeFeedFiltersAndOrder(updatedAll, settings.value, isLatestSorted = false)
                }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                if (_homeSexMexSortMode.value == activeSortMode) {
                    _isHomeSexMexLoadingMore.value = false
                }
            }
        }
    }

    fun refreshHomePornhubSection(force: Boolean = true) {
        if (!force && (_isHomePornhubLoading.value || _homePornhubTrendingScenes.value.isNotEmpty())) return
        homePornhubJob?.cancel()
        homePornhubLoadMoreJob?.cancel()
        _isHomePornhubLoadingMore.value = false
        _isHomePornhubLoading.value = true
        _homePornhubError.value = null
        homePornhubCurrentPage = 1

        homePornhubJob = viewModelScope.launch(Dispatchers.IO) {
            try {
                val pageData = PornhubScraper.fetchFeed(
                    sort = PornhubSortOption.HOTTEST,
                    page = 1
                )
                homePornhubCurrentPage = 1
                val mapped = pageData.items.map { mapPornhubItemToStashScene(it) }.distinctBy { it.id }
                _homePornhubTrendingScenes.value = mapped
                _homePornhubCanLoadMore.value = pageData.hasNextPage && mapped.isNotEmpty()
                _homePornhubError.value = if (mapped.isEmpty()) "No trending Pornhub videos found" else null
                _isHomePornhubLoading.value = false
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                _homePornhubTrendingScenes.value = emptyList()
                _homePornhubCanLoadMore.value = false
                _homePornhubError.value = e.message ?: "Failed to load Pornhub trending videos"
                _isHomePornhubLoading.value = false
            }
        }
    }

    fun loadMoreHomePornhubTrending() {
        if (_isHomePornhubLoading.value || _isHomePornhubLoadingMore.value || !_homePornhubCanLoadMore.value) return
        _isHomePornhubLoadingMore.value = true
        val nextPage = homePornhubCurrentPage + 1

        homePornhubLoadMoreJob = viewModelScope.launch(Dispatchers.IO) {
            try {
                val pageData = PornhubScraper.fetchFeed(
                    sort = PornhubSortOption.HOTTEST,
                    page = nextPage
                )
                homePornhubCurrentPage = nextPage
                val mapped = pageData.items.map { mapPornhubItemToStashScene(it) }
                val merged = (_homePornhubTrendingScenes.value + mapped).distinctBy { it.id }
                _homePornhubTrendingScenes.value = merged
                _homePornhubCanLoadMore.value = pageData.hasNextPage && mapped.isNotEmpty()
                _isHomePornhubLoadingMore.value = false
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                _isHomePornhubLoadingMore.value = false
            }
        }
    }

    private val _savingHomeSceneIds = MutableStateFlow<Set<String>>(emptySet())
    val savingHomeSceneIds: StateFlow<Set<String>> = _savingHomeSceneIds.asStateFlow()

    fun toggleHomeSceneSelection(sceneId: String) {
        val current = _homeSelectedSceneIds.value
        _homeSelectedSceneIds.value = if (current.contains(sceneId)) {
            current - sceneId
        } else {
            current + sceneId
        }
    }

    fun clearHomeSceneSelection() {
        _homeSelectedSceneIds.value = emptySet()
    }

    fun playHomeCatalogScene(scene: StashScene, cardId: String? = null) {
        recordWatchedScene(scene)
        val phItem = _homePornhubItemsMap[scene.id]
        if (phItem != null) {
            if (cardId != null) {
                playVideo(rawUrl = phItem.videoUrl, title = phItem.title, cardId = cardId, startInLandscape = false)
            } else {
                playPornhubVideo(phItem, startInFullscreen = true)
            }
            return
        }
        if (scene.id.startsWith("ph_", ignoreCase = true) || scene.studioName.equals("PornHub", ignoreCase = true)) {
            val phDirectUrl = scene.sceneUrls.firstOrNull { it.url.contains("pornhub.com", ignoreCase = true) }?.url
                ?: scene.studioUrl?.takeIf { it.contains("pornhub.com/view_video", ignoreCase = true) }
                ?: com.example.data.util.SceneSavePolicy.extractPornhubViewKey(scene.id)?.let {
                    "https://www.pornhub.com/view_video.php?viewkey=$it"
                }
            if (!phDirectUrl.isNullOrBlank()) {
                playVideo(
                    rawUrl = phDirectUrl,
                    title = scene.title,
                    cardId = cardId,
                    startInLandscape = cardId == null
                )
                return
            }
        }

        // 1. First check if the scene has embedded or saved stream links (from Scene Details + Bottom Sheet or Add Scene)
        val embeddedStreams = getEmbeddedStreamsForScene(scene)
        val existingLink = findSavedLinkForScene(scene)
        val hdEmbeddedTarget = embeddedStreams.urlHD.takeIf { it.isNotBlank() }
            ?: embeddedStreams.magnetHD.takeIf { it.isNotBlank() }
            ?: existingLink?.torrentUrlHD?.takeIf { it.isNotBlank() }
        val fourKEmbeddedTarget = embeddedStreams.url4K.takeIf { it.isNotBlank() }
            ?: embeddedStreams.magnet4K.takeIf { it.isNotBlank() }
            ?: existingLink?.torrentUrl4K?.takeIf { it.isNotBlank() }
        val vrEmbeddedTarget = existingLink?.urlVR?.takeIf { it.isNotBlank() }
            ?: existingLink?.magnetVR?.takeIf { it.isNotBlank() }
            ?: existingLink?.torrentUrlVR?.takeIf { it.isNotBlank() }
        val directOrEmbeddedTarget = hdEmbeddedTarget ?: fourKEmbeddedTarget ?: vrEmbeddedTarget

        val sceneJavCode = scene.code?.trim()?.takeIf { it.isNotEmpty() }
            ?: StashDbApiService.extractJavCode(scene.code, scene.title)
            ?: com.example.network.SubtitleCatScraper.extractFirstJavCode(scene.code, scene.title)

        if (!directOrEmbeddedTarget.isNullOrBlank()) {
            val linkWithStreams = (existingLink ?: LinkEntity(
                id = scene.id,
                stashDbId = scene.id,
                title = scene.title,
                coverImage = scene.coverUrl.orEmpty()
            )).copy(
                urlHD = embeddedStreams.urlHD.ifBlank { existingLink?.urlHD },
                url4K = embeddedStreams.url4K.ifBlank { existingLink?.url4K },
                magnet = embeddedStreams.magnetHD.ifBlank { existingLink?.magnet },
                magnet4K = embeddedStreams.magnet4K.ifBlank { existingLink?.magnet4K }
            )
            playVideo(
                rawUrl = directOrEmbeddedTarget,
                title = scene.title,
                cardId = cardId,
                startInLandscape = cardId == null,
                scene = linkWithStreams,
                javCodeHint = sceneJavCode
            )
            return
        }

        // 2. Otherwise, for StashDB / JAVStash / SexMex catalog scenes, resolve torrent magnet in background and play
        resolveVideoJob?.cancel()
        _videoResolutionError.value = null
        _resolvingCardId.value = cardId
        _resolvingVideoStatus.value = "Searching torrent for ${scene.title}..."

        resolveVideoJob = viewModelScope.launch(Dispatchers.IO) {
            try {
                val performersSource = if (scene.femalePerformers.isNotEmpty()) {
                    scene.femalePerformers
                } else {
                    scene.allPerformers
                }
                val actorEntities = performersSource.mapNotNull { perf ->
                    val pName = perf.name.trim()
                    if (pName.isBlank()) null
                    else ActorEntity(id = perf.id, name = pName, imageUrl = perf.imageUrl.orEmpty())
                }
                val studioEntities = if (!scene.studioName.isNullOrBlank()) {
                    listOf(StudioEntity(id = scene.studioId ?: "studio", name = scene.studioName))
                } else emptyList()
                val parsedDate = StashDbApiService.parseDateToMillis(scene.date)
                val effectiveCode = scene.code?.trim()?.takeIf { it.isNotEmpty() }
                    ?: StashDbApiService.extractJavCode(null, scene.title)
                val searchTitle = if (!effectiveCode.isNullOrBlank() && !scene.title.contains(effectiveCode, ignoreCase = true)) {
                    "$effectiveCode ${scene.title}".trim()
                } else {
                    scene.title
                }

                val torrentResult = fetchMagnetInternal(
                    title = searchTitle,
                    selectedActors = actorEntities,
                    selectedStudios = studioEntities,
                    assignedDate = parsedDate,
                    urlHD = scene.coverUrl.orEmpty(),
                    url4K = ""
                )

                val hdTarget = torrentResult?.magnet1080p?.takeIf { it.isNotBlank() }
                    ?: torrentResult?.url1080p?.takeIf { it.isNotBlank() }
                val fourKTarget = torrentResult?.magnet2160p?.takeIf { it.isNotBlank() }
                    ?: torrentResult?.url2160p?.takeIf { it.isNotBlank() }

                // Prioritize 1080p automatically as default playback stream, while keeping 4K (2160p) captured in sceneLink
                val streamTarget = hdTarget ?: fourKTarget

                val sceneLinkWithBothQualities = LinkEntity(
                    id = scene.id,
                    stashDbId = scene.id,
                    title = scene.title,
                    coverImage = scene.coverUrl.orEmpty(),
                    magnet = torrentResult?.magnet1080p,
                    magnet4K = torrentResult?.magnet2160p,
                    torrentUrlHD = torrentResult?.url1080p,
                    torrentUrl4K = torrentResult?.url2160p,
                    torrentSiteName = torrentResult?.sourceSite
                )

                withContext(Dispatchers.Main) {
                    if (!streamTarget.isNullOrBlank()) {
                        playVideo(
                            rawUrl = streamTarget,
                            title = scene.title,
                            cardId = cardId,
                            startInLandscape = cardId == null,
                            scene = sceneLinkWithBothQualities,
                            javCodeHint = effectiveCode ?: sceneJavCode
                        )
                    } else {
                        _resolvingVideoStatus.value = null
                        _videoResolutionError.value = if (com.example.data.util.SceneReleasePolicy.isUpcomingScene(scene)) {
                            val releaseLabel = com.example.data.util.SceneReleasePolicy.formatReleaseDateLabel(scene.date)
                            if (releaseLabel.isNotBlank()) {
                                "No streamable torrent found yet — \"${scene.title}\" is scheduled for release on $releaseLabel."
                            } else {
                                "No streamable torrent found yet — \"${scene.title}\" has not been released yet."
                            }
                        } else {
                            "No streamable torrent magnet found for \"${scene.title}\"."
                        }
                    }
                }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                withContext(Dispatchers.Main) {
                    _resolvingVideoStatus.value = null
                    _videoResolutionError.value = e.message ?: "Failed to resolve stream for scene."
                }
            }
        }
    }

    private fun loadSavedCatalogScenes() {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val prefs = getApplication<Application>().getSharedPreferences("vault_prefs", Context.MODE_PRIVATE)
                val rawJson = prefs.getString("saved_catalog_scenes_v1", null)
                val loaded = mutableListOf<StashScene>()
                if (!rawJson.isNullOrBlank()) {
                    val arr = JSONArray(rawJson)
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val id = obj.optString("id").trim()
                        val title = obj.optString("title").trim()
                        if (id.isEmpty() || title.isEmpty()) continue
                        val isJavScene = obj.optBoolean("isJavStash", false)
                        fun parsePerfsArray(perfsArr: JSONArray?): List<StashPerformer> {
                            if (perfsArr == null) return emptyList()
                            val list = mutableListOf<StashPerformer>()
                            for (j in 0 until perfsArr.length()) {
                                val pObj = perfsArr.optJSONObject(j) ?: continue
                                val pName = pObj.optString("name").trim()
                                if (pName.isNotEmpty()) {
                                    val rawGender = if (pObj.isNull("gender")) "" else pObj.optString("gender", "").trim()
                                    val normalizedGender = rawGender.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
                                    list.add(
                                        StashPerformer(
                                            id = pObj.optString("id"),
                                            name = pName,
                                            gender = normalizedGender,
                                            imageUrl = pObj.optString("imageUrl").takeIf { it.isNotBlank() },
                                            isJavStash = pObj.optBoolean("isJavStash", isJavScene)
                                        )
                                    )
                                }
                            }
                            return list
                        }
                        val femalePerfs = parsePerfsArray(obj.optJSONArray("femalePerformers"))
                        val allPerfsParsed = parsePerfsArray(obj.optJSONArray("allPerformers"))
                        val masterPerfs = if (allPerfsParsed.isNotEmpty()) allPerfsParsed else femalePerfs
                        val parsedSceneUrls = mutableListOf<com.example.network.StashSceneLink>()
                        val sceneUrlsArr = obj.optJSONArray("sceneUrls")
                        if (sceneUrlsArr != null) {
                            for (uIdx in 0 until sceneUrlsArr.length()) {
                                val uObj = sceneUrlsArr.optJSONObject(uIdx) ?: continue
                                val uUrl = uObj.optString("url").trim()
                                if (uUrl.isNotEmpty()) {
                                    parsedSceneUrls.add(
                                        com.example.network.StashSceneLink(
                                            url = uUrl,
                                            type = uObj.optString("type").trim().ifEmpty { "Video" }
                                        )
                                    )
                                }
                            }
                        } else {
                            val legacyVideoUrl = obj.optString("videoUrl").trim()
                            if (legacyVideoUrl.isNotEmpty()) {
                                parsedSceneUrls.add(com.example.network.StashSceneLink(url = legacyVideoUrl, type = "Video"))
                            }
                        }
                        val parsedTagNames = mutableListOf<String>()
                        val tagsArr = obj.optJSONArray("tagNames")
                        if (tagsArr != null) {
                            for (tIdx in 0 until tagsArr.length()) {
                                val tagVal = tagsArr.optString(tIdx).trim()
                                if (tagVal.isNotEmpty()) parsedTagNames.add(tagVal)
                            }
                        }
                        val rawScenePrelim = StashScene(
                            id = id,
                            title = title,
                            rawTitle = obj.optString("rawTitle").takeIf { it.isNotBlank() },
                            code = obj.optString("code").takeIf { it.isNotBlank() },
                            details = if (obj.isNull("details")) null else obj.optString("details").trim().takeIf {
                                it.isNotEmpty() && !it.equals("null", ignoreCase = true)
                            },
                            date = obj.optString("date").takeIf { it.isNotBlank() },
                            studioId = obj.optString("studioId").takeIf { it.isNotBlank() },
                            studioName = obj.optString("studioName").takeIf { it.isNotBlank() },
                            studioLogo = obj.optString("studioLogo").takeIf { it.isNotBlank() },
                            parentStudioId = obj.optString("parentStudioId").takeIf { it.isNotBlank() },
                            parentStudioName = obj.optString("parentStudioName").takeIf { it.isNotBlank() },
                            coverUrl = obj.optString("coverUrl").takeIf { it.isNotBlank() },
                            femalePerformers = femalePerfs,
                            allPerformers = masterPerfs,
                            durationSeconds = obj.optInt("durationSeconds", -1).takeIf { it > 0 },
                            director = obj.optString("director").takeIf { it.isNotBlank() },
                            studioUrl = obj.optString("studioUrl").takeIf { it.isNotBlank() },
                            sceneUrls = parsedSceneUrls,
                            tagNames = parsedTagNames,
                            isJavStash = isJavScene
                        )
                        val strictJavCode = StashDbApiService.extractStrictJavCode(rawScenePrelim)
                        val resolvedIsJav = !StashDbApiService.isExplicitlyNonJavSource(rawScenePrelim) && (
                            rawScenePrelim.isJavStash ||
                                strictJavCode != null ||
                                StashDbApiService.isKnownJavStudioName(rawScenePrelim.studioName, rawScenePrelim.parentStudioName)
                            )
                        val rawScene = rawScenePrelim.copy(
                            code = rawScenePrelim.code ?: strictJavCode,
                            isJavStash = resolvedIsJav
                        )
                        loaded.add(
                            StashDbApiService.applyBlockMalePerformersToScene(
                                rawScene,
                                settings.value.blockMalePerformers
                            )
                        )
                    }
                }

                // Also migrate & synchronize all saved links (both catalog links with stashDbId and manual Add Scene links)
                val existingLinks = repository.allLinks.first()
                val existingActors = repository.allActors.first().associateBy { it.id }
                val existingStudios = repository.allStudios.first().associateBy { it.id }
                val loadedById = loaded.associateBy { it.id.lowercase() }.toMutableMap()
                val orderedResult = loaded.toMutableList()

                for (link in existingLinks.sortedByDescending { it.createdAt }) {
                    val sId = link.stashDbId?.trim()?.takeIf { it.isNotEmpty() } ?: link.id.trim()
                    if (sId.isEmpty()) continue
                    val key = sId.lowercase()
                    val converted = linkToSavedStashScene(link, existingActors, existingStudios)
                    val existingScene = loadedById[key]
                    if (existingScene == null) {
                        orderedResult.add(converted)
                        loadedById[key] = converted
                    } else if (link.stashDbId.isNullOrBlank()) {
                        // Keep manual Add Scene items synchronized with their latest edited LinkEntity fields
                        val idx = orderedResult.indexOfFirst { it.id.equals(sId, ignoreCase = true) }
                        if (idx >= 0) {
                            val mergedManual = converted.copy(
                                rawTitle = existingScene.rawTitle,
                                code = converted.code ?: existingScene.code,
                                details = existingScene.details,
                                durationSeconds = existingScene.durationSeconds,
                                director = existingScene.director,
                                studioUrl = existingScene.studioUrl,
                                sceneUrls = converted.sceneUrls.ifEmpty { existingScene.sceneUrls },
                                tagNames = existingScene.tagNames
                            )
                            orderedResult[idx] = mergedManual
                            loadedById[key] = mergedManual
                        }
                    } else {
                        // Enrich existing catalog scene if LinkEntity has aspectRatio == "JAV" or assignedDate fallback
                        val idx = orderedResult.indexOfFirst { it.id.equals(sId, ignoreCase = true) }
                        if (idx >= 0) {
                            val enriched = existingScene.copy(
                                date = existingScene.date ?: converted.date,
                                sceneUrls = existingScene.sceneUrls.ifEmpty { converted.sceneUrls },
                                isJavStash = existingScene.isJavStash || converted.isJavStash,
                                code = existingScene.code ?: converted.code
                            )
                            orderedResult[idx] = enriched
                            loadedById[key] = enriched
                        }
                    }
                }

                val blockMales = settings.value.blockMalePerformers
                _savedCatalogScenes.value = orderedResult.distinctBy { it.id }.map {
                    StashDbApiService.applyBlockMalePerformersToScene(it, blockMales)
                }
                persistSavedCatalogScenes(_savedCatalogScenes.value)
            } catch (_: Exception) {
            } finally {
                savedCatalogHydratedSignal.complete(Unit)
            }
        }
    }

    private fun persistSavedCatalogScenes(scenes: List<StashScene>) {
        try {
            val arr = JSONArray()
            for (scene in scenes) {
                val obj = JSONObject().apply {
                    put("id", scene.id)
                    put("title", scene.title)
                    put("rawTitle", scene.rawTitle ?: "")
                    put("code", scene.code ?: "")
                    put("details", scene.details ?: "")
                    put("date", scene.date ?: "")
                    put("studioId", scene.studioId ?: "")
                    put("studioName", scene.studioName ?: "")
                    put("studioLogo", scene.studioLogo ?: "")
                    put("parentStudioId", scene.parentStudioId ?: "")
                    put("parentStudioName", scene.parentStudioName ?: "")
                    put("coverUrl", scene.coverUrl ?: "")
                    put("durationSeconds", scene.durationSeconds ?: -1)
                    put("director", scene.director ?: "")
                    put("studioUrl", scene.studioUrl ?: "")
                    put("isJavStash", scene.isJavStash)
                    val urlsArr = JSONArray()
                    for (linkItem in scene.sceneUrls) {
                        if (linkItem.url.isNotBlank()) {
                            urlsArr.put(
                                JSONObject().apply {
                                    put("url", linkItem.url)
                                    put("type", linkItem.type)
                                }
                            )
                        }
                    }
                    put("sceneUrls", urlsArr)
                    val tagsArr = JSONArray()
                    for (tag in scene.tagNames) {
                        if (tag.isNotBlank()) tagsArr.put(tag)
                    }
                    put("tagNames", tagsArr)
                    fun toPerfJsonArray(list: List<StashPerformer>): JSONArray {
                        val jArr = JSONArray()
                        for (p in list) {
                            jArr.put(
                                JSONObject().apply {
                                    put("id", p.id)
                                    put("name", p.name)
                                    put("gender", p.gender ?: "")
                                    put("imageUrl", p.imageUrl ?: "")
                                    put("isJavStash", p.isJavStash)
                                }
                            )
                        }
                        return jArr
                    }
                    put("femalePerformers", toPerfJsonArray(scene.femalePerformers))
                    val masterAll = if (scene.allPerformers.isNotEmpty()) scene.allPerformers else scene.femalePerformers
                    put("allPerformers", toPerfJsonArray(masterAll))
                }
                arr.put(obj)
            }
            val prefs = getApplication<Application>().getSharedPreferences("vault_prefs", Context.MODE_PRIVATE)
            prefs.edit().putString("saved_catalog_scenes_v1", arr.toString()).apply()
        } catch (_: Exception) {
        }
    }

    private val MAX_WATCH_HISTORY_SCENES = 500

    private fun loadHistoryScenes() {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val prefs = getApplication<Application>().getSharedPreferences("vault_prefs", Context.MODE_PRIVATE)
                val rawJson = prefs.getString("watch_history_scenes_v1", null)
                val loaded = mutableListOf<StashScene>()
                if (!rawJson.isNullOrBlank()) {
                    val arr = JSONArray(rawJson)
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val id = obj.optString("id").trim()
                        val title = obj.optString("title").trim()
                        if (id.isEmpty() || title.isEmpty()) continue
                        val isJavScene = obj.optBoolean("isJavStash", false)
                        fun parsePerfsArray(perfsArr: JSONArray?): List<StashPerformer> {
                            if (perfsArr == null) return emptyList()
                            val list = mutableListOf<StashPerformer>()
                            for (j in 0 until perfsArr.length()) {
                                val pObj = perfsArr.optJSONObject(j) ?: continue
                                val pName = pObj.optString("name").trim()
                                if (pName.isNotEmpty()) {
                                    val rawGender = if (pObj.isNull("gender")) "" else pObj.optString("gender", "").trim()
                                    val normalizedGender = rawGender.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
                                    list.add(
                                        StashPerformer(
                                            id = pObj.optString("id"),
                                            name = pName,
                                            gender = normalizedGender,
                                            imageUrl = pObj.optString("imageUrl").takeIf { it.isNotBlank() },
                                            isJavStash = pObj.optBoolean("isJavStash", isJavScene)
                                        )
                                    )
                                }
                            }
                            return list
                        }
                        val femalePerfs = parsePerfsArray(obj.optJSONArray("femalePerformers"))
                        val allPerfsParsed = parsePerfsArray(obj.optJSONArray("allPerformers"))
                        val masterPerfs = if (allPerfsParsed.isNotEmpty()) allPerfsParsed else femalePerfs
                        val studioUrlVal = obj.optString("studioUrl").takeIf { it.isNotBlank() }
                        val primaryVideoUrl = obj.optString("videoUrl").takeIf { it.isNotBlank() }
                        val sceneUrlsList = if (!primaryVideoUrl.isNullOrBlank()) {
                            listOf(com.example.network.StashSceneLink(url = primaryVideoUrl, type = "Video"))
                        } else {
                            emptyList()
                        }
                        val rawScene = StashScene(
                            id = id,
                            title = title,
                            code = obj.optString("code").takeIf { it.isNotBlank() },
                            details = if (obj.isNull("details")) null else obj.optString("details").trim().takeIf {
                                it.isNotEmpty() && !it.equals("null", ignoreCase = true)
                            },
                            date = obj.optString("date").takeIf { it.isNotBlank() },
                            studioId = obj.optString("studioId").takeIf { it.isNotBlank() },
                            studioName = obj.optString("studioName").takeIf { it.isNotBlank() },
                            studioLogo = obj.optString("studioLogo").takeIf { it.isNotBlank() },
                            parentStudioId = obj.optString("parentStudioId").takeIf { it.isNotBlank() },
                            parentStudioName = obj.optString("parentStudioName").takeIf { it.isNotBlank() },
                            coverUrl = obj.optString("coverUrl").takeIf { it.isNotBlank() },
                            femalePerformers = femalePerfs,
                            allPerformers = masterPerfs,
                            durationSeconds = obj.optInt("durationSeconds", -1).takeIf { it > 0 },
                            director = obj.optString("director").takeIf { it.isNotBlank() },
                            studioUrl = studioUrlVal,
                            sceneUrls = sceneUrlsList,
                            isJavStash = isJavScene
                        )
                        loaded.add(
                            StashDbApiService.applyBlockMalePerformersToScene(
                                rawScene,
                                settings.value.blockMalePerformers
                            )
                        )
                    }
                }
                _historyScenes.value = loaded.distinctBy { it.id.lowercase() }.take(MAX_WATCH_HISTORY_SCENES)
            } catch (_: Exception) {
            } finally {
                historyHydratedSignal.complete(Unit)
            }
        }
    }

    private fun persistHistoryScenes(scenes: List<StashScene>) {
        try {
            val arr = JSONArray()
            for (scene in scenes.take(MAX_WATCH_HISTORY_SCENES)) {
                val obj = JSONObject().apply {
                    put("id", scene.id)
                    put("title", scene.title)
                    put("code", scene.code ?: "")
                    put("details", scene.details ?: "")
                    put("date", scene.date ?: "")
                    put("studioId", scene.studioId ?: "")
                    put("studioName", scene.studioName ?: "")
                    put("studioLogo", scene.studioLogo ?: "")
                    put("parentStudioId", scene.parentStudioId ?: "")
                    put("parentStudioName", scene.parentStudioName ?: "")
                    put("coverUrl", scene.coverUrl ?: "")
                    put("durationSeconds", scene.durationSeconds ?: -1)
                    put("director", scene.director ?: "")
                    put("studioUrl", scene.studioUrl ?: "")
                    put("videoUrl", scene.sceneUrls.firstOrNull()?.url ?: "")
                    put("isJavStash", scene.isJavStash)
                    fun toPerfJsonArray(list: List<StashPerformer>): JSONArray {
                        val jArr = JSONArray()
                        for (p in list) {
                            jArr.put(
                                JSONObject().apply {
                                    put("id", p.id)
                                    put("name", p.name)
                                    put("gender", p.gender ?: "")
                                    put("imageUrl", p.imageUrl ?: "")
                                    put("isJavStash", p.isJavStash)
                                }
                            )
                        }
                        return jArr
                    }
                    put("femalePerformers", toPerfJsonArray(scene.femalePerformers))
                    val masterAll = if (scene.allPerformers.isNotEmpty()) scene.allPerformers else scene.femalePerformers
                    put("allPerformers", toPerfJsonArray(masterAll))
                }
                arr.put(obj)
            }
            val prefs = getApplication<Application>().getSharedPreferences("vault_prefs", Context.MODE_PRIVATE)
            prefs.edit().putString("watch_history_scenes_v1", arr.toString()).apply()
        } catch (_: Exception) {
        }
    }

    fun recordWatchedScene(scene: StashScene) {
        val cleanId = scene.id.trim()
        val cleanTitle = scene.title.trim()
        if (cleanId.isEmpty() || cleanTitle.isEmpty()) return

        val filteredScene = StashDbApiService.applyBlockMalePerformersToScene(
            scene,
            settings.value.blockMalePerformers
        )
        val current = _historyScenes.value
        val updated = (listOf(filteredScene) + current.filterNot {
            com.example.data.util.SceneSavePolicy.doesCatalogSceneMatchTarget(it, filteredScene)
        }).distinctBy { it.id.lowercase() }.take(MAX_WATCH_HISTORY_SCENES)

        _historyScenes.value = updated
        viewModelScope.launch(Dispatchers.IO) {
            persistHistoryScenes(updated)
            scheduleAutoCloudSync()
        }
    }

    fun removeSceneFromHistory(sceneId: String) {
        val cleanId = sceneId.trim()
        if (cleanId.isEmpty()) return
        val updated = _historyScenes.value.filterNot { it.id.equals(cleanId, ignoreCase = true) }
        _historyScenes.value = updated
        viewModelScope.launch(Dispatchers.IO) {
            persistHistoryScenes(updated)
            scheduleAutoCloudSync()
        }
    }

    fun clearWatchHistory() {
        _historyScenes.value = emptyList()
        viewModelScope.launch(Dispatchers.IO) {
            persistHistoryScenes(emptyList())
            scheduleAutoCloudSync()
        }
    }

    private val savingHomeSceneJobs = mutableMapOf<String, Job>()

    fun quickSaveHomeCatalogScene(
        scene: StashScene,
        onResult: (Boolean, String) -> Unit = { _, _ -> }
    ) {
        val currentSavedList = _savedCatalogScenes.value
        val sId = scene.id.trim()
        val sIdKey = sId.lowercase()

        // Check if already saved by scene ID / safe manual match (never colliding raw catalog titles) -> Toggle OFF
        val alreadyInSaved = com.example.data.util.SceneSavePolicy.isSceneSaved(
            scene = scene,
            savedCatalogScenes = currentSavedList,
            links = allLinks.value
        )

        if (alreadyInSaved) {
            savingHomeSceneJobs.remove(sIdKey)?.cancel()
            _savingHomeSceneIds.value = _savingHomeSceneIds.value - scene.id
            com.example.data.util.SceneSavePolicy.extractPornhubViewKey(sId)?.let { phKey ->
                _recentlySavedPornhubIds.value = _recentlySavedPornhubIds.value - phKey
            }
            val updated = currentSavedList.filterNot {
                com.example.data.util.SceneSavePolicy.doesCatalogSceneMatchTarget(it, scene)
            }
            _savedCatalogScenes.value = updated
            viewModelScope.launch(Dispatchers.IO) {
                persistSavedCatalogScenes(updated)
                val allExistingLinks = repository.allLinks.first()
                val matchingLinks = allExistingLinks.filter {
                    com.example.data.util.SceneSavePolicy.doesLinkMatchCatalogScene(it, scene)
                }
                for (matchingLink in matchingLinks) {
                    repository.deleteLinkById(matchingLink.id)
                    com.example.data.util.SceneSavePolicy.extractPornhubViewKey(matchingLink.stashDbId)?.let { phKey ->
                        _recentlySavedPornhubIds.value = _recentlySavedPornhubIds.value - phKey
                    }
                }
                scheduleAutoCloudSync()
                withContext(Dispatchers.Main) {
                    onResult(true, "Removed from Saved: ${scene.title}")
                }
            }
            return
        }

        val isJavQuickSave = StashDbApiService.isJavScene(scene)
        val normalizedScene = if (isJavQuickSave) {
            scene.copy(
                isJavStash = true,
                code = scene.code?.takeIf { it.isNotBlank() } ?: StashDbApiService.extractStrictJavCode(scene)
            )
        } else {
            scene
        }

        // Immediately add to Saved Catalog Scenes so UI updates instantly (0ms delay)
        val updatedSaved = (listOf(normalizedScene) + currentSavedList).distinctBy { it.id }
        _savedCatalogScenes.value = updatedSaved
        viewModelScope.launch(Dispatchers.IO) {
            persistSavedCatalogScenes(updatedSaved)
            scheduleAutoCloudSync()
        }

        val phItem = _homePornhubItemsMap[scene.id]
        if (phItem != null) {
            quickSavePornhubVideoToVault(phItem) { ok, msg ->
                onResult(ok, msg)
            }
            return
        }

        savingHomeSceneJobs.remove(sIdKey)?.cancel()
        val saveJob = viewModelScope.launch(Dispatchers.IO) {
            try {
                val allExistingActors = repository.allActors.first()
                val allExistingStudios = repository.allStudios.first()
                val allExistingLinks = repository.allLinks.first()

                val actorEntitiesForSearch = mutableListOf<ActorEntity>()
                val actorIds = mutableListOf<String>()

                for (perf in normalizedScene.femalePerformers) {
                    val rawPName = perf.name.trim()
                    if (rawPName.isBlank()) continue
                    val pName = if (!rawPName.contains(" ") || rawPName == rawPName.uppercase()) {
                        com.example.network.SexMexScraper.normalizePerformerName(rawPName).ifBlank { rawPName }
                    } else {
                        rawPName
                    }
                    val validPerformerStashId = perf.id.takeIf {
                        !it.startsWith("sexmex:", ignoreCase = true) && !it.startsWith("http", ignoreCase = true)
                    }
                    val collapsedTarget = pName.lowercase().replace(Regex("[^a-z0-9]"), "")
                    val existing = allExistingActors.find {
                        (validPerformerStashId != null && it.stashDbId == validPerformerStashId) ||
                            it.name.trim().equals(pName, ignoreCase = true) ||
                            (collapsedTarget.length >= 4 && it.name.lowercase().replace(Regex("[^a-z0-9]"), "") == collapsedTarget)
                    }
                    if (existing != null) {
                        actorIds.add(existing.id)
                        actorEntitiesForSearch.add(existing)
                    } else {
                        // Transient in-memory actor only for torrent matching; performers are saved exclusively via heart action
                        actorEntitiesForSearch.add(
                            ActorEntity(
                                id = "",
                                stashDbId = validPerformerStashId,
                                name = pName,
                                imageUrl = perf.imageUrl ?: "",
                                originalImageUrl = perf.imageUrl,
                                isJavStash = perf.isJavStash || normalizedScene.isJavStash
                            )
                        )
                    }
                }

                val studioEntitiesForSearch = mutableListOf<StudioEntity>()
                val studioIds = mutableListOf<String>()

                if (!normalizedScene.studioName.isNullOrBlank()) {
                    val sName = normalizedScene.studioName.trim()
                    val validStudioStashId = normalizedScene.studioId?.takeIf {
                        !it.equals("sexmex", ignoreCase = true) && !it.startsWith("http", ignoreCase = true)
                    }
                    val existingStudio = allExistingStudios.find {
                        (validStudioStashId != null && it.stashDbId == validStudioStashId) ||
                            it.name.trim().equals(sName, ignoreCase = true)
                    }
                    if (existingStudio != null) {
                        studioIds.add(existingStudio.id)
                        studioEntitiesForSearch.add(existingStudio)
                    } else {
                        // Transient in-memory studio only for torrent matching; studios are never auto-saved on scene save
                        studioEntitiesForSearch.add(
                            StudioEntity(
                                id = "",
                                stashDbId = validStudioStashId,
                                name = normalizedScene.studioName,
                                logoUrl = normalizedScene.studioLogo,
                                imageUrl = normalizedScene.studioLogo,
                                isJavStash = normalizedScene.isJavStash
                            )
                        )
                    }
                }

                val parsedDate = StashDbApiService.parseDateToMillis(normalizedScene.date)
                val torrentResult = try {
                    fetchMagnetInternal(
                        title = normalizedScene.title,
                        selectedActors = actorEntitiesForSearch,
                        selectedStudios = studioEntitiesForSearch,
                        assignedDate = parsedDate,
                        urlHD = normalizedScene.coverUrl ?: "",
                        url4K = ""
                    )
                } catch (e: Exception) {
                    if (e is kotlinx.coroutines.CancellationException) throw e
                    null
                }

                val existingLink = com.example.data.util.SceneSavePolicy.findMatchingSavedLink(normalizedScene, allExistingLinks)

                val linkToSave = if (existingLink != null) {
                    existingLink.copy(
                        stashDbId = normalizedScene.id,
                        title = normalizedScene.title,
                        coverImage = if (existingLink.coverImage.isBlank()) (normalizedScene.coverUrl ?: "") else existingLink.coverImage,
                        aspectRatio = if (normalizedScene.isJavStash) "JAV" else existingLink.aspectRatio,
                        actorIds = (actorIds + existingLink.actorIds).distinct(),
                        studioIds = (studioIds + existingLink.studioIds).distinct(),
                        assignedDate = existingLink.assignedDate ?: parsedDate,
                        magnet = torrentResult?.magnet1080p ?: existingLink.magnet,
                        magnet4K = torrentResult?.magnet2160p ?: existingLink.magnet4K,
                        torrentUrlHD = torrentResult?.url1080p ?: existingLink.torrentUrlHD,
                        torrentUrl4K = torrentResult?.url2160p ?: existingLink.torrentUrl4K,
                        torrentSiteName = torrentResult?.sourceSite ?: existingLink.torrentSiteName
                    )
                } else {
                    LinkEntity(
                        id = UUID.randomUUID().toString(),
                        stashDbId = normalizedScene.id,
                        title = normalizedScene.title,
                        coverImage = normalizedScene.coverUrl ?: "",
                        aspectRatio = if (normalizedScene.isJavStash) "JAV" else "16:9",
                        actorIds = actorIds.distinct(),
                        studioIds = studioIds.distinct(),
                        assignedDate = parsedDate,
                        magnet = torrentResult?.magnet1080p,
                        magnet4K = torrentResult?.magnet2160p,
                        torrentUrlHD = torrentResult?.url1080p,
                        torrentUrl4K = torrentResult?.url2160p,
                        torrentSiteName = torrentResult?.sourceSite
                    )
                }

                repository.insertLink(linkToSave)

                withContext(Dispatchers.Main) {
                    onResult(true, "Saved: ${scene.title}")
                }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                withContext(Dispatchers.Main) {
                    onResult(true, "Saved: ${scene.title}")
                }
            } finally {
                _savingHomeSceneIds.value = _savingHomeSceneIds.value - scene.id
                savingHomeSceneJobs.remove(sIdKey)
            }
        }
        savingHomeSceneJobs[sIdKey] = saveJob
    }

    fun openHomeCatalogActor(scene: StashScene, performer: StashPerformer? = scene.femalePerformers.firstOrNull()) {
        val phItem = _homePornhubItemsMap[scene.id]
        if (phItem != null) {
            navigateTo(ScreenState.Pornhub)
            if (performer != null && performer.name.isNotBlank() && !performer.name.equals("PornHub", ignoreCase = true)) {
                openPornhubProfile(performer.name, phItem.uploaderUrl, performer.imageUrl)
            } else {
                openPornhubCreatorFromCard(phItem)
            }
            return
        }
        val fallbackPerf = scene.femalePerformers.firstOrNull()
            ?: if (!settings.value.blockMalePerformers) scene.allPerformers.firstOrNull() else null
        val targetPerf = performer ?: fallbackPerf ?: return

        // Resolve SexMex performers via HomeActor StashDB search by clean name
        val isSexMex = targetPerf.id.startsWith("sexmex:", ignoreCase = true) ||
            targetPerf.id.startsWith("http", ignoreCase = true) ||
            scene.studioId.equals("sexmex", ignoreCase = true) ||
            scene.studioName.equals("SexMex", ignoreCase = true)

        if (isSexMex) {
            navigateTo(ScreenState.HomeActor(targetPerf.copy(isJavStash = false)))
            return
        }

        navigateTo(ScreenState.HomeActor(targetPerf.copy(isJavStash = targetPerf.isJavStash || scene.isJavStash)))
    }

    fun openSexMexPerformer(performer: StashPerformer) {
        val cleanName = com.example.network.SexMexScraper
            .normalizePerformerName(performer.name)
            .ifBlank { performer.name.trim() }
        if (cleanName.isBlank()) return
        navigateTo(
            ScreenState.SexMexPerformer(
                performer = performer.copy(
                    name = cleanName,
                    isJavStash = false
                )
            )
        )
    }

    fun openHomeCatalogStudio(scene: StashScene) {
        if (_homePornhubItemsMap.containsKey(scene.id) || scene.studioId.equals("pornhub", ignoreCase = true)) {
            navigateTo(ScreenState.Pornhub)
            return
        }
        // Exclude SexMex studio: direct to SexMex catalog feed
        if (scene.studioId.equals("sexmex", ignoreCase = true) || scene.studioName.equals("SexMex", ignoreCase = true)) {
            openSexMexFromHome()
            return
        }
        val sName = scene.studioName?.trim().orEmpty()
        if (sName.isNotEmpty() || !scene.studioId.isNullOrBlank()) {
            navigateTo(
                ScreenState.HomeStudio(
                    studioId = scene.studioId,
                    studioName = sName.ifBlank { "Studio" },
                    isJavStash = scene.isJavStash
                )
            )
        }
    }

    fun openSexMexFromHome() {
        navigateTo(ScreenState.CatalogFeed(CatalogFeedType.SEXMEX))
    }

    fun openPornhubFromHome() {
        navigateTo(ScreenState.Pornhub)
    }

    fun saveSelectedHomeScenesWithProgress(
        fetchTorrents: Boolean = true,
        onComplete: (savedCount: Int, torrentsCount: Int) -> Unit
    ) {
        batchSaveJob?.cancel()
        batchSaveJob = viewModelScope.launch(Dispatchers.IO) {
            val selectedIds = _homeSelectedSceneIds.value
            if (selectedIds.isEmpty()) return@launch

            val allCatalogScenes = (
                _homeStashTrendingScenes.value +
                _homeJavStashTrendingScenes.value +
                _homeSexMexLatestScenes.value +
                _homePornhubTrendingScenes.value
            ).distinctBy { it.id }

            val scenesToSave = allCatalogScenes.filter { selectedIds.contains(it.id) }
            if (scenesToSave.isEmpty()) return@launch

            _isSavingWithProgress.value = true
            _saveProgressCurrent.value = 0
            _saveProgressTotal.value = scenesToSave.size
            _saveSavedWithTorrentsCount.value = 0
            _saveCurrentTitle.value = ""
            _saveCurrentPhase.value = ""

            var totalSaved = 0
            var torrentsCount = 0

            val allExistingActors = repository.allActors.first()
            val allExistingStudios = repository.allStudios.first()
            val allExistingLinks = repository.allLinks.first().toMutableList()

            val linksToSaveBatch = mutableListOf<LinkEntity>()
            val savedCatalogScenesBatch = mutableListOf<StashScene>()

            try {
                for ((index, scene) in scenesToSave.withIndex()) {
                    ensureActive()

                    _saveProgressCurrent.value = index + 1
                    _saveCurrentTitle.value = scene.title

                    val phItem = _homePornhubItemsMap[scene.id]
                    if (phItem != null) {
                        _saveCurrentPhase.value = "Extracting Pornhub metadata..."
                        val richMeta = try {
                            VideoResolvers.extractPornhubMetadata(phItem.videoUrl)
                        } catch (_: Exception) {
                            null
                        }

                        val finalTitle = richMeta?.title?.takeIf { it.isNotBlank() } ?: phItem.title
                        val finalCover = richMeta?.coverUrl?.takeIf { it.isNotBlank() } ?: phItem.coverUrl
                        val finalDateMillis = richMeta?.uploadDateMillis
                            ?: VideoResolvers.parsePornhubDateToMillis(phItem.uploadDateText)
                            ?: System.currentTimeMillis()

                        val extractedPerformers: List<Pair<String, String?>> = when {
                            !richMeta?.performers.isNullOrEmpty() -> richMeta!!.performers
                            !richMeta?.firstPerformerName.isNullOrBlank() -> listOf(
                                richMeta!!.firstPerformerName!! to richMeta.firstPerformerAvatarUrl
                            )
                            phItem.uploaderName.isNotBlank() && !phItem.uploaderName.equals("PornHub", ignoreCase = true) -> listOf(
                                phItem.uploaderName.trim() to null
                            )
                            else -> emptyList()
                        }

                        // Link "PornHub" Studio only if already saved by the user; do not auto-save studios on scene save
                        val existingPhStudio = allExistingStudios.firstOrNull {
                            it.name.trim().equals("PornHub", ignoreCase = true)
                        }
                        val phStudioIds = if (existingPhStudio != null) listOf(existingPhStudio.id) else emptyList()

                        val actorIds = mutableListOf<String>()
                        for ((perfNameRaw, _) in extractedPerformers) {
                            val perfName = perfNameRaw.trim()
                            if (perfName.isBlank()) continue
                            val existingActor = allExistingActors.firstOrNull {
                                it.name.trim().equals(perfName, ignoreCase = true)
                            }
                            if (existingActor != null && existingActor.id !in actorIds) {
                                actorIds.add(existingActor.id)
                            }
                        }

                        _saveCurrentPhase.value = "Saving..."
                        val stashTag = "ph_${phItem.id}"
                        val existingLink = allExistingLinks.firstOrNull {
                            it.stashDbId.equals(stashTag, ignoreCase = true) ||
                                it.urlHD?.contains(phItem.id, ignoreCase = true) == true
                        }
                        val backupCovers = listOfNotNull(
                            phItem.fallbackCoverUrl,
                            phItem.coverUrl.takeIf { it != finalCover },
                            richMeta?.coverUrl?.takeIf { it != finalCover }
                        ).filter { it.isNotBlank() }.distinct()

                        val linkToSave = if (existingLink != null) {
                            existingLink.copy(
                                title = finalTitle,
                                coverImage = finalCover.ifBlank { existingLink.coverImage },
                                galleryUrls = (backupCovers + existingLink.galleryUrls).distinct(),
                                urlHD = phItem.videoUrl,
                                actorIds = (actorIds + existingLink.actorIds).distinct(),
                                studioIds = (phStudioIds + existingLink.studioIds).distinct(),
                                assignedDate = existingLink.assignedDate ?: finalDateMillis
                            )
                        } else {
                            LinkEntity(
                                id = UUID.randomUUID().toString(),
                                stashDbId = stashTag,
                                title = finalTitle,
                                coverImage = finalCover,
                                galleryUrls = backupCovers,
                                urlHD = phItem.videoUrl,
                                actorIds = actorIds,
                                studioIds = phStudioIds,
                                assignedDate = finalDateMillis
                            )
                        }

                        allExistingLinks.add(linkToSave)
                        linksToSaveBatch.add(linkToSave)

                        val savedPerformers = extractedPerformers.mapNotNull { (perfNameRaw, perfAvatar) ->
                            val perfName = perfNameRaw.trim()
                            if (perfName.isBlank()) return@mapNotNull null
                            StashPerformer(
                                id = "ph_perf_${perfName.lowercase().replace(Regex("[^a-z0-9]"), "_")}",
                                name = perfName,
                                imageUrl = perfAvatar?.takeIf { it.isNotBlank() }
                            )
                        }
                        val dateIso = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US)
                            .format(java.util.Date(finalDateMillis))
                        savedCatalogScenesBatch.add(
                            scene.copy(
                                id = stashTag,
                                title = finalTitle,
                                date = dateIso,
                                studioId = "pornhub",
                                studioName = "PornHub",
                                coverUrl = finalCover.ifBlank { scene.coverUrl },
                                femalePerformers = savedPerformers,
                                allPerformers = savedPerformers,
                                durationSeconds = StashDbApiService.parseDurationToSeconds(phItem.duration) ?: scene.durationSeconds,
                                studioUrl = phItem.uploaderUrl?.takeIf { it.isNotBlank() },
                                sceneUrls = listOf(com.example.network.StashSceneLink(url = phItem.videoUrl, type = "PornHub")),
                                isJavStash = false
                            )
                        )
                        _recentlySavedPornhubIds.value = _recentlySavedPornhubIds.value + phItem.id.lowercase()
                        totalSaved++
                        continue
                    }

                    // StashDB or SexMex Scene
                    _saveCurrentPhase.value = if (fetchTorrents) "Fetching torrent..." else "Preparing scene..."

                    val isJavBatchScene = StashDbApiService.isJavScene(scene)
                    val normalizedBatchScene = if (isJavBatchScene) {
                        scene.copy(
                            isJavStash = true,
                            code = scene.code?.takeIf { it.isNotBlank() } ?: StashDbApiService.extractStrictJavCode(scene)
                        )
                    } else {
                        scene
                    }

                    val actorEntitiesForSearch = mutableListOf<ActorEntity>()
                    val actorIds = mutableListOf<String>()

                    for (perf in normalizedBatchScene.femalePerformers) {
                        val rawPName = perf.name.trim()
                        if (rawPName.isBlank()) continue
                        val pName = if (!rawPName.contains(" ") || rawPName == rawPName.uppercase()) {
                            com.example.network.SexMexScraper.normalizePerformerName(rawPName).ifBlank { rawPName }
                        } else {
                            rawPName
                        }
                        val validPerformerStashId = perf.id.takeIf {
                            !it.startsWith("sexmex:", ignoreCase = true) && !it.startsWith("http", ignoreCase = true)
                        }

                        val collapsedTarget = pName.lowercase().replace(Regex("[^a-z0-9]"), "")
                        val existing = allExistingActors.find {
                            (validPerformerStashId != null && it.stashDbId == validPerformerStashId) ||
                                it.name.trim().equals(pName, ignoreCase = true) ||
                                (collapsedTarget.length >= 4 && it.name.lowercase().replace(Regex("[^a-z0-9]"), "") == collapsedTarget)
                        }

                        if (existing != null) {
                            actorIds.add(existing.id)
                            actorEntitiesForSearch.add(existing)
                        } else {
                            // Transient in-memory actor only for torrent matching; performers are saved exclusively via heart action
                            actorEntitiesForSearch.add(
                                ActorEntity(
                                    id = "",
                                    stashDbId = validPerformerStashId,
                                    name = pName,
                                    imageUrl = perf.imageUrl ?: "",
                                    originalImageUrl = perf.imageUrl,
                                    isJavStash = perf.isJavStash || normalizedBatchScene.isJavStash
                                )
                            )
                        }
                    }

                    val studioEntitiesForSearch = mutableListOf<StudioEntity>()
                    val studioIds = mutableListOf<String>()

                    if (!normalizedBatchScene.studioName.isNullOrBlank()) {
                        val sName = normalizedBatchScene.studioName.trim()
                        val validStudioStashId = normalizedBatchScene.studioId?.takeIf {
                            !it.equals("sexmex", ignoreCase = true) && !it.startsWith("http", ignoreCase = true)
                        }
                        val existingStudio = allExistingStudios.find {
                            (validStudioStashId != null && it.stashDbId == validStudioStashId) ||
                                it.name.trim().equals(sName, ignoreCase = true)
                        }

                        if (existingStudio != null) {
                            studioIds.add(existingStudio.id)
                            studioEntitiesForSearch.add(existingStudio)
                        } else {
                            // Transient in-memory studio only for torrent matching; studios are never auto-saved on scene save
                            studioEntitiesForSearch.add(
                                StudioEntity(
                                    id = "",
                                    stashDbId = validStudioStashId,
                                    name = normalizedBatchScene.studioName,
                                    logoUrl = normalizedBatchScene.studioLogo,
                                    imageUrl = normalizedBatchScene.studioLogo,
                                    isJavStash = normalizedBatchScene.isJavStash
                                )
                            )
                        }
                    }

                    val parsedDate = StashDbApiService.parseDateToMillis(normalizedBatchScene.date)

                    val torrentResult = if (fetchTorrents) {
                        try {
                            fetchMagnetInternal(
                                title = normalizedBatchScene.title,
                                selectedActors = actorEntitiesForSearch,
                                selectedStudios = studioEntitiesForSearch,
                                assignedDate = parsedDate,
                                urlHD = normalizedBatchScene.coverUrl ?: "",
                                url4K = ""
                            )
                        } catch (e: Exception) {
                            if (e is kotlinx.coroutines.CancellationException) throw e
                            null
                        }
                    } else null

                    val hasTorrent = torrentResult != null && torrentResult.hasResult
                    if (hasTorrent) {
                        torrentsCount++
                        _saveSavedWithTorrentsCount.value = torrentsCount
                    }

                    _saveCurrentPhase.value = "Saving..."

                    val existingLink = com.example.data.util.SceneSavePolicy.findMatchingSavedLink(normalizedBatchScene, allExistingLinks)

                    val linkToSave = if (existingLink != null) {
                        existingLink.copy(
                            stashDbId = normalizedBatchScene.id,
                            title = normalizedBatchScene.title,
                            coverImage = if (existingLink.coverImage.isBlank()) (normalizedBatchScene.coverUrl ?: "") else existingLink.coverImage,
                            aspectRatio = if (normalizedBatchScene.isJavStash) "JAV" else existingLink.aspectRatio,
                            actorIds = (actorIds + existingLink.actorIds).distinct(),
                            studioIds = (studioIds + existingLink.studioIds).distinct(),
                            assignedDate = existingLink.assignedDate ?: parsedDate,
                            magnet = torrentResult?.magnet1080p ?: existingLink.magnet,
                            magnet4K = torrentResult?.magnet2160p ?: existingLink.magnet4K,
                            torrentUrlHD = torrentResult?.url1080p ?: existingLink.torrentUrlHD,
                            torrentUrl4K = torrentResult?.url2160p ?: existingLink.torrentUrl4K,
                            torrentSiteName = torrentResult?.sourceSite ?: existingLink.torrentSiteName
                        )
                    } else {
                        LinkEntity(
                            id = UUID.randomUUID().toString(),
                            stashDbId = normalizedBatchScene.id,
                            title = normalizedBatchScene.title,
                            coverImage = normalizedBatchScene.coverUrl ?: "",
                            aspectRatio = if (normalizedBatchScene.isJavStash) "JAV" else "16:9",
                            actorIds = actorIds.distinct(),
                            studioIds = studioIds.distinct(),
                            assignedDate = parsedDate,
                            magnet = torrentResult?.magnet1080p,
                            magnet4K = torrentResult?.magnet2160p,
                            torrentUrlHD = torrentResult?.url1080p,
                            torrentUrl4K = torrentResult?.url2160p,
                            torrentSiteName = torrentResult?.sourceSite
                        )
                    }

                    allExistingLinks.add(linkToSave)
                    linksToSaveBatch.add(linkToSave)
                    savedCatalogScenesBatch.add(normalizedBatchScene)
                    totalSaved++
                }

                if (linksToSaveBatch.isNotEmpty()) repository.insertLinks(linksToSaveBatch)
                if (savedCatalogScenesBatch.isNotEmpty()) {
                    val batchIdsLower = savedCatalogScenesBatch.map { it.id.trim().lowercase() }.toHashSet()
                    val remainingSaved = _savedCatalogScenes.value.filterNot { it.id.trim().lowercase() in batchIdsLower }
                    val mergedSaved = (savedCatalogScenesBatch + remainingSaved).distinctBy { it.id }
                    _savedCatalogScenes.value = mergedSaved
                    persistSavedCatalogScenes(mergedSaved)
                    scheduleAutoCloudSync()
                }

                _homeSelectedSceneIds.value = emptySet()
                withContext(Dispatchers.Main) {
                    onComplete(totalSaved, torrentsCount)
                }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                android.util.Log.e("MainViewModel", "Home catalog batch save error", e)
            } finally {
                _isSavingWithProgress.value = false
            }
        }
    }

    init {
        loadUiPreferencesFromDisk()
        seedInitialDataIfEmpty()
        loadBookmarkedIds()
        loadSavedCatalogScenes()
        loadHistoryScenes()
        loadSavedOnlyhavenCreators()
        loadSavedOnlyhavenPosts()
        loadSavedChaturbateModels()
        loadGitHubSyncPrefs()
        loadSupabaseSyncPrefs()
        startPeriodicNotificationMonitor()
        viewModelScope.launch {
            combine(
                actorManagementSort,
                studioManagementSort,
                sortMode,
                bookmarksSortMode,
                savedSortOption
            ) { aSort, sSort, vSort, bSort, scSort ->
                "$aSort|$sSort|$vSort|$bSort|$scSort"
            }.drop(1).distinctUntilChanged().collect {
                persistUiPreferencesToDisk()
                scheduleAutoCloudSync()
            }
        }
        // Monitor settings to lock app on startup if passcode protection is active and reactively apply StashDB & Home Catalog studio filter
        viewModelScope.launch {
            settings.collect { currentSettings ->
                if (currentSettings.isPasscodeEnabled && currentSettings.passcodeHash.isNotBlank()) {
                    if (!_hasUnlockedThisSession) {
                        _isAppLocked.value = true
                    }
                } else if (!currentSettings.isPasscodeEnabled) {
                    _isAppLocked.value = false
                }
                refreshHomeCatalogFilter(currentSettings)
                refreshHomeSearchFilter(currentSettings)
            }
        }
    }
}



