package com.ikko.aura.data

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import org.json.JSONObject

data class HdCoverCandidate(
    val url: String,
    val title: String,
    val artist: String,
    val resolutionPx: Int = 1000,
)

/**
 * Inspects current cover resolution and searches Deezer (1000×1000 `cover_xl`) and Apple iTunes
 * (1200×1200) to upgrade low-resolution covers cleanly off the Main thread.
 */
object CoverQualityFinder {

    const val LOW_RES_THRESHOLD_PX = 600

    /** Measures the pixel dimensions (width, height) of [uri] without decoding pixels into RAM. */
    suspend fun measureResolution(context: Context, uri: Uri?): Pair<Int, Int>? = withContext(Dispatchers.IO) {
        if (uri == null) return@withContext null
        runCatching {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            when (uri.scheme) {
                "file" -> {
                    val path = uri.path ?: return@runCatching null
                    BitmapFactory.decodeFile(path, opts)
                    if (opts.outWidth > 0 && opts.outHeight > 0) opts.outWidth to opts.outHeight else null
                }
                "content" -> {
                    context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
                    if (opts.outWidth > 0 && opts.outHeight > 0) opts.outWidth to opts.outHeight else null
                }
                "http", "https" -> {
                    val raw = uri.toString()
                    Regex("(\\d{2,4})x(\\d{2,4})").find(raw)?.let { m ->
                        val w = m.groupValues[1].toIntOrNull() ?: 0
                        val h = m.groupValues[2].toIntOrNull() ?: 0
                        if (w in 60..4000 && h in 60..4000) return@runCatching w to h
                    }
                    Regex("[=\\-]w(\\d{2,4})-h(\\d{2,4})").find(raw)?.let { m ->
                        val w = m.groupValues[1].toIntOrNull() ?: 0
                        val h = m.groupValues[2].toIntOrNull() ?: 0
                        if (w in 60..4000 && h in 60..4000) return@runCatching w to h
                    }
                    val conn = (URL(raw).openConnection() as HttpURLConnection).apply {
                        connectTimeout = 4_000
                        readTimeout = 4_000
                        instanceFollowRedirects = true
                        setRequestProperty("User-Agent", "Wisp/1.0")
                    }
                    try {
                        conn.inputStream.use { BitmapFactory.decodeStream(it, null, opts) }
                        if (opts.outWidth > 0 && opts.outHeight > 0) opts.outWidth to opts.outHeight else null
                    } finally {
                        conn.disconnect()
                    }
                }
                else -> null
            }
        }.getOrNull()
    }

    private fun cleanTerm(raw: String): String = raw
        .replace(Regex("\\([^)]*\\)"), " ")
        .replace(Regex("\\[[^]]*]"), " ")
        .replace(Regex("(?i)\\b(feat\\.?|ft\\.?|with)\\b.*"), " ")
        .replace(Regex("\\s+"), " ")
        .trim()

    /** Searches Deezer (1000×1000 HD) and iTunes (1200×1200 HD) for high-resolution covers. */
    suspend fun findHigherQualityCovers(
        title: String,
        artist: String,
        album: String,
    ): List<HdCoverCandidate> = withContext(Dispatchers.IO) {
        val cleanArtist = cleanTerm(artist.substringBefore(',').substringBefore('、'))
        val cleanTitle = cleanTerm(title)
        val cleanAlbum = album
            .takeIf { it.isNotBlank() && !it.equals("YouTube Music", ignoreCase = true) && !it.equals("Fichier externe", ignoreCase = true) }
            ?.let(::cleanTerm)
            .orEmpty()

        val seenUrls = LinkedHashSet<String>()
        val results = ArrayList<HdCoverCandidate>()

        fun addCandidate(candidate: HdCoverCandidate) {
            if (results.size < 4 && seenUrls.add(candidate.url)) {
                results += candidate
            }
        }

        // 1. Deezer track & album search (fast, reliable, 1000×1000 cover_xl, works on singles & J-Pop/anime too)
        val deezerQueries = buildList {
            if (cleanArtist.isNotEmpty() && cleanTitle.isNotEmpty()) add("track" to "$cleanArtist $cleanTitle")
            if (cleanArtist.isNotEmpty() && cleanAlbum.isNotEmpty()) add("album" to "$cleanArtist $cleanAlbum")
            if (cleanTitle.isNotEmpty()) add("track" to cleanTitle)
            if (cleanAlbum.isNotEmpty()) add("album" to cleanAlbum)
        }
        for ((kind, query) in deezerQueries) {
            if (results.size >= 4) break
            searchDeezer(kind, query).forEach(::addCandidate)
        }

        // 2. iTunes Search API (1200×1200bb) as high-res complement
        if (results.size < 4) {
            val itunesQueries = buildList {
                if (cleanArtist.isNotEmpty() && cleanAlbum.isNotEmpty()) add("album" to "$cleanArtist $cleanAlbum")
                if (cleanArtist.isNotEmpty() && cleanTitle.isNotEmpty()) add("song" to "$cleanArtist $cleanTitle")
                if (cleanTitle.isNotEmpty()) add("song" to cleanTitle)
            }
            for ((entity, query) in itunesQueries) {
                if (results.size >= 4) break
                searchItunes(entity, query).forEach(::addCandidate)
            }
        }

        results
    }

