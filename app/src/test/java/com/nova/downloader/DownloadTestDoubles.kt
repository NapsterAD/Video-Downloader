package com.nova.downloader

import com.nova.downloader.core.common.DownloadFileManager
import com.nova.downloader.core.common.RenamedFile
import com.nova.downloader.core.model.DownloadStatus
import com.nova.downloader.core.model.DownloadTask
import com.nova.downloader.core.model.MediaRequestData
import com.nova.downloader.core.model.OutputProfile
import com.nova.downloader.core.vault.VaultAdmin
import com.nova.downloader.core.vault.VaultAuthMode
import com.nova.downloader.core.vault.VaultBackupExportResult
import com.nova.downloader.core.vault.VaultBackupRestoreResult
import com.nova.downloader.core.vault.VaultGalleryImportResult
import com.nova.downloader.core.vault.VaultL1AttachResult
import com.nova.downloader.core.vault.VaultMigrationResult
import com.nova.downloader.core.vault.VaultPinChangeResult
import com.nova.downloader.core.vault.VaultPinLockoutStatus
import com.nova.downloader.core.vault.VaultRecoveryResult
import com.nova.downloader.core.vault.VaultRepository
import com.nova.downloader.core.vault.VaultResult
import com.nova.downloader.core.vault.VaultSetupResult
import com.nova.downloader.core.vault.VaultState
import com.nova.downloader.core.vault.VaultStatus
import com.nova.downloader.core.vault.VaultUnlockResult
import com.nova.downloader.engine.downloader.DownloadController
import com.nova.downloader.engine.downloader.DownloadRepository
import com.nova.downloader.engine.downloader.RefreshOutcome
import com.nova.downloader.engine.extraction.CandidateProber
import com.nova.downloader.engine.extraction.ExtractorRegistry
import com.nova.downloader.engine.extraction.LinkGrabResolver
import com.nova.downloader.engine.muxer.AvMuxer
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import java.io.File

class FakeDownloadRepository : DownloadRepository {

    private val state = MutableStateFlow<List<DownloadTask>>(emptyList())
    fun seed(vararg tasks: DownloadTask) { state.value = tasks.toList() }
    fun snapshot(): List<DownloadTask> = state.value

    override fun observeAll(): Flow<List<DownloadTask>> = state

    override fun observeCompleted(): Flow<List<DownloadTask>> =
        state.map { tasks -> tasks.filter { it.status == DownloadStatus.COMPLETED } }

    /** Mirrors the Room query: vaulted rows only, newest first. */
    override fun observeVaulted(): Flow<List<DownloadTask>> =
        state.map { tasks -> tasks.filter { it.vaulted }.sortedByDescending { it.updatedAt } }

    override suspend fun get(id: String): DownloadTask? = state.value.firstOrNull { it.id == id }

    override suspend fun pending(): List<DownloadTask> = state.value.filter {
        it.status in setOf(
            DownloadStatus.QUEUED, DownloadStatus.CONNECTING,
            DownloadStatus.DOWNLOADING, DownloadStatus.RETRY_WAIT
        )
    }

    override suspend fun finished(): List<DownloadTask> = state.value.filter { it.isFinished }

    override suspend fun upsert(task: DownloadTask) = state.update { current ->
        current.filterNot { it.id == task.id } + task
    }

    override suspend fun updateProgress(id: String, bytes: Long) = state.update { current ->
        current.map { if (it.id == id) it.copy(downloadedBytes = bytes) else it }
    }

    override suspend fun delete(id: String) = state.update { current -> current.filterNot { it.id == id } }
}

class FakeDownloadFileManager : DownloadFileManager {
    val deleted = mutableListOf<String>()
    val renamed = mutableListOf<Pair<String, String>>()
    override fun delete(path: String): Boolean {
        deleted += path
        return true
    }
    override fun exists(path: String): Boolean = false
    override fun rename(path: String, requestedName: String): RenamedFile? {
        renamed += path to requestedName
        val dir = path.substringBeforeLast('/', "")
        return RenamedFile(requestedName, if (dir.isBlank()) requestedName else "$dir/$requestedName")
    }
}

/**
 * Scripted link-grab seam for view-model tests: [outcome] is returned from
 * every [LinkGrabResolver.resolve] call and the raw input is recorded. The
 * superclass dependencies are inert — resolve is fully overridden, nothing
 * ever touches the network.
 */
