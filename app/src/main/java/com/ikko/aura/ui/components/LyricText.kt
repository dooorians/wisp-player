package com.ikko.aura.ui.components

import androidx.lifecycle.repeatOnLifecycle
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableLongState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ikko.aura.data.lyrics.LyricLine
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberUpdatedState
import android.graphics.Bitmap
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.platform.LocalDensity
import kotlin.math.ceil
import kotlin.math.floor
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import com.ikko.aura.data.lyrics.SWELL_TAIL_MS
import com.ikko.aura.data.lyrics.SungWord
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The same clock, read off the player on every frame instead of extrapolated from a published value.
 *
 * [livePosition] is the player's own position. Anchored on a value published twice a second, the clock was up to half
 * a second wrong after a seek, a pause or a track change, and the lines (which change on it) came late by as much. Read
 * straight, it is as right as the player is, always: nothing to re-anchor, nothing to drift.
 *
 * [leadMs] is how far ahead of the audio the clock runs while playing. A frame drawn now reaches the eye one or two
 * frames and a display's latency later, and the voice is already there: the lead puts the light where the sound is
 * when it is seen. Not applied while paused, where the page must show exactly the place the music stopped at.
 *
 * Idle when [active] is false; paused, it looks only a few times a second (enough to follow a seek).
 */
@Composable
fun rememberLiveLyricClock(
    livePosition: () -> Long,
    isPlaying: Boolean,
    active: Boolean = true,
    leadMs: Long = LYRIC_LEAD_MS,
): MutableLongState {
    val clock = remember { mutableLongStateOf(livePosition() + leadMs) }
    val read = androidx.compose.runtime.rememberUpdatedState(livePosition)
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(isPlaying, active, lifecycle) {
        clock.longValue = read.value() + leadMs
        if (!active) return@LaunchedEffect
        if (isPlaying) {
            // The player's position can step back a few tens of ms between two frames (its estimate is re-read against the audio clock): the
            // sweep then drew back and came forward again. While playing the clock holds where it was for such a step, and follows a real seek.
            var last = clock.longValue
            while (true) withFrameMillis {
                val now = read.value() + leadMs
                last = if (now < last && last - now < BACKSTEP_HOLD_MS) last else now
                clock.longValue = last
            }
        } else {
            // Only while the app is in front: in the background nobody sees the page, and the loop woke the process eight times a second for
            // the whole pause. Back in front it reads the position at once, before its first wait.
            lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.STARTED) {
                while (true) {
                    clock.longValue = read.value() + leadMs
                    kotlinx.coroutines.delay(PAUSED_POLL_MS)
                }
            }
        }
    }
    return clock
}

/** The index of the line being sung at [positionMs] (-1 before the first), for lines in time order. */
fun List<LyricLine>.indexAt(positionMs: Long): Int {
    var low = 0
    var high = size - 1
    var found = -1
    while (low <= high) {
        val mid = (low + high) ushr 1
        if (this[mid].timeMs <= positionMs) { found = mid; low = mid + 1 } else high = mid - 1
    }
    return found
}

internal const val LYRIC_LEAD_MS = 130L

/** A step back of the position shorter than this, while playing, is jitter and not a seek. */
internal const val BACKSTEP_HOLD_MS = 250L
private const val PAUSED_POLL_MS = 120L

/** The words of a line, and the layout they were cut from: the only one their rows are those of. */
private class LyricPieces(val on: TextLayoutResult, val all: List<LyricPiece>)

/** One word of a line as it is drawn: by itself, so that it can grow without the ones beside it. A word cut by the end of a row is several. */
private class LyricPiece(
    val word: SungWord,
    val layout: TextLayoutResult,
    val row: Int,
    val at: Offset,
    val baseline: Float,
    /** Null for a run of letters that does not swell. */
    val stamp: LyricStamp?,
)

/**
 * A word's letters and the glow around them, as pictures of their shapes alone (the colour is given as they are drawn). Text drawn a hair larger on every
 * frame has all its letters made again at each of these sizes, which cost three times the rest of the page; a picture is only stretched.
 */
private class LyricStamp(val letters: Bitmap, val lettersAt: Offset, val glow: Bitmap, val glowAt: RectF)

