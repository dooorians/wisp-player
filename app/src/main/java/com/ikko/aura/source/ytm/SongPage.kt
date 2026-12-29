package com.ikko.aura.source.ytm

import java.io.IOException
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.stream.StreamExtractor

/**
 * What is wanted of a song's page. The library reads it in seven questions, whatever for: who is asking (three times), the song told to an
 * Android phone, to a headset and to the site, and what the site lists beside it. Its sound is in the headset's answer, and there alone
 * for now: [SOUND] asks nothing else. [SOUND_OR_WHY] also asks the phone's, for its sound if it has one, or for why there is none.
 */
internal enum class SongNeed { SOUND, SOUND_OR_WHY, WORDS, NEIGHBOURS }

/** One reading of a song's page: which of the library's questions go to YouTube, by what they are and what was already answered. */
internal class SongErrand(private val need: SongNeed, private val videoId: String) {
    private var soundFound = false

    /** What to say to the question at [path] carrying [body]: null, send it; otherwise the answer that stands for it. Throws when it is left out. */
    fun standIn(path: String, body: String): String? {
        val asker = ASKER.find(body)?.groupValues?.get(1)
        return when {
            path.endsWith("/next") -> if (need == SongNeed.NEIGHBOURS) null else NOTHING_BESIDE
            asker == "ANDROID" && need == SongNeed.SOUND -> if (path.endsWith("/visitor_id")) NO_ONE else playable(videoId)
            // The headset's answer only fills in for the phone's.
            asker == "VISIONOS" -> if (soundFound || need == SongNeed.NEIGHBOURS) throw LeftOut() else null
            // The site says the category; the library does without when it does not answer.
            asker == "WEB" -> if (need == SongNeed.WORDS) null else throw LeftOut()
            else -> null
        }
    }

    fun heard(answer: String) { if (!soundFound && BEST_SOUND.containsMatchIn(answer)) soundFound = true }

    private class LeftOut : IOException("not needed for this song")

    companion object {
        private val ASKER = Regex("\"clientName\"\\s*:\\s*\"([A-Z_]+)\"")
        /** The best sound there is, with its address: nothing more to look for. */
        private val BEST_SOUND = Regex("\"itag\"\\s*:\\s*251\\s*,[^{}]*?\"url\"\\s*:")
        private const val NOTHING_BESIDE = """{"responseContext":{"note":"not asked: nothing here reads what is beside the song"}}"""

        private const val NO_ONE = """{"responseContext":{"visitorData":"nobody","note":"the phone is not asked"}}"""
        private fun playable(videoId: String) = """{"playerResponse":{"playabilityStatus":{"status":"OK"},"videoDetails":{"videoId":"$videoId","title":""}}}"""

        private val current = ThreadLocal<SongErrand>()
        /** The reading this thread is doing. */
        val now: SongErrand? get() = current.get()

        fun read(videoId: String, need: SongNeed): StreamExtractor {
            val before = current.get()
            current.set(SongErrand(need, videoId))
            try {
                return ServiceList.YouTube.getStreamExtractor("https://www.youtube.com/watch?v=$videoId").also { it.fetchPage() }
            } finally {
                current.set(before)
            }
        }
    }
}
