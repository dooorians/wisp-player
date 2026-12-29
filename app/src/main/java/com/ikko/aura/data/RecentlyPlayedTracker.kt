package com.ikko.aura.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.flow.first

/**
 * The session's "recently played albums" ordering, and the durable play counts behind it.
 *
 * The ordering is in memory on purpose: it answers "what have you just been listening to", and
 * that question resets when you put the phone down. The counts are in Room, because the question
 * Home's "Redécouvrir" row asks — what have you *not* been listening to — cannot be answered from
 * one session at all.
 */
@Singleton
class RecentlyPlayedTracker @Inject constructor(
    private val albumPlaysDao: AlbumPlaysDao,
    @param:ApplicationContext private val context: Context,
) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _recentAlbumIds = MutableStateFlow<List<Long>>(emptyList())
    val recentAlbumIds: StateFlow<List<Long>> = _recentAlbumIds.asStateFlow()

    private val _seeded = MutableStateFlow(false)
    /** True once the albums played before this launch have been read back from disk (see init): until then [recentAlbumIds] is not the listener's. */
    val seeded: StateFlow<Boolean> = _seeded.asStateFlow()

    /** [recentAlbumIds] from the moment they are the listener's: nothing before the read from disk has come back. */
    val seededAlbumIds: kotlinx.coroutines.flow.Flow<List<Long>> =
        kotlinx.coroutines.flow.combine(_seeded, _recentAlbumIds) { ready, ids -> if (ready) ids else null }
            .filterNotNull()

    /**
     * The tracks themselves, most recent first — what Home's "écoutés récemment" is a list of.
     *
     * Kept in the settings store as one ordered string rather than in a table: it is a short list read
     * whole and written whole, and the order is the whole point, which a set of ids cannot keep.
     */
    private val trackKey = stringPreferencesKey("recent_track_ids")
    val recentTrackIds: StateFlow<List<String>> = context.settingsDataStore.data
        .map { prefs -> prefs[trackKey]?.split('\u0000')?.filter { it.isNotEmpty() } ?: emptyList() }
        .stateIn(scope, SharingStarted.Eagerly, emptyList())

    /** Every album's running play count, for Home's "Redécouvrir" row. */
    val playCounts: Flow<List<AlbumPlayEntity>> = albumPlaysDao.observeAll()

    /**
     * The albums whose page was opened (this launch): only those become recents when one of their songs is heard. A song heard from the radio,
     * the recommendations or the list of all songs counts in the plays, not in the recents.
     */
    private val opened: MutableSet<Long> = java.util.concurrent.ConcurrentHashMap.newKeySet()

    /** Home's recents as they were, kept in the settings store (the order is the point): what was opened and heard, most recent first. */
    private val albumKey = stringPreferencesKey("recent_album_ids")
    private val shortcutKey = stringPreferencesKey("recent_shortcut_keys")
    private val pinnedKey = stringPreferencesKey("pinned_shortcut_keys")
    private val cardsKey = stringPreferencesKey("home_shortcut_cards")

    private val _recentShortcuts = MutableStateFlow<List<String>>(emptyList())
    /** Multi-type Home shortcuts (albums, playlists, artists), most recent first. */
    val recentShortcuts: StateFlow<List<String>> = _recentShortcuts.asStateFlow()

    private val _pinnedShortcuts = MutableStateFlow<List<String>>(emptyList())
    /** User-pinned Home shortcuts (up to [MAX_PINNED]), kept in pin order ahead of recents. */
    val pinnedShortcuts: StateFlow<List<String>> = _pinnedShortcuts.asStateFlow()

    init {
        // Seeded from disk so "écoutés récemment" is not empty every time the app is opened. The session's own recents always win: if
        // anything has already been recorded by the time this read comes back, the seed is dropped rather than pushed in front of it.
        // Before the recents were kept (no key yet), the albums played last stand in for them, once.
        scope.launch {
            val prefs = runCatching { context.settingsDataStore.data.first() }.getOrNull()
            val kept = prefs?.get(albumKey)
            val stored = if (kept != null) {
                kept.split(',').mapNotNull { it.toLongOrNull() }
            } else {
                runCatching { albumPlaysDao.recentAlbumIds(MAX_ENTRIES) }.getOrDefault(emptyList())
            }
            if (stored.isNotEmpty()) {
                _recentAlbumIds.update { current -> current.ifEmpty { stored } }
            }
            val storedShortcuts = prefs?.get(shortcutKey)?.split('\u0000')?.filter { it.isNotEmpty() }.orEmpty()
            val seededShortcuts = storedShortcuts.ifEmpty { stored.map(RecentShortcutKey::album) }
            if (seededShortcuts.isNotEmpty()) {
                _recentShortcuts.update { current -> current.ifEmpty { seededShortcuts } }
            }
            val storedPinned = prefs?.get(pinnedKey)?.split('\u0000')?.filter { it.isNotEmpty() }.orEmpty().take(MAX_PINNED)
            if (storedPinned.isNotEmpty()) {
                _pinnedShortcuts.update { current -> current.ifEmpty { storedPinned } }
            }
            _seeded.value = true
        }
    }

    /** These albums' pages were opened. */
    fun albumsOpened(albumIds: Collection<Long>) {
        albumIds.forEach { if (it != 0L) opened += it }
    }

    /** One of [albumId]'s songs was heard and its page was opened: it goes first in Home's recents. */
    fun recordRecent(albumId: Long, requireOpened: Boolean = true) {
        if (albumId == 0L || (requireOpened && albumId !in opened)) return
        val next = _recentAlbumIds.updateAndGet { current -> (listOf(albumId) + current.filterNot { it == albumId }).take(MAX_ENTRIES) }
        scope.launch { runCatching { context.settingsDataStore.edit { it[albumKey] = next.joinToString(",") } } }
    }

    /** Promotes [key] (album, playlist, or artist) to the front of Home's recent shortcuts. */
    fun recordShortcut(key: String) {
        if (key.isEmpty()) return
        val next = _recentShortcuts.updateAndGet { current -> (listOf(key) + current.filterNot { it == key }).take(MAX_ENTRIES) }
        scope.launch { runCatching { context.settingsDataStore.edit { it[shortcutKey] = next.joinToString("\u0000") } } }
        RecentShortcutKey.albumIdOf(key)?.let { recordRecent(it, requireOpened = false) }
    }

    /** Pins or unpins [key] in Home's 4 shortcuts. True when it is now pinned, null when all of them already are and nothing was done. */
    fun togglePin(key: String): Boolean? {
        if (key.isEmpty()) return null
        val current = _pinnedShortcuts.value
        val next = when {
            key in current -> current - key
            current.size >= MAX_PINNED -> return null
            else -> current + key
        }
        _pinnedShortcuts.value = next
        scope.launch { runCatching { context.settingsDataStore.edit { it[pinnedKey] = next.joinToString("\u0000") } } }
        return key in next
    }

    /** The four shortcuts as Home last showed them (see [com.ikko.aura.data.home.HomeShortcuts.encode]), for its first frame at the next launch. */
    suspend fun savedShortcutCards(): String? = runCatching { context.settingsDataStore.data.first()[cardsKey] }.getOrNull()

    suspend fun saveShortcutCards(text: String) { runCatching { context.settingsDataStore.edit { it[cardsKey] = text } } }

    /** Remembers a track as the latest thing played, and its album with it. */
    fun recordPlayed(albumId: Long, trackId: String? = null) {
        if (!trackId.isNullOrEmpty()) {
            scope.launch {
                runCatching {
                    context.settingsDataStore.edit { prefs ->
                        val current = prefs[trackKey]?.split('\u0000')?.filter { it.isNotEmpty() }.orEmpty()
                        // Separated by a character a media id cannot contain, so an id with a comma in it
                        // cannot split one entry into two.
                        prefs[trackKey] = (listOf(trackId) + current.filterNot { it == trackId })
                            .take(MAX_ENTRIES)
                            .joinToString("\u0000")
                    }
                }
            }
        }
        // 0 is "no album"; streamed albums have negative ids of their own.
        if (albumId == 0L) return
        // The albums played last, which the other pages go by. Home's shortcuts wait for a real listen (see RecentListenGate, recordShortcut).
        recordRecent(albumId)
        // Best effort and deliberately not awaited: this is called from a player callback, and a
        // play that fails to be counted is worth less than a track change that stutters.
        scope.launch { runCatching { albumPlaysDao.record(albumId, System.currentTimeMillis()) } }
    }

    companion object {
        private const val MAX_ENTRIES = 20
        const val MAX_PINNED = 4
    }
}

