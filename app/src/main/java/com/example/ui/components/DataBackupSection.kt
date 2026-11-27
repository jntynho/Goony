package com.example.ui.components

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.AutofillType
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImagePainter
import coil.compose.rememberAsyncImagePainter
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.example.data.util.VaultSnapshotReason
import com.example.network.SupabaseSyncService
import com.example.ui.SupabaseSyncUiState
import com.example.ui.theme.icons.AppIconRole
import com.example.ui.theme.icons.appIcon
import com.example.util.CloudBackupCodec
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class DestructiveActionMode {
    CLOUD_DATA,
    ACCOUNT
}

/**
 * Account & Local Backup section built in the flat matte monochrome Settings design system:
 * - Zero glows, zero gradients, zero accent tints on Sign In / Sign Up cards
 * - Critically-damped NoBouncy expansion animations for mode changes, status messages, and verification cards
 * - Cloud Vault sync, Restore History snapshots, 2-step deletion safeguards, and Local JSON Export/Import
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun DataBackupSection(
    onExportJson: suspend () -> String,
    onImportJson: suspend (String) -> Result<Int>,
    supabaseSyncState: SupabaseSyncUiState = SupabaseSyncUiState(),
    onSupabaseSignIn: (String, String) -> Unit = { _, _ -> },
    onSupabaseSignUp: (String, String, String) -> Unit = { _, _, _ -> },
    onSupabaseVerifyOtp: (String, String) -> Unit = { _, _ -> },
    onSupabaseResendConfirmation: (String) -> Unit = {},
    onSupabaseDismissConfirmation: () -> Unit = {},
    onClearSupabaseStatus: () -> Unit = {},
    onSupabaseSignOut: () -> Unit = {},
    onUpdateSupabaseAvatarProfile: (String, Float, Float, Float) -> Unit = { _, _, _, _ -> },
    onVerifySupabasePassword: suspend (String) -> Result<Unit> = { Result.success(Unit) },
    onDeleteAllSupabaseCloudData: (String) -> Unit = {},
    onDeleteSupabaseAccount: (String) -> Unit = {},
    onSupabaseSyncNow: () -> Unit = {},
    onSupabaseRestoreNow: () -> Unit = {},
    onToggleSupabaseAutoSync: (Boolean) -> Unit = {},
    onRefreshBackupEstimate: () -> Unit = {},
    onRetryCloudVerification: () -> Unit = {},
    onResolveConflictSmartMerge: () -> Unit = {},
    onResolveConflictRestore: () -> Unit = {},
    onResolveConflictOverwrite: () -> Unit = {},
    onDismissConflictPrompt: () -> Unit = {},
    onCreateManualSnapshot: () -> Unit = {},
    onRestoreSnapshot: (String, Boolean) -> Unit = { _, _ -> },
    onDeleteSnapshot: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val colors = rememberSettingsColors()
    val coroutineScope = rememberCoroutineScope()
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val haptic = LocalHapticFeedback.current
    val clipboardManager = LocalClipboardManager.current

    var pendingExportData by remember { mutableStateOf("") }
    var isExporting by remember { mutableStateOf(false) }
    var exportStatusMessage by remember { mutableStateOf<String?>(null) }
    var isExportError by remember { mutableStateOf(false) }

    var isImporting by remember { mutableStateOf(false) }
    var importStatusMessage by remember { mutableStateOf<String?>(null) }
    var isImportError by remember { mutableStateOf(false) }

    // Supabase Auth Form State
    var isSignUpMode by remember { mutableStateOf(false) }
    var pendingAutofillCommit by remember { mutableStateOf(false) }
    var identifierInput by remember { mutableStateOf("") }
    var signupUsernameInput by remember { mutableStateOf("") }
    var emailInput by remember { mutableStateOf(supabaseSyncState.pendingConfirmationEmail) }
    var passwordInput by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var otpCodeInput by remember { mutableStateOf("") }
    var showManualVerifyBox by remember { mutableStateOf(false) }

    // Dialog states
    var showSignOutConfirmDialog by remember { mutableStateOf(false) }
    var showSnapshotsDialog by remember { mutableStateOf(false) }
    var showHistorySqlDialog by remember { mutableStateOf(false) }
    var sqlCopiedFeedback by remember { mutableStateOf(false) }

    // Live username availability state during Sign Up
    var isCheckingUsernameAvailability by remember { mutableStateOf(false) }
    var isUsernameAvailable by remember { mutableStateOf<Boolean?>(null) }

    // Profile Photo URL + Adjust Photo Dialog State
    var showAvatarUrlDialog by remember { mutableStateOf(false) }
    var isAvatarAdjustMode by remember { mutableStateOf(false) }
    var avatarUrlDraft by remember { mutableStateOf("") }
    var draftAvatarPosX by remember { mutableStateOf(50f) }
    var draftAvatarPosY by remember { mutableStateOf(50f) }
    var draftAvatarZoom by remember { mutableStateOf(1.0f) }
    var isValidatingAvatarUrl by remember { mutableStateOf(false) }
    var avatarLoadError by remember { mutableStateOf<String?>(null) }
    var avatarResetRotationTarget by remember { mutableStateOf(0f) }
    val avatarResetRotation by animateFloatAsState(
        targetValue = avatarResetRotationTarget,
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow),
        label = "avatar_reset_spin"
    )

    // 2-Step Destructive Action Dialog State
    var activeDeleteMode by remember { mutableStateOf<DestructiveActionMode?>(null) }
    var deleteDialogStep by remember { mutableIntStateOf(1) }
    var deletePasswordInput by remember { mutableStateOf("") }
    var showDeletePassword by remember { mutableStateOf(false) }
    var isVerifyingDeletePassword by remember { mutableStateOf(false) }
    var deletePasswordError by remember { mutableStateOf<String?>(null) }
    var deleteCountdownSeconds by remember { mutableIntStateOf(5) }

    val cleanSavedAvatarUrl = supabaseSyncState.avatarUrl.trim()

    LaunchedEffect(isSignUpMode) {
        if (isSignUpMode) {
            pendingAutofillCommit = false
            cancelPlatformAutofillSession(context)
        }
    }

    LaunchedEffect(
        pendingAutofillCommit,
        supabaseSyncState.isLoadingAuth,
        supabaseSyncState.isAuthenticated,
        supabaseSyncState.isError,
        supabaseSyncState.awaitingEmailConfirmation
    ) {
        if (!pendingAutofillCommit || supabaseSyncState.isLoadingAuth) return@LaunchedEffect
        when {
            supabaseSyncState.isAuthenticated -> {
                pendingAutofillCommit = false
                commitPlatformAutofillSession(context)
            }
            supabaseSyncState.isError || supabaseSyncState.awaitingEmailConfirmation -> {
                pendingAutofillCommit = false
            }
        }
    }

    LaunchedEffect(Unit) {
        onRefreshBackupEstimate()
    }

    LaunchedEffect(supabaseSyncState.pendingConfirmationEmail) {
        if (supabaseSyncState.pendingConfirmationEmail.isNotBlank() && emailInput.isBlank()) {
            emailInput = supabaseSyncState.pendingConfirmationEmail
        }
    }

    LaunchedEffect(supabaseSyncState.isAuthenticated) {
        if (supabaseSyncState.isAuthenticated) {
            passwordInput = ""
            otpCodeInput = ""
            signupUsernameInput = ""
            isUsernameAvailable = null
            showPassword = false
            showManualVerifyBox = false
        } else {
            showSignOutConfirmDialog = false
            showAvatarUrlDialog = false
            activeDeleteMode = null
        }
    }

    LaunchedEffect(isSignUpMode, signupUsernameInput) {
        if (!isSignUpMode) {
            isCheckingUsernameAvailability = false
            isUsernameAvailable = null
            return@LaunchedEffect
        }
        val clean = SupabaseSyncService.sanitizeUsername(signupUsernameInput)
        if (clean == null) {
            isCheckingUsernameAvailability = false
            isUsernameAvailable = null
            return@LaunchedEffect
        }
        isCheckingUsernameAvailability = true
        isUsernameAvailable = null
        delay(450L)
        val res = SupabaseSyncService.isUsernameAvailable(
            projectUrl = supabaseSyncState.projectUrl,
            apiKey = supabaseSyncState.publishableKey,
            username = clean
        )
        isCheckingUsernameAvailability = false
        isUsernameAvailable = res.getOrNull()
    }

    LaunchedEffect(activeDeleteMode, deleteDialogStep) {
        if (activeDeleteMode != null && deleteDialogStep == 2) {
            deleteCountdownSeconds = 5
            while (deleteCountdownSeconds > 0) {
                delay(1000L)
                deleteCountdownSeconds -= 1
            }
        }
    }

    // SAF CreateDocument Launcher for Export
    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri == null) {
            pendingExportData = ""
            isExporting = false
            return@rememberLauncherForActivityResult
        }
        coroutineScope.launch {
            try {
                val payloadToWrite = pendingExportData.ifEmpty { onExportJson() }
                context.contentResolver.openOutputStream(uri)?.use { stream ->
                    stream.write(payloadToWrite.toByteArray(Charsets.UTF_8))
                } ?: throw IllegalStateException("Unable to open destination file")
                val sizeText = CloudBackupCodec.formatByteSize(payloadToWrite.toByteArray(Charsets.UTF_8).size)
                exportStatusMessage = "Backup exported successfully ($sizeText)"
                isExportError = false
            } catch (e: Exception) {
                exportStatusMessage = "Export failed: ${e.localizedMessage ?: "Unknown error"}"
                isExportError = true
            } finally {
                pendingExportData = ""
                isExporting = false
            }
        }
    }

    // SAF OpenDocument Launcher for Import
    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) {
            isImporting = false
            return@rememberLauncherForActivityResult
        }
        coroutineScope.launch {
            try {
                val jsonContent = context.contentResolver.openInputStream(uri)?.use { stream ->
                    stream.bufferedReader(Charsets.UTF_8).readText()
                }
                if (!jsonContent.isNullOrBlank()) {
                    val result = onImportJson(jsonContent)
                    if (result.isSuccess) {
                        val count = result.getOrDefault(0)
                        importStatusMessage = "Restored $count items & settings"
                        isImportError = false
                    } else {
                        importStatusMessage = result.exceptionOrNull()?.message ?: "Invalid backup file format"
                        isImportError = true
                    }
                } else {
                    importStatusMessage = "The selected backup file is empty"
                    isImportError = true
                }
            } catch (e: Exception) {
                importStatusMessage = "Import failed: ${e.localizedMessage ?: "Unknown error"}"
                isImportError = true
            } finally {
                isImporting = false
            }
        }
    }

    // Pure monochrome flat field colors (zero accent tint, zero glow)
    val monochromeInputColors = OutlinedTextFieldDefaults.colors(
        focusedContainerColor = colors.fieldContainer,
        unfocusedContainerColor = colors.fieldContainer,
        disabledContainerColor = colors.fieldContainer.copy(alpha = 0.6f),
        errorContainerColor = colors.fieldContainer,
        focusedBorderColor = colors.textPrimary.copy(alpha = 0.42f),
        unfocusedBorderColor = Color.Transparent,
        disabledBorderColor = Color.Transparent,
        errorBorderColor = colors.danger.copy(alpha = 0.72f),
        focusedTextColor = colors.textPrimary,
        unfocusedTextColor = colors.textPrimary,
        focusedLabelColor = colors.textSecondary,
        unfocusedLabelColor = colors.textSecondary,
        cursorColor = colors.textPrimary
    )

    val dialogShape = RoundedCornerShape(SettingsTokens.CardRadius)
    val fieldShape = RoundedCornerShape(SettingsTokens.FieldRadius)

    // =========================================================================
    // DIALOG 1: SIGN OUT CONFIRMATION
    // =========================================================================
    if (showSignOutConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showSignOutConfirmDialog = false },
            shape = dialogShape,
            containerColor = colors.cardContainer,
            title = {
                Text(
                    text = "Sign Out?",
                    fontWeight = FontWeight.Bold,
                    color = colors.textPrimary
                )
            },
            text = {
                val accountLabel = supabaseSyncState.username.trim().ifBlank { "your account" }
                Text(
                    text = "You will be signed out of $accountLabel. Your local library stays on this device, and auto sync will pause until you sign in again.",
                    color = colors.textSecondary,
                    lineHeight = 19.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showSignOutConfirmDialog = false
                        onSupabaseSignOut()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.danger,
                        contentColor = Color.White
                    ),
                    shape = CircleShape,
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp),
                    modifier = Modifier.testTag("supabase_confirm_signout_button")
                ) {
                    Text("Sign Out", fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showSignOutConfirmDialog = false },
                    shape = CircleShape,
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                    modifier = Modifier.testTag("supabase_cancel_signout_button")
                ) {
                    Text("Cancel", color = colors.textSecondary, fontWeight = FontWeight.Medium)
                }
            }
        )
    }

    // =========================================================================
    // DIALOG 2: PROTECT CLOUD BACKUP (CONFLICT RESOLUTION)
    // =========================================================================
    val conflictPrompt = supabaseSyncState.pendingConflictPrompt
    if (conflictPrompt != null) {
        val cloudDateText = if (conflictPrompt.remoteUpdatedAtMs > 0L) {
            SimpleDateFormat("MMM d, HH:mm", Locale.US).format(Date(conflictPrompt.remoteUpdatedAtMs))
        } else {
            "Existing backup"
        }
        val cloudSizeText = if (conflictPrompt.remoteCompressedBytes > 0) {
            CloudBackupCodec.formatByteSize(conflictPrompt.remoteCompressedBytes)
        } else {
            "-"
        }

        Dialog(
            onDismissRequest = onDismissConflictPrompt,
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth(0.92f)
                    .widthIn(max = 460.dp)
                    .testTag("supabase_conflict_dialog"),
                shape = dialogShape,
                color = colors.cardContainer
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(22.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "Protect Cloud Backup",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = colors.textPrimary
                        )
                        Text(
                            text = "Overwrite prevented to keep data safe",
                            fontSize = 13.sp,
                            color = colors.textSecondary
                        )
                    }

                    Text(
                        text = conflictPrompt.reason,
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                        color = colors.textSecondary
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clip(fieldShape)
                                .background(colors.fieldContainer)
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Text(
                                text = "This Device",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = colors.textSecondary
                            )
                            Text(
                                text = "${conflictPrompt.localRealItemsCount} custom items",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = colors.textPrimary
                            )
                            Text(
                                text = "${conflictPrompt.localItemsCount} total incl. samples",
                                fontSize = 11.sp,
                                color = colors.textSecondary
                            )
                        }

                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clip(fieldShape)
                                .background(colors.fieldContainer)
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Text(
                                text = "Cloud Backup",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = colors.textSecondary
                            )
                            Text(
                                text = "${conflictPrompt.remoteItemsCount} items",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = colors.textPrimary
                            )
                            Text(
                                text = "$cloudDateText • $cloudSizeText",
                                fontSize = 11.sp,
                                color = colors.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Button(
                        onClick = onResolveConflictSmartMerge,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("supabase_conflict_smart_merge_button"),
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.primaryButtonBg,
                            contentColor = colors.primaryButtonText
                        )
                    ) {
                        Text(
                            text = "Smart Merge & Sync (Recommended)",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    Button(
                        onClick = onResolveConflictRestore,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("supabase_conflict_restore_button"),
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.buttonContainer,
                            contentColor = colors.textPrimary
                        )
                    ) {
                        Text(
                            text = "Restore Cloud Backup First",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(
                            onClick = onDismissConflictPrompt,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("supabase_conflict_cancel_button")
                        ) {
                            Text("Cancel", color = colors.textSecondary, fontWeight = FontWeight.Medium)
                        }

                        TextButton(
                            onClick = onResolveConflictOverwrite,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("supabase_conflict_overwrite_button")
                        ) {
                            Text(
                                text = "Overwrite Cloud",
                                color = colors.danger,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        }
    }

    // =========================================================================
    // DIALOG 3: RESTORE HISTORY (SNAPSHOTS)
    // =========================================================================
    if (showSnapshotsDialog) {
        val snapshots = supabaseSyncState.availableSnapshots
        val isBusySnap = supabaseSyncState.isRestoring || supabaseSyncState.isSyncing

        Dialog(
            onDismissRequest = { showSnapshotsDialog = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth(0.92f)
                    .widthIn(max = 500.dp)
                    .heightIn(max = 620.dp)
                    .testTag("supabase_snapshots_dialog"),
                shape = dialogShape,
                color = colors.cardContainer
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Restore History",
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                                color = colors.textPrimary
                            )
                            Text(
                                text = "${snapshots.size} saved backup snapshots",
                                fontSize = 12.5.sp,
                                color = colors.textSecondary
                            )
                        }

                        IconButton(
                            onClick = { showSnapshotsDialog = false },
                            modifier = Modifier.testTag("supabase_snapshots_close_button")
                        ) {
                            Icon(
                                imageVector = appIcon(AppIconRole.CANCEL_CLOSE),
                                contentDescription = "Close snapshots dialog",
                                tint = colors.textSecondary
                            )
                        }
                    }

                    Button(
                        onClick = onCreateManualSnapshot,
                        enabled = !isBusySnap,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("supabase_create_snapshot_button"),
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.primaryButtonBg,
                            contentColor = colors.primaryButtonText,
                            disabledContainerColor = colors.buttonContainer,
                            disabledContentColor = colors.textSecondary
                        )
                    ) {
                        Text(
                            text = "Save Restore Point Now",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    Button(
                        onClick = {
                            sqlCopiedFeedback = false
                            showHistorySqlDialog = true
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("supabase_open_history_sql_button"),
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.buttonContainer,
                            contentColor = colors.textPrimary
                        )
                    ) {
                        Text(
                            text = "Cloud History SQL Setup (Optional)",
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (snapshots.isEmpty()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(fieldShape)
                                    .background(colors.fieldContainer)
                                    .padding(18.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = appIcon(AppIconRole.HISTORY),
                                    contentDescription = null,
                                    tint = colors.textSecondary,
                                    modifier = Modifier.size(26.dp)
                                )
                                Text(
                                    text = "No snapshots saved yet",
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colors.textPrimary
                                )
                                Text(
                                    text = "Automatic safety snapshots are created before uploads, restores, and smart merges.",
                                    fontSize = 12.sp,
                                    color = colors.textSecondary,
                                    textAlign = TextAlign.Center
                                )
                            }
                        } else {
                            snapshots.forEach { snap ->
                                val snapDate = SimpleDateFormat("MMM d, yyyy • HH:mm", Locale.US)
                                    .format(Date(snap.createdAtMs))
                                val snapSize = CloudBackupCodec.formatByteSize(snap.compressedBytes)

                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(fieldShape)
                                        .background(colors.fieldContainer)
                                        .padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .clip(CircleShape)
                                                        .background(colors.buttonContainer)
                                                        .padding(horizontal = 8.dp, vertical = 2.dp)
                                                ) {
                                                    Text(
                                                        text = snap.source,
                                                        fontSize = 10.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = colors.textPrimary
                                                    )
                                                }
                                                Text(
                                                    text = VaultSnapshotReason.labelFor(snap.reason),
                                                    fontSize = 13.5.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = colors.textPrimary,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            Spacer(modifier = Modifier.height(3.dp))
                                            Text(
                                                text = snapDate,
                                                fontSize = 11.5.sp,
                                                color = colors.textSecondary
                                            )
                                        }

                                        IconButton(
                                            onClick = { onDeleteSnapshot(snap.id) },
                                            enabled = !isBusySnap,
                                            modifier = Modifier.testTag("supabase_snapshot_delete_${snap.id}")
                                        ) {
                                            Icon(
                                                imageVector = appIcon(AppIconRole.DELETE),
                                                contentDescription = "Delete snapshot",
                                                tint = colors.textSecondary,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }

                                    Text(
                                        text = "${snap.itemsCount} items ($snapSize) • ${snap.linksCount} scenes, ${snap.actorsCount} actors, ${snap.studiosCount} studios",
                                        fontSize = 11.5.sp,
                                        color = colors.textSecondary
                                    )

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Button(
                                            onClick = {
                                                showSnapshotsDialog = false
                                                onRestoreSnapshot(snap.id, true)
                                            },
                                            enabled = !isBusySnap,
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(44.dp)
                                                .testTag("supabase_snapshot_merge_${snap.id}"),
                                            shape = CircleShape,
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = colors.primaryButtonBg,
                                                contentColor = colors.primaryButtonText
                                            ),
                                            contentPadding = PaddingValues(horizontal = 10.dp)
                                        ) {
                                            Text(
                                                text = "Smart Merge",
                                                fontSize = 12.5.sp,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        }

                                        Button(
                                            onClick = {
                                                showSnapshotsDialog = false
                                                onRestoreSnapshot(snap.id, false)
                                            },
                                            enabled = !isBusySnap,
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(44.dp)
                                                .testTag("supabase_snapshot_restore_${snap.id}"),
                                            shape = CircleShape,
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = colors.buttonContainer,
                                                contentColor = colors.textPrimary
                                            ),
                                            contentPadding = PaddingValues(horizontal = 10.dp)
                                        ) {
                                            Text(
                                                text = "Exact Restore",
                                                fontSize = 12.5.sp,
                                                fontWeight = FontWeight.SemiBold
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

    // =========================================================================
    // DIALOG 4: OPTIONAL CLOUD HISTORY SQL SETUP
    // =========================================================================
    if (showHistorySqlDialog) {
        Dialog(
            onDismissRequest = { showHistorySqlDialog = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth(0.92f)
                    .widthIn(max = 520.dp)
                    .heightIn(max = 640.dp)
                    .testTag("supabase_history_sql_dialog"),
                shape = dialogShape,
                color = colors.cardContainer
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Supabase Cloud History SQL",
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Bold,
                                color = colors.textPrimary
                            )
                            Text(
                                text = "Optional server-side 15-version archive & trigger",
                                fontSize = 12.sp,
                                color = colors.textSecondary
                            )
                        }
                        IconButton(
                            onClick = { showHistorySqlDialog = false },
                            modifier = Modifier.testTag("supabase_history_sql_close_button")
                        ) {
                            Icon(
                                imageVector = appIcon(AppIconRole.CANCEL_CLOSE),
                                contentDescription = "Close SQL setup dialog",
                                tint = colors.textSecondary
                            )
                        }
                    }

                    Text(
                        text = "Run this idempotent SQL once in your Supabase SQL Editor to enable automatic server-side backup history before every cloud update.",
                        fontSize = 12.5.sp,
                        lineHeight = 18.sp,
                        color = colors.textSecondary
                    )

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false)
                            .heightIn(min = 180.dp, max = 340.dp)
                            .clip(fieldShape)
                            .background(colors.fieldContainer)
                            .verticalScroll(rememberScrollState())
                            .padding(12.dp)
                    ) {
                        Text(
                            text = SupabaseSyncService.OPTIONAL_HISTORY_SQL_SCRIPT,
                            fontSize = 11.sp,
                            lineHeight = 16.sp,
                            fontFamily = FontFamily.Monospace,
                            color = colors.textPrimary
                        )
                    }

                    Button(
                        onClick = {
                            clipboardManager.setText(AnnotatedString(SupabaseSyncService.OPTIONAL_HISTORY_SQL_SCRIPT))
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            sqlCopiedFeedback = true
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("supabase_copy_history_sql_button"),
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.primaryButtonBg,
                            contentColor = colors.primaryButtonText
                        )
                    ) {
                        Icon(
                            imageVector = appIcon(if (sqlCopiedFeedback) AppIconRole.CHECK_CIRCLE else AppIconRole.COPY),
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (sqlCopiedFeedback) "SQL Copied to Clipboard" else "Copy SQL Script",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }

    // =========================================================================
    // DIALOG 5: 2-STEP DESTRUCTIVE ACTION (CLOUD DATA OR ACCOUNT DELETION)
    // =========================================================================
    val currentDeleteMode = activeDeleteMode
    if (currentDeleteMode != null) {
        val isAccountDelete = currentDeleteMode == DestructiveActionMode.ACCOUNT
        val isActionInFlight = supabaseSyncState.isDeletingCloudData || supabaseSyncState.isDeletingAccount
        val accountHandle = supabaseSyncState.username.trim().ifBlank { "your account" }
        AlertDialog(
            onDismissRequest = {
                if (!isVerifyingDeletePassword && !isActionInFlight) {
                    activeDeleteMode = null
                }
            },
            shape = dialogShape,
            containerColor = colors.cardContainer,
            title = {
                AnimatedContent(
                    targetState = deleteDialogStep,
                    transitionSpec = {
                        fadeIn(tween(180, easing = LinearOutSlowInEasing)) togetherWith
                            fadeOut(tween(120, easing = FastOutLinearInEasing))
                    },
                    label = "delete_dialog_title"
                ) { step ->
                    Text(
                        text = when {
                            step == 1 -> "Verify Password"
                            isAccountDelete -> "Delete My Data?"
                            else -> "Confirm Cloud Deletion"
                        },
                        fontWeight = FontWeight.Bold,
                        color = colors.textPrimary
                    )
                }
            },
            text = {
                AnimatedContent(
                    targetState = deleteDialogStep,
                    transitionSpec = {
                        (fadeIn(tween(200, easing = LinearOutSlowInEasing)) togetherWith
                            fadeOut(tween(130, easing = FastOutLinearInEasing)))
                            .using(SizeTransform(clip = false) { _, _ -> SettingsMotion.ExpandSpringIntSize })
                    },
                    label = "delete_dialog_body"
                ) { step ->
                    if (step == 1) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text(
                                text = if (isAccountDelete) {
                                    "Enter your password for $accountHandle to continue deleting your account and cloud data."
                                } else {
                                    "Enter your password for $accountHandle to proceed with erasing all uploaded cloud backup data."
                                },
                                fontSize = 13.sp,
                                lineHeight = 18.sp,
                                color = colors.textSecondary
                            )

                            OutlinedTextField(
                                value = deletePasswordInput,
                                onValueChange = {
                                    deletePasswordInput = it
                                    if (deletePasswordError != null) deletePasswordError = null
                                },
                                placeholder = {
                                    Text("Enter your password", fontSize = 14.sp, color = colors.textSecondary)
                                },
                                singleLine = true,
                                isError = deletePasswordError != null,
                                visualTransformation = if (showDeletePassword) {
                                    VisualTransformation.None
                                } else {
                                    PasswordVisualTransformation()
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = appIcon(AppIconRole.KEY),
                                        contentDescription = null,
                                        tint = if (deletePasswordError != null) colors.danger else colors.textSecondary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                },
                                trailingIcon = {
                                    IconButton(
                                        onClick = { showDeletePassword = !showDeletePassword },
                                        modifier = Modifier.testTag("supabase_delete_toggle_password")
                                    ) {
                                        Icon(
                                            imageVector = appIcon(
                                                if (showDeletePassword) AppIconRole.VISIBILITY_OFF else AppIconRole.VISIBILITY
                                            ),
                                            contentDescription = if (showDeletePassword) "Hide password" else "Show password",
                                            tint = colors.textSecondary
                                        )
                                    }
                                },
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Password,
                                    imeAction = ImeAction.Done
                                ),
                                keyboardActions = KeyboardActions(
                                    onDone = {
                                        focusManager.clearFocus()
                                        if (deletePasswordInput.isNotBlank() && !isVerifyingDeletePassword) {
                                            isVerifyingDeletePassword = true
                                            deletePasswordError = null
                                            coroutineScope.launch {
                                                val result = onVerifySupabasePassword(deletePasswordInput)
                                                isVerifyingDeletePassword = false
                                                if (result.isSuccess) {
                                                    deleteCountdownSeconds = 5
                                                    deleteDialogStep = 2
                                                } else {
                                                    deletePasswordError = result.exceptionOrNull()?.message
                                                        ?: "Incorrect account password."
                                                }
                                            }
                                        }
                                    }
                                ),
                                colors = monochromeInputColors,
                                shape = fieldShape,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("supabase_delete_password_input")
                            )

                            if (!deletePasswordError.isNullOrBlank()) {
                                Text(
                                    text = deletePasswordError.orEmpty(),
                                    fontSize = 12.sp,
                                    color = colors.danger,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    } else {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(fieldShape)
                                    .background(colors.fieldContainer)
                                    .padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = appIcon(AppIconRole.WARNING),
                                    contentDescription = null,
                                    tint = colors.danger,
                                    modifier = Modifier.size(20.dp)
                                )
                                Text(
                                    text = if (isAccountDelete) {
                                        "Your account, username, and all cloud backups will be permanently erased and cannot be undone. Your local device library will remain safe."
                                    } else {
                                        "All uploaded cloud backup data will be permanently erased. Your local library on this device will not be affected."
                                    },
                                    fontSize = 12.5.sp,
                                    lineHeight = 18.sp,
                                    color = colors.textPrimary
                                )
                            }

                            Text(
                                text = if (deleteCountdownSeconds > 0) {
                                    "Please wait ${deleteCountdownSeconds}s before confirming deletion..."
                                } else if (isAccountDelete) {
                                    "Verification complete. You may now delete your data."
                                } else {
                                    "Verification complete. You may now confirm permanent deletion."
                                },
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = if (deleteCountdownSeconds > 0) colors.textSecondary else colors.danger,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            },
            confirmButton = {
                if (deleteDialogStep == 1) {
                    Button(
                        onClick = {
                            focusManager.clearFocus()
                            isVerifyingDeletePassword = true
                            deletePasswordError = null
                            coroutineScope.launch {
                                val result = onVerifySupabasePassword(deletePasswordInput)
                                isVerifyingDeletePassword = false
                                if (result.isSuccess) {
                                    deleteCountdownSeconds = 5
                                    deleteDialogStep = 2
                                } else {
                                    deletePasswordError = result.exceptionOrNull()?.message
                                        ?: "Incorrect account password."
                                }
                            }
                        },
                        enabled = deletePasswordInput.isNotBlank() && !isVerifyingDeletePassword,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.danger,
                            contentColor = Color.White,
                            disabledContainerColor = colors.buttonContainer,
                            disabledContentColor = colors.textSecondary
                        ),
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp),
                        modifier = Modifier.testTag("supabase_delete_verify_button")
                    ) {
                        if (isVerifyingDeletePassword) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(15.dp),
                                strokeWidth = 2.dp,
                                color = Color.White
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Verifying...", fontWeight = FontWeight.SemiBold)
                        } else {
                            Text("Verify", fontWeight = FontWeight.SemiBold)
                        }
                    }
                } else {
                    Button(
                        onClick = {
                            val verifiedPwd = deletePasswordInput
                            val mode = currentDeleteMode
                            activeDeleteMode = null
                            deletePasswordInput = ""
                            if (mode == DestructiveActionMode.ACCOUNT) {
                                onDeleteSupabaseAccount(verifiedPwd)
                            } else {
                                onDeleteAllSupabaseCloudData(verifiedPwd)
                            }
                        },
                        enabled = deleteCountdownSeconds == 0 && !isActionInFlight,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.danger,
                            contentColor = Color.White,
                            disabledContainerColor = colors.danger.copy(alpha = 0.28f),
                            disabledContentColor = Color.White.copy(alpha = 0.72f)
                        ),
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp),
                        modifier = Modifier.testTag("supabase_delete_confirm_button")
                    ) {
                        Text(
                            text = when {
                                deleteCountdownSeconds > 0 && isAccountDelete -> "Delete My Data (${deleteCountdownSeconds}s)"
                                deleteCountdownSeconds > 0 -> "Delete All (${deleteCountdownSeconds}s)"
                                isAccountDelete -> "Delete My Data"
                                else -> "Confirm Delete"
                            },
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        if (!isVerifyingDeletePassword) {
                            activeDeleteMode = null
                            deletePasswordInput = ""
                            deletePasswordError = null
                        }
                    },
                    shape = CircleShape,
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                    modifier = Modifier.testTag("supabase_delete_cancel_button")
                ) {
                    Text("Cancel", color = colors.textSecondary, fontWeight = FontWeight.Medium)
                }
            }
        )
    }

    // =========================================================================
    // DIALOG 6: PROFILE PHOTO URL & ADJUST PHOTO
    // =========================================================================
    if (showAvatarUrlDialog) {
        val trimmedDraft = avatarUrlDraft.trim()
        val sanitizedPreviewUrl = remember(trimmedDraft) {
            SupabaseSyncService.sanitizeAvatarUrl(trimmedDraft).orEmpty()
        }
        val isUrlInvalid = trimmedDraft.isNotEmpty() && sanitizedPreviewUrl.isEmpty()
        val avatarInitial = supabaseSyncState.username.trim().take(1).uppercase()
            .ifBlank { supabaseSyncState.email.trim().take(1).uppercase() }
            .ifBlank { "?" }

        fun verifyAndProceedToAdjust(targetUrl: String) {
            val validUrl = SupabaseSyncService.sanitizeAvatarUrl(targetUrl)
            if (validUrl == null) {
                avatarLoadError = "URL must start with https:// or http:// (local files and base64 are disabled)."
                return
            }
            isValidatingAvatarUrl = true
            avatarLoadError = null
            coroutineScope.launch {
                val request = ImageRequest.Builder(context)
                    .data(validUrl)
                    .size(512, 512)
                    .allowHardware(false)
                    .build()
                val result = try {
                    context.imageLoader.execute(request)
                } catch (_: Exception) {
                    null
                }
                isValidatingAvatarUrl = false
                if (result is SuccessResult) {
                    if (!validUrl.equals(cleanSavedAvatarUrl, ignoreCase = true)) {
                        draftAvatarPosX = 50f
                        draftAvatarPosY = 50f
                        draftAvatarZoom = 1.0f
                    }
                    isAvatarAdjustMode = true
                } else {
                    avatarLoadError = "Could not load an image from this URL. Check the link and try again."
                }
            }
        }

        Dialog(
            onDismissRequest = {
                if (!isValidatingAvatarUrl) {
                    if (isAvatarAdjustMode) {
                        isAvatarAdjustMode = false
                    } else {
                        showAvatarUrlDialog = false
                    }
                }
            },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Surface(
                modifier = Modifier
                    .padding(horizontal = 24.dp)
                    .widthIn(max = 420.dp)
                    .fillMaxWidth(),
                shape = dialogShape,
                color = colors.cardContainer
            ) {
                AnimatedContent(
                    targetState = isAvatarAdjustMode,
                    transitionSpec = {
                        (fadeIn(tween(200, easing = LinearOutSlowInEasing)) togetherWith
                            fadeOut(tween(130, easing = FastOutLinearInEasing)))
                            .using(SizeTransform(clip = false) { _, _ -> SettingsMotion.ExpandSpringIntSize })
                    },
                    label = "profile_photo_dialog_step"
                ) { adjustMode ->
                    if (!adjustMode) {
                        val isRemoval = trimmedDraft.isEmpty() && supabaseSyncState.avatarUrl.isNotBlank()
                        val canProceed = !isUrlInvalid &&
                            (trimmedDraft.isNotEmpty() || isRemoval) &&
                            !isValidatingAvatarUrl &&
                            !supabaseSyncState.isUpdatingAvatar

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 22.dp, vertical = 20.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 42.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Profile Photo URL",
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = colors.textPrimary
                                )
                                if (sanitizedPreviewUrl.isNotEmpty() &&
                                    sanitizedPreviewUrl.equals(cleanSavedAvatarUrl, ignoreCase = true)
                                ) {
                                    IconButton(
                                        onClick = { verifyAndProceedToAdjust(sanitizedPreviewUrl) },
                                        enabled = !isValidatingAvatarUrl,
                                        modifier = Modifier.testTag("supabase_avatar_quick_adjust")
                                    ) {
                                        Icon(
                                            imageVector = appIcon(AppIconRole.BRUSH_ADJUST),
                                            contentDescription = "Adjust Photo Position & Zoom",
                                            tint = colors.textPrimary
                                        )
                                    }
                                }
                            }

                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(84.dp)
                                        .clip(CircleShape)
                                        .background(colors.buttonContainer)
                                        .border(1.dp, colors.divider, CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = avatarInitial,
                                        fontSize = 28.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = colors.textPrimary
                                    )
                                    if (sanitizedPreviewUrl.isNotEmpty()) {
                                        val previewReq = remember(sanitizedPreviewUrl, context) {
                                            ImageRequest.Builder(context)
                                                .data(sanitizedPreviewUrl)
                                                .size(512, 512)
                                                .crossfade(160)
                                                .build()
                                        }
                                        val previewPainter = rememberAsyncImagePainter(model = previewReq)
                                        if (previewPainter.state !is AsyncImagePainter.State.Error) {
                                            val z = draftAvatarZoom.coerceIn(1f, 3f)
                                            val bx = (draftAvatarPosX.coerceIn(0f, 100f) - 50f) / 50f
                                            val by = (draftAvatarPosY.coerceIn(0f, 100f) - 50f) / 50f
                                            Image(
                                                painter = previewPainter,
                                                contentDescription = "Profile photo preview",
                                                contentScale = ContentScale.Crop,
                                                alignment = BiasAlignment(bx, by),
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .then(
                                                        if (z > 1.02f) {
                                                            Modifier.graphicsLayer {
                                                                val maxX = size.width * (z - 1f) / 2f
                                                                val maxY = size.height * (z - 1f) / 2f
                                                                scaleX = z
                                                                scaleY = z
                                                                translationX = -bx * maxX
                                                                translationY = -by * maxY
                                                            }
                                                        } else Modifier
                                                    )
                                            )
                                        }
                                    }
                                }

                                Text(
                                    text = "Paste an external image link (https://...). Full image file uploads are not supported — URL only.",
                                    fontSize = 12.sp,
                                    lineHeight = 17.sp,
                                    color = colors.textSecondary,
                                    textAlign = TextAlign.Center
                                )

                                OutlinedTextField(
                                    value = avatarUrlDraft,
                                    onValueChange = {
                                        avatarUrlDraft = it
                                        if (avatarLoadError != null) avatarLoadError = null
                                    },
                                    placeholder = {
                                        Text("https://example.com/avatar.jpg", fontSize = 13.5.sp, color = colors.textSecondary)
                                    },
                                    singleLine = true,
                                    isError = isUrlInvalid || avatarLoadError != null,
                                    leadingIcon = {
                                        Icon(
                                            imageVector = appIcon(AppIconRole.URL_LINK),
                                            contentDescription = null,
                                            tint = if (isUrlInvalid || avatarLoadError != null) {
                                                colors.danger
                                            } else {
                                                colors.textSecondary
                                            },
                                            modifier = Modifier.size(18.dp)
                                        )
                                    },
                                    trailingIcon = {
                                        if (avatarUrlDraft.isNotEmpty() && !isValidatingAvatarUrl) {
                                            IconButton(
                                                onClick = {
                                                    avatarUrlDraft = ""
                                                    avatarLoadError = null
                                                },
                                                modifier = Modifier.testTag("supabase_avatar_url_clear")
                                            ) {
                                                Icon(
                                                    imageVector = appIcon(AppIconRole.CANCEL_CLOSE),
                                                    contentDescription = "Clear URL",
                                                    tint = colors.textSecondary,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        }
                                    },
                                    keyboardOptions = KeyboardOptions(
                                        keyboardType = KeyboardType.Uri,
                                        imeAction = ImeAction.Done
                                    ),
                                    keyboardActions = KeyboardActions(
                                        onDone = {
                                            focusManager.clearFocus()
                                            if (trimmedDraft.isEmpty() && supabaseSyncState.avatarUrl.isNotBlank()) {
                                                showAvatarUrlDialog = false
                                                onUpdateSupabaseAvatarProfile("", 50f, 50f, 1.0f)
                                            } else if (!isUrlInvalid && trimmedDraft.isNotEmpty() && !isValidatingAvatarUrl) {
                                                verifyAndProceedToAdjust(trimmedDraft)
                                            }
                                        }
                                    ),
                                    colors = monochromeInputColors,
                                    shape = fieldShape,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("supabase_avatar_url_input")
                                )

                                if (isUrlInvalid) {
                                    Text(
                                        text = "URL must start with https:// or http:// (local files and base64 are disabled).",
                                        fontSize = 11.5.sp,
                                        color = colors.danger,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                } else if (!avatarLoadError.isNullOrBlank()) {
                                    Text(
                                        text = avatarLoadError.orEmpty(),
                                        fontSize = 11.5.sp,
                                        color = colors.danger,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                } else if (supabaseSyncState.avatarUrl.isNotBlank() && trimmedDraft.isNotEmpty()) {
                                    TextButton(
                                        onClick = {
                                            showAvatarUrlDialog = false
                                            onUpdateSupabaseAvatarProfile("", 50f, 50f, 1.0f)
                                        },
                                        enabled = !isValidatingAvatarUrl,
                                        modifier = Modifier.testTag("supabase_avatar_url_remove")
                                    ) {
                                        Text(
                                            text = "Remove current photo URL",
                                            fontSize = 12.5.sp,
                                            color = colors.danger,
                                            fontWeight = FontWeight.Medium
                                        )
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                TextButton(
                                    onClick = {
                                        if (!isValidatingAvatarUrl) {
                                            showAvatarUrlDialog = false
                                        }
                                    },
                                    shape = CircleShape,
                                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                                    modifier = Modifier.testTag("supabase_avatar_url_cancel")
                                ) {
                                    Text(
                                        text = "Cancel",
                                        color = colors.textSecondary,
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Button(
                                    onClick = {
                                        focusManager.clearFocus()
                                        if (isRemoval) {
                                            showAvatarUrlDialog = false
                                            onUpdateSupabaseAvatarProfile("", 50f, 50f, 1.0f)
                                        } else {
                                            verifyAndProceedToAdjust(trimmedDraft)
                                        }
                                    },
                                    enabled = canProceed,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = if (isRemoval) colors.danger else colors.primaryButtonBg,
                                        contentColor = if (isRemoval) Color.White else colors.primaryButtonText,
                                        disabledContainerColor = colors.buttonContainer,
                                        disabledContentColor = colors.textSecondary
                                    ),
                                    shape = CircleShape,
                                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp),
                                    modifier = Modifier.testTag("supabase_avatar_url_save")
                                ) {
                                    if (isValidatingAvatarUrl) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(15.dp),
                                            strokeWidth = 2.dp,
                                            color = colors.primaryButtonText
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text("Loading...", fontWeight = FontWeight.SemiBold)
                                    } else {
                                        Text(
                                            text = if (isRemoval) "Remove" else "Next",
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                        // Adjust Photo Step (Pan X/Y & Zoom)
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 520.dp)
                                .verticalScroll(rememberScrollState())
                                .padding(horizontal = 22.dp, vertical = 20.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 42.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .size(40.dp)
                                            .clip(CircleShape)
                                            .background(colors.buttonContainer)
                                            .testTag("supabase_avatar_adjust_back")
                                            .clickable { isAvatarAdjustMode = false }
                                    ) {
                                        Icon(
                                            imageVector = appIcon(AppIconRole.BACK),
                                            contentDescription = "Back",
                                            tint = colors.textPrimary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    Spacer(Modifier.width(12.dp))
                                    Text(
                                        text = "Adjust Photo",
                                        color = colors.textPrimary,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 18.sp
                                    )
                                }
                                val isModified = draftAvatarPosX != 50f || draftAvatarPosY != 50f || draftAvatarZoom != 1.0f
                                IconButton(
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        avatarResetRotationTarget -= 360f
                                        draftAvatarPosX = 50f
                                        draftAvatarPosY = 50f
                                        draftAvatarZoom = 1.0f
                                    },
                                    modifier = Modifier.testTag("supabase_avatar_adjust_reset")
                                ) {
                                    Icon(
                                        imageVector = appIcon(AppIconRole.RESET),
                                        contentDescription = "Reset",
                                        tint = if (isModified) colors.textPrimary else colors.textSecondary,
                                        modifier = Modifier
                                            .size(20.dp)
                                            .graphicsLayer { rotationZ = avatarResetRotation }
                                    )
                                }
                            }

                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(16.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(156.dp)
                                        .clip(CircleShape)
                                        .background(colors.fieldContainer)
                                        .border(2.dp, colors.textPrimary.copy(alpha = 0.7f), CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    val adjustUrl = sanitizedPreviewUrl.ifBlank { cleanSavedAvatarUrl }
                                    if (adjustUrl.isNotBlank()) {
                                        val z = draftAvatarZoom.coerceIn(1f, 3f)
                                        val biasX = (draftAvatarPosX.coerceIn(0f, 100f) - 50f) / 50f
                                        val biasY = (draftAvatarPosY.coerceIn(0f, 100f) - 50f) / 50f
                                        val adjustReq = remember(adjustUrl, context) {
                                            ImageRequest.Builder(context)
                                                .data(adjustUrl)
                                                .size(512, 512)
                                                .crossfade(160)
                                                .build()
                                        }
                                        val adjustPainter = rememberAsyncImagePainter(model = adjustReq)
                                        Image(
                                            painter = adjustPainter,
                                            contentDescription = "Adjust profile photo preview",
                                            contentScale = ContentScale.Crop,
                                            alignment = BiasAlignment(biasX, biasY),
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .then(
                                                    if (z > 1.02f) {
                                                        Modifier.graphicsLayer {
                                                            val maxX = size.width * (z - 1f) / 2f
                                                            val maxY = size.height * (z - 1f) / 2f
                                                            scaleX = z
                                                            scaleY = z
                                                            translationX = -biasX * maxX
                                                            translationY = -biasY * maxY
                                                        }
                                                    } else Modifier
                                                )
                                        )
                                    } else {
                                        Text(
                                            text = avatarInitial,
                                            fontSize = 42.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = colors.textPrimary
                                        )
                                    }
                                }

                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(
                                            text = "X",
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = colors.textSecondary,
                                            modifier = Modifier.width(16.dp)
                                        )
                                        SleekSlimSlider(
                                            value = draftAvatarPosX,
                                            onValueChange = { draftAvatarPosX = it },
                                            valueRange = 0f..100f,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Text(
                                            text = "${draftAvatarPosX.toInt()}%",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = colors.textPrimary,
                                            textAlign = TextAlign.End,
                                            modifier = Modifier.width(38.dp)
                                        )
                                    }

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(
                                            text = "Y",
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = colors.textSecondary,
                                            modifier = Modifier.width(16.dp)
                                        )
                                        SleekSlimSlider(
                                            value = draftAvatarPosY,
                                            onValueChange = { draftAvatarPosY = it },
                                            valueRange = 0f..100f,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Text(
                                            text = "${draftAvatarPosY.toInt()}%",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = colors.textPrimary,
                                            textAlign = TextAlign.End,
                                            modifier = Modifier.width(38.dp)
                                        )
                                    }

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(
                                            text = "Z",
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = colors.textSecondary,
                                            modifier = Modifier.width(16.dp)
                                        )
                                        SleekSlimSlider(
                                            value = draftAvatarZoom,
                                            onValueChange = { draftAvatarZoom = it },
                                            valueRange = 1.0f..3.0f,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Text(
                                            text = String.format(Locale.US, "%.1fx", draftAvatarZoom),
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = colors.textPrimary,
                                            textAlign = TextAlign.End,
                                            modifier = Modifier.width(38.dp)
                                        )
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                TextButton(
                                    onClick = {
                                        if (!isValidatingAvatarUrl) {
                                            isAvatarAdjustMode = false
                                        }
                                    },
                                    shape = CircleShape,
                                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                                    modifier = Modifier.testTag("supabase_avatar_url_cancel")
                                ) {
                                    Text(
                                        text = "Back",
                                        color = colors.textSecondary,
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Button(
                                    onClick = {
                                        focusManager.clearFocus()
                                        showAvatarUrlDialog = false
                                        val finalUrl = sanitizedPreviewUrl.ifBlank { trimmedDraft }
                                        onUpdateSupabaseAvatarProfile(
                                            finalUrl,
                                            draftAvatarPosX,
                                            draftAvatarPosY,
                                            draftAvatarZoom
                                        )
                                    },
                                    enabled = !supabaseSyncState.isUpdatingAvatar,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = colors.primaryButtonBg,
                                        contentColor = colors.primaryButtonText
                                    ),
                                    shape = CircleShape,
                                    contentPadding = PaddingValues(horizontal = 22.dp, vertical = 10.dp),
                                    modifier = Modifier.testTag("supabase_avatar_adjust_save")
                                ) {
                                    Text(text = "Save", fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // =========================================================================
    // MAIN ACCOUNT & LOCAL BACKUP CONTENT
    // =========================================================================
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(SettingsTokens.GroupSpacing)
    ) {
        // ---------------------------------------------------------------------
        // SECTION 1: ACCOUNT & CLOUD VAULT
        // ---------------------------------------------------------------------
        Column {
            SettingsSectionHeader(text = "Account")

            GroupedCard {
                if (supabaseSyncState.isAuthenticated) {
                    val isBusy = supabaseSyncState.isSyncing ||
                        supabaseSyncState.isRestoring ||
                        supabaseSyncState.isDeletingCloudData ||
                        supabaseSyncState.isDeletingAccount
                    val displayUsername = supabaseSyncState.username.trim().ifBlank { "Account" }
                    val avatarInitial = displayUsername.take(1).uppercase().ifBlank { "?" }
                    val cleanAvatarUrl = supabaseSyncState.avatarUrl.trim()
                    val cloudBytes = supabaseSyncState.uploadedCompressedBytes
                    val cloudSizeLabel = if (cloudBytes > 0) {
                        CloudBackupCodec.formatByteSize(cloudBytes)
                    } else {
                        "0 B"
                    }
                    val lastSyncLabel = if (supabaseSyncState.lastSyncAt > 0L) {
                        SimpleDateFormat("MMM d, HH:mm", Locale.US)
                            .format(Date(supabaseSyncState.lastSyncAt))
                    } else {
                        "Never"
                    }

                    fun openAvatarDialog() {
                        avatarUrlDraft = cleanAvatarUrl
                        draftAvatarPosX = supabaseSyncState.avatarPosX
                        draftAvatarPosY = supabaseSyncState.avatarPosY
                        draftAvatarZoom = supabaseSyncState.avatarZoom
                        isAvatarAdjustMode = false
                        isValidatingAvatarUrl = false
                        avatarLoadError = null
                        showAvatarUrlDialog = true
                    }

                    // Flat Monochrome Profile Header
                    Box(modifier = Modifier.fillMaxWidth()) {
                        IconButton(
                            onClick = { openAvatarDialog() },
                            enabled = !isBusy && !supabaseSyncState.isUpdatingAvatar,
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(top = 8.dp, end = 8.dp)
                                .testTag("supabase_avatar_edit_button")
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(colors.buttonContainer),
                                contentAlignment = Alignment.Center
                            ) {
                                if (supabaseSyncState.isUpdatingAvatar) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 1.8.dp,
                                        color = colors.textPrimary
                                    )
                                } else {
                                    Icon(
                                        imageVector = appIcon(AppIconRole.EDIT),
                                        contentDescription = "Edit profile photo URL",
                                        tint = colors.textPrimary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 20.dp, end = 20.dp, top = 24.dp, bottom = 18.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(88.dp)
                                    .clip(CircleShape)
                                    .background(colors.buttonContainer)
                                    .border(1.dp, colors.divider, CircleShape)
                                    .clickable(enabled = !isBusy && !supabaseSyncState.isUpdatingAvatar) {
                                        openAvatarDialog()
                                    }
                                    .testTag("supabase_avatar_circle"),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = avatarInitial,
                                    fontSize = 30.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = colors.textPrimary
                                )

                                if (cleanAvatarUrl.isNotEmpty()) {
                                    val avatarRequest = remember(cleanAvatarUrl, context) {
                                        ImageRequest.Builder(context)
                                            .data(cleanAvatarUrl)
                                            .size(384, 384)
                                            .crossfade(180)
                                            .build()
                                    }
                                    val avatarPainter = rememberAsyncImagePainter(model = avatarRequest)
                                    if (avatarPainter.state !is AsyncImagePainter.State.Error) {
                                        val z = supabaseSyncState.avatarZoom.coerceIn(1f, 3f)
                                        val bx = (supabaseSyncState.avatarPosX.coerceIn(0f, 100f) - 50f) / 50f
                                        val by = (supabaseSyncState.avatarPosY.coerceIn(0f, 100f) - 50f) / 50f
                                        Image(
                                            painter = avatarPainter,
                                            contentDescription = "Profile avatar",
                                            contentScale = ContentScale.Crop,
                                            alignment = BiasAlignment(bx, by),
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .then(
                                                    if (z > 1.02f) {
                                                        Modifier.graphicsLayer {
                                                            val maxX = size.width * (z - 1f) / 2f
                                                            val maxY = size.height * (z - 1f) / 2f
                                                            scaleX = z
                                                            scaleY = z
                                                            translationX = -bx * maxX
                                                            translationY = -by * maxY
                                                        }
                                                    } else Modifier
                                                )
                                        )
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(12.dp))

                            Text(
                                text = displayUsername,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                                color = colors.textPrimary,
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.testTag("supabase_profile_username")
                            )
                        }
                    }

                    // Cloud Data & Last Sync Strip + Dual Monochrome Pill Actions
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 20.dp, end = 20.dp, bottom = 18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(colors.fieldContainer)
                                .padding(vertical = 12.dp, horizontal = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("supabase_cloud_size_card"),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Text(
                                    text = "Cloud Data",
                                    fontSize = 12.sp,
                                    color = colors.textSecondary,
                                    maxLines = 1
                                )
                                Text(
                                    text = if (supabaseSyncState.cloudItemsCount > 0) {
                                        "$cloudSizeLabel • ${supabaseSyncState.cloudItemsCount}"
                                    } else {
                                        cloudSizeLabel
                                    },
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colors.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            Box(
                                modifier = Modifier
                                    .width(0.8.dp)
                                    .height(28.dp)
                                    .background(colors.divider)
                            )

                            Column(
                                modifier = Modifier.weight(1f),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Text(
                                    text = "Last Sync",
                                    fontSize = 12.sp,
                                    color = colors.textSecondary,
                                    maxLines = 1
                                )
                                Text(
                                    text = lastSyncLabel,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colors.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        SettingsExpandableVisibility(
                            visible = supabaseSyncState.isSyncBlockedByProtection,
                            label = "protection_paused_banner"
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(fieldShape)
                                    .background(colors.fieldContainer)
                                    .padding(14.dp)
                                    .testTag("supabase_protection_paused_banner"),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = appIcon(AppIconRole.WARNING),
                                        contentDescription = null,
                                        tint = colors.textPrimary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = supabaseSyncState.protectionBannerMessage
                                            ?: "Auto Sync paused to protect your cloud backup until verified.",
                                        fontSize = 12.5.sp,
                                        lineHeight = 17.sp,
                                        color = colors.textPrimary,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                Button(
                                    onClick = onRetryCloudVerification,
                                    enabled = !isBusy,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = colors.primaryButtonBg,
                                        contentColor = colors.primaryButtonText
                                    ),
                                    shape = CircleShape,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(44.dp)
                                        .testTag("supabase_retry_verification_button")
                                ) {
                                    Text(
                                        text = "Verify & Restore Cloud",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }

                        if (!supabaseSyncState.isSyncBlockedByProtection && supabaseSyncState.isCloudHydrated) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = appIcon(AppIconRole.VERIFIED),
                                    contentDescription = null,
                                    tint = colors.textSecondary,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = "Anti-Wipe Protection active • Auto snapshots enabled",
                                    fontSize = 12.sp,
                                    color = colors.textSecondary
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Button(
                                onClick = onSupabaseSyncNow,
                                enabled = !isBusy,
                                shape = CircleShape,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = colors.primaryButtonBg,
                                    contentColor = colors.primaryButtonText,
                                    disabledContainerColor = colors.buttonContainer,
                                    disabledContentColor = colors.textSecondary
                                ),
                                contentPadding = PaddingValues(horizontal = 12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("supabase_upload_backup_button")
                            ) {
                                if (supabaseSyncState.isSyncing) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp,
                                        color = colors.primaryButtonText
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Syncing", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                } else {
                                    Icon(
                                        imageVector = appIcon(AppIconRole.CLOUD_UPLOAD),
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Upload", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }

                            Button(
                                onClick = onSupabaseRestoreNow,
                                enabled = !isBusy,
                                shape = CircleShape,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = colors.buttonContainer,
                                    contentColor = colors.textPrimary,
                                    disabledContainerColor = colors.buttonContainer.copy(alpha = 0.5f),
                                    disabledContentColor = colors.textSecondary
                                ),
                                contentPadding = PaddingValues(horizontal = 12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("supabase_restore_backup_button")
                            ) {
                                if (supabaseSyncState.isRestoring) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp,
                                        color = colors.textPrimary
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Restoring", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                } else {
                                    Icon(
                                        imageVector = appIcon(AppIconRole.CLOUD_DOWNLOAD),
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Restore", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }

                        SettingsExpandableVisibility(
                            visible = !supabaseSyncState.statusMessage.isNullOrBlank(),
                            label = "signed_in_status_banner"
                        ) {
                            val isErr = supabaseSyncState.isError
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(fieldShape)
                                    .background(colors.fieldContainer)
                                    .padding(horizontal = 12.dp, vertical = 10.dp)
                            ) {
                                Icon(
                                    imageVector = appIcon(
                                        if (isErr) AppIconRole.ERROR else AppIconRole.CHECK_CIRCLE
                                    ),
                                    contentDescription = null,
                                    tint = if (isErr) colors.danger else colors.textPrimary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = supabaseSyncState.statusMessage.orEmpty(),
                                    fontSize = 12.5.sp,
                                    lineHeight = 17.sp,
                                    color = if (isErr) colors.danger else colors.textPrimary
                                )
                            }
                        }
                    }

                    SettingsDivider()

                    SettingsRow(
                        title = "Auto Sync",
                        subtitle = if (supabaseSyncState.isSyncing && supabaseSyncState.autoSyncEnabled) {
                            "Syncing in the background..."
                        } else {
                            "Sync changes automatically"
                        },
                        iconRole = AppIconRole.CLOUD_SYNC,
                        trailing = {
                            Switch(
                                checked = supabaseSyncState.autoSyncEnabled,
                                onCheckedChange = onToggleSupabaseAutoSync,
                                colors = museSwitchColors(),
                                modifier = Modifier.testTag("supabase_auto_sync_switch")
                            )
                        },
                        onClick = { onToggleSupabaseAutoSync(!supabaseSyncState.autoSyncEnabled) }
                    )

                    SettingsDivider()

                    SettingsRow(
                        title = "Restore History",
                        subtitle = "${supabaseSyncState.availableSnapshots.size} saved restore points",
                        iconRole = AppIconRole.HISTORY,
                        trailing = { SettingsNavigationChevron() },
                        onClick = if (!isBusy) {
                            { showSnapshotsDialog = true }
                        } else null,
                        modifier = Modifier.testTag("supabase_snapshots_button")
                    )

                    SettingsDivider()

                    SettingsRow(
                        title = if (supabaseSyncState.isDeletingCloudData) {
                            "Deleting Cloud Data..."
                        } else {
                            "Delete Uploaded Cloud Data"
                        },
                        subtitle = "Erase cloud backups (local stays safe)",
                        iconRole = AppIconRole.DELETE,
                        danger = true,
                        onClick = if (!isBusy) {
                            {
                                deleteDialogStep = 1
                                deletePasswordInput = ""
                                showDeletePassword = false
                                isVerifyingDeletePassword = false
                                deletePasswordError = null
                                deleteCountdownSeconds = 5
                                activeDeleteMode = DestructiveActionMode.CLOUD_DATA
                            }
                        } else null,
                        modifier = Modifier.testTag("supabase_delete_cloud_data_button")
                    )

                    SettingsDivider()

                    SettingsRow(
                        title = if (supabaseSyncState.isDeletingAccount) {
                            "Deleting My Data..."
                        } else {
                            "Delete My Data"
                        },
                        subtitle = "Permanently remove account & cloud data",
                        iconRole = AppIconRole.WARNING,
                        danger = true,
                        onClick = if (!isBusy) {
                            {
                                deleteDialogStep = 1
                                deletePasswordInput = ""
                                showDeletePassword = false
                                isVerifyingDeletePassword = false
                                deletePasswordError = null
                                deleteCountdownSeconds = 5
                                activeDeleteMode = DestructiveActionMode.ACCOUNT
                            }
                        } else null,
                        modifier = Modifier.testTag("supabase_delete_account_button")
                    )

                    SettingsDivider()

                    SettingsRow(
                        title = "Sign Out",
                        iconRole = AppIconRole.EXTERNAL_PLAYER,
                        danger = true,
                        onClick = if (!isBusy) {
                            { showSignOutConfirmDialog = true }
                        } else null,
                        modifier = Modifier.testTag("supabase_signout_button")
                    )
                } else {
                    // =========================================================
                    // FLAT MONOCHROME SIGN IN / SIGN UP CARD (ZERO COLORS, ZERO GLOW)
                    // =========================================================
                    val cleanSignUpUsername = SupabaseSyncService.sanitizeUsername(signupUsernameInput)
                    val isSignUpUsernameValid = cleanSignUpUsername != null && isUsernameAvailable != false
                    val canSubmitAuth = if (isSignUpMode) {
                        !supabaseSyncState.isLoadingAuth &&
                            isSignUpUsernameValid &&
                            !isCheckingUsernameAvailability &&
                            emailInput.isNotBlank() &&
                            passwordInput.isNotBlank()
                    } else {
                        !supabaseSyncState.isLoadingAuth &&
                            identifierInput.isNotBlank() &&
                            passwordInput.isNotBlank()
                    }
                    val isConfirmCardVisible = supabaseSyncState.awaitingEmailConfirmation || showManualVerifyBox

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        // Flat Monochrome Segmented Mode Switcher (Sign In | Sign Up)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(colors.fieldContainer)
                                .padding(4.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(42.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (!isSignUpMode) colors.buttonContainer else Color.Transparent)
                                    .clickable(role = Role.Tab) {
                                        if (isSignUpMode) {
                                            isSignUpMode = false
                                            onClearSupabaseStatus()
                                        }
                                    }
                                    .testTag("supabase_tab_signin"),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "Sign In",
                                    fontSize = 14.sp,
                                    fontWeight = if (!isSignUpMode) FontWeight.SemiBold else FontWeight.Medium,
                                    color = if (!isSignUpMode) colors.textPrimary else colors.textSecondary
                                )
                            }

                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(42.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (isSignUpMode) colors.buttonContainer else Color.Transparent)
                                    .clickable(role = Role.Tab) {
                                        if (!isSignUpMode) {
                                            isSignUpMode = true
                                            onClearSupabaseStatus()
                                        }
                                    }
                                    .testTag("supabase_tab_signup"),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "Sign Up",
                                    fontSize = 14.sp,
                                    fontWeight = if (isSignUpMode) FontWeight.SemiBold else FontWeight.Medium,
                                    color = if (isSignUpMode) colors.textPrimary else colors.textSecondary
                                )
                            }
                        }

                        // Clean Monochrome Header Copy
                        AnimatedContent(
                            targetState = isSignUpMode,
                            transitionSpec = {
                                fadeIn(tween(180, easing = LinearOutSlowInEasing)) togetherWith
                                    fadeOut(tween(120, easing = FastOutLinearInEasing))
                            },
                            label = "auth_header_copy"
                        ) { signUp ->
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = if (signUp) "Create Account" else "Sign In",
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = colors.textPrimary
                                )
                                Text(
                                    text = if (signUp) {
                                        "Choose a unique username to back up your library."
                                    } else {
                                        "Sign in with your username or email."
                                    },
                                    fontSize = 13.sp,
                                    color = colors.textSecondary
                                )
                            }
                        }

                        // Auth Inputs (Flat Monochrome)
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            SettingsExpandableVisibility(
                                visible = isSignUpMode,
                                label = "signup_username_field"
                            ) {
                                val trimmedU = signupUsernameInput.trim()
                                val hasFormatIssue = trimmedU.isNotEmpty() && cleanSignUpUsername == null
                                val isTaken = isUsernameAvailable == false
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    OutlinedTextField(
                                        value = signupUsernameInput,
                                        onValueChange = { signupUsernameInput = it.replace(" ", "") },
                                        placeholder = {
                                            Text("Username", fontSize = 14.sp, color = colors.textSecondary)
                                        },
                                        singleLine = true,
                                        isError = hasFormatIssue || isTaken,
                                        leadingIcon = {
                                            Icon(
                                                imageVector = appIcon(AppIconRole.ACTOR),
                                                contentDescription = null,
                                                tint = if (hasFormatIssue || isTaken) colors.danger else colors.textSecondary,
                                                modifier = Modifier.size(19.dp)
                                            )
                                        },
                                        trailingIcon = {
                                            when {
                                                isCheckingUsernameAvailability -> {
                                                    CircularProgressIndicator(
                                                        modifier = Modifier.size(16.dp),
                                                        strokeWidth = 2.dp,
                                                        color = colors.textSecondary
                                                    )
                                                }
                                                isUsernameAvailable == true -> {
                                                    Icon(
                                                        imageVector = appIcon(AppIconRole.CHECK_CIRCLE),
                                                        contentDescription = "Username available",
                                                        tint = colors.textPrimary,
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                }
                                                isTaken || hasFormatIssue -> {
                                                    Icon(
                                                        imageVector = appIcon(AppIconRole.ERROR),
                                                        contentDescription = "Username unavailable",
                                                        tint = colors.danger,
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                }
                                            }
                                        },
                                        keyboardOptions = KeyboardOptions(
                                            keyboardType = KeyboardType.Ascii,
                                            imeAction = ImeAction.Next
                                        ),
                                        colors = monochromeInputColors,
                                        shape = fieldShape,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("supabase_username_input")
                                    )

                                    if (trimmedU.isNotEmpty()) {
                                        val hintText = when {
                                            hasFormatIssue -> "3-24 chars: letters, numbers, '.', '_', '-' (no @)"
                                            isCheckingUsernameAvailability -> "Checking availability..."
                                            isUsernameAvailable == true -> "Username is available"
                                            isTaken -> "Username is already taken"
                                            else -> null
                                        }
                                        if (hintText != null) {
                                            Text(
                                                text = hintText,
                                                fontSize = 12.sp,
                                                color = when {
                                                    hasFormatIssue || isTaken -> colors.danger
                                                    isUsernameAvailable == true -> colors.textPrimary
                                                    else -> colors.textSecondary
                                                },
                                                modifier = Modifier.padding(horizontal = 4.dp)
                                            )
                                        }
                                    }
                                }
                            }

                            if (isSignUpMode) {
                                OutlinedTextField(
                                    value = emailInput,
                                    onValueChange = { emailInput = it },
                                    placeholder = {
                                        Text("Email address", fontSize = 14.sp, color = colors.textSecondary)
                                    },
                                    singleLine = true,
                                    leadingIcon = {
                                        Icon(
                                            imageVector = appIcon(AppIconRole.URL_LINK),
                                            contentDescription = null,
                                            tint = colors.textSecondary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    },
                                    keyboardOptions = KeyboardOptions(
                                        keyboardType = KeyboardType.Email,
                                        imeAction = ImeAction.Next
                                    ),
                                    colors = monochromeInputColors,
                                    shape = fieldShape,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("supabase_email_input")
                                )
                            } else {
                                OutlinedTextField(
                                    value = identifierInput,
                                    onValueChange = { identifierInput = it },
                                    placeholder = {
                                        Text("Username or email", fontSize = 14.sp, color = colors.textSecondary)
                                    },
                                    singleLine = true,
                                    leadingIcon = {
                                        Icon(
                                            imageVector = appIcon(AppIconRole.ACTOR),
                                            contentDescription = null,
                                            tint = colors.textSecondary,
                                            modifier = Modifier.size(19.dp)
                                        )
                                    },
                                    keyboardOptions = KeyboardOptions(
                                        keyboardType = KeyboardType.Email,
                                        imeAction = ImeAction.Next
                                    ),
                                    colors = monochromeInputColors,
                                    shape = fieldShape,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .autofill(
                                            autofillTypes = listOf(
                                                AutofillType.Username,
                                                AutofillType.EmailAddress
                                            ),
                                            value = identifierInput,
                                            onFill = { identifierInput = it }
                                        )
                                        .testTag("supabase_email_input")
                                )
                            }

                            key(isSignUpMode) {
                                OutlinedTextField(
                                    value = passwordInput,
                                    onValueChange = { passwordInput = it },
                                    placeholder = {
                                        Text(
                                            if (isSignUpMode) "Password (at least 6 characters)" else "Password",
                                            fontSize = 14.sp,
                                            color = colors.textSecondary
                                        )
                                    },
                                    singleLine = true,
                                    leadingIcon = {
                                        Icon(
                                            imageVector = appIcon(AppIconRole.KEY),
                                            contentDescription = null,
                                            tint = colors.textSecondary,
                                            modifier = Modifier.size(19.dp)
                                        )
                                    },
                                    visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                                    keyboardOptions = KeyboardOptions(
                                        keyboardType = KeyboardType.Password,
                                        imeAction = ImeAction.Done
                                    ),
                                    keyboardActions = KeyboardActions(
                                        onDone = {
                                            focusManager.clearFocus()
                                            if (canSubmitAuth) {
                                                if (isSignUpMode) {
                                                    pendingAutofillCommit = false
                                                    onSupabaseSignUp(signupUsernameInput, emailInput, passwordInput)
                                                } else {
                                                    pendingAutofillCommit = true
                                                    onSupabaseSignIn(identifierInput, passwordInput)
                                                }
                                            }
                                        }
                                    ),
                                    trailingIcon = {
                                        IconButton(
                                            onClick = { showPassword = !showPassword },
                                            modifier = Modifier.testTag("supabase_toggle_password_visibility")
                                        ) {
                                            Icon(
                                                imageVector = appIcon(
                                                    if (showPassword) AppIconRole.VISIBILITY_OFF else AppIconRole.VISIBILITY
                                                ),
                                                contentDescription = if (showPassword) "Hide password" else "Show password",
                                                tint = colors.textSecondary
                                            )
                                        }
                                    },
                                    colors = monochromeInputColors,
                                    shape = fieldShape,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .let { baseModifier ->
                                            if (!isSignUpMode) {
                                                baseModifier.autofill(
                                                    autofillTypes = listOf(AutofillType.Password),
                                                    value = passwordInput,
                                                    onFill = { passwordInput = it }
                                                )
                                            } else {
                                                baseModifier
                                            }
                                        }
                                        .testTag("supabase_password_input")
                                )
                            }

                            SettingsExpandableVisibility(
                                visible = isSignUpMode,
                                label = "signup_password_hint"
                            ) {
                                val meetsMinLen = passwordInput.length >= 6
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.padding(horizontal = 4.dp)
                                ) {
                                    Icon(
                                        imageVector = appIcon(AppIconRole.CHECK_CIRCLE),
                                        contentDescription = null,
                                        tint = if (meetsMinLen) colors.textPrimary else colors.textSecondary,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = "Minimum 6 characters",
                                        fontSize = 12.sp,
                                        color = if (meetsMinLen) colors.textPrimary else colors.textSecondary
                                    )
                                }
                            }
                        }

                        // Primary Monochrome Pill Submit Button
                        Button(
                            onClick = {
                                focusManager.clearFocus()
                                if (isSignUpMode) {
                                    pendingAutofillCommit = false
                                    onSupabaseSignUp(signupUsernameInput, emailInput, passwordInput)
                                } else {
                                    pendingAutofillCommit = true
                                    onSupabaseSignIn(identifierInput, passwordInput)
                                }
                            },
                            enabled = canSubmitAuth,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .testTag("supabase_auth_submit_button"),
                            shape = CircleShape,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = colors.primaryButtonBg,
                                contentColor = colors.primaryButtonText,
                                disabledContainerColor = colors.buttonContainer,
                                disabledContentColor = colors.textSecondary
                            )
                        ) {
                            if (supabaseSyncState.isLoadingAuth) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(17.dp),
                                    strokeWidth = 2.dp,
                                    color = colors.primaryButtonText
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = if (isSignUpMode) "Creating Account..." else "Signing In...",
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 14.5.sp
                                )
                            } else {
                                Text(
                                    text = if (isSignUpMode) "Create Account" else "Sign In",
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 14.5.sp
                                )
                            }
                        }

                        // Subtle Verification Link (Monochrome)
                        SettingsExpandableVisibility(
                            visible = !isConfirmCardVisible,
                            label = "show_verify_email_link"
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Have a verification code?",
                                    fontSize = 12.5.sp,
                                    color = colors.textSecondary
                                )
                                TextButton(
                                    onClick = { showManualVerifyBox = true },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                    modifier = Modifier.testTag("supabase_show_verify_box_button")
                                ) {
                                    Text(
                                        text = "Verify email",
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = colors.textPrimary
                                    )
                                }
                            }
                        }

                        // Email Confirmation & 6-Digit OTP Card (Flat Monochrome)
                        SettingsExpandableVisibility(
                            visible = isConfirmCardVisible,
                            label = "email_confirmation_box"
                        ) {
                            val targetEmail = if (isSignUpMode) {
                                emailInput.trim().ifBlank { supabaseSyncState.pendingConfirmationEmail }
                            } else {
                                val idTrimmed = identifierInput.trim()
                                if (idTrimmed.contains("@")) {
                                    idTrimmed
                                } else {
                                    supabaseSyncState.pendingConfirmationEmail.ifBlank { emailInput.trim() }
                                }
                            }
                            val canConfirmSignIn = !supabaseSyncState.isLoadingAuth &&
                                targetEmail.isNotBlank() &&
                                (passwordInput.isNotBlank() || supabaseSyncState.hasPendingConfirmationPassword)

                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(colors.fieldContainer)
                                    .padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "Email Confirmation",
                                        fontSize = 14.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = colors.textPrimary
                                    )
                                    IconButton(
                                        onClick = {
                                            showManualVerifyBox = false
                                            onSupabaseDismissConfirmation()
                                        },
                                        modifier = Modifier.size(36.dp)
                                    ) {
                                        Icon(
                                            imageVector = appIcon(AppIconRole.CANCEL_CLOSE),
                                            contentDescription = "Dismiss confirmation card",
                                            tint = colors.textSecondary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }

                                Text(
                                    text = if (targetEmail.isNotBlank()) {
                                        "Confirm your email ($targetEmail) via the link sent to your inbox, then tap below — or enter the 6-digit code."
                                    } else {
                                        "Enter your email above, click the confirmation link in your inbox, or enter your 6-digit code below."
                                    },
                                    fontSize = 12.5.sp,
                                    lineHeight = 17.sp,
                                    color = colors.textSecondary
                                )

                                if (passwordInput.isBlank() && !supabaseSyncState.hasPendingConfirmationPassword) {
                                    Text(
                                        text = "Enter your password above to use 'I Confirmed My Email'.",
                                        fontSize = 12.sp,
                                        color = colors.textPrimary
                                    )
                                }

                                Button(
                                    onClick = {
                                        focusManager.clearFocus()
                                        if (!isSignUpMode) {
                                            pendingAutofillCommit = true
                                        }
                                        onSupabaseSignIn(targetEmail, passwordInput)
                                    },
                                    enabled = canConfirmSignIn,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(46.dp)
                                        .testTag("supabase_confirmed_signin_button"),
                                    shape = CircleShape,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = colors.primaryButtonBg,
                                        contentColor = colors.primaryButtonText,
                                        disabledContainerColor = colors.buttonContainer,
                                        disabledContentColor = colors.textSecondary
                                    )
                                ) {
                                    Text(
                                        text = "I Confirmed My Email",
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 13.5.sp
                                    )
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedTextField(
                                        value = otpCodeInput,
                                        onValueChange = { otpCodeInput = it.filter { ch -> ch.isDigit() }.take(8) },
                                        placeholder = {
                                            Text("6-digit code", fontSize = 13.5.sp, color = colors.textSecondary)
                                        },
                                        singleLine = true,
                                        keyboardOptions = KeyboardOptions(
                                            keyboardType = KeyboardType.Number,
                                            imeAction = ImeAction.Done
                                        ),
                                        keyboardActions = KeyboardActions(
                                            onDone = {
                                                focusManager.clearFocus()
                                                if (!supabaseSyncState.isLoadingAuth &&
                                                    targetEmail.isNotBlank() &&
                                                    otpCodeInput.length >= 6
                                                ) {
                                                    onSupabaseVerifyOtp(targetEmail, otpCodeInput)
                                                }
                                            }
                                        ),
                                        colors = OutlinedTextFieldDefaults.colors(
                                            focusedContainerColor = colors.cardContainer,
                                            unfocusedContainerColor = colors.cardContainer,
                                            focusedBorderColor = colors.textPrimary.copy(alpha = 0.42f),
                                            unfocusedBorderColor = Color.Transparent,
                                            focusedTextColor = colors.textPrimary,
                                            unfocusedTextColor = colors.textPrimary,
                                            cursorColor = colors.textPrimary
                                        ),
                                        shape = fieldShape,
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("supabase_otp_input")
                                    )
                                    Button(
                                        onClick = {
                                            focusManager.clearFocus()
                                            onSupabaseVerifyOtp(targetEmail, otpCodeInput)
                                        },
                                        enabled = !supabaseSyncState.isLoadingAuth &&
                                            targetEmail.isNotBlank() &&
                                            otpCodeInput.length >= 6,
                                        modifier = Modifier
                                            .height(54.dp)
                                            .testTag("supabase_verify_otp_button"),
                                        shape = fieldShape,
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = colors.primaryButtonBg,
                                            contentColor = colors.primaryButtonText,
                                            disabledContainerColor = colors.buttonContainer,
                                            disabledContentColor = colors.textSecondary
                                        )
                                    ) {
                                        Text(
                                            text = "Verify",
                                            fontSize = 13.5.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }

                                Box(
                                    modifier = Modifier.fillMaxWidth(),
                                    contentAlignment = Alignment.Center
                                ) {
                                    TextButton(
                                        onClick = { onSupabaseResendConfirmation(targetEmail) },
                                        enabled = !supabaseSyncState.isLoadingAuth && targetEmail.isNotBlank(),
                                        modifier = Modifier.testTag("supabase_resend_confirmation_button")
                                    ) {
                                        Text(
                                            text = "Resend confirmation email",
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = colors.textPrimary
                                        )
                                    }
                                }
                            }
                        }

                        // Status Message Banner (Monochrome info, danger only on error)
                        val showStatusMsg = !supabaseSyncState.statusMessage.isNullOrBlank() &&
                            (!isConfirmCardVisible || supabaseSyncState.isError || supabaseSyncState.statusMessage.orEmpty().contains("resent", ignoreCase = true))

                        SettingsExpandableVisibility(
                            visible = showStatusMsg,
                            label = "auth_status_banner"
                        ) {
                            val isErr = supabaseSyncState.isError
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(fieldShape)
                                    .background(colors.fieldContainer)
                                    .padding(horizontal = 12.dp, vertical = 10.dp)
                            ) {
                                Icon(
                                    imageVector = appIcon(
                                        if (isErr) AppIconRole.ERROR else AppIconRole.CHECK_CIRCLE
                                    ),
                                    contentDescription = null,
                                    tint = if (isErr) colors.danger else colors.textPrimary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = supabaseSyncState.statusMessage.orEmpty(),
                                    fontSize = 12.5.sp,
                                    lineHeight = 17.sp,
                                    color = if (isErr) colors.danger else colors.textPrimary
                                )
                            }
                        }
                    }
                }
            }
        }

        // ---------------------------------------------------------------------
        // SECTION 2: LOCAL BACKUP (JSON EXPORT / IMPORT ONLY)
        // ---------------------------------------------------------------------
        Column {
            SettingsSectionHeader(text = "Local Backup")

            GroupedCard {
                Column(modifier = Modifier.fillMaxWidth()) {
                    SettingsRow(
                        title = "Export Backup File",
                        subtitle = "Save a compressed JSON file to your device",
                        iconRole = AppIconRole.FILE_DOWNLOAD,
                        trailing = {
                            if (isExporting) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = colors.textPrimary
                                )
                            } else {
                                SettingsNavigationChevron()
                            }
                        },
                        onClick = if (!isExporting && !isImporting) {
                            {
                                isExporting = true
                                coroutineScope.launch {
                                    try {
                                        val json = onExportJson()
                                        pendingExportData = json
                                        val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
                                        exportLauncher.launch("goony_backup_$timestamp.json")
                                    } catch (e: Exception) {
                                        isExporting = false
                                        exportStatusMessage = "Export failed: ${e.localizedMessage ?: "Unknown error"}"
                                        isExportError = true
                                    }
                                }
                            }
                        } else null,
                        modifier = Modifier.testTag("local_export_button")
                    )

                    SettingsExpandableVisibility(
                        visible = !exportStatusMessage.isNullOrBlank(),
                        label = "local_export_status"
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.padding(
                                start = SettingsTokens.RowHorizontalPadding,
                                end = SettingsTokens.RowHorizontalPadding,
                                bottom = 14.dp
                            )
                        ) {
                            Icon(
                                imageVector = appIcon(
                                    if (isExportError) AppIconRole.ERROR else AppIconRole.CHECK_CIRCLE
                                ),
                                contentDescription = null,
                                tint = if (isExportError) colors.danger else colors.textSecondary,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = exportStatusMessage.orEmpty(),
                                fontSize = 12.5.sp,
                                color = if (isExportError) colors.danger else colors.textSecondary
                            )
                        }
                    }
                }

                SettingsDivider()

                Column(modifier = Modifier.fillMaxWidth()) {
                    SettingsRow(
                        title = "Import Backup File",
                        subtitle = "Restore scenes, actors and settings from file",
                        iconRole = AppIconRole.FILE_UPLOAD,
                        trailing = {
                            if (isImporting) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = colors.textPrimary
                                )
                            } else {
                                SettingsNavigationChevron()
                            }
                        },
                        onClick = if (!isExporting && !isImporting) {
                            {
                                isImporting = true
                                importLauncher.launch(arrayOf("application/json", "text/*", "*/*"))
                            }
                        } else null,
                        modifier = Modifier.testTag("local_import_button")
                    )

                    SettingsExpandableVisibility(
                        visible = !importStatusMessage.isNullOrBlank(),
                        label = "local_import_status"
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.padding(
                                start = SettingsTokens.RowHorizontalPadding,
                                end = SettingsTokens.RowHorizontalPadding,
                                bottom = 14.dp
                            )
                        ) {
                            Icon(
                                imageVector = appIcon(
                                    if (isImportError) AppIconRole.ERROR else AppIconRole.CHECK_CIRCLE
                                ),
                                contentDescription = null,
                                tint = if (isImportError) colors.danger else colors.textSecondary,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = importStatusMessage.orEmpty(),
                                fontSize = 12.5.sp,
                                color = if (isImportError) colors.danger else colors.textSecondary
                            )
                        }
                    }
                }
            }

            SettingsFooterCaption(
                text = "Export your library and settings into a single JSON file to back up or transfer between devices."
            )
        }
    }
}
