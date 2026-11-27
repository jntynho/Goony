package com.example.notifications

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import android.util.Log
import com.example.data.TestDefaults
import com.example.data.local.AppDatabase
import com.example.data.local.entity.ActorEntity
import com.example.data.local.entity.NotificationEntity
import com.example.data.local.entity.PendingUpcomingReleaseEntity
import com.example.data.local.entity.SavedCatalogBaselineEntity
import com.example.data.local.entity.SettingsEntity
import com.example.data.local.entity.StudioEntity
import com.example.data.repository.GoonyRepository
import com.example.data.util.PendingSystemNotification
import com.example.data.util.SceneNotificationHelper
import com.example.data.util.SceneReleasePolicy
import com.example.network.StashDbApiService
import com.example.network.StashScene
import com.example.ui.screens.cleanPerformerName
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap

data class FullNotificationSyncResult(
    val newNotificationsCount: Int,
    val actorCatalogUpdates: Map<String, List<StashScene>>,
    val studioCatalogUpdates: Map<String, List<StashScene>>,
    val timestampMs: Long,
    val success: Boolean
)

/**
 * Headless, process-safe notification sync coordinator shared between Android WorkManager
 * background jobs and the foreground ViewModel. All persistence is read directly from Room
 * and SharedPreferences so it works reliably even when the UI process is closed.
 */
object NotificationSyncEngine {
    private const val TAG = "NotificationSyncEngine"
    private const val MIN_SYNC_COOLDOWN_MS = 20_000L
    internal const val MAX_STORED_NOTIFICATIONS = 250

    private val UUID_REGEX = Regex("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$")
    private val WHITESPACE_REGEX = Regex("\\s+")

    private val fullSyncMutex = Mutex()
    private val sourceMutexes = ConcurrentHashMap<String, Mutex>()

    private fun sourceMutexFor(sourceKey: String): Mutex =
        sourceMutexes.computeIfAbsent(sourceKey) { Mutex() }

    private fun shouldRedactLockScreen(settings: SettingsEntity): Boolean =
        settings.betaTestPrivacy || settings.isPasscodeEnabled

    @Volatile
    private var lastCompletedFullSyncMs: Long = 0L

    fun markRecentSyncActivity(timestampMs: Long = System.currentTimeMillis()) {
        lastCompletedFullSyncMs = timestampMs
    }

    fun actorBaselineKey(actorName: String): String =
        "ACTOR:${cleanPerformerName(actorName).ifBlank { actorName.trim() }.lowercase()}"

    fun actorBaselineKey(actor: ActorEntity): String {
        return if (com.example.network.SexMexScraper.isSexMexActorId(actor.stashDbId)) {
            val stripped = com.example.network.SexMexScraper.stripSexMexCatalogSuffix(actor.name)
            val clean = cleanPerformerName(stripped).ifBlank { stripped.trim() }.lowercase()
            "SEXMEX_ACTOR:$clean"
        } else {
            actorBaselineKey(actor.name)
        }
    }

    fun studioBaselineKey(studioName: String): String =
        "STUDIO:${studioName.trim().lowercase()}"

    internal fun hasUnseenProbeIds(
        probeIds: List<String>,
        existingBaseline: SavedCatalogBaselineEntity?,
        pendingUpcomingSceneIds: Set<String> = emptySet()
    ): Boolean {
        if (existingBaseline == null || !existingBaseline.isBaselineInitialized) return true
        val cleanProbe = probeIds.asSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
        if (cleanProbe.isEmpty()) return false
        val knownSet = existingBaseline.knownSceneIds.asSequence().map { it.trim() }.toHashSet()
        return cleanProbe.any { it !in knownSet && it !in pendingUpcomingSceneIds }
    }

    fun isStashUuidFormat(id: String?): Boolean {
        if (id.isNullOrBlank()) return false
        val clean = id.trim()
        if (clean.startsWith("actor_", ignoreCase = true) ||
            clean.startsWith("studio_", ignoreCase = true) ||
            clean.startsWith("sexmex", ignoreCase = true) ||
            clean.startsWith("pornhub", ignoreCase = true) ||
            clean.startsWith("http", ignoreCase = true)
        ) return false
        return clean.matches(UUID_REGEX) ||
            clean.length >= 32
    }

    fun isStudioBlocked(
        studioId: String?,
        studioName: String?,
        settings: SettingsEntity
    ): Boolean {
        if (!settings.enableStudioFilter) return false
        val sName = studioName?.trim()
        val sId = studioId?.trim()
        if (!sName.isNullOrBlank() && settings.blockedStudioNames.any { it.equals(sName, ignoreCase = true) }) {
            return true
        }
        if (!sId.isNullOrBlank() && settings.blockedStudioIds.any { it.equals(sId, ignoreCase = true) }) {
            return true
        }
        return false
    }

    suspend fun hasAnyMonitoredSources(context: Context): Boolean {
        val db = AppDatabase.getInstance(context.applicationContext)
        val repository = GoonyRepository(db)
        if (repository.allActors.first().isNotEmpty()) return true
        return repository.allStudios.first().isNotEmpty()
    }

