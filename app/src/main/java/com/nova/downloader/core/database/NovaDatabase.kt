package com.nova.downloader.core.database

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(entities = [DownloadEntity::class], version = 15, exportSchema = false)
abstract class NovaDatabase : RoomDatabase() {
    abstract fun downloadDao(): DownloadDao
}
