package com.ikko.aura.source.ytm

import com.ikko.aura.reco.ArtistNames
import com.ikko.aura.reco.TrackIdentity
import java.io.InputStream
import kotlin.math.abs

/** Un titre du catalogue, réduit à ce qu'il faut pour reconnaître le même enregistrement ailleurs. */
data class SongToMatch(
    val key: String,
    val title: String,
    val artist: String,
    val album: String,
    val albumRef: String,
    val durationMs: Long,
    val trackNumber: Int,
    val inLibrary: Boolean,
)

/**
 * Un FLAC vient d'une source qui ne connaît ni les albums ni les playlists de l'app (`addon:…`, `hifi:…`). Il n'est donc pas un titre de plus :
 * c'est le fichier, en meilleure qualité, d'un titre que l'app a déjà. Ici se décide duquel.
 */
object FlacTwins {
    private const val LENGTH_TOLERANCE_MS = 3_000L

    fun isFlacSource(key: String): Boolean = key.startsWith("addon:") || key.startsWith("hifi:")

    /** « (performed by Naomi Scott) », « (From "Aladdin") » : une source le dit, l'autre non, et c'est le même titre. */
    private val CREDIT = Regex(
        "[(\\[]\\s*(?:performed by|sung by|interprété par|chanté par|prod\\.?(?:uced)? by|prod\\.|written by|from|extrait de|tiré de|avec)\\b[^)\\]]*[)\\]]",
        RegexOption.IGNORE_CASE,
    )

    // Les mêmes titres reviennent à chaque page ouverte : un nom n'est nettoyé qu'une fois.
    private val NAMES = com.ikko.aura.util.BoundedCache<String, String>(16_384)

    private fun titleOf(title: String) = NAMES.getOrPut(title) { TrackIdentity.titleKey(it.replace(CREDIT, " ")) }

    /** Le même titre, crédits à part : « Just My Name » n'est pas « Just My Name (Piano Version) ». */
    fun sameTitle(a: String, b: String): Boolean = titleOf(a).let { it.isNotEmpty() && it == titleOf(b) }

    /** Le même enregistrement : même titre (un remix ou un direct n'a pas le même), même artiste, même durée à trois secondes près. */
    fun sameRecording(a: SongToMatch, b: SongToMatch): Boolean {
        val title = titleOf(a.title)
        if (title.isEmpty() || title != titleOf(b.title)) return false
        if (!sameArtist(a.artist, b.artist)) return false
        return if (a.durationMs > 0 && b.durationMs > 0) abs(a.durationMs - b.durationMs) <= LENGTH_TOLERANCE_MS else sameAlbum(a.album, b.album)
    }

    /** « (Edit) », « (Single Version) » : une source le dit, l'autre non ; la durée tranche. */
    private val CUT = Regex("[(\\[]\\s*(?:(?:single|radio|album|original|film|movie)\\s+)?(?:edit|version)\\s*[)\\]]", RegexOption.IGNORE_CASE)

    /** Un artiste écrit en entier ici, et par son seul début là : « MILEY » et « Miley Cyrus ». */
    private fun nameWithin(a: String, b: String): Boolean {
        val x = ArtistNames.primaryKey(a); val y = ArtistNames.primaryKey(b)
        return x.isNotEmpty() && y.isNotEmpty() && ("$x ".startsWith("$y ") || "$y ".startsWith("$x "))
    }

    /**
     * Ce qu'une autre source donne peut-il servir de fichier à ce titre ? Le même titre, le même artiste, et surtout la même durée, connue des
     * deux côtés : jamais un remix, un direct, une version piano ou un homonyme.
     */
    fun canStandFor(title: String, artist: String, durationMs: Long, otherTitle: String, otherArtist: String, otherMs: Long): Boolean {
        if (durationMs <= 0 || otherMs <= 0 || abs(durationMs - otherMs) > LENGTH_TOLERANCE_MS) return false
        val name = titleOf(title.replace(CUT, " "))
        return name.isNotEmpty() && name == titleOf(otherTitle.replace(CUT, " ")) && (sameArtist(artist, otherArtist) || nameWithin(artist, otherArtist))
    }

    private fun sameAlbum(a: String, b: String): Boolean = a.isNotBlank() && TrackIdentity.baseKey(a).let { it.isNotEmpty() && it == TrackIdentity.baseKey(b) }

    /** Le titre dont [flac] est le fichier. Quand il est sur plusieurs disques : celui de même album, puis celui que l'on garde, puis celui de même place. */
    fun twinOf(flac: SongToMatch, songs: List<SongToMatch>): SongToMatch? =
        songs.filter { !isFlacSource(it.key) && sameRecording(flac, it) }.maxWithOrNull(
            compareBy<SongToMatch>({ sameAlbum(flac.album, it.album) }, { it.inLibrary }, { flac.trackNumber > 0 && it.trackNumber == flac.trackNumber })
                .thenBy { it.albumRef.isNotEmpty() },
        )

    /**
     * Un même album n'a ni les mêmes identifiants ni tout à fait les mêmes noms d'une source à l'autre. Pour chacun de ces titres de [album] (de
     * n'importe lequel si null), le titre de l'appareil (parmi [held]) qui est le même enregistrement du même album : de son identifiant à celui du titre de l'appareil.
     */
    fun heldOf(songs: List<SongToMatch>, album: String?, held: List<SongToMatch>): Map<String, String> {
        val here = held.filter { !isFlacSource(it.key) && (album == null || sameAlbum(album, it.album)) }
        if (here.isEmpty()) return emptyMap()
        val taken = songs.mapTo(HashSet()) { it.key }
        val out = LinkedHashMap<String, String>()
        // Rangés par titre : un titre n'est comparé qu'à ceux qui portent le même, et non à tout l'appareil.
        val byTitle = here.groupBy { titleOf(it.title) }
        for (song in songs) {
            val twin = byTitle[titleOf(song.title)].orEmpty().filter { it.key !in taken && sameRecording(song, it) }
                .minWithOrNull(compareBy({ !sameAlbum(song.album, it.album) }, { abs(it.durationMs - song.durationMs) })) ?: continue
            taken += twin.key
            out[song.key] = twin.key
        }
        return out
    }

