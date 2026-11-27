package com.example.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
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
import androidx.compose.material3.HorizontalDivider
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
import java.util.Locale

private val CachedGreen = Color(0xFF10B981)
private val OfflineRed = Color(0xFFEF4444)

private val QUALITY_ROW_HEIGHT = 54.dp
private val FIXED_QUALITY_BODY_HEIGHT = 109.dp // 2 * 54.dp rows + 1.dp hairline divider
private val SheetSmoothEaseOut = CubicBezierEasing(0.22f, 1.0f, 0.36f, 1.0f)

private enum class DownloadSheetMode {
    PICKER,
    ALBUM_CLIPS,
    STREAM_LINKS
}

private enum class PickerBodyState {
    LOADING,
    READY,
    EMPTY
}

private data class DeduplicatedQualityEntry(
    val dedupKey: String,
    val numericLabel: String,
    val sortRank: Int,
    val isCached: Boolean,
    val option: MainViewModel.DownloadQualityOption
)

private val EXPLICIT_RES_REGEX = Regex("""(?i)\b(5400|4320|4096|3840|3630|3600|3200|3000|2880|2700|2160|1920|1440|1080|720|540|480|360)\s*p\b""")
private val EXPLICIT_DIM_HEIGHT_REGEX = Regex("""(?i)\b\d{3,5}\s*x\s*(5400|4320|4096|3840|3630|3600|3200|3000|2880|2700|2160|1920|1440|1080|720|480)\b""")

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
    ) -> Unit = { _, _ -> },
    inlineStreamLinksContent: (@Composable (onClose: () -> Unit) -> Unit)? = null
) {
    val palette = LocalVaultPalette.current
    val accent = LocalAccentColor.current
    val haptic = LocalHapticFeedback.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var sheetMode by remember { mutableStateOf(DownloadSheetMode.PICKER) }
    var activeAlbumOptionId by remember { mutableStateOf<String?>(null) }
    var autoOpenedSingleAlbum by remember { mutableStateOf(false) }
    var selectedClipIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var initializedClipsForAlbumId by remember { mutableStateOf<String?>(null) }

    val readyState = preparationState as? MainViewModel.DownloadPreparationState.Ready
    val deduplicatedEntries = remember(readyState?.options) {
        deduplicateQualityOptions(readyState?.options.orEmpty())
    }

    LaunchedEffect(preparationState) {
        if (preparationState is MainViewModel.DownloadPreparationState.Ready) {
            val opts = preparationState.options
            if (!autoOpenedSingleAlbum && opts.size == 1 && opts.first().isAlbum) {
                activeAlbumOptionId = opts.first().id
                autoOpenedSingleAlbum = true
                sheetMode = DownloadSheetMode.ALBUM_CLIPS
            }
        } else if (preparationState is MainViewModel.DownloadPreparationState.ExtractingSources) {
            activeAlbumOptionId = null
            autoOpenedSingleAlbum = false
            selectedClipIds = emptySet()
            initializedClipsForAlbumId = null
            if (sheetMode != DownloadSheetMode.STREAM_LINKS) {
                sheetMode = DownloadSheetMode.PICKER
            }
        }
    }

    val activeAlbumOption = readyState?.options?.firstOrNull { it.id == activeAlbumOptionId && it.isAlbum }
    val effectiveMode = when {
        sheetMode == DownloadSheetMode.STREAM_LINKS && inlineStreamLinksContent != null -> DownloadSheetMode.STREAM_LINKS
        sheetMode == DownloadSheetMode.ALBUM_CLIPS && activeAlbumOption != null && readyState != null -> DownloadSheetMode.ALBUM_CLIPS
        else -> DownloadSheetMode.PICKER
    }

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

    val pickerBodyState = when (preparationState) {
        is MainViewModel.DownloadPreparationState.Idle,
        is MainViewModel.DownloadPreparationState.ExtractingSources -> PickerBodyState.LOADING
        is MainViewModel.DownloadPreparationState.Error -> PickerBodyState.EMPTY
        is MainViewModel.DownloadPreparationState.Ready -> {
            if (deduplicatedEntries.isEmpty()) PickerBodyState.EMPTY else PickerBodyState.READY
        }
    }
    val hasExpiredPlanWarning = !readyState?.accountWarning.isNullOrBlank()

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = palette.dialogBg,
        contentColor = palette.textPrimary,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        modifier = Modifier.testTag("download_quality_picker_sheet")
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .animateContentSize(
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioNoBouncy,
                        stiffness = Spring.StiffnessMediumLow
                    )
                )
        ) {
            AnimatedContent(
                targetState = effectiveMode,
                transitionSpec = {
                    if (targetState == DownloadSheetMode.STREAM_LINKS) {
                        (
                            fadeIn(tween(240, delayMillis = 40, easing = SheetSmoothEaseOut)) +
                                slideInVertically(tween(260, easing = SheetSmoothEaseOut)) { it / 10 }
                            ) togetherWith fadeOut(tween(150, easing = FastOutSlowInEasing))
                    } else {
                        fadeIn(tween(210, easing = SheetSmoothEaseOut)) togetherWith
                            fadeOut(tween(140, easing = FastOutSlowInEasing))
                    }.using(
                        SizeTransform(
                            clip = true,
                            sizeAnimationSpec = { _, _ ->
                                spring(
                                    dampingRatio = Spring.DampingRatioNoBouncy,
                                    stiffness = Spring.StiffnessMediumLow
                                )
                            }
                        )
                    )
                },
                label = "download_sheet_mode_transition"
            ) { mode ->
                when (mode) {
                    DownloadSheetMode.STREAM_LINKS -> {
                        inlineStreamLinksContent?.invoke(onDismiss)
                    }

                    DownloadSheetMode.ALBUM_CLIPS -> {
                        if (activeAlbumOption != null && readyState != null) {
                            AlbumClipPickerContent(
                                albumOption = activeAlbumOption,
                                canNavigateBack = readyState.options.size > 1,
                                selectedClipIds = selectedClipIds,
                                accent = accent,
                                onBack = {
                                    activeAlbumOptionId = null
                                    sheetMode = DownloadSheetMode.PICKER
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
                        }
                    }

                    DownloadSheetMode.PICKER -> {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp)
                                .padding(bottom = 22.dp)
                        ) {
                            // Minimal header: Scene Title only
                            if (sceneTitle.isNotBlank()) {
                                Text(
                                    text = sceneTitle,
                                    color = palette.textPrimary,
                                    fontSize = 16.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    lineHeight = 22.sp,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("download_sheet_scene_title")
                                )
                            }

                            // Plain, unboxed Debrid subscription expiry notice (no background layer)
                            AnimatedVisibility(
                                visible = hasExpiredPlanWarning,
                                enter = fadeIn(tween(220, easing = SheetSmoothEaseOut)) + expandVertically(
                                    animationSpec = spring(
                                        dampingRatio = Spring.DampingRatioNoBouncy,
                                        stiffness = Spring.StiffnessMediumLow
                                    )
                                ),
                                exit = fadeOut(tween(140)) + shrinkVertically()
                            ) {
                                Text(
                                    text = "Your plan is expired !",
                                    color = OfflineRed.copy(alpha = 0.92f),
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier
                                        .padding(top = 6.dp)
                                        .testTag("download_debrid_expired_text")
                                )
                            }

                            Spacer(modifier = Modifier.height(12.dp))

                            // Stable fixed-height body for Loading & 1-2 Qualities; smooth shrink for Add Links
                            AnimatedContent(
                                targetState = pickerBodyState,
                                transitionSpec = {
                                    fadeIn(tween(220, easing = SheetSmoothEaseOut)) togetherWith
                                        fadeOut(tween(150, easing = FastOutSlowInEasing)) using SizeTransform(
                                        clip = true,
                                        sizeAnimationSpec = { _, _ ->
                                            spring(
                                                dampingRatio = Spring.DampingRatioNoBouncy,
                                                stiffness = Spring.StiffnessMediumLow
                                            )
                                        }
                                    )
                                },
                                label = "download_picker_body_transition"
                            ) { bodyState ->
                                when (bodyState) {
                                    PickerBodyState.LOADING -> {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(FIXED_QUALITY_BODY_HEIGHT),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(24.dp),
                                                color = palette.textSecondary.copy(alpha = 0.72f),
                                                trackColor = palette.border.copy(alpha = 0.30f),
                                                strokeWidth = 2.2.dp
                                            )
                                        }
                                    }

                                    PickerBodyState.EMPTY -> {
                                        Button(
                                            onClick = {
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                if (inlineStreamLinksContent != null) {
                                                    sheetMode = DownloadSheetMode.STREAM_LINKS
                                                } else {
                                                    onOpenStreamLinks()
                                                }
                                            },
                                            shape = RoundedCornerShape(14.dp),
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = accent,
                                                contentColor = Color.White
                                            ),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(48.dp)
                                                .testTag("download_quality_add_link_button")
                                        ) {
                                            Text(
                                                text = "Add Links",
                                                fontWeight = FontWeight.SemiBold,
                                                fontSize = 14.5.sp
                                            )
                                        }
                                    }

                                    PickerBodyState.READY -> {
                                        val allRawOptions = readyState?.options.orEmpty()
                                        if (deduplicatedEntries.size <= 2) {
                                            Column(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(FIXED_QUALITY_BODY_HEIGHT)
                                            ) {
                                                val firstEntry = deduplicatedEntries[0]
                                                MinimalQualityOptionRow(
                                                    entry = firstEntry,
                                                    onClick = {
                                                        if (firstEntry.option.isAlbum) {
                                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                            activeAlbumOptionId = firstEntry.option.id
                                                            sheetMode = DownloadSheetMode.ALBUM_CLIPS
                                                        } else {
                                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                            onConfirmDownload(firstEntry.option, allRawOptions)
                                                        }
                                                    }
                                                )

                                                HorizontalDivider(
                                                    color = palette.border.copy(alpha = 0.35f),
                                                    thickness = 1.dp
                                                )

                                                if (deduplicatedEntries.size == 2) {
                                                    val secondEntry = deduplicatedEntries[1]
                                                    MinimalQualityOptionRow(
                                                        entry = secondEntry,
                                                        onClick = {
                                                            if (secondEntry.option.isAlbum) {
                                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                                activeAlbumOptionId = secondEntry.option.id
                                                                sheetMode = DownloadSheetMode.ALBUM_CLIPS
                                                            } else {
                                                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                                onConfirmDownload(secondEntry.option, allRawOptions)
                                                            }
                                                        }
                                                    )
                                                } else {
                                                    NoOtherQualityFoundRow()
                                                }
                                            }
                                        } else {
                                            Column(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .heightIn(min = FIXED_QUALITY_BODY_HEIGHT, max = 270.dp)
                                                    .verticalScroll(rememberScrollState())
                                            ) {
                                                deduplicatedEntries.forEachIndexed { index, entry ->
                                                    if (index > 0) {
                                                        HorizontalDivider(
                                                            color = palette.border.copy(alpha = 0.35f),
                                                            thickness = 1.dp
                                                        )
                                                    }
                                                    MinimalQualityOptionRow(
                                                        entry = entry,
                                                        onClick = {
                                                            if (entry.option.isAlbum) {
                                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                                activeAlbumOptionId = entry.option.id
                                                                sheetMode = DownloadSheetMode.ALBUM_CLIPS
                                                            } else {
                                                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                                onConfirmDownload(entry.option, allRawOptions)
                                                            }
                                                        }
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MinimalQualityOptionRow(
    entry: DeduplicatedQualityEntry,
    onClick: () -> Unit
) {
    val palette = LocalVaultPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(QUALITY_ROW_HEIGHT)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp)
            .testTag("download_quality_option_${entry.dedupKey}"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = entry.numericLabel,
            color = palette.textPrimary,
            fontSize = 15.5.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        AnimatedVisibility(
            visible = entry.isCached,
            enter = fadeIn(tween(220, easing = SheetSmoothEaseOut)),
            exit = fadeOut(tween(140))
        ) {
            Text(
                text = "Cached",
                color = CachedGreen,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                modifier = Modifier.padding(start = 8.dp)
            )
        }
    }
}

@Composable
private fun NoOtherQualityFoundRow() {
    val palette = LocalVaultPalette.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(QUALITY_ROW_HEIGHT)
            .padding(horizontal = 4.dp)
            .testTag("download_quality_no_other_found"),
        contentAlignment = Alignment.CenterStart
    ) {
        Text(
            text = "No other quality found",
            color = palette.textSecondary.copy(alpha = 0.62f),
            fontSize = 14.sp,
            fontWeight = FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * Shared Stream Links editor content used both inside the standalone Stream Links sheet
 * and smoothly expanded in-place inside DownloadQualityPickerSheet when tapping "Add Links".
 */
@Composable
fun StreamLinksSheetContent(
    magnetHD: String,
    onMagnetHDChange: (String) -> Unit,
    magnet4K: String,
    onMagnet4KChange: (String) -> Unit,
    urlHD: String,
    onUrlHDChange: (String) -> Unit,
    url4K: String,
    onUrl4KChange: (String) -> Unit,
    magnetVR: String,
    onMagnetVRChange: (String) -> Unit,
    urlVR: String,
    onUrlVRChange: (String) -> Unit,
    onCancel: () -> Unit,
    onSave: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalVaultPalette.current
    val accent = LocalAccentColor.current

    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp)
            .padding(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            text = "Stream Links",
            color = palette.textPrimary,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = "Embed custom magnet or stream URLs when no automatic magnet is found.",
            color = palette.textSecondary,
            fontSize = 12.5.sp,
            lineHeight = 17.sp
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            SceneInputField(
                value = magnetHD,
                onValueChange = onMagnetHDChange,
                placeholder = "HD Magnet",
                trailingIcon = {
                    PasteTrailingIcon(onPaste = onMagnetHDChange)
                },
                modifier = Modifier.weight(1f),
                testTag = "scene_details_hd_magnet_input"
            )
            SceneInputField(
                value = magnet4K,
                onValueChange = onMagnet4KChange,
                placeholder = "4K Magnet",
                trailingIcon = {
                    PasteTrailingIcon(onPaste = onMagnet4KChange)
                },
                modifier = Modifier.weight(1f),
                testTag = "scene_details_4k_magnet_input"
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            SceneInputField(
                value = urlHD,
                onValueChange = onUrlHDChange,
                placeholder = "HD URL",
                trailingIcon = {
                    PasteTrailingIcon(onPaste = onUrlHDChange)
                },
                modifier = Modifier.weight(1f),
                testTag = "scene_details_hd_url_input"
            )
            SceneInputField(
                value = url4K,
                onValueChange = onUrl4KChange,
                placeholder = "4K URL",
                trailingIcon = {
                    PasteTrailingIcon(onPaste = onUrl4KChange)
                },
                modifier = Modifier.weight(1f),
                testTag = "scene_details_4k_url_input"
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            SceneInputField(
                value = magnetVR,
                onValueChange = onMagnetVRChange,
                placeholder = "VR Magnet",
                trailingIcon = {
                    PasteTrailingIcon(onPaste = onMagnetVRChange)
                },
                modifier = Modifier.weight(1f),
                testTag = "scene_details_vr_magnet_input"
            )
            SceneInputField(
                value = urlVR,
                onValueChange = onUrlVRChange,
                placeholder = "VR URL",
                trailingIcon = {
                    PasteTrailingIcon(onPaste = onUrlVRChange)
                },
                modifier = Modifier.weight(1f),
                testTag = "scene_details_vr_url_input"
            )
        }

        Spacer(modifier = Modifier.height(6.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedButton(
                onClick = onCancel,
                shape = CircleShape,
                border = BorderStroke(1.dp, palette.border),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = palette.textSecondary),
                modifier = Modifier
                    .weight(1f)
                    .height(46.dp)
                    .testTag("scene_details_stream_sheet_cancel")
            ) {
                Text("Cancel", fontWeight = FontWeight.SemiBold)
            }

            Button(
                onClick = onSave,
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = accent,
                    contentColor = Color.White
                ),
                modifier = Modifier
                    .weight(1f)
                    .height(46.dp)
                    .testTag("scene_details_stream_sheet_save")
            ) {
                Text("Save Links", fontWeight = FontWeight.Bold)
            }
        }
    }
}

private fun resolveNumericQualityLabel(option: MainViewModel.DownloadQualityOption): Pair<String, Int> {
    if (option.isAlbum) {
        return "${option.albumClips.size} Videos" to 900
    }

    val key = option.qualityKey.trim()
    val combinedText = listOfNotNull(
        key,
        option.displayTitle,
        option.filenameHint,
        option.durableUri
    ).joinToString(" ")

    val isVr = key.equals("VR", ignoreCase = true) ||
        combinedText.contains("vr180", ignoreCase = true) ||
        combinedText.contains("vr360", ignoreCase = true)

    val explicitRes = EXPLICIT_RES_REGEX.find(combinedText)?.groupValues?.getOrNull(1)?.toIntOrNull()
        ?: EXPLICIT_DIM_HEIGHT_REGEX.find(combinedText)?.groupValues?.getOrNull(1)?.toIntOrNull()

    if (isVr) {
        val label = if (explicitRes != null && explicitRes >= 1080) "${explicitRes}p VR" else "VR"
        return label to 700
    }

    if (explicitRes != null) {
        val rank = when (explicitRes) {
            1080 -> 10
            2160 -> 20
            1440 -> 30
            720 -> 40
            540 -> 50
            480 -> 60
            360 -> 70
            else -> 100 - (explicitRes / 100)
        }
        return "${explicitRes}p" to rank
    }

    return when {
        key.equals("4K", ignoreCase = true) ||
            key.equals("UHD", ignoreCase = true) ||
            option.displayTitle.contains("4K", ignoreCase = true) ||
            option.displayTitle.contains("2160", ignoreCase = true) -> "2160p" to 20

        key.equals("2K", ignoreCase = true) ||
            key.equals("QHD", ignoreCase = true) -> "1440p" to 30

        key.equals("HD", ignoreCase = true) ||
            key.equals("FHD", ignoreCase = true) ||
            option.displayTitle.contains("1080", ignoreCase = true) ||
            option.displayTitle.contains("HD", ignoreCase = true) -> "1080p" to 10

        key.equals("SD", ignoreCase = true) -> "480p" to 60

        else -> "1080p" to 10
    }
}

private fun optionPriorityScore(option: MainViewModel.DownloadQualityOption): Int {
    return when (option.cacheStatus) {
        MainViewModel.DownloadCacheStatus.CACHED -> 100
        MainViewModel.DownloadCacheStatus.HOSTER_READY -> 90
        MainViewModel.DownloadCacheStatus.HOSTER_ALBUM -> 85
        MainViewModel.DownloadCacheStatus.DIRECT -> 80
        MainViewModel.DownloadCacheStatus.CHECKING -> 70
        MainViewModel.DownloadCacheStatus.UNCACHED -> 60
        MainViewModel.DownloadCacheStatus.UNKNOWN -> 50
        MainViewModel.DownloadCacheStatus.HOSTER_OFFLINE -> 10
    }
}

private fun deduplicateQualityOptions(
    options: List<MainViewModel.DownloadQualityOption>
): List<DeduplicatedQualityEntry> {
    if (options.isEmpty()) return emptyList()

    val bestByKey = LinkedHashMap<String, DeduplicatedQualityEntry>()
    options.forEach { option ->
        val (numericLabel, sortRank) = resolveNumericQualityLabel(option)
        val dedupKey = if (option.isAlbum) {
            "album_${option.id}"
        } else {
            numericLabel.lowercase(Locale.US).replace(" ", "_")
        }
        val candidate = DeduplicatedQualityEntry(
            dedupKey = dedupKey,
            numericLabel = numericLabel,
            sortRank = sortRank,
            isCached = option.cacheStatus == MainViewModel.DownloadCacheStatus.CACHED,
            option = option
        )
        val existing = bestByKey[dedupKey]
        if (existing == null || optionPriorityScore(candidate.option) > optionPriorityScore(existing.option)) {
            bestByKey[dedupKey] = candidate
        }
    }

    return bestByKey.values.sortedWith(
        compareBy<DeduplicatedQualityEntry> { it.sortRank }.thenBy { it.numericLabel }
    )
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
            .padding(horizontal = 20.dp)
            .padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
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
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = albumOption.albumTitle?.takeIf { it.isNotBlank() } ?: albumOption.displayTitle,
                    color = palette.textPrimary,
                    fontSize = 16.5.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "$hosterName • ${clips.size} videos",
                    color = palette.textSecondary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        }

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
                        text = DownloadStorage.formatBytes(selectedTotalBytes),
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
                .defaultMinSize(minHeight = 50.dp)
                .testTag("album_picker_confirm_button")
        ) {
            Text(
                text = when (selectedClips.size) {
                    0 -> "Select Clips"
                    1 -> "Download 1 Clip"
                    else -> "Download ${selectedClips.size} Clips"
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
