package com.ikko.aura.source

import android.content.Context
import android.net.Uri
import com.ikko.aura.data.MetadataExtractor
import com.ikko.aura.data.model.AudioFormat
import com.ikko.aura.data.model.Track
import com.ikko.aura.i18n.AppLocale
import com.ikko.aura.i18n.tr
import com.ikko.aura.source.ytm.FlacHeader
import com.ikko.aura.source.ytm.YtmDownloads
import com.ikko.aura.source.ytm.YtmLibrary
import dagger.hilt.android.qualifiers.ApplicationContext
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Le son d'un titre tel qu'il est, lu dans son fichier ou dans son flux. 0 (ou « inconnu ») : cela n'a pas pu être lu. */
data class SongFacts(
    val source: String,
    val format: AudioFormat = AudioFormat.UNKNOWN,
    val bitrateKbps: Int = 0,
    val sampleRateHz: Int = 0,
    /** Seulement pour un format sans perte : un format compressé n'en a pas. */
    val bitDepth: Int = 0,
    val sizeBytes: Long = 0L,
    /** Celle de son album telle que l'app la connaît, quand le titre ne la porte pas. */
    val year: Int = 0,
) {
    companion object {
        private const val UNKNOWN = "—"
        private const val READING = "…"

        /** La fiche d'un titre : toujours les mêmes lignes, dans le même ordre, quel que soit le titre et d'où qu'il vienne. [facts] null : en lecture. */
        fun lines(track: Track, facts: SongFacts?): List<Pair<String, String>> {
            fun read(value: (SongFacts) -> String?) = if (facts == null) READING else value(facts) ?: UNKNOWN
            return listOfNotNull(
                "Album" to track.album.ifBlank { UNKNOWN },
                tr("Année", "Year") to if (track.year > 0) track.year.toString() else read { f -> f.year.takeIf { it > 0 }?.toString() },
                tr("Piste", "Track") to if (track.trackNumber > 0) track.trackNumber.toString() else UNKNOWN,
                tr("Durée", "Duration") to if (track.durationMs > 0) (track.durationMs / 1000).let { "${it / 60}:${(it % 60).toString().padStart(2, '0')}" } else UNKNOWN,
                "Source" to read { f -> listOfNotNull(f.source, track.relativePath.trimEnd('/').substringAfterLast('/').ifBlank { null }).joinToString(" · ") },
                tr("Qualité", "Quality") to read { f ->
                    listOfNotNull(
                        nameOf(f.format),
                        f.bitrateKbps.takeIf { it > 0 }?.let { tr("$it kb/s", "$it kbps") },
                        f.sampleRateHz.takeIf { it > 0 }?.let {
                            if (AppLocale.isEnglish) {
                                String.format(Locale.US, "%.1f", it / 1000.0).removeSuffix(".0") + " kHz"
                            } else {
                                String.format(Locale.FRANCE, "%.1f", it / 1000.0).removeSuffix(",0") + " kHz"
                            }
                        },
                        f.bitDepth.takeIf { it > 0 }?.let { tr("$it bits", "$it-bit") },
                    ).joinToString(" · ").ifBlank { null }
                },
                tr("Taille", "Size") to read { f ->
                    when {
                        f.sizeBytes <= 0L -> null
                        f.sizeBytes >= 1024L * 1024L -> if (AppLocale.isEnglish) {
                            String.format(Locale.US, "%.1f MB", f.sizeBytes / (1024.0 * 1024.0))
                        } else {
                            String.format(Locale.FRANCE, "%.1f Mo", f.sizeBytes / (1024.0 * 1024.0))
                        }
                        else -> tr("${f.sizeBytes / 1024L} Ko", "${f.sizeBytes / 1024L} KB")
                    }
                },
            )
        }

        private fun nameOf(format: AudioFormat): String? = when (format) {
            AudioFormat.UNKNOWN -> null
            AudioFormat.OPUS -> "Opus"
            AudioFormat.OGG -> "Ogg Vorbis"
            else -> format.name
        }

        internal fun kbps(bytes: Long, durationMs: Long): Int = if (bytes > 0 && durationMs > 0) (bytes * 8 / durationMs).toInt() else 0

        internal fun formatOf(mime: String?): AudioFormat = mime.orEmpty().lowercase().let { m ->
            when {
                "flac" in m -> AudioFormat.FLAC
                "webm" in m || "opus" in m -> AudioFormat.OPUS
                "mp4" in m || "m4a" in m || "aac" in m -> AudioFormat.AAC
                "mpeg" in m || "mp3" in m -> AudioFormat.MP3
                "ogg" in m -> AudioFormat.OGG
                "wav" in m -> AudioFormat.WAV
                else -> AudioFormat.UNKNOWN
            }
        }

        /** Un flux de YouTube : son adresse porte déjà sa taille et sa durée, rien n'est ouvert. */
        internal fun ofYouTube(url: String, mime: String?): SongFacts {
            fun param(name: String) = Regex("[?&]$name=([0-9.]+)").find(url)?.groupValues?.get(1)
            val format = formatOf(mime)
            val bytes = param("clen")?.toLongOrNull() ?: 0L
            val ms = ((param("dur")?.toDoubleOrNull() ?: 0.0) * 1000).toLong()
            // L'Opus est toujours à 48 kHz ; l'AAC de YouTube, à 44,1.
            val hz = when (format) { AudioFormat.OPUS -> 48_000; AudioFormat.AAC -> 44_100; else -> 0 }
            return SongFacts(tr("En ligne · YouTube Music", "Online · YouTube Music"), format, kbps(bytes, ms), hz, sizeBytes = bytes)
        }
    }
}

