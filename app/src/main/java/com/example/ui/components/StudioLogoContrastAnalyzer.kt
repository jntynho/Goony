package com.example.ui.components

import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import androidx.annotation.DrawableRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.toBitmap
import coil.compose.AsyncImage
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import coil.size.Precision
import com.example.R
import com.example.ui.theme.LocalAccentColor
import com.example.ui.theme.LocalBetaTestPrivacy
import com.example.ui.theme.LocalVaultPalette
import com.example.ui.theme.icons.AppIconRole
import com.example.ui.theme.icons.appIcon
import com.example.ui.theme.parseHexColor
import com.example.ui.theme.privacyImageBlur
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

data class StudioCircleBgResolution(
    val color: Color,
    val autoColor: Color,
    val isManualOverride: Boolean
)

/**
 * Analyzes visible pixels of a studio logo bitmap (ignoring transparent areas)
 * and selects the exact grayscale shade between Pure Black (#000000) and Pure White (#FFFFFF)
 * that maximizes WCAG contrast so dark/black and dual-tone logos stand out clearly.
 */
object StudioLogoContrastAnalyzer {

    private val autoBgCache = ConcurrentHashMap<String, Color>()
    private val inFlightUrlTasks = ConcurrentHashMap<String, kotlinx.coroutines.CompletableDeferred<Color>>()

    fun getCachedAutoColor(key: String): Color? = autoBgCache[key]

    fun colorToHex(color: Color): String {
        val argb = color.toArgb()
        val r = android.graphics.Color.red(argb)
        val g = android.graphics.Color.green(argb)
        val b = android.graphics.Color.blue(argb)
        return String.format(Locale.US, "#%02X%02X%02X", r, g, b)
    }

    fun colorToGrayFraction(color: Color): Float {
        val argb = color.toArgb()
        val r = android.graphics.Color.red(argb)
        val g = android.graphics.Color.green(argb)
        val b = android.graphics.Color.blue(argb)
        return (((r + g + b) / 3f) / 255f).coerceIn(0f, 1f)
    }

    fun analyzeBitmap(bitmap: Bitmap): Color {
        val width = bitmap.width
        val height = bitmap.height
        if (width <= 0 || height <= 0) return Color.Black

        val softBitmap = if (bitmap.config == Bitmap.Config.HARDWARE) {
            bitmap.copy(Bitmap.Config.ARGB_8888, false) ?: return Color.Black
        } else {
            bitmap
        }

        val pixels = IntArray(width * height)
        softBitmap.getPixels(pixels, 0, width, 0, 0, width, height)
        if (softBitmap !== bitmap) {
            softBitmap.recycle()
        }

        val binCount = 64
        val bins = FloatArray(binCount)
        var totalWeight = 0f
        var darkWeight = 0f
        var lightWeight = 0f
        var weightedLuminanceSum = 0f

        for (px in pixels) {
            val alpha = (px ushr 24) and 0xFF
            if (alpha < 24) continue

            val w = alpha / 255f
            val r = (px ushr 16) and 0xFF
            val g = (px ushr 8) and 0xFF
            val b = px and 0xFF

            val lum = srgbLuminance(r, g, b)
            val binIdx = ((lum * (binCount - 1)).toInt()).coerceIn(0, binCount - 1)
            bins[binIdx] += w
            totalWeight += w
            weightedLuminanceSum += lum * w

            if (lum < 0.28f) darkWeight += w
            if (lum > 0.62f) lightWeight += w
        }

        if (totalWeight < 1f) return Color.Black

        val avgLum = weightedLuminanceSum / totalWeight
        val darkRatio = darkWeight / totalWeight
        val lightRatio = lightWeight / totalWeight

        // Fast monochrome decisions when logo is clearly uniform dark or uniform light
        if (darkRatio >= 0.72f && lightRatio < 0.10f) {
            return Color.White
        }
        if (lightRatio >= 0.72f && darkRatio < 0.10f) {
            return Color.Black
        }

        // For mixed, colorful, or two-tone black+white logos, evaluate grayscale stops from 0..255
        // and maximize worst-case (10th percentile) + average WCAG contrast.
        var bestGray = if (avgLum < 0.42f) 255 else 0
        var bestScore = -1f

        val candidateGrays = intArrayOf(
            0, 18, 36, 54, 72, 92, 114, 128, 142, 164, 184, 202, 220, 238, 255
        )

        for (g in candidateGrays) {
            val bgLum = srgbLuminance(g, g, g)
            var minGoodContrast = Float.MAX_VALUE
            var avgContrast = 0f

            // Estimate 10th-percentile worst contrast among opaque bins
            val contrastPairs = ArrayList<Pair<Float, Float>>(binCount)
            for (i in 0 until binCount) {
                val bw = bins[i]
                if (bw <= 0f) continue
                val binLum = i.toFloat() / (binCount - 1)
                val ratio = wcagContrast(binLum, bgLum)
                avgContrast += ratio * bw
                contrastPairs.add(ratio to bw)
            }
            avgContrast /= totalWeight

            contrastPairs.sortBy { it.first }
            var accum = 0f
            val targetP10 = totalWeight * 0.10f
            for ((ratio, bw) in contrastPairs) {
                accum += bw
                if (accum >= targetP10) {
                    minGoodContrast = ratio
                    break
                }
            }
            if (minGoodContrast == Float.MAX_VALUE) {
                minGoodContrast = contrastPairs.firstOrNull()?.first ?: 1f
            }

            // Slight preference for crisp pure black/white when contrast is already strong (>= 4.5)
            val purityBonus = if (minGoodContrast >= 4.5f && (g == 0 || g == 255)) 0.8f else 0f
            val score = (minGoodContrast * 2.2f) + (avgContrast * 0.35f) + purityBonus
            if (score > bestScore) {
                bestScore = score
                bestGray = g
            }
        }

        return Color(bestGray, bestGray, bestGray)
    }

