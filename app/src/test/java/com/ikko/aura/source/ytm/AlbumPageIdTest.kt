package com.ikko.aura.source.ytm

import com.ikko.aura.source.WantedAlbums
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** A radio names an album by its page (`MPREb_…`); its songs are asked for by its list (`OLAK5uy_…`). */
class AlbumPageIdTest {
    @Test fun `the page's own address says the list, not the albums it suggests`() {
        val json = """{"contents":{"a":"OLAK5uy_other","b":"OLAK5uy_other"},
            "microformat":{"microformatDataRenderer":{"urlCanonical":"https://music.youtube.com/playlist?list=OLAK5uy_kAlbum-1"}}}"""
        assertEquals("OLAK5uy_kAlbum-1", YtmClient.albumListId(json))
    }

    @Test fun `without an address, the list its songs play is the one`() {
        val json = """{"suggested":"OLAK5uy_other","songs":["OLAK5uy_mine","OLAK5uy_mine","OLAK5uy_mine"]}"""
        assertEquals("OLAK5uy_mine", YtmClient.albumListId(json))
        assertNull(YtmClient.albumListId("""{"error":{"code":404}}"""))
    }

    @Test fun `only a page is translated`() {
        assertTrue(YtmClient.isAlbumPageId("MPREb_008zAK4q0AG"))
        assertFalse(YtmClient.isAlbumPageId("OLAK5uy_nxmfRlHvol8ZMQmQh9W8hw_o0NYFfllKQ"))
    }

    @Test fun `an album asked for by its name is read back whole`() {
        val read = WantedAlbums.read(WantedAlbums.idOf("Mercury: Act 1", "Aly & AJ"))!!
        assertEquals("Mercury: Act 1", read.title)
        assertEquals("Aly & AJ", read.artist)
        assertNull(WantedAlbums.read("OLAK5uy_abc"))
    }

    private fun entry(id: String, title: String, album: String, page: String) = """{"playlistPanelVideoRenderer":{"videoId":"$id",
        "title":{"runs":[{"text":"$title"}]},"lengthText":{"runs":[{"text":"3:29"}]},"longBylineText":{"runs":[
        {"text":"Iliona","navigationEndpoint":{"browseEndpoint":{"browseId":"UCabc"}}},{"text":" • "},
        {"text":"$album"$page},{"text":" • "},{"text":"2023"}]}}}"""

    private fun link(id: String) = """ ,"navigationEndpoint":{"browseEndpoint":{"browseId":"$id"}}"""

    @Test fun `a single no search lists is found through its song`() {
        val json = """{"contents":[${entry("autre", "Reste", "Tristesse", link("MPREb_autre"))},${entry("Kf1", "Seule", "Seule", link("MPREb_seule"))}]}"""
        val album = YtmClient.albumNamedBy(json, "Kf1")!!
        assertEquals("MPREb_seule", album.id)
        assertEquals("Seule", album.title)
        assertEquals("Iliona", album.artist)
        assertNull("another song's album is not its own", YtmClient.albumNamedBy(json, "absent"))
        assertNull(YtmClient.albumNamedBy("""{"contents":[${entry("Kf1", "Seule", "Seule", "")}]}""", "Kf1"))
    }
}
