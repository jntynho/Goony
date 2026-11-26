package com.example.ui.screens

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.network.StashDbApiService
import com.example.ui.components.ShimmerBrush
import com.example.ui.theme.LocalVaultPalette
import com.example.ui.theme.icons.AppIconRole
import com.example.ui.theme.icons.appIcon
import com.example.ui.util.HomeSkeletonCatalogSlot

/**
 * Single screen-level synchronized shimmer driver shared across all Home skeleton rows
 * so the diagonal light sweep flows harmoniously across rows and cards without creating
 * separate InfiniteTransitions per card.
 */
@Composable
fun rememberHomeSkeletonWavePhase(active: Boolean): Float {
    if (!active) return 0f
    val transition = rememberInfiniteTransition(label = "home_catalog_skeleton_wave")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1450, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "home_catalog_skeleton_wave_phase"
    )
    return phase
}

@Composable
fun rememberPhaseShiftedShimmerBrush(
    wavePhase: Float,
    staggerIndex: Int = 0
): Brush {
    val palette = LocalVaultPalette.current
    val isLight = palette.name.equals("light", ignoreCase = true)
    val baseColor = remember(palette.skeletonBg, isLight) {
        palette.skeletonBg.copy(alpha = if (isLight) 0.56f else 0.44f)
    }
    val highlightColor = remember(palette.textPrimary, isLight) {
        if (isLight) {
            Color.White.copy(alpha = 0.76f)
        } else {
            palette.textPrimary.copy(alpha = 0.11f)
        }
    }
    val shimmerColors = remember(baseColor, highlightColor) {
        listOf(baseColor, highlightColor, baseColor)
    }
    val span = 1260f
    val bandWidth = 420f
    // Subtle phase stagger per row/card creates a unified cascading light wave
    val shiftedPhase = (wavePhase - (staggerIndex * 0.055f)).let { raw ->
        val mod = raw % 1f
        if (mod < 0f) mod + 1f else mod
    }
    val endOffset = shiftedPhase * (span + bandWidth)
    val startOffset = endOffset - bandWidth
    return Brush.linearGradient(
        colors = shimmerColors,
        start = Offset(x = startOffset, y = startOffset * 0.45f),
        end = Offset(x = endOffset, y = endOffset * 0.45f)
    )
}

/**
 * Pixel-exact 34.dp header skeleton matching HomeCatalogCarouselSection's real title + circular arrow row.
 */
@Composable
fun HomeCatalogHeaderSkeleton(
    titleWidthFraction: Float,
    shimmerBrush: Brush,
    modifier: Modifier = Modifier
) {
    val palette = LocalVaultPalette.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(34.dp)
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(titleWidthFraction.coerceIn(0.28f, 0.66f))
                .height(18.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(palette.cardBg)
                .background(shimmerBrush)
        )
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(palette.cardBg)
                .background(shimmerBrush)
        )
    }
}

/**
 * Full cold-start Home catalog row skeleton rendered on Frame 0 from the persisted HomeSkeletonBlueprint,
 * honoring each row's exact JAV (545:366) vs Standard (16:9) aspect ratio, proportional header width,
 * inner studio/duration badge silhouettes, and synchronized wave shimmer.
 */