    suspend fun runFullSync(
        context: Context,
        triggerSource: String,
        force: Boolean = false,
        onSourceStarted: ((String) -> Unit)? = null,
        onSourceFinished: ((String) -> Unit)? = null
    ): FullNotificationSyncResult = fullSyncMutex.withLock {
        val appContext = context.applicationContext
        StashDbApiService.initialize(appContext)
        NotificationSyncMetadata.initialize(appContext)
        SceneNotificationHelper.ensureChannelCreated(appContext)

        val now = System.currentTimeMillis()
        if (!force && lastCompletedFullSyncMs > 0L && (now - lastCompletedFullSyncMs) < MIN_SYNC_COOLDOWN_MS) {
            return@withLock FullNotificationSyncResult(
                newNotificationsCount = 0,
                actorCatalogUpdates = emptyMap(),
                studioCatalogUpdates = emptyMap(),
                timestampMs = lastCompletedFullSyncMs,
                success = true
            )
        }

        val db = AppDatabase.getInstance(appContext)
        val repository = GoonyRepository(db)
        val settings = repository.getSettingsOnce()
        val actors = repository.allActors.first()
        val studios = repository.allStudios.first()

        val pendingSystemNotifications = Collections.synchronizedList(mutableListOf<PendingSystemNotification>())
        val semaphore = Semaphore(4)

        val (actorResults, studioResults) = coroutineScope {
            val actorJobs = actors.map { actor ->
                async(Dispatchers.IO) {
                    semaphore.withPermit {
                        onSourceStarted?.invoke(actor.name)
                        try {
                            val res = syncSavedActorInternal(
                                context = appContext,
                                repository = repository,
                                actor = actor,
                                settings = settings,
                                useMicroProbe = true,
                                pendingAlertsOut = pendingSystemNotifications
                            )
                            actor.name to res
                        } finally {
                            onSourceFinished?.invoke(actor.name)
                        }
                    }
                }
            }
            val studioJobs = studios.map { studio ->
                async(Dispatchers.IO) {
                    semaphore.withPermit {
                        onSourceStarted?.invoke(studio.name)
                        try {
                            val res = syncSavedStudioInternal(
                                context = appContext,
                                repository = repository,
                                studio = studio,
                                settings = settings,
                                useMicroProbe = true,
                                pendingAlertsOut = pendingSystemNotifications
                            )
                            studio.name to res
                        } finally {
                            onSourceFinished?.invoke(studio.name)
                        }
                    }
                }
            }
            actorJobs.awaitAll() to studioJobs.awaitAll()
        }

        var totalNew = 0
        var anyStepSucceeded = actors.isEmpty() && studios.isEmpty()
        val actorCatalogUpdates = mutableMapOf<String, List<StashScene>>()
        for ((name, res) in actorResults) {
            val (delta, fetchedScenes) = res
            if (delta >= 0) anyStepSucceeded = true
            if (delta > 0) totalNew += delta
            if (fetchedScenes.isNotEmpty()) {
                actorCatalogUpdates[name] = fetchedScenes
            }
        }
        val studioCatalogUpdates = mutableMapOf<String, List<StashScene>>()
        for ((name, res) in studioResults) {
            val (delta, fetchedScenes) = res
            if (delta >= 0) anyStepSucceeded = true
            if (delta > 0) totalNew += delta
            if (fetchedScenes.isNotEmpty()) {
                studioCatalogUpdates[name] = fetchedScenes
            }
        }

        val todayDateKey = SceneReleasePolicy.currentLocalDateKey()

        val promotedUpcomingCount = promoteDueUpcomingReleases(
            context = appContext,
            repository = repository,
            settings = settings,
            todayDateKey = todayDateKey,
            pendingAlertsOut = pendingSystemNotifications
        )
        totalNew += promotedUpcomingCount

        if (totalNew > 0) {
            runCatching { repository.pruneOldNotifications(MAX_STORED_NOTIFICATIONS) }
        }

        if (pendingSystemNotifications.isNotEmpty()) {
            val hidePreview = settings.blurCovers || settings.betaTestPrivacy
            SceneNotificationHelper.postNotificationBatch(
                context = appContext,
                items = pendingSystemNotifications.toList(),
                hidePreviewImage = hidePreview,
                redactLockScreen = shouldRedactLockScreen(settings)
            )
        }

        val completedAt = System.currentTimeMillis()
        val hasAnySources = actors.isNotEmpty() || studios.isNotEmpty()
        val overallSuccess = anyStepSucceeded || !hasAnySources
        if (overallSuccess) {
            lastCompletedFullSyncMs = completedAt
        }
        NotificationSyncMetadata.recordSyncCompleted(
            context = appContext,
            source = triggerSource,
            newCount = totalNew,
            success = overallSuccess,
            timestampMs = completedAt
        )

        FullNotificationSyncResult(
            newNotificationsCount = totalNew,
            actorCatalogUpdates = actorCatalogUpdates,
            studioCatalogUpdates = studioCatalogUpdates,
            timestampMs = completedAt,
            success = overallSuccess
        )
    }

    suspend fun syncSingleActor(
        context: Context,
        actor: ActorEntity
    ): Pair<Int, List<StashScene>> {
        val appContext = context.applicationContext
        StashDbApiService.initialize(appContext)
        val repository = GoonyRepository(AppDatabase.getInstance(appContext))
        val settings = repository.getSettingsOnce()
        val pendingAlerts = mutableListOf<PendingSystemNotification>()
        val (delta, scenes) = syncSavedActorInternal(
            context = appContext,
            repository = repository,
            actor = actor,
            settings = settings,
            useMicroProbe = false,
            pendingAlertsOut = pendingAlerts
        )
        val promoted = promoteDueUpcomingReleases(
            context = appContext,
            repository = repository,
            settings = settings,
            sourceKeyFilter = actorBaselineKey(actor.name),
            pendingAlertsOut = pendingAlerts
        )
        val totalInserted = maxOf(0, delta) + promoted
        if (totalInserted > 0) {
            runCatching { repository.pruneOldNotifications(MAX_STORED_NOTIFICATIONS) }
        }
        if (pendingAlerts.isNotEmpty()) {
            SceneNotificationHelper.postNotificationBatch(
                context = appContext,
                items = pendingAlerts,
                hidePreviewImage = settings.blurCovers || settings.betaTestPrivacy,
                redactLockScreen = shouldRedactLockScreen(settings)
            )
        }
        return totalInserted to scenes
    }

