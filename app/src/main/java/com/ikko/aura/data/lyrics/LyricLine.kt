/*
 * Ported from BitChord (github.com/kushagrasinghx/BitChord), package
 * com.music.bitchord.data.lyrics. The lyric model, the word-sweep maths and the
 * parsers are theirs; the networking is rewritten on HttpURLConnection + org.json
 * because Aura carries neither okhttp nor kotlinx-serialization.
 */
package com.ikko.aura.data.lyrics

/**
 * One word of a line, with the stretch of the song it is sung over.
 *
 * Apple's TTML splits long words into syllables; those are merged back into
 * whole words on the way in, so [startMs] is the first syllable's start and
 * [endMs] the last one's end. Whole words are what the sweep needs — a
 * highlight that ran across "e" and "nough" separately reads as a stutter.
 */
@androidx.compose.runtime.Immutable
data class LyricWord(val startMs: Long, val endMs: Long, val text: String)

/**
 * One synced line. [timeMs] is when it starts; a blank [text] is an
 * instrumental stretch — LRC files mark those with a bare timestamp.
 *
 * [words] is populated only by the providers that carry word-level timing
 * (BetterLyrics, LyricsPlus, SimpMusic's rich sync). LRCLIB has none, so a
 * line from there highlights whole; see [isWordSynced].
 *
 * [sungUntilMs] is the line's own end where a line-synced provider states one,
 * which is what lets an interlude be told apart from a slowly sung line.
 *
 * [background] is the answering vocal — the "(ooh)" or the echoed half-phrase
 * a second voice sings over the lead. It is a line in its own right, with its
 * own stamp and its own words, because that is what it is: it starts partway
 * through the line it answers and routinely runs past the *next* line's stamp.
 * Run into [text] it dragged the sweep along with it, and the cursor — which
 * takes the last line whose stamp has passed — moved on before the bracket had
 * been sung, so the tail of the line was skipped. Kept apart it draws
 * underneath the lead on its own clock. Never nested: a background line's own
 * [background] is always null.
 */
