package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.itemsIndexed
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.network.Vipercrape
import com.example.network.ViperPhotosetItem
import com.example.ui.components.AppTophead
import com.example.ui.components.NavIconType
import com.example.ui.components.ZoomableImage
import com.example.ui.components.adaptiveSkeleton
import com.example.ui.theme.LocalAccentColor
import com.example.ui.theme.LocalBetaTestPrivacy
import com.example.ui.theme.LocalVaultPalette
import com.example.ui.theme.icons.AppIconRole
import com.example.ui.theme.icons.appIcon
import com.example.ui.theme.privacyImageBlur
import kotlinx.coroutines.launch

/**
 * Dedicated ViperGirls Photoset / Gallery screen ported from jntynho/Webt (pages/Photoset.tsx & pages/PhotosetPreview.tsx).
 * - Displays all photos in a balanced 2-column vertical Masonry grid using lightweight thumbnail URLs.
 * - Tapping any photo opens the full-screen HD PhotosetPreviewOverlay with Original HD quality, pinch-to-zoom, and horizontal paging.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PhotosetScreen(
    title: String,
    items: List<ViperPhotosetItem>,
    initialPreviewIndex: Int? = null,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalVaultPalette.current
    val accent = LocalAccentColor.current
    val isBetaTest = LocalBetaTestPrivacy.current

    var activePreviewIndex by rememberSaveable { mutableStateOf(initialPreviewIndex) }
    val staggeredGridState = rememberLazyStaggeredGridState()

    BackHandler {
        if (activePreviewIndex != null) {
            activePreviewIndex = null
        } else {
            onBack()
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(palette.bg)
            .testTag("photoset_screen_root")
    ) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = palette.bg,
            topBar = {
                val pillLayerColor = remember(palette.bg, palette.cardBg) {
                    lerp(palette.bg, palette.cardBg, 0.35f)
                }
                Surface(
                    color = palette.surface,
                    tonalElevation = 0.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .statusBarsPadding()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            // Left: Back Button + pill layer underneath
                            Box(
                                modifier = Modifier
                                    .size(42.dp)
                                    .clip(CircleShape)
                                    .background(pillLayerColor)
                                    .border(1.dp, palette.border.copy(alpha = 0.45f), CircleShape)
                                    .clickable(onClick = onBack)
                                    .testTag("photoset_back_button"),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = appIcon(AppIconRole.BACK),
                                    contentDescription = "Back",
                                    tint = palette.textPrimary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }

                            Spacer(modifier = Modifier.width(10.dp))

                            // Center: Scene Title + pill layer underneath
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(CircleShape)
                                    .background(pillLayerColor)
                                    .border(1.dp, palette.border.copy(alpha = 0.45f), CircleShape)
                                    .padding(horizontal = 16.dp, vertical = 9.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = title.ifBlank { "Photoset" },
                                    color = palette.textPrimary,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.testTag("photoset_title_text")
                                )
                            }

                            Spacer(modifier = Modifier.width(10.dp))

                            // Right: Total Photos Count + pill layer underneath
                            Row(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(pillLayerColor)
                                    .border(1.dp, palette.border.copy(alpha = 0.45f), CircleShape)
                                    .padding(horizontal = 12.dp, vertical = 9.dp)
                                    .testTag("photoset_count_badge"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = appIcon(AppIconRole.CAROUSEL),
                                    contentDescription = "Total Photos",
                                    tint = palette.textPrimary,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = items.size.toString(),
                                    color = palette.textPrimary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }
        ) { innerPadding ->
            if (items.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "No photos available in this gallery.",
                        color = palette.textSecondary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            } else {
                LazyVerticalStaggeredGrid(
                    columns = StaggeredGridCells.Fixed(2),
                    state = staggeredGridState,
                    contentPadding = PaddingValues(
                        start = 12.dp,
                        end = 12.dp,
                        top = innerPadding.calculateTopPadding() + 12.dp,
                        bottom = innerPadding.calculateBottomPadding() + 96.dp
                    ),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalItemSpacing = 10.dp,
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("photoset_masonry_grid")
                ) {
                    itemsIndexed(
                        items = items,
                        key = { idx, item -> "${idx}_${item.thumbnailUrl}" }
                    ) { index, item ->
                        PhotosetMasonryCard(
                            item = item,
                            index = index,
                            isBetaTest = isBetaTest,
                            onClick = {
                                activePreviewIndex = index
                            }
                        )
                    }
                }
            }
        }

        // Full-Screen HD Preview Overlay (matches pages/PhotosetPreview.tsx)
        AnimatedVisibility(
            visible = activePreviewIndex != null && items.isNotEmpty(),
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .fillMaxSize()
                .zIndex(50f)
        ) {
            val startIdx = (activePreviewIndex ?: 0).coerceIn(0, (items.size - 1).coerceAtLeast(0))
            PhotosetPreviewOverlay(
                items = items,
                initialIndex = startIdx,
                onClose = { activePreviewIndex = null }
            )
        }
    }
}

@Composable
private fun PhotosetMasonryCard(
    item: ViperPhotosetItem,
    index: Int,
    isBetaTest: Boolean,
    onClick: () -> Unit
) {
    val thumbUrl = remember(item.thumbnailUrl) {
        Vipercrape.getThumbnailUrl(item.thumbnailUrl)
    }
    val placeholderRatio = remember(index) {
        when (index % 4) {
            0 -> 0.72f
            1 -> 0.86f
            2 -> 0.68f
            else -> 0.79f
        }
    }

    var isLoaded by remember(thumbUrl) { mutableStateOf(false) }
    var aspectRatio by remember(thumbUrl) { mutableStateOf<Float?>(null) }

    com.example.ui.components.PhotosetEditorialCard(
        imageUrl = thumbUrl,
        index = index,
        contentDescription = "Photo ${index + 1}",
        isBetaTest = isBetaTest,
        isLoaded = isLoaded,
        onImageSuccess = { state ->
            val drawable = state.result.drawable
            val w = drawable.intrinsicWidth
            val h = drawable.intrinsicHeight
            if (w > 0 && h > 0) {
                aspectRatio = (w.toFloat() / h.toFloat()).coerceIn(0.45f, 2.2f)
            }
            isLoaded = true
        },
        onImageError = {
            isLoaded = true
        },
        onClick = onClick,
        imageModifier = Modifier.fillMaxSize(),
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(
                animationSpec = tween(
                    durationMillis = 360,
                    easing = CubicBezierEasing(0.22f, 1.0f, 0.36f, 1.0f)
                )
            )
            .aspectRatio(aspectRatio ?: placeholderRatio)
            .testTag("photoset_grid_item_$index")
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PhotosetPreviewOverlay(
    items: List<ViperPhotosetItem>,
    initialIndex: Int,
    onClose: () -> Unit
) {
    val coroutineScope = rememberCoroutineScope()
    val pagerState = rememberPagerState(
        initialPage = initialIndex.coerceIn(0, (items.size - 1).coerceAtLeast(0)),
        pageCount = { items.size }
    )
    var isCurrentPageZoomed by remember { mutableStateOf(false) }
    var showControls by remember { mutableStateOf(true) }

    LaunchedEffect(pagerState.currentPage) {
        isCurrentPageZoomed = false
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .testTag("photoset_preview_overlay")
    ) {
        HorizontalPager(
            state = pagerState,
            userScrollEnabled = !isCurrentPageZoomed,
            beyondViewportPageCount = 1,
            modifier = Modifier.fillMaxSize()
        ) { page ->
            val photoItem = items[page]
            val originalHdUrl = remember(photoItem.originalUrl, photoItem.thumbnailUrl) {
                Vipercrape.getOriginalUrl(photoItem.originalUrl.ifBlank { photoItem.thumbnailUrl })
            }
            val fallbackThumbUrl = remember(photoItem.thumbnailUrl) {
                Vipercrape.getThumbnailUrl(photoItem.thumbnailUrl)
            }

            ZoomableImage(
                model = originalHdUrl,
                thumbnailModel = fallbackThumbUrl,
                contentDescription = "Full HD Photo ${page + 1}",
                resetKey = page == pagerState.currentPage,
                onZoomChanged = { zoomed ->
                    if (page == pagerState.currentPage) {
                        isCurrentPageZoomed = zoomed
                    }
                },
                onTap = {
                    showControls = !showControls
                },
                onNavigatePrevious = {
                    if (pagerState.currentPage > 0) {
                        coroutineScope.launch {
                            pagerState.animateScrollToPage(pagerState.currentPage - 1)
                        }
                    }
                },
                onNavigateNext = {
                    if (pagerState.currentPage < items.size - 1) {
                        coroutineScope.launch {
                            pagerState.animateScrollToPage(pagerState.currentPage + 1)
                        }
                    }
                },
                modifier = Modifier.fillMaxSize()
            )
        }

        // Top Bar (Back / Close button + Current Index / Total Pill)
        AnimatedVisibility(
            visible = showControls,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.14f))
                        .border(1.dp, Color.White.copy(alpha = 0.18f), CircleShape)
                        .clickable(onClick = onClose)
                        .testTag("photoset_preview_close_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = appIcon(AppIconRole.CANCEL_CLOSE),
                        contentDescription = "Close Preview",
                        tint = Color.White,
                        modifier = Modifier.size(22.dp)
                    )
                }

                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.14f))
                        .border(1.dp, Color.White.copy(alpha = 0.18f), CircleShape)
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                        .testTag("photoset_preview_counter"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "${pagerState.currentPage + 1} / ${items.size}",
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                // Balancing spacer for centered counter pill
                Spacer(modifier = Modifier.size(44.dp))
            }
        }
    }
}
