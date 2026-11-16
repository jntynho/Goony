package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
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
import androidx.compose.ui.draw.scale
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

/**
 * Unified Model / Creator Card used across OnlyhavenScreen and SavedCreatorsScreen.
 * Eliminates 350+ lines of duplicate card UI code and ensures consistent aesthetics.
 */
@Composable
fun LazyGridItemScope.OnlyhavenModelCard(
    creator: OnlyhavenCreator,
    palette: VaultPalette,
    accent: Color,
    isLight: Boolean,
    circleBorderColor: Color,
    isSaved: Boolean,
    onToggleSave: () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val avatarRequest = remember(creator.avatarUrl) {
        ImageRequest.Builder(context)
            .data(creator.avatarUrl)
            .crossfade(350)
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

    Card(
        modifier = modifier
            .animateItem()
            .fillMaxWidth()
            .vaultTopGlow(cornerRadius = 16.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .testTag("model_row_${creator.id}"),
        elevation = CardDefaults.cardElevation(
            defaultElevation = if (isLight) 2.5.dp else 1.dp
        ),
        colors = CardDefaults.cardColors(containerColor = palette.cardBg)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // 1. Avatar with circle border & letter placeholder fallback
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .clip(CircleShape)
                    .background(palette.surface),
                contentAlignment = Alignment.Center
            ) {
                if (creator.avatarUrl.isNotEmpty()) {
                    var isAvatarLoaded by remember(creator.avatarUrl) { mutableStateOf(false) }
                    val avatarAlpha by animateFloatAsState(
                        targetValue = if (isAvatarLoaded) 1f else 0f,
                        animationSpec = tween(durationMillis = 350, easing = LinearOutSlowInEasing),
                        label = "avatar_alpha"
                    )
                    val avatarScale by animateFloatAsState(
                        targetValue = if (isAvatarLoaded) 1f else 0.92f,
                        animationSpec = tween(durationMillis = 350, easing = LinearOutSlowInEasing),
                        label = "avatar_scale"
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
                            .graphicsLayer {
                                alpha = avatarAlpha
                                scaleX = avatarScale
                                scaleY = avatarScale
                            }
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
                            fontSize = 18.sp
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .border(1.5.dp, circleBorderColor, CircleShape)
                )
            }

            Spacer(modifier = Modifier.width(16.dp))

            // 2. Model Name, Handle & Stats
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                val label = creator.displayName.ifBlank { creator.name }
                Text(
                    text = label,
                    color = palette.textPrimary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Text(
                    text = "@${creator.name}",
                    color = palette.textSecondary,
                    fontSize = 13.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                if (creator.postCount > 0 || creator.imageCount > 0 || creator.videoCount > 0) {
                    val statsText = buildString {
                        if (creator.postCount > 0) append("${creator.postCount} posts")
                        if (creator.videoCount > 0) {
                            if (isNotEmpty()) append(" • ")
                            append("${creator.videoCount} videos")
                        }
                    }
                    if (statsText.isNotEmpty()) {
                        Text(
                            text = statsText,
                            color = palette.textSecondary.copy(alpha = 0.8f),
                            fontSize = 12.sp
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.width(8.dp))

            // 3. Heart Save Button with simple, soft, smooth feedback
            Box(
                modifier = Modifier
                    .size(44.dp)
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
                    modifier = Modifier.size(24.dp)
                )
            }
        }
    }
}

/**
 * Backward compatibility alias for OnlyhavenModelCard.
 */
@Composable
fun LazyGridItemScope.OnlyhavenCreatorCard(
    creator: OnlyhavenCreator,
    palette: VaultPalette,
    accent: Color,
    isLight: Boolean,
    circleBorderColor: Color,
    isSaved: Boolean,
    onToggleSave: () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) = OnlyhavenModelCard(
    creator = creator,
    palette = palette,
    accent = accent,
    isLight = isLight,
    circleBorderColor = circleBorderColor,
    isSaved = isSaved,
    onToggleSave = onToggleSave,
    onClick = onClick,
    modifier = modifier
)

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

@Composable
fun OnlyhavenCreatorCarouselCard(
    creator: OnlyhavenCreator,
    palette: VaultPalette,
    accent: Color,
    isLight: Boolean,
    circleBorderColor: Color,
    isSaved: Boolean,
    onToggleSave: () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val avatarRequest = remember(creator.avatarUrl) {
        ImageRequest.Builder(context)
            .data(creator.avatarUrl)
            .crossfade(350)
            .build()
    }

    var isPopAnimating by remember { mutableStateOf(false) }
    val heartScale by animateFloatAsState(
        targetValue = if (isPopAnimating) 1.14f else 1f,
        animationSpec = tween(durationMillis = 150, easing = FastOutSlowInEasing),
        label = "carousel_creator_heart_scale",
        finishedListener = { isPopAnimating = false }
    )
    val animatedHeartTint by animateColorAsState(
        targetValue = if (isSaved) Color(0xFFFF3B5C) else palette.textSecondary,
        animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
        label = "carousel_creator_heart_tint"
    )

    Card(
        modifier = modifier
            .width(164.dp)
            .vaultTopGlow(cornerRadius = 16.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .testTag("onlyhaven_carousel_creator_${creator.id}"),
        elevation = CardDefaults.cardElevation(defaultElevation = if (isLight) 2.5.dp else 1.dp),
        colors = CardDefaults.cardColors(containerColor = palette.cardBg)
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .size(66.dp)
                        .clip(CircleShape)
                        .background(palette.surface),
                    contentAlignment = Alignment.Center
                ) {
                    if (creator.avatarUrl.isNotEmpty()) {
                        var isAvatarLoaded by remember(creator.avatarUrl) { mutableStateOf(false) }
                        if (!isAvatarLoaded) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(ShimmerBrush(targetValue = 700f))
                            )
                        }
                        AsyncImage(
                            model = avatarRequest,
                            contentDescription = creator.name,
                            contentScale = ContentScale.Crop,
                            onSuccess = { isAvatarLoaded = true },
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Text(
                            text = creator.name.take(2).uppercase(),
                            color = accent,
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp
                        )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .border(1.5.dp, circleBorderColor, CircleShape)
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                Text(
                    text = creator.displayName.ifBlank { creator.name },
                    color = palette.textPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Text(
                    text = "@${creator.name}",
                    color = palette.textSecondary,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Spacer(modifier = Modifier.height(6.dp))

                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = accent.copy(alpha = 0.12f)
                ) {
                    Text(
                        text = formatOnlyhavenServiceLabel(creator.service),
                        color = accent,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                    )
                }
            }

            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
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
                    .testTag("onlyhaven_carousel_save_${creator.id}"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = appIcon(AppIconRole.HEART, isActive = isSaved),
                    contentDescription = if (isSaved) "Unsave Model" else "Save Model",
                    tint = animatedHeartTint,
                    modifier = Modifier.size(19.dp)
                )
            }
        }
    }
}

@Composable
fun OnlyhavenPopularPostCard(
    post: com.example.network.OnlyhavenPopularPost,
    targetAttachment: OnlyhavenMediaItem,
    palette: VaultPalette,
    accent: Color,
    isSaved: Boolean,
    onClick: () -> Unit,
    onCreatorClick: () -> Unit,
    onToggleSave: () -> Unit,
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
    val avatarRequest = remember(post.creator.avatarUrl) {
        ImageRequest.Builder(context)
            .data(post.creator.avatarUrl)
            .crossfade(250)
            .build()
    }

    var isLoaded by remember(thumbUrl) { mutableStateOf(false) }
    var isError by remember(thumbUrl) { mutableStateOf(false) }

    val imageAlpha by animateFloatAsState(
        targetValue = if (isLoaded && !isError) 1f else 0f,
        animationSpec = tween(durationMillis = 320, easing = LinearOutSlowInEasing),
        label = "popular_post_img_alpha"
    )
    val imageScale by animateFloatAsState(
        targetValue = if (isLoaded && !isError) 1f else 0.94f,
        animationSpec = tween(durationMillis = 320, easing = LinearOutSlowInEasing),
        label = "popular_post_img_scale"
    )

    var isPopAnimating by remember { mutableStateOf(false) }
    val heartScale by animateFloatAsState(
        targetValue = if (isPopAnimating) 1.15f else 1f,
        animationSpec = tween(durationMillis = 150, easing = FastOutSlowInEasing),
        label = "popular_heart_scale",
        finishedListener = { isPopAnimating = false }
    )
    val animatedHeartTint by animateColorAsState(
        targetValue = if (isSaved) Color(0xFFFF3B5C) else Color.White,
        animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing),
        label = "popular_heart_tint"
    )

    val cornerShape = RoundedCornerShape(14.dp)

    Box(
        modifier = modifier
            .aspectRatio(4f / 5f)
            .clip(cornerShape)
            .background(palette.cardBg)
            .border(0.75.dp, palette.border.copy(alpha = 0.45f), cornerShape)
            .clickable(onClick = onClick)
            .testTag("onlyhaven_popular_post_${post.mediaItem.postId}")
    ) {
        if (!isLoaded && !isError) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(palette.cardBg)
                    .background(ShimmerBrush(targetValue = 900f)),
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
                    contentDescription = "Failed to load media",
                    tint = palette.textSecondary.copy(alpha = 0.45f),
                    modifier = Modifier.size(24.dp)
                )
            }
        }

        AsyncImage(
            model = thumbRequest,
            contentDescription = post.creator.name,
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

        // Subtle top and bottom gradients for readability
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .align(Alignment.TopCenter)
                .background(
                    androidx.compose.ui.graphics.Brush.verticalGradient(
                        colors = listOf(Color.Black.copy(alpha = 0.48f), Color.Transparent)
                    )
                )
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(74.dp)
                .align(Alignment.BottomCenter)
                .background(
                    androidx.compose.ui.graphics.Brush.verticalGradient(
                        colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.82f))
                    )
                )
        )

        // Top-Left Service Badge
        Surface(
            color = Color.Black.copy(alpha = 0.52f),
            shape = RoundedCornerShape(8.dp),
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(8.dp)
        ) {
            Text(
                text = formatOnlyhavenServiceLabel(post.creator.service),
                color = Color.White,
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
            )
        }

        // Top-Right Media Indicator (Multi-attachment / Video duration)
        Row(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(8.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (targetAttachment.kind == "video" && targetAttachment.durationMs != null && targetAttachment.durationMs > 0L) {
                Surface(
                    color = Color.Black.copy(alpha = 0.56f),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Icon(
                            imageVector = appIcon(AppIconRole.PLAY, isActive = true),
                            contentDescription = "Video",
                            tint = Color.White,
                            modifier = Modifier.size(11.dp)
                        )
                        Text(
                            text = formatDurationMs(targetAttachment.durationMs),
                            color = Color.White,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            } else if (post.mediaItem.isMultiMedia) {
                Surface(
                    color = Color.Black.copy(alpha = 0.56f),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Icon(
                            imageVector = appIcon(AppIconRole.CAROUSEL, isActive = true),
                            contentDescription = "Multiple Items",
                            tint = Color.White,
                            modifier = Modifier.size(12.dp)
                        )
                        Text(
                            text = "${post.mediaItem.totalAttachmentsCount}",
                            color = Color.White,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            } else if (targetAttachment.kind == "video") {
                OnlyhavenMediaBadgeIcon(
                    imageVector = appIcon(AppIconRole.VIDEOCAM, isActive = true),
                    contentDescription = "Video",
                    padding = 0.dp
                )
            }
        }

        // Bottom Creator Attribution + Save / Bookmarks
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .padding(start = 8.dp, end = 4.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = 36.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(onClick = onCreatorClick)
                    .padding(horizontal = 2.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(accent.copy(alpha = 0.3f))
                        .border(1.dp, Color.White.copy(alpha = 0.7f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    if (post.creator.avatarUrl.isNotEmpty()) {
                        AsyncImage(
                            model = avatarRequest,
                            contentDescription = post.creator.name,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Text(
                            text = post.creator.name.take(1).uppercase(),
                            color = Color.White,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                Text(
                    text = "@${post.creator.name}",
                    color = Color.White,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(
                modifier = Modifier
                    .defaultMinSize(minWidth = 40.dp, minHeight = 40.dp)
                    .clip(CircleShape)
                    .clickable {
                        isPopAnimating = true
                        onToggleSave()
                    }
                    .padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                if (post.bookmarked > 0) {
                    Text(
                        text = "${post.bookmarked}",
                        color = Color.White.copy(alpha = 0.9f),
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Icon(
                    imageVector = appIcon(AppIconRole.HEART, isActive = isSaved),
                    contentDescription = if (isSaved) "Unsave Post" else "Save Post",
                    tint = animatedHeartTint,
                    modifier = Modifier
                        .size(16.dp)
                        .graphicsLayer {
                            scaleX = heartScale
                            scaleY = heartScale
                        }
                )
            }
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

private fun formatDurationMs(durationMs: Long): String {
    val totalSeconds = (durationMs / 1000L).coerceAtLeast(0L)
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    val seconds = totalSeconds % 60L
    return if (hours > 0L) {
        String.format(java.util.Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(java.util.Locale.US, "%d:%02d", minutes, seconds)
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
        // Subtle drop-shadow copy directly underneath the icon glyph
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
                                imageVector = appIcon(AppIconRole.CHECK, isActive = true),
                                contentDescription = "Selected",
                                tint = accent,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}


