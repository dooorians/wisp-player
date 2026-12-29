package com.ikko.aura.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * Fetches and caches transparent HD artist wordmark logos (`strArtistLogo`) from TheAudioDB,
 * giving Artist pages Apple Music-style stylized typographic headers with instant disk/RAM caching
 * and seamless fallback to Wisp's translucent typography when an artist has no wordmark.
 */
object ArtistWordmarkCache {

    private const val NEGATIVE_TTL_MS = 14L * 24 * 60 * 60 * 1000L

    private val memoryCache = object : LruCache<String, Bitmap>(24 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.allocationByteCount
    }.also { cache ->
        com.ikko.aura.util.MemoryTrim.register(onPressure = { cache.evictAll() })
    }
    private val knownMissing = ConcurrentHashMap<String, Boolean>()

    fun peek(artistName: String): Bitmap? {
        val key = normalizeKey(artistName)
        if (key.isEmpty()) return null
        return memoryCache.get(key)
    }

    suspend fun load(context: Context, artistName: String): Bitmap? {
        val cleanName = artistName.substringBefore(',').trim()
        val key = normalizeKey(cleanName)
        if (key.isEmpty()) return null
        memoryCache.get(key)?.let { return it }
        if (knownMissing.containsKey(key)) return null

        return withContext(Dispatchers.IO) {
            val dir = File(context.filesDir, "artist_wordmarks").apply { mkdirs() }
            val hash = sha1(key)
            val pngFile = File(dir, "$hash.png")
            val missFile = File(dir, "$hash.none")

            if (pngFile.exists() && pngFile.length() > 0L) {
                val bmp = decodeBounded(pngFile)
                if (bmp != null) {
                    memoryCache.put(key, bmp)
                    return@withContext bmp
                }
                pngFile.delete()
            }

            if (missFile.exists() && (System.currentTimeMillis() - missFile.lastModified()) < NEGATIVE_TTL_MS) {
                knownMissing[key] = true
                return@withContext null
            }

            val logoUrl = fetchWordmarkUrl(cleanName, key)
            if (logoUrl == null) {
                knownMissing[key] = true
                runCatching { missFile.writeText("0") }
                return@withContext null
            }

            val downloaded = downloadPng(logoUrl, pngFile)
            if (!downloaded) {
                return@withContext null
            }
            val bmp = decodeBounded(pngFile)
            if (bmp != null) {
                memoryCache.put(key, bmp)
                bmp
            } else {
                pngFile.delete()
                null
            }
        }
    }