class ScriptedLinkGrabResolver(
    var outcome: LinkGrabResolver.Outcome = LinkGrabResolver.Outcome.Browser,
    /** Simulates an offline extractor that never returns. */
    private val hang: Boolean = false
) : LinkGrabResolver(ExtractorRegistry(emptyList()), CandidateProber(okhttp3.OkHttpClient())) {
    val resolved = mutableListOf<String>()
    override suspend fun resolve(raw: String): LinkGrabResolver.Outcome {
        resolved += raw
        if (hang) kotlinx.coroutines.awaitCancellation()
        return outcome
    }
}

/** Muxer double: merge/remux "succeed" by concatenating; extraction fails. */
class FakeAvMuxer(
    /** When set, [merge] fails with this error and writes no output. */
    private val mergeError: String? = null,
    /** Value returned by [remuxToMp4]; true copies the input to the output. */
    private val remuxResult: Boolean = true
) : AvMuxer {
    val mergedInputs = mutableListOf<Pair<String, String>>()
    override fun merge(videoPath: String, audioPath: String, outputPath: String): String? {
        mergedInputs += videoPath to audioPath
        if (mergeError != null) return mergeError
        val video = runCatching { File(videoPath).readBytes() }.getOrDefault(ByteArray(0))
        val audio = runCatching { File(audioPath).readBytes() }.getOrDefault(ByteArray(0))
        File(outputPath).writeBytes(video + audio)
        return null
    }
    override fun remuxToMp4(inputPath: String, outputPath: String): Boolean {
        if (!remuxResult) return false
        runCatching { File(inputPath).copyTo(File(outputPath), overwrite = true) }
        return true
    }
    override fun extractAudio(inputPath: String, outputPath: String): Boolean = false
}

class FakeDownloadController : DownloadController {
    var started = false
    val enqueued = mutableListOf<Triple<String, String, String>>()
    val formats = mutableListOf<String>()
    val qualities = mutableListOf<String>()
    val mimeTypes = mutableListOf<String>()
    val pageUrls = mutableListOf<String?>()
    val audioUrls = mutableListOf<String?>()
    val totals = mutableListOf<Long>()
    val outputProfiles = mutableListOf<OutputProfile>()
    val artists = mutableListOf<String>()
    val thumbUrls = mutableListOf<String?>()
    val audioBitrates = mutableListOf<Int?>()
    val burnSubtitleUrls = mutableListOf<String?>()
    val paused = mutableListOf<String>()
    val resumed = mutableListOf<String>()
    val retried = mutableListOf<String>()
    val canceled = mutableListOf<String>()
    val refreshed = mutableListOf<String>()

    /** Scripted result of [refreshLink]; the URL swap is not simulated. */
    var refreshOutcome: RefreshOutcome = RefreshOutcome.Resumed

    override fun start() { started = true }

    override suspend fun enqueue(
        title: String, sourceUrl: String, format: String, quality: String,
        totalBytes: Long, fileName: String, mimeType: String, pageUrl: String?,
        audioUrl: String?, requestData: MediaRequestData?, outputProfile: OutputProfile,
        artist: String, thumbUrl: String?, audioBitrateKbps: Int?, burnSubtitleUrl: String?,
        album: String, releaseYear: String, trackNumber: Int?
    ): DownloadTask {
        enqueued += Triple(title, sourceUrl, quality)
        formats += format
        qualities += quality
        mimeTypes += mimeType
        pageUrls += pageUrl
        audioUrls += audioUrl
        totals += totalBytes
        outputProfiles += outputProfile
        artists += artist
        thumbUrls += thumbUrl
        audioBitrates += audioBitrateKbps
        burnSubtitleUrls += burnSubtitleUrl
        return DownloadTask(
            id = "new",
            title = title,
            sourceUrl = sourceUrl,
            format = format,
            quality = quality,
            totalBytes = totalBytes,
            downloadedBytes = 0L,
            status = DownloadStatus.QUEUED,
            requestData = requestData,
            outputProfile = outputProfile,
            artist = artist,
            thumbUrl = thumbUrl,
            audioBitrateKbps = audioBitrateKbps,
            burnSubtitleUrl = burnSubtitleUrl,
            album = album,
            releaseYear = releaseYear,
            trackNumber = trackNumber
        )
    }

    override fun pause(id: String) { paused += id }
    override fun resume(id: String) { resumed += id }
    override fun retry(id: String) { retried += id }
    override suspend fun refreshLink(id: String): RefreshOutcome {
        refreshed += id
        return refreshOutcome
    }

    /** Duplicate the queue already holds, or null for a fresh URL. */
    var duplicate: DownloadTask? = null
    val enqueuedDuplicates = mutableListOf<String>()

    override suspend fun findDuplicate(
        sourceUrl: String,
        outputProfile: OutputProfile
    ): DownloadTask? = duplicate?.takeIf {
        it.sourceUrl == sourceUrl && it.outputProfile == outputProfile
    }

