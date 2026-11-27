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

val SceneCoverRevealEasing = CubicBezierEasing(0.22f, 1.0f, 0.36f, 1.0f)
const val SCENE_COVER_REVEAL_DURATION_MS = 280

/**
 * Unified, zero-scale cover reveal alpha that dissolves smoothly over its skeleton shimmer layer
 * and snaps instantaneously on memory-cache hits for maximum scroll stability.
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
        animationSpec = if (wasMemoryCacheHit) {
            snap()
        } else {
            tween(
                durationMillis = SCENE_COVER_REVEAL_DURATION_MS,
                easing = SceneCoverRevealEasing
            )
        },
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