/** Le début d'un fichier en ligne : ce qu'il est, sans le télécharger. */
class OnlineFile(val header: FlacHeader?, val mime: String?, val totalBytes: Long) {
    companion object {
        fun open(url: String): OnlineFile {
            val http = URL(url).openConnection() as HttpURLConnection
            try {
                http.connectTimeout = 10_000
                http.readTimeout = 10_000
                http.setRequestProperty("Range", "bytes=0-65535")
                http.setRequestProperty("User-Agent", "Mozilla/5.0 (Windows NT 10.0; rv:128.0) Gecko/20100101 Firefox/128.0")
                if (http.responseCode !in 200..299) throw java.io.IOException("HTTP ${http.responseCode}")
                val total = http.getHeaderField("Content-Range")?.substringAfterLast('/')?.toLongOrNull()
                    ?: if (http.responseCode == 200) http.contentLengthLong else 0L
                val header = runCatching { http.inputStream.buffered().use(FlacHeader::read) }.getOrNull()
                return OnlineFile(header, http.contentType, total.coerceAtLeast(0L))
            } finally {
                http.disconnect()
            }
        }
    }
}

/** Lit le son d'un titre là où il se lirait : son fichier s'il est sur l'appareil, sinon le flux de sa source. */
@Singleton
class SongFactsReader @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val downloads: YtmDownloads,
    private val addons: com.ikko.aura.source.addon.AddonStore,
    private val remote: com.ikko.aura.source.remote.RemoteSources,
    private val library: YtmLibrary,
    private val finds: com.ikko.aura.source.hifi.FlacFinds,
    /** L'année d'un album, la même que sous le titre de sa page. */
    private val albums: com.ikko.aura.data.PageFacts,
) {
    suspend fun of(track: Track): SongFacts = soundOf(track).copy(year = yearOf(track))

    /** Celle que le titre porte, sinon celle que la page de son album affiche ; 0 si personne ne la sait. */
    suspend fun yearOf(track: Track): Int {
        if (track.year > 0 || !YtmLibrary.isStreamed(track)) return track.year
        // Un FLAC lu en ligne ne sait rien de son album : c'est son titre qui le dit.
        val song = library.findById(finds.songOf(track.id)) ?: track
        if (song.album.isBlank()) return song.year
        return albums.known(com.ikko.aura.data.AlbumAsk(song.remoteAlbumId.orEmpty(), song.album, song.artist), song.year).year
    }

    private suspend fun soundOf(track: Track): SongFacts = withContext(Dispatchers.IO) {
        if (!YtmLibrary.isStreamed(track)) return@withContext ofFile(tr("Fichier de l'appareil", "On Device"), track.contentUri, track, track.format, track.fileSizeBytes)
        downloads.fileFor(track.id)?.let { (file, mime) ->
            return@withContext ofFile(tr("Téléchargé", "Downloaded"), Uri.fromFile(file), track, SongFacts.formatOf(mime), file.length())
        }
        val where = tr("En ligne · ${nameOf(track.id)}", "Online · ${nameOf(track.id)}")
        withTimeoutOrNull(WAIT_MS) { runCatching { online(track, where) }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }.getOrNull() }
            // Sa source ne répond pas : ce que l'app sait quand même du titre.
            ?: SongFacts(where, format = track.format)
    }

    private suspend fun online(track: Track, where: String): SongFacts {
        val ytm = track.id.startsWith("ytm:")
        // YouTube fait attendre : on ne lui demande rien de plus pour une fiche.
        if (ytm && com.ikko.aura.source.ytm.YtmClient.door.blockedForMs() > 0) return SongFacts(where)
        val (url, mime) = downloads.addressOf(track.id)
        if (ytm) return SongFacts.ofYouTube(url, mime)
        val file = OnlineFile.open(url)
        file.header?.let { h ->
            return SongFacts(where, AudioFormat.FLAC, SongFacts.kbps(file.totalBytes, h.durationMs.takeIf { it > 0 } ?: track.durationMs), h.sampleRateHz, h.bitDepth, file.totalBytes)
        }
        val format = SongFacts.formatOf(mime).takeIf { it != AudioFormat.UNKNOWN && it != AudioFormat.FLAC } ?: SongFacts.formatOf(file.mime)
        return SongFacts(where, format, SongFacts.kbps(file.totalBytes, track.durationMs), sizeBytes = file.totalBytes)
    }

    private fun ofFile(where: String, uri: Uri, track: Track, known: AudioFormat, size: Long): SongFacts {
        val bytes = if (size > 0) size else runCatching { context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length } }.getOrNull()?.coerceAtLeast(0L) ?: 0L
        // L'en-tête d'un FLAC dit ses vrais bits ; le lecteur d'Android ne donne que ceux de ce qu'il décode.
        val flac = runCatching { context.contentResolver.openInputStream(uri)?.buffered()?.use(FlacHeader::read) }.getOrNull()
        if (flac != null) return SongFacts(where, AudioFormat.FLAC, SongFacts.kbps(bytes, flac.durationMs.takeIf { it > 0 } ?: track.durationMs), flac.sampleRateHz, flac.bitDepth, bytes)
        val read = MetadataExtractor.extract(context, uri, null)
        val format = read.format.takeIf { it != AudioFormat.UNKNOWN } ?: known
        val lossless = format in Track.LOSSLESS_FORMATS
        return SongFacts(where, format, read.bitrateKbps.takeIf { it > 0 } ?: SongFacts.kbps(bytes, track.durationMs), read.sampleRateHz, if (lossless) read.bitDepth else 0, bytes)
    }

    private fun nameOf(id: String): String = when (val source = id.substringBefore(':')) {
        "ytm" -> "YouTube Music"
        "jiosaavn" -> "JioSaavn"
        "hifi" -> "Hi-Fi"
        "addon" -> addons.findById(id.substringAfter(':').substringBefore('/'))?.name ?: tr("Extension", "Extension")
        else -> remote.active().firstOrNull { it.config.id == source }?.config?.name ?: tr("Serveur", "Server")
    }

    private companion object { const val WAIT_MS = 20_000L }
}
