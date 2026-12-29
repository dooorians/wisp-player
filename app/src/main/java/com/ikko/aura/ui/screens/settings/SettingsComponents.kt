package com.ikko.aura.ui.screens.settings

import com.ikko.aura.ui.components.Alert
import com.ikko.aura.ui.components.AlertFace
import com.ikko.aura.ui.components.windowEdge
import com.ikko.aura.ui.components.windowButton
import com.ikko.aura.ui.components.windowTint
import com.ikko.aura.ui.components.Sheet
import com.ikko.aura.ui.components.LocalInAlert
import com.ikko.aura.ui.components.LocalWindowClose
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.ikko.aura.data.MAX_SMOOTH_SKIP_SECONDS
import com.ikko.aura.data.MIN_SMOOTH_SKIP_SECONDS
import com.ikko.aura.ui.components.DesignMenu
import com.ikko.aura.ui.components.DesignMenuRow
import com.ikko.aura.ui.components.GlassMenuState
import com.ikko.aura.ui.components.HeroAnchor
import com.ikko.aura.ui.components.LIST_ROW_PRESS_ALPHA
import com.ikko.aura.ui.components.LIST_ROW_PRESS_RADIUS
import com.ikko.aura.ui.components.LocalEctoPalette
import com.ikko.aura.ui.components.LocalHero
import com.ikko.aura.ui.components.designSp
import com.ikko.aura.ui.components.Haptic
import com.ikko.aura.ui.components.designUnit
import com.ikko.aura.ui.components.rememberHaptics
import com.ikko.aura.ui.components.glassMenuAnchor
import com.ikko.aura.ui.components.heroAnchor
import com.ikko.aura.ui.components.heroRipple
import com.ikko.aura.ui.components.heroRise
import com.ikko.aura.ui.components.pressScale
import com.ikko.aura.ui.components.rememberGlassMenuState
import com.ikko.aura.ui.theme.AuraFontFamily
import com.ikko.aura.ui.theme.CupertinoIcons
import com.ikko.aura.ui.theme.LocalPlayerPillHeight
import com.ikko.aura.ui.theme.TABULAR_NUMBERS
import com.ikko.aura.ui.theme.rememberListInk
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.roundToInt

internal val SettingsDangerColor = Color(0xFFFF7A70)

internal const val SETTINGS_HORIZONTAL_MARGIN_U = 40f
internal const val SETTINGS_CARD_RADIUS_U = 40f
internal const val SETTINGS_GROUP_GAP_U = 30f
internal const val SETTINGS_ROW_INSET_U = 34f
// Every size of a row stays under the mini player's (160u tall, its title 42.5u, its artist 35u, its glyphs 75u): see SettingsSizesTest.
internal const val SETTINGS_ROW_HEIGHT_U = 138f
internal const val SETTINGS_TITLE_SIZE_U = 42.5f
internal const val SETTINGS_TITLE_LINE_U = 50f
internal const val SETTINGS_VALUE_SIZE_U = 35f
internal const val SETTINGS_HUB_ICON_SIZE_U = 58f
internal const val SETTINGS_HUB_ICON_GAP_U = 28f
internal const val SETTINGS_DIVIDER_ICON_START_U = SETTINGS_ROW_INSET_U + SETTINGS_HUB_ICON_SIZE_U + SETTINGS_HUB_ICON_GAP_U
internal const val SETTINGS_TOGGLE_W_U = 134f
internal const val SETTINGS_TOGGLE_H_U = 58f
internal const val SETTINGS_PILL_HEIGHT_U = 74f
// Concentric corner radius inside the 40u outer card (smooth squircle matching card curvature).
internal const val SETTINGS_PILL_RADIUS_U = 26f

internal data class SettingsMenuOption(
    val label: String,
    val selected: Boolean = false,
    val onSelect: () -> Unit,
)

