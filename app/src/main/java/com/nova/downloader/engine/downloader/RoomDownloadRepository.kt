package com.nova.downloader.engine.downloader

import com.nova.downloader.core.database.DownloadDao
import com.nova.downloader.core.database.toDomain
import com.nova.downloader.core.database.toEntity
import com.nova.downloader.core.model.DownloadTask
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject

class RoomDownloadRepository @Inject constructor(
    private val dao: DownloadDao
) : DownloadRepository {

    override fun observeAll(): Flow<List<DownloadTask>> =
        dao.observeAll().map { entities -> entities.map { it.toDomain() } }

    override fun observeCompleted(): Flow<List<DownloadTask>> =
        dao.observeCompleted().map { entities -> entities.map { it.toDomain() } }

    override fun observeVaulted(): Flow<List<DownloadTask>> =
        dao.observeVaulted().map { entities -> entities.map { it.toDomain() } }

    override suspend fun get(id: String): DownloadTask? = dao.get(id)?.toDomain()

    override suspend fun pending(): List<DownloadTask> = dao.pending().map { it.toDomain() }

    override suspend fun finished(): List<DownloadTask> = dao.finished().map { it.toDomain() }

    override suspend fun upsert(task: DownloadTask) = dao.upsert(task.toEntity())

    override suspend fun updateProgress(id: String, bytes: Long) =
        dao.updateProgress(id, bytes, System.currentTimeMillis())

    override suspend fun delete(id: String) = dao.delete(id)
}
