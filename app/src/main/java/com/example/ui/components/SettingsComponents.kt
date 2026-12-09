package com.example.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImagePainter
import coil.compose.rememberAsyncImagePainter
import coil.request.ImageRequest
import com.example.ui.SettingsSection
import com.example.ui.theme.LocalVaultPalette
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import com.example.ui.theme.icons.AppIconRole
import com.example.ui.theme.icons.appIcon

/**
 * Flat, lightweight spacing and geometry tokens for the redesigned Settings UI.
 * Zero blur, zero custom shadow canvases, zero radial glow effects.
 */
object SettingsTokens {
    val PageGutter: Dp = 16.dp
    val GroupSpacing: Dp = 16.dp
    val CardRadius: Dp = 24.dp
    val FieldRadius: Dp = 14.dp
    val RowHorizontalPadding: Dp = 20.dp
    val RowVerticalPadding: Dp = 16.dp
    val RowMinHeightSingle: Dp = 60.dp
    val RowMinHeightTwoLine: Dp = 72.dp
    val IconSize: Dp = 22.dp
    val IconTextGap: Dp = 16.dp
    val TopBarHeight: Dp = 60.dp
    val TopBarButtonSize: Dp = 36.dp
    val TopBarButtonIconSize: Dp = 17.dp
    val TopBarOpenIconSize: Dp = 22.dp
}

/**
 * Unified, interruptible, jank-free motion system for all Settings screens and cards.
 * Delegates dynamically to [AppMotion] so the user's chosen animation speed (in ms)
 * applies immediately across all Settings transitions and expandable cards.
 */
object SettingsMotion {
    val ExpandSpringIntSize: FiniteAnimationSpec<IntSize>
        get() = AppMotion.DefaultIntSizeSpec

    val MicroSpringFloat: FiniteAnimationSpec<Float>
        get() = AppMotion.DefaultFloatSpec

    val ExpandEnter: EnterTransition
        get() = AppMotion.DefaultExpandVertically

    val CollapseExit: ExitTransition
        get() = AppMotion.DefaultShrinkVertically
}

fun Modifier.settingsAnimateContentSize(): Modifier =
    this.animateContentSize(animationSpec = SettingsMotion.ExpandSpringIntSize)

@Composable
fun SettingsExpandableVisibility(
    visible: Boolean,
    modifier: Modifier = Modifier,
    label: String = "settings_expandable",
    content: @Composable AnimatedVisibilityScope.() -> Unit
) {
    AnimatedVisibility(
        visible = visible,
        modifier = modifier,
        enter = SettingsMotion.ExpandEnter,
        exit = SettingsMotion.CollapseExit,
        label = label,
        content = content
    )
}

@Immutable
data class SettingsColors(
    val isLight: Boolean,
    val background: Color,
    val cardContainer: Color,
    val buttonContainer: Color,
    val fieldContainer: Color,
    val primaryButtonBg: Color,
    val primaryButtonText: Color,
    val divider: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val chevron: Color,
    val danger: Color
)

