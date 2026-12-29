package com.ikko.aura.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import com.ikko.aura.data.playlist.SmartKind
import com.ikko.aura.data.playlist.SmartRule
import com.ikko.aura.i18n.formatTrackCount
import com.ikko.aura.i18n.t

/** Un choix : allumé comme le bouton de validation, sinon sur le verre de la fenêtre. */
@Composable
private fun Choice(label: String, chosen: Boolean, modifier: Modifier = Modifier, resting: Color = Sheet.Fill, onClick: () -> Unit) {
    val u = designUnit()
    val haptics = rememberHaptics()
    val tint = windowTint()
    Box(
        modifier
            .height(u * 88f)
            .pressScale(pressedScale = 0.95f)
            .then(if (chosen || resting != Color.Transparent) Modifier.windowButton(if (chosen) tint.yes else resting) else Modifier)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.RadioButton,
                onClick = {
                    haptics.perform(Haptic.Tap)
                    onClick()
                },
            )
            .semantics { selected = chosen }
            .padding(horizontal = u * 32f),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, style = sheetStyle(35f, color = if (chosen) tint.onYes else Color.White.copy(alpha = 0.92f)), textAlign = TextAlign.Center, maxLines = 1)
    }
}

/** Une playlist qu'on remplit, ou une qui se remplit seule. */
@Composable
internal fun SmartOrNot(smart: Boolean, modifier: Modifier = Modifier, onChoose: (Boolean) -> Unit) {
    val u = designUnit()
    Row(modifier.height(u * Sheet.BUTTON_U).clip(CircleShape).background(Sheet.Card).padding(u * 5f)) {
        Choice(t("Classique", "Standard"), !smart, Modifier.weight(1f), resting = Color.Transparent) { onChoose(false) }
        Choice(t("Intelligente", "Smart"), smart, Modifier.weight(1f), resting = Color.Transparent) { onChoose(true) }
    }
}

/** La règle d'une playlist intelligente : ce qu'elle rassemble, sur quelle période, et combien de titres au plus. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SmartRulePicker(rule: SmartRule, onRule: (SmartRule) -> Unit, countOf: (suspend (SmartRule) -> Int)?) {
    var count by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(rule) { count = countOf?.let { runCatching { it(rule) }.getOrNull() } }

    val u = designUnit()
    val between = Arrangement.spacedBy(u * 18f)
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(u * 26f)) {
        FlowRow(horizontalArrangement = between, verticalArrangement = between) {
            SmartKind.entries.forEach { kind ->
                Choice(kind.label, rule.kind == kind) { if (rule.kind != kind) onRule(SmartRule(kind)) }
            }
        }
        val now = count?.let {
            if (it == 0) t(" Aucun pour le moment.", " None yet.")
            else t(" ${formatTrackCount(it, false)} pour le moment.", " ${formatTrackCount(it, true)} right now.")
        }.orEmpty()
        Text(
            rule.kind.about + now,
            Modifier.padding(horizontal = u * Sheet.LINE_U),
            style = sheetStyle(34f, color = Color.White.copy(alpha = 0.66f)),
            // Toujours la place de deux lignes : la fenêtre ne bouge pas quand le nombre arrive.
            minLines = 2,
        )
        if (rule.kind.periods.isNotEmpty()) {
            FlowRow(horizontalArrangement = between, verticalArrangement = between) {
                rule.kind.periods.forEach { period -> Choice(period.label, rule.period == period) { onRule(rule.copy(period = period)) } }
            }
        }
        Row(horizontalArrangement = between) {
            SmartRule.LIMITS.forEach { limit ->
                Choice(if (limit == SmartRule.NO_LIMIT) t("Tous", "All") else "$limit max", rule.limit == limit) { onRule(rule.copy(limit = limit)) }
            }
        }
    }
}
