package com.example.ui.components

import android.graphics.BlurMaskFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImagePainter
import coil.compose.rememberAsyncImagePainter
import coil.request.ImageRequest
import com.example.ui.theme.LocalAccentColor
import com.example.ui.theme.LocalVaultPalette
import kotlin.math.max

/**
 * Exact shape & spacing scale ported from dsh-Go (`shapes.dart` + `settings_widgets.dart`).
 */
object DshSettingsTokens {
    val RadiusSm: Dp = 10.dp
    val RadiusMd: Dp = 14.dp
    val RadiusLg: Dp = 20.dp
    val RadiusXl: Dp = 28.dp

    val PageGutter: Dp = 16.dp
    val GroupSpacing: Dp = 24.dp
    val GroupInnerVerticalPadding: Dp = 4.dp
    val GroupRowGap: Dp = 2.dp

    val RowInset: Dp = 16.dp
    val RowTrailingPad: Dp = 12.dp
    val IconDiscSize: Dp = 32.dp
    val IconGlyphSize: Dp = 18.dp
    val LineIconGlyphSize: Dp = 20.dp
    val IconTextGap: Dp = 12.dp
    val RowMinHeightSingle: Dp = 52.dp
    val RowMinHeightTwoLine: Dp = 64.dp

    val ChromeButtonSize: Dp = 44.dp
    val ChromeIconSize: Dp = 20.dp
    val TopBarHeight: Dp = 56.dp

    val OverviewAvatarSize: Dp = 44.dp
    val OverviewFooterHeight: Dp = 40.dp
}

/**
 * Group hue assignments matching dsh-Go's `SettingsHues`.
 */
object DshSettingsHues {
    const val PROFILE: Int = 0       // Sky Blue
    const val APPEARANCE: Int = 0    // Sky Blue
    const val PRIVACY: Int = 5       // Moss Green
    const val SERVICES: Int = 1      // Lavender
    const val TOOLS: Int = 7         // Cyan Teal
    const val ALERTS: Int = 4        // Warm Amber
    const val MEDIA: Int = 6         // Mint
    const val DANGER: Int = 3        // Coral
}

@Immutable
data class DshTintPair(
    val container: Color,
    val onContainer: Color
)

/**
 * Exact 8 pastel identity container + deep glyph pairs from dsh-Go (`semantic_colors.dart`).
 */
object DshIdentityTints {
    private val lightPairs = listOf(
        DshTintPair(Color(0xFFDAECFF), Color(0xFF173F65)), // 0: Sky Blue
        DshTintPair(Color(0xFFE9E6FF), Color(0xFF3E3463)), // 1: Lavender
        DshTintPair(Color(0xFFF9E1F3), Color(0xFF562B4E)), // 2: Orchid
        DshTintPair(Color(0xFFFFE2E0), Color(0xFF602A2A)), // 3: Coral
        DshTintPair(Color(0xFFF8E6D1), Color(0xFF563500)), // 4: Wheat Amber
        DshTintPair(Color(0xFFE0EFD8), Color(0xFF2A4618)), // 5: Moss Green
        DshTintPair(Color(0xFFD3F1E9), Color(0xFF00483D)), // 6: Mint
        DshTintPair(Color(0xFFD1F0F8), Color(0xFF004552)), // 7: Cyan Teal
    )

    private val darkPairs = listOf(
        DshTintPair(Color(0xFF243A50), Color(0xFFC5DEF8)), // 0: Sky Blue
        DshTintPair(Color(0xFF38334F), Color(0xFFDBD6F7)), // 1: Lavender
        DshTintPair(Color(0xFF472E42), Color(0xFFEFD0E7)), // 2: Orchid
        DshTintPair(Color(0xFF4E2E2D), Color(0xFFF7D0CD)), // 3: Coral
        DshTintPair(Color(0xFF47341A), Color(0xFFEED7BB)), // 4: Wheat Amber
        DshTintPair(Color(0xFF2D3E24), Color(0xFFCEE2C4)), // 5: Moss Green
        DshTintPair(Color(0xFF174038), Color(0xFFBCE5DB)), // 6: Mint
        DshTintPair(Color(0xFF153E47), Color(0xFFBAE3ED)), // 7: Cyan Teal
    )