@Composable
fun rememberSettingsColors(): SettingsColors {
    val palette = LocalVaultPalette.current
    val isLight = palette.name.equals("light", ignoreCase = true) ||
        MaterialTheme.colorScheme.background.luminance() > 0.5f
    val isAmoled = !isLight && palette.name.equals("amoled", ignoreCase = true)

    return remember(isLight, isAmoled) {
        when {
            isLight -> SettingsColors(
                isLight = true,
                background = Color(0xFFF2F2F7),
                cardContainer = Color(0xFFFCFCFE),
                buttonContainer = Color(0xFFE6E6EC),
                fieldContainer = Color(0xFFEFEFF4),
                primaryButtonBg = Color(0xFF1C1C1E),
                primaryButtonText = Color(0xFFFFFFFF),
                divider = Color(0xFF3C3C43).copy(alpha = 0.10f),
                textPrimary = Color(0xFF1C1C1E),
                textSecondary = Color(0xFF636366),
                chevron = Color(0xFFAEAEB2),
                danger = Color(0xFFD93830)
            )
            isAmoled -> SettingsColors(
                isLight = false,
                background = Color(0xFF000000),
                cardContainer = Color(0xFF161719),
                buttonContainer = Color(0xFF222326),
                fieldContainer = Color(0xFF0E0F11),
                primaryButtonBg = Color(0xFFFFFFFF),
                primaryButtonText = Color(0xFF111214),
                divider = Color.White.copy(alpha = 0.08f),
                textPrimary = Color(0xFFFFFFFF),
                textSecondary = Color(0xFF9A9BA0),
                chevron = Color(0xFF8A8B90),
                danger = Color(0xFFE53935)
            )
            else -> SettingsColors(
                isLight = false,
                background = Color(0xFF151618),
                cardContainer = Color(0xFF232426),
                buttonContainer = Color(0xFF2C2D30),
                fieldContainer = Color(0xFF1A1B1D),
                primaryButtonBg = Color(0xFFFFFFFF),
                primaryButtonText = Color(0xFF151618),
                divider = Color.White.copy(alpha = 0.08f),
                textPrimary = Color(0xFFFFFFFF),
                textSecondary = Color(0xFF9A9BA0),
                chevron = Color(0xFF8A8B90),
                danger = Color(0xFFE53935)
            )
        }
    }
}

/**
 * Unified top bar action button wrapper obeying [com.example.ui.theme.LocalShowHeaderIconCircles].
 * - When circles are ON: renders a 36dp circular container with 17dp icons inside.
 * - When circles are OFF (default): renders a clean frameless button matching Home's 22dp visual scale.
 * Always preserves a 48dp accessible touch target and optional unclipped overlay (e.g., count badge or dot).
 */
@Composable
fun HeaderActionIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    containerColor: Color? = null,
    openIconSize: Dp = SettingsTokens.TopBarOpenIconSize,
    circleIconSize: Dp = SettingsTokens.TopBarButtonIconSize,
    colors: SettingsColors = rememberSettingsColors(),
    overlay: (@Composable androidx.compose.foundation.layout.BoxScope.(showCircles: Boolean) -> Unit)? = null,
    content: @Composable (iconSize: Dp, showCircles: Boolean) -> Unit
) {
    val showCircles = com.example.ui.theme.LocalShowHeaderIconCircles.current
    val resolvedContainer = containerColor ?: colors.buttonContainer
    val bgColor by animateColorAsState(
        targetValue = if (showCircles) resolvedContainer else Color.Transparent,
        animationSpec = AppMotion.DefaultColorSpec,
        label = "header_action_circle_bg"
    )
    val iconSize by animateDpAsState(
        targetValue = if (showCircles) circleIconSize else openIconSize,
        animationSpec = AppMotion.DefaultDpSpec,
        label = "header_action_icon_size"
    )

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier.size(48.dp)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(if (showCircles) SettingsTokens.TopBarButtonSize else 42.dp)
                .clip(CircleShape)
                .background(bgColor)
                .clickable(
                    enabled = enabled,
                    role = Role.Button,
                    onClick = onClick
                )
        ) {
            content(iconSize, showCircles)
        }
        overlay?.invoke(this, showCircles)
    }
}

/**
 * Flat top bar action button (48dp accessible hit target) obeying [com.example.ui.theme.LocalShowHeaderIconCircles].
 */
@Composable
fun SettingsCircleIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    tint: Color? = null,
    containerColor: Color? = null,
    openIconSize: Dp = SettingsTokens.TopBarOpenIconSize,
    colors: SettingsColors = rememberSettingsColors()
) {
    val resolvedTint = tint ?: if (enabled) colors.textPrimary else colors.textSecondary.copy(alpha = 0.5f)
    HeaderActionIconButton(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        containerColor = containerColor,
        openIconSize = openIconSize,
        colors = colors
    ) { iconSize, _ ->
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = resolvedTint,
            modifier = Modifier.size(iconSize)
        )
    }
}

private enum class SettingsTopBarTrailingAction {
    NONE,
    ADD_CATALOGUE,
    RESTORE_HISTORY
}

