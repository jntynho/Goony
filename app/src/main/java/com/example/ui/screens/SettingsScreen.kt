package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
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
    val accent = LocalAccentColor.current
    val settingsColors = rememberSettingsColors()

    val currentSettingsRaw by viewModel.settings.collectAsStateWithLifecycle()
    val currentSettings = currentSettingsRaw ?: SettingsEntity()
    val supabaseSyncState by viewModel.supabaseSyncState.collectAsStateWithLifecycle()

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
    val currentScreen by viewModel.screenState.collectAsStateWithLifecycle()
    val isSettingsScreenActive = currentScreen is ScreenState.Settings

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
    var openRestoreHistoryRequest by remember { mutableStateOf(false) }
    val sectionBackStack = remember { mutableStateListOf<SettingsSection>() }

    LaunchedEffect(isSettingsScreenActive) {
        if (isSettingsScreenActive && viewModel.initialSettingsSection != null) {
            val targetSec = when (viewModel.initialSettingsSection) {
                "DISPLAY" -> SettingsSection.DISPLAY
                "CAPTIONS" -> SettingsSection.CAPTIONS
                "CATALOGUES_MANAGEMENT" -> SettingsSection.CATALOGUES_MANAGEMENT
                "PRIVACY" -> SettingsSection.PRIVACY
                "NOTIFICATIONS" -> SettingsSection.NOTIFICATIONS
                "INTEGRATIONS" -> SettingsSection.INTEGRATIONS
                "FILTER" -> SettingsSection.FILTER
                "PROFILE", "DATA_BACKUP" -> SettingsSection.PROFILE
                "SAMPLE_DATA" -> SettingsSection.SAMPLE_DATA
                else -> null
            }
            viewModel.initialSettingsSection = null
            if (targetSec != null && targetSec != currentSection) {
                currentSection = targetSec
            }
        }
    }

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
        if (currentSection != SettingsSection.PROFILE) {
            openRestoreHistoryRequest = false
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

    BackHandler(enabled = isSettingsScreenActive) {
        handleBack()
    }

    val currentIconStyle = LocalAppIconStyle.current
    val settingsSafeIconStyle = remember(currentIconStyle) {
        if (currentIconStyle == AppIconStyle.SOLID) AppIconStyle.OUTLINE else currentIconStyle
    }

    val statusBarTopPadding = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBarBottomPadding = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val contentTopPadding = statusBarTopPadding + SettingsTokens.TopBarHeight + 12.dp
    val contentBottomPadding = navBarBottomPadding + 32.dp

    CompositionLocalProvider(LocalAppIconStyle provides settingsSafeIconStyle) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(settingsColors.background)
        ) {
            AnimatedContent(
                targetState = currentSection,
                modifier = Modifier
                    .fillMaxSize()
                    .clipToBounds(),
                transitionSpec = settingsTransitionSpec(),
                label = "settings_navigation"
            ) { section ->
                val scrollState = rememberRestorableScrollState(
                    scrollKey = "settings_scroll_${section.name}",
                    viewModel = viewModel
                )

                when (section) {
                    SettingsSection.MAIN_MENU -> {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(scrollState)
                                .padding(top = contentTopPadding, bottom = contentBottomPadding)
                        ) {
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
                                .padding(top = statusBarTopPadding + SettingsTokens.TopBarHeight)
                        )
                    }
                    SettingsSection.DISPLAY -> {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(scrollState)
                                .padding(top = contentTopPadding, bottom = contentBottomPadding)
                        ) {
                            SettingsDisplaySection(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = SettingsTokens.PageGutter),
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
                                },
                                showKanimeCatalogIcons = currentSettings.showKanimeCatalogIcons,
                                onShowKanimeCatalogIconsChange = {
                                    viewModel.updateSettings(currentSettings.copy(showKanimeCatalogIcons = it))
                                }
                            )
                        }
                    }
                    SettingsSection.CAPTIONS -> {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(scrollState)
                                .padding(top = contentTopPadding, bottom = contentBottomPadding)
                        ) {
                            SettingsCaptionsSection(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = SettingsTokens.PageGutter),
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
                                .padding(top = contentTopPadding, bottom = contentBottomPadding)
                        ) {
                            SettingsPrivacySection(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = SettingsTokens.PageGutter),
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
                        val allActors by viewModel.allActors.collectAsStateWithLifecycle()
                        val allStudios by viewModel.allStudios.collectAsStateWithLifecycle()
                        val customPornhubCatalogues by viewModel.customPornhubCatalogues.collectAsStateWithLifecycle()
                        val customXhamsterCatalogues by viewModel.customXhamsterCatalogues.collectAsStateWithLifecycle()
                        val deletedCatalogIds by viewModel.deletedCatalogIds.collectAsStateWithLifecycle()
                        val savedOnlyhavenCreators by viewModel.savedOnlyhavenCreators.collectAsStateWithLifecycle()
                        val isSendingTestNotification by viewModel.isSendingTestNotification.collectAsStateWithLifecycle()
                        val backgroundSyncState by viewModel.backgroundSyncState.collectAsStateWithLifecycle()

                        val isSexMexDeleted = remember(deletedCatalogIds) {
                            deletedCatalogIds.any {
                                it.equals(
                                    com.example.notifications.NotificationSyncEngine.SEXMEX_CATALOG_ID,
                                    ignoreCase = true
                                )
                            }
                        }
                        val pornhubNotificationItems = remember(customPornhubCatalogues, deletedCatalogIds) {
                            val deletedLower = deletedCatalogIds
                                .map { it.trim().lowercase(java.util.Locale.US) }
                                .toSet()
                            customPornhubCatalogues
                                .filter { it.id.trim().lowercase(java.util.Locale.US) !in deletedLower }
                                .map { cat ->
                                    WebNotificationCatalogueItem(
                                        id = cat.id,
                                        name = cat.modelName.trim().ifBlank { "Pornhub Catalogue" },
                                        avatarUrl = cat.avatarUrl.trim(),
                                        badgeType = cat.badgeType.trim()
                                    )
                                }
                        }
                        val xhamsterNotificationItems = remember(customXhamsterCatalogues, deletedCatalogIds) {
                            val deletedLower = deletedCatalogIds
                                .map { it.trim().lowercase(java.util.Locale.US) }
                                .toSet()
                            customXhamsterCatalogues
                                .filter { it.id.trim().lowercase(java.util.Locale.US) !in deletedLower }
                                .map { cat ->
                                    WebNotificationCatalogueItem(
                                        id = cat.id,
                                        name = cat.modelName.trim().ifBlank { "xHamster Catalogue" },
                                        avatarUrl = cat.avatarUrl.trim(),
                                        badgeType = cat.badgeType.trim()
                                    )
                                }
                        }

                        var hasNotificationPermission by remember {
                            mutableStateOf(com.example.data.util.SceneNotificationHelper.hasNotificationPermission(context))
                        }
                        var isBatteryOptimizationIgnored by remember {
                            mutableStateOf(viewModel.isBatteryOptimizationIgnored())
                        }
                        var notificationStatusMessage by remember { mutableStateOf("") }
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
                                        notificationStatusMessage = if (entity != null) {
                                            "Sent test notification: \"${entity.sceneTitle}\" (${entity.sourceName})"
                                        } else {
                                            "Could not fetch a random scene for test notification."
                                        }
                                    }
                                } else {
                                    notificationStatusMessage = "Permission denied. Enable notifications in System Settings to receive alerts."
                                }
                            } else {
                                notificationStatusMessage = if (effectiveGranted) {
                                    "Notifications enabled."
                                } else {
                                    "Permission denied. Enable notifications in System Settings."
                                }
                            }
                        }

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
                                .padding(top = contentTopPadding, bottom = contentBottomPadding)
                        ) {
                            SettingsNotificationsSection(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = SettingsTokens.PageGutter),
                                hasPermission = hasNotificationPermission,
                                isSendingTest = isSendingTestNotification,
                                statusMessage = notificationStatusMessage,
                                monitoredActorsCount = allActors.size,
                                monitoredStudiosCount = allStudios.size,
                                sexMexNotificationsEnabled = backgroundSyncState.sexMexNotificationsEnabled,
                                isSexMexDeleted = isSexMexDeleted,
                                pornhubNotificationsEnabled = backgroundSyncState.pornhubNotificationsEnabled,
                                pornhubCatalogues = pornhubNotificationItems,
                                enabledPornhubCatalogueIds = backgroundSyncState.enabledPornhubCatalogueIds,
                                xhamsterNotificationsEnabled = backgroundSyncState.xhamsterNotificationsEnabled,
                                xhamsterCatalogues = xhamsterNotificationItems,
                                enabledXhamsterCatalogueIds = backgroundSyncState.enabledXhamsterCatalogueIds,
                                onlyhavenNotificationsEnabled = backgroundSyncState.onlyhavenNotificationsEnabled,
                                savedOnlyhavenCreatorsCount = savedOnlyhavenCreators.size,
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
                                onSexMexNotificationsChange = { enabled ->
                                    viewModel.setSexMexNotificationsEnabled(enabled)
                                },
                                onPornhubNotificationsChange = { enabled ->
                                    viewModel.setPornhubNotificationsEnabled(enabled)
                                },
                                onPornhubCatalogueNotificationChange = { catalogueId, enabled ->
                                    viewModel.setPornhubCatalogueNotificationEnabled(catalogueId, enabled)
                                },
                                onXhamsterNotificationsChange = { enabled ->
                                    viewModel.setXhamsterNotificationsEnabled(enabled)
                                },
                                onXhamsterCatalogueNotificationChange = { catalogueId, enabled ->
                                    viewModel.setXhamsterCatalogueNotificationEnabled(catalogueId, enabled)
                                },
                                onOnlyhavenNotificationsChange = { enabled ->
                                    viewModel.setOnlyhavenNotificationsEnabled(enabled)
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
                                            notificationStatusMessage = when {
                                                entity == null -> "Could not fetch a random scene for test notification."
                                                !hasNotificationPermission -> "Saved to in-app history only (phone notifications disabled): \"${entity.sceneTitle}\""
                                                else -> "Sent test notification: \"${entity.sceneTitle}\" (${entity.sourceName})"
                                            }
                                        }
                                    }
                                },
                                onSmartPowerGuardChange = { enabled ->
                                    viewModel.setSmartPowerGuardEnabled(enabled)
                                },
                                onOpenBatteryOptimizationSettings = {
                                    viewModel.openBatteryOptimizationSettings()
                                }
                            )
                        }
                    }
                    SettingsSection.INTEGRATIONS -> {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(scrollState)
                                .padding(top = contentTopPadding, bottom = contentBottomPadding)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = SettingsTokens.PageGutter),
                                verticalArrangement = Arrangement.spacedBy(SettingsTokens.GroupSpacing)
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
                                        SettingsApiKeyField(
                                            label = "StashDB API Key",
                                            value = stashDbKey,
                                            onValueChange = {
                                                stashDbKey = it
                                                viewModel.updateSettings(currentSettings.copy(stashDbApiKey = it.trim()))
                                            },
                                            placeholder = "Paste StashDB API token here...",
                                            helperText = "Get API key from stashdb.org profile",
                                            isVisible = showStashDbKey,
                                            onToggleVisibility = { showStashDbKey = !showStashDbKey },
                                            testTag = "stashdb_api_key_input",
                                            colors = settingsColors
                                        )
                                        SettingsDivider()
                                        SettingsApiKeyField(
                                            label = "JAVStash.org API Key",
                                            value = javstashKey,
                                            onValueChange = {
                                                javstashKey = it
                                                viewModel.updateSettings(currentSettings.copy(javstashApiKey = it.trim()))
                                            },
                                            placeholder = "Paste JAVStash.org API token here...",
                                            helperText = "Get API key from javstash.org profile",
                                            isVisible = showJavstashKey,
                                            onToggleVisibility = { showJavstashKey = !showJavstashKey },
                                            testTag = "javstash_api_key_input",
                                            colors = settingsColors
                                        )
                                    }
                                }

                                Column {
                                    SettingsSectionHeader(text = "AI Subtitle Translation")
                                    GroupedCard {
                                        SettingsApiKeyField(
                                            label = "Gemini API Key",
                                            value = geminiKey,
                                            onValueChange = {
                                                geminiKey = it
                                                viewModel.updateSettings(currentSettings.copy(geminiApiKey = it.trim()))
                                            },
                                            placeholder = "Paste Gemini API key here...",
                                            helperText = "Used to translate Kanime English subtitles into Arabic (Google AI Studio)",
                                            isVisible = showGeminiKey,
                                            onToggleVisibility = { showGeminiKey = !showGeminiKey },
                                            testTag = "gemini_api_key_input",
                                            colors = settingsColors
                                        )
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
                                .padding(top = contentTopPadding, bottom = contentBottomPadding)
                        ) {
                            SettingsFilterSection(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = SettingsTokens.PageGutter),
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
                                .padding(top = contentTopPadding, bottom = contentBottomPadding)
                        ) {
                            DataBackupSection(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = SettingsTokens.PageGutter),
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
                                onUpdateSupabaseProfileMedia = { avatarUrl, ax, ay, az, bgUrl, bx, by, bz ->
                                    viewModel.updateSupabaseProfileMedia(
                                        rawAvatarUrl = avatarUrl,
                                        avatarPosX = ax,
                                        avatarPosY = ay,
                                        avatarZoom = az,
                                        rawBackgroundUrl = bgUrl,
                                        backgroundPosX = bx,
                                        backgroundPosY = by,
                                        backgroundZoom = bz
                                    )
                                },
                                onVerifySupabasePassword = { pwd -> viewModel.verifySupabaseAccountPassword(pwd) },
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
                                openRestoreHistoryRequest = openRestoreHistoryRequest,
                                onOpenRestoreHistoryHandled = { openRestoreHistoryRequest = false }
                            )
                        }
                    }
                    SettingsSection.SAMPLE_DATA -> {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(scrollState)
                                .padding(top = contentTopPadding, bottom = contentBottomPadding)
                        ) {
                            SettingsSampleDataSection(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = SettingsTokens.PageGutter),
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

            SettingsTopBar(
                currentSection = currentSection,
                statusBarTopPadding = statusBarTopPadding,
                onBack = { handleBack() },
                onAddCatalogue = if (currentSection == SettingsSection.CATALOGUES_MANAGEMENT) {
                    { showAddCatalogueSheet = true }
                } else {
                    null
                },
                onRestoreHistory = if (currentSection == SettingsSection.PROFILE && supabaseSyncState.isAuthenticated) {
                    { openRestoreHistoryRequest = true }
                } else {
                    null
                },
                restoreHistoryEnabled = !(supabaseSyncState.isSyncing ||
                    supabaseSyncState.isRestoring ||
                    supabaseSyncState.isDeletingAccount),
                colors = settingsColors,
                modifier = Modifier.align(Alignment.TopCenter)
            )
        }
    }
}

