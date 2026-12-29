package com.ikko.aura.data

import android.content.Context
import com.ikko.aura.data.deezer.DeezerAlbumMeta
import com.ikko.aura.data.deezer.DeezerClient
import com.ikko.aura.data.musicbrainz.MusicBrainzClient
import com.ikko.aura.data.musicbrainz.SubGenres
import com.ikko.aura.reco.ArtistNames
import com.ikko.aura.viewmodel.FileTags
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** An album whose page may be opened: its reference on its source when it is known, and its name. */
data class AlbumAsk(val ref: String, val title: String, val artist: String)

/** Where the facts learnt are kept from one launch to the next. */
interface FactsDisk {
    fun all(): Map<String, String>
    fun put(key: String, value: String)
}

/** What the database already says, with no network. */
interface FactsLibrary {
    suspend fun genreOfAlbum(ref: String): String?
    suspend fun yearOfAlbum(ref: String): Int
    suspend fun tagsOfArtist(key: String): List<String>
    suspend fun tagsOfArtists(): Map<String, List<String>>
    suspend fun saveAlbum(ref: String, year: Int, genre: String?)
}

/**
 * The style and the year under the title of an album's or an artist's page. They used to be asked of the network once the page was open, and
 * came in half a second after it. What is learnt is kept here, what the app knows of its artists already is used first, and the albums the
 * listener is likely to open are learnt ahead ([learnAhead]): the line is there, whole, as the page opens.
 */
