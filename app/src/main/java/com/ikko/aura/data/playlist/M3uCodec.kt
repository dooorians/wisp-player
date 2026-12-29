package com.ikko.aura.data.playlist

import com.ikko.aura.data.model.Track
import com.ikko.aura.i18n.AppLocale
import com.ikko.aura.i18n.formatTrackCount
import com.ikko.aura.i18n.tr
import com.ikko.aura.reco.TrackIdentity

/**
 * Portable `.m3u` / `.m3u8` playlist serializer and matcher.
 */
object M3uCodec {

    fun exportM3u(tracks: List<Track>): String = buildString {
        appendLine("#EXTM3U")
        for (t in tracks) {
            val secs = (t.durationMs / 1000L).coerceAtLeast(-1L)
            appendLine("#EXTINF:$secs,${t.artist} - ${t.title}")
            val path = if (t.relativePath.isNotBlank()) {
                val base = t.relativePath.trimEnd('/')
                "$base/${t.title}.${t.format.name.lowercase()}"
            } else {
                t.id
            }
            appendLine(path)
        }
    }

    /**
     * Ce qu'un fichier .m3u donne : ses titres retrouvés dans la bibliothèque, chacun une fois (une playlist de l'app ne peut pas porter deux fois
     * le même titre), et ce qui n'a pas pu entrer, pour le dire au lieu de le taire.
     */
    data class Imported(val tracks: List<Track>, val repeated: Int, val missing: Int) {
        fun summary(name: String): String = if (AppLocale.isEnglish) {
            buildString {
                append("${formatTrackCount(tracks.size, true)} in “$name”")
                if (repeated > 0) append(" · $repeated duplicate${if (repeated > 1) "s" else ""} kept once")
                if (missing > 0) append(" · $missing not found")
            }
        } else {
            buildString {
                append("${tracks.size} titre${if (tracks.size > 1) "s" else ""} dans « $name »")
                if (repeated > 0) append(" · $repeated en double, gardé${if (repeated > 1) "s" else ""} une seule fois")
                if (missing > 0) append(" · $missing introuvable${if (missing > 1) "s" else ""}")
            }
        }
    }

    /** Le nom d'une playlist importée : celui du fichier. L'adresse d'un document (« msf:1234 ») n'en est pas un. */
    fun nameOf(fileName: String?, address: String?): String =
        listOf(fileName, address?.substringAfterLast('/'))
            .firstNotNullOfOrNull { n -> n?.replace(EXTENSION, "")?.trim()?.takeIf { it.isNotEmpty() && !DOCUMENT_ID.matches(it) } }
            ?: tr("Playlist importée", "Imported Playlist")

    private val EXTENSION = Regex("\\.(m3u8?|txt)$", RegexOption.IGNORE_CASE)
    private val DOCUMENT_ID = Regex("(?:[a-z]+:)?\\d+", RegexOption.IGNORE_CASE)

    fun importM3u(content: String, library: List<Track>): Imported {
        if (content.isBlank() || library.isEmpty()) return Imported(emptyList(), 0, 0)
        val byId = library.associateBy { it.id }
        val byCanon = HashMap<String, Track>(library.size)
        val byFileName = HashMap<String, Track>(library.size)
        for (t in library) {
            val key = TrackIdentity.key(t.title, t.artist)
            byCanon.putIfAbsent(key, t)
            val fileKey = t.title.trim().lowercase()
            if (fileKey.isNotEmpty()) byFileName.putIfAbsent(fileKey, t)
        }

        val matched = ArrayList<Track>()
        val seenIds = HashSet<String>()
        var repeated = 0
        var missing = 0
        var pendingArtistTitle: Pair<String, String>? = null

        for (rawLine in content.lineSequence()) {
            val line = rawLine.trim()
            if (line.isEmpty()) continue
            if (line.startsWith("#EXTINF:", ignoreCase = true)) {
                val comma = line.indexOf(',')
                if (comma >= 0 && comma + 1 < line.length) {
                    val info = line.substring(comma + 1).trim()
                    val dash = info.indexOf(" - ")
                    pendingArtistTitle = if (dash > 0) {
                        info.substring(0, dash).trim() to info.substring(dash + 3).trim()
                    } else {
                        "" to info
                    }
                }
                continue
            }
            if (line.startsWith("#")) continue

            val found = byId[line]
                ?: pendingArtistTitle?.let { (artist, title) ->
                    byCanon[TrackIdentity.key(title, artist)]
                }
                ?: line.substringAfterLast('/').substringAfterLast('\\').substringBeforeLast('.')
                    .trim().lowercase()
                    .takeIf { it.isNotEmpty() }
                    ?.let { baseName -> byFileName[baseName] }

            pendingArtistTitle = null
            when {
                found == null -> missing++
                seenIds.add(found.id) -> matched += found
                else -> repeated++
            }
        }
        return Imported(matched, repeated, missing)
    }
}
