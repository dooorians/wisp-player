package com.ikko.aura.data.backup

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class BackupArchiveTest {
    @get:Rule val tmp = TemporaryFolder()

    private val manifest = BackupManifest(createdAtMs = 42L, databaseVersion = 24, playlists = 8, listens = 8219)

    private fun File.put(path: String, text: String) = File(this, path).apply { parentFile!!.mkdirs(); writeText(text) }

    @Test
    fun `une archive rend exactement ce qu'on y a mis`() {
        val data = tmp.newFolder("data")
        val base = tmp.newFile("copie.db").apply { writeText("la base") }
        data.put("files/datastore/aura_settings.preferences_pb", "réglages")
        data.put("files/datastore/dsp_equalizer.preferences_pb", "égaliseur")
        data.put("files/custom_covers/album_1.jpg", "pochette")
        data.put("shared_prefs/taste_picker.xml", "goûts")

        val out = ByteArrayOutputStream()
        BackupArchive.write(out, manifest, base, data)
        val into = tmp.newFolder("staged")
        val read = BackupArchive.extract(ByteArrayInputStream(out.toByteArray()), into)

        assertEquals(manifest, read)
        assertEquals("la base", File(into, "databases/aura.db").readText())
        assertEquals("réglages", File(into, "files/datastore/aura_settings.preferences_pb").readText())
        assertEquals("égaliseur", File(into, "files/datastore/dsp_equalizer.preferences_pb").readText())
        assertEquals("pochette", File(into, "files/custom_covers/album_1.jpg").readText())
        assertEquals("goûts", File(into, "shared_prefs/taste_picker.xml").readText())
    }

    @Test
    fun `les clés des comptes ne sortent jamais de l'app`() {
        val data = tmp.newFolder("data")
        data.put("shared_prefs/lastfm.xml", "secret")
        data.put("shared_prefs/listenbrainz.xml", "secret")
        assertTrue(BackupArchive.personalFiles(data).isEmpty())
        assertFalse(BackupArchive.isAllowed("shared_prefs/lastfm.xml"))
        assertFalse(BackupArchive.isAllowed("shared_prefs/listenbrainz.xml"))
    }

    @Test
    fun `un chemin qui sort des dossiers prévus est refusé`() {
        listOf(
            "../evil", "files/custom_covers/../../databases/aura.db", "/etc/hosts", "files/custom_covers/", "files/custom_covers/..",
            "databases/autre.db", "files\\custom_covers\\a.jpg", "lib/x.so",
        ).forEach { assertFalse(it, BackupArchive.isAllowed(it)) }

        val bytes = zip(BackupArchive.MANIFEST to BackupArchive.encode(manifest), "databases/aura.db" to "x", "../evil" to "x")
        val into = tmp.newFolder("staged")
        assertThrows(InvalidBackupException::class.java) { BackupArchive.extract(ByteArrayInputStream(bytes), into) }
        assertFalse(File(tmp.root, "evil").exists())
    }

    @Test
    fun `une archive sans base ou sans description est refusée`() {
        val sansBase = zip(BackupArchive.MANIFEST to BackupArchive.encode(manifest))
        val sansDescription = zip("databases/aura.db" to "x")
        assertThrows(InvalidBackupException::class.java) { BackupArchive.extract(ByteArrayInputStream(sansBase), tmp.newFolder("a")) }
        assertThrows(InvalidBackupException::class.java) { BackupArchive.extract(ByteArrayInputStream(sansDescription), tmp.newFolder("b")) }
    }

    @Test
    fun `l'ancien fichier json n'est pas pris pour une archive`() {
        assertFalse(BackupArchive.isZip("{\"version\":1}".toByteArray()))
        assertTrue(BackupArchive.isZip(zip("a" to "b")))
    }

    private fun zip(vararg entries: Pair<String, String>): ByteArray = ByteArrayOutputStream().also { out ->
        ZipOutputStream(out).use { z -> entries.forEach { (n, t) -> z.putNextEntry(ZipEntry(n)); z.write(t.toByteArray()); z.closeEntry() } }
    }.toByteArray()
}
