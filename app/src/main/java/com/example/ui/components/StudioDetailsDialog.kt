package com.example.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.local.entity.StudioEntity
import com.example.ui.theme.LocalAccentColor
import com.example.ui.theme.LocalBetaTestPrivacy
import com.example.ui.theme.LocalVaultPalette
import com.example.ui.theme.icons.AppIconRole
import com.example.ui.theme.icons.appIcon
import com.example.ui.theme.privacyImageBlur
import java.util.Locale

@Composable
fun StudioDetailsDialog(
    studio: StudioEntity,
    existingNames: List<String> = emptyList(),
    showDeleteOption: Boolean = true,
    onDismiss: () -> Unit,
    onSave: (StudioEntity) -> Unit,
    onDeleteCascade: (String) -> Unit
) {
    var isAdjustMode by remember { mutableStateOf(false) }
    var confirmDeleteStudio by remember { mutableStateOf(false) }

    var editedName by remember(studio.id) { mutableStateOf(studio.name) }
    var editedLogoUrl by remember(studio.id) { mutableStateOf(studio.logoUrl ?: "") }

    val currentPreviewLogoUrl = editedLogoUrl.trim().ifBlank { studio.logoUrl ?: "" }
    val autoResolution = rememberResolvedStudioCircleBackground(
        logoUrl = currentPreviewLogoUrl,
        fallbackDrawableRes = if (currentPreviewLogoUrl.isBlank() && editedName.trim().equals("SexMex", ignoreCase = true)) R.drawable.ic_sexmex else null,
        manualBgColorHex = null
    )
    val autoColor = autoResolution.autoColor
    val autoFraction = remember(autoColor) {
        StudioLogoContrastAnalyzer.colorToGrayFraction(autoColor)
    }
    val autoHexString = remember(autoColor) {
        StudioLogoContrastAnalyzer.colorToHex(autoColor)
    }

    val initialFraction = remember(studio.id, studio.logoBgColor, autoFraction) {
        val bg = studio.logoBgColor
        if (!bg.isNullOrBlank()) {
            try {
                val parsed = android.graphics.Color.parseColor(bg)
                val r = android.graphics.Color.red(parsed)
                val g = android.graphics.Color.green(parsed)
                val b = android.graphics.Color.blue(parsed)
                ((r + g + b) / 3f) / 255f
            } catch (_: Exception) {
                autoFraction
            }
        } else {
            autoFraction
        }
    }
    var gradientFraction by remember(studio.id, studio.logoBgColor) { mutableFloatStateOf(initialFraction) }
    var isCustomBgEnabled by remember(studio.id, studio.logoBgColor) { mutableStateOf(!studio.logoBgColor.isNullOrBlank()) }

    LaunchedEffect(autoFraction, isCustomBgEnabled) {
        if (!isCustomBgEnabled) {
            gradientFraction = autoFraction
        }
    }

    val isDuplicateName = remember(editedName, existingNames, studio.name) {
        val trimmed = editedName.trim()
        trimmed.isNotEmpty() &&
            !trimmed.equals(studio.name, ignoreCase = true) &&
            existingNames.any { it.equals(trimmed, ignoreCase = true) }
    }

    val palette = LocalVaultPalette.current
    val accent = LocalAccentColor.current
    val isLight = isAppLightTheme()
    val circleBorderColor = if (isLight) Color.Black else Color.White
    val isBetaTestStudio = LocalBetaTestPrivacy.current

    val currentGray = (gradientFraction * 255).toInt().coerceIn(0, 255)
    val currentBgColor = if (isCustomBgEnabled) Color(currentGray, currentGray, currentGray) else autoColor
    val hexString = String.format(Locale.US, "#%02X%02X%02X", currentGray, currentGray, currentGray)

    androidx.compose.ui.window.Dialog(
        onDismissRequest = {
            if (isAdjustMode) isAdjustMode = false else onDismiss()
        },
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .padding(horizontal = 24.dp)
                .widthIn(max = 420.dp)
                .fillMaxWidth()
                .vaultTopGlow(),
            shape = VaultDialogShape,
            color = palette.dialogBg,
            tonalElevation = 8.dp
        ) {
            AnimatedContent(
                targetState = isAdjustMode,
                transitionSpec = {
                    (fadeIn(
                        tween(
                            durationMillis = 220,
                            delayMillis = 40,
                            easing = FastOutSlowInEasing
                        )
                    ) togetherWith fadeOut(
                        tween(
                            durationMillis = 140,
                            easing = FastOutSlowInEasing
                        )
                    )).using(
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
                label = "studio_details_dialog_step"
            ) { adjustMode ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 22.dp, vertical = 20.dp)
                ) {
                    if (!adjustMode) {
                        // Details Header
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Studio Details",
                                color = palette.textPrimary,
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.titleLarge
                            )
                            IconButton(
                                onClick = { isAdjustMode = true },
                                modifier = Modifier.testTag("adjust_studio_bg_button")
                            ) {
                                Icon(
                                    imageVector = appIcon(AppIconRole.BRUSH_ADJUST),
                                    contentDescription = "Adjust Logo Background",
                                    tint = accent
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        // Details Body
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            SceneInputField(
                                value = editedName,
                                onValueChange = { editedName = it },
                                placeholder = "Name",
                                readOnly = false,
                                trailingIcon = {
                                    PasteTrailingIcon(onPaste = { editedName = it })
                                },
                                backgroundColor = palette.cardBg,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("studio_name_static_input")
                            )
                            if (isDuplicateName) {
                                Text(
                                    text = "A studio with this name already exists",
                                    color = MaterialTheme.colorScheme.error,
                                    fontSize = 12.sp
                                )
                            }

                            SceneInputField(
                                value = editedLogoUrl,
                                onValueChange = { editedLogoUrl = it },
                                placeholder = "Image URL",
                                readOnly = false,
                                trailingIcon = {
                                    PasteTrailingIcon(onPaste = { editedLogoUrl = it })
                                },
                                backgroundColor = palette.cardBg,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("studio_image_static_input")
                            )

                            if (showDeleteOption) {
                                if (!confirmDeleteStudio) {
                                    Button(
                                        onClick = { confirmDeleteStudio = true },
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.12f),
                                            contentColor = MaterialTheme.colorScheme.error
                                        ),
                                        shape = CircleShape,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(48.dp)
                                            .testTag("delete_studio_cascade_button")
                                    ) {
                                        Icon(
                                            imageVector = appIcon(AppIconRole.DELETE),
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Text(
                                            "Delete Studio Scene",
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                } else {
                                    Card(
                                        colors = CardDefaults.cardColors(
                                            containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.12f)
                                        ),
                                        shape = RoundedCornerShape(24.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(14.dp),
                                            verticalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            Text(
                                                text = "Delete '${studio.name}' and all associated scenes without exception?",
                                                fontSize = 13.sp,
                                                color = MaterialTheme.colorScheme.error,
                                                fontWeight = FontWeight.Medium
                                            )
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.End,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                TextButton(
                                                    onClick = { confirmDeleteStudio = false },
                                                    shape = CircleShape
                                                ) {
                                                    Text("Cancel", color = palette.textSecondary)
                                                }
                                                Spacer(Modifier.width(6.dp))
                                                Button(
                                                    onClick = {
                                                        confirmDeleteStudio = false
                                                        onDeleteCascade(studio.id)
                                                    },
                                                    colors = ButtonDefaults.buttonColors(
                                                        containerColor = MaterialTheme.colorScheme.error
                                                    ),
                                                    shape = CircleShape
                                                ) {
                                                    Text("Confirm Delete", color = Color.White)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(20.dp))

                        // Details Footer
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TextButton(
                                onClick = onDismiss,
                                shape = CircleShape
                            ) {
                                Text("Close", color = palette.textSecondary)
                            }
                            Spacer(modifier = Modifier.width(6.dp))
                            Button(
                                onClick = {
                                    val finalHex = if (isCustomBgEnabled) hexString else null
                                    onSave(
                                        studio.copy(
                                            name = editedName.trim().ifBlank { studio.name },
                                            logoUrl = editedLogoUrl.trim().ifEmpty { null },
                                            logoBgColor = finalHex
                                        )
                                    )
                                    onDismiss()
                                },
                                enabled = editedName.isNotBlank() && !isDuplicateName,
                                colors = ButtonDefaults.buttonColors(containerColor = accent),
                                shape = CircleShape,
                                modifier = Modifier.testTag("studio_details_save_button")
                            ) {
                                Text("Save", fontWeight = FontWeight.Bold)
                            }
                        }
                    } else {
                        // Adjust Logo Background Header (clean, no header Auto pill)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(42.dp)
                                    .clip(CircleShape)
                                    .background(palette.surface)
                                    .testTag("adjust_logo_bg_back_button")
                                    .clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null,
                                        onClick = { isAdjustMode = false }
                                    )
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
                                text = "Logo Background",
                                color = palette.textPrimary,
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.titleLarge
                            )
                        }

                        Spacer(modifier = Modifier.height(16.dp))

                        // Inline Adjust Studio Background View
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 360.dp)
                                .verticalScroll(rememberScrollState()),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(160.dp)
                                    .shadow(3.dp, CircleShape)
                                    .clip(CircleShape)
                                    .background(currentBgColor),
                                contentAlignment = Alignment.Center
                            ) {
                                if (currentPreviewLogoUrl.isNotBlank()) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .clip(CircleShape)
                                            .padding(20.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        AsyncImage(
                                            model = currentPreviewLogoUrl,
                                            contentDescription = studio.name,
                                            contentScale = ContentScale.Fit,
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .privacyImageBlur(isBetaTestStudio)
                                        )
                                        if (isBetaTestStudio) {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .background(PrivacyScrim)
                                            )
                                        }
                                    }
                                } else {
                                    Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                                        Icon(
                                            imageVector = appIcon(AppIconRole.STUDIO),
                                            contentDescription = null,
                                            tint = palette.textMuted,
                                            modifier = Modifier.size(64.dp)
                                        )
                                    }
                                }

                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .border(2.5.dp, circleBorderColor, CircleShape)
                                )
                            }

                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Background Color",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = palette.textPrimary
                                    )
                                    Text(
                                        text = if (isCustomBgEnabled) hexString else "Auto ($autoHexString)",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = accent
                                    )
                                }

                                GradientSlider(
                                    value = gradientFraction,
                                    onValueChange = {
                                        gradientFraction = it
                                        isCustomBgEnabled = true
                                    },
                                    currentColor = currentBgColor
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(22.dp))

                        // Adjust Mode Footer: Text-only Auto on bottom-left, Back + Save on bottom-right
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TextButton(
                                onClick = {
                                    isCustomBgEnabled = false
                                    gradientFraction = autoFraction
                                },
                                shape = CircleShape,
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                                modifier = Modifier.testTag("studio_details_auto_bg_button")
                            ) {
                                Text(
                                    text = "Auto",
                                    color = if (!isCustomBgEnabled) accent else palette.textSecondary,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 14.sp
                                )
                            }

                            Spacer(modifier = Modifier.weight(1f))

                            TextButton(
                                onClick = { isAdjustMode = false },
                                shape = CircleShape
                            ) {
                                Text("Back", color = palette.textSecondary)
                            }

                            Spacer(modifier = Modifier.width(6.dp))

                            Button(
                                onClick = {
                                    val finalHex = if (isCustomBgEnabled) hexString else null
                                    onSave(
                                        studio.copy(
                                            name = editedName.trim().ifBlank { studio.name },
                                            logoUrl = editedLogoUrl.trim().ifEmpty { null },
                                            logoBgColor = finalHex
                                        )
                                    )
                                    onDismiss()
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = accent),
                                shape = CircleShape,
                                modifier = Modifier.testTag("studio_adjust_save_button")
                            ) {
                                Text("Save", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }
    }
}
