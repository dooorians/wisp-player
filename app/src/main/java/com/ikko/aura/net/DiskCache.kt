package com.ikko.aura.net

import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

/**
 * Bodies of past answers, one small file each, kept across launches: what lets the library's lyrics, artist facts and covers
 * come back at once — and in airplane mode at all — instead of asking the network again. Least recently used goes first past
 * [maxBytes]. A file that cannot be read or written is a miss, never an error: this is a cache.
 *
 * Les longues réponses sont compressées : celles de YouTube y perdent 12 fois leur taille. Telles quelles, 500 d'entre elles remplissaient
 * leur réserve, et l'application redemandait à chaque lancement ce qu'elle venait d'en jeter.
 */
class DiskCache(private val dir: File, private val maxBytes: Long = 16L * 1024 * 1024, private val now: () -> Long = System::currentTimeMillis) {

    class Entry(val body: String, val savedAt: Long)

    /** Ce que la réserve pèse ; négatif tant qu'elle n'a pas été pesée. */
    private var held = -1L

    fun get(key: String): Entry? = runCatching {
        val file = fileFor(key)
        if (!file.exists()) return null
        val bytes = file.readBytes()
        val cut = bytes.indexOf('\n'.code.toByte())
        if (cut < 0) return null
        val savedAt = String(bytes, 0, cut, Charsets.UTF_8).toLongOrNull() ?: return null
        file.setLastModified(now())
        val from = cut + 1
        val body = if (bytes.size > from + 1 && bytes[from] == GZIP_1 && bytes[from + 1] == GZIP_2) {
            GZIPInputStream(bytes.inputStream(from, bytes.size - from)).use { it.readBytes().toString(Charsets.UTF_8) }
        } else String(bytes, from, bytes.size - from, Charsets.UTF_8)
        Entry(body, savedAt)
    }.getOrNull()

    fun put(key: String, body: String) {
        runCatching {
            dir.mkdirs()
            val file = fileFor(key)
            val part = File(dir, file.name + ".part")
            val out = ByteArrayOutputStream()
            out.write("${now()}\n".toByteArray())
            val plain = body.toByteArray(Charsets.UTF_8)
            if (plain.size < COMPRESS_FROM) out.write(plain) else GZIPOutputStream(out).use { it.write(plain) }
            part.writeBytes(out.toByteArray())
            synchronized(this) {
                val before = file.length()
                if (!part.renameTo(file)) { file.delete(); part.renameTo(file) }
                file.setLastModified(now())
                if (held >= 0) held += file.length() - before
                if (held < 0 || held > maxBytes) trim()
            }
        }
    }

    @Synchronized fun clear() { dir.listFiles()?.forEach { it.delete() }; held = -1L }

    private fun trim() {
        val files = dir.listFiles()?.filter { it.isFile } ?: return
        var total = files.sumOf { it.length() }
        if (total > maxBytes) {
            // Les dates lues une fois chacune : un tri qui les relisait à chaque comparaison interrogeait le disque des milliers de fois.
            val byAge = files.map { it to it.lastModified() }.sortedBy { it.second }
            // De la place pour des centaines de réponses, pas pour une : pleine, la réserve relisait ses 7 000 fichiers à chacune de celles qui
            // arrivent ensemble quand une page s'ouvre (80 à 200 ms d'un cœur à chaque fois).
            val goal = maxBytes - maxBytes / 16
            for ((f, _) in byAge) {
                if (total <= goal) break
                total -= f.length()
                f.delete()
            }
        }
        held = total
    }

    private fun fileFor(key: String): File {
        val hash = MessageDigest.getInstance("SHA-1").digest(key.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
        return File(dir, hash)
    }

    private companion object {
        const val COMPRESS_FROM = 4 * 1024
        const val GZIP_1 = 0x1f.toByte()
        const val GZIP_2 = 0x8b.toByte()
    }
}
