@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.nova.downloader.feature.player

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSourceException
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import com.google.crypto.tink.StreamingAead
import com.nova.downloader.core.common.PageContextHeaders
import com.nova.downloader.core.vault.VaultSession
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.channels.SeekableByteChannel
import java.nio.file.StandardOpenOption
import java.util.Locale
import java.util.concurrent.CopyOnWriteArrayList
import okhttp3.OkHttpClient

/**
 * Media3 [androidx.media3.datasource.DataSource] that decrypts a vault file on
 * the fly through Tink's **seekable** decrypting channel.
 *
 * `newSeekableDecryptingChannel` is required: the non-seekable
 * `newDecryptingChannel` cannot satisfy Media3's position/range requests. No
 * plaintext is written to disk. The channel is one-shot and confined to the
 * playback thread; create a new instance per playback and never share it
 * between players.
 *
 * [plaintextLength] must come from the Room row / vault header, not from the
 * ciphertext file size: Tink's seekable channel does not know the plaintext
 * size before its first read and `size()` is not the plaintext length.
 *
 * When the vault locks on `ON_STOP`, close this source before clearing the
 * keyset reference.
 */
class VaultDataSource(
    private val ciphertextFile: File,
    private val streamingAead: StreamingAead,
    aad: ByteArray,
    val plaintextLength: Long,
    private val contentUri: Uri
) : BaseDataSource(/* isNetwork = */ false) {

    private val aad: ByteArray = aad.copyOf()
    private var channel: SeekableByteChannel? = null
    private var bytesRemaining: Long = 0
    private var opened = false

    init {
        require(plaintextLength >= 0) { "Plaintext length must not be negative" }
    }

    override fun open(dataSpec: DataSpec): Long {
        close()
        if (dataSpec.position < 0 || dataSpec.position > plaintextLength) {
            throw DataSourceException(
                "Vault position ${dataSpec.position} is outside 0..$plaintextLength",
                PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE
            )
        }
        transferInitializing(dataSpec)

        val fileChannel = try {
            FileChannel.open(ciphertextFile.toPath(), StandardOpenOption.READ)
        } catch (error: IOException) {
            throw DataSourceException(
                error,
                if (ciphertextFile.exists()) {
                    PlaybackException.ERROR_CODE_IO_UNSPECIFIED
                } else {
                    PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND
                }
            )
        }
        val decrypting = try {
            streamingAead.newSeekableDecryptingChannel(fileChannel, aad)
        } catch (error: Exception) {
            runCatching { fileChannel.close() }
            throw DataSourceException(error, PlaybackException.ERROR_CODE_IO_UNSPECIFIED)
        }
        try {
            decrypting.position(dataSpec.position)
        } catch (error: IOException) {
            runCatching { decrypting.close() }
            throw DataSourceException(error, PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE)
        }

        channel = decrypting
        val available = plaintextLength - dataSpec.position
        val bounded = dataSpec.length != C.LENGTH_UNSET.toLong()
        bytesRemaining = if (bounded) minOf(dataSpec.length, available) else available
        opened = true
        transferStarted(dataSpec)
        // Media3 contract: a bounded request reports the requested length even
        // when it extends past EOF; read() then returns RESULT_END_OF_INPUT.
        return if (bounded) dataSpec.length else available
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (bytesRemaining == 0L) return C.RESULT_END_OF_INPUT
        val channel = channel ?: throw DataSourceException(
            "Vault source is not open",
            PlaybackException.ERROR_CODE_IO_UNSPECIFIED
        )
        val maxToRead = minOf(length.toLong(), bytesRemaining).toInt()
        val target = ByteBuffer.wrap(buffer, offset, maxToRead)
        val read = try {
            channel.read(target)
        } catch (error: IOException) {
            throw DataSourceException(error, PlaybackException.ERROR_CODE_IO_UNSPECIFIED)
        }
        if (read < 0) {
            bytesRemaining = 0
            return C.RESULT_END_OF_INPUT
        }
        bytesRemaining -= read
        bytesTransferred(read)
        return read
    }

    /** Media3 contract: null while the source is not open. */
    override fun getUri(): Uri? = if (opened) contentUri else null

    override fun close() {
        val openChannel = channel
        channel = null
        bytesRemaining = 0
        var failure: IOException? = null
        if (openChannel != null) {
            try {
                openChannel.close()
            } catch (error: IOException) {
                failure = error
            }
        }
        if (opened) {
            opened = false
            transferEnded()
        }
        if (failure != null) {
            throw DataSourceException(failure, PlaybackException.ERROR_CODE_IO_UNSPECIFIED)
        }
    }

    companion object {
        /** Opaque URI scheme for vault playback; never expose a filesystem path. */
        const val SCHEME = "nova-vault"

        fun contentUri(taskId: String): Uri = Uri.Builder()
            .scheme(SCHEME)
            .authority("vault")
            .appendPath(taskId)
            .build()
    }
}

/**
 * Routes one service-player data source by URI scheme.
 *
 * The Media3 factory has no URI when it creates the source, so the decision is
 * deferred to [open]. Local/vault playback never touches the network; preview
 * and remote URLs keep using [NovaHttpDataSource]. Every listener registered
 * on the router is attached to the concrete source exactly once, so transfer
 * events are not counted twice.
 */
class NovaSchemeDataSource(
    private val client: OkHttpClient,
    private val pageContext: PageContextHeaders,
    private val previewContext: PreviewHeaderContext,
    private val vaultSession: VaultSession
) : DataSource {

    private val listeners = CopyOnWriteArrayList<TransferListener>()
    private var delegate: DataSource? = null

    override fun addTransferListener(transferListener: TransferListener) {
        listeners += transferListener
    }

    override fun open(dataSpec: DataSpec): Long {
        close()
        val source = when (dataSpec.uri.scheme?.lowercase(Locale.US)) {
            VaultDataSource.SCHEME -> vaultSource(dataSpec.uri)
            else -> NovaHttpDataSource(client, pageContext, previewContext)
        }
        listeners.forEach(source::addTransferListener)
        delegate = source
        return source.open(dataSpec)
    }

    private fun vaultSource(uri: Uri): DataSource {
        val taskId = runCatching { uri.pathSegments.lastOrNull() }.getOrNull()
        val entry = taskId?.let(vaultSession::playbackEntry)
        if (taskId.isNullOrBlank() || entry == null) {
            throw DataSourceException(
                "Vault playback is locked or the item is not registered",
                PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND
            )
        }
        return VaultDataSource(
            ciphertextFile = entry.file,
            streamingAead = entry.streamingAead,
            aad = entry.aad,
            plaintextLength = entry.plaintextLength,
            contentUri = uri
        )
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        val source = delegate ?: throw DataSourceException(
            "Vault source is not open",
            PlaybackException.ERROR_CODE_IO_UNSPECIFIED
        )
        return source.read(buffer, offset, length)
    }

    override fun getUri(): Uri? = delegate?.uri

    override fun getResponseHeaders(): Map<String, List<String>> =
        delegate?.responseHeaders ?: emptyMap()

    override fun close() {
        val source = delegate
        delegate = null
        source?.close()
    }
}

/** Factory for [NovaSchemeDataSource]; one instance per player is enough. */
class NovaSchemeDataSourceFactory(
    private val client: OkHttpClient,
    private val pageContext: PageContextHeaders,
    private val previewContext: PreviewHeaderContext,
    private val vaultSession: VaultSession
) : DataSource.Factory {
    override fun createDataSource(): DataSource =
        NovaSchemeDataSource(client, pageContext, previewContext, vaultSession)
}
