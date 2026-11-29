package com.example.ui.screens

import android.Manifest
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.R
import com.example.data.local.entity.ActorEntity
import com.example.data.local.entity.NotificationEntity
import com.example.data.local.entity.StudioEntity
import com.example.data.util.SceneNotificationHelper
import com.example.ui.MainViewModel
import com.example.ui.components.GroupedCard
import com.example.ui.components.SettingsCircleIconButton
import com.example.ui.components.SettingsColors
import com.example.ui.components.SettingsExpandableVisibility
import com.example.ui.components.SettingsTokens
import com.example.ui.components.applyActorZoomAndPan
import com.example.ui.components.rememberSettingsColors
import com.example.ui.theme.LocalAccentColor
import com.example.ui.theme.LocalBetaTestPrivacy
import com.example.ui.theme.icons.AppIconRole
import com.example.ui.theme.icons.appIcon
import com.example.ui.theme.parseHexColor
import com.example.ui.theme.privacyImageBlur
import java.util.concurrent.TimeUnit

enum class NotificationFilterTab(val label: String) {
    ALL("All"),
    UNREAD("Unread"),
    ACTORS("Actors"),
    STUDIOS("Studios")
}

private val failedNotificationBackfillKeys = java.util.Collections.synchronizedSet(mutableSetOf<String>())

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotificationsScreen(
    viewModel: MainViewModel,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val colors = rememberSettingsColors()
    val accent = LocalAccentColor.current

    BackHandler(onBack = onBack)

    val notifications by viewModel.allNotifications.collectAsStateWithLifecycle()
    val unreadCount by viewModel.unreadNotificationsCount.collectAsStateWithLifecycle()
    val isChecking by viewModel.isCheckingNotifications.collectAsStateWithLifecycle()
    val allActors by viewModel.allActors.collectAsStateWithLifecycle()
    val allStudios by viewModel.allStudios.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()

    var selectedTab by rememberSaveable { mutableStateOf(NotificationFilterTab.ALL) }
    var showClearConfirmDialog by remember { mutableStateOf(false) }

    var hasSystemNotificationPermission by remember {
        mutableStateOf(SceneNotificationHelper.hasNotificationPermission(context))
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasSystemNotificationPermission = granted && SceneNotificationHelper.hasNotificationPermission(context)
        if (granted) {
            Toast.makeText(context, "Phone notifications enabled", Toast.LENGTH_SHORT).show()
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasSystemNotificationPermission = SceneNotificationHelper.hasNotificationPermission(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    val transitionSettledState = com.example.ui.components.LocalScreenTransitionSettledState.current

    LaunchedEffect(Unit) {
        com.example.ui.components.awaitScreenTransitionSettled(transitionSettledState)
        SceneNotificationHelper.ensureChannelCreated(context)
        hasSystemNotificationPermission = SceneNotificationHelper.hasNotificationPermission(context)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !hasSystemNotificationPermission &&
            !SceneNotificationHelper.hasRequestedRuntimePermission(context)
        ) {
            SceneNotificationHelper.markRuntimePermissionRequested(context)
            permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    val runManualRefreshCheck: () -> Unit = {
        if (!isChecking) {
            viewModel.checkNewScenesForNotifications { newFound ->
                val msg = if (newFound > 0) {
                    "Found $newFound new notification${if (newFound > 1) "s" else ""}!"
                } else {
                    "Everything is up to date"
                }
                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
            }
        }
    }

    val actorCount = remember(notifications) {
        notifications.count { it.sourceType.equals("ACTOR", ignoreCase = true) }
    }
    val studioCount = remember(notifications) {
        notifications.count { it.sourceType.equals("STUDIO", ignoreCase = true) }
    }

    val filteredNotifications = remember(notifications, selectedTab) {
        when (selectedTab) {
            NotificationFilterTab.ALL -> notifications
            NotificationFilterTab.UNREAD -> notifications.filter { !it.isRead }
            NotificationFilterTab.ACTORS -> notifications.filter { it.sourceType.equals("ACTOR", ignoreCase = true) }
            NotificationFilterTab.STUDIOS -> notifications.filter { it.sourceType.equals("STUDIO", ignoreCase = true) }
        }
    }

    val notificationsListState = com.example.ui.components.rememberRestorableLazyListState(
        scrollKey = "notifications_list_${selectedTab.name}",
        viewModel = viewModel,
        itemCount = filteredNotifications.size
    )

    val savedActorIndex = remember(allActors) {
        com.example.data.util.ActorLookupIndex(allActors)
    }

    val studiosByLookupKey = remember(allStudios) {
        buildMap<String, StudioEntity> {
            allStudios.forEach { studio ->
                if (studio.id.isNotBlank()) put("id:${studio.id.trim().lowercase()}", studio)
                if (!studio.stashDbId.isNullOrBlank()) put("stash:${studio.stashDbId.trim().lowercase()}", studio)
                if (studio.name.isNotBlank()) put("name:${studio.name.trim().lowercase()}", studio)
            }
        }
    }

    if (showClearConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showClearConfirmDialog = false },
            shape = RoundedCornerShape(SettingsTokens.CardRadius),
            containerColor = colors.cardContainer,
            tonalElevation = 0.dp,
            title = {
                Text(
                    text = "Clear Notifications",
                    color = colors.textPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = "Are you sure you want to remove all notifications from your history?",
                    color = colors.textSecondary,
                    fontSize = 14.sp,
                    lineHeight = 20.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.clearAllNotifications()
                        showClearConfirmDialog = false
                        Toast.makeText(context, "Notifications cleared", Toast.LENGTH_SHORT).show()
                    },
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.danger,
                        contentColor = Color.White
                    ),
                    modifier = Modifier
                        .defaultMinSize(minHeight = 44.dp)
                        .testTag("notifications_confirm_clear_button")
                ) {
                    Text("Clear All", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                }
            },
            dismissButton = {
                Button(
                    onClick = { showClearConfirmDialog = false },
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.buttonContainer,
                        contentColor = colors.textPrimary
                    ),
                    modifier = Modifier
                        .defaultMinSize(minHeight = 44.dp)
                        .testTag("notifications_cancel_clear_button")
                ) {
                    Text("Cancel", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                }
            }
        )
    }

    val statusBarTopPadding = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val subtitleText = when {
        isChecking -> "Checking saved updates..."
        unreadCount > 0 -> "$unreadCount unread"
        notifications.isNotEmpty() -> "${notifications.size} total"
        else -> "${allActors.size} actors · ${allStudios.size} studios"
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = colors.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            NotificationsSettingsTopBar(
                subtitle = subtitleText,
                statusBarTopPadding = statusBarTopPadding,
                showMarkAllRead = unreadCount > 0,
                showClearAll = notifications.isNotEmpty(),
                onBack = onBack,
                onMarkAllRead = {
                    viewModel.markAllNotificationsAsRead()
                    Toast.makeText(context, "All notifications marked as read", Toast.LENGTH_SHORT).show()
                },
                onClearAll = { showClearConfirmDialog = true },
                colors = colors
            )
        }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = paddingValues.calculateTopPadding())
        ) {
            // Scrollable capsule filter tabs
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = SettingsTokens.PageGutter, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                NotificationFilterTab.entries.forEach { tab ->
                    val count = when (tab) {
                        NotificationFilterTab.ALL -> notifications.size
                        NotificationFilterTab.UNREAD -> unreadCount
                        NotificationFilterTab.ACTORS -> actorCount
                        NotificationFilterTab.STUDIOS -> studioCount
                    }
                    NotificationsFilterPill(
                        label = tab.label,
                        count = count,
                        selected = selectedTab == tab,
                        colors = colors,
                        onClick = { selectedTab = tab },
                        modifier = Modifier.testTag("notifications_filter_${tab.name.lowercase()}")
                    )
                }
            }

            // Smooth expandable matte permission card
            SettingsExpandableVisibility(
                visible = !hasSystemNotificationPermission,
                label = "notifications_permission_card"
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            start = SettingsTokens.PageGutter,
                            end = SettingsTokens.PageGutter,
                            top = 4.dp,
                            bottom = 8.dp
                        )
                ) {
                    GroupedCard(
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(colors.buttonContainer),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = appIcon(AppIconRole.NOTIFICATION),
                                    contentDescription = null,
                                    tint = colors.textPrimary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = "Phone Notifications Off",
                                    color = colors.textPrimary,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "Enable system alerts for new scene releases.",
                                    color = colors.textSecondary,
                                    fontSize = 12.sp,
                                    lineHeight = 16.sp
                                )
                            }
                            Button(
                                onClick = {
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                        !SceneNotificationHelper.shouldOpenSettingsForPermission(context)
                                    ) {
                                        SceneNotificationHelper.markRuntimePermissionRequested(context)
                                        permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                    } else {
                                        SceneNotificationHelper.openAppNotificationSettings(context)
                                    }
                                },
                                shape = CircleShape,
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = colors.primaryButtonBg,
                                    contentColor = colors.primaryButtonText
                                ),
                                modifier = Modifier
                                    .defaultMinSize(minWidth = 64.dp, minHeight = 42.dp)
                                    .testTag("notifications_enable_permission_button")
                            ) {
                                Text("Enable", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }

            val pullRefreshState = rememberPullToRefreshState()
            PullToRefreshBox(
                state = pullRefreshState,
                isRefreshing = isChecking,
                onRefresh = runManualRefreshCheck,
                indicator = {
                    PullToRefreshDefaults.Indicator(
                        state = pullRefreshState,
                        isRefreshing = isChecking,
                        containerColor = colors.cardContainer,
                        color = colors.textPrimary,
                        modifier = Modifier.align(Alignment.TopCenter)
                    )
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clipToBounds()
            ) {
                if (filteredNotifications.isEmpty()) {
                    BoxWithConstraints(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = maxHeight)
                                .padding(horizontal = 28.dp, vertical = 24.dp)
                                .padding(bottom = 84.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(72.dp)
                                        .clip(CircleShape)
                                        .background(colors.cardContainer),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = appIcon(AppIconRole.NOTIFICATION),
                                        contentDescription = null,
                                        tint = colors.textPrimary,
                                        modifier = Modifier.size(30.dp)
                                    )
                                }
                                Text(
                                    text = when (selectedTab) {
                                        NotificationFilterTab.UNREAD -> "No Unread Notifications"
                                        NotificationFilterTab.ACTORS -> "No Actor Notifications Yet"
                                        NotificationFilterTab.STUDIOS -> "No Studio Notifications Yet"
                                        NotificationFilterTab.ALL -> "No Notifications Yet"
                                    },
                                    color = colors.textPrimary,
                                    fontSize = 17.sp,
                                    fontWeight = FontWeight.Bold,
                                    textAlign = TextAlign.Center
                                )
                                Text(
                                    text = "You are monitoring ${allActors.size} saved actor${if (allActors.size == 1) "" else "s"} and ${allStudios.size} saved studio${if (allStudios.size == 1) "" else "s"}. Whenever a new scene is released after saving, you'll be notified here and on your phone.",
                                    color = colors.textSecondary,
                                    fontSize = 13.5.sp,
                                    lineHeight = 19.sp,
                                    textAlign = TextAlign.Center
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Button(
                                    onClick = runManualRefreshCheck,
                                    enabled = !isChecking,
                                    shape = CircleShape,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = colors.primaryButtonBg,
                                        contentColor = colors.primaryButtonText,
                                        disabledContainerColor = colors.buttonContainer,
                                        disabledContentColor = colors.textSecondary
                                    ),
                                    contentPadding = PaddingValues(horizontal = 24.dp, vertical = 12.dp),
                                    modifier = Modifier
                                        .defaultMinSize(minHeight = 48.dp)
                                        .testTag("notifications_empty_check_now_button")
                                ) {
                                    Text(
                                        text = if (isChecking) "Checking..." else "Check Now",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 14.sp
                                    )
                                }
                            }
                        }
                    }
                } else {
                    LazyColumn(
                        state = notificationsListState,
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("notifications_list"),
                        contentPadding = PaddingValues(
                            start = SettingsTokens.PageGutter,
                            end = SettingsTokens.PageGutter,
                            top = 6.dp,
                            bottom = 116.dp
                        ),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(filteredNotifications, key = { it.id }) { notification ->
                            val isActor = notification.sourceType.equals("ACTOR", ignoreCase = true)
                            val srcIdKey = notification.sourceId.trim().lowercase()
                            val srcNameKey = notification.sourceName.trim().lowercase()
                            val matchedActor = if (isActor) {
                                savedActorIndex.find(id = notification.sourceId, name = notification.sourceName)
                            } else null
                            val matchedStudio = if (!isActor) {
                                studiosByLookupKey["id:$srcIdKey"]
                                    ?: studiosByLookupKey["stash:$srcIdKey"]
                                    ?: studiosByLookupKey["name:$srcNameKey"]
                                    ?: notification.studioId?.trim()?.lowercase()?.let { studiosByLookupKey["stash:$it"] ?: studiosByLookupKey["id:$it"] }
                                    ?: notification.studioName?.trim()?.lowercase()?.let { studiosByLookupKey["name:$it"] }
                            } else null

                            NotificationSettingsCard(
                                notification = notification,
                                matchedActor = matchedActor,
                                matchedStudio = matchedStudio,
                                stashDbApiKey = settings.stashDbApiKey,
                                javstashApiKey = settings.javstashApiKey,
                                blurCovers = settings.blurCovers,
                                colors = colors,
                                accent = accent,
                                onBackfillSourceImage = { resolvedUrl ->
                                    viewModel.backfillNotificationSourceImage(
                                        notification = notification,
                                        resolvedImageUrl = resolvedUrl,
                                        matchedActor = matchedActor,
                                        matchedStudio = matchedStudio
                                    )
                                },
                                onClick = {
                                    viewModel.openNotificationScene(notification)
                                },
                                onDelete = {
                                    viewModel.deleteNotification(notification.id)
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NotificationsSettingsTopBar(
    subtitle: String,
    statusBarTopPadding: Dp,
    showMarkAllRead: Boolean,
    showClearAll: Boolean,
    onBack: () -> Unit,
    onMarkAllRead: () -> Unit,
    onClearAll: () -> Unit,
    colors: SettingsColors,
    modifier: Modifier = Modifier
) {
    val totalHeight = statusBarTopPadding + SettingsTokens.TopBarHeight
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(totalHeight)
            .background(colors.background)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = statusBarTopPadding)
                .height(SettingsTokens.TopBarHeight)
                .padding(horizontal = 12.dp)
        ) {
            SettingsCircleIconButton(
                icon = appIcon(AppIconRole.BACK),
                contentDescription = "Back",
                onClick = onBack,
                colors = colors,
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .testTag("back_button")
            )

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(horizontal = if (showMarkAllRead && showClearAll) 104.dp else 64.dp)
            ) {
                Text(
                    text = "Notifications",
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
                        lineHeight = 21.sp
                    ),
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontSize = 11.5.sp,
                        lineHeight = 14.sp,
                        fontWeight = FontWeight.Medium
                    ),
                    color = colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(
                modifier = Modifier.align(Alignment.CenterEnd),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                if (showMarkAllRead) {
                    SettingsCircleIconButton(
                        icon = appIcon(AppIconRole.CHECK),
                        contentDescription = "Mark All Read",
                        onClick = onMarkAllRead,
                        colors = colors,
                        modifier = Modifier.testTag("notifications_mark_all_read_button")
                    )
                }
                if (showClearAll) {
                    SettingsCircleIconButton(
                        icon = appIcon(AppIconRole.DELETE),
                        contentDescription = "Clear All Notifications",
                        onClick = onClearAll,
                        colors = colors,
                        modifier = Modifier.testTag("notifications_clear_all_button")
                    )
                }
            }
        }
    }
}

@Composable
private fun NotificationsFilterPill(
    label: String,
    count: Int,
    selected: Boolean,
    colors: SettingsColors,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val pillBg by animateColorAsState(
        targetValue = if (selected) colors.primaryButtonBg else colors.cardContainer,
        animationSpec = tween(durationMillis = 180, easing = LinearOutSlowInEasing),
        label = "notif_pill_bg"
    )
    val pillContent by animateColorAsState(
        targetValue = if (selected) colors.primaryButtonText else colors.textSecondary,
        animationSpec = tween(durationMillis = 180, easing = LinearOutSlowInEasing),
        label = "notif_pill_text"
    )
    val badgeBg by animateColorAsState(
        targetValue = if (selected) colors.primaryButtonText.copy(alpha = 0.16f) else colors.buttonContainer,
        animationSpec = tween(durationMillis = 180, easing = LinearOutSlowInEasing),
        label = "notif_pill_badge_bg"
    )

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .height(48.dp)
            .clickable(
                role = Role.Tab,
                onClick = onClick
            )
    ) {
        Row(
            modifier = Modifier
                .height(38.dp)
                .clip(CircleShape)
                .background(pillBg)
                .padding(horizontal = 15.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Text(
                text = label,
                color = pillContent,
                fontSize = 13.5.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1
            )
            if (count > 0) {
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(badgeBg)
                        .padding(horizontal = 6.5.dp, vertical = 1.5.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = count.toString(),
                        color = pillContent,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun NotificationSettingsCard(
    notification: NotificationEntity,
    matchedActor: ActorEntity?,
    matchedStudio: StudioEntity?,
    stashDbApiKey: String,
    javstashApiKey: String,
    blurCovers: Boolean,
    colors: SettingsColors,
    accent: Color,
    onBackfillSourceImage: (String) -> Unit,
    onClick: () -> Unit,
    onDelete: () -> Unit
) {
    val context = LocalContext.current
    val isBetaPrivacy = LocalBetaTestPrivacy.current
    val isUnread = !notification.isRead
    val isActorSource = notification.sourceType.equals("ACTOR", ignoreCase = true)
    val isStudioSource = !isActorSource
    val isPortraitAvatar = isActorSource

    val sceneJsonFallbackImage = remember(notification.id, notification.sceneJson, isActorSource, notification.sourceId, notification.sourceName) {
        extractFallbackImageFromSceneJson(
            sceneJson = notification.sceneJson,
            isActorSource = isActorSource,
            sourceId = notification.sourceId,
            sourceName = notification.sourceName
        )
    }

    val initialActorImageUrl = remember(matchedActor?.imageUrl, notification.sourceImageUrl, sceneJsonFallbackImage) {
        (matchedActor?.imageUrl?.trim()?.takeIf { it.isNotEmpty() }
            ?: notification.sourceImageUrl.trim().takeIf { it.isNotEmpty() }
            ?: sceneJsonFallbackImage)
            ?.replace("http://", "https://")
    }

    val initialStudioLogoUrl = remember(
        matchedStudio?.logoUrl,
        matchedStudio?.imageUrl,
        notification.sourceImageUrl,
        notification.studioLogo,
        sceneJsonFallbackImage,
        notification.sourceName,
        notification.studioName
    ) {
        (matchedStudio?.logoUrl?.trim()?.takeIf { it.isNotEmpty() }
            ?: matchedStudio?.imageUrl?.trim()?.takeIf { it.isNotEmpty() }
            ?: notification.sourceImageUrl.trim().takeIf { it.isNotEmpty() }
            ?: notification.studioLogo?.trim()?.takeIf { it.isNotEmpty() }
            ?: sceneJsonFallbackImage
            ?: com.example.network.StashDbApiService.getCachedStudioLogo(notification.sourceName)
            ?: notification.studioName?.let { com.example.network.StashDbApiService.getCachedStudioLogo(it) })
            ?.replace("http://", "https://")
    }

    var fetchedLiveImageUrl by remember(notification.id) { mutableStateOf<String?>(null) }
    var isImageLoadError by remember(notification.id, initialActorImageUrl, initialStudioLogoUrl) { mutableStateOf(false) }

    val primaryImageUrl = if (isPortraitAvatar) initialActorImageUrl else initialStudioLogoUrl
    val effectiveImageUrl = if (!isImageLoadError && !primaryImageUrl.isNullOrBlank()) {
        primaryImageUrl
    } else {
        fetchedLiveImageUrl
    }

    val isSexMexStudio = isStudioSource && (
        notification.sourceName.equals("SexMex", ignoreCase = true) ||
            notification.studioName.equals("SexMex", ignoreCase = true)
        )

    LaunchedEffect(notification.id, primaryImageUrl, isImageLoadError) {
        if ((primaryImageUrl.isNullOrBlank() || isImageLoadError) && fetchedLiveImageUrl == null && !isSexMexStudio) {
            val isJav = notification.isJavStash || matchedActor?.isJavStash == true || matchedStudio?.isJavStash == true
            val lookupName = if (isActorSource) {
                cleanPerformerName(notification.sourceName).ifBlank { notification.sourceName.trim() }
            } else {
                notification.sourceName.trim().ifBlank { notification.studioName?.trim().orEmpty() }
            }
            val backfillCacheKey = "${if (isActorSource) "A" else "S"}:${if (isJav) "J" else "M"}:${lookupName.lowercase()}"
            if (lookupName.isNotBlank() && backfillCacheKey !in failedNotificationBackfillKeys) {
                val apiKey = if (isJav) {
                    javstashApiKey.ifBlank { com.example.data.TestDefaults.JAVSTASH_KEY }
                } else {
                    stashDbApiKey.ifBlank { com.example.data.TestDefaults.STASHDB_KEY }
                }
                val resolved = if (isActorSource) {
                    com.example.network.StashDbApiService.resolvePerformerAvatarFromStashDb(
                        performerName = lookupName,
                        apiKey = apiKey,
                        isJavStash = isJav
                    )
                } else {
                    com.example.network.StashDbApiService.resolveStudioLogoFromStashDb(
                        studioName = lookupName,
                        apiKey = apiKey,
                        isJavStash = isJav
                    )
                }
                val cleanResolved = resolved?.trim()?.replace("http://", "https://")?.takeIf { it.isNotEmpty() }
                if (!cleanResolved.isNullOrBlank() && cleanResolved != primaryImageUrl) {
                    fetchedLiveImageUrl = cleanResolved
                    onBackfillSourceImage(cleanResolved)
                } else {
                    failedNotificationBackfillKeys.add(backfillCacheKey)
                }
            }
        } else if (!primaryImageUrl.isNullOrBlank() && notification.sourceImageUrl.isBlank()) {
            onBackfillSourceImage(primaryImageUrl)
        }
    }

    val studioCustomBg = remember(matchedStudio?.logoBgColor) {
        if (!matchedStudio?.logoBgColor.isNullOrBlank()) {
            parseHexColor(matchedStudio!!.logoBgColor, Color(0xFF000000))
        } else {
            Color(0xFF000000)
        }
    }

    val cardShape = RoundedCornerShape(SettingsTokens.CardRadius)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(cardShape)
            .background(colors.cardContainer)
            .clickable(onClick = onClick)
            .testTag("notification_card_${notification.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Circular Actor or Studio Avatar
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(CircleShape)
                    .background(if (isPortraitAvatar) colors.buttonContainer else studioCustomBg)
                    .border(
                        width = if (isUnread) 1.5.dp else 0.8.dp,
                        color = if (isUnread) accent.copy(alpha = 0.72f) else colors.divider,
                        shape = CircleShape
                    ),
                contentAlignment = Alignment.Center
            ) {
                if (isPortraitAvatar) {
                    if (!effectiveImageUrl.isNullOrBlank()) {
                        val framing = com.example.data.util.ActorPhotoFraming.resolveFraming(
                            savedActor = matchedActor,
                            fallbackImageUrl = effectiveImageUrl
                        )
                        AsyncImage(
                            model = remember(effectiveImageUrl) {
                                ImageRequest.Builder(context)
                                    .data(effectiveImageUrl)
                                    .size(200, 200)
                                    .crossfade(150)
                                    .build()
                            },
                            contentDescription = notification.sourceName,
                            contentScale = ContentScale.Crop,
                            alignment = BiasAlignment(framing.biasX, framing.biasY),
                            onError = {
                                if (effectiveImageUrl == primaryImageUrl) {
                                    isImageLoadError = true
                                }
                            },
                            modifier = Modifier
                                .fillMaxSize()
                                .privacyImageBlur(enabled = blurCovers || isBetaPrivacy)
                                .applyActorZoomAndPan(framing.zoom, framing.biasX, framing.biasY)
                        )
                    } else {
                        Text(
                            text = notification.sourceName.trim().take(1).uppercase().ifEmpty { "?" },
                            color = colors.textSecondary,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                } else {
                    when {
                        !effectiveImageUrl.isNullOrBlank() -> {
                            AsyncImage(
                                model = remember(effectiveImageUrl) {
                                    ImageRequest.Builder(context)
                                        .data(effectiveImageUrl)
                                        .size(200, 200)
                                        .crossfade(150)
                                        .build()
                                },
                                contentDescription = notification.sourceName,
                                contentScale = ContentScale.Fit,
                                onError = {
                                    if (effectiveImageUrl == primaryImageUrl) {
                                        isImageLoadError = true
                                    }
                                },
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(8.dp)
                                    .privacyImageBlur(enabled = blurCovers || isBetaPrivacy)
                            )
                        }
                        isSexMexStudio -> {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_sexmex),
                                contentDescription = notification.sourceName,
                                tint = Color.Unspecified,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(8.dp)
                                    .privacyImageBlur(enabled = blurCovers || isBetaPrivacy)
                            )
                        }
                        else -> {
                            Text(
                                text = notification.sourceName.trim().take(1).uppercase().ifEmpty { "?" },
                                color = Color.White.copy(alpha = 0.85f),
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            // Right Content Column (Source, Time, Scene Title, Metadata)
            Box(modifier = Modifier.weight(1f)) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(end = 34.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (isUnread) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(accent)
                            )
                        }
                        Text(
                            text = notification.sourceName,
                            color = if (isUnread) colors.textPrimary else colors.textSecondary,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = formatNotificationRelativeTime(notification.createdAt),
                            color = colors.chevron,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }

                    Text(
                        text = notification.sceneTitle,
                        color = colors.textPrimary,
                        fontSize = 14.5.sp,
                        fontWeight = if (isUnread) FontWeight.SemiBold else FontWeight.Medium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        lineHeight = 19.sp,
                        modifier = Modifier.padding(end = 28.dp)
                    )

                    val singleStudioPerformerName = remember(notification.id, notification.sceneJson, isStudioSource) {
                        if (isStudioSource) {
                            extractFirstPerformerNameFromSceneJson(notification.sceneJson)
                        } else null
                    }

                    val metaParts = remember(
                        notification.studioName,
                        notification.sceneDate,
                        singleStudioPerformerName,
                        isActorSource,
                        isStudioSource
                    ) {
                        buildList {
                            when {
                                isActorSource -> {
                                    if (!notification.studioName.isNullOrBlank()) {
                                        add(notification.studioName)
                                    }
                                    if (!notification.sceneDate.isNullOrBlank()) {
                                        add(notification.sceneDate)
                                    }
                                }
                                isStudioSource -> {
                                    if (!singleStudioPerformerName.isNullOrBlank()) {
                                        add(singleStudioPerformerName)
                                    }
                                    if (!notification.sceneDate.isNullOrBlank()) {
                                        add(notification.sceneDate)
                                    }
                                }
                            }
                        }.joinToString(" • ")
                    }

                    if (metaParts.isNotEmpty()) {
                        Text(
                            text = metaParts,
                            color = colors.textSecondary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Normal,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                // Discrete 48dp touch target dismiss button
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .offset(x = 12.dp, y = (-10).dp)
                        .size(48.dp)
                        .clip(CircleShape)
                        .clickable(
                            role = Role.Button,
                            onClick = onDelete
                        )
                        .testTag("notification_delete_${notification.id}"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = appIcon(AppIconRole.CANCEL_CLOSE),
                        contentDescription = "Remove Notification",
                        tint = colors.chevron,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}

private fun extractFirstPerformerNameFromSceneJson(sceneJson: String): String? {
    if (sceneJson.isBlank()) return null
    return try {
        val obj = org.json.JSONObject(sceneJson)
        val arr = obj.optJSONArray("performers") ?: return null
        var firstAnyName: String? = null
        for (i in 0 until arr.length()) {
            val p = arr.optJSONObject(i) ?: continue
            val rawName = p.optString("name").trim()
            if (rawName.isNotEmpty()) {
                val clean = cleanPerformerName(rawName).ifBlank { rawName }
                if (firstAnyName == null) firstAnyName = clean
                val gender = p.optString("gender").trim()
                if (!gender.equals("MALE", ignoreCase = true) &&
                    !gender.equals("TRANSGENDER_MALE", ignoreCase = true)
                ) {
                    return clean
                }
            }
        }
        firstAnyName
    } catch (_: Exception) {
        null
    }
}

private fun extractFallbackImageFromSceneJson(
    sceneJson: String,
    isActorSource: Boolean,
    sourceId: String,
    sourceName: String
): String? {
    if (sceneJson.isBlank()) return null
    return try {
        val obj = org.json.JSONObject(sceneJson)
        if (!isActorSource) {
            obj.optString("studioLogo").trim().takeIf { it.isNotEmpty() }
        } else {
            val cleanTarget = cleanPerformerName(sourceName).trim()
            val arr = obj.optJSONArray("performers") ?: return null
            for (i in 0 until arr.length()) {
                val p = arr.optJSONObject(i) ?: continue
                val pId = p.optString("id").trim()
                val pName = p.optString("name").trim()
                val pImg = p.optString("imageUrl").trim()
                if (pImg.isNotEmpty() && (
                        (sourceId.isNotBlank() && pId == sourceId.trim()) ||
                            pName.equals(sourceName.trim(), ignoreCase = true) ||
                            cleanPerformerName(pName).equals(cleanTarget, ignoreCase = true)
                        )
                ) {
                    return pImg
                }
            }
            for (i in 0 until arr.length()) {
                val pImg = arr.optJSONObject(i)?.optString("imageUrl")?.trim().orEmpty()
                if (pImg.isNotEmpty()) return pImg
            }
            null
        }
    } catch (_: Exception) {
        null
    }
}

private fun formatNotificationRelativeTime(timestampMs: Long): String {
    val diff = (System.currentTimeMillis() - timestampMs).coerceAtLeast(0L)
    val minutes = TimeUnit.MILLISECONDS.toMinutes(diff)
    val hours = TimeUnit.MILLISECONDS.toHours(diff)
    val days = TimeUnit.MILLISECONDS.toDays(diff)
    return when {
        minutes < 1 -> "Just now"
        minutes < 60 -> "${minutes}m ago"
        hours < 24 -> "${hours}h ago"
        days < 7 -> "${days}d ago"
        else -> "${days / 7}w ago"
    }
}