    suspend fun syncSingleStudio(
        context: Context,
        studio: StudioEntity
    ): Pair<Int, List<StashScene>> {
        val appContext = context.applicationContext
        StashDbApiService.initialize(appContext)
        val repository = GoonyRepository(AppDatabase.getInstance(appContext))
        val settings = repository.getSettingsOnce()
        val pendingAlerts = mutableListOf<PendingSystemNotification>()
        val (delta, scenes) = syncSavedStudioInternal(
            context = appContext,
            repository = repository,
            studio = studio,
            settings = settings,
            useMicroProbe = false,
            pendingAlertsOut = pendingAlerts
        )
        val promoted = promoteDueUpcomingReleases(
            context = appContext,
            repository = repository,
            settings = settings,
            sourceKeyFilter = studioBaselineKey(studio.name),
            pendingAlertsOut = pendingAlerts
        )
        val totalInserted = maxOf(0, delta) + promoted
        if (totalInserted > 0) {
            runCatching { repository.pruneOldNotifications(MAX_STORED_NOTIFICATIONS) }
        }
        if (pendingAlerts.isNotEmpty()) {
            SceneNotificationHelper.postNotificationBatch(
                context = appContext,
                items = pendingAlerts,
                hidePreviewImage = settings.blurCovers || settings.betaTestPrivacy,
                redactLockScreen = shouldRedactLockScreen(settings)
            )
        }
        return totalInserted to scenes
    }

