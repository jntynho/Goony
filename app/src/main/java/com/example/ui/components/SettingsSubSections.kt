package com.example.ui.components

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.data.local.entity.SettingsEntity
import com.example.network.AppLanguageOption
import com.example.network.GoogleTranslateService
import com.example.ui.SettingsSection
import com.example.ui.theme.LocalAccentColor
import com.example.ui.theme.LocalVaultPalette
import com.example.ui.theme.VaultPalette
import com.example.ui.theme.icons.AppIconRole
import com.example.ui.theme.icons.appIcon

@Composable
fun SettingsMainMenu(
    modifier: Modifier = Modifier,
    currentSettings: SettingsEntity,
    supabaseSyncState: com.example.ui.SupabaseSyncUiState = com.example.ui.SupabaseSyncUiState(),
    onNavigateTo: (SettingsSection) -> Unit
) {
    val accent = LocalAccentColor.current
    val surfaces = rememberDshSurfaceTokens()

    val profileTitle = remember(supabaseSyncState.isAuthenticated, supabaseSyncState.username) {
        if (supabaseSyncState.isAuthenticated) {
            supabaseSyncState.username.trim().ifBlank { "Profile" }
        } else {
            "Profile"
        }
    }

    val profileSubtitle = remember(
        supabaseSyncState.isAuthenticated,
        supabaseSyncState.email,
        supabaseSyncState.awaitingEmailConfirmation
    ) {
        when {
            supabaseSyncState.isAuthenticated ->
                supabaseSyncState.email.trim().ifBlank { "Cloud Vault & Backup" }
            supabaseSyncState.awaitingEmailConfirmation ->
                "Pending email confirmation"
            else -> "Account sign-in, cloud sync & backup"
        }
    }

    val profileFooterText = remember(
        supabaseSyncState.isAuthenticated,
        supabaseSyncState.uploadedCompressedBytes,
        supabaseSyncState.awaitingEmailConfirmation
    ) {
        when {
            supabaseSyncState.isAuthenticated -> {
                if (supabaseSyncState.uploadedCompressedBytes > 0) {
                    "Cloud Vault synced • ${com.example.util.CloudBackupCodec.formatByteSize(supabaseSyncState.uploadedCompressedBytes)}"
                } else {
                    "Cloud Vault connected • Ready to sync"
                }
            }
            supabaseSyncState.awaitingEmailConfirmation -> "Awaiting email verification"
            else -> "Local storage only • Tap to sign in"
        }
    }

    val profileFooterDotColor = when {
        supabaseSyncState.isAuthenticated ->
            if (surfaces.isLight) DshIdentityTints.LightSuccess else DshIdentityTints.DarkSuccess
        supabaseSyncState.awaitingEmailConfirmation ->
            if (surfaces.isLight) DshIdentityTints.LightWarning else DshIdentityTints.DarkWarning
        else -> surfaces.textTertiary.copy(alpha = 0.55f)
    }

    Column(
        modifier = modifier.padding(horizontal = DshSettingsTokens.PageGutter),
        verticalArrangement = Arrangement.spacedBy(DshSettingsTokens.GroupSpacing)
    ) {
        // 1. Top Profile OverviewCard (exact dsh-Go OverviewCard + OverviewFooter)
        SettingsOverviewCard(
            title = profileTitle,
            subtitle = profileSubtitle,
            footerText = profileFooterText,
            footerDotColor = profileFooterDotColor,
            fallbackIcon = appIcon(AppIconRole.ACTOR),
            avatarUrl = if (supabaseSyncState.isAuthenticated) supabaseSyncState.avatarUrl else null,
            avatarPosX = supabaseSyncState.avatarPosX,
            avatarPosY = supabaseSyncState.avatarPosY,
            avatarZoom = supabaseSyncState.avatarZoom,
            tintIndex = DshSettingsHues.PROFILE,
            onClick = { onNavigateTo(SettingsSection.PROFILE) },
            modifier = Modifier.testTag("settings_profile_row")
        )

        // 2. Appearance & Content Group (Sky Blue hue)
        Column {
            SettingsSectionHeader(text = "Appearance & Content")
            GroupedCard {
                SettingsRow(
                    title = "Display",
                    subtitle = "Theme, accent & display options",
                    iconRole = AppIconRole.SETTINGS_DISPLAY,
                    tintIndex = DshSettingsHues.APPEARANCE,
                    tinted = true,
                    trailing = { SettingsNavigationChevron() },
                    onClick = { onNavigateTo(SettingsSection.DISPLAY) }
                )
                SettingsDivider()
                SettingsRow(
                    title = "Captions",
                    subtitle = if (currentSettings.enableSubtitleCat) {
                        "SubtitleCat • ${GoogleTranslateService.getLanguageShortName(currentSettings.preferredCaptionLang)}"
                    } else {
                        "SubtitleCat & description translation"
                    },
                    iconRole = AppIconRole.SETTINGS_CAPTIONS,
                    tintIndex = DshSettingsHues.APPEARANCE,
                    tinted = true,
                    trailing = { SettingsNavigationChevron() },
                    onClick = { onNavigateTo(SettingsSection.CAPTIONS) },
                    modifier = Modifier.testTag("settings_captions_row")
                )
                SettingsDivider()
                SettingsRow(
                    title = "Catalogues Management",
                    subtitle = "Reorder home screen carousels",
                    iconRole = AppIconRole.SETTINGS_CATALOGUES,
                    tintIndex = DshSettingsHues.APPEARANCE,
                    tinted = true,
                    trailing = { SettingsNavigationChevron() },
                    onClick = { onNavigateTo(SettingsSection.CATALOGUES_MANAGEMENT) }
                )
            }
        }

        // 3. Privacy & Alerts Group (Moss Green hue)
        Column {
            SettingsSectionHeader(text = "Privacy & Alerts")
            GroupedCard {
                SettingsRow(
                    title = "Privacy",
                    subtitle = "Passcode lock & content privacy blur",
                    iconRole = AppIconRole.SETTINGS_PRIVACY,
                    tintIndex = DshSettingsHues.PRIVACY,
                    tinted = true,
                    trailing = { SettingsNavigationChevron() },
                    onClick = { onNavigateTo(SettingsSection.PRIVACY) }
                )
                SettingsDivider()
                SettingsRow(
                    title = "Notifications",
                    subtitle = "Permissions, alerts & background sync",
                    iconRole = AppIconRole.NOTIFICATION,
                    tintIndex = DshSettingsHues.PRIVACY,
                    tinted = true,
                    trailing = { SettingsNavigationChevron() },
                    onClick = { onNavigateTo(SettingsSection.NOTIFICATIONS) }
                )
                SettingsDivider()
                SettingsRow(
                    title = "Filter",
                    subtitle = if (currentSettings.blockedStudioNames.isNotEmpty()) {
                        "${currentSettings.blockedStudioNames.size} studio(s) blocked"
                    } else {
                        "Blocked studios & content filters"
                    },
                    iconRole = AppIconRole.SETTINGS_FILTER,
                    tintIndex = DshSettingsHues.PRIVACY,
                    tinted = true,
                    trailing = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            if (currentSettings.blockedStudioNames.isNotEmpty()) {
                                Surface(
                                    shape = CircleShape,
                                    color = accent.copy(alpha = 0.14f),
                                    modifier = Modifier.size(22.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(
                                            text = "${currentSettings.blockedStudioNames.size}",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = accent
                                        )
                                    }
                                }
                            }
                            SettingsNavigationChevron()
                        }
                    },
                    onClick = { onNavigateTo(SettingsSection.FILTER) }
                )
            }
        }

        // 4. Services & Tools Group (Lavender hue)
        Column {
            SettingsSectionHeader(text = "Services & Tools")
            GroupedCard {
                SettingsRow(
                    title = "Integrations",
                    subtitle = "Real-Debrid, Torbox, StashDB & Gemini",
                    iconRole = AppIconRole.SETTINGS_INTEGRATIONS,
                    tintIndex = DshSettingsHues.SERVICES,
                    tinted = true,
                    trailing = { SettingsNavigationChevron() },
                    onClick = { onNavigateTo(SettingsSection.INTEGRATIONS) }
                )
                SettingsDivider()
                SettingsRow(
                    title = "Sample Dataset",
                    subtitle = "Demo data for testing",
                    iconRole = AppIconRole.SETTINGS_SAMPLE_DATA,
                    tintIndex = DshSettingsHues.SERVICES,
                    tinted = true,
                    trailing = { SettingsNavigationChevron() },
                    onClick = { onNavigateTo(SettingsSection.SAMPLE_DATA) }
                )
            }
        }
    }
}