    val LightTextTertiary = Color(0xFF6B7280)
    val DarkTextTertiary = Color(0xFF9A9EA9)

    val LightSuccess = Color(0xFF2E7D52)
    val DarkSuccess = Color(0xFF8BCCA6)
    val LightWarning = Color(0xFFB37412)
    val DarkWarning = Color(0xFFE6BD7C)
    val LightDanger = Color(0xFFB83A32)
    val DarkDanger = Color(0xFFE69089)

    fun pair(index: Int, isLight: Boolean): DshTintPair {
        val list = if (isLight) lightPairs else darkPairs
        val safeIdx = ((index % list.size) + list.size) % list.size
        return list[safeIdx]
    }

    fun dangerPair(isLight: Boolean): DshTintPair =
        if (isLight) DshTintPair(Color(0xFFFFE2E0), Color(0xFF8C2520))
        else DshTintPair(Color(0xFF542C29), Color(0xFFF8D9D7))
}

@Immutable
data class DshShadowSpec(
    val color: Color,
    val blurRadius: Dp,
    val offsetY: Dp,
    val spread: Dp = 0.dp
)

@Immutable
data class DshGlassStyle(
    val fill: Color,
    val hairline: Color,
    val hairlineWidth: Dp = 0.6.dp,
    val rim: Color,
    val rimWidth: Dp = 0.9.dp,
    val shadows: List<DshShadowSpec> = emptyList()
)

enum class DshGlassTier {
    CARD,
    CHROME,
    PILL
}

@Immutable
data class DshSurfaceTokens(
    val isLight: Boolean,
    val isAmoled: Boolean,
    val backdropTop: Color,
    val backdropBottom: Color,
    val glowPrimary: Color,
    val glowSecondary: Color,
    val textTertiary: Color,
    val dividerHairline: Color,
    val rowHighlight: Color,
    val card: DshGlassStyle,
    val chrome: DshGlassStyle,
    val pill: DshGlassStyle
) {
    fun glass(tier: DshGlassTier): DshGlassStyle = when (tier) {
        DshGlassTier.CARD -> card
        DshGlassTier.CHROME -> chrome
        DshGlassTier.PILL -> pill
    }
}

/**
 * Hue-shifts a color by [degrees] in HSV space to derive dsh-Go's analogous secondary haze (`h + 33`).
 */
private fun Color.shiftHue(degrees: Float): Color {
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(this.toArgb(), hsv)
    hsv[0] = (hsv[0] + degrees + 360f) % 360f
    hsv[1] = (hsv[1] * 0.78f).coerceIn(0f, 1f)
    return Color(android.graphics.Color.HSVToColor(hsv))
}

/**
 * Exact surface tokens ported from dsh-Go's `DshSurfaces.light` / `DshSurfaces.dark`,
 * tuned cleanly for Light, Dark, and Amoled palettes + active user accent.
 */
