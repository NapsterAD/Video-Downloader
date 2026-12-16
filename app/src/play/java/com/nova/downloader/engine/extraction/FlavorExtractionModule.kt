package com.nova.downloader.engine.extraction

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/**
 * Play distribution extraction bindings: keeps the Play release APK strictly
 * free of embedded Python / yt-dlp native binaries.
 */
@Module
@InstallIn(SingletonComponent::class)
object FlavorExtractionModule {

    @Provides
    @Singleton
    fun provideYtDlpGateway(): YtDlpGateway = NoopYtDlpGateway
}
