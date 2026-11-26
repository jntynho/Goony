package com.example.ui.screens

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.data.local.entity.ActorEntity
import com.example.data.util.ActorPhotoFraming
import com.example.network.StashPerformer
import com.example.network.Vipercrape
import com.example.network.ViperPhotosetItem
import com.example.ui.MainViewModel
import com.example.ui.components.ActorDetailsDialog
import com.example.ui.components.ZoomableImage
import com.example.ui.components.applyActorZoomAndPan
import com.example.ui.theme.LocalAccentColor
import com.example.ui.theme.LocalBetaTestPrivacy
import com.example.ui.theme.LocalVaultPalette
import com.example.ui.theme.icons.AppIconRole
import com.example.ui.theme.icons.appIcon
import com.example.ui.theme.privacyImageBlur
import kotlinx.coroutines.launch

private data class PhotosetAdjustActorTarget(
    val performer: StashPerformer,
    val photoUrl: String
)

/**
 * Dedicated ViperGirls / JavTrailers Photoset / Gallery screen.
 * - Displays all photos in a balanced 2-column vertical Masonry grid using lightweight thumbnail URLs.
 * - Tapping any photo opens the full-screen HD PhotosetPreviewOverlay with Original HD quality,
 *   pinch-to-zoom, horizontal paging, and a top-right 3-dots menu to set the photo as an actress's profile photo.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PhotosetScreen(
    viewModel: MainViewModel,
    title: String,
    items: List<ViperPhotosetItem>,
    femalePerformers: List<StashPerformer> = emptyList(),
    isJavStash: Boolean = false,
    initialPreviewIndex: Int? = null,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalVaultPalette.current
    val isBetaTest = LocalBetaTestPrivacy.current
    val settings by viewModel.settings.collectAsStateWithLifecycle()

    val firstThumbKey = items.firstOrNull()?.thumbnailUrl.orEmpty()
    var activePreviewIndex by rememberSaveable(title, firstThumbKey) { mutableStateOf(initialPreviewIndex) }
    val staggeredGridState = com.example.ui.components.rememberRestorableLazyStaggeredGridState(
        scrollKey = "photoset_grid_${title.hashCode()}_${firstThumbKey.hashCode()}",
        viewModel = viewModel,
        itemCount = items.size
    )
    val sharedShimmerBrush = com.example.ui.components.rememberPhotosetShimmerBrush()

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
                                    imageVector = appIcon(AppIconRole.GALLERY),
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
                        key = { idx, item -> "${idx}_${item.originalUrl.ifBlank { item.thumbnailUrl }}" }
                    ) { index, item ->
                        val isJavPhotosetItem = isJavStash ||
                            item.originalUrl.contains("pics.dmm.co.jp", ignoreCase = true) ||
                            item.thumbnailUrl.contains("pics.dmm.co.jp", ignoreCase = true)
                        PhotosetMasonryCard(
                            item = item,
                            index = index,
                            isBetaTest = isBetaTest,
                            preferOriginalDirect = settings.highQualityJavPhotoset && isJavPhotosetItem,
                            shimmerBrush = sharedShimmerBrush,
                            onClick = {
                                activePreviewIndex = index
                            }
                        )
                    }
                }
            }
        }

        // Full-Screen HD Preview Overlay
        AnimatedVisibility(
            visible = activePreviewIndex != null && items.isNotEmpty(),
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(150)),
            modifier = Modifier
                .fillMaxSize()
                .zIndex(50f)
        ) {
            val startIdx = (activePreviewIndex ?: 0).coerceIn(0, (items.size - 1).coerceAtLeast(0))
            key(startIdx) {
                PhotosetPreviewOverlay(
                    viewModel = viewModel,
                    items = items,
                    femalePerformers = femalePerformers,
                    isJavStash = isJavStash,
                    initialIndex = startIdx,
                    onClose = { activePreviewIndex = null }
                )
            }
        }
    }
}

@Composable
private fun PhotosetMasonryCard(
    item: ViperPhotosetItem,
    index: Int,
    isBetaTest: Boolean,
    preferOriginalDirect: Boolean = false,
    shimmerBrush: Brush,
    onClick: () -> Unit
) {
    val fallbackThumbUrl = remember(item.thumbnailUrl, item.originalUrl) {
        Vipercrape.getThumbnailUrl(item.thumbnailUrl.ifBlank { item.originalUrl })
    }
    val displayUrl = remember(item.originalUrl, item.thumbnailUrl, preferOriginalDirect) {
        if (preferOriginalDirect) {
            Vipercrape.getOriginalUrl(item.originalUrl.ifBlank { item.thumbnailUrl })
        } else {
            fallbackThumbUrl
        }
    }
    val placeholderRatio = remember(index) {
        when (index % 4) {
            0 -> 0.72f
            1 -> 0.86f
            2 -> 0.68f
            else -> 0.79f
        }
    }

    val cachedRatio = remember(displayUrl) {
        com.example.ui.components.PhotosetAspectRatioCache.get(displayUrl)
    }
    var isLoaded by remember(displayUrl) { mutableStateOf(false) }
    var wasInstantMemoryHit by remember(displayUrl) { mutableStateOf(cachedRatio != null) }
    var resolvedRatio by remember(displayUrl) { mutableStateOf(cachedRatio) }
    var animateRatioChange by remember(displayUrl) { mutableStateOf(false) }

    val targetRatio = resolvedRatio ?: placeholderRatio
    val smoothAspectRatio by animateFloatAsState(
        targetValue = targetRatio,
        animationSpec = if (animateRatioChange) {
            spring(
                dampingRatio = Spring.DampingRatioNoBouncy,
                stiffness = 240f,
                visibilityThreshold = 0.002f
            )
        } else {
            snap()
        },
        label = "photoset_adaptive_ratio_$index"
    )

    com.example.ui.components.PhotosetEditorialCard(
        imageUrl = displayUrl,
        index = index,
        contentDescription = "Photo ${index + 1}",
        isBetaTest = isBetaTest,
        isLoaded = isLoaded,
        instantReveal = wasInstantMemoryHit,
        highQuality = preferOriginalDirect,
        fallbackImageUrl = if (preferOriginalDirect) fallbackThumbUrl else null,
        shimmerBrush = shimmerBrush,
        onImageSuccess = { state ->
            if (state.result.dataSource == coil.decode.DataSource.MEMORY_CACHE) {
                wasInstantMemoryHit = true
            }
            val drawable = state.result.drawable
            val w = drawable.intrinsicWidth
            val h = drawable.intrinsicHeight
            if (w > 0 && h > 0) {
                val decodedRatio = (w.toFloat() / h.toFloat()).coerceIn(0.45f, 2.2f)
                com.example.ui.components.PhotosetAspectRatioCache.put(displayUrl, decodedRatio)
                val previousRatio = resolvedRatio ?: placeholderRatio
                val significantDelta = kotlin.math.abs(decodedRatio - previousRatio) > 0.03f
                animateRatioChange = cachedRatio == null && !wasInstantMemoryHit && significantDelta
                resolvedRatio = decodedRatio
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
            .aspectRatio(smoothAspectRatio)
            .testTag("photoset_grid_item_$index")
    )
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
internal fun PhotosetPreviewOverlay(
    viewModel: MainViewModel,
    items: List<ViperPhotosetItem>,
    femalePerformers: List<StashPerformer>,
    isJavStash: Boolean,
    initialIndex: Int,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val palette = LocalVaultPalette.current
    val accent = LocalAccentColor.current
    val isBetaTest = LocalBetaTestPrivacy.current
    val coroutineScope = rememberCoroutineScope()

    val allActors by viewModel.allActors.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()

    val pagerState = rememberPagerState(
        initialPage = initialIndex.coerceIn(0, (items.size - 1).coerceAtLeast(0)),
        pageCount = { items.size }
    )
    var isCurrentPageZoomed by remember { mutableStateOf(false) }
    var showControls by remember { mutableStateOf(true) }
    var showOptionsSheet by remember { mutableStateOf(false) }
    var isActressListExpanded by remember { mutableStateOf(false) }
    var adjustTarget by remember { mutableStateOf<PhotosetAdjustActorTarget?>(null) }

    val currentPhotoHdUrl = remember(items, pagerState.currentPage) {
        val currentItem = items.getOrNull(pagerState.currentPage)
        if (currentItem != null) {
            Vipercrape.getOriginalUrl(currentItem.originalUrl.ifBlank { currentItem.thumbnailUrl })
        } else {
            ""
        }
    }

    LaunchedEffect(pagerState.currentPage) {
        isCurrentPageZoomed = false
    }

    BackHandler {
        when {
            adjustTarget != null -> adjustTarget = null
            showOptionsSheet -> {
                showOptionsSheet = false
                isActressListExpanded = false
            }
            else -> onClose()
        }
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

        // Top Bar (Close button + Current Index / Total Pill + Top-Right 3-Dots Button)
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

                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.14f))
                        .border(1.dp, Color.White.copy(alpha = 0.18f), CircleShape)
                        .clickable {
                            isActressListExpanded = false
                            showOptionsSheet = true
                        }
                        .testTag("photoset_preview_more_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = appIcon(AppIconRole.MORE_VERT),
                        contentDescription = "Photo Options",
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }

        if (showOptionsSheet) {
            val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
            val chevronRotation by animateFloatAsState(
                targetValue = if (isActressListExpanded) 180f else 0f,
                animationSpec = tween(durationMillis = 220, easing = CubicBezierEasing(0.22f, 1.0f, 0.36f, 1.0f)),
                label = "photoset_actress_expand_chevron"
            )

            ModalBottomSheet(
                onDismissRequest = {
                    showOptionsSheet = false
                    isActressListExpanded = false
                },
                sheetState = sheetState,
                containerColor = palette.dialogBg,
                contentColor = palette.textPrimary,
                shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                dragHandle = {
                    Box(
                        modifier = Modifier
                            .padding(top = 12.dp, bottom = 6.dp)
                            .width(38.dp)
                            .height(4.dp)
                            .clip(CircleShape)
                            .background(palette.textSecondary.copy(alpha = 0.35f))
                    )
                },
                modifier = Modifier.testTag("photoset_options_bottom_sheet")
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .animateContentSize(
                            animationSpec = tween(
                                durationMillis = 260,
                                easing = CubicBezierEasing(0.22f, 1.0f, 0.36f, 1.0f)
                            )
                        )
                        .navigationBarsPadding()
                        .padding(horizontal = 12.dp)
                        .padding(top = 4.dp, bottom = 18.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    // Clean flat option row (no card background underneath)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                when {
                                    currentPhotoHdUrl.isBlank() -> {
                                        showOptionsSheet = false
                                        Toast.makeText(context, "Photo unavailable", Toast.LENGTH_SHORT).show()
                                    }
                                    femalePerformers.isEmpty() -> {
                                        showOptionsSheet = false
                                        Toast.makeText(context, "No female actress found in this scene", Toast.LENGTH_SHORT).show()
                                    }
                                    femalePerformers.size == 1 -> {
                                        val singleActress = femalePerformers.first()
                                        showOptionsSheet = false
                                        isActressListExpanded = false
                                        adjustTarget = PhotosetAdjustActorTarget(
                                            performer = singleActress,
                                            photoUrl = currentPhotoHdUrl
                                        )
                                    }
                                    else -> {
                                        isActressListExpanded = !isActressListExpanded
                                    }
                                }
                            }
                            .padding(horizontal = 16.dp, vertical = 14.dp)
                            .testTag("photoset_set_actor_photo_option"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        Icon(
                            imageVector = appIcon(AppIconRole.ACTOR),
                            contentDescription = "Set as Actor Profile Photo",
                            tint = accent,
                            modifier = Modifier.size(22.dp)
                        )
                        Text(
                            text = "Set as Actor Profile Photo",
                            color = palette.textPrimary,
                            fontSize = 15.5.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.weight(1f)
                        )
                        if (femalePerformers.size > 1) {
                            Icon(
                                imageVector = appIcon(AppIconRole.CHEVRON_DOWN),
                                contentDescription = if (isActressListExpanded) "Collapse Actresses" else "Choose Actress",
                                tint = palette.textSecondary,
                                modifier = Modifier
                                    .size(18.dp)
                                    .graphicsLayer { rotationZ = chevronRotation }
                            )
                        }
                    }

                    // Smoothly expandable actress suggestion list (clean flat rows, no cards)
                    AnimatedVisibility(
                        visible = isActressListExpanded && femalePerformers.size > 1,
                        enter = expandVertically(
                            animationSpec = tween(260, easing = CubicBezierEasing(0.22f, 1.0f, 0.36f, 1.0f))
                        ) + fadeIn(animationSpec = tween(220)),
                        exit = shrinkVertically(
                            animationSpec = tween(200, easing = CubicBezierEasing(0.4f, 0.0f, 1.0f, 1.0f))
                        ) + fadeOut(animationSpec = tween(160))
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp)
                                .testTag("photoset_actress_suggestions_list"),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            HorizontalDivider(
                                color = palette.border.copy(alpha = 0.25f),
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                            )

                            femalePerformers.forEach { performer ->
                                val savedActor = remember(performer.id, performer.name, allActors) {
                                    ActorPhotoFraming.findMatchingSavedActor(
                                        actors = allActors,
                                        id = performer.id,
                                        name = performer.name
                                    )
                                }
                                val framing = remember(savedActor, performer.imageUrl) {
                                    ActorPhotoFraming.resolveFraming(
                                        savedActor = savedActor,
                                        fallbackImageUrl = performer.imageUrl.orEmpty()
                                    )
                                }
                                val displayName = savedActor?.name?.takeIf { it.isNotBlank() } ?: performer.name

                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .minimumInteractiveComponentSize()
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable {
                                            showOptionsSheet = false
                                            isActressListExpanded = false
                                            adjustTarget = PhotosetAdjustActorTarget(
                                                performer = performer,
                                                photoUrl = currentPhotoHdUrl
                                            )
                                        }
                                        .padding(horizontal = 20.dp, vertical = 10.dp)
                                        .testTag("photoset_actress_suggestion_${performer.id}"),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(38.dp)
                                            .clip(CircleShape)
                                            .background(palette.surface),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (framing.imageUrl.isNotBlank()) {
                                            val avatarReq = remember(context, framing.imageUrl) {
                                                ImageRequest.Builder(context)
                                                    .data(framing.imageUrl)
                                                    .size(128, 128)
                                                    .crossfade(true)
                                                    .build()
                                            }
                                            AsyncImage(
                                                model = avatarReq,
                                                contentDescription = displayName,
                                                contentScale = ContentScale.Crop,
                                                alignment = BiasAlignment(framing.biasX, framing.biasY),
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .privacyImageBlur(isBetaTest)
                                                    .applyActorZoomAndPan(framing.zoom, framing.biasX, framing.biasY)
                                            )
                                        } else {
                                            Icon(
                                                imageVector = appIcon(AppIconRole.ACTOR),
                                                contentDescription = displayName,
                                                tint = palette.textSecondary.copy(alpha = 0.65f),
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                    }

                                    Text(
                                        text = displayName,
                                        color = palette.textPrimary,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        adjustTarget?.let { target ->
            val matchedSaved = remember(target.performer.id, target.performer.name, allActors) {
                ActorPhotoFraming.findMatchingSavedActor(
                    actors = allActors,
                    id = target.performer.id,
                    name = target.performer.name
                )
            }
            val actorForDialog = remember(matchedSaved, target, isJavStash) {
                matchedSaved ?: ActorEntity(
                    id = "photoset_preview_${target.performer.id}",
                    stashDbId = target.performer.id.takeIf { id ->
                        id.isNotBlank() &&
                            !id.startsWith("http", ignoreCase = true) &&
                            !id.startsWith("sexmex:", ignoreCase = true) &&
                            !id.startsWith("ph_", ignoreCase = true) &&
                            !id.startsWith("xh_", ignoreCase = true)
                    },
                    name = target.performer.name.trim(),
                    imageUrl = target.photoUrl,
                    originalImageUrl = target.photoUrl,
                    isJavStash = isJavStash || target.performer.isJavStash
                )
            }
            val apiKey = if (actorForDialog.isJavStash) {
                settings.javstashApiKey.ifBlank { com.example.data.TestDefaults.JAVSTASH_KEY }
            } else {
                settings.stashDbApiKey.ifBlank { com.example.data.TestDefaults.STASHDB_KEY }
            }

            ActorDetailsDialog(
                actor = actorForDialog,
                stashDbApiKey = apiKey,
                showDeleteOption = false,
                initialAdjustMode = true,
                initialSelectedImageUrl = target.photoUrl,
                adjustOnlyMode = true,
                onDismiss = { adjustTarget = null },
                onSave = { updatedActor ->
                    viewModel.saveActorProfilePhotoFromPhotoset(
                        performer = target.performer,
                        isJavStash = isJavStash,
                        updatedActor = updatedActor
                    ) { feedback ->
                        Toast.makeText(context, feedback, Toast.LENGTH_SHORT).show()
                    }
                },
                onDeleteCascade = {}
            )
        }
    }
}
