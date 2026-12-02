package com.example.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.local.entity.SettingsEntity
import com.example.ui.components.glass.LiquidGlassNavigationBar
import com.example.ui.components.glass.backdrop.GlassSurface
import com.example.ui.theme.LocalAccentColor
import com.example.ui.theme.LocalVaultPalette
import com.example.ui.theme.icons.AppIconRole
import com.example.ui.theme.icons.appIcon
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.haze

/**
 * Full-Viewport, Frame-Driven UI, Motion, Bottom-Sheet & GPU Shader Pre-Warmup Engine.
 *
 * Mounted behind the opaque [com.example.ui.screens.LoadingScreen] foreground using a
 * non-zero micro-alpha (0.004f) offscreen hardware layer at real viewport dimensions
 * (`fillMaxSize()`), forcing Android's Compose Runtime (JIT), Layout Engine, RenderThread,
 * and GPU Shader Compiler (Skia/Vulkan/GL) to execute genuine draw passes synchronized with
 * VSYNC (`withFrameNanos`) instead of blind sleeps:
 *
 * - Stage 1 (0.25 -> 0.50): LiquidGlassNavigationBar (matching user's exact barHeightDp,
 *   blurRadiusDp, transparency, activeTabBlurDp, activeTabIntensity) + Haze + GlassSurface.
 * - Stage 2 (0.50 -> 0.72): Secondary screen & Bottom Sheet primitives (GroupedCard,
 *   SettingsSectionHeader, SettingsBottomSheetHeader/DragHandle/OptionRow/ActionRow,
 *   AppTophead search cross-slide, LazyRow/LazyVerticalGrid prefetch scroll, ShimmerBrush,
 *   CardEdgeEffect, ripples & vector icon packs).
 * - Stage 3 (0.72 -> 0.92): Exact [AppMotion] choreography rehearsal (SmoothEaseOut
 *   tab slide + parallax, secondary push/pop parallax, Photoset Zoom-Fade, AddEditLink
 *   Vertical Rise, and expandable row collapse).
 * - Stage 4 (0.92 -> 0.96): Final GPU pipeline flush & VSYNC settlement.
 *
 * Automatically unmounts when [LoadingScreen] exits composition — zero lingering memory cost.
 */