/**
 * One lyric line filling as it is sung, the way Apple Music does it: the light crosses each row at the voice's own pace behind a wide soft edge, and every
 * word grows a little and glows as it is sung, then settles.
 *
 * The text is drawn once, in a colour that goes from [color] to the unsung one across the edge. The edge enters a row at its first letter and has left it by
 * the last: a row starts wholly unlit and ends wholly lit, with nothing to switch at either end.
 *
 * [positionProvider] and [unsungAlpha] are read as the line is drawn: a frame of singing costs a redraw of this text and nothing else, and none at all before
 * the first word and once the last has settled.
 */
@Composable
fun SungLyricLine(
    line: LyricLine,
    positionProvider: () -> Long,
    style: TextStyle,
    color: Color,
    /** How strongly the words still to come are drawn, against [color]. */
    unsungAlpha: () -> Float,
    textAlign: TextAlign,
    modifier: Modifier = Modifier,
) {
    if (!line.isWordSynced) {
        Text(text = line.text, style = style, color = color, textAlign = textAlign, modifier = modifier.fillMaxWidth())
        return
    }
    var layout by remember(line, style) { mutableStateOf<TextLayoutResult?>(null) }
    val measurer = rememberTextMeasurer(cacheSize = 0)
    val density = LocalDensity.current
    // Off the main thread: the line is taken up as the page sets off for it, the one frame that must not be late. Until then it is drawn as a whole.
    val pieces by produceState<LyricPieces?>(null, layout) {
        value = null
        val whole = layout ?: return@produceState
        value = withContext(Dispatchers.Default) { LyricPieces(whole, line.piecesOn(whole, measurer, style, with(density) { GLOW_RADIUS.toPx() })) }
    }
    val timed = remember(line) { line.words.map { it.text.length }.let { sizes -> line.wordStarts.mapIndexed { i, at -> at until at + sizes[i] } } }
    val firstMs = line.words.first().startMs
    val lastMs = line.words.maxOf { it.endMs } + SWELL_TAIL_MS
    val clock by rememberUpdatedState(positionProvider)
    // Before the first word and after the last there is nothing to follow: the clock is then not read by the drawing.
    val moving by remember(line) { derivedStateOf { clock().let { if (it < firstMs) -1 else if (it > lastMs) 1 else 0 } } }

    Text(
        text = line.text,
        style = style,
        textAlign = textAlign,
        onTextLayout = { layout = it },
        modifier = modifier
            .fillMaxWidth()
            // Its own layer, so each frame of the singing re-records this text alone. Not clipped: the glow spills past the text's bounds.
            .graphicsLayer()
            .drawWithCache {
                val edgePx = LIGHT_EDGE.toPx()
                val paint = Paint(Paint.FILTER_BITMAP_FLAG)
                onDrawWithContent {
                    val whole = layout ?: return@onDrawWithContent
                    val pos = when (moving) {
                        -1 -> firstMs
                        1 -> lastMs
                        else -> clock()
                    }
                    val revealed = line.revealedChars(pos)
                    val unsung = color.copy(alpha = color.alpha * unsungAlpha())
                    // The text is laid out anew a frame before its words are: those of the line before would be looked for on rows this one has not.
                    val parts = pieces?.takeIf { it.on === whole }?.all
                    if (parts == null) {
                        for (row in 0 until whole.lineCount) {
                            clipRect(0f, whole.getLineTop(row), size.width, whole.getLineBottom(row)) {
                                drawLit(whole, Offset.Zero, 0f, size.width, whole.lightEdge(revealed, row, timed, edgePx), edgePx, color, unsung)
                            }
                        }
                        return@onDrawWithContent
                    }
                    var row = -1
                    var edge = 0f
                    for (part in parts) {
                        if (part.row != row) {
                            row = part.row
                            edge = whole.lightEdge(revealed, row, timed, edgePx)
                        }
                        val width = part.layout.size.width.toFloat()
                        val stamp = part.stamp
                        val swell = if (stamp != null) part.word.swell(pos) else 0f
                        if (stamp == null) {
                            drawLit(part.layout, part.at, part.at.x, part.at.x + width, edge, edgePx, color, unsung)
                            continue
                        }
                        val canvas = drawContext.canvas.nativeCanvas
                        if (swell > 0f) {
                            paint.shader = null
                            paint.color = color.copy(alpha = color.alpha * GLOW_ALPHA * swell).toArgb()
                            canvas.drawBitmap(stamp.glow, null, stamp.glowAt, paint)
                        }
                        paint.shader = null
                        when {
                            edge <= part.at.x -> paint.color = unsung.toArgb()
                            edge - edgePx >= part.at.x + width -> paint.color = color.toArgb()
                            else -> {
                                paint.color = android.graphics.Color.BLACK
                                paint.shader = LinearGradient(edge - edgePx, 0f, edge, 0f, color.toArgb(), unsung.toArgb(), Shader.TileMode.CLAMP)
                            }
                        }
                        // Grown from its foot, so the word rises and its line of writing stays put.
                        val grown = 1f + SWELL_SCALE * swell
                        val saved = canvas.save()
                        canvas.scale(grown, grown, part.at.x + width / 2f, part.baseline)
                        canvas.drawBitmap(stamp.letters, stamp.lettersAt.x, stamp.lettersAt.y, paint)
                        canvas.restoreToCount(saved)
                    }
                }
            },
    )
}

