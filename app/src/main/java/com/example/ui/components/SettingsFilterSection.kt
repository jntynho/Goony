package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.icons.AppIconRole
import com.example.ui.theme.icons.appIcon

@Composable
fun SettingsFilterSection(
    modifier: Modifier = Modifier,
    enableStudioFilter: Boolean,
    onEnableStudioFilterChange: (Boolean) -> Unit,
    blockMalePerformers: Boolean = true,
    onBlockMalePerformersChange: (Boolean) -> Unit = {},
    blockedStudioNames: List<String>,
    onBlockStudio: (String) -> Unit = {},
    onUnblockStudio: (String) -> Unit,
    onClearAll: () -> Unit
) {
    val settingsColors = rememberSettingsColors()
    var showClearConfirmDialog by remember { mutableStateOf(false) }

    if (showClearConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showClearConfirmDialog = false },
            shape = RoundedCornerShape(SettingsTokens.CardRadius),
            containerColor = settingsColors.cardContainer,
            title = {
                Text(
                    text = "Clear All Blocked Studios?",
                    fontWeight = FontWeight.Bold,
                    color = settingsColors.textPrimary
                )
            },
            text = {
                Text(
                    text = "All blocked studios will be removed from the filter and will be allowed to appear in StashDB results again.",
                    color = settingsColors.textSecondary
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onClearAll()
                        showClearConfirmDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = settingsColors.danger,
                        contentColor = Color.White
                    ),
                    shape = CircleShape,
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp)
                ) {
                    Text("Clear All", fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showClearConfirmDialog = false },
                    shape = CircleShape,
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp)
                ) {
                    Text("Cancel", color = settingsColors.textSecondary, fontWeight = FontWeight.Medium)
                }
            }
        )
    }

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(SettingsTokens.GroupSpacing)
    ) {
        // 1. Performers Filter
        Column {
            SettingsSectionHeader(text = "Performers")
            GroupedCard {
                SettingsRow(
                    title = "Block Male Performers",
                    trailing = {
                        Switch(
                            checked = blockMalePerformers,
                            onCheckedChange = onBlockMalePerformersChange,
                            colors = museSwitchColors(),
                            modifier = Modifier.testTag("block_male_performers_switch")
                        )
                    },
                    onClick = { onBlockMalePerformersChange(!blockMalePerformers) }
                )
            }
            SettingsFooterCaption(
                text = "Display female performers only and exclude male performers from StashDB results."
            )
        }

        // 2. Studios Filter
        Column {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                SettingsSectionHeader(text = "Blocked Studios (${blockedStudioNames.size})")
                if (blockedStudioNames.isNotEmpty()) {
                    TextButton(
                        onClick = { showClearConfirmDialog = true },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp)
                    ) {
                        Text(
                            text = "Clear All",
                            color = settingsColors.danger,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            GroupedCard {
                SettingsRow(
                    title = "Enable Studio Filter",
                    iconRole = AppIconRole.SETTINGS_FILTER,
                    trailing = {
                        Switch(
                            checked = enableStudioFilter,
                            onCheckedChange = onEnableStudioFilterChange,
                            colors = museSwitchColors(),
                            modifier = Modifier.testTag("enable_studio_filter_switch")
                        )
                    },
                    onClick = { onEnableStudioFilterChange(!enableStudioFilter) }
                )

                if (blockedStudioNames.isEmpty()) {
                    SettingsDivider()
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp, vertical = 28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = appIcon(AppIconRole.SETTINGS_FILTER),
                            contentDescription = null,
                            tint = settingsColors.textSecondary,
                            modifier = Modifier.size(24.dp)
                        )
                        Text(
                            text = "No Blocked Studios",
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontSize = 15.5.sp,
                                fontWeight = FontWeight.SemiBold
                            ),
                            color = settingsColors.textPrimary
                        )
                        Text(
                            text = "Studios you block from StashDB will appear here.",
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
                            color = settingsColors.textSecondary,
                            textAlign = TextAlign.Center
                        )
                    }
                } else {
                    blockedStudioNames.forEach { studioName ->
                        SettingsDivider()
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = SettingsTokens.RowMinHeightSingle)
                                .padding(horizontal = SettingsTokens.RowHorizontalPadding, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(SettingsTokens.IconTextGap),
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(end = 12.dp)
                            ) {
                                Icon(
                                    imageVector = appIcon(AppIconRole.STUDIO),
                                    contentDescription = null,
                                    tint = settingsColors.textPrimary,
                                    modifier = Modifier.size(20.dp)
                                )
                                Column {
                                    Text(
                                        text = studioName,
                                        style = MaterialTheme.typography.bodyLarge.copy(
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 15.5.sp
                                        ),
                                        color = settingsColors.textPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "Blocked from StashDB",
                                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp),
                                        color = settingsColors.textSecondary
                                    )
                                }
                            }

                            Box(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(settingsColors.buttonContainer)
                                    .clickable { onUnblockStudio(studioName) }
                                    .padding(horizontal = 14.dp, vertical = 8.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "Unblock",
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = settingsColors.textPrimary
                                )
                            }
                        }
                    }
                }
            }

            SettingsFooterCaption(
                text = "When enabled, scenes from blocked studios are excluded from StashDB feeds and searches."
            )
        }
    }
}