@Composable
fun SettingsDisplaySection(
    modifier: Modifier = Modifier,
    themeName: String,
    onThemeChange: (String) -> Unit,
    accentHex: String,
    onAccentChange: (String) -> Unit,
    showManagementCards: Boolean,
    onShowManagementCardsChange: (Boolean) -> Unit,
    adaptiveCoverAspectRatio: Boolean = true,
    onAdaptiveCoverAspectRatioChange: (Boolean) -> Unit = {},
    enableVideoPlayerGestures: Boolean,
    onEnableVideoPlayerGesturesChange: (Boolean) -> Unit,
    lockInlinePlayerPortrait: Boolean = true,
    onLockInlinePlayerPortraitChange: (Boolean) -> Unit = {},
    navBarTransparency: Float = 0.65f,
    onNavBarTransparencyChange: (Float) -> Unit = {},
    navBarBlurDp: Int = 24,
    onNavBarBlurDpChange: (Int) -> Unit = {},
    navBarActiveTabBlurDp: Int = 16,
    onNavBarActiveTabBlurDpChange: (Int) -> Unit = {},
    navBarActiveTabIntensity: Float = 0.6f,
    onNavBarActiveTabIntensityChange: (Float) -> Unit = {},
    edgeEffectEnabled: Boolean = false,
    onEdgeEffectEnabledChange: (Boolean) -> Unit = {},
    iconStyle: String = "OUTLINE",
    onIconStyleChange: (String) -> Unit = {},
    highQualityJavPhotoset: Boolean = false,
    onHighQualityJavPhotosetChange: (Boolean) -> Unit = {}
) {
    val palette = LocalVaultPalette.current
    val accent = LocalAccentColor.current

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(DshSettingsTokens.GroupSpacing)
    ) {
        // 1. Theme & Color Palette Group
        Column {
            SettingsSectionHeader(text = "Theme & Color")
            GroupedCard {
                Column(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Text(
                        "Theme",
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold
                        ),
                        color = palette.textPrimary
                    )

                    NativeThemeSelector(
                        selectedTheme = themeName,
                        onSelectTheme = onThemeChange
                    )
                }

                SettingsDivider(showHairline = true)

                Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                    ColorPalettePicker(
                        selectedId = accentHex,
                        onSelectPalette = onAccentChange
                    )
                }
            }
        }

        // 2. Style & Surfaces Group
        var showIconStyleDialog by remember { mutableStateOf(false) }
        val parsedIconStyleEnum = com.example.ui.theme.icons.AppIconStyle.fromName(iconStyle)
        val activeIconStyleEnum = if (parsedIconStyleEnum == com.example.ui.theme.icons.AppIconStyle.SOLID) {
            com.example.ui.theme.icons.AppIconStyle.OUTLINE
        } else {
            parsedIconStyleEnum
        }

        Column {
            SettingsSectionHeader(text = "Style")
            GroupedCard {
                SettingsRow(
                    title = stringResource(id = R.string.settings_icon_style_title),
                    subtitle = stringResource(id = R.string.settings_icon_style_subtitle),
                    iconRole = AppIconRole.BRUSH_ADJUST,
                    trailing = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = accent.copy(alpha = 0.14f)
                            ) {
                                Text(
                                    text = activeIconStyleEnum.label,
                                    color = accent,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                            SettingsNavigationChevron()
                        }
                    },
                    onClick = { showIconStyleDialog = true },
                    modifier = Modifier.testTag("settings_icon_style_row")
                )

                SettingsDivider()

                SettingsRow(
                    title = "Edge Effect",
                    subtitle = "Add a soft, thin white edge frame around cards",
                    trailing = {
                        Switch(
                            checked = edgeEffectEnabled,
                            onCheckedChange = onEdgeEffectEnabledChange,
                            colors = museSwitchColors(),
                            modifier = Modifier.testTag("edge_effect_switch")
                        )
                    },
                    onClick = { onEdgeEffectEnabledChange(!edgeEffectEnabled) }
                )
            }
        }

        if (showIconStyleDialog) {
            androidx.compose.ui.window.Dialog(
                onDismissRequest = { showIconStyleDialog = false }
            ) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .vaultTopGlow()
                        .testTag("icon_style_picker_dialog"),
                    shape = VaultDialogShape,
                    color = palette.dialogBg,
                    tonalElevation = 8.dp
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(22.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = stringResource(id = R.string.settings_icon_style_title),
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = palette.textPrimary
                            )
                            Text(
                                text = stringResource(id = R.string.settings_icon_style_subtitle),
                                style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
                                color = palette.textSecondary
                            )
                        }

                        IconStyleSelector(
                            selectedStyle = iconStyle,
                            onSelectStyle = { selected ->
                                onIconStyleChange(selected)
                                showIconStyleDialog = false
                            }
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End
                        ) {
                            TextButton(
                                onClick = { showIconStyleDialog = false },
                                shape = CircleShape
                            ) {
                                Text(
                                    text = "Done",
                                    color = accent,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp
                                )
                            }
                        }
                    }
                }
            }
        }

        // 3. Navigation Bar Controls Group
        Column {
            SettingsSectionHeader(text = "Navigation Bar")
            GroupedCard {
                Column(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Text(
                        "Floating glass transparency, blur & density controls",
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.textSecondary
                    )

                    NavBarSliderItem(
                        title = "Transparency",
                        valueDisplay = "${(navBarTransparency * 100).toInt()}%",
                        icon = appIcon(AppIconRole.OPACITY),
                        value = navBarTransparency,
                        valueRange = 0f..1f,
                        onValueChange = { onNavBarTransparencyChange(it.coerceIn(0f, 1f)) },
                        testTag = "navbar_transparency_slider",
                        accent = accent,
                        palette = palette
                    )

                    NavBarSliderItem(
                        title = "Background Blur",
                        valueDisplay = "$navBarBlurDp dp",
                        icon = appIcon(AppIconRole.BLUR),
                        value = navBarBlurDp.toFloat(),
                        valueRange = 0f..40f,
                        onValueChange = { onNavBarBlurDpChange(it.toInt().coerceIn(0, 40)) },
                        testTag = "navbar_blur_slider",
                        accent = accent,
                        palette = palette
                    )

                    NavBarSliderItem(
                        title = "Active Tab Blur",
                        valueDisplay = "$navBarActiveTabBlurDp dp",
                        icon = appIcon(AppIconRole.BLUR),
                        value = navBarActiveTabBlurDp.toFloat(),
                        valueRange = 0f..40f,
                        onValueChange = { onNavBarActiveTabBlurDpChange(it.toInt().coerceIn(0, 40)) },
                        testTag = "navbar_active_tab_blur_slider",
                        accent = accent,
                        palette = palette
                    )

                    NavBarSliderItem(
                        title = "Active Tab Intensity",
                        valueDisplay = "${(navBarActiveTabIntensity * 100).toInt()}%",
                        icon = appIcon(AppIconRole.TUNE),
                        value = navBarActiveTabIntensity,
                        valueRange = 0f..1f,
                        onValueChange = { onNavBarActiveTabIntensityChange(it.coerceIn(0f, 1f)) },
                        testTag = "navbar_active_tab_intensity_slider",
                        accent = accent,
                        palette = palette
                    )
                }
            }
        }

        // 4. Layout & Playback Group
        Column {
            SettingsSectionHeader(text = "Layout & Playback")
            GroupedCard {
                SettingsRow(
                    title = "Cards Layout",
                    subtitle = "Display cards for Actors and Studios management",
                    trailing = {
                        Switch(
                            checked = showManagementCards,
                            onCheckedChange = onShowManagementCardsChange,
                            colors = museSwitchColors(),
                            modifier = Modifier.testTag("cards_management_switch")
                        )
                    },
                    onClick = { onShowManagementCardsChange(!showManagementCards) }
                )

                SettingsDivider()

                SettingsRow(
                    title = "Adaptive Cover Aspect Ratio",
                    subtitle = "Adapt link cards to match each cover image's natural dimensions and smoothly transition to 16:9 when playing video. When turned off, all cards default to 16:9.",
                    trailing = {
                        Switch(
                            checked = adaptiveCoverAspectRatio,
                            onCheckedChange = onAdaptiveCoverAspectRatioChange,
                            colors = museSwitchColors(),
                            modifier = Modifier.testTag("adaptive_cover_aspect_ratio_switch")
                        )
                    },
                    onClick = { onAdaptiveCoverAspectRatioChange(!adaptiveCoverAspectRatio) }
                )

                SettingsDivider()

                SettingsRow(
                    title = "Player Gestures",
                    subtitle = "Control volume and brightness by vertical swipes in the video overlay player. When turned off, vertical scrolling over the video passes through smoothly.",
                    trailing = {
                        Switch(
                            checked = enableVideoPlayerGestures,
                            onCheckedChange = onEnableVideoPlayerGesturesChange,
                            colors = museSwitchColors(),
                            modifier = Modifier.testTag("player_gestures_switch")
                        )
                    },
                    onClick = { onEnableVideoPlayerGesturesChange(!enableVideoPlayerGestures) }
                )

                SettingsDivider()

                SettingsRow(
                    title = "Lock Card Player Orientation",
                    subtitle = "Prevent screen auto-rotation while playing video inline inside a link card. Landscape rotation remains active in fullscreen mode.",
                    trailing = {
                        Switch(
                            checked = lockInlinePlayerPortrait,
                            onCheckedChange = onLockInlinePlayerPortraitChange,
                            colors = museSwitchColors(),
                            modifier = Modifier.testTag("lock_inline_player_portrait_switch")
                        )
                    },
                    onClick = { onLockInlinePlayerPortraitChange(!lockInlinePlayerPortrait) }
                )

                SettingsDivider()

                SettingsRow(
                    title = "High Quality JAV Photoset",
                    subtitle = "Load original full-resolution JavTrailers DMM photos directly in Scene Details and Photoset without low-res thumbnails.",
                    trailing = {
                        Switch(
                            checked = highQualityJavPhotoset,
                            onCheckedChange = onHighQualityJavPhotosetChange,
                            colors = museSwitchColors(),
                            modifier = Modifier.testTag("high_quality_jav_photoset_switch")
                        )
                    },
                    onClick = { onHighQualityJavPhotosetChange(!highQualityJavPhotoset) }
                )
            }
        }
    }
}