@Composable
fun HomeColdStartCatalogRowSkeleton(
    slot: HomeSkeletonCatalogSlot,
    rowIndex: Int,
    wavePhase: Float,
    cardWidth: Dp = 224.dp,
    modifier: Modifier = Modifier
) {
    val headerBrush = rememberPhaseShiftedShimmerBrush(
        wavePhase = wavePhase,
        staggerIndex = rowIndex
    )
    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("home_cold_skeleton_row_${slot.catalogId}"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        HomeCatalogHeaderSkeleton(
            titleWidthFraction = slot.titleWidthFraction,
            shimmerBrush = headerBrush
        )
        LazyRow(
            userScrollEnabled = false,
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            items(4, key = { "${slot.catalogId}_cold_card_$it" }) { cardIdx ->
                val cardBrush = rememberPhaseShiftedShimmerBrush(
                    wavePhase = wavePhase,
                    staggerIndex = rowIndex + cardIdx
                )
                AdvancedCatalogLinkCardSkeleton(
                    modifier = Modifier.width(cardWidth),
                    isJavStash = slot.isJavRatio,
                    cardIndex = cardIdx,
                    showStudioBadgeHint = slot.showStudioBadgeHint,
                    showDurationHint = slot.showDurationHint,
                    shimmerBrush = cardBrush
                )
            }
        }
    }
}

/**
 * Catalog-aware card skeleton with pixel-locked geometry matching CompactCatalogLinkCard:
 * - JAV (545:366) vs Widescreen (16:9) cover aspect ratio
 * - Subtle studio logo badge & duration pill silhouettes inside the cover
 * - Compact JAV code title bar vs full scene title bar with natural per-card width variation
 * - Exact 7.dp / titleRowHeightDp / 3.dp / metaRowHeightDp spacing for zero vertical layout shift
 */
