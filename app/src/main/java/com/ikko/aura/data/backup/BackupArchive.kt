package com.ikko.aura.data.backup

import com.ikko.aura.i18n.tr
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Ce que contient une sauvegarde, lisible sans l'ouvrir en entier : sert à la vérifier et à dire à l'auditeur ce qu'il va restaurer. */
@Serializable
data class BackupManifest(
    val format: Int = BackupArchive.FORMAT,
    val createdAtMs: Long,
    val databaseVersion: Int,
    val playlists: Int = 0,
    val listens: Int = 0,
    val opinions: Int = 0,
    val downloads: Int = 0,
)

/** Le fichier n'est pas une sauvegarde de Wisp, ou il est abîmé. Le message est montré tel quel. */
class InvalidBackupException(message: String) : IOException(message)

/**
 * La sauvegarde complète : un zip de la base, des réglages, de l'égaliseur, des pochettes choisies et de la file de lecture, chacun à son
 * chemin dans le dossier de l'app. Ce qui se retélécharge seul (photos d'artistes, caches, modèles, musique) n'y est pas.
 *
 * Elle est rangée là où d'autres apps peuvent la lire : les comptes Last.fm et ListenBrainz n'y entrent donc jamais. Les mots de passe des
 * serveurs sont dans la base, mais scellés par une clé qui ne quitte pas l'appareil (voir SecretBox).
 */
object BackupArchive {
    const val FORMAT = 1
    const val MANIFEST = "wisp-sauvegarde.json"
    const val DATABASE = "databases/aura.db"

    private const val MAX_BYTES = 1024L * 1024 * 1024
    private val FILES = setOf(
        "files/datastore/aura_settings.preferences_pb",
        "files/datastore/dsp_equalizer.preferences_pb",
        "shared_prefs/album_file_tags.xml",
        "shared_prefs/artist_identities.xml",
        "shared_prefs/aura_maintenance.xml",
        "shared_prefs/taste_picker.xml",
        "shared_prefs/wisp_lyrics_prefs.xml",
    )
    private val FOLDERS = listOf("files/custom_covers/", "files/playlist_covers/", "files/queue/")
    private val FILE_NAME = Regex("[A-Za-z0-9_-][A-Za-z0-9._-]*")
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; prettyPrint = true }

    fun encode(manifest: BackupManifest): String = json.encodeToString(BackupManifest.serializer(), manifest)

    /** Seuls les fichiers prévus sont écrits et relus : une archive fabriquée ne peut rien déposer ailleurs. */
    fun isAllowed(path: String): Boolean = path == DATABASE || path in FILES ||
        FOLDERS.any { path.startsWith(it) && FILE_NAME.matches(path.removePrefix(it)) }

    /** Les fichiers à sauvegarder dans [dataDir], la base exceptée, par leur chemin. */
    fun personalFiles(dataDir: File): Map<String, File> = buildMap {
        FILES.forEach { path -> File(dataDir, path).takeIf { it.isFile }?.let { put(path, it) } }
        FOLDERS.forEach { folder ->
            File(dataDir, folder).listFiles()?.sortedBy { it.name }?.forEach { file ->
                val path = folder + file.name
                if (file.isFile && isAllowed(path)) put(path, file)
            }
        }
    }

    /** [database] est une copie déjà cohérente de la base, jamais le fichier en service. */
    fun write(out: OutputStream, manifest: BackupManifest, database: File, dataDir: File) {
        ZipOutputStream(out.buffered(BUFFER)).use { zip ->
            zip.putNextEntry(ZipEntry(MANIFEST))
            zip.write(encode(manifest).toByteArray(Charsets.UTF_8))
            zip.closeEntry()
            (mapOf(DATABASE to database) + personalFiles(dataDir)).forEach { (path, file) ->
                zip.putNextEntry(ZipEntry(path))
                file.inputStream().use { it.copyTo(zip, BUFFER) }
                zip.closeEntry()
            }
        }
    }

    /** Dépose l'archive dans [into] et rend sa description. Lève [InvalidBackupException] si ce n'en est pas une, complète et sûre. */
    fun extract(input: InputStream, into: File): BackupManifest {
        var manifest: BackupManifest? = null
        var written = 0L
        ZipInputStream(input.buffered(BUFFER)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                if (entry.isDirectory) continue
                if (entry.name == MANIFEST) {
                    manifest = runCatching { json.decodeFromString(BackupManifest.serializer(), zip.readBytes().toString(Charsets.UTF_8)) }
                        .getOrElse { throw InvalidBackupException(tr("La description de la sauvegarde est illisible", "The backup manifest could not be read")) }
                    continue
                }
                if (!isAllowed(entry.name)) throw InvalidBackupException(tr("Ce fichier n'est pas une sauvegarde de Wisp", "This file is not a Wisp backup"))
                val target = File(into, entry.name)
                target.parentFile?.mkdirs()
                target.outputStream().use { out ->
                    val buffer = ByteArray(BUFFER)
                    while (true) {
                        val read = zip.read(buffer)
                        if (read < 0) break
                        written += read
                        if (written > MAX_BYTES) throw InvalidBackupException(tr("Cette sauvegarde est anormalement grosse", "This backup file is unusually large"))
                        out.write(buffer, 0, read)
                    }
                }
            }
        }
        val found = manifest ?: throw InvalidBackupException(tr("Ce fichier n'est pas une sauvegarde de Wisp", "This file is not a Wisp backup"))
        if (found.format > FORMAT) throw InvalidBackupException(tr("Cette sauvegarde vient d'une version plus récente de Wisp", "This backup was created by a newer version of Wisp"))
        if (!File(into, DATABASE).isFile) throw InvalidBackupException(tr("Cette sauvegarde est incomplète", "This backup is incomplete"))
        return found
    }

    fun isZip(head: ByteArray): Boolean = head.size >= 2 && head[0] == 'P'.code.toByte() && head[1] == 'K'.code.toByte()

    private const val BUFFER = 64 * 1024
}
