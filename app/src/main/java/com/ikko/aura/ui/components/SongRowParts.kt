package com.ikko.aura.ui.components

import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.layout.LastBaseline
import androidx.compose.ui.layout.layout
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ikko.aura.data.model.Track
import com.ikko.aura.i18n.t
import com.ikko.aura.source.ytm.DownloadEntry
import com.ikko.aura.source.ytm.DownloadState
import com.ikko.aura.source.ytm.DownloadsNotRead
import com.ikko.aura.source.ytm.YtmLibrary
import com.ikko.aura.ui.theme.AuraFontFamily
import com.ikko.aura.ui.theme.CupertinoIcons
import com.ikko.aura.ui.theme.TABULAR_NUMBERS
import kotlin.math.roundToInt

/*
 * Ce que toutes les lignes de titres ont en commun, en unités du design (voir designUnit) : le numéro ou l'onde au début, la durée puis l'état du
 * téléchargement à la fin. Chaque liste garde sa hauteur, sa pochette et ses textes ; ces pièces-là sont les mêmes partout.
 */

/** Le diamètre du rond du téléchargement, quel que soit son état. */
private const val MARK = 30f
private const val MARK_GAP = 20f
private const val MARK_TOUCH = 88f

/** Le rond occupe 22/24 du dessin de la coche, 19/24 de celui de la flèche : chacun est agrandi pour que son rond mesure [MARK]. */
private const val CHECK_ICON = MARK * 24f / 22f
private const val ARROW_ICON = MARK * 24f / 19f

private val NumberInk = Color.White.copy(alpha = 0.50f)
private val EndInk = Color.White.copy(alpha = 0.55f)

/** Les téléchargements de toute l'app, lus par chaque ligne pour son seul titre. */
val LocalDownloads = staticCompositionLocalOf<State<Map<String, DownloadEntry>>> { mutableStateOf(DownloadsNotRead) }

/** L'état du téléchargement d'une ligne : sur l'appareil, pas téléchargé, dans la file, en cours. */
enum class SongMark { Here, Away, Waiting, Running }

internal fun songMarkOf(id: String, downloads: Map<String, DownloadEntry>): SongMark? = when {
    // Un fichier de l'appareil n'a rien à télécharger ; et tant que la base n'est pas lue, rien n'est dit.
    !YtmLibrary.isStreamedId(id) || downloads === DownloadsNotRead -> null
    else -> downloads[id].let { entry ->
        when {
            entry?.state == DownloadState.DOWNLOADING -> SongMark.Running
            entry?.state == DownloadState.QUEUED -> SongMark.Waiting
            entry?.onDevice == true -> SongMark.Here
            else -> SongMark.Away
        }
    }
}

/** Si une liste montre des téléchargements, toutes ses lignes en gardent la place, pour que les durées restent alignées. */
fun hasSongMarks(tracks: List<Track>): Boolean = tracks.any(YtmLibrary::isStreamed)

/** « 3:07 » ; null quand la durée n'est pas connue. */
fun songLength(ms: Long): String? = if (ms <= 0) null else (ms / 1000).let { "${it / 60}:${(it % 60).toString().padStart(2, '0')}" }

/** Le numéro de piste, ou l'onde du titre en cours : c'est la ligne qui les place (voir [NumberRow]), sur le même axe. */
@Composable
fun SongNumber(number: Int, isCurrent: Boolean, isPlaying: Boolean, tint: Color) {
    val u = designUnit()
    if (isCurrent) LiveAudioWaveform(
        color = tint, isPlaying = isPlaying,
        width = u * NumberRowSize.WAVE_WIDTH, height = u * NumberRowSize.WAVE_HEIGHT, barWidth = u * NumberRowSize.WAVE_BAR,
    )
    else Text(number.toString(), style = rowFigureText(TextScale.NAME), color = NumberInk, maxLines = 1, softWrap = false)
}

