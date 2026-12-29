package com.ikko.aura.viewmodel

import com.ikko.aura.data.model.Track
import com.ikko.aura.reco.authority.ArtistDiscographies
import com.ikko.aura.source.ytm.YtmAlbumRef
import com.ikko.aura.source.ytm.YtmClient
import com.ikko.aura.source.ytm.YtmSong
import kotlinx.coroutines.awaitAll
import com.ikko.aura.source.ytm.YtmLibrary
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * An artist's page on the sources, loaded into [state]: the page at once with what the name alone allows, then checked against the
 * artist's real discography (what is not theirs goes, the type and the year of each release come in), then completed with the albums
 * it lacked. Used by the online page itself and by the library's page when its switch goes to "En ligne": the same page, other songs.
 */
class OnlineArtistPage(
    private val name: String,
    private val client: YtmClient,
    private val discographies: ArtistDiscographies,
    private val scope: CoroutineScope,
    /** Where the artists close to this one come from (free, no key); none: the page has no such section. */
    private val deezer: com.ikko.aura.data.deezer.DeezerClient? = null,
    /** The other sources' songs and albums of the artist, and the user's own: they complete what YouTube Music lists, without doubles. */
    private val others: ArtistOtherSources? = null,
    /** False: loaded anew behind the page on screen, which takes and keeps it only once it is whole (see [renew]). */
    private val shown: Boolean = true,
    /** What is already known of the artist's page: only what it lacks is looked for. */
    private val known: YtmArtistState? = null,
) {
    // A page already loaded in this run is there at once, with everything it had: no placeholders for what is already known.
    private val cached = if (shown) ArtistPageCache.get(name) else null
    /** What a finger on the artist had made ready: the page is whole on its first frame. */
    private val ready = if (shown) ArtistPageCache.takeReady(name) else null
    private val _state = MutableStateFlow(cached ?: ready?.page ?: YtmArtistState(name = name))
    /** La page ; ses titres que l'appareil a déjà par une autre source y sont ceux de l'appareil : téléchargés, sous le même nom que dans la bibliothèque. */
    val state: StateFlow<YtmArtistState> =
        if (others == null || !shown) _state.asStateFlow()
        else _state.map { runCatching { others?.onDevice(it) }.getOrNull() ?: it }.flowOn(Dispatchers.IO).stateIn(scope, SharingStarted.Eagerly, ready?.shown ?: _state.value)
    private var started = false
    /** The page as it was read from the device. */
    @Volatile private var readBack: YtmArtistState? = ready?.kept?.page

    /** The artist the page is about: [name], or the first of a credit line (see [ArtistDiscographies.pageArtist]). */
    @Volatile private var who = name

    init {
        // An empty page is not kept: it was a source that did not answer, and the artist then stayed "not found" until the app was restarted.
        fun whole(s: YtmArtistState) = !s.loading && !s.failed && (s.tracks.isNotEmpty() || s.albums.isNotEmpty())
        if (shown) {
            scope.launch { _state.collect { if (whole(it)) ArtistPageCache.put(name, it) } }
            // On the device once it has stopped changing; what was just read from there is not written again.
            scope.launch(Dispatchers.IO) {
                _state.collectLatest {
                    if (!whole(it) || it === readBack) return@collectLatest
                    kotlinx.coroutines.delay(SETTLED_MS)
                    ArtistPageCache.write(name, it)
                }
            }
        }
    }

    /** What a song is called, for comparing it with the same song elsewhere: what is in brackets or after a dash is left out. */
    private fun norm(s: String) = s.lowercase().replace(ASIDE, "").replace(AFTER_DASH, "").filter { it.isLetterOrDigit() }

    /**
     * The line under each of the artist's first songs, complete ("Album - Single · 2026", "Album · 2018"), by the song's name: asked of
     * the catalogue with the page, so the lines are there with the rows and not filled in, in two steps, afterwards. The album comes
     * from the artist's popular songs (or a search for the song when it is not among them), its kind and its year from the artist's
     * list of releases.
     */
    private suspend fun deezerSubtitles(first: suspend () -> List<YtmSong>): Map<String, String> {
        val source = deezer ?: return emptyMap()
        val key = com.ikko.aura.reco.ArtistNames.key(who)
        val me = com.ikko.aura.util.runCatchingCancellable { source.searchArtist(who, 5) }.getOrNull()
            ?.firstOrNull { com.ikko.aura.reco.ArtistNames.key(it.name) == key } ?: return emptyMap()
        val (releases, popular) = coroutineScope {
            val releases = async { com.ikko.aura.util.runCatchingCancellable { source.getArtistAlbums(me.id, 100) }.getOrDefault(emptyList()) }
            val popular = async { com.ikko.aura.util.runCatchingCancellable { source.getArtistTopTracks(me.id, 100) }.getOrDefault(emptyList()) }
            releases.await() to popular.await()
        }
        fun subtitleOf(albumTitle: String): String {
            val release = releases.firstOrNull { norm(it.title) == norm(albumTitle) }
            val kind = when (release?.recordType) { "single" -> " - Single"; "ep" -> " - EP"; else -> "" }
            val year = release?.releaseDate?.take(4)?.takeIf { it.length == 4 && it.all(Char::isDigit) }
            return albumTitle + kind + (year?.let { " · $it" } ?: "")
        }
        val out = LinkedHashMap<String, String>()
        for (t in popular) {
            val album = t.albumTitle?.takeIf { it.isNotBlank() } ?: continue
            val line = subtitleOf(album)
            out.putIfAbsent(norm(t.titleShort.ifBlank { t.title }), line)
            out.putIfAbsent(norm(t.title), line)
        }
        // The songs shown first that are not among the popular ones: asked one by one, together.
        val missing = first().filter { norm(it.title) !in out }.take(6)
        if (missing.isNotEmpty()) {
            coroutineScope {
                missing.map { song -> async { song to com.ikko.aura.util.runCatchingCancellable { source.songAlbumOf(song.title, who) }.getOrNull() } }.awaitAll()
            }.forEach { (song, album) -> if (!album.isNullOrBlank()) out.putIfAbsent(norm(song.title), subtitleOf(album)) }
        }
        return out
    }

    /** The albums the page lacked of the artist's real discography, found afterwards: they join the page as they come. */
    private fun completeLater(shown: List<YtmAlbumRef>) {
        scope.launch(Dispatchers.IO + YtmClient.door.inBackground) {
            val whole = com.ikko.aura.util.runCatchingCancellable {
                discographies.completion(who, shown) { more ->
                    _state.update { s ->
                        s.copy(albums = (s.albums + more.albums).distinctBy { it.id }, types = s.types + more.types, years = s.years + more.years)
                    }
                }
            }.getOrDefault(false)
            ensureActive()
            if (whole) _state.update { it.copy(albumsDone = true) }
        }
    }

    /** The artists the catalogue lists as close to this one, with their pictures; they join the page when found. */
    private fun findSimilar() {
        val source = deezer ?: return
        scope.launch(Dispatchers.IO) {
            val close = similarArtistsOf(source, who)
            if (close.isEmpty()) return@launch
            _state.update { it.copy(similar = close) }
        }
    }

    private fun present(tracks: List<Track>, albums: List<YtmAlbumRef>, subtitleByTitle: Map<String, String>) {
        findSimilar()
        val (mine, theirAlbums) = discographies.byName(who, tracks, albums)
        _state.value = YtmArtistState(
            loading = false,
            name = name,
            coverUrl = mine.firstOrNull { it.artworkUri != null }?.artworkUri?.toString() ?: theirAlbums.firstOrNull { it.thumbnailUrl != null }?.thumbnailUrl,
            tracks = mine,
            albums = theirAlbums,
            // The albums of the songs come with the page itself: their lines are there with the rows.
            subtitleOf = mine.mapNotNull { t -> subtitleByTitle[norm(t.title)]?.let { t.id to it } }.toMap(),
            // Close artists may already have come in (they are asked for as the page begins): the page does not drop them.
            similar = _state.value.similar,
        )
        findAppearances()
        check(mine, theirAlbums)
    }

    /** What is there checked against the real discography, then completed with what it lacks. */
    private fun check(mine: List<Track>, theirAlbums: List<YtmAlbumRef>) {
        scope.launch(Dispatchers.IO) {
            val page = com.ikko.aura.util.runCatchingCancellable { discographies.verify(who, mine, theirAlbums) }.getOrNull()
            if (page == null) {
                findAlbums(mine, theirAlbums)
                return@launch
            }
            _state.update { it.copy(tracks = page.tracks, albums = page.albums, types = page.types, years = page.years) }
            completeLater(page.albums)
            kotlinx.coroutines.withContext(YtmClient.door.inBackground) { findAlbums(page.tracks, page.albums) }
        }
    }

    /**
     * « Apparaît sur »: the albums of others the album search answered with (the page keeps only the artist's own), opened to check that
     * a song credits the artist, shown at once; then sorted and completed by MusicBrainz when it knows the artist (see [sortAppearances]).
     */
    private fun findAppearances() {
        if (known != null && known.appearsDone) {
            _state.update { it.copy(appearsOn = known.appearsOn, appearsYears = known.appearsYears, appearsDone = true) }
            return
        }
        scope.launch(Dispatchers.IO + YtmClient.door.inBackground) {
            // At the bottom of the page, and a dozen questions: not for a page only passed through.
            kotlinx.coroutines.delay(APPEARANCES_AFTER_MS)
            val unanswered = YtmClient.door.unanswered
            // Looked for to the end, by a source that answers: otherwise the page asks again the next time.
            fun answered() = YtmClient.door.unanswered == unanswered
            val candidates = runCatching { client.searchAlbums(who) }.getOrDefault(emptyList())
                .filter { com.ikko.aura.reco.authority.AppearsOn.isOtherArtist(who, it.artist.removeSuffix(" - Topic")) }
                .distinctBy { it.id }
                .take(MAX_APPEARANCE_CANDIDATES)
            // An album MusicBrainz lists needs no other proof: only the others are opened, and few of them when it did answer.
            val mb = runCatching { discographies.appearances(who) }.getOrNull()
            val listed = mb?.kept.orEmpty().mapTo(HashSet()) { com.ikko.aura.reco.TrackIdentity.titleKey(it.title) }
            val toOpen = candidates.filter { com.ikko.aura.reco.TrackIdentity.titleKey(it.title) !in listed }.let { if (mb == null) it else it.take(MAX_OPENED_BESIDE_LIST) }
            // A few at a time: twenty albums asked of the source at once would hold the rest of the page's requests up.
            val verified = toOpen.chunked(5).flatMap { group ->
                coroutineScope {
                    group.map { ref ->
                        async {
                            YtmClient.door.turn(APPEARANCES_SPARE)
                            val songs = runCatching { client.album(ref.id, ref.thumbnailUrl).songs }.getOrDefault(emptyList())
                            ref.takeIf { songs.any { s -> com.ikko.aura.reco.authority.AppearsOn.creditsSong(who, s.artist, s.title) } }
                        }
                    }.awaitAll().filterNotNull()
                }
            }
            // None of the page's own albums, whichever way it came (the artist's own album of the same name).
            fun publish(sorted: Pair<List<YtmAlbumRef>, Map<String, Int>>, done: Boolean) {
                _state.update { s ->
                    val own = s.albums.mapTo(HashSet()) { it.id }
                    s.copy(appearsOn = sorted.first.filter { it.id !in own }, appearsYears = sorted.second, appearsDone = done)
                }
            }
            publish(sortAppearances(verified, null) { null }, done = false)
            ensureActive()
            if (mb == null) {
                _state.update { it.copy(appearsDone = answered()) }
                return@launch
            }
            // What MusicBrainz lists that no checked album is: among the candidates, or else looked for on the source, one search at a
            // time and a bounded number of them (each blocks: leaving the page stops them between two).
            fun sameTitle(ref: YtmAlbumRef, a: com.ikko.aura.data.musicbrainz.MusicBrainzAppearance) =
                com.ikko.aura.reco.TrackIdentity.titleKey(ref.title) == com.ikko.aura.reco.TrackIdentity.titleKey(a.title)
            val found = HashMap<String, YtmAlbumRef>()
            var searches = 0
            for (a in mb.kept) {
                if (verified.any { sameTitle(it, a) }) continue
                ensureActive()
                val hit = candidates.firstOrNull { sameTitle(it, a) } ?: if (searches++ < MAX_APPEARANCE_SEARCHES) {
                    YtmClient.door.turn(APPEARANCES_SPARE)
                    val own = _state.value.albums.mapTo(HashSet()) { it.id }
                    pickSearchHit(com.ikko.aura.util.runCatchingCancellable { client.searchAlbums("${a.title} ${a.artist}") }.getOrDefault(emptyList()), a, who, own)
                } else null
                if (hit != null) found[a.releaseGroupId] = hit
            }
            ensureActive()
            // An album's page on the source credits only its main artist, so a candidate rarely proves itself: MusicBrainz listing it
            // is what does; what it files as a commercial compilation goes, wherever it was found.
            publish(sortAppearances(verified, mb.kept, mb.rejected) { found[it.releaseGroupId] }, done = answered())
        }
    }

    /**
     * A song of a search comes without its album. Where a single bears the song's own name it is that; the source says the others' in one
     * answer; only when it does not are the albums opened, the newest first. They fill in as they are found.
     */
    private suspend fun findAlbums(tracks: List<Track>, albums: List<YtmAlbumRef>) {
        val kind = Regex("(?i)\\s*[-(\\[]\\s*(single|ep)\\s*[)\\]]?$")
        // What the catalogue already said stays; the songs it did not know are looked for here.
        val found = _state.value.albumOf.filterValues { it.isNotEmpty() }.toMutableMap()
        // The songs whose whole line the catalogue gave are done.
        val told = _state.value.subtitleOf.keys
        for (t in tracks) if (t.id !in found && t.id !in told) {
            albums.firstOrNull { norm(it.title.replace(kind, "")) == norm(t.title) }?.let { found[t.id] = it.title }
        }
        fun publish() { _state.update { it.copy(albumOf = found.toMap()) } }
        publish()
        val unknown = tracks.filter { it.id !in found && it.id !in told && it.id.startsWith("ytm:") }.map { it.id.removePrefix("ytm:") }.take(50)
        val said = if (unknown.isEmpty()) emptyMap() else {
            YtmClient.door.turn(ALBUM_NAMES_SPARE)
            com.ikko.aura.util.runCatchingCancellable { client.albumsOfSongs(unknown) }.getOrDefault(emptyMap())
        }
        said.forEach { (id, album) -> found["ytm:$id"] = album }
        if (said.isNotEmpty()) publish()
        var pendingPublishes = 0
        for (ref in albums.take(if (said.isEmpty()) 25 else 0)) {
            kotlin.coroutines.coroutineContext.ensureActive()
            if (tracks.all { it.id in found || it.id in told }) break
            YtmClient.door.turn(ALBUM_NAMES_SPARE)
            val songs = com.ikko.aura.util.runCatchingCancellable { client.album(ref.id, ref.thumbnailUrl).songs }.getOrNull() ?: continue
            val titles = songs.map { norm(it.title) }.toSet()
            var changed = false
            for (t in tracks) if (t.id !in found && t.id !in told && norm(t.title) in titles) { found[t.id] = ref.title; changed = true }
            if (changed) {
                pendingPublishes++
                if (pendingPublishes >= 4) {
                    publish()
                    pendingPublishes = 0
                }
            }
        }
        // What no album held is said so (an empty name), so its line falls back to the artist instead of staying blank.
        for (t in tracks) if (t.id !in found && t.id !in told) found[t.id] = ""
        publish()
    }

    /**
     * YouTube Music's songs and albums, completed with the other sources': a song is added only when no song of the same name is there already,
     * an album only when no album of the same record is (an edition is the same record), so nothing appears twice.
     */
    private fun merged(tracks: List<Track>, albums: List<YtmAlbumRef>, extra: ArtistOtherSources.Found?): Pair<List<Track>, List<YtmAlbumRef>> {
        if (extra == null) return tracks to albums
        val ids = tracks.mapTo(HashSet()) { it.id }
        val names = tracks.mapTo(HashSet()) { norm(it.title) }
        val outTracks = tracks + extra.tracks.filter { it.id !in ids && names.add(norm(it.title)) }
        val refs = albums.mapTo(HashSet()) { it.id }
        val records = albums.mapTo(HashSet()) { com.ikko.aura.reco.AlbumIdentity.recordKey(it.title) }
        val outAlbums = albums + extra.albums.filter { it.id !in refs && records.add(com.ikko.aura.reco.AlbumIdentity.recordKey(it.title)) }
        return outTracks to outAlbums
    }

    /** Loads the page once: asking again while it is there does nothing. */
    fun start() {
        if (started) return
        started = true
        // Already loaded in this run: it is shown as it was, nothing is fetched again; but for « Apparaît sur » when the page was left
        // before it was found.
        if (cached != null) {
            goOn(cached)
            return
        }
        ready?.kept?.let { kept ->
            if (kept.fresh) goOn(kept.page) else renew()
            return
        }
        scope.launch {
            val kept = withContext(Dispatchers.IO) { ArtistPageCache.read(name) }
            if (kept == null) { load(); return@launch }
            readBack = kept.page
            _state.value = kept.page
            if (kept.fresh) goOn(kept.page) else renew()
        }
    }

    /** The same for its discography: a page left while it was being completed used to stay as it was, short of albums. */
    private fun goOn(page: YtmArtistState) {
        if (page.appearsDone && page.albumsDone) return
        scope.launch {
            who = withContext(Dispatchers.IO) { discographies.pageArtist(name) }
            if (!page.appearsDone) findAppearances()
            if (!page.albumsDone) check(page.tracks, page.albums)
        }
    }

    /** The page shown is some days old: it is looked for again behind it, and changes only if something came out since. */
    private fun renew() {
        val aside = CoroutineScope(scope.coroutineContext + YtmClient.door.inBackground)
        aside.launch {
            kotlinx.coroutines.delay(RENEW_AFTER_MS)
            val next = OnlineArtistPage(name, client, discographies, aside, deezer, others, shown = false, known = _state.value)
            next.load()
            // An artist no catalogue knows never has a whole discography: what was found by then is what there is.
            kotlinx.coroutines.withTimeoutOrNull(RENEW_FOR_MS) { next.state.first { !it.loading && (it.failed || (it.albumsDone && it.appearsDone)) } }
            // The lines of the last songs come in a moment after.
            kotlinx.coroutines.delay(SETTLED_MS)
            val found = next.state.value
            if (found.loading || found.failed || (found.tracks.isEmpty() && found.albums.isEmpty())) return@launch
            withContext(Dispatchers.IO) { ArtistPageCache.write(name, found) }
            val known = _state.value.albums.mapTo(HashSet()) { it.id }
            if (found.albums.any { it.id !in known }) _state.value = found
        }
    }

    fun load() {
        started = true
        _state.value = YtmArtistState(name = name)
        scope.launch {
            who = withContext(Dispatchers.IO) { runCatching { discographies.pageArtist(name) }.getOrDefault(name) }
            val name = who
            // Looked up while the source answers, not after it.
            discographies.prefetch(scope, name)
            // Whether a source did not answer: nothing found then says nothing of the artist.
            val silent = java.util.concurrent.atomic.AtomicBoolean(false)
            val result = com.ikko.aura.util.runCatchingCancellable {
                withContext(Dispatchers.IO) {
                    coroutineScope {
                        val songs = async { com.ikko.aura.util.runCatchingCancellable { client.artistSongs(name) }.onFailure { silent.set(true) }.getOrDefault(emptyList()) }
                        val albums = async { com.ikko.aura.util.runCatchingCancellable { client.artistAlbums(name) }.onFailure { silent.set(true) }.getOrDefault(emptyList()) }
                        val more = async { others?.let { com.ikko.aura.util.runCatchingCancellable { it.of(name) }.getOrNull() } }
                        // Asked with the page, and not waited for longer than a moment: the lines come with the rows or a little after.
                        val byTitle = async { kotlinx.coroutines.withTimeoutOrNull(3500) { deezerSubtitles { songs.await().take(8) } } ?: emptyMap() }
                        Pair(Triple(songs.await(), albums.await(), byTitle.await()), more.await())
                    }
                }
            }.getOrNull()
            val found = result?.first
            val extra = result?.second
            if (found == null || (found.first.isEmpty() && found.second.isEmpty() && extra?.tracks.isNullOrEmpty() && extra?.albums.isNullOrEmpty())) {
                _state.value = YtmArtistState(loading = false, failed = result == null || silent.get(), name = this@OnlineArtistPage.name)
            } else {
                val (tracks, albums) = merged(found.first.map(YtmLibrary::trackOf), found.second, extra)
                // Found one by one the last time: not to be searched for again.
                val here = albums.mapTo(HashSet()) { com.ikko.aura.reco.TrackIdentity.baseKey(it.title) }
                present(tracks, albums + known?.albums.orEmpty().filter { com.ikko.aura.reco.TrackIdentity.baseKey(it.title) !in here }, found.third)
            }
        }
    }

    private companion object {
        /** At most this many albums of others are opened to check they credit the artist. */
        const val MAX_APPEARANCE_CANDIDATES = 8

        /** What the rest of the page keeps of the source's credit (see YtmDoor.turn): the artist's own albums first, then the songs' albums. */
        const val APPEARANCES_SPARE = 20
        const val ALBUM_NAMES_SPARE = 10
        /** At most this many searches for what MusicBrainz alone lists. */
        const val MAX_APPEARANCE_SEARCHES = 15
        const val APPEARANCES_AFTER_MS = 2_000L
        const val MAX_OPENED_BESIDE_LIST = 3
        /** A page that has not changed for this long is written down. */
        const val SETTLED_MS = 1_500L
        const val RENEW_AFTER_MS = 3_000L
        const val RENEW_FOR_MS = 60_000L
        val ASIDE = Regex("\\s*[(\\[].*?[)\\]]")
        val AFTER_DASH = Regex("\\s+-\\s+.*$")
    }
}

