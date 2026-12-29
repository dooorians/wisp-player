package com.ikko.aura.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ikko.aura.i18n.t
import com.ikko.aura.reco.Refusal
import com.ikko.aura.reco.TrackCredits
import com.ikko.aura.viewmodel.PlayerViewModel

/**
 * « Je n'aime pas » vient d'écarter quelque chose : ce qui est parti, « Annuler », et le choix à part de ne plus rien proposer de l'artiste.
 * Posé à la racine : le même message, où que l'on soit quand on l'a demandé. Il s'en va seul.
 */
@Composable
fun BoxScope.RefusalNoticeHost(playerViewModel: PlayerViewModel, atTop: Boolean, foot: Dp) {
    val flow = remember(playerViewModel) { playerViewModel.refusal }
    val refusal by flow.collectAsStateWithLifecycle(null)
    val u = designUnit()
    GlassNotice(
        refusal,
        remember(u) { RoundedCornerShape(u * 79f) },
        (if (atTop) Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 8.dp) else Modifier.align(Alignment.BottomCenter).padding(bottom = foot))
            .width(u * Sheet.WIDTH_U),
        atTop,
        // Le menu où on l'a demandé se referme d'abord : il se verrait dans le verre.
        wait = 230L,
    ) { shown ->
        RefusalNotice(
            shown,
            // Un second appui pendant qu'il s'efface ne fait rien de plus.
            onTakeBack = { if (refusal?.id == shown.id) playerViewModel.takeBackRefusal(shown) },
            onBlock = { if (refusal?.id == shown.id) playerViewModel.blockRefusedArtist(shown) },
        )
    }
}

@Composable
private fun RefusalNotice(refusal: Refusal, onTakeBack: () -> Unit, onBlock: () -> Unit) {
    val u = designUnit()
    // Une bannière d'une ligne, comme celles d'iOS.
    Row(
        Modifier.fillMaxWidth().padding(start = u * 50f, end = u * 30f, top = u * 30f, bottom = u * 30f),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(u * 18f),
    ) {
        Column(Modifier.weight(1f)) {
            Text(refusal.title, style = sheetStyle(35f, 44f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                if (refusal.kind == Refusal.Kind.ARTIST) TrackCredits.shownArtist(refusal.name) else TrackCredits.cleanTitle(refusal.name),
                style = sheetStyle(30f, 40f, Color.White.copy(alpha = 0.62f)), maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        if (refusal.blockLabel != null) SheetPill(t("Bloquer l'artiste", "Block Artist"), onBlock, sizeU = 32f)
        SheetPill(t("Annuler", "Undo"), onTakeBack, sizeU = 32f)
    }
}
