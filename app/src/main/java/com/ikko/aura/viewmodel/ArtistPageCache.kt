package com.ikko.aura.viewmodel

import android.net.Uri
import com.ikko.aura.data.model.AudioFormat
import com.ikko.aura.data.model.Track
import com.ikko.aura.net.DiskCache
import com.ikko.aura.reco.authority.ReleaseType
import com.ikko.aura.source.ytm.YtmAlbumRef
import org.json.JSONArray
import org.json.JSONObject

/**
 * The artist pages already loaded, by name: a page opened again is there at once, without its placeholders. Those of this run are in memory,
 * those of the days before on [disk]: finding everything an artist did takes some twenty-five questions to the source, asked again at each
 * launch for a page that had hardly changed.
 */
internal object ArtistPageCache {
    /** Null until the app has started (and in the tests): the pages then last as long as the run. */
    @Volatile var disk: DiskCache? = null

    private val pages = object : LinkedHashMap<String, YtmArtistState>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, YtmArtistState>) = size > 24
    }

    class Kept(val page: YtmArtistState, val fresh: Boolean)

    /** A page made ready before it is asked for: as it was kept ([kept] null: loaded in this run), and as it is [shown], with the device's own songs. */
    class Ready(val page: YtmArtistState, val shown: YtmArtistState, val kept: Kept?, val at: Long)

    private val uiStates = object : LinkedHashMap<YtmArtistState, ArtistUiState>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<YtmArtistState, ArtistUiState>) = size > 24
    }

    @Synchronized fun uiStateOf(state: YtmArtistState, build: (YtmArtistState) -> ArtistUiState): ArtistUiState =
        uiStates[state] ?: build(state).also { uiStates[state] = it }

    private val ready = java.util.concurrent.ConcurrentHashMap<String, Ready>()

    /** As a finger goes down on the artist: read as the page opened, it came in the middle of its trip and had it made a second time. Blocks. */
    suspend fun makeReady(name: String, now: Long = System.currentTimeMillis(), onDevice: suspend (YtmArtistState) -> YtmArtistState) {
        val key = name.lowercase()
        val was = ready[key]
        val loaded = get(name)
        if (was != null && now - was.at in 0 until READY_MS && (loaded == null || loaded === was.page)) return
        val kept = if (loaded == null) read(name, now) else null
        val page = loaded ?: kept?.page ?: return
        if (ready.size >= 16) ready.clear()
        val shown = onDevice(page)
        ready[key] = Ready(page, shown, kept, now)
        // Pre-sort & partition ArtistUiState off the main thread so Frame 1 of YtmArtistViewModel is O(1).
        artistUiStateOf(shown)
    }

    /** What was made ready for [name], once; null when it has changed since. */
    fun takeReady(name: String, now: Long = System.currentTimeMillis()): Ready? =
        ready.remove(name.lowercase())?.takeIf { val loaded = get(name); now - it.at in 0 until READY_MS && (loaded == null || loaded === it.page) }

    private const val READY_MS = 30_000L

    @Synchronized fun get(name: String): YtmArtistState? = pages[name.lowercase()]

    @Synchronized fun put(name: String, state: YtmArtistState) { pages[name.lowercase()] = state }

    /** The page kept on the device; blocks. */
    fun read(name: String, now: Long = System.currentTimeMillis()): Kept? {
        val entry = disk?.get(name.lowercase()) ?: return null
        return ArtistPageNotes.read(entry.body)?.let { Kept(it, now - entry.savedAt in 0 until FRESH_MS) }
    }

    fun write(name: String, state: YtmArtistState) { disk?.put(name.lowercase(), ArtistPageNotes.write(state)) }

    /** How long a page stands before it is looked for again, behind the one shown. */
    const val FRESH_MS = 2L * 86_400_000L
}

/** An artist's page written down and read back. A page of another form (an older version of the app) is no page. */
internal object ArtistPageNotes {
    private const val FORM = 1

