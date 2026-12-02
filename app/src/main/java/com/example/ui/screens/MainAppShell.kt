package com.example.ui.screens

import android.content.pm.ActivityInfo
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.zIndex
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.PictureInPictureModeChangedInfo
import androidx.core.util.Consumer
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.ui.MainViewModel
import com.example.ui.ScreenState
import com.example.ui.components.AppMotion
import com.example.ui.components.GoPlayer
import com.example.ui.components.AppCircularLoadingIndicator
import com.example.ui.components.LocalScreenTransitionSettledState
import com.example.ui.components.VaultDialogShape
import com.example.ui.components.vaultTopGlow
import com.example.ui.components.glass.LiquidGlassNavigationBar
import com.example.ui.theme.LocalAccentColor
import com.example.ui.theme.LocalVaultPalette
import com.example.ui.theme.icons.AppIconRole
import com.example.ui.theme.icons.appIcon
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.haze
import kotlinx.coroutines.launch

private val DialogScrim = Color.Black.copy(alpha = 0.65f)

val LocalHazeState = compositionLocalOf<HazeState?> { null }

data class LandscapeLogoOverlayState(
    val enabled: Boolean = false,
    val configs: Map<String, com.example.data.local.entity.StudioLogoConfig> = emptyMap(),
    val studioLogosByName: Map<String, String> = emptyMap(),
    val stashDbApiKey: String = "",
    val javstashApiKey: String = "",
    val onRequestEditStudioLandscapeLogo: ((studioName: String, logoUrl: String?, coverUrl: String?, isJavStash: Boolean, cardAspectRatio: Float) -> Unit)? = null,
    val onRequestSceneCardActions: ((SceneCardQuickActionRequest) -> Unit)? = null
)

data class SceneCardQuickActionRequest(
    val scene: com.example.network.StashScene? = null,
    val studioId: String? = null,
    val studioName: String = "",
    val logoStudioName: String = "",
    val logoUrl: String? = null,
    val coverUrl: String? = null,
    val isJavStash: Boolean = false,
    val cardAspectRatio: Float = 16f / 9f,
    val catalogId: String? = null,
    val catalogTitle: String? = null,
    val onRequestRemoveCatalogue: ((String) -> Unit)? = null
)

private data class SceneCardActionsTarget(
    val scene: com.example.network.StashScene?,
    val studioId: String?,
    val studioName: String,
    val logoStudioItem: CustomizableCatalogStudio,
    val catalogId: String? = null,
    val catalogTitle: String? = null,
    val onRequestRemoveCatalogue: ((String) -> Unit)? = null
)

val LocalLandscapeLogoState = compositionLocalOf { LandscapeLogoOverlayState() }

