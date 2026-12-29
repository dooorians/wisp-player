package com.ikko.aura.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ikko.aura.data.backup.BackupManifest
import com.ikko.aura.data.MusicRepository
import com.ikko.aura.data.SettingsStore
import com.ikko.aura.player.SleepTimer
import com.ikko.aura.source.ytm.StreamCache
import com.ikko.aura.data.AlbumLayoutMode
import com.ikko.aura.data.TrackLayoutMode
import com.ikko.aura.data.ArtistLayoutMode
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@androidx.compose.runtime.Immutable
data class SettingsUiState(
    val isScanning: Boolean = false,
    val onlineLyricsEnabled: Boolean = true,
    val automixEnabled: Boolean = false,
    val ytmEnabled: Boolean = false,
    val hifiEnabled: Boolean = false,
    val jioSaavnEnabled: Boolean = true,
    val hifiInstanceUrl: String = "",
    val streamQuality: com.ikko.aura.data.StreamQuality = com.ikko.aura.data.StreamQuality.AUTO,
    /** Minutes left on the sleep timer, or null when none is running. */
    val sleepMinutesLeft: Int? = null,
    val albumLayoutMode: AlbumLayoutMode = AlbumLayoutMode.GRID_3,
    val trackLayoutMode: TrackLayoutMode = TrackLayoutMode.GRID_2,
    val artistLayoutMode: ArtistLayoutMode = ArtistLayoutMode.GRID_2,
    val playlistLayoutMode: AlbumLayoutMode = AlbumLayoutMode.GRID_3,
    /** Silence at the edges of local tracks is skipped. */
    val trimSilenceEnabled: Boolean = true,
    /** A manual change of track fades out and in (see SmoothSkip), over [smoothSkipSeconds]. */
    val smoothSkipEnabled: Boolean = true,
    val smoothSkipSeconds: Int = 1,
)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    @param:dagger.hilt.android.qualifiers.ApplicationContext private val appContext: android.content.Context,
    private val settingsStore: SettingsStore,
    private val musicRepository: MusicRepository,
    private val sleepTimer: SleepTimer,
    private val streamCache: StreamCache,
    private val ytmDownloads: com.ikko.aura.source.ytm.YtmDownloads,
    private val uriAccessGuard: com.ikko.aura.data.UriAccessGuard,
    private val backupManager: com.ikko.aura.data.BackupManager,
    private val appBackup: com.ikko.aura.data.backup.AppBackup,
    private val hiFiClient: com.ikko.aura.source.hifi.HiFiClient,
    private val addonStore: com.ikko.aura.source.addon.AddonStore,
) : ViewModel() {

    val installedAddons: StateFlow<List<com.ikko.aura.source.addon.model.InstalledAddon>> = addonStore.addons

    /** La dernière sauvegarde automatique ; null tant qu'on ne sait pas, 0 s'il n'y en a pas. */
    private val _lastBackupAt = kotlinx.coroutines.flow.MutableStateFlow<Long?>(null)
    val lastBackupAt: StateFlow<Long?> = _lastBackupAt

    /** Une sauvegarde ou une restauration est en cours. */
    private val _backupBusy = kotlinx.coroutines.flow.MutableStateFlow(false)
    val backupBusy: StateFlow<Boolean> = _backupBusy

    fun refreshLastBackup() {
        viewModelScope.launch { _lastBackupAt.value = appBackup.lastBackupAt() ?: 0L }
    }

    fun backupNow(onDone: (Result<BackupManifest>) -> Unit) = whileBusy {
        onDone(appBackup.backupNow())
        _lastBackupAt.value = appBackup.lastBackupAt() ?: 0L
    }

    fun exportBackup(uri: android.net.Uri, onDone: (Result<BackupManifest>) -> Unit) = whileBusy { onDone(appBackup.exportTo(uri)) }

    /** Une archive complète attend une confirmation ([onArchive]) ; un ancien `.json` s'ajoute aussitôt, comme avant ([onLegacy]). */
    fun openBackup(
        uri: android.net.Uri,
        onArchive: (Result<BackupManifest>) -> Unit,
        onLegacy: (Result<com.ikko.aura.data.BackupSummary>) -> Unit,
    ) = whileBusy {
        if (appBackup.isArchive(uri)) onArchive(appBackup.prepareRestore(uri)) else onLegacy(backupManager.restoreFromUri(uri))
    }

    /** Relance l'app. [onFailure] n'est appelé que si rien n'a été changé. */
    fun confirmRestore(onFailure: () -> Unit) = whileBusy { appBackup.confirmRestoreAndRestart().onFailure { onFailure() } }

    private fun whileBusy(block: suspend () -> Unit) {
        if (_backupBusy.value) return
        _backupBusy.value = true
        viewModelScope.launch { try { block() } finally { _backupBusy.value = false } }
    }

    /**
     * Ticked once a minute rather than derived from the deadline on every recomposition: the row
     * shows whole minutes, so anything finer is a redraw nobody can see the result of.
     */
    private val sleepMinutes = flow {
        while (true) {
            emit(sleepTimer.remainingMs()?.let { ((it + 59_999) / 60_000).toInt() })
            delay(SLEEP_TICK_MS)
        }
    }

    // Explicit type arguments: the vararg `combine` would otherwise infer its element type as the
    // intersection of everything passed in, which Kotlin warns about and will reject outright in a
    // future release. `Any?` is what the array is actually read as two lines below anyway.
    val uiState: StateFlow<SettingsUiState> = combine<Any?, SettingsUiState>(
        musicRepository.isScanning,
        settingsStore.onlineLyricsEnabled,
        settingsStore.automixEnabled,
        sleepMinutes,
        settingsStore.ytmEnabled,
        settingsStore.albumLayoutMode,
        settingsStore.trackLayoutMode,
        settingsStore.trimSilenceEnabled,
        settingsStore.smoothSkipEnabled,
        settingsStore.smoothSkipSeconds,
        settingsStore.artistLayoutMode,
        settingsStore.playlistLayoutMode,
        settingsStore.hifiEnabled,
        settingsStore.hifiInstanceUrl,
        settingsStore.streamQuality,
        settingsStore.jioSaavnEnabled,
    ) { values ->
        SettingsUiState(
            isScanning = values[0] as Boolean,
            onlineLyricsEnabled = values[1] as Boolean,
            automixEnabled = values[2] as Boolean,
            sleepMinutesLeft = values[3] as Int?,
            ytmEnabled = values[4] as Boolean,
            albumLayoutMode = values[5] as AlbumLayoutMode,
            trackLayoutMode = values[6] as TrackLayoutMode,
            trimSilenceEnabled = values[7] as Boolean,
            smoothSkipEnabled = values[8] as Boolean,
            smoothSkipSeconds = values[9] as Int,
            artistLayoutMode = values[10] as ArtistLayoutMode,
            playlistLayoutMode = values[11] as AlbumLayoutMode,
            hifiEnabled = values[12] as Boolean,
            hifiInstanceUrl = values[13] as String,
            streamQuality = values[14] as com.ikko.aura.data.StreamQuality,
            jioSaavnEnabled = values[15] as Boolean,
        )
    }.stateInFromLast(viewModelScope, "settings", SettingsUiState(
        albumLayoutMode = settingsStore.currentAlbumLayoutMode.value,
        artistLayoutMode = settingsStore.currentArtistLayoutMode.value,
        playlistLayoutMode = settingsStore.currentPlaylistLayoutMode.value,
    ))

    val profileImageUri: StateFlow<String?> = settingsStore.profileImageUri
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val profileFirstName: StateFlow<String> = settingsStore.profileFirstName
        .stateInFromLast(viewModelScope, "first-name", "")
    val amoledBackgroundEnabled: StateFlow<Boolean> = settingsStore.amoledBackgroundEnabled
        .stateInFromLast(viewModelScope, "amoled", false)
    val pageSwitchButton: StateFlow<Boolean> = settingsStore.pageSwitchButton
        .stateIn(viewModelScope, SharingStarted.Eagerly, true)
    val miniPlayerGlass: StateFlow<Boolean> = settingsStore.miniPlayerGlass
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)
    val appLanguage: StateFlow<com.ikko.aura.i18n.AppLanguage> = com.ikko.aura.i18n.AppLocale.languageFlow

    fun setAppLanguage(language: com.ikko.aura.i18n.AppLanguage) {
        com.ikko.aura.i18n.AppLocale.setLanguage(appContext, language)
        viewModelScope.launch { settingsStore.setAppLanguage(language) }
    }

    private companion object {
        const val SLEEP_TICK_MS = 20_000L
    }

    fun setOnlineLyricsEnabled(enabled: Boolean) {
        viewModelScope.launch { settingsStore.setOnlineLyricsEnabled(enabled) }
    }

    fun setYtmEnabled(enabled: Boolean) {
        viewModelScope.launch { settingsStore.setYtmEnabled(enabled) }
    }

    fun setJioSaavnEnabled(enabled: Boolean) {
        viewModelScope.launch { settingsStore.setJioSaavnEnabled(enabled) }
    }

    fun setHifiEnabled(enabled: Boolean) {
        viewModelScope.launch { settingsStore.setHifiEnabled(enabled) }
    }

    fun setHifiInstanceUrl(url: String) {
        viewModelScope.launch { settingsStore.setHifiInstanceUrl(url) }
    }

    fun testHiFiInstance(url: String, onResult: (Boolean) -> Unit) {
        viewModelScope.launch {
            val ok = if (url.isBlank()) hiFiClient.searchTracksOrThrow("Daft Punk", 1).isNotEmpty() else hiFiClient.testInstance(url)
            onResult(ok)
        }
    }

    fun setStreamQuality(quality: com.ikko.aura.data.StreamQuality) {
        viewModelScope.launch { settingsStore.setStreamQuality(quality) }
    }

    fun installAddon(manifestUrl: String, customName: String = "", onResult: (Result<com.ikko.aura.source.addon.model.InstalledAddon>) -> Unit) {
        viewModelScope.launch { onResult(addonStore.installFromUrl(manifestUrl, customName)) }
    }

    fun setAddonEnabled(id: String, enabled: Boolean) {
        viewModelScope.launch { addonStore.setEnabled(id, enabled) }
    }

    fun removeAddon(id: String) {
        viewModelScope.launch { addonStore.remove(id) }
    }

    fun setAutomixEnabled(enabled: Boolean) {
        viewModelScope.launch { settingsStore.setAutomixEnabled(enabled) }
    }

    fun setSmoothSkipEnabled(enabled: Boolean) {
        viewModelScope.launch { settingsStore.setSmoothSkipEnabled(enabled) }
    }

    fun setSmoothSkipSeconds(seconds: Int) {
        viewModelScope.launch { settingsStore.setSmoothSkipSeconds(seconds) }
    }

    fun setTrimSilenceEnabled(enabled: Boolean) {
        viewModelScope.launch { settingsStore.setTrimSilenceEnabled(enabled) }
    }

    fun setAlbumLayoutMode(mode: AlbumLayoutMode) {
        viewModelScope.launch { settingsStore.setAlbumLayoutMode(mode) }
    }

    fun setTrackLayoutMode(mode: TrackLayoutMode) {
        viewModelScope.launch { settingsStore.setTrackLayoutMode(mode) }
    }

    fun setArtistLayoutMode(mode: ArtistLayoutMode) {
        viewModelScope.launch { settingsStore.setArtistLayoutMode(mode) }
    }

    fun setPlaylistLayoutMode(mode: AlbumLayoutMode) {
        viewModelScope.launch { settingsStore.setPlaylistLayoutMode(mode) }
    }

    fun setProfileImageUri(uri: String?) {
        viewModelScope.launch {
            // The grant first: a photo whose grant could not be kept would be gone after the next restart.
            if (uri != null) uriAccessGuard.keep(uri)
            settingsStore.setProfileImageUri(uri)
            // The photo it replaces no longer needs its grant (see UriAccessGuard.releaseOrphanedGrants).
            uriAccessGuard.releaseOrphanedGrants()
        }
    }

    fun setProfileFirstName(name: String) {
        viewModelScope.launch { settingsStore.setProfileFirstName(name) }
    }

    fun setMiniPlayerGlass(enabled: Boolean) {
        viewModelScope.launch { settingsStore.setMiniPlayerGlass(enabled) }
    }

    fun setPageSwitchButton(enabled: Boolean) {
        viewModelScope.launch { settingsStore.setPageSwitchButton(enabled) }
    }

    fun setAmoledBackgroundEnabled(enabled: Boolean) {
        viewModelScope.launch { settingsStore.setAmoledBackgroundEnabled(enabled) }
    }

    /**
     * Starts the sleep timer. With [finishCurrentTrack] (the default) the music stops at the end of
     * the track playing when the time is up, never in the middle of a song; either way it fades out
     * over the last 30 seconds.
     */
    fun startSleepTimer(minutes: Int, finishCurrentTrack: Boolean = true) =
        sleepTimer.start(minutes * 60_000L, finishCurrentTrack)

    fun cancelSleepTimer() = sleepTimer.cancel()

    private val _streamCacheBytes = kotlinx.coroutines.flow.MutableStateFlow(0L)
    val streamCacheBytes: StateFlow<Long> = _streamCacheBytes

    /** What is downloaded: how many songs and how many bytes. */
    val downloadedSongs: StateFlow<Int> = ytmDownloads.doneCount
        .stateInFromLast(viewModelScope, "downloads-songs", 0)
    val downloadedBytes: StateFlow<Long> = ytmDownloads.doneBytes
        .stateInFromLast(viewModelScope, "downloads-bytes", 0L)

    val failedDownloads: StateFlow<Int> = ytmDownloads.failedCount
        .stateInFromLast(viewModelScope, "downloads-failed", 0)

    /** Le journal des plantages, du plus récent au plus ancien ; null tant qu'il n'est pas lu. */
    private val _crashes = kotlinx.coroutines.flow.MutableStateFlow<List<com.ikko.aura.diagnostic.CrashJournal.Entry>?>(null)
    val crashes: StateFlow<List<com.ikko.aura.diagnostic.CrashJournal.Entry>?> = _crashes

    fun readCrashes(journal: com.ikko.aura.diagnostic.CrashJournal) {
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) { _crashes.value = journal.entries() }
    }

    fun clearCrashes(journal: com.ikko.aura.diagnostic.CrashJournal) {
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) { journal.clear(); _crashes.value = journal.entries() }
    }

    fun retryFailedDownloads() {
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) { runCatching { ytmDownloads.retryFailed() } }
    }

    fun deleteAllDownloads() {
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) { runCatching { ytmDownloads.removeAll() } }
    }

    fun refreshStreamCacheSize() {
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) { _streamCacheBytes.value = streamCache.sizeBytes }
    }

    fun clearStreamCache() {
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            streamCache.clear()
            _streamCacheBytes.value = streamCache.sizeBytes
        }
    }

    fun rescanLibrary() {
        viewModelScope.launch { musicRepository.refresh(forceRescan = true) }
    }
}