/**
 * Clean Settings top bar:
 * - On the primary Settings root tab (MAIN_MENU): clean centered title with no back button.
 * - On Settings sub-sections: leading circular back button, smoothly cross-fading title,
 *   and optional trailing circular action button that fades in/out without pop-out flicker.
 */
@Composable
fun SettingsTopBar(
    currentSection: SettingsSection,
    statusBarTopPadding: Dp,
    onBack: () -> Unit,
    onAddCatalogue: (() -> Unit)? = null,
    onRestoreHistory: (() -> Unit)? = null,
    restoreHistoryEnabled: Boolean = true,
    colors: SettingsColors = rememberSettingsColors(),
    modifier: Modifier = Modifier
) {
    val totalHeight = statusBarTopPadding + SettingsTokens.TopBarHeight
    val isRootMenu = currentSection == SettingsSection.MAIN_MENU
    val trailingAction = when {
        onAddCatalogue != null -> SettingsTopBarTrailingAction.ADD_CATALOGUE
        onRestoreHistory != null -> SettingsTopBarTrailingAction.RESTORE_HISTORY
        else -> SettingsTopBarTrailingAction.NONE
    }
    val latestOnAddCatalogue = androidx.compose.runtime.rememberUpdatedState(onAddCatalogue)
    val latestOnRestoreHistory = androidx.compose.runtime.rememberUpdatedState(onRestoreHistory)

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
            AnimatedVisibility(
                visible = !isRootMenu,
                enter = AppMotion.DefaultFadeIn,
                exit = AppMotion.DefaultFadeOut,
                modifier = Modifier.align(Alignment.CenterStart)
            ) {
                SettingsCircleIconButton(
                    icon = appIcon(AppIconRole.BACK),
                    contentDescription = "Back",
                    onClick = onBack,
                    colors = colors,
                    modifier = Modifier.testTag("back_button")
                )
            }

            AnimatedContent(
                targetState = currentSection,
                transitionSpec = {
                    AppMotion.DefaultFadeIn togetherWith AppMotion.DefaultFadeOut
                },
                label = "settings_topbar_title",
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(horizontal = 56.dp)
            ) { sec ->
                Text(
                    text = sec.title(),
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
                        lineHeight = 22.sp
                    ),
                    color = colors.textPrimary,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            AnimatedContent(
                targetState = trailingAction,
                transitionSpec = {
                    AppMotion.DefaultFadeIn togetherWith AppMotion.DefaultFadeOut
                },
                label = "settings_topbar_trailing_action",
                modifier = Modifier.align(Alignment.CenterEnd)
            ) { action ->
                when (action) {
                    SettingsTopBarTrailingAction.ADD_CATALOGUE -> {
                        SettingsCircleIconButton(
                            icon = appIcon(AppIconRole.ADD),
                            contentDescription = "Add Catalogue",
                            onClick = { latestOnAddCatalogue.value?.invoke() },
                            enabled = trailingAction == SettingsTopBarTrailingAction.ADD_CATALOGUE,
                            colors = colors,
                            modifier = Modifier.testTag("catalogues_management_add_button")
                        )
                    }
                    SettingsTopBarTrailingAction.RESTORE_HISTORY -> {
                        SettingsCircleIconButton(
                            icon = appIcon(AppIconRole.HISTORY),
                            contentDescription = "Restore History",
                            onClick = { latestOnRestoreHistory.value?.invoke() },
                            enabled = restoreHistoryEnabled && trailingAction == SettingsTopBarTrailingAction.RESTORE_HISTORY,
                            colors = colors,
                            modifier = Modifier.testTag("account_restore_history_topbar_button")
                        )
                    }
                    SettingsTopBarTrailingAction.NONE -> {
                        Spacer(modifier = Modifier.size(48.dp))
                    }
                }
            }
        }
    }
}

/**
 * Flat matte grouped card with 24dp continuous rounded corners.
 * Leaves vertical expansion sizing to SettingsExpandableVisibility by default
 * so parent/child springs never compete or jitter.
 */