@Composable
private fun SettingsApiKeyField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    helperText: String,
    isVisible: Boolean,
    onToggleVisibility: () -> Unit,
    testTag: String,
    colors: SettingsColors
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 16.dp, horizontal = 20.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge.copy(
                fontSize = 15.5.sp,
                fontWeight = FontWeight.SemiBold
            ),
            color = colors.textPrimary
        )

        Spacer(modifier = Modifier.height(10.dp))

        com.example.ui.components.SettingsCapsuleTextField(
            value = value,
            onValueChange = onValueChange,
            placeholder = placeholder,
            colors = colors,
            leadingIcon = {
                Icon(
                    imageVector = appIcon(AppIconRole.KEY),
                    contentDescription = null,
                    tint = colors.textSecondary,
                    modifier = Modifier.size(19.dp)
                )
            },
            trailingIcon = {
                IconButton(
                    onClick = onToggleVisibility,
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        imageVector = appIcon(if (isVisible) AppIconRole.VISIBILITY_OFF else AppIconRole.VISIBILITY),
                        contentDescription = if (isVisible) "Hide API Key" else "Show API Key",
                        tint = colors.textSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            },
            visualTransformation = if (isVisible) VisualTransformation.None else PasswordVisualTransformation(),
            modifier = Modifier
                .fillMaxWidth()
                .testTag(testTag)
        )

        Text(
            text = helperText,
            fontSize = 12.sp,
            color = colors.textSecondary,
            modifier = Modifier.padding(start = 6.dp, top = 7.dp)
        )
    }
}
