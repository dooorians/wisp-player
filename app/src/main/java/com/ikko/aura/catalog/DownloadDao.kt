package com.ikko.aura.catalog

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/** [state] is one of QUEUED, DOWNLOADING, DONE, FAILED. [filePath] is where the file is (or will be). */
/** Indexed on (state, updatedAt): the download loop asks for the oldest pending row before each file. */
@Entity(tableName = "ytm_downloads", indices = [androidx.room.Index("state", "updatedAt")])
data class YtmDownloadEntity(
    @PrimaryKey val key: String,
    val state: String,
    val filePath: String,
    val mime: String,
    val bytes: Long,
    val totalBytes: Long,
    val updatedAt: Long,
)

/** A finished download, when it finished (its row's last update), in milliseconds, and what kind of file it is. */
data class DoneTime(val key: String, val updatedAt: Long, val mime: String = "") {
    val flac: Boolean get() = mime.contains("flac", ignoreCase = true)
}

internal const val FLAC_DATES_SQL =
    "UPDATE ytm_downloads SET updatedAt = MIN(updatedAt, COALESCE((SELECT MAX(b.lastSeenAt) FROM track_bindings b " +
        "WHERE b.trackKey = ytm_downloads.`key` AND b.sourceId != 'local' AND b.lastSeenAt > 0), updatedAt)) " +
        "WHERE state = 'DONE' AND mime LIKE '%flac%' AND `key` NOT LIKE 'addon:%' AND `key` NOT LIKE 'hifi:%'"

@Dao
interface DownloadDao {
    @Query("SELECT * FROM ytm_downloads")
    fun observeAll(): Flow<List<YtmDownloadEntity>>

    @Query("SELECT `key` FROM ytm_downloads WHERE state = 'DONE'")
    fun observeDoneKeys(): Flow<List<String>>

    @Query("SELECT `key`, updatedAt, mime FROM ytm_downloads WHERE state = 'DONE'")
    fun observeDoneTimes(): Flow<List<DoneTime>>

    /** The finished downloads among [keys] only: what one album's page asks, instead of every download there is. */
    @Query(CatalogAlbumSql.DONE_TIMES_OF)
    suspend fun doneTimesOf(keys: List<String>): List<DoneTime>

    @Query("SELECT * FROM ytm_downloads WHERE `key` = :key")
    suspend fun get(key: String): YtmDownloadEntity?

    @Query("SELECT * FROM ytm_downloads WHERE state IN ('QUEUED', 'DOWNLOADING') ORDER BY updatedAt LIMIT 1")
    suspend fun nextPending(): YtmDownloadEntity?

    @Query("SELECT COUNT(*) FROM ytm_downloads WHERE state IN ('QUEUED', 'DOWNLOADING')")
    suspend fun pendingCount(): Int

    @Query("SELECT * FROM ytm_downloads")
    suspend fun all(): List<YtmDownloadEntity>

    /** Les téléchargements demandés à une source de FLAC (voir [com.ikko.aura.source.ytm.FlacTwins]). */
    @Query("SELECT * FROM ytm_downloads WHERE `key` LIKE 'addon:%' OR `key` LIKE 'hifi:%'")
    suspend fun fromFlacSources(): List<YtmDownloadEntity>

    /** Le fichier de [goneKey] devient celui de [row], en une fois : aucun des deux titres n'est jamais sans fichier. */
    @androidx.room.Transaction
    suspend fun handOver(row: YtmDownloadEntity, goneKey: String) {
        upsert(row)
        delete(listOf(goneKey))
    }

    /** Quand ce titre est entré dans la bibliothèque. */
    @Query("SELECT MAX(lastSeenAt) FROM track_bindings WHERE trackKey = :key AND sourceId != 'local'")
    suspend fun addedAt(key: String): Long?

    /** Rend leur date d'ajout aux titres remontés en tête de la bibliothèque le jour où un FLAC est devenu leur fichier. */
    @Query(FLAC_DATES_SQL)
    suspend fun giveBackFlacDates()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(row: YtmDownloadEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIfAbsent(rows: List<YtmDownloadEntity>)

    @Query("UPDATE ytm_downloads SET state = 'QUEUED', updatedAt = :now WHERE `key` IN (:keys) AND state = 'FAILED'")
    suspend fun requeueFailed(keys: Collection<String>, now: Long)

    @Query("UPDATE ytm_downloads SET state = 'QUEUED' WHERE state = 'DOWNLOADING'")
    suspend fun requeueInterrupted()

    @Query("DELETE FROM ytm_downloads WHERE `key` IN (:keys)")
    suspend fun delete(keys: Collection<String>)

    @Query("DELETE FROM ytm_downloads")
    suspend fun clear()
}
