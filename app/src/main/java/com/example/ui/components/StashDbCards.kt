package com.example.ui.components

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp
import com.example.ui.theme.LocalVaultPalette

val SceneCoverRevealEasing = CubicBezierEasing(0.20f, 0.90f, 0.28f, 1.0f)
val SceneCoverRevealScaleEasing = CubicBezierEasing(0.16f, 1.0f, 0.30f, 1.0f)
const val SCENE_COVER_REVEAL_DURATION_MS = 320
const val SCENE_COVER_REVEAL_SCALE_DURATION_MS = 350
const val SCENE_COVER_CACHED_REVEAL_DURATION_MS = 145
const val SCENE_COVER_CACHED_SCALE_DURATION_MS = 165

data class SceneCoverRevealState(
    val alpha: Float,
    val scale: Float
)

/**
 * Unified GPU-friendly cover reveal state providing smooth fade + subtle zoom-in settle
 * from the shimmer placeholder. Even memory-cached covers receive a gentle, fast reveal
 * so scrolling feels consistently silky without jarring pop-in or layout jitter.
 */
@Composable
fun rememberSceneCoverRevealState(
    isImageLoaded: Boolean,
    isImageError: Boolean = false,
    wasMemoryCacheHit: Boolean = false,
    label: String = "scene_cover_reveal"
): SceneCoverRevealState {
    val isVisible = isImageLoaded && !isImageError
    val alpha by animateFloatAsState(
        targetValue = if (isVisible) 1f else 0f,
        animationSpec = tween(
            durationMillis = if (wasMemoryCacheHit) {
                SCENE_COVER_CACHED_REVEAL_DURATION_MS
            } else {
                SCENE_COVER_REVEAL_DURATION_MS
            },
            easing = SceneCoverRevealEasing
        ),
        label = "${label}_alpha"
    )
    val scale by animateFloatAsState(
        targetValue = if (isVisible) 1f else if (wasMemoryCacheHit) 0.985f else 0.965f,
        animationSpec = tween(
            durationMillis = if (wasMemoryCacheHit) {
                SCENE_COVER_CACHED_SCALE_DURATION_MS
            } else {
                SCENE_COVER_REVEAL_SCALE_DURATION_MS
            },
            easing = SceneCoverRevealScaleEasing
        ),
        label = "${label}_scale"
    )
    return SceneCoverRevealState(alpha = alpha, scale = scale)
}

/**
 * Unified cover reveal alpha that dissolves smoothly over its skeleton shimmer layer
 * with a gentle fast fade even for memory-cache hits.
 */
@Composable
fun rememberSceneCoverRevealAlpha(
    isImageLoaded: Boolean,
    isImageError: Boolean = false,
    wasMemoryCacheHit: Boolean = false,
    label: String = "scene_cover_reveal_alpha"
): Float {
    val alpha by animateFloatAsState(
        targetValue = if (isImageLoaded && !isImageError) 1f else 0f,
        animationSpec = tween(
            durationMillis = if (wasMemoryCacheHit) {
                SCENE_COVER_CACHED_REVEAL_DURATION_MS
            } else {
                SCENE_COVER_REVEAL_DURATION_MS
            },
            easing = SceneCoverRevealEasing
        ),
        label = label
    )
    return alpha
}

/**
 * Adaptive Skeleton Modifier tuned for Dark, AMOLED, and Light themes
 */
@Composable
fun Modifier.adaptiveSkeleton(
    shape: Shape = RoundedCornerShape(8.dp),
    enabled: Boolean = true
): Modifier {
    val palette = LocalVaultPalette.current
    if (!enabled) {
        return this
            .clip(shape)
            .background(palette.cardBg)
    }
    val transition = rememberInfiniteTransition(label = "adaptive_skeleton_anim")
    val alpha by transition.animateFloat(
        initialValue = 0.35f,
        targetValue = 0.85f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 750, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "skeleton_alpha"
    )
    return this
        .clip(shape)
        .background(palette.skeletonBg.copy(alpha = alpha))
}
