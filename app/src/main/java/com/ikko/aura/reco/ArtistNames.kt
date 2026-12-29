package com.ikko.aura.reco

import java.text.Normalizer

/**
 * Artist names as the recommendations compare them: one normal form for the same artist written two ways, and the list
 * of artists a credit line names (an artist field, a "feat." in a title, the featured artists a source lists).
 *
 * Pure, so what blocking an artist covers can be tested without a device.
 */
object ArtistNames {

    private val DIACRITICS = Regex("\\p{M}+")
    private val SPACES = Regex("\\s+")
    private val TOPIC = Regex("\\s*-\\s*topic$", RegexOption.IGNORE_CASE)
    private val VEVO = Regex("vevo$", RegexOption.IGNORE_CASE)
    private val PUNCT = Regex("[\"'`’.·•]+")
    private val VEVO_END = Regex("(?i)\\s*vevo$")

    private val KEY_CACHE = com.ikko.aura.util.BoundedCache<String, String>(8192)

    /**
     * What separates two artists in a credit line:
     * - "/" only when spaced, so "AC/DC" stays one artist.
     * - "x" only as lowercase surrounded by spaces before another artist name (not another separator or "- Topic"),
     *   so "Allie X", "Lil Nas X", "Allie X & Mitski" and "Lil Nas X feat. Billy Ray Cyrus" keep their trailing "X".
     */
    private val SEPARATORS = Regex(
        "\\s*(?:,|;|&|\\+|×|\\s/\\s|(?-i:\\s+x\\s+)(?=[\\p{L}\\p{N}])(?!(?:feat\\.?|featuring|ft\\.?|with|vs\\.?|and|et)\\b)|\\bfeat\\.?|\\bfeaturing\\b|\\bft\\.?|\\bwith\\b|\\bvs\\.?|\\band\\b|\\bet\\b)\\s*",
        RegexOption.IGNORE_CASE,
    )

    /** "(feat. B)", "[ft. B & C]", "feat. B" at the end of a title: where a song's own credits hide. */
    private val TITLE_CREDIT = Regex(
        "[(\\[]\\s*(?:feat\\.?|featuring|ft\\.?|with|avec)\\s+([^)\\]]+)[)\\]]|\\s-\\s(?:feat\\.?|ft\\.?)\\s+(.+)$|\\b(?:feat\\.?|ft\\.?)\\s+(.+)$",
        RegexOption.IGNORE_CASE,
    )

    /** A name with case, accents, " - Topic", a "VEVO" suffix and punctuation set aside: "Beyoncé - Topic" is "beyonce". */
    fun key(name: String): String {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return ""
        return KEY_CACHE.getOrPut(trimmed) { t ->
            var s = Normalizer.normalize(HtmlText.decode(t), Normalizer.Form.NFKD).replace(DIACRITICS, "")
            s = s.replace('$', 's')
            s = s.lowercase().replace(TOPIC, "")
            s = s.replace(PUNCT, "").replace(SPACES, " ").trim()
            if (s.length > 4 && VEVO.containsMatchIn(s)) s = s.replace(VEVO, "").trim()
            s
        }
    }

    /** What follows the first artist of a credit line: " feat. B", " ft B", " Featuring B" (not "Featherstone"). */
    private val FEATURING = Regex("\\s+(?:feat|ft|featuring)\\b.*$", RegexOption.IGNORE_CASE)

    /**
     * The first artist of a credit line, as written: "A, B" and "A feat. B" are A. [beforeAmpersand] also cuts at " &", for
     * names that come from a source's credit line ("A & B"); a library's own artist field keeps it ("Simon & Garfunkel").
     * The one place this is decided, so every table that is keyed by artist agrees on who the artist is.
     */
    fun primary(raw: String, beforeAmpersand: Boolean = false): String =
        PRIMARIES.getOrPut(if (beforeAmpersand) "&$raw" else "=$raw") { workOutPrimary(raw, beforeAmpersand) }

    // Asked about again and again with the same names (see AlbumIdentity.recordKey).
    private val PRIMARIES = com.ikko.aura.util.BoundedCache<String, String>(8192)

