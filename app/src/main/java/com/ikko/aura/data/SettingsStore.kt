package com.ikko.aura.data

import android.content.Context
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/** Shared with [FavoritesStore]: one store for everything small the app has to remember. */
// A corrupted file is replaced by empty settings (every one at its default) instead of failing every read.
internal val Context.settingsDataStore by preferencesDataStore(
    name = "aura_settings",
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
)

enum class AlbumLayoutMode(private val labelFr: String, private val labelEn: String) {
    GRID_2("Grille 2 colonnes", "2-column grid"),
    GRID_3("Grille 3 colonnes", "3-column grid"),
    LIST("Liste", "List"),
    ;

    val label: String get() = com.ikko.aura.i18n.tr(labelFr, labelEn)
}

enum class TrackLayoutMode(private val labelFr: String, private val labelEn: String) {
    LIST("Liste", "List"),
    GRID_2("Grille 2 colonnes", "2-column grid"),
    ;

    val label: String get() = com.ikko.aura.i18n.tr(labelFr, labelEn)
}

/** The artists' page: one artist a row, two columns, or three columns (matching albums). */
enum class ArtistLayoutMode(private val labelFr: String, private val labelEn: String) {
    LIST("Liste", "List"),
    GRID_2("Grille 2 colonnes", "2-column grid"),
    GRID_3("Grille 3 colonnes", "3-column grid"),
    ;

    val label: String get() = com.ikko.aura.i18n.tr(labelFr, labelEn)
}

/** Preferred streaming audio quality across online sources (YTM, Hi-Fi, Extensions). */
enum class StreamQuality(private val labelFr: String, private val labelEn: String) {
    AUTO("Auto", "Auto"),
    HIGH("Haute", "High"),
    STANDARD("Économie", "Data Saver"),
    LOSSLESS("Lossless", "Lossless"),
    ;

    val label: String get() = com.ikko.aura.i18n.tr(labelFr, labelEn)
}