@Singleton
class PageFacts internal constructor(
    private val disk: FactsDisk,
    private val library: FactsLibrary,
    private val albumMeta: suspend (artist: String, title: String) -> DeezerAlbumMeta?,
    private val artistStyle: suspend (artist: String) -> String?,
    private val online: () -> Boolean,
    private val now: () -> Long = System::currentTimeMillis,
    /** Holds the first read back, so that it does not weigh on the launch. */
    private val whenReady: suspend () -> Unit = {},
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
) {
    @Inject
    constructor(
        @ApplicationContext context: Context,
        ytmLibrary: com.ikko.aura.source.ytm.YtmLibrary,
        metaDao: com.ikko.aura.reco.TrackMetaDao,
        smartDao: com.ikko.aura.reco.SmartDao,
        deezer: DeezerClient,
        musicBrainz: MusicBrainzClient,
    ) : this(
        disk = PrefsFactsDisk(context),
        library = RoomFactsLibrary(ytmLibrary, metaDao, smartDao),
        albumMeta = deezer::albumMeta,
        artistStyle = musicBrainz::topSubGenre,
        online = { com.ikko.aura.net.NetGuard.isOnline() },
        whenReady = { com.ikko.aura.startup.FirstFrame.await() },
    ) {
        shared = this
    }

    /** [full]: everything there is to ask was asked, at [at]: what is missing is not asked again for a while. */
    private data class Fact(val genre: String?, val year: Int, val full: Boolean, val at: Long)

    private val albums = ConcurrentHashMap<String, Fact>()
    private val artists = ConcurrentHashMap<String, String>()
    private val asking = ConcurrentHashMap<String, Deferred<FileTags>>()
    /** What came on screen and is still to be learnt, the latest last; [everSeen]: what was put there since the launch. */
    private val waiting = ArrayDeque<AlbumAsk>()
    private var workers = 0
    private val everSeen: MutableSet<AlbumAsk> = ConcurrentHashMap.newKeySet()
    @Volatile private var loaded = false
    @Volatile private var learning = false

    init { scope.launch { whenReady(); load() } }

    /** Reads what was kept and the styles of every artist known, so that a page finds its own at once, in its first frame. */
    internal suspend fun load() {
        if (loaded) return
        for ((key, value) in runCatching { disk.all() }.getOrDefault(emptyMap())) {
            if (key.startsWith(ARTIST)) value.takeIf(SubGenres::isStyle)?.let { artists.putIfAbsent(key.removePrefix(ARTIST), it) }
            else read(value)?.let { albums.putIfAbsent(key, it) }
        }
        for ((key, tags) in runCatching { library.tagsOfArtists() }.getOrDefault(emptyMap())) SubGenres.pick(tags)?.let { artists.putIfAbsent(key, it) }
        loaded = true
    }

    /** The style of [name] if it is in memory: for the first frame of a page. */
    fun artistStyleNow(name: String): String? = artists[keyOf(name)]

    /** The style of [name]: what the app knows, else what MusicBrainz says, else the genre of [sampleAlbum] on Deezer. Kept once found. */
    suspend fun artistStyle(name: String, sampleAlbum: String?): String? {
        knownArtistStyle(name)?.let { return it }
        val asked = ArtistNames.askName(name)
        val found = artistStyle(asked) ?: sampleAlbum?.takeIf { it.isNotBlank() }?.let { albumMeta(asked, it)?.genre?.let(::styleOrNull) } ?: return null
        keepArtist(keyOf(name), found)
        return found
    }

    private suspend fun knownArtistStyle(name: String): String? {
        val key = keyOf(name)
        if (key.isEmpty()) return null
        artists[key]?.let { return it }
        val style = SubGenres.pick(runCatching { library.tagsOfArtist(key) }.getOrDefault(emptyList())) ?: return null
        artists[key] = style
        return style
    }

    /**
     * What is known of [album] with no network. [trackYear]: the year its songs carry (0 when none, or when that source's years are not to be
     * trusted). [alsoNamed]: the name the page was asked for by, when it is not the album's own on its source.
     */
    suspend fun known(album: AlbumAsk, trackYear: Int = 0, alsoNamed: AlbumAsk? = null): FileTags {
        val fact = factOf(album) ?: alsoNamed?.let { factOf(it) }
        val stored = runCatching { library.genreOfAlbum(album.ref) }.getOrNull()?.let(::styleOrNull)
        val genre = stored ?: fact?.genre ?: knownArtistStyle(ArtistNames.primary(album.artist).ifBlank { album.artist })
        val year = trackYear.takeIf { it > 0 } ?: fact?.year?.takeIf { it > 0 } 
            // JioSaavn's own years are those of a reissue as often as not.
            ?: if (album.ref.startsWith("jiosaavn:")) 0 else runCatching { library.yearOfAlbum(album.ref) }.getOrDefault(0)
        val whole = genre != null && year > 0
        // Told by the songs of one side of the source switch: the other side's do not carry it.
        if (whole && (fact == null || fact.year != year)) keep(album, Fact(genre, year, full = false, at = now()))
        val askedLately = fact != null && fact.full && now() - fact.at in 0 until ASK_AGAIN_MS
        return FileTags(genre, year, settled = whole || askedLately || !online())
    }

    /** The whole line of [album] if it is in memory, else null: for the first frame of its page, before its songs are in. */
    fun knownNow(album: AlbumAsk): FileTags? {
        val fact = factOf(album) ?: return null
        val genre = fact.genre ?: artistStyleNow(album.artist) ?: return null
        return if (fact.year > 0) FileTags(genre, fact.year) else null
    }

    /**
     * [album] came on screen: its line is learnt now, so that its page has it if it is opened. With no title, an artist: their style. The
     * latest seen goes first, a few at a time; what went by in a long scroll is forgotten.
     */
    fun seen(album: AlbumAsk) {
        if (album.artist.isBlank() || !everSeen.add(album)) return
        synchronized(waiting) {
            waiting.addLast(album)
            if (waiting.size > SEEN_WAITING) everSeen.remove(waiting.removeFirst())
            if (workers >= SEEN_WORKERS) return
            workers++
        }
        scope.launch {
            whenReady()
            load()
            while (true) {
                val next = synchronized(waiting) { waiting.removeLastOrNull().also { if (it == null) workers-- } } ?: break
                if (!online()) { everSeen.remove(next); continue }
                runCatching { if (next.title.isBlank()) artistStyle(next.artist, null) else asked(next, 0, null, Asking.SEEN) }
            }
        }
    }

    /** The finger is on [album]: it does not wait for its turn. */
    fun touched(album: AlbumAsk) {
        if (album.title.isNotBlank() && album.artist.isNotBlank() && knownNow(album) == null) scope.launch { runCatching { complete(album) } }
    }

    /** [known], completed by the catalogues when something is missing. The asking goes on, and is kept, when whoever asked is gone. */
    suspend fun complete(album: AlbumAsk, trackYear: Int = 0, alsoNamed: AlbumAsk? = null): FileTags = asked(album, trackYear, alsoNamed, Asking.PAGE)

    private suspend fun asked(album: AlbumAsk, trackYear: Int, alsoNamed: AlbumAsk?, why: Asking): FileTags {
        val name = nameKey(album)
        val fresh = scope.async(start = CoroutineStart.LAZY) {
            try { ask(album, trackYear, alsoNamed, why) } finally { asking.remove(name) }
        }
        val running = asking.putIfAbsent(name, fresh)
        if (running != null) fresh.cancel()
        return (running ?: fresh).await()
    }

    /**
     * [complete], but only while the page is still opening ([sinceMs]: how long ago it began to): past that it goes with what is known, and has
     * the rest the next time. Nothing is added to a header the listener is already looking at.
     */
    suspend fun completeForPage(album: AlbumAsk, trackYear: Int, alsoNamed: AlbumAsk?, sinceMs: Long): FileTags =
        withTimeoutOrNull(PAGE_OPENING_MS - sinceMs) { runCatching { complete(album, trackYear, alsoNamed) }.getOrNull() }
            ?: known(album, trackYear, alsoNamed).copy(settled = true).also { scope.launch { runCatching { complete(album, trackYear, alsoNamed) } } }

    private suspend fun ask(album: AlbumAsk, trackYear: Int, alsoNamed: AlbumAsk?, why: Asking): FileTags {
        val first = known(album, trackYear, alsoNamed)
        if (first.settled) return first
        val artist = ArtistNames.primary(album.artist).ifBlank { album.artist }
        val meta = albumMeta(artist, album.title)
        val broad = meta?.genre?.let(::styleOrNull)
        // MusicBrainz answers one question a second: a screen full of albums asks it only for those Deezer has no genre for.
        val genre = first.genre ?: when (why) {
            Asking.PAGE -> askArtist(artist) ?: broad
            Asking.SEEN -> broad ?: askArtist(artist)
            Asking.AHEAD -> broad
        }
        val year = first.year.takeIf { it > 0 } ?: meta?.year ?: 0
        val found = genre != null || year > 0
        // The network going away while asking is not an answer, and nothing found in passing is not one to stand by for days.
        if (found || (why != Asking.SEEN && online())) keep(album, Fact(genre, year, full = why != Asking.AHEAD, at = now()))
        // Only for a page opened: each write to the catalogue has the whole library worked out again.
        if (why == Asking.PAGE && found) runCatching { library.saveAlbum(album.ref, year, genre) }
        return FileTags(genre, year)
    }

    private suspend fun askArtist(artist: String): String? = artistStyle(artist)?.also { keepArtist(keyOf(artist), it) }

    /** The years of an artist's albums, as the artist's page lists them: a tap on one of them finds its own at once. */
    fun noteYears(artist: String, years: List<Pair<String, Int>>) {
        val style = artistStyleNow(artist)
        for ((title, year) in years) {
            val album = AlbumAsk("", title, artist)
            if (year > 0 && title.isNotBlank() && factOf(album) == null) keep(album, Fact(style, year, full = false, at = now()))
        }
    }

    /**
     * Learns the line of [wanted] before any of them is opened: one at a time, unhurried, and only while [quiet] says the screen is left
     * alone. Each album is asked once; the next launch goes on where this one stopped.
     */
    fun learnAhead(wanted: List<AlbumAsk>, quiet: suspend () -> Unit) {
        if (learning) return
        learning = true
        scope.launch {
            try {
                load()
                var asked = 0
                for (album in wanted.distinctBy(::nameKey)) {
                    if (asked >= AHEAD_PER_LAUNCH || !online()) break
                    // A year in hand, or an album Deezer was asked about already: nothing more to learn this way.
                    if (album.title.isBlank() || known(album).settled || factOf(album) != null) continue
                    quiet()
                    runCatching { ask(album, trackYear = 0, alsoNamed = null, why = Asking.AHEAD) }
                    asked++
                    delay(AHEAD_PACE_MS)
                }
            } finally {
                learning = false
            }
        }
    }

    /** What is kept of [album] under its reference, completed by what is kept under its name: either may have been learnt without the other. */
    private fun factOf(album: AlbumAsk): Fact? {
        val named = albums[nameKey(album)]
        val fact = album.ref.takeIf { it.isNotBlank() }?.let { albums[REF + it] } ?: return named
        if (named == null || (fact.genre != null && fact.year > 0)) return fact
        return fact.copy(genre = fact.genre ?: named.genre, year = fact.year.takeIf { it > 0 } ?: named.year)
    }

    private fun keep(album: AlbumAsk, fact: Fact) {
        val line = "${fact.genre.orEmpty()}$SEP${fact.year}$SEP${if (fact.full) 1 else 0}$SEP${fact.at}"
        for (key in listOfNotNull(album.ref.takeIf { it.isNotBlank() }?.let { REF + it }, nameKey(album))) {
            albums[key] = fact
            disk.put(key, line)
        }
    }

    private fun keepArtist(key: String, style: String) {
        if (key.isEmpty()) return
        artists[key] = style
        disk.put(ARTIST + key, style)
    }

    private fun read(line: String): Fact? {
        val parts = line.split(SEP)
        if (parts.size != 4) return null
        return Fact(parts[0].let(::styleOrNull), parts[1].toIntOrNull() ?: 0, parts[2] == "1", parts[3].toLongOrNull() ?: 0L)
    }

    private fun styleOrNull(genre: String): String? = genre.takeIf { !DeezerClient.isUmbrellaGenre(it) && SubGenres.isStyle(it) }

    private fun keyOf(artist: String): String = ArtistNames.primaryKey(ArtistNames.askName(artist))

    private fun nameKey(album: AlbumAsk): String = "$NAME${keyOf(album.artist)}|${album.title.trim().lowercase()}"

    /** Why an album is asked about: learnt ahead at leisure, on screen, or its page opened. */
    private enum class Asking { AHEAD, SEEN, PAGE }

    companion object {
        /** The app's own, for the tiles of a list (see [learnsPageFacts][com.ikko.aura.ui.components.LearnsPageFacts]); null until it is made. */
        @Volatile var shared: PageFacts? = null
            private set
        private const val ARTIST = "a:"
        private const val REF = "r:"
        private const val NAME = "n:"
        private const val SEP = '\u0001'

        /** What the catalogues did not have is asked for again after this long. */
        internal const val ASK_AGAIN_MS = 3L * 86_400_000L
        /** How long a page takes to open: its header is whole by then. */
        const val PAGE_OPENING_MS = 350L
        private const val SEEN_WAITING = 40
        private const val SEEN_WORKERS = 2
        internal const val AHEAD_PER_LAUNCH = 80
        private const val AHEAD_PACE_MS = 400L
    }
}