    suspend fun resolveForUrl(
        context: android.content.Context,
        logoUrl: String
    ): Color {
        val cleanUrl = logoUrl.trim().replace("http://", "https://")
        if (cleanUrl.isEmpty()) return Color.Black

        autoBgCache[cleanUrl]?.let { return it }

        val newDeferred = kotlinx.coroutines.CompletableDeferred<Color>()
        val existing = inFlightUrlTasks.putIfAbsent(cleanUrl, newDeferred)
        if (existing != null) {
            return existing.await()
        }

        try {
            val computed = withContext(Dispatchers.IO) {
                try {
                    val request = ImageRequest.Builder(context.applicationContext)
                        .data(cleanUrl)
                        .size(96, 96)
                        .precision(Precision.INEXACT)
                        .allowHardware(false)
                        .build()
                    val result = context.applicationContext.imageLoader.execute(request)
                    if (result is SuccessResult) {
                        val bitmap = (result.drawable as? BitmapDrawable)?.bitmap
                            ?: result.drawable.toBitmap(
                                width = result.drawable.intrinsicWidth.coerceIn(1, 96),
                                height = result.drawable.intrinsicHeight.coerceIn(1, 96),
                                config = Bitmap.Config.ARGB_8888
                            )
                        withContext(Dispatchers.Default) {
                            analyzeBitmap(bitmap)
                        }
                    } else {
                        Color.Black
                    }
                } catch (_: Exception) {
                    Color.Black
                }
            }
            autoBgCache[cleanUrl] = computed
            newDeferred.complete(computed)
            return computed
        } catch (t: Throwable) {
            newDeferred.complete(Color.Black)
            throw t
        } finally {
            inFlightUrlTasks.remove(cleanUrl, newDeferred)
        }
    }

    suspend fun resolveForDrawable(
        context: android.content.Context,
        @DrawableRes drawableRes: Int
    ): Color {
        val cacheKey = "res:$drawableRes"
        autoBgCache[cacheKey]?.let { return it }

        val computed = withContext(Dispatchers.Default) {
            try {
                val drawable = ContextCompat.getDrawable(context, drawableRes) ?: return@withContext Color.Black
                val bitmap = drawable.toBitmap(
                    width = drawable.intrinsicWidth.coerceIn(1, 96),
                    height = drawable.intrinsicHeight.coerceIn(1, 96),
                    config = Bitmap.Config.ARGB_8888
                )
                analyzeBitmap(bitmap)
            } catch (_: Exception) {
                Color.Black
            }
        }
        autoBgCache[cacheKey] = computed
        return computed
    }