    private fun workOutPrimary(raw: String, beforeAmpersand: Boolean): String {
        var s = raw.substringBefore(',').replace(FEATURING, "")
        if (beforeAmpersand) s = s.substringBefore(" &")
        return s.trim()
    }

    fun primaryKey(raw: String, beforeAmpersand: Boolean = false): String = key(primary(raw, beforeAmpersand))

    private val LATIN_ALIAS = Regex("^(.+?)\\s*[(（]([^()（）]+)[)）]$")

    /**
     * The name a catalogue (Last.fm, Deezer) knows an artist by: one tagged in its own script with a Latin alias, "れをる (Reol)", is
     * asked about as "Reol". Any other name is returned as it is.
     */
    fun askName(raw: String): String {
        val m = LATIN_ALIAS.find(raw.trim()) ?: return raw
        val main = m.groupValues[1]
        val alias = m.groupValues[2].trim()
        val mainOwnScript = main.any { it.isLetter() && it.code >= 0x250 }
        val aliasLatin = alias.any { it.isLetter() } && alias.all { it.code < 0x250 }
        return if (mainOwnScript && aliasLatin) alias else raw
    }

    /** The artists a raw artist field names, as keys, without duplicates and without blanks. */
    fun split(raw: String): List<String> = SPLITS.getOrPut(raw) { raw.split(SEPARATORS).map(::key).filter { it.isNotEmpty() }.distinct() }

    // Asked again and again with the same fields (see AlbumIdentity.recordKey): a regular expression for each, and a key for each of its artists.
    private val SPLITS = com.ikko.aura.util.BoundedCache<String, List<String>>(8192)

    /** The artists a title credits ("Song (feat. B & C)"), as keys. */
    fun featuredIn(title: String): List<String> = FEATURED.getOrPut(title) {
        TITLE_CREDIT.findAll(title).flatMap { m -> m.groupValues.drop(1).filter { it.isNotBlank() }.asSequence() }
            .flatMap { split(it).asSequence() }.distinct().toList()
    }

    // Home asks it for every tile, in every row it tries, at each of its rebuilds: a regular expression over the same titles each time.
    private val FEATURED = com.ikko.aura.util.BoundedCache<String, List<String>>(8192)

    /**
     * Every artist a song is credited to: its artist field, the title's "feat.", and [extra] (what a source lists
     * separately — JioSaavn's featured artists). The first is the primary artist.
     */
    fun creditsOf(artist: String, title: String, extra: List<String> = emptyList()): List<String> =
        (split(artist) + extra.flatMap(::split) + featuredIn(title)).distinct()

    /**
     * Whether a song credited to [credits] (keys) — whose artist field was [rawArtist] — involves one of [blocked].
     *
     * A blocked name matches a credited artist exactly; a blocked name that is itself a group of names ("Tyler, The
     * Creator", "Simon & Garfunkel") also matches when the whole credit line contains it, bounded by non-letters.
     */
    fun involves(credits: Collection<String>, rawArtist: String, blocked: Set<String>): Boolean {
        if (blocked.isEmpty()) return false
        if (credits.any { it in blocked }) return true
        val line = " ${key(rawArtist)} "
        return blocked.any { b ->
            if (b.contains(' ') || b.contains(',') || b.contains('&')) {
                val idx = line.indexOf(b)
                if (idx >= 0) {
                    val before = line.getOrNull(idx - 1)
                    val after = line.getOrNull(idx + b.length)
                    val beforeOk = before == null || !before.isLetterOrDigit()
                    val afterOk = after == null || !after.isLetterOrDigit()
                    beforeOk && afterOk
                } else false
            } else false
        }
    }

    /**
     * Whether two artist keys are one artist: the same name, whatever the spaces and hyphens ("jay-z", "jay z") or the sign for "and". A name that merely starts
     * like another is someone else: "ariana" is not "ariana grande", nor "prince" "prince royce" (their pages and songs used to be mixed).
     */
    fun compatible(a: String, b: String): Boolean {
        if (a.isEmpty() || b.isEmpty()) return false
        if (a == b) return true
        // Asked of thousands of pairs: almost all stop here.
        if (a[0] != b[0]) return false
        val x = compact(a)
        return x.length > 1 && x == compact(b)
    }