    override suspend fun enqueueDuplicate(
        title: String, sourceUrl: String, format: String, quality: String,
        totalBytes: Long, fileName: String, mimeType: String, pageUrl: String?,
        audioUrl: String?, requestData: MediaRequestData?, outputProfile: OutputProfile,
        artist: String, thumbUrl: String?, audioBitrateKbps: Int?, burnSubtitleUrl: String?,
        album: String, releaseYear: String, trackNumber: Int?
    ): DownloadTask {
        enqueuedDuplicates += sourceUrl
        return enqueue(
            title, sourceUrl, format, quality, totalBytes, fileName, mimeType,
            pageUrl, audioUrl, requestData, outputProfile, artist, thumbUrl,
            audioBitrateKbps, burnSubtitleUrl, album, releaseYear, trackNumber
        )
    }
    override fun cancel(id: String) { canceled += id }
    override fun remove(id: String) { canceled += id }
    override fun clearFinished() = Unit
}

/**
 * Vault double: records every call and writes through to the fake download
 * repository, mirroring how the production engine updates Room rows —
 * the ViewModel then re-observes the repository flows.
 */
class FakeVaultRepository(
    private val repo: FakeDownloadRepository? = null
) : VaultRepository {
    val movedIds = mutableListOf<String>()
    val restoredIds = mutableListOf<String>()
    val deletedIds = mutableListOf<String>()

    /** Result returned by [moveToVault]; defaults to success. */
    var moveResult: VaultResult = VaultResult.Success

    /** Result returned by [restore]; defaults to success. */
    var restoreResult: VaultResult = VaultResult.Success

    override suspend fun reconcile() = Unit

    override suspend fun moveToVault(task: DownloadTask): VaultResult {
        movedIds += task.id
        // Production semantics: only a successful move touches the row.
        if (moveResult == VaultResult.Success) {
            repo?.upsert(
                task.copy(
                    vaulted = true,
                    destinationPath = "/vault/${task.fileName.ifBlank { task.id }}"
                )
            )
        }
        return moveResult
    }

    override suspend fun restore(taskId: String): VaultResult {
        restoredIds += taskId
        // Production semantics: a failed restore leaves the row vaulted.
        if (restoreResult == VaultResult.Success) {
            repo?.get(taskId)?.let { task ->
                repo.upsert(
                    task.copy(
                        vaulted = false,
                        destinationPath = "/downloads/${task.fileName.ifBlank { task.id }}"
                    )
                )
            }
        }
        return restoreResult
    }

    override suspend fun deleteVaulted(taskId: String) {
        deletedIds += taskId
        repo?.delete(taskId)
    }
}

/**
 * Admin double for the Vault screen state machine. Status and unlock state are
 * scripted; tests drive the real `VaultSession` alongside it.
 */