/**
 * The artists the catalogue gives as close to [name], closest first. The catalogue may hold several sheets for one name (an "Adela" with no
 * relations next to the "ADÉLA" that has them): each sheet whose name matches is tried, in the order of the search, and the first with
 * close artists wins. Empty when the catalogue knows none.
 */
internal suspend fun similarArtistsOf(deezer: com.ikko.aura.data.deezer.DeezerClient, name: String): List<SimilarArtist> {
    val key = com.ikko.aura.reco.ArtistNames.primaryKey(name)
    val sheets = com.ikko.aura.util.runCatchingCancellable { deezer.searchArtist(name, 8) }.getOrDefault(emptyList())
        .filter { com.ikko.aura.reco.ArtistNames.primaryKey(it.name) == key }
        // Prefer the most followed exact-name sheet first so an obscure homonym never hijacks similar artists.
        .sortedByDescending { it.nbFan }
        .take(3)
    for (sheet in sheets) {
        kotlin.coroutines.coroutineContext.ensureActive()
        val raw = com.ikko.aura.util.runCatchingCancellable { deezer.getRelatedArtists(sheet.id, 20) }.getOrDefault(emptyList())
            .filter {
                com.ikko.aura.reco.ArtistNames.primaryKey(it.name) != key &&
                    !com.ikko.aura.reco.Eligibility.isJunkArtist(it.name)
            }
        val established = raw.filter { it.nbFan >= 500 }.ifEmpty { raw }
        if (established.isNotEmpty()) return established.map { SimilarArtist(it.name, it.pictureXl) }
    }
    return emptyList()
}
