package com.ikko.aura.source.hifi

import kotlinx.serialization.Serializable

@Serializable
data class HiFiSearchResponse(
    val version: String? = null,
    val data: HiFiSearchData? = null,
)

@Serializable
data class HiFiSearchData(
    val limit: Int = 0,
    val offset: Int = 0,
    val totalNumberOfItems: Int = 0,
    val items: List<HiFiTrackItem> = emptyList(),
)

@Serializable
data class HiFiTrackItem(
    val id: Long = 0L,
    val title: String = "",
    val duration: Long = 0L,
    val trackNumber: Int = 0,
    val explicit: Boolean = false,
    val audioQuality: String? = null,
    val artist: HiFiArtistRef? = null,
    val artists: List<HiFiArtistRef> = emptyList(),
    val album: HiFiAlbumRef? = null,
)

@Serializable
data class HiFiArtistRef(
    val id: Long = 0L,
    val name: String = "",
    val type: String? = null,
)

@Serializable
data class HiFiAlbumRef(
    val id: Long = 0L,
    val title: String = "",
    val cover: String? = null,
    val releaseDate: String? = null,
    val artist: HiFiArtistRef? = null,
)

@Serializable
data class HiFiAlbumResponse(
    val version: String? = null,
    val data: HiFiAlbumData? = null,
)

@Serializable
data class HiFiAlbumData(
    val id: Long = 0L,
    val title: String = "",
    val cover: String? = null,
    val releaseDate: String? = null,
    val artist: HiFiArtistRef? = null,
    val artists: List<HiFiArtistRef> = emptyList(),
    val items: List<HiFiTrackItem> = emptyList(),
    val tracks: List<HiFiTrackItem> = emptyList(),
)

@Serializable
data class HiFiTrackStreamResponse(
    val version: String? = null,
    val data: HiFiTrackStreamData? = null,
)

@Serializable
data class HiFiTrackStreamData(
    val trackId: Long = 0L,
    val audioQuality: String? = null,
    val manifestMimeType: String? = null,
    val manifest: String? = null,
    val bitDepth: Int? = null,
    val sampleRate: Int? = null,
)

@Serializable
data class HiFiBtsManifest(
    val mimeType: String? = null,
    val codecs: String? = null,
    val urls: List<String> = emptyList(),
)

@Serializable
data class MonochromeInstancesJson(
    val api: List<String> = emptyList(),
    val streaming: List<String> = emptyList(),
)

data class HiFiStream(
    val url: String,
    val mimeType: String,
    val fallbackUrl: String? = null,
    val resolvedAtMs: Long = System.currentTimeMillis(),
)

data class HiFiAlbumResult(
    val id: String,
    val title: String,
    val artist: String,
    val coverUrl: String?,
    val year: Int,
    val tracks: List<HiFiTrackItem>,
)

@Serializable
data class PencariSearchResponse(
    val tracks: List<PencariTrackItem> = emptyList(),
)

@Serializable
data class PencariTrackItem(
    val id: String = "",
    val title: String = "",
    val artist: String = "",
    val album: String? = null,
    val artworkURL: String? = null,
    val audioQuality: String? = null,
    val duration: Long = 0L,
    val durationMs: Long = 0L,
    val format: String? = null,
    val size: Long = 0L,
)

@Serializable
data class PencariStreamResponse(
    val url: String? = null,
    val mimeType: String? = null,
    val audioQuality: String? = null,
    val format: String? = null,
    val size: Long = 0L,
    val bitDepth: Int? = null,
    val sampleRate: Int? = null,
)