    private fun srgbLuminance(rInt: Int, gInt: Int, bInt: Int): Float {
        val r = linearizeChannel(rInt / 255f)
        val g = linearizeChannel(gInt / 255f)
        val b = linearizeChannel(bInt / 255f)
        return (0.2126f * r + 0.7152f * g + 0.0722f * b).coerceIn(0f, 1f)
    }

    private fun linearizeChannel(c: Float): Float {
        return if (c <= 0.03928f) c / 12.92f else ((c + 0.055f) / 1.055f).pow(2.4f)
    }

    private fun wcagContrast(lum1: Float, lum2: Float): Float {
        val lighter = max(lum1, lum2)
        val darker = min(lum1, lum2)
        return (lighter + 0.05f) / (darker + 0.05f)
    }
}

@Composable
fun rememberResolvedStudioCircleBackground(
    logoUrl: String?,
    @DrawableRes fallbackDrawableRes: Int? = null,
    manualBgColorHex: String? = null
): StudioCircleBgResolution {
    val context = LocalContext.current
    val cleanUrl = remember(logoUrl) {
        logoUrl?.trim()?.replace("http://", "https://").orEmpty()
    }
    val hasManual = !manualBgColorHex.isNullOrBlank()

    var autoColor by remember(cleanUrl, fallbackDrawableRes) {
        val cached = when {
            cleanUrl.isNotEmpty() -> StudioLogoContrastAnalyzer.getCachedAutoColor(cleanUrl)
            fallbackDrawableRes != null -> StudioLogoContrastAnalyzer.getCachedAutoColor("res:$fallbackDrawableRes")
            else -> null
        }
        mutableStateOf(cached ?: Color.Black)
    }

    LaunchedEffect(cleanUrl, fallbackDrawableRes, hasManual) {
        if (hasManual) return@LaunchedEffect
        when {
            cleanUrl.isNotEmpty() -> {
                autoColor = StudioLogoContrastAnalyzer.resolveForUrl(context, cleanUrl)
            }
            fallbackDrawableRes != null -> {
                autoColor = StudioLogoContrastAnalyzer.resolveForDrawable(context, fallbackDrawableRes)
            }
            else -> {
                autoColor = Color.Black
            }
        }
    }

    val targetColor = remember(hasManual, manualBgColorHex, autoColor) {
        if (hasManual) {
            parseHexColor(manualBgColorHex!!, autoColor)
        } else {
            autoColor
        }
    }

    val animatedColor by animateColorAsState(
        targetValue = targetColor,
        animationSpec = tween(durationMillis = 220),
        label = "studio_circle_bg_color"
    )

    return StudioCircleBgResolution(
        color = animatedColor,
        autoColor = autoColor,
        isManualOverride = hasManual
    )
}

/**
 * Focused modal dialog for adjusting a Studio's circular background gradient (#000000 to #FFFFFF)
 * or reverting back to Automatic contrast detection. Accessible via long-pressing a studio logo circle
 * in Scene Details or Studio Screen.
 */
