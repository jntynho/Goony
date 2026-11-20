package com.example.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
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
import androidx.core.graphics.drawable.toBitmap
import coil.compose.AsyncImagePainter
import coil.compose.rememberAsyncImagePainter
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import android.net.Uri
import com.example.data.util.AutoLocalBackupUiState
import com.example.data.util.VaultSnapshotReason
import com.example.network.SupabaseSyncService
import com.example.ui.SupabaseSyncUiState
import com.example.ui.theme.LocalAccentColor
import com.example.ui.theme.LocalVaultPalette
import com.example.ui.theme.icons.AppIconRole
import com.example.ui.theme.icons.appIcon
import com.example.util.CloudBackupCodec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.roundToInt

private val avatarPaletteColorCache = ConcurrentHashMap<String, Int>()
private const val NO_EXTRACTED_COLOR = -1
private const val AVATAR_THEME_PREFS = "sb_avatar_theme_cache"

private fun getCachedAvatarColorSync(context: Context, imageUrl: String): Color? {
    val cleanUrl = imageUrl.trim()
    if (cleanUrl.isEmpty()) return null
    avatarPaletteColorCache[cleanUrl]?.let { cached ->
        return if (cached == NO_EXTRACTED_COLOR) null else Color(cached)
    }
    return try {
        val prefs = context.getSharedPreferences(AVATAR_THEME_PREFS, Context.MODE_PRIVATE)
        if (prefs.contains(cleanUrl)) {
            val stored = prefs.getInt(cleanUrl, NO_EXTRACTED_COLOR)
            avatarPaletteColorCache[cleanUrl] = stored
            if (stored == NO_EXTRACTED_COLOR) null else Color(stored)
        } else {
            null
        }
    } catch (_: Exception) {
        null
    }
}

private fun persistAvatarColorSync(context: Context, imageUrl: String, colorArgb: Int) {
    val cleanUrl = imageUrl.trim()
    if (cleanUrl.isEmpty()) return
    avatarPaletteColorCache[cleanUrl] = colorArgb
    try {
        context.getSharedPreferences(AVATAR_THEME_PREFS, Context.MODE_PRIVATE)
            .edit()
            .putInt(cleanUrl, colorArgb)
            .apply()
    } catch (_: Exception) {
    }
}

suspend fun extractVibrantProfileColor(
    context: Context,
    imageUrl: String
): Color? = withContext(Dispatchers.IO) {
    val cleanUrl = imageUrl.trim()
    if (cleanUrl.isEmpty()) return@withContext null

    getCachedAvatarColorSync(context, cleanUrl)?.let { cachedColor ->
        return@withContext cachedColor
    }
    if (avatarPaletteColorCache[cleanUrl] == NO_EXTRACTED_COLOR) {
        return@withContext null
    }

    try {
        val request = ImageRequest.Builder(context)
            .data(cleanUrl)
            .size(96, 96)
            .allowHardware(false)
            .build()
        val result = context.imageLoader.execute(request) as? SuccessResult
        val rawBitmap = result?.drawable?.toBitmap()
        if (rawBitmap == null) {
            return@withContext null
        }

        val bitmap = if (rawBitmap.config == Bitmap.Config.HARDWARE) {
            rawBitmap.copy(Bitmap.Config.ARGB_8888, false)
        } else {
            rawBitmap
        }
        val shouldRecycleCopy = bitmap != rawBitmap

        val width = bitmap.width
        val height = bitmap.height
        if (width <= 0 || height <= 0) {
            if (shouldRecycleCopy && !bitmap.isRecycled) bitmap.recycle()
            return@withContext null
        }

        val pixels = IntArray(width * height)
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
        if (shouldRecycleCopy && !bitmap.isRecycled) {
            bitmap.recycle()
        }

        // Group pixels by quantized hue + saturation/value buckets to pick a rich atmospheric tint
        val bucketCount = 24
        val bucketWeight = FloatArray(bucketCount)
        val bucketSumR = FloatArray(bucketCount)
        val bucketSumG = FloatArray(bucketCount)
        val bucketSumB = FloatArray(bucketCount)
        val hsv = FloatArray(3)

        var fallbackSumR = 0f
        var fallbackSumG = 0f
        var fallbackSumB = 0f
        var fallbackCount = 0

        for (px in pixels) {
            val a = AndroidColor.alpha(px)
            if (a < 128) continue
            val r = AndroidColor.red(px)
            val g = AndroidColor.green(px)
            val b = AndroidColor.blue(px)
            AndroidColor.RGBToHSV(r, g, b, hsv)
            val hue = hsv[0]
            val sat = hsv[1]
            val value = hsv[2]

            if (value in 0.14f..0.94f) {
                fallbackSumR += r
                fallbackSumG += g
                fallbackSumB += b
                fallbackCount++
            }

            // Strongly favor saturated, mid-to-bright colors for card gradients
            if (sat >= 0.22f && value in 0.18f..0.95f) {
                val bucket = ((hue / 360f) * bucketCount).toInt().coerceIn(0, bucketCount - 1)
                val weight = (sat * sat * 2.4f + 0.35f) * (1f - kotlin.math.abs(value - 0.60f) * 0.45f)
                bucketWeight[bucket] += weight
                bucketSumR[bucket] += r * weight
                bucketSumG[bucket] += g * weight
                bucketSumB[bucket] += b * weight
            }
        }

        var bestBucket = -1
        var maxWeight = 0f
        for (i in 0 until bucketCount) {
            if (bucketWeight[i] > maxWeight) {
                maxWeight = bucketWeight[i]
                bestBucket = i
            }
        }

        val chosenRgb: Int? = if (bestBucket >= 0 && maxWeight > 0f) {
            val w = bucketWeight[bestBucket]
            val avgR = (bucketSumR[bestBucket] / w).roundToInt().coerceIn(0, 255)
            val avgG = (bucketSumG[bestBucket] / w).roundToInt().coerceIn(0, 255)
            val avgB = (bucketSumB[bestBucket] / w).roundToInt().coerceIn(0, 255)
            AndroidColor.RGBToHSV(avgR, avgG, avgB, hsv)
            hsv[1] = hsv[1].coerceIn(0.45f, 0.88f)
            hsv[2] = hsv[2].coerceIn(0.55f, 0.92f)
            AndroidColor.HSVToColor(hsv)
        } else if (fallbackCount > 0) {
            val avgR = (fallbackSumR / fallbackCount).roundToInt().coerceIn(0, 255)
            val avgG = (fallbackSumG / fallbackCount).roundToInt().coerceIn(0, 255)
            val avgB = (fallbackSumB / fallbackCount).roundToInt().coerceIn(0, 255)
            AndroidColor.RGBToHSV(avgR, avgG, avgB, hsv)
            hsv[2] = hsv[2].coerceIn(0.50f, 0.88f)
            AndroidColor.HSVToColor(hsv)
        } else {
            null
        }

        if (chosenRgb != null) {
            persistAvatarColorSync(context, cleanUrl, chosenRgb)
            Color(chosenRgb)
        } else {
            persistAvatarColorSync(context, cleanUrl, NO_EXTRACTED_COLOR)
            null
        }
    } catch (_: Exception) {
        null
    }
}

private enum class DestructiveActionMode {
    CLOUD_DATA,
    ACCOUNT
}