@androidx.compose.runtime.Immutable
data class LyricLine(
    val timeMs: Long,
    val text: String,
    val words: List<LyricWord> = emptyList(),
    val sungUntilMs: Long? = null,
    val background: LyricLine? = null,
    /** Vocalist identifier from TTML (`ttm:agent`, e.g. `"v1"`, `"v2"`) for Apple Music-style duet alignment. */
    val agent: String? = null,
    /** Optional translated line (from TTML `x-translation` or on-demand translation). */
    val translation: String? = null,
    /** Optional romanized line (from TTML `x-roman`, e.g. Japanese/Korean songs). */
    val romanization: String? = null,
) {
    val isGap: Boolean get() = text.isEmpty()

    val isWordSynced: Boolean get() = words.isNotEmpty()

    /**
     * Whether anything actually told us when the singing stops, rather than
     * only when it starts. Word timings carry it, and so does a provider that
     * stamps the line's own end ([sungUntilMs]).
     *
     * The distance to the next line's stamp is *not* evidence of an end: that
     * distance is the line's own slot, and on a line-synced source it is
     * routinely ten seconds for a line sung over all ten of them.
     */
    val hasKnownEnd: Boolean get() = words.isNotEmpty() || sungUntilMs != null

    /**
     * When the last word finishes — or the line's own end where the provider
     * gave one, or [timeMs] when nothing did. Check [hasKnownEnd] before
     * reading a silence out of this.
     *
     * The answering vocal counts: it is still this line being sung, and it
     * regularly holds a note past the lead's last word. Measured without it, a
     * break would be found in the middle of a line that is still going.
     */
    val endMs: Long
        get() {
            val lead = words.lastOrNull()?.endMs ?: sungUntilMs ?: timeMs
            return maxOf(lead, background?.endMs ?: lead)
        }

    /**
     * How far through the line the singing has got, 0..1, as a fractional
     * index into [text]. The sweep reveals up to this character.
     *
     * Within a word it interpolates across that word's own span, so a held
     * note draws slowly and a rattled-off one snaps. Whitespace between two
     * words is credited to the gap between them: it fills as the singer moves
     * on rather than jumping ahead of the next word's first letter.
     */
    fun revealedChars(positionMs: Long): Float {
        if (words.isEmpty()) return if (positionMs >= timeMs) text.length.toFloat() else 0f
        val starts = wordStarts
        words.forEachIndexed { index, word ->
            val start = starts[index]
            val end = start + word.text.length
            if (positionMs < word.startMs) return start.toFloat()
            if (positionMs < word.endMs) {
                val span = (word.endMs - word.startMs).coerceAtLeast(1L)
                val through = (positionMs - word.startMs).toFloat() / span
                return start + through * word.text.length
            }
            // Past this word: the trailing space fills over the pause before
            // the next one, so the highlight keeps creeping instead of resting
            // on the word's last letter.
            val next = words.getOrNull(index + 1)
            if (next != null && positionMs < next.startMs) {
                val gapStart = nextWordAfter[index]
                val pause = (next.startMs - word.endMs).coerceAtLeast(1L)
                val through = (positionMs - word.endMs).toFloat() / pause
                return end + through * (gapStart - end)
            }
        }
        return text.length.toFloat()
    }

    /**
     * Where each word sits in [text]. Built by walking rather than searching, so a word repeated in the line still lines up; a word not
     * found sits where the one before ended. Worked out once per line: the sweep asked for it with two string searches per word on every
     * frame it drew.
     */
    internal val wordStarts: IntArray by lazy(LazyThreadSafetyMode.PUBLICATION) {
        val out = IntArray(words.size)
        var offset = 0
        words.forEachIndexed { i, word ->
            val start = text.indexOf(word.text, offset).takeIf { it >= 0 } ?: offset
            out[i] = start
            offset = start + word.text.length
        }
        out
    }

    /** For each word, where the next one is found from this one's end on (or this one's end): how far the gap between them fills. */
    private val nextWordAfter: IntArray by lazy(LazyThreadSafetyMode.PUBLICATION) {
        val starts = wordStarts
        IntArray(words.size) { i ->
            val end = starts[i] + words[i].text.length
            val next = words.getOrNull(i + 1) ?: return@IntArray end
            text.indexOf(next.text, end).takeIf { it >= 0 } ?: end
        }
    }

    /**
     * [text] cut at its spaces, each word with the time it is sung over: what grows and glows as one. A source that times syllables gives several
     * [words] to one of these, and one it timed nothing for (a dash) never moves.
     */
    internal val sungWords: List<SungWord> by lazy(LazyThreadSafetyMode.PUBLICATION) {
        val starts = wordStarts
        NOT_SPACE.findAll(text).map { m ->
            val start = m.range.first
            val end = m.range.last + 1
            var from = Long.MAX_VALUE
            var to = Long.MIN_VALUE
            words.forEachIndexed { i, word ->
                if (starts[i] < end && starts[i] + word.text.length > start) {
                    from = minOf(from, word.startMs)
                    to = maxOf(to, word.endMs)
                }
            }
            SungWord(start, end, from, to)
        }.toList()
    }
}

/** The letters [start] until [end] of a line, sung from [fromMs] to [toMs]. */
internal class SungWord(val start: Int, val end: Int, val fromMs: Long, val toMs: Long) {
    /**
     * How far the word has risen, 0 at rest to 1: it comes up as it is sung and lets go slowly after. One rattled off rises less than one that is held.
     * The figures are Apple Music's, measured on a recording of it.
     */
    fun swell(positionMs: Long): Float {
        if (positionMs <= fromMs || toMs < fromMs) return 0f
        val held = toMs - fromMs
        val rise = maxOf(held, SWELL_RISE_MIN_MS) + SWELL_LINGER_MS
        val since = positionMs - fromMs
        if (since >= rise + SWELL_REST_MS) return 0f
        val peak = SWELL_QUICK + (1f - SWELL_QUICK) * smooth((held - SWELL_QUICK_MS) / (SWELL_HELD_MS - SWELL_QUICK_MS).toFloat())
        return if (since < rise) peak * smooth(since / rise.toFloat()) else peak * (1f - smooth((since - rise) / SWELL_REST_MS.toFloat()))
    }

    private fun smooth(x: Float): Float = x.coerceIn(0f, 1f).let { it * it * (3f - 2f * it) }
}

private val NOT_SPACE = Regex("\\S+")

private const val SWELL_RISE_MIN_MS = 200L
private const val SWELL_LINGER_MS = 60L

/** How long a word takes to settle once sung. */
internal const val SWELL_REST_MS = 700L

/** The longest a word goes on moving after its last instant. */
internal const val SWELL_TAIL_MS = SWELL_RISE_MIN_MS + SWELL_LINGER_MS + SWELL_REST_MS

/** What a word this short still rises by, and how long one is held to rise the whole way. */
private const val SWELL_QUICK = 0.65f
private const val SWELL_QUICK_MS = 120L
private const val SWELL_HELD_MS = 350L