private class PrefsFactsDisk(context: Context) : FactsDisk {
    private val prefs by lazy { context.getSharedPreferences("page_facts", Context.MODE_PRIVATE) }
    override fun all(): Map<String, String> = prefs.all.mapNotNull { (k, v) -> (v as? String)?.let { k to it } }.toMap()
    /** Written together, a moment later: the file is written whole each time, and a list scrolled through brings facts by the dozen. */
    private val unwritten = ConcurrentHashMap<String, String>()
    private val later = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val flushing = java.util.concurrent.atomic.AtomicBoolean()

    override fun put(key: String, value: String) {
        unwritten[key] = value
        if (!flushing.compareAndSet(false, true)) return
        later.launch {
            delay(1_500L)
            flushing.set(false)
            val edit = prefs.edit()
            for ((k, v) in unwritten) if (unwritten.remove(k, v)) edit.putString(k, v)
            edit.apply()
        }
    }
}

private class RoomFactsLibrary(
    private val ytmLibrary: com.ikko.aura.source.ytm.YtmLibrary,
    private val metaDao: com.ikko.aura.reco.TrackMetaDao,
    private val smartDao: com.ikko.aura.reco.SmartDao,
) : FactsLibrary {
    override suspend fun genreOfAlbum(ref: String): String? = ytmLibrary.storedGenreOfAlbum(ref)
    override suspend fun yearOfAlbum(ref: String): Int = ytmLibrary.storedYearOfAlbum(ref)
    override suspend fun saveAlbum(ref: String, year: Int, genre: String?) = ytmLibrary.saveAlbumMeta(ref, year, genre)

    override suspend fun tagsOfArtist(key: String): List<String> =
        metaDao.identity(key)?.tags?.split('\u0000')?.filter { it.isNotBlank() }?.ifEmpty { null }
            ?: smartDao.artist(key)?.genresJson?.let(::listOf).orEmpty().flatMap(::tagsIn)

    override suspend fun tagsOfArtists(): Map<String, List<String>> {
        val out = HashMap<String, List<String>>()
        for (row in smartDao.allArtists()) tagsIn(row.genresJson).takeIf { it.isNotEmpty() }?.let { out[row.artistKey] = it }
        // What MusicBrainz and Last.fm agreed on when the artist was told from their namesakes comes first.
        for (row in metaDao.identityTags()) out[row.artistKey] = row.tags.split('\u0000').filter { it.isNotBlank() }
        return out
    }

    private fun tagsIn(json: String): List<String> =
        runCatching { org.json.JSONArray(json).let { a -> (0 until a.length()).map(a::optString) } }.getOrDefault(emptyList())
}