    private fun searchDeezer(kind: String, query: String): List<HdCoverCandidate> = runCatching {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val endpoint = "https://api.deezer.com/search/$kind?q=$encoded&limit=6"
        val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
            connectTimeout = 5_000
            readTimeout = 5_000
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", "Wisp/1.0")
        }
        try {
            if (conn.responseCode != 200) return@runCatching emptyList()
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            val arr = JSONObject(body).optJSONArray("data") ?: return@runCatching emptyList()
            buildList {
                for (i in 0 until arr.length()) {
                    val item = arr.optJSONObject(i) ?: continue
                    val albumObj = if (kind == "album") item else item.optJSONObject("album")
                    val coverXl = albumObj?.optString("cover_xl")?.takeIf { it.startsWith("http") } ?: continue
                    val titleStr = albumObj.optString("title").ifBlank { item.optString("title") }
                    val artistStr = item.optJSONObject("artist")?.optString("name").orEmpty()
                    add(HdCoverCandidate(url = coverXl, title = titleStr, artist = artistStr, resolutionPx = 1000))
                }
            }
        } finally {
            conn.disconnect()
        }
    }.getOrDefault(emptyList())

    private fun searchItunes(entity: String, query: String): List<HdCoverCandidate> = runCatching {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val endpoint = "https://itunes.apple.com/search?term=$encoded&media=music&entity=$entity&limit=5"
        val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
            connectTimeout = 5_000
            readTimeout = 5_000
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", "Wisp/1.0")
        }
        try {
            if (conn.responseCode != 200) return@runCatching emptyList()
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            val arr = JSONObject(body).optJSONArray("results") ?: return@runCatching emptyList()
            buildList {
                for (i in 0 until arr.length()) {
                    val item = arr.optJSONObject(i) ?: continue
                    val art100 = item.optString("artworkUrl100").takeIf { it.startsWith("http") } ?: continue
                    val hdUrl = art100
                        .replace("100x100bb", "1200x1200bb")
                        .replace("100x100-", "1200x1200-")
                    add(
                        HdCoverCandidate(
                            url = hdUrl,
                            title = item.optString("collectionName").ifBlank { item.optString("trackName") },
                            artist = item.optString("artistName"),
                            resolutionPx = 1200,
                        ),
                    )
                }
            }
        } finally {
            conn.disconnect()
        }
    }.getOrDefault(emptyList())

    /** Copies a picked gallery URI into permanent app storage so permissions never expire. */
    suspend fun copyPickedImage(context: Context, sourceUri: Uri): String? = withContext(Dispatchers.IO) {
        runCatching {
            val dir = File(context.filesDir, "custom_covers").apply { mkdirs() }
            val target = File(dir, "pick_${System.currentTimeMillis()}.jpg")
            context.contentResolver.openInputStream(sourceUri)?.use { input ->
                target.outputStream().use { output -> input.copyTo(output) }
            } ?: return@runCatching null
            if (target.length() <= 0L) {
                target.delete()
                return@runCatching null
            }
            Uri.fromFile(target).toString()
        }.getOrNull()
    }

    /** Downloads a remote HD cover into permanent app storage so it loads offline at 0 ms. */
    suspend fun downloadCoverToLocal(context: Context, imageUrl: String): String? = withContext(Dispatchers.IO) {
        runCatching {
            val dir = File(context.filesDir, "custom_covers").apply { mkdirs() }
            val target = File(dir, "hd_${System.currentTimeMillis()}.jpg")
            val conn = (URL(imageUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = 7_000
                readTimeout = 7_000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "Wisp/1.0")
            }
            try {
                if (conn.responseCode != 200) return@runCatching null
                conn.inputStream.use { input ->
                    target.outputStream().use { output -> input.copyTo(output) }
                }
            } finally {
                conn.disconnect()
            }
            // A window closed meanwhile wants it no more, and an answer that is not a picture is no cover.
            if (!isActive || !isPicture(target)) {
                target.delete()
                return@runCatching null
            }
            Uri.fromFile(target).toString()
        }.getOrNull()
    }

    private fun isPicture(file: File): Boolean {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, opts)
        return opts.outWidth > 0 && opts.outHeight > 0
    }
}
