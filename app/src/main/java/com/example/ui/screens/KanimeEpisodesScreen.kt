package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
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
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlin.math.abs

private val EPISODE_POSTER_WIDTH = 115.dp
private const val EPISODE_POSTER_RATIO = 2f / 3f
private val EPISODE_CARD_RADIUS = 14.dp
private val EPISODE_BADGE_HEIGHT = 26.dp
private val EPISODE_DESC_HEADER_HEIGHT = 36.dp
private val EPISODE_GALLERY_HEADER_HEIGHT = 24.dp
private val EPISODE_SECTION_GAP = 16.dp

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

    val scrollKey = remember(item.id) { "kanime_episodes_${item.id}" }

    // List of all episodes sorted by episode number
    val episodeList = remember(animeDetails, item.episodeUrl, item.posterUrl) {
        animeDetails?.episodes.orEmpty().ifEmpty {
            val epNum = kstreamScraper.extractEpNumber(item.episodeUrl)
            listOf(
                KanimeEpisodeItem(
                    episodeNumber = epNum,
                    title = "Episode $epNum",
                    episodeUrl = item.episodeUrl,
                    posterUrl = item.posterUrl
                )
            )
        }
    }

    val listState = com.example.ui.components.rememberRestorableLazyListState(
        scrollKey = scrollKey,
        viewModel = viewModel,
        itemCount = if (isAnimeLoading) 0 else episodeList.size,
        isLoading = isAnimeLoading
    )

    // Target episode index matching the catalogue item tapped by the user (e.g., Episode 6)
    val targetEpNumber = remember(item.episodeUrl, item.title) {
        val fromUrl = kstreamScraper.extractEpNumber(item.episodeUrl)
        if (fromUrl > 1) {
            fromUrl
        } else {
            Regex("""(?:episode|ep\.?)\s*(\d+)""", RegexOption.IGNORE_CASE)
                .find(item.title)?.groupValues?.get(1)?.toIntOrNull()
                ?: Regex("""-\s*(\d+)\s*$""").find(item.title)?.groupValues?.get(1)?.toIntOrNull()
                ?: fromUrl
        }
    }
    val targetEpisodeIndex = remember(episodeList, item.episodeUrl, targetEpNumber) {
        val normalizedTarget = item.episodeUrl.trimEnd('/')
        val exactIdx = episodeList.indexOfFirst {
            it.episodeUrl.trimEnd('/').equals(normalizedTarget, ignoreCase = true)
        }
        if (exactIdx >= 0) {
            exactIdx
        } else {
            episodeList.indexOfFirst { it.episodeNumber == targetEpNumber }.coerceAtLeast(0)
        }
    }

    var hasAutoScrolledToTarget by remember(item.id, item.episodeUrl) { mutableStateOf(false) }
    var isAutoScrollingToTarget by remember(item.id, item.episodeUrl) { mutableStateOf(false) }
    var settledActiveEpisodeUrl by remember(item.id) { mutableStateOf<String?>(null) }

    val transitionSettledState = com.example.ui.components.LocalScreenTransitionSettledState.current

    // Initial Load: Fetch overall anime details and initial episode atomically before clearing loading flag
    LaunchedEffect(item.id) {
        isAnimeLoading = true
        com.example.ui.components.awaitScreenTransitionSettled(transitionSettledState)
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

    // 2-Stage Smooth Entrance:
    // 1. Wait until Skeleton clears and Episode 1 (index 0) is composed & rendered cleanly
    // 2. Smoothly scroll to the target episode (e.g. Episode 5) while pausing intermediate episode scrapes
    LaunchedEffect(isAnimeLoading, animeDetails, targetEpisodeIndex) {
        if (!isAnimeLoading && animeDetails != null && !hasAutoScrolledToTarget) {
            hasAutoScrolledToTarget = true
            val savedScroll = viewModel.getScrollPosition(scrollKey)
            if (targetEpisodeIndex > 0 && savedScroll.first == 0 && savedScroll.second == 0) {
                // Ensure the LazyColumn has laid out Episode 1 and knows the full episode list before scrolling
                snapshotFlow {
                    listState.layoutInfo.visibleItemsInfo.isNotEmpty() &&
                        listState.layoutInfo.totalItemsCount > targetEpisodeIndex
                }.first { it }
                // Let Episode 1 settle visibly for a beat after skeleton loading before gliding down
                delay(280L)
                isAutoScrollingToTarget = true
                try {
                    listState.animateScrollToItem(index = targetEpisodeIndex)
                } catch (e: Exception) {
                    if (e is CancellationException) throw e
                } finally {
                    isAutoScrollingToTarget = false
                }
            }
        }
    }

    // Single lightweight screen-level focus tracker:
    // Only the ONE episode where vertical scrolling settled gets Gallery auto-scroll.
    LaunchedEffect(listState, isAnimeLoading, isAutoScrollingToTarget) {
        if (isAnimeLoading || isAutoScrollingToTarget) {
            settledActiveEpisodeUrl = null
            return@LaunchedEffect
        }
        snapshotFlow {
            if (listState.isScrollInProgress) {
                null
            } else {
                val layoutInfo = listState.layoutInfo
                val visible = layoutInfo.visibleItemsInfo
                if (visible.isEmpty()) {
                    null
                } else {
                    val viewportCenter = (layoutInfo.viewportStartOffset + layoutInfo.viewportEndOffset) / 2
                    visible.minByOrNull { info ->
                        val itemCenter = info.offset + info.size / 2
                        abs(itemCenter - viewportCenter)
                    }?.key as? String
                }
            }
        }.distinctUntilChanged().collect { candidateKey ->
            if (candidateKey == null) {
                settledActiveEpisodeUrl = null
            } else {
                // Short settle check so momentary scroll pauses don't flicker gallery timers
                delay(220L)
                if (!listState.isScrollInProgress && !isAutoScrollingToTarget) {
                    settledActiveEpisodeUrl = candidateKey
                }
            }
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

    val navBottomPadding = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val listContentPadding = PaddingValues(
        start = 16.dp,
        end = 16.dp,
        top = 12.dp,
        bottom = 32.dp + navBottomPadding
    )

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
        if (isAnimeLoading) {
            LazyColumn(
                userScrollEnabled = false,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .testTag("kanime_episodes_skeleton_list"),
                contentPadding = listContentPadding,
                verticalArrangement = Arrangement.spacedBy(24.dp)
            ) {
                items(2, key = { "kanime_ep_initial_skeleton_$it" }) { idx ->
                    KanimeEpisodeSectionSkeleton(
                        showTranslatePlaceholder = settings.translateDescriptions,
                        showDivider = idx == 0
                    )
                }
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentPadding = listContentPadding,
                verticalArrangement = Arrangement.spacedBy(24.dp)
            ) {
                itemsIndexed(
                    items = episodeList,
                    key = { _, ep -> ep.episodeUrl }
                ) { index, episode ->
                    val epDetails = episodeDetailsMap[episode.episodeUrl]
                    val isEpLoading = (epDetails == null) && (isAnimeLoading || episode.episodeUrl in loadingEpisodeUrls)
                    val cardId = "kanime_ep_${episode.episodeUrl}"

                    // Lazily fetch details for each episode without causing mid-scroll jank
                    LaunchedEffect(episode.episodeUrl, isAnimeLoading, isAutoScrollingToTarget) {
                        if (isAnimeLoading) return@LaunchedEffect
                        // Skip intermediate episodes while auto-gliding from Episode 1 -> target episode
                        if (isAutoScrollingToTarget && index != 0 && index != targetEpisodeIndex) {
                            return@LaunchedEffect
                        }
                        if (!episodeDetailsMap.containsKey(episode.episodeUrl)) {
                            // Brief debounce during active user flinging so we only scrape settled/visible items
                            if (listState.isScrollInProgress && index != targetEpisodeIndex) {
                                snapshotFlow { listState.isScrollInProgress }.first { !it }
                            }
                            if (episodeDetailsMap.containsKey(episode.episodeUrl)) return@LaunchedEffect
                            loadingEpisodeUrls = loadingEpisodeUrls + episode.episodeUrl
                            try {
                                val epFallbackPoster = episode.posterUrl
                                    .ifEmpty { animeDetails?.posterUrl?.ifEmpty { item.posterUrl } ?: item.posterUrl }
                                val fetched = fetchSemaphore.withPermit {
                                    kstreamScraper.getEpisodeDetails(
                                        episodeUrl = episode.episodeUrl,
                                        fallbackTitle = "$baseSeriesTitle - ${episode.episodeNumber}",
                                        fallbackPoster = epFallbackPoster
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
                        isAutoScrollGalleryActive = settledActiveEpisodeUrl == episode.episodeUrl,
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
                        onCancelResolution = { viewModel.cancelVideoResolution() },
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
}

/**
 * Exact-geometry skeleton matching every block of KanimeEpisodeSection:
 * - Top Row: 115dp 2:3 Poster + 2 Title shimmer lines + 2 26dp capsule Badge pills
 * - Borderless Description Block: 36dp Header row + 6dp spacer + 3 body lines (matching 22sp rhythm)
 * - Gallery Block: 24dp Header bar + 16:9 rounded frame
 */
@Composable
private fun KanimeEpisodeSectionSkeleton(
    showTranslatePlaceholder: Boolean,
    showDivider: Boolean
) {
    val palette = LocalVaultPalette.current
    val shimmerBrush = ShimmerBrush(targetValue = 900f)

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(EPISODE_SECTION_GAP)
    ) {
        // 1. Top Row: Poster + Title & Badges
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.Top
        ) {
            Box(
                modifier = Modifier
                    .width(EPISODE_POSTER_WIDTH)
                    .aspectRatio(EPISODE_POSTER_RATIO)
                    .clip(RoundedCornerShape(EPISODE_CARD_RADIUS))
                    .background(palette.cardBg)
                    .background(shimmerBrush)
            )

            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(top = 2.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.92f)
                            .height(18.dp)
                            .clip(RoundedCornerShape(5.dp))
                            .background(palette.cardBg)
                            .background(shimmerBrush)
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.58f)
                            .height(18.dp)
                            .clip(RoundedCornerShape(5.dp))
                            .background(palette.cardBg)
                            .background(shimmerBrush)
                    )
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .width(92.dp)
                            .height(EPISODE_BADGE_HEIGHT)
                            .clip(RoundedCornerShape(50))
                            .background(palette.cardBg)
                            .background(shimmerBrush)
                    )
                    Box(
                        modifier = Modifier
                            .width(84.dp)
                            .height(EPISODE_BADGE_HEIGHT)
                            .clip(RoundedCornerShape(50))
                            .background(palette.cardBg)
                            .background(shimmerBrush)
                    )
                }
            }
        }

        // 2. Borderless Description Skeleton (exact Scene Details spacing)
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(EPISODE_DESC_HEADER_HEIGHT),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .width(106.dp)
                        .height(18.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(palette.cardBg)
                        .background(shimmerBrush)
                )
                if (showTranslatePlaceholder) {
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(palette.cardBg)
                            .background(shimmerBrush)
                    )
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(14.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(palette.cardBg)
                        .background(shimmerBrush)
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.92f)
                        .height(14.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(palette.cardBg)
                        .background(shimmerBrush)
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.64f)
                        .height(14.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(palette.cardBg)
                        .background(shimmerBrush)
                )
            }
        }

        // 3. Gallery Header & 16:9 Frame Skeleton
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(EPISODE_GALLERY_HEADER_HEIGHT),
                contentAlignment = Alignment.CenterStart
            ) {
                Box(
                    modifier = Modifier
                        .width(68.dp)
                        .height(17.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(palette.cardBg)
                        .background(shimmerBrush)
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .clip(RoundedCornerShape(EPISODE_CARD_RADIUS))
                    .background(palette.cardBg)
                    .background(shimmerBrush)
            )
        }

        if (showDivider) {
            HorizontalDivider(
                modifier = Modifier.padding(top = 8.dp),
                thickness = 1.dp,
                color = palette.textSecondary.copy(alpha = 0.12f)
            )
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
    isAutoScrollGalleryActive: Boolean,
    isActiveGalleryCard: Boolean,
    onActivateGalleryCard: () -> Unit,
    onDismissGalleryCard: () -> Unit,
    resolvingStatus: String?,
    isResolvingThisCard: Boolean,
    resolutionError: String?,
    onCancelResolution: () -> Unit = {},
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

    // Per-episode poster: never flash a shared series poster while this episode's own poster is still loading
    val displayPoster = when {
        episodeDetails != null -> episodeDetails.posterUrl.takeIf { it.isNotBlank() }
            ?: episode.posterUrl.takeIf { it.isNotBlank() }
            ?: fallbackPosterUrl
        episode.posterUrl.isNotBlank() -> episode.posterUrl
        isLoading -> ""
        else -> fallbackPosterUrl
    }

    val displayDate = episodeDetails?.date?.takeIf { it.isNotBlank() } ?: "Recently"
    val isUncensored = episodeDetails?.isUncensored
        ?: displayTitle.contains("uncensored", ignoreCase = true)

    val cleanedRawDescription = remember(episodeDetails?.description, fallbackDescription) {
        val candidate = episodeDetails?.description?.trim()
            ?.takeIf { it.isNotBlank() && !it.equals("no description available.", ignoreCase = true) && !it.equals("no description available", ignoreCase = true) }
            ?: fallbackDescription?.trim()
                ?.takeIf { it.isNotBlank() && !it.equals("no description available.", ignoreCase = true) && !it.equals("no description available", ignoreCase = true) }
            ?: ""
        if (candidate.equals("null", ignoreCase = true) ||
            candidate.equals("undefined", ignoreCase = true) ||
            candidate.equals("none", ignoreCase = true) ||
            candidate.equals("n/a", ignoreCase = true)
        ) {
            ""
        } else {
            candidate
        }
    }

    var translatedDescription by remember(cleanedRawDescription, descriptionTargetLang) {
        mutableStateOf<String?>(null)
    }
    var isShowingTranslatedDesc by remember(cleanedRawDescription, descriptionTargetLang) {
        mutableStateOf(false)
    }
    var isTranslatingDesc by remember(cleanedRawDescription, descriptionTargetLang) {
        mutableStateOf(false)
    }
    val activeDescriptionText = if (isShowingTranslatedDesc && !translatedDescription.isNullOrBlank()) {
        translatedDescription!!
    } else {
        cleanedRawDescription
    }

    val shots = episodeDetails?.gallery.orEmpty()
    val isEpisodeMetadataPending = isLoading && episodeDetails == null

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
        verticalArrangement = Arrangement.spacedBy(EPISODE_SECTION_GAP)
    ) {
        // 1. Top Row: Per-Episode Poster on left, Title + Badges (or exact skeletons) on right
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.Top
        ) {
            // Episode-specific Poster image (Aspect ratio 2:3)
            Box(
                modifier = Modifier
                    .width(EPISODE_POSTER_WIDTH)
                    .aspectRatio(EPISODE_POSTER_RATIO)
                    .clip(RoundedCornerShape(EPISODE_CARD_RADIUS))
                    .background(palette.cardBg)
                    .vaultTopGlow(cornerRadius = EPISODE_CARD_RADIUS)
                    .testTag("kanime_episode_poster_${episode.episodeNumber}"),
                contentAlignment = Alignment.Center
            ) {
                if (displayPoster.isEmpty()) {
                    val shimmerBrush = ShimmerBrush(targetValue = 900f)
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(palette.cardBg)
                            .background(shimmerBrush)
                    )
                } else {
                    AnimatedContent(
                        targetState = displayPoster,
                        transitionSpec = {
                            fadeIn(animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing)) togetherWith
                                fadeOut(animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing))
                        },
                        modifier = Modifier.fillMaxSize(),
                        label = "ep_poster_fade_${episode.episodeNumber}"
                    ) { currentPosterUrl ->
                        var isImageLoaded by remember(currentPosterUrl) { mutableStateOf(false) }
                        var isImageError by remember(currentPosterUrl) { mutableStateOf(false) }
                        var wasMemoryCacheHit by remember(currentPosterUrl) { mutableStateOf(false) }

                        val imageAlpha = com.example.ui.components.rememberSceneCoverRevealAlpha(
                            isImageLoaded = isImageLoaded,
                            isImageError = isImageError,
                            wasMemoryCacheHit = wasMemoryCacheHit,
                            label = "ep_poster_alpha_${episode.episodeNumber}"
                        )

                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            if (imageAlpha < 0.99f && !isImageError) {
                                val shimmerBrush = ShimmerBrush(targetValue = 900f)
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .graphicsLayer { alpha = 1f - imageAlpha }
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
                                    onSuccess = { state ->
                                        if (state.result.dataSource == coil.decode.DataSource.MEMORY_CACHE) {
                                            wasMemoryCacheHit = true
                                        }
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
            }

            // Right Column: Title with episode number + Date & Censorship Badges
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(top = 2.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (isEpisodeMetadataPending) {
                    val shimmerBrush = ShimmerBrush(targetValue = 900f)
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(0.92f)
                                .height(18.dp)
                                .clip(RoundedCornerShape(5.dp))
                                .background(palette.cardBg)
                                .background(shimmerBrush)
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(0.58f)
                                .height(18.dp)
                                .clip(RoundedCornerShape(5.dp))
                                .background(palette.cardBg)
                                .background(shimmerBrush)
                        )
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .width(92.dp)
                                .height(EPISODE_BADGE_HEIGHT)
                                .clip(RoundedCornerShape(50))
                                .background(palette.cardBg)
                                .background(shimmerBrush)
                        )
                        Box(
                            modifier = Modifier
                                .width(84.dp)
                                .height(EPISODE_BADGE_HEIGHT)
                                .clip(RoundedCornerShape(50))
                                .background(palette.cardBg)
                                .background(shimmerBrush)
                        )
                    }
                } else {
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

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Date Badge (fixed 26dp height matching skeleton)
                        Surface(
                            modifier = Modifier.height(EPISODE_BADGE_HEIGHT),
                            color = palette.cardBg,
                            shape = RoundedCornerShape(50),
                            border = BorderStroke(
                                width = 1.dp,
                                color = palette.textSecondary.copy(alpha = 0.15f)
                            )
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 9.dp),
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

                        // Censorship Badge (fixed 26dp height matching skeleton)
                        val badgeBg = if (isUncensored) Color(0x284CAF50) else Color(0x28EF5350)
                        val badgeTextColor = if (isUncensored) Color(0xFF66BB6A) else Color(0xFFEF5350)
                        val badgeLabel = if (isUncensored) "Uncensored" else "Censored"

                        Surface(
                            modifier = Modifier.height(EPISODE_BADGE_HEIGHT),
                            color = badgeBg,
                            shape = RoundedCornerShape(50)
                        ) {
                            Box(
                                modifier = Modifier.padding(horizontal = 10.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = badgeLabel,
                                    color = badgeTextColor,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }
        }

        // 2. Description Section: Borderless Scene Details style (no card, smooth height expand, Show More / Show Less)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .testTag(if (episodeIndex == 0) "kanime_desc_section" else "kanime_desc_section_${episode.episodeNumber}")
        ) {
            if (isEpisodeMetadataPending) {
                val shimmerBrush = ShimmerBrush(targetValue = 900f)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(EPISODE_DESC_HEADER_HEIGHT),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .width(106.dp)
                            .height(18.dp)
                            .clip(RoundedCornerShape(5.dp))
                            .background(palette.cardBg)
                            .background(shimmerBrush)
                    )
                    if (translateDescriptions) {
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(palette.cardBg)
                                .background(shimmerBrush)
                        )
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(14.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(palette.cardBg)
                            .background(shimmerBrush)
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.92f)
                            .height(14.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(palette.cardBg)
                            .background(shimmerBrush)
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.64f)
                            .height(14.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(palette.cardBg)
                            .background(shimmerBrush)
                    )
                }
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(EPISODE_DESC_HEADER_HEIGHT),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Description",
                        color = palette.textPrimary,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )

                    if (translateDescriptions && cleanedRawDescription.isNotBlank()) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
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
                                                text = cleanedRawDescription,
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
                                    modifier = Modifier.size(16.dp),
                                    color = palette.textPrimary,
                                    strokeWidth = 1.8.dp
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
                                    modifier = Modifier.size(21.dp)
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                if (activeDescriptionText.isBlank()) {
                    Text(
                        text = "Description is not available",
                        color = palette.textMuted,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.testTag("kanime_desc_unavailable_${episode.episodeNumber}")
                    )
                } else {
                    val isRtlDesc = remember(activeDescriptionText, descriptionTargetLang, isShowingTranslatedDesc) {
                        val baseLang = descriptionTargetLang.trim().lowercase()
                            .substringBefore('-').substringBefore('_')
                        val rtlLangs = setOf("ar", "he", "iw", "fa", "ur", "ps", "sd", "ug", "yi", "ku", "ckb", "dv")
                        (isShowingTranslatedDesc && baseLang in rtlLangs) || activeDescriptionText.any { ch ->
                            val dir = Character.getDirectionality(ch)
                            dir == Character.DIRECTIONALITY_RIGHT_TO_LEFT ||
                                dir == Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC ||
                                dir == Character.DIRECTIONALITY_RIGHT_TO_LEFT_EMBEDDING ||
                                dir == Character.DIRECTIONALITY_RIGHT_TO_LEFT_OVERRIDE
                        }
                    }
                    val descLayoutDirection = if (isRtlDesc) LayoutDirection.Rtl else LayoutDirection.Ltr
                    val descTextStyle = TextStyle(
                        color = palette.textSecondary,
                        fontSize = 14.sp,
                        lineHeight = 22.sp,
                        textDirection = if (isRtlDesc) TextDirection.Rtl else TextDirection.Ltr,
                        textAlign = TextAlign.Start
                    )
                    val textMeasurer = rememberTextMeasurer()
                    val density = LocalDensity.current

                    CompositionLocalProvider(LocalLayoutDirection provides descLayoutDirection) {
                        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                            val maxWidthPx = constraints.maxWidth
                            val collapsedLayout = remember(activeDescriptionText, maxWidthPx, descTextStyle, descLayoutDirection) {
                                textMeasurer.measure(
                                    text = AnnotatedString(activeDescriptionText),
                                    style = descTextStyle,
                                    overflow = TextOverflow.Ellipsis,
                                    softWrap = true,
                                    maxLines = 3,
                                    layoutDirection = descLayoutDirection,
                                    constraints = Constraints(maxWidth = maxWidthPx)
                                )
                            }
                            val fullLayout = remember(activeDescriptionText, maxWidthPx, descTextStyle, descLayoutDirection) {
                                textMeasurer.measure(
                                    text = AnnotatedString(activeDescriptionText),
                                    style = descTextStyle,
                                    overflow = TextOverflow.Clip,
                                    softWrap = true,
                                    maxLines = Int.MAX_VALUE,
                                    layoutDirection = descLayoutDirection,
                                    constraints = Constraints(maxWidth = maxWidthPx)
                                )
                            }
                            val collapsedHeightPx = collapsedLayout.size.height
                            val expandedHeightPx = fullLayout.size.height.coerceAtLeast(collapsedHeightPx)
                            val canToggleDesc = fullLayout.lineCount > 3 || collapsedLayout.hasVisualOverflow

                            val animatedDescHeightPx by animateIntAsState(
                                targetValue = if (isDescriptionExpanded) expandedHeightPx else collapsedHeightPx,
                                animationSpec = tween(
                                    durationMillis = 320,
                                    easing = FastOutSlowInEasing
                                ),
                                label = "kanime_desc_height_px_${episode.episodeNumber}"
                            )
                            val isAnimatingOrExpanded = isDescriptionExpanded || animatedDescHeightPx > collapsedHeightPx + 2

                            Column(modifier = Modifier.fillMaxWidth()) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .then(
                                            if (canToggleDesc) {
                                                Modifier
                                                    .height(with(density) { animatedDescHeightPx.toDp() })
                                                    .clipToBounds()
                                            } else {
                                                Modifier
                                            }
                                        )
                                ) {
                                    Text(
                                        text = activeDescriptionText,
                                        style = descTextStyle,
                                        maxLines = if (!canToggleDesc || isAnimatingOrExpanded) Int.MAX_VALUE else 3,
                                        overflow = if (!canToggleDesc || isAnimatingOrExpanded) TextOverflow.Clip else TextOverflow.Ellipsis,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("kanime_desc_text_${episode.episodeNumber}")
                                    )
                                }

                                if (canToggleDesc || isDescriptionExpanded) {
                                    Spacer(modifier = Modifier.height(6.dp))
                                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                        Text(
                                            text = if (isDescriptionExpanded) "Show Less" else "Show More...",
                                            color = accent,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier
                                                .clickable { isDescriptionExpanded = !isDescriptionExpanded }
                                                .padding(vertical = 4.dp)
                                                .testTag("kanime_desc_toggle_${episode.episodeNumber}")
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // 3. Gallery Section Header & 16:9 Card
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(EPISODE_GALLERY_HEADER_HEIGHT),
                contentAlignment = Alignment.CenterStart
            ) {
                if (isEpisodeMetadataPending) {
                    val shimmerBrush = ShimmerBrush(targetValue = 900f)
                    Box(
                        modifier = Modifier
                            .width(68.dp)
                            .height(17.dp)
                            .clip(RoundedCornerShape(5.dp))
                            .background(palette.cardBg)
                            .background(shimmerBrush)
                    )
                } else {
                    Text(
                        text = "Gallery",
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 17.sp
                        ),
                        color = palette.textPrimary
                    )
                }
            }

            // 4. 16:9 Gallery Card with LinkCard-style Play button popup & Inline Video Player
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .vaultTopGlow(cornerRadius = EPISODE_CARD_RADIUS)
                    .clip(RoundedCornerShape(EPISODE_CARD_RADIUS))
                    .clipToBounds()
                    .testTag(if (episodeIndex == 0) "kanime_gallery_card" else "kanime_gallery_card_${episode.episodeNumber}"),
                shape = RoundedCornerShape(EPISODE_CARD_RADIUS),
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

                                val galleryTransitionSettledState = com.example.ui.components.LocalScreenTransitionSettledState.current

                                // Lightweight single-item Gallery auto-scroll (2s interval) ONLY when this
                                // exact episode is the settled focused result and user is not interacting.
                                LaunchedEffect(
                                    isAutoScrollGalleryActive,
                                    shots,
                                    pagerState,
                                    isOverlayActive,
                                    inlinePlayback,
                                    isResolvingThisCard
                                ) {
                                    if (!isAutoScrollGalleryActive ||
                                        shots.size <= 1 ||
                                        isOverlayActive ||
                                        inlinePlayback != null ||
                                        isResolvingThisCard
                                    ) {
                                        return@LaunchedEffect
                                    }
                                    while (true) {
                                        com.example.ui.components.awaitScreenTransitionSettled(galleryTransitionSettledState)
                                        if (pagerState.isScrollInProgress) {
                                            snapshotFlow { pagerState.isScrollInProgress }.first { !it }
                                        }
                                        delay(2000L)
                                        if (galleryTransitionSettledState.value && !pagerState.isScrollInProgress && !isOverlayActive) {
                                            val nextPage = (pagerState.currentPage + 1) % shots.size
                                            pagerState.animateScrollToPage(
                                                page = nextPage,
                                                animationSpec = tween(durationMillis = 520, easing = FastOutSlowInEasing)
                                            )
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
                                    var wasMemoryCacheHit by remember(imgUrl) { mutableStateOf(false) }

                                    val imageAlpha = com.example.ui.components.rememberSceneCoverRevealAlpha(
                                        isImageLoaded = isImageLoaded,
                                        isImageError = isImageError,
                                        wasMemoryCacheHit = wasMemoryCacheHit,
                                        label = "kanime_gallery_alpha_${episode.episodeNumber}_$pageIndex"
                                    )

                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .testTag("kanime_gallery_item_${episode.episodeNumber}_$pageIndex"),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (imageAlpha < 0.99f && !isImageError) {
                                            val shimmerBrush = ShimmerBrush(targetValue = 900f)
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .graphicsLayer { alpha = 1f - imageAlpha }
                                                    .background(palette.cardBg)
                                                    .background(shimmerBrush)
                                            )
                                        }

                                        if (!isImageError) {
                                            val shotRequest = remember(imgUrl, context) {
                                                ImageRequest.Builder(context)
                                                    .data(imgUrl)
                                                    .size(800, 450)
                                                    .precision(coil.size.Precision.INEXACT)
                                                    .allowHardware(true)
                                                    .crossfade(false)
                                                    .build()
                                            }
                                            AsyncImage(
                                                model = shotRequest,
                                                contentDescription = "Episode ${episode.episodeNumber} shot ${pageIndex + 1}",
                                                contentScale = ContentScale.Crop,
                                                onSuccess = { state ->
                                                    if (state.result.dataSource == coil.decode.DataSource.MEMORY_CACHE) {
                                                        wasMemoryCacheHit = true
                                                    }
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
                        com.example.ui.components.InlineResolutionOverlay(
                            statusText = resolvingStatus,
                            onStopClick = onCancelResolution
                        )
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
        }

        // Subtle divider between episodes when multiple episodes exist
        if (episodeIndex < totalEpisodes - 1) {
            HorizontalDivider(
                modifier = Modifier.padding(top = 8.dp),
                thickness = 1.dp,
                color = palette.textSecondary.copy(alpha = 0.12f)
            )
        }
    }
}