@Composable
fun rememberDshSurfaceTokens(): DshSurfaceTokens {
    val palette = LocalVaultPalette.current
    val accent = LocalAccentColor.current
    val isLight = palette.name.equals("light", ignoreCase = true) ||
        MaterialTheme.colorScheme.background.luminance() > 0.5f
    val isAmoled = !isLight && palette.name.equals("amoled", ignoreCase = true)

    return remember(isLight, isAmoled, accent) {
        val secondaryHue = accent.shiftHue(33f)
        val shadowInk = Color(0xFF0B152D)

        if (isLight) {
            DshSurfaceTokens(
                isLight = true,
                isAmoled = false,
                backdropTop = Color(0xFFF3F6FB),
                backdropBottom = Color(0xFFE9EFF7),
                glowPrimary = accent.copy(alpha = 0.22f),
                glowSecondary = secondaryHue.copy(alpha = 0.18f),
                textTertiary = DshIdentityTints.LightTextTertiary,
                dividerHairline = shadowInk.copy(alpha = 0.07f),
                rowHighlight = shadowInk.copy(alpha = 0.045f),
                card = DshGlassStyle(
                    fill = Color.White.copy(alpha = 0.68f),
                    hairline = shadowInk.copy(alpha = 0.065f),
                    hairlineWidth = 0.6.dp,
                    rim = Color.White.copy(alpha = 0.80f),
                    rimWidth = 0.9.dp,
                    shadows = listOf(
                        DshShadowSpec(shadowInk.copy(alpha = 0.055f), blurRadius = 18.dp, offsetY = 6.dp),
                        DshShadowSpec(shadowInk.copy(alpha = 0.035f), blurRadius = 2.5.dp, offsetY = 1.dp)
                    )
                ),
                chrome = DshGlassStyle(
                    fill = Color.White.copy(alpha = 0.76f),
                    hairline = shadowInk.copy(alpha = 0.08f),
                    hairlineWidth = 0.6.dp,
                    rim = Color.White.copy(alpha = 0.88f),
                    rimWidth = 0.9.dp,
                    shadows = listOf(
                        DshShadowSpec(shadowInk.copy(alpha = 0.09f), blurRadius = 20.dp, offsetY = 7.dp),
                        DshShadowSpec(shadowInk.copy(alpha = 0.05f), blurRadius = 3.dp, offsetY = 1.dp)
                    )
                ),
                pill = DshGlassStyle(
                    fill = Color.White.copy(alpha = 0.58f),
                    hairline = shadowInk.copy(alpha = 0.07f),
                    hairlineWidth = 0.6.dp,
                    rim = Color.White.copy(alpha = 0.75f),
                    rimWidth = 0.85.dp
                )
            )
        } else if (isAmoled) {
            DshSurfaceTokens(
                isLight = false,
                isAmoled = true,
                backdropTop = Color(0xFF050608),
                backdropBottom = Color(0xFF000000),
                glowPrimary = accent.copy(alpha = 0.13f),
                glowSecondary = secondaryHue.copy(alpha = 0.09f),
                textTertiary = DshIdentityTints.DarkTextTertiary,
                dividerHairline = Color.White.copy(alpha = 0.08f),
                rowHighlight = Color.White.copy(alpha = 0.05f),
                card = DshGlassStyle(
                    fill = Color.White.copy(alpha = 0.055f),
                    hairline = Color.White.copy(alpha = 0.095f),
                    hairlineWidth = 0.6.dp,
                    rim = Color.White.copy(alpha = 0.13f),
                    rimWidth = 0.9.dp,
                    shadows = listOf(
                        DshShadowSpec(Color.Black.copy(alpha = 0.34f), blurRadius = 18.dp, offsetY = 6.dp),
                        DshShadowSpec(Color.Black.copy(alpha = 0.24f), blurRadius = 3.dp, offsetY = 1.dp)
                    )
                ),
                chrome = DshGlassStyle(
                    fill = Color(0xFF1A1C22).copy(alpha = 0.82f),
                    hairline = Color.White.copy(alpha = 0.11f),
                    hairlineWidth = 0.6.dp,
                    rim = Color.White.copy(alpha = 0.16f),
                    rimWidth = 0.9.dp,
                    shadows = listOf(
                        DshShadowSpec(Color.Black.copy(alpha = 0.44f), blurRadius = 22.dp, offsetY = 7.dp),
                        DshShadowSpec(Color.Black.copy(alpha = 0.30f), blurRadius = 3.dp, offsetY = 1.dp)
                    )
                ),
                pill = DshGlassStyle(
                    fill = Color.White.copy(alpha = 0.065f),
                    hairline = Color.White.copy(alpha = 0.09f),
                    hairlineWidth = 0.6.dp,
                    rim = Color.White.copy(alpha = 0.10f),
                    rimWidth = 0.85.dp
                )
            )
        } else {
            val smoke = Color(0xFF282C36)
            DshSurfaceTokens(
                isLight = false,
                isAmoled = false,
                backdropTop = Color(0xFF181B22),
                backdropBottom = Color(0xFF111319),
                glowPrimary = accent.copy(alpha = 0.20f),
                glowSecondary = secondaryHue.copy(alpha = 0.15f),
                textTertiary = DshIdentityTints.DarkTextTertiary,
                dividerHairline = Color.White.copy(alpha = 0.08f),
                rowHighlight = Color.White.copy(alpha = 0.05f),
                card = DshGlassStyle(
                    fill = Color.White.copy(alpha = 0.055f),
                    hairline = Color.White.copy(alpha = 0.085f),
                    hairlineWidth = 0.6.dp,
                    rim = Color.White.copy(alpha = 0.11f),
                    rimWidth = 0.9.dp,
                    shadows = listOf(
                        DshShadowSpec(Color.Black.copy(alpha = 0.28f), blurRadius = 18.dp, offsetY = 6.dp),
                        DshShadowSpec(Color.Black.copy(alpha = 0.20f), blurRadius = 3.dp, offsetY = 1.dp)
                    )
                ),
                chrome = DshGlassStyle(
                    fill = smoke.copy(alpha = 0.78f),
                    hairline = Color.White.copy(alpha = 0.10f),
                    hairlineWidth = 0.6.dp,
                    rim = Color.White.copy(alpha = 0.15f),
                    rimWidth = 0.9.dp,
                    shadows = listOf(
                        DshShadowSpec(Color.Black.copy(alpha = 0.36f), blurRadius = 22.dp, offsetY = 7.dp),
                        DshShadowSpec(Color.Black.copy(alpha = 0.25f), blurRadius = 3.dp, offsetY = 1.dp)
                    )
                ),
                pill = DshGlassStyle(
                    fill = Color.White.copy(alpha = 0.065f),
                    hairline = Color.White.copy(alpha = 0.085f),
                    hairlineWidth = 0.6.dp,
                    rim = Color.White.copy(alpha = 0.09f),
                    rimWidth = 0.85.dp
                )
            )
        }
    }
}

