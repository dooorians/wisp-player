package com.ikko.aura.data.backup

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import android.provider.MediaStore
import androidx.sqlite.db.SupportSQLiteDatabase
import com.ikko.aura.data.playlist.AuraDatabase
import com.ikko.aura.i18n.tr
import com.ikko.aura.util.runCatchingCancellable
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Sauvegarde et restauration complètes de l'app (voir [BackupArchive]).
 *
 * Les sauvegardes automatiques vont dans Documents/Wisp, qu'Android laisse en place quand l'app est désinstallée. Une app réinstallée n'a
 * plus le droit de les lister : on en choisit alors une avec « Restaurer une sauvegarde ».
 */
@Singleton
class AppBackup @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val database: AuraDatabase,
) {
    private val lock = Mutex()
    private val pending = PendingRestore(context.dataDir)
    private val collection: Uri = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)

    private data class Saved(val id: Long, val createdAtMs: Long)

    /** Sauvegarde dans Documents/Wisp, puis retire les plus anciennes. Rien n'est effacé si la nouvelle échoue. */
    suspend fun backupNow(): Result<BackupManifest> = io {
        val manifest = saveToDocuments(AUTO_PREFIX)
        val all = saved()
        val old = BackupRetention.toDelete(all.map { it.createdAtMs }).toSet()
        all.filter { it.createdAtMs in old }.forEach { runCatching { context.contentResolver.delete(uriOf(it.id), null, null) } }
        pending.forgetPrevious()
        manifest
    }

    /** Sauvegarde dans le fichier choisi par l'auditeur : un autre dossier, Drive, une clé USB. */
    suspend fun exportTo(uri: Uri): Result<BackupManifest> = io {
        snapshot { manifest, copy ->
            val out = context.contentResolver.openOutputStream(uri, "wt") ?: throw IOException(tr("Impossible d'ouvrir le fichier", "Could not open file"))
            out.use { BackupArchive.write(it, manifest, copy, context.dataDir) }
        }
    }

    /** Quand date la dernière sauvegarde automatique encore présente, ou null. */
    suspend fun lastBackupAt(): Long? = withContext(Dispatchers.IO) { runCatchingCancellable { saved().maxOfOrNull { it.createdAtMs } }.getOrNull() }

    /** Vrai si [uri] est une archive complète, faux pour l'ancien fichier `.json`. */
    suspend fun isArchive(uri: Uri): Boolean = withContext(Dispatchers.IO) {
        runCatchingCancellable {
            context.contentResolver.openInputStream(uri)!!.use { input -> BackupArchive.isZip(byteArrayOf(input.read().toByte(), input.read().toByte())) }
        }.getOrDefault(false)
    }

    /** Dépose et vérifie la sauvegarde sans rien changer à l'app : il reste à confirmer avec [confirmRestoreAndRestart]. */
    suspend fun prepareRestore(uri: Uri): Result<BackupManifest> = io {
        val stage = pending.newStage()
        try {
            val input = context.contentResolver.openInputStream(uri) ?: throw IOException(tr("Impossible de lire le fichier", "Could not read file"))
            val manifest = input.use { BackupArchive.extract(it, stage) }
            checkAndAdapt(File(stage, BackupArchive.DATABASE))
            manifest
        } catch (e: Throwable) {
            pending.discard()
            throw e
        }
    }

    /** Sauvegarde l'état actuel, puis relance l'app : la restauration se met en place à son démarrage. Sans cette sauvegarde, rien n'est fait. */
    suspend fun confirmRestoreAndRestart(): Result<Unit> = io {
        saveToDocuments(BEFORE_RESTORE_PREFIX)
        pending.confirm()
        val launch = context.packageManager.getLaunchIntentForPackage(context.packageName)?.component
            ?: throw IOException(tr("Relance impossible", "Could not restart app"))
        context.startActivity(Intent.makeRestartActivityTask(launch))
        Runtime.getRuntime().exit(0)
    }

    private suspend fun <T> io(block: () -> T): Result<T> = withContext(Dispatchers.IO) { lock.withLock { runCatchingCancellable(block) } }

    private fun saveToDocuments(prefix: String): BackupManifest {
        val resolver = context.contentResolver
        var uri: Uri? = null
        try {
            return snapshot { manifest, copy ->
                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, "$prefix${NAME_DATE.format(Instant.ofEpochMilli(manifest.createdAtMs).atZone(ZoneId.systemDefault()))}.zip")
                    put(MediaStore.MediaColumns.MIME_TYPE, MIME)
                    put(MediaStore.MediaColumns.RELATIVE_PATH, FOLDER)
                    put(MediaStore.MediaColumns.IS_PENDING, 1)
                }
                val created = resolver.insert(collection, values) ?: throw IOException(tr("Impossible de créer le fichier", "Could not create file"))
                uri = created
                val out = resolver.openOutputStream(created) ?: throw IOException(tr("Impossible d'ouvrir le fichier", "Could not open file"))
                out.use { BackupArchive.write(it, manifest, copy, context.dataDir) }
                resolver.update(created, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
            }
        } catch (e: Throwable) {
            uri?.let { runCatching { resolver.delete(it, null, null) } }
            throw e
        }
    }

    private fun saved(): List<Saved> {
        val columns = arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DATE_ADDED)
        val where = "${MediaStore.MediaColumns.RELATIVE_PATH} = ? AND ${MediaStore.MediaColumns.DISPLAY_NAME} LIKE ? AND ${MediaStore.MediaColumns.OWNER_PACKAGE_NAME} = ?"
        return context.contentResolver.query(collection, columns, where, arrayOf(FOLDER, "$AUTO_PREFIX%.zip", context.packageName), null)?.use { c ->
            buildList { while (c.moveToNext()) add(Saved(c.getLong(0), c.getLong(1) * 1000L)) }
        }.orEmpty()
    }

    private fun uriOf(id: Long): Uri = ContentUris.withAppendedId(collection, id)

    /** Donne à [use] une copie vérifiée de la base et sa description ; la copie est effacée ensuite. */
    private fun snapshot(use: (BackupManifest, File) -> Unit): BackupManifest {
        val copy = File(context.cacheDir, "sauvegarde.db")
        try {
            copyDatabase(copy)
            val manifest = SQLiteDatabase.openDatabase(copy.path, null, SQLiteDatabase.OPEN_READWRITE, KEEP_ON_ERROR).use { db ->
                // La copie redevient un fichier seul, journal compris.
                db.rawQuery("PRAGMA journal_mode=DELETE", null).use { it.moveToFirst() }
                requireSound(db)
                BackupManifest(
                    createdAtMs = System.currentTimeMillis(),
                    databaseVersion = db.version,
                    playlists = db.count("playlists"),
                    listens = db.count("reco_listens"),
                    opinions = db.count("reco_feedback"),
                    downloads = db.count("ytm_downloads WHERE state = 'DONE'"),
                )
            }
            use(manifest, copy)
            return manifest
        } finally {
            deleteDatabaseFiles(copy)
        }
    }

    /**
     * Copie la base et son journal pendant qu'une transaction retient les écritures (les lectures continuent) : les deux fichiers vont
     * ensemble. Pas de VACUUM INTO : il peut renuméroter les lignes, et l'index de recherche désigne les titres par ce numéro.
     */
    private fun copyDatabase(copy: File) {
        val live = context.getDatabasePath("aura.db")
        deleteDatabaseFiles(copy)
        val db: SupportSQLiteDatabase = database.openHelper.writableDatabase
        db.query("PRAGMA wal_checkpoint(TRUNCATE)").use { it.moveToFirst() }
        db.beginTransactionNonExclusive()
        try {
            live.copyTo(copy, overwrite = true)
            File(live.path + "-wal").takeIf { it.exists() }?.copyTo(File(copy.path + "-wal"), overwrite = true)
        } finally {
            db.endTransaction()
        }
    }

    /** Refuse une base abîmée ou trop récente ; remet à télécharger les titres dont le fichier n'est plus sur l'appareil. */
    private fun checkAndAdapt(file: File) {
        val current = database.openHelper.readableDatabase
        try {
            SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READWRITE, KEEP_ON_ERROR).use { db ->
                requireSound(db)
                if (db.version > current.version) throw InvalidBackupException(tr("Cette sauvegarde vient d'une version plus récente de Wisp", "This backup was created by a newer version of Wisp"))
                if (db.version < 1) throw InvalidBackupException(tr("Cette sauvegarde est incomplète", "This backup is incomplete"))
                if (db.version == current.version) {
                    val ours = current.query(SCHEMA_HASH).use { if (it.moveToFirst()) it.getString(0) else null }
                    val theirs = db.rawQuery(SCHEMA_HASH, null).use { if (it.moveToFirst()) it.getString(0) else null }
                    if (ours != theirs) throw InvalidBackupException(tr("Cette sauvegarde ne correspond pas à cette version de Wisp", "This backup is not compatible with this version of Wisp"))
                }
                // Sans cela, chaque titre serait oublié à sa première lecture (voir YtmDownloads.fileFor).
                val missing = db.rawQuery("SELECT `key`, filePath FROM ytm_downloads WHERE state = 'DONE'", null).use { c ->
                    buildList { while (c.moveToNext()) if (!File(c.getString(1)).exists()) add(c.getString(0)) }
                }
                db.beginTransaction()
                try {
                    missing.forEach { db.execSQL("UPDATE ytm_downloads SET state = 'FAILED' WHERE `key` = ?", arrayOf(it)) }
                    db.setTransactionSuccessful()
                } finally {
                    db.endTransaction()
                }
                db.rawQuery("PRAGMA journal_mode=DELETE", null).use { it.moveToFirst() }
            }
        } catch (e: android.database.sqlite.SQLiteException) {
            throw InvalidBackupException(tr("La base de cette sauvegarde est abîmée", "The database in this backup is corrupted"))
        }
        JOURNALS.forEach { File(file.path + it).delete() }
    }

    private fun requireSound(db: SQLiteDatabase) {
        val answer = db.rawQuery("PRAGMA quick_check", null).use { if (it.moveToFirst()) it.getString(0) else "" }
        if (answer != "ok") throw InvalidBackupException(tr("La base est abîmée", "The database is corrupted"))
    }

    private fun SQLiteDatabase.count(from: String): Int = rawQuery("SELECT COUNT(*) FROM $from", null).use { it.moveToFirst(); it.getInt(0) }

    private fun deleteDatabaseFiles(file: File) {
        file.delete()
        JOURNALS.forEach { File(file.path + it).delete() }
    }

    private companion object {
        const val FOLDER = "Documents/Wisp/"
        const val MIME = "application/zip"
        const val AUTO_PREFIX = "Wisp "
        const val BEFORE_RESTORE_PREFIX = "Avant restauration "
        const val SCHEMA_HASH = "SELECT identity_hash FROM room_master_table WHERE id = 42"
        val JOURNALS = listOf("-wal", "-shm", "-journal")
        val NAME_DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH'h'mm", Locale.FRENCH)

        /** Par défaut, Android efface une base abîmée : ici on le dit, sans toucher au fichier. */
        val KEEP_ON_ERROR = android.database.DatabaseErrorHandler { }
    }
}