/** Shortens layout mode labels for the compact pill (e.g. `Grille 3 colonnes` -> `Grille 3`, `3-column grid` -> `3-col`). */
internal fun shortLayoutLabel(label: String): String =
    label.replace(" colonnes", "").replace("-column grid", "-col").trim()

/** Formats a byte size: `Mo`/`Go` in French, `MB`/`GB` in English (1 decimal at or above 1000 MB). */
internal fun formatStorageSize(bytes: Long): String {
    val safe = bytes.coerceAtLeast(0L)
    val mb = safe / (1024.0 * 1024.0)
    return if (com.ikko.aura.i18n.AppLocale.isEnglish) {
        if (mb >= 1000.0) {
            val gb = (safe / (1024.0 * 1024.0 * 1024.0)).coerceAtLeast(1.0)
            String.format(Locale.US, "%.1f GB", gb)
        } else {
            "${mb.roundToInt()} MB"
        }
    } else {
        if (mb >= 1000.0) {
            val gb = (safe / (1024.0 * 1024.0 * 1024.0)).coerceAtLeast(1.0)
            String.format(Locale.FRANCE, "%.1f Go", gb)
        } else {
            "${mb.roundToInt()} Mo"
        }
    }
}

/** Formats an integer count with localized thousands grouping (`1 708` in FR, `1,708` in EN). */
internal fun formatFrenchCount(count: Int): String =
    if (com.ikko.aura.i18n.AppLocale.isEnglish) {
        NumberFormat.getIntegerInstance(Locale.US).format(count)
    } else {
        NumberFormat.getIntegerInstance(Locale.FRANCE).format(count).replace('\u00A0', ' ').replace('\u202F', ' ')
    }

/** The colour that something switched on or chosen takes: the cover's, in its middle tones. */
@Composable
internal fun settingsAccent(): Color = LocalEctoPalette.current.cols[3]

/** Shared page scaffold used across every Settings page and subpage (no top fade, dynamic app background). */
@Composable
internal fun SettingsPageScaffold(
    title: String,
    subtitle: String? = null,
    onBack: () -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    val u = designUnit()
    val rise = remember { SettingsRise() }
    val scroll = rememberScrollState()
    CompositionLocalProvider(LocalSettingsRise provides rise) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .settingsPageBody()
                .verticalScroll(scroll, flingBehavior = com.ikko.aura.ui.components.rememberGlideFling()),
        ) {
            SettingsHeader(title = title, subtitle = subtitle, onBack = onBack)
            content()
            Spacer(Modifier.height(LocalPlayerPillHeight.current + u * 64f))
        }
    }
}

/**
 * A card of the settings: 1000u wide (40u horizontal margins), 40u corner radius, same translucent
 * surface (`FolderBack`) as today, 38u spacing between groups, section title 42u at 56u from edge.
 */
@Composable
internal fun SettingsGroup(
    title: String? = null,
    footer: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val u = designUnit()
    val pageKey = rememberSettingsPageKey()
    val riseCounter = LocalSettingsRise.current
    val order = remember { if (riseCounter == null) 0 else riseCounter.next++ }
    val ink = rememberListInk()
    val shape = remember(u) { RoundedCornerShape(u * SETTINGS_CARD_RADIUS_U) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heroRise(order)
            .heroRipple(pageKey = pageKey)
            .padding(horizontal = u * SETTINGS_HORIZONTAL_MARGIN_U),
    ) {
        if (title != null) {
            Text(
                text = title,
                color = ink.title.copy(alpha = 0.92f),
                style = TextStyle(
                    fontFamily = AuraFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = designSp(39f),
                    lineHeight = designSp(47f),
                    letterSpacing = designSp(39f * -0.015f),
                ),
                // 40u card margin + 16u start = 56u from screen edge.
                modifier = Modifier.padding(
                    start = u * 16f,
                    top = u * (if (order == 0) 14f else SETTINGS_GROUP_GAP_U),
                    bottom = u * 16f,
                ),
            )
        } else if (order > 0) {
            Spacer(Modifier.height(u * SETTINGS_GROUP_GAP_U))
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(com.ikko.aura.ui.screens.library.FolderBack),
            content = content,
        )
        if (footer != null) {
            Text(
                text = footer,
                color = Color.White.copy(alpha = 0.56f),
                style = TextStyle(
                    fontFamily = AuraFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = designSp(31f),
                    lineHeight = designSp(40f),
                ),
                modifier = Modifier.padding(start = u * 16f, end = u * 16f, top = u * 14f),
            )
        }
    }
}