/**
 * Exact Compose port of dsh-Go's `GlassSurface` (`_GlassShadowPainter` + fill + `_GlassEdgePainter`):
 * 1. Paints multi-layer shadows strictly OUTSIDE the shape using an EVEN_ODD clip path so the
 *    translucent interior never muddies.
 * 2. Paints the translucent glass fill clipped cleanly to the rounded shape.
 * 3. Paints foreground inset 0.6dp hairline border + 0.9dp top specular rim highlight fading 0% -> 45%.
 */
fun Modifier.dshGlassSurface(
    style: DshGlassStyle,
    cornerRadius: Dp = DshSettingsTokens.RadiusLg,
    isCircle: Boolean = false
): Modifier = composed {
    val shadowPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.style = Paint.Style.FILL
        }
    }
    val outsidePath = remember { Path() }
    val shadowRect = remember { RectF() }

    this
        .drawBehind {
            if (size.width <= 0f || size.height <= 0f) return@drawBehind
            val radiusPx = if (isCircle) {
                minOf(size.width, size.height) / 2f
            } else {
                cornerRadius.toPx().coerceAtMost(minOf(size.width, size.height) / 2f)
            }

            // 1. Outside-only EVEN_ODD shadows (exact port of dsh-Go's _GlassShadowPainter)
            if (style.shadows.isNotEmpty()) {
                var extent = 0f
                for (s in style.shadows) {
                    val blurPx = s.blurRadius.toPx()
                    val offsetYPx = s.offsetY.toPx()
                    val spreadPx = s.spread.toPx()
                    extent = max(extent, blurPx * 2.2f + kotlin.math.abs(spreadPx) + kotlin.math.abs(offsetYPx))
                }
                val pad = extent + 4f
                outsidePath.reset()
                outsidePath.fillType = Path.FillType.EVEN_ODD
                outsidePath.addRect(-pad, -pad, size.width + pad, size.height + pad, Path.Direction.CW)
                if (isCircle) {
                    outsidePath.addOval(0f, 0f, size.width, size.height, Path.Direction.CW)
                } else {
                    outsidePath.addRoundRect(
                        0f,
                        0f,
                        size.width,
                        size.height,
                        radiusPx,
                        radiusPx,
                        Path.Direction.CW
                    )
                }

                drawIntoCanvas { canvas ->
                    val native = canvas.nativeCanvas
                    val saveCount = native.save()
                    native.clipPath(outsidePath)
                    for (s in style.shadows) {
                        val blurPx = s.blurRadius.toPx()
                        val offsetYPx = s.offsetY.toPx()
                        val spreadPx = s.spread.toPx()
                        shadowPaint.color = s.color.toArgb()
                        shadowPaint.maskFilter = if (blurPx > 0.5f) {
                            BlurMaskFilter(blurPx, BlurMaskFilter.Blur.NORMAL)
                        } else {
                            null
                        }
                        shadowRect.set(
                            -spreadPx,
                            offsetYPx - spreadPx,
                            size.width + spreadPx,
                            size.height + offsetYPx + spreadPx
                        )
                        if (isCircle) {
                            native.drawOval(shadowRect, shadowPaint)
                        } else {
                            val r = (radiusPx + spreadPx).coerceAtLeast(0f)
                            native.drawRoundRect(shadowRect, r, r, shadowPaint)
                        }
                    }
                    shadowPaint.maskFilter = null
                    native.restoreToCount(saveCount)
                }
            }

            // 2. Translucent glass interior fill
            if (style.fill.alpha > 0f) {
                if (isCircle) {
                    drawCircle(
                        color = style.fill,
                        radius = minOf(size.width, size.height) / 2f,
                        center = Offset(size.width / 2f, size.height / 2f)
                    )
                } else {
                    drawRoundRect(
                        color = style.fill,
                        cornerRadius = CornerRadius(radiusPx, radiusPx)
                    )
                }
            }
        }
        .drawWithContent {
            drawContent()
            if (size.width <= 0f || size.height <= 0f) return@drawWithContent
            val radiusPx = if (isCircle) {
                minOf(size.width, size.height) / 2f
            } else {
                cornerRadius.toPx().coerceAtMost(minOf(size.width, size.height) / 2f)
            }

            // 3. Foreground inset Hairline + Top Specular Rim (exact port of dsh-Go's _GlassEdgePainter)
            val hairPx = max(style.hairlineWidth.toPx(), 1f)
            val halfHair = hairPx / 2f
            if (style.hairline.alpha > 0f) {
                if (isCircle) {
                    drawCircle(
                        color = style.hairline,
                        radius = (radiusPx - halfHair).coerceAtLeast(0f),
                        center = Offset(size.width / 2f, size.height / 2f),
                        style = Stroke(width = hairPx)
                    )
                } else {
                    val innerR = (radiusPx - halfHair).coerceAtLeast(0f)
                    drawRoundRect(
                        color = style.hairline,
                        topLeft = Offset(halfHair, halfHair),
                        size = Size((size.width - hairPx).coerceAtLeast(0f), (size.height - hairPx).coerceAtLeast(0f)),
                        cornerRadius = CornerRadius(innerR, innerR),
                        style = Stroke(width = hairPx)
                    )
                }
            }

            val rimPx = max(style.rimWidth.toPx(), hairPx)
            val halfRim = rimPx / 2f
            if (style.rim.alpha > 0f) {
                val rimBrush = Brush.verticalGradient(
                    0f to style.rim,
                    0.45f to Color.Transparent,
                    startY = 0f,
                    endY = size.height
                )
                if (isCircle) {
                    drawCircle(
                        brush = rimBrush,
                        radius = (radiusPx - halfRim).coerceAtLeast(0f),
                        center = Offset(size.width / 2f, size.height / 2f),
                        style = Stroke(width = rimPx)
                    )
                } else {
                    val innerR = (radiusPx - halfRim).coerceAtLeast(0f)
                    drawRoundRect(
                        brush = rimBrush,
                        topLeft = Offset(halfRim, halfRim),
                        size = Size((size.width - rimPx).coerceAtLeast(0f), (size.height - rimPx).coerceAtLeast(0f)),
                        cornerRadius = CornerRadius(innerR, innerR),
                        style = Stroke(width = rimPx)
                    )
                }
            }
        }
}

