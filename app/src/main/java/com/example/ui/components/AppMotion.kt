package com.example.ui.components

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.flow.first

/**
 * Centralized motion tokens and transition choreography constants for the entire app.
 *
 * Every screen transition, bottom sheet, settings sub-page, dropdown menu, dialog, overlay,
 * inline expansion, button/toggle state change, and list placement animation shares this
 * single symmetric 380ms [SmoothEaseOut] motion language (identical speed on enter and exit).
 */
object AppMotion {
    // Master unified speed & deceleration curve (exact reference screen transition feel)
    const val DefaultDurationMs = 380
    val SmoothEaseOut = CubicBezierEasing(0.20f, 0.90f, 0.28f, 1.0f)
    val FadeInEasing = SmoothEaseOut
    val FadeOutEasing = SmoothEaseOut

    fun <T> defaultTween(delayMillis: Int = 0): TweenSpec<T> =
        tween(
            durationMillis = DefaultDurationMs,
            delayMillis = delayMillis,
            easing = SmoothEaseOut
        )

    // Pre-allocated typed specs for zero-churn recompositions across the entire UI
    val DefaultFloatSpec: FiniteAnimationSpec<Float> =
        tween(durationMillis = DefaultDurationMs, easing = SmoothEaseOut)
    val DefaultDpSpec: FiniteAnimationSpec<Dp> =
        tween(durationMillis = DefaultDurationMs, easing = SmoothEaseOut)
    val DefaultColorSpec: FiniteAnimationSpec<Color> =
        tween(durationMillis = DefaultDurationMs, easing = SmoothEaseOut)
    val DefaultIntOffsetSpec: FiniteAnimationSpec<IntOffset> =
        tween(durationMillis = DefaultDurationMs, easing = SmoothEaseOut)
    val DefaultIntSizeSpec: FiniteAnimationSpec<IntSize> =
        tween(durationMillis = DefaultDurationMs, easing = SmoothEaseOut)
    val DefaultIntSpec: FiniteAnimationSpec<Int> =
        tween(durationMillis = DefaultDurationMs, easing = SmoothEaseOut)

    // Standardized symmetric Enter/Exit building blocks
    val DefaultFadeIn: EnterTransition = fadeIn(animationSpec = DefaultFloatSpec)
    val DefaultFadeOut: ExitTransition = fadeOut(animationSpec = DefaultFloatSpec)

    val DefaultExpandVertically: EnterTransition =
        expandVertically(
            animationSpec = DefaultIntSizeSpec,
            expandFrom = Alignment.Top,
            clip = true
        ) + DefaultFadeIn

    val DefaultShrinkVertically: ExitTransition =
        shrinkVertically(
            animationSpec = DefaultIntSizeSpec,
            shrinkTowards = Alignment.Top,
            clip = true
        ) + DefaultFadeOut

    val DefaultExpandHorizontally: EnterTransition =
        expandHorizontally(
            animationSpec = DefaultIntSizeSpec,
            expandFrom = Alignment.Start,
            clip = true
        ) + DefaultFadeIn

    val DefaultShrinkHorizontally: ExitTransition =
        shrinkHorizontally(
            animationSpec = DefaultIntSizeSpec,
            shrinkTowards = Alignment.Start,
            clip = true
        ) + DefaultFadeOut

    fun defaultScaleFadeIn(initialScale: Float = 0.94f): EnterTransition =
        scaleIn(initialScale = initialScale, animationSpec = DefaultFloatSpec) + DefaultFadeIn

    fun defaultScaleFadeOut(targetScale: Float = 0.94f): ExitTransition =
        scaleOut(targetScale = targetScale, animationSpec = DefaultFloatSpec) + DefaultFadeOut

    // Group A: Primary 5 Bottom Tabs (Prominent Directional Full-Width Horizontal Slide + Parallax)
    const val TabSlideDurationMs = DefaultDurationMs
    const val TabFadeOutDurationMs = DefaultDurationMs
    const val TabOutgoingParallaxRatio = 0.35f
    const val TabOutgoingScaleEnd = 0.975f
    const val TabIncomingAlphaStart = 0.15f

    // Group B & C: Secondary Detail, Profile, Feed & List Screens (Symmetric Enter & Back)
    const val SecondarySlideForwardMs = DefaultDurationMs
    const val SecondarySlideBackMs = DefaultDurationMs
    const val SecondaryFadeInMs = DefaultDurationMs
    const val SecondaryFadeOutForwardMs = DefaultDurationMs
    const val SecondaryFadeOutBackMs = DefaultDurationMs
    const val SecondaryParallaxRatio = 0.30f
    const val SecondaryParallaxScale = 0.975f

    // Group D1: Fullscreen Media Viewer (Photoset — Symmetric Zoom-Fade)
    const val ViewerZoomFadeEnterMs = DefaultDurationMs
    const val ViewerZoomFadeExitMs = DefaultDurationMs
    const val ViewerScaleStart = 0.94f

    // Group D2: Fullscreen Creation/Edit Form (AddEditLink — Symmetric Vertical Rise)
    const val FormRiseEnterMs = DefaultDurationMs
    const val FormRiseExitMs = DefaultDurationMs
    const val FormRiseOffsetFraction = 0.10f

    // Unified Inline Header Search Bar (AppTophead single-row horizontal cross-slide)
    const val HeaderSearchEnterMs = DefaultDurationMs
    const val HeaderSearchFadeInMs = DefaultDurationMs
    const val HeaderSearchExitMs = DefaultDurationMs
    const val HeaderSearchFadeOutMs = DefaultDurationMs
    const val HeaderSearchSlideOffsetFraction = 0.12f
    const val HeaderSearchCounterSlideFraction = 0.08f
    // Focus & IME open right after the horizontal cross-slide settles to prevent frame drops
    const val HeaderSearchFocusDelayMs = 390L
}

private val DefaultSettledState: State<Boolean> = mutableStateOf(true)

/**
 * Provides a stable [State]<Boolean> indicating whether the active screen transition has settled.
 *
 * Passing a [State] wrapper instead of a raw Boolean ensures child screens can read the reference
 * during composition with ZERO recompositions when a transition starts or completes, and await
 * settlement inside [LaunchedEffect] via [awaitScreenTransitionSettled].
 */
val LocalScreenTransitionSettledState = compositionLocalOf<State<Boolean>> { DefaultSettledState }

/**
 * Suspends until the current screen transition animation has finished (0ms if already settled).
 *
 * Call this at the top of heavy data-hydration, scraping, or disk-I/O [LaunchedEffect] blocks
 * so Frame 0..N of the slide animation stays locked at 60/120fps.
 */
suspend fun awaitScreenTransitionSettled(settledState: State<Boolean>) {
    if (settledState.value) return
    snapshotFlow { settledState.value }.first { it }
}
