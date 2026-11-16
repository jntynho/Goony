package com.example.ui.components

import androidx.compose.animation.*
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImagePainter
import coil.compose.rememberAsyncImagePainter
import coil.request.ImageRequest
import com.example.ui.SettingsSection
import com.example.ui.theme.LocalAccentColor
import com.example.ui.theme.LocalVaultPalette
import com.example.ui.theme.icons.AppIconRole
import com.example.ui.theme.icons.appIcon

@Composable
fun museSwitchColors(): SwitchColors {
    val accent = LocalAccentColor.current
    val palette = LocalVaultPalette.current
    val isLight = palette.name.equals("light", ignoreCase = true)
    return SwitchDefaults.colors(
        checkedTrackColor = accent,
        checkedThumbColor = Color.White,
        uncheckedTrackColor = if (isLight) Color.Black.copy(alpha = 0.10f) else Color.White.copy(alpha = 0.14f),
        uncheckedThumbColor = if (isLight) Color(0xFF75757A) else Color(0xFF9A9A9E),
        uncheckedBorderColor = Color.Transparent,
        checkedBorderColor = Color.Transparent
    )
}

@Composable
fun GroupedCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = LocalVaultPalette.current.cardBg),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        border = null,
        content = content
    )
}

@Composable
fun SettingsDivider() {
    val palette = LocalVaultPalette.current
    HorizontalDivider(
        modifier = Modifier.padding(horizontal = 20.dp),
        thickness = 1.dp,
        color = palette.border.copy(alpha = 0.45f)
    )
}

@Composable
fun SettingsSectionHeader(text: String) {
    val palette = LocalVaultPalette.current
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium.copy(
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold
        ),
        color = palette.textMuted,
        modifier = Modifier.padding(start = 24.dp, end = 24.dp, bottom = 8.dp)
    )
}

@Composable
fun SettingsNavigationChevron() {
    val palette = LocalVaultPalette.current
    Icon(
        imageVector = appIcon(AppIconRole.CHEVRON_FORWARD),
        contentDescription = null,
        tint = palette.textMuted,
        modifier = Modifier.size(16.dp)
    )
}

@Composable
fun SettingsRow(
    title: String,
    subtitle: String? = null,
    icon: Painter? = null,
    imageVector: androidx.compose.ui.graphics.vector.ImageVector? = null,
    iconRole: AppIconRole? = null,
    avatarUrl: String? = null,
    avatarPosX: Float = 50f,
    avatarPosY: Float = 50f,
    avatarZoom: Float = 1.0f,
    trailing: @Composable (() -> Unit)? = null,
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val palette = LocalVaultPalette.current
    val accent = LocalAccentColor.current
    val context = LocalContext.current
    val resolvedVector = imageVector ?: iconRole?.let { appIcon(it) }
    val cleanAvatarUrl = avatarUrl?.trim().orEmpty()
    val rowModifier = modifier
        .fillMaxWidth()
        .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
        .padding(vertical = 18.dp, horizontal = 20.dp)

    Row(
        modifier = rowModifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (icon != null || resolvedVector != null || cleanAvatarUrl.isNotEmpty()) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(accent.copy(alpha = 0.15f)),
                    contentAlignment = Alignment.Center
                ) {
                    if (resolvedVector != null) {
                        Icon(
                            imageVector = resolvedVector,
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(22.dp)
                        )
                    } else if (icon != null) {
                        Icon(
                            painter = icon,
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    if (cleanAvatarUrl.isNotEmpty()) {
                        val imageRequest = remember(cleanAvatarUrl, context) {
                            ImageRequest.Builder(context)
                                .data(cleanAvatarUrl)
                                .size(128, 128)
                                .crossfade(180)
                                .build()
                        }
                        val painter = rememberAsyncImagePainter(model = imageRequest)
                        if (painter.state !is AsyncImagePainter.State.Error) {
                            val z = avatarZoom.coerceIn(1f, 3f)
                            val biasX = (avatarPosX.coerceIn(0f, 100f) - 50f) / 50f
                            val biasY = (avatarPosY.coerceIn(0f, 100f) - 50f) / 50f
                            Image(
                                painter = painter,
                                contentDescription = title,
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
                        }
                    }
                }
                Spacer(modifier = Modifier.width(16.dp))
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = if (trailing != null) 12.dp else 0.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge.copy(
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Medium
                    ),
                    color = palette.textPrimary
                )
                if (!subtitle.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
                        color = palette.textSecondary
                    )
                }
            }
        }

        if (trailing != null) {
            trailing()
        }
    }
}

private fun SettingsSection.sectionOrder(): Int = when (this) {
    SettingsSection.MAIN_MENU -> 0
    SettingsSection.PROFILE -> 1
    SettingsSection.CATALOGUES_MANAGEMENT -> 2
    SettingsSection.DISPLAY -> 3
    SettingsSection.CAPTIONS -> 4
    SettingsSection.PRIVACY -> 5
    SettingsSection.NOTIFICATIONS -> 6
    SettingsSection.INTEGRATIONS -> 7
    SettingsSection.FILTER -> 8
    SettingsSection.SAMPLE_DATA -> 9
}

private val SmoothSettingsEasing = androidx.compose.animation.core.CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

fun settingsTransitionSpec(): AnimatedContentTransitionScope<SettingsSection>.() -> ContentTransform = {
    val isBack = targetState == SettingsSection.MAIN_MENU || (targetState.sectionOrder() < initialState.sectionOrder())
    if (isBack) {
        (slideInHorizontally(animationSpec = tween(300, easing = SmoothSettingsEasing)) { width -> -(width * 0.28f).toInt() } +
                fadeIn(animationSpec = tween(220, easing = LinearOutSlowInEasing)))
            .togetherWith(
                slideOutHorizontally(animationSpec = tween(280, easing = SmoothSettingsEasing)) { width -> width } +
                        fadeOut(animationSpec = tween(210, easing = FastOutLinearInEasing))
            ).apply {
                targetContentZIndex = 0f
            }
    } else {
        (slideInHorizontally(animationSpec = tween(300, easing = SmoothSettingsEasing)) { width -> width } +
                fadeIn(animationSpec = tween(220, easing = LinearOutSlowInEasing)))
            .togetherWith(
                slideOutHorizontally(animationSpec = tween(300, easing = SmoothSettingsEasing)) { width -> -(width * 0.28f).toInt() } +
                        fadeOut(animationSpec = tween(220, easing = FastOutLinearInEasing))
            ).apply {
                targetContentZIndex = 1f
            }
    }
}

fun SettingsSection.title(): String = when (this) {
    SettingsSection.MAIN_MENU -> "Settings"
    SettingsSection.PROFILE -> "Profile"
    SettingsSection.DISPLAY -> "Display"
    SettingsSection.CAPTIONS -> "Captions"
    SettingsSection.PRIVACY -> "Privacy"
    SettingsSection.NOTIFICATIONS -> "Notifications"
    SettingsSection.INTEGRATIONS -> "Integrations"
    SettingsSection.FILTER -> "Filter"
    SettingsSection.SAMPLE_DATA -> "Sample Data"
    SettingsSection.CATALOGUES_MANAGEMENT -> "Catalogues Management"
}