    private val COMPACTS = com.ikko.aura.util.BoundedCache<String, String>(8192)
    private val JOINERS = Regex("\\s+(?:and|et|&|\\+)\\s+")

    /** A key without what two catalogues write differently: spaces, hyphens, "and" for "&". */
    private fun compact(key: String): String = COMPACTS.getOrPut(key) { key.replace(JOINERS, "&").filter(Char::isLetterOrDigit) }

    /**
     * Whether one key can be the other cut short ("rebecca", a channel branded with a first name, for "rebecca black"). No proof by itself:
     * only for a caller that has another one (the very same song or album).
     */
    fun mayBeShortFor(a: String, b: String): Boolean {
        if (compatible(a, b)) return true
        if (a.isEmpty() || b.isEmpty()) return false
        val (short, long) = if (a.length <= b.length) a to b else b to a
        return short.length >= MIN_ALIAS && long.startsWith("$short ")
    }

    fun anyCompatible(a: Collection<String>, b: Collection<String>): Boolean = a.any { x -> b.any { y -> compatible(x, y) } }

    fun anyMayBeShortFor(a: Collection<String>, b: Collection<String>): Boolean = a.any { x -> b.any { y -> mayBeShortFor(x, y) } }

    /** Whether [raw] holds a sign or a word that separates artists: a credit line, or one artist whose name has it ("Aly & AJ"). */
    fun namesSeveral(raw: String): Boolean = SEPARATORS.containsMatchIn(raw.trim())

    /**
     * What a credit line can start with, the longest first: "A & B, C" is "A & B, C", "A & B" or "A". Which of them is one artist is for a
     * catalogue to say.
     */
    fun leading(raw: String): List<String> {
        val line = raw.trim()
        return (listOf(line) + SEPARATORS.findAll(line).map { line.substring(0, it.range.first).trim() }.toList().reversed())
            .filter { it.isNotEmpty() }.distinct()
    }

    /**
     * Whether the artist [name] is one of those a song or an album is credited to, among the [first] ones. [name] is one artist even with a
     * separator in it: "Royal & the Serpent" is looked for whole, in "Royal & the Serpent, X" too. Cut in two it was found nowhere, and the
     * page of every such artist was empty.
     */
    fun isCredited(name: String, artist: String, title: String = "", first: Int = Int.MAX_VALUE): Boolean {
        val whole = key(name)
        if (whole.isEmpty()) return false
        if (compatible(whole, key(artist))) return true
        val wanted = split(name)
        if (wanted.isEmpty()) return false
        val credits = creditsOf(artist, title)
        if (wanted.size == 1) return credits.take(first).any { compatible(it, wanted[0]) }
        return credits.take(if (first == Int.MAX_VALUE) first else first + wanted.size - 1).windowed(wanted.size).any { w -> w.indices.all { compatible(w[it], wanted[it]) } }
    }

    private fun spelling(s: String) = Normalizer.normalize(s.trim(), Normalizer.Form.NFC).lowercase()

    /**
     * "Jäde" and "JADE" are two artists that a search answers with together. When some of [items] carry the very spelling asked for, the
     * others are the namesake's; when none does (a name typed without its accents), all stay.
     */
    fun <T> closestSpelling(name: String, items: List<T>, artistOf: (T) -> String): List<T> {
        val want = spelling(name)
        val exact = items.filter { item -> spelling(artistOf(item)).split(SEPARATORS).any { it.replace(TOPIC, "") == want } || spelling(artistOf(item)).replace(TOPIC, "") == want }
        if (exact.isEmpty()) return items
        val plain = key(name)
        return items.filter { item ->
            item in exact || spelling(artistOf(item)).split(SEPARATORS).none { key(it) == plain && it.replace(TOPIC, "") != want }
        }
    }

    private const val MIN_ALIAS = 5

    /** A name for the artist field of a source whose uploader is a channel ("Rina Sawayama - Topic", "RinaSawayamaVEVO"). */
    fun cleanChannel(name: String): String =
        name.trim().replace(TOPIC, "").replace(VEVO_END, "").replace('$', 's').trim()
}
