@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.nova.downloader.feature.player

import android.content.Context
import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSourceException
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import com.nova.downloader.core.common.HttpUserAgent
import com.nova.downloader.core.common.MediaRequestReplay
import com.nova.downloader.core.common.PageContextHeaders
import com.nova.downloader.core.model.MediaRequestData
import com.nova.downloader.core.vault.VaultSession
import java.io.IOException
import java.io.InputStream
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.min
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

/**
 * Referer hand-off between the options sheet (which knows the page a stream
 * was detected on) and the service-side player data source (which fetches
 * the stream). NOVA is a single-activity app with at most one preview in
 * flight at a time, so one process-wide slot is honest state: the shared
 * view model writes [referer] when a preview is requested and clears it
 * when the preview ends, and [NovaHttpDataSource] reads it while opening
 * each request. The [Volatile] read keeps a UI-thread write visible to the
 * playback thread without any locking.
 */
@Singleton
class PreviewHeaderContext @Inject constructor() {
    /** Page URL the current preview was detected on, or null when no preview is active. */
    @Volatile var referer: String? = null
    @Volatile var sourceUrl: String? = null
    @Volatile var requestData: MediaRequestData? = null
}

/**
 * Play-before-download over OkHttp: a Media3 [DataSource] that serves the
 * *same* bytes the download engine would fetch, by replaying the header
 * context the engine already attaches to every media request — the browser
 * [HttpUserAgent.BROWSER] plus [PageContextHeaders.headersFor]'s Referer
 * and cookies for the stream's URL. Hostile CDNs that verify page context
 * therefore serve the player the real stream instead of a login or error
 * page. No new dependency: OkHttp and Media3's DataSource interface are
 * already on the classpath.
 *
 * Byte positions from [DataSpec.position] become `Range` requests, so the
 * player can seek without re-downloading the head of the stream; if the
 * server ignores the range and answers `200 OK` with the full entity, the
 * source skips ahead to the requested position itself.
 *
 * [open] and [read] block the calling playback thread, exactly like
 * Media3's own [androidx.media3.datasource.DefaultHttpDataSource] — Media3
 * invokes data sources on its loading thread, never the UI thread.
 */
