package com.ikko.aura.source.hifi

import android.util.Base64
import com.ikko.aura.data.SettingsStore
import com.ikko.aura.util.BoundedLruMap
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json

/**
 * Client for Monochrome / `hifi-api` lossless endpoints with automatic multi-instance failover
 * and optional user-configured instance URL. Never throws into playback unless explicitly requested.
 */
@Singleton
class HiFiClient @Inject constructor(
    private val settings: SettingsStore,
) {
    private val json = Json {
        isLenient = true
        ignoreUnknownKeys = true
        explicitNulls = false
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val enabledState: StateFlow<Boolean?> = settings.hifiEnabled
        .map<Boolean, Boolean?> { it }
        .stateIn(scope, SharingStarted.Eagerly, null)

    private val customUrlState: StateFlow<String> = settings.hifiInstanceUrl
        .stateIn(scope, SharingStarted.Eagerly, "")

    private val qualityState: StateFlow<com.ikko.aura.data.StreamQuality> = settings.streamQuality
        .stateIn(scope, SharingStarted.Eagerly, com.ikko.aura.data.StreamQuality.AUTO)

    private val streamCache = BoundedLruMap<String, HiFiStream>(256)

    @Volatile private var lastWorkingBase: String? = null
    @Volatile private var remoteInstances: List<String> = emptyList()
    @Volatile private var remoteFetchedAtMs: Long = 0L

    fun isEnabled(): Boolean = enabledState.value ?: runBlocking { settings.hifiEnabled.first() }

    private fun normalizeBase(raw: String): String? {
        val trimmed = raw.trim().trimEnd('/')
        if (trimmed.isEmpty()) return null
        return if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) trimmed else "https://$trimmed"
    }

    private fun candidateBases(): List<String> {
        refreshInstancesIfStale()
        val out = LinkedHashSet<String>()
        normalizeBase(customUrlState.value)?.let { out += it }
        lastWorkingBase?.let { out += it }
        remoteInstances.forEach { normalizeBase(it)?.let(out::add) }
        DEFAULT_INSTANCES.forEach { normalizeBase(it)?.let(out::add) }
        return out.toList()
    }

    private fun refreshInstancesIfStale() {
        val now = System.currentTimeMillis()
        if (now - remoteFetchedAtMs < INSTANCES_TTL_MS && remoteInstances.isNotEmpty()) return
        remoteFetchedAtMs = now
        runCatching {
            val body = httpGet(INSTANCES_FEED_URL, connectMs = 4_000, readMs = 5_000)
            val parsed = json.decodeFromString<MonochromeInstancesJson>(body)
            val merged = (parsed.api + parsed.streaming).mapNotNull(::normalizeBase).distinct()
            if (merged.isNotEmpty()) remoteInstances = merged
        }
    }

    private fun <T> withFailover(pathAndQuery: String, parse: (String) -> T?): T? {
        val bases = candidateBases()
        for (base in bases.take(MAX_FAILOVER_ATTEMPTS)) {
            val result = runCatching {
                val body = httpGet("$base$pathAndQuery", connectMs = 4_500, readMs = 7_500)
                if (!body.trimStart().startsWith("{")) return@runCatching null
                parse(body)
            }.getOrNull()
            if (result != null) {
                lastWorkingBase = base
                return result
            }
        }
        return null
    }

    suspend fun searchTracksOrThrow(query: String, limit: Int = 15): List<com.ikko.aura.data.model.Track> =
        searchSongsOrThrow(query, limit).map(HiFiTracks::trackOf)

    suspend fun searchSongsOrThrow(query: String, limit: Int = 15): List<HiFiTrackItem> = withContext(Dispatchers.IO) {
        val q = URLEncoder.encode(query.trim(), "UTF-8")
        val items = withFailover("/search/?s=$q") { body ->
            val parsed = json.decodeFromString<HiFiSearchResponse>(body)
            parsed.data?.items?.takeIf { it.isNotEmpty() }
        } ?: emptyList()
        items.take(limit)
    }

    suspend fun albumDetails(albumId: String): HiFiAlbumResult? = withContext(Dispatchers.IO) {
        val id = URLEncoder.encode(albumId.trim(), "UTF-8")
        withFailover("/album/?id=$id") { body ->
            val data = json.decodeFromString<HiFiAlbumResponse>(body).data ?: return@withFailover null
            val tracks = data.items.ifEmpty { data.tracks }
            if (tracks.isEmpty()) return@withFailover null
            val artistName = data.artist?.name?.takeIf { it.isNotBlank() }
                ?: data.artists.joinToString(", ") { it.name }.takeIf { it.isNotBlank() }
                ?: tracks.firstOrNull()?.let { HiFiTracks.artistOf(it) }.orEmpty()
            val year = data.releaseDate?.take(4)?.toIntOrNull() ?: 0
            HiFiAlbumResult(
                id = albumId,
                title = data.title,
                artist = artistName,
                coverUrl = HiFiTracks.coverUrl(data.cover ?: tracks.firstOrNull()?.album?.cover),
                year = year,
                tracks = tracks,
            )
        }
    }

    suspend fun getStreamUrl(trackId: String): HiFiStream? = withContext(Dispatchers.IO) {
        val qMode = qualityState.value
        val cacheKey = "${qMode.name}:$trackId"
        val cached = streamCache[cacheKey]
        if (cached != null && System.currentTimeMillis() - cached.resolvedAtMs < STREAM_TTL_MS) {
            return@withContext cached
        }
        val cleanId = URLEncoder.encode(trackId.trim(), "UTF-8")
        val qualities = when (qMode) {
            com.ikko.aura.data.StreamQuality.STANDARD,
            com.ikko.aura.data.StreamQuality.HIGH -> listOf("HIGH", "LOSSLESS")
            com.ikko.aura.data.StreamQuality.AUTO,
            com.ikko.aura.data.StreamQuality.LOSSLESS -> QUALITY_ORDER
        }
        for (quality in qualities) {
            val stream = withFailover("/track/?id=$cleanId&quality=$quality") { body ->
                val data = json.decodeFromString<HiFiTrackStreamResponse>(body).data ?: return@withFailover null
                decodeManifest(data)
            }
            if (stream != null) {
                streamCache[cacheKey] = stream
                return@withContext stream
            }
        }
        null
    }

    suspend fun testInstance(rawUrl: String): Boolean = withContext(Dispatchers.IO) {
        val base = normalizeBase(rawUrl) ?: return@withContext false
        runCatching {
            val body = httpGet("$base/search/?s=Daft+Punk", connectMs = 5_000, readMs = 6_000)
            if (!body.trimStart().startsWith("{")) return@runCatching false
            val parsed = json.decodeFromString<HiFiSearchResponse>(body)
            parsed.data != null
        }.getOrDefault(false)
    }

    private fun decodeManifest(data: HiFiTrackStreamData): HiFiStream? {
        val encoded = data.manifest?.takeIf { it.isNotBlank() } ?: return null
        val decoded = runCatching {
            String(Base64.decode(encoded, Base64.DEFAULT), Charsets.UTF_8)
        }.getOrNull() ?: return null

        val mime = data.manifestMimeType.orEmpty()
        if (mime.contains("bts", ignoreCase = true) || decoded.trimStart().startsWith("{")) {
            val bts = runCatching { json.decodeFromString<HiFiBtsManifest>(decoded) }.getOrNull() ?: return null
            val primary = bts.urls.firstOrNull { it.startsWith("http") } ?: return null
            val fallback = bts.urls.drop(1).firstOrNull { it.startsWith("http") }
            return HiFiStream(
                url = primary,
                mimeType = bts.mimeType?.takeIf { it.isNotBlank() } ?: "audio/flac",
                fallbackUrl = fallback,
            )
        }
        // DASH XML manifest: extract direct BaseURL if present; otherwise caller falls through to LOSSLESS BTS URL.
        val baseUrl = DASH_BASE_URL_RE.find(decoded)?.groupValues?.getOrNull(1)?.trim()
            ?.takeIf { it.startsWith("http") && !it.contains("\$Number\$") }
        return baseUrl?.let { HiFiStream(url = it, mimeType = "audio/flac") }
    }

    private fun httpGet(urlString: String, connectMs: Int, readMs: Int): String {
        val conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = connectMs
            readTimeout = readMs
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", "Wisp/1.0 (Android)")
        }
        return try {
            val code = conn.responseCode
            if (code !in 200..299) throw java.io.IOException("HiFi HTTP $code")
            conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    companion object {
        private const val INSTANCES_FEED_URL =
            "https://raw.githubusercontent.com/monochrome-music/monochrome/main/public/instances.json"
        private const val INSTANCES_TTL_MS = 30 * 60_000L
        private const val STREAM_TTL_MS = 25 * 60_000L
        private const val MAX_FAILOVER_ATTEMPTS = 5
        private val QUALITY_ORDER = listOf("HI_RES_LOSSLESS", "LOSSLESS", "HIGH")
        private val DASH_BASE_URL_RE = Regex("<BaseURL>([^<]+)</BaseURL>")

        private val DEFAULT_INSTANCES = listOf(
            "https://eu-central.monochrome.tf",
            "https://us-west.monochrome.tf",
            "https://arran.monochrome.tf",
            "https://api.monochrome.tf",
            "https://triton.squid.wtf",
            "https://tidal.kinoplus.online",
            "https://hifi.p1nkhamster.xyz",
        )
    }
}