@Composable
fun UiEngineWarmupSandbox(
    settings: SettingsEntity,
    onProgressUpdate: (Float, String) -> Unit = { _, _ -> },
    onWarmupComplete: () -> Unit
) {
    val palette = LocalVaultPalette.current
    val accent = LocalAccentColor.current
    val isDarkTheme = remember(palette.bg) { palette.bg.luminance() <= 0.45f }
    val warmupHazeState = remember { HazeState() }
    val settingsColors = rememberSettingsColors()

    var currentStage by remember { mutableIntStateOf(1) }
    var simulatedTabId by remember { mutableStateOf("home") }
    var motionModeStep by remember { mutableIntStateOf(0) }
    var simulatedSearchOpen by remember { mutableStateOf(false) }
    var simulatedSheetVisible by remember { mutableStateOf(false) }
    var simulatedExpandableOpen by remember { mutableStateOf(true) }
    var simulatedNavVisible by remember { mutableStateOf(true) }
    var animatedSpringTarget by remember { mutableFloatStateOf(0.15f) }

    val gridState = rememberLazyGridState()
    val rowState = rememberLazyListState()
    val rippleInteractionSource = remember { MutableInteractionSource() }

    val animatedSpringScale by animateFloatAsState(
        targetValue = animatedSpringTarget,
        animationSpec = spring(dampingRatio = 0.8f, stiffness = 380f),
        label = "warmup_spring_scale"
    )

    suspend fun awaitFrames(count: Int) {
        repeat(count) {
            withFrameNanos { }
        }
    }

    LaunchedEffect(Unit) {
        // Settle initial composition on GPU
        awaitFrames(2)

        // =========================================================================
        // STAGE 1: LiquidGlassNavigationBar (user settings), Haze & GlassSurface
        // =========================================================================
        currentStage = 1
        onProgressUpdate(0.28f, "Warming navigation & glass shaders…")
        val tabSequence = listOf("home", "actor_studio", "onlyhaven", "kanime", "settings", "home")
        tabSequence.forEachIndexed { index, tab ->
            simulatedTabId = tab
            animatedSpringTarget = if (index % 2 == 0) 0.95f else 0.25f
            val stageProgress = 0.28f + ((index + 1).toFloat() / tabSequence.size.toFloat()) * 0.22f
            onProgressUpdate(stageProgress, "Warming navigation & glass shaders…")
            awaitFrames(2)
        }

        // =========================================================================
        // STAGE 2: Secondary Screens, Bottom Sheets, Controls, Shimmer & Grid Scroll
        // =========================================================================
        currentStage = 2
        onProgressUpdate(0.54f, "Pre-compiling screens & sheets…")
        simulatedSheetVisible = true
        simulatedSearchOpen = true
        awaitFrames(2)

        // Programmatic press & release to compile Material Ripple shader
        val press = PressInteraction.Press(Offset(32f, 24f))
        rippleInteractionSource.emit(press)
        awaitFrames(2)
        rippleInteractionSource.emit(PressInteraction.Release(press))

        // Programmatic LazyVerticalGrid & LazyRow scroll to warm SubcomposeLayout prefetch pools
        runCatching {
            gridState.scrollBy(64f)
            awaitFrames(2)
            gridState.scrollBy(-64f)
            rowState.scrollBy(56f)
            awaitFrames(2)
            rowState.scrollBy(-56f)
        }
        onProgressUpdate(0.70f, "Pre-compiling screens & sheets…")
        simulatedSearchOpen = false
        simulatedSheetVisible = false
        awaitFrames(2)

        // =========================================================================
        // STAGE 3: Exact AppMotion Choreography (Tab, Secondary, Zoom-Fade, Rise)
        // =========================================================================
        currentStage = 3
        onProgressUpdate(0.76f, "Calibrating motion & transitions…")
        for (step in 1..4) {
            motionModeStep = step
            simulatedExpandableOpen = step % 2 == 0
            simulatedNavVisible = step != 2
            val p = 0.76f + (step / 4f) * 0.16f
            onProgressUpdate(p, "Calibrating motion & transitions…")
            awaitFrames(3)
        }
        simulatedNavVisible = true
        simulatedExpandableOpen = true
        awaitFrames(2)

        // =========================================================================
        // STAGE 4: Final GPU Pipeline Flush & VSYNC Settlement
        // =========================================================================
        currentStage = 4
        onProgressUpdate(0.95f, "Finalizing GPU pipeline…")
        awaitFrames(3)

        onWarmupComplete()
    }

    ProvideSharedShimmer {
        CompositionLocalProvider(
            LocalCardEdgeEffectEnabled provides settings.edgeEffectEnabled
        ) {
            // Full-viewport offscreen hardware layer: compiles Skia/Vulkan/GL shaders at exact
            // device resolution while staying completely hidden behind LoadingScreen's opaque UI.
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clipToBounds()
                    .graphicsLayer {
                        alpha = 0.004f
                        compositingStrategy = CompositingStrategy.Offscreen
                        scaleX = 0.992f + (animatedSpringScale * 0.008f)
                        scaleY = 0.992f + (animatedSpringScale * 0.008f)
                    }
            ) {
                val shimmerBrush = ShimmerBrush(targetValue = 1000f)

                // Sibling 1: Content inside Haze source container
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .haze(warmupHazeState)
                ) {
                    // Custom GPU Canvas & Gradient Shaders Warm-up
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        drawRoundRect(
                            brush = Brush.verticalGradient(
                                colors = listOf(
                                    accent.copy(alpha = 0.30f),
                                    palette.cardBg,
                                    palette.bg
                                )
                            ),
                            cornerRadius = CornerRadius(32f, 32f)
                        )
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(accent.copy(alpha = 0.40f), Color.Transparent)
                            ),
                            radius = size.minDimension * 0.42f
                        )
                    }

                    // Exact AppMotion transition choreography rehearsal:
                    // step 1 = Secondary forward slide + parallax
                    // step 2 = Photoset Zoom-Fade
                    // step 3 = AddEditLink Vertical Rise
                    // step 4 = Secondary back slide + parallax
                    AnimatedContent(
                        targetState = motionModeStep,
                        transitionSpec = {
                            val transform = when (targetState) {
                                2 -> {
                                    (scaleIn(
                                        initialScale = AppMotion.ViewerScaleStart,
                                        animationSpec = tween(AppMotion.ViewerZoomFadeEnterMs, easing = AppMotion.SmoothEaseOut)
                                    ) + fadeIn(
                                        animationSpec = tween(AppMotion.ViewerZoomFadeEnterMs, easing = AppMotion.FadeInEasing)
                                    )).togetherWith(
                                        fadeOut(animationSpec = tween(AppMotion.ViewerZoomFadeExitMs, easing = AppMotion.FadeOutEasing)) +
                                            scaleOut(
                                                targetScale = AppMotion.ViewerScaleStart,
                                                animationSpec = tween(AppMotion.ViewerZoomFadeExitMs, easing = AppMotion.SmoothEaseOut)
                                            )
                                    )
                                }
                                3 -> {
                                    (slideInVertically(
                                        animationSpec = tween(AppMotion.FormRiseEnterMs, easing = AppMotion.SmoothEaseOut)
                                    ) { h -> (h * AppMotion.FormRiseOffsetFraction).toInt() } +
                                        fadeIn(animationSpec = tween(200, easing = AppMotion.FadeInEasing)))
                                        .togetherWith(
                                            slideOutVertically(
                                                animationSpec = tween(AppMotion.FormRiseExitMs, easing = AppMotion.SmoothEaseOut)
                                            ) { h -> (h * AppMotion.FormRiseOffsetFraction).toInt() } +
                                                fadeOut(animationSpec = tween(160, easing = AppMotion.FadeOutEasing))
                                        )
                                }
                                4 -> {
                                    (slideInHorizontally(
                                        animationSpec = tween(AppMotion.SecondarySlideBackMs, easing = AppMotion.SmoothEaseOut)
                                    ) { w -> -(w * AppMotion.SecondaryParallaxRatio).toInt() } +
                                        fadeIn(animationSpec = tween(AppMotion.SecondaryFadeInMs, easing = AppMotion.FadeInEasing)) +
                                        scaleIn(
                                            initialScale = AppMotion.SecondaryParallaxScale,
                                            animationSpec = tween(AppMotion.SecondarySlideBackMs, easing = AppMotion.SmoothEaseOut)
                                        )).togetherWith(
                                        slideOutHorizontally(
                                            animationSpec = tween(AppMotion.SecondarySlideBackMs, easing = AppMotion.SmoothEaseOut)
                                        ) { w -> w } +
                                            fadeOut(animationSpec = tween(AppMotion.SecondaryFadeOutBackMs, easing = AppMotion.FadeOutEasing))
                                    )
                                }
                                else -> {
                                    (slideInHorizontally(
                                        animationSpec = tween(AppMotion.SecondarySlideForwardMs, easing = AppMotion.SmoothEaseOut)
                                    ) { w -> w } +
                                        fadeIn(animationSpec = tween(AppMotion.SecondaryFadeInMs, easing = AppMotion.FadeInEasing)))
                                        .togetherWith(
                                            slideOutHorizontally(
                                                animationSpec = tween(AppMotion.SecondarySlideForwardMs, easing = AppMotion.SmoothEaseOut)
                                            ) { w -> -(w * AppMotion.SecondaryParallaxRatio).toInt() } +
                                                fadeOut(animationSpec = tween(AppMotion.SecondaryFadeOutForwardMs, easing = AppMotion.FadeOutEasing)) +
                                                scaleOut(
                                                    targetScale = AppMotion.SecondaryParallaxScale,
                                                    animationSpec = tween(AppMotion.SecondarySlideForwardMs, easing = AppMotion.SmoothEaseOut)
                                                )
                                        )
                                }
                            }
                            transform.using(SizeTransform(clip = false))
                        },
                        label = "warmup_app_motion_rehearsal"
                    ) { stateKey ->
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            // 1. AppTophead-style inline search cross-slide rehearsal
                            AnimatedContent(
                                targetState = simulatedSearchOpen,
                                transitionSpec = {
                                    if (targetState) {
                                        (slideInHorizontally(
                                            animationSpec = tween(AppMotion.HeaderSearchEnterMs, easing = AppMotion.SmoothEaseOut)
                                        ) { w -> (w * AppMotion.HeaderSearchSlideOffsetFraction).toInt() } +
                                            fadeIn(animationSpec = tween(AppMotion.HeaderSearchFadeInMs, easing = AppMotion.FadeInEasing)))
                                            .togetherWith(
                                                slideOutHorizontally(
                                                    animationSpec = tween(AppMotion.HeaderSearchExitMs, easing = AppMotion.SmoothEaseOut)
                                                ) { w -> -(w * AppMotion.HeaderSearchCounterSlideFraction).toInt() } +
                                                    fadeOut(animationSpec = tween(AppMotion.HeaderSearchFadeOutMs, easing = AppMotion.FadeOutEasing))
                                            )
                                    } else {
                                        (slideInHorizontally(
                                            animationSpec = tween(AppMotion.HeaderSearchEnterMs, easing = AppMotion.SmoothEaseOut)
                                        ) { w -> -(w * AppMotion.HeaderSearchCounterSlideFraction).toInt() } +
                                            fadeIn(animationSpec = tween(AppMotion.HeaderSearchFadeInMs, easing = AppMotion.FadeInEasing)))
                                            .togetherWith(
                                                slideOutHorizontally(
                                                    animationSpec = tween(AppMotion.HeaderSearchExitMs, easing = AppMotion.SmoothEaseOut)
                                                ) { w -> (w * AppMotion.HeaderSearchSlideOffsetFraction).toInt() } +
                                                    fadeOut(animationSpec = tween(AppMotion.HeaderSearchFadeOutMs, easing = AppMotion.FadeOutEasing))
                                            )
                                    }
                                },
                                label = "warmup_header_search_slide"
                            ) { searchActive ->
                                if (searchActive) {
                                    OutlinedTextField(
                                        value = "Warmup query",
                                        onValueChange = {},
                                        singleLine = true,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(48.dp)
                                    )
                                } else {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .vaultTopGlow(cornerRadius = 16.dp)
                                            .clip(RoundedCornerShape(16.dp))
                                            .background(palette.cardBg)
                                            .clickable(
                                                interactionSource = rippleInteractionSource,
                                                indication = ripple(bounded = true, color = accent)
                                            ) {}
                                            .padding(horizontal = 10.dp, vertical = 6.dp),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        listOf(
                                            AppIconRole.HOME,
                                            AppIconRole.ACTOR,
                                            AppIconRole.STUDIO,
                                            AppIconRole.BOOKMARK,
                                            AppIconRole.SETTINGS,
                                            AppIconRole.HISTORY,
                                            AppIconRole.NOTIFICATION,
                                            AppIconRole.DIRECTORY
                                        ).forEach { role ->
                                            Icon(
                                                imageVector = appIcon(role),
                                                contentDescription = null,
                                                tint = accent,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                        listOf(
                                            R.drawable.ic_onlyhaven,
                                            R.drawable.ic_kanime,
                                            R.drawable.ic_sexmex
                                        ).forEach { resId ->
                                            Icon(
                                                painter = painterResource(id = resId),
                                                contentDescription = null,
                                                tint = accent,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                        Spacer(modifier = Modifier.weight(1f))
                                        SettingsCircleIconButton(
                                            icon = appIcon(AppIconRole.SEARCH),
                                            contentDescription = "Search",
                                            onClick = {},
                                            colors = settingsColors
                                        )
                                    }
                                }
                            }

                            // 2. Interactive Controls, Buttons, Chips, Switch & Slider
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Button(
                                    onClick = {},
                                    shape = CircleShape,
                                    colors = ButtonDefaults.buttonColors(containerColor = accent),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                                    modifier = Modifier.height(32.dp)
                                ) {
                                    Icon(
                                        imageVector = appIcon(AppIconRole.PLAY, isActive = true),
                                        contentDescription = null,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Play $stateKey", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                }

                                OutlinedButton(
                                    onClick = {},
                                    shape = CircleShape,
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                                    modifier = Modifier.height(32.dp)
                                ) {
                                    Text("Action", fontSize = 11.sp)
                                }

                                FilterChip(
                                    selected = stateKey % 2 == 0,
                                    onClick = {},
                                    label = { Text("4K", fontSize = 11.sp) },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = appIcon(AppIconRole.CHECK, isActive = true),
                                            contentDescription = null,
                                            modifier = Modifier.size(12.dp)
                                        )
                                    },
                                    modifier = Modifier.height(32.dp)
                                )

                                AppSwitch(checked = stateKey % 2 == 0, onCheckedChange = {})
                                Slider(
                                    value = 0.5f,
                                    onValueChange = {},
                                    modifier = Modifier.weight(1f)
                                )
                            }

                            // 3. Settings & Secondary Screen GroupedCard + Expand/Shrink Rehearsal
                            SettingsSectionHeader(text = "Workspace")
                            GroupedCard(colors = settingsColors) {
                                AnimatedVisibility(
                                    visible = simulatedExpandableOpen,
                                    enter = expandVertically(animationSpec = SettingsMotion.ExpandSpringIntSize) +
                                        fadeIn(animationSpec = tween(180, easing = AppMotion.FadeInEasing)),
                                    exit = shrinkVertically(animationSpec = SettingsMotion.ExpandSpringIntSize) +
                                        fadeOut(animationSpec = tween(150, easing = AppMotion.FadeOutEasing)) +
                                        scaleOut(targetScale = 0.96f, animationSpec = tween(150))
                                ) {
                                    Column {
                                        SettingsBottomSheetOptionRow(
                                            title = "Quick Action",
                                            subtitle = "Scene details & downloads",
                                            iconRole = AppIconRole.HEART,
                                            selected = stateKey % 2 == 0,
                                            onClick = {},
                                            colors = settingsColors
                                        )
                                        SettingsDivider(colors = settingsColors)
                                    }
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 8.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    listOf(
                                        AppIconRole.HEART,
                                        AppIconRole.STAR,
                                        AppIconRole.MENU,
                                        AppIconRole.ADD,
                                        AppIconRole.CANCEL_CLOSE,
                                        AppIconRole.REFRESH,
                                        AppIconRole.MORE_VERT,
                                        AppIconRole.INFO
                                    ).forEach { role ->
                                        Icon(
                                            imageVector = appIcon(role, isActive = stateKey % 2 == 0),
                                            contentDescription = null,
                                            tint = palette.textSecondary,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }

                            HorizontalDivider(color = palette.border)

                            // 4. LazyRow (Horizontal Carousel & Tag Pills)
                            LazyRow(
                                state = rowState,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(34.dp)
                            ) {
                                items(8, key = { it }) { idx ->
                                    Surface(
                                        shape = CircleShape,
                                        color = if (idx == 0) accent else palette.cardBg,
                                        modifier = Modifier
                                            .height(30.dp)
                                            .shadow(3.dp, CircleShape)
                                    ) {
                                        Box(
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text("Tag $idx", fontSize = 11.sp, color = palette.textPrimary)
                                        }
                                    }
                                }
                            }

                            // 5. LazyVerticalGrid + CardEdgeEffect + Shimmer + GlassSurface Badges
                            LazyVerticalGrid(
                                columns = GridCells.Fixed(2),
                                state = gridState,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f, fill = true)
                            ) {
                                items(4, key = { it }) { itemIdx ->
                                    ElevatedCard(
                                        shape = RoundedCornerShape(16.dp),
                                        colors = CardDefaults.elevatedCardColors(containerColor = palette.cardBg),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .vaultTopGlow(cornerRadius = 16.dp)
                                            .cardEdgeEffect(enabled = true, cornerRadiusDp = 16f)
                                    ) {
                                        Column {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .aspectRatio(if (itemIdx % 2 == 0) 16f / 9f else 5f / 4f)
                                                    .clip(RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp))
                                                    .background(shimmerBrush)
                                            ) {
                                                GlassSurface(
                                                    shape = RoundedCornerShape(8.dp),
                                                    isDark = isDarkTheme,
                                                    accentColor = accent,
                                                    hazeState = null,
                                                    blurRadius = settings.navBarActiveTabBlurDp.dp,
                                                    transparency = settings.navBarTransparency,
                                                    modifier = Modifier
                                                        .align(Alignment.BottomEnd)
                                                        .padding(6.dp)
                                                        .size(34.dp, 16.dp)
                                                )
                                            }
                                            Card(
                                                shape = VaultDialogShape,
                                                colors = CardDefaults.cardColors(containerColor = palette.surface),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(6.dp)
                                                    .border(1.dp, palette.border, VaultDialogShape)
                                            ) {
                                                Text(
                                                    text = "Scene $itemIdx",
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = palette.textPrimary,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Sibling 2: Inline Bottom-Sheet Surface Rehearsal (Quick Actions & SettingsModalBottomSheet)
                AnimatedVisibility(
                    visible = simulatedSheetVisible,
                    enter = slideInVertically(
                        animationSpec = tween(AppMotion.FormRiseEnterMs, easing = AppMotion.SmoothEaseOut)
                    ) { it } + fadeIn(animationSpec = tween(180, easing = AppMotion.FadeInEasing)),
                    exit = slideOutVertically(
                        animationSpec = tween(AppMotion.FormRiseExitMs, easing = AppMotion.SmoothEaseOut)
                    ) { it } + fadeOut(animationSpec = tween(150, easing = AppMotion.FadeOutEasing)),
                    modifier = Modifier.align(Alignment.BottomCenter)
                ) {
                    Surface(
                        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                        color = settingsColors.background,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            SettingsBottomSheetDragHandle(colors = settingsColors)
                            SettingsBottomSheetHeader(
                                title = "Quick Actions",
                                subtitle = "Scene options",
                                showCloseButton = true,
                                onClose = {},
                                colors = settingsColors
                            )
                            SettingsBottomSheetActionRow(
                                secondaryLabel = "Cancel",
                                onSecondaryClick = {},
                                primaryLabel = "Confirm",
                                onPrimaryClick = {},
                                useAccentPrimary = true,
                                colors = settingsColors
                            )
                        }
                    }
                }

                // Sibling 3 (Outside .haze container): LiquidGlassNavigationBar configured with
                // the user's exact real barHeightDp, transparency, blurRadiusDp & active tab glow
                AnimatedVisibility(
                    visible = simulatedNavVisible,
                    enter = slideInVertically(
                        animationSpec = tween(220, easing = AppMotion.SmoothEaseOut)
                    ) { it } + fadeIn(animationSpec = tween(180, easing = AppMotion.FadeInEasing)),
                    exit = slideOutVertically(
                        animationSpec = tween(220, easing = AppMotion.SmoothEaseOut)
                    ) { it } + fadeOut(animationSpec = tween(160, easing = AppMotion.FadeOutEasing)),
                    modifier = Modifier.align(Alignment.BottomCenter)
                ) {
                    LiquidGlassNavigationBar(
                        selectedId = simulatedTabId,
                        hazeState = warmupHazeState,
                        barHeightDp = settings.navBarHeightDp,
                        transparency = settings.navBarTransparency,
                        blurRadiusDp = settings.navBarBlurDp,
                        activeTabBlurDp = settings.navBarActiveTabBlurDp,
                        activeTabIntensity = settings.navBarActiveTabIntensity,
                        onItemSelected = {}
                    )
                }
            }
        }
    }
}