/** 2u divider aligned under the row text (indented past the icon on hub rows). */
@Composable
internal fun SettingsDivider(withIcon: Boolean = false, startInsetU: Float? = null) {
    val u = designUnit()
    val startU = startInsetU ?: if (withIcon) SETTINGS_DIVIDER_ICON_START_U else SETTINGS_ROW_INSET_U
    Box(
        Modifier
            .padding(start = u * startU, end = u * SETTINGS_ROW_INSET_U)
            .fillMaxWidth()
            .height(u * 2f)
            .background(Color.White.copy(alpha = 0.12f)),
    )
}

/**
 * Unified Settings row: one bold white title, an optional white icon before it, an optional value / switch / chevron / + after it.
 * It has no second line, by choice: what a row must tell (a size, a count, a date) is its trailing value.
 */
@Composable
internal fun SettingsRow(
    title: String,
    icon: ImageVector? = null,
    danger: Boolean = false,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    tripRoute: String? = null,
    /** What a touch on the row feels like. */
    haptic: Haptic = Haptic.Tap,
) {
    val u = designUnit()
    val haptics = rememberHaptics()
    val hero = LocalHero.current
    val tripKey = tripRoute?.let(::tripKeyOf)
    val rowAnchor = remember { HeroAnchor() }
    val rowInk = rememberListInk()
    val titleStyle = TextStyle(
        fontFamily = AuraFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = designSp(SETTINGS_TITLE_SIZE_U),
        lineHeight = designSp(SETTINGS_TITLE_LINE_U),
        letterSpacing = designSp(SETTINGS_TITLE_SIZE_U * -0.015f),
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = u * SETTINGS_ROW_HEIGHT_U)
            .then(if (tripKey != null) Modifier.heroAnchor(tripKey, rowAnchor) else Modifier)
            .pressScale(
                pressedScale = 0.975f,
                enabled = onClick != null,
                highlightAlpha = LIST_ROW_PRESS_ALPHA,
                highlightRadius = LIST_ROW_PRESS_RADIUS,
                highlightOutset = (-4).dp,
                highlightInsetY = 2.dp,
                lit = com.ikko.aura.ui.components.rememberLit(tripKey),
            )
            .then(
                if (onClick != null) Modifier.clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                ) {
                    haptics.perform(haptic)
                    if (tripKey == null) onClick()
                    else if (hero.begin(
                            key = tripKey,
                            uri = null,
                            cacheKey = null,
                            cover = rowAnchor,
                            radiusPx = 0f,
                            title = null,
                            sub = null,
                            drawCover = false,
                        )
                    ) onClick()
                } else Modifier,
            )
            .padding(horizontal = u * SETTINGS_ROW_INSET_U, vertical = u * 14f),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (danger) SettingsDangerColor else Color.White,
                modifier = Modifier.size(u * SETTINGS_HUB_ICON_SIZE_U),
            )
            Spacer(Modifier.width(u * SETTINGS_HUB_ICON_GAP_U))
        }
        Text(
            text = title,
            color = if (danger) SettingsDangerColor else rowInk.title,
            style = titleStyle,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (trailing != null) {
            Spacer(Modifier.width(u * 20f))
            trailing()
        }
    }
}

