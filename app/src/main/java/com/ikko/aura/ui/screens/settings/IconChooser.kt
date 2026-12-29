package com.ikko.aura.ui.screens.settings

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import com.ikko.aura.i18n.t
import com.ikko.aura.ui.components.designSp
import com.ikko.aura.ui.components.designUnit
import com.ikko.aura.ui.components.pressScale
import com.ikko.aura.ui.icons.AppIcon
import com.ikko.aura.ui.icons.IconSwitcher
import com.ikko.aura.ui.theme.AuraFontFamily

/** App icon picker: round previews four by four with tactile press depth and animated selection ring. */
@Composable
internal fun IconChooser() {
    val haptics = com.ikko.aura.ui.components.rememberHaptics()
    val context = LocalContext.current
    val u = designUnit()
    val accent = settingsAccent()
    val selectedRing = remember(accent) { lerp(accent, Color.White, 0.35f) }
    var selected by remember { mutableStateOf(IconSwitcher.current(context)) }
    val label = TextStyle(fontFamily = AuraFontFamily, fontWeight = FontWeight.Bold, fontSize = designSp(26f), lineHeight = designSp(32f))

    Column(Modifier.fillMaxWidth().padding(horizontal = u * 28f, vertical = u * 26f), verticalArrangement = Arrangement.spacedBy(u * 26f)) {
        AppIcon.entries.chunked(4).forEach { rowIcons ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(u * 20f)) {
                rowIcons.forEach { icon ->
                    val on = icon == selected
                    val ringColor by animateColorAsState(
                        targetValue = if (on) selectedRing else Color.White.copy(alpha = 0.16f),
                        animationSpec = tween(180),
                        label = "icon-ring",
                    )
                    Column(
                        Modifier
                            .weight(1f)
                            .pressScale(pressedScale = 0.93f)
                            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                                if (icon != selected) {
                                    haptics.perform(com.ikko.aura.ui.components.Haptic.Confirm)
                                    selected = icon
                                    IconSwitcher.apply(context, icon)
                                }
                            },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(u * 10f),
                    ) {
                        val iconName = iconLabel(icon)
                        Image(
                            painter = painterResource(icon.preview),
                            contentDescription = iconName,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(1f)
                                .clip(CircleShape)
                                .border(if (on) u * 5f else u * 1.5f, ringColor, CircleShape),
                        )
                        Text(
                            text = iconName,
                            color = Color.White.copy(alpha = if (on) 0.96f else 0.62f),
                            style = label,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                repeat(4 - rowIcons.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun iconLabel(icon: AppIcon): String = when (icon) {
    AppIcon.AmethysteFlat -> t("Améthyste Flat", "Amethyst Flat")
    AppIcon.IndigoFlat -> "Indigo Flat"
    AppIcon.BleuNuitFlat -> t("Bleu nuit Flat", "Midnight Flat")
    AppIcon.SarcelleFlat -> t("Sarcelle Flat", "Teal Flat")
    AppIcon.EmeraudeFlat -> t("Émeraude Flat", "Emerald Flat")
    AppIcon.AmbreFlat -> t("Ambre Flat", "Amber Flat")
    AppIcon.BordeauxFlat -> t("Bordeaux Flat", "Burgundy Flat")
    AppIcon.PruneFlat -> t("Prune Flat", "Plum Flat")
    AppIcon.GraphiteFlat -> "Graphite Flat"
    AppIcon.Amethyste3D -> t("Améthyste 3D", "Amethyst 3D")
    AppIcon.Indigo3D -> "Indigo 3D"
    AppIcon.BleuNuit3D -> t("Bleu nuit 3D", "Midnight 3D")
    AppIcon.Sarcelle3D -> t("Sarcelle 3D", "Teal 3D")
    AppIcon.Emeraude3D -> t("Émeraude 3D", "Emerald 3D")
    AppIcon.Ambre3D -> t("Ambre 3D", "Amber 3D")
    AppIcon.Bordeaux3D -> t("Bordeaux 3D", "Burgundy 3D")
    AppIcon.Prune3D -> t("Prune 3D", "Plum 3D")
    AppIcon.Graphite3D -> "Graphite 3D"
}