@Composable
fun GroupedCard(
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    animateSize: Boolean = false,
    colors: SettingsColors = rememberSettingsColors(),
    content: @Composable ColumnScope.() -> Unit
) {
    val cardShape = RoundedCornerShape(SettingsTokens.CardRadius)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(cardShape)
            .background(colors.cardContainer)
            .then(if (animateSize) Modifier.settingsAnimateContentSize() else Modifier)
            .padding(contentPadding),
        content = content
    )
}

/**
 * Crisp inset hairline divider between rows inside a GroupedCard.
 */
@Composable
fun SettingsDivider(
    showHairline: Boolean = true,
    colors: SettingsColors = rememberSettingsColors()
) {
    if (showHairline) {
        HorizontalDivider(
            modifier = Modifier.padding(horizontal = SettingsTokens.RowHorizontalPadding),
            thickness = 0.8.dp,
            color = colors.divider
        )
    } else {
        Spacer(modifier = Modifier.height(2.dp))
    }
}

/**
 * Subtle muted section header aligned cleanly above a GroupedCard.
 */
@Composable
fun SettingsSectionHeader(
    text: String,
    modifier: Modifier = Modifier
) {
    val colors = rememberSettingsColors()
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge.copy(
            fontSize = 13.5.sp,
            lineHeight = 18.sp,
            fontWeight = FontWeight.Medium
        ),
        color = colors.textSecondary,
        modifier = modifier
            .padding(start = 12.dp, end = 12.dp, bottom = 8.dp)
            .semantics { heading() }
    )
}

/**
 * Subtle muted helper caption positioned cleanly underneath a GroupedCard.
 */
@Composable
fun SettingsFooterCaption(
    text: String,
    modifier: Modifier = Modifier
) {
    val colors = rememberSettingsColors()
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall.copy(
            fontSize = 13.sp,
            lineHeight = 18.sp,
            fontWeight = FontWeight.Normal
        ),
        color = colors.textSecondary,
        modifier = modifier.padding(start = 12.dp, end = 12.dp, top = 8.dp)
    )
}

@Composable
fun SettingsNavigationChevron() {
    val colors = rememberSettingsColors()
    Icon(
        imageVector = appIcon(AppIconRole.CHEVRON_FORWARD),
        contentDescription = null,
        tint = colors.chevron,
        modifier = Modifier.size(16.dp)
    )
}

/**
 * Inline value label paired with crisp stacked up/down selector chevrons.
 */
@Composable
fun SettingsValueChevron(
    value: String,
    modifier: Modifier = Modifier,
    colors: SettingsColors = rememberSettingsColors()
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium.copy(
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium
            ),
            color = colors.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Canvas(modifier = Modifier.size(width = 12.dp, height = 16.dp)) {
            val strokeWidth = 1.6.dp.toPx()
            val stroke = Stroke(width = strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round)
            val cx = size.width / 2f
            val halfW = size.width * 0.34f
            // Up chevron
            val upPeakY = size.height * 0.16f
            val upBaseY = size.height * 0.38f
            drawLine(colors.chevron, Offset(cx - halfW, upBaseY), Offset(cx, upPeakY), strokeWidth = stroke.width, cap = StrokeCap.Round)
            drawLine(colors.chevron, Offset(cx, upPeakY), Offset(cx + halfW, upBaseY), strokeWidth = stroke.width, cap = StrokeCap.Round)
            // Down chevron
            val downBaseY = size.height * 0.62f
            val downPeakY = size.height * 0.84f
            drawLine(colors.chevron, Offset(cx - halfW, downBaseY), Offset(cx, downPeakY), strokeWidth = stroke.width, cap = StrokeCap.Round)
            drawLine(colors.chevron, Offset(cx, downPeakY), Offset(cx + halfW, downBaseY), strokeWidth = stroke.width, cap = StrokeCap.Round)
        }
    }
}

/**
 * Minimal checkmark selection indicator using the app's active icon library:
 * - Selected: crisp bare checkmark icon in primary text color with smooth scale + alpha reveal
 * - Unselected: clean empty slot (no circles)
 */
