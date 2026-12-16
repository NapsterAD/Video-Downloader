package com.nova.downloader.engine.downloader

import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import com.nova.downloader.core.common.AndroidDownloadFileManager
import com.nova.downloader.core.common.AndroidPageContextHeaders
import com.nova.downloader.core.common.AndroidPublicMediaPublisher
import com.nova.downloader.core.common.DownloadFileManager
import com.nova.downloader.core.common.PageContextHeaders
import com.nova.downloader.core.common.PublicMediaPublisher
import com.nova.downloader.core.datastore.SettingsDataStore
import com.nova.downloader.core.network.DohDns
import com.nova.downloader.core.network.PrivateAddressGuardInterceptor
import com.nova.downloader.engine.muxer.AvMuxer
import com.nova.downloader.engine.muxer.HybridAvMuxer
import com.nova.downloader.engine.muxer.PlatformAvMuxer
import com.nova.downloader.engine.conversion.AndroidFfmpegCommandRunner
import com.nova.downloader.engine.conversion.FfmpegCommandRunner
import com.nova.downloader.engine.conversion.HybridMediaConverter
import com.nova.downloader.engine.conversion.MediaConverter
import com.nova.downloader.engine.media.ContainerMetadataTagger
import com.nova.downloader.engine.media.Mp4MetadataTaggingService
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class DownloadModule {

    @Binds
    @Singleton
    abstract fun bindDownloadRepository(repository: RoomDownloadRepository): DownloadRepository

    @Binds
    @Singleton
    abstract fun bindDownloadController(coordinator: DownloadCoordinator): DownloadController

    @Binds
    abstract fun bindServiceLauncher(launcher: AndroidDownloadServiceLauncher): DownloadServiceLauncher

    @Binds
    abstract fun bindFileManager(manager: AndroidDownloadFileManager): DownloadFileManager

    @Binds
    @Singleton
    abstract fun bindPublicMediaPublisher(
        publisher: AndroidPublicMediaPublisher
    ): PublicMediaPublisher

    @Binds
    @Singleton
    abstract fun bindPageContextHeaders(impl: AndroidPageContextHeaders): PageContextHeaders

    @Binds
    @Singleton
    abstract fun bindAvMuxer(impl: HybridAvMuxer): AvMuxer

    @Binds
    @Singleton
    abstract fun bindFfmpegCommandRunner(impl: AndroidFfmpegCommandRunner): FfmpegCommandRunner

    @Binds
    @Singleton
    abstract fun bindMediaConverter(impl: HybridMediaConverter): MediaConverter

    @Binds
    @Singleton
    abstract fun bindContainerMetadataTagger(impl: Mp4MetadataTaggingService): ContainerMetadataTagger

    companion object {
        /**
         * Secure DNS resolver shared by every engine HTTP client (downloads,
         * probes, site parsers, playback). Observes the Settings toggle; the
         * bootstrap client it uses talks to literal IP endpoints only, so a
         * blocked system resolver cannot deadlock the lookup that fixes it.
         */
        @Provides
        @Singleton
        fun provideDohDns(settings: SettingsDataStore): DohDns =
            DohDns.create(settings.settings)

        @Provides
        @Singleton
        fun provideOkHttpClient(dohDns: DohDns): OkHttpClient = OkHttpClient.Builder()
            .dns(dohDns)
            // App interceptor blocks an initial literal host before connect;
            // the network interceptor re-checks every redirect.
            .addInterceptor(PrivateAddressGuardInterceptor(dohDns::isLocalNetworkAllowed))
            .addNetworkInterceptor(PrivateAddressGuardInterceptor(dohDns::isLocalNetworkAllowed))
            .followRedirects(true)
            .followSslRedirects(true)
            // A large transfer can run for hours, but a single stalled socket
            // read should fail within a bounded window and enter the queue's
            // verified retry path. callTimeout=0 avoids a whole-file deadline.
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .callTimeout(0, TimeUnit.MILLISECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }
}
