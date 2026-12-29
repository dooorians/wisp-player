package com.ikko.aura.source.ytm

import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class SongErrandTest {
    private val player = "/youtubei/v1/player"
    private fun by(client: String) = """{"context":{"client":{"clientName":"$client","hl":"fr"}}}"""

    @Test fun `the sound of a song is one question`() {
        val e = SongErrand(SongNeed.SOUND, "abc")
        // The library reads the phone's answer first: it is told the song plays, and goes on to the one that has the sound.
        val phone = e.standIn("/youtubei/v1/reel/reel_item_watch", by("ANDROID"))!!
        assertEquals("abc", org.json.JSONObject(phone).getJSONObject("playerResponse").getJSONObject("videoDetails").getString("videoId"))
        assertTrue(org.json.JSONObject(e.standIn("/youtubei/v1/visitor_id", by("ANDROID"))!!).getJSONObject("responseContext").has("visitorData"))
        assertNull(e.standIn(player, by("VISIONOS")))
        assertThrows(IOException::class.java) { e.standIn(player, by("WEB")) }
        // The library takes no answer under fifty characters.
        assertTrue(e.standIn("/youtubei/v1/next", by("WEB"))!!.length >= 50)
    }

    @Test fun `asked for its sound or why there is none, the headset only fills in for the phone`() {
        val with = SongErrand(SongNeed.SOUND_OR_WHY, "v")
        assertNull(with.standIn("/youtubei/v1/reel/reel_item_watch", by("ANDROID")))
        with.heard("""{"adaptiveFormats":[{"itag": 251, "mimeType": "audio/webm; codecs=\\"opus\\"", "url": "https://x"}]}""")
        assertThrows(IOException::class.java) { with.standIn(player, by("VISIONOS")) }
        val without = SongErrand(SongNeed.SOUND_OR_WHY, "v")
        without.heard("""{"adaptiveFormats":[{"itag": 251, "signatureCipher": "s"}]}""")
        assertNull(without.standIn(player, by("VISIONOS")))
    }

    @Test fun `each need has its own answer sent for`() {
        assertNull(SongErrand(SongNeed.WORDS, "v").standIn(player, by("WEB")))
        assertNull(SongErrand(SongNeed.NEIGHBOURS, "v").standIn("/youtubei/v1/next", by("WEB")))
        assertThrows(IOException::class.java) { SongErrand(SongNeed.NEIGHBOURS, "v").standIn(player, by("VISIONOS")) }
    }

    @Test fun `songs asked together are named by their id or their rank`() {
        fun row(id: String, who: String) = """{"content":{"playlistPanelVideoRenderer":{"videoId":"$id","longBylineText":{"runs":[{"text":"$who"},{"text":" • "}]}}}}"""
        val json = """{"queueDatas":[${row("a", "Angèle")},${row("clip", "Damso")}]}"""
        assertEquals(mapOf("a" to listOf("Angèle"), "b" to listOf("Damso")), YtmClient.parseSongs(json, listOf("a", "b")))
        assertEquals(mapOf("a" to listOf("Angèle")), YtmClient.parseSongs(json, listOf("a", "b", "c")))
        assertEquals(emptyMap<String, List<String>>(), YtmClient.parseSongs("{}", listOf("a")))
    }

    @Test fun `an artist's page gives its releases and where they go on`() {
        fun card(page: String, title: String, list: String) = """{"musicTwoRowItemRenderer":{"title":{"runs":[{"text":"$title"}]},
            "navigationEndpoint":{"browseEndpoint":{"browseId":"$page"}},"menu":{"playlistId":"$list"}}}"""
        fun shelf(more: String, vararg cards: String) = """{"musicCarouselShelfRenderer":{"header":{"h":{"moreContentButton":{"buttonRenderer":{"navigationEndpoint":
            {"browseEndpoint":{"browseId":"$more","params":"p"}}}}}},"contents":[${cards.joinToString(",")}]}}"""
        val json = """{"contents":[${shelf("MPAD1", card("MPREb_1", "SIS", "OLAK5uy_a-1"), card("MPREb_2", "Chaos", "x"))},${shelf("VLother", card("VLPL", "Liste", "PL"))}]}"""
        assertEquals(listOf("OLAK5uy_a-1" to "SIS", "MPREb_2" to "Chaos"), YtmClient.parseReleases(json, "KATSEYE").map { it.id to it.title })
        assertEquals(listOf<Pair<String, String?>>("MPAD1" to "p"), YtmClient.releaseShelves(json))
    }
}
