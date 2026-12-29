package com.ikko.aura.source.hifi

import android.net.Uri
import com.ikko.aura.data.model.AudioFormat
import com.ikko.aura.data.model.Track

/** Maps Monochrome / `hifi-api` items into Wisp [Track] models. */
object HiFiTracks {

    fun coverUrl(uuid: String?, size: Int = 640): String? {
        val clean = uuid?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        if (clean.startsWith("http://") || clean.startsWith("https://")) return clean
        return "https://resources.tidal.com/images/${clean.replace('-', '/')}/${size}x${size}.jpg"
    }

    fun artistOf(item: HiFiTrackItem): String {
        val fromList = item.artists.mapNotNull { it.name.trim().takeIf(String::isNotEmpty) }
        if (fromList.isNotEmpty()) return fromList.distinct().joinToString(", ")
        return item.artist?.name?.trim()?.takeIf { it.isNotEmpty() } ?: "Unknown Artist"
    }

    fun pseudoAlbumId(albumId: Long, fallbackTrackId: Long): Long {
        val raw = if (albumId > 0L) albumId else fallbackTrackId
        return -(raw.hashCode().toLong() and 0x7FFF_FFFFL) - 500_000_000L
    }

    fun trackOf(item: HiFiTrackItem): Track {
        val trackIdStr = item.id.toString()
        val albumIdLong = item.album?.id ?: 0L
        val isHiRes = item.audioQuality.equals("HI_RES_LOSSLESS", ignoreCase = true)
        val cover = coverUrl(item.album?.cover)?.let(Uri::parse)
        val year = item.album?.releaseDate?.take(4)?.toIntOrNull() ?: 0
        return Track(
            id = "hifi:$trackIdStr",
            title = item.title.trim(),
            artist = artistOf(item),
            album = item.album?.title?.trim().orEmpty(),
            artistId = 0L,
            albumId = pseudoAlbumId(albumIdLong, item.id),
            remoteAlbumId = albumIdLong.takeIf { it > 0L }?.let { "hifi:$it" },
            artworkUri = cover,
            contentUri = Uri.Builder().scheme("hifi").authority(trackIdStr).build(),
            durationMs = item.duration.coerceAtLeast(0L) * 1000L,
            trackNumber = item.trackNumber.coerceAtLeast(0),
            year = year,
            // « HIGH » ou « LOW » : cette source aussi a des titres sans version sans perte.
            format = if (LosslessClaim.of(null, item.audioQuality) == LosslessClaim.No) AudioFormat.UNKNOWN else AudioFormat.FLAC,
            bitrateKbps = if (isHiRes) 2116 else 1411,
            sampleRateHz = 44100,
            bitDepth = if (isHiRes) 24 else 16,
        )
    }

    fun fromPencari(item: PencariTrackItem): Track {
        val rawId = "pm:${item.id.trim()}"
        val durMs = when {
            item.durationMs > 0L -> item.durationMs
            item.duration > 10_000L -> item.duration
            item.duration > 0L -> item.duration * 1000L
            else -> 0L
        }
        val kbps = if (item.size > 0L && durMs > 0L) ((item.size * 8L) / durMs).toInt().coerceAtLeast(320) else 1411
        val cover = item.artworkURL?.trim()
            ?.takeIf { it.startsWith("http") && !it.contains("document-bl.png") }
            ?.let(Uri::parse)
        val isHiRes = item.audioQuality.equals("HI_RES_LOSSLESS", ignoreCase = true) || kbps > 1800
        return Track(
            id = "hifi:$rawId",
            title = item.title.trim(),
            artist = item.artist.trim().ifBlank { "Unknown Artist" },
            album = item.album?.trim().orEmpty(),
            artistId = 0L,
            albumId = -(rawId.hashCode().toLong() and 0x7FFF_FFFFL) - 500_000_000L,
            remoteAlbumId = null,
            artworkUri = cover,
            contentUri = Uri.Builder().scheme("hifi").authority(rawId).build(),
            durationMs = durMs,
            trackNumber = 0,
            year = 0,
            format = AudioFormat.FLAC,
            bitrateKbps = kbps,
            sampleRateHz = if (isHiRes) 96000 else 44100,
            bitDepth = if (isHiRes) 24 else 16,
            fileSizeBytes = item.size.coerceAtLeast(0L),
        )
    }
}