@Composable
fun StudioLogoBackgroundDialog(
    studioName: String,
    logoUrl: String?,
    @DrawableRes fallbackDrawableRes: Int? = null,
    initialManualHex: String?,
    onDismiss: () -> Unit,
    onSave: (selectedBgHex: String?) -> Unit
) {
    val palette = LocalVaultPalette.current
    val accent = LocalAccentColor.current
    val isLight = isAppLightTheme()
    val circleBorderColor = if (isLight) Color.Black else Color.White
    val isBetaTest = LocalBetaTestPrivacy.current

    val bgResolution = rememberResolvedStudioCircleBackground(
        logoUrl = logoUrl,
        fallbackDrawableRes = fallbackDrawableRes,
        manualBgColorHex = null
    )
    val autoColor = bgResolution.autoColor
    val autoFraction = remember(autoColor) {
        StudioLogoContrastAnalyzer.colorToGrayFraction(autoColor)
    }

    var isCustomBgEnabled by remember(studioName, initialManualHex) {
        mutableStateOf(!initialManualHex.isNullOrBlank())
    }
    var gradientFraction by remember(studioName, initialManualHex) {
        val initialFrac = if (!initialManualHex.isNullOrBlank()) {
            StudioLogoContrastAnalyzer.colorToGrayFraction(parseHexColor(initialManualHex, Color.Black))
        } else {
            StudioLogoContrastAnalyzer.colorToGrayFraction(autoColor)
        }
        mutableFloatStateOf(initialFrac)
    }

    LaunchedEffect(autoFraction, isCustomBgEnabled) {
        if (!isCustomBgEnabled) {
            gradientFraction = autoFraction
        }
    }

    val currentGray = (gradientFraction * 255).toInt().coerceIn(0, 255)
    val currentBgColor = if (isCustomBgEnabled) {
        Color(currentGray, currentGray, currentGray)
    } else {
        autoColor
    }
    val manualHexString = String.format(Locale.US, "#%02X%02X%02X", currentGray, currentGray, currentGray)
    val autoHexString = remember(autoColor) { StudioLogoContrastAnalyzer.colorToHex(autoColor) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .widthIn(max = 400.dp)
                .vaultTopGlow()
                .testTag("studio_logo_bg_dialog"),
            shape = VaultDialogShape,
            color = palette.dialogBg
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp)
            ) {
                // Header
                Column(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "Logo Background",
                        color = palette.textPrimary,
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.titleLarge
                    )
                    Text(
                        text = studioName,
                        color = palette.textSecondary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(modifier = Modifier.height(18.dp))

                // Preview & Shade Slider
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(18.dp)
                ) {
                    val cleanUrl = remember(logoUrl) {
                        logoUrl?.trim()?.replace("http://", "https://").orEmpty()
                    }

                    Box(
                        modifier = Modifier
                            .size(144.dp)
                            .shadow(3.dp, CircleShape)
                            .clip(CircleShape)
                            .background(currentBgColor),
                        contentAlignment = Alignment.Center
                    ) {
                        when {
                            cleanUrl.isNotEmpty() -> {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .clip(CircleShape)
                                        .padding(18.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    AsyncImage(
                                        model = cleanUrl,
                                        contentDescription = studioName,
                                        contentScale = ContentScale.Fit,
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .privacyImageBlur(isBetaTest)
                                    )
                                    if (isBetaTest) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .background(PrivacyScrim)
                                        )
                                    }
                                }
                            }
                            fallbackDrawableRes != null -> {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .clip(CircleShape)
                                        .padding(18.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Image(
                                        painter = painterResource(id = fallbackDrawableRes),
                                        contentDescription = studioName,
                                        contentScale = ContentScale.Fit,
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .privacyImageBlur(isBetaTest)
                                    )
                                    if (isBetaTest) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .background(PrivacyScrim)
                                        )
                                    }
                                }
                            }
                            else -> {
                                Icon(
                                    imageVector = appIcon(AppIconRole.STUDIO),
                                    contentDescription = null,
                                    tint = palette.textMuted,
                                    modifier = Modifier.size(56.dp)
                                )
                            }
                        }

                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .border(2.5.dp, circleBorderColor, CircleShape)
                        )
                    }

                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Background Shade",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.textPrimary
                            )
                            Text(
                                text = if (isCustomBgEnabled) manualHexString else "Auto ($autoHexString)",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = accent
                            )
                        }

                        GradientSlider(
                            value = gradientFraction,
                            onValueChange = {
                                gradientFraction = it
                                isCustomBgEnabled = true
                            },
                            currentColor = currentBgColor
                        )
                    }
                }

                Spacer(modifier = Modifier.height(22.dp))

                // Bottom Action Row: Text-only Auto on the left, Cancel + Save on the right
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = {
                            isCustomBgEnabled = false
                            gradientFraction = autoFraction
                        },
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                        modifier = Modifier.testTag("studio_bg_auto_reset_button")
                    ) {
                        Text(
                            text = "Auto",
                            color = if (!isCustomBgEnabled) accent else palette.textSecondary,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp
                        )
                    }

                    Spacer(modifier = Modifier.weight(1f))

                    TextButton(
                        onClick = onDismiss,
                        shape = CircleShape,
                        modifier = Modifier.testTag("studio_bg_dialog_cancel_button")
                    ) {
                        Text("Cancel", color = palette.textSecondary)
                    }

                    Spacer(modifier = Modifier.width(6.dp))

                    Button(
                        onClick = {
                            val resultHex = if (isCustomBgEnabled) manualHexString else null
                            onSave(resultHex)
                            onDismiss()
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = accent),
                        shape = CircleShape,
                        modifier = Modifier.testTag("studio_bg_dialog_save_button")
                    ) {
                        Text("Save", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}
