package com.ikko.aura.data.releases

import android.content.Context
import com.ikko.aura.data.SettingsStore
import com.ikko.aura.data.deezer.DeezerClient
import com.ikko.aura.reco.ArtistNames
import com.ikko.aura.reco.RecoDao
import com.ikko.aura.reco.RecoPreferences
import com.ikko.aura.reco.authority.ArtistAuthority
import com.ikko.aura.reco.authority.CompilationTitles
import com.ikko.aura.source.ytm.AlbumRefResolver
import com.ikko.aura.source.ytm.YtmClient
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

/**
 * L'alerte de sortie : une notification quand un artiste aimé sort un album, un EP ou un single.
 *
 * Les sorties viennent de Deezer, qui en donne la date au jour près : une demande par artiste et par jour. YouTube n'est interrogé que
 * pour un disque vraiment nouveau, afin que l'appui sur la notification ouvre sa page sans attendre.
 */
@Singleton
class ReleaseAlerts @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val settings: SettingsStore,
    private val preferences: RecoPreferences,
    private val dao: RecoDao,
    private val authority: ArtistAuthority,
    private val deezer: DeezerClient,
    private val albums: AlbumRefResolver,
    private val ytm: YtmClient,
) {
    private val prefs by lazy { context.getSharedPreferences("release_alerts", Context.MODE_PRIVATE) }

    suspend fun setEnabled(on: Boolean) {
        settings.setReleaseAlerts(on)
        // Rallumée plus tard, l'alerte repart de zéro : elle n'annonce pas d'un coup tout ce qui est sorti entre-temps.
        if (!on) prefs.edit().remove(MEMORY).apply()
        ReleaseAlertWorker.apply(context, on)
    }

    /** Le passage du jour. Faux si aucun artiste n'a pu être regardé : à refaire plus tard. */
    suspend fun check(): Boolean {
        if (!settings.releaseAlerts.first() || !preferences.consent.first() || !ReleaseNotice.allowed(context)) return true
        val blocked = dao.observeBlocked().first().mapTo(HashSet()) { ArtistNames.key(it.artist.ifBlank { it.subject }) }
        val liked = preferences.seedArtists.first().filter { ArtistNames.key(it).isNotEmpty() && ArtistNames.key(it) !in blocked }
        if (liked.isEmpty()) return true

        val today = LocalDate.now().toEpochDay()
        val heard = dao.listensSince(System.currentTimeMillis() - ReleaseCheck.KEEP_DAYS * DAY_MS, MAX_LISTENS)
            .filter { it.playedMs >= HEARD_MS }.map { HeardSong(it.title, it.artist, it.album) }
        val pass = ReleaseCheck(AlertMemory.read(prefs.getString(MEMORY, null)), heard, today)
        val asked = HashSet<Long>()
        var answered = 0
        var silent = 0
        for (name in liked) {
            try {
                val id = (authority.cachedDeezerArtist(name) ?: authority.deezerArtist(name))?.id ?: continue
                // Un même artiste peut être aimé sous plusieurs noms.
                if (!asked.add(id)) continue
                pass.add(name, deezer.latestReleases(id).filterNot { CompilationTitles.matches(it.title) })
                answered++
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                silent++
            }
        }
        android.util.Log.i(TAG, "$answered artistes regardés, $silent sans réponse, ${pass.fresh.size} sorties")
        if (answered == 0) return silent == 0

        val announced = pass.fresh.take(MAX_NOTICES)
        ReleaseNotice.post(context, announced.map { it to refOf(it) })
        prefs.edit().putString(MEMORY, pass.memory().written()).apply()
        return true
    }

    /** La page du disque chez la source, ou null : l'appui ouvre alors celle de l'artiste. */
    private suspend fun refOf(release: NewRelease): String? {
        if (!ytm.isEnabled()) return null
        return try {
            withContext(YtmClient.door.inBackground) {
                YtmClient.door.turn()
                albums.find(release.title, release.artist)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
    }

    private companion object {
        const val TAG = "WispSorties"
        const val MEMORY = "memoire"
        const val DAY_MS = 24L * 3_600_000L
        const val HEARD_MS = 30_000L
        const val MAX_LISTENS = 4_000
        const val MAX_NOTICES = 12
    }
}