private val SmoothScreenTransitionEasing = AppMotion.SmoothEaseOut

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainAppShell(viewModel: MainViewModel) {
    val palette = LocalVaultPalette.current
    val accent = LocalAccentColor.current
    val coroutineScope = rememberCoroutineScope()
    val hazeState = remember { HazeState() }

    val currentScreen by viewModel.screenState.collectAsStateWithLifecycle()
    val navDirection by viewModel.navDirection.collectAsStateWithLifecycle()
    val activeVideo by viewModel.activeVideo.collectAsStateWithLifecycle()
    val resolvingStatus by viewModel.resolvingVideoStatus.collectAsStateWithLifecycle()
    val startupWarmupState by viewModel.startupWarmupState.collectAsStateWithLifecycle()
    val resolvingCardId by viewModel.resolvingCardId.collectAsStateWithLifecycle()
    val videoResolutionError by viewModel.videoResolutionError.collectAsStateWithLifecycle()
    val currentSettings by viewModel.settings.collectAsStateWithLifecycle()
    val activeInlineVideo by viewModel.activeInlineVideo.collectAsStateWithLifecycle()
    val activeSettingsSection by viewModel.activeSettingsSection.collectAsStateWithLifecycle()
    val allActors by viewModel.allActors.collectAsStateWithLifecycle()
    val savedActorIndex = remember(allActors) { com.example.data.util.ActorLookupIndex(allActors) }

    val context = LocalContext.current
    val activity = context as? ComponentActivity
    val shellFocusManager = LocalFocusManager.current
    val shellKeyboardController = LocalSoftwareKeyboardController.current
    var isInPipMode by remember { mutableStateOf(activity?.isInPictureInPictureMode == true) }
    val currentActiveVideo by rememberUpdatedState(activeVideo)
    val currentActiveInlineVideo by rememberUpdatedState(activeInlineVideo)

    // Dismiss active focus and soft keyboard immediately on screen transitions so IME resize
    // animations never compete with screen slide/crossfade frames.
    LaunchedEffect(currentScreen) {
        shellFocusManager.clearFocus(force = true)
        shellKeyboardController?.hide()
    }

    // Synchronize screen orientation when inline card video playback is active (and not in fullscreen)
    LaunchedEffect(activity, activeVideo, activeInlineVideo, currentSettings.lockInlinePlayerPortrait) {
        if (activity != null && activeVideo == null) {
            if (activeInlineVideo != null && currentSettings.lockInlinePlayerPortrait) {
                activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            } else {
                activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
        }
    }

    DisposableEffect(activity) {
        if (activity != null && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
            val listener = Consumer<PictureInPictureModeChangedInfo> { info ->
                isInPipMode = info.isInPictureInPictureMode
                if (info.isInPictureInPictureMode) {
                    val inlineVid = currentActiveInlineVideo
                    if (currentActiveVideo == null && inlineVid != null) {
                        viewModel.enterPipFromInline(
                            inlineVid.cardId,
                            viewModel.sharedPlayerManager.getPlayer().currentPosition
                        )
                    }
                } else {
                    if (viewModel.enteredPipFromInlineCard) {
                        viewModel.returnToInlineFromPip()
                    }
                }
            }
            activity.addOnPictureInPictureModeChangedListener(listener)
            onDispose { activity.removeOnPictureInPictureModeChangedListener(listener) }
        } else {
            onDispose { }
        }
    }

    // Handle back button press
    BackHandler(enabled = activeVideo != null || currentScreen !is ScreenState.Home) {
        if (activeVideo != null) {
            viewModel.closeVideo()
        } else {
            viewModel.navigateBack()
        }
    }

    var activeSceneActionsTarget by remember {
        mutableStateOf<SceneCardActionsTarget?>(null)
    }
    var activeStudioLogoSheetTarget by remember {
        mutableStateOf<CustomizableCatalogStudio?>(null)
    }

    val studioLogosByName by viewModel.studioLogosByName.collectAsStateWithLifecycle()
    val parsedLogoConfigs by viewModel.studioLogoConfigsMap.collectAsStateWithLifecycle()

    val landscapeLogoState = remember(
        currentSettings.logoOnLandscape,
        parsedLogoConfigs,
        currentSettings.stashDbApiKey,
        currentSettings.javstashApiKey,
        studioLogosByName
    ) {
        val buildLogoItem: (String, String?, String?, Boolean, Float) -> CustomizableCatalogStudio? =
            { studioName, logoUrl, coverUrl, isJavStash, cardAspectRatio ->
                val cleanName = studioName.trim()
                val key = com.example.data.local.entity.normalizeStudioConfigKey(cleanName)
                if (cleanName.isNotEmpty() && key.isNotEmpty()) {
                    val resolvedLogo = logoUrl?.trim()?.takeIf { it.isNotEmpty() }
                        ?: studioLogosByName[key]
                        ?: com.example.network.StashDbApiService.getCachedStudioLogo(cleanName)
                    val fallbackRes = if (resolvedLogo.isNullOrBlank() && key == "sexmex") {
                        com.example.R.drawable.ic_sexmex
                    } else {
                        null
                    }
                    CustomizableCatalogStudio(
                        key = key,
                        name = cleanName,
                        logoUrl = resolvedLogo,
                        fallbackDrawableRes = fallbackRes,
                        previewCoverUrl = coverUrl?.trim()?.takeIf { it.isNotEmpty() },
                        isJavStash = isJavStash,
                        previewAspectRatio = cardAspectRatio
                    )
                } else {
                    null
                }
            }
        LandscapeLogoOverlayState(
            enabled = currentSettings.logoOnLandscape,
            configs = parsedLogoConfigs,
            studioLogosByName = studioLogosByName,
            stashDbApiKey = currentSettings.stashDbApiKey,
            javstashApiKey = currentSettings.javstashApiKey,
            onRequestEditStudioLandscapeLogo = { studioName, logoUrl, coverUrl, isJavStash, cardAspectRatio ->
                buildLogoItem(studioName, logoUrl, coverUrl, isJavStash, cardAspectRatio)?.let {
                    activeStudioLogoSheetTarget = it
                }
            },
            onRequestSceneCardActions = { request ->
                val cleanBlockName = request.studioName.trim().ifEmpty { request.logoStudioName.trim() }
                val logoItem = buildLogoItem(
                    request.logoStudioName.ifBlank { cleanBlockName },
                    request.logoUrl,
                    request.coverUrl,
                    request.isJavStash,
                    request.cardAspectRatio
                ) ?: CustomizableCatalogStudio(
                    key = "",
                    name = cleanBlockName,
                    logoUrl = request.logoUrl,
                    previewCoverUrl = request.coverUrl,
                    isJavStash = request.isJavStash,
                    previewAspectRatio = request.cardAspectRatio
                )
                if (request.scene != null || cleanBlockName.isNotEmpty() || !request.catalogId.isNullOrBlank()) {
                    activeSceneActionsTarget = SceneCardActionsTarget(
                        scene = request.scene,
                        studioId = request.studioId,
                        studioName = cleanBlockName,
                        logoStudioItem = logoItem,
                        catalogId = request.catalogId,
                        catalogTitle = request.catalogTitle,
                        onRequestRemoveCatalogue = request.onRequestRemoveCatalogue
                    )
                }
            }
        )
    }

    val screenTransitionSettledState = remember { mutableStateOf(true) }

    com.example.ui.components.ProvideSharedShimmer {
    CompositionLocalProvider(
        LocalHazeState provides hazeState,
        LocalLandscapeLogoState provides landscapeLogoState,
        LocalScreenTransitionSettledState provides screenTransitionSettledState,
        com.example.ui.components.LocalCardEdgeEffectEnabled provides currentSettings.edgeEffectEnabled,
        com.example.ui.components.LocalSavedActorIndex provides savedActorIndex
    ) {
                Scaffold(
                    containerColor = palette.bg,
                    contentWindowInsets = WindowInsets(0, 0, 0, 0)
                ) { _ ->
                    Box(
                        modifier = Modifier.fillMaxSize()
                    ) {
                        val saveableStateHolder = androidx.compose.runtime.saveable.rememberSaveableStateHolder()

                        fun resolveSaveableStateKey(screen: ScreenState): String = when (screen) {
                            is ScreenState.ActorStudio,
                            is ScreenState.Actors,
                            is ScreenState.ActorScenes,
                            is ScreenState.Studios,
                            is ScreenState.StudioScenes -> "ActorStudioManagement"
                            is ScreenState.AddEditLink -> "AddEditLink_${screen.linkId ?: "new"}"
                            is ScreenState.OnlyhavenCreatorDetails -> "OnlyhavenCreator_${screen.creator.service}_${screen.creator.id}"
                            is ScreenState.KanimeCatalog -> "KanimeCatalog_${screen.order.name}"
                            is ScreenState.KanimeEpisodes -> "KanimeEpisodes_${screen.item.id}"
                            is ScreenState.CatalogFeed -> "CatalogFeed_${screen.type.name}"
                            is ScreenState.StashSceneDetails -> "StashSceneDetails_${screen.scene.isJavStash}_${screen.scene.id}"
                            is ScreenState.Photoset -> "Photoset_${screen.sceneId}_${screen.items.size}"
                            is ScreenState.HomeActor -> "HomeActor_${screen.performer.isJavStash}_${screen.performer.id}_${screen.performer.name}"
                            is ScreenState.SexMexPerformer -> "SexMexPerformer_${screen.performer.id}_${screen.performer.name}"
                            is ScreenState.PornhubPerformer -> "PornhubPerformer_${screen.performer.id}_${screen.performer.name}"
                            is ScreenState.XhamsterPerformer -> "XhamsterPerformer_${screen.performer.id}_${screen.performer.name}"
                            is ScreenState.HomeStudio -> "HomeStudio_${screen.isJavStash}_${screen.studioId.orEmpty()}_${screen.studioName}"
                            is ScreenState.HomeSearchScenes -> "HomeSearchScenes_${screen.isJavStash}_${screen.query}"
                            else -> screen::class.simpleName ?: "screen"
                        }

                        // Automatically evict popped transient detail screens from SaveableStateHolder to prevent memory/Bundle leaks
                        LaunchedEffect(saveableStateHolder) {
                            viewModel.evictedBackstackScreens.collect { poppedScreen ->
                                val isTransient = poppedScreen is ScreenState.StashSceneDetails ||
                                    poppedScreen is ScreenState.Photoset ||
                                    poppedScreen is ScreenState.HomeActor ||
                                    poppedScreen is ScreenState.SexMexPerformer ||
                                    poppedScreen is ScreenState.PornhubPerformer ||
                                    poppedScreen is ScreenState.XhamsterPerformer ||
                                    poppedScreen is ScreenState.HomeStudio ||
                                    poppedScreen is ScreenState.HomeSearchScenes ||
                                    poppedScreen is ScreenState.OnlyhavenCreatorDetails ||
                                    poppedScreen is ScreenState.KanimeEpisodes ||
                                    poppedScreen is ScreenState.AddEditLink
                                if (isTransient) {
                                    // Delay slightly past the 300ms exit transition before removing saved state
                                    kotlinx.coroutines.delay(350L)
                                    saveableStateHolder.removeState(resolveSaveableStateKey(poppedScreen))
                                }
                            }
                        }

                        val isSettingsSubScreen = currentScreen is ScreenState.Settings &&
                            activeSettingsSection != com.example.ui.SettingsSection.MAIN_MENU

                        val shouldShowBottomBar = activeVideo == null &&
                            currentScreen !is ScreenState.AddEditLink &&
                            currentScreen !is ScreenState.Photoset &&
                            currentScreen !is ScreenState.OnlyhavenCreatorDetails &&
                            currentScreen !is ScreenState.OnlyhavenSavedCreators &&
                            currentScreen !is ScreenState.OnlyhavenAccount &&
                            currentScreen !is ScreenState.KanimeCatalog &&
                            currentScreen !is ScreenState.KanimeEpisodes &&
                            !isSettingsSubScreen

                        // Keep Haze structurally stable whenever blur is enabled in Settings so hiding/showing
                        // the bottom bar during transitions never rebuilds the root modifier tree on Frame 0.
                        val isHazeEnabled = currentSettings.navBarBlurDp > 0

                        val isPrimaryBottomTab = currentScreen is ScreenState.Home ||
                            currentScreen is ScreenState.ActorStudio ||
                            currentScreen is ScreenState.Actors ||
                            currentScreen is ScreenState.ActorScenes ||
                            currentScreen is ScreenState.Studios ||
                            currentScreen is ScreenState.StudioScenes ||
                            currentScreen is ScreenState.Onlyhaven ||
                            currentScreen is ScreenState.Kanime ||
                            currentScreen is ScreenState.Settings

                        var lastActivePrimaryTab by remember { mutableStateOf<ScreenState>(ScreenState.Home) }
                        if (isPrimaryBottomTab) {
                            lastActivePrimaryTab = when (currentScreen) {
                                is ScreenState.ActorStudio,
                                is ScreenState.Actors,
                                is ScreenState.ActorScenes,
                                is ScreenState.Studios,
                                is ScreenState.StudioScenes -> ScreenState.ActorStudio
                                is ScreenState.Onlyhaven -> ScreenState.Onlyhaven
                                is ScreenState.Kanime -> ScreenState.Kanime
                                is ScreenState.Settings -> ScreenState.Settings
                                else -> ScreenState.Home
                            }
                        }

                        val secondaryScreen: ScreenState? = if (isPrimaryBottomTab) null else currentScreen

                        var observedIsPrimary by remember { mutableStateOf(isPrimaryBottomTab) }
                        var observedSecondary by remember { mutableStateOf(secondaryScreen) }
                        var activeLayerAMotion by remember {
                            mutableStateOf(
                                if (isPrimaryBottomTab) PrimaryLayerMotion.IDLE_VISIBLE
                                else PrimaryLayerMotion.IDLE_HIDDEN
                            )
                        }
                        var layerATransitionToken by remember { mutableIntStateOf(0) }
                        var layerAAnimatedToken by remember { mutableIntStateOf(0) }
                        val layerAProgress = remember { Animatable(1f) }
                        var isTabCrossfading by remember { mutableStateOf(false) }

                        if (isPrimaryBottomTab != observedIsPrimary) {
                            val isBack = viewModel.navDirection.value == MainViewModel.NavigationDirection.BACK
                            val involvedModal = (secondaryScreen is ScreenState.Photoset ||
                                secondaryScreen is ScreenState.AddEditLink ||
                                observedSecondary is ScreenState.Photoset ||
                                observedSecondary is ScreenState.AddEditLink)
                            activeLayerAMotion = when {
                                !isPrimaryBottomTab && involvedModal -> PrimaryLayerMotion.HOLD_MODAL_EXIT
                                isPrimaryBottomTab && involvedModal -> PrimaryLayerMotion.HOLD_MODAL_ENTER
                                !isPrimaryBottomTab && !isBack -> PrimaryLayerMotion.EXIT_PARALLAX_LEFT
                                !isPrimaryBottomTab && isBack -> PrimaryLayerMotion.EXIT_SLIDE_RIGHT
                                isPrimaryBottomTab && isBack -> PrimaryLayerMotion.ENTER_PARALLAX_LEFT
                                else -> PrimaryLayerMotion.ENTER_SLIDE_RIGHT
                            }
                            layerATransitionToken++
                            observedIsPrimary = isPrimaryBottomTab
                        }
                        observedSecondary = secondaryScreen

                        LaunchedEffect(layerATransitionToken) {
                            if (layerATransitionToken > 0) {
                                val motion = activeLayerAMotion
                                val durationMs = when (motion) {
                                    PrimaryLayerMotion.EXIT_SLIDE_RIGHT -> AppMotion.SecondarySlideBackMs
                                    PrimaryLayerMotion.HOLD_MODAL_EXIT,
                                    PrimaryLayerMotion.HOLD_MODAL_ENTER -> AppMotion.ViewerZoomFadeEnterMs
                                    else -> AppMotion.SecondarySlideForwardMs
                                }
                                layerAProgress.snapTo(0f)
                                layerAAnimatedToken = layerATransitionToken
                                layerAProgress.animateTo(
                                    targetValue = 1f,
                                    animationSpec = tween(durationMillis = durationMs, easing = LinearEasing)
                                )
                                activeLayerAMotion = if (observedIsPrimary) {
                                    PrimaryLayerMotion.IDLE_VISIBLE
                                } else {
                                    PrimaryLayerMotion.IDLE_HIDDEN
                                }
                            }
                        }

                        val secondaryTransition = updateTransition(
                            targetState = secondaryScreen,
                            label = "secondary_screen_motion_transition"
                        )
                        val isLayerATransitioning = activeLayerAMotion != PrimaryLayerMotion.IDLE_VISIBLE &&
                            activeLayerAMotion != PrimaryLayerMotion.IDLE_HIDDEN
                        val isSecondaryTransitioning = secondaryTransition.currentState != secondaryTransition.targetState
                        val isAnyTransitionRunning = isLayerATransitioning || isSecondaryTransitioning || isTabCrossfading
                        SideEffect {
                            val settled = !isAnyTransitionRunning
                            if (screenTransitionSettledState.value != settled) {
                                screenTransitionSettledState.value = settled
                            }
                        }

                        val layerAZIndex = when (activeLayerAMotion) {
                            PrimaryLayerMotion.ENTER_SLIDE_RIGHT,
                            PrimaryLayerMotion.EXIT_SLIDE_RIGHT -> 2f
                            else -> 0f
                        }

                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(palette.bg)
                                .clipToBounds()
                                .let { if (isHazeEnabled) it.haze(hazeState) else it }
                        ) {
                            // Layer A: Persistent 5-Tab Host (Home, Directory, Onlyhaven, Kanime, Settings)
                            // Keeps all 5 tabs warm in memory with prominent directional GPU horizontal
                            // slide between tabs and synchronized parallax motion for secondary screens.
                            PersistentFiveTabHost(
                                viewModel = viewModel,
                                activeTab = lastActivePrimaryTab,
                                isForegroundTabLayer = isPrimaryBottomTab,
                                isLayerPlaced = activeLayerAMotion != PrimaryLayerMotion.IDLE_HIDDEN,
                                isTabDrawPassActive = startupWarmupState.isTabDrawPassActive,
                                onTabDrawPassComplete = viewModel::markTabDrawPassComplete,
                                onTabTransitionRunningChange = { isTabCrossfading = it },
                                backgroundColor = palette.bg,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .zIndex(layerAZIndex)
                                    .graphicsLayer {
                                        compositingStrategy = CompositingStrategy.Auto
                                        val rawT = when (activeLayerAMotion) {
                                            PrimaryLayerMotion.IDLE_VISIBLE,
                                            PrimaryLayerMotion.IDLE_HIDDEN -> 1f
                                            else -> if (layerAAnimatedToken != layerATransitionToken) 0f else layerAProgress.value
                                        }
                                        when (activeLayerAMotion) {
                                            PrimaryLayerMotion.IDLE_VISIBLE -> {
                                                translationX = 0f
                                                scaleX = 1f
                                                scaleY = 1f
                                                alpha = 1f
                                            }
                                            PrimaryLayerMotion.IDLE_HIDDEN -> {
                                                translationX = 0f
                                                scaleX = 1f
                                                scaleY = 1f
                                                alpha = 0f
                                            }
                                            PrimaryLayerMotion.HOLD_MODAL_EXIT -> {
                                                val eased = SmoothScreenTransitionEasing.transform(rawT)
                                                translationX = 0f
                                                val s = 1f - 0.015f * eased
                                                scaleX = s
                                                scaleY = s
                                                alpha = 1f - 0.35f * eased
                                            }
                                            PrimaryLayerMotion.HOLD_MODAL_ENTER -> {
                                                val eased = SmoothScreenTransitionEasing.transform(rawT)
                                                translationX = 0f
                                                val s = 0.985f + 0.015f * eased
                                                scaleX = s
                                                scaleY = s
                                                alpha = 0.65f + 0.35f * eased
                                            }
                                            PrimaryLayerMotion.EXIT_PARALLAX_LEFT -> {
                                                val slideT = SmoothScreenTransitionEasing.transform(rawT)
                                                translationX = -(size.width * AppMotion.SecondaryParallaxRatio) * slideT
                                                val s = 1f - (1f - AppMotion.SecondaryParallaxScale) * slideT
                                                scaleX = s
                                                scaleY = s
                                                alpha = 1f - FastOutLinearInEasing.transform(
                                                    (rawT * AppMotion.SecondarySlideForwardMs / AppMotion.SecondaryFadeOutForwardMs).coerceIn(0f, 1f)
                                                )
                                            }
                                            PrimaryLayerMotion.EXIT_SLIDE_RIGHT -> {
                                                val slideT = SmoothScreenTransitionEasing.transform(rawT)
                                                translationX = size.width * slideT
                                                scaleX = 1f
                                                scaleY = 1f
                                                alpha = 1f - FastOutLinearInEasing.transform(
                                                    (rawT * AppMotion.SecondarySlideBackMs / AppMotion.SecondaryFadeOutBackMs).coerceIn(0f, 1f)
                                                )
                                            }
                                            PrimaryLayerMotion.ENTER_PARALLAX_LEFT -> {
                                                val slideT = SmoothScreenTransitionEasing.transform(rawT)
                                                translationX = -(size.width * AppMotion.SecondaryParallaxRatio) * (1f - slideT)
                                                val s = AppMotion.SecondaryParallaxScale + (1f - AppMotion.SecondaryParallaxScale) * slideT
                                                scaleX = s
                                                scaleY = s
                                                alpha = LinearOutSlowInEasing.transform(
                                                    (rawT * AppMotion.SecondarySlideForwardMs / AppMotion.SecondaryFadeInMs).coerceIn(0f, 1f)
                                                )
                                            }
                                            PrimaryLayerMotion.ENTER_SLIDE_RIGHT -> {
                                                val slideT = SmoothScreenTransitionEasing.transform(rawT)
                                                translationX = size.width * (1f - slideT)
                                                scaleX = 1f
                                                scaleY = 1f
                                                alpha = LinearOutSlowInEasing.transform(
                                                    (rawT * AppMotion.SecondarySlideForwardMs / AppMotion.SecondaryFadeInMs).coerceIn(0f, 1f)
                                                )
                                            }
                                        }
                                    }
                            )

                            // Layer B: Secondary / Detail / Modal Screens
                            // Group B & C: Horizontal slide + depth parallax
                            // Group D1 (Photoset): Zoom-Fade so it never clashes with HorizontalPager
                            // Group D2 (AddEditLink): Subtle vertical sheet-style rise
                            secondaryTransition.AnimatedContent(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .zIndex(1f),
                                transitionSpec = {
                                    val latestDirection = viewModel.navDirection.value
                                    val isBack = latestDirection == MainViewModel.NavigationDirection.BACK
                                    val enteringPhotoset = targetState is ScreenState.Photoset
                                    val exitingPhotoset = initialState is ScreenState.Photoset
                                    val enteringForm = targetState is ScreenState.AddEditLink
                                    val exitingForm = initialState is ScreenState.AddEditLink

                                    val transform = when {
                                        initialState == null && targetState == null -> {
                                            EnterTransition.None togetherWith ExitTransition.None
                                        }
                                        // Group D1: Photoset fullscreen viewer — Zoom-Fade
                                        enteringPhotoset -> {
                                            (scaleIn(
                                                initialScale = AppMotion.ViewerScaleStart,
                                                animationSpec = tween(AppMotion.ViewerZoomFadeEnterMs, easing = SmoothScreenTransitionEasing)
                                            ) + fadeIn(
                                                animationSpec = tween(AppMotion.ViewerZoomFadeEnterMs, easing = LinearOutSlowInEasing)
                                            )).togetherWith(
                                                if (initialState == null) ExitTransition.None
                                                else fadeOut(animationSpec = tween(180, easing = FastOutLinearInEasing))
                                            ).apply { targetContentZIndex = 1f }
                                        }
                                        exitingPhotoset -> {
                                            (if (targetState == null) EnterTransition.None
                                            else fadeIn(animationSpec = tween(180, easing = LinearOutSlowInEasing)))
                                                .togetherWith(
                                                    scaleOut(
                                                        targetScale = AppMotion.ViewerScaleStart,
                                                        animationSpec = tween(AppMotion.ViewerZoomFadeExitMs, easing = SmoothScreenTransitionEasing)
                                                    ) + fadeOut(
                                                        animationSpec = tween(AppMotion.ViewerZoomFadeExitMs, easing = FastOutLinearInEasing)
                                                    )
                                                ).apply { targetContentZIndex = 0f }
                                        }
                                        // Group D2: AddEditLink form — Subtle Vertical Rise
                                        enteringForm -> {
                                            (slideInVertically(
                                                animationSpec = tween(AppMotion.FormRiseEnterMs, easing = SmoothScreenTransitionEasing)
                                            ) { height -> (height * AppMotion.FormRiseOffsetFraction).toInt() } +
                                                fadeIn(animationSpec = tween(200, easing = LinearOutSlowInEasing)))
                                                .togetherWith(
                                                    if (initialState == null) ExitTransition.None
                                                    else fadeOut(animationSpec = tween(170, easing = FastOutLinearInEasing))
                                                ).apply { targetContentZIndex = 1f }
                                        }
                                        exitingForm -> {
                                            (if (targetState == null) EnterTransition.None
                                            else fadeIn(animationSpec = tween(190, easing = LinearOutSlowInEasing)))
                                                .togetherWith(
                                                    slideOutVertically(
                                                        animationSpec = tween(AppMotion.FormRiseExitMs, easing = SmoothScreenTransitionEasing)
                                                    ) { height -> (height * AppMotion.FormRiseOffsetFraction).toInt() } +
                                                        fadeOut(animationSpec = tween(160, easing = FastOutLinearInEasing))
                                                ).apply { targetContentZIndex = 0f }
                                        }
                                        // Group B & C: Primary -> Secondary
                                        initialState == null && targetState != null -> {
                                            if (isBack) {
                                                (slideInHorizontally(
                                                    animationSpec = tween(AppMotion.SecondarySlideForwardMs, easing = SmoothScreenTransitionEasing)
                                                ) { width -> -(width * AppMotion.SecondaryParallaxRatio).toInt() } +
                                                    fadeIn(animationSpec = tween(AppMotion.SecondaryFadeInMs, easing = LinearOutSlowInEasing)) +
                                                    scaleIn(
                                                        initialScale = AppMotion.SecondaryParallaxScale,
                                                        animationSpec = tween(AppMotion.SecondarySlideForwardMs, easing = SmoothScreenTransitionEasing)
                                                    ))
                                                    .togetherWith(ExitTransition.None)
                                                    .apply { targetContentZIndex = 0f }
                                            } else {
                                                (slideInHorizontally(
                                                    animationSpec = tween(AppMotion.SecondarySlideForwardMs, easing = SmoothScreenTransitionEasing)
                                                ) { width -> width } +
                                                    fadeIn(animationSpec = tween(AppMotion.SecondaryFadeInMs, easing = LinearOutSlowInEasing)))
                                                    .togetherWith(ExitTransition.None)
                                                    .apply { targetContentZIndex = 1f }
                                            }
                                        }
                                        // Group B & C: Secondary -> Primary
                                        initialState != null && targetState == null -> {
                                            if (isBack) {
                                                EnterTransition.None
                                                    .togetherWith(
                                                        slideOutHorizontally(
                                                            animationSpec = tween(AppMotion.SecondarySlideBackMs, easing = SmoothScreenTransitionEasing)
                                                        ) { width -> width } +
                                                            fadeOut(animationSpec = tween(AppMotion.SecondaryFadeOutBackMs, easing = FastOutLinearInEasing))
                                                    ).apply { targetContentZIndex = 0f }
                                            } else {
                                                EnterTransition.None
                                                    .togetherWith(
                                                        slideOutHorizontally(
                                                            animationSpec = tween(AppMotion.SecondarySlideForwardMs, easing = SmoothScreenTransitionEasing)
                                                        ) { width -> -(width * AppMotion.SecondaryParallaxRatio).toInt() } +
                                                            fadeOut(animationSpec = tween(AppMotion.SecondaryFadeOutForwardMs, easing = FastOutLinearInEasing)) +
                                                            scaleOut(
                                                                targetScale = AppMotion.SecondaryParallaxScale,
                                                                animationSpec = tween(AppMotion.SecondarySlideForwardMs, easing = SmoothScreenTransitionEasing)
                                                            )
                                                    ).apply { targetContentZIndex = 1f }
                                            }
                                        }
                                        // Group B & C: Secondary <-> Secondary (Back)
                                        isBack -> {
                                            (slideInHorizontally(
                                                animationSpec = tween(AppMotion.SecondarySlideForwardMs, easing = SmoothScreenTransitionEasing)
                                            ) { width -> -(width * AppMotion.SecondaryParallaxRatio).toInt() } +
                                                fadeIn(animationSpec = tween(AppMotion.SecondaryFadeInMs, easing = LinearOutSlowInEasing)) +
                                                scaleIn(
                                                    initialScale = AppMotion.SecondaryParallaxScale,
                                                    animationSpec = tween(AppMotion.SecondarySlideForwardMs, easing = SmoothScreenTransitionEasing)
                                                ))
                                                .togetherWith(
                                                    slideOutHorizontally(
                                                        animationSpec = tween(AppMotion.SecondarySlideBackMs, easing = SmoothScreenTransitionEasing)
                                                    ) { width -> width } +
                                                        fadeOut(animationSpec = tween(AppMotion.SecondaryFadeOutBackMs, easing = FastOutLinearInEasing))
                                                ).apply {
                                                    targetContentZIndex = 0f
                                                }
                                        }
                                        // Group B & C: Secondary <-> Secondary (Forward)
                                        else -> {
                                            (slideInHorizontally(
                                                animationSpec = tween(AppMotion.SecondarySlideForwardMs, easing = SmoothScreenTransitionEasing)
                                            ) { width -> width } +
                                                fadeIn(animationSpec = tween(AppMotion.SecondaryFadeInMs, easing = LinearOutSlowInEasing)))
                                                .togetherWith(
                                                    slideOutHorizontally(
                                                        animationSpec = tween(AppMotion.SecondarySlideForwardMs, easing = SmoothScreenTransitionEasing)
                                                    ) { width -> -(width * AppMotion.SecondaryParallaxRatio).toInt() } +
                                                        fadeOut(animationSpec = tween(AppMotion.SecondaryFadeOutForwardMs, easing = FastOutLinearInEasing)) +
                                                        scaleOut(
                                                            targetScale = AppMotion.SecondaryParallaxScale,
                                                            animationSpec = tween(AppMotion.SecondarySlideForwardMs, easing = SmoothScreenTransitionEasing)
                                                        )
                                                ).apply {
                                                    targetContentZIndex = 1f
                                                }
                                        }
                                    }
                                    transform.using(SizeTransform(clip = false))
                                }
                            ) { screen ->
                                if (screen == null) {
                                    Box(modifier = Modifier.fillMaxSize())
                                } else {
                                    val stateKey = remember(screen) { resolveSaveableStateKey(screen) }
                                    saveableStateHolder.SaveableStateProvider(key = stateKey) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .background(palette.bg)
                                                .graphicsLayer()
                                        ) {
                                            when (screen) {
                                                is ScreenState.Bookmarks -> BookmarksScreen(
                                                    viewModel = viewModel
                                                )
                                                is ScreenState.AddEditLink -> AddEditLinkScreen(viewModel, screen.linkId)
                                                is ScreenState.OnlyhavenCreatorDetails -> CreatorDetailsScreen(
                                                    viewModel = viewModel,
                                                    creator = screen.creator
                                                )
                                                is ScreenState.OnlyhavenSavedCreators -> SavedCreatorsScreen(
                                                    viewModel = viewModel
                                                )
                                                is ScreenState.OnlyhavenAccount -> OnlyhavenAccountScreen(
                                                    viewModel = viewModel,
                                                    onBack = { viewModel.navigateBack() }
                                                )
                                                is ScreenState.KanimeCatalog -> KanimeCatalogScreen(
                                                    viewModel = viewModel,
                                                    order = screen.order,
                                                    onBack = { viewModel.navigateBack() }
                                                )
                                                is ScreenState.KanimeEpisodes -> KanimeEpisodesScreen(
                                                    viewModel = viewModel,
                                                    item = screen.item
                                                )
                                                is ScreenState.CatalogFeed -> CatalogFeedScreen(
                                                    viewModel = viewModel,
                                                    catalogType = screen.type,
                                                    onBack = { viewModel.navigateBack() }
                                                )
                                                is ScreenState.StashSceneDetails -> StashSceneDetailsScreen(
                                                    viewModel = viewModel,
                                                    scene = screen.scene,
                                                    onBack = { viewModel.navigateBack() }
                                                )
                                                is ScreenState.Photoset -> PhotosetScreen(
                                                    viewModel = viewModel,
                                                    title = screen.title,
                                                    items = screen.items,
                                                    femalePerformers = screen.femalePerformers,
                                                    isJavStash = screen.isJavStash,
                                                    initialPreviewIndex = screen.initialPreviewIndex,
                                                    onBack = { viewModel.navigateBack() }
                                                )
                                                is ScreenState.HomeActor -> ActorScreen(
                                                    viewModel = viewModel,
                                                    performer = screen.performer,
                                                    onBack = { viewModel.navigateBack() }
                                                )
                                                is ScreenState.SexMexPerformer -> SexMexPerformerScreen(
                                                    viewModel = viewModel,
                                                    performer = screen.performer,
                                                    onBack = { viewModel.navigateBack() }
                                                )
                                                is ScreenState.PornhubPerformer -> PornhubPerformerScreen(
                                                    viewModel = viewModel,
                                                    performer = screen.performer,
                                                    onBack = { viewModel.navigateBack() }
                                                )
                                                is ScreenState.XhamsterPerformer -> XhamsterPerformerScreen(
                                                    viewModel = viewModel,
                                                    performer = screen.performer,
                                                    onBack = { viewModel.navigateBack() }
                                                )
                                                is ScreenState.HomeStudio -> StudioScreen(
                                                    viewModel = viewModel,
                                                    studioId = screen.studioId,
                                                    studioName = screen.studioName,
                                                    isJavStash = screen.isJavStash,
                                                    onBack = { viewModel.navigateBack() }
                                                )
                                                is ScreenState.HomeSearchScenes -> HomeSearchScenesScreen(
                                                    viewModel = viewModel,
                                                    query = screen.query,
                                                    isJavStash = screen.isJavStash,
                                                    onBack = { viewModel.navigateBack() }
                                                )
                                                is ScreenState.Saved -> SavedScreen(
                                                    viewModel = viewModel,
                                                    onBack = { viewModel.navigateBack() }
                                                )
                                                is ScreenState.History -> HistoryScreen(
                                                    viewModel = viewModel,
                                                    onBack = { viewModel.navigateBack() }
                                                )
                                                is ScreenState.Notifications -> NotificationsScreen(
                                                    viewModel = viewModel,
                                                    onBack = { viewModel.navigateBack() }
                                                )
                                                is ScreenState.Downloads -> DownloadsScreen(
                                                    viewModel = viewModel,
                                                    onBack = { viewModel.navigateBack() }
                                                )
                                                else -> Unit
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        val selectedTabId = remember(currentScreen) {
                            when (currentScreen) {
                                is ScreenState.Home,
                                is ScreenState.CatalogFeed,
                                is ScreenState.StashSceneDetails,
                                is ScreenState.Photoset,
                                is ScreenState.HomeActor,
                                is ScreenState.SexMexPerformer,
                                is ScreenState.PornhubPerformer,
                                is ScreenState.XhamsterPerformer,
                                is ScreenState.HomeStudio,
                                is ScreenState.HomeSearchScenes,
                                is ScreenState.Saved,
                                is ScreenState.History,
                                is ScreenState.Notifications -> "home"
                                is ScreenState.ActorStudio,
                                is ScreenState.Actors,
                                is ScreenState.ActorScenes,
                                is ScreenState.Studios,
                                is ScreenState.StudioScenes -> "actor_studio"
                                is ScreenState.Onlyhaven,
                                is ScreenState.OnlyhavenCreatorDetails,
                                is ScreenState.OnlyhavenSavedCreators,
                                is ScreenState.OnlyhavenAccount -> "onlyhaven"
                                is ScreenState.Kanime,
                                is ScreenState.KanimeCatalog,
                                is ScreenState.KanimeEpisodes -> "kanime"
                                is ScreenState.Settings -> "settings"
                                else -> ""
                            }
                        }

                        AnimatedVisibility(
                            visible = shouldShowBottomBar,
                            enter = slideInVertically(animationSpec = tween(300, easing = FastOutSlowInEasing)) { it } + fadeIn(animationSpec = tween(220)),
                            exit = slideOutVertically(animationSpec = tween(300, easing = FastOutSlowInEasing)) { it } + fadeOut(animationSpec = tween(220)),
                            modifier = Modifier.align(Alignment.BottomCenter)
                        ) {
                            LiquidGlassNavigationBar(
                                selectedId = selectedTabId,
                                hazeState = hazeState,
                                onItemSelected = { item ->
                                    viewModel.navigateTo(item.targetScreen)
                                },
                                onItemReselected = { item ->
                                    when (item.id) {
                                        "home" -> {
                                            if (currentScreen is ScreenState.ActorScenes ||
                                                currentScreen is ScreenState.StudioScenes ||
                                                currentScreen is ScreenState.CatalogFeed ||
                                                currentScreen is ScreenState.StashSceneDetails ||
                                                currentScreen is ScreenState.HomeActor ||
                                                currentScreen is ScreenState.SexMexPerformer ||
                                                currentScreen is ScreenState.PornhubPerformer ||
                                                currentScreen is ScreenState.XhamsterPerformer ||
                                                currentScreen is ScreenState.HomeStudio ||
                                                currentScreen is ScreenState.HomeSearchScenes ||
                                                currentScreen is ScreenState.Saved ||
                                                currentScreen is ScreenState.History ||
                                                currentScreen is ScreenState.Notifications ||
                                                currentScreen is ScreenState.Downloads
                                            ) {
                                                viewModel.navigateBack()
                                            } else {
                                                if (viewModel.searchQuery.value.isNotEmpty()) {
                                                    viewModel.searchQuery.value = ""
                                                }
                                                viewModel.triggerScrollToTop("home")
                                            }
                                        }
                                        "actor_studio" -> {
                                            if (currentScreen is ScreenState.ActorScenes ||
                                                currentScreen is ScreenState.StudioScenes
                                            ) {
                                                viewModel.navigateBack()
                                            } else {
                                                viewModel.triggerScrollToTop("actor_studio")
                                            }
                                        }
                                        "onlyhaven" -> {
                                            if (currentScreen is ScreenState.OnlyhavenCreatorDetails ||
                                                currentScreen is ScreenState.OnlyhavenSavedCreators ||
                                                currentScreen is ScreenState.OnlyhavenAccount
                                            ) {
                                                viewModel.navigateBack()
                                            } else {
                                                if (viewModel.onlyhavenSearchQuery.value.isNotEmpty()) {
                                                    viewModel.setOnlyhavenSearchQuery("")
                                                }
                                                viewModel.triggerScrollToTop("onlyhaven")
                                            }
                                        }
                                        "kanime" -> {
                                            if (currentScreen is ScreenState.KanimeCatalog ||
                                                currentScreen is ScreenState.KanimeEpisodes
                                            ) {
                                                viewModel.navigateBack()
                                            } else {
                                                if (viewModel.kanimeSearchQuery.value.isNotEmpty()) {
                                                    viewModel.setKanimeSearchQuery("")
                                                }
                                                viewModel.triggerScrollToTop("kanime")
                                            }
                                        }
                                    }
                                },
                                barHeightDp = currentSettings.navBarHeightDp,
                                transparency = currentSettings.navBarTransparency,
                                blurRadiusDp = currentSettings.navBarBlurDp,
                                activeTabBlurDp = currentSettings.navBarActiveTabBlurDp,
                                activeTabIntensity = currentSettings.navBarActiveTabIntensity
                            )
                        }

                        AnimatedVisibility(
                            visible = activeVideo != null,
                            enter = fadeIn(animationSpec = tween(240, easing = FastOutSlowInEasing)) +
                                    scaleIn(initialScale = 0.94f, animationSpec = tween(240, easing = FastOutSlowInEasing)),
                            exit = fadeOut(animationSpec = tween(200, easing = FastOutLinearInEasing)) +
                                    scaleOut(targetScale = 0.95f, animationSpec = tween(200, easing = FastOutLinearInEasing))
                        ) {
                            activeVideo?.let { video ->
                                GoPlayer(
                                    title = video.title,
                                    qualities = video.qualities,
                                    subtitles = video.subtitles,
                                    defaultHeaders = video.headers,
                                    initialPositionMs = video.initialPositionMs,
                                    startInLandscape = video.startInLandscape,
                                    startInVrMode = video.startInVrMode,
                                    exoPlayer = viewModel.sharedPlayerManager.getPlayer(),
                                    lockInlinePortrait = currentSettings.lockInlinePlayerPortrait,
                                    onClose = { viewModel.closeVideo() },
                                    onTerminateAll = { viewModel.terminateAllVideoPlayback() }
                                )
                            }
                        }

                        if (resolvingCardId == null && !isInPipMode) {
                            resolvingStatus?.let { statusText ->
                                BackHandler {
                                    viewModel.cancelVideoResolution()
                                }
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(DialogScrim)
                                        .clickable(
                                            interactionSource = remember { MutableInteractionSource() },
                                            indication = null
                                        ) {},
                                    contentAlignment = Alignment.Center
                                ) {
                                    Card(
                                        modifier = Modifier
                                            .widthIn(max = 320.dp)
                                            .padding(20.dp),
                                        shape = RoundedCornerShape(20.dp),
                                        colors = CardDefaults.cardColors(containerColor = palette.cardBg)
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(start = 22.dp, end = 22.dp, top = 22.dp, bottom = 14.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.spacedBy(14.dp)
                                        ) {
                                            Image(
                                                painter = painterResource(id = R.drawable.ic_app_icon_full),
                                                contentDescription = "App Icon",
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier
                                                    .size(54.dp)
                                                    .clip(CircleShape)
                                            )
                                            AppCircularLoadingIndicator(
                                                color = accent,
                                                trackColor = accent.copy(alpha = 0.16f),
                                                strokeWidth = 3.dp,
                                                modifier = Modifier.size(32.dp)
                                            )
                                            Text(
                                                text = statusText,
                                                color = palette.textSecondary,
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.Normal,
                                                textAlign = androidx.compose.ui.text.style.TextAlign.Center
                                            )
                                            TextButton(
                                                onClick = { viewModel.cancelVideoResolution() },
                                                modifier = Modifier.testTag("cancel_video_resolution_button")
                                            ) {
                                                Text(
                                                    text = "Cancel",
                                                    color = accent,
                                                    fontSize = 13.5.sp,
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        if (resolvingCardId == null && !isInPipMode) {
                            videoResolutionError?.let { errText ->
                                val settingsColors = com.example.ui.components.rememberSettingsColors()
                                com.example.ui.components.SettingsModalBottomSheet(
                                    title = "Stream Playback Error",
                                    subtitle = "Unable to resolve playable video stream",
                                    onDismissRequest = { viewModel.dismissVideoError() },
                                    colors = settingsColors,
                                    leadingAction = {
                                        Box(
                                            modifier = Modifier
                                                .size(38.dp)
                                                .clip(CircleShape)
                                                .background(settingsColors.danger.copy(alpha = 0.14f)),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = appIcon(AppIconRole.ERROR),
                                                contentDescription = null,
                                                tint = settingsColors.danger,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                    }
                                ) {
                                    com.example.ui.components.GroupedCard(
                                        colors = settingsColors,
                                        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 16.dp)
                                    ) {
                                        Text(
                                            text = errText,
                                            fontSize = 14.sp,
                                            lineHeight = 20.sp,
                                            color = settingsColors.textSecondary
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(14.dp))
                                    Button(
                                        onClick = { viewModel.dismissVideoError() },
                                        shape = CircleShape,
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = accent,
                                            contentColor = Color.White
                                        ),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .defaultMinSize(minHeight = 48.dp)
                                    ) {
                                        Text("OK", fontWeight = FontWeight.Bold, fontSize = 14.5.sp)
                                    }
                                }
                            }
                        }
                        if (!isInPipMode) {
                            activeSceneActionsTarget?.let { target ->
                                val savedCatalogScenes by viewModel.savedCatalogScenes.collectAsStateWithLifecycle()
                                val allSavedLinks by viewModel.allLinks.collectAsStateWithLifecycle()
                                val isTargetSceneSaved = remember(target.scene, savedCatalogScenes, allSavedLinks) {
                                    target.scene?.let { sc ->
                                        com.example.data.util.SceneSavePolicy.isSceneSaved(
                                            scene = sc,
                                            savedCatalogScenes = savedCatalogScenes,
                                            links = allSavedLinks
                                        )
                                    } == true
                                }
                                val savedCfg = landscapeLogoState.configs[target.logoStudioItem.key]
                                    ?: com.example.data.local.entity.defaultStudioLogoConfigFor(target.logoStudioItem.key)
                                val isLogoCurrentlyVisibleOnCard = currentSettings.logoOnLandscape && savedCfg.enabled
                                val effectiveInitialConfig = savedCfg.copy(
                                    enabled = isLogoCurrentlyVisibleOnCard
                                )
                                val downloadPrepState by viewModel.downloadPreparationState.collectAsStateWithLifecycle()
                                SceneCardStudioActionsBottomSheet(
                                    studioName = target.studioName,
                                    logoStudioItem = target.logoStudioItem,
                                    initialLogoConfig = effectiveInitialConfig,
                                    stashDbApiKey = if (target.logoStudioItem.isJavStash) {
                                        currentSettings.javstashApiKey.ifBlank { com.example.data.TestDefaults.JAVSTASH_KEY }
                                    } else {
                                        currentSettings.stashDbApiKey
                                    },
                                    isLogoVisibleOnCard = isLogoCurrentlyVisibleOnCard,
                                    isBetaTest = com.example.ui.theme.LocalBetaTestPrivacy.current,
                                    isSceneSaved = isTargetSceneSaved,
                                    onToggleSaveScene = target.scene?.let { sc ->
                                        {
                                            val wasSaved = isTargetSceneSaved
                                            viewModel.quickSaveHomeCatalogScene(sc)
                                            android.widget.Toast.makeText(
                                                context,
                                                if (wasSaved) "Removed from Saved" else "Added to Saved",
                                                android.widget.Toast.LENGTH_SHORT
                                            ).show()
                                            activeSceneActionsTarget = null
                                        }
                                    },
                                    onEnterDownloadStep = target.scene?.let { sc ->
                                        {
                                            viewModel.prepareSceneDownloadOptions(sc)
                                        }
                                    },
                                    onExitDownloadStep = {
                                        viewModel.cancelDownloadPreparation()
                                    },
                                    inlineDownloadContent = target.scene?.let { sc ->
                                        { onBackToMenu, onClose ->
                                            val displayTitle = remember(sc) {
                                                SavedSceneSortEngine.resolveDisplayedCardTitle(sc).ifBlank { sc.title }
                                            }
                                            com.example.ui.components.DownloadQualityPickerContent(
                                                sceneTitle = displayTitle,
                                                preparationState = downloadPrepState,
                                                onDismiss = {
                                                    viewModel.cancelDownloadPreparation()
                                                    onClose()
                                                },
                                                onRetry = {
                                                    viewModel.prepareSceneDownloadOptions(sc)
                                                },
                                                onOpenStreamLinks = {
                                                    viewModel.cancelDownloadPreparation()
                                                    onClose()
                                                    viewModel.navigateTo(ScreenState.StashSceneDetails(sc))
                                                },
                                                onOpenSettings = {
                                                    viewModel.cancelDownloadPreparation()
                                                    onClose()
                                                    viewModel.navigateTo(ScreenState.Settings)
                                                },
                                                onConfirmDownload = { selectedOption, allOptions ->
                                                    viewModel.cancelDownloadPreparation()
                                                    onClose()
                                                    viewModel.enqueuePreparedDownload(
                                                        scene = sc,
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
                                                        android.widget.Toast.makeText(
                                                            context,
                                                            msg,
                                                            android.widget.Toast.LENGTH_SHORT
                                                        ).show()
                                                    }
                                                },
                                                onConfirmAlbumClips = { parentOption, selectedClips ->
                                                    viewModel.cancelDownloadPreparation()
                                                    onClose()
                                                    viewModel.enqueueAlbumClipsDownload(
                                                        scene = sc,
                                                        parentOption = parentOption,
                                                        selectedClips = selectedClips
                                                    ) { queuedCount, skippedCount ->
                                                        val msg = when {
                                                            queuedCount == 0 -> "Selected clips are already in Downloads"
                                                            queuedCount == 1 && skippedCount == 0 -> "Queued 1 clip for sequential download"
                                                            skippedCount > 0 -> "Queued $queuedCount clip(s) ($skippedCount already in Downloads)"
                                                            else -> "Queued $queuedCount clips sequentially"
                                                        }
                                                        android.widget.Toast.makeText(
                                                            context,
                                                            msg,
                                                            android.widget.Toast.LENGTH_SHORT
                                                        ).show()
                                                    }
                                                },
                                                inlineStreamLinksContent = { onCloseStream ->
                                                    val currentStreams = remember(sc, allSavedLinks) {
                                                        viewModel.getEmbeddedStreamsForScene(sc)
                                                    }
                                                    var draftMagnetHD by remember(sc.id) { mutableStateOf(currentStreams.magnetHD) }
                                                    var draftMagnet4K by remember(sc.id) { mutableStateOf(currentStreams.magnet4K) }
                                                    var draftUrlHD by remember(sc.id) { mutableStateOf(currentStreams.urlHD) }
                                                    var draftUrl4K by remember(sc.id) { mutableStateOf(currentStreams.url4K) }
                                                    var draftMagnetVR by remember(sc.id) { mutableStateOf(currentStreams.magnetVR) }
                                                    var draftUrlVR by remember(sc.id) { mutableStateOf(currentStreams.urlVR) }

                                                    com.example.ui.components.StreamLinksSheetContent(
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
                                                        onCancel = onCloseStream,
                                                        onSave = {
                                                            val updated = com.example.ui.EmbeddedSceneStreams(
                                                                magnetHD = draftMagnetHD.trim(),
                                                                magnet4K = draftMagnet4K.trim(),
                                                                urlHD = draftUrlHD.trim(),
                                                                url4K = draftUrl4K.trim(),
                                                                magnetVR = draftMagnetVR.trim(),
                                                                urlVR = draftUrlVR.trim()
                                                            )
                                                            viewModel.saveSceneWithEmbeddedStreams(sc, updated)
                                                            onCloseStream()
                                                            android.widget.Toast.makeText(
                                                                context,
                                                                "Stream links saved",
                                                                android.widget.Toast.LENGTH_SHORT
                                                            ).show()
                                                        },
                                                        applyHorizontalPadding = false
                                                    )
                                                },
                                                onBackToMenu = onBackToMenu,
                                                applyHorizontalPadding = false
                                            )
                                        }
                                    },
                                    removableCatalogTitle = target.catalogTitle,
                                    onRemoveCatalogue = target.catalogId?.takeIf { it.isNotBlank() }?.let { cid ->
                                        {
                                            val animatedHandler = target.onRequestRemoveCatalogue
                                            activeSceneActionsTarget = null
                                            if (animatedHandler != null) {
                                                animatedHandler(cid)
                                            } else {
                                                viewModel.deleteManagedCatalogue(cid)
                                            }
                                            android.widget.Toast.makeText(
                                                context,
                                                target.catalogTitle?.takeIf { it.isNotBlank() }?.let {
                                                    "Removed \"$it\" catalogue"
                                                } ?: "Catalogue removed",
                                                android.widget.Toast.LENGTH_SHORT
                                            ).show()
                                        }
                                    },
                                    onSaveLogoConfig = { updatedConfig ->
                                        val updatedMap = landscapeLogoState.configs.toMutableMap()
                                        val nextLogoOnLandscape = if (updatedConfig.enabled) {
                                            true
                                        } else {
                                            currentSettings.logoOnLandscape
                                        }
                                        if (updatedConfig.isDefaultFor(target.logoStudioItem.key)) {
                                            updatedMap.remove(target.logoStudioItem.key)
                                        } else if (!nextLogoOnLandscape && !updatedConfig.enabled && !updatedMap.containsKey(target.logoStudioItem.key)) {
                                            // Keep map untouched when global Logo on Landscape remains Off
                                        } else {
                                            updatedMap[target.logoStudioItem.key] = updatedConfig
                                        }
                                        viewModel.updateSettings(
                                            currentSettings.copy(
                                                logoOnLandscape = nextLogoOnLandscape,
                                                studioLogoConfigsJson = com.example.data.local.entity.serializeStudioLogoConfigs(updatedMap)
                                            )
                                        )
                                        activeSceneActionsTarget = null
                                    },
                                    onConfirmBlockStudio = {
                                        viewModel.blockStudio(
                                            studioId = target.studioId,
                                            studioName = target.studioName
                                        )
                                        android.widget.Toast.makeText(
                                            context,
                                            "${target.studioName} blocked",
                                            android.widget.Toast.LENGTH_SHORT
                                        ).show()
                                        activeSceneActionsTarget = null
                                    },
                                    onDismiss = {
                                        viewModel.cancelDownloadPreparation()
                                        activeSceneActionsTarget = null
                                    }
                                )
                            }

                            activeStudioLogoSheetTarget?.let { targetStudio ->
                                val savedConfig = landscapeLogoState.configs[targetStudio.key]
                                    ?: com.example.data.local.entity.defaultStudioLogoConfigFor(targetStudio.key)
                                val effectiveInitialConfig = savedConfig.copy(
                                    enabled = currentSettings.logoOnLandscape && savedConfig.enabled
                                )
                                StudioLogoCustomizerBottomSheet(
                                    studioItem = targetStudio,
                                    initialConfig = effectiveInitialConfig,
                                    stashDbApiKey = if (targetStudio.isJavStash) {
                                        currentSettings.javstashApiKey.ifBlank { com.example.data.TestDefaults.JAVSTASH_KEY }
                                    } else {
                                        currentSettings.stashDbApiKey
                                    },
                                    isBetaTest = com.example.ui.theme.LocalBetaTestPrivacy.current,
                                    onDismiss = { activeStudioLogoSheetTarget = null },
                                    onSave = { updatedConfig ->
                                        val updatedMap = landscapeLogoState.configs.toMutableMap()
                                        val nextLogoOnLandscape = if (updatedConfig.enabled) {
                                            true
                                        } else {
                                            currentSettings.logoOnLandscape
                                        }
                                        if (updatedConfig.isDefaultFor(targetStudio.key)) {
                                            updatedMap.remove(targetStudio.key)
                                        } else if (!nextLogoOnLandscape && !updatedConfig.enabled && !updatedMap.containsKey(targetStudio.key)) {
                                            // Keep map untouched when global Logo on Landscape remains Off
                                        } else {
                                            updatedMap[targetStudio.key] = updatedConfig
                                        }
                                        viewModel.updateSettings(
                                            currentSettings.copy(
                                                logoOnLandscape = nextLogoOnLandscape,
                                                studioLogoConfigsJson = com.example.data.local.entity.serializeStudioLogoConfigs(updatedMap)
                                            )
                                        )
                                        activeStudioLogoSheetTarget = null
                                    }
                                )
                            }
                        }
                    }
                }
    }
    }
}

private enum class PrimaryLayerMotion {
    IDLE_VISIBLE,
    IDLE_HIDDEN,
    HOLD_MODAL_EXIT,
    HOLD_MODAL_ENTER,
    EXIT_PARALLAX_LEFT,
    EXIT_SLIDE_RIGHT,
    ENTER_PARALLAX_LEFT,
    ENTER_SLIDE_RIGHT
}

private enum class TabSlotRole {
    IDLE_ACTIVE,
    INCOMING,
    OUTGOING,
    WARMUP_PRIMING,
    HIDDEN
}

private fun primaryTabSpatialIndex(tab: ScreenState): Int = when (tab) {
    is ScreenState.Home -> 0
    is ScreenState.ActorStudio,
    is ScreenState.Actors,
    is ScreenState.ActorScenes,
    is ScreenState.Studios,
    is ScreenState.StudioScenes -> 1
    is ScreenState.Onlyhaven -> 2
    is ScreenState.Kanime -> 3
    is ScreenState.Settings -> 4
    else -> 0
}

@Composable
private fun PersistentFiveTabHost(
    viewModel: MainViewModel,
    activeTab: ScreenState,
    isForegroundTabLayer: Boolean,
    isLayerPlaced: Boolean,
    isTabDrawPassActive: Boolean,
    onTabDrawPassComplete: () -> Unit,
    onTabTransitionRunningChange: (Boolean) -> Unit,
    backgroundColor: Color,
    modifier: Modifier = Modifier
) {
    var displayedTab by remember { mutableStateOf(activeTab) }
    var outgoingTab by remember { mutableStateOf<ScreenState?>(null) }
    var slideDirection by remember { mutableIntStateOf(1) }
    var tabTransitionToken by remember { mutableIntStateOf(0) }
    var tabAnimatedToken by remember { mutableIntStateOf(0) }
    val tabProgress = remember { Animatable(1f) }
    var wasForeground by remember { mutableStateOf(isForegroundTabLayer) }

    // Frame-driven GPU draw-pass priming for hidden tabs (1..4) behind the opaque LoadingScreen curtain.
    // Because hidden tabs normally skip placeRelative(), priming each tab for 2 VSYNC frames guarantees
    // every tab builds its RenderNode & compiles Skia/Vulkan shaders before the user ever taps it.
    var primingTabIndex by remember { mutableIntStateOf(-1) }
    val latestOnTabDrawPassComplete by rememberUpdatedState(onTabDrawPassComplete)
    LaunchedEffect(isTabDrawPassActive) {
        if (!isTabDrawPassActive) {
            primingTabIndex = -1
            return@LaunchedEffect
        }
        // Let Home (tab 0) complete its first real draw pass
        repeat(2) { withFrameNanos { } }
        for (tabIndex in 1..4) {
            primingTabIndex = tabIndex
            repeat(2) { withFrameNanos { } }
        }
        primingTabIndex = -1
        latestOnTabDrawPassComplete()
    }

    if (activeTab != displayedTab) {
        if (isForegroundTabLayer && wasForeground) {
            val fromIndex = primaryTabSpatialIndex(displayedTab)
            val toIndex = primaryTabSpatialIndex(activeTab)
            slideDirection = if (toIndex >= fromIndex) 1 else -1
            outgoingTab = displayedTab
            displayedTab = activeTab
            tabTransitionToken++
        } else {
            outgoingTab = null
            displayedTab = activeTab
            tabAnimatedToken = tabTransitionToken
        }
    } else if (!isForegroundTabLayer && outgoingTab != null) {
        outgoingTab = null
        tabAnimatedToken = tabTransitionToken
    }
    wasForeground = isForegroundTabLayer

    val isCurrentlyTransitioning = outgoingTab != null
    SideEffect {
        onTabTransitionRunningChange(isCurrentlyTransitioning)
    }

    LaunchedEffect(tabTransitionToken) {
        if (tabTransitionToken > 0 && outgoingTab != null) {
            tabProgress.snapTo(0f)
            tabAnimatedToken = tabTransitionToken
            try {
                tabProgress.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(
                        durationMillis = AppMotion.TabSlideDurationMs,
                        easing = LinearEasing
                    )
                )
            } finally {
                // Only clear outgoingTab when this animation is still the latest active token
                if (tabAnimatedToken == tabTransitionToken) {
                    outgoingTab = null
                }
            }
        }
    }

    fun resolveRole(slotIndex: Int, matchesDisplayed: Boolean, matchesOutgoing: Boolean): TabSlotRole {
        if (!isLayerPlaced) return TabSlotRole.HIDDEN
        val isTransitioning = outgoingTab != null
        return when {
            !isTransitioning && matchesDisplayed -> TabSlotRole.IDLE_ACTIVE
            isTransitioning && matchesDisplayed -> TabSlotRole.INCOMING
            isTransitioning && matchesOutgoing -> TabSlotRole.OUTGOING
            !isTransitioning && isTabDrawPassActive && primingTabIndex == slotIndex -> TabSlotRole.WARMUP_PRIMING
            else -> TabSlotRole.HIDDEN
        }
    }

    val readTabRawProgress: () -> Float = {
        if (outgoingTab == null) 1f
        else if (tabAnimatedToken != tabTransitionToken) 0f
        else tabProgress.value
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(backgroundColor)
    ) {
        PersistentTabLayerSlot(
            role = resolveRole(
                slotIndex = 0,
                matchesDisplayed = displayedTab is ScreenState.Home,
                matchesOutgoing = outgoingTab is ScreenState.Home
            ),
            slideDirection = slideDirection,
            readProgress = readTabRawProgress,
            backgroundColor = backgroundColor
        ) {
            HomeScreen(
                viewModel = viewModel,
                screen = ScreenState.Home
            )
        }

        PersistentTabLayerSlot(
            role = resolveRole(
                slotIndex = 1,
                matchesDisplayed = displayedTab is ScreenState.ActorStudio ||
                    displayedTab is ScreenState.Actors ||
                    displayedTab is ScreenState.ActorScenes ||
                    displayedTab is ScreenState.Studios ||
                    displayedTab is ScreenState.StudioScenes,
                matchesOutgoing = outgoingTab is ScreenState.ActorStudio ||
                    outgoingTab is ScreenState.Actors ||
                    outgoingTab is ScreenState.ActorScenes ||
                    outgoingTab is ScreenState.Studios ||
                    outgoingTab is ScreenState.StudioScenes
            ),
            slideDirection = slideDirection,
            readProgress = readTabRawProgress,
            backgroundColor = backgroundColor
        ) {
            ActorStudioScreen(
                viewModel = viewModel
            )
        }

        PersistentTabLayerSlot(
            role = resolveRole(
                slotIndex = 2,
                matchesDisplayed = displayedTab is ScreenState.Onlyhaven,
                matchesOutgoing = outgoingTab is ScreenState.Onlyhaven
            ),
            slideDirection = slideDirection,
            readProgress = readTabRawProgress,
            backgroundColor = backgroundColor
        ) {
            OnlyhavenScreen(
                viewModel = viewModel
            )
        }

        PersistentTabLayerSlot(
            role = resolveRole(
                slotIndex = 3,
                matchesDisplayed = displayedTab is ScreenState.Kanime,
                matchesOutgoing = outgoingTab is ScreenState.Kanime
            ),
            slideDirection = slideDirection,
            readProgress = readTabRawProgress,
            backgroundColor = backgroundColor
        ) {
            KanimeScreen(
                viewModel = viewModel
            )
        }

        PersistentTabLayerSlot(
            role = resolveRole(
                slotIndex = 4,
                matchesDisplayed = displayedTab is ScreenState.Settings,
                matchesOutgoing = outgoingTab is ScreenState.Settings
            ),
            slideDirection = slideDirection,
            readProgress = readTabRawProgress,
            backgroundColor = backgroundColor
        ) {
            SettingsScreen(viewModel = viewModel)
        }
    }
}

@Composable
private fun PersistentTabLayerSlot(
    role: TabSlotRole,
    slideDirection: Int,
    readProgress: () -> Float,
    backgroundColor: Color,
    content: @Composable () -> Unit
) {
    val shouldPlace = role != TabSlotRole.HIDDEN
    val slotZIndex = when (role) {
        TabSlotRole.IDLE_ACTIVE -> 1f
        TabSlotRole.INCOMING -> 2f
        TabSlotRole.OUTGOING -> 0f
        TabSlotRole.WARMUP_PRIMING -> -1f
        TabSlotRole.HIDDEN -> 0f
    }

    // Measure and compose every primary tab at full size so LazyLists, Pagers & Coil caches
    // stay warm, while gliding directionally across the full viewport width on the GPU.
    Box(
        modifier = Modifier
            .zIndex(slotZIndex)
            .layout { measurable, constraints ->
                val placeable = measurable.measure(constraints)
                layout(placeable.width, placeable.height) {
                    if (shouldPlace) {
                        placeable.placeRelative(0, 0)
                    }
                }
            }
            .fillMaxSize()
            .graphicsLayer {
                compositingStrategy = if (role == TabSlotRole.WARMUP_PRIMING) {
                    CompositingStrategy.Offscreen
                } else {
                    CompositingStrategy.Auto
                }
                when (role) {
                    TabSlotRole.IDLE_ACTIVE, TabSlotRole.HIDDEN -> {
                        translationX = 0f
                        scaleX = 1f
                        scaleY = 1f
                        alpha = 1f
                    }
                    TabSlotRole.WARMUP_PRIMING -> {
                        translationX = 0f
                        scaleX = 1f
                        scaleY = 1f
                        alpha = 0.005f
                    }
                    TabSlotRole.INCOMING -> {
                        val rawT = readProgress()
                        val eased = SmoothScreenTransitionEasing.transform(rawT)
                        translationX = slideDirection * size.width * (1f - eased)
                        scaleX = 1f
                        scaleY = 1f
                        val fadeInT = LinearOutSlowInEasing.transform((rawT * 1.45f).coerceIn(0f, 1f))
                        alpha = AppMotion.TabIncomingAlphaStart + (1f - AppMotion.TabIncomingAlphaStart) * fadeInT
                    }
                    TabSlotRole.OUTGOING -> {
                        val rawT = readProgress()
                        val eased = SmoothScreenTransitionEasing.transform(rawT)
                        translationX = -slideDirection * (size.width * AppMotion.TabOutgoingParallaxRatio) * eased
                        val s = 1f - (1f - AppMotion.TabOutgoingScaleEnd) * eased
                        scaleX = s
                        scaleY = s
                        val fadeOutT = (rawT * AppMotion.TabSlideDurationMs / AppMotion.TabFadeOutDurationMs).coerceIn(0f, 1f)
                        alpha = 1f - FastOutLinearInEasing.transform(fadeOutT)
                    }
                }
            }
            .background(backgroundColor)
    ) {
        content()
    }
}