/**
 * Exact port of dsh-Go's `AppBackdrop` (`_BackdropPainter`):
 * Soft vertical gradient + top-right primary ambient glow (92%, 0, r=62%)
 * + bottom-left secondary analogous haze (0, 100%, r=55%).
 */
@Composable
fun SettingsBackdrop(
    modifier: Modifier = Modifier,
    surfaces: DshSurfaceTokens = rememberDshSurfaceTokens(),
    content: @Composable BoxScope.() -> Unit
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .drawBehind {
                drawRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(surfaces.backdropTop, surfaces.backdropBottom)
                    )
                )
                val longest = max(size.width, size.height).coerceAtLeast(1f)
                if (surfaces.glowPrimary.alpha > 0f) {
                    val primaryCenter = Offset(size.width * 0.92f, 0f)
                    val primaryRadius = longest * 0.62f
                    drawRect(
                        brush = Brush.radialGradient(
                            colors = listOf(surfaces.glowPrimary, Color.Transparent),
                            center = primaryCenter,
                            radius = primaryRadius
                        )
                    )
                }
                if (surfaces.glowSecondary.alpha > 0f) {
                    val secondaryCenter = Offset(0f, size.height)
                    val secondaryRadius = longest * 0.55f
                    drawRect(
                        brush = Brush.radialGradient(
                            colors = listOf(surfaces.glowSecondary, Color.Transparent),
                            center = secondaryCenter,
                            radius = secondaryRadius
                        )
                    )
                }
            },
        content = content
    )
}

