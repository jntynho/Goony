package com.example.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.LocalVaultPalette
import com.example.ui.theme.icons.AppIconRole
import com.example.ui.theme.icons.appIcon

private val HeaderSearchEaseOut = CubicBezierEasing(0.22f, 1.0f, 0.36f, 1.0f)

/**
 * Modifier extension to apply solid surface and optional bottom border to screen headers.
 */
@Composable
fun Modifier.topheadBackground(
    showBorder: Boolean = false
): Modifier {
    val palette = LocalVaultPalette.current
    val borderMod = if (showBorder) {
        Modifier.drawBehind {
            drawLine(
                color = palette.border,
                start = Offset(0f, size.height),
                end = Offset(size.width, size.height),
                strokeWidth = 1.dp.toPx()
            )
        }
    } else Modifier
    return this
        .background(palette.surface)
        .then(borderMod)
}

/**
 * Types of standard navigation icons supported by AppTophead.
 */
enum class NavIconType {
    NONE,
    BACK,
    DRAWER,
    CLOSE
}

/**
 * AppTophead - Unified Master Top Bar Component for all screens.
 * 
 * Unifies header behavior across the entire app:
 * - Standard, Drawer, Close, or Custom navigation icons with haptic feedback.
 * - Standard title, subtitle, or custom animated/branded title composable.
 * - Integrated, smooth expandable search field with clear/close actions.
 * - Center-aligned mode (e.g. for Settings).
 * - Palette-aware container, content, and optional border colors.
 * - Flexible trailing action buttons slot.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppTophead(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    centerTitle: Boolean = false,
    navIconType: NavIconType = NavIconType.BACK,
    onNavClick: (() -> Unit)? = null,
    navContentDescription: String? = null,
    navTestTag: String = "back_button",
    navIconSize: androidx.compose.ui.unit.Dp = 24.dp,
    customNavigationIcon: (@Composable () -> Unit)? = null,
    // Search capability
    searchQuery: String? = null,
    onSearchQueryChange: ((String) -> Unit)? = null,
    isSearchExpanded: Boolean = false,
    onSearchExpandedChange: ((Boolean) -> Unit)? = null,
    searchPlaceholder: String = "Search...",
    searchTestTag: String = "search_input",
    onSearchSubmit: (() -> Unit)? = null,
    enableBackHandler: Boolean = true,
    // Title styling & custom slots
    titleColor: Color? = null,
    customTitleContent: (@Composable () -> Unit)? = null,
    showBorder: Boolean = false,
    actions: @Composable RowScope.() -> Unit = {}
) {
    val palette = LocalVaultPalette.current
    val haptic = LocalHapticFeedback.current
    val focusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val primaryColor = titleColor ?: palette.textPrimary

    val isSearchActive = isSearchExpanded && searchQuery != null && onSearchQueryChange != null

    // Sync keyboard focus cleanly after the search field mounts and clear focus on collapse.
    LaunchedEffect(isSearchActive) {
        if (isSearchActive) {
            withFrameNanos { }
            runCatching { focusRequester.requestFocus() }
        } else {
            focusManager.clearFocus()
        }
    }

    // Centralized BackHandler for all screens using AppTophead/SearchableTophead:
    // Clears active search text first, then collapses the search bar before allowing screen exit.
    BackHandler(enabled = enableBackHandler && isSearchExpanded && onSearchExpandedChange != null) {
        if (!searchQuery.isNullOrEmpty() && onSearchQueryChange != null) {
            onSearchQueryChange("")
        } else {
            onSearchExpandedChange?.invoke(false)
        }
    }

    val titleContentComposable: @Composable () -> Unit = {
        AnimatedContent(
            targetState = isSearchActive,
            modifier = Modifier
                .fillMaxWidth()
                .clipToBounds(),
            contentAlignment = Alignment.CenterStart,
            transitionSpec = {
                if (targetState) {
                    // Search opens: smoothly slide down from top while title gently slides down/fades out
                    (
                        slideInVertically(
                            animationSpec = tween(
                                durationMillis = 250,
                                easing = HeaderSearchEaseOut
                            ),
                            initialOffsetY = { fullHeight -> -fullHeight }
                        ) + fadeIn(
                            animationSpec = tween(
                                durationMillis = 210,
                                easing = HeaderSearchEaseOut
                            )
                        )
                    ) togetherWith (
                        slideOutVertically(
                            animationSpec = tween(
                                durationMillis = 190,
                                easing = FastOutLinearInEasing
                            ),
                            targetOffsetY = { fullHeight -> (fullHeight * 0.55f).toInt() }
                        ) + fadeOut(
                            animationSpec = tween(
                                durationMillis = 150,
                                easing = FastOutLinearInEasing
                            )
                        )
                    )
                } else {
                    // Search closes: exact reverse — search slides smoothly UP out while title glides back up
                    (
                        slideInVertically(
                            animationSpec = tween(
                                durationMillis = 240,
                                easing = HeaderSearchEaseOut
                            ),
                            initialOffsetY = { fullHeight -> (fullHeight * 0.55f).toInt() }
                        ) + fadeIn(
                            animationSpec = tween(
                                durationMillis = 200,
                                easing = HeaderSearchEaseOut
                            )
                        )
                    ) togetherWith (
                        slideOutVertically(
                            animationSpec = tween(
                                durationMillis = 200,
                                easing = FastOutLinearInEasing
                            ),
                            targetOffsetY = { fullHeight -> -fullHeight }
                        ) + fadeOut(
                            animationSpec = tween(
                                durationMillis = 150,
                                easing = FastOutLinearInEasing
                            )
                        )
                    )
                }.using(SizeTransform(clip = true))
            },
            label = "tophead_title_search_anim"
        ) { searchMode ->
            if (searchMode && searchQuery != null && onSearchQueryChange != null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 40.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    BasicTextField(
                        value = searchQuery,
                        onValueChange = onSearchQueryChange,
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(
                            color = palette.textPrimary,
                            fontSize = 15.sp
                        ),
                        cursorBrush = SolidColor(palette.textPrimary),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = {
                            focusManager.clearFocus()
                            onSearchSubmit?.invoke()
                        }),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(focusRequester)
                            .testTag(searchTestTag),
                        decorationBox = { innerTextField ->
                            Box(
                                modifier = Modifier.fillMaxWidth(),
                                contentAlignment = Alignment.CenterStart
                            ) {
                                if (searchQuery.isEmpty()) {
                                    Text(
                                        text = searchPlaceholder,
                                        style = MaterialTheme.typography.bodyLarge.copy(
                                            fontSize = 15.sp,
                                            color = palette.textSecondary
                                        ),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                innerTextField()
                            }
                        }
                    )
                }
            } else if (customTitleContent != null) {
                customTitleContent()
            } else if (subtitle.isNullOrBlank()) {
                Text(
                    text = title,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.5).sp
                    ),
                    color = primaryColor
                )
            } else {
                Column {
                    Text(
                        text = title,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.Bold
                        ),
                        color = primaryColor
                    )
                    Text(
                        text = subtitle,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.textSecondary
                    )
                }
            }
        }
    }

    val navModeKey = when {
        customNavigationIcon != null -> "CUSTOM"
        isSearchExpanded && onSearchExpandedChange != null -> "SEARCH_BACK"
        navIconType == NavIconType.NONE || onNavClick == null -> "NONE"
        else -> navIconType.name
    }

    val navIconComposable: @Composable () -> Unit = {
        CompositionLocalProvider(LocalContentColor provides primaryColor) {
            if (customNavigationIcon != null) {
                customNavigationIcon()
            } else {
            AnimatedContent(
                targetState = navModeKey,
                modifier = Modifier.clipToBounds(),
                contentAlignment = Alignment.Center,
                transitionSpec = {
                    val enteringSearch = targetState == "SEARCH_BACK"
                    if (enteringSearch) {
                        (
                            slideInVertically(
                                animationSpec = tween(230, easing = HeaderSearchEaseOut),
                                initialOffsetY = { -it }
                            ) + fadeIn(tween(190, easing = HeaderSearchEaseOut))
                        ) togetherWith (
                            slideOutVertically(
                                animationSpec = tween(170, easing = FastOutLinearInEasing),
                                targetOffsetY = { (it * 0.5f).toInt() }
                            ) + fadeOut(tween(140, easing = FastOutLinearInEasing))
                        )
                    } else {
                        (
                            slideInVertically(
                                animationSpec = tween(220, easing = HeaderSearchEaseOut),
                                initialOffsetY = { (it * 0.5f).toInt() }
                            ) + fadeIn(tween(190, easing = HeaderSearchEaseOut))
                        ) togetherWith (
                            slideOutVertically(
                                animationSpec = tween(180, easing = FastOutLinearInEasing),
                                targetOffsetY = { -it }
                            ) + fadeOut(tween(140, easing = FastOutLinearInEasing))
                        )
                    }.using(SizeTransform(clip = true))
                },
                label = "tophead_nav_anim"
            ) { mode ->
                when (mode) {
                    "SEARCH_BACK" -> {
                        IconButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                focusManager.clearFocus()
                                onSearchExpandedChange?.invoke(false)
                                onSearchQueryChange?.invoke("")
                            },
                            modifier = Modifier.testTag("close_search_nav_button")
                        ) {
                            Icon(
                                imageVector = appIcon(AppIconRole.BACK),
                                contentDescription = "Close Search",
                                tint = palette.textPrimary,
                                modifier = Modifier.size(navIconSize)
                            )
                        }
                    }
                    NavIconType.BACK.name -> {
                        IconButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onNavClick?.invoke()
                            },
                            modifier = Modifier.testTag(navTestTag)
                        ) {
                            Icon(
                                imageVector = appIcon(AppIconRole.BACK),
                                contentDescription = navContentDescription ?: "Back",
                                tint = primaryColor,
                                modifier = Modifier.size(navIconSize)
                            )
                        }
                    }
                    NavIconType.DRAWER.name -> {
                        IconButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onNavClick?.invoke()
                            },
                            modifier = Modifier.testTag("open_drawer_button")
                        ) {
                            Icon(
                                imageVector = appIcon(AppIconRole.MENU),
                                contentDescription = navContentDescription ?: "Open Drawer",
                                tint = primaryColor,
                                modifier = Modifier.size(navIconSize)
                            )
                        }
                    }
                    NavIconType.CLOSE.name -> {
                        IconButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onNavClick?.invoke()
                            },
                            modifier = Modifier.testTag(navTestTag.ifEmpty { "close_button" })
                        ) {
                            Icon(
                                imageVector = appIcon(AppIconRole.CANCEL_CLOSE),
                                contentDescription = navContentDescription ?: "Close",
                                tint = primaryColor,
                                modifier = Modifier.size(navIconSize)
                            )
                        }
                    }
                    else -> { /* No navigation icon */ }
                }
            }
            }
        }
    }

    val actionsComposable: @Composable RowScope.() -> Unit = {
        CompositionLocalProvider(LocalContentColor provides palette.textPrimary) {
            AnimatedContent(
                targetState = isSearchActive,
                modifier = Modifier.clipToBounds(),
                contentAlignment = Alignment.CenterEnd,
                transitionSpec = {
                    if (targetState) {
                        (
                            slideInVertically(
                                animationSpec = tween(240, easing = HeaderSearchEaseOut),
                                initialOffsetY = { -it }
                            ) + fadeIn(tween(200, easing = HeaderSearchEaseOut))
                        ) togetherWith (
                            slideOutVertically(
                                animationSpec = tween(180, easing = FastOutLinearInEasing),
                                targetOffsetY = { (it * 0.5f).toInt() }
                            ) + fadeOut(tween(140, easing = FastOutLinearInEasing))
                        )
                    } else {
                        (
                            slideInVertically(
                                animationSpec = tween(230, easing = HeaderSearchEaseOut),
                                initialOffsetY = { (it * 0.5f).toInt() }
                            ) + fadeIn(tween(190, easing = HeaderSearchEaseOut))
                        ) togetherWith (
                            slideOutVertically(
                                animationSpec = tween(190, easing = FastOutLinearInEasing),
                                targetOffsetY = { -it }
                            ) + fadeOut(tween(140, easing = FastOutLinearInEasing))
                        )
                    }.using(SizeTransform(clip = true))
                },
                label = "tophead_actions_anim"
            ) { searchMode ->
                if (searchMode && searchQuery != null && onSearchQueryChange != null) {
                    val hasQuery = searchQuery.isNotEmpty()
                    AnimatedContent(
                        targetState = hasQuery,
                        contentAlignment = Alignment.Center,
                        transitionSpec = {
                            fadeIn(tween(160, easing = HeaderSearchEaseOut)) togetherWith
                                fadeOut(tween(120, easing = FastOutLinearInEasing)) using SizeTransform(clip = false)
                        },
                        label = "tophead_search_clear_close_anim"
                    ) { showClear ->
                    if (showClear) {
                        IconButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onSearchQueryChange("")
                            },
                            modifier = Modifier.testTag("clear_search_button")
                        ) {
                            Icon(
                                imageVector = appIcon(AppIconRole.CANCEL_CLOSE),
                                contentDescription = "Clear Search",
                                tint = palette.textSecondary
                            )
                        }
                    } else if (onSearchExpandedChange != null) {
                        IconButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                focusManager.clearFocus()
                                onSearchExpandedChange(false)
                                onSearchQueryChange("")
                            },
                            modifier = Modifier.testTag("close_search_button")
                        ) {
                            Icon(
                                imageVector = appIcon(AppIconRole.CANCEL_CLOSE),
                                contentDescription = "Close Search",
                                tint = palette.textSecondary
                            )
                        }
                    }
                }
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    actions()
                }
            }
        }
        }
    }

    if (centerTitle) {
        CenterAlignedTopAppBar(
            modifier = modifier.topheadBackground(showBorder),
            title = titleContentComposable,
            navigationIcon = navIconComposable,
            actions = actionsComposable,
            colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
                containerColor = palette.surface,
                titleContentColor = palette.textPrimary,
                navigationIconContentColor = palette.textPrimary,
                actionIconContentColor = palette.textPrimary
            )
        )
    } else {
        TopAppBar(
            modifier = modifier.topheadBackground(showBorder),
            title = titleContentComposable,
            navigationIcon = navIconComposable,
            actions = actionsComposable,
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = palette.surface,
                titleContentColor = palette.textPrimary,
                navigationIconContentColor = palette.textPrimary,
                actionIconContentColor = palette.textPrimary
            )
        )
    }
}

