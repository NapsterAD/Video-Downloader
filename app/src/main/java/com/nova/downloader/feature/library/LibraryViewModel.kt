package com.nova.downloader.feature.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nova.downloader.R
import com.nova.downloader.core.common.DownloadFileManager
import com.nova.downloader.core.common.DownloadStoragePaths
import com.nova.downloader.core.common.NoopPublicMediaPublisher
import com.nova.downloader.core.common.PublicMediaPublisher
import com.nova.downloader.core.common.UrlValidator
import com.nova.downloader.core.datastore.NoopPlaybackPositions
import com.nova.downloader.core.datastore.PlaybackPositions
import com.nova.downloader.core.model.DownloadStatus
import com.nova.downloader.core.model.DownloadTask
import com.nova.downloader.core.model.LibraryFilter
import com.nova.downloader.core.model.LibraryItem
import com.nova.downloader.core.model.LibrarySort
import com.nova.downloader.core.model.OutputProfile
import com.nova.downloader.core.model.toLibraryItem
import com.nova.downloader.core.vault.VaultPendingMoves
import com.nova.downloader.core.vault.VaultRepository
import com.nova.downloader.core.vault.VaultResult
import com.nova.downloader.engine.conversion.ConversionOptions
import com.nova.downloader.engine.conversion.MediaConverter
import com.nova.downloader.engine.conversion.NoopMediaConverter
import com.nova.downloader.engine.downloader.DownloadRepository
import com.nova.downloader.engine.media.ContainerMetadataTagger
import com.nova.downloader.engine.muxer.AvMuxer
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import java.util.UUID
import javax.inject.Inject