    private suspend fun syncSavedActorInternal(
        context: Context,
        repository: GoonyRepository,
        actor: ActorEntity,
        settings: SettingsEntity,
        useMicroProbe: Boolean = false,
        pendingAlertsOut: MutableList<PendingSystemNotification>? = null
    ): Pair<Int, List<StashScene>> {
        if (com.example.network.SexMexScraper.isSexMexActorId(actor.stashDbId)) {
            return try {
                val strippedName = com.example.network.SexMexScraper.stripSexMexCatalogSuffix(actor.name)
                val cleanName = com.example.network.SexMexScraper.normalizePerformerName(strippedName)
                    .ifBlank { cleanPerformerName(strippedName).ifBlank { strippedName } }
                val rawRef = com.example.network.SexMexScraper.extractSexMexActorRef(actor.stashDbId)
                val page = com.example.network.SexMexScraper.scrapePerformerScenes(
                    performerName = cleanName,
                    rawPerformerId = rawRef
                )
                val fetched = page.scenes
                    .filterNot { scene ->
                        isStudioBlocked(scene.studioId, scene.studioName, settings) ||
                            isStudioBlocked(scene.parentStudioId, scene.parentStudioName, settings)
                    }
                    .map { scene ->
                        StashDbApiService.applyBlockMalePerformersToScene(scene, settings.blockMalePerformers)
                    }

                var resolvedImageUrl = actor.imageUrl.trim()
                val updatedSexMexId = page.resolvedUrl?.takeIf { it.isNotBlank() }?.let { resolvedUrl ->
                    com.example.network.SexMexScraper.buildSexMexActorId(resolvedUrl, cleanName)
                } ?: actor.stashDbId
                if (resolvedImageUrl.isBlank() && cleanName.isNotBlank()) {
                    val stashApiKey = settings.stashDbApiKey.ifBlank { TestDefaults.STASHDB_KEY }
                    val fallbackImg = StashDbApiService.resolvePerformerAvatarFromStashDb(
                        performerName = cleanName,
                        apiKey = stashApiKey,
                        isJavStash = false
                    ).orEmpty().trim()
                    if (fallbackImg.isNotBlank()) {
                        resolvedImageUrl = fallbackImg
                    }
                }
                if (resolvedImageUrl != actor.imageUrl || updatedSexMexId != actor.stashDbId) {
                    repository.insertActor(
                        actor.copy(
                            stashDbId = updatedSexMexId,
                            imageUrl = resolvedImageUrl.ifBlank { actor.imageUrl }
                        )
                    )
                }

                if (fetched.isNotEmpty()) {
                    val sourceKey = actorBaselineKey(actor)
                    val inserted = processFetchedScenesForSavedSource(
                        context = context,
                        repository = repository,
                        settings = settings,
                        sourceKey = sourceKey,
                        sourceType = "ACTOR",
                        sourceId = updatedSexMexId ?: actor.id,
                        sourceName = cleanName,
                        sourceImageUrl = resolvedImageUrl,
                        isJavStash = false,
                        fetchedScenes = fetched,
                        actorPositionX = actor.imagePositionX,
                        actorPositionY = actor.imagePositionY,
                        actorZoom = actor.imageZoom,
                        pendingAlertsOut = pendingAlertsOut
                    )
                    inserted to fetched
                } else {
                    0 to emptyList()
                }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                Log.w(TAG, "SexMex actor sync error for ${actor.name}", e)
                -1 to emptyList()
            }
        }

        val isJav = actor.isJavStash
        val apiKey = if (isJav) {
            settings.javstashApiKey.ifBlank { TestDefaults.JAVSTASH_KEY }
        } else {
            settings.stashDbApiKey.ifBlank { TestDefaults.STASHDB_KEY }
        }
        return try {
            var targetId = actor.stashDbId.takeIf { isStashUuidFormat(it) }.orEmpty()
            var resolvedImageUrl = actor.imageUrl.trim()
            val cleanName = cleanPerformerName(actor.name).ifBlank { actor.name.trim() }
            if (targetId.isBlank() && actor.name.isNotBlank()) {
                val searchRes = StashDbApiService.searchPerformers(
                    query = cleanName,
                    apiKey = apiKey,
                    blockMalePerformers = false,
                    isJavStash = isJav
                ).getOrNull()
                val matched = searchRes?.firstOrNull {
                    it.name.equals(cleanName, ignoreCase = true) ||
                        it.aliases.any { al -> al.equals(cleanName, ignoreCase = true) }
                } ?: searchRes?.firstOrNull()
                if (matched != null) {
                    targetId = matched.id
                    if (resolvedImageUrl.isBlank()) resolvedImageUrl = matched.imageUrl.orEmpty().trim()
                    if (targetId != actor.stashDbId || resolvedImageUrl != actor.imageUrl) {
                        repository.insertActor(
                            actor.copy(
                                stashDbId = targetId.ifBlank { actor.stashDbId },
                                imageUrl = resolvedImageUrl.ifBlank { actor.imageUrl }
                            )
                        )
                    }
                }
            }

            if (targetId.isNotBlank()) {
                val sourceKey = actorBaselineKey(actor.name)
                val existingBaseline = repository.getBaselineByKey(sourceKey)
                val todayDateKey = SceneReleasePolicy.currentLocalDateKey()
                val existingPending = repository.getPendingUpcomingBySourceKey(sourceKey)
                val pendingIds = existingPending.map { it.sceneId.trim() }.filter { it.isNotEmpty() }.toHashSet()
                val hasDuePending = existingPending.any { it.releaseDateKey <= todayDateKey }

                // Phase 1: Ultra-lightweight ID micro-probe (~200 bytes) before fetching full scenes,
                // bypassing short-circuit on release day so rescheduled dates are verified first.
                if (useMicroProbe && !hasDuePending && existingBaseline != null && existingBaseline.isBaselineInitialized) {
                    val probeResult = StashDbApiService.probePerformerSceneIds(
                        performerId = targetId,
                        apiKey = apiKey,
                        perPage = 5,
                        isJavStash = isJav
                    )
                    val probeData = probeResult.getOrNull() ?: return -1 to emptyList()
                    if (!hasUnseenProbeIds(probeData.sceneIds, existingBaseline, pendingIds)) {
                        return 0 to emptyList()
                    }
                }

                // Phase 2: Hydrate full metadata only when baseline is missing or unseen ID was probed
                val perPageCount = if (useMicroProbe && existingBaseline?.isBaselineInitialized == true) 10 else 20
                val res = StashDbApiService.queryPerformerScenes(
                    performerId = targetId,
                    apiKey = apiKey,
                    page = 1,
                    perPage = perPageCount,
                    blockMalePerformers = settings.blockMalePerformers,
                    isJavStash = isJav
                ).getOrNull() ?: return -1 to emptyList()
                val fetched = res.scenes.filterNot { scene ->
                    isStudioBlocked(scene.studioId, scene.studioName, settings) ||
                        isStudioBlocked(scene.parentStudioId, scene.parentStudioName, settings)
                }.map { scene ->
                    StashDbApiService.applyBlockMalePerformersToScene(scene, settings.blockMalePerformers)
                }

                if (resolvedImageUrl.isBlank() && fetched.isNotEmpty()) {
                    val scenePerfImg = fetched.asSequence()
                        .flatMap { (it.allPerformers + it.femalePerformers).asSequence() }
                        .firstOrNull { perf ->
                            perf.id == targetId ||
                                perf.name.equals(cleanName, ignoreCase = true) ||
                                cleanPerformerName(perf.name).equals(cleanName, ignoreCase = true)
                        }?.imageUrl?.trim().orEmpty()
                    val fallbackImg = scenePerfImg.ifBlank {
                        StashDbApiService.resolvePerformerAvatarFromStashDb(
                            performerName = cleanName,
                            apiKey = apiKey,
                            isJavStash = isJav
                        ).orEmpty().trim()
                    }
                    if (fallbackImg.isNotBlank()) {
                        resolvedImageUrl = fallbackImg
                        repository.insertActor(actor.copy(stashDbId = targetId, imageUrl = resolvedImageUrl))
                    }
                }

                if (fetched.isNotEmpty()) {
                    val inserted = processFetchedScenesForSavedSource(
                        context = context,
                        repository = repository,
                        settings = settings,
                        sourceKey = sourceKey,
                        sourceType = "ACTOR",
                        sourceId = targetId,
                        sourceName = actor.name,
                        sourceImageUrl = resolvedImageUrl,
                        isJavStash = isJav,
                        fetchedScenes = fetched,
                        actorPositionX = actor.imagePositionX,
                        actorPositionY = actor.imagePositionY,
                        actorZoom = actor.imageZoom,
                        pendingAlertsOut = pendingAlertsOut
                    )
                    return inserted to fetched
                }
            }
            0 to emptyList()
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Log.w(TAG, "Actor sync error for ${actor.name}", e)
            -1 to emptyList()
        }
    }

