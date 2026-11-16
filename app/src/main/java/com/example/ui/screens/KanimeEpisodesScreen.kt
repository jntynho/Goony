package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.network.KanimeAnimeDetails
import com.example.network.KanimeEpisodeDetails
import com.example.network.KanimeEpisodeItem
import com.example.network.KstreamMediaItem
import com.example.network.kstreamScraper
import com.example.ui.ActiveInlineVideoPlayback
import com.example.ui.MainViewModel
import com.example.ui.components.ActionCircleButton
import com.example.ui.components.AppLottieLoadingAnimation
import com.example.ui.components.InlineCardPlayer
import com.example.ui.components.LocalActionButtonPressed
import com.example.ui.components.LocalActionMenuProgress
import com.example.ui.components.LocalActionsInteractive
import com.example.ui.components.ShimmerBrush
import com.example.ui.components.staggeredActionEntrance
import com.example.ui.components.vaultTopGlow
import com.example.ui.theme.LocalAccentColor
import com.example.ui.theme.LocalBetaTestPrivacy
import com.example.ui.theme.LocalVaultPalette
import com.example.ui.theme.VaultScrims
import com.example.ui.theme.icons.AppIconRole
import com.example.ui.theme.icons.appIcon
import com.example.ui.theme.privacyImageBlur
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun KanimeEpisodesScreen(
    viewModel: MainViewModel,
    item: KstreamMediaItem,
    modifier: Modifier = Modifier
) {
    val palette = LocalVaultPalette.current

    val activeInlineVideo by viewModel.activeInlineVideo.collectAsStateWithLifecycle()
    val resolvingCardId by viewModel.resolvingCardId.collectAsStateWithLifecycle()
    val resolvingStatus by viewModel.resolvingVideoStatus.collectAsStateWithLifecycle()
    val videoResolutionError by viewModel.videoResolutionError.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()

    var animeDetails by remember(item.id) { mutableStateOf<KanimeAnimeDetails?>(null) }
    var isAnimeLoading by remember(item.id) { mutableStateOf(true) }

    // Map caching loaded details for each episode URL
    var episodeDetailsMap by remember(item.id) { mutableStateOf<Map<String, KanimeEpisodeDetails>>(emptyMap()) }
    var loadingEpisodeUrls by remember(item.id) { mutableStateOf<Set<String>>(emptySet()) }

    // Track which episode Gallery card currently has its Play button overlay popped open
    var activeGalleryCardId by remember(item.id) { mutableStateOf<String?>(null) }

    // Limit concurrent episode detail scrapes to keep network and UI completely smooth
    val fetchSemaphore = remember(item.id) { Semaphore(permits = 2) }

    val listState = rememberLazyListState()

    // Initial Load: Fetch overall anime details and initial episode atomically before clearing loading flag
    LaunchedEffect(item.id) {
        isAnimeLoading = true
        try {
            val result = kstreamScraper.getAnimeDetails(item)
            if (result.defaultEpisodeDetails != null) {
                val updatedMap = episodeDetailsMap.toMutableMap()
                updatedMap[result.defaultEpisodeDetails.episodeUrl] = result.defaultEpisodeDetails
                updatedMap[item.episodeUrl] = result.defaultEpisodeDetails
                val matchedEp = result.episodes.firstOrNull {
                    it.episodeUrl == result.defaultEpisodeDetails.episodeUrl ||
                        it.episodeNumber == result.defaultEpisodeDetails.episodeNumber
                }
                if (matchedEp != null) {
                    updatedMap[matchedEp.episodeUrl] = result.defaultEpisodeDetails
                }
                episodeDetailsMap = updatedMap
            }
            animeDetails = result
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            android.util.Log.e("KanimeEpisodes", "Failed to load anime details: ${e.message}")
        } finally {
            isAnimeLoading = false
        }
    }

    // Automatically stop inline video when its episode card scrolls off-screen or another card overlay opens
    LaunchedEffect(listState.firstVisibleItemIndex, listState.layoutInfo.visibleItemsInfo.size, activeGalleryCardId) {
        val currentInline = viewModel.activeInlineVideo.value
        if (currentInline != null && currentInline.cardId.startsWith("kanime_ep_")) {
            if (activeGalleryCardId != null && activeGalleryCardId != currentInline.cardId) {
                viewModel.closeInlineVideo(currentInline.cardId)
            } else {
                val isVisible = listState.layoutInfo.visibleItemsInfo.any { info ->
                    "kanime_ep_${info.key}" == currentInline.cardId || info.key == currentInline.cardId
                }
                if (!isVisible && listState.layoutInfo.visibleItemsInfo.isNotEmpty()) {
                    viewModel.closeInlineVideo(currentInline.cardId)
                }
            }
        }
    }

    // Clean up any active inline video or pending stream resolution when leaving the Episodes screen
    DisposableEffect(item.id) {
        onDispose {
            val currentInline = viewModel.activeInlineVideo.value
            if (currentInline != null && currentInline.cardId.startsWith("kanime_ep_")) {
                viewModel.closeInlineVideo(currentInline.cardId)
            }
            val currentResolving = viewModel.resolvingCardId.value
            if (currentResolving != null && currentResolving.startsWith("kanime_ep_")) {
                viewModel.cancelVideoResolution()
            }
        }
    }

    // List of all episodes sorted by episode number
    val episodeList = remember(animeDetails, item.episodeUrl) {
        animeDetails?.episodes.orEmpty().ifEmpty {
            val epNum = kstreamScraper.extractEpNumber(item.episodeUrl)
            listOf(
                KanimeEpisodeItem(
                    episodeNumber = epNum,
                    title = "Episode $epNum",
                    episodeUrl = item.episodeUrl
                )
            )
        }
    }

    // Clean base series title for fallback episode titles while individual episodes load
    val baseSeriesTitle = remember(item.title) {
        item.title
            .replace(Regex("""\s*-\s*Episode\s*\d+.*$""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""\s+Episode\s*\d+.*$""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""\s*-\s*\d+$"""), "")
            .replace(Regex("""\s+\d+$"""), "")
            .trim()
            .ifEmpty { item.title }
    }

    BackHandler {
        if (activeGalleryCardId != null) {
            activeGalleryCardId = null
        } else {
            val currentInline = viewModel.activeInlineVideo.value
            if (currentInline != null && currentInline.cardId.startsWith("kanime_ep_")) {
                viewModel.closeInlineVideo(currentInline.cardId)
            }
            viewModel.navigateBack()
        }
    }

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .testTag("kanime_episodes_screen"),
        containerColor = palette.bg,
        contentWindowInsets = WindowInsets.statusBars,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "Episodes",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-0.5).sp
                        ),
                        color = palette.textPrimary
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = {
                            val currentInline = viewModel.activeInlineVideo.value
                            if (currentInline != null && currentInline.cardId.startsWith("kanime_ep_")) {
                                viewModel.closeInlineVideo(currentInline.cardId)
                            }
                            viewModel.navigateBack()
                        },
                        modifier = Modifier.testTag("kanime_episodes_back_button")
                    ) {
                        Icon(
                            imageVector = appIcon(AppIconRole.BACK),
                            contentDescription = "Back",
                            tint = palette.textPrimary
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = palette.bg,
                    titleContentColor = palette.textPrimary
                )
            )
        }
    ) { innerPadding ->
        val navBottomPadding = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = 12.dp,
                bottom = 32.dp + navBottomPadding
            ),
            verticalArrangement = Arrangement.spacedBy(24.dp)
        ) {
            itemsIndexed(
                items = episodeList,
                key = { _, ep -> ep.episodeUrl }
            ) { index, episode ->
                val epDetails = episodeDetailsMap[episode.episodeUrl]
                val isEpLoading = (isAnimeLoading && epDetails == null) || (episode.episodeUrl in loadingEpisodeUrls)
                val cardId = "kanime_ep_${episode.episodeUrl}"

                // Lazily fetch details for each episode when it enters composition
                LaunchedEffect(episode.episodeUrl, isAnimeLoading) {
                    if (isAnimeLoading) return@LaunchedEffect
                    if (!episodeDetailsMap.containsKey(episode.episodeUrl)) {
                        loadingEpisodeUrls = loadingEpisodeUrls + episode.episodeUrl
                        try {
                            val fetched = fetchSemaphore.withPermit {
                                kstreamScraper.getEpisodeDetails(
                                    episodeUrl = episode.episodeUrl,
                                    fallbackTitle = "$baseSeriesTitle - ${episode.episodeNumber}",
                                    fallbackPoster = animeDetails?.posterUrl?.ifEmpty { item.posterUrl } ?: item.posterUrl
                                )
                            }
                            episodeDetailsMap = episodeDetailsMap + (episode.episodeUrl to fetched)
                        } catch (e: Exception) {
                            if (e is CancellationException) throw e
                            android.util.Log.e("KanimeEpisodes", "Failed to load episode ${episode.episodeNumber}: ${e.message}")
                        } finally {
                            loadingEpisodeUrls = loadingEpisodeUrls - episode.episodeUrl
                        }
                    }
                }

                KanimeEpisodeSection(
                    episode = episode,
                    episodeIndex = index,
                    totalEpisodes = episodeList.size,
                    episodeDetails = epDetails,
                    fallbackSeriesTitle = baseSeriesTitle,
                    fallbackPosterUrl = animeDetails?.posterUrl?.ifEmpty { item.posterUrl } ?: item.posterUrl,
                    fallbackDescription = animeDetails?.description?.ifEmpty { null },
                    isLoading = isEpLoading,
                    isActiveGalleryCard = activeGalleryCardId == cardId,
                    onActivateGalleryCard = { activeGalleryCardId = cardId },
                    onDismissGalleryCard = {
                        if (activeGalleryCardId == cardId) {
                            activeGalleryCardId = null
                        }
                    },
                    resolvingStatus = resolvingStatus,
                    isResolvingThisCard = resolvingCardId == cardId && (resolvingStatus != null || videoResolutionError != null),
                    resolutionError = if (resolvingCardId == cardId) videoResolutionError else null,
                    onDismissResolutionError = { viewModel.dismissVideoError() },
                    inlinePlayback = if (activeInlineVideo?.cardId == cardId) activeInlineVideo else null,
                    onCloseInlineVideo = { viewModel.closeInlineVideo(cardId) },
                    onFullscreenInlineVideo = { currentPos ->
                        viewModel.openFullscreenFromInline(cardId, currentPos, startInLandscape = true)
                    },
                    onFullscreenInlineVideoWithMode = { currentPos, startInLandscape ->
                        viewModel.openFullscreenFromInline(cardId, currentPos, startInLandscape = startInLandscape)
                    },
                    onEnterPipInlineVideo = { currentPos ->
                        viewModel.enterPipFromInline(cardId, currentPos)
                    },
                    exoPlayer = if (activeInlineVideo?.cardId == cardId) viewModel.sharedPlayerManager.getPlayer() else null,
                    enableVideoPlayerGestures = settings.enableVideoPlayerGestures,
                    lockInlinePlayerPortrait = settings.lockInlinePlayerPortrait,
                    translateDescriptions = settings.translateDescriptions,
                    descriptionTargetLang = settings.descriptionTargetLang,
                    onPlayEpisode = {
                        activeGalleryCardId = null
                        val playTitle = epDetails?.title?.takeIf { it.isNotBlank() }
                            ?: "$baseSeriesTitle - ${episode.episodeNumber}"
                        viewModel.playKanimeEpisode(
                            episode = episode.copy(title = playTitle),
                            cardId = cardId
                        )
                    }
                )
            }
        }
    }
}