@Singleton
class SettingsStore @Inject constructor(
    @param:ApplicationContext private val context: Context,
) {
    private val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO)
    private val albumLayoutKey = stringPreferencesKey("library_album_layout")
    private val trackLayoutKey = stringPreferencesKey("library_track_layout")
    private val artistLayoutKey = stringPreferencesKey("library_artist_layout")
    private val playlistLayoutKey = stringPreferencesKey("library_playlist_layout")
    private val onlineLyricsKey = booleanPreferencesKey("online_lyrics")
    private val automixKey = booleanPreferencesKey("automix")
    private val smoothSkipKey = booleanPreferencesKey("smooth_skip")
    private val smoothSkipSecondsKey = intPreferencesKey("smooth_skip_seconds")
    private val ytmKey = booleanPreferencesKey("ytm_enabled")
    private val hifiKey = booleanPreferencesKey("hifi_enabled")
    private val jioSaavnKey = booleanPreferencesKey("jiosaavn_enabled")
    private val hifiUrlKey = stringPreferencesKey("hifi_instance_url")
    private val streamQualityKey = stringPreferencesKey("stream_quality")
    private val trimSilenceKey = booleanPreferencesKey("trimSilenceEnabled")
    private val profileImageUriKey = stringPreferencesKey("profile_image_uri")
    private val profileFirstNameKey = stringPreferencesKey("profile_first_name")
    private val amoledBackgroundKey = booleanPreferencesKey("amoled_background")
    private val shuffleKey = booleanPreferencesKey("playback_shuffle_enabled")
    private val appLanguageKey = stringPreferencesKey("app_language")

    /**
     * One setting, read from the shared DataStore, emitting only when its own value changes. The store re-emits every
     * mapped value on any write to the file — the queue snapshot included, every few seconds while music plays — and
     * without this each write woke every collector: the queue writer (which then wrote again, a loop for as long as
     * music played), the library re-sort, the Home widgets.
     */
    private fun <T> setting(read: (Preferences) -> T): Flow<T> = context.settingsDataStore.data.orEmptyOnReadError().map(read).distinctUntilChanged()

    val profileImageUri = setting { prefs -> prefs[profileImageUriKey] }
    val profileFirstName = setting { prefs -> prefs[profileFirstNameKey].orEmpty() }
    val amoledBackgroundEnabled = setting { prefs -> prefs[amoledBackgroundKey] ?: false }
    val shuffleEnabled = setting { prefs -> prefs[shuffleKey] ?: false }
    val appLanguage = setting { prefs -> com.ikko.aura.i18n.AppLanguage.fromCode(prefs[appLanguageKey]) }

    suspend fun setAppLanguage(language: com.ikko.aura.i18n.AppLanguage) {
        context.settingsDataStore.edit { it[appLanguageKey] = language.code }
    }

    /**
     * How Home and Bibliothèque are told apart: with a button beside the mini player (true, the default: the switch is
     * immediate), or without one — the player at its full width and the two pages swiped between (false).
     */
    val pageSwitchButton = setting { prefs -> prefs[booleanPreferencesKey("nav_page_switch_button")] ?: true }

    /**
     * The mini player: the docked black bar (false, the default) or the floating pastille of liquid glass it used to be
     * (true). Only its look and place change: the player opens from it in the same way.
     */
    val miniPlayerGlass = setting { prefs -> prefs[booleanPreferencesKey("mini_player_glass")] ?: false }

    /** The Home cards' order (ids, comma-separated; the ones not listed follow in their usual order) and the hidden ones. */
    val homeCardOrder = setting { prefs -> prefs[stringPreferencesKey("home_card_order")].orEmpty().split(',').filter { it.isNotBlank() } }
    val homeCardHidden = setting { prefs -> prefs[stringPreferencesKey("home_card_hidden")].orEmpty().split(',').filter { it.isNotBlank() }.toSet() }

    /** What the listener put in the two cards at the top of Home (see [com.ikko.aura.data.home.HomePicks]). */
    val homePicks = setting { prefs -> com.ikko.aura.data.home.HomePicks.decode(prefs[stringPreferencesKey("home_picks")]) }

    suspend fun setHomePicks(picks: List<com.ikko.aura.data.home.HomePick?>) {
        context.settingsDataStore.edit { it[stringPreferencesKey("home_picks")] = com.ikko.aura.data.home.HomePicks.encode(picks) }
    }

    /** The Library folders' custom order (ids, comma-separated; missing ids follow in their default order). */
    val libraryFolderOrder = setting { prefs ->
        prefs[stringPreferencesKey("library_folder_order")].orEmpty().split(',').filter { it.isNotBlank() }
    }

    suspend fun setLibraryFolderOrder(order: List<String>) {
        context.settingsDataStore.edit { it[stringPreferencesKey("library_folder_order")] = order.joinToString(",") }
    }

    /** The playlists songs were last added to, most recent first. */
    val recentPlaylistIds = setting { prefs ->
        prefs[stringPreferencesKey("recent_playlists")].orEmpty().split(',').mapNotNull { it.toLongOrNull() }
    }

    suspend fun markPlaylistUsed(id: Long) {
        context.settingsDataStore.edit { prefs ->
            val key = stringPreferencesKey("recent_playlists")
            val now = (listOf(id) + prefs[key].orEmpty().split(',').mapNotNull { it.toLongOrNull() }.filter { it != id }).take(6)
            prefs[key] = now.joinToString(",")
        }
    }

    /** The playlist Aura made for [key] ("Découverte"…) and when it last filled it: `id:atMs`, or null if never. */
    suspend fun autoPlaylist(key: String): Pair<Long, Long>? =
        context.settingsDataStore.data.first()[stringPreferencesKey("auto_playlist_$key")]
            ?.split(':')?.takeIf { it.size == 2 }
            ?.let { (id, at) -> (id.toLongOrNull() ?: return null) to (at.toLongOrNull() ?: return null) }

    /** The ids of every playlist Aura made and fills itself. */
    val autoPlaylistIds = setting { prefs ->
        prefs.asMap().mapNotNullTo(HashSet<Long>()) { (key, value) ->
            if (key.name.startsWith("auto_playlist_")) (value as? String)?.substringBefore(':')?.toLongOrNull() else null
        }
    }

    suspend fun setAutoPlaylist(key: String, playlistId: Long, atMs: Long) {
        context.settingsDataStore.edit { it[stringPreferencesKey("auto_playlist_$key")] = "$playlistId:$atMs" }
    }

    /** Forgets the playlist kept for [key]: it is no longer one. */
    suspend fun clearAutoPlaylist(key: String) {
        context.settingsDataStore.edit { it.remove(stringPreferencesKey("auto_playlist_$key")) }
    }

    suspend fun setProfileImageUri(uri: String?) {
        context.settingsDataStore.edit { prefs ->
            if (uri == null) prefs.remove(profileImageUriKey) else prefs[profileImageUriKey] = uri
        }
    }

    suspend fun setProfileFirstName(name: String) {
        context.settingsDataStore.edit { it[profileFirstNameKey] = name.trim() }
    }

    suspend fun setMiniPlayerGlass(enabled: Boolean) {
        context.settingsDataStore.edit { it[booleanPreferencesKey("mini_player_glass")] = enabled }
    }

    suspend fun setPageSwitchButton(enabled: Boolean) {
        context.settingsDataStore.edit { it[booleanPreferencesKey("nav_page_switch_button")] = enabled }
    }

    suspend fun setAmoledBackgroundEnabled(enabled: Boolean) {
        context.settingsDataStore.edit { it[amoledBackgroundKey] = enabled }
    }

    suspend fun setShuffleEnabled(enabled: Boolean) {
        context.settingsDataStore.edit { it[shuffleKey] = enabled }
    }

    val albumLayoutMode = setting { prefs ->
        prefs[albumLayoutKey]?.let { name ->
            runCatching { AlbumLayoutMode.valueOf(name) }.getOrNull()
        } ?: AlbumLayoutMode.GRID_3
    }

    val trackLayoutMode = setting { prefs ->
        prefs[trackLayoutKey]?.let { name ->
            runCatching { TrackLayoutMode.valueOf(name) }.getOrNull()
        } ?: TrackLayoutMode.GRID_2
    }

    val artistLayoutMode = setting { prefs ->
        prefs[artistLayoutKey]?.let { name ->
            runCatching { ArtistLayoutMode.valueOf(name) }.getOrNull()
        } ?: ArtistLayoutMode.GRID_2
    }
    /** As they are now: a page laid out by them has them at its first frame. */
    val currentArtistLayoutMode: kotlinx.coroutines.flow.StateFlow<ArtistLayoutMode> =
        artistLayoutMode.stateIn(scope, kotlinx.coroutines.flow.SharingStarted.Eagerly, ArtistLayoutMode.GRID_2)
    val currentAlbumLayoutMode: kotlinx.coroutines.flow.StateFlow<AlbumLayoutMode> =
        albumLayoutMode.stateIn(scope, kotlinx.coroutines.flow.SharingStarted.Eagerly, AlbumLayoutMode.GRID_3)

    val playlistLayoutMode = setting { prefs ->
        prefs[playlistLayoutKey]?.let { name ->
            runCatching { AlbumLayoutMode.valueOf(name) }.getOrNull()
        } ?: AlbumLayoutMode.GRID_3
    }
    val currentPlaylistLayoutMode: kotlinx.coroutines.flow.StateFlow<AlbumLayoutMode> =
        playlistLayoutMode.stateIn(scope, kotlinx.coroutines.flow.SharingStarted.Eagerly, AlbumLayoutMode.GRID_3)

    suspend fun setArtistLayoutMode(mode: ArtistLayoutMode) {
        context.settingsDataStore.edit { it[artistLayoutKey] = mode.name }
    }

    suspend fun setPlaylistLayoutMode(mode: AlbumLayoutMode) {
        context.settingsDataStore.edit { it[playlistLayoutKey] = mode.name }
    }

    /** The library's sort (by name, artist or date added), kept across launches. Read as a name: the enum lives with the library's view model. */
    val librarySortName = setting { prefs -> prefs[stringPreferencesKey("library_sort")] }
    val currentLibrarySortName: kotlinx.coroutines.flow.StateFlow<String?> =
        librarySortName.stateIn(scope, kotlinx.coroutines.flow.SharingStarted.Eagerly, null)

    suspend fun setLibrarySortName(name: String) {
        context.settingsDataStore.edit { it[stringPreferencesKey("library_sort")] = name }
    }

    suspend fun setAlbumLayoutMode(mode: AlbumLayoutMode) {
        context.settingsDataStore.edit { it[albumLayoutKey] = mode.name }
    }

    suspend fun setTrackLayoutMode(mode: TrackLayoutMode) {
        context.settingsDataStore.edit { it[trackLayoutKey] = mode.name }
    }

    /**
     * Whether a track with no `.lrc` beside it may be looked up online. On by default —
     * it is what makes the feature work — but this is a local player reaching out to
     * three third-party hosts with a song title, so it is a switch and not a given.
     */
    val onlineLyricsEnabled = setting { prefs ->
        prefs[onlineLyricsKey] ?: true
    }

    val automixEnabled = setting { prefs ->
        prefs[automixKey] ?: false
    }

    private val autoplaySimilarKey = booleanPreferencesKey("autoplay_similar")

    /**
     * Whether the queue keeps itself going with similar music when few songs are left to come. It used to ride on the Automix
     * switch; until the listener chooses, it follows that switch, so nobody's playback changes on update.
     */
    val autoplaySimilarEnabled = setting { prefs ->
        prefs[autoplaySimilarKey] ?: (prefs[automixKey] ?: false)
    }

    suspend fun setAutoplaySimilarEnabled(enabled: Boolean) {
        context.settingsDataStore.edit { it[autoplaySimilarKey] = enabled }
    }

    /** Skips the silence at the start and end of local tracks. On by default. */
    val trimSilenceEnabled = setting { prefs -> prefs[trimSilenceKey] ?: true }

    /**
     * The YouTube Music source. Off by default and unofficial: it is a switch the user turns on knowing what it is,
     * and the way to stop it at once.
     */
    val ytmEnabled = setting { prefs -> prefs[ytmKey] ?: false }

    /** Optional Monochrome / `hifi-api` lossless source (off by default, automatic fallback to YTM/JioSaavn). */
    val hifiEnabled = setting { prefs -> prefs[hifiKey] ?: false }

    /** JioSaavn, on as it always was. Switched off, nothing is asked of it any more: no search, no page, no stream. */
    val jioSaavnEnabled = setting { prefs -> prefs[jioSaavnKey] ?: true }

    /** Optional custom `hifi-api` base URL; blank = auto-try Monochrome public instances. */
    val hifiInstanceUrl = setting { prefs -> prefs[hifiUrlKey].orEmpty() }

    /** Preferred streaming quality across online sources. */
    val streamQuality = setting { prefs ->
        runCatching { StreamQuality.valueOf(prefs[streamQualityKey].orEmpty()) }.getOrDefault(StreamQuality.AUTO)
    }

    private val searchRecentsKey = stringPreferencesKey("search_recents")

    /** The last tapped search results (albums, artists, tracks — plus any legacy text queries), most recent first. */
    val searchRecents = setting { prefs ->
        RecentSearchItem.decodeList(prefs[searchRecentsKey])
    }

    suspend fun addSearchRecent(item: RecentSearchItem) {
        if (item is RecentSearchItem.Query && item.query.trim().length < 2) return
        context.settingsDataStore.edit { prefs ->
            val current = RecentSearchItem.decodeList(prefs[searchRecentsKey])
            val updated = RecentSearchItem.upsert(current, item, SEARCH_RECENTS_MAX)
            prefs[searchRecentsKey] = RecentSearchItem.encodeList(updated)
        }
    }

    suspend fun clearSearchRecents() {
        context.settingsDataStore.edit { it.remove(searchRecentsKey) }
    }

    suspend fun setYtmEnabled(enabled: Boolean) {
        context.settingsDataStore.edit { it[ytmKey] = enabled }
    }

    suspend fun setJioSaavnEnabled(enabled: Boolean) {
        context.settingsDataStore.edit { it[jioSaavnKey] = enabled }
    }

    suspend fun setHifiEnabled(enabled: Boolean) {
        context.settingsDataStore.edit { it[hifiKey] = enabled }
    }

    suspend fun setHifiInstanceUrl(url: String) {
        context.settingsDataStore.edit { it[hifiUrlKey] = url.trim() }
    }

    suspend fun setStreamQuality(quality: StreamQuality) {
        context.settingsDataStore.edit { it[streamQualityKey] = quality.name }
    }

    suspend fun setOnlineLyricsEnabled(enabled: Boolean) {
        context.settingsDataStore.edit { it[onlineLyricsKey] = enabled }
    }

    /** A manual change of track (next, previous, a song of the queue) fades the old one out and the new one in, instead of cutting: on by default. */
    val smoothSkipEnabled = setting { prefs -> prefs[smoothSkipKey] ?: true }

    /** How long the whole change takes, in seconds: half to fade out, half to fade in. */
    val smoothSkipSeconds = setting { prefs -> (prefs[smoothSkipSecondsKey] ?: DEFAULT_SMOOTH_SKIP_SECONDS).coerceIn(MIN_SMOOTH_SKIP_SECONDS, MAX_SMOOTH_SKIP_SECONDS) }

    suspend fun setSmoothSkipEnabled(enabled: Boolean) {
        context.settingsDataStore.edit { it[smoothSkipKey] = enabled }
    }

    suspend fun setSmoothSkipSeconds(seconds: Int) {
        context.settingsDataStore.edit { it[smoothSkipSecondsKey] = seconds.coerceIn(MIN_SMOOTH_SKIP_SECONDS, MAX_SMOOTH_SKIP_SECONDS) }
    }

    suspend fun setAutomixEnabled(enabled: Boolean) {
        context.settingsDataStore.edit { it[automixKey] = enabled }
    }

    suspend fun setTrimSilenceEnabled(enabled: Boolean) {
        context.settingsDataStore.edit { it[trimSilenceKey] = enabled }
    }

    fun playlistCustomArtwork(id: Long): Flow<String?> = setting { prefs ->
        prefs[stringPreferencesKey("playlist_custom_cover_$id")]
    }

    val playlistCustomArtworks: Flow<Map<Long, String>> = setting { prefs ->
        prefs.asMap().entries.mapNotNull { (key, value) ->
            if (key.name.startsWith("playlist_custom_cover_") && value is String) {
                val id = key.name.removePrefix("playlist_custom_cover_").toLongOrNull() ?: return@mapNotNull null
                id to value
            } else null
        }.toMap()
    }

    suspend fun setPlaylistCustomArtwork(id: Long, uri: String?) {
        context.settingsDataStore.edit { prefs ->
            val key = stringPreferencesKey("playlist_custom_cover_$id")
            if (uri.isNullOrBlank()) prefs.remove(key) else prefs[key] = uri
        }
    }

    /** The order each playlist's page is shown in, by its name; a playlist in its own order is not listed. */
    val playlistSortNames: Flow<Map<Long, String>> = setting { prefs ->
        prefs.asMap().entries.mapNotNull { (key, value) ->
            val id = key.name.takeIf { it.startsWith(PLAYLIST_SORT) }?.removePrefix(PLAYLIST_SORT)?.toLongOrNull()
            if (id != null && value is String) id to value else null
        }.toMap()
    }

    suspend fun setPlaylistSortName(id: Long, name: String?) {
        context.settingsDataStore.edit { prefs ->
            val key = stringPreferencesKey("$PLAYLIST_SORT$id")
            if (name == null) prefs.remove(key) else prefs[key] = name
        }
    }

    /** L'alerte de sortie : prévenir quand un artiste aimé sort un disque. */
    val releaseAlerts: Flow<Boolean> = setting { it[booleanPreferencesKey("release_alerts")] ?: true }

    suspend fun setReleaseAlerts(enabled: Boolean) {
        context.settingsDataStore.edit { it[booleanPreferencesKey("release_alerts")] = enabled }
    }

    /** La règle de chaque playlist intelligente, telle qu'elle s'écrit (voir SmartRule). */
    val smartRules: Flow<Map<Long, String>> = setting { prefs ->
        prefs.asMap().entries.mapNotNull { (key, value) ->
            val id = key.name.takeIf { it.startsWith(SMART_RULE) }?.removePrefix(SMART_RULE)?.toLongOrNull()
            if (id != null && value is String) id to value else null
        }.toMap()
    }

    suspend fun setSmartRule(id: Long, rule: String?) {
        context.settingsDataStore.edit { prefs ->
            val key = stringPreferencesKey("$SMART_RULE$id")
            if (rule == null) prefs.remove(key) else prefs[key] = rule
        }
    }

    fun albumCustomArtwork(id: Long): Flow<String?> = setting { prefs ->
        if (id == -1L) null else prefs[stringPreferencesKey("album_custom_cover_$id")]
    }

    val albumCustomArtworks: Flow<Map<Long, String>> = setting { prefs ->
        prefs.asMap().entries.mapNotNull { (key, value) ->
            if (key.name.startsWith("album_custom_cover_") && value is String) {
                val id = key.name.removePrefix("album_custom_cover_").toLongOrNull() ?: return@mapNotNull null
                id to value
            } else null
        }.toMap()
    }

    suspend fun setAlbumCustomArtwork(id: Long, uri: String?) {
        if (id == -1L) return
        context.settingsDataStore.edit { prefs ->
            val key = stringPreferencesKey("album_custom_cover_$id")
            if (uri.isNullOrBlank()) prefs.remove(key) else prefs[key] = uri
        }
    }

    private val lyricsOffsetsKey = stringPreferencesKey("lyrics_offsets")

    /** Per-track synced lyric timing offset in milliseconds (max 300 entries). */
    val lyricsOffsets: Flow<Map<String, Long>> = setting { prefs ->
        decodeLyricsOffsets(prefs[lyricsOffsetsKey])
    }

    suspend fun setLyricOffset(trackId: String, offsetMs: Long) {
        context.settingsDataStore.edit { prefs ->
            val map = decodeLyricsOffsets(prefs[lyricsOffsetsKey]).toMutableMap()
            if (offsetMs == 0L) {
                map.remove(trackId)
            } else {
                map.remove(trackId)
                map[trackId] = offsetMs.coerceIn(-10_000L, 10_000L)
                while (map.size > 300) {
                    val firstKey = map.keys.firstOrNull() ?: break
                    map.remove(firstKey)
                }
            }
            if (map.isEmpty()) prefs.remove(lyricsOffsetsKey)
            else prefs[lyricsOffsetsKey] = encodeLyricsOffsets(map)
        }
    }

    suspend fun replaceLyricsOffsets(offsets: Map<String, Long>) {
        context.settingsDataStore.edit { prefs ->
            if (offsets.isEmpty()) prefs.remove(lyricsOffsetsKey)
            else prefs[lyricsOffsetsKey] = encodeLyricsOffsets(offsets)
        }
    }

    private fun decodeLyricsOffsets(raw: String?): Map<String, Long> {
        if (raw.isNullOrBlank()) return emptyMap()
        return runCatching {
            val obj = org.json.JSONObject(raw)
            buildMap {
                obj.keys().forEach { k -> put(k, obj.optLong(k, 0L)) }
            }
        }.getOrDefault(emptyMap())
    }

    private fun encodeLyricsOffsets(map: Map<String, Long>): String {
        val obj = org.json.JSONObject()
        map.forEach { (k, v) -> obj.put(k, v) }
        return obj.toString()
    }

    private val trackMetaOverridesKey = stringPreferencesKey("track_meta_overrides")

    val trackMetadataOverrides: Flow<Map<String, TrackMetaOverride>> = setting { prefs ->
        decodeTrackMetaOverrides(prefs[trackMetaOverridesKey])
    }

    suspend fun setTrackMetadataOverride(trackId: String, override: TrackMetaOverride) {
        context.settingsDataStore.edit { prefs ->
            val map = decodeTrackMetaOverrides(prefs[trackMetaOverridesKey]).toMutableMap()
            map[trackId] = override
            prefs[trackMetaOverridesKey] = encodeTrackMetaOverrides(map)
        }
    }

    suspend fun clearTrackMetadataOverride(trackId: String) {
        context.settingsDataStore.edit { prefs ->
            val map = decodeTrackMetaOverrides(prefs[trackMetaOverridesKey]).toMutableMap()
            map.remove(trackId)
            if (map.isEmpty()) prefs.remove(trackMetaOverridesKey)
            else prefs[trackMetaOverridesKey] = encodeTrackMetaOverrides(map)
        }
    }

    suspend fun replaceTrackMetadataOverrides(overrides: Map<String, TrackMetaOverride>) {
        context.settingsDataStore.edit { prefs ->
            if (overrides.isEmpty()) prefs.remove(trackMetaOverridesKey)
            else prefs[trackMetaOverridesKey] = encodeTrackMetaOverrides(overrides)
        }
    }

    private fun decodeTrackMetaOverrides(raw: String?): Map<String, TrackMetaOverride> {
        if (raw.isNullOrBlank()) return emptyMap()
        return runCatching {
            val obj = org.json.JSONObject(raw)
            buildMap {
                obj.keys().forEach { k ->
                    val entry = obj.optJSONObject(k) ?: return@forEach
                    put(
                        k,
                        TrackMetaOverride(
                            title = entry.optString("title").takeIf { it.isNotBlank() },
                            artist = entry.optString("artist").takeIf { it.isNotBlank() },
                            album = entry.optString("album").takeIf { it.isNotBlank() },
                            year = entry.optInt("year", 0).takeIf { it > 0 },
                            trackNumber = entry.optInt("trackNumber", 0).takeIf { it > 0 },
                            artworkUri = entry.optString("artworkUri").takeIf { it.isNotBlank() },
                        ),
                    )
                }
            }
        }.getOrDefault(emptyMap())
    }

    private fun encodeTrackMetaOverrides(map: Map<String, TrackMetaOverride>): String {
        val obj = org.json.JSONObject()
        map.forEach { (k, v) ->
            val entry = org.json.JSONObject()
            v.title?.let { entry.put("title", it) }
            v.artist?.let { entry.put("artist", it) }
            v.album?.let { entry.put("album", it) }
            v.year?.let { entry.put("year", it) }
            v.trackNumber?.let { entry.put("trackNumber", it) }
            v.artworkUri?.let { entry.put("artworkUri", it) }
            obj.put(k, entry)
        }
        return obj.toString()
    }

}

@kotlinx.serialization.Serializable
data class TrackMetaOverride(
    val title: String? = null,
    val artist: String? = null,
    val album: String? = null,
    val year: Int? = null,
    val trackNumber: Int? = null,
    val artworkUri: String? = null,
)

@dagger.hilt.EntryPoint
@dagger.hilt.InstallIn(dagger.hilt.components.SingletonComponent::class)
interface SettingsStoreEntryPoint {
    fun settingsStore(): SettingsStore
}

private const val SEARCH_RECENTS_MAX = 10

const val MIN_SMOOTH_SKIP_SECONDS = 1
const val MAX_SMOOTH_SKIP_SECONDS = 10
const val DEFAULT_SMOOTH_SKIP_SECONDS = 1

private const val PLAYLIST_SORT = "playlist_sort_"
private const val SMART_RULE = "playlist_smart_rule_"
