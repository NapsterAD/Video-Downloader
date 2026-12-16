package com.nova.downloader.core.database

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface DownloadDao {

    @Query("SELECT * FROM downloads ORDER BY created_at DESC")
    fun observeAll(): Flow<List<DownloadEntity>>

    @Query("SELECT * FROM downloads WHERE id = :id LIMIT 1")
    suspend fun get(id: String): DownloadEntity?

    @Query("SELECT * FROM downloads WHERE status IN ('QUEUED','CONNECTING','DOWNLOADING','RETRY_WAIT') ORDER BY created_at ASC")
    suspend fun pending(): List<DownloadEntity>

    @Query("SELECT * FROM downloads WHERE status IN ('COMPLETED','CANCELED')")
    suspend fun finished(): List<DownloadEntity>

    @Query("SELECT * FROM downloads WHERE status = 'COMPLETED' AND vaulted = 0 ORDER BY updated_at DESC")
    fun observeCompleted(): Flow<List<DownloadEntity>>

    /**
     * Vaulted rows only, newest first. The Library owns filtering vaulted
     * items out of [observeCompleted]; this query feeds the Vault screen.
     */
    @Query("SELECT * FROM downloads WHERE status = 'COMPLETED' AND vaulted = 1 ORDER BY updated_at DESC")
    fun observeVaulted(): Flow<List<DownloadEntity>>

    /** One-shot vault snapshot for setup, migration and playback prep. */
    @Query("SELECT * FROM downloads WHERE vaulted = 1 ORDER BY updated_at DESC")
    suspend fun vaultedNow(): List<DownloadEntity>

    @Upsert
    suspend fun upsert(task: DownloadEntity)

    @Query("UPDATE downloads SET downloaded_bytes = :bytes, updated_at = :now WHERE id = :id")
    suspend fun updateProgress(id: String, bytes: Long, now: Long)

    @Query("DELETE FROM downloads WHERE id = :id")
    suspend fun delete(id: String)
}