@Composable
private fun boldFigures(size: Float, line: Float): TextStyle {
    val fontSize = designSp(size)
    val lineHeight = designSp(line)
    return remember(fontSize, lineHeight) {
        TextStyle(
            fontFamily = AuraFontFamily, fontWeight = FontWeight.Bold, fontFeatureSettings = TABULAR_NUMBERS,
            fontSize = fontSize, lineHeight = lineHeight,
        )
    }
}

/** Le badge d'un titre sans perte : la hauteur de l'étoile et du rond du téléchargement, pour que rien sur la ligne ne pèse plus que le titre. */
private const val HI_RES_HEIGHT = 30f

/** La hauteur des minuscules de la police, pour une taille de 1 (536 sur 1000 dans le fichier). */
private const val LOWERCASE = 0.536f

/** « Hi-Res », après un titre de [titleSize] : teinté de [accent], la couleur du titre en cours, et centré sur la hauteur de ses minuscules. */
@Composable
fun RowScope.HiResMark(accent: Color, titleSize: Float = 40f) {
    val u = designUnit()
    val lowercasePx = with(LocalDensity.current) { designSp(titleSize).toPx() } * LOWERCASE
    Box(
        // La ligne de base du titre passe sous le milieu du badge, de la moitié d'une minuscule. Donnée comme celle du badge lui-même :
        // celle de ses petites lettres, plus haute, passait pour celle de toute la ligne, et le titre était posé trop bas.
        Modifier.alignByBaseline()
            .layout { measurable, constraints ->
                val p = measurable.measure(constraints)
                val base = ((p.height + lowercasePx) / 2f).roundToInt()
                layout(p.width, p.height, mapOf(FirstBaseline to base, LastBaseline to base)) { p.place(0, 0) }
            }
            .height(u * HI_RES_HEIGHT).background(accent.copy(alpha = 0.17f), RoundedCornerShape(u * 9f)).padding(horizontal = u * 9f),
        contentAlignment = Alignment.Center,
    ) {
        Text(com.ikko.aura.source.hifi.FlacFinds.HI_RES, style = boldFigures(19f, 24f), color = accent, maxLines = 1, softWrap = false)
    }
}

/** La durée d'une ligne, ou le chiffre qui en tient lieu (« 12 titres », « 34× · 2 h »). */
@Composable
fun SongLength(text: String) {
    Text(text, style = boldFigures(28f, 34f), color = EndInk, maxLines = 1, softWrap = false)
}

/**
 * La fin d'une ligne de titre : la durée, puis l'état du téléchargement contre la marge droite. [markSpace] : la liste montre des téléchargements,
 * la place de l'état est gardée même quand cette ligne n'en a pas. [onDownload] fait de la flèche un bouton.
 * [tinted] : la coche prend la couleur [accent]. Seulement sur la page d'un album ; dans toute autre liste elle est blanche, comme la durée.
 * [spot] : aux places de [RowEndSpot], les mêmes dans toutes les listes. La file du lecteur et les Réglages gardent les leurs.
 */
@Composable
fun SongRowEnd(
    trackId: String,
    length: String?,
    markSpace: Boolean,
    accent: @Composable () -> Color,
    onDownload: (() -> Unit)? = null,
    tinted: Boolean = false,
    spot: Boolean = false,
) {
    val downloads = LocalDownloads.current
    val mark by remember(trackId, downloads) { derivedStateOf { songMarkOf(trackId, downloads.value) } }
    SongRowEnd(mark, length, markSpace, accent, progress = { downloads.value[trackId]?.progress ?: 0f }, onDownload = onDownload, tinted = tinted, spot = spot)
}