@Composable
fun SettingsRadioIndicator(
    selected: Boolean,
    colors: SettingsColors = rememberSettingsColors(),
    modifier: Modifier = Modifier
) {
    val checkProgress by animateFloatAsState(
        targetValue = if (selected) 1f else 0f,
        animationSpec = SettingsMotion.MicroSpringFloat,
        label = "settings_check_progress"
    )

    Box(
        modifier = modifier.size(22.dp),
        contentAlignment = Alignment.Center
    ) {
        if (checkProgress > 0.01f) {
            Icon(
                imageVector = appIcon(AppIconRole.CHECK),
                contentDescription = if (selected) "Selected" else null,
                tint = colors.textPrimary,
                modifier = Modifier
                    .size(20.dp)
                    .graphicsLayer {
                        val scale = 0.72f + (0.28f * checkProgress)
                        scaleX = scale
                        scaleY = scale
                        alpha = checkProgress
                    }
            )
        }
    }
}

/**
 * Clean single-selection row used for Mode, Icon Style, and picker lists.
 */
@Composable
fun SettingsRadioRow(
    title: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leadingIcon: ImageVector? = null,
    colors: SettingsColors = rememberSettingsColors()
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = SettingsTokens.RowMinHeightSingle)
            .clickable(role = Role.RadioButton, onClick = onClick)
            .padding(
                horizontal = SettingsTokens.RowHorizontalPadding,
                vertical = SettingsTokens.RowVerticalPadding
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .padding(end = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (leadingIcon != null) {
                Icon(
                    imageVector = leadingIcon,
                    contentDescription = null,
                    tint = colors.textPrimary,
                    modifier = Modifier.size(SettingsTokens.IconSize)
                )
                Spacer(modifier = Modifier.width(SettingsTokens.IconTextGap))
            }
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontSize = 16.sp,
                    lineHeight = 21.sp,
                    fontWeight = FontWeight.SemiBold
                ),
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        SettingsRadioIndicator(selected = selected, colors = colors)
    }
}

/**
 * Clean flat row inside GroupedCard:
 * - Unboxed crisp outline leading icon (or circular avatar when avatarUrl is provided)
 * - SemiBold 16sp primary title + optional 13sp muted subtitle
 * - Optional trailing widget (chevron, switch, or compact value selector)
 */
@Composable
fun SettingsRow(
    title: String,
    subtitle: String? = null,
    icon: Painter? = null,
    imageVector: ImageVector? = null,
    iconRole: AppIconRole? = null,
    avatarUrl: String? = null,
    avatarPosX: Float = 50f,
    avatarPosY: Float = 50f,
    avatarZoom: Float = 1.0f,
    danger: Boolean = false,
    trailing: @Composable (() -> Unit)? = null,
    onClick: (() -> Unit)? = null,
    minHeight: Dp? = null,
    verticalPadding: Dp = SettingsTokens.RowVerticalPadding,
    modifier: Modifier = Modifier
) {
    val colors = rememberSettingsColors()
    val context = LocalContext.current
    val resolvedVector = imageVector ?: iconRole?.let { appIcon(it) }
    val cleanAvatarUrl = avatarUrl?.trim().orEmpty()
    val hasSubtitle = !subtitle.isNullOrBlank()
    val minRowHeight = minHeight ?: if (hasSubtitle) {
        SettingsTokens.RowMinHeightTwoLine
    } else {
        SettingsTokens.RowMinHeightSingle
    }

    val rowModifier = modifier
        .fillMaxWidth()
        .heightIn(min = minRowHeight)
        .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
        .padding(
            horizontal = SettingsTokens.RowHorizontalPadding,
            vertical = verticalPadding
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
            if (cleanAvatarUrl.isNotEmpty()) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(colors.buttonContainer),
                    contentAlignment = Alignment.Center
                ) {
                    if (resolvedVector != null) {
                        Icon(
                            imageVector = resolvedVector,
                            contentDescription = null,
                            tint = colors.textPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    val avatarModel = remember(cleanAvatarUrl, context) {
                        com.example.util.ProfileImageOptimizer.resolveModel(
                            context = context,
                            rawUrl = cleanAvatarUrl,
                            isBackground = false
                        )
                    }
                    val imageRequest = remember(avatarModel, context) {
                        ImageRequest.Builder(context)
                            .data(avatarModel)
                            .size(128, 128)
                            .crossfade(150)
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
                Spacer(modifier = Modifier.width(SettingsTokens.IconTextGap))
            } else if (icon != null || resolvedVector != null) {
                val glyphColor = if (danger) colors.danger else colors.textPrimary
                Box(
                    modifier = Modifier.size(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    if (resolvedVector != null) {
                        Icon(
                            imageVector = resolvedVector,
                            contentDescription = null,
                            tint = glyphColor,
                            modifier = Modifier.size(SettingsTokens.IconSize)
                        )
                    } else if (icon != null) {
                        Icon(
                            painter = icon,
                            contentDescription = null,
                            tint = glyphColor,
                            modifier = Modifier.size(SettingsTokens.IconSize)
                        )
                    }
                }
                Spacer(modifier = Modifier.width(SettingsTokens.IconTextGap))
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
                        lineHeight = 21.sp,
                        fontWeight = FontWeight.SemiBold
                    ),
                    color = if (danger) colors.danger else colors.textPrimary
                )
                if (hasSubtitle) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = subtitle.orEmpty(),
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontSize = 13.sp,
                            lineHeight = 18.sp
                        ),
                        color = colors.textSecondary
                    )
                }
            }
        }

        if (trailing != null) {
            trailing()
        }
    }
}