@Composable
fun SettingsPrivacySection(
    modifier: Modifier = Modifier,
    betaTestPrivacy: Boolean,
    onBetaTestPrivacyChange: (Boolean) -> Unit,
    isPasscodeEnabled: Boolean,
    passcodeHash: String,
    onEnablePasscode: (String) -> Unit,
    onDisablePasscode: () -> Unit,
    onChangePasscode: (String) -> Unit
) {
    val palette = LocalVaultPalette.current
    val accentColor = LocalAccentColor.current
    var activeDialogMode by remember { mutableStateOf<PasscodeDialogMode?>(null) }

    if (activeDialogMode != null) {
        PasscodeSetupDialog(
            mode = activeDialogMode!!,
            storedHash = passcodeHash,
            onSuccess = { newPin ->
                when (activeDialogMode) {
                    PasscodeDialogMode.SETUP_NEW -> {
                        if (newPin != null) onEnablePasscode(newPin)
                    }
                    PasscodeDialogMode.VERIFY_TO_DISABLE -> {
                        onDisablePasscode()
                    }
                    PasscodeDialogMode.CHANGE_OLD, PasscodeDialogMode.CHANGE_NEW -> {
                        if (newPin != null) onChangePasscode(newPin)
                    }
                    null -> {}
                }
                activeDialogMode = null
            },
            onDismiss = { activeDialogMode = null }
        )
    }

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(DshSettingsTokens.GroupSpacing)
    ) {
        // App Security & Lock Section
        Column {
            SettingsSectionHeader(text = "App Security")
            GroupedCard {
                SettingsRow(
                    title = "App Passcode Lock",
                    subtitle = if (isPasscodeEnabled) {
                        "Application is protected by a 4-digit numeric code required upon launch"
                    } else {
                        "Protect access to the app with a 4-digit numeric passcode"
                    },
                    imageVector = appIcon(if (isPasscodeEnabled) AppIconRole.LOCK else AppIconRole.LOCK_OPEN),
                    trailing = {
                        Switch(
                            checked = isPasscodeEnabled,
                            onCheckedChange = { enable ->
                                if (enable) {
                                    activeDialogMode = PasscodeDialogMode.SETUP_NEW
                                } else {
                                    activeDialogMode = PasscodeDialogMode.VERIFY_TO_DISABLE
                                }
                            },
                            colors = museSwitchColors(),
                            modifier = Modifier.testTag("app_passcode_switch")
                        )
                    },
                    onClick = {
                        if (isPasscodeEnabled) {
                            activeDialogMode = PasscodeDialogMode.VERIFY_TO_DISABLE
                        } else {
                            activeDialogMode = PasscodeDialogMode.SETUP_NEW
                        }
                    }
                )

                if (isPasscodeEnabled) {
                    SettingsDivider()

                    SettingsRow(
                        title = "Change Passcode",
                        subtitle = "Update your existing 4-digit security PIN",
                        imageVector = appIcon(AppIconRole.KEY),
                        trailing = { SettingsNavigationChevron() },
                        onClick = {
                            activeDialogMode = PasscodeDialogMode.CHANGE_OLD
                        }
                    )
                }
            }
        }

        // Media privacy blur section
        Column {
            SettingsSectionHeader(text = "Media Privacy")
            GroupedCard {
                SettingsRow(
                    title = "Beta Test Privacy",
                    subtitle = "Loads all media seamlessly in the app while applying a smart privacy blur to obscure image content across all screens.",
                    trailing = {
                        Switch(
                            checked = betaTestPrivacy,
                            onCheckedChange = onBetaTestPrivacyChange,
                            colors = museSwitchColors(),
                            modifier = Modifier.testTag("beta_test_privacy_switch")
                        )
                    },
                    onClick = { onBetaTestPrivacyChange(!betaTestPrivacy) }
                )
            }
        }
    }
}

