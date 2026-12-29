package com.ikko.aura.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.ikko.aura.ui.theme.AuraColors
import com.ikko.aura.ui.theme.AuraShapes

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SquircleCard(
    modifier: Modifier = Modifier,
    shape: RoundedCornerShape = AuraShapes.AlbumCover,
    background: Brush = Brush.linearGradient(listOf(AuraColors.SurfaceVariantDark, AuraColors.SurfaceDark)),
    border: BorderStroke? = BorderStroke(1.dp, Color.White.copy(alpha = 0.10f)),
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    /** The trip this card opens a page by, in a window that grows out of it (see [PageWindow]), and where it is for it. */
    windowKey: String? = null,
    windowAnchor: HeroAnchor? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    val hero = LocalHero.current
    Box(
        modifier = modifier
            .then(
                if (windowKey != null && windowAnchor != null) {
                    Modifier.pressBeforeWindow(windowKey, hero).heroAnchor(windowKey, windowAnchor).windowElement(windowKey, windowAnchor, hero)
                } else Modifier.pressScale(enabled = onClick != null),
            )
            .clip(shape)
            .groundFill(background, shape)
            .then(if (border != null) Modifier.border(border, shape) else Modifier)
            .let { base ->
                when {
                    onClick == null -> base
                    // It is seen to give under the finger: a square of light over it stayed in the picture of the page it opens over.
                    windowKey != null && onLongClick == null -> base.clickable(interactionSource = null, indication = null, onClick = onClick)
                    windowKey != null -> base.combinedClickable(interactionSource = null, indication = null, onClick = onClick, onLongClick = onLongClick)
                    onLongClick == null -> base.clickable(onClick = onClick)
                    else -> base.combinedClickable(onClick = onClick, onLongClick = onLongClick)
                }
            },
        content = content,
    )
}
