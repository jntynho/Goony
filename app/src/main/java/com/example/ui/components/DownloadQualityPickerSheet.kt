package com.example.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.entity.DownloadStatus
import com.example.downloads.DownloadStorage
import com.example.ui.MainViewModel
import com.example.ui.theme.LocalAccentColor
import com.example.ui.theme.LocalVaultPalette
import com.example.ui.theme.icons.AppIconRole
import com.example.ui.theme.icons.appIcon

private val CachedGreen = Color(0xFF10B981)
private val UncachedAmber = Color(0xFFF59E0B)
private val OfflineRed = Color(0xFFEF4444)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DownloadQualityPickerSheet(
    sceneTitle: String,
    preparationState: MainViewModel.DownloadPreparationState,
    onDismiss: () -> Unit,
    onRetry: () -> Unit,
    onOpenStreamLinks: () -> Unit,
    onOpenSettings: () -> Unit = {},
    onConfirmDownload: (
        selected: MainViewModel.DownloadQualityOption,
        allOptions: List<MainViewModel.DownloadQualityOption>
    ) -> Unit,
    onConfirmAlbumClips: (
        parentOption: MainViewModel.DownloadQualityOption,
        selectedClips: List<MainViewModel.DownloadAlbumClip>
    ) -> Unit = { _, _ -> }
) {
    val palette = LocalVaultPalette.current
    val accent = LocalAccentColor.current
    val haptic = LocalHapticFeedback.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var selectedOptionId by remember { mutableStateOf<String?>(null) }
    var userManuallySelected by remember { mutableStateOf(false) }

    // Active album option when user enters multi-clip album selection mode
    var activeAlbumOptionId by remember { mutableStateOf<String?>(null) }
    var autoOpenedSingleAlbum by remember { mutableStateOf(false) }
    var selectedClipIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var initializedClipsForAlbumId by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(preparationState) {
        if (preparationState is MainViewModel.DownloadPreparationState.Ready) {
            val opts = preparationState.options
            val currentExists = selectedOptionId != null && opts.any { it.id == selectedOptionId }
            if (!userManuallySelected || !currentExists) {
                val recommended = pickRecommendedOption(opts)
                selectedOptionId = recommended?.id
            }
            // If there is only a single source and it resolves to a multi-clip album, open the clip picker directly!
            if (!autoOpenedSingleAlbum && opts.size == 1 && opts.first().isAlbum) {
                activeAlbumOptionId = opts.first().id
                autoOpenedSingleAlbum = true
            }
        } else if (preparationState is MainViewModel.DownloadPreparationState.ExtractingSources) {
            userManuallySelected = false
            selectedOptionId = null
            activeAlbumOptionId = null
            autoOpenedSingleAlbum = false
            selectedClipIds = emptySet()
            initializedClipsForAlbumId = null
        }
    }

    val readyState = preparationState as? MainViewModel.DownloadPreparationState.Ready
    val activeAlbumOption = readyState?.options?.firstOrNull { it.id == activeAlbumOptionId && it.isAlbum }

    // Pre-select all downloadable clips (not already completed/queued) when opening an album
    LaunchedEffect(activeAlbumOption?.id, activeAlbumOption?.albumClips?.size) {
        val album = activeAlbumOption ?: return@LaunchedEffect
        if (initializedClipsForAlbumId != album.id) {
            val defaultSelected = album.albumClips
                .filter { it.existingStatus == null }
                .mapTo(LinkedHashSet()) { it.clipId }
            selectedClipIds = defaultSelected.ifEmpty {
                album.albumClips.mapTo(LinkedHashSet()) { it.clipId }
            }
            initializedClipsForAlbumId = album.id
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = palette.dialogBg,
        contentColor = palette.textPrimary,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        modifier = Modifier.testTag("download_quality_picker_sheet")
    ) {
        AnimatedContent(
            targetState = activeAlbumOption != null,
            transitionSpec = {
                fadeIn(tween(180)) togetherWith fadeOut(tween(140))
            },
            label = "download_sheet_mode_transition"
        ) { isAlbumMode ->
            if (isAlbumMode && activeAlbumOption != null && readyState != null) {
                AlbumClipPickerContent(
                    albumOption = activeAlbumOption,
                    canNavigateBack = readyState.options.size > 1,
                    selectedClipIds = selectedClipIds,
                    accent = accent,
                    onBack = {
                        activeAlbumOptionId = null
                    },
                    onToggleClip = { clipId ->
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        selectedClipIds = if (clipId in selectedClipIds) {
                            selectedClipIds - clipId
                        } else {
                            selectedClipIds + clipId
                        }
                    },
                    onToggleSelectAll = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        val allIds = activeAlbumOption.albumClips.map { it.clipId }
                        val allSelected = allIds.isNotEmpty() && allIds.all { it in selectedClipIds }
                        selectedClipIds = if (allSelected) emptySet() else allIds.toCollection(LinkedHashSet())
                    },
                    onConfirmQueue = {
                        val chosen = activeAlbumOption.albumClips.filter { it.clipId in selectedClipIds }
                        if (chosen.isNotEmpty()) {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onConfirmAlbumClips(activeAlbumOption, chosen)
                        }
                    }
                )
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp)
                        .padding(bottom = 24.dp)
                        .animateContentSize(animationSpec = tween(220, easing = FastOutSlowInEasing)),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Header
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(accent.copy(alpha = 0.14f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = appIcon(AppIconRole.DOWNLOAD, isActive = true),
                                    contentDescription = "Download Source",
                                    tint = accent,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Select Download Source",
                                    color = palette.textPrimary,
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (sceneTitle.isNotBlank()) {
                                    Text(
                                        text = sceneTitle,
                                        color = palette.textSecondary,
                                        fontSize = 12.5.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                        Text(
                            text = "Download links are extracted fresh only when each item reaches the front of your sequential queue.",
                            color = palette.textSecondary.copy(alpha = 0.85f),
                            fontSize = 12.sp,
                            lineHeight = 16.5.sp,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }

                    when (preparationState) {
                        is MainViewModel.DownloadPreparationState.Idle,
                        is MainViewModel.DownloadPreparationState.ExtractingSources -> {
                            val statusText = (preparationState as? MainViewModel.DownloadPreparationState.ExtractingSources)
                                ?.statusText ?: "Inspecting stream sources & magnets..."
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(18.dp))
                                    .background(palette.cardBg)
                                    .border(1.dp, palette.border, RoundedCornerShape(18.dp))
                                    .padding(vertical = 28.dp, horizontal = 20.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(34.dp),
                                    color = accent,
                                    trackColor = palette.border,
                                    strokeWidth = 3.dp
                                )
                                Text(
                                    text = statusText,
                                    color = palette.textPrimary,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "Checking attached hosters and available qualities...",
                                    color = palette.textSecondary,
                                    fontSize = 12.sp
                                )
                            }
                        }

                        is MainViewModel.DownloadPreparationState.Error -> {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(18.dp))
                                    .background(palette.cardBg)
                                    .border(1.dp, palette.border, RoundedCornerShape(18.dp))
                                    .padding(20.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = appIcon(AppIconRole.WARNING),
                                    contentDescription = "No Sources Found",
                                    tint = UncachedAmber,
                                    modifier = Modifier.size(32.dp)
                                )
                                Text(
                                    text = "No Sources Extracted",
                                    color = palette.textPrimary,
                                    fontSize = 15.5.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = preparationState.message,
                                    color = palette.textSecondary,
                                    fontSize = 12.5.sp,
                                    lineHeight = 17.5.sp
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    OutlinedButton(
                                        onClick = onRetry,
                                        shape = RoundedCornerShape(14.dp),
                                        border = BorderStroke(1.dp, palette.border),
                                        colors = ButtonDefaults.outlinedButtonColors(contentColor = palette.textPrimary),
                                        modifier = Modifier
                                            .weight(1f)
                                            .defaultMinSize(minHeight = 48.dp)
                                            .testTag("download_quality_retry_button")
                                    ) {
                                        Icon(
                                            imageVector = appIcon(AppIconRole.REFRESH),
                                            contentDescription = "Retry",
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Retry", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                    }
                                    Button(
                                        onClick = onOpenStreamLinks,
                                        shape = RoundedCornerShape(14.dp),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = accent,
                                            contentColor = Color.White
                                        ),
                                        modifier = Modifier
                                            .weight(1f)
                                            .defaultMinSize(minHeight = 48.dp)
                                            .testTag("download_quality_add_link_button")
                                    ) {
                                        Icon(
                                            imageVector = appIcon(AppIconRole.ADD),
                                            contentDescription = "Add Stream Links",
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Add Links", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                    }
                                }
                            }
                        }

                        is MainViewModel.DownloadPreparationState.Ready -> {
                            val options = preparationState.options
                            val activeSelection = options.firstOrNull { it.id == selectedOptionId } ?: options.firstOrNull()
                            val isStillProbing = preparationState.isCheckingCache || preparationState.isCheckingHosters

                            // Live status summary strip
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(palette.cardBg.copy(alpha = 0.7f))
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                if (isStillProbing) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(14.dp),
                                        color = accent,
                                        strokeWidth = 2.dp
                                    )
                                    Text(
                                        text = when {
                                            preparationState.isCheckingHosters && preparationState.isCheckingCache ->
                                                "Inspecting stream hosters & Debrid cache..."
                                            preparationState.isCheckingHosters ->
                                                "Running lightweight hoster source check..."
                                            else ->
                                                "Checking Debrid instant cache availability..."
                                        },
                                        color = palette.textSecondary,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Medium
                                    )
                                } else if (!preparationState.hasDebridConfigured && options.all { it.isMagnet }) {
                                    Icon(
                                        imageVector = appIcon(AppIconRole.INFO),
                                        contentDescription = "Debrid Key Info",
                                        tint = UncachedAmber,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Text(
                                        text = "Configure TorBox or Real-Debrid in Settings to check cache & download magnets.",
                                        color = palette.textSecondary,
                                        fontSize = 11.5.sp,
                                        lineHeight = 15.sp
                                    )
                                } else {
                                    val cachedCount = options.count { it.cacheStatus == MainViewModel.DownloadCacheStatus.CACHED }
                                    val readyHosters = options.count {
                                        it.cacheStatus == MainViewModel.DownloadCacheStatus.HOSTER_READY ||
                                            it.cacheStatus == MainViewModel.DownloadCacheStatus.HOSTER_ALBUM ||
                                            it.cacheStatus == MainViewModel.DownloadCacheStatus.DIRECT
                                    }
                                    val hasGoodSource = cachedCount > 0 || readyHosters > 0
                                    Icon(
                                        imageVector = appIcon(AppIconRole.VERIFIED, isActive = hasGoodSource),
                                        contentDescription = "Ready",
                                        tint = if (hasGoodSource) CachedGreen else UncachedAmber,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Text(
                                        text = when {
                                            readyHosters > 0 && cachedCount > 0 ->
                                                "$readyHosters hoster source(s) & $cachedCount cached Debrid option(s)"
                                            readyHosters > 0 ->
                                                "$readyHosters stream source(s) verified • Fresh link extracted on turn"
                                            cachedCount > 0 ->
                                                "${options.size} option(s) found • $cachedCount cached on Debrid"
                                            else ->
                                                "${options.size} option(s) found • Ready to queue sequentially"
                                        },
                                        color = palette.textSecondary,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                            }

                            // Debrid Account / Permission Warning Banner
                            if (!preparationState.accountWarning.isNullOrBlank()) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(OfflineRed.copy(alpha = 0.12f))
                                        .border(1.dp, OfflineRed.copy(alpha = 0.35f), RoundedCornerShape(14.dp))
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.Top,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(
                                            imageVector = appIcon(AppIconRole.WARNING),
                                            contentDescription = "Debrid Account Warning",
                                            tint = OfflineRed,
                                            modifier = Modifier
                                                .padding(top = 1.dp)
                                                .size(16.dp)
                                        )
                                        Text(
                                            text = preparationState.accountWarning,
                                            color = palette.textPrimary,
                                            fontSize = 12.sp,
                                            lineHeight = 16.5.sp,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                    OutlinedButton(
                                        onClick = onOpenSettings,
                                        shape = RoundedCornerShape(10.dp),
                                        border = BorderStroke(1.dp, OfflineRed.copy(alpha = 0.45f)),
                                        colors = ButtonDefaults.outlinedButtonColors(contentColor = OfflineRed),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .defaultMinSize(minHeight = 40.dp)
                                            .testTag("download_quality_open_settings_button")
                                    ) {
                                        Icon(
                                            imageVector = appIcon(AppIconRole.SETTINGS),
                                            contentDescription = null,
                                            modifier = Modifier.size(15.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Open Debrid Settings", fontWeight = FontWeight.Bold, fontSize = 12.5.sp)
                                    }
                                }
                            }

                            // Source / Quality Option Cards
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                options.forEach { option ->
                                    val isSelected = activeSelection?.id == option.id
                                    DownloadQualityOptionCard(
                                        option = option,
                                        isSelected = isSelected,
                                        accent = accent,
                                        onClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            userManuallySelected = true
                                            selectedOptionId = option.id
                                            if (option.isAlbum) {
                                                activeAlbumOptionId = option.id
                                            }
                                        }
                                    )
                                }
                            }

                            // Contextual Info Note
                            if (activeSelection?.cacheStatus == MainViewModel.DownloadCacheStatus.UNCACHED) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(UncachedAmber.copy(alpha = 0.11f))
                                        .border(1.dp, UncachedAmber.copy(alpha = 0.30f), RoundedCornerShape(12.dp))
                                        .padding(horizontal = 12.dp, vertical = 9.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = appIcon(AppIconRole.INFO),
                                        contentDescription = "Uncached Notice",
                                        tint = UncachedAmber,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = "Uncached on Debrid: when its turn arrives, Debrid will download it to the cloud first and then transfer it automatically.",
                                        color = palette.textPrimary.copy(alpha = 0.9f),
                                        fontSize = 11.5.sp,
                                        lineHeight = 16.sp
                                    )
                                }
                            } else if (activeSelection?.cacheStatus == MainViewModel.DownloadCacheStatus.HOSTER_OFFLINE) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(OfflineRed.copy(alpha = 0.10f))
                                        .border(1.dp, OfflineRed.copy(alpha = 0.30f), RoundedCornerShape(12.dp))
                                        .padding(horizontal = 12.dp, vertical = 9.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = appIcon(AppIconRole.WARNING),
                                        contentDescription = "Source Offline Notice",
                                        tint = OfflineRed,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = "Lightweight probe could not verify this link right now. You can still queue it to retry extraction when its turn arrives.",
                                        color = palette.textPrimary.copy(alpha = 0.9f),
                                        fontSize = 11.5.sp,
                                        lineHeight = 16.sp
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(2.dp))

                            // Primary CTA Button
                            Button(
                                onClick = {
                                    if (activeSelection != null) {
                                        if (activeSelection.isAlbum) {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            activeAlbumOptionId = activeSelection.id
                                        } else {
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            onConfirmDownload(activeSelection, options)
                                        }
                                    }
                                },
                                enabled = activeSelection != null,
                                shape = RoundedCornerShape(16.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = accent,
                                    contentColor = Color.White,
                                    disabledContainerColor = palette.border,
                                    disabledContentColor = palette.textSecondary
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 52.dp)
                                    .testTag("download_quality_confirm_button")
                            ) {
                                Icon(
                                    imageVector = appIcon(
                                        if (activeSelection?.isAlbum == true) AppIconRole.VIDEO_LIBRARY else AppIconRole.DOWNLOAD,
                                        isActive = true
                                    ),
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = when {
                                        activeSelection == null -> "Start Download"
                                        activeSelection.isAlbum -> "Choose Clips (${activeSelection.albumClips.size} Videos)"
                                        !activeSelection.isMagnet && !activeSelection.hosterName.isNullOrBlank() ->
                                            "Download via ${activeSelection.hosterName}"
                                        else -> "Download ${activeSelection.qualityKey}"
                                    },
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.sp
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AlbumClipPickerContent(
    albumOption: MainViewModel.DownloadQualityOption,
    canNavigateBack: Boolean,
    selectedClipIds: Set<String>,
    accent: Color,
    onBack: () -> Unit,
    onToggleClip: (String) -> Unit,
    onToggleSelectAll: () -> Unit,
    onConfirmQueue: () -> Unit
) {
    val palette = LocalVaultPalette.current
    val clips = albumOption.albumClips
    val selectedClips = remember(clips, selectedClipIds) {
        clips.filter { it.clipId in selectedClipIds }
    }
    val allSelected = clips.isNotEmpty() && selectedClips.size == clips.size
    val selectedTotalBytes = remember(selectedClips) {
        selectedClips.mapNotNull { it.sizeBytes }.takeIf { it.isNotEmpty() }?.sum() ?: 0L
    }
    val hosterName = albumOption.hosterName ?: "Album"

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp)
            .padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Header Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (canNavigateBack) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier
                        .size(40.dp)
                        .testTag("album_picker_back_button")
                ) {
                    Icon(
                        imageVector = appIcon(AppIconRole.BACK),
                        contentDescription = "Back to Sources",
                        tint = palette.textPrimary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            } else {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(accent.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = appIcon(AppIconRole.VIDEO_LIBRARY, isActive = true),
                        contentDescription = "Album Clips",
                        tint = accent,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    HosterBadgePill(hosterName = hosterName, accent = accent)
                    Text(
                        text = "${clips.size} videos",
                        color = palette.textSecondary,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = albumOption.albumTitle?.takeIf { it.isNotBlank() } ?: albumOption.displayTitle,
                    color = palette.textPrimary,
                    fontSize = 16.5.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        // Info note explaining sequential just-in-time extraction
        Text(
            text = "Selected clips download strictly one by one. Fresh links are extracted only when each clip reaches the front of the queue.",
            color = palette.textSecondary.copy(alpha = 0.85f),
            fontSize = 11.5.sp,
            lineHeight = 16.sp
        )

        // Selection summary & Select All toggle bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(palette.cardBg)
                .border(1.dp, palette.border, RoundedCornerShape(14.dp))
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "${selectedClips.size} of ${clips.size} selected",
                    color = palette.textPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
                if (selectedTotalBytes > 0L) {
                    Text(
                        text = "Est. total: ${DownloadStorage.formatBytes(selectedTotalBytes)}",
                        color = palette.textSecondary,
                        fontSize = 11.sp
                    )
                }
            }

            Row(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(if (allSelected) accent.copy(alpha = 0.16f) else palette.bg)
                    .border(
                        1.dp,
                        if (allSelected) accent.copy(alpha = 0.45f) else palette.border,
                        CircleShape
                    )
                    .clickable(onClick = onToggleSelectAll)
                    .defaultMinSize(minHeight = 40.dp)
                    .padding(horizontal = 14.dp, vertical = 8.dp)
                    .testTag("album_picker_select_all_button"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = appIcon(AppIconRole.CHECK_CIRCLE, isActive = allSelected),
                    contentDescription = if (allSelected) "Clear Selection" else "Select All",
                    tint = if (allSelected) accent else palette.textPrimary,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = if (allSelected) "Clear" else "Select All",
                    color = if (allSelected) accent else palette.textPrimary,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        // Scrollable Clip Checklist
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 350.dp)
                .testTag("album_picker_clips_list"),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(clips, key = { it.clipId }) { clip ->
                val isChecked = clip.clipId in selectedClipIds
                AlbumClipRow(
                    clip = clip,
                    isChecked = isChecked,
                    accent = accent,
                    onClick = { onToggleClip(clip.clipId) }
                )
            }
        }

        // Confirm Sequential Queue CTA
        Button(
            onClick = onConfirmQueue,
            enabled = selectedClips.isNotEmpty(),
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = accent,
                contentColor = Color.White,
                disabledContainerColor = palette.border,
                disabledContentColor = palette.textSecondary
            ),
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 52.dp)
                .testTag("album_picker_confirm_button")
        ) {
            Icon(
                imageVector = appIcon(AppIconRole.DOWNLOAD, isActive = true),
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = when (selectedClips.size) {
                    0 -> "Select Clips to Download"
                    1 -> "Queue 1 Clip"
                    else -> "Queue ${selectedClips.size} Clips Sequentially"
                },
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp
            )
        }
    }
}

@Composable
private fun AlbumClipRow(
    clip: MainViewModel.DownloadAlbumClip,
    isChecked: Boolean,
    accent: Color,
    onClick: () -> Unit
) {
    val palette = LocalVaultPalette.current
    val borderColor by animateColorAsState(
        targetValue = if (isChecked) accent.copy(alpha = 0.8f) else palette.border,
        animationSpec = tween(140),
        label = "clipRowBorder"
    )
    val bgColor by animateColorAsState(
        targetValue = if (isChecked) accent.copy(alpha = 0.10f) else palette.cardBg,
        animationSpec = tween(140),
        label = "clipRowBg"
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(bgColor)
            .border(if (isChecked) 1.4.dp else 1.dp, borderColor, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .defaultMinSize(minHeight = 56.dp)
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .testTag("album_clip_row_${clip.index}"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Checkbox
        if (isChecked) {
            Icon(
                imageVector = appIcon(AppIconRole.CHECK_BOX, isActive = true),
                contentDescription = "Selected",
                tint = accent,
                modifier = Modifier.size(22.dp)
            )
        } else {
            Box(
                modifier = Modifier
                    .size(20.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .border(
                        width = 1.6.dp,
                        color = palette.textSecondary.copy(alpha = 0.5f),
                        shape = RoundedCornerShape(6.dp)
                    )
            )
        }

        // Index badge
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .background(palette.bg)
                .padding(horizontal = 7.dp, vertical = 4.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = clip.index.toString().padStart(2, '0'),
                color = palette.textSecondary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold
            )
        }

        // Clip title + size + existing status
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                text = clip.title,
                color = palette.textPrimary,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                clip.sizeBytes?.takeIf { it > 0L }?.let { bytes ->
                    Text(
                        text = DownloadStorage.formatBytes(bytes),
                        color = palette.textSecondary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
                if (clip.existingStatus == DownloadStatus.COMPLETED) {
                    Text(
                        text = "Downloaded",
                        color = CachedGreen,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                } else if (clip.existingStatus != null) {
                    Text(
                        text = "In Queue",
                        color = accent,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
private fun DownloadQualityOptionCard(
    option: MainViewModel.DownloadQualityOption,
    isSelected: Boolean,
    accent: Color,
    onClick: () -> Unit
) {
    val palette = LocalVaultPalette.current
    val borderColor by animateColorAsState(
        targetValue = if (isSelected) accent else palette.border,
        animationSpec = tween(160),
        label = "qualityCardBorder"
    )
    val bgColor by animateColorAsState(
        targetValue = if (isSelected) accent.copy(alpha = 0.11f) else palette.cardBg,
        animationSpec = tween(160),
        label = "qualityCardBg"
    )

    val qualityIconRole = when {
        option.isAlbum -> AppIconRole.VIDEO_LIBRARY
        option.qualityKey.equals("4K", ignoreCase = true) || option.qualityKey.equals("2160P", ignoreCase = true) ->
            AppIconRole.QUALITY_4K
        option.qualityKey.equals("VR", ignoreCase = true) -> AppIconRole.VR
        option.isMagnet -> AppIconRole.MAGNET
        else -> AppIconRole.QUALITY_HD
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(bgColor)
            .border(width = if (isSelected) 1.6.dp else 1.dp, color = borderColor, shape = RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .defaultMinSize(minHeight = 68.dp)
            .padding(horizontal = 14.dp, vertical = 12.dp)
            .testTag("download_quality_option_${option.qualityKey.lowercase()}"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Icon Badge
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(if (isSelected) accent.copy(alpha = 0.18f) else palette.bg),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = appIcon(qualityIconRole, isActive = isSelected),
                contentDescription = option.displayTitle,
                tint = if (isSelected) accent else palette.textPrimary,
                modifier = Modifier.size(21.dp)
            )
        }

        // Title + Hoster Badge + Status Pill + Filename/Size
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                Text(
                    text = option.displayTitle,
                    color = palette.textPrimary,
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (!option.isMagnet && !option.hosterName.isNullOrBlank()) {
                    HosterBadgePill(hosterName = option.hosterName, accent = accent)
                }
                option.estimatedSizeBytes?.takeIf { it > 0L }?.let { bytes ->
                    Text(
                        text = DownloadStorage.formatBytes(bytes),
                        color = palette.textSecondary,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1
                    )
                }
            }

            if (!option.filenameHint.isNullOrBlank() &&
                !option.filenameHint.equals(option.displayTitle, ignoreCase = true)
            ) {
                Text(
                    text = option.filenameHint,
                    color = palette.textSecondary,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CacheStatusPill(
                    status = option.cacheStatus,
                    providerName = option.cachedProviderName,
                    albumCount = option.albumClips.size,
                    accent = accent
                )
                Text(
                    text = option.sourceLabel,
                    color = palette.textSecondary,
                    fontSize = 11.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        // Trailing indicator: Chevron for multi-clip albums, Radio check for single items
        if (option.isAlbum) {
            Icon(
                imageVector = appIcon(AppIconRole.CHEVRON_FORWARD),
                contentDescription = "Open Album Clips",
                tint = if (isSelected) accent else palette.textSecondary,
                modifier = Modifier.size(20.dp)
            )
        } else if (isSelected) {
            Icon(
                imageVector = appIcon(AppIconRole.CHECK_BOX, isActive = true),
                contentDescription = "Selected",
                tint = accent,
                modifier = Modifier.size(22.dp)
            )
        } else {
            Box(
                modifier = Modifier
                    .size(20.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .border(
                        width = 1.6.dp,
                        color = palette.textSecondary.copy(alpha = 0.45f),
                        shape = RoundedCornerShape(6.dp)
                    )
            )
        }
    }
}

@Composable
private fun HosterBadgePill(
    hosterName: String,
    accent: Color
) {
    val badgeColor = when (hosterName.lowercase()) {
        "pixeldrain" -> Color(0xFF38BDF8)
        "bunkr" -> Color(0xFFA855F7)
        "gofile" -> Color(0xFF22C55E)
        "filester" -> Color(0xFFFB923C)
        "cyberfile" -> Color(0xFF06B6D4)
        "pornhub" -> Color(0xFFF59E0B)
        "xhamster" -> Color(0xFFF43F5E)
        else -> accent
    }
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(badgeColor.copy(alpha = 0.16f))
            .border(0.8.dp, badgeColor.copy(alpha = 0.4f), RoundedCornerShape(6.dp))
            .padding(horizontal = 6.dp, vertical = 2.dp)
    ) {
        Text(
            text = hosterName,
            color = badgeColor,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1
        )
    }
}

@Composable
private fun CacheStatusPill(
    status: MainViewModel.DownloadCacheStatus,
    providerName: String?,
    albumCount: Int,
    accent: Color
) {
    val palette = LocalVaultPalette.current
    when (status) {
        MainViewModel.DownloadCacheStatus.CHECKING -> {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(palette.bg)
                    .padding(horizontal = 8.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(10.dp),
                    color = accent,
                    strokeWidth = 1.6.dp
                )
                Text(
                    text = "Checking...",
                    color = palette.textSecondary,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }

        MainViewModel.DownloadCacheStatus.CACHED -> {
            val label = if (!providerName.isNullOrBlank()) "Cached • $providerName" else "Cached"
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(CachedGreen.copy(alpha = 0.16f))
                    .padding(horizontal = 8.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(CachedGreen)
                )
                Text(
                    text = label,
                    color = CachedGreen,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        MainViewModel.DownloadCacheStatus.UNCACHED -> {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(UncachedAmber.copy(alpha = 0.16f))
                    .padding(horizontal = 8.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(UncachedAmber)
                )
                Text(
                    text = "Uncached • Cloud",
                    color = UncachedAmber,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        MainViewModel.DownloadCacheStatus.HOSTER_READY -> {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(CachedGreen.copy(alpha = 0.16f))
                    .padding(horizontal = 8.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(CachedGreen)
                )
                Text(
                    text = "Ready • On Turn",
                    color = CachedGreen,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        MainViewModel.DownloadCacheStatus.HOSTER_ALBUM -> {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(accent.copy(alpha = 0.16f))
                    .padding(horizontal = 8.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(accent)
                )
                Text(
                    text = "Album • $albumCount Videos",
                    color = accent,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        MainViewModel.DownloadCacheStatus.HOSTER_OFFLINE -> {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(OfflineRed.copy(alpha = 0.14f))
                    .padding(horizontal = 8.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(OfflineRed)
                )
                Text(
                    text = "Unavailable",
                    color = OfflineRed,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        MainViewModel.DownloadCacheStatus.DIRECT -> {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(accent.copy(alpha = 0.15f))
                    .padding(horizontal = 8.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = "Direct",
                    color = accent,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        MainViewModel.DownloadCacheStatus.UNKNOWN -> {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(palette.bg)
                    .padding(horizontal = 8.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Debrid Magnet",
                    color = palette.textSecondary,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

private fun pickRecommendedOption(
    options: List<MainViewModel.DownloadQualityOption>
): MainViewModel.DownloadQualityOption? {
    if (options.isEmpty()) return null
    return options.firstOrNull {
        it.cacheStatus == MainViewModel.DownloadCacheStatus.HOSTER_READY && it.qualityKey == "1080p"
    } ?: options.firstOrNull {
        it.cacheStatus == MainViewModel.DownloadCacheStatus.HOSTER_READY
    } ?: options.firstOrNull {
        it.cacheStatus == MainViewModel.DownloadCacheStatus.HOSTER_ALBUM
    } ?: options.firstOrNull {
        it.cacheStatus == MainViewModel.DownloadCacheStatus.CACHED && it.qualityKey == "1080p"
    } ?: options.firstOrNull {
        it.cacheStatus == MainViewModel.DownloadCacheStatus.CACHED && it.qualityKey == "4K"
    } ?: options.firstOrNull {
        it.cacheStatus == MainViewModel.DownloadCacheStatus.CACHED
    } ?: options.firstOrNull {
        it.cacheStatus == MainViewModel.DownloadCacheStatus.DIRECT
    } ?: options.firstOrNull {
        it.qualityKey == "1080p"
    } ?: options.first()
}
