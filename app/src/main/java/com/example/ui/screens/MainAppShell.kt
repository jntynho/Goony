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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.zIndex
import androidx.compose.ui.platform.LocalContext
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
import com.example.ui.components.GoPlayer
import com.example.ui.components.HorizontalBubbleLoadingAnimation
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
    val onRequestSceneCardActions: ((studioId: String?, studioName: String, logoStudioName: String, logoUrl: String?, coverUrl: String?, isJavStash: Boolean, cardAspectRatio: Float) -> Unit)? = null
)

private data class SceneCardActionsTarget(
    val studioId: String?,
    val studioName: String,
    val logoStudioItem: CustomizableCatalogStudio
)

val LocalLandscapeLogoState = compositionLocalOf { LandscapeLogoOverlayState() }

private val SmoothScreenTransitionEasing = androidx.compose.animation.core.CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainAppShell(viewModel: MainViewModel) {
    val palette = LocalVaultPalette.current
    val accent = LocalAccentColor.current
    val coroutineScope = rememberCoroutineScope()
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val hazeState = remember { HazeState() }

    val currentScreen by viewModel.screenState.collectAsStateWithLifecycle()
    val navDirection by viewModel.navDirection.collectAsStateWithLifecycle()
    val activeVideo by viewModel.activeVideo.collectAsStateWithLifecycle()
    val resolvingStatus by viewModel.resolvingVideoStatus.collectAsStateWithLifecycle()
    val resolvingCardId by viewModel.resolvingCardId.collectAsStateWithLifecycle()
    val videoResolutionError by viewModel.videoResolutionError.collectAsStateWithLifecycle()
    val currentSettings by viewModel.settings.collectAsStateWithLifecycle()
    val activeInlineVideo by viewModel.activeInlineVideo.collectAsStateWithLifecycle()
    val activeSettingsSection by viewModel.activeSettingsSection.collectAsStateWithLifecycle()
    val allActors by viewModel.allActors.collectAsStateWithLifecycle()
    val savedActorIndex = remember(allActors) { com.example.data.util.ActorLookupIndex(allActors) }

    val context = LocalContext.current
    val activity = context as? ComponentActivity
    var isInPipMode by remember { mutableStateOf(activity?.isInPictureInPictureMode == true) }
    val currentActiveVideo by rememberUpdatedState(activeVideo)
    val currentActiveInlineVideo by rememberUpdatedState(activeInlineVideo)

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
    BackHandler(enabled = activeVideo != null || drawerState.isOpen || currentScreen !is ScreenState.Home) {
        if (activeVideo != null) {
            viewModel.closeVideo()
        } else if (drawerState.isOpen) {
            coroutineScope.launch { drawerState.close() }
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
            onRequestSceneCardActions = { studioId, studioName, logoStudioName, logoUrl, coverUrl, isJavStash, cardAspectRatio ->
                val cleanBlockName = studioName.trim().ifEmpty { logoStudioName.trim() }
                val logoItem = buildLogoItem(
                    logoStudioName.ifBlank { cleanBlockName },
                    logoUrl,
                    coverUrl,
                    isJavStash,
                    cardAspectRatio
                )
                if (cleanBlockName.isNotEmpty() && logoItem != null) {
                    activeSceneActionsTarget = SceneCardActionsTarget(
                        studioId = studioId,
                        studioName = cleanBlockName,
                        logoStudioItem = logoItem
                    )
                }
            }
        )
    }

    com.example.ui.components.ProvideSharedShimmer {
    CompositionLocalProvider(
        LocalHazeState provides hazeState,
        LocalLandscapeLogoState provides landscapeLogoState,
        com.example.ui.components.LocalCardEdgeEffectEnabled provides currentSettings.edgeEffectEnabled,
        com.example.ui.components.LocalSavedActorIndex provides savedActorIndex
    ) {
        ModalNavigationDrawer(
            drawerState = drawerState,
            gesturesEnabled = drawerState.isOpen && activeVideo == null && !isInPipMode,
            scrimColor = Color.Black.copy(alpha = 0.5f),
            drawerContent = {
                    ModalDrawerSheet(
                        drawerContainerColor = palette.cardBg,
                        drawerContentColor = palette.textPrimary,
                        modifier = Modifier.width(280.dp)
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 24.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Image(
                                    painter = painterResource(id = R.drawable.ic_app_icon_full),
                                    contentDescription = "Goony Logo",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(38.dp)
                                        .clip(CircleShape)
                                )
                                Text("Goony", fontWeight = FontWeight.Bold, fontSize = 20.sp, color = palette.textPrimary)
                            }

                            Spacer(modifier = Modifier.height(24.dp))
                            HorizontalDivider(color = palette.border)
                            Spacer(modifier = Modifier.height(12.dp))

                            val drawerItemColors = NavigationDrawerItemDefaults.colors(
                                selectedContainerColor = accent.copy(alpha = 0.18f),
                                selectedTextColor = accent,
                                selectedIconColor = accent,
                                unselectedTextColor = palette.textPrimary,
                                unselectedIconColor = palette.textSecondary
                            )

                            @Composable
                            fun VaultDrawerItem(
                                label: String,
                                iconRole: AppIconRole? = null,
                                brandIconRes: Int? = null,
                                selected: Boolean,
                                targetScreen: ScreenState
                            ) {
                                NavigationDrawerItem(
                                    icon = {
                                        if (iconRole != null) {
                                            Icon(
                                                imageVector = appIcon(iconRole, isActive = selected),
                                                contentDescription = label,
                                                modifier = Modifier.size(22.dp)
                                            )
                                        } else if (brandIconRes != null) {
                                            Icon(
                                                painter = painterResource(id = brandIconRes),
                                                contentDescription = label,
                                                modifier = Modifier.size(22.dp)
                                            )
                                        }
                                    },
                                    label = {
                                        Text(
                                            text = label,
                                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                                        )
                                    },
                                    selected = selected,
                                    onClick = {
                                        viewModel.navigateTo(targetScreen)
                                        coroutineScope.launch { drawerState.close() }
                                    },
                                    colors = drawerItemColors,
                                    shape = CircleShape,
                                    modifier = Modifier.padding(vertical = 2.dp)
                                )
                            }

                            VaultDrawerItem(
                                label = "Home",
                                iconRole = AppIconRole.HOME,
                                selected = currentScreen is ScreenState.Home,
                                targetScreen = ScreenState.Home
                            )

                            VaultDrawerItem(
                                label = "History",
                                iconRole = AppIconRole.HISTORY,
                                selected = currentScreen is ScreenState.History,
                                targetScreen = ScreenState.History
                            )

                            VaultDrawerItem(
                                label = "Actors",
                                iconRole = AppIconRole.ACTOR,
                                selected = currentScreen is ScreenState.Actors || currentScreen is ScreenState.ActorScenes,
                                targetScreen = ScreenState.Actors
                            )

                            VaultDrawerItem(
                                label = "Studios",
                                iconRole = AppIconRole.STUDIO,
                                selected = currentScreen is ScreenState.Studios || currentScreen is ScreenState.StudioScenes,
                                targetScreen = ScreenState.Studios
                            )

                            VaultDrawerItem(
                                label = "Onlyhaven",
                                brandIconRes = R.drawable.ic_onlyhaven,
                                selected = currentScreen is ScreenState.Onlyhaven ||
                                    currentScreen is ScreenState.OnlyhavenCreatorDetails ||
                                    currentScreen is ScreenState.OnlyhavenSavedCreators,
                                targetScreen = ScreenState.Onlyhaven
                            )

                            VaultDrawerItem(
                                label = "Kanime",
                                brandIconRes = R.drawable.ic_kanime,
                                selected = currentScreen is ScreenState.Kanime ||
                                    currentScreen is ScreenState.KanimeCatalog ||
                                    currentScreen is ScreenState.KanimeEpisodes,
                                targetScreen = ScreenState.Kanime
                            )

                            Spacer(modifier = Modifier.weight(1f))
                            HorizontalDivider(color = palette.border)
                            Spacer(modifier = Modifier.height(12.dp))

                            VaultDrawerItem(
                                label = "Settings",
                                iconRole = AppIconRole.SETTINGS,
                                selected = currentScreen is ScreenState.Settings,
                                targetScreen = ScreenState.Settings
                            )
                        }
                    }
                }
            ) {
                Scaffold(
                    containerColor = palette.bg,
                    contentWindowInsets = WindowInsets(0, 0, 0, 0)
                ) { _ ->
                    Box(
                        modifier = Modifier.fillMaxSize()
                    ) {
                        val openDrawerLambda = remember(coroutineScope, drawerState) {
                            {
                                coroutineScope.launch { drawerState.open() }
                                Unit
                            }
                        }

                        val saveableStateHolder = androidx.compose.runtime.saveable.rememberSaveableStateHolder()

                        fun resolveSaveableStateKey(screen: ScreenState): String = when (screen) {
                            is ScreenState.Actors, is ScreenState.ActorScenes -> "ActorsManagement"
                            is ScreenState.Studios, is ScreenState.StudioScenes -> "StudiosManagement"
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
                            currentScreen !is ScreenState.Kanime &&
                            currentScreen !is ScreenState.KanimeCatalog &&
                            currentScreen !is ScreenState.KanimeEpisodes &&
                            !isSettingsSubScreen

                        val isHazeEnabled = shouldShowBottomBar && currentSettings.navBarBlurDp > 0

                        val isPrimaryBottomTab = currentScreen is ScreenState.Home ||
                            currentScreen is ScreenState.Actors ||
                            currentScreen is ScreenState.ActorScenes ||
                            currentScreen is ScreenState.Studios ||
                            currentScreen is ScreenState.StudioScenes ||
                            currentScreen is ScreenState.Onlyhaven ||
                            currentScreen is ScreenState.Settings

                        var lastActivePrimaryTab by remember { mutableStateOf<ScreenState>(ScreenState.Home) }
                        if (isPrimaryBottomTab) {
                            lastActivePrimaryTab = when (currentScreen) {
                                is ScreenState.Actors, is ScreenState.ActorScenes -> ScreenState.Actors
                                is ScreenState.Studios, is ScreenState.StudioScenes -> ScreenState.Studios
                                is ScreenState.Onlyhaven -> ScreenState.Onlyhaven
                                is ScreenState.Settings -> ScreenState.Settings
                                else -> ScreenState.Home
                            }
                        }

                        val secondaryScreen: ScreenState? = if (isPrimaryBottomTab) null else currentScreen

                        var observedIsPrimary by remember { mutableStateOf(isPrimaryBottomTab) }
                        var activeLayerAMotion by remember {
                            mutableStateOf(
                                if (isPrimaryBottomTab) PrimaryLayerMotion.IDLE_VISIBLE
                                else PrimaryLayerMotion.IDLE_HIDDEN
                            )
                        }
                        var layerATransitionToken by remember { mutableIntStateOf(0) }
                        var layerAAnimatedToken by remember { mutableIntStateOf(0) }
                        val layerAProgress = remember { Animatable(1f) }

                        if (isPrimaryBottomTab != observedIsPrimary) {
                            val isBack = viewModel.navDirection.value == MainViewModel.NavigationDirection.BACK
                            activeLayerAMotion = when {
                                !isPrimaryBottomTab && !isBack -> PrimaryLayerMotion.EXIT_PARALLAX_LEFT
                                !isPrimaryBottomTab && isBack -> PrimaryLayerMotion.EXIT_SLIDE_RIGHT
                                isPrimaryBottomTab && isBack -> PrimaryLayerMotion.ENTER_PARALLAX_LEFT
                                else -> PrimaryLayerMotion.ENTER_SLIDE_RIGHT
                            }
                            layerATransitionToken++
                            observedIsPrimary = isPrimaryBottomTab
                        }

                        LaunchedEffect(layerATransitionToken) {
                            if (layerATransitionToken > 0) {
                                val motion = activeLayerAMotion
                                val durationMs = if (motion == PrimaryLayerMotion.EXIT_SLIDE_RIGHT) 260 else 280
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
                            // Layer A: Persistent 5-Tab Host (Home, Actors, Studios, Onlyhaven, Settings)
                            // Keeps all 5 tabs warm in memory while restoring full GPU-accelerated
                            // horizontal slide + parallax + scale + fade screen transitions.
                            PersistentFiveTabHost(
                                viewModel = viewModel,
                                activeTab = lastActivePrimaryTab,
                                isForegroundTabLayer = isPrimaryBottomTab,
                                isLayerPlaced = activeLayerAMotion != PrimaryLayerMotion.IDLE_HIDDEN,
                                onOpenDrawer = openDrawerLambda,
                                backgroundColor = palette.bg,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .zIndex(layerAZIndex)
                                    .graphicsLayer {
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
                                            PrimaryLayerMotion.EXIT_PARALLAX_LEFT -> {
                                                val slideT = SmoothScreenTransitionEasing.transform(rawT)
                                                translationX = -(size.width * 0.28f) * slideT
                                                val s = 1f - 0.02f * slideT
                                                scaleX = s
                                                scaleY = s
                                                alpha = 1f - FastOutLinearInEasing.transform((rawT * 280f / 210f).coerceIn(0f, 1f))
                                            }
                                            PrimaryLayerMotion.EXIT_SLIDE_RIGHT -> {
                                                val slideT = SmoothScreenTransitionEasing.transform(rawT)
                                                translationX = size.width * slideT
                                                scaleX = 1f
                                                scaleY = 1f
                                                alpha = 1f - FastOutLinearInEasing.transform((rawT * 260f / 200f).coerceIn(0f, 1f))
                                            }
                                            PrimaryLayerMotion.ENTER_PARALLAX_LEFT -> {
                                                val slideT = SmoothScreenTransitionEasing.transform(rawT)
                                                translationX = -(size.width * 0.28f) * (1f - slideT)
                                                val s = 0.98f + 0.02f * slideT
                                                scaleX = s
                                                scaleY = s
                                                alpha = LinearOutSlowInEasing.transform((rawT * 280f / 210f).coerceIn(0f, 1f))
                                            }
                                            PrimaryLayerMotion.ENTER_SLIDE_RIGHT -> {
                                                val slideT = SmoothScreenTransitionEasing.transform(rawT)
                                                translationX = size.width * (1f - slideT)
                                                scaleX = 1f
                                                scaleY = 1f
                                                alpha = LinearOutSlowInEasing.transform((rawT * 280f / 210f).coerceIn(0f, 1f))
                                            }
                                        }
                                    }
                            )

                            // Layer B: Secondary / Detail Screens (StashSceneDetails, HomeActor, HomeStudio, Saved, History, Notifications, etc.)
                            // Always mounted with nullable targetState so Primary <-> Secondary and Secondary <-> Secondary
                            // transitions animate smoothly in both directions without blocking Layer A when settled on null.
                            AnimatedContent(
                                targetState = secondaryScreen,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .zIndex(1f),
                                transitionSpec = {
                                    val latestDirection = viewModel.navDirection.value
                                    val isBack = latestDirection == MainViewModel.NavigationDirection.BACK

                                    val transform = when {
                                        initialState == null && targetState == null -> {
                                            EnterTransition.None togetherWith ExitTransition.None
                                        }
                                        initialState == null && targetState != null -> {
                                            if (isBack) {
                                                (slideInHorizontally(
                                                    animationSpec = tween(280, easing = SmoothScreenTransitionEasing)
                                                ) { width -> -(width * 0.28f).toInt() } +
                                                    fadeIn(animationSpec = tween(210, easing = LinearOutSlowInEasing)) +
                                                    scaleIn(
                                                        initialScale = 0.98f,
                                                        animationSpec = tween(280, easing = SmoothScreenTransitionEasing)
                                                    ))
                                                    .togetherWith(ExitTransition.None)
                                                    .apply { targetContentZIndex = 0f }
                                            } else {
                                                (slideInHorizontally(
                                                    animationSpec = tween(280, easing = SmoothScreenTransitionEasing)
                                                ) { width -> width } +
                                                    fadeIn(animationSpec = tween(210, easing = LinearOutSlowInEasing)))
                                                    .togetherWith(ExitTransition.None)
                                                    .apply { targetContentZIndex = 1f }
                                            }
                                        }
                                        initialState != null && targetState == null -> {
                                            if (isBack) {
                                                EnterTransition.None
                                                    .togetherWith(
                                                        slideOutHorizontally(
                                                            animationSpec = tween(260, easing = SmoothScreenTransitionEasing)
                                                        ) { width -> width } +
                                                            fadeOut(animationSpec = tween(200, easing = FastOutLinearInEasing))
                                                    ).apply { targetContentZIndex = 0f }
                                            } else {
                                                EnterTransition.None
                                                    .togetherWith(
                                                        slideOutHorizontally(
                                                            animationSpec = tween(280, easing = SmoothScreenTransitionEasing)
                                                        ) { width -> -(width * 0.28f).toInt() } +
                                                            fadeOut(animationSpec = tween(210, easing = FastOutLinearInEasing)) +
                                                            scaleOut(
                                                                targetScale = 0.98f,
                                                                animationSpec = tween(280, easing = SmoothScreenTransitionEasing)
                                                            )
                                                    ).apply { targetContentZIndex = 1f }
                                            }
                                        }
                                        isBack -> {
                                            (slideInHorizontally(
                                                animationSpec = tween(280, easing = SmoothScreenTransitionEasing)
                                            ) { width -> -(width * 0.28f).toInt() } +
                                                fadeIn(animationSpec = tween(210, easing = LinearOutSlowInEasing)) +
                                                scaleIn(
                                                    initialScale = 0.98f,
                                                    animationSpec = tween(280, easing = SmoothScreenTransitionEasing)
                                                ))
                                                .togetherWith(
                                                    slideOutHorizontally(
                                                        animationSpec = tween(260, easing = SmoothScreenTransitionEasing)
                                                    ) { width -> width } +
                                                        fadeOut(animationSpec = tween(200, easing = FastOutLinearInEasing))
                                                ).apply {
                                                    targetContentZIndex = 0f
                                                }
                                        }
                                        else -> {
                                            (slideInHorizontally(
                                                animationSpec = tween(280, easing = SmoothScreenTransitionEasing)
                                            ) { width -> width } +
                                                fadeIn(animationSpec = tween(210, easing = LinearOutSlowInEasing)))
                                                .togetherWith(
                                                    slideOutHorizontally(
                                                        animationSpec = tween(280, easing = SmoothScreenTransitionEasing)
                                                    ) { width -> -(width * 0.28f).toInt() } +
                                                        fadeOut(animationSpec = tween(210, easing = FastOutLinearInEasing)) +
                                                        scaleOut(
                                                            targetScale = 0.98f,
                                                            animationSpec = tween(280, easing = SmoothScreenTransitionEasing)
                                                        )
                                                ).apply {
                                                    targetContentZIndex = 1f
                                                }
                                        }
                                    }
                                    transform.using(SizeTransform(clip = false))
                                },
                                label = "secondary_screen_motion_transition"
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
                                                is ScreenState.Kanime -> KanimeScreen(viewModel = viewModel)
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
                                is ScreenState.Actors, is ScreenState.ActorScenes -> "actor"
                                is ScreenState.Studios, is ScreenState.StudioScenes -> "studio"
                                is ScreenState.Onlyhaven,
                                is ScreenState.OnlyhavenCreatorDetails,
                                is ScreenState.OnlyhavenSavedCreators -> "onlyhaven"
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
                                        "actor" -> {
                                            if (currentScreen is ScreenState.ActorScenes) {
                                                viewModel.navigateBack()
                                            }
                                        }
                                        "studio" -> {
                                            if (currentScreen is ScreenState.StudioScenes) {
                                                viewModel.navigateBack()
                                            }
                                        }
                                        "onlyhaven" -> {
                                            if (currentScreen is ScreenState.OnlyhavenCreatorDetails ||
                                                currentScreen is ScreenState.OnlyhavenSavedCreators
                                            ) {
                                                viewModel.navigateBack()
                                            } else {
                                                if (viewModel.onlyhavenSearchQuery.value.isNotEmpty()) {
                                                    viewModel.setOnlyhavenSearchQuery("")
                                                }
                                                viewModel.triggerScrollToTop("onlyhaven")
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
                                            HorizontalBubbleLoadingAnimation(
                                                bubbleColor = accent,
                                                bubbleCount = 4,
                                                bubbleSize = 11.dp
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
                                AlertDialog(
                                    onDismissRequest = { viewModel.dismissVideoError() },
                                    modifier = Modifier.vaultTopGlow(glowColor = MaterialTheme.colorScheme.error),
                                    shape = VaultDialogShape,
                                    containerColor = palette.dialogBg,
                                    icon = {
                                        Icon(
                                            imageVector = appIcon(AppIconRole.ERROR),
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.error,
                                            modifier = Modifier.size(36.dp)
                                        )
                                    },
                                    title = {
                                        Text(
                                            text = "Stream Playback Error",
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 16.sp,
                                            color = palette.textPrimary
                                        )
                                    },
                                    text = {
                                        Text(
                                            text = errText,
                                            fontSize = 13.sp,
                                            lineHeight = 18.sp,
                                            color = palette.textSecondary
                                        )
                                    },
                                    confirmButton = {
                                        Button(
                                            onClick = { viewModel.dismissVideoError() },
                                            shape = CircleShape,
                                            colors = ButtonDefaults.buttonColors(containerColor = accent)
                                        ) {
                                            Text("OK", fontWeight = FontWeight.Bold)
                                        }
                                    }
                                )
                            }
                        }
                        if (!isInPipMode) {
                            activeSceneActionsTarget?.let { target ->
                                val savedCfg = landscapeLogoState.configs[target.logoStudioItem.key]
                                    ?: com.example.data.local.entity.defaultStudioLogoConfigFor(target.logoStudioItem.key)
                                val isLogoCurrentlyVisibleOnCard = currentSettings.logoOnLandscape && savedCfg.enabled
                                val effectiveInitialConfig = savedCfg.copy(
                                    enabled = isLogoCurrentlyVisibleOnCard
                                )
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
                                    onDismiss = { activeSceneActionsTarget = null }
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
}

private enum class PrimaryLayerMotion {
    IDLE_VISIBLE,
    IDLE_HIDDEN,
    EXIT_PARALLAX_LEFT,
    EXIT_SLIDE_RIGHT,
    ENTER_PARALLAX_LEFT,
    ENTER_SLIDE_RIGHT
}

private enum class TabSlotRole {
    IDLE_ACTIVE,
    INCOMING,
    OUTGOING,
    HIDDEN
}

@Composable
private fun PersistentFiveTabHost(
    viewModel: MainViewModel,
    activeTab: ScreenState,
    isForegroundTabLayer: Boolean,
    isLayerPlaced: Boolean,
    onOpenDrawer: () -> Unit,
    backgroundColor: Color,
    modifier: Modifier = Modifier
) {
    var displayedTab by remember { mutableStateOf(activeTab) }
    var outgoingTab by remember { mutableStateOf<ScreenState?>(null) }
    var tabTransitionIsBack by remember { mutableStateOf(false) }
    var tabTransitionToken by remember { mutableIntStateOf(0) }
    var tabAnimatedToken by remember { mutableIntStateOf(0) }
    val tabProgress = remember { Animatable(1f) }
    var wasForeground by remember { mutableStateOf(isForegroundTabLayer) }

    if (activeTab != displayedTab) {
        if (isForegroundTabLayer && wasForeground) {
            outgoingTab = displayedTab
            displayedTab = activeTab
            tabTransitionIsBack = viewModel.navDirection.value == MainViewModel.NavigationDirection.BACK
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

    LaunchedEffect(tabTransitionToken) {
        if (tabTransitionToken > 0 && outgoingTab != null) {
            tabProgress.snapTo(0f)
            tabAnimatedToken = tabTransitionToken
            tabProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 280, easing = LinearEasing)
            )
            outgoingTab = null
        }
    }

    fun resolveRole(matchesDisplayed: Boolean, matchesOutgoing: Boolean): TabSlotRole {
        if (!isLayerPlaced) return TabSlotRole.HIDDEN
        val isTransitioning = outgoingTab != null
        return when {
            !isTransitioning && matchesDisplayed -> TabSlotRole.IDLE_ACTIVE
            isTransitioning && matchesDisplayed -> TabSlotRole.INCOMING
            isTransitioning && matchesOutgoing -> TabSlotRole.OUTGOING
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
                matchesDisplayed = displayedTab is ScreenState.Home,
                matchesOutgoing = outgoingTab is ScreenState.Home
            ),
            isBack = tabTransitionIsBack,
            readProgress = readTabRawProgress,
            backgroundColor = backgroundColor
        ) {
            HomeScreen(
                viewModel = viewModel,
                screen = ScreenState.Home,
                onOpenDrawer = onOpenDrawer
            )
        }

        PersistentTabLayerSlot(
            role = resolveRole(
                matchesDisplayed = displayedTab is ScreenState.Actors || displayedTab is ScreenState.ActorScenes,
                matchesOutgoing = outgoingTab is ScreenState.Actors || outgoingTab is ScreenState.ActorScenes
            ),
            isBack = tabTransitionIsBack,
            readProgress = readTabRawProgress,
            backgroundColor = backgroundColor
        ) {
            ActorManagementScreen(viewModel = viewModel)
        }

        PersistentTabLayerSlot(
            role = resolveRole(
                matchesDisplayed = displayedTab is ScreenState.Studios || displayedTab is ScreenState.StudioScenes,
                matchesOutgoing = outgoingTab is ScreenState.Studios || outgoingTab is ScreenState.StudioScenes
            ),
            isBack = tabTransitionIsBack,
            readProgress = readTabRawProgress,
            backgroundColor = backgroundColor
        ) {
            StudioManagementScreen(viewModel = viewModel)
        }

        PersistentTabLayerSlot(
            role = resolveRole(
                matchesDisplayed = displayedTab is ScreenState.Onlyhaven,
                matchesOutgoing = outgoingTab is ScreenState.Onlyhaven
            ),
            isBack = tabTransitionIsBack,
            readProgress = readTabRawProgress,
            backgroundColor = backgroundColor
        ) {
            OnlyhavenScreen(
                viewModel = viewModel,
                onOpenDrawer = onOpenDrawer
            )
        }

        PersistentTabLayerSlot(
            role = resolveRole(
                matchesDisplayed = displayedTab is ScreenState.Settings,
                matchesOutgoing = outgoingTab is ScreenState.Settings
            ),
            isBack = tabTransitionIsBack,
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
    isBack: Boolean,
    readProgress: () -> Float,
    backgroundColor: Color,
    content: @Composable () -> Unit
) {
    val shouldPlace = role != TabSlotRole.HIDDEN
    val slotZIndex = when (role) {
        TabSlotRole.IDLE_ACTIVE -> 1f
        TabSlotRole.INCOMING -> if (isBack) 0f else 1f
        TabSlotRole.OUTGOING -> if (isBack) 1f else 0f
        TabSlotRole.HIDDEN -> 0f
    }

    // Measure and compose every tab at full size so its LazyColumn/LazyRow and Coil images remain
    // warm in memory, while animating entering/exiting slots via GPU graphicsLayer.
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
                when (role) {
                    TabSlotRole.IDLE_ACTIVE, TabSlotRole.HIDDEN -> {
                        translationX = 0f
                        scaleX = 1f
                        scaleY = 1f
                        alpha = 1f
                    }
                    TabSlotRole.INCOMING -> {
                        val rawT = readProgress()
                        val slideT = SmoothScreenTransitionEasing.transform(rawT)
                        if (isBack) {
                            translationX = -(size.width * 0.28f) * (1f - slideT)
                            val s = 0.98f + 0.02f * slideT
                            scaleX = s
                            scaleY = s
                        } else {
                            translationX = size.width * (1f - slideT)
                            scaleX = 1f
                            scaleY = 1f
                        }
                        alpha = LinearOutSlowInEasing.transform((rawT * 280f / 210f).coerceIn(0f, 1f))
                    }
                    TabSlotRole.OUTGOING -> {
                        val rawT = readProgress()
                        if (isBack) {
                            val exitT = (rawT * 280f / 260f).coerceIn(0f, 1f)
                            val slideT = SmoothScreenTransitionEasing.transform(exitT)
                            translationX = size.width * slideT
                            scaleX = 1f
                            scaleY = 1f
                            alpha = 1f - FastOutLinearInEasing.transform((rawT * 280f / 200f).coerceIn(0f, 1f))
                        } else {
                            val slideT = SmoothScreenTransitionEasing.transform(rawT)
                            translationX = -(size.width * 0.28f) * slideT
                            val s = 1f - 0.02f * slideT
                            scaleX = s
                            scaleY = s
                            alpha = 1f - FastOutLinearInEasing.transform((rawT * 280f / 210f).coerceIn(0f, 1f))
                        }
                    }
                }
            }
            .background(backgroundColor)
    ) {
        content()
    }
}