/** Library is derived from completed downloads — one source of truth. */
@HiltViewModel
class LibraryViewModel @Inject constructor(
    private val repository: DownloadRepository,
    private val files: DownloadFileManager,
    private val muxer: AvMuxer,
    private val vault: VaultRepository,
    private val containerTagger: ContainerMetadataTagger = ContainerMetadataTagger.Noop,
    private val publicMedia: PublicMediaPublisher = NoopPublicMediaPublisher,
    private val converter: MediaConverter = NoopMediaConverter,
    private val playbackPositions: PlaybackPositions = NoopPlaybackPositions
) : ViewModel() {

    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()

    private val _filter = MutableStateFlow(LibraryFilter.ALL)
    val filter: StateFlow<LibraryFilter> = _filter.asStateFlow()

    private val _sort = MutableStateFlow(LibrarySort.RECENT)
    val sort: StateFlow<LibrarySort> = _sort.asStateFlow()

    /**
     * Rows with an in-flight file operation. Shared across operations so a row
     * cannot be vaulted while its audio is still being copied (or vice versa).
     */
    private val _busyIds = MutableStateFlow<Set<String>>(emptySet())

    /** Rows currently having their audio track extracted (busy indicator). */
    private val _extractingIds = MutableStateFlow<Set<String>>(emptySet())
    val extractingIds: StateFlow<Set<String>> = _extractingIds.asStateFlow()

    /** One-shot result message for the extraction; null when nothing to show. */
    private val _extractionMessage = MutableStateFlow<Int?>(null)
    val extractionMessage: StateFlow<Int?> = _extractionMessage.asStateFlow()

    /**
     * Incrementing stamp bumped on every emitted extraction message. A plain
     * message id would swallow a repeated result as a duplicate value and the
     * banner's auto-hide timer would not restart; the stamp gives every message
     * a fresh window.
     */
    private val _extractionMessageStamp = MutableStateFlow(0)
    val extractionMessageStamp: StateFlow<Int> = _extractionMessageStamp.asStateFlow()

    /** Rows currently moving into or out of the vault (busy indicator). */
    private val _vaultingIds = MutableStateFlow<Set<String>>(emptySet())
    val vaultingIds: StateFlow<Set<String>> = _vaultingIds.asStateFlow()

    /** One-shot result message for the last vault move; null when nothing to show. */
    private val _vaultMessage = MutableStateFlow<Int?>(null)
    val vaultMessage: StateFlow<Int?> = _vaultMessage.asStateFlow()

    /** Per-message stamp for [vaultMessage]; see [extractionMessageStamp]. */
    private val _vaultMessageStamp = MutableStateFlow(0)
    val vaultMessageStamp: StateFlow<Int> = _vaultMessageStamp.asStateFlow()

    /**
     * True when a requested move needs the Vault screen first (setup or
     * unlock). The Library consumes this and navigates; the id itself lives in
     * [VaultPendingMoves] so the Vault can finish the move after unlocking.
     */
    private val _vaultNavigation = MutableStateFlow(false)
    val vaultNavigation: StateFlow<Boolean> = _vaultNavigation.asStateFlow()

    /**
     * True until the first database emission lands, so the empty state never
     * flashes over the initial load frame.
     */
    private val _isLoading = MutableStateFlow(true)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    /**
     * Vaulted rows, same mapping as [visibleItems]. The Library owns hiding
     * vaulted items (see [visibleItems]); this projection feeds the Vault
     * screen behind the biometric gate.
     */
    val vaulted: StateFlow<List<LibraryItem>> = repository.observeVaulted()
        .map { tasks -> tasks.map { it.toLibraryItem() } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), emptyList())

    /** Unfiltered counts for the Library's category chips. */
    val allItems: StateFlow<List<LibraryItem>> = repository.observeCompleted()
        .map { tasks -> tasks.filterNot { it.vaulted }.map { it.toLibraryItem() } }
        .onEach { _isLoading.value = false }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), emptyList())

    /**
     * Bumped when the screen returns from playback: saved positions are not a
     * Room row, so the item list alone cannot observe a new resume point.
     */
    private val _resumeRefresh = MutableStateFlow(0)

    /**
     * Resume offsets (ms) for completed files past [RESUME_POSITION_MIN_MS],
     * keyed by the same local path the player persists under. Re-read when
     * rows change or [refreshResumePositions] is called on screen return.
     */
    val resumePositions: StateFlow<Map<String, Long>> =
        combine(allItems, _resumeRefresh) { items, _ -> items }
            .map { items ->
                withContext(Dispatchers.IO) {
                    items.mapNotNull { item ->
                        val key = item.localPath.takeIf { it.isNotBlank() }
                            ?: return@mapNotNull null
                        val position = playbackPositions.positionFor(key)
                        if (position >= RESUME_POSITION_MIN_MS) key to position else null
                    }.toMap()
                }
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), emptyMap())

    /** Re-reads saved playback positions, e.g. when the Library returns to the foreground. */
    fun refreshResumePositions() {
        _resumeRefresh.update { it + 1 }
    }

    val visibleItems: Flow<List<LibraryItem>> = combine(
        repository.observeCompleted(), _query, _filter, _sort
    ) { tasks, text, selected, order ->
        // Vaulted rows live in the Vault screen only; the Library shows
        // non-vaulted items.
        tasks.filterNot { it.vaulted }
            .map { it.toLibraryItem() }
            .filter { matchesFilter(it, selected) && matchesQuery(it, text) }
            .let { items -> sortItems(items, order) }
    }

    fun setQuery(text: String) { _query.value = text }
    fun setFilter(filter: LibraryFilter) { _filter.value = filter }
    fun setSort(sort: LibrarySort) { _sort.value = sort }
    fun consumeExtractionMessage() { _extractionMessage.value = null }
    fun consumeVaultMessage() { _vaultMessage.value = null }
    fun consumeVaultNavigation() { _vaultNavigation.value = false }

    /** Claims [id] for one file operation; false when another op already holds it. */
    private fun claimBusy(id: String): Boolean {
        var claimed = false
        _busyIds.update { current ->
            if (id in current) {
                claimed = false
                current
            } else {
                claimed = true
                current + id
            }
        }
        return claimed
    }

    private fun releaseBusy(id: String) {
        _busyIds.update { it - id }
    }

    /** Publishes a one-shot file-operation result together with a fresh banner stamp. */
    private fun emitExtractionMessage(message: Int) {
        _extractionMessage.value = message
        _extractionMessageStamp.update { it + 1 }
    }

    /** Publishes a one-shot vault result together with a fresh banner stamp. */
    private fun emitVaultMessage(message: Int) {
        _vaultMessage.value = message
        _vaultMessageStamp.update { it + 1 }
    }

    fun delete(id: String) {
        viewModelScope.launch {
            val task = repository.get(id) ?: return@launch
            val deleted = files.delete(task.destinationPath)
            if (deleted || !files.exists(task.destinationPath)) {
                repository.delete(id)
            } else {
                // The row stays because the file is still there; say so
                // instead of letting the row reappear without explanation.
                emitExtractionMessage(R.string.library_delete_failed)
            }
        }
    }

    fun deleteSelected(ids: Set<String>) {
        if (ids.isEmpty()) return
        viewModelScope.launch {
            // Report once for the batch: N identical banners would only
            // obscure the one fact that matters (some files were not removed).
            var failed = false
            ids.forEach { id ->
                val task = repository.get(id) ?: return@forEach
                val deleted = files.delete(task.destinationPath)
                if (deleted || !files.exists(task.destinationPath)) {
                    repository.delete(id)
                } else {
                    failed = true
                }
            }
            if (failed) emitExtractionMessage(R.string.library_delete_failed)
        }
    }

    fun moveSelectedToVault(ids: Set<String>) {
        if (ids.isEmpty()) return
        viewModelScope.launch {
            for (id in ids) {
                if (!claimBusy(id)) continue
                try {
                    val task = repository.get(id)
                    if (task == null || task.status != DownloadStatus.COMPLETED || task.vaulted) continue
                    _vaultingIds.update { it + id }
                    when (vault.moveToVault(task)) {
                        VaultResult.Success -> emitVaultMessage(R.string.vault_moved_done)
                        VaultResult.MissingFile, is VaultResult.CopyFailed ->
                            emitVaultMessage(R.string.vault_move_failed)
                        VaultResult.Locked, VaultResult.NotSetUp -> {
                            VaultPendingMoves.set(id)
                            _vaultNavigation.value = true
                            emitVaultMessage(R.string.vault_unlock_to_move)
                            return@launch
                        }
                    }
                } finally {
                    _vaultingIds.update { it - id }
                    releaseBusy(id)
                }
            }
        }
    }

    fun convertSelectedToMp3(
        ids: Set<String>,
        bitrateKbps: Int? = com.nova.downloader.engine.conversion.ConversionBitrates.VBR_V0
    ) {
        ids.forEach { id ->
            convertToAudioProfile(id, OutputProfile.AUDIO_MP3, bitrateKbps)
        }
    }

    /**
     * Moves a completed item (audio included) into the vault. The engine
     * performs the file relocation on Dispatchers.IO and reports a typed
     * result; a row already inside the vault is skipped — the vault owns it.
     */
    fun moveToVault(id: String) {
        if (!claimBusy(id)) return
        viewModelScope.launch {
            try {
                val task = repository.get(id)
                if (task == null || task.status != DownloadStatus.COMPLETED || task.vaulted) return@launch
                _vaultingIds.update { it + id }
                when (val result = vault.moveToVault(task)) {
                    VaultResult.Success -> emitVaultMessage(R.string.vault_moved_done)
                    VaultResult.MissingFile, is VaultResult.CopyFailed ->
                        emitVaultMessage(R.string.vault_move_failed)
                    VaultResult.Locked, VaultResult.NotSetUp -> {
                        // The move needs the keyset. Record the hand-off and
                        // open the Vault; it finishes the move after setup or
                        // unlock instead of failing here.
                        VaultPendingMoves.set(id)
                        _vaultNavigation.value = true
                        emitVaultMessage(R.string.vault_unlock_to_move)
                    }
                }
            } finally {
                _vaultingIds.update { it - id }
                releaseBusy(id)
            }
        }
    }

    /**
     * Moves a vaulted item back into the public download root. A successful
     * restore is its own feedback — the row visibly reappears in the
     * Library — so only failures emit a one-shot message.
     */
    fun restoreFromVault(id: String) {
        if (!claimBusy(id)) return
        viewModelScope.launch {
            try {
                val task = repository.get(id) ?: return@launch
                if (!task.vaulted) return@launch
                _vaultingIds.update { it + id }
                if (vault.restore(id) != VaultResult.Success) {
                    emitVaultMessage(R.string.vault_restore_failed)
                }
            } finally {
                _vaultingIds.update { it - id }
                releaseBusy(id)
            }
        }
    }

    /** Removes a vaulted row's file and history entry (vault-scoped delete). */
    fun deleteVaulted(id: String) {
        viewModelScope.launch {
            val task = repository.get(id) ?: return@launch
            if (task.vaulted) vault.deleteVaulted(id)
        }
    }

    fun supportedAudioConversionProfiles(): Set<OutputProfile> =
        listOf(OutputProfile.AUDIO_M4A, OutputProfile.AUDIO_MP3, OutputProfile.AUDIO_OPUS)
            .filterTo(linkedSetOf()) { it == OutputProfile.AUDIO_M4A || converter.isSupported(it) }

    fun isSubtitleBurningSupported(): Boolean = converter.isSupported(OutputProfile.COMPATIBLE_MP4)

    /**
     * Converts a completed video or audio Library entry into [targetProfile]
     * (`M4A`, `MP3`, or `OPUS`) with an optional [bitrateKbps] override,
     * preserving metadata tags & cover art and publishing into shared music storage.
     */
    fun convertToAudioProfile(
        id: String,
        targetProfile: OutputProfile,
        bitrateKbps: Int? = null
    ) {
        if (!targetProfile.isAudioOnly) return
        if (!claimBusy(id)) return
        viewModelScope.launch(Dispatchers.IO) {
            var tempSource: File? = null
            var tempArt: File? = null
            var stagedOut: File? = null
            try {
                val task = repository.get(id)
                if (task == null || task.vaulted) return@launch
                if (targetProfile == OutputProfile.AUDIO_M4A &&
                    bitrateKbps == null &&
                    !task.mimeType.startsWith("audio/") &&
                    !DownloadStoragePaths.isContentUri(task.destinationPath)
                ) {
                    extractAudioUnlocked(task)
                    return@launch
                }

                _extractingIds.update { it + id }
                try {
                    val sourceFile = if (DownloadStoragePaths.isContentUri(task.destinationPath)) {
                        files.copyContentUriToTemp(task.destinationPath, MAX_SOURCE_COPY_BYTES)
                            ?.also { tempSource = it }
                    } else {
                        File(task.destinationPath).takeIf { it.isFile && it.length() > 0L }
                    } ?: run {
                        emitExtractionMessage(R.string.library_convert_failed)
                        return@launch
                    }

                    val ext = requireNotNull(targetProfile.outputExtension)
                    val targetMime = requireNotNull(targetProfile.outputMimeType)
                    val workspace = files.conversionWorkspace() ?: sourceFile.parentFile ?: run {
                        emitExtractionMessage(R.string.library_convert_failed)
                        return@launch
                    }
                    workspace.mkdirs()

                    val stem = UrlValidator.safeFileName(task.title.ifBlank { sourceFile.nameWithoutExtension })
                    stagedOut = uniqueOutputFile(workspace, stem, ext)
                    tempArt = if (targetProfile == OutputProfile.AUDIO_MP3) {
                        containerTagger.resolveArtworkTempFile(
                            thumbUrl = task.thumbUrl,
                            fallbackVideoForArtwork = sourceFile.takeIf { !task.mimeType.startsWith("audio/") },
                            tempDir = workspace
                        )
                    } else null

                    val result = runCatching {
                        converter.convert(
                            input = sourceFile,
                            output = stagedOut!!,
                            allowedRoot = workspace,
                            profile = targetProfile,
                            options = ConversionOptions(
                                audioBitrateKbps = bitrateKbps,
                                title = task.title,
                                artist = task.artist,
                                album = task.album,
                                releaseYear = task.releaseYear,
                                trackNumber = task.trackNumber,
                                coverArtFile = tempArt
                            )
                        )
                    }.getOrNull()

                    val outFile = result?.file
                    if (outFile == null || !outFile.isFile || outFile.length() <= 0L) {
                        emitExtractionMessage(R.string.library_convert_failed)
                        return@launch
                    }

                    containerTagger.tagMediaFile(
                        target = outFile,
                        title = task.title,
                        artist = task.artist,
                        thumbUrl = task.thumbUrl,
                        mimeType = targetMime,
                        fallbackVideoForArtwork = sourceFile.takeIf { !task.mimeType.startsWith("audio/") },
                        album = task.album,
                        releaseYear = task.releaseYear,
                        trackNumber = task.trackNumber
                    )

                    val published = publicMedia.publish(outFile, task.title, targetMime)
                    val finalPath: String
                    val finalName: String
                    val finalSize = outFile.length()
                    if (published != null) {
                        if (published.path != outFile.absolutePath) outFile.delete()
                        finalPath = published.path
                        finalName = published.fileName
                    } else {
                        publicMedia.scan(outFile.absolutePath, targetMime)
                        finalPath = outFile.absolutePath
                        finalName = outFile.name
                    }
                    stagedOut = null

                    repository.upsert(
                        DownloadTask(
                            id = "ex-${UUID.randomUUID()}",
                            title = task.title,
                            artist = task.artist,
                            thumbUrl = task.thumbUrl,
                            sourceUrl = task.sourceUrl,
                            resolvedUrl = task.sourceUrl,
                            pageUrl = task.pageUrl,
                            format = ext.uppercase(Locale.ROOT),
                            quality = com.nova.downloader.engine.conversion.ConversionBitrates.formatQualityLabel(bitrateKbps) ?: "Audio",
                            totalBytes = finalSize,
                            downloadedBytes = finalSize,
                            status = DownloadStatus.COMPLETED,
                            fileName = finalName,
                            mimeType = targetMime,
                            destinationPath = finalPath,
                            outputProfile = targetProfile,
                            audioBitrateKbps = bitrateKbps,
                            album = task.album,
                            releaseYear = task.releaseYear,
                            trackNumber = task.trackNumber,
                            createdAt = System.currentTimeMillis(),
                            updatedAt = System.currentTimeMillis()
                        )
                    )
                    emitExtractionMessage(R.string.library_convert_done)
                } finally {
                    _extractingIds.update { it - id }
                }
            } finally {
                tempSource?.delete()
                tempArt?.delete()
                stagedOut?.delete()
                releaseBusy(id)
            }
        }
    }

    /**
     * Hard-burns a user-selected `.srt`, `.vtt`, or `.ass` caption file into
     * a completed Library video and saves the resulting MP4 as a new Library item.
     */
    fun burnSubtitleIntoVideo(id: String, subtitleUriOrPath: String) {
        if (subtitleUriOrPath.isBlank()) return
        if (!claimBusy(id)) return
        viewModelScope.launch(Dispatchers.IO) {
            var tempSource: File? = null
            var tempSub: File? = null
            var stagedOut: File? = null
            try {
                val task = repository.get(id)
                if (task == null || task.mimeType.startsWith("audio/") || task.vaulted) return@launch
                _extractingIds.update { it + id }
                try {
                    val sourceFile = if (DownloadStoragePaths.isContentUri(task.destinationPath)) {
                        files.copyContentUriToTemp(task.destinationPath, MAX_SOURCE_COPY_BYTES)
                            ?.also { tempSource = it }
                    } else {
                        File(task.destinationPath).takeIf { it.isFile && it.length() > 0L }
                    } ?: run {
                        emitExtractionMessage(R.string.library_burn_subtitles_failed)
                        return@launch
                    }

                    val subFile = if (DownloadStoragePaths.isContentUri(subtitleUriOrPath)) {
                        files.copyContentUriToTemp(subtitleUriOrPath, MAX_SUBTITLE_BYTES)
                            ?.also { tempSub = it }
                    } else {
                        File(subtitleUriOrPath).takeIf { it.isFile && it.length() in 1L..MAX_SUBTITLE_BYTES }
                    } ?: run {
                        emitExtractionMessage(R.string.library_burn_subtitles_failed)
                        return@launch
                    }

                    val workspace = files.conversionWorkspace() ?: sourceFile.parentFile ?: run {
                        emitExtractionMessage(R.string.library_burn_subtitles_failed)
                        return@launch
                    }
                    workspace.mkdirs()

                    val outputTitle = "${task.title.ifBlank { sourceFile.nameWithoutExtension }} (Subtitled)"
                    val stem = UrlValidator.safeFileName(outputTitle)
                    stagedOut = uniqueOutputFile(workspace, stem, "mp4")

                    val result = runCatching {
                        converter.convert(
                            input = sourceFile,
                            output = stagedOut!!,
                            allowedRoot = workspace,
                            profile = OutputProfile.COMPATIBLE_MP4,
                            options = ConversionOptions(
                                subtitleFile = subFile,
                                title = outputTitle,
                                artist = task.artist,
                                album = task.album,
                                releaseYear = task.releaseYear
                            )
                        )
                    }.getOrNull()

                    val outFile = result?.file
                    if (outFile == null || !outFile.isFile || outFile.length() <= 0L) {
                        emitExtractionMessage(R.string.library_burn_subtitles_failed)
                        return@launch
                    }

                    containerTagger.tagMediaFile(
                        target = outFile,
                        title = outputTitle,
                        artist = task.artist,
                        thumbUrl = task.thumbUrl,
                        mimeType = "video/mp4",
                        fallbackVideoForArtwork = sourceFile,
                        album = task.album,
                        releaseYear = task.releaseYear
                    )

                    val published = publicMedia.publish(outFile, outputTitle, "video/mp4")
                    val finalPath: String
                    val finalName: String
                    val finalSize = outFile.length()
                    if (published != null) {
                        if (published.path != outFile.absolutePath) outFile.delete()
                        finalPath = published.path
                        finalName = published.fileName
                    } else {
                        publicMedia.scan(outFile.absolutePath, "video/mp4")
                        finalPath = outFile.absolutePath
                        finalName = outFile.name
                    }
                    stagedOut = null

                    repository.upsert(
                        DownloadTask(
                            id = "burn-${UUID.randomUUID()}",
                            title = outputTitle,
                            artist = task.artist,
                            thumbUrl = task.thumbUrl,
                            sourceUrl = task.sourceUrl,
                            resolvedUrl = task.sourceUrl,
                            pageUrl = task.pageUrl,
                            format = "MP4",
                            quality = task.quality,
                            totalBytes = finalSize,
                            downloadedBytes = finalSize,
                            status = DownloadStatus.COMPLETED,
                            fileName = finalName,
                            mimeType = "video/mp4",
                            destinationPath = finalPath,
                            outputProfile = OutputProfile.COMPATIBLE_MP4,
                            album = task.album,
                            releaseYear = task.releaseYear,
                            createdAt = System.currentTimeMillis(),
                            updatedAt = System.currentTimeMillis()
                        )
                    )
                    emitExtractionMessage(R.string.library_burn_subtitles_done)
                } finally {
                    _extractingIds.update { it - id }
                }
            } finally {
                tempSource?.delete()
                tempSub?.delete()
                stagedOut?.delete()
                releaseBusy(id)
            }
        }
    }

    /**
     * Copies the audio track of a completed video into a standalone file that
     * becomes a new library row (stream copy, no re-encode). Fails honestly
     * when the file has no muxable audio track.
     */
    fun extractAudio(id: String) {
        if (!claimBusy(id)) return
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val task = repository.get(id)
                // Extraction is unavailable for vaulted rows: the copy would land
                // beside the hidden file and appear as a public library entry.
                if (task == null || task.mimeType.startsWith("audio/") || task.vaulted) return@launch
                extractAudioUnlocked(task)
            } finally {
                releaseBusy(id)
            }
        }
    }

    private suspend fun extractAudioUnlocked(task: DownloadTask) {
        _extractingIds.update { it + task.id }
        try {
            val source = File(task.destinationPath)
            val output = if (source.exists()) {
                uniqueAudioOutput(source)
            } else null
            val ok = output != null &&
                runCatching { muxer.extractAudio(source.path, output.path) }.getOrDefault(false)
            if (ok && output!!.exists() && output.length() > 0L) {
                containerTagger.tagMediaFile(
                    target = output,
                    title = task.title,
                    artist = task.artist,
                    thumbUrl = task.thumbUrl,
                    mimeType = "audio/mp4",
                    fallbackVideoForArtwork = source,
                    album = task.album,
                    releaseYear = task.releaseYear,
                    trackNumber = task.trackNumber
                )
                runCatching { publicMedia.scan(output.absolutePath, "audio/mp4") }
                val finalLength = output.length().takeIf { it > 0L } ?: 0L
                repository.upsert(
                    DownloadTask(
                        id = "ex-${UUID.randomUUID()}",
                        title = task.title,
                        artist = task.artist,
                        thumbUrl = task.thumbUrl,
                        sourceUrl = task.sourceUrl,
                        resolvedUrl = task.sourceUrl,
                        pageUrl = task.pageUrl,
                        format = "M4A",
                        quality = "Audio",
                        totalBytes = finalLength,
                        downloadedBytes = finalLength,
                        status = DownloadStatus.COMPLETED,
                        fileName = output.name,
                        mimeType = "audio/mp4",
                        destinationPath = output.absolutePath,
                        album = task.album,
                        releaseYear = task.releaseYear,
                        trackNumber = task.trackNumber,
                        createdAt = System.currentTimeMillis(),
                        updatedAt = System.currentTimeMillis()
                    )
                )
                emitExtractionMessage(R.string.library_extract_done)
            } else {
                output?.delete()
                emitExtractionMessage(R.string.library_extract_failed)
            }
        } finally {
            _extractingIds.update { it - task.id }
        }
    }

    /**
     * Single source of truth for the Library's category membership: the filter
     * itself and the chips' counts must always agree.
     */
    fun matchesFilter(item: LibraryItem, filter: LibraryFilter) = when (filter) {
        LibraryFilter.ALL -> true
        LibraryFilter.VIDEOS -> item.mimeType.startsWith("video/")
        LibraryFilter.AUDIO -> item.isAudio
    }

    private fun matchesQuery(item: LibraryItem, text: String): Boolean {
        val needle = text.trim()
        return needle.isEmpty() || item.title.contains(needle, ignoreCase = true) ||
            item.artist.contains(needle, ignoreCase = true) ||
            item.fileName.contains(needle, ignoreCase = true)
    }

    private fun sortItems(items: List<LibraryItem>, order: LibrarySort) = when (order) {
        LibrarySort.RECENT -> items.sortedByDescending { it.addedAt }
        LibrarySort.NAME -> items.sortedBy { it.title.lowercase(Locale.ROOT) }
        LibrarySort.LARGEST -> items.sortedByDescending { it.sizeBytes }
    }

    private fun uniqueAudioOutput(source: File): File {
        val parent = source.parentFile ?: return File("${source.path}.m4a")
        val base = source.nameWithoutExtension.ifBlank { "Extracted audio" }
        return uniqueOutputFile(parent, base, "m4a")
    }

    private fun uniqueOutputFile(parent: File, base: String, ext: String): File {
        val cleanBase = base.ifBlank { "nova-output" }
        var output = File(parent, "$cleanBase.$ext")
        var suffix = 2
        while (output.exists()) {
            output = File(parent, "$cleanBase ($suffix).$ext")
            suffix++
        }
        return output
    }

    private companion object {
        /** Below this, "resume" is indistinguishable from starting over. */
        const val RESUME_POSITION_MIN_MS = 5_000L

        const val MAX_SUBTITLE_BYTES = 5L * 1024L * 1024L
        const val MAX_SOURCE_COPY_BYTES = 2L * 1024L * 1024L * 1024L
    }
}
