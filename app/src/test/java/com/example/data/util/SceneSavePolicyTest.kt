package com.example.data.util

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import com.example.data.local.AppDatabase
import com.example.data.local.entity.ActorEntity
import com.example.data.local.entity.LinkEntity
import com.example.data.local.entity.StudioEntity
import com.example.network.StashPerformer
import com.example.network.StashScene
import com.example.ui.EmbeddedSceneStreams
import com.example.ui.MainViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SceneSavePolicyTest {

    private lateinit var app: Application
    private lateinit var db: AppDatabase

    @Before
    fun setup() {
        app = ApplicationProvider.getApplicationContext()
        val config = Configuration.Builder()
            .setExecutor(SynchronousExecutor())
            .build()
        WorkManagerTestInitHelper.initializeTestWorkManager(app, config)
        app.getSharedPreferences("vault_prefs", Context.MODE_PRIVATE).edit().clear().commit()
        db = AppDatabase.getInstance(app)
        runBlocking(kotlinx.coroutines.Dispatchers.IO) {
            db.clearAllTables()
        }
    }

    @Test
    fun buildSavedSceneKeys_doesNotCollideByRawTitleAcrossCatalogScenes() {
        val savedScene = StashScene(
            id = "stash-scene-1",
            title = "Shared Title",
            studioName = "Studio A"
        )
        val differentSceneSameTitle = StashScene(
            id = "stash-scene-2",
            title = "Shared Title",
            studioName = "Studio B"
        )

        val keys = SceneSavePolicy.buildSavedSceneKeys(
            links = emptyList(),
            savedCatalogScenes = listOf(savedScene)
        )

        assertTrue(SceneSavePolicy.isSceneKeySaved(keys, savedScene))
        assertFalse(SceneSavePolicy.isSceneKeySaved(keys, differentSceneSameTitle))
        assertFalse(SceneSavePolicy.isSceneSaved(differentSceneSameTitle, listOf(savedScene), emptyList()))
    }

    @Test
    fun findMatchingSavedLink_matchesManualLinkWithoutStashIdSafely() {
        val manualLink = LinkEntity(
            id = "manual-1",
            stashDbId = null,
            title = "Custom Manual Scene",
            assignedDate = 1_700_000_000_000L
        )
        val catalogSceneSameTitleDifferentDate = StashScene(
            id = "stash-999",
            title = "Custom Manual Scene",
            date = "2020-01-01"
        )
        val manualLookupTarget = StashScene(
            id = "manual-1",
            title = "Custom Manual Scene"
        )

        assertNull(SceneSavePolicy.findMatchingSavedLink(catalogSceneSameTitleDifferentDate, listOf(manualLink)))
        assertNotNull(SceneSavePolicy.findMatchingSavedLink(manualLookupTarget, listOf(manualLink)))
    }

    @Test
    fun evaluateActorCascade_deletesSingleActressSceneAndPreservesTwoSavedActressesScene() {
        val deletedActorKeys = setOf("a1", "stash-a1", "alice")
        val remainingActorB = ActorEntity(id = "a2", stashDbId = "stash-a2", name = "Bella")

        val singleActressScene = StashScene(
            id = "scene-single",
            title = "Solo Showcase",
            femalePerformers = listOf(StashPerformer(id = "stash-a1", name = "Alice"))
        )
        val singleActressLink = LinkEntity(
            id = "link-single",
            stashDbId = "scene-single",
            title = "Solo Showcase",
            actorIds = listOf("a1")
        )

        val singleDecision = SceneSavePolicy.evaluateActorCascadeForScene(
            deletedActorKeysLower = deletedActorKeys,
            link = singleActressLink,
            savedScene = singleActressScene,
            remainingSavedActors = listOf(remainingActorB)
        )
        assertTrue(singleDecision.shouldDeleteScene)

        val duoActressesScene = StashScene(
            id = "scene-duo",
            title = "Duo Showcase",
            femalePerformers = listOf(
                StashPerformer(id = "stash-a1", name = "Alice"),
                StashPerformer(id = "stash-a2", name = "Bella")
            )
        )
        val duoActressesLink = LinkEntity(
            id = "link-duo",
            stashDbId = "scene-duo",
            title = "Duo Showcase",
            actorIds = listOf("a1", "a2")
        )

        val duoDecision = SceneSavePolicy.evaluateActorCascadeForScene(
            deletedActorKeysLower = deletedActorKeys,
            link = duoActressesLink,
            savedScene = duoActressesScene,
            remainingSavedActors = listOf(remainingActorB)
        )
        assertFalse(duoDecision.shouldDeleteScene)
        assertEquals(listOf("a2"), duoDecision.updatedLinkActorIds)
    }

    @Test
    fun quickSaveAndEmbeddedStreamsSave_neverAutoInsertStudioOrActors() = runBlocking {
        val viewModel = MainViewModel(app)
        waitUntil { viewModel.isInitialDataLoaded.value && !viewModel.isAppResourcesLoading.value }
        withContext(Dispatchers.IO) {
            db.clearAllTables()
        }

        val unsavedStudioName = "BrandNewUnsavedStudio"
        val unsavedActorName = "BrandNewUnsavedPerformer"
        val scene = StashScene(
            id = "scene-isolated-001",
            title = "Isolated Saved Scene",
            date = "2026-05-01",
            studioId = "studio-isolated-001",
            studioName = unsavedStudioName,
            studioLogo = "https://example.com/logo.png",
            coverUrl = "https://example.com/cover.jpg",
            femalePerformers = listOf(
                StashPerformer(
                    id = "perf-isolated-001",
                    name = unsavedActorName,
                    imageUrl = "https://example.com/perf.jpg"
                )
            )
        )

        viewModel.saveSceneWithEmbeddedStreams(
            scene = scene,
            streams = EmbeddedSceneStreams(
                urlHD = "https://example.com/video_hd.mp4"
            )
        )

        waitUntil {
            val links = db.linkDao().getAllLinks().first()
            links.any { it.stashDbId == "scene-isolated-001" }
        }

        val studiosAfterSave = db.studioDao().getAllStudios().first()
        val actorsAfterSave = db.actorDao().getAllActors().first()
        assertTrue(studiosAfterSave.none { it.name.equals(unsavedStudioName, ignoreCase = true) })
        assertTrue(actorsAfterSave.none { it.name.equals(unsavedActorName, ignoreCase = true) })

        val savedInCatalog = viewModel.savedCatalogScenes.value.firstOrNull { it.id == "scene-isolated-001" }
        assertNotNull(savedInCatalog)
        assertEquals(unsavedStudioName, savedInCatalog?.studioName)
        assertEquals(listOf(unsavedActorName), savedInCatalog?.femalePerformers?.map { it.name })
    }

    @Test
    fun deleteActorWithCascade_removesSingleActressFromBothRoomAndSaved_andKeepsDuo() = runBlocking {
        val viewModel = MainViewModel(app)
        waitUntil { viewModel.isInitialDataLoaded.value && !viewModel.isAppResourcesLoading.value }
        withContext(Dispatchers.IO) {
            db.clearAllTables()
        }

        val alice = ActorEntity(id = "actor-alice", stashDbId = "stash-alice", name = "Alice")
        val bella = ActorEntity(id = "actor-bella", stashDbId = "stash-bella", name = "Bella")
        db.actorDao().insertActors(listOf(alice, bella))

        val singleScene = StashScene(
            id = "scene-alice-only",
            title = "Alice Only",
            femalePerformers = listOf(StashPerformer(id = "stash-alice", name = "Alice"))
        )
        val duoScene = StashScene(
            id = "scene-alice-bella",
            title = "Alice And Bella",
            femalePerformers = listOf(
                StashPerformer(id = "stash-alice", name = "Alice"),
                StashPerformer(id = "stash-bella", name = "Bella")
            )
        )

        viewModel.saveSceneWithEmbeddedStreams(singleScene, EmbeddedSceneStreams(urlHD = "https://example.com/1.mp4"))
        viewModel.saveSceneWithEmbeddedStreams(duoScene, EmbeddedSceneStreams(urlHD = "https://example.com/2.mp4"))

        waitUntil {
            val links = db.linkDao().getAllLinks().first()
            links.any { it.stashDbId == "scene-alice-only" } && links.any { it.stashDbId == "scene-alice-bella" }
        }

        viewModel.deleteActorWithCascade(alice.id)

        waitUntil {
            val actors = db.actorDao().getAllActors().first()
            val links = db.linkDao().getAllLinks().first()
            actors.none { it.id == alice.id } && links.none { it.stashDbId == "scene-alice-only" }
        }

        val remainingLinks = db.linkDao().getAllLinks().first()
        assertTrue(remainingLinks.none { it.stashDbId == "scene-alice-only" })
        val duoLink = remainingLinks.firstOrNull { it.stashDbId == "scene-alice-bella" }
        assertNotNull(duoLink)
        assertEquals(listOf(bella.id), duoLink?.actorIds)

        val remainingSaved = viewModel.savedCatalogScenes.value
        assertTrue(remainingSaved.none { it.id == "scene-alice-only" })
        assertTrue(remainingSaved.any { it.id == "scene-alice-bella" })
    }

    @Test
    fun deleteStudioWithCascade_syncsDeletionToBothRoomAndSaved() = runBlocking {
        val viewModel = MainViewModel(app)
        waitUntil { viewModel.isInitialDataLoaded.value && !viewModel.isAppResourcesLoading.value }
        withContext(Dispatchers.IO) {
            db.clearAllTables()
        }

        val studio = StudioEntity(id = "studio-alpha", stashDbId = "stash-alpha", name = "AlphaStudio")
        db.studioDao().insertStudio(studio)

        val studioScene = StashScene(
            id = "scene-alpha-1",
            title = "Alpha Scene",
            studioId = "stash-alpha",
            studioName = "AlphaStudio"
        )
        viewModel.saveSceneWithEmbeddedStreams(studioScene, EmbeddedSceneStreams(urlHD = "https://example.com/a.mp4"))

        waitUntil {
            val links = db.linkDao().getAllLinks().first()
            links.any { it.stashDbId == "scene-alpha-1" } && viewModel.savedCatalogScenes.value.any { it.id == "scene-alpha-1" }
        }

        viewModel.deleteStudioWithCascade(studio.id)

        waitUntil {
            val studios = db.studioDao().getAllStudios().first()
            val links = db.linkDao().getAllLinks().first()
            studios.none { it.id == studio.id } && links.none { it.stashDbId == "scene-alpha-1" }
        }

        assertTrue(viewModel.savedCatalogScenes.value.none { it.id == "scene-alpha-1" })
    }

    @Test
    fun detectJavSearchCode_recognizesAllFormatsAndNormalizesCorrectly() {
        val standard = com.example.network.StashDbApiService.detectJavSearchCode("SONE-123")
        assertNotNull(standard)
        assertEquals("SONE-123", standard?.canonicalCode)

        val unhyphenated = com.example.network.StashDbApiService.detectJavSearchCode("sone123")
        assertNotNull(unhyphenated)
        assertEquals("SONE-123", unhyphenated?.canonicalCode)

        val dmmCidWithZeros = com.example.network.StashDbApiService.detectJavSearchCode("sone00123")
        assertNotNull(dmmCidWithZeros)
        assertEquals("SONE-123", dmmCidWithZeros?.canonicalCode)
        assertTrue(dmmCidWithZeros!!.candidateCodes.contains("SONE-00123"))

        val prestigeLabel = com.example.network.StashDbApiService.detectJavSearchCode("118abp00123")
        assertNotNull(prestigeLabel)
        assertEquals("ABP-123", prestigeLabel?.canonicalCode)
        assertTrue(prestigeLabel!!.candidateCodes.contains("118ABP-123"))

        val amateurSeries = com.example.network.StashDbApiService.detectJavSearchCode("259luxu1234")
        assertNotNull(amateurSeries)
        assertEquals("259LUXU-1234", amateurSeries?.canonicalCode)

        val fc2 = com.example.network.StashDbApiService.detectJavSearchCode("fc2 ppv 1234567")
        assertNotNull(fc2)
        assertEquals("FC2-PPV-1234567", fc2?.canonicalCode)

        val carib = com.example.network.StashDbApiService.detectJavSearchCode("050124_001")
        assertNotNull(carib)
        assertEquals("050124-001", carib?.canonicalCode)

        val pastedFilename = com.example.network.StashDbApiService.detectJavSearchCode("hhd800.com@IPZZ-045-C.mp4")
        assertNotNull(pastedFilename)
        assertEquals("IPZZ-045", pastedFilename?.canonicalCode)

        val pastedTitle = com.example.network.StashDbApiService.detectJavSearchCode("[START-102] Special Release Title")
        assertNotNull(pastedTitle)
        assertEquals("START-102", pastedTitle?.canonicalCode)

        // Ensure general performer/title queries are not misclassified as JAV codes
        assertNull(com.example.network.StashDbApiService.detectJavSearchCode("Remu Suzumori"))
        assertNull(com.example.network.StashDbApiService.detectJavSearchCode("Part 1"))
        assertNull(com.example.network.StashDbApiService.detectJavSearchCode("Scene 2"))
        assertNull(com.example.network.StashDbApiService.detectJavSearchCode("Room 101"))
        assertNull(com.example.network.StashDbApiService.detectJavSearchCode("1080p"))
    }

    @Test
    fun rankScenesByJavCodeMatch_placesExactCodeMatchFirst() {
        val spec = com.example.network.StashDbApiService.detectJavSearchCode("sone00123")!!
        val compilationScene = StashScene(
            id = "comp-1",
            title = "Best of 2026 featuring SONE-123",
            code = "OFJE-999"
        )
        val exactScene = StashScene(
            id = "exact-1",
            title = "SONE-123",
            code = "SONE-123"
        )

        val ranked = com.example.network.StashDbApiService.rankScenesByJavCodeMatch(
            listOf(compilationScene, exactScene),
            spec
        )
        assertEquals("exact-1", ranked.first().id)
    }

    @Test
    fun supabaseProfileSession_persistsAcrossAppExitAndViewModelRecreation() {
        app.getSharedPreferences("supabase_sync_prefs", Context.MODE_PRIVATE).edit()
            .putString("sb_access_token", "test-jwt-access-token")
            .putString("sb_refresh_token", "test-jwt-refresh-token")
            .putString("sb_user_id", "user-uuid-1234")
            .putString("sb_email", "user@example.com")
            .putString("sb_username", "VaultMaster")
            .putString("sb_avatar_url", "https://example.com/avatar.png")
            .commit()

        val restartedViewModel = MainViewModel(app)
        val syncState = restartedViewModel.supabaseSyncState.value

        assertTrue("Expected user to remain authenticated after app restart", syncState.isAuthenticated)
        assertEquals("user-uuid-1234", syncState.userId)
        assertEquals("user@example.com", syncState.email)
        assertEquals("VaultMaster", syncState.username)
        assertEquals("https://example.com/avatar.png", syncState.avatarUrl)
    }

    private suspend fun waitUntil(timeoutMs: Long = 8000L, condition: suspend () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            ShadowLooper.idleMainLooper()
            if (condition()) return
            kotlinx.coroutines.delay(50L)
        }
        ShadowLooper.idleMainLooper()
        assertTrue("Timed out waiting for condition", condition())
    }
}