@Composable
private fun KanimeEpisodeSection(
    episode: KanimeEpisodeItem,
    episodeIndex: Int,
    totalEpisodes: Int,
    episodeDetails: KanimeEpisodeDetails?,
    fallbackSeriesTitle: String,
    fallbackPosterUrl: String,
    fallbackDescription: String?,
    isLoading: Boolean,
    isActiveGalleryCard: Boolean,
    onActivateGalleryCard: () -> Unit,
    onDismissGalleryCard: () -> Unit,
    resolvingStatus: String?,
    isResolvingThisCard: Boolean,
    resolutionError: String?,
    onDismissResolutionError: () -> Unit,
    inlinePlayback: ActiveInlineVideoPlayback?,
    onCloseInlineVideo: () -> Unit,
    onFullscreenInlineVideo: (positionMs: Long) -> Unit,
    onFullscreenInlineVideoWithMode: (positionMs: Long, startInLandscape: Boolean) -> Unit,
    onEnterPipInlineVideo: (positionMs: Long) -> Unit,
    exoPlayer: androidx.media3.exoplayer.ExoPlayer?,
    enableVideoPlayerGestures: Boolean,
    lockInlinePlayerPortrait: Boolean,
    translateDescriptions: Boolean = true,
    descriptionTargetLang: String = "ar",
    onPlayEpisode: () -> Unit
) {
    val palette = LocalVaultPalette.current
    val accent = LocalAccentColor.current
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val isBetaTest = LocalBetaTestPrivacy.current
    val translationScope = rememberCoroutineScope()

    var isDescriptionExpanded by remember(episode.episodeUrl) { mutableStateOf(false) }
    var isDescriptionOverflowing by remember(episode.episodeUrl) { mutableStateOf(false) }

    // Title with only the episode number following the title
    val displayTitle = remember(episodeDetails?.title, fallbackSeriesTitle, episode.episodeNumber) {
        val rawTitle = episodeDetails?.title?.trim().orEmpty()
        if (rawTitle.isNotEmpty()) {
            val cleaned = rawTitle
                .replace(Regex("""\s*-\s*Episode\s*(\d+)""", RegexOption.IGNORE_CASE), " - $1")
                .replace(Regex("""\s+Episode\s*(\d+)""", RegexOption.IGNORE_CASE), " - $1")
                .trim()
            if (Regex("""\b${episode.episodeNumber}\b""").containsMatchIn(cleaned)) {
                cleaned
            } else {
                "$cleaned - ${episode.episodeNumber}"
            }
        } else {
            "$fallbackSeriesTitle - ${episode.episodeNumber}"
        }
    }

    val displayPoster = episodeDetails?.posterUrl?.takeIf { it.isNotBlank() } ?: fallbackPosterUrl
    val displayDate = episodeDetails?.date?.takeIf { it.isNotBlank() } ?: "Recently"
    val isUncensored = episodeDetails?.isUncensored
        ?: displayTitle.contains("uncensored", ignoreCase = true)

    val rawDisplayDescription = episodeDetails?.description?.takeIf { it.isNotBlank() && it != "No description available." }
        ?: fallbackDescription?.takeIf { it.isNotBlank() }
        ?: episodeDetails?.description?.takeIf { it.isNotBlank() }
        ?: "No description available."

    var translatedDescription by remember(rawDisplayDescription, descriptionTargetLang) {
        mutableStateOf<String?>(null)
    }
    var isShowingTranslatedDesc by remember(rawDisplayDescription, descriptionTargetLang) {
        mutableStateOf(false)
    }
    var isTranslatingDesc by remember(rawDisplayDescription, descriptionTargetLang) {
        mutableStateOf(false)
    }
    val displayDescription = if (isShowingTranslatedDesc && !translatedDescription.isNullOrBlank()) {
        translatedDescription!!
    } else {
        rawDisplayDescription
    }

    val shots = episodeDetails?.gallery.orEmpty()

    // Exact LinkCard popup animation states for Gallery Card
    val isOverlayActive = isActiveGalleryCard && inlinePlayback == null && !isResolvingThisCard
    var isPlayButtonPressed by remember { mutableStateOf(false) }
    var lastClickTime by remember { mutableLongStateOf(0L) }

    val menuProgress by animateFloatAsState(
        targetValue = if (isOverlayActive) 1f else 0f,
        animationSpec = if (isOverlayActive) {
            tween(durationMillis = 380, easing = CubicBezierEasing(0.16f, 1.0f, 0.3f, 1.0f))
        } else {
            tween(durationMillis = 240, easing = FastOutLinearInEasing)
        },
        label = "gallery_menu_progress_${episode.episodeNumber}"
    )

    val isOverlayVisible by remember {
        derivedStateOf { menuProgress > 0.001f }
    }

    val coverZoomScale by animateFloatAsState(
        targetValue = when {
            !isOverlayActive -> 1.0f
            isPlayButtonPressed -> 1.075f
            else -> 1.05f
        },
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessLow
        ),
        label = "gallery_cover_zoom_${episode.episodeNumber}"
    )

    val inlinePlayerAlpha by animateFloatAsState(
        targetValue = if (inlinePlayback != null) 1f else 0f,
        animationSpec = tween(
            durationMillis = if (inlinePlayback != null) 280 else 220,
            easing = FastOutSlowInEasing
        ),
        label = "kanime_inline_player_crossfade_${episode.episodeNumber}"
    )

    LaunchedEffect(isActiveGalleryCard) {
        if (!isActiveGalleryCard) {
            isPlayButtonPressed = false
        }
    }

    fun handleGalleryTap() {
        val now = System.currentTimeMillis()
        if (now - lastClickTime >= 150L) {
            lastClickTime = now
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            if (isOverlayActive) {
                onDismissGalleryCard()
            } else {
                onActivateGalleryCard()
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("kanime_episode_section_${episode.episodeNumber}"),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. Top Row: Poster on the left, Episode Title with Number + Badges on the right
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.Top
        ) {
            // Poster image (Aspect ratio 2:3) with smooth fade transition
            Box(
                modifier = Modifier
                    .width(115.dp)
                    .aspectRatio(2f / 3f)
                    .clip(RoundedCornerShape(14.dp))
                    .background(palette.cardBg)
                    .vaultTopGlow(cornerRadius = 14.dp)
                    .testTag("kanime_episode_poster_${episode.episodeNumber}"),
                contentAlignment = Alignment.Center
            ) {
                AnimatedContent(
                    targetState = displayPoster,
                    transitionSpec = {
                        fadeIn(animationSpec = tween(durationMillis = 320, easing = FastOutSlowInEasing)) togetherWith
                            fadeOut(animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing))
                    },
                    modifier = Modifier.fillMaxSize(),
                    label = "ep_poster_fade_${episode.episodeNumber}"
                ) { currentPosterUrl ->
                    var isImageLoaded by remember(currentPosterUrl) { mutableStateOf(false) }
                    var isImageError by remember(currentPosterUrl) { mutableStateOf(false) }

                    val imageAlpha by animateFloatAsState(
                        targetValue = if (isImageLoaded && !isImageError) 1f else 0f,
                        animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing),
                        label = "ep_poster_alpha_${episode.episodeNumber}"
                    )

                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        if (!isImageLoaded && !isImageError) {
                            val shimmerBrush = ShimmerBrush(targetValue = 900f)
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(palette.cardBg)
                                    .background(shimmerBrush)
                            )
                        }

                        if (!isImageError) {
                            AsyncImage(
                                model = ImageRequest.Builder(context)
                                    .data(currentPosterUrl)
                                    .crossfade(false)
                                    .build(),
                                contentDescription = displayTitle,
                                contentScale = ContentScale.Crop,
                                onSuccess = {
                                    isImageLoaded = true
                                    isImageError = false
                                },
                                onError = {
                                    isImageLoaded = true
                                    isImageError = true
                                },
                                modifier = Modifier
                                    .fillMaxSize()
                                    .graphicsLayer { alpha = imageAlpha }
                                    .privacyImageBlur(isBetaTest)
                            )
                        } else {
                            Icon(
                                imageVector = appIcon(AppIconRole.IMAGE),
                                contentDescription = "Image Error",
                                tint = palette.textSecondary.copy(alpha = 0.35f),
                                modifier = Modifier.size(32.dp)
                            )
                        }
                    }
                }
            }

            // Right Column: Title with episode number next to it, and Date + Censorship Badges
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(top = 2.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Title with episode number
                Text(
                    text = displayTitle,
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
                        lineHeight = 23.sp
                    ),
                    color = palette.textPrimary,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis
                )

                // Badges under title: Date and Censored/Uncensored
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Date Badge
                    Surface(
                        color = palette.cardBg,
                        shape = RoundedCornerShape(50),
                        border = BorderStroke(
                            width = 1.dp,
                            color = palette.textSecondary.copy(alpha = 0.15f)
                        )
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = appIcon(AppIconRole.CALENDAR),
                                contentDescription = null,
                                tint = palette.textSecondary,
                                modifier = Modifier.size(11.dp)
                            )
                            Text(
                                text = displayDate,
                                color = palette.textSecondary,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }

                    // Censorship Badge
                    val badgeBg = if (isUncensored) Color(0x284CAF50) else Color(0x28EF5350)
                    val badgeTextColor = if (isUncensored) Color(0xFF66BB6A) else Color(0xFFEF5350)
                    val badgeLabel = if (isUncensored) "Uncensored" else "Censored"

                    Surface(
                        color = badgeBg,
                        shape = RoundedCornerShape(50)
                    ) {
                        Text(
                            text = badgeLabel,
                            color = badgeTextColor,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }
            }
        }

        // 2. Description Card: 3 lines max by default, clickable to expand/collapse when overflowing
        val canExpand = isDescriptionOverflowing || isDescriptionExpanded
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .vaultTopGlow(cornerRadius = 14.dp)
                .clip(RoundedCornerShape(14.dp))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    enabled = canExpand
                ) { isDescriptionExpanded = !isDescriptionExpanded }
                .testTag(if (episodeIndex == 0) "kanime_desc_card" else "kanime_desc_card_${episode.episodeNumber}"),
            shape = RoundedCornerShape(14.dp),
            color = palette.cardBg
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp)
                    .animateContentSize(
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioLowBouncy,
                            stiffness = Spring.StiffnessLow
                        )
                    ),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Description",
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp
                        ),
                        color = accent
                    )

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (translateDescriptions &&
                            rawDisplayDescription.isNotBlank() &&
                            rawDisplayDescription != "No description available."
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(26.dp)
                                    .clip(CircleShape)
                                    .clickable(enabled = !isTranslatingDesc) {
                                        if (isShowingTranslatedDesc) {
                                            isShowingTranslatedDesc = false
                                        } else if (!translatedDescription.isNullOrBlank()) {
                                            isShowingTranslatedDesc = true
                                        } else {
                                            isTranslatingDesc = true
                                            translationScope.launch {
                                                val result = com.example.network.GoogleTranslateService.translateOnline(
                                                    text = rawDisplayDescription,
                                                    targetLang = descriptionTargetLang
                                                )
                                                isTranslatingDesc = false
                                                result.onSuccess { translated ->
                                                    translatedDescription = translated
                                                    isShowingTranslatedDesc = true
                                                }.onFailure {
                                                    android.widget.Toast.makeText(
                                                        context,
                                                        "Translation failed",
                                                        android.widget.Toast.LENGTH_SHORT
                                                    ).show()
                                                }
                                            }
                                        }
                                    }
                                    .testTag(
                                        if (episodeIndex == 0) {
                                            "kanime_translate_desc_button"
                                        } else {
                                            "kanime_translate_desc_button_${episode.episodeNumber}"
                                        }
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                if (isTranslatingDesc) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(14.dp),
                                        color = palette.textPrimary,
                                        strokeWidth = 1.6.dp
                                    )
                                } else {
                                    Icon(
                                        imageVector = appIcon(
                                            AppIconRole.TRANSLATE,
                                            isActive = isShowingTranslatedDesc
                                        ),
                                        contentDescription = if (isShowingTranslatedDesc) {
                                            "Show Original Description"
                                        } else {
                                            "Translate Description"
                                        },
                                        tint = if (isShowingTranslatedDesc) palette.textPrimary else palette.textSecondary,
                                        modifier = Modifier.size(17.dp)
                                    )
                                }
                            }
                        }

                        if (canExpand) {
                            Icon(
                                imageVector = appIcon(
                                    if (isDescriptionExpanded) AppIconRole.CHEVRON_UP else AppIconRole.CHEVRON_DOWN
                                ),
                                contentDescription = if (isDescriptionExpanded) "Collapse" else "Expand",
                                tint = palette.textSecondary.copy(alpha = 0.7f),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }

                if (isLoading && episodeDetails == null && fallbackDescription == null) {
                    val shimmerBrush = ShimmerBrush(targetValue = 900f)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(0.96f)
                                .height(13.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(palette.cardBg)
                                .background(shimmerBrush)
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(0.88f)
                                .height(13.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(palette.cardBg)
                                .background(shimmerBrush)
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(0.58f)
                                .height(13.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(palette.cardBg)
                                .background(shimmerBrush)
                        )
                    }
                } else {
                    val isRtlDesc = remember(displayDescription, descriptionTargetLang, isShowingTranslatedDesc) {
                        val baseLang = descriptionTargetLang.trim().lowercase()
                            .substringBefore('-').substringBefore('_')
                        val rtlLangs = setOf("ar", "he", "iw", "fa", "ur", "ps", "sd", "ug", "yi", "ku", "ckb", "dv")
                        (isShowingTranslatedDesc && baseLang in rtlLangs) || displayDescription.any { ch ->
                            val dir = Character.getDirectionality(ch)
                            dir == Character.DIRECTIONALITY_RIGHT_TO_LEFT ||
                                dir == Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC ||
                                dir == Character.DIRECTIONALITY_RIGHT_TO_LEFT_EMBEDDING ||
                                dir == Character.DIRECTIONALITY_RIGHT_TO_LEFT_OVERRIDE
                        }
                    }
                    val descLayoutDirection = if (isRtlDesc) LayoutDirection.Rtl else LayoutDirection.Ltr
                    val descStyle = MaterialTheme.typography.bodyMedium.copy(
                        fontSize = 13.5.sp,
                        lineHeight = 20.sp,
                        textDirection = if (isRtlDesc) TextDirection.Rtl else TextDirection.Ltr,
                        textAlign = TextAlign.Start
                    )
                    val textMeasurer = rememberTextMeasurer()
                    val bodyColor = palette.textPrimary.copy(alpha = 0.88f)
                    val seeMoreSuffix = " See More..."
                    val formattedSuffix = if (isRtlDesc) "\u2066$seeMoreSuffix\u2069" else seeMoreSuffix

                    CompositionLocalProvider(LocalLayoutDirection provides descLayoutDirection) {
                        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                            val maxWidthPx = constraints.maxWidth
                            val (collapsedAnnotatedText, overflowsThreeLines) = remember(
                                displayDescription,
                                maxWidthPx,
                                descStyle,
                                bodyColor,
                                accent,
                                isRtlDesc
                            ) {
                                if (maxWidthPx <= 0 || displayDescription.isBlank()) {
                                    AnnotatedString(displayDescription) to false
                                } else {
                                    val fullLayout = textMeasurer.measure(
                                        text = AnnotatedString(displayDescription),
                                        style = descStyle,
                                        layoutDirection = descLayoutDirection,
                                        constraints = Constraints(maxWidth = maxWidthPx)
                                    )
                                    if (fullLayout.lineCount <= 3) {
                                        buildAnnotatedString {
                                            withStyle(SpanStyle(color = bodyColor)) {
                                                append(displayDescription)
                                            }
                                        } to false
                                    } else {
                                        val line3End = fullLayout.getLineEnd(2, visibleEnd = true)
                                            .coerceAtMost(displayDescription.length)
                                        var low = 0
                                        var high = line3End
                                        var bestCut = (line3End - seeMoreSuffix.length).coerceAtLeast(0)

                                        while (low <= high) {
                                            val mid = (low + high) ushr 1
                                            val candidatePrefix = displayDescription.substring(0, mid)
                                                .trimEnd(' ', '\t', '\n', '.', ',', ';', ':', '-', '—')
                                            val isolatedCandidatePrefix = if (isRtlDesc) "\u2067$candidatePrefix\u2069" else candidatePrefix
                                            val candidateAnnotated = buildAnnotatedString {
                                                withStyle(SpanStyle(color = bodyColor)) {
                                                    append(isolatedCandidatePrefix)
                                                }
                                                withStyle(
                                                    SpanStyle(
                                                        color = accent,
                                                        fontWeight = FontWeight.SemiBold
                                                    )
                                                ) {
                                                    append(formattedSuffix)
                                                }
                                            }
                                            val candidateLayout = textMeasurer.measure(
                                                text = candidateAnnotated,
                                                style = descStyle,
                                                layoutDirection = descLayoutDirection,
                                                constraints = Constraints(maxWidth = maxWidthPx)
                                            )
                                            if (candidateLayout.lineCount <= 3) {
                                                bestCut = mid
                                                low = mid + 1
                                            } else {
                                                high = mid - 1
                                            }
                                        }

                                        val rawCutPrefix = displayDescription.substring(0, bestCut)
                                        val lastSpaceIdx = rawCutPrefix.lastIndexOf(' ')
                                        val cleanPrefix = if (lastSpaceIdx > bestCut - 10 && lastSpaceIdx > 0) {
                                            rawCutPrefix.substring(0, lastSpaceIdx)
                                        } else {
                                            rawCutPrefix
                                        }.trimEnd(' ', '\t', '\n', '.', ',', ';', ':', '-', '—')
                                        val isolatedCleanPrefix = if (isRtlDesc) "\u2067$cleanPrefix\u2069" else cleanPrefix

                                        val annotated = buildAnnotatedString {
                                            withStyle(SpanStyle(color = bodyColor)) {
                                                append(isolatedCleanPrefix)
                                            }
                                            withStyle(
                                                SpanStyle(
                                                    color = accent,
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                            ) {
                                                append(formattedSuffix)
                                            }
                                        }
                                        annotated to true
                                    }
                                }
                            }

                            SideEffect {
                                if (isDescriptionOverflowing != overflowsThreeLines) {
                                    isDescriptionOverflowing = overflowsThreeLines
                                }
                            }

                            if (isDescriptionExpanded || !overflowsThreeLines) {
                                Text(
                                    text = displayDescription,
                                    style = descStyle,
                                    color = bodyColor,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            } else {
                                Text(
                                    text = collapsedAnnotatedText,
                                    style = descStyle,
                                    maxLines = 3,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }
                }
            }
        }

        // 3. Gallery Section Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 2.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Gallery",
                style = MaterialTheme.typography.titleMedium.copy(
                    fontWeight = FontWeight.Bold,
                    fontSize = 17.sp
                ),
                color = palette.textPrimary
            )
        }

        // 4. 16:9 Gallery Card with LinkCard-style Play button popup & Inline Video Player
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .vaultTopGlow(cornerRadius = 14.dp)
                .clip(RoundedCornerShape(14.dp))
                .clipToBounds()
                .testTag(if (episodeIndex == 0) "kanime_gallery_card" else "kanime_gallery_card_${episode.episodeNumber}"),
            shape = RoundedCornerShape(14.dp),
            color = palette.cardBg
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clickable(
                        enabled = inlinePlayback == null && !isResolvingThisCard,
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) {
                        handleGalleryTap()
                    }
            ) {
                // Base Layer: Gallery Shots (hidden during inline video playback or stream resolution)
                if (inlinePlayback == null && !isResolvingThisCard) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                transformOrigin = TransformOrigin.Center
                                scaleX = coverZoomScale
                                scaleY = coverZoomScale
                            }
                            .then(
                                if (menuProgress > 0.01f) {
                                    Modifier.blur(
                                        radius = (8f * menuProgress).dp,
                                        edgeTreatment = BlurredEdgeTreatment.Rectangle
                                    )
                                } else Modifier
                            )
                    ) {
                        if (isLoading && shots.isEmpty()) {
                            val shimmerBrush = ShimmerBrush(targetValue = 900f)
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(palette.cardBg)
                                    .background(shimmerBrush)
                            )
                        } else if (shots.isEmpty()) {
                            Box(
                                modifier = Modifier.fillMaxSize(),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "No shots available",
                                    color = palette.textSecondary.copy(alpha = 0.7f),
                                    fontSize = 13.sp
                                )
                            }
                        } else {
                            val pagerState = rememberPagerState(pageCount = { shots.size })

                            // Automatically advance gallery shots smoothly when idle and overlay is closed
                            LaunchedEffect(shots, pagerState, isOverlayActive) {
                                if (shots.size > 1 && !isOverlayActive) {
                                    while (true) {
                                        delay(3500)
                                        if (!pagerState.isScrollInProgress && !isOverlayActive) {
                                            val nextPage = (pagerState.currentPage + 1) % shots.size
                                            pagerState.animateScrollToPage(
                                                page = nextPage,
                                                animationSpec = tween(durationMillis = 650, easing = FastOutSlowInEasing)
                                            )
                                        }
                                    }
                                }
                            }

                            HorizontalPager(
                                state = pagerState,
                                beyondViewportPageCount = 1,
                                userScrollEnabled = !isOverlayActive,
                                flingBehavior = PagerDefaults.flingBehavior(state = pagerState),
                                modifier = Modifier.fillMaxSize()
                            ) { pageIndex ->
                                val imgUrl = shots[pageIndex]
                                var isImageLoaded by remember(imgUrl) { mutableStateOf(false) }
                                var isImageError by remember(imgUrl) { mutableStateOf(false) }

                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .testTag("kanime_gallery_item_${episode.episodeNumber}_$pageIndex"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (!isImageLoaded && !isImageError) {
                                        val shimmerBrush = ShimmerBrush(targetValue = 900f)
                                        Box(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .background(palette.cardBg)
                                                .background(shimmerBrush)
                                        )
                                    }

                                    if (!isImageError) {
                                        AsyncImage(
                                            model = ImageRequest.Builder(context)
                                                .data(imgUrl)
                                                .crossfade(260)
                                                .build(),
                                            contentDescription = "Episode ${episode.episodeNumber} shot ${pageIndex + 1}",
                                            contentScale = ContentScale.Crop,
                                            onSuccess = {
                                                isImageLoaded = true
                                                isImageError = false
                                            },
                                            onError = {
                                                isImageLoaded = true
                                                isImageError = true
                                            },
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .privacyImageBlur(isBetaTest)
                                        )
                                    } else {
                                        Icon(
                                            imageVector = appIcon(AppIconRole.IMAGE),
                                            contentDescription = "Gallery Image Error",
                                            tint = palette.textSecondary.copy(alpha = 0.35f),
                                            modifier = Modifier.size(32.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // LinkCard-style Scrim & Pop-up Play Button Layer (when not playing inline video)
                if (inlinePlayback == null && !isResolvingThisCard) {
                    if (menuProgress > 0.001f) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer { alpha = menuProgress }
                                .background(VaultScrims.Overlay)
                                .clickable(
                                    enabled = isOverlayActive,
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null
                                ) {
                                    handleGalleryTap()
                                }
                        )
                    }

                    if (isOverlayVisible) {
                        CompositionLocalProvider(
                            LocalActionsInteractive provides isOverlayActive,
                            LocalActionMenuProgress provides menuProgress,
                            LocalActionButtonPressed provides { pressed -> isPlayButtonPressed = pressed }
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = 8.dp, vertical = 4.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                ActionCircleButton(
                                    label = "Play",
                                    color = accent,
                                    onClick = onPlayEpisode,
                                    iconVector = appIcon(AppIconRole.PLAY),
                                    modifier = Modifier
                                        .staggeredActionEntrance(
                                            progress = menuProgress,
                                            indexFromLeft = 0,
                                            totalItems = 1
                                        )
                                        .testTag(
                                            if (episodeIndex == 0) "kanime_watch_episode_button"
                                            else "kanime_watch_episode_button_${episode.episodeNumber}"
                                        )
                                )
                            }
                        }
                    }
                }

                // Inline Video Player Layer inside the Gallery Card
                if (inlinePlayback != null) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer { alpha = inlinePlayerAlpha }
                    ) {
                        InlineCardPlayer(
                            title = inlinePlayback.title,
                            qualities = inlinePlayback.qualities,
                            subtitles = inlinePlayback.subtitles,
                            defaultHeaders = inlinePlayback.headers,
                            initialPositionMs = inlinePlayback.initialPositionMs,
                            exoPlayer = exoPlayer,
                            enableGestures = enableVideoPlayerGestures,
                            lockInlinePortrait = lockInlinePlayerPortrait,
                            onClose = onCloseInlineVideo,
                            onFullscreen = onFullscreenInlineVideo,
                            onFullscreenWithMode = onFullscreenInlineVideoWithMode,
                            onEnterPip = onEnterPipInlineVideo,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }

                // Inline Resolution & Progress Overlay inside the Gallery Card
                if (isResolvingThisCard && resolvingStatus != null) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(palette.surface)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = {}
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        AppLottieLoadingAnimation(
                            modifier = Modifier
                                .size(70.dp)
                                .align(Alignment.Center)
                        )
                        if (resolvingStatus.isNotBlank()) {
                            Text(
                                text = resolvingStatus,
                                color = palette.textPrimary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                textAlign = TextAlign.Center,
                                lineHeight = 16.sp,
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .padding(bottom = 12.dp, start = 16.dp, end = 16.dp)
                            )
                        }
                    }
                } else if (isResolvingThisCard && resolutionError != null) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(palette.surface)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = {}
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.padding(20.dp)
                        ) {
                            Icon(
                                imageVector = appIcon(AppIconRole.ERROR),
                                contentDescription = "Resolution Error",
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(36.dp)
                            )
                            Text(
                                text = resolutionError,
                                color = palette.textPrimary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                textAlign = TextAlign.Center,
                                lineHeight = 16.sp,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis
                            )
                            Button(
                                onClick = onDismissResolutionError,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = accent,
                                    contentColor = Color.White
                                ),
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp)
                            ) {
                                Text("OK", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }

        // Subtle divider between episodes when multiple episodes exist
        if (episodeIndex < totalEpisodes - 1) {
            HorizontalDivider(
                modifier = Modifier.padding(top = 10.dp),
                thickness = 1.dp,
                color = palette.textSecondary.copy(alpha = 0.12f)
            )
        }
    }
}
