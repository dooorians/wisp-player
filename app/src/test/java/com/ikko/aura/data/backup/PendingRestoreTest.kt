package com.ikko.aura.data.backup

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PendingRestoreTest {
    @get:Rule val tmp = TemporaryFolder()
    private lateinit var data: File
    private lateinit var pending: PendingRestore

    private fun put(root: File, path: String, text: String) = File(root, path).apply { parentFile!!.mkdirs(); writeText(text) }
    private fun text(path: String) = File(data, path).readText()

    @Before
    fun setUp() {
        data = tmp.newFolder("data")
        pending = PendingRestore(data)
        put(data, "databases/aura.db", "base actuelle")
        put(data, "databases/aura.db-wal", "journal actuel")
        put(data, "databases/aura.db-shm", "index actuel")
        put(data, "files/datastore/aura_settings.preferences_pb", "réglages actuels")
        put(data, "shared_prefs/lastfm.xml", "compte")
        val staged = pending.newStage()
        put(staged, "databases/aura.db", "base restaurée")
        put(staged, "files/datastore/aura_settings.preferences_pb", "réglages restaurés")
        put(staged, "files/custom_covers/a.jpg", "pochette")
    }

    @Test
    fun `rien ne change tant que la restauration n'est pas confirmée`() {
        assertFalse(pending.applyIfReady())
        assertEquals("base actuelle", text("databases/aura.db"))
        assertFalse("abandonnée, elle ne traîne pas", pending.staged.exists())
    }

    @Test
    fun `on ne peut pas confirmer une restauration vide`() {
        pending.discard()
        assertThrows(IllegalStateException::class.java) { pending.confirm() }
        assertFalse(pending.isConfirmed)
    }

    @Test
    fun `confirmée, elle remplace la base et retire son ancien journal`() {
        pending.confirm()
        assertTrue(pending.applyIfReady())
        assertEquals("base restaurée", text("databases/aura.db"))
        // Un journal d'une autre base, rejoué sur celle-ci, la corromprait.
        assertFalse(File(data, "databases/aura.db-wal").exists())
        assertFalse(File(data, "databases/aura.db-shm").exists())
        assertEquals("réglages restaurés", text("files/datastore/aura_settings.preferences_pb"))
        assertEquals("pochette", text("files/custom_covers/a.jpg"))
        assertEquals("compte", text("shared_prefs/lastfm.xml"))
        assertFalse("une seule fois", pending.applyIfReady())
    }

    @Test
    fun `l'état remplacé est gardé de côté, journal compris`() {
        pending.confirm()
        pending.applyIfReady()
        assertEquals("base actuelle", File(pending.previous, "databases/aura.db").readText())
        assertEquals("journal actuel", File(pending.previous, "databases/aura.db-wal").readText())
        pending.forgetPrevious()
        assertFalse(pending.previous.exists())
    }

    @Test
    fun `interrompue après la base, elle se termine au lancement suivant`() {
        pending.confirm()
        // L'état laissé par un arrêt juste après la mise en place de la base.
        listOf("aura.db", "aura.db-wal", "aura.db-shm").forEach { File(data, "databases/$it").delete() }
        File(pending.staged, "databases/aura.db").renameTo(File(data, "databases/aura.db"))
        assertTrue(pending.applyIfReady())
        assertEquals("base restaurée", text("databases/aura.db"))
        assertEquals("réglages restaurés", text("files/datastore/aura_settings.preferences_pb"))
    }

    @Test
    fun `annulée, elle ne laisse rien`() {
        pending.discard()
        assertFalse(pending.staged.exists())
        assertFalse(pending.applyIfReady())
    }
}
