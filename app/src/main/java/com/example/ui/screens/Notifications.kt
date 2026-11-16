package com.example.ui.screens

import android.Manifest
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.R
import com.example.data.local.entity.ActorEntity
import com.example.data.local.entity.NotificationEntity
import com.example.data.local.entity.StudioEntity
import com.example.data.util.SceneNotificationHelper
import com.example.ui.MainViewModel
import com.example.ui.components.AppTophead
import com.example.ui.components.NavIconType
import com.example.ui.components.VaultDialogShape
import com.example.ui.theme.LocalAccentColor
import com.example.ui.theme.LocalBetaTestPrivacy
import com.example.ui.theme.LocalVaultPalette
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotificationsScreen(
    viewModel: MainViewModel,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val palette = LocalVaultPalette.current
    val accent = LocalAccentColor.current
    val onAccentColor = if (accent.luminance() > 0.65f) Color(0xFF111418) else Color.White

    BackHandler(onBack = onBack)

    val notifications by viewModel.allNotifications.collectAsStateWithLifecycle()
    val unreadCount by viewModel.unreadNotificationsCount.collectAsStateWithLifecycle()
    val isChecking by viewModel.isCheckingNotifications.collectAsStateWithLifecycle()
    val allActors by viewModel.allActors.collectAsStateWithLifecycle()
    val allStudios by viewModel.allStudios.collectAsStateWithLifecycle()
    val savedModels by viewModel.savedChaturbateModels.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()

    var selectedTab by rememberSaveable { mutableStateOf(NotificationFilterTab.ALL) }
    var showFilterSheet by remember { mutableStateOf(false) }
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

    LaunchedEffect(Unit) {
        SceneNotificationHelper.ensureChannelCreated(context)
        hasSystemNotificationPermission = SceneNotificationHelper.hasNotificationPermission(context)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !hasSystemNotificationPermission) {
            permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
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

    val actorsByLookupKey = remember(allActors) {
        buildMap<String, ActorEntity> {
            allActors.forEach { actor ->
                if (actor.id.isNotBlank()) put("id:${actor.id.trim().lowercase()}", actor)
                if (!actor.stashDbId.isNullOrBlank()) put("stash:${actor.stashDbId.trim().lowercase()}", actor)
                if (actor.name.isNotBlank()) {
                    put("name:${actor.name.trim().lowercase()}", actor)
                    val cleaned = cleanPerformerName(actor.name).trim().lowercase()
                    if (cleaned.isNotBlank()) put("clean:$cleaned", actor)
                }
            }
        }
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
            shape = VaultDialogShape,
            containerColor = palette.dialogBg,
            title = {
                Text(
                    text = "Clear Notifications",
                    color = palette.textPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = "Are you sure you want to remove all notifications from your history?",
                    color = palette.textSecondary,
                    fontSize = 13.5.sp,
                    lineHeight = 19.sp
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
                        containerColor = accent,
                        contentColor = onAccentColor
                    ),
                    modifier = Modifier.testTag("notifications_confirm_clear_button")
                ) {
                    Text("Clear All", fontWeight = FontWeight.Bold, fontSize = 12.5.sp)
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = { showClearConfirmDialog = false },
                    shape = CircleShape,
                    border = BorderStroke(1.dp, palette.border),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = palette.textSecondary),
                    modifier = Modifier.testTag("notifications_cancel_clear_button")
                ) {
                    Text("Cancel", fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp)
                }
            }
        )
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = palette.surface,
        contentWindowInsets = WindowInsets.statusBars,
        topBar = {
            AppTophead(
                title = "Notifications",
                subtitle = when {
                    isChecking -> "Checking saved updates..."
                    unreadCount > 0 -> "$unreadCount unread"
                    notifications.isNotEmpty() -> "${notifications.size} total"
                    savedModels.isNotEmpty() -> "${allActors.size} actors • ${allStudios.size} studios • ${savedModels.size} models"
                    else -> "${allActors.size} actors • ${allStudios.size} studios monitored"
                },
                navIconType = NavIconType.BACK,
                onNavClick = onBack,
                actions = {
                    if (unreadCount > 0) {
                        IconButton(
                            onClick = {
                                viewModel.markAllNotificationsAsRead()
                                Toast.makeText(context, "All notifications marked as read", Toast.LENGTH_SHORT).show()
                            },
                            modifier = Modifier.testTag("notifications_mark_all_read_button")
                        ) {
                            Icon(
                                imageVector = appIcon(AppIconRole.CHECK),
                                contentDescription = "Mark All Read",
                                tint = palette.textPrimary
                            )
                        }
                    }

                    if (notifications.isNotEmpty()) {
                        IconButton(
                            onClick = { showClearConfirmDialog = true },
                            modifier = Modifier.testTag("notifications_clear_all_button")
                        ) {
                            Icon(
                                imageVector = appIcon(AppIconRole.DELETE),
                                contentDescription = "Clear All Notifications",
                                tint = palette.textPrimary
                            )
                        }
                    }

                    IconButton(
                        onClick = { showFilterSheet = true },
                        modifier = Modifier.testTag("notifications_filter_sort_button")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = appIcon(AppIconRole.SORT),
                                contentDescription = "Filter Notifications",
                                tint = palette.textPrimary
                            )
                            if (selectedTab != NotificationFilterTab.ALL) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .offset(x = 3.dp, y = (-2).dp)
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(accent)
                                )
                            }
                        }
                    }
                }
            )
        }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = paddingValues.calculateTopPadding())
        ) {
            if (!hasSystemNotificationPermission) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(accent.copy(alpha = 0.10f))
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = appIcon(AppIconRole.NOTIFICATION),
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(18.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Phone Notifications Disabled",
                                color = palette.textPrimary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "Enable system notifications for new scene alerts.",
                                color = palette.textSecondary,
                                fontSize = 11.5.sp,
                                lineHeight = 15.sp
                            )
                        }
                        Button(
                            onClick = {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                    permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                } else {
                                    runCatching {
                                        val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                                            putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                                        }
                                        context.startActivity(intent)
                                    }
                                }
                            },
                            shape = CircleShape,
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = accent,
                                contentColor = onAccentColor
                            ),
                            modifier = Modifier
                                .defaultMinSize(minWidth = 64.dp, minHeight = 48.dp)
                                .testTag("notifications_enable_permission_button")
                        ) {
                            Text("Enable", fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    HorizontalDivider(
                        thickness = 0.65.dp,
                        color = palette.border.copy(alpha = 0.35f)
                    )
                }
            }

            val pullRefreshState = rememberPullToRefreshState()
            PullToRefreshBox(
                state = pullRefreshState,
                isRefreshing = isChecking,
                onRefresh = {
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
                },
                indicator = {
                    PullToRefreshDefaults.Indicator(
                        state = pullRefreshState,
                        isRefreshing = isChecking,
                        containerColor = palette.dialogBg,
                        color = accent,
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
                                .size(68.dp)
                                .clip(CircleShape)
                                .background(palette.cardBg)
                                .border(1.dp, palette.border.copy(alpha = 0.6f), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = appIcon(AppIconRole.NOTIFICATION),
                                contentDescription = null,
                                tint = accent,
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
                            color = palette.textPrimary,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center
                        )
                        Text(
                            text = if (savedModels.isNotEmpty()) {
                                "You are monitoring ${allActors.size} saved actor${if (allActors.size == 1) "" else "s"}, ${allStudios.size} saved studio${if (allStudios.size == 1) "" else "s"}, and ${savedModels.size} saved model${if (savedModels.size == 1) "" else "s"}. New scenes and live streams will appear here and on your phone."
                            } else {
                                "You are monitoring ${allActors.size} saved actor${if (allActors.size == 1) "" else "s"} and ${allStudios.size} saved studio${if (allStudios.size == 1) "" else "s"}. Whenever a new scene is released after saving, you'll be notified here and on your phone."
                            },
                            color = palette.textSecondary,
                            fontSize = 13.sp,
                            lineHeight = 18.sp,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Button(
                            onClick = {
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
                            },
                            enabled = !isChecking,
                            shape = CircleShape,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = accent,
                                contentColor = onAccentColor
                            ),
                            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp),
                            modifier = Modifier.testTag("notifications_empty_check_now_button")
                        ) {
                            Text(
                                text = if (isChecking) "Checking..." else "Check Now",
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp
                            )
                        }
                    }
                }
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("notifications_list"),
                    contentPadding = PaddingValues(
                        top = 2.dp,
                        bottom = 116.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(0.dp)
                ) {
                    itemsIndexed(filteredNotifications, key = { _, item -> item.id }) { index, notification ->
                        val isActor = notification.sourceType.equals("ACTOR", ignoreCase = true)
                        val isLiveModel = notification.sourceType.equals("LIVE_MODEL", ignoreCase = true)
                        val srcIdKey = notification.sourceId.trim().lowercase()
                        val srcNameKey = notification.sourceName.trim().lowercase()
                        val matchedActor = if (isActor) {
                            actorsByLookupKey["id:$srcIdKey"]
                                ?: actorsByLookupKey["stash:$srcIdKey"]
                                ?: actorsByLookupKey["name:$srcNameKey"]
                                ?: actorsByLookupKey["clean:${cleanPerformerName(notification.sourceName).trim().lowercase()}"]
                        } else null
                        val matchedStudio = if (!isActor && !isLiveModel) {
                            studiosByLookupKey["id:$srcIdKey"]
                                ?: studiosByLookupKey["stash:$srcIdKey"]
                                ?: studiosByLookupKey["name:$srcNameKey"]
                                ?: notification.studioId?.trim()?.lowercase()?.let { studiosByLookupKey["stash:$it"] ?: studiosByLookupKey["id:$it"] }
                                ?: notification.studioName?.trim()?.lowercase()?.let { studiosByLookupKey["name:$it"] }
                        } else null

                        NotificationFlatRow(
                            notification = notification,
                            matchedActor = matchedActor,
                            matchedStudio = matchedStudio,
                            stashDbApiKey = settings.stashDbApiKey,
                            javstashApiKey = settings.javstashApiKey,
                            blurCovers = settings.blurCovers,
                            showBottomDivider = index < filteredNotifications.lastIndex,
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

    if (showFilterSheet) {
        val filterSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showFilterSheet = false },
            sheetState = filterSheetState,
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
                        text = "Filter Notifications",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = palette.textPrimary
                    )
                    AnimatedVisibility(
                        visible = selectedTab != NotificationFilterTab.ALL,
                        enter = fadeIn(tween(150)),
                        exit = fadeOut(tween(150))
                    ) {
                        Box(
                            modifier = Modifier
                                .height(48.dp)
                                .defaultMinSize(minWidth = 48.dp)
                                .clip(CircleShape)
                                .clickable {
                                    selectedTab = NotificationFilterTab.ALL
                                    showFilterSheet = false
                                }
                                .padding(horizontal = 12.dp)
                                .testTag("notifications_filter_reset_button"),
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

                Column(
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    NotificationFilterTab.entries.forEach { tab ->
                        val count = when (tab) {
                            NotificationFilterTab.ALL -> notifications.size
                            NotificationFilterTab.UNREAD -> unreadCount
                            NotificationFilterTab.ACTORS -> actorCount
                            NotificationFilterTab.STUDIOS -> studioCount
                        }
                        val isSelected = selectedTab == tab
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(
                                    if (isSelected) accent.copy(alpha = 0.12f) else Color.Transparent
                                )
                                .clickable {
                                    selectedTab = tab
                                    showFilterSheet = false
                                }
                                .defaultMinSize(minHeight = 48.dp)
                                .padding(horizontal = 14.dp, vertical = 10.dp)
                                .testTag("notifications_filter_${tab.name.lowercase()}"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = tab.label,
                                    fontSize = 15.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (isSelected) accent else palette.textPrimary
                                )
                                if (count > 0) {
                                    Box(
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(
                                                if (isSelected) accent.copy(alpha = 0.2f)
                                                else palette.surface
                                            )
                                            .padding(horizontal = 7.dp, vertical = 2.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = count.toString(),
                                            color = if (isSelected) accent else palette.textSecondary,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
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
                }
            }
        }
    }
}

@Composable
private fun NotificationFlatRow(
    notification: NotificationEntity,
    matchedActor: ActorEntity?,
    matchedStudio: StudioEntity?,
    stashDbApiKey: String,
    javstashApiKey: String,
    blurCovers: Boolean,
    showBottomDivider: Boolean,
    onBackfillSourceImage: (String) -> Unit,
    onClick: () -> Unit,
    onDelete: () -> Unit
) {
    val context = LocalContext.current
    val palette = LocalVaultPalette.current
    val accent = LocalAccentColor.current
    val isBetaPrivacy = LocalBetaTestPrivacy.current
    val isUnread = !notification.isRead
    val isActorSource = notification.sourceType.equals("ACTOR", ignoreCase = true)
    val isLiveModelSource = notification.sourceType.equals("LIVE_MODEL", ignoreCase = true)
    val isStudioSource = !isActorSource && !isLiveModelSource
    val isPortraitAvatar = isActorSource || isLiveModelSource

    val sceneJsonFallbackImage = remember(notification.id, notification.sceneJson, isPortraitAvatar, notification.sourceId, notification.sourceName) {
        extractFallbackImageFromSceneJson(
            sceneJson = notification.sceneJson,
            isActorSource = isPortraitAvatar,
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
        if (!isLiveModelSource && (primaryImageUrl.isNullOrBlank() || isImageLoadError) && fetchedLiveImageUrl == null && !isSexMexStudio) {
            val isJav = notification.isJavStash || matchedActor?.isJavStash == true || matchedStudio?.isJavStash == true
            val apiKey = if (isJav) {
                javstashApiKey.ifBlank { com.example.data.TestDefaults.JAVSTASH_KEY }
            } else {
                stashDbApiKey.ifBlank { com.example.data.TestDefaults.STASHDB_KEY }
            }
            val resolved = if (isActorSource) {
                val cleanName = cleanPerformerName(notification.sourceName).ifBlank { notification.sourceName.trim() }
                if (cleanName.isNotBlank()) {
                    com.example.network.StashDbApiService.resolvePerformerAvatarFromStashDb(
                        performerName = cleanName,
                        apiKey = apiKey,
                        isJavStash = isJav
                    )
                } else null
            } else {
                val studioName = notification.sourceName.trim().ifBlank { notification.studioName?.trim().orEmpty() }
                if (studioName.isNotBlank()) {
                    com.example.network.StashDbApiService.resolveStudioLogoFromStashDb(
                        studioName = studioName,
                        apiKey = apiKey,
                        isJavStash = isJav
                    )
                } else null
            }
            val cleanResolved = resolved?.trim()?.replace("http://", "https://")?.takeIf { it.isNotEmpty() }
            if (!cleanResolved.isNullOrBlank() && cleanResolved != primaryImageUrl) {
                fetchedLiveImageUrl = cleanResolved
                onBackfillSourceImage(cleanResolved)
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

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (isUnread) accent.copy(alpha = 0.045f) else Color.Transparent)
            .clickable(onClick = onClick)
            .testTag("notification_card_${notification.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Circular Actor, Live Model, or Studio Avatar
            Box(
                modifier = Modifier
                    .size(58.dp)
                    .clip(CircleShape)
                    .background(if (isPortraitAvatar) palette.surface else studioCustomBg)
                    .border(
                        width = if (isUnread) 1.4.dp else 0.8.dp,
                        color = if (isUnread) accent.copy(alpha = 0.65f) else palette.border.copy(alpha = 0.35f),
                        shape = CircleShape
                    ),
                contentAlignment = Alignment.Center
            ) {
                if (isPortraitAvatar) {
                    if (!effectiveImageUrl.isNullOrBlank()) {
                        val z = (matchedActor?.imageZoom ?: 1.0f).coerceIn(1f, 3f)
                        val biasX = ((matchedActor?.imagePositionX ?: 50f).coerceIn(0f, 100f) - 50f) / 50f
                        val biasY = ((matchedActor?.imagePositionY ?: 0f).coerceIn(0f, 100f) - 50f) / 50f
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
                            alignment = BiasAlignment(biasX, biasY),
                            onError = {
                                if (effectiveImageUrl == primaryImageUrl) {
                                    isImageLoadError = true
                                }
                            },
                            modifier = Modifier
                                .fillMaxSize()
                                .privacyImageBlur(enabled = blurCovers || isBetaPrivacy)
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
                                    } else {
                                        Modifier
                                    }
                                )
                        )
                    } else {
                        Text(
                            text = notification.sourceName.trim().take(1).uppercase().ifEmpty { "?" },
                            color = palette.textSecondary,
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
                                color = Color.White.copy(alpha = 0.8f),
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            // Right Clean Content Column (Title, Studio & Date for Actor / 1 Performer & Date for Studio)
            Box(
                modifier = Modifier.weight(1f)
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(end = 36.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = notification.sourceName,
                            color = if (isUnread) accent else palette.textPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )

                        Text(
                            text = formatNotificationRelativeTime(notification.createdAt),
                            color = palette.textMuted,
                            fontSize = 10.5.sp
                        )
                    }

                    Text(
                        text = notification.sceneTitle,
                        color = palette.textPrimary,
                        fontSize = 14.sp,
                        fontWeight = if (isUnread) FontWeight.SemiBold else FontWeight.Normal,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        lineHeight = 18.5.sp,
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
                    notification.sceneCode,
                    singleStudioPerformerName,
                    isActorSource,
                    isStudioSource,
                    isLiveModelSource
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
                            isLiveModelSource -> {
                                if (!notification.sceneCode.isNullOrBlank()) {
                                    add(notification.sceneCode)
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
                        color = palette.textSecondary.copy(alpha = 0.85f),
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Normal,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                }

                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .offset(x = 12.dp, y = (-12).dp)
                        .size(48.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onDelete)
                        .testTag("notification_delete_${notification.id}"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = appIcon(AppIconRole.CANCEL_CLOSE),
                        contentDescription = "Remove Notification",
                        tint = palette.textMuted.copy(alpha = 0.78f),
                        modifier = Modifier.size(15.dp)
                    )
                }
            }
        }

        if (showBottomDivider) {
            HorizontalDivider(
                thickness = 0.65.dp,
                color = palette.border.copy(alpha = 0.35f),
                modifier = Modifier.padding(start = 86.dp, end = 16.dp)
            )
        }
    }
}

private fun extractFirstPerformerNameFromSceneJson(sceneJson: String): String? {
    if (sceneJson.isBlank()) return null
    return try {
        val obj = org.json.JSONObject(sceneJson)
        val arrays = listOfNotNull(
            obj.optJSONArray("femalePerformers"),
            obj.optJSONArray("performers"),
            obj.optJSONArray("allPerformers")
        )
        var firstAnyName: String? = null
        for (arr in arrays) {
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
            val arrays = listOfNotNull(
                obj.optJSONArray("femalePerformers"),
                obj.optJSONArray("performers"),
                obj.optJSONArray("allPerformers")
            )
            for (arr in arrays) {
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
            }
            for (arr in arrays) {
                for (i in 0 until arr.length()) {
                    val pImg = arr.optJSONObject(i)?.optString("imageUrl")?.trim().orEmpty()
                    if (pImg.isNotEmpty()) return pImg
                }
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
