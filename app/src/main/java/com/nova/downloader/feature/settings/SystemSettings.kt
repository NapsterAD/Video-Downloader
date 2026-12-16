package com.nova.downloader.feature.settings

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.PowerManager
import android.provider.DocumentsContract
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import java.io.File

/** System-settings shortcuts used by Settings and Background setup. */
internal fun openBatterySettings(context: Context) {
    val intent = runCatching {
        Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }.getOrNull() ?: Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
        data = Uri.parse("package:${context.packageName}")
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching { context.startActivity(intent) }
}

internal fun notificationsEnabled(context: Context): Boolean =
    NotificationManagerCompat.from(context).areNotificationsEnabled()

/** True when Android is not throttling NOVA's background execution/Doze window. */
internal fun isBatteryOptimizationIgnored(context: Context): Boolean = runCatching {
    val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
    pm?.isIgnoringBatteryOptimizations(context.packageName) == true
}.getOrDefault(false)

/** Android 8-9 require runtime storage write access for Movies/Nova; API 29+ uses MediaStore. */
internal fun needsLegacyStoragePermission(): Boolean =
    Build.VERSION.SDK_INT < Build.VERSION_CODES.Q

internal fun hasDownloadStorageAccess(context: Context): Boolean {
    if (!needsLegacyStoragePermission()) return true
    return ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.WRITE_EXTERNAL_STORAGE
    ) == PackageManager.PERMISSION_GRANTED
}

internal fun requestableEssentialPermissions(context: Context): List<String> = buildList {
    postNotificationsPermission?.let { notif ->
        if (!notificationsEnabled(context)) add(notif)
    }
    if (needsLegacyStoragePermission() && !hasDownloadStorageAccess(context)) {
        add(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        add(Manifest.permission.READ_EXTERNAL_STORAGE)
    }
}

/**
 * Special app access, not a runtime permission: API 30+ only, granted from
 * Settings. NOVA's default MediaStore publish path does not need it; it is an
 * advanced capability for managing files outside `Movies/Nova`.
 */
internal fun hasAllFilesAccess(): Boolean = runCatching {
    Build.VERSION.SDK_INT < Build.VERSION_CODES.R ||
        Environment.isExternalStorageManager()
}.getOrDefault(false)

internal fun openAllFilesAccessSettings(context: Context) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
    val appIntent = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION).apply {
        data = Uri.parse("package:${context.packageName}")
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    if (runCatching { context.startActivity(appIntent) }.isFailure) {
        runCatching {
            context.startActivity(
                Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }
}

internal fun openAppNotificationSettings(context: Context) {
    val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
        putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching { context.startActivity(intent) }
}

internal fun openAppDetails(context: Context) {
    val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
        data = Uri.parse("package:${context.packageName}")
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching { context.startActivity(intent) }
}

/**
 * Opens the system Files app at the public Nova download folder. Returns
 * false when no activity can handle the directory URI, so Settings can show
 * the path instead of failing silently.
 */
internal fun openNovaFolder(context: Context): Boolean {
    // Best effort: the folder normally exists after the first download, but
    // creating it here makes the row useful before that.
    @Suppress("DEPRECATION")
    runCatching {
        File(
            android.os.Environment.getExternalStoragePublicDirectory(
                android.os.Environment.DIRECTORY_MOVIES
            ),
            "Nova"
        ).mkdirs()
    }
    val folder = DocumentsContract.buildDocumentUri(
        EXTERNAL_STORAGE_AUTHORITY,
        "primary:Movies/Nova"
    )
    // Do not grant this URI: the external-storage provider owns it and NOVA
    // has no broad storage permission on Android 13+. Adding the grant flag
    // makes startActivity throw SecurityException and the row falls back to a
    // toast even though Files can open the folder with its own access.
    //
    // CLEAR_TOP is deliberate: DocumentsUI's FilesActivity ignores the folder
    // URI in onNewIntent, so a warm Files task would otherwise reopen wherever
    // the user last browsed. Recreating the activity makes it honor the URI.
    val intent = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(folder, DocumentsContract.Document.MIME_TYPE_DIR)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
    }
    // Prefer the system Files app directly. Routing through the chooser drops
    // CLEAR_TOP on some builds, which brings back the stale-location bug.
    val direct = Intent(intent).setPackage(DOCUMENTS_UI_PACKAGE)
    return runCatching {
        if (direct.resolveActivity(context.packageManager) != null) {
            context.startActivity(direct)
        } else {
            context.startActivity(intent)
        }
    }.isSuccess
}

private const val EXTERNAL_STORAGE_AUTHORITY = "com.android.externalstorage.documents"
private const val DOCUMENTS_UI_PACKAGE = "com.android.documentsui"

internal val postNotificationsPermission: String?
    get() = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        android.Manifest.permission.POST_NOTIFICATIONS
    } else {
        null
    }
