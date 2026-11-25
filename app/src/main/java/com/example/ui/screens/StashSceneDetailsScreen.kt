package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.R
import com.example.data.local.entity.normalizeStudioConfigKey
import com.example.data.local.entity.parseStudioLogoConfigs
import com.example.network.StashPerformer
import com.example.network.StashScene
import com.example.ui.EmbeddedSceneStreams
import com.example.ui.MainViewModel
import com.example.ui.ScreenState
import com.example.ui.components.AppTophead
import com.example.ui.components.NavIconType
import com.example.ui.components.PasteTrailingIcon
import com.example.ui.components.PhotosetEditorialCard
import com.example.ui.components.PhotosetMoreGalleryCard
import com.example.ui.components.SceneCoverTrailerOverlay
import com.example.ui.components.SceneInputField
import com.example.ui.components.StudioLogoBackgroundDialog
import com.example.ui.components.VaultDialogShape
import com.example.ui.components.adaptiveSkeleton
import com.example.ui.components.applyActorZoomAndPan
import com.example.ui.components.isAppLightTheme
import com.example.ui.components.rememberPhotosetShimmerBrush
import com.example.ui.components.rememberResolvedStudioCircleBackground
import com.example.ui.components.vaultTopGlow
import com.example.ui.theme.LocalAccentColor
import com.example.ui.theme.LocalBetaTestPrivacy
import com.example.ui.theme.LocalVaultPalette
import com.example.ui.theme.icons.AppIconRole
import com.example.ui.theme.icons.appIcon
import com.example.ui.theme.privacyImageBlur
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * Clean, high-polish StashDB Scene Details screen matching the exact design language
 * and structure from the user request and screenshot.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun StashSceneDetailsScreen(
    viewModel: MainViewModel,
    scene: StashScene,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val palette = LocalVaultPalette.current
    val accent = LocalAccentColor.current
    val isBetaTest = LocalBetaTestPrivacy.current

    BackHandler(onBack = onBack)

    var currentScene by remember(scene) { mutableStateOf(scene) }
    val currentSettings by viewModel.settings.collectAsStateWithLifecycle()
    val allLinks by viewModel.allLinks.collectAsStateWithLifecycle()
    val savedCatalogScenes by viewModel.savedCatalogScenes.collectAsStateWithLifecycle()
    val sessionSceneStreams by viewModel.sessionSceneStreams.collectAsStateWithLifecycle()
    val allActors by viewModel.allActors.collectAsStateWithLifecycle()
    val allStudios by viewModel.allStudios.collectAsStateWithLifecycle()
    val savingSceneIds by viewModel.savingHomeSceneIds.collectAsStateWithLifecycle()
    val downloadsBySceneId by viewModel.downloadsBySceneId.collectAsStateWithLifecycle()
    val sceneDownload = downloadsBySceneId[currentScene.id]
    var showDownloadQualitySheet by remember { mutableStateOf(false) }
    var showCompletedDownloadSheet by remember { mutableStateOf(false) }
    val isSaving = savingSceneIds.contains(currentScene.id)

    val studioLogoConfigs = remember(currentSettings.studioLogoConfigsJson) {
        parseStudioLogoConfigs(currentSettings.studioLogoConfigsJson)
    }
    var bgEditTarget by remember { mutableStateOf<SceneStudioBgEditTarget?>(null) }
    val resolveManualStudioBgHex: (String) -> String? = remember(studioLogoConfigs, allStudios) {
        { targetName ->
            val normKey = normalizeStudioConfigKey(targetName)
            studioLogoConfigs[normKey]?.circleBgColorHex?.trim()?.takeIf { it.isNotEmpty() }
                ?: allStudios.firstOrNull { normalizeStudioConfigKey(it.name) == normKey }
                    ?.logoBgColor?.trim()?.takeIf { it.isNotEmpty() }
        }
    }

    val manualLinkForScene = remember(allLinks, currentScene.id, scene.id) {
        val idsToCheck = setOf(currentScene.id.trim().lowercase(), scene.id.trim().lowercase()).filter { it.isNotEmpty() }
        allLinks.firstOrNull { link ->
            link.stashDbId.isNullOrBlank() && link.id.trim().lowercase() in idsToCheck
        }
    }

    LaunchedEffect(savedCatalogScenes, manualLinkForScene) {
        if (manualLinkForScene != null) {
            val updated = savedCatalogScenes.firstOrNull {
                it.id.trim().equals(manualLinkForScene.id.trim(), ignoreCase = true)
            }
            if (updated != null && updated != currentScene) {
                currentScene = updated
            }
        }
    }

    val isPornhubScene = remember(
        currentScene.id,
        currentScene.studioId,
        currentScene.studioName,
        currentScene.studioUrl,
        currentScene.sceneUrls
    ) {
        com.example.network.StudioTrailerExtractor.isPornhubScene(currentScene)
    }
    val isXhamsterScene = remember(
        currentScene.id,
        currentScene.studioId,
        currentScene.studioName,
        currentScene.studioUrl,
        currentScene.sceneUrls
    ) {
        com.example.network.isXhamsterCatalogScene(currentScene)
    }
    val isCatalogueNativeAvatarScene = isPornhubScene || isXhamsterScene

    // Background photoset extraction running in parallel (JavTrailers/DMM for JAV scenes, ViperGirls for Western scenes; disabled for Pornhub/xHamster)
    var photosetResult by remember(scene.id, isCatalogueNativeAvatarScene) {
        mutableStateOf(
            if (isCatalogueNativeAvatarScene) null else com.example.network.Vipercrape.getCachedPhotosetForScene(currentScene)
        )
    }

    LaunchedEffect(scene.id) {
        viewModel.markSceneNotificationsAsRead(scene.id)
        if (isCatalogueNativeAvatarScene) {
            photosetResult = null
            return@LaunchedEffect
        }
        kotlinx.coroutines.delay(220L)
        val isJavStash = currentScene.isJavStash
        val key = if (isJavStash) {
            currentSettings.javstashApiKey.ifBlank { com.example.data.TestDefaults.JAVSTASH_KEY }
        } else {
            currentSettings.stashDbApiKey.ifBlank { com.example.data.TestDefaults.STASHDB_KEY }
        }
        val isSexMexScene = !isJavStash && (
            currentScene.studioId.equals("sexmex", ignoreCase = true) ||
                currentScene.studioName.equals("SexMex", ignoreCase = true) ||
                currentScene.id.contains("sexmex", ignoreCase = true)
            )

        if (isSexMexScene) {
            val initialSnapshot = currentScene
            val initialHasInfo = initialSnapshot.femalePerformers.isNotEmpty() ||
                initialSnapshot.allPerformers.isNotEmpty() ||
                initialSnapshot.title.isNotBlank()
            val initialPhotosetDeferred = if (photosetResult == null && initialHasInfo) {
                async {
                    com.example.network.Vipercrape.extractPhotosetForScene(initialSnapshot)?.also { extracted ->
                        if (extracted.items.isNotEmpty()) {
                            photosetResult = extracted
                        }
                    }
                }
            } else {
                null
            }

            currentScene = com.example.network.StashDbApiService.enrichScenePerformersFromStashDb(currentScene, key)
            initialPhotosetDeferred?.await()
            val needsRetry = photosetResult == null &&
                (initialPhotosetDeferred == null || hasNewPhotosetSearchInputs(initialSnapshot, currentScene))
            if (needsRetry) {
                val extracted = com.example.network.Vipercrape.extractPhotosetForScene(currentScene)
                if (extracted != null && extracted.items.isNotEmpty()) {
                    photosetResult = extracted
                }
            }
        } else {
            val initialSnapshot = currentScene
            val initialIsJav = com.example.network.StashDbApiService.isJavScene(initialSnapshot)
            val initialHasJavInputs = initialIsJav && (
                !com.example.network.StashDbApiService.extractStrictJavCode(initialSnapshot).isNullOrBlank() ||
                    com.example.network.Vipercrape.extractJavContentIds(initialSnapshot).isNotEmpty() ||
                    (initialSnapshot.isJavStash && !com.example.network.StashDbApiService.extractJavCode(initialSnapshot.code, initialSnapshot.title).isNullOrBlank())
                )
            val initialHasWesternInputs = !initialIsJav && (
                initialSnapshot.femalePerformers.isNotEmpty() ||
                    initialSnapshot.allPerformers.isNotEmpty() ||
                    initialSnapshot.title.isNotBlank()
                )
            val initialPhotosetDeferred = if (photosetResult == null && (initialHasJavInputs || initialHasWesternInputs)) {
                async {
                    com.example.network.Vipercrape.extractPhotosetForScene(initialSnapshot)?.also { extracted ->
                        if (extracted.items.isNotEmpty()) {
                            photosetResult = extracted
                        }
                    }
                }
            } else {
                null
            }

            if (manualLinkForScene == null && (
                    currentScene.studioUrl.isNullOrBlank() ||
                        currentScene.director.isNullOrBlank() ||
                        currentScene.details.isNullOrBlank() ||
                        currentScene.parentStudioName.isNullOrBlank() ||
                        currentScene.code.isNullOrBlank()
                    )
            ) {
                val res = com.example.network.StashDbApiService.fetchSceneById(
                    id = scene.id,
                    apiKey = key,
                    isJavStash = isJavStash,
                    blockMalePerformers = currentSettings.blockMalePerformers
                )
                val full = res.getOrNull()
                if (full != null) {
                    currentScene = full
                }
            }

            initialPhotosetDeferred?.await()
            val needsRetry = photosetResult == null &&
                (initialPhotosetDeferred == null || hasNewPhotosetSearchInputs(initialSnapshot, currentScene))
            if (needsRetry) {
                val extracted = com.example.network.Vipercrape.extractPhotosetForScene(currentScene)
                if (extracted != null && extracted.items.isNotEmpty()) {
                    photosetResult = extracted
                }
            }
        }
    }

    LaunchedEffect(currentScene) {
        viewModel.updateResolvedSceneMetadata(currentScene)
    }

    val activeVideo by viewModel.activeVideo.collectAsStateWithLifecycle()
    val activeInlineVideo by viewModel.activeInlineVideo.collectAsStateWithLifecycle()
    val resolvingCardId by viewModel.resolvingCardId.collectAsStateWithLifecycle()
    val resolvingStatus by viewModel.resolvingVideoStatus.collectAsStateWithLifecycle()
    val videoResolutionError by viewModel.videoResolutionError.collectAsStateWithLifecycle()

    val detailsCardId = remember(currentScene.id) { "stash_scene_details_${currentScene.id}" }
    val inlinePlayback = if (activeInlineVideo?.cardId == detailsCardId) activeInlineVideo else null
    val isResolvingThisCard = resolvingCardId == detailsCardId
    val isAnyVideoActive = inlinePlayback != null ||
        activeVideo != null ||
        activeInlineVideo != null ||
        isResolvingThisCard ||
        resolvingStatus != null ||
        videoResolutionError != null

    val isSaved = remember(savedCatalogScenes, allLinks, currentScene, scene) {
        com.example.data.util.SceneSavePolicy.isSceneSaved(currentScene, savedCatalogScenes, allLinks) ||
            com.example.data.util.SceneSavePolicy.isSceneSaved(scene, savedCatalogScenes, allLinks)
    }

    val embeddedStreams = remember(currentScene, allLinks, sessionSceneStreams) {
        viewModel.getEmbeddedStreamsForScene(currentScene, allLinks, sessionSceneStreams)
    }

    var showStreamLinksSheet by remember { mutableStateOf(false) }
    var showStreamSaveModeDialog by remember { mutableStateOf(false) }
    var draftMagnetHD by remember(currentScene.id) { mutableStateOf(embeddedStreams.magnetHD) }
    var draftMagnet4K by remember(currentScene.id) { mutableStateOf(embeddedStreams.magnet4K) }
    var draftUrlHD by remember(currentScene.id) { mutableStateOf(embeddedStreams.urlHD) }
    var draftUrl4K by remember(currentScene.id) { mutableStateOf(embeddedStreams.url4K) }
    var draftMagnetVR by remember(currentScene.id) { mutableStateOf(embeddedStreams.magnetVR) }
    var draftUrlVR by remember(currentScene.id) { mutableStateOf(embeddedStreams.urlVR) }
    var directPreviewPhotoIndex by remember(currentScene.id) { mutableStateOf<Int?>(null) }

    LaunchedEffect(showStreamLinksSheet, embeddedStreams) {
        if (showStreamLinksSheet) {
            draftMagnetHD = embeddedStreams.magnetHD
            draftMagnet4K = embeddedStreams.magnet4K
            draftUrlHD = embeddedStreams.urlHD
            draftUrl4K = embeddedStreams.url4K
            draftMagnetVR = embeddedStreams.magnetVR
            draftUrlVR = embeddedStreams.urlVR
        }
    }

    if (showStreamLinksSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showStreamLinksSheet = false },
            sheetState = sheetState,
            containerColor = palette.surface,
            contentColor = palette.textPrimary,
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
            modifier = Modifier.testTag("scene_details_stream_bottom_sheet")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text(
                    text = "Stream Links",
                    color = palette.textPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Embed custom magnet or stream URLs when no automatic magnet is found.",
                    color = palette.textSecondary,
                    fontSize = 12.5.sp,
                    lineHeight = 17.sp
                )

                // Row 1: HD Magnet & 4K Magnet (matching Add Scene design)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    SceneInputField(
                        value = draftMagnetHD,
                        onValueChange = { draftMagnetHD = it },
                        placeholder = "HD Magnet",
                        trailingIcon = {
                            PasteTrailingIcon(onPaste = { draftMagnetHD = it })
                        },
                        modifier = Modifier.weight(1f),
                        testTag = "scene_details_hd_magnet_input"
                    )
                    SceneInputField(
                        value = draftMagnet4K,
                        onValueChange = { draftMagnet4K = it },
                        placeholder = "4K Magnet",
                        trailingIcon = {
                            PasteTrailingIcon(onPaste = { draftMagnet4K = it })
                        },
                        modifier = Modifier.weight(1f),
                        testTag = "scene_details_4k_magnet_input"
                    )
                }

                // Row 2: HD URL & 4K URL (matching Add Scene design)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    SceneInputField(
                        value = draftUrlHD,
                        onValueChange = { draftUrlHD = it },
                        placeholder = "HD URL",
                        trailingIcon = {
                            PasteTrailingIcon(onPaste = { draftUrlHD = it })
                        },
                        modifier = Modifier.weight(1f),
                        testTag = "scene_details_hd_url_input"
                    )
                    SceneInputField(
                        value = draftUrl4K,
                        onValueChange = { draftUrl4K = it },
                        placeholder = "4K URL",
                        trailingIcon = {
                            PasteTrailingIcon(onPaste = { draftUrl4K = it })
                        },
                        modifier = Modifier.weight(1f),
                        testTag = "scene_details_4k_url_input"
                    )
                }

                // Row 3: VR Magnet & VR URL (matching Add Scene design)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    SceneInputField(
                        value = draftMagnetVR,
                        onValueChange = { draftMagnetVR = it },
                        placeholder = "VR Magnet",
                        trailingIcon = {
                            PasteTrailingIcon(onPaste = { draftMagnetVR = it })
                        },
                        modifier = Modifier.weight(1f),
                        testTag = "scene_details_vr_magnet_input"
                    )
                    SceneInputField(
                        value = draftUrlVR,
                        onValueChange = { draftUrlVR = it },
                        placeholder = "VR URL",
                        trailingIcon = {
                            PasteTrailingIcon(onPaste = { draftUrlVR = it })
                        },
                        modifier = Modifier.weight(1f),
                        testTag = "scene_details_vr_url_input"
                    )
                }

                Spacer(modifier = Modifier.height(6.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        onClick = { showStreamLinksSheet = false },
                        shape = CircleShape,
                        border = androidx.compose.foundation.BorderStroke(1.dp, palette.border),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = palette.textSecondary),
                        modifier = Modifier
                            .weight(1f)
                            .height(46.dp)
                            .testTag("scene_details_stream_sheet_cancel")
                    ) {
                        Text("Cancel", fontWeight = FontWeight.SemiBold)
                    }

                    Button(
                        onClick = {
                            showStreamSaveModeDialog = true
                        },
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = accent,
                            contentColor = Color.White
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .height(46.dp)
                            .testTag("scene_details_stream_sheet_save")
                    ) {
                        Text("Save Links", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }

    if (showStreamSaveModeDialog) {
        val pendingStreams = EmbeddedSceneStreams(
            magnetHD = draftMagnetHD.trim(),
            magnet4K = draftMagnet4K.trim(),
            urlHD = draftUrlHD.trim(),
            url4K = draftUrl4K.trim(),
            magnetVR = draftMagnetVR.trim(),
            urlVR = draftUrlVR.trim()
        )
        AlertDialog(
            onDismissRequest = { showStreamSaveModeDialog = false },
            shape = VaultDialogShape,
            containerColor = palette.surface,
            title = {
                Text(
                    text = "Save Stream Links",
                    color = palette.textPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = "Would you like to also save this scene to Saved, or attach these links for watching only?",
                    color = palette.textSecondary,
                    fontSize = 13.5.sp,
                    lineHeight = 19.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.saveSceneWithEmbeddedStreams(currentScene, pendingStreams)
                        showStreamSaveModeDialog = false
                        showStreamLinksSheet = false
                        Toast.makeText(
                            context,
                            "Scene & stream links saved to Saved",
                            Toast.LENGTH_SHORT
                        ).show()
                    },
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = accent,
                        contentColor = Color.White
                    ),
                    modifier = Modifier.testTag("stream_dialog_save_scene_and_links")
                ) {
                    Text("Save Scene & Links", fontWeight = FontWeight.Bold, fontSize = 12.5.sp)
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = {
                        viewModel.attachStreamsForWatchOnly(currentScene, pendingStreams)
                        showStreamSaveModeDialog = false
                        showStreamLinksSheet = false
                        Toast.makeText(
                            context,
                            "Stream links attached for watching only",
                            Toast.LENGTH_SHORT
                        ).show()
                    },
                    shape = CircleShape,
                    border = androidx.compose.foundation.BorderStroke(1.dp, accent.copy(alpha = 0.65f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = accent),
                    modifier = Modifier.testTag("stream_dialog_watch_only")
                ) {
                    Text("Watch Only", fontWeight = FontWeight.Bold, fontSize = 12.5.sp)
                }
            }
        )
    }

    if (showDownloadQualitySheet) {
        ModalBottomSheet(
            onDismissRequest = { showDownloadQualitySheet = false },
            containerColor = palette.dialogBg,
            contentColor = palette.textPrimary,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Select Download Quality",
                    color = palette.textPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Added to the sequential queue — Debrid links are extracted only when this download starts.",
                    color = palette.textSecondary,
                    fontSize = 12.5.sp,
                    lineHeight = 17.sp
                )
                Spacer(modifier = Modifier.height(4.dp))
                listOf("1080p" to "Full HD (1080p)", "4K" to "Ultra HD (4K)").forEach { (key, label) ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(palette.cardBg)
                            .border(1.dp, palette.border, RoundedCornerShape(14.dp))
                            .clickable {
                                showDownloadQualitySheet = false
                                viewModel.enqueueSceneDownload(currentScene, preferredQuality = key) { outcome ->
                                    val msg = when (outcome) {
                                        MainViewModel.EnqueueDownloadOutcome.QUEUED -> "Queued $label download"
                                        MainViewModel.EnqueueDownloadOutcome.REQUEUED -> "Resumed $label download"
                                        MainViewModel.EnqueueDownloadOutcome.ALREADY_IN_QUEUE -> "Already in Downloads queue"
                                        MainViewModel.EnqueueDownloadOutcome.ALREADY_COMPLETED -> "Already downloaded offline"
                                    }
                                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                }
                            }
                            .defaultMinSize(minHeight = 52.dp)
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = label,
                            color = palette.textPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Icon(
                            imageVector = appIcon(AppIconRole.DOWNLOAD),
                            contentDescription = label,
                            tint = accent,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
    }

    if (showCompletedDownloadSheet && sceneDownload != null) {
        ModalBottomSheet(
            onDismissRequest = { showCompletedDownloadSheet = false },
            containerColor = palette.dialogBg,
            contentColor = palette.textPrimary,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 22.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Offline Download Ready",
                    color = palette.textPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(accent.copy(alpha = 0.14f))
                        .clickable {
                            showCompletedDownloadSheet = false
                            viewModel.playDownloadedScene(sceneDownload) {
                                Toast.makeText(context, "Offline file not found. Re-queueing download...", Toast.LENGTH_SHORT).show()
                                viewModel.retryDownload(sceneDownload.id)
                            }
                        }
                        .defaultMinSize(minHeight = 52.dp)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Icon(
                        imageVector = appIcon(AppIconRole.PLAY, isActive = true),
                        contentDescription = "Play Offline",
                        tint = accent,
                        modifier = Modifier.size(22.dp)
                    )
                    Text(
                        text = "Play Offline (${com.example.downloads.DownloadStorage.formatBytes(sceneDownload.totalBytes)})",
                        color = accent,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .clickable {
                            showCompletedDownloadSheet = false
                            viewModel.navigateTo(ScreenState.Downloads)
                        }
                        .defaultMinSize(minHeight = 50.dp)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Icon(
                        imageVector = appIcon(AppIconRole.DOWNLOAD),
                        contentDescription = "Open Downloads",
                        tint = palette.textPrimary,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = "Open Downloads",
                        color = palette.textPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }
    }

    var isStoryExpanded by remember { mutableStateOf(false) }

    val isCurrentSceneSexMex = remember(
        currentScene.id,
        currentScene.isJavStash,
        currentScene.studioId,
        currentScene.studioName
    ) {
        !currentScene.isJavStash && (
            currentScene.studioId.equals("sexmex", ignoreCase = true) ||
                currentScene.studioName.equals("SexMex", ignoreCase = true) ||
                currentScene.id.contains("sexmex", ignoreCase = true)
            )
    }
    var selectedSexMexPerformerForBrowse by remember {
        mutableStateOf<SexMexPerformerBrowseTarget?>(null)
    }

    // Filtered performer list respecting currentSettings.blockMalePerformers, remove empty names
    val allPerformers = remember(currentScene, currentSettings.blockMalePerformers) {
        val list = if (currentScene.allPerformers.isNotEmpty()) {
            currentScene.allPerformers
        } else {
            currentScene.femalePerformers
        }
        list
            .filter { it.name.trim().isNotEmpty() }
            .filter { com.example.network.StashDbApiService.isPerformerAllowed(it, currentSettings.blockMalePerformers) }
            .distinctBy { it.id.ifBlank { it.name.lowercase() } }
    }

    val formattedDuration = remember(currentScene.durationSeconds) {
        formatDurationSeconds(currentScene.durationSeconds)
    }

    Box(modifier = modifier.fillMaxSize()) {
    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = palette.bg,
        topBar = {
            AppTophead(
                title = "Scene Details",
                navIconType = NavIconType.BACK,
                onNavClick = onBack,
                showBorder = false,
                actions = {
                    // If this scene was created via Add Scene, provide a direct Edit button
                    if (manualLinkForScene != null) {
                        IconButton(
                            onClick = {
                                viewModel.navigateTo(ScreenState.AddEditLink(linkId = manualLinkForScene.id))
                            },
                            modifier = Modifier.testTag("scene_details_edit_manual_button")
                        ) {
                            Icon(
                                imageVector = appIcon(AppIconRole.EDIT),
                                contentDescription = "Edit Scene",
                                tint = palette.textPrimary
                            )
                        }
                    }

                    // Add / Embed Stream Links (+) button in top bar
                    IconButton(
                        onClick = {
                            showStreamLinksSheet = true
                        },
                        modifier = Modifier.testTag("scene_details_add_streams_button")
                    ) {
                        Icon(
                            imageVector = appIcon(AppIconRole.EDIT, isActive = embeddedStreams.hasAnyStream),
                            contentDescription = "Add Stream Links",
                            tint = palette.textPrimary
                        )
                    }

                    // Download button in Scene Details top head
                    val isDownloadActive = sceneDownload != null &&
                        com.example.data.local.entity.DownloadStatus.isPendingOrActive(sceneDownload.status)
                    val isDownloadCompleted = sceneDownload?.status == com.example.data.local.entity.DownloadStatus.COMPLETED
                    val hasBothEmbeddedQualities =
                        (embeddedStreams.urlHD.isNotBlank() || embeddedStreams.magnetHD.isNotBlank()) &&
                            (embeddedStreams.url4K.isNotBlank() || embeddedStreams.magnet4K.isNotBlank())

                    IconButton(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            when {
                                isDownloadCompleted -> {
                                    showCompletedDownloadSheet = true
                                }
                                isDownloadActive -> {
                                    viewModel.navigateTo(ScreenState.Downloads)
                                }
                                hasBothEmbeddedQualities -> {
                                    showDownloadQualitySheet = true
                                }
                                else -> {
                                    viewModel.enqueueSceneDownload(currentScene) { outcome ->
                                        val msg = when (outcome) {
                                            MainViewModel.EnqueueDownloadOutcome.QUEUED -> "Added to Downloads queue"
                                            MainViewModel.EnqueueDownloadOutcome.REQUEUED -> "Resumed in Downloads queue"
                                            MainViewModel.EnqueueDownloadOutcome.ALREADY_IN_QUEUE -> "Already in Downloads queue"
                                            MainViewModel.EnqueueDownloadOutcome.ALREADY_COMPLETED -> "Already downloaded offline"
                                        }
                                        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                    }
                                }
                            }
                        },
                        modifier = Modifier.testTag("scene_details_download_top_button")
                    ) {
                        Box(
                            modifier = Modifier.size(32.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            if (sceneDownload?.status == com.example.data.local.entity.DownloadStatus.DOWNLOADING) {
                                val frac = (sceneDownload.progressPercent / 100f).coerceIn(0f, 1f)
                                CircularProgressIndicator(
                                    progress = { frac },
                                    modifier = Modifier.size(28.dp),
                                    color = accent,
                                    trackColor = palette.border,
                                    strokeWidth = 2.4.dp
                                )
                                Text(
                                    text = "${sceneDownload.progressPercent}",
                                    color = accent,
                                    fontSize = 8.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1
                                )
                            } else if (isDownloadActive) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(26.dp),
                                    color = accent,
                                    trackColor = palette.border,
                                    strokeWidth = 2.dp
                                )
                                Icon(
                                    imageVector = appIcon(AppIconRole.DOWNLOAD, isActive = true),
                                    contentDescription = "Download Queued",
                                    tint = accent,
                                    modifier = Modifier.size(14.dp)
                                )
                            } else {
                                Icon(
                                    imageVector = if (isDownloadCompleted) {
                                        appIcon(AppIconRole.CHECK_CIRCLE, isActive = true)
                                    } else {
                                        appIcon(AppIconRole.DOWNLOAD)
                                    },
                                    contentDescription = if (isDownloadCompleted) "Downloaded Offline" else "Download Scene",
                                    tint = if (isDownloadCompleted) accent else palette.textPrimary,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                    }

                    // Quick Save / Bookmark button in top bar
                    IconButton(
                        onClick = {
                            viewModel.quickSaveHomeCatalogScene(currentScene)
                        },
                        modifier = Modifier.testTag("scene_details_save_top_button")
                    ) {
                        Icon(
                            imageVector = appIcon(AppIconRole.BOOKMARK, isActive = isSaved),
                            contentDescription = if (isSaved) "Saved" else "Save to Vault",
                            tint = palette.textPrimary
                        )
                    }
                }
            )
        }
    ) { paddingValues ->
        val sceneDetailsScrollState = com.example.ui.components.rememberRestorableScrollState(
            scrollKey = "scene_details_${currentScene.id}",
            viewModel = viewModel
        )
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .verticalScroll(sceneDetailsScrollState)
                .testTag("stash_scene_details_container")
        ) {
            // Capture trailer in the background upon entering the page, but do NOT play until user gestures on the cover
            var isTrailerActivated by remember(currentScene.id) { mutableStateOf(false) }
            var isTrailerShowing by remember(currentScene.id) { mutableStateOf(false) }

            // Synchronously & reactively prevent trailer from playing or appearing whenever a video is resolving or playing
            if (isAnyVideoActive) {
                if (isTrailerActivated) isTrailerActivated = false
                if (isTrailerShowing) isTrailerShowing = false
            }
            LaunchedEffect(isAnyVideoActive) {
                if (isAnyVideoActive) {
                    isTrailerActivated = false
                    isTrailerShowing = false
                }
            }

            // 1. Video / Cover container - Full width edge-to-edge (16:9 for StashDB; 545:366 for JAVStash covers, shrinking smoothly to 16:9 on video/trailer playback and expanding back smoothly on cancel)
            val targetHeroAspectRatio = if (currentScene.isJavStash && !isAnyVideoActive && !isTrailerShowing) {
                com.example.network.StashDbApiService.JAVSTASH_COVER_ASPECT_RATIO
            } else {
                16f / 9f
            }
            val heroAspectRatio by animateFloatAsState(
                targetValue = targetHeroAspectRatio,
                animationSpec = tween(
                    durationMillis = 360,
                    easing = CubicBezierEasing(0.22f, 1.0f, 0.36f, 1.0f)
                ),
                label = "scene_details_hero_aspect_ratio"
            )

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(heroAspectRatio)
                    .clipToBounds()
                    .background(palette.cardBg)
                    .pointerInput(currentScene.id, isAnyVideoActive, isTrailerActivated) {
                        if (isAnyVideoActive || isTrailerActivated) return@pointerInput
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            var totalDragX = 0f
                            var totalDragY = 0f
                            var isHorizontalGesture = false
                            var isVerticalGesture = false

                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break

                                if (!change.pressed) {
                                    break
                                }

                                val deltaX = change.position.x - change.previousPosition.x
                                val deltaY = change.position.y - change.previousPosition.y
                                totalDragX += deltaX
                                totalDragY += deltaY

                                if (!isHorizontalGesture && !isVerticalGesture) {
                                    val absX = kotlin.math.abs(totalDragX)
                                    val absY = kotlin.math.abs(totalDragY)
                                    // Dominant horizontal swipe gesture on cover -> activate trailer
                                    if (absX > 18f && absX > absY * 1.15f) {
                                        isHorizontalGesture = true
                                        change.consume()
                                        if (!isTrailerActivated) {
                                            isTrailerActivated = true
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        }
                                    } else if (absY > 20f && absY > absX) {
                                        isVerticalGesture = true
                                    }
                                } else if (isHorizontalGesture) {
                                    change.consume()
                                    if (!isTrailerActivated && kotlin.math.abs(totalDragX) > 18f) {
                                        isTrailerActivated = true
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    }
                                }
                            }
                        }
                    }
                    .testTag("scene_details_cover_box")
            ) {
                // Keep background trailer extractor alive on the screen, while strictly blocking trailer surface & audio during video playback
                SceneCoverTrailerOverlay(
                    scene = currentScene,
                    isActivated = isTrailerActivated && !isAnyVideoActive,
                    isMainVideoActive = isAnyVideoActive,
                    onActivateTrailer = {
                        if (!isAnyVideoActive) {
                            isTrailerActivated = true
                        }
                    },
                    onDeactivateTrailer = {
                        isTrailerActivated = false
                        isTrailerShowing = false
                    },
                    onTrailerShowingChanged = { showing ->
                        isTrailerShowing = showing && !isAnyVideoActive
                    }
                )

                if (!isAnyVideoActive) {
                    val primaryHeroUrl = currentScene.coverUrl?.trim().orEmpty()
                    val fallbackHeroUrl = currentScene.fallbackCoverUrl?.trim().orEmpty()
                    var useHeroFallback by remember(currentScene.id, primaryHeroUrl, fallbackHeroUrl) {
                        mutableStateOf(false)
                    }
                    val coverUrl = if (useHeroFallback && fallbackHeroUrl.isNotEmpty()) {
                        fallbackHeroUrl
                    } else {
                        primaryHeroUrl.ifEmpty { fallbackHeroUrl }
                    }
                    if (coverUrl.isNotEmpty()) {
                        val heroCoverRequest = remember(coverUrl, context, currentScene.isJavStash) {
                            ImageRequest.Builder(context)
                                .data(coverUrl)
                                .size(1280, if (currentScene.isJavStash) 860 else 720)
                                .precision(coil.size.Precision.INEXACT)
                                .allowHardware(true)
                                .memoryCacheKey("hero_$coverUrl")
                                .diskCacheKey(coverUrl)
                                .crossfade(true)
                                .build()
                        }
                        AsyncImage(
                            model = heroCoverRequest,
                            contentDescription = currentScene.title,
                            contentScale = ContentScale.Crop,
                            onError = {
                                if (!useHeroFallback && fallbackHeroUrl.isNotEmpty() && fallbackHeroUrl != coverUrl) {
                                    useHeroFallback = true
                                }
                            },
                            modifier = Modifier
                                .fillMaxSize()
                                .zIndex(0f)
                                .privacyImageBlur(isBetaTest)
                        )
                    }

                    // Studio Logo on Details Show (uses the same position, size scale, shadow strength & shadow color configured per studio)
                    val landscapeLogoState = LocalLandscapeLogoState.current
                    if (currentSettings.logoOnDetails) {
                        val rawStudioName = remember(currentScene.studioName, currentScene.parentStudioName, currentScene.studioId, currentScene.id) {
                            currentScene.studioName?.trim().orEmpty()
                                .ifEmpty { currentScene.parentStudioName?.trim().orEmpty() }
                                .ifEmpty {
                                    if (currentScene.studioId.equals("sexmex", ignoreCase = true) || currentScene.id.contains("sexmex", ignoreCase = true)) {
                                        "SexMex"
                                    } else {
                                        ""
                                    }
                                }
                        }
                        val studioKey = remember(rawStudioName) {
                            com.example.data.local.entity.normalizeStudioConfigKey(rawStudioName)
                        }
                        val parentKey = remember(currentScene.parentStudioName) {
                            com.example.data.local.entity.normalizeStudioConfigKey(currentScene.parentStudioName.orEmpty())
                        }
                        val isParentCustomized = remember(landscapeLogoState.configs, studioKey, parentKey) {
                            !landscapeLogoState.configs.containsKey(studioKey) &&
                                parentKey.isNotEmpty() &&
                                landscapeLogoState.configs.containsKey(parentKey)
                        }
                        val logoConfig = remember(landscapeLogoState.configs, studioKey, parentKey) {
                            landscapeLogoState.configs[studioKey]
                                ?: landscapeLogoState.configs[parentKey]
                                ?: com.example.data.local.entity.defaultStudioLogoConfigFor(studioKey)
                        }

                        if (logoConfig.enabled) {
                            val immediateLogoUrl = remember(
                                currentScene.studioLogo,
                                isPornhubScene,
                                isXhamsterScene,
                                landscapeLogoState.studioLogosByName,
                                studioKey,
                                parentKey,
                                rawStudioName,
                                isParentCustomized
                            ) {
                                val fallbackPlatformLogo = when {
                                    isPornhubScene || rawStudioName.equals("PornHub", ignoreCase = true) ->
                                        com.example.network.PornhubScraper.PORNHUB_LANDSCAPE_LOGO_URL
                                    isXhamsterScene || rawStudioName.equals("xHamster", ignoreCase = true) ->
                                        com.example.network.XhamsterCatalogScraper.XHAMSTER_LOGO_URL
                                    else -> null
                                }
                                if (isParentCustomized) {
                                    landscapeLogoState.studioLogosByName[parentKey]
                                        ?: com.example.network.StashDbApiService.getCachedStudioLogo(currentScene.parentStudioName.orEmpty())
                                        ?: currentScene.studioLogo?.trim()?.takeIf { it.isNotEmpty() }
                                        ?: landscapeLogoState.studioLogosByName[studioKey]
                                        ?: com.example.network.StashDbApiService.getCachedStudioLogo(rawStudioName)
                                        ?: fallbackPlatformLogo
                                } else {
                                    currentScene.studioLogo?.trim()?.takeIf { it.isNotEmpty() }
                                        ?: landscapeLogoState.studioLogosByName[studioKey]
                                        ?: landscapeLogoState.studioLogosByName[parentKey]
                                        ?: com.example.network.StashDbApiService.getCachedStudioLogo(rawStudioName)
                                        ?: fallbackPlatformLogo
                                }
                            }
                            var fetchedStudioLogoUrl by remember(rawStudioName, immediateLogoUrl) {
                                mutableStateOf<String?>(null)
                            }

                            LaunchedEffect(rawStudioName, isCatalogueNativeAvatarScene, immediateLogoUrl, isParentCustomized) {
                                if (!isCatalogueNativeAvatarScene &&
                                    !rawStudioName.equals("PornHub", ignoreCase = true) &&
                                    !rawStudioName.equals("xHamster", ignoreCase = true) &&
                                    immediateLogoUrl.isNullOrBlank() &&
                                    rawStudioName.isNotBlank()
                                ) {
                                    val lookupName = if (isParentCustomized && !currentScene.parentStudioName.isNullOrBlank()) {
                                        currentScene.parentStudioName!!
                                    } else {
                                        rawStudioName
                                    }
                                    val logoApiKey = if (currentScene.isJavStash) {
                                        currentSettings.javstashApiKey.ifBlank { com.example.data.TestDefaults.JAVSTASH_KEY }
                                    } else {
                                        landscapeLogoState.stashDbApiKey
                                    }
                                    fetchedStudioLogoUrl = com.example.network.StashDbApiService.resolveStudioLogoFromStashDb(
                                        studioName = lookupName,
                                        apiKey = logoApiKey,
                                        isJavStash = currentScene.isJavStash
                                    )
                                }
                            }

                            val effectiveLogoUrl = immediateLogoUrl ?: fetchedStudioLogoUrl
                            val fallbackRes = if (effectiveLogoUrl.isNullOrBlank() && rawStudioName.equals("SexMex", ignoreCase = true)) {
                                R.drawable.ic_sexmex
                            } else {
                                null
                            }

                            LandscapeCardStudioLogoBadge(
                                studioLogoUrl = effectiveLogoUrl,
                                fallbackDrawableRes = fallbackRes,
                                studioName = rawStudioName,
                                config = logoConfig,
                                alphaMultiplier = 1f,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .zIndex(2f)
                            )
                        }
                    }

                    // Play Button Overlay in center (hidden while the trailer is actively showing)
                    if (!isTrailerShowing) {
                        Box(
                            modifier = Modifier
                                .size(56.dp)
                                .zIndex(2f)
                                .clip(CircleShape)
                                .background(Color.Black.copy(alpha = 0.55f))
                                .border(1.5.dp, Color.White.copy(alpha = 0.35f), CircleShape)
                                .align(Alignment.Center)
                                .clickable(
                                    enabled = !isAnyVideoActive
                                ) {
                                    isTrailerActivated = false
                                    isTrailerShowing = false
                                    viewModel.playHomeCatalogScene(currentScene, cardId = detailsCardId)
                                }
                                .testTag("scene_details_play_button"),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = appIcon(AppIconRole.PLAY),
                                contentDescription = "Play Scene",
                                tint = Color.White,
                                modifier = Modifier
                                    .size(26.dp)
                                    .padding(start = 2.dp)
                            )
                        }
                    }
                }

                // Inline Video Player Layer (plays 1080p automatically right inside the top card)
                if (inlinePlayback != null) {
                    com.example.ui.components.InlineCardPlayer(
                        title = inlinePlayback.title,
                        qualities = inlinePlayback.qualities,
                        subtitles = inlinePlayback.subtitles,
                        defaultHeaders = inlinePlayback.headers,
                        initialPositionMs = inlinePlayback.initialPositionMs,
                        exoPlayer = viewModel.sharedPlayerManager.getPlayer(),
                        enableGestures = currentSettings.enableVideoPlayerGestures,
                        lockInlinePortrait = currentSettings.lockInlinePlayerPortrait,
                        onClose = { viewModel.closeInlineVideo(detailsCardId) },
                        onFullscreen = { posMs ->
                            viewModel.openFullscreenFromInline(detailsCardId, posMs, startInLandscape = true)
                        },
                        onFullscreenWithMode = { posMs, landscape ->
                            viewModel.openFullscreenFromInline(detailsCardId, posMs, startInLandscape = landscape)
                        },
                        onEnterPip = { posMs ->
                            viewModel.enterPipFromInline(detailsCardId, posMs)
                        },
                        modifier = Modifier
                            .fillMaxSize()
                            .zIndex(20f)
                    )
                }

                // Inline Resolution & Progress Overlay
                if (isResolvingThisCard && resolvingStatus != null) {
                    com.example.ui.components.InlineResolutionOverlay(
                        statusText = resolvingStatus,
                        onStopClick = { viewModel.cancelVideoResolution() },
                        modifier = Modifier.zIndex(20f),
                        stopButtonTestTag = "scene_details_stop_extraction_button"
                    )
                } else if (isResolvingThisCard && videoResolutionError != null) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .zIndex(20f)
                            .background(palette.surface)
                            .clickable(enabled = false) {},
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.padding(20.dp)
                        ) {
                            Text(
                                text = videoResolutionError!!,
                                color = palette.textPrimary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                textAlign = TextAlign.Center,
                                lineHeight = 16.sp,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis
                            )
                            Button(
                                onClick = { viewModel.dismissVideoError() },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = accent,
                                    contentColor = Color.White
                                ),
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp)
                            ) {
                                Text("OK", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }

            // Lower Content with 16dp horizontal padding
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp)
            ) {
                // 2. Scene Title (Studio Code only for JAVStash)
                val displayTitle = remember(currentScene.isJavStash, currentScene.code, currentScene.title) {
                    if (currentScene.isJavStash) {
                        com.example.network.StashDbApiService.extractJavCode(currentScene.code, currentScene.title)
                            ?.takeIf { it.isNotBlank() }
                            ?: currentScene.title.ifBlank { "Untitled Scene" }
                    } else {
                        currentScene.title.ifBlank { "Untitled Scene" }
                    }
                }
                Text(
                    text = displayTitle,
                    color = palette.textPrimary,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    lineHeight = 28.sp,
                    modifier = Modifier.testTag("scene_details_title")
                )

                // Date on the Left & Time (Duration) on the Right directly below Title
                val dateText = currentScene.date?.takeIf { it.isNotBlank() }
                val isUpcomingScene = remember(currentScene.date) {
                    com.example.data.util.SceneReleasePolicy.isUpcomingScene(currentScene)
                }
                val formattedScheduledDate = remember(currentScene.date) {
                    com.example.data.util.SceneReleasePolicy.formatReleaseDateLabel(currentScene.date)
                }
                if (dateText != null || formattedDuration != null) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("scene_details_date_time_row"),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = dateText ?: "",
                            color = if (isUpcomingScene) accent else palette.textSecondary,
                            fontSize = 14.sp,
                            fontWeight = if (isUpcomingScene) FontWeight.SemiBold else FontWeight.Medium,
                            modifier = Modifier.testTag("scene_details_date_text")
                        )
                        Text(
                            text = formattedDuration ?: "",
                            color = palette.textSecondary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.testTag("scene_details_duration_text")
                        )
                    }
                }

                if (isUpcomingScene) {
                    Spacer(modifier = Modifier.height(12.dp))
                    val displayScheduledDate = formattedScheduledDate.ifBlank { dateText.orEmpty() }
                    Surface(
                        color = accent.copy(alpha = 0.08f),
                        shape = RoundedCornerShape(14.dp),
                        border = androidx.compose.foundation.BorderStroke(1.dp, accent.copy(alpha = 0.30f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("scene_details_prerelease_banner")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = appIcon(AppIconRole.CALENDAR),
                                contentDescription = "Pre-release scheduled date",
                                tint = accent,
                                modifier = Modifier.size(18.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Pre-Release Scene",
                                    color = palette.textPrimary,
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "Scheduled for release on $displayScheduledDate. Torrents and streams may not be available yet, though search remains optional.",
                                    color = palette.textSecondary,
                                    fontSize = 12.sp,
                                    lineHeight = 16.sp
                                )
                            }
                        }
                    }
                }

                // 3. Discription Section (directly below Title & Date/Time)
                val rawStoryDetails = currentScene.details?.trim().orEmpty()
                val storyDetails = if (
                    isPornhubScene ||
                    rawStoryDetails.isBlank() ||
                    rawStoryDetails.equals("null", ignoreCase = true) ||
                    rawStoryDetails.equals("undefined", ignoreCase = true) ||
                    rawStoryDetails.equals("none", ignoreCase = true) ||
                    rawStoryDetails.equals("n/a", ignoreCase = true) ||
                    rawStoryDetails.equals("no description available", ignoreCase = true) ||
                    rawStoryDetails.equals("no description available.", ignoreCase = true) ||
                    rawStoryDetails.equals("sexmex official scene", ignoreCase = true)
                ) {
                    ""
                } else {
                    rawStoryDetails
                }
                if (isPornhubScene) {
                    Spacer(modifier = Modifier.height(22.dp))
                    Text(
                        text = "Discription",
                        color = palette.textPrimary,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Description is not available",
                        color = palette.textMuted,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.testTag("scene_details_description_unavailable")
                    )
                } else if (storyDetails.isNotEmpty()) {
                    val translationScope = rememberCoroutineScope()
                    var translatedStory by remember(storyDetails, currentSettings.descriptionTargetLang) {
                        mutableStateOf<String?>(null)
                    }
                    var isShowingTranslatedStory by remember(storyDetails, currentSettings.descriptionTargetLang) {
                        mutableStateOf(false)
                    }
                    var isTranslatingStory by remember(storyDetails, currentSettings.descriptionTargetLang) {
                        mutableStateOf(false)
                    }
                    val activeStoryText = if (isShowingTranslatedStory && !translatedStory.isNullOrBlank()) {
                        translatedStory!!
                    } else {
                        storyDetails
                    }
                    var isStoryOverflowing by remember(activeStoryText) { mutableStateOf(false) }

                    Spacer(modifier = Modifier.height(22.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Discription",
                            color = palette.textPrimary,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold
                        )

                        if (currentSettings.translateDescriptions) {
                            Box(
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(CircleShape)
                                    .clickable(enabled = !isTranslatingStory) {
                                        if (isShowingTranslatedStory) {
                                            isShowingTranslatedStory = false
                                        } else if (!translatedStory.isNullOrBlank()) {
                                            isShowingTranslatedStory = true
                                        } else {
                                            isTranslatingStory = true
                                            translationScope.launch {
                                                val result = com.example.network.GoogleTranslateService.translateOnline(
                                                    text = storyDetails,
                                                    targetLang = currentSettings.descriptionTargetLang
                                                )
                                                isTranslatingStory = false
                                                result.onSuccess { translated ->
                                                    translatedStory = translated
                                                    isShowingTranslatedStory = true
                                                }.onFailure {
                                                    Toast.makeText(
                                                        context,
                                                        "Translation failed",
                                                        Toast.LENGTH_SHORT
                                                    ).show()
                                                }
                                            }
                                        }
                                    }
                                    .testTag("scene_details_translate_description_button"),
                                contentAlignment = Alignment.Center
                            ) {
                                if (isTranslatingStory) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        color = palette.textPrimary,
                                        strokeWidth = 1.8.dp
                                    )
                                } else {
                                    Icon(
                                        imageVector = appIcon(
                                            AppIconRole.TRANSLATE,
                                            isActive = isShowingTranslatedStory
                                        ),
                                        contentDescription = if (isShowingTranslatedStory) {
                                            "Show Original Description"
                                        } else {
                                            "Translate Description"
                                        },
                                        tint = if (isShowingTranslatedStory) palette.textPrimary else palette.textSecondary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(10.dp))

                    val isRtlStory = remember(activeStoryText, currentSettings.descriptionTargetLang, isShowingTranslatedStory) {
                        val baseLang = currentSettings.descriptionTargetLang.trim().lowercase()
                            .substringBefore('-').substringBefore('_')
                        val rtlLangs = setOf("ar", "he", "iw", "fa", "ur", "ps", "sd", "ug", "yi", "ku", "ckb", "dv")
                        (isShowingTranslatedStory && baseLang in rtlLangs) || activeStoryText.any { ch ->
                            val dir = Character.getDirectionality(ch)
                            dir == Character.DIRECTIONALITY_RIGHT_TO_LEFT ||
                                dir == Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC ||
                                dir == Character.DIRECTIONALITY_RIGHT_TO_LEFT_EMBEDDING ||
                                dir == Character.DIRECTIONALITY_RIGHT_TO_LEFT_OVERRIDE
                        }
                    }
                    val storyLayoutDirection = if (isRtlStory) LayoutDirection.Rtl else LayoutDirection.Ltr
                    val storyTextStyle = androidx.compose.ui.text.TextStyle(
                        color = palette.textSecondary,
                        fontSize = 14.sp,
                        lineHeight = 22.sp,
                        textDirection = if (isRtlStory) TextDirection.Rtl else TextDirection.Ltr,
                        textAlign = TextAlign.Start
                    )
                    val textMeasurer = androidx.compose.ui.text.rememberTextMeasurer()
                    val density = androidx.compose.ui.platform.LocalDensity.current

                    CompositionLocalProvider(LocalLayoutDirection provides storyLayoutDirection) {
                        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                            val maxWidthPx = constraints.maxWidth
                            val collapsedLayout = remember(activeStoryText, maxWidthPx, storyTextStyle, storyLayoutDirection) {
                                textMeasurer.measure(
                                    text = androidx.compose.ui.text.AnnotatedString(activeStoryText),
                                    style = storyTextStyle,
                                    overflow = TextOverflow.Ellipsis,
                                    softWrap = true,
                                    maxLines = 3,
                                    layoutDirection = storyLayoutDirection,
                                    constraints = androidx.compose.ui.unit.Constraints(maxWidth = maxWidthPx)
                                )
                            }
                            val fullLayout = remember(activeStoryText, maxWidthPx, storyTextStyle, storyLayoutDirection) {
                                textMeasurer.measure(
                                    text = androidx.compose.ui.text.AnnotatedString(activeStoryText),
                                    style = storyTextStyle,
                                    overflow = TextOverflow.Clip,
                                    softWrap = true,
                                    maxLines = Int.MAX_VALUE,
                                    layoutDirection = storyLayoutDirection,
                                    constraints = androidx.compose.ui.unit.Constraints(maxWidth = maxWidthPx)
                                )
                            }
                            val collapsedHeightPx = collapsedLayout.size.height
                            val expandedHeightPx = fullLayout.size.height.coerceAtLeast(collapsedHeightPx)
                            val canToggleStory = fullLayout.lineCount > 3 || collapsedLayout.hasVisualOverflow

                            LaunchedEffect(canToggleStory) {
                                isStoryOverflowing = canToggleStory
                            }

                            val animatedStoryHeightPx by animateIntAsState(
                                targetValue = if (isStoryExpanded) expandedHeightPx else collapsedHeightPx,
                                animationSpec = tween(
                                    durationMillis = 320,
                                    easing = FastOutSlowInEasing
                                ),
                                label = "scene_story_height_px"
                            )
                            val isAnimatingOrExpanded = isStoryExpanded || animatedStoryHeightPx > collapsedHeightPx + 2

                            Column(modifier = Modifier.fillMaxWidth()) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .then(
                                            if (canToggleStory) {
                                                Modifier
                                                    .height(with(density) { animatedStoryHeightPx.toDp() })
                                                    .clipToBounds()
                                            } else {
                                                Modifier
                                            }
                                        )
                                ) {
                                    Text(
                                        text = activeStoryText,
                                        style = storyTextStyle,
                                        maxLines = if (!canToggleStory || isAnimatingOrExpanded) Int.MAX_VALUE else 3,
                                        overflow = if (!canToggleStory || isAnimatingOrExpanded) TextOverflow.Clip else TextOverflow.Ellipsis,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("scene_details_story_text")
                                    )
                                }

                                if (canToggleStory || isStoryExpanded) {
                                    Spacer(modifier = Modifier.height(6.dp))
                                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                        Text(
                                            text = if (isStoryExpanded) "Show Less" else "Show More...",
                                            color = accent,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier
                                                .clickable { isStoryExpanded = !isStoryExpanded }
                                                .padding(vertical = 4.dp)
                                                .testTag("scene_details_story_toggle")
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // 4. Photoset Section (below Discription) - appears only when extraction captures a result (disabled for Pornhub scenes)
                val photosetItems = if (isPornhubScene) emptyList() else photosetResult?.items.orEmpty()
                AnimatedVisibility(
                    visible = !isPornhubScene && photosetItems.isNotEmpty(),
                    enter = expandVertically(
                        animationSpec = tween(
                            durationMillis = 420,
                            easing = CubicBezierEasing(0.22f, 1.0f, 0.36f, 1.0f)
                        ),
                        expandFrom = Alignment.Top
                    ) + fadeIn(
                        animationSpec = tween(
                            durationMillis = 360,
                            easing = FastOutSlowInEasing
                        )
                    ),
                    exit = shrinkVertically(
                        animationSpec = tween(
                            durationMillis = 280,
                            easing = FastOutSlowInEasing
                        ),
                        shrinkTowards = Alignment.Top
                    ) + fadeOut(
                        animationSpec = tween(durationMillis = 200)
                    )
                ) {
                    val shimmerBrush = rememberPhotosetShimmerBrush()
                    val previewThumbnails = remember(photosetItems) {
                        photosetItems.take(12)
                    }

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .animateContentSize(
                                animationSpec = tween(
                                    durationMillis = 360,
                                    easing = CubicBezierEasing(0.22f, 1.0f, 0.36f, 1.0f)
                                )
                            )
                    ) {
                        Spacer(modifier = Modifier.height(24.dp))

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("scene_details_photoset_header"),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "Photoset",
                                    color = palette.textPrimary,
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Box(
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(accent.copy(alpha = 0.14f))
                                        .padding(horizontal = 8.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        text = "${photosetItems.size}",
                                        color = accent,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }

                            Text(
                                text = "View All",
                                color = accent,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable {
                                        viewModel.openScenePhotoset(
                                            scene = currentScene,
                                            items = photosetItems,
                                            initialPreviewIndex = null
                                        )
                                    }
                                    .padding(horizontal = 6.dp, vertical = 4.dp)
                                    .testTag("scene_details_photoset_view_all")
                            )
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        LazyRow(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("scene_details_photoset_row"),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            contentPadding = PaddingValues(horizontal = 2.dp, vertical = 4.dp)
                        ) {
                            itemsIndexed(
                                items = previewThumbnails,
                                key = { idx, item -> "${idx}_${item.thumbnailUrl}" }
                            ) { idx, item ->
                                val thumbUrl = remember(item.thumbnailUrl) {
                                    com.example.network.Vipercrape.getThumbnailUrl(item.thumbnailUrl)
                                }
                                var isThumbLoaded by remember(thumbUrl) { mutableStateOf(false) }

                                PhotosetEditorialCard(
                                    imageUrl = thumbUrl,
                                    index = idx,
                                    contentDescription = "Photoset Thumbnail",
                                    isBetaTest = isBetaTest,
                                    isLoaded = isThumbLoaded,
                                    onImageSuccess = { state ->
                                        val drawable = state.result.drawable
                                        val w = drawable.intrinsicWidth
                                        val h = drawable.intrinsicHeight
                                        if (w > 0 && h > 0) {
                                            com.example.ui.components.PhotosetAspectRatioCache.put(
                                                thumbUrl,
                                                (w.toFloat() / h.toFloat()).coerceIn(0.45f, 2.2f)
                                            )
                                        }
                                        isThumbLoaded = true
                                    },
                                    onImageError = { isThumbLoaded = true },
                                    shimmerBrush = shimmerBrush,
                                    onClick = {
                                        directPreviewPhotoIndex = idx
                                    },
                                    modifier = Modifier
                                        .width(124.dp)
                                        .height(168.dp)
                                        .testTag("scene_details_photoset_thumb")
                                )
                            }

                            if (photosetItems.size > previewThumbnails.size) {
                                item(key = "photoset_more_card") {
                                    val remainingCount = photosetItems.size - previewThumbnails.size
                                    PhotosetMoreGalleryCard(
                                        remainingCount = remainingCount,
                                        onClick = {
                                            viewModel.openScenePhotoset(
                                                scene = currentScene,
                                                items = photosetItems,
                                                initialPreviewIndex = null
                                            )
                                        },
                                        modifier = Modifier
                                            .width(124.dp)
                                            .height(168.dp)
                                            .testTag("scene_details_photoset_more")
                                    )
                                }
                            }
                        }
                    }
                }

                // 5. Performers Section (below Photoset)
                if (allPerformers.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(24.dp))
                    Text(
                        text = "Performers",
                        color = palette.textPrimary,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(14.dp))

                    LazyRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("scene_details_performers_row"),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        contentPadding = PaddingValues(horizontal = 2.dp)
                    ) {
                        items(allPerformers, key = { it.id }) { perf ->
                            val cleanedName = remember(perf.name) {
                                cleanPerformerName(perf.name)
                            }
                            val matchingActor = remember(perf.id, perf.name, cleanedName, allActors, isCatalogueNativeAvatarScene) {
                                if (isCatalogueNativeAvatarScene) {
                                    null
                                } else {
                                    com.example.data.util.ActorPhotoFraming.findMatchingSavedActor(
                                        actors = allActors,
                                        id = perf.id,
                                        name = cleanedName.ifBlank { perf.name }
                                    )
                                }
                            }
                            val savedCustomAvatar = matchingActor?.imageUrl?.trim()?.takeIf { it.isNotEmpty() }
                            var resolvedStashAvatar by remember(perf.id, perf.name, perf.imageUrl, isCatalogueNativeAvatarScene) {
                                if (isCatalogueNativeAvatarScene) {
                                    val nativeInitial = viewModel.peekCatalogueNativePerformerAvatar(currentScene, perf).orEmpty()
                                    mutableStateOf(nativeInitial)
                                } else {
                                    val raw = perf.imageUrl?.trim().orEmpty()
                                    mutableStateOf(if (raw.contains("sexmex", ignoreCase = true)) "" else raw)
                                }
                            }
                            LaunchedEffect(perf.id, perf.name, resolvedStashAvatar, savedCustomAvatar, isCatalogueNativeAvatarScene) {
                                if (isCatalogueNativeAvatarScene) {
                                    if (resolvedStashAvatar.isEmpty()) {
                                        val fetchedNative = viewModel.resolveCatalogueNativePerformerAvatar(currentScene, perf)
                                        if (!fetchedNative.isNullOrBlank()) {
                                            resolvedStashAvatar = fetchedNative
                                        }
                                    }
                                    return@LaunchedEffect
                                }
                                if (savedCustomAvatar == null && resolvedStashAvatar.isEmpty() && cleanedName.isNotBlank()) {
                                    val isPerfJav = currentScene.isJavStash || perf.isJavStash
                                    val key = if (isPerfJav) {
                                        currentSettings.javstashApiKey.ifBlank { com.example.data.TestDefaults.JAVSTASH_KEY }
                                    } else {
                                        currentSettings.stashDbApiKey.ifBlank { com.example.data.TestDefaults.STASHDB_KEY }
                                    }
                                    val fetched = com.example.network.StashDbApiService.resolvePerformerAvatarFromStashDb(
                                        performerName = cleanedName,
                                        apiKey = key,
                                        isJavStash = isPerfJav
                                    )
                                    if (!fetched.isNullOrBlank()) {
                                        resolvedStashAvatar = fetched
                                    }
                                }
                            }
                            val framing = remember(matchingActor, resolvedStashAvatar) {
                                com.example.data.util.ActorPhotoFraming.resolveFraming(
                                    savedActor = matchingActor,
                                    fallbackImageUrl = resolvedStashAvatar
                                )
                            }
                            val avatarUrl = framing.imageUrl
                            var isImageLoaded by remember(avatarUrl) { mutableStateOf(false) }

                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier
                                    .width(84.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable {
                                        if (isCurrentSceneSexMex) {
                                            val displayPerfName = matchingActor?.name?.trim()?.takeIf { it.isNotEmpty() }
                                                ?: cleanedName.ifBlank { perf.name }
                                            selectedSexMexPerformerForBrowse = SexMexPerformerBrowseTarget(
                                                performer = perf.copy(
                                                    name = displayPerfName,
                                                    imageUrl = avatarUrl.ifBlank { perf.imageUrl }
                                                ),
                                                displayName = displayPerfName,
                                                avatarUrl = avatarUrl
                                            )
                                        } else {
                                            viewModel.openHomeCatalogActor(currentScene, perf)
                                        }
                                    }
                                    .testTag("scene_performer_${perf.id}")
                                    .padding(vertical = 4.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(76.dp)
                                        .clip(CircleShape)
                                        .background(palette.cardBg)
                                        .border(1.5.dp, palette.border.copy(alpha = 0.5f), CircleShape)
                                        .adaptiveSkeleton(
                                            shape = CircleShape,
                                            enabled = !isImageLoaded && avatarUrl.isNotEmpty()
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (avatarUrl.isNotEmpty()) {
                                        val performerAvatarRequest = remember(avatarUrl, context) {
                                            ImageRequest.Builder(context)
                                                .data(avatarUrl)
                                                .size(220, 220)
                                                .precision(coil.size.Precision.INEXACT)
                                                .allowHardware(true)
                                                .memoryCacheKey(avatarUrl)
                                                .diskCacheKey(avatarUrl)
                                                .crossfade(true)
                                                .build()
                                        }
                                        AsyncImage(
                                            model = performerAvatarRequest,
                                            contentDescription = matchingActor?.name?.takeIf { it.isNotBlank() } ?: cleanedName,
                                            contentScale = ContentScale.Crop,
                                            alignment = BiasAlignment(framing.biasX, framing.biasY),
                                            onSuccess = { isImageLoaded = true },
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .privacyImageBlur(isBetaTest)
                                                .applyActorZoomAndPan(framing.zoom, framing.biasX, framing.biasY)
                                        )
                                    } else {
                                        Icon(
                                            imageVector = appIcon(AppIconRole.ACTOR),
                                            contentDescription = cleanedName,
                                            tint = palette.textSecondary.copy(alpha = 0.5f),
                                            modifier = Modifier.size(36.dp)
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.height(8.dp))

                                Text(
                                    text = cleanedName,
                                    color = palette.textPrimary,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    textAlign = TextAlign.Center,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    lineHeight = 16.sp,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }
                }

                // 6. Studio & Parent Studio ("Part Of ...") Section (below Performers)
                val primaryStudioName = remember(currentScene.studioName, currentScene.studioId, currentScene.id) {
                    currentScene.studioName?.trim().orEmpty().ifEmpty {
                        if (currentScene.studioId.equals("sexmex", ignoreCase = true) ||
                            currentScene.id.contains("sexmex", ignoreCase = true)
                        ) {
                            "SexMex"
                        } else {
                            ""
                        }
                    }
                }
                if (primaryStudioName.isNotEmpty() || !currentScene.parentStudioName.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(24.dp))
                    val studioApiKey = if (currentScene.isJavStash) {
                        currentSettings.javstashApiKey.ifBlank { com.example.data.TestDefaults.JAVSTASH_KEY }
                    } else {
                        currentSettings.stashDbApiKey.ifBlank { com.example.data.TestDefaults.STASHDB_KEY }
                    }
                    SceneStudioHierarchySection(
                        scene = currentScene,
                        primaryStudioName = primaryStudioName.ifEmpty {
                            currentScene.parentStudioName?.trim().orEmpty()
                        },
                        apiKey = studioApiKey,
                        isBetaTest = isBetaTest,
                        studioManualBgLookup = resolveManualStudioBgHex,
                        onOpenPrimaryStudio = {
                            viewModel.openHomeCatalogStudio(currentScene)
                        },
                        onOpenParentStudio = { parentId, parentName ->
                            viewModel.navigateTo(
                                com.example.ui.ScreenState.HomeStudio(
                                    studioId = parentId,
                                    studioName = parentName,
                                    isJavStash = currentScene.isJavStash
                                )
                            )
                        },
                        onLongPressStudioLogo = { targetStudioName, targetLogoUrl, isSexMexLogo ->
                            bgEditTarget = SceneStudioBgEditTarget(
                                studioName = targetStudioName,
                                logoUrl = targetLogoUrl,
                                isSexMex = isSexMexLogo
                            )
                        }
                    )
                }

                // 7. Links Section - only shown when an authentic link exists
                val targetStudioUrl = remember(currentScene.studioUrl, currentScene.sceneUrls, currentScene.studioName, currentScene.parentStudioName, currentScene.id) {
                    com.example.network.StashDbApiService.selectBestStudioUrlForScene(currentScene)
                }

                if (targetStudioUrl != null) {
                    Spacer(modifier = Modifier.height(24.dp))
                    Text(
                        text = "Links",
                        color = palette.textPrimary,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(10.dp))

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(palette.surface.copy(alpha = 0.4f))
                            .clickable {
                                try {
                                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(targetStudioUrl))
                                    context.startActivity(intent)
                                } catch (_: Exception) {
                                    Toast.makeText(context, "Cannot open link", Toast.LENGTH_SHORT).show()
                                }
                            }
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Icon(
                            imageVector = appIcon(AppIconRole.STUDIO),
                            contentDescription = "Studio Link",
                            tint = palette.textPrimary,
                            modifier = Modifier.size(24.dp)
                        )

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Studio",
                                color = palette.textPrimary,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = targetStudioUrl,
                                color = palette.textSecondary,
                                fontSize = 13.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                val navBarClearance = currentSettings.navBarHeightDp.coerceIn(48, 80).dp + 56.dp
                Spacer(
                    modifier = Modifier
                        .navigationBarsPadding()
                        .height(navBarClearance)
                )
            }
        }

        bgEditTarget?.let { target ->
            StudioLogoBackgroundDialog(
                studioName = target.studioName,
                logoUrl = target.logoUrl,
                fallbackDrawableRes = if (target.logoUrl.isNullOrBlank() && target.isSexMex) {
                    R.drawable.ic_sexmex
                } else {
                    null
                },
                initialManualHex = resolveManualStudioBgHex(target.studioName),
                onDismiss = { bgEditTarget = null },
                onSave = { selectedHex ->
                    viewModel.setStudioCircleBgColor(target.studioName, selectedHex)
                }
            )
        }

        selectedSexMexPerformerForBrowse?.let { browseTarget ->
            SexMexPerformerBrowseBottomSheet(
                onDismiss = { selectedSexMexPerformerForBrowse = null },
                onBrowseStashDb = {
                    val chosen = browseTarget.performer
                    selectedSexMexPerformerForBrowse = null
                    viewModel.openHomeCatalogActor(currentScene, chosen)
                },
                onBrowseSexMex = {
                    val chosen = browseTarget.performer
                    selectedSexMexPerformerForBrowse = null
                    viewModel.openSexMexPerformer(chosen)
                }
            )
        }
    }

        // Direct in-place full-screen photo preview (zero Masonry grid allocation, instant return)
        val previewPhotos = photosetResult?.items.orEmpty()
        AnimatedVisibility(
            visible = directPreviewPhotoIndex != null && previewPhotos.isNotEmpty(),
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(150)),
            modifier = Modifier
                .fillMaxSize()
                .zIndex(60f)
        ) {
            val startIdx = (directPreviewPhotoIndex ?: 0).coerceIn(0, (previewPhotos.size - 1).coerceAtLeast(0))
            val previewPerformers = remember(currentScene.femalePerformers, allPerformers) {
                currentScene.femalePerformers.ifEmpty { allPerformers }
            }
            key(startIdx) {
                PhotosetPreviewOverlay(
                    viewModel = viewModel,
                    items = previewPhotos,
                    femalePerformers = previewPerformers,
                    isJavStash = currentScene.isJavStash,
                    initialIndex = startIdx,
                    onClose = { directPreviewPhotoIndex = null }
                )
            }
        }
    }
}

private data class SexMexPerformerBrowseTarget(
    val performer: StashPerformer,
    val displayName: String,
    val avatarUrl: String
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SexMexPerformerBrowseBottomSheet(
    onDismiss: () -> Unit,
    onBrowseStashDb: () -> Unit,
    onBrowseSexMex: () -> Unit
) {
    val palette = LocalVaultPalette.current
    val accent = LocalAccentColor.current
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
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
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 12.dp)
                .padding(top = 4.dp, bottom = 16.dp)
                .testTag("sexmex_performer_browse_sheet"),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            // Option 1: Browse on StashDB (Flat list row)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(onClick = onBrowseStashDb)
                    .padding(horizontal = 16.dp, vertical = 14.dp)
                    .testTag("sexmex_browse_option_stashdb"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Icon(
                    imageVector = appIcon(AppIconRole.STORAGE),
                    contentDescription = "StashDB",
                    tint = accent,
                    modifier = Modifier.size(22.dp)
                )

                Text(
                    text = "Browse on StashDB",
                    color = palette.textPrimary,
                    fontSize = 15.5.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.weight(1f)
                )
            }

            // Option 2: Browse on SexMex (Flat list row)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(onClick = onBrowseSexMex)
                    .padding(horizontal = 16.dp, vertical = 14.dp)
                    .testTag("sexmex_browse_option_sexmex"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                val sexMexLogoReq = remember(context) {
                    ImageRequest.Builder(context)
                        .data(com.example.network.SexMexScraper.SEXMEX_LOGO_URL)
                        .size(96, 96)
                        .crossfade(true)
                        .build()
                }
                AsyncImage(
                    model = sexMexLogoReq,
                    contentDescription = "SexMex",
                    placeholder = painterResource(id = R.drawable.ic_sexmex),
                    error = painterResource(id = R.drawable.ic_sexmex),
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.size(24.dp)
                )

                Text(
                    text = "Browse on SexMex",
                    color = palette.textPrimary,
                    fontSize = 15.5.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

private data class SceneStudioBgEditTarget(
    val studioName: String,
    val logoUrl: String?,
    val isSexMex: Boolean
)

/**
 * Displays the Scene's primary Studio alongside its Parent Studio ("Part Of ...")
 * in a visually pure side-by-side layout with circular studio logos and interactive navigation.
 */
@Composable
private fun SceneStudioHierarchySection(
    scene: StashScene,
    primaryStudioName: String,
    apiKey: String,
    isBetaTest: Boolean,
    studioManualBgLookup: (String) -> String?,
    onOpenPrimaryStudio: () -> Unit,
    onOpenParentStudio: (parentId: String?, parentName: String) -> Unit,
    onLongPressStudioLogo: (studioName: String, logoUrl: String?, isSexMex: Boolean) -> Unit
) {
    val palette = LocalVaultPalette.current

    var resolvedParentName by remember(scene.id, scene.parentStudioName) {
        mutableStateOf(scene.parentStudioName?.trim().orEmpty())
    }
    var resolvedParentId by remember(scene.id, scene.parentStudioId) {
        mutableStateOf(scene.parentStudioId?.trim())
    }
    val isPornhubScene = remember(scene.id, scene.studioId, primaryStudioName) {
        com.example.network.StudioTrailerExtractor.isPornhubScene(scene) ||
            primaryStudioName.equals("PornHub", ignoreCase = true)
    }
    var primaryLogoUrl by remember(scene.id, primaryStudioName, scene.studioLogo, isPornhubScene) {
        mutableStateOf(
            scene.studioLogo?.trim()?.takeIf { it.isNotEmpty() }
                ?: com.example.network.StashDbApiService.getCachedStudioLogo(primaryStudioName)
                ?: if (isPornhubScene) com.example.network.PornhubScraper.PORNHUB_LANDSCAPE_LOGO_URL else null
        )
    }
    var parentLogoUrl by remember(scene.id, resolvedParentName) {
        mutableStateOf(
            if (resolvedParentName.isNotEmpty()) {
                com.example.network.StashDbApiService.getCachedStudioLogo(resolvedParentName)
            } else null
        )
    }

    LaunchedEffect(scene.id, primaryStudioName, scene.studioId, isPornhubScene) {
        if (isPornhubScene) {
            if (primaryLogoUrl.isNullOrBlank()) {
                primaryLogoUrl = com.example.network.PornhubScraper.PORNHUB_LANDSCAPE_LOGO_URL
            }
            return@LaunchedEffect
        }
        // Resolve primary studio logo and parent studio info if not already present
        if (primaryLogoUrl.isNullOrBlank() && primaryStudioName.isNotBlank() && !primaryStudioName.equals("SexMex", ignoreCase = true)) {
            primaryLogoUrl = com.example.network.StashDbApiService.resolveStudioLogoFromStashDb(
                studioName = primaryStudioName,
                apiKey = apiKey,
                isJavStash = scene.isJavStash
            )
        }
        if (resolvedParentName.isBlank() && !scene.studioId.isNullOrBlank() && !scene.studioId.equals("sexmex", ignoreCase = true)) {
            val studioDetails = com.example.network.StashDbApiService.findStudio(
                id = scene.studioId,
                apiKey = apiKey,
                isJavStash = scene.isJavStash
            )
            if (studioDetails != null) {
                if (primaryLogoUrl.isNullOrBlank() && !studioDetails.logoUrl.isNullOrBlank()) {
                    primaryLogoUrl = studioDetails.logoUrl
                }
                if (!studioDetails.parentName.isNullOrBlank()) {
                    resolvedParentName = studioDetails.parentName.trim()
                }
            }
        }
        if (resolvedParentName.isNotBlank() && parentLogoUrl.isNullOrBlank()) {
            parentLogoUrl = com.example.network.StashDbApiService.resolveStudioLogoFromStashDb(
                studioName = resolvedParentName,
                apiKey = apiKey,
                isJavStash = scene.isJavStash
            )
        }
    }

    val hasParentStudio = resolvedParentName.isNotEmpty() &&
        !resolvedParentName.equals(primaryStudioName, ignoreCase = true)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("scene_details_studio_section")
    ) {
        Text(
            text = "Studio",
            color = palette.textPrimary,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold
        )

        Spacer(modifier = Modifier.height(14.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Left: Primary Scene Studio (directly on background, no card layer underneath)
            val isPrimarySexMex = primaryStudioName.equals("SexMex", ignoreCase = true)
            SceneStudioItem(
                label = "Studio",
                labelColor = palette.textSecondary,
                studioName = primaryStudioName,
                logoUrl = primaryLogoUrl,
                manualBgColorHex = studioManualBgLookup(primaryStudioName),
                isSexMex = isPrimarySexMex,
                isBetaTest = isBetaTest,
                onClick = onOpenPrimaryStudio,
                onLogoLongClick = {
                    onLongPressStudioLogo(primaryStudioName, primaryLogoUrl, isPrimarySexMex)
                },
                testTag = "scene_details_primary_studio_card",
                modifier = if (hasParentStudio) Modifier.weight(1f) else Modifier.wrapContentWidth()
            )

            // Right (alongside): Parent Studio ("Part Of ...")
            if (hasParentStudio) {
                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .height(36.dp)
                        .background(palette.border.copy(alpha = 0.38f))
                )

                val isParentSexMex = resolvedParentName.equals("SexMex", ignoreCase = true)
                SceneStudioItem(
                    label = "Part Of",
                    labelColor = palette.textSecondary,
                    studioName = resolvedParentName,
                    logoUrl = parentLogoUrl,
                    manualBgColorHex = studioManualBgLookup(resolvedParentName),
                    isSexMex = isParentSexMex,
                    isBetaTest = isBetaTest,
                    onClick = {
                        onOpenParentStudio(resolvedParentId, resolvedParentName)
                    },
                    onLogoLongClick = {
                        onLongPressStudioLogo(resolvedParentName, parentLogoUrl, isParentSexMex)
                    },
                    testTag = "scene_details_parent_studio_card",
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SceneStudioItem(
    label: String,
    labelColor: Color,
    studioName: String,
    logoUrl: String?,
    manualBgColorHex: String?,
    isSexMex: Boolean,
    isBetaTest: Boolean,
    onClick: () -> Unit,
    onLogoLongClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val palette = LocalVaultPalette.current
    val accent = LocalAccentColor.current
    val isLight = isAppLightTheme()

    var isLogoError by remember(logoUrl) { mutableStateOf(false) }
    val cleanLogoUrl = remember(logoUrl) {
        logoUrl?.trim()?.replace("http://", "https://")?.takeIf { it.isNotEmpty() }
    }
    val hasVisualLogo = (!cleanLogoUrl.isNullOrBlank() && !isLogoError) || isSexMex
    val bgResolution = rememberResolvedStudioCircleBackground(
        logoUrl = cleanLogoUrl,
        fallbackDrawableRes = if (cleanLogoUrl.isNullOrBlank() && isSexMex) R.drawable.ic_sexmex else null,
        manualBgColorHex = manualBgColorHex
    )
    val circleBgColor = if (hasVisualLogo) bgResolution.color else palette.cardBg
    val circleBorderColor = if (hasVisualLogo) {
        if (isLight) Color.Black.copy(alpha = 0.72f) else Color.White.copy(alpha = 0.55f)
    } else {
        palette.border.copy(alpha = 0.5f)
    }

    Row(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp, horizontal = 2.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Circular Studio Logo Emblem with contrast-resolved background + long-press shade editor
        Box(
            modifier = Modifier
                .size(54.dp)
                .clip(CircleShape)
                .background(circleBgColor)
                .combinedClickable(
                    onClick = onClick,
                    onLongClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onLogoLongClick()
                    }
                )
                .border(1.5.dp, circleBorderColor, CircleShape)
                .testTag("${testTag}_logo"),
            contentAlignment = Alignment.Center
        ) {
            when {
                !cleanLogoUrl.isNullOrBlank() && !isLogoError -> {
                    val studioLogoRequest = remember(cleanLogoUrl, context) {
                        ImageRequest.Builder(context)
                            .data(cleanLogoUrl)
                            .size(220, 220)
                            .precision(coil.size.Precision.INEXACT)
                            .allowHardware(true)
                            .memoryCacheKey(cleanLogoUrl)
                            .diskCacheKey(cleanLogoUrl)
                            .crossfade(true)
                            .build()
                    }
                    AsyncImage(
                        model = studioLogoRequest,
                        contentDescription = studioName,
                        contentScale = ContentScale.Fit,
                        onError = { isLogoError = true },
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(8.dp)
                            .privacyImageBlur(isBetaTest)
                    )
                }
                isSexMex -> {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_sexmex),
                        contentDescription = studioName,
                        tint = Color.Unspecified,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(8.dp)
                            .privacyImageBlur(isBetaTest)
                    )
                }
                else -> {
                    val initials = remember(studioName) {
                        studioName.trim()
                            .split(" ", "-", "_")
                            .take(2)
                            .mapNotNull { it.firstOrNull()?.uppercaseChar() }
                            .joinToString("")
                            .ifBlank { "S" }
                    }
                    Text(
                        text = initials,
                        color = accent,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            }
        }

        Column(
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = label,
                color = labelColor,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = studioName,
                color = palette.textPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

private val parenAliasRegex = Regex("\\s*\\([^)]*\\)")
private val bracketAliasRegex = Regex("\\s*\\[[^]]*\\]")
private val cleanPerformerNameCache = java.util.concurrent.ConcurrentHashMap<String, String>()

/**
 * Strips aliases or descriptions in parentheses or brackets from performer names.
 * e.g. "Joseph Justice (GI Joev)" -> "Joseph Justice"
 */
fun cleanPerformerName(name: String): String {
    if (name.isEmpty()) return ""
    cleanPerformerNameCache[name]?.let { return it }
    val cleaned = if (!name.contains('(') && !name.contains('[')) {
        name.trim()
    } else {
        name
            .replace(parenAliasRegex, "")
            .replace(bracketAliasRegex, "")
            .trim()
    }
    if (cleanPerformerNameCache.size > 2000) cleanPerformerNameCache.clear()
    cleanPerformerNameCache[name] = cleaned
    return cleaned
}

/**
 * Formats duration in seconds to "MM:SS" or "H:MM:SS".
 */
fun formatDurationSeconds(seconds: Int?): String? {
    if (seconds == null || seconds <= 0) return null
    val hours = seconds / 3600
    val minutes = (seconds % 3600) / 60
    val secs = seconds % 60
    return if (hours > 0) {
        String.format(Locale.US, "%d:%02d:%02d", hours, minutes, secs)
    } else {
        String.format(Locale.US, "%02d:%02d", minutes, secs)
    }
}

private fun hasNewPhotosetSearchInputs(before: StashScene, after: StashScene): Boolean {
    if (before === after) return false
    if (!after.code.orEmpty().trim().equals(before.code.orEmpty().trim(), ignoreCase = true) && !after.code.isNullOrBlank()) return true
    if (!after.title.trim().equals(before.title.trim(), ignoreCase = true) && after.title.isNotBlank()) return true
    if (com.example.network.StashDbApiService.isJavScene(after) != com.example.network.StashDbApiService.isJavScene(before)) return true
    val beforeJavIds = com.example.network.Vipercrape.extractJavContentIds(before).toSet()
    val afterJavIds = com.example.network.Vipercrape.extractJavContentIds(after).toSet()
    if ((afterJavIds - beforeJavIds).isNotEmpty()) return true
    val beforePerformers = (before.femalePerformers + before.allPerformers)
        .map { cleanPerformerName(it.name).lowercase(Locale.US) }
        .filter { it.isNotEmpty() }
        .toSet()
    val afterPerformers = (after.femalePerformers + after.allPerformers)
        .map { cleanPerformerName(it.name).lowercase(Locale.US) }
        .filter { it.isNotEmpty() }
        .toSet()
    if ((afterPerformers - beforePerformers).isNotEmpty()) return true
    if (before.studioName.isNullOrBlank() && (!after.studioName.isNullOrBlank() || !after.parentStudioName.isNullOrBlank())) return true
    if (before.date.isNullOrBlank() && !after.date.isNullOrBlank()) return true
    val beforeViper = before.sceneUrls.any { it.url.contains("viper", ignoreCase = true) }
    val afterViper = after.sceneUrls.any { it.url.contains("viper", ignoreCase = true) }
    return !beforeViper && afterViper
}