class NovaHttpDataSource(
    private val client: OkHttpClient,
    private val pageContext: PageContextHeaders,
    private val previewContext: PreviewHeaderContext
) : BaseDataSource(/* isNetwork = */ true) {

    private var dataSpec: DataSpec? = null
    private var response: Response? = null
    private var body: InputStream? = null
    /** Bytes still to be served for the current open, or unset when unknown. */
    private var bytesRemaining: Long = LENGTH_UNSET
    private var opened = false

    override fun open(dataSpec: DataSpec): Long {
        this.dataSpec = dataSpec
        val scheme = dataSpec.uri.scheme?.lowercase(Locale.US)
        if (scheme != "http" && scheme != "https") {
            throw IOException("NovaHttpDataSource supports http(s) URLs only, got: $scheme")
        }
        val url = dataSpec.uri.toString()
        val referer = previewContext.referer
        val requestBuilder = Request.Builder()
            .url(url)
            .header("User-Agent", HttpUserAgent.BROWSER)
        pageContext.headersFor(url, referer).forEach { (name, value) ->
            requestBuilder.header(name, value)
        }
        // DataSpec-level headers (used by Media3's higher-level loaders) win
        // over the defaults so callers can still override per request.
        dataSpec.httpRequestHeaders?.forEach { (name, value) ->
            requestBuilder.header(name, value)
        }
        val position = dataSpec.position
        val length = dataSpec.length
        if (position != 0L || (length != LENGTH_UNSET && length > 0L)) {
            requestBuilder.header("Range", rangeHeader(position, length))
        }
        val sourceUrl = previewContext.sourceUrl
        if (sourceUrl != null) {
            MediaRequestReplay.apply(
                requestBuilder,
                requestUrl = url,
                sourceUrl = sourceUrl,
                data = previewContext.requestData,
                includeMethodAndBody = url == sourceUrl
            )
        }

        opened = true
        transferStarted(dataSpec)
        val response = try {
            client.newCall(requestBuilder.build()).execute()
        } catch (error: IOException) {
            throw DataSourceException(error, PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED)
        }
        this.response = response
        if (response.code == 416) {
            throw DataSourceException(PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE)
        }
        if (response.code !in 200..299) {
            throw DataSourceException(
                "HTTP ${response.code} while opening $url",
                PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS
            )
        }
        val responseBody = response.body ?: throw IOException("HTTP response has no body")
        val stream = responseBody.byteStream()
        body = stream

        val contentLength = responseBody.contentLength()
        var remaining = if (contentLength > 0L) contentLength else LENGTH_UNSET
        if (response.code == 200 && position > 0L) {
            // The server ignored the Range and returned the full entity:
            // serve the requested slice by skipping to the position.
            if (remaining != LENGTH_UNSET) remaining -= position
            skipFully(stream, position)
        }
        if (remaining != LENGTH_UNSET && length != LENGTH_UNSET) {
            remaining = min(remaining, length)
        }
        bytesRemaining = remaining
        return remaining
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (bytesRemaining == 0L) return C.RESULT_END_OF_INPUT
        val stream = body ?: throw IOException("Attempted to read from a closed source")
        val maxToRead = if (bytesRemaining == LENGTH_UNSET) {
            length
        } else {
            min(length.toLong(), bytesRemaining).toInt()
        }
        val read = try {
            stream.read(buffer, offset, maxToRead)
        } catch (error: IOException) {
            throw DataSourceException(error, PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED)
        }
        if (read < 0) {
            if (bytesRemaining != LENGTH_UNSET) {
                // The server promised more bytes than it delivered.
                throw DataSourceException(PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE)
            }
            return C.RESULT_END_OF_INPUT
        }
        if (bytesRemaining != LENGTH_UNSET) bytesRemaining -= read
        bytesTransferred(read)
        return read
    }

    override fun getUri(): Uri? = response?.let { Uri.parse(it.request.url.toString()) }

    override fun getResponseHeaders(): Map<String, List<String>> =
        response?.headers?.toMultimap() ?: emptyMap()

    override fun close() {
        val response = this.response
        this.response = null
        this.body = null
        if (response != null) {
            // Releases the OkHttp call together with its body stream.
            runCatching { response.close() }
        }
        if (opened) {
            opened = false
            transferEnded()
            dataSpec = null
        }
    }

    /** `bytes=3-` (open-ended) or `bytes=3-15` (bounded by the DataSpec length). */
    private fun rangeHeader(position: Long, length: Long): String {
        val end = if (length != LENGTH_UNSET && length > 0L) (position + length - 1).toString() else ""
        return "bytes=$position-$end"
    }

    private companion object {
        /**
         * Media3's unset marker is an Int constant while the DataSpec fields
         * holding it are long; widening it once keeps every comparison typed.
         */
        val LENGTH_UNSET: Long = C.LENGTH_UNSET.toLong()
    }

    /**
     * Skips exactly [bytes] on [stream]. [InputStream.skip] may return early
     * or refuse to move, so a short read drains the stream instead; hitting
     * EOF before the position means the server lied about the entity.
     */
    private fun skipFully(stream: InputStream, bytes: Long) {
        var remaining = bytes
        val scratch = ByteArray(DEFAULT_BUFFER_SIZE)
        while (remaining > 0L) {
            val skipped = stream.skip(remaining)
            if (skipped > 0L) {
                remaining -= skipped
                continue
            }
            val read = stream.read(scratch)
            if (read < 0) throw IOException("Stream ended before the requested position $bytes")
            remaining -= read
        }
    }
}

/**
 * Media3 [DataSource.Factory] for preview streams: every instance resolves
 * its headers per URI at open time (browser User-Agent + the page
 * context's Referer/cookies), so one factory serves any preview URL the
 * options sheet can publish.
 */
class NovaPreviewDataSourceFactory(
    private val client: OkHttpClient,
    private val pageContext: PageContextHeaders,
    private val previewContext: PreviewHeaderContext
) : DataSource.Factory {
    override fun createDataSource(): DataSource =
        NovaHttpDataSource(client, pageContext, previewContext)
}

/**
 * The service player's root data source factory. [DefaultDataSource] keeps
 * every non-http(s) scheme (file, content, asset) on the platform sources —
 * local library playback stays byte-for-byte what it was — and delegates
 * http(s) URIs to [NovaHttpDataSource] so preview streams get the same
 * header replay the download engine performs. `nova-vault://` URIs reach
 * [VaultDataSource] through [NovaSchemeDataSource].
 */
class NovaDataSourceFactory(
    context: Context,
    client: OkHttpClient,
    pageContext: PageContextHeaders,
    previewContext: PreviewHeaderContext,
    vaultSession: VaultSession
) : DataSource.Factory {
    private val delegate: DataSource.Factory = DefaultDataSource.Factory(
        context,
        NovaSchemeDataSourceFactory(client, pageContext, previewContext, vaultSession)
    )

    override fun createDataSource(): DataSource = delegate.createDataSource()
}