/** [text] at [at], covering [left] to [right]: lit behind the light's [edge], unlit past it, and going from one to the other over the [edgePx] before it. */
private fun DrawScope.drawLit(text: TextLayoutResult, at: Offset, left: Float, right: Float, edge: Float, edgePx: Float, lit: Color, unlit: Color) {
    when {
        edge <= left -> drawText(text, color = unlit, topLeft = at)
        edge - edgePx >= right -> drawText(text, color = lit, topLeft = at)
        // The opacity is given: left out, a gradient keeps that of the last colour drawn, and the glow's is none.
        else -> drawText(
            text,
            brush = Brush.horizontalGradient(listOf(lit, unlit), startX = edge - edgePx - at.x, endX = edge - at.x),
            topLeft = at,
            alpha = 1f,
        )
    }
}

/** The line's words laid out one by one, each where the whole line has it. */
private fun LyricLine.piecesOn(whole: TextLayoutResult, measurer: TextMeasurer, style: TextStyle, glowPx: Float): List<LyricPiece> {
    val alone = style.copy(textAlign = TextAlign.Start)
    return sungWords.flatMap { word ->
        val last = whole.getLineForOffset(word.end - 1)
        (whole.getLineForOffset(word.start)..last).mapNotNull { row ->
            val from = maxOf(word.start, whole.getLineStart(row))
            val to = minOf(word.end, whole.getLineEnd(row))
            if (from >= to) return@mapNotNull null
            val layout = measurer.measure(text.substring(from, to), alone, overflow = TextOverflow.Visible, softWrap = false, maxLines = 1)
            val x = minOf(whole.getBoundingBox(from).left, whole.getBoundingBox(to - 1).left)
            val baseline = whole.getLineBaseline(row)
            LyricPiece(word, layout, row, Offset(x, baseline - layout.firstBaseline), baseline, if (text.swells(from, to)) stampOf(layout, Offset(x, baseline - layout.firstBaseline), glowPx) else null)
        }
    }
}

/** Whether the letters [from] until [to] are drawn as a [LyricStamp]: a word, and one with no picture character in it (a stamp keeps no colour). */
private fun String.swells(from: Int, to: Int): Boolean =
    to - from <= SWELL_MAX_LETTERS && (from until to).none { this[it].isSurrogate() || this[it] in '\u2600'..'\u27BF' }

