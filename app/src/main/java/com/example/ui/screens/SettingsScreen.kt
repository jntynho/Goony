package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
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
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.local.entity.SettingsEntity
import com.example.ui.MainViewModel
import com.example.ui.ScreenState
import com.example.ui.SettingsSection
import com.example.ui.components.*
import com.example.ui.theme.LocalAccentColor
import com.example.ui.theme.LocalVaultPalette
import com.example.ui.theme.icons.AppIconRole
import com.example.ui.theme.icons.AppIconStyle
import com.example.ui.theme.icons.LocalAppIconStyle
import com.example.ui.theme.icons.appIcon

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    viewModel: MainViewModel,
    modifier: Modifier = Modifier
) {
    val palette = LocalVaultPalette.current
    val accent = LocalAccentColor.current
    val isLight = MaterialTheme.colorScheme.background.luminance() > 0.5f

    val currentSettingsRaw by viewModel.settings.collectAsStateWithLifecycle()
    val currentSettings = currentSettingsRaw ?: SettingsEntity()
    val supabaseSyncState by viewModel.supabaseSyncState.collectAsStateWithLifecycle()
    val autoLocalBackupState by viewModel.autoLocalBackupState.collectAsStateWithLifecycle()

    var themeName by remember(currentSettings.currentTheme) { mutableStateOf(currentSettings.currentTheme) }
    var accentHex by remember(currentSettings.accentColorHex) { mutableStateOf(currentSettings.accentColorHex) }
    var torboxKey by remember { mutableStateOf(currentSettings.torboxApiKey) }
    var rdKey by remember { mutableStateOf(currentSettings.realDebridApiKey) }
    var stashDbKey by remember { mutableStateOf(currentSettings.stashDbApiKey) }
    var showStashDbKey by remember { mutableStateOf(false) }
    var javstashKey by remember { mutableStateOf(currentSettings.javstashApiKey) }
    var showJavstashKey by remember { mutableStateOf(false) }
    var geminiKey by remember { mutableStateOf(currentSettings.geminiApiKey) }
    var showGeminiKey by remember { mutableStateOf(false) }

    LaunchedEffect(currentSettings.torboxApiKey) {
        if (torboxKey.isBlank() && currentSettings.torboxApiKey.isNotBlank()) {
            torboxKey = currentSettings.torboxApiKey
        }
    }
    LaunchedEffect(currentSettings.realDebridApiKey) {
        if (rdKey.isBlank() && currentSettings.realDebridApiKey.isNotBlank()) {
            rdKey = currentSettings.realDebridApiKey
        }
    }
    LaunchedEffect(currentSettings.stashDbApiKey) {
        if (stashDbKey.isBlank() && currentSettings.stashDbApiKey.isNotBlank()) {
            stashDbKey = currentSettings.stashDbApiKey
        }
    }
    LaunchedEffect(currentSettings.javstashApiKey) {
        if (javstashKey.isBlank() && currentSettings.javstashApiKey.isNotBlank()) {
            javstashKey = currentSettings.javstashApiKey
        }
    }
    LaunchedEffect(currentSettings.geminiApiKey) {
        if (geminiKey.isBlank() && currentSettings.geminiApiKey.isNotBlank()) {
            geminiKey = currentSettings.geminiApiKey
        }
    }

    val context = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(supabaseSyncState.isAuthenticated, supabaseSyncState.avatarUrl) {
        val avatarUrl = supabaseSyncState.avatarUrl.trim()
        if (supabaseSyncState.isAuthenticated && avatarUrl.isNotEmpty()) {
            extractVibrantProfileColor(context, avatarUrl)
        }
    }
    val allActors by viewModel.allActors.collectAsStateWithLifecycle()
    val allStudios by viewModel.allStudios.collectAsStateWithLifecycle()
    val savedChaturbateModels by viewModel.savedChaturbateModels.collectAsStateWithLifecycle()
    val unreadNotificationsCount by viewModel.unreadNotificationsCount.collectAsStateWithLifecycle()
    val isSendingTestNotification by viewModel.isSendingTestNotification.collectAsStateWithLifecycle()
    val isCheckingNotifications by viewModel.isCheckingNotifications.collectAsStateWithLifecycle()
    val backgroundSyncState by viewModel.backgroundSyncState.collectAsStateWithLifecycle()
    val isPeriodicBackgroundSyncScheduled by viewModel.isPeriodicBackgroundSyncScheduled.collectAsStateWithLifecycle()

    var hasNotificationPermission by remember {
        mutableStateOf(com.example.data.util.SceneNotificationHelper.hasNotificationPermission(context))
    }
    var isBatteryOptimizationIgnored by remember {
        mutableStateOf(viewModel.isBatteryOptimizationIgnored())
    }
    var testNotificationStatus by remember { mutableStateOf("") }
    var pendingTestNotificationAfterGrant by remember { mutableStateOf(false) }

    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                hasNotificationPermission = com.example.data.util.SceneNotificationHelper.hasNotificationPermission(context)
                isBatteryOptimizationIgnored = viewModel.isBatteryOptimizationIgnored()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    val notificationPermissionLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        contract = androidx.activity.result.contract.ActivityResultContracts.RequestPermission()
    ) { granted ->
        val effectiveGranted = granted && com.example.data.util.SceneNotificationHelper.hasNotificationPermission(context)
        hasNotificationPermission = effectiveGranted
        if (pendingTestNotificationAfterGrant) {
            pendingTestNotificationAfterGrant = false
            if (effectiveGranted) {
                viewModel.sendRandomTestNotification { entity ->
                    testNotificationStatus = if (entity != null) {
                        "Sent test notification: \"${entity.sceneTitle}\" (${entity.sourceName})"
                    } else {
                        "Could not fetch a random scene for test notification."
                    }
                }
            } else {
                testNotificationStatus = "Permission denied. Enable notifications in System Settings to receive phone alerts."
            }
        } else {
            testNotificationStatus = if (effectiveGranted) {
                "Notification permission granted!"
            } else {
                "Notification permission denied. You can enable it in System Settings."
            }
        }
    }

    var sampleDataStatus by remember { mutableStateOf("") }
    val pendingLandscapeTarget by viewModel.pendingLandscapeLogoEditTarget.collectAsStateWithLifecycle()
    val openedDirectlyToSubSection = remember {
        viewModel.initialSettingsSection != null || viewModel.pendingLandscapeLogoEditTarget.value != null
    }
    val initialSection = remember {
        val sec = when (viewModel.initialSettingsSection) {
            "DISPLAY" -> SettingsSection.DISPLAY
            "CAPTIONS" -> SettingsSection.CAPTIONS
            "CATALOGUES_MANAGEMENT" -> SettingsSection.CATALOGUES_MANAGEMENT
            "PRIVACY" -> SettingsSection.PRIVACY
            "NOTIFICATIONS" -> SettingsSection.NOTIFICATIONS
            "INTEGRATIONS" -> SettingsSection.INTEGRATIONS
            "FILTER" -> SettingsSection.FILTER
            "PROFILE", "DATA_BACKUP" -> SettingsSection.PROFILE
            "SAMPLE_DATA" -> SettingsSection.SAMPLE_DATA
            else -> if (viewModel.pendingLandscapeLogoEditTarget.value != null) {
                SettingsSection.CATALOGUES_MANAGEMENT
            } else {
                SettingsSection.MAIN_MENU
            }
        }
        viewModel.initialSettingsSection = null
        sec
    }
    var currentSection by remember { mutableStateOf(initialSection) }
    var showAddCatalogueSheet by remember { mutableStateOf(false) }
    val sectionBackStack = remember { mutableStateListOf<SettingsSection>() }

    LaunchedEffect(pendingLandscapeTarget) {
        if (pendingLandscapeTarget != null && currentSection != SettingsSection.CATALOGUES_MANAGEMENT) {
            sectionBackStack.add(currentSection)
            currentSection = SettingsSection.CATALOGUES_MANAGEMENT
        }
    }

    LaunchedEffect(currentSection) {
        if (currentSection != SettingsSection.CATALOGUES_MANAGEMENT) {
            showAddCatalogueSheet = false
        }
        viewModel.setActiveSettingsSection(currentSection)
    }
    DisposableEffect(Unit) {
        onDispose {
            viewModel.setActiveSettingsSection(SettingsSection.MAIN_MENU)
        }
    }

    fun navigateToSection(target: SettingsSection) {
        if (target != currentSection) {
            sectionBackStack.add(currentSection)
            currentSection = target
        }
    }

    fun handleBack() {
        if (sectionBackStack.isNotEmpty()) {
            currentSection = sectionBackStack.removeAt(sectionBackStack.size - 1)
        } else if (!openedDirectlyToSubSection && currentSection != SettingsSection.MAIN_MENU) {
            currentSection = SettingsSection.MAIN_MENU
        } else {
            val handled = viewModel.navigateBack()
            if (!handled) {
                viewModel.navigateTo(ScreenState.Home)
            }
        }
    }

    BackHandler(enabled = true) {
        handleBack()
    }

    val currentIconStyle = LocalAppIconStyle.current
    val settingsSafeIconStyle = remember(currentIconStyle) {
        if (currentIconStyle == AppIconStyle.SOLID) AppIconStyle.OUTLINE else currentIconStyle
    }

    val surfaces = rememberDshSurfaceTokens()
    var activeScrollOffsetPx by remember { mutableFloatStateOf(0f) }
    val hasLargeHeader = currentSection != SettingsSection.CATALOGUES_MANAGEMENT
    val barTitleAlpha = remember(activeScrollOffsetPx, hasLargeHeader) {
        if (!hasLargeHeader) 1f else ((activeScrollOffsetPx - 44f) / 36f).coerceIn(0f, 1f)
    }
    val statusBarTopPadding = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val topBarTotalHeight = statusBarTopPadding + DshSettingsTokens.TopBarHeight

    LaunchedEffect(currentSection) {
        activeScrollOffsetPx = 0f
    }

    CompositionLocalProvider(LocalAppIconStyle provides settingsSafeIconStyle) {
        SettingsBackdrop(
            modifier = modifier.fillMaxSize(),
            surfaces = surfaces
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                AnimatedContent(
                    targetState = currentSection,
                    modifier = Modifier
                        .fillMaxSize()
                        .clipToBounds(),
                    transitionSpec = settingsTransitionSpec(),
                    label = "settings_navigation"
                ) { section ->
                    val scrollState = com.example.ui.components.rememberRestorableScrollState(
                        scrollKey = "settings_scroll_${section.name}",
                        viewModel = viewModel
                    )
                    LaunchedEffect(scrollState.value, section) {
                        if (section == currentSection && section != SettingsSection.CATALOGUES_MANAGEMENT) {
                            activeScrollOffsetPx = scrollState.value.toFloat()
                        }
                    }

                    when (section) {
                        SettingsSection.MAIN_MENU -> {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .verticalScroll(scrollState)
                                    .padding(top = topBarTotalHeight, bottom = 116.dp)
                            ) {
                                SettingsLargePageHeader(
                                    title = section.title(),
                                    scrollOffsetPx = scrollState.value.toFloat()
                                )
                                SettingsMainMenu(
                                    modifier = Modifier.fillMaxWidth(),
                                    currentSettings = currentSettings,
                                    supabaseSyncState = supabaseSyncState,
                                    onNavigateTo = { navigateToSection(it) }
                                )
                            }
                        }
                        SettingsSection.CATALOGUES_MANAGEMENT -> {
                            CataloguesManagementSection(
                                viewModel = viewModel,
                                currentSettings = currentSettings,
                                showAddCatalogueSheet = showAddCatalogueSheet,
                                onDismissAddCatalogueSheet = { showAddCatalogueSheet = false },
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(top = topBarTotalHeight)
                            )
                        }
                        SettingsSection.DISPLAY -> {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .verticalScroll(scrollState)
                                    .padding(top = topBarTotalHeight, bottom = 116.dp)
                            ) {
                                SettingsLargePageHeader(
                                    title = section.title(),
                                    scrollOffsetPx = scrollState.value.toFloat()
                                )
                                SettingsDisplaySection(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = DshSettingsTokens.PageGutter),
                                    themeName = themeName,
                                    onThemeChange = {
                                        themeName = it
                                        viewModel.updateSettings(currentSettings.copy(currentTheme = it))
                                    },
                                    accentHex = accentHex,
                                    onAccentChange = {
                                        accentHex = it
                                        viewModel.updateSettings(currentSettings.copy(accentColorHex = it))
                                    },
                                    showManagementCards = currentSettings.showManagementCards,
                                    onShowManagementCardsChange = {
                                        viewModel.updateSettings(currentSettings.copy(showManagementCards = it))
                                    },
                                    adaptiveCoverAspectRatio = currentSettings.adaptiveCoverAspectRatio,
                                    onAdaptiveCoverAspectRatioChange = {
                                        viewModel.updateSettings(currentSettings.copy(adaptiveCoverAspectRatio = it))
                                    },
                                    enableVideoPlayerGestures = currentSettings.enableVideoPlayerGestures,
                                    onEnableVideoPlayerGesturesChange = {
                                        viewModel.updateSettings(currentSettings.copy(enableVideoPlayerGestures = it))
                                    },
                                    lockInlinePlayerPortrait = currentSettings.lockInlinePlayerPortrait,
                                    onLockInlinePlayerPortraitChange = {
                                        viewModel.updateSettings(currentSettings.copy(lockInlinePlayerPortrait = it))
                                    },
                                    navBarTransparency = currentSettings.navBarTransparency,
                                    onNavBarTransparencyChange = {
                                        viewModel.updateSettings(currentSettings.copy(navBarTransparency = it))
                                    },
                                    navBarBlurDp = currentSettings.navBarBlurDp,
                                    onNavBarBlurDpChange = {
                                        viewModel.updateSettings(currentSettings.copy(navBarBlurDp = it))
                                    },
                                    navBarActiveTabBlurDp = currentSettings.navBarActiveTabBlurDp,
                                    onNavBarActiveTabBlurDpChange = {
                                        viewModel.updateSettings(currentSettings.copy(navBarActiveTabBlurDp = it))
                                    },
                                    navBarActiveTabIntensity = currentSettings.navBarActiveTabIntensity,
                                    onNavBarActiveTabIntensityChange = {
                                        viewModel.updateSettings(currentSettings.copy(navBarActiveTabIntensity = it))
                                    },
                                    edgeEffectEnabled = currentSettings.edgeEffectEnabled,
                                    onEdgeEffectEnabledChange = {
                                        viewModel.updateSettings(currentSettings.copy(edgeEffectEnabled = it))
                                    },
                                    iconStyle = currentSettings.iconStyle,
                                    onIconStyleChange = {
                                        viewModel.updateSettings(currentSettings.copy(iconStyle = it))
                                    },
                                    highQualityJavPhotoset = currentSettings.highQualityJavPhotoset,
                                    onHighQualityJavPhotosetChange = {
                                        viewModel.updateSettings(currentSettings.copy(highQualityJavPhotoset = it))
                                    }
                                )
                            }
                        }
                        SettingsSection.CAPTIONS -> {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .verticalScroll(scrollState)
                                    .padding(top = topBarTotalHeight, bottom = 116.dp)
                            ) {
                                SettingsLargePageHeader(
                                    title = section.title(),
                                    scrollOffsetPx = scrollState.value.toFloat()
                                )
                                SettingsCaptionsSection(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = DshSettingsTokens.PageGutter),
                                    enableSubtitleCat = currentSettings.enableSubtitleCat,
                                    onEnableSubtitleCatChange = {
                                        viewModel.updateSettings(currentSettings.copy(enableSubtitleCat = it))
                                    },
                                    preferredCaptionLang = currentSettings.preferredCaptionLang,
                                    onPreferredCaptionLangChange = {
                                        viewModel.updateSettings(currentSettings.copy(preferredCaptionLang = it))
                                    },
                                    translateDescriptions = currentSettings.translateDescriptions,
                                    onTranslateDescriptionsChange = {
                                        viewModel.updateSettings(currentSettings.copy(translateDescriptions = it))
                                    },
                                    descriptionTargetLang = currentSettings.descriptionTargetLang,
                                    onDescriptionTargetLangChange = {
                                        viewModel.updateSettings(currentSettings.copy(descriptionTargetLang = it))
                                    }
                                )
                            }
                        }
                        SettingsSection.PRIVACY -> {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .verticalScroll(scrollState)
                                    .padding(top = topBarTotalHeight, bottom = 116.dp)
                            ) {
                                SettingsLargePageHeader(
                                    title = section.title(),
                                    scrollOffsetPx = scrollState.value.toFloat()
                                )
                                SettingsPrivacySection(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = DshSettingsTokens.PageGutter),
                                    betaTestPrivacy = currentSettings.betaTestPrivacy,
                                    onBetaTestPrivacyChange = {
                                        viewModel.updateSettings(currentSettings.copy(betaTestPrivacy = it))
                                    },
                                    isPasscodeEnabled = currentSettings.isPasscodeEnabled,
                                    passcodeHash = currentSettings.passcodeHash,
                                    onEnablePasscode = { pin -> viewModel.enablePasscode(pin) },
                                    onDisablePasscode = { viewModel.disablePasscode() },
                                    onChangePasscode = { pin -> viewModel.changePasscode(pin) }
                                )
                            }
                        }
                        SettingsSection.NOTIFICATIONS -> {
                            LaunchedEffect(Unit) {
                                com.example.data.util.SceneNotificationHelper.ensureChannelCreated(context)
                                com.example.notifications.NotificationSyncScheduler.ensurePeriodicSyncScheduled(context)
                                hasNotificationPermission = com.example.data.util.SceneNotificationHelper.hasNotificationPermission(context)
                                isBatteryOptimizationIgnored = viewModel.isBatteryOptimizationIgnored()
                            }
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .verticalScroll(scrollState)
                                    .padding(top = topBarTotalHeight, bottom = 116.dp)
                            ) {
                                SettingsLargePageHeader(
                                    title = section.title(),
                                    scrollOffsetPx = scrollState.value.toFloat()
                                )
                                SettingsNotificationsSection(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = DshSettingsTokens.PageGutter),
                                    hasPermission = hasNotificationPermission,
                                    isSendingTest = isSendingTestNotification,
                                    testStatusMessage = testNotificationStatus,
                                    monitoredActorsCount = allActors.size,
                                    monitoredStudiosCount = allStudios.size,
                                    monitoredLiveModelsCount = savedChaturbateModels.size,
                                    unreadCount = unreadNotificationsCount,
                                    isBackgroundSyncScheduled = isPeriodicBackgroundSyncScheduled,
                                    isCheckingBackground = isCheckingNotifications,
                                    lastSyncAtMs = backgroundSyncState.lastSyncAtMs,
                                    lastSyncSource = backgroundSyncState.lastSyncSource,
                                    lastPauseReason = backgroundSyncState.lastPauseReason,
                                    smartPowerGuardEnabled = backgroundSyncState.smartPowerGuardEnabled,
                                    isBatteryOptimizationIgnored = isBatteryOptimizationIgnored,
                                    onRequestPermission = {
                                        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU &&
                                            !com.example.data.util.SceneNotificationHelper.shouldOpenSettingsForPermission(context)
                                        ) {
                                            com.example.data.util.SceneNotificationHelper.markRuntimePermissionRequested(context)
                                            notificationPermissionLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                                        } else {
                                            com.example.data.util.SceneNotificationHelper.openAppNotificationSettings(context)
                                        }
                                    },
                                    onOpenSystemSettings = {
                                        com.example.data.util.SceneNotificationHelper.openAppNotificationSettings(context)
                                    },
                                    onRunBackgroundCheckNow = {
                                        com.example.notifications.NotificationSyncScheduler.ensurePeriodicSyncScheduled(context)
                                        viewModel.checkNewScenesForNotifications { newFound ->
                                            testNotificationStatus = if (newFound > 0) {
                                                "Sync complete: found $newFound new alert${if (newFound == 1) "" else "s"}."
                                            } else {
                                                "Sync complete: everything is up to date."
                                            }
                                        }
                                    },
                                    onSmartPowerGuardChange = { enabled ->
                                        viewModel.setSmartPowerGuardEnabled(enabled)
                                    },
                                    onOpenBatteryOptimizationSettings = {
                                        viewModel.openBatteryOptimizationSettings()
                                    },
                                    onSendTestNotification = {
                                        hasNotificationPermission = com.example.data.util.SceneNotificationHelper.hasNotificationPermission(context)
                                        if (!hasNotificationPermission &&
                                            android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU &&
                                            !com.example.data.util.SceneNotificationHelper.shouldOpenSettingsForPermission(context)
                                        ) {
                                            pendingTestNotificationAfterGrant = true
                                            com.example.data.util.SceneNotificationHelper.markRuntimePermissionRequested(context)
                                            notificationPermissionLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                                        } else {
                                            viewModel.sendRandomTestNotification { entity ->
                                                testNotificationStatus = when {
                                                    entity == null -> "Could not fetch a random scene for test notification."
                                                    !hasNotificationPermission -> "Saved to in-app history only (phone notifications disabled): \"${entity.sceneTitle}\""
                                                    else -> "Sent test notification: \"${entity.sceneTitle}\" (${entity.sourceName})"
                                                }
                                            }
                                        }
                                    },
                                    onOpenNotificationsScreen = {
                                        viewModel.navigateTo(ScreenState.Notifications)
                                    }
                                )
                            }
                        }
                        SettingsSection.INTEGRATIONS -> {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .verticalScroll(scrollState)
                                    .padding(top = topBarTotalHeight, bottom = 116.dp)
                            ) {
                                SettingsLargePageHeader(
                                    title = section.title(),
                                    scrollOffsetPx = scrollState.value.toFloat()
                                )
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = DshSettingsTokens.PageGutter),
                                    verticalArrangement = Arrangement.spacedBy(DshSettingsTokens.GroupSpacing)
                                ) {
                                    IntegrationsDropdownDebridSection(
                                        modifier = Modifier.fillMaxWidth(),
                                        realDebridKey = rdKey,
                                        onRealDebridKeyChange = {
                                            val sanitized = com.example.network.debrid.RealDebridProvider.sanitizeApiKey(it)
                                            rdKey = sanitized
                                            viewModel.updateSettings(
                                                currentSettings.copy(
                                                    realDebridApiKey = sanitized,
                                                    torboxApiKey = com.example.network.debrid.RealDebridProvider.sanitizeApiKey(torboxKey)
                                                )
                                            )
                                        },
                                        torboxKey = torboxKey,
                                        onTorboxKeyChange = {
                                            val sanitized = com.example.network.debrid.RealDebridProvider.sanitizeApiKey(it)
                                            torboxKey = sanitized
                                            viewModel.updateSettings(
                                                currentSettings.copy(
                                                    torboxApiKey = sanitized,
                                                    realDebridApiKey = com.example.network.debrid.RealDebridProvider.sanitizeApiKey(rdKey)
                                                )
                                            )
                                        },
                                        debridOrder = currentSettings.debridOrder,
                                        onDebridOrderChange = {
                                            viewModel.updateSettings(currentSettings.copy(debridOrder = it))
                                        }
                                    )

                                    Column {
                                        SettingsSectionHeader(text = "Metadata")
                                        GroupedCard {
                                            Column(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(vertical = 14.dp, horizontal = 16.dp)
                                            ) {
                                                Text(
                                                    text = "StashDB API Key",
                                                    style = MaterialTheme.typography.bodyLarge.copy(
                                                        fontSize = 15.sp,
                                                        fontWeight = FontWeight.Medium
                                                    ),
                                                    color = palette.textPrimary
                                                )

                                                Spacer(modifier = Modifier.height(10.dp))

                                                OutlinedTextField(
                                                    value = stashDbKey,
                                                    onValueChange = {
                                                        stashDbKey = it
                                                        viewModel.updateSettings(currentSettings.copy(stashDbApiKey = it.trim()))
                                                    },
                                                    placeholder = {
                                                        Text(
                                                            "Paste StashDB API token here...",
                                                            fontSize = 14.sp,
                                                            color = surfaces.textTertiary
                                                        )
                                                    },
                                                    textStyle = LocalTextStyle.current.copy(
                                                        fontSize = 14.sp,
                                                        lineHeight = 20.sp,
                                                        color = palette.textPrimary
                                                    ),
                                                    colors = OutlinedTextFieldDefaults.colors(
                                                        focusedContainerColor = if (isLight) Color(0xFF0B152D).copy(alpha = 0.04f) else Color.White.copy(alpha = 0.05f),
                                                        unfocusedContainerColor = if (isLight) Color(0xFF0B152D).copy(alpha = 0.04f) else Color.White.copy(alpha = 0.05f),
                                                        focusedBorderColor = accent,
                                                        unfocusedBorderColor = surfaces.card.hairline,
                                                        focusedTextColor = palette.textPrimary,
                                                        unfocusedTextColor = palette.textPrimary,
                                                        cursorColor = accent
                                                    ),
                                                    leadingIcon = {
                                                        Icon(
                                                            imageVector = appIcon(AppIconRole.KEY),
                                                            contentDescription = null,
                                                            tint = accent,
                                                            modifier = Modifier
                                                                .padding(start = 12.dp)
                                                                .size(20.dp)
                                                        )
                                                    },
                                                    trailingIcon = {
                                                        IconButton(
                                                            onClick = { showStashDbKey = !showStashDbKey },
                                                            modifier = Modifier.padding(end = 4.dp)
                                                        ) {
                                                            Icon(
                                                                imageVector = appIcon(if (showStashDbKey) AppIconRole.VISIBILITY_OFF else AppIconRole.VISIBILITY),
                                                                contentDescription = if (showStashDbKey) "Hide API Key" else "Show API Key",
                                                                tint = palette.textSecondary
                                                            )
                                                        }
                                                    },
                                                    visualTransformation = if (showStashDbKey) VisualTransformation.None else PasswordVisualTransformation(),
                                                    singleLine = true,
                                                    maxLines = 1,
                                                    shape = RoundedCornerShape(DshSettingsTokens.RadiusMd),
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .height(56.dp)
                                                        .testTag("stashdb_api_key_input")
                                                )

                                                Text(
                                                    text = "Get API key from stashdb.org profile",
                                                    fontSize = 12.sp,
                                                    color = surfaces.textTertiary,
                                                    modifier = Modifier.padding(start = 4.dp, top = 6.dp)
                                                )
                                            }

                                            SettingsDivider(showHairline = true)

                                            Column(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(vertical = 14.dp, horizontal = 16.dp)
                                            ) {
                                                Text(
                                                    text = "JAVStash.org API Key",
                                                    style = MaterialTheme.typography.bodyLarge.copy(
                                                        fontSize = 15.sp,
                                                        fontWeight = FontWeight.Medium
                                                    ),
                                                    color = palette.textPrimary
                                                )

                                                Spacer(modifier = Modifier.height(10.dp))

                                                OutlinedTextField(
                                                    value = javstashKey,
                                                    onValueChange = {
                                                        javstashKey = it
                                                        viewModel.updateSettings(currentSettings.copy(javstashApiKey = it.trim()))
                                                    },
                                                    placeholder = {
                                                        Text(
                                                            "Paste JAVStash.org API token here...",
                                                            fontSize = 14.sp,
                                                            color = surfaces.textTertiary
                                                        )
                                                    },
                                                    textStyle = LocalTextStyle.current.copy(
                                                        fontSize = 14.sp,
                                                        lineHeight = 20.sp,
                                                        color = palette.textPrimary
                                                    ),
                                                    colors = OutlinedTextFieldDefaults.colors(
                                                        focusedContainerColor = if (isLight) Color(0xFF0B152D).copy(alpha = 0.04f) else Color.White.copy(alpha = 0.05f),
                                                        unfocusedContainerColor = if (isLight) Color(0xFF0B152D).copy(alpha = 0.04f) else Color.White.copy(alpha = 0.05f),
                                                        focusedBorderColor = accent,
                                                        unfocusedBorderColor = surfaces.card.hairline,
                                                        focusedTextColor = palette.textPrimary,
                                                        unfocusedTextColor = palette.textPrimary,
                                                        cursorColor = accent
                                                    ),
                                                    leadingIcon = {
                                                        Icon(
                                                            imageVector = appIcon(AppIconRole.KEY),
                                                            contentDescription = null,
                                                            tint = accent,
                                                            modifier = Modifier
                                                                .padding(start = 12.dp)
                                                                .size(20.dp)
                                                        )
                                                    },
                                                    trailingIcon = {
                                                        IconButton(
                                                            onClick = { showJavstashKey = !showJavstashKey },
                                                            modifier = Modifier.padding(end = 4.dp)
                                                        ) {
                                                            Icon(
                                                                imageVector = appIcon(if (showJavstashKey) AppIconRole.VISIBILITY_OFF else AppIconRole.VISIBILITY),
                                                                contentDescription = if (showJavstashKey) "Hide API Key" else "Show API Key",
                                                                tint = palette.textSecondary
                                                            )
                                                        }
                                                    },
                                                    visualTransformation = if (showJavstashKey) VisualTransformation.None else PasswordVisualTransformation(),
                                                    singleLine = true,
                                                    maxLines = 1,
                                                    shape = RoundedCornerShape(DshSettingsTokens.RadiusMd),
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .height(56.dp)
                                                        .testTag("javstash_api_key_input")
                                                )

                                                Text(
                                                    text = "Get API key from javstash.org profile",
                                                    fontSize = 12.sp,
                                                    color = surfaces.textTertiary,
                                                    modifier = Modifier.padding(start = 4.dp, top = 6.dp)
                                                )
                                            }
                                        }
                                    }

                                    Column {
                                        SettingsSectionHeader(text = "AI Subtitle Translation")
                                        GroupedCard {
                                            Column(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(vertical = 14.dp, horizontal = 16.dp)
                                            ) {
                                                Text(
                                                    text = "Gemini API Key",
                                                    style = MaterialTheme.typography.bodyLarge.copy(
                                                        fontSize = 15.sp,
                                                        fontWeight = FontWeight.Medium
                                                    ),
                                                    color = palette.textPrimary
                                                )

                                                Spacer(modifier = Modifier.height(10.dp))

                                                OutlinedTextField(
                                                    value = geminiKey,
                                                    onValueChange = {
                                                        geminiKey = it
                                                        viewModel.updateSettings(currentSettings.copy(geminiApiKey = it.trim()))
                                                    },
                                                    placeholder = {
                                                        Text(
                                                            "Paste Gemini API key here...",
                                                            fontSize = 14.sp,
                                                            color = surfaces.textTertiary
                                                        )
                                                    },
                                                    textStyle = LocalTextStyle.current.copy(
                                                        fontSize = 14.sp,
                                                        lineHeight = 20.sp,
                                                        color = palette.textPrimary
                                                    ),
                                                    colors = OutlinedTextFieldDefaults.colors(
                                                        focusedContainerColor = if (isLight) Color(0xFF0B152D).copy(alpha = 0.04f) else Color.White.copy(alpha = 0.05f),
                                                        unfocusedContainerColor = if (isLight) Color(0xFF0B152D).copy(alpha = 0.04f) else Color.White.copy(alpha = 0.05f),
                                                        focusedBorderColor = accent,
                                                        unfocusedBorderColor = surfaces.card.hairline,
                                                        focusedTextColor = palette.textPrimary,
                                                        unfocusedTextColor = palette.textPrimary,
                                                        cursorColor = accent
                                                    ),
                                                    leadingIcon = {
                                                        Icon(
                                                            imageVector = appIcon(AppIconRole.KEY),
                                                            contentDescription = null,
                                                            tint = accent,
                                                            modifier = Modifier
                                                                .padding(start = 12.dp)
                                                                .size(20.dp)
                                                        )
                                                    },
                                                    trailingIcon = {
                                                        IconButton(
                                                            onClick = { showGeminiKey = !showGeminiKey },
                                                            modifier = Modifier.padding(end = 4.dp)
                                                        ) {
                                                            Icon(
                                                                imageVector = appIcon(if (showGeminiKey) AppIconRole.VISIBILITY_OFF else AppIconRole.VISIBILITY),
                                                                contentDescription = if (showGeminiKey) "Hide API Key" else "Show API Key",
                                                                tint = palette.textSecondary
                                                            )
                                                        }
                                                    },
                                                    visualTransformation = if (showGeminiKey) VisualTransformation.None else PasswordVisualTransformation(),
                                                    singleLine = true,
                                                    maxLines = 1,
                                                    shape = RoundedCornerShape(DshSettingsTokens.RadiusMd),
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .height(56.dp)
                                                        .testTag("gemini_api_key_input")
                                                )

                                                Text(
                                                    text = "Used to translate Kanime English subtitles into Arabic (Google AI Studio)",
                                                    fontSize = 12.sp,
                                                    color = surfaces.textTertiary,
                                                    modifier = Modifier.padding(start = 4.dp, top = 6.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        SettingsSection.FILTER -> {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .verticalScroll(scrollState)
                                    .padding(top = topBarTotalHeight, bottom = 116.dp)
                            ) {
                                SettingsLargePageHeader(
                                    title = section.title(),
                                    scrollOffsetPx = scrollState.value.toFloat()
                                )
                                SettingsFilterSection(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = DshSettingsTokens.PageGutter),
                                    enableStudioFilter = currentSettings.enableStudioFilter,
                                    onEnableStudioFilterChange = {
                                        viewModel.updateSettings(currentSettings.copy(enableStudioFilter = it))
                                    },
                                    blockMalePerformers = currentSettings.blockMalePerformers,
                                    onBlockMalePerformersChange = {
                                        viewModel.updateSettings(currentSettings.copy(blockMalePerformers = it))
                                    },
                                    blockedStudioNames = currentSettings.blockedStudioNames,
                                    onBlockStudio = { name -> viewModel.blockStudio(null, name) },
                                    onUnblockStudio = { name -> viewModel.unblockStudio(name) },
                                    onClearAll = { viewModel.clearAllBlockedStudios() }
                                )
                            }
                        }
                        SettingsSection.PROFILE -> {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .verticalScroll(scrollState)
                                    .padding(top = topBarTotalHeight, bottom = 116.dp)
                            ) {
                                SettingsLargePageHeader(
                                    title = section.title(),
                                    scrollOffsetPx = scrollState.value.toFloat()
                                )
                                DataBackupSection(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = DshSettingsTokens.PageGutter),
                                    onExportJson = { viewModel.exportDataJson() },
                                    onImportJson = { jsonStr -> viewModel.importJsonData(jsonStr) },
                                    supabaseSyncState = supabaseSyncState,
                                    onSupabaseSignIn = { identifier, pwd -> viewModel.supabaseSignIn(identifier, pwd) },
                                    onSupabaseSignUp = { username, email, pwd -> viewModel.supabaseSignUp(username, email, pwd) },
                                    onSupabaseVerifyOtp = { email, otp -> viewModel.supabaseVerifyEmailOtp(email, otp) },
                                    onSupabaseResendConfirmation = { email -> viewModel.supabaseResendConfirmation(email) },
                                    onSupabaseDismissConfirmation = { viewModel.supabaseDismissConfirmationBanner() },
                                    onClearSupabaseStatus = { viewModel.clearSupabaseStatus() },
                                    onSupabaseSignOut = { viewModel.supabaseSignOut() },
                                    onUpdateSupabaseAvatarProfile = { url, x, y, z -> viewModel.updateSupabaseAvatarProfile(url, x, y, z) },
                                    onVerifySupabasePassword = { pwd -> viewModel.verifySupabaseAccountPassword(pwd) },
                                    onDeleteAllSupabaseCloudData = { verifiedPwd -> viewModel.deleteAllSupabaseCloudData(verifiedPwd) },
                                    onDeleteSupabaseAccount = { verifiedPwd -> viewModel.deleteSupabaseAccount(verifiedPwd) },
                                    onSupabaseSyncNow = { viewModel.requestManualSupabaseUpload() },
                                    onSupabaseRestoreNow = { viewModel.restoreFromSupabaseNow() },
                                    onToggleSupabaseAutoSync = { enabled -> viewModel.setSupabaseAutoSync(enabled) },
                                    onRefreshBackupEstimate = { viewModel.refreshBackupSizeEstimate() },
                                    onRetryCloudVerification = { viewModel.retryCloudVerificationAndSync() },
                                    onResolveConflictSmartMerge = { viewModel.resolveSupabaseConflictSmartMerge() },
                                    onResolveConflictRestore = { viewModel.resolveSupabaseConflictRestore() },
                                    onResolveConflictOverwrite = { viewModel.resolveSupabaseConflictOverwrite() },
                                    onDismissConflictPrompt = { viewModel.dismissSupabaseConflictPrompt() },
                                    onCreateManualSnapshot = { viewModel.createManualSnapshotNow() },
                                    onRestoreSnapshot = { snapshotId, smartMerge -> viewModel.restoreSnapshotById(snapshotId, smartMerge) },
                                    onDeleteSnapshot = { snapshotId -> viewModel.deleteSnapshotById(snapshotId) },
                                    autoLocalBackupState = autoLocalBackupState,
                                    onSelectAutoBackupFolder = { treeUri -> viewModel.onAutoLocalBackupFolderSelected(treeUri) },
                                    onToggleAutoLocalBackup = { enabled -> viewModel.setAutoLocalBackupEnabled(enabled) },
                                    onRunAutoLocalBackupNow = { viewModel.runAutoLocalBackupNow(force = true, silent = false) },
                                    onQuickRestoreLocalBackup = { viewModel.quickRestoreLatestLocalBackup() },
                                    onRefreshAutoLocalBackupState = { viewModel.refreshAutoLocalBackupState() }
                                )
                            }
                        }
                        SettingsSection.SAMPLE_DATA -> {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .verticalScroll(scrollState)
                                    .padding(top = topBarTotalHeight, bottom = 116.dp)
                            ) {
                                SettingsLargePageHeader(
                                    title = section.title(),
                                    scrollOffsetPx = scrollState.value.toFloat()
                                )
                                SettingsSampleDataSection(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = DshSettingsTokens.PageGutter),
                                    sampleDataStatus = sampleDataStatus,
                                    accentColor = accent,
                                    onLoadSample = {
                                        viewModel.importSampleDataset { count ->
                                            sampleDataStatus = "Loaded $count sample scenes successfully!"
                                        }
                                    },
                                    onClearSample = {
                                        viewModel.clearSampleDataset { count ->
                                            sampleDataStatus = "Cleared $count sample scenes!"
                                        }
                                    }
                                )
                            }
                        }
                    }
                }

                // Exact dsh-Go floating transparent TopBar with BackdropVeil & 44dp chrome glass buttons
                SettingsBackdropVeil(
                    scrollOffsetPx = if (hasLargeHeader) activeScrollOffsetPx else 60f,
                    height = topBarTotalHeight + 18.dp,
                    surfaces = surfaces,
                    modifier = Modifier.align(Alignment.TopCenter)
                )

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter)
                        .padding(top = statusBarTopPadding)
                        .height(DshSettingsTokens.TopBarHeight)
                        .padding(horizontal = 10.dp)
                ) {
                    SettingsGlassIconButton(
                        icon = appIcon(AppIconRole.BACK),
                        contentDescription = "Back",
                        onClick = { handleBack() },
                        surfaces = surfaces,
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .testTag("back_button")
                    )

                    AnimatedContent(
                        targetState = currentSection,
                        transitionSpec = {
                            fadeIn(animationSpec = tween(180, easing = LinearOutSlowInEasing)) togetherWith
                                fadeOut(animationSpec = tween(140, easing = FastOutLinearInEasing))
                        },
                        label = "settings_topbar_title",
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(horizontal = 60.dp)
                    ) { sec ->
                        Text(
                            text = sec.title(),
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 17.sp,
                                lineHeight = 22.sp
                            ),
                            color = palette.textPrimary,
                            maxLines = 1,
                            modifier = Modifier.graphicsLayer {
                                alpha = barTitleAlpha
                                translationY = (1f - barTitleAlpha) * 12f
                            }
                        )
                    }

                    if (currentSection == SettingsSection.CATALOGUES_MANAGEMENT) {
                        SettingsGlassIconButton(
                            icon = appIcon(AppIconRole.ADD),
                            contentDescription = "Add Catalogue",
                            onClick = { showAddCatalogueSheet = true },
                            surfaces = surfaces,
                            modifier = Modifier
                                .align(Alignment.CenterEnd)
                                .testTag("catalogues_management_add_button")
                        )
                    }
                }
            }
        }
    }
}