@Composable
internal fun SettingsSwitchRow(
    title: String,
    icon: ImageVector? = null,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) = SettingsRow(
    title = title,
    icon = icon,
    onClick = { onCheckedChange(!checked) },
    haptic = if (checked) Haptic.ToggleOff else Haptic.ToggleOn,
    trailing = { IosSwitch(checked, onCheckedChange) },
)

@Composable
internal fun TrailingValue(text: String, color: Color = Color.White.copy(alpha = 0.56f)) {
    Text(
        text = text,
        color = color,
        style = TextStyle(
            fontFamily = AuraFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = designSp(SETTINGS_VALUE_SIZE_U),
            lineHeight = designSp(42f),
            fontFeatureSettings = TABULAR_NUMBERS,
        ),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

/**
 * Compact translucent pill selector anchored to the app's existing [DesignMenu] / WispMenu popup.
 * Uses a concentric corner radius inside the translucent card.
 */
@Composable
internal fun SettingsMenuPillRow(
    title: String,
    selectedLabel: String,
    options: List<SettingsMenuOption>,
    preferAbove: Boolean = false,
) {
    val u = designUnit()
    val menuState: GlassMenuState = rememberGlassMenuState()
    val haptics = rememberHaptics()
    val pillShape = remember(u) { RoundedCornerShape(u * SETTINGS_PILL_RADIUS_U) }

    SettingsRow(
        title = title,
        onClick = null,
        trailing = {
            Row(
                modifier = Modifier
                    .heightIn(min = u * SETTINGS_PILL_HEIGHT_U)
                    .glassMenuAnchor(menuState)
                    .pressScale(pressedScale = 0.94f, immediate = true)
                    .clip(pillShape)
                    .background(Color.White.copy(alpha = 0.14f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) { haptics.perform(Haptic.Tap); menuState.open() }
                    .padding(start = u * 26f, end = u * 20f, top = u * 10f, bottom = u * 10f),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = selectedLabel,
                    color = Color.White,
                    style = TextStyle(
                        fontFamily = AuraFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = designSp(SETTINGS_VALUE_SIZE_U),
                        lineHeight = designSp(42f),
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.width(u * 10f))
                Icon(
                    imageVector = CupertinoIcons.ChevronUpDown,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(u * 36f),
                )
            }
        },
    )

    DesignMenu(state = menuState, shade = 0f, preferAbove = preferAbove) {
        options.forEach { option ->
            DesignMenuRow(
                label = option.label,
                selected = option.selected,
                onClick = {
                    haptics.perform(Haptic.Segment)
                    option.onSelect()
                    menuState.close()
                },
            )
        }
    }
}

@Composable
internal fun ChevronTrailing(value: String? = null) {
    val u = designUnit()
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (!value.isNullOrBlank()) {
            TrailingValue(value)
            Spacer(Modifier.width(u * 12f))
        }
        Icon(CupertinoIcons.ChevronRight, null, tint = Color.White.copy(alpha = 0.44f), modifier = Modifier.size(u * 38f))
    }
}

@Composable
internal fun PlusTrailing() {
    val u = designUnit()
    Icon(CupertinoIcons.Add, null, tint = Color.White.copy(alpha = 0.80f), modifier = Modifier.size(u * 50f))
}

/** The switch of the settings, in the page's colour. */
@Composable
internal fun IosSwitch(checked: Boolean, onCheckedChange: (Boolean) -> Unit) =
    com.ikko.aura.ui.components.LiquidToggle(
        checked = checked,
        onCheckedChange = onCheckedChange,
        accent = settingsAccent(),
        widthU = SETTINGS_TOGGLE_W_U,
        heightU = SETTINGS_TOGGLE_H_U,
    )

// ---------------------------------------------------------------------------------------------------------------------
// Unified Aura Ink Glass Popups, Inputs & Pill Buttons (replaces all raw Material 3 AlertDialogs & OutlinedTextFields)

/**
 * The window that asks something. It is iOS 27's alert (see [Alert]; what holds lines is a [com.ikko.aura.ui.components.GlassSheet]): it settles onto the page
 * from a little larger than itself, and goes the way it came. A button in it closes it, then does what it says.
 */
@Composable
internal fun SettingsGlassDialog(
    title: String,
    subtitle: String? = null,
    onDismiss: () -> Unit,
    actions: (@Composable RowScope.() -> Unit)? = null,
    content: (@Composable ColumnScope.() -> Unit)? = null,
) {
    val u = designUnit()
    val shape = com.ikko.aura.ui.components.alertShape()
    val still = com.ikko.aura.ui.components.rememberPageStill()
    val motion = com.ikko.aura.ui.components.rememberWindowMotion(still, from = 1.12f)
    fun animateDismiss() = motion.close(onDismiss)

    Dialog(
        onDismissRequest = ::animateDismiss,
        // The whole screen is darkened, under the clock too.
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawBehind { drawRect(Color.Black, alpha = Alert.DIM * motion.shown) }
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = ::animateDismiss,
                )
                .padding(horizontal = u * 44f, vertical = u * 40f),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .width(u * Alert.WIDTH_U)
                    .graphicsLayer {
                        alpha = motion.shown
                        scaleX = motion.scale
                        scaleY = motion.scale
                    }
                    .windowEdge(shape)
                    .clip(shape)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {},
                    ),
            ) {
                AlertFace(still)
                CompositionLocalProvider(LocalInAlert provides true, LocalWindowClose provides motion::close) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(start = u * Alert.INSET_U, end = u * Alert.INSET_U, top = u * 56f, bottom = u * Alert.INSET_U),
                        verticalArrangement = Arrangement.spacedBy(u * 42f),
                    ) {
                        Column(Modifier.padding(horizontal = u * Alert.WORDS_U), verticalArrangement = Arrangement.spacedBy(u * 8f)) {
                            Text(
                                text = title,
                                color = Color.White,
                                style = TextStyle(
                                    fontFamily = AuraFontFamily,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = designSp(42f),
                                    lineHeight = designSp(58f),
                                ),
                            )
                            if (!subtitle.isNullOrBlank()) {
                                Text(
                                    text = subtitle,
                                    color = Color.White.copy(alpha = 0.70f),
                                    style = TextStyle(
                                        fontFamily = AuraFontFamily,
                                        fontWeight = FontWeight.Medium,
                                        fontSize = designSp(36f),
                                        lineHeight = designSp(48f),
                                    ),
                                )
                            }
                        }
                        if (content != null) {
                            Column(
                                // What is long scrolls: the buttons under it stay on the screen.
                                modifier = Modifier.weight(1f, fill = false)
                                    .verticalScroll(rememberScrollState(), flingBehavior = com.ikko.aura.ui.components.rememberGlideFling()),
                                verticalArrangement = Arrangement.spacedBy(u * Alert.GAP_U),
                                content = content,
                            )
                        }
                        if (actions != null) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(u * Alert.GAP_U),
                                verticalAlignment = Alignment.CenterVertically,
                                content = actions,
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Unified confirmation dialog replacing all Material AlertDialogs in Settings. */
@Composable
internal fun SettingsConfirmDialog(
    title: String,
    message: String,
    confirmLabel: String,
    danger: Boolean = true,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    SettingsGlassDialog(
        title = title,
        subtitle = message,
        onDismiss = onDismiss,
        actions = {
            SettingsPillButton(
                label = com.ikko.aura.i18n.t("Annuler", "Cancel"),
                onClick = onDismiss,
                modifier = Modifier.weight(1f),
            )
            SettingsPillButton(
                label = confirmLabel,
                primary = !danger,
                danger = danger,
                onClick = { onDismiss(); onConfirm() },
                modifier = Modifier.weight(1f),
            )
        },
    )
}

/** A button that says its name: in an alert, iOS's capsule; on a page, the one of the windows of lines (see [com.ikko.aura.ui.components.SheetPill]). */
@Composable
internal fun SettingsPillButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    primary: Boolean = false,
    danger: Boolean = false,
    enabled: Boolean = true,
    icon: ImageVector? = null,
) {
    val u = designUnit()
    val haptics = rememberHaptics()
    // iOS's capsule of glass; what deletes says so in red words, as iOS does, not with a red button.
    val alert = LocalInAlert.current
    val close = LocalWindowClose.current.takeIf { alert }
    val tint = windowTint()
    val fill = if (primary && enabled) tint.yes else if (enabled) Sheet.Fill else Sheet.Card
    val textColor = when {
        !enabled -> Color.White.copy(alpha = 0.36f)
        danger -> Alert.Red
        primary -> tint.onYes
        else -> Color.White
    }

    Row(
        modifier = modifier
            .height(u * (if (alert) Alert.BUTTON_U else Sheet.BUTTON_U))
            .pressScale(pressedScale = 0.95f, enabled = enabled, immediate = true)
            .windowButton(fill)
            .clickable(
                enabled = enabled,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {
                    haptics.perform(if (primary || danger) Haptic.Confirm else Haptic.Tap)
                    if (close != null) close(onClick) else onClick()
                },
            )
            .padding(horizontal = u * (if (alert) 18f else 28f)),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, null, tint = textColor, modifier = Modifier.size(u * 36f))
            Spacer(Modifier.width(u * 12f))
        }
        Text(
            text = label,
            color = textColor,
            style = TextStyle(
                fontFamily = AuraFontFamily,
                fontWeight = if (alert) FontWeight.SemiBold else FontWeight.Bold,
                // A long label is written smaller rather than cut.
                fontSize = designSp(if (!alert) 33f else if (label.length > 22) 34f else 39f),
                lineHeight = designSp(if (alert) 54f else 40f),
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

// ---------------------------------------------------------------------------------------------------------------------
// Sliders

@Composable
internal fun SmoothSkipDuration(seconds: Int, onChange: (Int) -> Unit) {
    val u = designUnit()
    var shown by remember(seconds) { mutableFloatStateOf(seconds.toFloat()) }
    Column(Modifier.fillMaxWidth().padding(horizontal = u * SETTINGS_ROW_INSET_U, vertical = u * 22f)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = com.ikko.aura.i18n.t("Durée du fondu", "Crossfade duration"),
                color = Color.White,
                modifier = Modifier.weight(1f),
                style = TextStyle(
                    fontFamily = AuraFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = designSp(SETTINGS_TITLE_SIZE_U),
                    lineHeight = designSp(SETTINGS_TITLE_LINE_U),
                    letterSpacing = designSp(SETTINGS_TITLE_SIZE_U * -0.015f),
                ),
            )
            TrailingValue(if (com.ikko.aura.i18n.LocalIsEnglish.current) "${shown.toInt()}s" else "${shown.toInt()} s")
        }
        SettingsSlider(
            value = shown,
            onValueChange = { shown = it },
            onValueChangeFinished = { onChange(shown.toInt()) },
            valueRange = MIN_SMOOTH_SKIP_SECONDS.toFloat()..MAX_SMOOTH_SKIP_SECONDS.toFloat(),
            steps = MAX_SMOOTH_SKIP_SECONDS - MIN_SMOOTH_SKIP_SECONDS - 1,
        )
    }
}

/** The slider of the settings, in the page's colour (see [com.ikko.aura.ui.components.LiquidSlider]). */
@Composable
internal fun SettingsSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float>,
    steps: Int,
    onValueChangeFinished: (() -> Unit)? = null,
) = com.ikko.aura.ui.components.LiquidSlider(
    value = value,
    onValueChange = onValueChange,
    valueRange = valueRange,
    filled = lerp(settingsAccent(), Color.White, 0.25f),
    steps = steps,
    onValueChangeFinished = onValueChangeFinished,
)
