package com.nova.downloader.feature.downloads

import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.nova.downloader.R
import com.nova.downloader.core.model.FailureKind

/** Localized category label for a failed task. */
@Composable
fun failureKindLabel(kind: FailureKind): String = stringResource(
    when (kind) {
        FailureKind.NETWORK -> R.string.failure_kind_network
        FailureKind.HTTP -> R.string.failure_kind_http
        FailureKind.MANIFEST -> R.string.failure_kind_manifest
        FailureKind.MERGE -> R.string.failure_kind_merge
        FailureKind.JUNK -> R.string.failure_kind_junk
        FailureKind.STORAGE -> R.string.failure_kind_storage
        FailureKind.UNKNOWN -> R.string.failure_kind_unknown
    }
)

/** Opens the system storage screen so the user can free space, with a safe
 *  fallback to the top-level Settings app on devices without that activity. */
fun openStorageSettings(context: Context) {
    val internal = Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(internal) }.onFailure {
        runCatching {
            context.startActivity(
                Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }
}