    private fun fetchWordmarkUrl(artistName: String, expectedKey: String): String? = runCatching {
        val encoded = URLEncoder.encode(artistName, "UTF-8")
        val endpoint = "https://www.theaudiodb.com/api/v1/json/123/search.php?s=$encoded"
        val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
            connectTimeout = 5_000
            readTimeout = 5_000
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", "Wisp/1.0")
        }
        try {
            if (conn.responseCode != 200) return@runCatching null
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            val arr = JSONObject(body).optJSONArray("artists") ?: return@runCatching null
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val foundName = obj.optString("strArtist")
                if (normalizeKey(foundName) != expectedKey) continue
                val logo = obj.optString("strArtistLogo").takeIf { it.startsWith("http") }
                if (logo != null) return@runCatching logo
            }
            null
        } finally {
            conn.disconnect()
        }
    }.getOrNull()

    private fun downloadPng(url: String, target: File): Boolean = runCatching {
        val tmp = File(target.parentFile, "${target.name}.tmp")
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 6_000
            readTimeout = 6_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "Wisp/1.0")
        }
        try {
            if (conn.responseCode != 200) return@runCatching false
            conn.inputStream.use { input -> tmp.outputStream().use { output -> input.copyTo(output) } }
        } finally {
            conn.disconnect()
        }
        if (tmp.length() > 0L) tmp.renameTo(target) else { tmp.delete(); false }
    }.getOrDefault(false)

    private fun decodeBounded(file: File): Bitmap? = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
        // Reject tiny or square non-wordmark icons; real artist wordmarks are wider than tall
        if (bounds.outWidth < 120 || bounds.outHeight < 24) return@runCatching null
        val maxW = 900
        var sample = 1
        while (bounds.outWidth / sample > maxW * 2) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        val decoded = BitmapFactory.decodeFile(file.absolutePath, opts) ?: return@runCatching null
        prepareWordmark(decoded)?.also { it.prepareToDraw() }
    }.getOrNull()

    /**
     * Trims asymmetric transparent margins and strips solid rectangular backgrounds (e.g. black lettering
     * inside an opaque white box like The Weeknd's logo) so `BlendMode.SrcIn` tinting always yields crisp,
     * legible lettering rather than a solid monochrome rectangle.
     */
    private fun prepareWordmark(src: Bitmap): Bitmap? {
        val trimmed = trimTransparentBounds(src, alphaThreshold = 48)
        val w = trimmed.width
        val h = trimmed.height
        if (w < 40 || h < 12) return null
        val pixels = IntArray(w * h)
        trimmed.getPixels(pixels, 0, w, 0, 0, w, h)

        var opaqueCount = 0
        for (p in pixels) {
            if (((p ushr 24) and 0xFF) > 64) opaqueCount++
        }
        val fillRatio = opaqueCount.toFloat() / (w * h).toFloat()
        if (fillRatio <= 0.72f) return trimmed

        // Mostly opaque rectangle (e.g. boxed logo): inspect border luminance to extract clean lettering.
        var borderSum = 0L
        var borderCount = 0
        for (x in 0 until w) {
            for (y in intArrayOf(0, h - 1)) {
                val p = pixels[y * w + x]
                if (((p ushr 24) and 0xFF) > 128) {
                    val r = (p ushr 16) and 0xFF
                    val g = (p ushr 8) and 0xFF
                    val b = p and 0xFF
                    borderSum += (299 * r + 587 * g + 114 * b) / 1000
                    borderCount++
                }
            }
        }
        if (borderCount == 0) return trimmed
        val borderLum = (borderSum / borderCount).toInt()
        val lightBox = borderLum > 175
        val darkBox = borderLum < 80
        if (!lightBox && !darkBox) return null

        val outPixels = IntArray(w * h)
        var keptOpaque = 0
        for (i in pixels.indices) {
            val p = pixels[i]
            val a = (p ushr 24) and 0xFF
            if (a <= 48) {
                outPixels[i] = 0
                continue
            }
            val r = (p ushr 16) and 0xFF
            val g = (p ushr 8) and 0xFF
            val b = p and 0xFF
            val lum = (299 * r + 587 * g + 114 * b) / 1000
            val strength = if (lightBox) {
                // Dark text on white box -> invert luminance, drop near-white background
                ((235 - lum) * 255 / 175).coerceIn(0, 255)
            } else {
                // Light text on dark box -> keep bright pixels, drop near-black background
                ((lum - 25) * 255 / 175).coerceIn(0, 255)
            }
            val finalA = (strength * a) / 255
            if (finalA > 64) keptOpaque++
            outPixels[i] = (finalA shl 24) or 0x00FFFFFF
        }
        val cleanedRatio = keptOpaque.toFloat() / (w * h).toFloat()
        // Reject if extraction left almost nothing or still a solid block
        if (cleanedRatio < 0.03f || cleanedRatio > 0.78f) return null

        val cleaned = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        cleaned.setPixels(outPixels, 0, w, 0, 0, w, h)
        return trimTransparentBounds(cleaned, alphaThreshold = 48)
    }

    private fun trimTransparentBounds(src: Bitmap, alphaThreshold: Int = 32): Bitmap {
        val w = src.width
        val h = src.height
        val pixels = IntArray(w * h)
        src.getPixels(pixels, 0, w, 0, 0, w, h)
        var minX = w
        var minY = h
        var maxX = -1
        var maxY = -1
        for (y in 0 until h) {
            val row = y * w
            for (x in 0 until w) {
                val alpha = (pixels[row + x] ushr 24) and 0xFF
                if (alpha > alphaThreshold) {
                    if (x < minX) minX = x
                    if (x > maxX) maxX = x
                    if (y < minY) minY = y
                    if (y > maxY) maxY = y
                }
            }
        }
        if (maxX <= minX || maxY <= minY) return src
        val cropW = (maxX - minX + 1).coerceAtLeast(1)
        val cropH = (maxY - minY + 1).coerceAtLeast(1)
        if (cropW == w && cropH == h) return src
        return runCatching { Bitmap.createBitmap(src, minX, minY, cropW, cropH) }.getOrDefault(src)
    }

    private fun normalizeKey(name: String): String = name
        .lowercase()
        .replace(Regex("[^\\p{L}\\p{N}]"), "")

    private fun sha1(input: String): String = MessageDigest.getInstance("SHA-1")
        .digest(input.toByteArray())
        .joinToString("") { "%02x".format(it) }
}

@Composable
fun rememberArtistWordmark(artistName: String, defer: Boolean = false): Bitmap? {
    val context = LocalContext.current
    var bitmap by remember(artistName) { mutableStateOf(ArtistWordmarkCache.peek(artistName)) }
    LaunchedEffect(artistName, defer) {
        if (!defer && bitmap == null && artistName.isNotBlank()) {
            bitmap = ArtistWordmarkCache.load(context, artistName)
        }
    }
    return bitmap
}