/**
 * Clean, Minimal Profile Section:
 * - Supabase Account Authentication (Unique Username & Email Sign-Up + Username/Email Sign-In)
 * - Soft Gradient Signed-In Profile Card (Username identity, Cloud Data & Last Sync, Upload & Restore)
 * - Auto Sync, Cloud Data Deletion & Permanent Account Deletion (Password + 5s confirmation)
 * - Local Compressed JSON File Export & Import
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
    autoLocalBackupState: AutoLocalBackupUiState = AutoLocalBackupUiState(),
    onSelectAutoBackupFolder: (Uri) -> Unit = {},
    onToggleAutoLocalBackup: (Boolean) -> Unit = {},
    onRunAutoLocalBackupNow: () -> Unit = {},
    onQuickRestoreLocalBackup: () -> Unit = {},
    onRefreshAutoLocalBackupState: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val palette = LocalVaultPalette.current
    val accent = LocalAccentColor.current
    val isLight = MaterialTheme.colorScheme.background.luminance() > 0.5f
    val coroutineScope = rememberCoroutineScope()
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val haptic = LocalHapticFeedback.current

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
    var identifierInput by remember { mutableStateOf("") } // Username or Email for Sign In
    var signupUsernameInput by remember { mutableStateOf("") }
    var emailInput by remember {
        mutableStateOf(supabaseSyncState.pendingConfirmationEmail)
    }
    var passwordInput by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var otpCodeInput by remember { mutableStateOf("") }
    var showManualVerifyBox by remember { mutableStateOf(false) }
    var showSignOutConfirmDialog by remember { mutableStateOf(false) }
    var showSnapshotsDialog by remember { mutableStateOf(false) }
    var showHistorySqlDialog by remember { mutableStateOf(false) }
    var sqlCopiedFeedback by remember { mutableStateOf(false) }
    val clipboardManager = LocalClipboardManager.current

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

    // Live username availability state during Create Account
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
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow),
        label = "avatar_reset_spin"
    )

    // 2-Step Destructive Action Dialog State (Cloud Data Wipe OR Permanent Account Deletion)
    var activeDeleteMode by remember { mutableStateOf<DestructiveActionMode?>(null) }
    var deleteDialogStep by remember { mutableIntStateOf(1) }
    var deletePasswordInput by remember { mutableStateOf("") }
    var showDeletePassword by remember { mutableStateOf(false) }
    var isVerifyingDeletePassword by remember { mutableStateOf(false) }
    var deletePasswordError by remember { mutableStateOf<String?>(null) }
    var deleteCountdownSeconds by remember { mutableIntStateOf(5) }

    // Adaptive Hero Card Gradient Color extracted from Profile Avatar (synchronous cache prevents accent flash)
    val cleanSavedAvatarUrl = supabaseSyncState.avatarUrl.trim()
    val syncCachedAvatarColor = remember(cleanSavedAvatarUrl, context) {
        if (cleanSavedAvatarUrl.isNotEmpty()) {
            getCachedAvatarColorSync(context, cleanSavedAvatarUrl)
        } else {
            null
        }
    }
    var extractedAvatarColor by remember(cleanSavedAvatarUrl) {
        mutableStateOf(syncCachedAvatarColor)
    }
    var isExtractingAvatarColor by remember(cleanSavedAvatarUrl) {
        mutableStateOf(cleanSavedAvatarUrl.isNotEmpty() && syncCachedAvatarColor == null)
    }
    LaunchedEffect(cleanSavedAvatarUrl) {
        if (cleanSavedAvatarUrl.isNotEmpty()) {
            val resolved = extractVibrantProfileColor(context, cleanSavedAvatarUrl)
            extractedAvatarColor = resolved
            isExtractingAvatarColor = false
        } else {
            extractedAvatarColor = null
            isExtractingAvatarColor = false
        }
    }
    val heroThemeTargetColor = when {
        extractedAvatarColor != null -> extractedAvatarColor!!
        cleanSavedAvatarUrl.isNotEmpty() && isExtractingAvatarColor -> Color.Transparent
        else -> accent
    }
    var hasInitializedHeroColor by remember(cleanSavedAvatarUrl) { mutableStateOf(false) }
    val heroThemeColor by animateColorAsState(
        targetValue = heroThemeTargetColor,
        animationSpec = if (!hasInitializedHeroColor && syncCachedAvatarColor != null) {
            snap()
        } else {
            tween(durationMillis = 320, easing = FastOutSlowInEasing)
        },
        label = "profile_hero_theme_color"
    )
    LaunchedEffect(heroThemeTargetColor) {
        hasInitializedHeroColor = true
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

    val inputColors = OutlinedTextFieldDefaults.colors(
        focusedContainerColor = Color.Transparent,
        unfocusedContainerColor = Color.Transparent,
        disabledContainerColor = Color.Transparent,
        errorContainerColor = Color.Transparent,
        focusedBorderColor = accent,
        unfocusedBorderColor = palette.border.copy(alpha = 0.40f),
        focusedTextColor = palette.textPrimary,
        unfocusedTextColor = palette.textPrimary,
        focusedLabelColor = accent,
        unfocusedLabelColor = palette.textSecondary,
        cursorColor = accent
    )

    val subtleSurfaceColor = if (isLight) Color.Black.copy(alpha = 0.03f) else Color.White.copy(alpha = 0.04f)
    val greenColor = Color(0xFF30D158)

    if (showSignOutConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showSignOutConfirmDialog = false },
            modifier = Modifier.vaultTopGlow(glowColor = MaterialTheme.colorScheme.error),
            shape = VaultDialogShape,
            containerColor = palette.dialogBg,
            title = {
                Text(
                    text = "Sign Out?",
                    fontWeight = FontWeight.Bold,
                    color = palette.textPrimary
                )
            },
            text = {
                val accountLabel = supabaseSyncState.username.trim().ifBlank { "your account" }
                Text(
                    text = "You will be signed out of $accountLabel. Your local library stays on this device, and auto sync will pause until you sign in again.",
                    color = palette.textSecondary,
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
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = Color.White
                    ),
                    shape = CircleShape,
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp),
                    modifier = Modifier.testTag("supabase_confirm_signout_button")
                ) {
                    Text("Sign Out", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showSignOutConfirmDialog = false },
                    shape = CircleShape,
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                    modifier = Modifier.testTag("supabase_cancel_signout_button")
                ) {
                    Text("Cancel", color = palette.textSecondary, fontWeight = FontWeight.Medium)
                }
            }
        )
    }

    val conflictPrompt = supabaseSyncState.pendingConflictPrompt
    if (conflictPrompt != null) {
        val warningColor = Color(0xFFFF9F0A)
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
        val onAccentColor = if (accent.luminance() > 0.65f) Color(0xFF111418) else Color.White

        Dialog(
            onDismissRequest = onDismissConflictPrompt,
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth(0.92f)
                    .widthIn(max = 460.dp)
                    .vaultTopGlow(glowColor = warningColor)
                    .testTag("supabase_conflict_dialog"),
                shape = VaultDialogShape,
                color = palette.dialogBg,
                tonalElevation = 8.dp
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(22.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(warningColor.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = appIcon(AppIconRole.WARNING),
                                contentDescription = null,
                                tint = warningColor,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Protect Cloud Backup",
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                                color = palette.textPrimary
                            )
                            Text(
                                text = "Overwrite prevented to keep data safe",
                                fontSize = 12.sp,
                                color = palette.textSecondary
                            )
                        }
                    }

                    Text(
                        text = conflictPrompt.reason,
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                        color = palette.textSecondary
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Surface(
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(14.dp),
                            color = subtleSurfaceColor,
                            border = BorderStroke(1.dp, palette.border.copy(alpha = 0.28f))
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Text(
                                    text = "This Device",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = palette.textSecondary
                                )
                                Text(
                                    text = "${conflictPrompt.localRealItemsCount} custom items",
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = palette.textPrimary
                                )
                                Text(
                                    text = "${conflictPrompt.localItemsCount} total incl. samples",
                                    fontSize = 11.sp,
                                    color = palette.textMuted
                                )
                            }
                        }

                        Surface(
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(14.dp),
                            color = accent.copy(alpha = if (isLight) 0.08f else 0.14f),
                            border = BorderStroke(1.dp, accent.copy(alpha = 0.28f))
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Text(
                                    text = "Cloud Backup",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = accent
                                )
                                Text(
                                    text = "${conflictPrompt.remoteItemsCount} items",
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = palette.textPrimary
                                )
                                Text(
                                    text = "$cloudDateText • $cloudSizeText",
                                    fontSize = 11.sp,
                                    color = palette.textSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    Button(
                        onClick = onResolveConflictSmartMerge,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("supabase_conflict_smart_merge_button"),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = accent,
                            contentColor = onAccentColor
                        )
                    ) {
                        Icon(
                            imageVector = appIcon(AppIconRole.CLOUD_SYNC),
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Smart Merge & Sync (Recommended)",
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    FilledTonalButton(
                        onClick = onResolveConflictRestore,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("supabase_conflict_restore_button"),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(
                            imageVector = appIcon(AppIconRole.CLOUD_DOWNLOAD),
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Restore Cloud Backup First",
                            fontSize = 13.5.sp,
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
                            Text("Cancel", color = palette.textSecondary, fontWeight = FontWeight.Medium)
                        }

                        TextButton(
                            onClick = onResolveConflictOverwrite,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("supabase_conflict_overwrite_button")
                        ) {
                            Text(
                                text = "Overwrite Cloud",
                                color = MaterialTheme.colorScheme.error,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        }
    }

    if (showSnapshotsDialog) {
        val snapshots = supabaseSyncState.availableSnapshots
        val isBusySnap = supabaseSyncState.isRestoring || supabaseSyncState.isSyncing
        val onAccentSnapColor = if (accent.luminance() > 0.65f) Color(0xFF111418) else Color.White

        Dialog(
            onDismissRequest = { showSnapshotsDialog = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth(0.92f)
                    .widthIn(max = 500.dp)
                    .heightIn(max = 620.dp)
                    .vaultTopGlow(glowColor = accent)
                    .testTag("supabase_snapshots_dialog"),
                shape = VaultDialogShape,
                color = palette.dialogBg,
                tonalElevation = 8.dp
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
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(accent.copy(alpha = 0.14f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = appIcon(AppIconRole.HISTORY),
                                    contentDescription = null,
                                    tint = accent,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Column {
                                Text(
                                    text = "Restore History",
                                    fontSize = 17.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = palette.textPrimary
                                )
                                Text(
                                    text = "${snapshots.size} saved backup snapshots",
                                    fontSize = 12.sp,
                                    color = palette.textSecondary
                                )
                            }
                        }

                        IconButton(
                            onClick = { showSnapshotsDialog = false },
                            modifier = Modifier.testTag("supabase_snapshots_close_button")
                        ) {
                            Icon(
                                imageVector = appIcon(AppIconRole.CANCEL_CLOSE),
                                contentDescription = "Close snapshots dialog",
                                tint = palette.textSecondary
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
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = accent,
                            contentColor = onAccentSnapColor
                        )
                    ) {
                        Icon(
                            imageVector = appIcon(AppIconRole.ADD_CIRCLE),
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Save Restore Point Now",
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    OutlinedButton(
                        onClick = {
                            sqlCopiedFeedback = false
                            showHistorySqlDialog = true
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("supabase_open_history_sql_button"),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, palette.border.copy(alpha = 0.40f))
                    ) {
                        Icon(
                            imageVector = appIcon(AppIconRole.CLOUD_SYNC),
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Cloud History SQL Setup (Optional)",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.textPrimary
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
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = subtleSurfaceColor,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(18.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = appIcon(AppIconRole.HISTORY),
                                        contentDescription = null,
                                        tint = palette.textMuted,
                                        modifier = Modifier.size(28.dp)
                                    )
                                    Text(
                                        text = "No snapshots saved yet",
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = palette.textPrimary
                                    )
                                    Text(
                                        text = "Automatic safety snapshots are created before uploads, restores, and smart merges.",
                                        fontSize = 12.sp,
                                        color = palette.textSecondary,
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }
                        } else {
                            snapshots.forEach { snap ->
                                val snapDate = SimpleDateFormat("MMM d, yyyy • HH:mm", Locale.US)
                                    .format(Date(snap.createdAtMs))
                                val snapSize = CloudBackupCodec.formatByteSize(snap.compressedBytes)
                                val sourceBadgeColor = if (snap.source == "CLOUD") accent else greenColor

                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = subtleSurfaceColor,
                                    border = BorderStroke(1.dp, palette.border.copy(alpha = 0.24f)),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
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
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                ) {
                                                    Surface(
                                                        shape = CircleShape,
                                                        color = sourceBadgeColor.copy(alpha = 0.14f)
                                                    ) {
                                                        Text(
                                                            text = snap.source,
                                                            fontSize = 10.sp,
                                                            fontWeight = FontWeight.Bold,
                                                            color = sourceBadgeColor,
                                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                                        )
                                                    }
                                                    Text(
                                                        text = VaultSnapshotReason.labelFor(snap.reason),
                                                        fontSize = 13.sp,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = palette.textPrimary,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                                Spacer(modifier = Modifier.height(3.dp))
                                                Text(
                                                    text = snapDate,
                                                    fontSize = 11.5.sp,
                                                    color = palette.textSecondary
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
                                                    tint = palette.textMuted,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        }

                                        Text(
                                            text = "${snap.itemsCount} items ($snapSize) • ${snap.linksCount} scenes, ${snap.actorsCount} actors, ${snap.studiosCount} studios",
                                            fontSize = 11.5.sp,
                                            color = palette.textSecondary
                                        )

                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            FilledTonalButton(
                                                onClick = {
                                                    showSnapshotsDialog = false
                                                    onRestoreSnapshot(snap.id, true)
                                                },
                                                enabled = !isBusySnap,
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .height(48.dp)
                                                    .testTag("supabase_snapshot_merge_${snap.id}"),
                                                shape = RoundedCornerShape(12.dp)
                                            ) {
                                                Text(
                                                    text = "Smart Merge",
                                                    fontSize = 12.5.sp,
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                            }

                                            OutlinedButton(
                                                onClick = {
                                                    showSnapshotsDialog = false
                                                    onRestoreSnapshot(snap.id, false)
                                                },
                                                enabled = !isBusySnap,
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .height(48.dp)
                                                    .testTag("supabase_snapshot_restore_${snap.id}"),
                                                shape = RoundedCornerShape(12.dp),
                                                border = BorderStroke(1.dp, accent.copy(alpha = 0.38f))
                                            ) {
                                                Text(
                                                    text = "Exact Restore",
                                                    fontSize = 12.5.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = accent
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

    if (showHistorySqlDialog) {
        val onAccentSqlColor = if (accent.luminance() > 0.65f) Color(0xFF111418) else Color.White
        Dialog(
            onDismissRequest = { showHistorySqlDialog = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth(0.92f)
                    .widthIn(max = 520.dp)
                    .heightIn(max = 640.dp)
                    .vaultTopGlow(glowColor = accent)
                    .testTag("supabase_history_sql_dialog"),
                shape = VaultDialogShape,
                color = palette.dialogBg,
                tonalElevation = 8.dp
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
                                color = palette.textPrimary
                            )
                            Text(
                                text = "Optional server-side 15-version archive & trigger",
                                fontSize = 12.sp,
                                color = palette.textSecondary
                            )
                        }
                        IconButton(
                            onClick = { showHistorySqlDialog = false },
                            modifier = Modifier.testTag("supabase_history_sql_close_button")
                        ) {
                            Icon(
                                imageVector = appIcon(AppIconRole.CANCEL_CLOSE),
                                contentDescription = "Close SQL setup dialog",
                                tint = palette.textSecondary
                            )
                        }
                    }

                    Text(
                        text = "Run this idempotent SQL once in your Supabase SQL Editor to enable automatic server-side backup history before every cloud update.",
                        fontSize = 12.5.sp,
                        lineHeight = 18.sp,
                        color = palette.textSecondary
                    )

                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = subtleSurfaceColor,
                        border = BorderStroke(1.dp, palette.border.copy(alpha = 0.28f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false)
                            .heightIn(min = 180.dp, max = 340.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
                                .padding(12.dp)
                        ) {
                            Text(
                                text = SupabaseSyncService.OPTIONAL_HISTORY_SQL_SCRIPT,
                                fontSize = 11.sp,
                                lineHeight = 16.sp,
                                fontFamily = FontFamily.Monospace,
                                color = palette.textPrimary
                            )
                        }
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
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (sqlCopiedFeedback) greenColor else accent,
                            contentColor = if (sqlCopiedFeedback) Color.White else onAccentSqlColor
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
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }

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
            modifier = Modifier.vaultTopGlow(glowColor = MaterialTheme.colorScheme.error),
            shape = VaultDialogShape,
            containerColor = palette.dialogBg,
            title = {
                AnimatedContent(
                    targetState = deleteDialogStep,
                    transitionSpec = { fadeIn(tween(180)).togetherWith(fadeOut(tween(120))) },
                    label = "delete_dialog_title"
                ) { step ->
                    Text(
                        text = when {
                            step == 1 -> "Verify Password"
                            isAccountDelete -> "Delete My Data?"
                            else -> "Confirm Cloud Deletion"
                        },
                        fontWeight = FontWeight.Bold,
                        color = palette.textPrimary
                    )
                }
            },
            text = {
                AnimatedContent(
                    targetState = deleteDialogStep,
                    transitionSpec = {
                        (fadeIn(tween(220)) + slideInVertically { it / 5 })
                            .togetherWith(fadeOut(tween(140)) + slideOutVertically { -it / 5 })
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
                                color = palette.textSecondary
                            )

                            OutlinedTextField(
                                value = deletePasswordInput,
                                onValueChange = {
                                    deletePasswordInput = it
                                    if (deletePasswordError != null) deletePasswordError = null
                                },
                                label = { Text("Account password", fontSize = 13.sp) },
                                placeholder = { Text("Enter your password", fontSize = 13.sp) },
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
                                        tint = if (deletePasswordError != null) MaterialTheme.colorScheme.error else accent,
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
                                            tint = palette.textSecondary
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
                                colors = inputColors,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("supabase_delete_password_input")
                            )

                            if (!deletePasswordError.isNullOrBlank()) {
                                Text(
                                    text = deletePasswordError.orEmpty(),
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    } else {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.error.copy(alpha = if (isLight) 0.08f else 0.14f),
                                border = BorderStroke(
                                    1.dp,
                                    MaterialTheme.colorScheme.error.copy(alpha = 0.28f)
                                ),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(
                                        imageVector = appIcon(AppIconRole.WARNING),
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.error,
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
                                        color = palette.textPrimary
                                    )
                                }
                            }

                            Text(
                                text = if (deleteCountdownSeconds > 0) {
                                    if (isAccountDelete) {
                                        "Please wait ${deleteCountdownSeconds}s before confirming deletion..."
                                    } else {
                                        "Please wait ${deleteCountdownSeconds}s before confirming permanent deletion..."
                                    }
                                } else {
                                    if (isAccountDelete) {
                                        "Verification complete. You may now delete your data."
                                    } else {
                                        "Verification complete. You may now confirm permanent deletion."
                                    }
                                },
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = if (deleteCountdownSeconds > 0) {
                                    palette.textSecondary
                                } else {
                                    MaterialTheme.colorScheme.error
                                },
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
                            containerColor = MaterialTheme.colorScheme.error,
                            contentColor = Color.White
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
                            Text("Verifying...", fontWeight = FontWeight.Bold)
                        } else {
                            Text("Verify", fontWeight = FontWeight.Bold)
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
                            containerColor = MaterialTheme.colorScheme.error,
                            contentColor = Color.White,
                            disabledContainerColor = MaterialTheme.colorScheme.error.copy(alpha = 0.28f),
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
                            fontWeight = FontWeight.Bold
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
                    Text("Cancel", color = palette.textSecondary, fontWeight = FontWeight.Medium)
                }
            }
        )
    }

    if (showAvatarUrlDialog) {
        val trimmedDraft = avatarUrlDraft.trim()
        val sanitizedPreviewUrl = remember(trimmedDraft) {
            SupabaseSyncService.sanitizeAvatarUrl(trimmedDraft).orEmpty()
        }
        val isUrlInvalid = trimmedDraft.isNotEmpty() && sanitizedPreviewUrl.isEmpty()
        val avatarInitial = supabaseSyncState.username.trim().take(1).uppercase()
            .ifBlank { supabaseSyncState.email.trim().take(1).uppercase() }
            .ifBlank { "?" }
        val circleBorderColor = if (isLight) Color.Black else Color.White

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

        val onAccentDialogButtonColor = if (accent.luminance() > 0.65f) Color(0xFF111418) else Color.White
        val dialogGlowColor by animateColorAsState(
            targetValue = if (isAvatarAdjustMode && extractedAvatarColor != null) heroThemeColor else accent,
            animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing),
            label = "avatar_dialog_glow"
        )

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
                    .fillMaxWidth()
                    .vaultTopGlow(glowColor = dialogGlowColor),
                shape = VaultDialogShape,
                color = palette.dialogBg,
                tonalElevation = 8.dp
            ) {
                AnimatedContent(
                    targetState = isAvatarAdjustMode,
                    transitionSpec = {
                        fadeIn(
                            animationSpec = tween(
                                durationMillis = 220,
                                delayMillis = 40,
                                easing = FastOutSlowInEasing
                            )
                        )
                            .togetherWith(
                                fadeOut(
                                    animationSpec = tween(
                                        durationMillis = 140,
                                        easing = FastOutSlowInEasing
                                    )
                                )
                            )
                            .using(
                                SizeTransform(
                                    clip = false,
                                    sizeAnimationSpec = { _, _ ->
                                        spring(
                                            dampingRatio = Spring.DampingRatioNoBouncy,
                                            stiffness = Spring.StiffnessMediumLow
                                        )
                                    }
                                )
                            )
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
                            // Header
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 42.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Profile Photo URL",
                                    fontSize = 20.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = palette.textPrimary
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
                                            tint = accent
                                        )
                                    }
                                }
                            }

                            // Body
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(84.dp)
                                        .clip(CircleShape)
                                        .background(accent.copy(alpha = if (isLight) 0.14f else 0.20f))
                                        .border(
                                            width = 2.dp,
                                            brush = Brush.linearGradient(
                                                colors = listOf(accent, accent.copy(alpha = 0.35f))
                                            ),
                                            shape = CircleShape
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = avatarInitial,
                                        fontSize = 28.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = accent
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
                                    color = palette.textSecondary,
                                    textAlign = TextAlign.Center
                                )

                                OutlinedTextField(
                                    value = avatarUrlDraft,
                                    onValueChange = {
                                        avatarUrlDraft = it
                                        if (avatarLoadError != null) avatarLoadError = null
                                    },
                                    label = { Text("Image URL", fontSize = 13.sp) },
                                    placeholder = { Text("https://example.com/avatar.jpg", fontSize = 13.sp) },
                                    singleLine = true,
                                    isError = isUrlInvalid || avatarLoadError != null,
                                    leadingIcon = {
                                        Icon(
                                            imageVector = appIcon(AppIconRole.URL_LINK),
                                            contentDescription = null,
                                            tint = if (isUrlInvalid || avatarLoadError != null) {
                                                MaterialTheme.colorScheme.error
                                            } else {
                                                accent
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
                                                    tint = palette.textSecondary,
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
                                    colors = inputColors,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("supabase_avatar_url_input")
                                )

                                if (isUrlInvalid) {
                                    Text(
                                        text = "URL must start with https:// or http:// (local files and base64 are disabled).",
                                        fontSize = 11.5.sp,
                                        color = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                } else if (!avatarLoadError.isNullOrBlank()) {
                                    Text(
                                        text = avatarLoadError.orEmpty(),
                                        fontSize = 11.5.sp,
                                        color = MaterialTheme.colorScheme.error,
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
                                            fontSize = 12.sp,
                                            color = MaterialTheme.colorScheme.error,
                                            fontWeight = FontWeight.Medium
                                        )
                                    }
                                }
                            }

                            // Footer Actions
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
                                        color = palette.textSecondary,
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
                                        containerColor = if (isRemoval) MaterialTheme.colorScheme.error else accent,
                                        contentColor = if (isRemoval) Color.White else onAccentDialogButtonColor
                                    ),
                                    shape = CircleShape,
                                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp),
                                    modifier = Modifier.testTag("supabase_avatar_url_save")
                                ) {
                                    if (isValidatingAvatarUrl) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(15.dp),
                                            strokeWidth = 2.dp,
                                            color = onAccentDialogButtonColor
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text("Loading...", fontWeight = FontWeight.Bold)
                                    } else {
                                        Text(
                                            text = if (isRemoval) "Remove" else "Next",
                                            fontWeight = FontWeight.Bold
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
                            // Header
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
                                            .size(42.dp)
                                            .clip(CircleShape)
                                            .background(palette.surface)
                                            .testTag("supabase_avatar_adjust_back")
                                            .clickable { isAvatarAdjustMode = false }
                                    ) {
                                        Icon(
                                            imageVector = appIcon(AppIconRole.BACK),
                                            contentDescription = "Back",
                                            tint = palette.textPrimary,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                    Spacer(Modifier.width(12.dp))
                                    Text(
                                        text = "Adjust Photo",
                                        color = palette.textPrimary,
                                        fontWeight = FontWeight.Bold,
                                        style = MaterialTheme.typography.titleLarge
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
                                        tint = if (isModified) accent else palette.textPrimary.copy(alpha = 0.5f),
                                        modifier = Modifier
                                            .size(22.dp)
                                            .graphicsLayer { rotationZ = avatarResetRotation }
                                    )
                                }
                            }

                            // Body Preview + Sliders
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(16.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(160.dp)
                                        .shadow(3.dp, CircleShape)
                                        .clip(CircleShape)
                                        .background(palette.surface),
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
                                            fontSize = 44.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = accent
                                        )
                                    }

                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .border(2.5.dp, circleBorderColor, CircleShape)
                                    )
                                }

                                // 3 Compact Sliders: X, Y, Z (Zoom)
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
                                            fontWeight = FontWeight.Bold,
                                            color = accent,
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
                                            fontWeight = FontWeight.Bold,
                                            color = accent,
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
                                            fontWeight = FontWeight.Bold,
                                            color = accent,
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
                                            fontWeight = FontWeight.Bold,
                                            color = accent,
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
                                            fontWeight = FontWeight.Bold,
                                            color = accent,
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
                                            fontWeight = FontWeight.Bold,
                                            color = accent,
                                            textAlign = TextAlign.End,
                                            modifier = Modifier.width(38.dp)
                                        )
                                    }
                                }
                            }

                            // Footer Actions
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
                                        color = palette.textSecondary,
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
                                        containerColor = accent,
                                        contentColor = onAccentDialogButtonColor
                                    ),
                                    shape = CircleShape,
                                    contentPadding = PaddingValues(horizontal = 22.dp, vertical = 10.dp),
                                    modifier = Modifier.testTag("supabase_avatar_adjust_save")
                                ) {
                                    Text(text = "Save", fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        // =====================================================================
        // SECTION 1: ACCOUNT & CLOUD VAULT
        // =====================================================================
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SettingsSectionHeader(text = "Account")

            val hasSavedAvatarUrl = supabaseSyncState.isAuthenticated && cleanSavedAvatarUrl.isNotEmpty()
            val isWaitingForPhotoColor = hasSavedAvatarUrl && extractedAvatarColor == null && isExtractingAvatarColor
            val cardAccentColor = when {
                !supabaseSyncState.isAuthenticated -> accent
                isWaitingForPhotoColor -> Color.Transparent
                else -> heroThemeColor
            }
            val effectiveHeroActionColor = when {
                extractedAvatarColor != null -> heroThemeColor
                isWaitingForPhotoColor -> accent
                else -> heroThemeColor
            }
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = palette.cardBg),
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                border = BorderStroke(
                    width = 1.dp,
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            if (isWaitingForPhotoColor) palette.border.copy(alpha = 0.25f) else cardAccentColor.copy(alpha = if (isLight) 0.26f else 0.34f),
                            palette.border.copy(alpha = 0.14f)
                        )
                    )
                )
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .drawBehind {
                            if (cardAccentColor != Color.Transparent) {
                                // Soft top atmospheric radial + vertical card gradient
                                drawRect(
                                    brush = Brush.verticalGradient(
                                        0.0f to cardAccentColor.copy(alpha = if (isLight) 0.16f else 0.24f),
                                        0.32f to cardAccentColor.copy(alpha = if (isLight) 0.08f else 0.12f),
                                        0.72f to cardAccentColor.copy(alpha = if (isLight) 0.025f else 0.04f),
                                        1.0f to Color.Transparent
                                    )
                                )
                                drawRect(
                                    brush = Brush.radialGradient(
                                        colors = listOf(
                                            cardAccentColor.copy(alpha = if (isLight) 0.14f else 0.20f),
                                            Color.Transparent
                                        ),
                                        center = Offset(size.width * 0.5f, size.height * 0.08f),
                                        radius = size.width.coerceAtLeast(300f) * 0.85f
                                    )
                                )
                            }
                        }
                ) {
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
                    val onHeroButtonColor = if (effectiveHeroActionColor.luminance() > 0.65f) {
                        Color(0xFF111418)
                    } else {
                        Color.White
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

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .animateContentSize(
                                animationSpec = spring(
                                    dampingRatio = Spring.DampingRatioNoBouncy,
                                    stiffness = Spring.StiffnessMediumLow
                                )
                            )
                    ) {
                        // Hero Identity Header (Username only, enlarged 96dp avatar, top-right edit icon)
                        Box(
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            // Top-right card Edit Profile Photo button (48dp touch target)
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
                                        .background(
                                            if (isLight) {
                                                Color.White.copy(alpha = 0.72f)
                                            } else {
                                                Color.Black.copy(alpha = 0.34f)
                                            }
                                        )
                                        .border(
                                            width = 1.dp,
                                            color = heroThemeColor.copy(alpha = 0.38f),
                                            shape = CircleShape
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (supabaseSyncState.isUpdatingAvatar) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(16.dp),
                                            strokeWidth = 1.8.dp,
                                            color = heroThemeColor
                                        )
                                    } else {
                                        Icon(
                                            imageVector = appIcon(AppIconRole.EDIT),
                                            contentDescription = "Edit profile photo URL",
                                            tint = palette.textPrimary,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }

                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 20.dp, end = 20.dp, top = 26.dp, bottom = 18.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                // Enlarged 96.dp Circular Profile Avatar with pan/zoom framing
                                Box(
                                    modifier = Modifier
                                        .size(96.dp)
                                        .shadow(
                                            elevation = 8.dp,
                                            shape = CircleShape,
                                            spotColor = heroThemeColor.copy(alpha = 0.35f)
                                        )
                                        .clip(CircleShape)
                                        .background(heroThemeColor.copy(alpha = if (isLight) 0.14f else 0.22f))
                                        .border(
                                            width = 2.5.dp,
                                            brush = Brush.linearGradient(
                                                colors = listOf(
                                                    heroThemeColor,
                                                    heroThemeColor.copy(alpha = 0.40f)
                                                )
                                            ),
                                            shape = CircleShape
                                        )
                                        .clickable(enabled = !isBusy && !supabaseSyncState.isUpdatingAvatar) {
                                            openAvatarDialog()
                                        }
                                        .testTag("supabase_avatar_circle"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = avatarInitial,
                                        fontSize = 34.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = heroThemeColor
                                    )

                                    if (cleanAvatarUrl.isNotEmpty()) {
                                        val avatarRequest = remember(cleanAvatarUrl, context) {
                                            ImageRequest.Builder(context)
                                                .data(cleanAvatarUrl)
                                                .size(384, 384)
                                                .crossfade(200)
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

                                Spacer(modifier = Modifier.height(14.dp))

                                // Username Only (Never display Email in signed-in profile header)
                                Text(
                                    text = displayUsername,
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = palette.textPrimary,
                                    textAlign = TextAlign.Center,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.testTag("supabase_profile_username")
                                )
                            }
                        }

                        // Simplified Cloud Data & Last Sync Strip + Redesigned Pill Upload / Restore Actions
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 20.dp, end = 20.dp, bottom = 18.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            // Clean unified Cloud Data & Last Sync strip
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(18.dp),
                                color = if (isLight) {
                                    Color.White.copy(alpha = 0.62f)
                                } else {
                                    Color.White.copy(alpha = 0.055f)
                                }
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 13.dp, horizontal = 8.dp),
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
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = palette.textSecondary,
                                            maxLines = 1
                                        )
                                        Text(
                                            text = if (supabaseSyncState.cloudItemsCount > 0) {
                                                "$cloudSizeLabel • ${supabaseSyncState.cloudItemsCount}"
                                            } else {
                                                cloudSizeLabel
                                            },
                                            fontSize = 15.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = palette.textPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }

                                    Box(
                                        modifier = Modifier
                                            .width(1.dp)
                                            .height(28.dp)
                                            .background(palette.border.copy(alpha = 0.30f))
                                    )

                                    Column(
                                        modifier = Modifier.weight(1f),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(3.dp)
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(6.dp)
                                                    .clip(CircleShape)
                                                    .background(
                                                        when {
                                                            supabaseSyncState.isSyncBlockedByProtection -> Color(0xFFFF9F0A)
                                                            supabaseSyncState.lastSyncAt > 0L -> greenColor
                                                            else -> palette.textMuted
                                                        }
                                                    )
                                            )
                                            Text(
                                                text = "Last Sync",
                                                fontSize = 11.5.sp,
                                                fontWeight = FontWeight.Medium,
                                                color = palette.textSecondary,
                                                maxLines = 1
                                            )
                                        }
                                        Text(
                                            text = lastSyncLabel,
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = palette.textPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }

                            val warningOrange = Color(0xFFFF9F0A)
                            if (supabaseSyncState.isSyncBlockedByProtection) {
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = warningOrange.copy(alpha = if (isLight) 0.12f else 0.16f),
                                    border = BorderStroke(1.dp, warningOrange.copy(alpha = 0.35f)),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("supabase_protection_paused_banner")
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Icon(
                                                imageVector = appIcon(AppIconRole.WARNING),
                                                contentDescription = null,
                                                tint = warningOrange,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Text(
                                                text = supabaseSyncState.protectionBannerMessage
                                                    ?: "Auto Sync paused to protect your cloud backup until verified.",
                                                fontSize = 12.sp,
                                                lineHeight = 16.sp,
                                                color = palette.textPrimary,
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                        Button(
                                            onClick = onRetryCloudVerification,
                                            enabled = !isBusy,
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = warningOrange,
                                                contentColor = Color(0xFF111418)
                                            ),
                                            shape = CircleShape,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(44.dp)
                                                .testTag("supabase_retry_verification_button")
                                        ) {
                                            Icon(
                                                imageVector = appIcon(AppIconRole.REFRESH),
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                text = "Verify & Restore Cloud",
                                                fontSize = 12.5.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }
                                }
                            } else if (supabaseSyncState.isCloudHydrated) {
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
                                        tint = greenColor,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = "Anti-Wipe Protection Active • Auto snapshots enabled",
                                        fontSize = 11.5.sp,
                                        color = palette.textSecondary
                                    )
                                }
                            }

                            // Redesigned Dual Pill Action Controls (Upload & Restore)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                val uploadEnabled = !isBusy
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(50.dp)
                                        .shadow(
                                            elevation = if (uploadEnabled) 6.dp else 0.dp,
                                            shape = CircleShape,
                                            spotColor = heroThemeColor.copy(alpha = 0.32f)
                                        )
                                        .clip(CircleShape)
                                        .background(
                                            brush = Brush.horizontalGradient(
                                                colors = if (uploadEnabled) {
                                                    listOf(heroThemeColor, heroThemeColor.copy(alpha = 0.80f))
                                                } else {
                                                    listOf(
                                                        heroThemeColor.copy(alpha = 0.40f),
                                                        heroThemeColor.copy(alpha = 0.32f)
                                                    )
                                                }
                                            )
                                        )
                                        .clickable(enabled = uploadEnabled, onClick = onSupabaseSyncNow)
                                        .testTag("supabase_upload_backup_button"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.Center
                                    ) {
                                        if (supabaseSyncState.isSyncing) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(16.dp),
                                                strokeWidth = 2.dp,
                                                color = onHeroButtonColor
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text(
                                                text = "Syncing",
                                                fontSize = 14.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = onHeroButtonColor
                                            )
                                        } else {
                                            Icon(
                                                imageVector = appIcon(AppIconRole.CLOUD_UPLOAD),
                                                contentDescription = null,
                                                modifier = Modifier.size(18.dp),
                                                tint = onHeroButtonColor
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text(
                                                text = "Upload",
                                                fontSize = 14.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = onHeroButtonColor
                                            )
                                        }
                                    }
                                }

                                val restoreEnabled = !isBusy
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(50.dp)
                                        .clip(CircleShape)
                                        .background(
                                            heroThemeColor.copy(
                                                alpha = when {
                                                    !restoreEnabled -> 0.06f
                                                    isLight -> 0.12f
                                                    else -> 0.17f
                                                }
                                            )
                                        )
                                        .border(
                                            width = 1.dp,
                                            color = heroThemeColor.copy(alpha = if (restoreEnabled) 0.28f else 0.12f),
                                            shape = CircleShape
                                        )
                                        .clickable(enabled = restoreEnabled, onClick = onSupabaseRestoreNow)
                                        .testTag("supabase_restore_backup_button"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.Center
                                    ) {
                                        if (supabaseSyncState.isRestoring) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(16.dp),
                                                strokeWidth = 2.dp,
                                                color = heroThemeColor
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text(
                                                text = "Restoring",
                                                fontSize = 14.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = palette.textPrimary
                                            )
                                        } else {
                                            Icon(
                                                imageVector = appIcon(AppIconRole.CLOUD_DOWNLOAD),
                                                contentDescription = null,
                                                modifier = Modifier.size(18.dp),
                                                tint = heroThemeColor
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text(
                                                text = "Restore",
                                                fontSize = 14.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = palette.textPrimary.copy(alpha = if (restoreEnabled) 1f else 0.45f)
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // Auto Sync Switch Row
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onToggleSupabaseAutoSync(!supabaseSyncState.autoSyncEnabled) }
                                .padding(horizontal = 20.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(38.dp)
                                        .clip(CircleShape)
                                        .background(accent.copy(alpha = 0.12f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (supabaseSyncState.isSyncing && supabaseSyncState.autoSyncEnabled) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(16.dp),
                                            strokeWidth = 2.dp,
                                            color = accent
                                        )
                                    } else {
                                        Icon(
                                            imageVector = appIcon(AppIconRole.CLOUD_SYNC),
                                            contentDescription = null,
                                            tint = accent,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Auto Sync",
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = palette.textPrimary
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = if (supabaseSyncState.isSyncing && supabaseSyncState.autoSyncEnabled) {
                                            "Syncing in the background..."
                                        } else {
                                            "Sync changes automatically"
                                        },
                                        fontSize = 12.sp,
                                        color = palette.textSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Switch(
                                checked = supabaseSyncState.autoSyncEnabled,
                                onCheckedChange = onToggleSupabaseAutoSync,
                                colors = museSwitchColors(),
                                modifier = Modifier.testTag("supabase_auto_sync_switch")
                            )
                        }

                        // Restore History (Snapshots) Row
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 52.dp)
                                .clickable(enabled = !isBusy) { showSnapshotsDialog = true }
                                .padding(horizontal = 20.dp, vertical = 14.dp)
                                .testTag("supabase_snapshots_button"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(38.dp)
                                        .clip(CircleShape)
                                        .background(accent.copy(alpha = 0.12f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = appIcon(AppIconRole.HISTORY),
                                        contentDescription = null,
                                        tint = accent,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Restore History (Snapshots)",
                                        fontSize = 14.5.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = palette.textPrimary
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = "${supabaseSyncState.availableSnapshots.size} saved restore points",
                                        fontSize = 11.5.sp,
                                        color = palette.textSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            Icon(
                                imageVector = appIcon(AppIconRole.CHEVRON_FORWARD),
                                contentDescription = "Open restore history",
                                tint = palette.textMuted,
                                modifier = Modifier.size(16.dp)
                            )
                        }

                        // Status Message Feedback
                        AnimatedVisibility(
                            visible = !supabaseSyncState.statusMessage.isNullOrBlank(),
                            enter = expandVertically() + fadeIn(),
                            exit = shrinkVertically() + fadeOut()
                        ) {
                            val isErr = supabaseSyncState.isError
                            val statusColor = if (isErr) MaterialTheme.colorScheme.error else greenColor
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 20.dp, end = 20.dp, bottom = 14.dp)
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = statusColor.copy(alpha = 0.10f),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                                    ) {
                                        Icon(
                                            imageVector = appIcon(
                                                if (isErr) AppIconRole.ERROR else AppIconRole.CHECK_CIRCLE
                                            ),
                                            contentDescription = null,
                                            tint = statusColor,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Text(
                                            text = supabaseSyncState.statusMessage.orEmpty(),
                                            fontSize = 12.sp,
                                            lineHeight = 16.sp,
                                            color = statusColor
                                        )
                                    }
                                }
                            }
                        }

                        // Delete All Uploaded Cloud Data Action Row
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 52.dp)
                                .clickable(enabled = !isBusy) {
                                    deleteDialogStep = 1
                                    deletePasswordInput = ""
                                    showDeletePassword = false
                                    isVerifyingDeletePassword = false
                                    deletePasswordError = null
                                    deleteCountdownSeconds = 5
                                    activeDeleteMode = DestructiveActionMode.CLOUD_DATA
                                }
                                .padding(horizontal = 20.dp, vertical = 14.dp)
                                .testTag("supabase_delete_cloud_data_button"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(CircleShape)
                                    .background(
                                        MaterialTheme.colorScheme.error.copy(
                                            alpha = if (isBusy) 0.06f else 0.12f
                                        )
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                if (supabaseSyncState.isDeletingCloudData) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp,
                                        color = MaterialTheme.colorScheme.error
                                    )
                                } else {
                                    Icon(
                                        imageVector = appIcon(AppIconRole.DELETE),
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.error.copy(
                                            alpha = if (isBusy) 0.45f else 1f
                                        ),
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (supabaseSyncState.isDeletingCloudData) {
                                        "Deleting Cloud Data..."
                                    } else {
                                        "Delete Uploaded Cloud Data"
                                    },
                                    fontSize = 14.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.error.copy(
                                        alpha = if (isBusy) 0.45f else 1f
                                    )
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = "Erase cloud backups (local stays safe)",
                                    fontSize = 11.5.sp,
                                    color = palette.textSecondary.copy(
                                        alpha = if (isBusy) 0.5f else 1f
                                    ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        // Delete Account Permanently Action Row
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 52.dp)
                                .clickable(enabled = !isBusy) {
                                    deleteDialogStep = 1
                                    deletePasswordInput = ""
                                    showDeletePassword = false
                                    isVerifyingDeletePassword = false
                                    deletePasswordError = null
                                    deleteCountdownSeconds = 5
                                    activeDeleteMode = DestructiveActionMode.ACCOUNT
                                }
                                .padding(horizontal = 20.dp, vertical = 14.dp)
                                .testTag("supabase_delete_account_button"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(CircleShape)
                                    .background(
                                        MaterialTheme.colorScheme.error.copy(
                                            alpha = if (isBusy) 0.06f else 0.12f
                                        )
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                if (supabaseSyncState.isDeletingAccount) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp,
                                        color = MaterialTheme.colorScheme.error
                                    )
                                } else {
                                    Icon(
                                        imageVector = appIcon(AppIconRole.WARNING),
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.error.copy(
                                            alpha = if (isBusy) 0.45f else 1f
                                        ),
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (supabaseSyncState.isDeletingAccount) {
                                        "Deleting My Data..."
                                    } else {
                                        "Delete My Data"
                                    },
                                    fontSize = 14.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.error.copy(
                                        alpha = if (isBusy) 0.45f else 1f
                                    )
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = "Permanently remove account & cloud data",
                                    fontSize = 11.5.sp,
                                    color = palette.textSecondary.copy(
                                        alpha = if (isBusy) 0.5f else 1f
                                    ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        // Clean Dedicated Sign Out Footer Action (opens confirmation dialog)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 52.dp)
                                .clickable(enabled = !isBusy) { showSignOutConfirmDialog = true }
                                .padding(horizontal = 20.dp, vertical = 14.dp)
                                .testTag("supabase_signout_button"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = appIcon(AppIconRole.EXTERNAL_PLAYER),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error.copy(alpha = if (isBusy) 0.45f else 1f),
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Sign Out",
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.error.copy(alpha = if (isBusy) 0.45f else 1f)
                            )
                        }
                    }
                } else {
                    // --- PURE SIGN IN (Username or Email) / CREATE ACCOUNT (Unique Username + Email) ---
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
                            .animateContentSize(
                                animationSpec = spring(
                                    dampingRatio = Spring.DampingRatioNoBouncy,
                                    stiffness = Spring.StiffnessMediumLow
                                )
                            )
                            .padding(22.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        // Editorial Header with smooth directional slide + fade
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(RoundedCornerShape(15.dp))
                                    .background(accent.copy(alpha = 0.14f)),
                                contentAlignment = Alignment.Center
                            ) {
                                AnimatedContent(
                                    targetState = isSignUpMode,
                                    transitionSpec = {
                                        (fadeIn(tween(220)) + slideInVertically { if (targetState) it / 3 else -it / 3 })
                                            .togetherWith(fadeOut(tween(150)) + slideOutVertically { if (targetState) -it / 3 else it / 3 })
                                    },
                                    label = "auth_header_icon"
                                ) { signUp ->
                                    Icon(
                                        imageVector = appIcon(if (signUp) AppIconRole.ADD else AppIconRole.ACTOR),
                                        contentDescription = null,
                                        tint = accent,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(14.dp))
                            AnimatedContent(
                                targetState = isSignUpMode,
                                transitionSpec = {
                                    (fadeIn(tween(240)) + slideInVertically { if (targetState) it / 4 else -it / 4 })
                                        .togetherWith(fadeOut(tween(150)) + slideOutVertically { if (targetState) -it / 4 else it / 4 })
                                },
                                label = "auth_header_copy",
                                modifier = Modifier.weight(1f)
                            ) { signUp ->
                                Column {
                                    Text(
                                        text = if (signUp) "Create Account" else "Sign In",
                                        fontSize = 18.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = palette.textPrimary
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = if (signUp) {
                                            "Choose a unique username to back up your vault"
                                        } else {
                                            "Sign in with your username or email"
                                        },
                                        fontSize = 12.5.sp,
                                        color = palette.textSecondary
                                    )
                                }
                            }
                        }

                        // Auth Inputs
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            // Sign Up ONLY: Unique Username field + live availability status
                            AnimatedVisibility(
                                visible = isSignUpMode,
                                enter = expandVertically() + fadeIn(),
                                exit = shrinkVertically() + fadeOut()
                            ) {
                                val trimmedU = signupUsernameInput.trim()
                                val hasFormatIssue = trimmedU.isNotEmpty() && cleanSignUpUsername == null
                                val isTaken = isUsernameAvailable == false
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    OutlinedTextField(
                                        value = signupUsernameInput,
                                        onValueChange = { signupUsernameInput = it.replace(" ", "") },
                                        label = { Text("Username", fontSize = 13.sp) },
                                        placeholder = { Text("alex_99", fontSize = 13.sp) },
                                        singleLine = true,
                                        isError = hasFormatIssue || isTaken,
                                        leadingIcon = {
                                            Icon(
                                                imageVector = appIcon(AppIconRole.ACTOR),
                                                contentDescription = null,
                                                tint = if (hasFormatIssue || isTaken) MaterialTheme.colorScheme.error else accent,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        },
                                        trailingIcon = {
                                            when {
                                                isCheckingUsernameAvailability -> {
                                                    CircularProgressIndicator(
                                                        modifier = Modifier.size(16.dp),
                                                        strokeWidth = 2.dp,
                                                        color = accent
                                                    )
                                                }
                                                isUsernameAvailable == true -> {
                                                    Icon(
                                                        imageVector = appIcon(AppIconRole.CHECK_CIRCLE),
                                                        contentDescription = "Username available",
                                                        tint = greenColor,
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                }
                                                isTaken || hasFormatIssue -> {
                                                    Icon(
                                                        imageVector = appIcon(AppIconRole.ERROR),
                                                        contentDescription = "Username unavailable",
                                                        tint = MaterialTheme.colorScheme.error,
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                }
                                            }
                                        },
                                        keyboardOptions = KeyboardOptions(
                                            keyboardType = KeyboardType.Ascii,
                                            imeAction = ImeAction.Next
                                        ),
                                        colors = inputColors,
                                        shape = RoundedCornerShape(16.dp),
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
                                            val hintColor = when {
                                                hasFormatIssue || isTaken -> MaterialTheme.colorScheme.error
                                                isUsernameAvailable == true -> greenColor
                                                else -> palette.textSecondary
                                            }
                                            Text(
                                                text = hintText,
                                                fontSize = 11.5.sp,
                                                color = hintColor,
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
                                    label = { Text("Email address", fontSize = 13.sp) },
                                    placeholder = { Text("you@example.com", fontSize = 13.sp) },
                                    singleLine = true,
                                    leadingIcon = {
                                        Icon(
                                            imageVector = appIcon(AppIconRole.URL_LINK),
                                            contentDescription = null,
                                            tint = accent,
                                            modifier = Modifier.size(19.dp)
                                        )
                                    },
                                    keyboardOptions = KeyboardOptions(
                                        keyboardType = KeyboardType.Email,
                                        imeAction = ImeAction.Next
                                    ),
                                    colors = inputColors,
                                    shape = RoundedCornerShape(16.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("supabase_email_input")
                                )
                            } else {
                                OutlinedTextField(
                                    value = identifierInput,
                                    onValueChange = { identifierInput = it },
                                    label = { Text("Username or email", fontSize = 13.sp) },
                                    placeholder = { Text("username or you@example.com", fontSize = 13.sp) },
                                    singleLine = true,
                                    leadingIcon = {
                                        Icon(
                                            imageVector = appIcon(AppIconRole.ACTOR),
                                            contentDescription = null,
                                            tint = accent,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    },
                                    keyboardOptions = KeyboardOptions(
                                        keyboardType = KeyboardType.Email,
                                        imeAction = ImeAction.Next
                                    ),
                                    colors = inputColors,
                                    shape = RoundedCornerShape(16.dp),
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
                                    label = { Text("Password", fontSize = 13.sp) },
                                    placeholder = {
                                        Text(
                                            if (isSignUpMode) "At least 6 characters" else "Enter your password",
                                            fontSize = 13.sp
                                        )
                                    },
                                    singleLine = true,
                                    leadingIcon = {
                                        Icon(
                                            imageVector = appIcon(AppIconRole.KEY),
                                            contentDescription = null,
                                            tint = accent,
                                            modifier = Modifier.size(20.dp)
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
                                                imageVector = appIcon(if (showPassword) AppIconRole.VISIBILITY_OFF else AppIconRole.VISIBILITY),
                                                contentDescription = if (showPassword) "Hide password" else "Show password",
                                                tint = palette.textSecondary
                                            )
                                        }
                                    },
                                    colors = inputColors,
                                    shape = RoundedCornerShape(16.dp),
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

                            // Smooth password requirement hint in Create Account mode
                            AnimatedVisibility(
                                visible = isSignUpMode,
                                enter = expandVertically() + fadeIn(),
                                exit = shrinkVertically() + fadeOut()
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
                                        tint = if (meetsMinLen) greenColor else palette.textMuted,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = "Minimum 6 characters",
                                        fontSize = 11.5.sp,
                                        color = if (meetsMinLen) greenColor else palette.textSecondary
                                    )
                                }
                            }
                        }

                        // Primary Submit Button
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
                                .height(52.dp)
                                .testTag("supabase_auth_submit_button"),
                            shape = RoundedCornerShape(16.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = accent)
                        ) {
                            if (supabaseSyncState.isLoadingAuth) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = Color.White
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = if (isSignUpMode) "Creating Account..." else "Signing In...",
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 14.5.sp,
                                    color = Color.White
                                )
                            } else {
                                AnimatedContent(
                                    targetState = isSignUpMode,
                                    transitionSpec = {
                                        (fadeIn(tween(200)) + slideInVertically { if (targetState) it / 3 else -it / 3 })
                                            .togetherWith(fadeOut(tween(140)) + slideOutVertically { if (targetState) -it / 3 else it / 3 })
                                    },
                                    label = "auth_cta_label"
                                ) { signUp ->
                                    Text(
                                        text = if (signUp) "Create Account" else "Sign In",
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 14.5.sp,
                                        color = Color.White
                                    )
                                }
                            }
                        }

                        // Smooth Bottom Mode Switcher ("Don't have an account yet? Create Account" / "Already have an account? Sign In")
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            AnimatedContent(
                                targetState = isSignUpMode,
                                transitionSpec = {
                                    (fadeIn(tween(220)) + slideInVertically { if (targetState) it / 3 else -it / 3 })
                                        .togetherWith(fadeOut(tween(140)) + slideOutVertically { if (targetState) -it / 3 else it / 3 })
                                },
                                label = "auth_bottom_mode_switch"
                            ) { signUp ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.Center,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = if (signUp) "Already have an account?" else "Don't have an account yet?",
                                        fontSize = 12.5.sp,
                                        color = palette.textSecondary
                                    )
                                    TextButton(
                                        onClick = {
                                            isSignUpMode = !signUp
                                            onClearSupabaseStatus()
                                        },
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                        modifier = Modifier.testTag(
                                            if (signUp) "supabase_tab_signin" else "supabase_tab_signup"
                                        )
                                    ) {
                                        Text(
                                            text = if (signUp) "Sign In" else "Create Account",
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = accent
                                        )
                                    }
                                }
                            }

                            AnimatedVisibility(
                                visible = !isConfirmCardVisible,
                                enter = expandVertically() + fadeIn(tween(180)),
                                exit = shrinkVertically() + fadeOut(tween(120))
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.Center,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Have a verification code?",
                                        fontSize = 12.sp,
                                        color = palette.textMuted
                                    )
                                    TextButton(
                                        onClick = { showManualVerifyBox = true },
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                        modifier = Modifier.testTag("supabase_show_verify_box_button")
                                    ) {
                                        Text(
                                            text = "Verify email",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = accent
                                        )
                                    }
                                }
                            }
                        }

                        // Email Confirmation Card
                        AnimatedVisibility(
                            visible = isConfirmCardVisible,
                            enter = expandVertically() + fadeIn(),
                            exit = shrinkVertically() + fadeOut()
                        ) {
                            val targetEmail = supabaseSyncState.pendingConfirmationEmail.ifBlank {
                                if (isSignUpMode) {
                                    emailInput.trim()
                                } else {
                                    identifierInput.trim().takeIf { it.contains("@") }.orEmpty()
                                }
                            }
                            val canConfirmSignIn = !supabaseSyncState.isLoadingAuth &&
                                targetEmail.isNotBlank() &&
                                (passwordInput.isNotBlank() || supabaseSyncState.hasPendingConfirmationPassword)

                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = subtleSurfaceColor,
                                border = BorderStroke(1.dp, accent.copy(alpha = 0.35f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Icon(
                                                imageVector = appIcon(AppIconRole.CHECK_CIRCLE),
                                                contentDescription = null,
                                                tint = accent,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Text(
                                                text = "Email Confirmation",
                                                fontSize = 14.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = palette.textPrimary
                                            )
                                        }
                                        IconButton(
                                            onClick = {
                                                showManualVerifyBox = false
                                                onSupabaseDismissConfirmation()
                                            },
                                            modifier = Modifier.size(40.dp)
                                        ) {
                                            Icon(
                                                imageVector = appIcon(AppIconRole.CANCEL_CLOSE),
                                                contentDescription = "Dismiss confirmation card",
                                                tint = palette.textSecondary,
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
                                        fontSize = 12.sp,
                                        lineHeight = 17.sp,
                                        color = palette.textSecondary
                                    )

                                    if (passwordInput.isBlank() && !supabaseSyncState.hasPendingConfirmationPassword) {
                                        Text(
                                            text = "Enter your password above to use 'I Confirmed My Email'.",
                                            fontSize = 11.5.sp,
                                            color = accent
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
                                        shape = RoundedCornerShape(12.dp),
                                        colors = ButtonDefaults.buttonColors(containerColor = greenColor)
                                    ) {
                                        Icon(
                                            imageVector = appIcon(AppIconRole.CHECK),
                                            contentDescription = null,
                                            tint = Color.White,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = "I Confirmed My Email",
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 13.sp,
                                            color = Color.White
                                        )
                                    }

                                    // 6-Digit OTP Code Row (natural 56dp height, no text clipping)
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        OutlinedTextField(
                                            value = otpCodeInput,
                                            onValueChange = { otpCodeInput = it.filter { ch -> ch.isDigit() }.take(8) },
                                            placeholder = { Text("6-digit code", fontSize = 13.sp) },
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
                                            colors = inputColors,
                                            shape = RoundedCornerShape(12.dp),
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
                                            shape = RoundedCornerShape(12.dp),
                                            colors = ButtonDefaults.buttonColors(containerColor = accent)
                                        ) {
                                            Text(
                                                "Verify",
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = Color.White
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
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Medium,
                                                color = accent
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // Status Message (shown for errors or non-redundant auth updates)
                        val showStatusMsg = !supabaseSyncState.statusMessage.isNullOrBlank() &&
                            (!isConfirmCardVisible || supabaseSyncState.isError || supabaseSyncState.statusMessage.orEmpty().contains("resent", ignoreCase = true))

                        AnimatedVisibility(
                            visible = showStatusMsg,
                            enter = expandVertically() + fadeIn(),
                            exit = shrinkVertically() + fadeOut()
                        ) {
                            val isErr = supabaseSyncState.isError
                            val statusColor = if (isErr) MaterialTheme.colorScheme.error else greenColor
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = statusColor.copy(alpha = 0.10f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                                ) {
                                    Icon(
                                        imageVector = appIcon(
                                            if (isErr) AppIconRole.ERROR else AppIconRole.CHECK_CIRCLE
                                        ),
                                        contentDescription = null,
                                        tint = statusColor,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = supabaseSyncState.statusMessage.orEmpty(),
                                        fontSize = 12.sp,
                                        lineHeight = 16.sp,
                                        color = statusColor
                                    )
                                }
                            }
                        }
                    }
                }
                }
            }
        }

        // =====================================================================
        // SECTION 2: LOCAL BACKUP
        // =====================================================================
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SettingsSectionHeader(text = "Local Backup")

            AutoLocalBackupCard(
                state = autoLocalBackupState,
                onSelectFolder = onSelectAutoBackupFolder,
                onToggleEnabled = onToggleAutoLocalBackup,
                onBackupNow = onRunAutoLocalBackupNow,
                onQuickRestore = onQuickRestoreLocalBackup,
                onRefreshState = onRefreshAutoLocalBackupState
            )

            GroupedCard {
                // Export Local File Row
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(enabled = !isExporting && !isImporting) {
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
                        .testTag("local_export_button")
                        .padding(horizontal = 20.dp, vertical = 16.dp)
                ) {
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
                                    .background(accent.copy(alpha = 0.14f)),
                                contentAlignment = Alignment.Center
                            ) {
                                if (isExporting) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp,
                                        color = accent
                                    )
                                } else {
                                    Icon(
                                        imageVector = appIcon(AppIconRole.FILE_DOWNLOAD),
                                        contentDescription = null,
                                        tint = accent,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.width(14.dp))

                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Export Backup File",
                                    style = MaterialTheme.typography.bodyLarge.copy(
                                        fontWeight = FontWeight.Medium,
                                        fontSize = 15.sp
                                    ),
                                    color = palette.textPrimary
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = "Save a compressed JSON file to your device",
                                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                                    color = palette.textSecondary
                                )
                            }
                        }

                        Icon(
                            imageVector = appIcon(AppIconRole.CHEVRON_FORWARD),
                            contentDescription = "Export",
                            tint = palette.textMuted,
                            modifier = Modifier.size(16.dp)
                        )
                    }

                    AnimatedVisibility(
                        visible = !exportStatusMessage.isNullOrBlank(),
                        enter = expandVertically() + fadeIn(),
                        exit = shrinkVertically() + fadeOut()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.padding(top = 10.dp)
                        ) {
                            Icon(
                                imageVector = appIcon(
                                    if (isExportError) AppIconRole.ERROR else AppIconRole.CHECK_CIRCLE
                                ),
                                contentDescription = null,
                                tint = if (isExportError) MaterialTheme.colorScheme.error else greenColor,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = exportStatusMessage.orEmpty(),
                                fontSize = 12.sp,
                                color = if (isExportError) MaterialTheme.colorScheme.error else greenColor
                            )
                        }
                    }
                }

                SettingsDivider()

                // Import Local File Row
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(enabled = !isExporting && !isImporting) {
                            isImporting = true
                            importLauncher.launch(arrayOf("application/json", "text/*", "*/*"))
                        }
                        .testTag("local_import_button")
                        .padding(horizontal = 20.dp, vertical = 16.dp)
                ) {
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
                                    .background(accent.copy(alpha = 0.14f)),
                                contentAlignment = Alignment.Center
                            ) {
                                if (isImporting) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp,
                                        color = accent
                                    )
                                } else {
                                    Icon(
                                        imageVector = appIcon(AppIconRole.FILE_UPLOAD),
                                        contentDescription = null,
                                        tint = accent,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.width(14.dp))

                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Import Backup File",
                                    style = MaterialTheme.typography.bodyLarge.copy(
                                        fontWeight = FontWeight.Medium,
                                        fontSize = 15.sp
                                    ),
                                    color = palette.textPrimary
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = "Restore scenes, actors and settings from file",
                                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                                    color = palette.textSecondary
                                )
                            }
                        }

                        Icon(
                            imageVector = appIcon(AppIconRole.CHEVRON_FORWARD),
                            contentDescription = "Import",
                            tint = palette.textMuted,
                            modifier = Modifier.size(16.dp)
                        )
                    }

                    AnimatedVisibility(
                        visible = !importStatusMessage.isNullOrBlank(),
                        enter = expandVertically() + fadeIn(),
                        exit = shrinkVertically() + fadeOut()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.padding(top = 10.dp)
                        ) {
                            Icon(
                                imageVector = appIcon(
                                    if (isImportError) AppIconRole.ERROR else AppIconRole.CHECK_CIRCLE
                                ),
                                contentDescription = null,
                                tint = if (isImportError) MaterialTheme.colorScheme.error else greenColor,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = importStatusMessage.orEmpty(),
                                fontSize = 12.sp,
                                color = if (isImportError) MaterialTheme.colorScheme.error else greenColor
                            )
                        }
                    }
                }
            }
        }
    }
}
