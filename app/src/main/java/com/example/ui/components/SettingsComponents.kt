package com.example.ui.components

import androidx.compose.animation.*
import androidx.compose.animation.core.FastOutLinearInEasing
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
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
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
        uncheckedTrackColor = if (isLight) Color(0xFF0B152D).copy(alpha = 0.11f) else Color.White.copy(alpha = 0.14f),
        uncheckedThumbColor = if (isLight) Color(0xFF6B7280) else Color(0xFFA0A4AE),
        uncheckedBorderColor = Color.Transparent,
        checkedBorderColor = Color.Transparent
    )
}

/**
 * Exact Compose port of dsh-Go's `SheetGroup` (`GlassSurface(tier: GlassTier.card, borderRadius: 20dp)`):
 * - 20dp continuous rounded card
 * - Translucent frosted glass fill
 * - Inset 0.6dp hairline border + 0.9dp top specular rim highlight (fading 0% -> 45%)
 * - Outside-only EVEN_ODD dual shadow so the translucent interior stays crystal clear
 */
@Composable
fun GroupedCard(
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(vertical = DshSettingsTokens.GroupInnerVerticalPadding),
    content: @Composable ColumnScope.() -> Unit
) {
    val surfaces = rememberDshSurfaceTokens()
    val cardShape = RoundedCornerShape(DshSettingsTokens.RadiusLg)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .dshGlassSurface(
                style = surfaces.card,
                cornerRadius = DshSettingsTokens.RadiusLg
            )
            .clip(cardShape)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(contentPadding),
            content = content
        )
    }
}

/**
 * Matches dsh-Go's `SheetGroup` row rhythm:
 * - Default (`showHairline = false`): clean 2dp gap with no heavy divider line (grouping by whitespace & glass material).
 * - Optional (`showHairline = true`): ultra-quiet 0.5dp hairline for separating distinct input/footer blocks.
 */
@Composable
fun SettingsDivider(showHairline: Boolean = false) {
    if (showHairline) {
        val surfaces = rememberDshSurfaceTokens()
        HorizontalDivider(
            modifier = Modifier.padding(horizontal = DshSettingsTokens.RowInset),
            thickness = 0.5.dp,
            color = surfaces.dividerHairline
        )
    } else {
        Spacer(modifier = Modifier.height(DshSettingsTokens.GroupRowGap))
    }
}

/**
 * Exact port of dsh-Go's `groupTitleStyle` (`padding = fromLTRB(8, 0, 8, 8)` inside 16dp page gutter = 24dp from screen edge).
 */
@Composable
fun SettingsSectionHeader(
    text: String,
    modifier: Modifier = Modifier
) {
    val surfaces = rememberDshSurfaceTokens()
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge.copy(
            fontSize = 13.sp,
            lineHeight = 18.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.15.sp
        ),
        color = surfaces.textTertiary,
        modifier = modifier
            .padding(start = 8.dp, end = 8.dp, bottom = 8.dp)
            .semantics { heading() }
    )
}

@Composable
fun SettingsNavigationChevron() {
    val surfaces = rememberDshSurfaceTokens()
    Icon(
        imageVector = appIcon(AppIconRole.CHEVRON_FORWARD),
        contentDescription = null,
        tint = surfaces.textTertiary.copy(alpha = 0.72f),
        modifier = Modifier.size(16.dp)
    )
}

