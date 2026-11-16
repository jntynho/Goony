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

@Composable
fun ShimmerBrush(targetValue: Float = 1000f): Brush {
    val palette = LocalVaultPalette.current
    val isLight = palette.name.equals("light", ignoreCase = true)
    val baseColor = palette.skeletonBg.copy(alpha = if (isLight) 0.55f else 0.45f)
    val highlightColor = if (isLight) {
        Color.White.copy(alpha = 0.72f)
    } else {
        palette.textPrimary.copy(alpha = 0.09f)
    }
    val shimmerColors = listOf(baseColor, highlightColor, baseColor)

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