class FakeVaultAdmin(
    var state: VaultState = VaultState.READY,
    var legacyPlainCount: Int = 0,
    var authMode: VaultAuthMode = VaultAuthMode.NONE,
    var hasL1SystemLock: Boolean = false
) : VaultAdmin {

    var unlocked = true
    var resetCalls = 0
    var verifyCalls = 0
    var regenerateCalls = 0
    var setupPinCalls = 0
    var unlockPinCalls = 0
    var unlockL1Calls = 0
    var attachL1Calls = 0
    var exportBackupCalls = 0
    var restoreBackupCalls = 0
    var importGalleryCalls = 0
    var changePinCalls = 0
    var resetPinWithRecoveryCalls = 0
    var verifyResult: VaultRecoveryResult = VaultRecoveryResult.Verified
    var regenerateResult: VaultRecoveryResult = VaultRecoveryResult.Replaced("NEW-RECOVERY-CODE")
    var lockoutStatus: VaultPinLockoutStatus = VaultPinLockoutStatus()
    var pinSetupResult: VaultSetupResult = VaultSetupResult.Created("TEST-RECOVERY-CODE")
    var pinUnlockResult: VaultUnlockResult = VaultUnlockResult.Unlocked()
    var unlockL1Result: VaultUnlockResult = VaultUnlockResult.Unlocked(repairedKeystore = true)
    var attachL1Result: VaultL1AttachResult = VaultL1AttachResult.Attached
    var exportBackupResult: VaultBackupExportResult = VaultBackupExportResult.Exported(0, 0L)
    var restoreBackupResult: VaultBackupRestoreResult = VaultBackupRestoreResult.Restored(0)
    var importGalleryResult: VaultGalleryImportResult = VaultGalleryImportResult(imported = 0, failed = 0)
    var decryptedPreviewBytes: ByteArray? = null
    var resetPinResult: VaultUnlockResult = VaultUnlockResult.Unlocked(repairedKeystore = true)
    var changePinResult: VaultPinChangeResult = VaultPinChangeResult.Changed
    var upgradePinResult: VaultSetupResult = VaultSetupResult.Created("UPGRADED-RECOVERY-CODE")

    override suspend fun status(): VaultStatus =
        VaultStatus(state, legacyPlainCount, authMode, hasL1SystemLock)

    override suspend fun pinLockoutStatus(): VaultPinLockoutStatus = lockoutStatus

    override suspend fun setUpVault(): VaultSetupResult =
        VaultSetupResult.Created("TEST-RECOVERY-CODE")

    override suspend fun setUpVaultWithPin(pin: CharArray): VaultSetupResult {
        setupPinCalls += 1
        if (pinSetupResult is VaultSetupResult.Created) {
            state = VaultState.READY
            authMode = VaultAuthMode.PIN_V2
            unlocked = true
        }
        return pinSetupResult
    }

    override suspend fun unlockWithKeystore(): VaultUnlockResult = VaultUnlockResult.Unlocked()

    override suspend fun unlockWithPin(pin: CharArray): VaultUnlockResult {
        unlockPinCalls += 1
        return pinUnlockResult
    }

    override suspend fun unlockWithRecoveryCode(code: CharArray): VaultUnlockResult =
        VaultUnlockResult.Unlocked(repairedKeystore = true)

    override suspend fun unlockWithRecoveryAndResetPin(
        code: CharArray,
        newPin: CharArray
    ): VaultUnlockResult {
        resetPinWithRecoveryCalls += 1
        return resetPinResult
    }

    override suspend fun changePin(
        currentPin: CharArray,
        newPin: CharArray
    ): VaultPinChangeResult {
        changePinCalls += 1
        return changePinResult
    }

    override suspend fun upgradeCredentialVaultToPin(newPin: CharArray): VaultSetupResult =
        upgradePinResult

    override suspend fun verifyRecoveryCode(code: CharArray): VaultRecoveryResult {
        verifyCalls += 1
        return verifyResult
    }

    override suspend fun regenerateRecoveryCode(): VaultRecoveryResult {
        regenerateCalls += 1
        return regenerateResult
    }

    override suspend fun regenerateRecoveryCodeWithPin(pin: CharArray): VaultRecoveryResult {
        regenerateCalls += 1
        return regenerateResult
    }

    override fun lock() {
        unlocked = false
    }

    override fun isUnlocked(): Boolean = unlocked

    override suspend fun migrateLegacyItems(
        onProgress: (done: Int, total: Int) -> Unit
    ): VaultMigrationResult = VaultMigrationResult(migrated = 0, failed = 0, remaining = 0)

    override suspend fun resetEncryptedVault(): Boolean {
        resetCalls += 1
        state = VaultState.UNINITIALIZED
        hasL1SystemLock = false
        return true
    }

    override suspend fun unlockWithL1AndResetPin(newPin: CharArray): VaultUnlockResult {
        unlockL1Calls += 1
        return unlockL1Result
    }

    override suspend fun attachL1WithPin(pin: CharArray): VaultL1AttachResult {
        attachL1Calls += 1
        if (attachL1Result == VaultL1AttachResult.Attached) {
            hasL1SystemLock = true
        }
        return attachL1Result
    }

    override suspend fun exportEncryptedBackup(
        output: java.io.OutputStream,
        pin: CharArray
    ): VaultBackupExportResult {
        exportBackupCalls += 1
        return exportBackupResult
    }

    override suspend fun restoreEncryptedBackup(
        input: java.io.InputStream,
        recoveryCode: CharArray,
        newPin: CharArray
    ): VaultBackupRestoreResult {
        restoreBackupCalls += 1
        if (restoreBackupResult is VaultBackupRestoreResult.Restored) {
            state = VaultState.READY
            authMode = VaultAuthMode.PIN_V2
            unlocked = true
        }
        return restoreBackupResult
    }

    override suspend fun importGalleryMedia(
        uris: List<android.net.Uri>,
        onProgress: (com.nova.downloader.core.vault.VaultGalleryImportProgress) -> Unit,
        isCanceled: () -> Boolean
    ): VaultGalleryImportResult {
        importGalleryCalls += 1
        return importGalleryResult
    }

    override suspend fun loadThumbnailBitmap(
        taskId: String,
        maxDimensionPx: Int
    ): android.graphics.Bitmap? = null

    override suspend fun readDecryptedBytes(taskId: String, maxBytes: Int): ByteArray? =
        decryptedPreviewBytes
}
