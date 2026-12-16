package com.nova.downloader.engine.downloader

import com.nova.downloader.core.model.DownloadTask
import kotlinx.coroutines.flow.Flow

/** Persistence seam. Room in production, in-memory fakes in tests. */
interface DownloadRepository {
    fun observeAll(): Flow<List<DownloadTask>>
    fun observeCompleted(): Flow<List<DownloadTask>>
    fun observeVaulted(): Flow<List<DownloadTask>>
    suspend fun get(id: String): DownloadTask?
    suspend fun pending(): List<DownloadTask>
    suspend fun finished(): List<DownloadTask>
    suspend fun upsert(task: DownloadTask)
    suspend fun updateProgress(id: String, bytes: Long)
    suspend fun delete(id: String)
}