/**
 * Exact Compose port of dsh-Go's `SettingsTile` (`SettingsMetrics`):
 * - Min height: 52dp (1-line) / 64dp (2-line)
 * - Horizontal inset: 16dp start, 12dp end when trailing present (else 16dp)
 * - Leading icon slot: 32dp wide, 12dp gap to text (text starts at 60dp)
 *   - `tinted = true` (Settings Hub): 32dp pastel identity disc (`DshIdentityTints`) + 18dp glyph
 *   - `tinted = false` (Sub-pages): clean un-boxed 20dp line icon (`SettingsLineIcon`) in secondary color
 */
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
    tintIndex: Int? = null,
    tinted: Boolean = false,
    danger: Boolean = false,
    trailing: @Composable (() -> Unit)? = null,
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val palette = LocalVaultPalette.current
    val accent = LocalAccentColor.current
    val surfaces = rememberDshSurfaceTokens()
    val context = LocalContext.current
    val resolvedVector = imageVector ?: iconRole?.let { appIcon(it) }
    val cleanAvatarUrl = avatarUrl?.trim().orEmpty()
    val hasSubtitle = !subtitle.isNullOrBlank()
    val minRowHeight = if (hasSubtitle) {
        DshSettingsTokens.RowMinHeightTwoLine
    } else {
        DshSettingsTokens.RowMinHeightSingle
    }
    val endPadding = if (trailing != null) {
        DshSettingsTokens.RowTrailingPad
    } else {
        DshSettingsTokens.RowInset
    }
    val dangerColor = if (surfaces.isLight) DshIdentityTints.LightDanger else DshIdentityTints.DarkDanger

    val rowModifier = modifier
        .fillMaxWidth()
        .heightIn(min = minRowHeight)
        .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
        .padding(
            start = DshSettingsTokens.RowInset,
            end = endPadding,
            top = 8.dp,
            bottom = 8.dp
        )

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
                if (tinted || cleanAvatarUrl.isNotEmpty()) {
                    val tintPair = when {
                        danger -> DshIdentityTints.dangerPair(surfaces.isLight)
                        tintIndex != null -> DshIdentityTints.pair(tintIndex, surfaces.isLight)
                        else -> DshTintPair(accent.copy(alpha = 0.16f), accent)
                    }
                    Box(
                        modifier = Modifier
                            .size(DshSettingsTokens.IconDiscSize)
                            .clip(CircleShape)
                            .background(tintPair.container),
                        contentAlignment = Alignment.Center
                    ) {
                        if (resolvedVector != null) {
                            Icon(
                                imageVector = resolvedVector,
                                contentDescription = null,
                                tint = tintPair.onContainer,
                                modifier = Modifier.size(DshSettingsTokens.IconGlyphSize)
                            )
                        } else if (icon != null) {
                            Icon(
                                painter = icon,
                                contentDescription = null,
                                tint = tintPair.onContainer,
                                modifier = Modifier.size(DshSettingsTokens.IconGlyphSize)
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
                } else {
                    // Exact dsh-Go `SettingsLineIcon`: 20dp clean line icon centered in 32dp slot
                    val glyphColor = if (danger) dangerColor else palette.textSecondary
                    Box(
                        modifier = Modifier.size(DshSettingsTokens.IconDiscSize),
                        contentAlignment = Alignment.Center
                    ) {
                        if (resolvedVector != null) {
                            Icon(
                                imageVector = resolvedVector,
                                contentDescription = null,
                                tint = glyphColor,
                                modifier = Modifier.size(DshSettingsTokens.LineIconGlyphSize)
                            )
                        } else if (icon != null) {
                            Icon(
                                painter = icon,
                                contentDescription = null,
                                tint = glyphColor,
                                modifier = Modifier.size(DshSettingsTokens.LineIconGlyphSize)
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.width(DshSettingsTokens.IconTextGap))
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = if (trailing != null) 10.dp else 0.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge.copy(
                        fontSize = 15.sp,
                        lineHeight = 21.sp,
                        fontWeight = FontWeight.Medium
                    ),
                    color = if (danger) dangerColor else palette.textPrimary
                )
                if (hasSubtitle) {
                    Spacer(modifier = Modifier.height(1.dp))
                    Text(
                        text = subtitle.orEmpty(),
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontSize = 12.5.sp,
                            lineHeight = 17.sp
                        ),
                        color = surfaces.textTertiary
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