    private suspend fun syncSavedStudioInternal(
        context: Context,
        repository: GoonyRepository,
        studio: StudioEntity,
        settings: SettingsEntity,
        useMicroProbe: Boolean = false,
        pendingAlertsOut: MutableList<PendingSystemNotification>? = null
    ): Pair<Int, List<StashScene>> {
        val isJav = studio.isJavStash
        val apiKey = if (isJav) {
            settings.javstashApiKey.ifBlank { TestDefaults.JAVSTASH_KEY }
        } else {
            settings.stashDbApiKey.ifBlank { TestDefaults.STASHDB_KEY }
        }
        return try {
            var targetId = studio.stashDbId.takeIf { isStashUuidFormat(it) }.orEmpty()
            var childIds: List<String>? = null
            var resolvedLogoUrl = (studio.logoUrl ?: studio.imageUrl)?.trim()?.takeIf { it.isNotEmpty() }
            if (targetId.isBlank() && studio.name.isNotBlank()) {
                val studiosRes = StashDbApiService.searchStudios(studio.name.trim(), apiKey, isJavStash = isJav).getOrNull()
                val matched = studiosRes?.firstOrNull {
                    it.name.equals(studio.name.trim(), ignoreCase = true)
                } ?: studiosRes?.firstOrNull()
                if (matched != null) {
                    targetId = matched.id
                    childIds = matched.childIds
                    if (resolvedLogoUrl.isNullOrBlank()) {
                        resolvedLogoUrl = matched.logoUrl?.trim()?.takeIf { it.isNotEmpty() }
                    }
                    if (targetId != studio.stashDbId || resolvedLogoUrl != studio.logoUrl) {
                        repository.insertStudio(
                            studio.copy(
                                stashDbId = targetId.ifBlank { studio.stashDbId },
                                logoUrl = resolvedLogoUrl ?: studio.logoUrl,
                                imageUrl = studio.imageUrl ?: resolvedLogoUrl
                            )
                        )
                    }
                }
            }

            if (targetId.isNotBlank()) {
                val sourceKey = studioBaselineKey(studio.name)
                val existingBaseline = repository.getBaselineByKey(sourceKey)
                val todayDateKey = SceneReleasePolicy.currentLocalDateKey()
                val existingPending = repository.getPendingUpcomingBySourceKey(sourceKey)
                val pendingIds = existingPending.map { it.sceneId.trim() }.filter { it.isNotEmpty() }.toHashSet()
                val hasDuePending = existingPending.any { it.releaseDateKey <= todayDateKey }

                // Phase 1: Ultra-lightweight ID micro-probe (~200 bytes) using persistent hierarchy cache,
                // bypassing short-circuit on release day so rescheduled dates are verified first.
                if (useMicroProbe && !hasDuePending && existingBaseline != null && existingBaseline.isBaselineInitialized) {
                    val probeResult = StashDbApiService.probeStudioSceneIds(
                        studioId = targetId,
                        apiKey = apiKey,
                        perPage = 5,
                        providedChildIds = childIds,
                        isJavStash = isJav
                    )
                    val probeData = probeResult.getOrNull() ?: return -1 to emptyList()
                    if (!hasUnseenProbeIds(probeData.sceneIds, existingBaseline, pendingIds)) {
                        return 0 to emptyList()
                    }
                }

                // Phase 2: Hydrate full scenes only when needed
                val perPageCount = if (useMicroProbe && existingBaseline?.isBaselineInitialized == true) 10 else 20
                val res = if (!childIds.isNullOrEmpty()) {
                    StashDbApiService.queryStudioScenesWithPerformerFilter(
                        studioId = targetId,
                        performerQuery = "",
                        apiKey = apiKey,
                        page = 1,
                        perPage = perPageCount,
                        providedChildIds = childIds,
                        blockMalePerformers = settings.blockMalePerformers,
                        isJavStash = isJav
                    ).getOrNull()
                } else {
                    StashDbApiService.queryStudioScenes(
                        studioId = targetId,
                        apiKey = apiKey,
                        page = 1,
                        perPage = perPageCount,
                        blockMalePerformers = settings.blockMalePerformers,
                        isJavStash = isJav
                    ).getOrNull()
                } ?: return -1 to emptyList()

                val fetched = res.scenes.filterNot { scene ->
                    isStudioBlocked(scene.studioId, scene.studioName, settings) ||
                        isStudioBlocked(scene.parentStudioId, scene.parentStudioName, settings)
                }.map { scene ->
                    StashDbApiService.applyBlockMalePerformersToScene(scene, settings.blockMalePerformers)
                }

                if (resolvedLogoUrl.isNullOrBlank()) {
                    val sceneStudioLogo = fetched.firstNotNullOfOrNull { s ->
                        s.studioLogo?.trim()?.takeIf { it.isNotEmpty() }
                    }
                    val fallbackLogo = sceneStudioLogo
                        ?: StashDbApiService.getCachedStudioLogo(studio.name)
                        ?: StashDbApiService.findStudio(targetId, apiKey, isJavStash = isJav)?.logoUrl?.trim()?.takeIf { it.isNotEmpty() }
                        ?: StashDbApiService.resolveStudioLogoFromStashDb(studio.name, apiKey, isJavStash = isJav)
                    if (!fallbackLogo.isNullOrBlank()) {
                        resolvedLogoUrl = fallbackLogo
                        repository.insertStudio(
                            studio.copy(
                                stashDbId = targetId,
                                logoUrl = resolvedLogoUrl,
                                imageUrl = studio.imageUrl ?: resolvedLogoUrl
                            )
                        )
                    }
                }

                if (fetched.isNotEmpty()) {
                    val inserted = processFetchedScenesForSavedSource(
                        context = context,
                        repository = repository,
                        settings = settings,
                        sourceKey = sourceKey,
                        sourceType = "STUDIO",
                        sourceId = targetId,
                        sourceName = studio.name,
                        sourceImageUrl = resolvedLogoUrl.orEmpty(),
                        isJavStash = isJav,
                        fetchedScenes = fetched,
                        studioBgColorHex = studio.logoBgColor,
                        pendingAlertsOut = pendingAlertsOut
                    )
                    return inserted to fetched
                }
            }
            0 to emptyList()
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Log.w(TAG, "Studio sync error for ${studio.name}", e)
            -1 to emptyList()
        }
    }