/** The [LyricStamp] of [word], which stands at [at] on the line. */
private fun stampOf(word: TextLayoutResult, at: Offset, glowPx: Float): LyricStamp {
    // On whole pixels, the letters inside it standing between them as they do on the line: at rest the picture is the text itself.
    val corner = Offset(floor(at.x) - STAMP_MARGIN, floor(at.y) - STAMP_MARGIN)
    val letters = Bitmap.createBitmap(word.size.width + 2 * STAMP_MARGIN + 1, word.size.height + 2 * STAMP_MARGIN + 1, Bitmap.Config.ALPHA_8)
    word.multiParagraph.paint(
        Canvas(android.graphics.Canvas(letters).apply { translate(at.x - corner.x, at.y - corner.y) }),
        color = Color.White,
    )
    // The glow is kept smaller than it is shown, which a blur does not tell.
    val margin = glowPx * GLOW_MARGIN
    val width = ceil((word.size.width + 2 * margin) / GLOW_SHRINK).toInt()
    val height = ceil((word.size.height + 2 * margin) / GLOW_SHRINK).toInt()
    val glow = Bitmap.createBitmap(width, height, Bitmap.Config.ALPHA_8)
    word.multiParagraph.paint(
        Canvas(android.graphics.Canvas(glow).apply { scale(1f / GLOW_SHRINK, 1f / GLOW_SHRINK); translate(margin, margin) }),
        color = Color.Transparent,
        // Just short of opaque: an opaque shadow takes the opacity of its letters, and these are not drawn.
        shadow = Shadow(Color.White.copy(alpha = 0.99f), Offset.Zero, glowPx),
    )
    letters.prepareToDraw()
    glow.prepareToDraw()
    val left = at.x - margin
    val top = at.y - margin
    return LyricStamp(letters, corner, glow, RectF(left, top, left + width * GLOW_SHRINK, top + height * GLOW_SHRINK))
}

/**
 * Where the light's edge stands on [row], [chars] letters into the line: at the row's first letter as it is reached, and a whole [edgePx] past its last as it
 * ends, so that the soft edge has gone by then.
 */
private fun TextLayoutResult.lightEdge(chars: Float, row: Int, words: List<IntRange>, edgePx: Float): Float {
    val left = getLineLeft(row)
    val right = getLineRight(row)
    if (chars <= getLineStart(row)) return left
    if (chars >= getLineEnd(row, visibleEnd = true)) return right + edgePx
    val x = horizontalAtSpans(this, chars, row, words)
    return x + edgePx * ((x - left) / (right - left).coerceAtLeast(1f)).coerceIn(0f, 1f)
}

/** Where a row's text ends at [offset], held inside the row's own edges. */
private fun TextLayoutResult.xOn(offset: Int, row: Int): Float {
    val left = getLineLeft(row)
    val right = getLineRight(row)
    return when {
        offset <= getLineStart(row) -> left
        offset >= getLineEnd(row, visibleEnd = true) -> right
        else -> getHorizontalPosition(offset, usePrimaryDirection = true).coerceIn(left, right)
    }
}

/**
 * Where the lit part of a row ends, [chars] characters in. Inside a timed word the edge crosses it at a constant rate
 * — read letter by letter it sped up over an "i" and slowed over a "w" — and between words, or across a wrap, it goes
 * letter by letter.
 */
private fun horizontalAtSpans(result: TextLayoutResult, chars: Float, row: Int, spans: List<IntRange>): Float {
    val rowStart = result.getLineStart(row)
    val rowEnd = result.getLineEnd(row, visibleEnd = true)
    val word = spans.firstOrNull { chars >= it.first && chars < it.last + 1 }
    if (word != null && word.first >= rowStart && word.last + 1 <= rowEnd) {
        val from = result.xOn(word.first, row)
        val to = result.xOn(word.last + 1, row)
        return from + (to - from) * (chars - word.first) / (word.last + 1 - word.first)
    }
    val index = chars.toInt().coerceIn(rowStart, rowEnd)
    val here = result.xOn(index, row)
    val next = result.xOn((index + 1).coerceAtMost(rowEnd), row)
    return here + (next - here) * (chars - index)
}

/** How wide the light's soft edge is: about two letters. */
private val LIGHT_EDGE = 44.dp

/** The glow around a word being sung: how far it reaches, and how strong it gets. */
private val GLOW_RADIUS = 10.dp
private const val GLOW_ALPHA = 0.4f

/** The room left around a word for its glow, in radii, and how many times smaller than shown the glow is kept. */
private const val GLOW_MARGIN = 2f
private const val GLOW_SHRINK = 2

/** The room left around a word's letters, for those that reach out of their box (px). */
private const val STAMP_MARGIN = 6

/** How much a word grows as it is sung. */
private const val SWELL_SCALE = 0.026f

/** A run longer than this is not a word (a line of Japanese has no spaces): it is lit without growing. */
private const val SWELL_MAX_LETTERS = 16