enum class SettingsNavigationDirection {
    FORWARD,
    BACK
}

fun settingsTransitionSpec(
    direction: SettingsNavigationDirection = SettingsNavigationDirection.FORWARD
): AnimatedContentTransitionScope<SettingsSection>.() -> ContentTransform = {
    val isBack = direction == SettingsNavigationDirection.BACK ||
        targetState == SettingsSection.MAIN_MENU
    val transform = if (isBack) {
        (slideInHorizontally(animationSpec = AppMotion.DefaultIntOffsetSpec) { width -> -(width * AppMotion.SecondaryParallaxRatio).toInt() } +
            AppMotion.DefaultFadeIn)
            .togetherWith(
                slideOutHorizontally(animationSpec = AppMotion.DefaultIntOffsetSpec) { width -> width } +
                    AppMotion.DefaultFadeOut
            )
    } else {
        (slideInHorizontally(animationSpec = AppMotion.DefaultIntOffsetSpec) { width -> width } +
            AppMotion.DefaultFadeIn)
            .togetherWith(
                slideOutHorizontally(animationSpec = AppMotion.DefaultIntOffsetSpec) { width -> -(width * AppMotion.SecondaryParallaxRatio).toInt() } +
                    AppMotion.DefaultFadeOut
            )
    }
    transform.using(SizeTransform(clip = false))
}

fun SettingsSection.title(): String = when (this) {
    SettingsSection.MAIN_MENU -> "Settings"
    SettingsSection.PROFILE -> "Account"
    SettingsSection.DISPLAY -> "Display"
    SettingsSection.CAPTIONS -> "Captions"
    SettingsSection.PRIVACY -> "Privacy"
    SettingsSection.NOTIFICATIONS -> "Notifications"
    SettingsSection.INTEGRATIONS -> "Integrations"
    SettingsSection.FILTER -> "Filter"
    SettingsSection.SAMPLE_DATA -> "Sample Dataset"
    SettingsSection.CATALOGUES_MANAGEMENT -> "Catalogues Management"
}

/**
 * Shared 50.dp circular capsule input field used across Account, Integrations,
 * Add From Pornhub / xHamster sheets, and Downloads search:
 * - Optically balanced horizontal insets (18.dp leading icon margin from left curve,
 *   12.dp icon-to-text gap, 8.dp trailing margin so 36.dp trailing slots sit centered in the right cap)
 * - Exact vertical centerline alignment for icons, single-line text, and placeholders
 */