    internal suspend fun processFetchedScenesForSavedSource(
        context: Context,
        repository: GoonyRepository,
        settings: SettingsEntity,
        sourceKey: String,
        sourceType: String,
        sourceId: String,
        sourceName: String,
        sourceImageUrl: String,
        isJavStash: Boolean,
        fetchedScenes: List<StashScene>,
        actorPositionX: Float = 50f,
        actorPositionY: Float = 0f,
        actorZoom: Float = 1.0f,
        studioBgColorHex: String? = null,
        pendingAlertsOut: MutableList<PendingSystemNotification>? = null,
        todayDateKey: Int = SceneReleasePolicy.currentLocalDateKey()
    ): Int = sourceMutexFor(sourceKey).withLock {
        if (fetchedScenes.isEmpty()) return@withLock 0

        fun resolveSourceImageForScene(scene: StashScene): String {
            val sceneFallbackImageUrl = if (sourceType == "ACTOR") {
                val cleanTargetName = cleanPerformerName(sourceName)
                (scene.allPerformers + scene.femalePerformers).firstOrNull { perf ->
                    perf.id == sourceId ||
                        perf.name.equals(sourceName, ignoreCase = true) ||
                        cleanPerformerName(perf.name).equals(cleanTargetName, ignoreCase = true)
                }?.imageUrl.orEmpty()
            } else {
                scene.studioLogo ?: StashDbApiService.getCachedStudioLogo(sourceName).orEmpty()
            }
            return sourceImageUrl.ifBlank { sceneFallbackImageUrl }
        }

        val cleanSourceKey = sourceName.trim().lowercase().replace(WHITESPACE_REGEX, "_")

        fun buildPendingEntity(
            scene: StashScene,
            releaseDateKey: Int,
            existingDiscoveredAt: Long? = null
        ): PendingUpcomingReleaseEntity {
            val sceneIdClean = scene.id.trim()
            val finalSourceImageUrl = resolveSourceImageForScene(scene)
            val nowMs = System.currentTimeMillis()
            return PendingUpcomingReleaseEntity(
                id = "${sourceType}_${cleanSourceKey}_$sceneIdClean",
                sourceKey = sourceKey,
                sourceType = sourceType,
                sourceId = sourceId,
                sourceName = sourceName,
                sourceImageUrl = finalSourceImageUrl,
                sceneId = sceneIdClean,
                sceneTitle = scene.title.ifBlank { scene.code ?: "New Scene" },
                sceneCode = scene.code,
                sceneCoverUrl = scene.coverUrl.orEmpty(),
                sceneDate = scene.date,
                releaseDateKey = releaseDateKey,
                studioId = scene.studioId,
                studioName = scene.studioName ?: if (sourceType == "STUDIO") sourceName else null,
                studioLogo = scene.studioLogo ?: if (sourceType == "STUDIO") finalSourceImageUrl.ifBlank { null } else null,
                durationSeconds = scene.durationSeconds,
                isJavStash = scene.isJavStash || isJavStash,
                actorPositionX = actorPositionX,
                actorPositionY = actorPositionY,
                actorZoom = actorZoom,
                studioBgColorHex = studioBgColorHex,
                discoveredAt = existingDiscoveredAt ?: nowMs,
                updatedAt = nowMs,
                sceneJson = com.example.data.local.entity.serializeStashSceneForNotification(scene)
            )
        }

        val existingBaseline = repository.getBaselineByKey(sourceKey)
        if (existingBaseline == null || !existingBaseline.isBaselineInitialized) {
            val releasedIds = mutableListOf<String>()
            val upcomingToQueue = mutableListOf<PendingUpcomingReleaseEntity>()
            for (scene in fetchedScenes) {
                val sceneIdClean = scene.id.trim()
                if (sceneIdClean.isEmpty()) continue
                val releaseKey = SceneReleasePolicy.parseDateKey(scene.date)
                if (releaseKey != null && releaseKey > todayDateKey) {
                    upcomingToQueue.add(buildPendingEntity(scene, releaseKey))
                } else {
                    releasedIds.add(sceneIdClean)
                }
            }
            if (upcomingToQueue.isNotEmpty()) {
                repository.upsertAllPendingUpcoming(upcomingToQueue)
            }
            repository.upsertBaseline(
                SavedCatalogBaselineEntity(
                    sourceKey = sourceKey,
                    sourceType = sourceType,
                    sourceName = sourceName,
                    knownSceneIds = releasedIds.distinct(),
                    isBaselineInitialized = true,
                    updatedAt = System.currentTimeMillis()
                )
            )
            return@withLock 0
        }

        val existingPendingBySceneId = repository.getPendingUpcomingBySourceKey(sourceKey)
            .associateBy { it.sceneId.trim() }

        val knownSet = existingBaseline.knownSceneIds.map { it.trim() }.toHashSet()
        val leadingNew = fetchedScenes.takeWhile { it.id.trim() !in knownSet }
        val topFiveNew = fetchedScenes.take(5).filter { it.id.trim() !in knownSet }
        val newlyDiscovered = (leadingNew + topFiveNew).distinctBy { it.id.trim() }

        // Keep any existing queued upcoming scene updated if its metadata or release date changed
        val pendingUpdates = mutableListOf<PendingUpcomingReleaseEntity>()
        val fetchedById = fetchedScenes.associateBy { it.id.trim() }
        for ((sceneIdClean, pendingItem) in existingPendingBySceneId) {
            val freshScene = fetchedById[sceneIdClean] ?: continue
            val freshKey = SceneReleasePolicy.parseDateKey(freshScene.date)
            if (freshKey != null && freshKey > todayDateKey) {
                pendingUpdates.add(
                    buildPendingEntity(
                        scene = freshScene,
                        releaseDateKey = freshKey,
                        existingDiscoveredAt = pendingItem.discoveredAt
                    )
                )
            }
        }

        val readyToNotify = mutableListOf<StashScene>()
        for (scene in newlyDiscovered) {
            val sceneIdClean = scene.id.trim()
            if (sceneIdClean.isEmpty()) continue
            val dateKey = SceneReleasePolicy.parseDateKey(scene.date)
            if (dateKey != null && dateKey > todayDateKey) {
                val existingPending = existingPendingBySceneId[sceneIdClean]
                pendingUpdates.add(
                    buildPendingEntity(
                        scene = scene,
                        releaseDateKey = dateKey,
                        existingDiscoveredAt = existingPending?.discoveredAt
                    )
                )
            } else {
                readyToNotify.add(scene)
            }
        }

        if (pendingUpdates.isNotEmpty()) {
            repository.upsertAllPendingUpcoming(pendingUpdates.distinctBy { it.id })
        }

        // Never enroll future pre-release scenes into knownSceneIds before their release day arrives
        val releasedOrUnknownFetchedIds = fetchedScenes
            .filterNot { SceneReleasePolicy.isUpcomingScene(it, todayDateKey) }
            .map { it.id.trim() }
        val updatedKnownIds = (releasedOrUnknownFetchedIds + existingBaseline.knownSceneIds)
            .filter { it.isNotEmpty() }
            .distinct()
            .take(300)

        if (readyToNotify.isNotEmpty() || updatedKnownIds != existingBaseline.knownSceneIds) {
            repository.upsertBaseline(
                existingBaseline.copy(
                    knownSceneIds = updatedKnownIds,
                    updatedAt = System.currentTimeMillis()
                )
            )
        }

        if (readyToNotify.isEmpty()) return@withLock 0

        var insertedCount = 0
        val hidePreview = settings.blurCovers || settings.betaTestPrivacy
        val redactLockScreen = shouldRedactLockScreen(settings)
        for (scene in readyToNotify.reversed()) {
            val sceneIdClean = scene.id.trim()
            val notificationId = "${sourceType}_${cleanSourceKey}_$sceneIdClean"
            val finalSourceImageUrl = resolveSourceImageForScene(scene)

            // Clean up any matching entry in pending_upcoming_releases now that it is released
            if (existingPendingBySceneId.containsKey(sceneIdClean)) {
                repository.deletePendingUpcomingById(notificationId)
            }

            val entity = NotificationEntity(
                id = notificationId,
                sceneId = sceneIdClean,
                sceneTitle = scene.title.ifBlank { scene.code ?: "New Scene" },
                sceneCode = scene.code,
                sceneCoverUrl = scene.coverUrl.orEmpty(),
                sceneDate = scene.date,
                studioId = scene.studioId,
                studioName = scene.studioName ?: if (sourceType == "STUDIO") sourceName else null,
                studioLogo = scene.studioLogo ?: if (sourceType == "STUDIO") finalSourceImageUrl.ifBlank { null } else null,
                durationSeconds = scene.durationSeconds,
                sourceType = sourceType,
                sourceId = sourceId,
                sourceName = sourceName,
                sourceImageUrl = finalSourceImageUrl,
                isJavStash = scene.isJavStash || isJavStash,
                isRead = false,
                createdAt = System.currentTimeMillis(),
                sceneJson = com.example.data.local.entity.serializeStashSceneForNotification(scene)
            )
            val rowId = repository.insertNotification(entity)
            if (rowId != -1L) {
                insertedCount++
                val pending = PendingSystemNotification(
                    notification = entity,
                    actorPositionX = actorPositionX,
                    actorPositionY = actorPositionY,
                    actorZoom = actorZoom,
                    studioBgColorHex = studioBgColorHex
                )
                if (pendingAlertsOut != null) {
                    pendingAlertsOut.add(pending)
                } else {
                    SceneNotificationHelper.postNotificationBatch(
                        context = context,
                        items = listOf(pending),
                        hidePreviewImage = hidePreview,
                        redactLockScreen = redactLockScreen
                    )
                }
            }
        }
        if (insertedCount > 0 && pendingAlertsOut == null) {
            runCatching { repository.pruneOldNotifications(MAX_STORED_NOTIFICATIONS) }
        }
        insertedCount
    }

