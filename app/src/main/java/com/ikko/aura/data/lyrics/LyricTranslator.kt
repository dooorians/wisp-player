package com.ikko.aura.data.lyrics

import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray

/**
 * Lightweight on-demand lyric line translator with an in-memory cache.
 * Runs strictly on [Dispatchers.IO] and fails gracefully to `null` when offline.
 */
object LyricTranslator {
    private val cache = object : LinkedHashMap<String, List<String?>>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<String?>>?) = size > 32
    }

    suspend fun translate(
        trackId: String,
        lines: List<LyricLine>,
        targetLang: String = Locale.getDefault().language.ifBlank { "fr" },
    ): List<String?>? = withContext(Dispatchers.IO) {
        val cacheKey = "$trackId|$targetLang"
        synchronized(cache) { cache[cacheKey]?.let { return@withContext it } }

        val result = ArrayList<String?>(lines.size)
        val indices = ArrayList<Int>()
        val texts = ArrayList<String>()
        lines.forEachIndexed { idx, line ->
            result.add(line.translation)
            if (!line.isGap && line.text.isNotBlank() && line.translation == null) {
                indices += idx
                texts += line.text.replace('\n', ' ')
            }
        }
        if (indices.isEmpty()) {
            synchronized(cache) { cache[cacheKey] = result }
            return@withContext result
        }

        val ok = runCatching {
            val chunkSize = 25
            var offset = 0
            while (offset < texts.size) {
                val end = (offset + chunkSize).coerceAtMost(texts.size)
                val slice = texts.subList(offset, end)
                val joined = slice.joinToString("\n")
                val encoded = URLEncoder.encode(joined, "UTF-8")
                val url = URL("https://translate.googleapis.com/translate_a/single?client=gtx&sl=auto&tl=$targetLang&dt=t&q=$encoded")
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    connectTimeout = 6_000
                    readTimeout = 8_000
                    requestMethod = "GET"
                    setRequestProperty("User-Agent", "Mozilla/5.0")
                }
                val body = conn.inputStream.use { it.bufferedReader(Charsets.UTF_8).readText() }
                conn.disconnect()
                val root = JSONArray(body)
                val sentences = root.getJSONArray(0)
                val combined = StringBuilder()
                for (i in 0 until sentences.length()) {
                    val seg = sentences.optJSONArray(i) ?: continue
                    val part = seg.optString(0)
                    if (part.isNotEmpty()) combined.append(part)
                }
                val translatedLines = combined.toString().split('\n')
                for (i in slice.indices) {
                    val t = translatedLines.getOrNull(i)?.trim()
                    if (!t.isNullOrEmpty() && !t.equals(slice[i].trim(), ignoreCase = true)) {
                        result[indices[offset + i]] = t
                    }
                }
                offset = end
            }
        }.isSuccess

        if (!ok) return@withContext null
        synchronized(cache) { cache[cacheKey] = result }
        result
    }
}
