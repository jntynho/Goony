package com.example.ui.screens

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.network.NetworkClient
import com.example.network.OnlyhavenAccountService
import com.example.network.OnlyhavenBrowserCapture
import com.example.ui.MainViewModel
import org.json.JSONObject
import com.example.ui.ScreenState
import com.example.ui.components.GroupedCard
import com.example.ui.components.SettingsCapsuleTextField
import com.example.ui.components.SettingsCircleIconButton
import com.example.ui.components.SettingsColors
import com.example.ui.components.SettingsConfirmBottomSheet
import com.example.ui.components.SettingsDivider
import com.example.ui.components.SettingsExpandableVisibility
import com.example.ui.components.SettingsFooterCaption
import com.example.ui.components.SettingsModalBottomSheet
import com.example.ui.components.SettingsNavigationChevron
import com.example.ui.components.SettingsRow
import com.example.ui.components.SettingsSectionHeader
import com.example.ui.components.SettingsTokens
import com.example.ui.components.rememberSettingsColors
import com.example.ui.theme.icons.AppIconRole
import com.example.ui.theme.icons.appIcon
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun OnlyhavenAccountScreen(
    viewModel: MainViewModel,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val colors = rememberSettingsColors()

    BackHandler(onBack = onBack)

    val accountState by viewModel.onlyhavenAccountState.collectAsStateWithLifecycle()
    val savedCreators by viewModel.savedOnlyhavenCreators.collectAsStateWithLifecycle()
    val savedPosts by viewModel.savedOnlyhavenPosts.collectAsStateWithLifecycle()

    var usernameInput by rememberSaveable { mutableStateOf("") }
    var passwordInput by rememberSaveable { mutableStateOf("") }
    var showPassword by rememberSaveable { mutableStateOf(false) }
    var isSignUpMode by rememberSaveable { mutableStateOf(false) }
    var showBrowserLoginSheet by rememberSaveable { mutableStateOf(false) }
    var showSignOutConfirmDialog by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(accountState.isAuthenticated) {
        if (accountState.isAuthenticated) {
            passwordInput = ""
            showBrowserLoginSheet = false
        }
    }

    LaunchedEffect(accountState.needsBrowserVerification) {
        if (accountState.needsBrowserVerification && !accountState.isAuthenticated) {
            showBrowserLoginSheet = true
            viewModel.consumeOnlyhavenBrowserVerificationTrigger()
        }
    }

    if (showSignOutConfirmDialog) {
        SettingsConfirmBottomSheet(
            title = "Log out",
            subtitle = "Your local saved models and posts will stay on this device",
            message = "Are you sure you want to log out of your Onlyhaven (cum.st) account?",
            confirmLabel = "Log out",
            cancelLabel = "Cancel",
            isDanger = true,
            iconRole = AppIconRole.EXTERNAL_PLAYER,
            cancelTestTag = "onlyhaven_cancel_signout_button",
            confirmTestTag = "onlyhaven_confirm_signout_button",
            onConfirm = {
                showSignOutConfirmDialog = false
                viewModel.signOutOnlyhavenAccount()
            },
            onDismissRequest = { showSignOutConfirmDialog = false },
            colors = colors
        )
    }

    if (showBrowserLoginSheet) {
        OnlyhavenBrowserLoginBottomSheet(
            fallbackUsername = usernameInput.trim(),
            colors = colors,
            onSessionCaptured = { capture ->
                showBrowserLoginSheet = false
                viewModel.onOnlyhavenBrowserSessionCaptured(
                    capture = capture,
                    fallbackUsername = usernameInput.trim()
                )
            },
            onDismiss = { showBrowserLoginSheet = false }
        )
    }

    val statusBarTopPadding = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val subtitleText = when {
        accountState.isSyncingFavorites -> "Syncing favorites with cum.st…"
        accountState.isAuthenticated -> "Connected to cum.st · ${savedCreators.size} models"
        else -> "cum.st Account & Favorites Sync"
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = colors.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            OnlyhavenAccountTopBar(
                subtitle = subtitleText,
                statusBarTopPadding = statusBarTopPadding,
                onBack = onBack,
                colors = colors
            )
        }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = paddingValues.calculateTopPadding())
                .verticalScroll(rememberScrollState())
                .padding(
                    start = SettingsTokens.PageGutter,
                    end = SettingsTokens.PageGutter,
                    top = 8.dp,
                    bottom = 48.dp
                ),
            verticalArrangement = Arrangement.spacedBy(SettingsTokens.GroupSpacing)
        ) {
            if (accountState.isAuthenticated) {
                val displayUsername = accountState.username.trim().ifBlank { "Onlyhaven User" }
                val avatarInitial = displayUsername.take(1).uppercase().ifBlank { "O" }
                val lastSyncLabel = if (accountState.lastSyncedAt > 0L) {
                    SimpleDateFormat("MMM d, HH:mm", Locale.US)
                        .format(Date(accountState.lastSyncedAt))
                } else {
                    "Just now"
                }

                // 1. Account Profile Card (Flat Matte Monochrome)
                Column {
                    SettingsSectionHeader(text = "Account")
                    GroupedCard(colors = colors) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 18.dp, vertical = 18.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(54.dp)
                                    .clip(CircleShape)
                                    .background(colors.buttonContainer),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = avatarInitial,
                                    color = colors.textPrimary,
                                    fontSize = 20.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Text(
                                    text = displayUsername,
                                    color = colors.textPrimary,
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "cum.st account · Last sync $lastSyncLabel",
                                    color = colors.textSecondary,
                                    fontSize = 12.5.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                // 2. Side-by-Side Saved Models & Saved Posts Cards
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        SettingsSectionHeader(text = "Saved Models")
                        GroupedCard(
                            colors = colors,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { viewModel.navigateTo(ScreenState.OnlyhavenSavedCreators) }
                                .testTag("onlyhaven_account_saved_models_card")
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Text(
                                    text = "${savedCreators.size}",
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colors.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "Synced on cum.st",
                                    fontSize = 12.5.sp,
                                    color = colors.textSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        SettingsSectionHeader(text = "Saved Posts")
                        GroupedCard(
                            colors = colors,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { viewModel.navigateTo(ScreenState.OnlyhavenSavedCreators) }
                                .testTag("onlyhaven_account_saved_posts_card")
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Text(
                                    text = "${savedPosts.size}",
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colors.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "Synced on cum.st",
                                    fontSize = 12.5.sp,
                                    color = colors.textSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                // 3. Actions Card
                Column {
                    SettingsSectionHeader(text = "Favorites & Session")
                    GroupedCard(colors = colors) {
                        SettingsRow(
                            title = if (accountState.isSyncingFavorites) "Syncing Favorites..." else "Sync Favorites Now",
                            subtitle = "Upload local saved models & pull account favorites",
                            iconRole = AppIconRole.REFRESH,
                            trailing = {
                                if (accountState.isSyncingFavorites) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp,
                                        color = colors.textPrimary
                                    )
                                } else {
                                    SettingsNavigationChevron()
                                }
                            },
                            onClick = if (!accountState.isSyncingFavorites) {
                                { viewModel.syncOnlyhavenAccountFavorites() }
                            } else null,
                            modifier = Modifier.testTag("onlyhaven_sync_favorites_button")
                        )

                        SettingsDivider(colors = colors)

                        SettingsRow(
                            title = "View Saved Models & Posts",
                            subtitle = "${savedCreators.size} models · ${savedPosts.size} posts",
                            iconRole = AppIconRole.HEART,
                            trailing = { SettingsNavigationChevron() },
                            onClick = { viewModel.navigateTo(ScreenState.OnlyhavenSavedCreators) },
                            modifier = Modifier.testTag("onlyhaven_open_saved_button")
                        )

                        SettingsDivider(colors = colors)

                        SettingsRow(
                            title = "Open cum.st Account Page",
                            subtitle = "Manage account on cum.st/account",
                            iconRole = AppIconRole.URL_LINK,
                            trailing = { SettingsNavigationChevron() },
                            onClick = {
                                runCatching {
                                    context.startActivity(
                                        Intent(Intent.ACTION_VIEW, Uri.parse(OnlyhavenAccountService.ACCOUNT_WEB_URL))
                                    )
                                }
                            },
                            modifier = Modifier.testTag("onlyhaven_open_web_account_button")
                        )

                        SettingsExpandableVisibility(
                            visible = !accountState.statusMessage.isNullOrBlank(),
                            label = "onlyhaven_signed_in_status"
                        ) {
                            val isErr = accountState.isError
                            Column(modifier = Modifier.fillMaxWidth()) {
                                SettingsDivider(colors = colors)
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 20.dp, vertical = 12.dp)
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
                                        text = accountState.statusMessage.orEmpty(),
                                        fontSize = 12.5.sp,
                                        lineHeight = 17.sp,
                                        color = if (isErr) colors.danger else colors.textPrimary
                                    )
                                }
                            }
                        }

                        SettingsDivider(colors = colors)

                        SettingsRow(
                            title = "Log out",
                            iconRole = AppIconRole.EXTERNAL_PLAYER,
                            danger = true,
                            onClick = { showSignOutConfirmDialog = true },
                            modifier = Modifier.testTag("onlyhaven_signout_button")
                        )
                    }

                    SettingsFooterCaption(
                        text = "When signed in to cum.st, your saved Onlyhaven models and posts are stored directly in your cum.st account while Supabase backs up only your lightweight login session."
                    )
                }
            } else {
                // =============================================================
                // FLAT MONOCHROME SIGN IN / SIGN UP CARD (MATCHING SETTINGS ACCOUNT)
                // =============================================================
                val canSubmitAuth = !accountState.isLoadingAuth &&
                    usernameInput.trim().isNotEmpty() &&
                    passwordInput.isNotEmpty()

                Column {
                    SettingsSectionHeader(text = "Account")

                    GroupedCard(colors = colors) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(20.dp)
                        ) {
                            AnimatedContent(
                                targetState = isSignUpMode,
                                transitionSpec = {
                                    fadeIn(tween(200, delayMillis = 30, easing = LinearOutSlowInEasing)) togetherWith
                                        fadeOut(tween(110, easing = FastOutLinearInEasing))
                                },
                                label = "oh_auth_header_copy"
                            ) { signUp ->
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(
                                        text = if (signUp) "Create Account" else "Sign In",
                                        fontSize = 19.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = colors.textPrimary
                                    )
                                    Text(
                                        text = if (signUp) {
                                            "Create a cum.st account to sync your Onlyhaven models and posts."
                                        } else {
                                            "Sign in with your cum.st account to sync saved models and posts directly."
                                        },
                                        fontSize = 13.sp,
                                        color = colors.textSecondary
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(16.dp))

                            SettingsCapsuleTextField(
                                value = usernameInput,
                                onValueChange = { usernameInput = it },
                                placeholder = "Username",
                                colors = colors,
                                leadingIcon = {
                                    Icon(
                                        imageVector = appIcon(AppIconRole.ACTOR),
                                        contentDescription = null,
                                        tint = colors.textSecondary,
                                        modifier = Modifier.size(19.dp)
                                    )
                                },
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Ascii,
                                    imeAction = ImeAction.Next
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("onlyhaven_username_input")
                            )

                            Spacer(modifier = Modifier.height(12.dp))

                            key(isSignUpMode) {
                                SettingsCapsuleTextField(
                                    value = passwordInput,
                                    onValueChange = { passwordInput = it },
                                    placeholder = "Password",
                                    colors = colors,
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
                                                viewModel.signInOnlyhavenAccount(
                                                    username = usernameInput,
                                                    password = passwordInput,
                                                    isSignUp = isSignUpMode
                                                )
                                            }
                                        }
                                    ),
                                    trailingIcon = {
                                        Box(
                                            modifier = Modifier
                                                .size(36.dp)
                                                .clip(CircleShape)
                                                .clickable(
                                                    interactionSource = remember { MutableInteractionSource() },
                                                    indication = null,
                                                    role = Role.Button,
                                                    onClick = { showPassword = !showPassword }
                                                )
                                                .testTag("onlyhaven_toggle_password_visibility"),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = appIcon(
                                                    if (showPassword) AppIconRole.VISIBILITY_OFF else AppIconRole.VISIBILITY
                                                ),
                                                contentDescription = if (showPassword) "Hide password" else "Show password",
                                                tint = colors.textSecondary,
                                                modifier = Modifier.size(19.dp)
                                            )
                                        }
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("onlyhaven_password_input")
                                )
                            }

                            Spacer(modifier = Modifier.height(16.dp))

                            // Primary Monochrome Pill Submit Button
                            Button(
                                onClick = {
                                    focusManager.clearFocus()
                                    viewModel.signInOnlyhavenAccount(
                                        username = usernameInput,
                                        password = passwordInput,
                                        isSignUp = isSignUpMode
                                    )
                                },
                                enabled = canSubmitAuth,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(50.dp)
                                    .testTag("onlyhaven_auth_submit_button"),
                                shape = CircleShape,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = colors.primaryButtonBg,
                                    contentColor = colors.primaryButtonText,
                                    disabledContainerColor = colors.buttonContainer,
                                    disabledContentColor = colors.textSecondary
                                )
                            ) {
                                if (accountState.isLoadingAuth) {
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

                            Spacer(modifier = Modifier.height(10.dp))

                            // Secondary Browser Sign-In Fallback Button (for Cloudflare / Turnstile)
                            Button(
                                onClick = {
                                    focusManager.clearFocus()
                                    showBrowserLoginSheet = true
                                },
                                enabled = !accountState.isLoadingAuth,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(46.dp)
                                    .testTag("onlyhaven_browser_login_button"),
                                shape = CircleShape,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = colors.buttonContainer,
                                    contentColor = colors.textPrimary
                                )
                            ) {
                                Icon(
                                    imageVector = appIcon(AppIconRole.URL_LINK),
                                    contentDescription = null,
                                    tint = colors.textPrimary,
                                    modifier = Modifier.size(17.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Browser Sign In (cum.st/account)",
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 13.5.sp
                                )
                            }

                            Spacer(modifier = Modifier.height(8.dp))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = if (isSignUpMode) "Already have an account?" else "Don't have an account?",
                                    fontSize = 13.sp,
                                    color = colors.textSecondary
                                )
                                TextButton(
                                    onClick = {
                                        focusManager.clearFocus()
                                        isSignUpMode = !isSignUpMode
                                        viewModel.clearOnlyhavenAccountStatus()
                                    },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag(if (isSignUpMode) "onlyhaven_tab_signin" else "onlyhaven_tab_signup")
                                ) {
                                    Text(
                                        text = if (isSignUpMode) "Sign in" else "Sign up",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = colors.textPrimary
                                    )
                                }
                            }

                            // Status Message Banner
                            SettingsExpandableVisibility(
                                visible = !accountState.statusMessage.isNullOrBlank(),
                                label = "onlyhaven_auth_status_banner"
                            ) {
                                val isErr = accountState.isError
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    Spacer(modifier = Modifier.height(10.dp))
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(14.dp))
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
                                            text = accountState.statusMessage.orEmpty(),
                                            fontSize = 12.5.sp,
                                            lineHeight = 17.sp,
                                            color = if (isErr) colors.danger else colors.textPrimary
                                        )
                                    }
                                }
                            }
                        }
                    }

                    SettingsFooterCaption(
                        text = "Sign in to upload your ${savedCreators.size} saved models and ${savedPosts.size} saved posts directly to your cum.st account. Your login session will be backed up to Supabase automatically."
                    )
                }
            }
        }
    }
}