/** Stable string keys for Home's 4 multi-type shortcuts (albums, playlists, artists). */
object RecentShortcutKey {
    const val ALBUM_PREFIX = "album:"
    const val PLAYLIST_PREFIX = "playlist:"
    const val ARTIST_PREFIX = "artist:"

    /** Resolved to the album of the song playing: an album page's queue, whatever the source of its songs. */
    const val ALBUM_OF_TRACK = "album:@track"

    /** Resolved to the album of the song chosen, and to it alone: a song touched in a list where the next ones are of other albums. */
    const val ALBUM_OF_START = "album:@start"

    fun album(id: Long): String = "$ALBUM_PREFIX$id"
    fun playlist(id: Long): String = "$PLAYLIST_PREFIX$id"
    fun artist(name: String): String = "$ARTIST_PREFIX${name.trim()}"

    fun albumIdOf(key: String): Long? =
        if (key.startsWith(ALBUM_PREFIX)) key.removePrefix(ALBUM_PREFIX).toLongOrNull() else null

    fun playlistIdOf(key: String): Long? =
        if (key.startsWith(PLAYLIST_PREFIX)) key.removePrefix(PLAYLIST_PREFIX).toLongOrNull() else null

    fun artistNameOf(key: String): String? =
        if (key.startsWith(ARTIST_PREFIX)) key.removePrefix(ARTIST_PREFIX).takeIf { it.isNotBlank() } else null
}

