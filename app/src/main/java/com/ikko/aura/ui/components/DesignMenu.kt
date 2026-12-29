package com.ikko.aura.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import com.ikko.aura.ui.theme.LocalCoverColors
import com.ikko.aura.ui.theme.LocalPageTheme
import com.ikko.aura.ui.wispmenu.records.GlassMenuItemRecord

/*
 * The menus of the pages: the glass menu of the repository (see ui/wispmenu and GlassMenu.kt), whose rows a page declares with [DesignMenuRow] and
 * [DesignMenuDivider] as it always did. The menu is not laid out here: it takes no room, and is drawn over the window when its [GlassMenuState] opens it.
 */

/**
 * [state] opens and closes the menu and says where its button is. Its width is the same everywhere (see MenuMetrics); the glass is the repository's (its tint, its blur and
 * its refraction), so the old [shade] and the page's colour no longer colour it. [alignStart] opens it from the button's left edge instead of its right.
 */
@Composable
fun DesignMenu(
    state: GlassMenuState,
    @Suppress("UNUSED_PARAMETER") shade: Float,
    @Suppress("UNUSED_PARAMETER") modifier: Modifier = Modifier,
    @Suppress("UNUSED_PARAMETER") closeIcon: ImageVector = NoCloseIcon,
    @Suppress("UNUSED_PARAMETER") closeTint: Color = Color.White,
    alignStart: Boolean = false,
    preferAbove: Boolean = false,
    content: @Composable () -> Unit,
) {
    // Its rows are only written down: on a page being made to open, with the last of its buttons.
    if ((LocalBarPart.current?.value ?: BAR_WHOLE) < BAR_WHOLE) return
    WispMenuRows(state, alignStart, preferAbove, content)
}

/**
 * A row of a [DesignMenu]: an icon (or the room for one), the label, and at its end [subtitle], muted, on the same line. [selected]: a check at
 * the end of the line. [chevron]: the row opens another screen, or a page of the menu. [stacked]: [subtitle] goes under the label.
 */
@Composable
fun DesignMenuRow(
    label: String,
    onClick: () -> Unit,
    icon: ImageVector? = null,
    iconName: String? = null,
    subtitle: String? = null,
    danger: Boolean = false,
    selected: Boolean? = null,
    chevron: Boolean = false,
    stacked: Boolean = false,
    @Suppress("UNUSED_PARAMETER") accent: Color = Color.White,
    /** The menu stays open when the row is chosen: for a row that changes the menu's own rows (a second page). */
    keepOpen: Boolean = false,
) {
    val shape = rememberRowShape(icon)
    MenuRowMarker(
        remember(label, onClick, shape, iconName, subtitle, danger, selected, chevron, stacked, keepOpen) {
            GlassMenuItemRecord(
                id = label,
                title = label,
                subtitle = subtitle,
                stacked = stacked,
                icon = iconName,
                iconShape = shape,
                checked = selected,
                chevron = chevron,
                destructive = danger,
                keepOpen = keepOpen,
                onSelect = onClick,
            )
        },
    )
}

/** A quick action at the top of a [DesignMenu]: its icon above, its word under it. */
@Composable
fun menuTile(
    label: String,
    icon: ImageVector,
    selected: Boolean = false,
    onSelect: () -> Unit,
): com.ikko.aura.ui.wispmenu.records.GlassMenuTileRecord = com.ikko.aura.ui.wispmenu.records.GlassMenuTileRecord(
    id = label, label = label, iconShape = rememberRowShape(icon), selected = selected, onSelect = onSelect,
)

/** Horizontal strip of equal-width visual tiles (e.g. Liste / Grille 2×2 / Grille 3×3) at the top of a [DesignMenu]. */
@Composable
fun DesignMenuTiles(
    tiles: List<com.ikko.aura.ui.wispmenu.records.GlassMenuTileRecord>,
) {
    MenuRowMarker(
        remember(tiles) {
            GlassMenuItemRecord(id = "tiles:${tiles.joinToString(",") { it.id }}", tiles = tiles)
        },
    )
}

/** The thin line between groups of rows. */
@Composable
fun DesignMenuDivider() {
    MenuRowMarker(SEPARATOR)
}

/** The old menu's close glyph, no longer drawn: one empty vector for all calls, instead of one built at each. */
private val NoCloseIcon = ImageVector.Builder(
    defaultWidth = androidx.compose.ui.unit.Dp(24f), defaultHeight = androidx.compose.ui.unit.Dp(24f), viewportWidth = 24f, viewportHeight = 24f,
).build()

private val SEPARATOR = GlassMenuItemRecord(id = "separator", separator = true)
