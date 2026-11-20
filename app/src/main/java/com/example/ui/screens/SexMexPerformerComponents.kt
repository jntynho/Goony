package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.network.StashSceneSortMode
import com.example.ui.theme.LocalAccentColor
import com.example.ui.theme.LocalVaultPalette
import com.example.ui.theme.icons.AppIconRole
import com.example.ui.theme.icons.appIcon

internal enum class SexMexPerformerSource(val label: String) {
    SEXMEX("SexMex"),
    STASHDB("StashDB")
}

internal enum class SexMexPerformerSortMode(val displayName: String) {
    LATEST("Latest"),
    OLDEST("Oldest"),
    TITLE("Title (A-Z)")
}

@Composable
internal fun SexMexSourceSwitcherBar(
    activeSource: SexMexPerformerSource,
    onSelectSource: (SexMexPerformerSource) -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalVaultPalette.current
    val accent = LocalAccentColor.current

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(palette.cardBg)
            .border(1.dp, palette.border.copy(alpha = 0.6f), RoundedCornerShape(14.dp))
            .padding(4.dp)
            .testTag("sexmex_performer_source_switcher"),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        SexMexPerformerSource.entries.forEach { source ->
            val isSelected = activeSource == source
            val bgColor by animateColorAsState(
                targetValue = if (isSelected) accent.copy(alpha = 0.16f) else Color.Transparent,
                animationSpec = tween(durationMillis = 180),
                label = "sexmex_source_pill_bg"
            )
            val borderColor by animateColorAsState(
                targetValue = if (isSelected) accent.copy(alpha = 0.55f) else Color.Transparent,
                animationSpec = tween(durationMillis = 180),
                label = "sexmex_source_pill_border"
            )
            val textColor by animateColorAsState(
                targetValue = if (isSelected) accent else palette.textSecondary,
                animationSpec = tween(durationMillis = 180),
                label = "sexmex_source_pill_text"
            )

            Row(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 44.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(bgColor)
                    .border(1.dp, borderColor, RoundedCornerShape(10.dp))
                    .clickable { onSelectSource(source) }
                    .padding(horizontal = 12.dp, vertical = 10.dp)
                    .testTag("sexmex_source_tab_${source.name.lowercase()}"),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (source == SexMexPerformerSource.SEXMEX) {
                    Image(
                        painter = painterResource(id = R.drawable.ic_sexmex),
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .size(16.dp)
                            .clip(RoundedCornerShape(4.dp))
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                } else {
                    Icon(
                        imageVector = appIcon(AppIconRole.STUDIO, isActive = isSelected),
                        contentDescription = null,
                        tint = textColor,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                }
                Text(
                    text = source.label,
                    fontSize = 13.5.sp,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                    color = textColor,
                    maxLines = 1
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SexMexPerformerSortFilterSheet(
    activeSource: SexMexPerformerSource,
    sexMexSort: SexMexPerformerSortMode,
    stashSort: StashSceneSortMode,
    hideUpcoming: Boolean,
    onDismiss: () -> Unit,
    onSelectSource: (SexMexPerformerSource) -> Unit,
    onSelectSexMexSort: (SexMexPerformerSortMode) -> Unit,
    onSelectStashSort: (StashSceneSortMode) -> Unit,
    onToggleHideUpcoming: (Boolean) -> Unit,
    onReset: () -> Unit
) {
    val palette = LocalVaultPalette.current
    val accent = LocalAccentColor.current
    val sortSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val hasNonDefaultState = activeSource != SexMexPerformerSource.SEXMEX ||
        sexMexSort != SexMexPerformerSortMode.LATEST ||
        stashSort != StashSceneSortMode.RELEASE_DATE ||
        hideUpcoming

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
        }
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
                    text = "Sort & Filter",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = palette.textPrimary
                )
                AnimatedVisibility(
                    visible = hasNonDefaultState,
                    enter = fadeIn(tween(150)),
                    exit = fadeOut(tween(150))
                ) {
                    Box(
                        modifier = Modifier
                            .height(48.dp)
                            .defaultMinSize(minWidth = 48.dp)
                            .clip(CircleShape)
                            .clickable(onClick = onReset)
                            .padding(horizontal = 12.dp)
                            .testTag("sexmex_performer_reset_filters_button"),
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

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (activeSource == SexMexPerformerSource.SEXMEX) {
                    SexMexPerformerSortMode.entries.forEach { mode ->
                        val isSelected = sexMexSort == mode
                        SortOptionRow(
                            label = mode.displayName,
                            isSelected = isSelected,
                            accent = accent,
                            textColor = palette.textPrimary,
                            testTag = "sexmex_sort_option_${mode.name.lowercase()}",
                            onClick = {
                                onSelectSexMexSort(mode)
                                onDismiss()
                            }
                        )
                    }
                } else {
                    StashSceneSortMode.entries.forEach { mode ->
                        val isSelected = stashSort == mode
                        SortOptionRow(
                            label = mode.displayName,
                            isSelected = isSelected,
                            accent = accent,
                            textColor = palette.textPrimary,
                            testTag = "sexmex_stash_sort_option_${mode.name.lowercase()}",
                            onClick = {
                                onSelectStashSort(mode)
                                onDismiss()
                            }
                        )
                    }
                }
            }

            HorizontalDivider(
                color = palette.border.copy(alpha = 0.4f),
                modifier = Modifier.padding(vertical = 14.dp)
            )

            Text(
                text = "Source & Filters",
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.textMuted,
                letterSpacing = 0.4.sp,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp)
            )

            Spacer(modifier = Modifier.height(4.dp))

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                ActorSheetToggleRow(
                    label = "StashDB Source",
                    checked = activeSource == SexMexPerformerSource.STASHDB,
                    onCheckedChange = { useStashDb ->
                        onSelectSource(
                            if (useStashDb) SexMexPerformerSource.STASHDB else SexMexPerformerSource.SEXMEX
                        )
                    },
                    accent = accent,
                    textColor = palette.textPrimary,
                    trackOffColor = palette.surface,
                    borderOffColor = palette.border,
                    testTag = "sexmex_toggle_stashdb_source"
                )

                if (activeSource == SexMexPerformerSource.STASHDB) {
                    ActorSheetToggleRow(
                        label = "Hide Upcoming",
                        checked = hideUpcoming,
                        onCheckedChange = onToggleHideUpcoming,
                        accent = accent,
                        textColor = palette.textPrimary,
                        trackOffColor = palette.surface,
                        borderOffColor = palette.border,
                        testTag = "sexmex_stash_toggle_hide_upcoming"
                    )
                }
            }
        }
    }
}

@Composable
private fun SortOptionRow(
    label: String,
    isSelected: Boolean,
    accent: Color,
    textColor: Color,
    testTag: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(if (isSelected) accent.copy(alpha = 0.12f) else Color.Transparent)
            .clickable(onClick = onClick)
            .defaultMinSize(minHeight = 48.dp)
            .padding(horizontal = 14.dp, vertical = 10.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            fontSize = 15.sp,
            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
            color = if (isSelected) accent else textColor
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