/**
 * Tophead - Convenience helper for standard screens (Add/Edit Scene, Details, etc.)
 */
@Composable
fun Tophead(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    onBack: (() -> Unit)? = null,
    backContentDescription: String = "Back",
    showBorder: Boolean = false,
    titleColor: Color? = null,
    actions: @Composable (RowScope.() -> Unit) = {}
) {
    AppTophead(
        title = title,
        modifier = modifier,
        subtitle = subtitle,
        navIconType = if (onBack != null) NavIconType.BACK else NavIconType.NONE,
        onNavClick = onBack,
        navContentDescription = backContentDescription,
        showBorder = showBorder,
        titleColor = titleColor,
        actions = actions
    )
}

/**
 * SearchableTophead - Convenience helper for searchable management screens (Actors, Studios, Bookmarks)
 */
@Composable
fun SearchableTophead(
    title: String,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    isSearchExpanded: Boolean,
    onSearchExpandedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "Search...",
    testTag: String = "search_input",
    onBack: (() -> Unit)? = null,
    showBorder: Boolean = false,
    customTitleContent: (@Composable () -> Unit)? = null,
    actions: @Composable (RowScope.() -> Unit) = {}
) {
    AppTophead(
        title = title,
        modifier = modifier,
        searchQuery = searchQuery,
        onSearchQueryChange = onSearchQueryChange,
        isSearchExpanded = isSearchExpanded,
        onSearchExpandedChange = onSearchExpandedChange,
        searchPlaceholder = placeholder,
        searchTestTag = testTag,
        navIconType = if (onBack != null) NavIconType.BACK else NavIconType.NONE,
        onNavClick = onBack,
        showBorder = showBorder,
        customTitleContent = customTitleContent,
        actions = actions
    )
}