    internal suspend fun promoteDueUpcomingReleases(
        context: Context,
        repository: GoonyRepository,
        settings: SettingsEntity,
        todayDateKey: Int = SceneReleasePolicy.currentLocalDateKey(),
        sourceKeyFilter: String? = null,
        pendingAlertsOut: MutableList<PendingSystemNotification>? = null
    ): Int {
        val dueItems = repository.getDueUpcomingReleases(todayDateKey).let { allDue ->
            if (sourceKeyFilter.isNullOrBlank()) allDue else allDue.filter { it.sourceKey == sourceKeyFilter }
        }
        if (dueItems.isEmpty()) return 0

        val activeActorsByKey = repository.allActors.first()
            .associateBy { actorBaselineKey(it.name) }
        val activeStudiosByKey = repository.allStudios.first()
            .associateBy { studioBaselineKey(it.name) }

        var promotedCount = 0
        val hidePreview = settings.blurCovers || settings.betaTestPrivacy
        val redactLockScreen = shouldRedactLockScreen(settings)
        val localBatch = mutableListOf<PendingSystemNotification>()

        for (item in dueItems) {
            sourceMutexFor(item.sourceKey).withLock {
                val isActorSource = item.sourceType.equals("ACTOR", ignoreCase = true)
                val isStudioSource = item.sourceType.equals("STUDIO", ignoreCase = true)
                val latestActor = if (isActorSource) activeActorsByKey[item.sourceKey] else null
                val latestStudio = if (isStudioSource) activeStudiosByKey[item.sourceKey] else null
                val isSourceStillSaved = when {
                    isActorSource -> latestActor != null
                    isStudioSource -> latestStudio != null
                    else -> false
                }
                if (!isSourceStillSaved) {
                    repository.deletePendingUpcomingById(item.id)
                    return@withLock
                }

                if (isStudioBlocked(item.studioId, item.studioName, settings)) {
                    repository.deletePendingUpcomingById(item.id)
                    return@withLock
                }

                val latestSourceImageUrl = when {
                    isActorSource -> latestActor?.imageUrl?.trim()?.takeIf { it.isNotEmpty() } ?: item.sourceImageUrl
                    isStudioSource -> latestStudio?.logoUrl?.trim()?.takeIf { it.isNotEmpty() }
                        ?: latestStudio?.imageUrl?.trim()?.takeIf { it.isNotEmpty() }
                        ?: item.sourceImageUrl
                    else -> item.sourceImageUrl
                }
                val latestStudioLogo = if (isStudioSource) {
                    latestSourceImageUrl.takeIf { it.isNotBlank() } ?: item.studioLogo
                } else {
                    item.studioLogo
                }
                val latestStudioBgColorHex = if (isStudioSource) {
                    latestStudio?.logoBgColor?.takeIf { it.isNotBlank() } ?: item.studioBgColorHex
                } else {
                    item.studioBgColorHex
                }

                val notificationEntity = NotificationEntity(
                    id = item.id,
                    sceneId = item.sceneId,
                    sceneTitle = item.sceneTitle,
                    sceneCode = item.sceneCode,
                    sceneCoverUrl = item.sceneCoverUrl,
                    sceneDate = item.sceneDate,
                    studioId = item.studioId,
                    studioName = item.studioName,
                    studioLogo = latestStudioLogo,
                    durationSeconds = item.durationSeconds,
                    sourceType = item.sourceType,
                    sourceId = item.sourceId,
                    sourceName = item.sourceName,
                    sourceImageUrl = latestSourceImageUrl,
                    isJavStash = item.isJavStash,
                    isRead = false,
                    createdAt = System.currentTimeMillis(),
                    sceneJson = item.sceneJson
                )

                val rowId = repository.insertNotification(notificationEntity)
                repository.deletePendingUpcomingById(item.id)

                // Mark scene as known in baseline now that its release day has arrived
                val baseline = repository.getBaselineByKey(item.sourceKey)
                if (baseline != null) {
                    val updatedKnown = (listOf(item.sceneId) + baseline.knownSceneIds)
                        .filter { it.isNotBlank() }
                        .distinct()
                        .take(300)
                    if (updatedKnown != baseline.knownSceneIds) {
                        repository.upsertBaseline(
                            baseline.copy(
                                knownSceneIds = updatedKnown,
                                updatedAt = System.currentTimeMillis()
                            )
                        )
                    }
                }

                if (rowId != -1L) {
                    promotedCount++
                    val pending = PendingSystemNotification(
                        notification = notificationEntity,
                        actorPositionX = if (isActorSource) (latestActor?.imagePositionX ?: item.actorPositionX) else item.actorPositionX,
                        actorPositionY = if (isActorSource) (latestActor?.imagePositionY ?: item.actorPositionY) else item.actorPositionY,
                        actorZoom = if (isActorSource) (latestActor?.imageZoom ?: item.actorZoom) else item.actorZoom,
                        studioBgColorHex = latestStudioBgColorHex
                    )
                    if (pendingAlertsOut != null) {
                        pendingAlertsOut.add(pending)
                    } else {
                        localBatch.add(pending)
                    }
                }
            }
        }

        if (promotedCount > 0 && pendingAlertsOut == null) {
            runCatching { repository.pruneOldNotifications(MAX_STORED_NOTIFICATIONS) }
        }

        if (pendingAlertsOut == null && localBatch.isNotEmpty()) {
            SceneNotificationHelper.postNotificationBatch(
                context = context,
                items = localBatch,
                hidePreviewImage = hidePreview,
                redactLockScreen = redactLockScreen
            )
        }

        return promotedCount
    }
}
