package com.ikko.aura.data.playlist

import com.ikko.aura.catalog.CatalogAlbumSql
import com.ikko.aura.reco.SONG_PLAYS_SQL
import java.io.File
import java.sql.Connection
import java.sql.DriverManager
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

/** Les lectures des playlists intelligentes, sur un vrai SQLite fait du schéma que Room exporte. */
class SmartSqlTest {
    private lateinit var db: Connection

    @Before
    fun open() {
        db = DriverManager.getConnection("jdbc:sqlite::memory:")
        val dir = listOf("schemas", "app/schemas").map(::File).first { it.isDirectory }
        val entities = JSONObject(File(dir, "com.ikko.aura.data.playlist.AuraDatabase/24.json").readText())
            .getJSONObject("database").getJSONArray("entities")
        val wanted = setOf("catalog_tracks", "playlist_tracks", "track_bindings", "reco_listens")
        for (i in 0 until entities.length()) {
            val e = entities.getJSONObject(i)
            val name = e.getString("tableName")
            if (name in wanted) exec(e.getString("createSql").replace("\${TABLE_NAME}", name))
        }
    }

    @After
    fun close() = db.close()

    private fun exec(sql: String) = db.createStatement().use { it.execute(sql) }

    private fun listen(id: String, playedMs: Long, outcome: String, at: Long) = exec(
        "INSERT INTO reco_listens (trackId, title, artist, album, year, durationMs, playedMs, outcome, endedAtMs, context, extra, origin) " +
            "VALUES ('$id', 't', 'a', '', 0, 200000, $playedMs, '$outcome', $at, NULL, '', 'QUEUE')",
    )

    private fun strings(sql: String): List<String> =
        db.createStatement().use { st -> st.executeQuery(sql).use { rs -> generateSequence { if (rs.next()) rs.getString(1) else null }.toList() } }

    @Test
    fun `a play is half a minute or the whole song, a skip is none`() {
        listen("passé", 4_000, "SKIPPED_EARLY", 1)
        listen("court en entier", 20_000, "COMPLETED", 3)
        listen("longtemps", 30_000, "SKIPPED", 2)
        assertEquals(listOf("longtemps", "court en entier"), strings(SONG_PLAYS_SQL))
    }

    @Test
    fun `a streamed song that was listened to is not forgotten, one that was skipped is`() {
        for (key in listOf("ytm:entendu", "ytm:passé", "ytm:récent", "ytm:gardé")) exec(
            "INSERT INTO catalog_tracks (`key`, title, artist, album, durationMs, artworkUrl, inLibrary, albumRef, year, trackNumber, genre) " +
                "VALUES ('$key', 't', 'a', '', 1000, '', ${if (key == "ytm:gardé") 1 else 0}, '', 0, 0, '')",
        )
        exec("INSERT INTO track_bindings (sourceId, itemId, trackKey, fingerprint, availability, lastSeenAt) VALUES ('ytm', 'r', 'ytm:récent', '', 'AVAILABLE', 500)")
        listen("ytm:entendu", 60_000, "PARTIAL", 1)
        listen("ytm:passé", 3_000, "SKIPPED_EARLY", 1)
        exec(CatalogAlbumSql.PRUNE_STREAMED.replace(":since", "100"))
        assertEquals(listOf("ytm:entendu", "ytm:gardé", "ytm:récent"), strings("SELECT `key` FROM catalog_tracks ORDER BY `key`"))
    }
}
