package com.nova.downloader.engine.extraction

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/**
 * Full distribution extraction bindings: binds the on-device
 * [RealYtDlpGateway] (`youtubedl-android`) into [ExtractorRegistry].
 */
@Module
@InstallIn(SingletonComponent::class)
abstract class FlavorExtractionModule {

    @Binds
    @Singleton
    abstract fun bindYtDlpGateway(impl: RealYtDlpGateway): YtDlpGateway
}