    private val MARKS = Regex("\\p{M}+")
    private val NOT_WORD = Regex("[^\\p{L}\\p{N}]+")

    /** Le nom entier d'un disque : son édition « Deluxe » en est un autre. */
    private fun discName(title: String) =
        java.text.Normalizer.normalize(title, java.text.Normalizer.Form.NFKD).replace(MARKS, "").lowercase().replace(NOT_WORD, " ").trim()

    /** La référence sous laquelle la bibliothèque ([kept]) a déjà ce disque, quand ce n'est pas la sienne ; null si elle ne l'a pas. */
    fun homeOf(album: com.ikko.aura.data.AlbumAsk, kept: List<com.ikko.aura.data.AlbumAsk>): String? {
        val name = discName(album.title)
        if (name.isEmpty() || kept.any { it.ref == album.ref }) return null
        return kept.firstOrNull { it.ref.isNotEmpty() && discName(it.title) == name && sameArtist(it.artist, album.artist) }?.ref
    }

    private fun sameArtist(a: String, b: String) = ArtistNames.primaryKey(a) == ArtistNames.primaryKey(b) ||
        ArtistNames.isCredited(ArtistNames.primary(a), b) || ArtistNames.isCredited(ArtistNames.primary(b), a)

    /** L'album du catalogue qui porte le nom de celui de [flac], du même artiste : sa référence et son nom. */
    fun albumOf(flac: SongToMatch, songs: List<SongToMatch>): Pair<String, String>? =
        songs.firstOrNull {
            it.albumRef.isNotEmpty() && !isFlacSource(it.key) && sameAlbum(flac.album, it.album) &&
                ArtistNames.primaryKey(it.artist) == ArtistNames.primaryKey(flac.artist)
        }?.let { it.albumRef to it.album }

    /** Une référence pour un album qu'aucune source connue ne donne : ses titres restent ensemble dans la bibliothèque. */
    fun ownAlbumRef(album: String, artist: String): String =
        "addon:disque-" + Integer.toHexString((TrackIdentity.baseKey(album) + "|" + ArtistNames.primaryKey(artist)).hashCode())

    /**
     * Parmi les titres trouvés en FLAC, celui de chaque titre de l'album (par l'identifiant de ce dernier). Le nom exact d'abord ; à défaut le
     * nom sans ses parenthèses, si la durée est la même : « Alterlife » n'est jamais remplacé par « Alterlife (Remix) ».
     */
    fun <T> match(album: List<T>, found: List<T>, title: (T) -> String, durationMs: (T) -> Long, id: (T) -> String): Map<String, T> {
        val byTitle = found.groupBy { TrackIdentity.titleKey(title(it)) }
        val byBase = found.groupBy { TrackIdentity.baseKey(title(it)) }
        val out = LinkedHashMap<String, T>()
        for (song in album) {
            val length = durationMs(song)
            fun gap(t: T) = if (length <= 0 || durationMs(t) <= 0) 0L else abs(durationMs(t) - length)
            val exact = byTitle[TrackIdentity.titleKey(title(song))].orEmpty().filter { gap(it) <= 10_000L }.minByOrNull(::gap)
            val close = byBase[TrackIdentity.baseKey(title(song))].orEmpty()
                .filter { length > 0 && durationMs(it) > 0 && gap(it) <= LENGTH_TOLERANCE_MS }.minByOrNull(::gap)
            (exact ?: close)?.let { out[id(song)] = it }
        }
        return out
    }
}

/** L'en-tête d'un fichier FLAC : sa présence dit que le fichier en est un, sa durée qu'il n'est pas un extrait. */
class FlacHeader(val sampleRateHz: Int, val bitDepth: Int, val totalSamples: Long) {
    val durationMs: Long get() = if (sampleRateHz > 0) totalSamples * 1000L / sampleRateHz else 0L

    companion object {
        fun read(input: InputStream): FlacHeader? {
            fun take(n: Int): ByteArray? {
                val out = ByteArray(n)
                var at = 0
                while (at < n) { val r = input.read(out, at, n - at); if (r < 0) return null; at += r }
                return out
            }
            var mark = take(4) ?: return null
            if (mark[0] == 'I'.code.toByte() && mark[1] == 'D'.code.toByte() && mark[2] == '3'.code.toByte()) {
                val rest = take(6) ?: return null
                var left = (2..5).fold(0) { size, i -> (size shl 7) or (rest[i].toInt() and 0x7f) }.toLong()
                while (left > 0) left -= (take(minOf(left, 8_192L).toInt()) ?: return null).size
                mark = take(4) ?: return null
            }
            if (String(mark, Charsets.ISO_8859_1) != "fLaC") return null
            val b = take(4 + 18) ?: return null
            if (b[0].toInt() and 0x7f != 0) return null
            fun u(i: Int) = b[4 + i].toInt() and 0xff
            val rate = (u(10) shl 12) or (u(11) shl 4) or (u(12) shr 4)
            val bits = (((u(12) and 1) shl 4) or (u(13) shr 4)) + 1
            val samples = ((u(13) and 0x0f).toLong() shl 32) or (u(14).toLong() shl 24) or (u(15).toLong() shl 16) or (u(16).toLong() shl 8) or u(17).toLong()
            return FlacHeader(rate, bits, samples)
        }
    }
}
