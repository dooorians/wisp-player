package com.ikko.aura.reco.authority

import com.ikko.aura.data.deezer.DeezerClient
import com.ikko.aura.data.musicbrainz.MusicBrainzClient
import com.ikko.aura.data.model.Track
import com.ikko.aura.reco.ArtistNames
import com.ikko.aura.reco.TrackIdentity
import com.ikko.aura.source.ytm.YtmAlbumRef
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

enum class ReleaseType { ALBUM, SINGLE, EP }

/** One release of an artist: its title, what it is, the year it came out and its cover (null when only MusicBrainz knows it). */
class Release(val title: String, val type: ReleaseType, val year: Int, val cover: String?)

/** What an artist really released, by title: Deezer's and MusicBrainz's lists for the artist that Last.fm, Deezer and MusicBrainz agree on. */
/**
 * What MusicBrainz says of the releases of others an artist appears on: those « Apparaît sur » keeps ([kept]), and the titles (as
 * [TrackIdentity.titleKey]) of those it files as what the section leaves out ([rejected]: commercial compilations, DJ mixes), so that the
 * same album found elsewhere goes too.
 */
class AppearanceList(val kept: List<com.ikko.aura.data.musicbrainz.MusicBrainzAppearance>, val rejected: Set<String>)

class Discography(val artist: DisambiguatedArtist, val releases: List<Release>) {
    private val byKey: Map<String, Release> = LinkedHashMap<String, Release>().also { m ->
        releases.forEach { r ->
            TrackIdentity.titleKey(r.title).takeIf { it.isNotEmpty() }?.let { m.putIfAbsent(it, r) }
            TrackIdentity.baseKey(r.title).takeIf { it.isNotEmpty() }?.let { m.putIfAbsent(it, r) }
        }
    }

    fun find(title: String): Release? = byKey[TrackIdentity.titleKey(title)] ?: byKey[TrackIdentity.baseKey(title)]
    fun typeOf(title: String): ReleaseType? = find(title)?.type
    fun yearOf(title: String): Int = find(title)?.year ?: 0
}

/** A page of an artist once checked: only what is theirs, the type and the year of each release (by the album's id). */
class VerifiedPage(
    val tracks: List<Track>,
    val albums: List<YtmAlbumRef>,
    val types: Map<String, ReleaseType>,
    val years: Map<String, Int> = emptyMap(),
)

/**
 * Before a page shows an artist's songs, singles and albums, they are checked against the discography of the right artist: a search
 * by name answers with namesakes ("Ariana" and "Ariana Grande") and with covers, and none of that is theirs.
 */