@Composable
fun SettingsCapsuleTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    colors: SettingsColors = rememberSettingsColors(),
    modifier: Modifier = Modifier,
    containerColor: Color = colors.fieldContainer,
    isError: Boolean = false,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default
) {
    var isFocused by remember { mutableStateOf(false) }
    val borderColor by animateColorAsState(
        targetValue = when {
            isError -> colors.danger.copy(alpha = 0.72f)
            isFocused -> colors.textPrimary.copy(alpha = 0.42f)
            else -> Color.Transparent
        },
        animationSpec = AppMotion.DefaultColorSpec,
        label = "settings_capsule_field_border"
    )

    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        singleLine = true,
        textStyle = TextStyle(
            color = colors.textPrimary,
            fontSize = 14.5.sp,
            lineHeight = 18.sp,
            fontWeight = FontWeight.Medium
        ),
        cursorBrush = SolidColor(colors.textPrimary),
        visualTransformation = visualTransformation,
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        modifier = modifier
            .height(50.dp)
            .clip(CircleShape)
            .background(containerColor)
            .border(width = 1.2.dp, color = borderColor, shape = CircleShape)
            .onFocusChanged { isFocused = it.isFocused },
        decorationBox = { innerTextField ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(
                        start = if (leadingIcon != null) 18.dp else 20.dp,
                        end = if (trailingIcon != null) 8.dp else 20.dp
                    ),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (leadingIcon != null) {
                    Box(
                        modifier = Modifier.size(20.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        leadingIcon()
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                }

                Box(
                    modifier = Modifier.weight(1f),
                    contentAlignment = Alignment.CenterStart
                ) {
                    if (value.isEmpty()) {
                        Text(
                            text = placeholder,
                            fontSize = 14.5.sp,
                            lineHeight = 18.sp,
                            fontWeight = FontWeight.Normal,
                            color = colors.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    innerTextField()
                }

                if (trailingIcon != null) {
                    Spacer(modifier = Modifier.width(8.dp))
                    Box(
                        modifier = Modifier.size(36.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        trailingIcon()
                    }
                }
            }
        }
    )
}

@Composable
fun SlidingCapsuleTabBar(
    tabs: List<Pair<String, AppIconRole>>,
    selectedIndex: Int,
    onSelectTab: (Int) -> Unit,
    colors: SettingsColors,
    testTagPrefix: String,
    modifier: Modifier = Modifier
) {
    if (tabs.isEmpty()) return
    val targetBias = if (tabs.size <= 1) {
        0f
    } else {
        ((selectedIndex.coerceIn(0, tabs.lastIndex).toFloat() / tabs.lastIndex.toFloat()) * 2f) - 1f
    }
    val indicatorBias by animateFloatAsState(
        targetValue = targetBias,
        animationSpec = AppMotion.DefaultFloatSpec,
        label = "${testTagPrefix}_bias"
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .widthIn(max = 600.dp)
            .padding(
                start = SettingsTokens.PageGutter,
                end = SettingsTokens.PageGutter,
                top = 4.dp,
                bottom = 12.dp
            )
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp)
                .clip(CircleShape)
                .background(colors.cardContainer)
                .padding(4.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(1f / tabs.size.toFloat())
                    .fillMaxHeight()
                    .align(BiasAlignment(indicatorBias, 0f))
                    .clip(CircleShape)
                    .background(colors.buttonContainer)
            )

            Row(modifier = Modifier.fillMaxSize()) {
                tabs.forEachIndexed { index, (label, iconRole) ->
                    val isSelected = selectedIndex == index
                    val contentColor by animateColorAsState(
                        targetValue = if (isSelected) colors.textPrimary else colors.textSecondary,
                        animationSpec = AppMotion.DefaultColorSpec,
                        label = "${testTagPrefix}_color_$index"
                    )
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(CircleShape)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = { onSelectTab(index) }
                            )
                            .testTag("${testTagPrefix}_${label.lowercase()}"),
                        contentAlignment = Alignment.Center
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = appIcon(iconRole, isActive = isSelected),
                                contentDescription = null,
                                tint = contentColor,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = label,
                                color = contentColor,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                                fontSize = 13.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