@Composable
private fun OnlyhavenAccountTopBar(
    subtitle: String,
    statusBarTopPadding: Dp,
    onBack: () -> Unit,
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
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = statusBarTopPadding)
                .height(SettingsTokens.TopBarHeight)
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SettingsCircleIconButton(
                icon = appIcon(AppIconRole.BACK),
                contentDescription = "Back",
                onClick = onBack,
                colors = colors,
                modifier = Modifier.testTag("onlyhaven_account_back_button")
            )

            Column(
                horizontalAlignment = Alignment.Start,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 10.dp, end = 8.dp)
            ) {
                Text(
                    text = "Onlyhaven Account",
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
        }
    }
}

private const val CUMST_OBSERVER_JS = """
(function() {
  try {
    if (location.protocol !== 'https:' || (location.hostname !== 'cum.st' && !location.hostname.endsWith('.cum.st'))) return;
    if (window.__ohProbeInstalled) return;
    window.__ohProbeInstalled = true;
    window.__ohCaptured = { token: '', username: '', userId: '', signedIn: false, endpoints: {} };

    function recordPath(urlStr) {
      try {
        var u = new URL(urlStr, location.origin);
        if (u.origin !== location.origin) return null;
        var p = u.pathname + (u.search || '');
        if (!p.toLowerCase().startsWith('/api/')) return null;
        var l = p.toLowerCase();
        var ep = window.__ohCaptured.endpoints;
        if (l.endsWith('/login') || l.indexOf('/login?') >= 0) ep.login = p;
        else if (l.endsWith('/register') || l.endsWith('/signup')) ep.register = p;
        else if (l.endsWith('/logout') || l.endsWith('/signout')) ep.logout = p;
        else if ((l.indexOf('favorite') >= 0 || l.indexOf('bookmark') >= 0) && (l.indexOf('type=artist') >= 0 || l.indexOf('type=creator') >= 0 || l.endsWith('/creators') || l.endsWith('/artists'))) ep.fav_creators = p;
        else if ((l.indexOf('favorite') >= 0 || l.indexOf('bookmark') >= 0) && (l.indexOf('type=post') >= 0 || l.endsWith('/posts'))) ep.fav_posts = p;
        else if (l === '/api/v1/account' || l.endsWith('/me') || l.endsWith('/session') || l.endsWith('/profile')) ep.me = p;
        return p;
      } catch (e) { return null; }
    }

    function inspectJsonPayload(path, data) {
      if (!data || typeof data !== 'object') return;
      var c = window.__ohCaptured;
      var t = data.token || data.access_token || data.accessToken || data.jwt || (data.data && data.data.token);
      if (typeof t === 'string' && t.length >= 16) c.token = t;
      var uObj = data.user || data.account || (data.props && data.props.account) || data.data || data;
      if (uObj && typeof uObj === 'object') {
        var name = uObj.username || uObj.name || uObj.displayName || uObj.login;
        if (typeof name === 'string' && name.trim().length > 0) c.username = name.trim();
        var uid = uObj.id || uObj.userId || uObj.user_id;
        if (uid !== undefined && uid !== null && String(uid).trim().length > 0) c.userId = String(uid).trim();
      }
      var l = (path || '').toLowerCase();
      if (l.indexOf('/login') >= 0 || l.indexOf('/register') >= 0 || l.indexOf('/account') >= 0 || l.endsWith('/me')) {
        if (c.username || c.userId || c.token || data.authenticated === true || data.loggedIn === true) {
          c.signedIn = true;
        }
      }
    }

    if (typeof window.fetch === 'function') {
      var origFetch = window.fetch;
      window.fetch = function(input, init) {
        var reqUrl = (typeof input === 'string') ? input : (input && input.url ? input.url : '');
        var p = recordPath(reqUrl);
        return origFetch.apply(this, arguments).then(function(resp) {
          try {
            if (p && resp && resp.ok) {
              var ct = (resp.headers && resp.headers.get('content-type')) || '';
              if (ct.indexOf('application/json') >= 0) {
                resp.clone().json().then(function(j) { inspectJsonPayload(p, j); }).catch(function(){});
              } else if (p.toLowerCase().indexOf('/login') >= 0) {
                window.__ohCaptured.signedIn = true;
              }
            }
          } catch (e) {}
          return resp;
        });
      };
    }

    if (typeof XMLHttpRequest !== 'undefined') {
      var origOpen = XMLHttpRequest.prototype.open;
      XMLHttpRequest.prototype.open = function(method, url) {
        this.__ohPath = recordPath(url);
        return origOpen.apply(this, arguments);
      };
      var origSend = XMLHttpRequest.prototype.send;
      XMLHttpRequest.prototype.send = function() {
        var self = this;
        self.addEventListener('load', function() {
          try {
            if (self.__ohPath && self.status >= 200 && self.status < 300) {
              var txt = self.responseText || '';
              if (txt.trim().startsWith('{')) {
                inspectJsonPayload(self.__ohPath, JSON.parse(txt));
              } else if (self.__ohPath.toLowerCase().indexOf('/login') >= 0) {
                window.__ohCaptured.signedIn = true;
              }
            }
          } catch (e) {}
        });
        return origSend.apply(this, arguments);
      };
    }
  } catch (e) {}
})();
"""