@Composable
fun SongRowEnd(
    mark: SongMark?,
    length: String?,
    markSpace: Boolean,
    accent: @Composable () -> Color,
    progress: () -> Float = { 0f },
    onDownload: (() -> Unit)? = null,
    tinted: Boolean = false,
    spot: Boolean = false,
) {
    val marked = mark != null || markSpace
    if (length == null && !marked) return
    val u = designUnit()
    if (spot) Row(verticalAlignment = Alignment.CenterVertically) {
        if (length != null) Text(
            length, Modifier.digitsInMiddle(TextScale.SUB, u), style = rowFigureText(), color = EndInk, maxLines = 1, softWrap = false,
        )
        Spacer(Modifier.width(u * if (marked) RowEndSpot.LENGTH_RIGHT - RowEndSpot.MARK_MIDDLE - MARK / 2f else RowEndSpot.LENGTH_RIGHT))
        if (marked) {
            Box(Modifier.size(u * MARK), contentAlignment = Alignment.Center) {
                if (mark != null) SongMarkBox(mark, accent, progress, onDownload, tinted)
            }
            Spacer(Modifier.width(u * (RowEndSpot.MARK_MIDDLE - MARK / 2f)))
        }
    } else Row(verticalAlignment = Alignment.CenterVertically) {
        if (length != null) SongLength(length)
        if (length != null && marked) Spacer(Modifier.width(u * MARK_GAP))
        if (marked) Box(Modifier.size(u * MARK), contentAlignment = Alignment.Center) {
            if (mark != null) SongMarkBox(mark, accent, progress, onDownload, tinted)
        }
    }
}

@Composable
private fun SongMarkBox(mark: SongMark, accent: @Composable () -> Color, progress: () -> Float, onDownload: (() -> Unit)?, tinted: Boolean) {
    // Au repos, rien n'est animé ; un état qui change sous les yeux arrive avec un petit ressort.
    val first = remember { mark }
    if (mark == first) SongMarkFace(mark, accent, progress, onDownload, tinted)
    else androidx.compose.runtime.key(mark) {
        val pop = remember { Animatable(0.78f) }
        LaunchedEffect(Unit) { pop.animateTo(1f, spring(dampingRatio = 0.68f, stiffness = 550f)) }
        Box(Modifier.graphicsLayer { scaleX = pop.value; scaleY = pop.value }, contentAlignment = Alignment.Center) {
            SongMarkFace(mark, accent, progress, onDownload, tinted)
        }
    }
}

@Composable
private fun SongMarkFace(mark: SongMark, accent: @Composable () -> Color, progress: () -> Float, onDownload: (() -> Unit)?, tinted: Boolean) {
    val u = designUnit()
    when (mark) {
        SongMark.Here -> Icon(
            com.ikko.aura.ui.screens.library.DownloadedCircleIcon, contentDescription = t("Téléchargé", "Downloaded"),
            tint = if (tinted) fullerAccent(accent()) else EndInk, modifier = Modifier.requiredSize(u * CHECK_ICON),
        )
        SongMark.Running -> CircularProgressIndicator(
            progress = { progress().coerceIn(0.03f, 1f) },
            modifier = Modifier.requiredSize(u * MARK), strokeWidth = u * 4f, color = accent(), trackColor = Color.White.copy(alpha = 0.15f), gapSize = 0.dp,
        )
        SongMark.Waiting -> CircularProgressIndicator(
            modifier = Modifier.requiredSize(u * MARK), strokeWidth = u * 4f, color = accent(), trackColor = Color.White.copy(alpha = 0.15f), gapSize = 0.dp,
        )
        SongMark.Away -> {
            val arrow = @Composable {
                Icon(
                    CupertinoIcons.ArrowDownCircle, contentDescription = if (onDownload != null) t("Télécharger", "Download") else t("Pas téléchargé", "Not downloaded"),
                    tint = EndInk, modifier = Modifier.requiredSize(u * ARROW_ICON),
                )
            }
            // Le rond reste petit, la zone du doigt non.
            if (onDownload == null) arrow()
            else Box(
                Modifier.requiredSize(u * MARK_TOUCH).pressScale(pressedScale = 0.85f).clickable(remember { MutableInteractionSource() }, indication = null, onClick = onDownload),
                contentAlignment = Alignment.Center,
            ) { arrow() }
        }
    }
}
