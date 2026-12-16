package com.nova.downloader.engine.extraction

import com.nova.downloader.core.common.HttpUserAgent
import com.nova.downloader.core.network.PrivateAddressGuardInterceptor
import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.toRequestBody
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request
import org.schabi.newpipe.extractor.downloader.Response
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import java.io.ByteArrayInputStream
import java.util.concurrent.TimeUnit

/**
 * OkHttp bridge for NewPipeExtractor (grabbit's `NewPipeDownloader`,
 * re-implemented for NOVA's stack).
 *
 * Runs on a dedicated OkHttpClient: extraction never shares the download
 * engine's long reads. All library access in NOVA is confined to this bridge +
 * [NewPipeRuntime] + [NewPipeStreamInfoAdapter], so pin drift only touches here.
 */
class NewPipeOkHttpDownloader(
    /** Dedicated client: extraction never shares the download engine's long reads. */
    private val client: OkHttpClient
) : Downloader() {

    override fun execute(request: Request): Response {
        val builder = okhttp3.Request.Builder()
            .url(request.url())
            .method(
                request.httpMethod(),
                request.dataToSend()?.let { it.toRequestBody(null) }
            )
            // Same desktop UA policy as the whole engine (CDN 403s without it).
            .header("User-Agent", HttpUserAgent.BROWSER)
        request.headers().forEach { (name, values) ->
            values.forEach { builder.addHeader(name, it) }
        }
        val response = client.newCall(builder.build()).execute()
        return try {
            if (response.code == 429) {
                response.close()
                throw ReCaptchaException("reCaptcha Challenge requested", request.url())
            }
            val body = response.body ?: return response.toNpe("")
            // Response(String) pin (NewPipeExtractor 0.26.x): the library parses
            // body text (HTML/JSON/player responses); the bridge reads once here.
            response.toNpe(body.string())
        } finally {
            // body fully consumed above; close defensively on error paths
            runCatching { response.close() }
        }
    }

    private fun okhttp3.Response.toNpe(payload: String) = Response(
        code,
        message,
        headers.toMultimap(),
        payload,
        this.request.url.toString()
    )

    companion object {
        /**
         * Dedicated extraction client: short timeouts, redirect-following.
         * [dns] lets the caller inject NOVA's secure resolver (DoH) so site
         * extraction can reach hosts this network's resolver blocks.
         * [allowLocalNetwork] mirrors the Settings opt-in for literal-IP hosts.
         */
        fun extractionClient(
            dns: okhttp3.Dns? = null,
            allowLocalNetwork: () -> Boolean = { false }
        ): OkHttpClient =
            OkHttpClient.Builder()
                .apply { if (dns != null) dns(dns) }
                .addInterceptor(PrivateAddressGuardInterceptor(allowLocalNetwork))
                .addNetworkInterceptor(PrivateAddressGuardInterceptor(allowLocalNetwork))
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(20, TimeUnit.SECONDS)
                // Offline DNS/TLS can outlive connect/read timeouts and leave
                // the grab banner spinning; cap the whole call instead.
                .callTimeout(12, TimeUnit.SECONDS)
                .followRedirects(true)
                .followSslRedirects(true)
                .build()
    }
}