/**
 * Exact port of dsh-Go's `BackdropVeil.top`: feathered gradient behind the transparent TopBar
 * that smoothly appears once content scrolls underneath.
 */
@Composable
fun SettingsBackdropVeil(
    scrollOffsetPx: Float,
    height: Dp,
    modifier: Modifier = Modifier,
    surfaces: DshSurfaceTokens = rememberDshSurfaceTokens()
) {
    val veilAlpha = (scrollOffsetPx / 48f).coerceIn(0f, 1f)
    if (veilAlpha > 0.005f) {
        Box(
            modifier = modifier
                .fillMaxWidth()
                .height(height)
                .background(
                    Brush.verticalGradient(
                        0.0f to surfaces.backdropTop.copy(alpha = 0.92f * veilAlpha),
                        0.68f to surfaces.backdropTop.copy(alpha = 0.70f * veilAlpha),
                        1.0f to Color.Transparent
                    )
                )
        )
    }
}

/**
 * Exact port of dsh-Go's floating 44dp circular `GlassIconButton` (`GlassTier.chrome`).
 */
@Composable
fun SettingsGlassIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    surfaces: DshSurfaceTokens = rememberDshSurfaceTokens()
) {
    val palette = LocalVaultPalette.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.93f else 1f,
        animationSpec = spring(dampingRatio = 0.7f, stiffness = 550f),
        label = "glass_icon_press_scale"
    )

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(48.dp)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick
            )
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(DshSettingsTokens.ChromeButtonSize)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
                .dshGlassSurface(
                    style = surfaces.chrome,
                    isCircle = true
                )
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = palette.textPrimary,
                modifier = Modifier.size(DshSettingsTokens.ChromeIconSize)
            )
        }
    }
}