@Singleton
class ArtistDiscographies @Inject constructor(
    private val authority: ArtistAuthority,
    private val deezer: DeezerClient,
    private val mb: MusicBrainzClient,
    private val verifier: DiscographyVerifier,
    private val ytm: com.ikko.aura.source.ytm.YtmClient,
) {
    private class Entry(val discography: Discography?)
    private val cache = ConcurrentHashMap<String, Entry>()
    private val inFlight = ConcurrentHashMap<String, CompletableDeferred<Discography?>>()

    /** The artist's discography, or null when the artist cannot be told from a namesake (then nothing is verified, and nothing is invented). */
    suspend fun of(name: String): Discography? {
        val asked = pageArtist(name)
        val key = ArtistNames.key(asked)
        if (key.isEmpty()) return null
        cache[key]?.let { return it.discography }
        // One lookup at a time for one artist: the page asks as it opens and again when it checks what it found.
        val mine = CompletableDeferred<Discography?>()
        inFlight.putIfAbsent(key, mine)?.let { return it.await() }
        try {
            val answer = runCatching { build(asked, key) }
            // An answer that failed, or that lacks one of the two catalogues (no network, a quota), is not kept: the next opening asks again
            // instead of showing half a discography until the app is restarted. A namesake, or an unknown artist, is kept.
            val found = answer.getOrNull()?.discography
            if (answer.getOrNull()?.whole == true && cache.size < MAX_CACHE) cache[key] = Entry(found)
            mine.complete(found)
            return found
        } finally {
            if (!mine.isCompleted) mine.complete(null)
            inFlight.remove(key)
        }
    }

    private val pageArtists = ConcurrentHashMap<String, String>()

    /**
     * The one artist a page named [name] is about. A name with "&", "and" or a comma is either an artist called that ("Royal & the Serpent",
     * "Tyler, The Creator") or a credit line ("Benny Blanco, Selena Gomez"): the catalogue says which. Cut without asking, the first ones
     * had an empty page, or that of a stranger called "Royal" or "Tyler".
     */
    suspend fun pageArtist(name: String): String {
        val asked = ArtistNames.askName(name).trim()
        if (!ArtistNames.namesSeveral(asked)) return asked
        pageArtists[asked]?.let { return it }
        var answered = true
        val leading = ArtistNames.leading(asked)
        for (candidate in leading.dropLast(1).take(MAX_LEADING)) {
            val found = runCatching { deezer.searchArtist(candidate, 5) }.getOrDefault(emptyList())
            if (found.isEmpty()) { answered = false; continue }
            val key = ArtistNames.key(candidate)
            if (found.any { ArtistNames.compatible(ArtistNames.key(it.name), key) }) return candidate.also { pageArtists[asked] = it }
        }
        val first = leading.last()
        if (answered) return first.also { pageArtists[asked] = it }
        // No answer: "... the Serpent", "..., The Creator" end like the name of one artist.
        return leading.firstOrNull { THE_LAST.containsMatchIn(it) } ?: first
    }

    /**
     * The release groups of other artists [name] appears on, as « Apparaît sur » keeps them (albums, EPs, singles, soundtracks; no
     * commercial compilation, no DJ mix). Null when the artist is not known to MusicBrainz: the page then sorts by titles alone.
     */
    suspend fun appearances(name: String): AppearanceList? {
        val mbid = of(name)?.artist?.mbid?.takeIf { it.isNotBlank() } ?: return null
        val (kept, out) = mb.getArtistAppearances(mbid)
            .filter { AppearsOn.isOtherArtist(name, it.artist) }
            .partition { AppearsOn.keepsByTypes(it.primaryType, it.secondaryTypes) }
        val keptTitles = kept.mapTo(HashSet()) { TrackIdentity.titleKey(it.title) }
        return AppearanceList(kept, out.mapTo(HashSet()) { TrackIdentity.titleKey(it.title) } - keptTitles)
    }

    /** Starts the lookup of an artist's discography at once, in the background: what a page checks its findings against is ready when it needs it. */
    fun prefetch(scope: CoroutineScope, name: String) {
        scope.launch(Dispatchers.IO) { runCatching { of(name) } }
    }

    /** At once, with no network: what the name alone allows (the artist is one of the credits, not a name that merely contains theirs). */
    fun byName(name: String, tracks: List<Track>, albums: List<YtmAlbumRef>): Pair<List<Track>, List<YtmAlbumRef>> {
        val who = ArtistNames.askName(name)
        return tracks.filter { isOf(who, it.artist, it.title) } to albums.filter { isOf(who, it.artist, "") }
    }

    /** [whole]: both catalogues that know the artist answered. */
    private class Built(val discography: Discography?, val whole: Boolean)

    private suspend fun build(asked: String, key: String): Built {
        val artist = authority.resolve(asked) ?: return Built(null, true)
        // The artist found must be the one asked for, by name: "Ariana" is not "Ariana Grande".
        if (!ArtistNames.compatible(artist.canonicalKey, key)) return Built(null, true)
        var whole = true
        val raw = ArrayList<Release>()
        fun yearOf(date: String?) = date?.take(4)?.toIntOrNull() ?: 0
        artist.deezerId?.takeIf { it > 0 }?.let { id ->
            com.ikko.aura.util.runCatchingCancellable { deezer.artistReleasesOrThrow(id) }.onFailure { whole = false }.getOrDefault(emptyList()).forEach { a ->
                val type = when (a.type) { "ep" -> ReleaseType.EP; "single" -> ReleaseType.SINGLE; else -> ReleaseType.ALBUM }
                raw += Release(a.title, type, yearOf(a.releaseDate), a.cover.takeIf { it.isNotBlank() })
            }
        }
        artist.mbid?.takeIf { it.isNotBlank() }?.let { mbid ->
            com.ikko.aura.util.runCatchingCancellable { mb.releaseGroupsOrThrow(mbid) }.onFailure { whole = false }.getOrDefault(emptyList()).forEach { rg ->
                val type = when (rg.primaryType) { "Album" -> ReleaseType.ALBUM; "EP" -> ReleaseType.EP; "Single" -> ReleaseType.SINGLE; else -> null }
                if (type != null) raw += Release(rg.title, type, yearOf(rg.firstReleaseDate), null)
            }
        }
        val releases = mergeReleases(raw)
        return Built(if (releases.isEmpty()) null else Discography(artist, releases), whole)
    }

    /**
     * [tracks] and [albums] a search by [name] answered with, kept to what is the artist's: first by name (the artist must be one of the
     * credits, not a name that merely holds theirs), then by the discography when the artist is known. When the discography leaves
     * nothing, what the name allowed stays: a page is never emptied by a catalogue that does not know the artist yet. And when it knows most
     * of the albums, there is no namesake among them: the few it lacks (a new release, a live) are the artist's too, and stay.
     */
    suspend fun verify(name: String, tracks: List<Track>, albums: List<YtmAlbumRef>): VerifiedPage {
        val (byName, albumsByName) = byName(name, tracks, albums)
        val d = of(name) ?: return VerifiedPage(byName, albumsByName, emptyMap())
        val keptAlbums = albumsByName.filter { d.typeOf(it.title) != null }
        val keptTracks = byName.filter { t -> verifier.isOfficialTrackAndRelease(d.artist, t.title, realAlbum(t.album)) }
        val finalAlbums = if (oneArtist(keptAlbums.size, albumsByName.size)) albumsByName else keptAlbums
        val types = finalAlbums.mapNotNull { a -> d.typeOf(a.title)?.let { a.id to it } }.toMap()
        val years = finalAlbums.mapNotNull { a -> d.yearOf(a.title).takeIf { it > 0 }?.let { a.id to it } }.toMap()
        return VerifiedPage(keptTracks.ifEmpty { byName }, finalAlbums, types, years)
    }

    /** What a page lacked of the real discography, found on the source afterwards: albums, with their type and their year. */
    class Completion(val albums: List<YtmAlbumRef>, val types: Map<String, ReleaseType>, val years: Map<String, Int>)

    /**
     * The albums an artist's page lacks (by [shown]), found on the source and given to [onFound] as they are: the page is the artist's whole
     * discography, not what a search gave. False when it could not be looked for to the end: the page asks again when it is opened again.
     */
    suspend fun completion(name: String, shown: Collection<YtmAlbumRef>, onFound: (Completion) -> Unit): Boolean {
        val d = of(name) ?: return false
        return missingOnSource(d, pageArtist(name), shown.map { it.title }) { found ->
            onFound(
                Completion(
                    found,
                    found.mapNotNull { a -> d.typeOf(a.title)?.let { a.id to it } }.toMap(),
                    found.mapNotNull { a -> d.yearOf(a.title).takeIf { it > 0 }?.let { a.id to it } }.toMap(),
                ),
            )
        }
    }

    /**
     * The releases of [d] that none of [haveTitles] is, found on YouTube Music: albums first, then EPs and singles, the most recent first
     * within each, those with no known cover last. One search often lists several of them: each is looked for only if no other search
     * brought it. A release the source does not have is left out: it could not be played.
     */
    private suspend fun missingOnSource(d: Discography, artist: String, haveTitles: Collection<String>, onFound: (List<YtmAlbumRef>) -> Unit): Boolean {
        if (!ytm.isEnabled()) return false
        val have = haveTitles.flatMapTo(HashSet()) { listOf(TrackIdentity.titleKey(it), TrackIdentity.baseKey(it)) }
        val wanted = missingFrom(d.releases.filterNot { verifier.isKnownCompilationOrPlaylist(it.title) }, have)
        if (wanted.isEmpty()) return true
        val left = ConcurrentHashMap(wanted.associateBy { TrackIdentity.baseKey(it.title) })
        val whole = java.util.concurrent.atomic.AtomicBoolean(true)
        fun take(answer: List<YtmAlbumRef>) {
            val found = answer.mapNotNull { a ->
                if (!ArtistNames.isCredited(artist, a.artist)) return@mapNotNull null
                left.remove(TrackIdentity.baseKey(a.title))?.let { YtmAlbumRef(a.id, it.title, artist, it.cover ?: a.thumbnailUrl) }
            }
            if (found.isNotEmpty()) onFound(found)
        }
        // The artist's own page on the source lists them all in a few answers; what it does not have is searched for only for the first ones.
        val page = if (wanted.size <= FEW_MISSING) null else {
            com.ikko.aura.source.ytm.YtmClient.door.turn()
            kotlinx.coroutines.withContext(Dispatchers.IO) { com.ikko.aura.util.runCatchingCancellable { ytm.releasesOf(artist) }.getOrNull() }
        }
        if (!page.isNullOrEmpty()) take(page)
        val searched = wanted.filter { left.containsKey(TrackIdentity.baseKey(it.title)) }.let { if (page.isNullOrEmpty()) it else it.take(FEW_MISSING) }
        val gate = Semaphore(3)
        val pendingLock = Any()
        val pendingFound = ArrayList<YtmAlbumRef>()
        fun collect(answer: List<YtmAlbumRef>) {
            val found = answer.mapNotNull { a ->
                if (!ArtistNames.isCredited(artist, a.artist)) return@mapNotNull null
                left.remove(TrackIdentity.baseKey(a.title))?.let { YtmAlbumRef(a.id, it.title, artist, it.cover ?: a.thumbnailUrl) }
            }
            if (found.isEmpty()) return
            val flush: List<YtmAlbumRef>? = synchronized(pendingLock) {
                pendingFound.addAll(found)
                if (pendingFound.size >= 4) ArrayList(pendingFound).also { pendingFound.clear() } else null
            }
            if (flush != null) onFound(flush)
        }
        coroutineScope {
            searched.map { r ->
                async(Dispatchers.IO) {
                    gate.withPermit {
                        if (!left.containsKey(TrackIdentity.baseKey(r.title)) || !whole.get()) return@withPermit
                        com.ikko.aura.source.ytm.YtmClient.door.turn()
                        val answer = com.ikko.aura.util.runCatchingCancellable { ytm.searchAlbums("${r.title} $artist") }.onFailure { whole.set(false) }.getOrDefault(emptyList())
                        collect(answer)
                    }
                }
            }.awaitAll()
        }
        val remaining = synchronized(pendingLock) { ArrayList(pendingFound).also { pendingFound.clear() } }
        if (remaining.isNotEmpty()) onFound(remaining)
        return whole.get()
    }

    private fun realAlbum(album: String): String? =
        album.trim().takeIf { it.isNotEmpty() && !it.equals("YouTube Music", true) && !it.equals("JioSaavn", true) && ':' !in it }

    companion object {
        private const val FEW_MISSING = 3

        /**
         * One release for what the catalogues list several times: a single and the album of the same name, the editions of an album
         * ("(Deluxe)", a reissue). The fullest kind is kept (album, then EP, then single), under its plain title, with its own date: the
         * album's, not the single that came before it ("thank u, next" the song is 2018, the album 2019); between two editions of the same
         * kind, the first one's. The most recent first.
         */
        fun mergeReleases(raw: List<Release>): List<Release> {
            val byTitle = LinkedHashMap<String, Release>()
            for (r in raw) {
                val k = TrackIdentity.baseKey(r.title)
                if (k.isEmpty()) continue
                val old = byTitle[k]
                byTitle[k] = if (old == null) r else {
                    val better = r.type.ordinal < old.type.ordinal
                    Release(
                        // The plain title, not the one of an edition.
                        title = if (better || (r.type == old.type && r.title.length < old.title.length)) r.title else old.title,
                        type = if (better) r.type else old.type,
                        year = when {
                            better -> r.year.takeIf { it > 0 } ?: old.year
                            r.type == old.type -> listOf(old.year, r.year).filter { it > 0 }.minOrNull() ?: 0
                            else -> old.year.takeIf { it > 0 } ?: r.year
                        },
                        cover = if (better && r.cover != null) r.cover else old.cover ?: r.cover,
                    )
                }
            }
            return byTitle.values.sortedByDescending { it.year }
        }

        private const val MAX_CACHE = 200
        private const val MAX_MISSING = 60
        private const val MAX_LEADING = 3
        private val THE_LAST = Regex("(?i)(?:,|&|\\+|\\band|\\bet)\\s+the\\s+[^,&+]+$")

        /** Whether what an artist's search gave is one artist's: nothing of it known (no way to tell), or most of it. */
        internal fun oneArtist(known: Int, all: Int): Boolean = known == 0 || known * 3 >= all * 2

        internal fun missingFrom(releases: List<Release>, have: Set<String>): List<Release> =
            releases.filter { TrackIdentity.titleKey(it.title) !in have && TrackIdentity.baseKey(it.title) !in have && TrackIdentity.baseKey(it.title).isNotEmpty() }
                .distinctBy { TrackIdentity.baseKey(it.title) }
                .sortedWith(compareBy<Release> { it.cover == null }.thenBy { it.type.ordinal }.thenByDescending { it.year })
                .take(MAX_MISSING)

        /** Whether the artist [who] is among the first credits of a song or an album: not a name that only contains theirs. */
        private fun isOf(who: String, artist: String, title: String): Boolean = ArtistNames.isCredited(who, artist, title, first = 3)
    }
}
