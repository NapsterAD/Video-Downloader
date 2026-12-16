package com.nova.downloader.feature.downloads

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import com.nova.downloader.core.model.DownloadStatus
import com.nova.downloader.core.model.DownloadTask
import com.nova.downloader.core.model.PostProcessState

/**
 * Smoothed transfer speed per task, derived from successive DB emissions.
 * Shared by the Downloads list and the Download details screen.
 */
@Composable
internal fun rememberTaskSpeeds(tasks: List<DownloadTask>): Map<String, Float> {
    val speeds = remember { mutableStateMapOf<String, Float>() }
    val samples = remember { mutableMapOf<String, Pair<Long, Long>>() }
    LaunchedEffect(tasks) {
        val now = System.currentTimeMillis()
        tasks.forEach { task ->
            if (task.status == DownloadStatus.DOWNLOADING &&
                task.postProcessState != PostProcessState.SOURCE_READY
            ) {
                val previous = samples[task.id]
                if (previous != null && now > previous.second) {
                    val instant = (task.downloadedBytes - previous.first).toFloat() /
                        ((now - previous.second) / 1000f)
                    val smoothed = speeds[task.id]?.let { it * 0.6f + instant * 0.4f } ?: instant
                    speeds[task.id] = smoothed.coerceAtLeast(0f)
                }
                samples[task.id] = task.downloadedBytes to now
            } else {
                speeds.remove(task.id)
                samples.remove(task.id)
            }
        }
    }
    return speeds
}
