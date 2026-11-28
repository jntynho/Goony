package com.example.ui.components

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.ui.theme.LocalAccentColor
import com.example.ui.theme.icons.AppIconRole
import com.example.ui.theme.icons.appIcon

/**
 * Unified flat-matte ModalBottomSheet styled in the Settings design language:
 * - Consistent unified theme background (Dark / AMOLED / Light) via [SettingsColors]
 * - 28dp rounded top corners + minimalist drag handle
 * - Mandatory title header (with optional subtitle, leading badge, and trailing close/back action)
 * - Smooth spring content expansion ([SettingsMotion.ExpandSpringIntSize])
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsModalBottomSheet(
    title: String,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    sheetState: SheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    colors: SettingsColors = rememberSettingsColors(),
    leadingAction: (@Composable () -> Unit)? = null,
    trailingAction: (@Composable () -> Unit)? = null,
    showCloseButton: Boolean = true,
    contentPaddingHorizontal: Dp = SettingsTokens.PageGutter,
    content: @Composable ColumnScope.() -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        sheetState = sheetState,
        containerColor = colors.background,
        contentColor = colors.textPrimary,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        scrimColor = Color.Black.copy(alpha = if (colors.isLight) 0.40f else 0.65f),
        dragHandle = { SettingsBottomSheetDragHandle(colors = colors) },
        modifier = modifier
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .animateContentSize(animationSpec = SettingsMotion.ExpandSpringIntSize)
                .navigationBarsPadding()
                .padding(horizontal = contentPaddingHorizontal)
                .padding(bottom = 24.dp)
        ) {
            SettingsBottomSheetHeader(
                title = title,
                subtitle = subtitle,
                leadingAction = leadingAction,
                trailingAction = trailingAction,
                showCloseButton = showCloseButton,
                onClose = onDismissRequest,
                colors = colors
            )
            Spacer(modifier = Modifier.height(14.dp))
            content()
        }
    }
}

@Composable
fun SettingsBottomSheetDragHandle(
    colors: SettingsColors = rememberSettingsColors()
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 10.dp, bottom = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .width(38.dp)
                .height(4.dp)
                .clip(CircleShape)
                .background(colors.textSecondary.copy(alpha = 0.28f))
        )
    }
}

@Composable
fun SettingsBottomSheetHeader(
    title: String,
    subtitle: String? = null,
    leadingAction: (@Composable () -> Unit)? = null,
    trailingAction: (@Composable () -> Unit)? = null,
    showCloseButton: Boolean = true,
    onClose: (() -> Unit)? = null,
    colors: SettingsColors = rememberSettingsColors(),
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (leadingAction != null) {
            leadingAction()
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = title,
                color = colors.textPrimary,
                fontSize = 19.sp,
                lineHeight = 24.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    color = colors.textSecondary,
                    fontSize = 13.sp,
                    lineHeight = 17.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        if (trailingAction != null) {
            trailingAction()
        } else if (showCloseButton && onClose != null) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(colors.buttonContainer)
                    .clickable(role = Role.Button, onClick = onClose),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = appIcon(AppIconRole.CANCEL_CLOSE),
                    contentDescription = "Close",
                    tint = colors.textPrimary,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

/**
 * Clean flat-matte option row inside a [GroupedCard] within any Settings-styled BottomSheet.
 * Uses a bare [AppIconRole.CHECK] glyph (no backing circle) for selected states.
 */
@Composable
fun SettingsBottomSheetOptionRow(
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    iconRole: AppIconRole? = null,
    iconVector: ImageVector? = null,
    leadingContent: (@Composable () -> Unit)? = null,
    selected: Boolean = false,
    danger: Boolean = false,
    enabled: Boolean = true,
    showChevron: Boolean = false,
    trailing: (@Composable () -> Unit)? = null,
    colors: SettingsColors = rememberSettingsColors()
) {
    val accent = LocalAccentColor.current
    val resolvedIcon = iconVector ?: iconRole?.let { appIcon(it, isActive = selected) }
    val primaryColor = when {
        !enabled -> colors.textSecondary.copy(alpha = 0.5f)
        danger -> colors.danger
        selected -> accent
        else -> colors.textPrimary
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = SettingsTokens.RowHorizontalPadding, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (leadingContent != null) {
            leadingContent()
        } else if (resolvedIcon != null) {
            Box(
                modifier = Modifier.size(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = resolvedIcon,
                    contentDescription = null,
                    tint = primaryColor,
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = title,
                color = primaryColor,
                fontSize = 15.5.sp,
                lineHeight = 20.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    color = colors.textSecondary,
                    fontSize = 12.5.sp,
                    lineHeight = 16.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        when {
            trailing != null -> trailing()
            selected -> {
                Icon(
                    imageVector = appIcon(AppIconRole.CHECK),
                    contentDescription = "Selected",
                    tint = accent,
                    modifier = Modifier.size(20.dp)
                )
            }
            showChevron -> SettingsNavigationChevron()
        }
    }
}

/**
 * Circular studio PNG logo container for BottomSheets (replaces rectangular studio logo cards).
 * Uses a clean neutral circular badge so transparent light/dark studio PNGs stay crisp and centered.
 */
@Composable
fun SettingsStudioCircleLogo(
    logoUrl: String?,
    studioName: String,
    modifier: Modifier = Modifier,
    size: Dp = 48.dp,
    innerPadding: Dp = 8.dp,
    isCircularPhoto: Boolean = false,
    colors: SettingsColors = rememberSettingsColors()
) {
    val context = LocalContext.current
    val cleanUrl = logoUrl?.trim().orEmpty()
    val circleBg = if (colors.isLight) Color(0xFF1F222A) else Color(0xFF1A1C22)

    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(circleBg)
            .border(1.dp, colors.divider, CircleShape),
        contentAlignment = Alignment.Center
    ) {
        if (cleanUrl.isNotEmpty()) {
            AsyncImage(
                model = ImageRequest.Builder(context)
                    .data(cleanUrl)
                    .crossfade(true)
                    .build(),
                contentDescription = studioName,
                contentScale = if (isCircularPhoto) ContentScale.Crop else ContentScale.Fit,
                modifier = if (isCircularPhoto) {
                    Modifier.fillMaxSize()
                } else {
                    Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                }
            )
        } else {
            Text(
                text = studioName.trim().take(2).uppercase().ifBlank { "ST" },
                color = Color.White,
                fontSize = (size.value * 0.30f).coerceIn(11f, 18f).sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )
        }
    }
}
