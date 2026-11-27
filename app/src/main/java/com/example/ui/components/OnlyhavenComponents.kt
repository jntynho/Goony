package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.LazyGridItemScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.network.OnlyhavenCreator
import com.example.network.OnlyhavenMediaItem
import com.example.network.OnlyhavenSortMode
import com.example.ui.theme.LocalAccentColor
import com.example.ui.theme.LocalVaultPalette
import com.example.ui.theme.VaultPalette
import com.example.ui.theme.icons.AppIconRole
import com.example.ui.theme.icons.appIcon

val OnlyhavenModelRowFixedHeight = 84.dp
private val OnlyhavenAvatarSize = 56.dp

/**
 * Clean, cardless, fixed-height Creator row used across OnlyhavenScreen and SavedCreatorsScreen.
 * Uses only a thin hairline divider between rows and preserves identical height regardless of metadata.
 */
@Composable
fun OnlyhavenModelRow(
    creator: OnlyhavenCreator,
    palette: VaultPalette,
    accent: Color,
    circleBorderColor: Color,
    isSaved: Boolean,
    onToggleSave: () -> Unit,
    onClick: () -> Unit,
    showDivider: Boolean = true,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val avatarRequest = remember(creator.avatarUrl) {
        ImageRequest.Builder(context)
            .data(creator.avatarUrl)
            .crossfade(300)
            .build()
    }

    var isPopAnimating by remember { mutableStateOf(false) }
    val heartScale by animateFloatAsState(
        targetValue = if (isPopAnimating) 1.14f else 1f,
        animationSpec = tween(
            durationMillis = 150,
            easing = FastOutSlowInEasing
        ),
        label = "heart_soft_pulse",
        finishedListener = { isPopAnimating = false }
    )
    val animatedHeartTint by animateColorAsState(
        targetValue = if (isSaved) Color(0xFFFF3B5C) else palette.textSecondary,
        animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
        label = "heart_soft_tint"
    )

    val statsText = remember(creator.postCount, creator.videoCount, creator.imageCount) {
        buildString {
            if (creator.postCount > 0) append("${creator.postCount} posts")
            if (creator.videoCount > 0) {
                if (isNotEmpty()) append(" • ")
                append("${creator.videoCount} videos")
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("model_row_${creator.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(OnlyhavenModelRowFixedHeight)
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // 1. Circular Avatar with fixed size & subtle shimmer while loading
            Box(
                modifier = Modifier
                    .size(OnlyhavenAvatarSize)
                    .clip(CircleShape)
                    .background(palette.surface),
                contentAlignment = Alignment.Center
            ) {
                if (creator.avatarUrl.isNotEmpty()) {
                    var isAvatarLoaded by remember(creator.avatarUrl) { mutableStateOf(false) }
                    val avatarAlpha by animateFloatAsState(
                        targetValue = if (isAvatarLoaded) 1f else 0f,
                        animationSpec = tween(durationMillis = 300, easing = LinearOutSlowInEasing),
                        label = "avatar_alpha"
                    )
                    if (!isAvatarLoaded) {
                        val shimmerBrush = ShimmerBrush(targetValue = 900f)
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(palette.surface)
                                .background(shimmerBrush)
                        )
                    }
                    AsyncImage(
                        model = avatarRequest,
                        contentDescription = creator.name,
                        contentScale = ContentScale.Crop,
                        onSuccess = { isAvatarLoaded = true },
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer { alpha = avatarAlpha }
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(palette.cardBg.copy(alpha = 0.85f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = creator.name.take(2).uppercase(),
                            color = accent,
                            fontWeight = FontWeight.Bold,
                            fontSize = 17.sp
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .border(1.dp, circleBorderColor.copy(alpha = 0.35f), CircleShape)
                )
            }

            Spacer(modifier = Modifier.width(14.dp))

            // 2. Model Name, Handle & Stats
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.Center
            ) {
                val label = creator.displayName.ifBlank { creator.name }
                Text(
                    text = label,
                    color = palette.textPrimary,
                    fontSize = 15.5.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Spacer(modifier = Modifier.height(2.dp))

                Text(
                    text = "@${creator.name}",
                    color = palette.textSecondary,
                    fontSize = 13.sp,
                    lineHeight = 17.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                if (statsText.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = statsText,
                        color = palette.textSecondary.copy(alpha = 0.78f),
                        fontSize = 11.5.sp,
                        lineHeight = 15.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(modifier = Modifier.width(8.dp))

            // 3. Heart Save Button (48dp touch target)
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .graphicsLayer {
                        scaleX = heartScale
                        scaleY = heartScale
                    }
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) {
                        isPopAnimating = true
                        onToggleSave()
                    }
                    .testTag("toggle_save_model_${creator.id}"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = appIcon(AppIconRole.HEART, isActive = isSaved),
                    contentDescription = if (isSaved) "Unsave Model" else "Save Model",
                    tint = animatedHeartTint,
                    modifier = Modifier.size(22.dp)
                )
            }
        }

        if (showDivider) {
            HorizontalDivider(
                modifier = Modifier.padding(horizontal = 16.dp),
                thickness = 0.6.dp,
                color = palette.border.copy(alpha = 0.55f)
            )
        }
    }
}

/**
 * Pixel-aligned skeleton loading row matching the exact 84dp height, avatar size, text line geometry,
 * action button slot, and hairline divider of [OnlyhavenModelRow].
 */
@Composable
fun OnlyhavenModelRowSkeleton(
    palette: VaultPalette,
    index: Int = 0,
    showDivider: Boolean = true,
    modifier: Modifier = Modifier
) {
    val shimmer = ShimmerBrush(targetValue = 900f)
    val baseFill = palette.surface.copy(alpha = 0.9f)
    val nameWidth = when (index % 3) {
        0 -> 148.dp
        1 -> 124.dp
        else -> 166.dp
    }
    val handleWidth = when (index % 3) {
        0 -> 104.dp
        1 -> 118.dp
        else -> 92.dp
    }
    val statsWidth = when (index % 3) {
        0 -> 126.dp
        1 -> 108.dp
        else -> 136.dp
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("onlyhaven_model_skeleton_$index")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(OnlyhavenModelRowFixedHeight)
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // 1. Avatar circle skeleton (exact 56dp match)
            Box(
                modifier = Modifier
                    .size(OnlyhavenAvatarSize)
                    .clip(CircleShape)
                    .background(baseFill)
                    .background(shimmer)
            )

            Spacer(modifier = Modifier.width(14.dp))

            // 2. Text stack skeleton matching Name + @handle + stats geometry
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.Center
            ) {
                Box(
                    modifier = Modifier
                        .width(nameWidth)
                        .height(15.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(baseFill)
                        .background(shimmer)
                )
                Spacer(modifier = Modifier.height(6.dp))
                Box(
                    modifier = Modifier
                        .width(handleWidth)
                        .height(12.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(baseFill)
                        .background(shimmer)
                )
                Spacer(modifier = Modifier.height(6.dp))
                Box(
                    modifier = Modifier
                        .width(statsWidth)
                        .height(10.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(baseFill)
                        .background(shimmer)
                )
            }

            Spacer(modifier = Modifier.width(8.dp))

            // 3. Heart icon placeholder inside exact 48dp touch slot
            Box(
                modifier = Modifier.size(48.dp),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(baseFill)
                        .background(shimmer)
                )
            }
        }

        if (showDivider) {
            HorizontalDivider(
                modifier = Modifier.padding(horizontal = 16.dp),
                thickness = 0.6.dp,
                color = palette.border.copy(alpha = 0.45f)
            )
        }
    }
}

/**
 * Unified Media Grid Thumbnail Cell used across CreatorDetailsScreen and SavedCreatorsScreen.
 * Handles images, video badges, multi-attachment carousels, shimmering, and error states.
 */
@Composable
fun LazyGridItemScope.OnlyhavenMediaGridItem(
    mediaItem: OnlyhavenMediaItem,
    targetAttachment: OnlyhavenMediaItem = mediaItem,
    palette: VaultPalette,
    onClick: () -> Unit,
    showMultiBadge: Boolean = mediaItem.isMultiMedia,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val thumbUrl = targetAttachment.thumbnailUrl.ifEmpty { targetAttachment.originalUrl }
    val thumbRequest = remember(thumbUrl) {
        ImageRequest.Builder(context)
            .data(thumbUrl)
            .crossfade(350)
            .build()
    }

    var isLoaded by remember(thumbUrl) { mutableStateOf(false) }
    var isError by remember(thumbUrl) { mutableStateOf(false) }

    val imageAlpha by animateFloatAsState(
        targetValue = if (isLoaded && !isError) 1f else 0f,
        animationSpec = tween(durationMillis = 350, easing = LinearOutSlowInEasing),
        label = "media_cell_img_alpha"
    )
    val imageScale by animateFloatAsState(
        targetValue = if (isLoaded && !isError) 1f else 0.93f,
        animationSpec = tween(durationMillis = 350, easing = LinearOutSlowInEasing),
        label = "media_cell_img_scale"
    )

    Box(
        modifier = modifier
            .animateItem()
            .fillMaxWidth()
            .aspectRatio(4f / 5f)
            .background(palette.cardBg)
            .clip(RoundedCornerShape(3.dp))
            .clickable(onClick = onClick)
    ) {
        if (!isLoaded && !isError) {
            val shimmerBrush = ShimmerBrush(targetValue = 900f)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(palette.cardBg)
                    .background(shimmerBrush),
                contentAlignment = Alignment.Center
            ) {
                AppLottieLoadingAnimation(modifier = Modifier.size(28.dp))
            }
        }

        if (isError) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(palette.cardBg),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = appIcon(AppIconRole.ERROR),
                    contentDescription = "Failed to load thumbnail",
                    tint = palette.textSecondary.copy(alpha = 0.45f),
                    modifier = Modifier.size(24.dp)
                )
            }
        }

        AsyncImage(
            model = thumbRequest,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            onSuccess = {
                isLoaded = true
                isError = false
            },
            onError = {
                isLoaded = true
                isError = true
            },
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    alpha = imageAlpha
                    scaleX = imageScale
                    scaleY = imageScale
                }
        )

        if (showMultiBadge) {
            OnlyhavenMediaBadgeIcon(
                imageVector = appIcon(AppIconRole.CAROUSEL, isActive = true),
                contentDescription = "Multiple Items",
                modifier = Modifier.align(Alignment.TopEnd)
            )
        } else if (targetAttachment.kind == "video") {
            OnlyhavenMediaBadgeIcon(
                imageVector = appIcon(AppIconRole.VIDEOCAM, isActive = true),
                contentDescription = "Video",
                modifier = Modifier.align(Alignment.TopEnd)
            )
        }
    }
}

