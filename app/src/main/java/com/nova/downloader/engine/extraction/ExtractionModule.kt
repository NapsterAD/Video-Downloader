package com.nova.downloader.engine.extraction

import com.nova.downloader.core.common.PageContextHeaders
import com.nova.downloader.engine.extraction.site.BeegParser
import com.nova.downloader.engine.extraction.site.DailymotionParser
import com.nova.downloader.engine.extraction.site.EpornerParser
import com.nova.downloader.engine.extraction.site.FacebookParser
import com.nova.downloader.engine.extraction.site.GenericTubeParser
import com.nova.downloader.engine.extraction.site.InstagramParser
import com.nova.downloader.engine.extraction.site.JioSaavnParser
import com.nova.downloader.engine.extraction.site.KvsParser
import com.nova.downloader.engine.extraction.site.MindgeekParser
import com.nova.downloader.engine.extraction.site.RedditParser
import com.nova.downloader.engine.extraction.site.SiteFetcher
import com.nova.downloader.engine.extraction.site.SiteHttp
import com.nova.downloader.engine.extraction.site.SiteParser
import com.nova.downloader.engine.extraction.site.SiteParserExtractor
import com.nova.downloader.engine.extraction.site.SiteParserRegistry
import com.nova.downloader.engine.extraction.site.TikTokParser
import com.nova.downloader.engine.extraction.site.TwitterParser
import com.nova.downloader.engine.extraction.site.TxxxParser
import com.nova.downloader.engine.extraction.site.VimeoParser
import com.nova.downloader.engine.extraction.site.XvideosParser
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object ExtractionModule {

    /**
     * Direct (cheap, sync) + NewPipe (async, site-extraction) + the site-parser
     * stack (one independent parser per site family). The list shape reserves
     * the seam for further extractors: appending is additive, no registry or
     * UI change.
     */
    @Provides
    @Singleton
    fun provideExtractorRegistry(
        newPipe: NewPipeServiceExtractor,
        siteParsers: SiteParserExtractor,
        siteFetcher: SiteFetcher,
        pageContext: PageContextHeaders,
        spotifyMatcher: SpotifyMatcher,
        ytDlp: YtDlpExtractor,
        cobalt: CobaltExtractor
    ): ExtractorRegistry =
        ExtractorRegistry(
            extractors = listOf(
                DirectMediaExtractor(),
                GenericHtmlMediaExtractor(siteFetcher, pageContext),
                newPipe,
                siteParsers,
                spotifyMatcher
            ),
            secondaryExtractors = listOf(ytDlp),
            fallbackExtractors = listOf(cobalt)
        )

    @Provides
    @Singleton
    fun provideNewPipeRuntime(impl: NewPipeRuntimeImpl): NewPipeRuntime = impl

    /** Live NewPipe pipeline behind the [NewPipeServiceExtractor.SnapshotAdapter] seam. */
    @Provides
    @Singleton
    fun provideSnapshotAdapter(impl: LiveSnapshotAdapter): NewPipeServiceExtractor.SnapshotAdapter = impl

    @Provides
    @Singleton
    fun providePlaylistAdapter(impl: LivePlaylistAdapter): NewPipePlaylistExtractor.PlaylistAdapter = impl

    @Provides
    @Singleton
    fun providePlaylistResolver(
        spotifyPlaylist: SpotifyPlaylistExtractor,
        newPipePlaylist: NewPipePlaylistExtractor
    ): PlaylistResolver = CompositePlaylistResolver(listOf(spotifyPlaylist, newPipePlaylist))

    // --- Site-parser stack ------------------------------------------------

    /** The HTTP seam every parser receives (OkHttp, cookie/session replay). */
    @Provides
    @Singleton
    fun provideSiteFetcher(http: SiteHttp): SiteFetcher = http

    /**
     * Ordered parser list. Order is deterministic and parsed in sequence by
     * [SiteParserRegistry] — hosts do not overlap, the order is documentation.
     */
    @Provides
    @Singleton
    fun provideSiteParsers(
        vimeo: VimeoParser,
        dailymotion: DailymotionParser,
        reddit: RedditParser,
        twitter: TwitterParser,
        facebook: FacebookParser,
        instagram: InstagramParser,
        tiktok: TikTokParser,
        xvideos: XvideosParser,
        eporner: EpornerParser,
        mindgeek: MindgeekParser,
        beeg: BeegParser,
        txxx: TxxxParser,
        kvs: KvsParser,
        jioSaavn: JioSaavnParser,
        genericTube: GenericTubeParser
    ): List<SiteParser> = listOf(
        jioSaavn, vimeo, dailymotion, reddit, twitter, facebook, instagram, tiktok,
        xvideos, eporner, mindgeek, beeg, txxx, kvs, genericTube
    )

    @Provides
    @Singleton
    fun provideSiteParserRegistry(
        parsers: List<@JvmSuppressWildcards SiteParser>
    ): SiteParserRegistry = SiteParserRegistry(parsers)
}