    fun write(s: YtmArtistState): String = JSONObject()
        .put("form", FORM).put("name", s.name).put("cover", s.coverUrl)
        .put("tracks", array(s.tracks, ::track)).put("albums", array(s.albums, ::album)).put("appears", array(s.appearsOn, ::album))
        .put("types", JSONObject(s.types.mapValues { it.value.name })).put("years", JSONObject(s.years)).put("appearsYears", JSONObject(s.appearsYears))
        .put("albumOf", JSONObject(s.albumOf)).put("lines", JSONObject(s.subtitleOf))
        .put("similar", array(s.similar) { JSONObject().put("name", it.name).put("picture", it.pictureUrl) })
        .put("appearsDone", s.appearsDone).put("albumsDone", s.albumsDone)
        .toString()

    fun read(text: String, uri: (String) -> Uri = Uri::parse): YtmArtistState? = runCatching {
        val o = JSONObject(text)
        if (o.getInt("form") != FORM) return null
        YtmArtistState(
            loading = false, name = o.getString("name"), coverUrl = o.text("cover"),
            tracks = o.list("tracks") { trackOf(it, uri) }, albums = o.list("albums", ::albumOf), appearsOn = o.list("appears", ::albumOf),
            types = o.map("types") { m, k -> ReleaseType.valueOf(m.getString(k)) }, years = o.map("years", JSONObject::getInt),
            appearsYears = o.map("appearsYears", JSONObject::getInt), albumOf = o.map("albumOf", JSONObject::getString),
            subtitleOf = o.map("lines", JSONObject::getString),
            similar = o.list("similar") { SimilarArtist(it.getString("name"), it.text("picture")) },
            appearsDone = o.getBoolean("appearsDone"), albumsDone = o.getBoolean("albumsDone"),
        )
    }.getOrNull()

    private fun track(t: Track) = JSONObject()
        .put("id", t.id).put("title", t.title).put("artist", t.artist).put("album", t.album).put("artistId", t.artistId).put("albumId", t.albumId)
        .put("art", t.artworkUri?.toString()).put("uri", t.contentUri.toString()).put("ms", t.durationMs).put("n", t.trackNumber).put("year", t.year)
        .put("format", t.format.name).put("kbps", t.bitrateKbps).put("hz", t.sampleRateHz).put("bits", t.bitDepth).put("ref", t.remoteAlbumId)

    private fun trackOf(o: JSONObject, uri: (String) -> Uri) = Track(
        id = o.getString("id"), title = o.getString("title"), artist = o.getString("artist"), album = o.getString("album"),
        artistId = o.getLong("artistId"), albumId = o.getLong("albumId"), artworkUri = o.text("art")?.let(uri), contentUri = uri(o.getString("uri")),
        durationMs = o.getLong("ms"), trackNumber = o.getInt("n"), year = o.getInt("year"), format = AudioFormat.valueOf(o.getString("format")),
        bitrateKbps = o.getInt("kbps"), sampleRateHz = o.getInt("hz"), bitDepth = o.getInt("bits"), remoteAlbumId = o.text("ref"),
    )

    private fun album(a: YtmAlbumRef) =
        JSONObject().put("id", a.id).put("title", a.title).put("artist", a.artist).put("cover", a.thumbnailUrl).put("small", a.isSingleOrEp)

    private fun albumOf(o: JSONObject) = YtmAlbumRef(o.getString("id"), o.getString("title"), o.getString("artist"), o.text("cover"), o.getBoolean("small"))

    private fun <T> array(list: List<T>, one: (T) -> JSONObject) = JSONArray().also { a -> list.forEach { a.put(one(it)) } }
    private fun <T> JSONObject.list(key: String, one: (JSONObject) -> T): List<T> = getJSONArray(key).let { a -> (0 until a.length()).map { one(a.getJSONObject(it)) } }
    private fun <V> JSONObject.map(key: String, one: (JSONObject, String) -> V): Map<String, V> =
        getJSONObject(key).let { m -> m.keys().asSequence().associateWith { one(m, it) } }
    private fun JSONObject.text(key: String): String? = if (isNull(key)) null else getString(key)
}