private const val CUMST_SNAPSHOT_JS = """
(function() {
  try {
    if (location.protocol !== 'https:' || (location.hostname !== 'cum.st' && !location.hostname.endsWith('.cum.st'))) {
      return JSON.stringify({ allowed: false });
    }
    var cap = window.__ohCaptured || { token: '', username: '', userId: '', signedIn: false, endpoints: {} };
    var token = cap.token || '';
    function scanStorage(store) {
      if (!store || token) return;
      try {
        for (var i = 0; i < store.length; i++) {
          var k = store.key(i) || '';
          var kl = k.toLowerCase();
          if (kl.indexOf('token') >= 0 || kl.indexOf('auth') >= 0 || kl.indexOf('jwt') >= 0 || kl.indexOf('session') >= 0) {
            var v = (store.getItem(k) || '').trim();
            if (v.length >= 16 && v.length <= 2048) {
              if (v.startsWith('{')) {
                try {
                  var parsed = JSON.parse(v);
                  var nested = parsed.token || parsed.access_token || parsed.accessToken || parsed.jwt;
                  if (typeof nested === 'string' && nested.length >= 16) { token = nested; break; }
                } catch (e) {}
              } else if (v !== 'true' && v !== 'false' && v !== 'null' && v !== 'undefined') {
                token = v.replace(/^"+|"+$/g, '');
                break;
              }
            }
          }
        }
      } catch (e) {}
    }
    scanStorage(window.localStorage);
    scanStorage(window.sessionStorage);

    var hasPasswordInput = !!document.querySelector('input[type="password"]');
    var bodyText = (document.body && document.body.innerText) ? document.body.innerText : '';
    var lowerText = bodyText.toLowerCase();
    var hasLogoutControl = false;
    var els = document.querySelectorAll('button, a');
    for (var j = 0; j < els.length; j++) {
      var t = (els[j].textContent || '').trim().toLowerCase();
      if (t === 'log out' || t === 'logout' || t === 'sign out' || t === 'signout') {
        hasLogoutControl = true;
        break;
      }
    }
    var domSignedIn = !hasPasswordInput && (
      hasLogoutControl ||
      lowerText.indexOf('favorites') >= 0 && location.pathname.toLowerCase().indexOf('/account') >= 0
    );

    var detectedUser = cap.username || '';
    if (!detectedUser && domSignedIn) {
      var m = bodyText.match(/(?:signed\s+in\s+as|logged\s+in\s+as|welcome,?\s+)([a-zA-Z0-9_.\-]{2,40})/i);
      if (m && m[1]) detectedUser = m[1].trim();
    }

    return JSON.stringify({
      allowed: true,
      token: token,
      username: detectedUser,
      userId: cap.userId || '',
      signedIn: !!(cap.signedIn || domSignedIn),
      endpoints: cap.endpoints || {}
    });
  } catch (e) {
    return JSON.stringify({ allowed: false });
  }
})();
"""