internal fun formatOnlyhavenServiceLabel(service: String): String {
    return when (service.trim().lowercase()) {
        "onlyfans" -> "OnlyFans"
        "fansly" -> "Fansly"
        "patreon" -> "Patreon"
        else -> service.replaceFirstChar { it.uppercase() }.ifBlank { "Creator" }
    }
}

@Composable
private fun OnlyhavenMediaBadgeIcon(
    imageVector: ImageVector,
    contentDescription: String,
    modifier: Modifier = Modifier,
    padding: androidx.compose.ui.unit.Dp = 6.dp
) {
    Box(
        modifier = modifier
            .padding(padding)
            .size(24.dp)
            .drawBehind {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color.Black.copy(alpha = 0.45f),
                            Color.Black.copy(alpha = 0.16f),
                            Color.Transparent
                        ),
                        center = Offset(size.width / 2f, size.height / 2f + 1.5f),
                        radius = size.minDimension * 0.65f
                    )
                )
            },
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = imageVector,
            contentDescription = null,
            tint = Color.Black.copy(alpha = 0.55f),
            modifier = Modifier
                .offset(x = 0.5.dp, y = 1.25.dp)
                .size(20.dp)
        )
        Icon(
            imageVector = imageVector,
            contentDescription = contentDescription,
            tint = Color.White,
            modifier = Modifier.size(20.dp)
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OnlyhavenSortBottomSheet(
    currentSort: OnlyhavenSortMode,
    onSelectSort: (OnlyhavenSortMode) -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalVaultPalette.current
    val accent = LocalAccentColor.current
    val sortSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sortSheetState,
        containerColor = palette.dialogBg,
        contentColor = palette.textPrimary,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 12.dp, bottom = 4.dp)
                    .width(36.dp)
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(palette.border.copy(alpha = 0.85f))
            )
        },
        modifier = Modifier.testTag("onlyhaven_sort_bottom_sheet")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(top = 6.dp, bottom = 20.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Sort by",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = palette.textPrimary
                )
                AnimatedVisibility(
                    visible = currentSort != OnlyhavenSortMode.POPULARITY,
                    enter = fadeIn(tween(150)),
                    exit = fadeOut(tween(150))
                ) {
                    Box(
                        modifier = Modifier
                            .height(48.dp)
                            .defaultMinSize(minWidth = 48.dp)
                            .clip(CircleShape)
                            .clickable {
                                onSelectSort(OnlyhavenSortMode.POPULARITY)
                                onDismiss()
                            }
                            .padding(horizontal = 12.dp)
                            .testTag("onlyhaven_sort_reset_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Reset",
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = accent
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            Column(
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                OnlyhavenSortMode.entries.forEach { mode ->
                    val isSelected = currentSort == mode
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(
                                if (isSelected) accent.copy(alpha = 0.12f) else Color.Transparent
                            )
                            .clickable {
                                onDismiss()
                                if (currentSort != mode) {
                                    onSelectSort(mode)
                                }
                            }
                            .defaultMinSize(minHeight = 48.dp)
                            .padding(horizontal = 14.dp, vertical = 10.dp)
                            .testTag("onlyhaven_sort_option_${mode.name.lowercase()}"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = mode.displayName,
                            fontSize = 15.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            color = if (isSelected) accent else palette.textPrimary
                        )
                        if (isSelected) {
                            Icon(
                                imageVector = appIcon(AppIconRole.CHECK_BOX, isActive = true),
                                contentDescription = "Selected",
                                tint = accent,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