/**
 * Decides when a shortcut has really been listened to, and may join Home's four: [thresholdMs] of music from it, or a second of its songs heard
 * for [secondSongMs]. A song tried for a moment, songs skipped one after the other and what the automatic playback adds do not count.
 */
internal class RecentListenGate(
    private val thresholdMs: Long = THRESHOLD_MS,
    private val secondSongMs: Long = SECOND_SONG_MS,
) {
    private var activeKey: String? = null
    private var trackId: String? = null
    private var songs = 0
    private var heardMs = 0L
    private var songMs = 0L
    private var lastTickAtMs = 0L
    private var wasPlaying = false
    private var promoted = false

    /** [songId] of the shortcut [key] is the one playing now; null, or a song the automatic playback added, and nothing is listened to from Home. */
    fun onSong(key: String?, songId: String?, nowMs: Long, isAutoplay: Boolean) {
        if (isAutoplay || key.isNullOrBlank() || songId.isNullOrBlank()) return reset()
        if (key != activeKey) {
            reset()
            activeKey = key
            lastTickAtMs = nowMs
        } else {
            count(nowMs)
        }
        if (songId != trackId) {
            trackId = songId
            songs++
            songMs = 0L
        }
    }

    /**
     * Called as often as the position is read (every few seconds with the screen off): what went by since the last time counts if the music was
     * playing then. The key, once, when it has been listened to.
     */
    fun onTick(isPlaying: Boolean, nowMs: Long): String? {
        val key = activeKey ?: return null
        count(nowMs)
        wasPlaying = isPlaying
        if (promoted || (heardMs < thresholdMs && (songs < 2 || songMs < secondSongMs))) return null
        promoted = true
        return key
    }

    private fun count(nowMs: Long) {
        if (wasPlaying) {
            val gone = (nowMs - lastTickAtMs).coerceAtLeast(0L)
            heardMs += gone
            songMs += gone
        }
        lastTickAtMs = nowMs
    }

    fun reset() {
        activeKey = null
        trackId = null
        songs = 0
        heardMs = 0L
        songMs = 0L
        wasPlaying = false
        promoted = false
    }

    companion object {
        const val THRESHOLD_MS = 25_000L
        const val SECOND_SONG_MS = 5_000L
    }
}
