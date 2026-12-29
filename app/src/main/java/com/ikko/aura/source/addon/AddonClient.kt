package com.ikko.aura.source.addon

import android.util.Base64
import com.ikko.aura.reco.ArtistNames
import com.ikko.aura.source.addon.model.AddonManifest
import com.ikko.aura.source.addon.model.AddonSearchResponse
import com.ikko.aura.source.addon.model.AddonSearchResult
import com.ikko.aura.source.addon.model.AddonStream
import com.ikko.aura.source.addon.model.InstalledAddon
import com.ikko.aura.source.hifi.HiFiBtsManifest
import com.ikko.aura.source.hifi.HiFiSearchResponse
import com.ikko.aura.source.hifi.HiFiTrackStreamResponse
import com.ikko.aura.source.hifi.HiFiTracks
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import javax.inject.Inject
import javax.inject.Singleton

enum class AudioQualityTier(val param: String) {
    LOSSLESS("lossless"),
    HIGH("high"),
    LOW("low")
}

@Singleton
class AddonClient @Inject constructor() {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        explicitNulls = false
    }

    suspend fun fetchManifest(url: String): AddonManifest = withContext(Dispatchers.IO) {
        val clean = url.trim().let {
            if (it.endsWith(".json", ignoreCase = true)) it else "${it.trimEnd('/')}/manifest.json"
        }
        json.decodeFromString<AddonManifest>(httpGet(clean))
    }

    suspend fun probeEndpoint(baseUrl: String): Boolean = withContext(Dispatchers.IO) {
        val clean = baseUrl.trimEnd('/')
        val probes = listOf(
            "$clean/search?q=test&quality=high",
            "$clean/search/?s=test",
        )
        probes.any { url ->
            runCatching { httpGet(url).trimStart().startsWith("{") }.getOrDefault(false)
        }
    }

    suspend fun search(rootUrl: String, query: String, quality: AudioQualityTier): AddonSearchResponse = withContext(Dispatchers.IO) {
        val encodedQuery = java.net.URLEncoder.encode(query, "UTF-8")
        val base = rootUrl.trimEnd('/')
        val cleanBase = if (base.endsWith("/manifest.json")) base.removeSuffix("/manifest.json") else base
        val bitChord = runCatching {
            val response = httpGet("$cleanBase/search?q=$encodedQuery&quality=${quality.param}")
            json.decodeFromString<AddonSearchResponse>(response)
        }.getOrNull()
        if (bitChord != null && bitChord.tracks.isNotEmpty()) return@withContext bitChord

        // Fallback for hifi-api / Monochrome / Squid compatible endpoints (`/search/?s=...`)
        val hifi = runCatching {
            val body = httpGet("$cleanBase/search/?s=$encodedQuery")
            val parsed = json.decodeFromString<HiFiSearchResponse>(body)
            val items = parsed.data?.items.orEmpty()
            AddonSearchResponse(
                tracks = items.map { item ->
                    AddonSearchResult(
                        id = item.id.toString(),
                        title = item.title,
                        artist = HiFiTracks.artistOf(item),
                        album = item.album?.title.orEmpty(),
                        duration = item.duration,
                        artworkURL = HiFiTracks.coverUrl(item.album?.cover),
                        format = "flac",
                        audioQuality = item.audioQuality ?: "LOSSLESS",
                    )
                },
            )
        }.getOrNull()
        hifi ?: bitChord ?: AddonSearchResponse()
    }

    suspend fun resolveStream(rootUrl: String, trackId: String, quality: AudioQualityTier): AddonStream? = withContext(Dispatchers.IO) {
        val base = rootUrl.trimEnd('/').removeSuffix("/manifest.json")
        val encodedId = java.net.URLEncoder.encode(trackId, "UTF-8")
        val idVariants = listOf(trackId, encodedId).distinct()
        val endpoints = idVariants.flatMap { id ->
            listOf(
                "$base/stream/$id?quality=${quality.param}",
                "$base/track/$id?quality=${quality.param}",
                "$base/stream/$id",
            )
        }
        for (url in endpoints) {
            val attempt = runCatching {
                val body = httpGet(url)
                json.decodeFromString<AddonStream>(body)
            }
            val stream = attempt.getOrNull()
            if (stream != null && stream.url.startsWith("http")) return@withContext stream
            attempt.exceptionOrNull()?.let { err ->
                android.util.Log.w("AddonClient", "resolveStream failed for $url: ${err.message}")
            }
        }
        // Fallback for hifi-api (`/track/?id=...&quality=LOSSLESS`)
        val hifiQuality = when (quality) {
            AudioQualityTier.LOSSLESS -> "LOSSLESS"
            AudioQualityTier.HIGH -> "HIGH"
            AudioQualityTier.LOW -> "LOW"
        }
        runCatching {
            val body = httpGet("$base/track/?id=$encodedId&quality=$hifiQuality")
            val data = json.decodeFromString<HiFiTrackStreamResponse>(body).data ?: return@runCatching null
            val encoded = data.manifest?.takeIf { it.isNotBlank() } ?: return@runCatching null
            val decoded = String(Base64.decode(encoded, Base64.DEFAULT), Charsets.UTF_8)
            val bts = json.decodeFromString<HiFiBtsManifest>(decoded)
            val primary = bts.urls.firstOrNull { it.startsWith("http") } ?: return@runCatching null
            AddonStream(
                url = primary,
                format = "flac",
                quality = data.audioQuality ?: hifiQuality,
                codec = bts.codecs ?: "flac",
                container = "flac",
                sampleRate = data.sampleRate ?: 0,
                bitDepth = data.bitDepth ?: 0,
            )
        }.getOrNull()
    }

    /**
     * Resolves a track via [primaryAddonId]; if that fails, automatically falls back to other
     * enabled extensions (and alternative candidates on the primary extension) matching [titleHint] + [artistHint].
     */
    suspend fun resolveWithFailover(
        primaryAddonId: String,
        trackId: String,
        quality: AudioQualityTier,
        addons: List<InstalledAddon>,
        titleHint: String = "",
        artistHint: String = "",
    ): AddonStream? = withContext(Dispatchers.IO) {
        val primary = addons.firstOrNull { it.id == primaryAddonId }
        if (primary != null) {
            resolveStream(primary.baseUrl, trackId, quality)?.let { return@withContext it }
        }
        val cleanTitle = titleHint.trim()
        if (cleanTitle.isEmpty()) return@withContext null

        val primaryArtist = ArtistNames.primary(artistHint)
        val query = "$cleanTitle $primaryArtist".trim()

        val fallbackOrder = addons.filter { it.enabled && it.id != primaryAddonId } +
            listOfNotNull(primary?.takeIf { it.enabled })

        for (addon in fallbackOrder) {
            val res = runCatching { search(addon.baseUrl, query, quality) }.getOrNull() ?: continue
            val candidates = res.tracks
                .filter { t ->
                    t.id.isNotBlank() &&
                        !(addon.id == primaryAddonId && t.id == trackId) &&
                        com.ikko.aura.source.ytm.FlacTwins.sameTitle(t.title, cleanTitle) &&
                        (primaryArtist.isBlank() || ArtistNames.isCredited(primaryArtist, t.artist))
                }
                .sortedByDescending { t ->
                    t.format.equals("flac", true) || t.audioQuality.contains("LOSSLESS", true)
                }
            for (candidate in candidates.take(2)) {
                resolveStream(addon.baseUrl, candidate.id, quality)?.let { return@withContext it }
            }
        }
        null
    }

    private fun httpGet(urlStr: String): String {
        val connection = URL(urlStr).openConnection() as HttpURLConnection
        connection.requestMethod = "GET"
        connection.connectTimeout = 12_000
        connection.readTimeout = 20_000
        connection.setRequestProperty("Accept", "application/json")
        connection.setRequestProperty("User-Agent", "Aura/1.0 (local music player; https://github.com/ikko/aura)")

        try {
            if (connection.responseCode !in 200..299) {
                if (connection.responseCode == 404) {
                    throw IOException("Not Found (404)")
                }
                throw IOException("HTTP error: ${connection.responseCode}")
            }
            return connection.inputStream.bufferedReader().use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }
}
