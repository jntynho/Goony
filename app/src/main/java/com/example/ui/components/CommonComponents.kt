package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.LocalAccentColor
import com.example.ui.theme.LocalVaultPalette

data class VaultSortOption<T>(
    val value: T,
    val label: String,
    val isSelected: Boolean,
    val testTag: String? = null
)

@Composable
fun <T> VaultSortDropdownMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    options: List<VaultSortOption<T>>,
    onOptionSelected: (T) -> Unit,
    modifier: Modifier = Modifier
) {
    VaultSortDropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismissRequest,
        modifier = modifier
    ) {
        options.forEach { option ->
            VaultSortDropdownItem(
                label = option.label,
                isSelected = option.isSelected,
                modifier = if (option.testTag != null) Modifier.testTag(option.testTag) else Modifier,
                onClick = {
                    onDismissRequest()
                    onOptionSelected(option.value)
                }
            )
        }
    }
}

@Stable
class SharedShimmerController {
    private var activeConsumers by mutableIntStateOf(0)
    val isAnimating: Boolean
        get() = activeConsumers > 0

    internal var currentBrush by androidx.compose.runtime.mutableStateOf<Brush?>(null)

    fun acquire() {
        activeConsumers++
    }

    fun release() {
        activeConsumers = (activeConsumers - 1).coerceAtLeast(0)
        if (activeConsumers == 0) {
            currentBrush = null
        }
    }
}

val LocalSharedShimmerController = staticCompositionLocalOf<SharedShimmerController?> { null }
val LocalSharedShimmerBrush = compositionLocalOf<Brush?> { null }

@Composable
private fun SharedShimmerClockDriver(
    controller: SharedShimmerController,
    shimmerColors: List<Color>
) {
    if (!controller.isAnimating) return
    val targetValue = 900f
    val bandWidth = 405f
    val transition = rememberInfiniteTransition(label = "shared_shimmer")
    val translateAnimation by transition.animateFloat(
        initialValue = 0f,
        targetValue = targetValue + bandWidth,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1300, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "shared_shimmer_anim"
    )
    val endOffset = translateAnimation
    val startOffset = endOffset - bandWidth
    controller.currentBrush = Brush.linearGradient(
        colors = shimmerColors,
        start = Offset(x = startOffset, y = startOffset),
        end = Offset(x = endOffset, y = endOffset)
    )
}

@Composable
fun ProvideSharedShimmer(content: @Composable () -> Unit) {
    val controller = remember { SharedShimmerController() }
    val palette = LocalVaultPalette.current
    val isLight = palette.name.equals("light", ignoreCase = true)
    val baseColor = remember(palette.skeletonBg, isLight) {
        palette.skeletonBg.copy(alpha = if (isLight) 0.55f else 0.45f)
    }
    val highlightColor = remember(palette.textPrimary, isLight) {
        if (isLight) {
            Color.White.copy(alpha = 0.72f)
        } else {
            palette.textPrimary.copy(alpha = 0.09f)
        }
    }
    val shimmerColors = remember(baseColor, highlightColor) {
        listOf(baseColor, highlightColor, baseColor)
    }

    // Isolated clock driver: recomposes only itself at 60Hz while shimmers are visible,
    // keeping MainAppShell and all non-shimmer screens at 0 recompositions/sec.
    SharedShimmerClockDriver(controller = controller, shimmerColors = shimmerColors)

    CompositionLocalProvider(
        LocalSharedShimmerController provides controller,
        content = content
    )
}

@Composable
fun ShimmerBrush(targetValue: Float = 1000f): Brush {
    val controller = LocalSharedShimmerController.current
    val palette = LocalVaultPalette.current
    val isLight = palette.name.equals("light", ignoreCase = true)
    val baseColor = remember(palette.skeletonBg, isLight) {
        palette.skeletonBg.copy(alpha = if (isLight) 0.55f else 0.45f)
    }

    if (controller != null) {
        DisposableEffect(controller) {
            controller.acquire()
            onDispose {
                controller.release()
            }
        }
        return controller.currentBrush ?: remember(baseColor) {
            Brush.linearGradient(colors = listOf(baseColor, baseColor))
        }
    }

    val highlightColor = remember(palette.textPrimary, isLight) {
        if (isLight) {
            Color.White.copy(alpha = 0.72f)
        } else {
            palette.textPrimary.copy(alpha = 0.09f)
        }
    }
    val shimmerColors = remember(baseColor, highlightColor) {
        listOf(baseColor, highlightColor, baseColor)
    }

    val bandWidth = (targetValue * 0.45f).coerceAtLeast(220f)
    val transition = rememberInfiniteTransition(label = "shimmer")
    val translateAnimation = transition.animateFloat(
        initialValue = 0f,
        targetValue = targetValue + bandWidth,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1300, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "shimmer_anim"
    )

    val endOffset = translateAnimation.value
    val startOffset = endOffset - bandWidth

    return Brush.linearGradient(
        colors = shimmerColors,
        start = Offset(x = startOffset, y = startOffset),
        end = Offset(x = endOffset, y = endOffset)
    )
}

@Composable
fun SkeletonCard(modifier: Modifier = Modifier, height: Int = 220) {
    val brush = ShimmerBrush()
    Card(
        modifier = modifier
            .fillMaxWidth()
            .height(height.dp)
            .clip(RoundedCornerShape(12.dp)),
        colors = CardDefaults.cardColors(containerColor = LocalVaultPalette.current.cardBg)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(brush)
        )
    }
}


