package com.example.ui.components

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.util.AutoLocalBackupUiState
import com.example.ui.theme.LocalAccentColor
import com.example.ui.theme.LocalVaultPalette
import com.example.ui.theme.icons.AppIconRole
import com.example.ui.theme.icons.appIcon
import com.example.util.CloudBackupCodec
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private fun formatAutoBackupTimestamp(epochMs: Long): String {
    if (epochMs <= 0L) return "Not backed up yet"
    return try {
        SimpleDateFormat("MMM dd, yyyy • HH:mm", Locale.US).format(Date(epochMs))
    } catch (_: Exception) {
        "Recently"
    }
}

/**
 * Automatic Local Backup management card inside Section 2 (Local Backup).
 * Uses Android's zero-permission SAF `OpenDocumentTree` folder picker and enforces
 * write-verify-then-delete rotation so only the latest timestamped backup stays in the folder.
 */
@Composable
fun AutoLocalBackupCard(
    state: AutoLocalBackupUiState,
    onSelectFolder: (Uri) -> Unit,
    onToggleEnabled: (Boolean) -> Unit,
    onBackupNow: () -> Unit,
    onQuickRestore: () -> Unit,
    onRefreshState: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalVaultPalette.current
    val accent = LocalAccentColor.current
    val successGreen = Color(0xFF22C55E)
    val warningAmber = Color(0xFFF59E0B)

    var showQuickRestoreConfirm by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        onRefreshState()
    }

    val folderPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        if (treeUri != null) {
            onSelectFolder(treeUri)
        }
    }

    val hasFolder = state.folderTreeUri.isNotBlank()
    val hasDetectedBackup = state.latestDetectedFile != null
    val isBusy = state.isRunningBackup || state.isRestoringLocal

    GroupedCard(modifier = modifier) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 1. Header Row + Toggle Switch
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .clip(CircleShape)
                            .background(
                                if (state.enabled && state.hasValidPermission) {
                                    successGreen.copy(alpha = 0.16f)
                                } else {
                                    accent.copy(alpha = 0.14f)
                                }
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = appIcon(AppIconRole.STORAGE),
                            contentDescription = "Auto Local Backup",
                            tint = if (state.enabled && state.hasValidPermission) successGreen else accent,
                            modifier = Modifier.size(22.dp)
                        )
                    }

                    Spacer(modifier = Modifier.width(14.dp))

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Auto Local Backup",
                            style = MaterialTheme.typography.bodyLarge.copy(
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 15.sp
                            ),
                            color = palette.textPrimary
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "On app exit & daily • Replaces previous copy",
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                            color = palette.textSecondary
                        )
                    }
                }

                Spacer(modifier = Modifier.width(8.dp))

                Switch(
                    checked = state.enabled,
                    onCheckedChange = { wantEnable ->
                        if (wantEnable && (!hasFolder || !state.hasValidPermission)) {
                            folderPickerLauncher.launch(null)
                        } else {
                            onToggleEnabled(wantEnable)
                        }
                    },
                    enabled = !isBusy,
                    modifier = Modifier.testTag("auto_local_backup_switch"),
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = accent,
                        uncheckedThumbColor = palette.textSecondary,
                        uncheckedTrackColor = palette.bg
                    )
                )
            }

            // 2. Folder Selector Row
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = palette.bg.copy(alpha = 0.7f),
                border = BorderStroke(
                    width = 1.dp,
                    color = if (hasFolder && !state.hasValidPermission) {
                        warningAmber.copy(alpha = 0.55f)
                    } else {
                        palette.border.copy(alpha = 0.65f)
                    }
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .clickable(enabled = !isBusy) {
                        folderPickerLauncher.launch(null)
                    }
                    .testTag("auto_local_backup_folder_picker")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Destination Folder",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium
                            ),
                            color = palette.textMuted
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = if (hasFolder) {
                                state.folderDisplayName.ifBlank { "Selected Folder" }
                            } else {
                                "Tap to choose a folder"
                            },
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium
                            ),
                            color = if (hasFolder) palette.textPrimary else palette.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Spacer(modifier = Modifier.width(10.dp))

                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = accent.copy(alpha = 0.14f)
                    ) {
                        Text(
                            text = if (hasFolder) "Change" else "Select",
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 12.sp
                            ),
                            color = accent,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                }
            }

            // 3. Revoked Permission Warning Banner
            AnimatedVisibility(
                visible = hasFolder && !state.hasValidPermission,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = warningAmber.copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, warningAmber.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = appIcon(AppIconRole.WARNING),
                            contentDescription = "Folder access expired",
                            tint = warningAmber,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "Folder access expired or moved. Re-select the folder to resume automatic backups.",
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                            color = palette.textPrimary,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            // 4. Latest Backup File Metadata Chip
            val detected = state.latestDetectedFile
            AnimatedVisibility(
                visible = hasFolder && state.hasValidPermission && (detected != null || state.lastBackupAtMs > 0L),
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = palette.bg.copy(alpha = 0.55f),
                    border = BorderStroke(1.dp, palette.border.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = appIcon(AppIconRole.CHECK_CIRCLE),
                                contentDescription = null,
                                tint = successGreen,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = detected?.displayName ?: state.lastFileName.ifBlank { "Latest Auto Backup" },
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 12.sp
                                ),
                                color = palette.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        val displayTimestamp = when {
                            state.lastBackupAtMs > 0L -> formatAutoBackupTimestamp(state.lastBackupAtMs)
                            detected != null && detected.lastModifiedMs > 0L -> formatAutoBackupTimestamp(detected.lastModifiedMs)
                            else -> "Ready in folder"
                        }
                        val sizeBytes = when {
                            detected != null && detected.sizeBytes > 0L -> detected.sizeBytes.toInt()
                            state.lastSizeBytes > 0 -> state.lastSizeBytes
                            else -> 0
                        }
                        val metaParts = buildList {
                            add(displayTimestamp)
                            if (state.lastItemsCount > 0) add("${state.lastItemsCount} items")
                            if (sizeBytes > 0) add(CloudBackupCodec.formatByteSize(sizeBytes))
                        }
                        Text(
                            text = metaParts.joinToString(" • "),
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.5.sp),
                            color = palette.textSecondary
                        )
                    }
                }
            }

            // 5. Action Buttons: Backup Now & Quick Restore
            AnimatedVisibility(
                visible = hasFolder && state.hasValidPermission,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = onBackupNow,
                        enabled = !isBusy,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = accent,
                            contentColor = Color.White
                        ),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("auto_local_backup_now_button")
                    ) {
                        if (state.isRunningBackup) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = Color.White
                            )
                        } else {
                            Icon(
                                imageVector = appIcon(AppIconRole.SAVE_CHECK),
                                contentDescription = null,
                                modifier = Modifier.size(17.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (state.isRunningBackup) "Saving..." else "Backup Now",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    OutlinedButton(
                        onClick = { showQuickRestoreConfirm = true },
                        enabled = !isBusy && hasDetectedBackup,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(
                            width = 1.dp,
                            color = if (hasDetectedBackup) accent.copy(alpha = 0.65f) else palette.border
                        ),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = if (hasDetectedBackup) accent else palette.textMuted
                        ),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("auto_local_quick_restore_button")
                    ) {
                        if (state.isRestoringLocal) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = accent
                            )
                        } else {
                            Icon(
                                imageVector = appIcon(AppIconRole.HISTORY),
                                contentDescription = null,
                                modifier = Modifier.size(17.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (state.isRestoringLocal) "Restoring..." else "Quick Restore",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // 6. Inline Status / Error Feedback
            AnimatedVisibility(
                visible = !state.statusMessage.isNullOrBlank(),
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("auto_local_backup_status")
                ) {
                    Icon(
                        imageVector = appIcon(
                            if (state.isError) AppIconRole.ERROR else AppIconRole.CHECK_CIRCLE
                        ),
                        contentDescription = null,
                        tint = if (state.isError) MaterialTheme.colorScheme.error else successGreen,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = state.statusMessage.orEmpty(),
                        fontSize = 12.sp,
                        color = if (state.isError) MaterialTheme.colorScheme.error else successGreen
                    )
                }
            }
        }
    }

    // Quick Restore Confirmation Dialog
    val detectedForDialog = state.latestDetectedFile
    if (showQuickRestoreConfirm && detectedForDialog != null) {
        AlertDialog(
            onDismissRequest = { showQuickRestoreConfirm = false },
            containerColor = palette.dialogBg,
            titleContentColor = palette.textPrimary,
            textContentColor = palette.textSecondary,
            icon = {
                Icon(
                    imageVector = appIcon(AppIconRole.HISTORY),
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(26.dp)
                )
            },
            title = {
                Text(
                    text = "Quick Restore Local Backup?",
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 17.sp
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "This will smart-merge your saved scenes, actors, studios, history, and settings from the latest automatic backup without losing existing items.",
                        fontSize = 13.sp,
                        color = palette.textSecondary
                    )
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = palette.cardBg,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                            Text(
                                text = detectedForDialog.displayName,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.textPrimary
                            )
                            if (detectedForDialog.sizeBytes > 0L) {
                                Text(
                                    text = CloudBackupCodec.formatByteSize(detectedForDialog.sizeBytes.toInt()),
                                    fontSize = 11.5.sp,
                                    color = palette.textMuted
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showQuickRestoreConfirm = false
                        onQuickRestore()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = accent,
                        contentColor = Color.White
                    ),
                    modifier = Modifier.testTag("confirm_quick_restore_button")
                ) {
                    Text("Restore Now", fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showQuickRestoreConfirm = false },
                    modifier = Modifier.testTag("cancel_quick_restore_button")
                ) {
                    Text("Cancel", color = palette.textSecondary)
                }
            }
        )
    }
}