@Composable
fun AdvancedCatalogLinkCardSkeleton(
    modifier: Modifier = Modifier,
    isJavStash: Boolean = false,
    cardIndex: Int = 0,
    showStudioBadgeHint: Boolean = true,
    showDurationHint: Boolean = true,
    shimmerBrush: Brush? = null
) {
    val palette = LocalVaultPalette.current
    val isLight = palette.name.equals("light", ignoreCase = true)
    val density = LocalDensity.current
    val effectiveShimmerBrush = shimmerBrush ?: ShimmerBrush(targetValue = 900f)
    val cardAspectRatio = if (isJavStash) {
        StashDbApiService.JAVSTASH_COVER_ASPECT_RATIO
    } else {
        16f / 9f
    }
    val cardShape = remember { RoundedCornerShape(10.dp) }
    val titleRowHeightDp = remember(density) {
        maxOf(19.dp, with(density) { 19.sp.toDp() })
    }
    val metaRowHeightDp = remember(density) {
        maxOf(16.dp, with(density) { 16.sp.toDp() })
    }

    // JAV scenes display short release codes (e.g. SSIS-842); standard scenes display full titles
    val titleWidthFraction = remember(isJavStash, cardIndex) {
        if (isJavStash) {
            when (cardIndex % 4) {
                0 -> 0.44f
                1 -> 0.38f
                2 -> 0.48f
                else -> 0.41f
            }
        } else {
            when (cardIndex % 4) {
                0 -> 0.82f
                1 -> 0.72f
                2 -> 0.86f
                else -> 0.76f
            }
        }
    }
    val actorWidthDp = remember(cardIndex) {
        when (cardIndex % 4) {
            0 -> 88.dp
            1 -> 74.dp
            2 -> 94.dp
            else -> 80.dp
        }
    }
    val borderColor = remember(palette.border, isLight) {
        palette.border.copy(alpha = if (isLight) 0.42f else 0.24f)
    }

    Column(modifier = modifier) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(cardAspectRatio)
                .clip(cardShape)
                .background(palette.cardBg)
                .background(effectiveShimmerBrush)
                .border(width = 0.75.dp, color = borderColor, shape = cardShape)
        )

        Spacer(modifier = Modifier.height(7.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(titleRowHeightDp),
            contentAlignment = Alignment.CenterStart
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(titleWidthFraction)
                    .height(13.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(palette.cardBg)
                    .background(effectiveShimmerBrush)
            )
        }

        Spacer(modifier = Modifier.height(3.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(metaRowHeightDp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .width(actorWidthDp)
                    .height(11.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(palette.cardBg)
                    .background(effectiveShimmerBrush)
            )
            Box(
                modifier = Modifier
                    .width(50.dp)
                    .height(11.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(palette.cardBg)
                    .background(effectiveShimmerBrush)
            )
        }
    }
}

/**
 * Calm offline/failure placeholder card preserving pixel-exact catalogue geometry:
 * - Identical JAV (545:366) vs Widescreen (16:9) cover aspect ratio and width
 * - Centered circular Info icon from the active Iconsax style with zero raw error text
 * - Static (non-animated) bottom metadata skeleton bars preserving exact vertical height
 * - Tappable with ripple feedback to immediately retry reloading the parent catalogue
 */
@Composable
fun FailedCatalogPlaceholderCard(
    catalogTitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isJavStash: Boolean = false,
    cardIndex: Int = 0
) {
    val palette = LocalVaultPalette.current
    val isLight = palette.name.equals("light", ignoreCase = true)
    val density = LocalDensity.current
    val cardAspectRatio = if (isJavStash) {
        StashDbApiService.JAVSTASH_COVER_ASPECT_RATIO
    } else {
        16f / 9f
    }
    val cardShape = remember { RoundedCornerShape(10.dp) }
    val titleRowHeightDp = remember(density) {
        maxOf(19.dp, with(density) { 19.sp.toDp() })
    }
    val metaRowHeightDp = remember(density) {
        maxOf(16.dp, with(density) { 16.sp.toDp() })
    }

    val titleWidthFraction = remember(isJavStash, cardIndex) {
        if (isJavStash) {
            when (cardIndex % 4) {
                0 -> 0.44f
                1 -> 0.38f
                2 -> 0.48f
                else -> 0.41f
            }
        } else {
            when (cardIndex % 4) {
                0 -> 0.82f
                1 -> 0.72f
                2 -> 0.86f
                else -> 0.76f
            }
        }
    }
    val actorWidthDp = remember(cardIndex) {
        when (cardIndex % 4) {
            0 -> 88.dp
            1 -> 74.dp
            2 -> 94.dp
            else -> 80.dp
        }
    }
    val borderColor = remember(palette.border, isLight) {
        palette.border.copy(alpha = if (isLight) 0.42f else 0.24f)
    }
    val staticFillColor = remember(palette.skeletonBg, isLight) {
        palette.skeletonBg.copy(alpha = if (isLight) 0.50f else 0.36f)
    }
    val iconBadgeBg = remember(palette.textPrimary, isLight) {
        palette.textPrimary.copy(alpha = if (isLight) 0.06f else 0.08f)
    }
    val iconBadgeBorder = remember(palette.border, isLight) {
        palette.border.copy(alpha = if (isLight) 0.50f else 0.30f)
    }
    val iconTint = remember(palette.textSecondary, isLight) {
        palette.textSecondary.copy(alpha = if (isLight) 0.74f else 0.68f)
    }

    Column(
        modifier = modifier
            .clip(cardShape)
            .clickable(onClick = onClick)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(cardAspectRatio)
                .clip(cardShape)
                .background(palette.cardBg)
                .background(staticFillColor)
                .border(width = 0.75.dp, color = borderColor, shape = cardShape),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(iconBadgeBg)
                    .border(width = 0.75.dp, color = iconBadgeBorder, shape = CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = appIcon(AppIconRole.INFO),
                    contentDescription = "Reload $catalogTitle",
                    tint = iconTint,
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(7.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(titleRowHeightDp),
            contentAlignment = Alignment.CenterStart
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(titleWidthFraction)
                    .height(13.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(palette.cardBg)
                    .background(staticFillColor)
            )
        }

        Spacer(modifier = Modifier.height(3.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(metaRowHeightDp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .width(actorWidthDp)
                    .height(11.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(palette.cardBg)
                    .background(staticFillColor)
            )
            Box(
                modifier = Modifier
                    .width(50.dp)
                    .height(11.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(palette.cardBg)
                    .background(staticFillColor)
            )
        }
    }
}