private fun collectMergedCumStCookies(): String {
    val cm = CookieManager.getInstance()
    runCatching { cm.flush() }
    val cookieMap = linkedMapOf<String, String>()
    val urls = listOf(
        OnlyhavenAccountService.BASE_URL,
        "${OnlyhavenAccountService.BASE_URL}/",
        OnlyhavenAccountService.ACCOUNT_WEB_URL,
        "https://www.cum.st/"
    )
    for (url in urls) {
        val raw = runCatching { cm.getCookie(url) }.getOrNull().orEmpty()
        if (raw.isBlank()) continue
        raw.split(";").forEach { segment ->
            val trimmed = segment.trim()
            val eq = trimmed.indexOf('=')
            if (eq > 0) {
                val name = trimmed.substring(0, eq).trim()
                val value = trimmed.substring(eq + 1).trim()
                if (name.isNotEmpty() && value.isNotEmpty()) {
                    cookieMap[name] = value
                }
            }
        }
    }
    return cookieMap.entries.joinToString("; ") { "${it.key}=${it.value}" }
}

private fun parseCumStSnapshotResult(
    rawEvalResult: String?,
    mergedCookies: String,
    userAgent: String,
    fallbackUsername: String
): OnlyhavenBrowserCapture {
    val unquoted = runCatching {
        val trimmed = rawEvalResult?.trim().orEmpty()
        if (trimmed.isEmpty() || trimmed == "null") {
            ""
        } else if (trimmed.startsWith("\"") && trimmed.endsWith("\"")) {
            JSONObject("{\"v\":$trimmed}").optString("v", "")
        } else {
            trimmed
        }
    }.getOrDefault("")

    val obj = runCatching { if (unquoted.isNotBlank()) JSONObject(unquoted) else null }.getOrNull()
    if (obj == null || !obj.optBoolean("allowed", false)) {
        return OnlyhavenBrowserCapture(
            cookieHeader = mergedCookies,
            userAgent = userAgent,
            detectedUsername = fallbackUsername
        )
    }

    val endpointsMap = linkedMapOf<String, String>()
    val epObj = obj.optJSONObject("endpoints")
    if (epObj != null) {
        val keys = epObj.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            val v = epObj.optString(k, "").trim()
            if (v.isNotEmpty()) {
                endpointsMap[k] = v
            }
        }
    }

    return OnlyhavenBrowserCapture(
        cookieHeader = mergedCookies,
        authToken = obj.optString("token", "").trim(),
        userAgent = userAgent,
        detectedUsername = obj.optString("username", "").trim().ifBlank { fallbackUsername },
        detectedUserId = obj.optString("userId", "").trim(),
        pageConfirmedSignedIn = obj.optBoolean("signedIn", false),
        observedEndpoints = endpointsMap
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun OnlyhavenBrowserLoginBottomSheet(
    fallbackUsername: String,
    colors: SettingsColors,
    onSessionCaptured: (OnlyhavenBrowserCapture) -> Unit,
    onDismiss: () -> Unit
) {
    var currentUserAgent by remember { mutableStateOf(NetworkClient.DEFAULT_BROWSER_UA) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var detectedSessionReady by remember { mutableStateOf(false) }
    var autoConnecting by remember { mutableStateOf(false) }
    var hasAutoSubmitted by remember { mutableStateOf(false) }

    fun captureAndSubmit(view: WebView?, forceSubmit: Boolean) {
        val mergedCookies = collectMergedCumStCookies()
        val currentUrl = view?.url
        if (view != null && OnlyhavenAccountService.isAllowedCumStUrl(currentUrl)) {
            view.evaluateJavascript(CUMST_SNAPSHOT_JS) { evalRes ->
                val capture = parseCumStSnapshotResult(
                    rawEvalResult = evalRes,
                    mergedCookies = mergedCookies,
                    userAgent = currentUserAgent,
                    fallbackUsername = fallbackUsername
                )
                val hasRealAuthCreds =
                    OnlyhavenAccountService.hasLikelyAuthCookie(capture.cookieHeader) ||
                        capture.authToken.isNotBlank()
                if (forceSubmit) {
                    hasAutoSubmitted = true
                    autoConnecting = true
                    onSessionCaptured(capture)
                } else if (capture.pageConfirmedSignedIn && hasRealAuthCreds && !hasAutoSubmitted) {
                    detectedSessionReady = true
                    hasAutoSubmitted = true
                    autoConnecting = true
                    onSessionCaptured(capture)
                }
            }
        } else if (forceSubmit) {
            hasAutoSubmitted = true
            autoConnecting = true
            onSessionCaptured(
                OnlyhavenBrowserCapture(
                    cookieHeader = mergedCookies,
                    userAgent = currentUserAgent,
                    detectedUsername = fallbackUsername
                )
            )
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            runCatching {
                webViewRef?.stopLoading()
                webViewRef?.destroy()
            }
            webViewRef = null
        }
    }

    // Periodically inspect cum.st login state to auto-connect as soon as sign-in completes
    LaunchedEffect(webViewRef) {
        val cookieManager = CookieManager.getInstance()
        cookieManager.setAcceptCookie(true)
        while (!hasAutoSubmitted) {
            delay(1400L)
            val wv = webViewRef ?: continue
            if (OnlyhavenAccountService.isAllowedCumStUrl(wv.url)) {
                captureAndSubmit(wv, forceSubmit = false)
            }
        }
    }

    SettingsModalBottomSheet(
        title = "Sign In on cum.st",
        subtitle = "Sign in below — your session connects automatically once logged in",
        onDismissRequest = onDismiss,
        colors = colors
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(colors.fieldContainer)
                    .padding(horizontal = 12.dp, vertical = 9.dp)
            ) {
                if (autoConnecting) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(15.dp),
                        strokeWidth = 2.dp,
                        color = colors.textPrimary
                    )
                } else {
                    Icon(
                        imageVector = appIcon(
                            if (detectedSessionReady) AppIconRole.CHECK_CIRCLE else AppIconRole.URL_LINK
                        ),
                        contentDescription = null,
                        tint = colors.textPrimary,
                        modifier = Modifier.size(16.dp)
                    )
                }
                Text(
                    text = when {
                        autoConnecting -> "Session detected — connecting to cum.st…"
                        detectedSessionReady -> "Signed in on cum.st — ready to connect"
                        else -> "Log in on cum.st/account below, or tap Connect Session once signed in"
                    },
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    color = colors.textSecondary
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(430.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(colors.cardContainer)
            ) {
                AndroidView(
                    factory = { ctx ->
                        WebView(ctx).apply {
                            val cm = CookieManager.getInstance()
                            cm.setAcceptCookie(true)
                            cm.setAcceptThirdPartyCookies(this, true)
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.allowFileAccess = false
                            settings.allowContentAccess = false
                            settings.userAgentString = NetworkClient.DEFAULT_BROWSER_UA
                            currentUserAgent = settings.userAgentString ?: NetworkClient.DEFAULT_BROWSER_UA
                            webViewClient = object : WebViewClient() {
                                override fun onPageFinished(view: WebView?, url: String?) {
                                    super.onPageFinished(view, url)
                                    if (view != null && OnlyhavenAccountService.isAllowedCumStUrl(url)) {
                                        view.evaluateJavascript(CUMST_OBSERVER_JS, null)
                                    }
                                }
                            }
                            webViewRef = this
                            loadUrl(OnlyhavenAccountService.ACCOUNT_WEB_URL)
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                )
            }

            Button(
                onClick = {
                    captureAndSubmit(webViewRef, forceSubmit = true)
                },
                enabled = !autoConnecting,
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.primaryButtonBg,
                    contentColor = colors.primaryButtonText
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("onlyhaven_connect_browser_session_button")
            ) {
                if (autoConnecting) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = colors.primaryButtonText
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Connecting Session…",
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.5.sp
                    )
                } else {
                    Text(
                        text = "I'm Signed In — Connect Session",
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.5.sp
                    )
                }
            }
        }
    }
}
