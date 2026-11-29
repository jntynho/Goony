package com.example.ui.components

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.first

/**
 * Centralized motion tokens and transition choreography constants for the entire app.
 *
 * Keeping durations, easing curves, parallax ratios, and keyboard focus delays in one
 * place ensures primary tabs, secondary screens, modal viewers, forms, and the unified
 * header search tray share one cohesive physical feel.
 */
object AppMotion {
    // Primary smooth deceleration curve shared across screen and header animations
    // Keeps horizontal motion visibly expressive and fluid across the full 300ms duration
    val SmoothEaseOut = CubicBezierEasing(0.20f, 0.90f, 0.28f, 1.0f)
    val FadeInEasing = LinearOutSlowInEasing
    val FadeOutEasing = FastOutLinearInEasing

    // Group A: Primary 5 Bottom Tabs (Prominent Directional Full-Width Horizontal Slide + Parallax)
    const val TabSlideDurationMs = 300
    const val TabFadeOutDurationMs = 240
    const val TabOutgoingParallaxRatio = 0.35f
    const val TabOutgoingScaleEnd = 0.975f
    const val TabIncomingAlphaStart = 0.15f

    // Group B & C: Secondary Detail, Profile, Feed & List Screens (Full-Width Horizontal Slide + Parallax)
    const val SecondarySlideForwardMs = 300
    const val SecondarySlideBackMs = 280
    const val SecondaryFadeInMs = 220
    const val SecondaryFadeOutForwardMs = 240
    const val SecondaryFadeOutBackMs = 220
    const val SecondaryParallaxRatio = 0.30f
    const val SecondaryParallaxScale = 0.975f

    // Group D1: Fullscreen Media Viewer (Photoset — Zoom-Fade so it never clashes with HorizontalPager)
    const val ViewerZoomFadeEnterMs = 240
    const val ViewerZoomFadeExitMs = 200
    const val ViewerScaleStart = 0.94f

    // Group D2: Fullscreen Creation/Edit Form (AddEditLink — Subtle Vertical Rise)
    const val FormRiseEnterMs = 260
    const val FormRiseExitMs = 220
    const val FormRiseOffsetFraction = 0.10f

    // Unified Inline Header Search Bar (AppTophead single-row horizontal cross-slide)
    const val HeaderSearchEnterMs = 220
    const val HeaderSearchFadeInMs = 190
    const val HeaderSearchExitMs = 200
    const val HeaderSearchFadeOutMs = 150
    const val HeaderSearchSlideOffsetFraction = 0.12f
    const val HeaderSearchCounterSlideFraction = 0.08f
    // Focus & IME open right after the 220ms horizontal cross-slide settles to prevent frame drops
    const val HeaderSearchFocusDelayMs = 230L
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