/**
 * Exact port of dsh-Go's `AppPage` large collapsible header (`padding = fromLTRB(24, 6, 24, 20)`).
 */
@Composable
fun SettingsLargePageHeader(
    title: String,
    scrollOffsetPx: Float,
    modifier: Modifier = Modifier,
    subtitle: String? = null
) {
    val palette = LocalVaultPalette.current
    val surfaces = rememberDshSurfaceTokens()
    val fadeDistancePx = 96f
    val headerOpacity = (1f - scrollOffsetPx / fadeDistancePx).coerceIn(0f, 1f)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 24.dp, top = 6.dp, end = 24.dp, bottom = 18.dp)
            .graphicsLayer {
                alpha = headerOpacity
            }
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.headlineLarge.copy(
                fontSize = 30.sp,
                lineHeight = 36.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.4).sp
            ),
            color = palette.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (!subtitle.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp),
                color = surfaces.textTertiary
            )
        }
    }
}

/**
 * Exact port of dsh-Go's `OverviewCard` + `OverviewFooter` + `OverviewGlyph` for the top Profile hub card.
 */
@Composable
fun SettingsOverviewCard(
    title: String,
    subtitle: String,
    footerText: String,
    footerDotColor: Color,
    fallbackIcon: ImageVector,
    avatarUrl: String? = null,
    avatarPosX: Float = 50f,
    avatarPosY: Float = 50f,
    avatarZoom: Float = 1f,
    tintIndex: Int = DshSettingsHues.PROFILE,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalVaultPalette.current
    val surfaces = rememberDshSurfaceTokens()
    val context = LocalContext.current
    val cleanAvatarUrl = avatarUrl?.trim().orEmpty()
    val glyphTint = DshIdentityTints.pair(tintIndex, surfaces.isLight)
    val shape = RoundedCornerShape(DshSettingsTokens.RadiusLg)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .dshGlassSurface(
                style = surfaces.card,
                cornerRadius = DshSettingsTokens.RadiusLg
            )
            .clip(shape)
            .clickable(onClick = onClick)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Main header row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        start = DshSettingsTokens.RowInset,
                        end = DshSettingsTokens.RowTrailingPad,
                        top = 14.dp,
                        bottom = 14.dp
                    ),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(DshSettingsTokens.OverviewAvatarSize)
                        .clip(CircleShape)
                        .background(glyphTint.container),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = fallbackIcon,
                        contentDescription = null,
                        tint = glyphTint.onContainer,
                        modifier = Modifier.size(22.dp)
                    )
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

                Spacer(modifier = Modifier.width(12.dp))

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold,
                            lineHeight = 22.sp
                        ),
                        color = palette.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontSize = 13.sp,
                            lineHeight = 18.sp
                        ),
                        color = surfaces.textTertiary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(modifier = Modifier.width(8.dp))
                SettingsNavigationChevron()
            }

            // Ultra-quiet 0.5dp hairline divider (exact OverviewCard footer separator)
            HorizontalDivider(
                modifier = Modifier.padding(horizontal = DshSettingsTokens.RowInset),
                thickness = 0.5.dp,
                color = surfaces.dividerHairline
            )

            // OverviewFooter: status dot centered under the 44dp avatar slot + status line
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = DshSettingsTokens.OverviewFooterHeight)
                    .padding(end = DshSettingsTokens.RowInset, top = 8.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .width(DshSettingsTokens.RowInset + DshSettingsTokens.OverviewAvatarSize)
                        .padding(start = DshSettingsTokens.RowInset),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(footerDotColor)
                    )
                }

                Spacer(modifier = Modifier.width(12.dp))

                Text(
                    text = footerText,
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium,
                        lineHeight = 17.sp
                    ),
                    color = surfaces.textTertiary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}
