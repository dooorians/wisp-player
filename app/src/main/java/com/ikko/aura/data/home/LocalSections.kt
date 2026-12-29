package com.ikko.aura.data.home

import com.ikko.aura.data.model.Album
import com.ikko.aura.data.model.Track
import com.ikko.aura.i18n.tr
import com.ikko.aura.reco.ArtistNames
import com.ikko.aura.reco.TasteProfileBuilder

/** What the rows of Home are made from when the recommendations are off: the listener's own music, and nothing from outside. */
class LocalShelf(
    val albums: List<Album>,
    val tracksByAlbum: Map<Long, List<Track>>,
    /** Album id → how many times it was played, and when last (epoch ms). */
    val plays: Map<Long, Int>,
    val lastPlayedAt: Map<Long, Long>,
    /** Song id → its genre, as its file says it. */
    val genres: Map<String, String>,
    /** The slow albums, by the tempo Automix measured. */
    val slow: List<SectionAlbum>,
    val nowMs: Long,
    val year: Int,
    val seed: Long,
)

/**
 * The rows of Home without the recommendations. A row is there only when the library fills a whole line of it, an album shows in one row only, and a
 * row has one album per artist as long as there are enough of them. [LocalShelf.seed] changes what is drawn from one launch to the next.
 */
object LocalSections {
    private const val ROW = HomeSections.PER_ROW
    /** What a row's own page shows after its line: all of its kind, the albums other rows show included. */
    private const val SPARE = 57
    private const val ARTISTS = 3
    private const val GENRES = 4
    private const val DECADES = 2
    private const val FORGOTTEN_MS = 30L * 24 * 60 * 60 * 1000

    fun arrange(shelf: LocalShelf): List<HomeSection> {
        // A record there twice (streamed then downloaded) is one tile, the device's own.
        val tiles = shelf.albums.filter { it.title.isNotBlank() }.sortedBy { it.remoteId != null }
            .map { SectionAlbum(it.title, it.artist, album = it) }.distinctBy { it.sameAs }
        if (tiles.size < ROW) return emptyList()

        fun songs(a: SectionAlbum) = a.album?.let { shelf.tracksByAlbum[it.id] }.orEmpty()
        fun plays(a: SectionAlbum) = a.album?.let { shelf.plays[it.id] } ?: 0
        val year = tiles.associate { t -> t.key to (t.album?.year?.takeIf { it > 0 } ?: songs(t).maxOfOrNull { it.year } ?: 0) }
        val added = tiles.associate { t -> t.key to (songs(t).maxOfOrNull { it.addedAtSec } ?: 0L) }
        fun shuffled(from: List<SectionAlbum>, key: String) = from.sortedBy { hash(shelf.seed, key + it.key) }

        val used = HashSet<String>()
        val out = ArrayList<HomeSection>()
        fun add(id: String, title: String, from: List<SectionAlbum>, kicker: String? = null, sameArtist: Boolean = false): Boolean {
            val free = from.filter { it.key !in used }
            if (free.size < ROW) return false
            val seen = HashSet<String>()
            val varied = if (sameArtist) free else free.filter { seen.add(ArtistNames.primaryKey(it.artist)) }
            val line = (varied + free).distinctBy { it.key }.take(ROW)
            line.forEach { used += it.key }
            val shown = line.mapTo(HashSet()) { it.key }
            out += HomeSection(id, kicker, title, line, spare = from.filter { it.key !in shown }.take(SPARE))
            return true
        }

        // --- what each kind of row can be about, the fullest and most played first ---
        val artists = ArrayDeque(
            tiles.groupBy { ArtistNames.primaryKey(it.artist) }
                .filter { (k, own) -> k.isNotEmpty() && k !in TasteProfileBuilder.NOBODY && own.size >= ROW }
                .entries.sortedWith(compareByDescending<Map.Entry<String, List<SectionAlbum>>> { e -> e.value.sumOf(::plays) }.thenByDescending { it.value.size }.thenBy { it.key })
                .map { it.value },
        )
        val genres = ArrayDeque(
            tiles.groupBy { t -> songs(t).mapNotNull { shelf.genres[it.id] }.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key.orEmpty() }
                .filter { (g, own) -> g.isNotEmpty() && own.size >= ROW }
                // The styles there is most of come first, a little shuffled so that two close ones take turns.
                .entries.sortedByDescending { it.value.size * (0.7 + 0.6 * (hash(shelf.seed, "g" + it.key) % 1000) / 1000.0) },
        )
        val decades = ArrayDeque(
            tiles.filter { year.getValue(it.key) in 1950..2100 }.groupBy { year.getValue(it.key) / 10 * 10 }
                .filter { it.value.size >= ROW }.entries.sortedBy { hash(shelf.seed, "d" + it.key) },
        )
        // The next of its kind that still fills a line, what is already shown set aside.
        fun artistRow() { while (artists.isNotEmpty()) {
            val own = artists.removeFirst().sortedByDescending { year.getValue(it.key) }
            val name = ArtistNames.primary(own.first().artist)
            if (add("artist:$name", name, own, kicker = tr("Plus de", "More from"), sameArtist = true)) return
        } }
        fun genreRow() { while (genres.isNotEmpty()) {
            val (genre, own) = genres.removeFirst()
            if (add("local:genre:$genre", genre, shuffled(own, "g"))) return
        } }
        fun decadeRow() { while (decades.isNotEmpty()) {
            val (decade, own) = decades.removeFirst()
            if (add("local:decade:$decade", tr("Années $decade", "${decade}s"), shuffled(own, "d"))) return
        } }

        add("local:added", tr("Ajoutés récemment", "Recently Added"), tiles.filter { added.getValue(it.key) > 0L }.sortedByDescending { added.getValue(it.key) })
        artistRow()
        genreRow()
        // Said only once something was played: on a first opening it would be the whole library.
        if (tiles.any { plays(it) > 0 }) add("local:unplayed", tr("Jamais écoutés", "Never Played"), shuffled(tiles.filter { plays(it) == 0 }, "u"))
        artistRow()
        decadeRow()
        add(
            "local:forgotten", tr("À redécouvrir", "Rediscover"),
            shuffled(tiles.filter { t -> t.album?.let { shelf.lastPlayedAt[it.id] }?.let { it in 1 until shelf.nowMs - FORGOTTEN_MS } == true }, "f"),
        )
        genreRow()
        add("local:recent", tr("Sorties récentes", "New Releases"), tiles.filter { year.getValue(it.key) >= shelf.year - 1 }.sortedByDescending { year.getValue(it.key) })
        genreRow()
        add("tempo:slow", tr("Au ralenti", "Slow Tempo"), shuffled(shelf.slow.filter { it.album != null }, "s"), kicker = tr("Moins de ${HomeRotation.SLOW_BPM.toInt()} BPM", "Under ${HomeRotation.SLOW_BPM.toInt()} BPM"))
        repeat(ARTISTS - 2) { artistRow() }
        repeat(DECADES - 1) { decadeRow() }
        repeat(GENRES - 3) { genreRow() }
        return out
    }

    private fun hash(seed: Long, key: String): Long = ((seed * 31 + key.hashCode()) * 0x9E3779B97F4A7C15uL.toLong()).let { (it xor (it ushr 29)) and Long.MAX_VALUE }
}
