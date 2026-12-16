package com.nova.downloader.engine.extraction

import com.nova.downloader.core.datastore.ExtractorHealthStore
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.StreamingService
import org.schabi.newpipe.extractor.exceptions.ExtractionException
import org.schabi.newpipe.extractor.localization.ContentCountry
import org.schabi.newpipe.extractor.localization.Localization
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton

/**
 * NewPipeExtractor runtime: idempotent init + cheap service routing.
 *
 * The library is pure JVM (no binaries, no Python): "runtime" here only means
 * the process-wide [NewPipe.init] guard and the URL → service dispatch.
 * Blocking calls happen on Dispatchers.IO only (see NewPipeServiceExtractor).
 */
interface NewPipeRuntime {
    /** Pinned version shown in Settings and compared by the health check. Keep in sync with libs.versions.toml. */
    val versionTag: String

    /** Idempotent NewPipe.init; called lazily before every extraction (IO only). */
    fun ensureInitialized()

    /** True when some NewPipe service claims the page URL. Cheap, non-network. */
    fun supportedBy(pageUrl: String): Boolean

    /** The matched service for a page URL, or null. */
    fun serviceFor(pageUrl: String): StreamingService?
}

@Singleton
class NewPipeRuntimeImpl @Inject constructor(
    // Health/version state lives next to the settings store (§10); the runtime
    // only reads it — the kill-switch itself is applied in NewPipeServiceExtractor.
    private val health: ExtractorHealthStore,
    /** Secure DNS shared with the engine: extraction must resolve the same hosts. */
    private val dohDns: com.nova.downloader.core.network.DohDns
) : NewPipeRuntime {

    override val versionTag: String = "v0.26.5"   // must equal libs.versions.toml pin

    private val initialized = AtomicBoolean(false)

    override fun ensureInitialized() {
        if (initialized.get()) return
        synchronized(this) {
            if (initialized.get()) return
            NewPipe.init(
                NewPipeOkHttpDownloader(
                NewPipeOkHttpDownloader.extractionClient(
                    dns = dohDns,
                    allowLocalNetwork = dohDns::isLocalNetworkAllowed
                )
            ),
                Localization("en", "US"),
                ContentCountry("US")
            )
            initialized.set(true)
        }
    }

    override fun supportedBy(pageUrl: String): Boolean = serviceFor(pageUrl) != null

    override fun serviceFor(pageUrl: String): StreamingService? = runCatching {
        NewPipe.getServiceByUrl(pageUrl)
    }.recoverCatching {
        // Some URLs are claimed by a service but rejected by its link handler;
        // treat that as "not supported" so the sniffer path stays in charge.
        if (it is ExtractionException) null else throw it
    }.getOrNull()

    /** Never used at runtime; the store is injected for parity with the spec seam. */
    fun healthStore(): ExtractorHealthStore = health
}
