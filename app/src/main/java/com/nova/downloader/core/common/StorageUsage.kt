package com.nova.downloader.core.common

import android.os.Environment
import android.os.StatFs
import com.nova.downloader.core.model.DownloadStatus
import com.nova.downloader.core.model.DownloadTask
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Shared-volume storage snapshot behind the Settings storage card and the
 * Downloads stat strip. [nova] is NOVA's own published bytes, clamped to the
 * used space so the legend can never claim more than the volume holds.
 */
data class DeviceStorageInfo(
    val total: Long,
    val free: Long,
    val used: Long,
    val nova: Long,
    val system: Long
)

@Suppress("DEPRECATION")
fun deviceStorageInfo(storedBytes: Long): DeviceStorageInfo = runCatching {
    // Downloads land on the shared volume, so report that volume rather than
    // the app's private filesDir.
    val stat = StatFs(Environment.getExternalStorageDirectory().absolutePath)
    storageInfo(
        total = stat.totalBytes,
        free = stat.availableBytes,
        storedBytes = storedBytes
    )
}.getOrDefault(DeviceStorageInfo(0L, 0L, 0L, 0L, 0L))

/**
 * Pure arithmetic behind [deviceStorageInfo], kept separate so tests can pin
 * the clamping rules without a mounted volume: NOVA can never be credited with
 * more bytes than the volume reports used, and no figure may go negative.
 */
fun storageInfo(total: Long, free: Long, storedBytes: Long): DeviceStorageInfo {
    val safeTotal = total.coerceAtLeast(0L)
    val safeFree = free.coerceIn(0L, safeTotal)
    val used = (safeTotal - safeFree).coerceAtLeast(0L)
    val nova = storedBytes.coerceAtLeast(0L).coerceAtMost(used)
    return DeviceStorageInfo(
        total = safeTotal,
        free = safeFree,
        used = used,
        nova = nova,
        system = (used - nova).coerceAtLeast(0L)
    )
}

/**
 * Published local bytes owned by NOVA, including Vault rows. Real file lengths
 * are preferred; a content URI or a missing file falls back to the recorded
 * total so the figure never collapses to zero after a move.
 */
suspend fun storedBytesOf(tasks: List<DownloadTask>): Long = withContext(Dispatchers.IO) {
    tasks.filter { it.status == DownloadStatus.COMPLETED }.sumOf { task ->
        if (task.destinationPath.startsWith("content://")) {
            task.totalBytes.coerceAtLeast(0L)
        } else {
            val file = task.destinationPath.takeIf { it.isNotBlank() }?.let(::File)
            file?.takeIf { it.isFile }?.length()?.takeIf { it > 0L }
                ?: task.totalBytes.coerceAtLeast(0L)
        }
    }
}