@Composable
fun SettingsSampleDataSection(
    modifier: Modifier = Modifier,
    sampleDataStatus: String,
    accentColor: Color,
    onLoadSample: () -> Unit,
    onClearSample: () -> Unit
) {
    val palette = LocalVaultPalette.current
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        GroupedCard {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text(
                    "Sample dataset management",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.textPrimary
                )
                Text(
                    "Load realistic sample data (studios, actors, scenes with magnets) or clean them completely from the database",
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.textSecondary
                )

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Button(
                        onClick = onLoadSample,
                        colors = ButtonDefaults.buttonColors(containerColor = accentColor),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(imageVector = appIcon(AppIconRole.ADD), contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Load")
                    }

                    OutlinedButton(
                        onClick = onClearSample,
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(imageVector = appIcon(AppIconRole.DELETE), contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Clear All")
                    }
                }

                if (sampleDataStatus.isNotEmpty()) {
                    Text(
                        sampleDataStatus,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.tertiary
                    )
                }
            }
        }
    }
}

@Composable
fun SettingsNotificationsSection(
    modifier: Modifier = Modifier,
    hasPermission: Boolean,
    isSendingTest: Boolean,
    testStatusMessage: String,
    monitoredActorsCount: Int,
    monitoredStudiosCount: Int,
    monitoredLiveModelsCount: Int = 0,
    unreadCount: Int,
    isBackgroundSyncScheduled: Boolean = true,
    isCheckingBackground: Boolean = false,
    lastSyncAtMs: Long = 0L,
    lastSyncSource: String = "",
    lastPauseReason: String = "",
    smartPowerGuardEnabled: Boolean = true,
    isBatteryOptimizationIgnored: Boolean = false,
    onRequestPermission: () -> Unit,
    onOpenSystemSettings: () -> Unit,
    onRunBackgroundCheckNow: () -> Unit = {},
    onSmartPowerGuardChange: (Boolean) -> Unit = {},
    onOpenBatteryOptimizationSettings: () -> Unit = {},
    onSendTestNotification: () -> Unit,
    onOpenNotificationsScreen: () -> Unit
) {
    val palette = LocalVaultPalette.current
    val accent = LocalAccentColor.current
    val lastSyncFormatted = remember(lastSyncAtMs) {
        if (lastSyncAtMs <= 0L) {
            ""
        } else {
            val fmt = java.text.SimpleDateFormat("MMM d, HH:mm", java.util.Locale.ENGLISH)
            fmt.format(java.util.Date(lastSyncAtMs))
        }
    }
    val monitoringSummary = remember(monitoredActorsCount, monitoredStudiosCount, monitoredLiveModelsCount) {
        if (monitoredLiveModelsCount > 0) {
            "Monitoring $monitoredActorsCount actors • $monitoredStudiosCount studios • $monitoredLiveModelsCount live"
        } else {
            "Monitoring $monitoredActorsCount actors • $monitoredStudiosCount studios"
        }
    }

    Column(
        modifier = modifier.animateContentSize(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)),
        verticalArrangement = Arrangement.spacedBy(DshSettingsTokens.GroupSpacing)
    ) {
        // 1. System Alerts & Permissions Group
        Column {
            SettingsSectionHeader(text = "System Alerts")

            GroupedCard {
                SettingsRow(
                    title = "Phone Notifications",
                    subtitle = if (hasPermission) {
                        monitoringSummary
                    } else {
                        "Tap to grant notification permission"
                    },
                    iconRole = AppIconRole.NOTIFICATION,
                    trailing = {
                        Surface(
                            shape = CircleShape,
                            color = if (hasPermission) {
                                accent.copy(alpha = 0.14f)
                            } else {
                                MaterialTheme.colorScheme.error.copy(alpha = 0.14f)
                            }
                        ) {
                            Text(
                                text = if (hasPermission) "Allowed" else "Allow",
                                color = if (hasPermission) accent else MaterialTheme.colorScheme.error,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                            )
                        }
                    },
                    onClick = if (hasPermission) onOpenSystemSettings else onRequestPermission,
                    modifier = Modifier.testTag("settings_grant_notification_permission_button")
                )

                SettingsDivider()

                SettingsRow(
                    title = "System Notification Settings",
                    subtitle = "Sound, vibration & channel preferences",
                    iconRole = AppIconRole.TUNE,
                    trailing = { SettingsNavigationChevron() },
                    onClick = onOpenSystemSettings,
                    modifier = Modifier.testTag("settings_open_system_notification_settings_button")
                )
            }
        }

        // 2. Background Delivery & Battery Exemption Group
        Column {
            SettingsSectionHeader(text = "Background Delivery")

            GroupedCard {
                val scheduleLabel = if (isBackgroundSyncScheduled) "Every 15 min" else "Paused"
                val syncSubtitle = when {
                    isCheckingBackground -> "Running lightweight micro-probe..."
                    lastPauseReason.isNotBlank() -> {
                        if (lastSyncFormatted.isNotBlank()) {
                            "Paused • $lastPauseReason • Last: $lastSyncFormatted"
                        } else {
                            "Paused • $lastPauseReason"
                        }
                    }
                    lastSyncFormatted.isNotBlank() -> {
                        val originLabel = when (lastSyncSource.uppercase()) {
                            "BACKGROUND" -> "Background"
                            "MANUAL" -> "Manual"
                            "FOREGROUND" -> "Active"
                            else -> "Checked"
                        }
                        "$scheduleLabel • Smart probe • $originLabel: $lastSyncFormatted"
                    }
                    else -> "$scheduleLabel • Smart ID probe when app is closed"
                }

                SettingsRow(
                    title = "Background Sync",
                    subtitle = syncSubtitle,
                    iconRole = AppIconRole.CLOUD_SYNC,
                    trailing = {
                        Surface(
                            shape = CircleShape,
                            color = accent.copy(alpha = if (isCheckingBackground) 0.08f else 0.14f)
                        ) {
                            Text(
                                text = if (isCheckingBackground) "Checking..." else "Check Now",
                                color = if (isCheckingBackground) palette.textMuted else accent,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                            )
                        }
                    },
                    onClick = if (isCheckingBackground) null else onRunBackgroundCheckNow,
                    modifier = Modifier.testTag("settings_background_sync_button")
                )

                SettingsDivider()

                SettingsRow(
                    title = "Smart Power Guard",
                    subtitle = "Pause automatic checks on Low Battery, Battery Saver, or Data Saver",
                    iconRole = AppIconRole.SETTINGS_PRIVACY,
                    trailing = {
                        Switch(
                            checked = smartPowerGuardEnabled,
                            onCheckedChange = onSmartPowerGuardChange,
                            colors = museSwitchColors(),
                            modifier = Modifier.testTag("settings_smart_power_guard_switch")
                        )
                    },
                    onClick = { onSmartPowerGuardChange(!smartPowerGuardEnabled) },
                    modifier = Modifier.testTag("settings_smart_power_guard_row")
                )

                SettingsDivider()

                SettingsRow(
                    title = "Battery Optimization",
                    subtitle = if (isBatteryOptimizationIgnored) {
                        "Unrestricted background execution is enabled"
                    } else {
                        "System battery limits may delay closed-app alerts. Open Battery and choose Unrestricted."
                    },
                    iconRole = if (isBatteryOptimizationIgnored) AppIconRole.VERIFIED else AppIconRole.WARNING,
                    trailing = {
                        Surface(
                            shape = CircleShape,
                            color = if (isBatteryOptimizationIgnored) {
                                accent.copy(alpha = 0.14f)
                            } else {
                                MaterialTheme.colorScheme.error.copy(alpha = 0.14f)
                            }
                        ) {
                            Text(
                                text = if (isBatteryOptimizationIgnored) "Unrestricted" else "Optimize",
                                color = if (isBatteryOptimizationIgnored) accent else MaterialTheme.colorScheme.error,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                            )
                        }
                    },
                    onClick = onOpenBatteryOptimizationSettings,
                    modifier = Modifier.testTag("settings_battery_optimization_button")
                )
            }
        }

        // 3. Activity & Diagnostics Group
        Column {
            SettingsSectionHeader(text = "Activity & Diagnostics")

            GroupedCard {
                SettingsRow(
                    title = "Notifications History",
                    subtitle = if (unreadCount > 0) {
                        "$unreadCount unread scene alert${if (unreadCount == 1) "" else "s"}"
                    } else {
                        "View all recent scene alerts"
                    },
                    iconRole = AppIconRole.NOTIFICATION,
                    trailing = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (unreadCount > 0) {
                                Surface(
                                    shape = CircleShape,
                                    color = accent.copy(alpha = 0.15f)
                                ) {
                                    Text(
                                        text = "$unreadCount",
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = accent,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.5.dp)
                                    )
                                }
                            }
                            SettingsNavigationChevron()
                        }
                    },
                    onClick = onOpenNotificationsScreen,
                    modifier = Modifier.testTag("settings_open_notifications_screen_button")
                )

                SettingsDivider()

                SettingsRow(
                    title = "Send Test Notification",
                    subtitle = if (isSendingTest) {
                        "Dispatching a live test scene alert..."
                    } else {
                        "Verify alerts in app and on your phone"
                    },
                    iconRole = AppIconRole.NOTIFICATION,
                    trailing = {
                        Surface(
                            shape = CircleShape,
                            color = accent.copy(alpha = if (isSendingTest) 0.08f else 0.14f)
                        ) {
                            Text(
                                text = if (isSendingTest) "Sending..." else "Test",
                                color = if (isSendingTest) palette.textMuted else accent,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                            )
                        }
                    },
                    onClick = if (isSendingTest) null else onSendTestNotification,
                    modifier = Modifier.testTag("settings_test_notification_button")
                )

                if (testStatusMessage.isNotBlank()) {
                    SettingsDivider()

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = appIcon(AppIconRole.CHECK),
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = testStatusMessage,
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontSize = 12.5.sp,
                                lineHeight = 17.sp,
                                fontWeight = FontWeight.Medium
                            ),
                            color = palette.textSecondary
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun NavBarSliderItem(
    title: String,
    valueDisplay: String,
    icon: ImageVector,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
    testTag: String,
    accent: Color,
    palette: VaultPalette
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Native Header: Icon + Title on left, Value/Percentage on right
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp
                    ),
                    color = palette.textPrimary
                )
            }

            // Native Value/Percentage Text
            Text(
                text = valueDisplay,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp
                ),
                color = accent
            )
        }

        // Native Slider Track
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 2.dp)
        ) {
            SmoothFluidSlider(
                value = value,
                onValueChange = onValueChange,
                valueRange = valueRange,
                activeColor = accent,
                inactiveTrackColor = palette.border.copy(alpha = 0.35f),
                trackHeight = 8.dp,
                thumbDiameter = 20.dp,
                expandedThumbDiameter = 24.dp,
                testTag = testTag,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
fun SettingsCaptionsSection(
    modifier: Modifier = Modifier,
    enableSubtitleCat: Boolean,
    onEnableSubtitleCatChange: (Boolean) -> Unit,
    preferredCaptionLang: String,
    onPreferredCaptionLangChange: (String) -> Unit,
    translateDescriptions: Boolean = true,
    onTranslateDescriptionsChange: (Boolean) -> Unit = {},
    descriptionTargetLang: String = "ar",
    onDescriptionTargetLangChange: (String) -> Unit = {}
) {
    val palette = LocalVaultPalette.current
    var showPreferredCaptionLangDialog by remember { mutableStateOf(false) }
    var showDescriptionTargetLangDialog by remember { mutableStateOf(false) }

    val preferredCaptionDisplay = remember(preferredCaptionLang) {
        GoogleTranslateService.getLanguageDisplayName(preferredCaptionLang)
    }
    val descriptionTargetDisplay = remember(descriptionTargetLang) {
        GoogleTranslateService.getLanguageDisplayName(descriptionTargetLang)
    }

    Column(
        modifier = modifier.animateContentSize(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)),
        verticalArrangement = Arrangement.spacedBy(DshSettingsTokens.GroupSpacing)
    ) {
        // 1. SubtitleCat Source & Preferred Language
        Column {
            SettingsSectionHeader(text = "Subtitle Source")

            GroupedCard {
                SettingsRow(
                    title = "SubtitleCat",
                    subtitle = "Automatically capture JAV subtitles by code from subtitlecat.com",
                    iconRole = AppIconRole.SUBTITLE_CAT,
                    trailing = {
                        Switch(
                            checked = enableSubtitleCat,
                            onCheckedChange = onEnableSubtitleCatChange,
                            colors = museSwitchColors(),
                            modifier = Modifier.testTag("subtitlecat_switch")
                        )
                    },
                    onClick = { onEnableSubtitleCatChange(!enableSubtitleCat) },
                    modifier = Modifier.testTag("subtitlecat_row")
                )

                SettingsDivider()

                SettingsRow(
                    title = "Preferred Language",
                    subtitle = preferredCaptionDisplay,
                    iconRole = AppIconRole.LANGUAGE_WEB,
                    trailing = { SettingsNavigationChevron() },
                    onClick = { showPreferredCaptionLangDialog = true },
                    modifier = Modifier.testTag("preferred_caption_language_row")
                )
            }
        }

        // 2. Translate Descriptions (Google Translate Online for Scene Details & Kanime)
        Column {
            SettingsSectionHeader(text = "Description Translation")

            GroupedCard {
                SettingsRow(
                    title = "Translate Descriptions",
                    subtitle = "Translate descriptions online with Google Translate in Scene Details & Kanime",
                    iconRole = AppIconRole.TRANSLATE,
                    trailing = {
                        Switch(
                            checked = translateDescriptions,
                            onCheckedChange = onTranslateDescriptionsChange,
                            colors = museSwitchColors(),
                            modifier = Modifier.testTag("translate_descriptions_switch")
                        )
                    },
                    onClick = { onTranslateDescriptionsChange(!translateDescriptions) },
                    modifier = Modifier.testTag("translate_descriptions_row")
                )

                if (translateDescriptions) {
                    SettingsDivider()

                    SettingsRow(
                        title = "Target Language",
                        subtitle = descriptionTargetDisplay,
                        iconRole = AppIconRole.LANGUAGE_WEB,
                        trailing = { SettingsNavigationChevron() },
                        onClick = { showDescriptionTargetLangDialog = true },
                        modifier = Modifier.testTag("description_target_language_row")
                    )
                }
            }
        }
    }

    if (showPreferredCaptionLangDialog) {
        SystemLocalesLanguagePickerDialog(
            title = "Preferred Subtitle Language",
            selectedLanguageCode = preferredCaptionLang,
            onSelectLanguage = { code ->
                onPreferredCaptionLangChange(code)
                showPreferredCaptionLangDialog = false
            },
            onDismiss = { showPreferredCaptionLangDialog = false },
            dialogTestTag = "preferred_caption_lang_dialog"
        )
    }

    if (showDescriptionTargetLangDialog) {
        SystemLocalesLanguagePickerDialog(
            title = "Description Target Language",
            selectedLanguageCode = descriptionTargetLang,
            onSelectLanguage = { code ->
                onDescriptionTargetLangChange(code)
                showDescriptionTargetLangDialog = false
            },
            onDismiss = { showDescriptionTargetLangDialog = false },
            dialogTestTag = "description_target_lang_dialog"
        )
    }
}

@Composable
private fun SystemLocalesLanguagePickerDialog(
    title: String,
    selectedLanguageCode: String,
    onSelectLanguage: (String) -> Unit,
    onDismiss: () -> Unit,
    dialogTestTag: String
) {
    val palette = LocalVaultPalette.current
    val accent = LocalAccentColor.current

    val allLanguages = remember { GoogleTranslateService.getSystemLanguageCatalog() }
    var pendingCode by remember(selectedLanguageCode) { mutableStateOf(selectedLanguageCode) }
    var searchQuery by remember { mutableStateOf("") }

    val filteredLanguages = remember(allLanguages, searchQuery) {
        val q = searchQuery.trim().lowercase()
        if (q.isEmpty()) {
            allLanguages
        } else {
            allLanguages.filter { lang ->
                lang.englishName.lowercase().contains(q) ||
                    lang.nativeName.lowercase().contains(q) ||
                    lang.code.lowercase().contains(q)
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier
            .vaultTopGlow()
            .testTag(dialogTestTag),
        title = {
            Text(
                text = title,
                fontWeight = FontWeight.Bold,
                color = palette.textPrimary,
                fontSize = 18.sp
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 380.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                SceneInputField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = "Search...",
                    backgroundColor = palette.cardBg,
                    modifier = Modifier.fillMaxWidth(),
                    leadingIcon = {
                        Icon(
                            imageVector = appIcon(AppIconRole.SEARCH),
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(18.dp)
                        )
                    },
                    trailingIcon = if (searchQuery.isNotEmpty()) {
                        {
                            IconButton(
                                onClick = { searchQuery = "" },
                                modifier = Modifier.size(28.dp)
                            ) {
                                Icon(
                                    imageVector = appIcon(AppIconRole.CANCEL_CLOSE),
                                    contentDescription = "Clear",
                                    tint = palette.textMuted,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    } else null,
                    testTag = "${dialogTestTag}_search_input"
                )

                if (filteredLanguages.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "No languages found",
                            color = palette.textMuted,
                            fontSize = 13.sp
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(filteredLanguages, key = { it.code }) { option ->
                            val isSelected = pendingCode.equals(option.code, ignoreCase = true)

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(16.dp))
                                    .clickable { pendingCode = option.code }
                                    .background(if (isSelected) accent.copy(alpha = 0.08f) else Color.Transparent)
                                    .padding(vertical = 10.dp, horizontal = 12.dp)
                                    .testTag("lang_option_${option.code}"),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(22.dp)
                                        .clip(CircleShape)
                                        .background(if (isSelected) accent else Color.Transparent)
                                        .border(
                                            width = if (isSelected) 0.dp else 1.8.dp,
                                            color = if (isSelected) accent else palette.border,
                                            shape = CircleShape
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (isSelected) {
                                        Icon(
                                            imageVector = appIcon(AppIconRole.CHECK, isActive = true),
                                            contentDescription = "Selected",
                                            tint = Color.White,
                                            modifier = Modifier.size(13.dp)
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.width(12.dp))

                                Text(
                                    text = option.englishName,
                                    color = if (isSelected) accent else palette.textPrimary,
                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                    fontSize = 14.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSelectLanguage(pendingCode) },
                colors = ButtonDefaults.buttonColors(containerColor = accent),
                shape = CircleShape,
                modifier = Modifier
                    .padding(horizontal = 4.dp)
                    .testTag("${dialogTestTag}_done")
            ) {
                Text(
                    text = "Done",
                    fontWeight = FontWeight.Bold
                )
            }
        },
        dismissButton = {
            OutlinedButton(
                onClick = onDismiss,
                shape = CircleShape,
                border = BorderStroke(1.dp, palette.border),
                modifier = Modifier.testTag("${dialogTestTag}_close")
            ) {
                Text("Cancel", color = palette.textPrimary)
            }
        },
        shape = VaultDialogShape,
        containerColor = palette.dialogBg
    )
}



