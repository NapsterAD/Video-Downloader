@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.nova.downloader.feature.settings

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.core.content.ContextCompat
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.BatteryStd
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nova.downloader.BuildConfig
import com.nova.downloader.R
import com.nova.downloader.core.common.UrlValidator
import com.nova.downloader.core.common.DeviceStorageInfo
import com.nova.downloader.core.common.deviceStorageInfo
import com.nova.downloader.core.designsystem.components.NovaAlertDialog
import com.nova.downloader.core.designsystem.components.NovaBadge
import com.nova.downloader.core.designsystem.components.novaDialogButtonColors
import com.nova.downloader.core.common.NovaFormatters
import com.nova.downloader.engine.extraction.CobaltExtractor
import com.nova.downloader.core.datastore.ExtractorHealthCheck
import com.nova.downloader.core.datastore.NovaSettings
import com.nova.downloader.core.datastore.SettingsDataStore
import com.nova.downloader.core.designsystem.LocalNovaDarkTheme
import com.nova.downloader.core.designsystem.NovaBoneCanvas
import com.nova.downloader.core.designsystem.NovaCardPedestal
import com.nova.downloader.core.designsystem.NovaLightAccentText
import com.nova.downloader.core.designsystem.NovaAmber
import com.nova.downloader.core.designsystem.NovaAmoledCanvas
import com.nova.downloader.core.designsystem.NovaAmoledSurface
import com.nova.downloader.core.designsystem.NovaLightText
import com.nova.downloader.core.designsystem.NovaMediaInk
import com.nova.downloader.core.designsystem.NovaNightInk
import com.nova.downloader.core.designsystem.NovaNightInkSecondary
import com.nova.downloader.core.designsystem.NovaObsidian
import com.nova.downloader.core.designsystem.NovaPapaya
import com.nova.downloader.core.designsystem.NovaSerifDisplay
import com.nova.downloader.core.designsystem.NovaSpacing
import com.nova.downloader.core.designsystem.NovaTextSecondary
import com.nova.downloader.core.designsystem.NovaWarmCanvasDark
import com.nova.downloader.core.designsystem.NovaWarmCardDark
import com.nova.downloader.core.designsystem.components.NovaEditorialHeader
import com.nova.downloader.core.designsystem.components.NovaEmptyArt
import com.nova.downloader.core.designsystem.components.NovaEmptyArtKind
import com.nova.downloader.core.designsystem.components.NovaGhostCard
import com.nova.downloader.core.designsystem.components.NovaMicroCaptionText
import com.nova.downloader.core.designsystem.components.novaPrimaryInk
import com.nova.downloader.core.designsystem.components.novaStatusInk
import com.nova.downloader.core.designsystem.components.novaSwitchColors
import com.nova.downloader.core.designsystem.novaAccentText
import com.nova.downloader.core.designsystem.novaBoneCanvas
import com.nova.downloader.core.designsystem.novaClayWell
import com.nova.downloader.core.designsystem.novaGhostBorderColor
import com.nova.downloader.core.designsystem.novaPapaya
import com.nova.downloader.core.designsystem.novaPapayaFill
import com.nova.downloader.core.designsystem.novaPapayaInk
import com.nova.downloader.core.designsystem.novaTextSecondary
import kotlin.math.roundToInt

/**
 * Settings hub: the controls people change frequently stay on the surface,
 * while lower-frequency groups open focused drill-down screens. Engine
 * kill-switches and parallel-transfer internals remain persisted but are not
 * presented as consumer settings.
 */

private val SettingsRowIconSize = 38.dp
private val SettingsRowTextStart = NovaSpacing.modulePadding + SettingsRowIconSize + NovaSpacing.md
private val SettingsClayWellShape = RoundedCornerShape(12.dp)
private val SettingsPreviewShape = RoundedCornerShape(16.dp)

private data class SettingsCategory(
    val title: String,
    val summary: String,
    val icon: ImageVector,
    val keywords: String,
    val onClick: () -> Unit
)

@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onOpenAppearance: () -> Unit = {},
    onOpenDownloads: () -> Unit = {},
    onOpenPermissions: () -> Unit = {},
    onOpenStoragePrivacy: () -> Unit = {},
    modifier: Modifier = Modifier,
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val storageUsedBytes by viewModel.storageUsedBytes.collectAsStateWithLifecycle()
    val storage = rememberDeviceStorage(storageUsedBytes)
    var query by rememberSaveable { mutableStateOf("") }

    val categories = settingsCategories(
        settings = settings,
        freeBytes = storage.free,
        onOpenAppearance = onOpenAppearance,
        onOpenDownloads = onOpenDownloads,
        onOpenPermissions = onOpenPermissions,
        onOpenStoragePrivacy = onOpenStoragePrivacy
    )
    val filtered = if (query.isBlank()) {
        categories
    } else {
        categories.filter { category ->
            "${category.title} ${category.summary} ${category.keywords}"
                .contains(query.trim(), ignoreCase = true)
        }
    }

    SettingsPage(
        title = stringResource(R.string.settings_title),
        onBack = onBack,
        modifier = modifier,
        showBack = false
    ) {
        // Search leads the page: the storage summary is informational, while
        // search is the fastest way to reach any setting.
        SettingsSearchField(
            query = query,
            onQueryChange = { query = it }
        )
        Spacer(Modifier.height(NovaSpacing.md))
        // While searching, results lead: the storage summary would otherwise
        // push every match below the fold.
        if (query.isBlank()) {
            StorageSummaryCard(storedBytes = storageUsedBytes)
            Spacer(Modifier.height(NovaSpacing.sectionGap))
        } else {
            Spacer(Modifier.height(NovaSpacing.sm))
        }

        if (query.isBlank()) {
            SettingsSection(stringResource(R.string.settings_all_settings)) {
                CategoryRows(filtered)
            }
        } else if (filtered.isEmpty()) {
            SettingsSection(stringResource(R.string.settings_search_results)) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(NovaSpacing.modulePadding),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    NovaEmptyArt(
                        kind = NovaEmptyArtKind.Search,
                        width = 88.dp,
                        height = 68.dp
                    )
                    Spacer(Modifier.height(NovaSpacing.sm))
                    Text(
                        text = stringResource(R.string.settings_search_no_results, query.trim()),
                        style = MaterialTheme.typography.bodyMedium,
                        color = novaTextSecondary(),
                        textAlign = TextAlign.Center
                    )
                }
            }
        } else {
            SettingsSection(stringResource(R.string.settings_search_results)) {
                CategoryRows(filtered)
            }
        }
    }
}

@Composable
fun AppearanceSettingsScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    SettingsPage(
        title = stringResource(R.string.settings_appearance),
        onBack = onBack,
        modifier = modifier
    ) {
        SettingsSection(stringResource(R.string.settings_appearance_section)) {
            ThemePicker(
                themeMode = settings.themeMode,
                onSelect = viewModel::setThemeMode
            )
            HorizontalDivider(
                modifier = Modifier.padding(horizontal = NovaSpacing.modulePadding),
                color = novaGhostBorderColor()
            )
            TextSizePicker(
                scale = settings.fontScale,
                onSelect = viewModel::setFontScale
            )
        }
    }
}

@Composable
fun DownloadsSettingsScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val ytDlpStatus by viewModel.ytDlpStatus.collectAsStateWithLifecycle()
    val extractionHealth by viewModel.extractionHealth.collectAsStateWithLifecycle()
    var showCobaltDialog by remember { mutableStateOf(false) }

    if (BuildConfig.FULL_EXTRACTION_ENABLED) {
        LaunchedEffect(Unit) { viewModel.refreshYtDlpVersion() }
    }

    if (showCobaltDialog) {
        CobaltConfigDialog(
            initialUrl = settings.cobaltEndpointUrl,
            initialApiKey = settings.cobaltApiKey,
            onDismiss = { showCobaltDialog = false },
            onClear = {
                viewModel.setCobaltConfig("", "", enabled = false)
                showCobaltDialog = false
            },
            onSave = { url, apiKey ->
                viewModel.setCobaltConfig(url, apiKey, enabled = true)
                showCobaltDialog = false
            }
        )
    }

    SettingsPage(
        title = stringResource(R.string.settings_downloads),
        onBack = onBack,
        modifier = modifier
    ) {
        DownloadLocationSection(
            customTreeUri = settings.customDownloadTreeUri,
            onCustomTreeSelected = viewModel::setCustomDownloadTreeUri
        )
        Spacer(Modifier.height(NovaSpacing.sectionGap))
        SettingsSection(stringResource(R.string.settings_transfers)) {
            SwitchRow(
                icon = Icons.Outlined.Wifi,
                title = stringResource(R.string.settings_wifi_only),
                subtitle = stringResource(R.string.settings_wifi_only_desc),
                checked = settings.wifiOnly,
                onCheckedChange = viewModel::setWifiOnly
            )
            RowDivider()
            SwitchRow(
                icon = Icons.Outlined.FileDownload,
                title = stringResource(R.string.settings_parallel_downloads),
                subtitle = stringResource(
                    R.string.settings_concurrency_value,
                    settings.concurrency
                ),
                checked = settings.concurrency > 1,
                onCheckedChange = { parallel ->
                    viewModel.setConcurrency(if (parallel) 2 else 1)
                }
            )
            RowDivider()
            SwitchRow(
                icon = Icons.Outlined.Wifi,
                title = stringResource(R.string.settings_local_network),
                subtitle = stringResource(R.string.settings_local_network_desc),
                checked = settings.allowLocalNetwork,
                onCheckedChange = viewModel::setAllowLocalNetwork
            )
        }
        Spacer(Modifier.height(NovaSpacing.sectionGap))
        SettingsSection(stringResource(R.string.settings_extraction)) {
            if (BuildConfig.FULL_EXTRACTION_ENABLED) {
                SwitchRow(
                    icon = Icons.Outlined.Language,
                    title = stringResource(R.string.settings_yt_dlp),
                    subtitle = stringResource(R.string.settings_yt_dlp_desc),
                    checked = settings.ytDlpEnabled,
                    onCheckedChange = viewModel::setYtDlpEnabled,
                    testTag = "settings-yt-dlp-toggle"
                )
                RowDivider()
                NavRow(
                    icon = Icons.Outlined.Refresh,
                    title = stringResource(R.string.settings_yt_dlp_update),
                    subtitle = when {
                        ytDlpStatus.updating -> stringResource(R.string.settings_yt_dlp_updating)
                        !ytDlpStatus.message.isNullOrBlank() -> ytDlpStatus.message.orEmpty()
                        !ytDlpStatus.version.isNullOrBlank() -> stringResource(
                            R.string.settings_yt_dlp_version,
                            ytDlpStatus.version.orEmpty()
                        )
                        else -> stringResource(R.string.settings_yt_dlp_update_desc)
                    },
                    onClick = { if (!ytDlpStatus.updating) viewModel.updateYtDlp() },
                    testTag = "settings-yt-dlp-update"
                )
                RowDivider()
            }
            SwitchRow(
                icon = Icons.Outlined.Public,
                title = stringResource(R.string.settings_cobalt_enable),
                subtitle = if (settings.cobaltEndpointUrl.isBlank()) {
                    stringResource(R.string.settings_cobalt_unconfigured_desc)
                } else {
                    stringResource(
                        R.string.settings_cobalt_configured_desc,
                        UrlValidator.displayUrl(settings.cobaltEndpointUrl)
                    )
                },
                checked = settings.cobaltEnabled && settings.cobaltEndpointUrl.isNotBlank(),
                onCheckedChange = { enabled ->
                    if (enabled && settings.cobaltEndpointUrl.isBlank()) {
                        showCobaltDialog = true
                    } else {
                        viewModel.setCobaltEnabled(enabled)
                    }
                },
                testTag = "settings-cobalt-toggle"
            )
            RowDivider()
            NavRow(
                icon = Icons.Outlined.Link,
                title = stringResource(R.string.settings_cobalt_endpoint),
                subtitle = settings.cobaltEndpointUrl.ifBlank {
                    stringResource(R.string.settings_cobalt_endpoint_unset)
                },
                onClick = { showCobaltDialog = true },
                testTag = "settings-cobalt-endpoint"
            )
            RowDivider()
            NavRow(
                icon = Icons.Outlined.Security,
                title = stringResource(R.string.settings_extraction_health),
                subtitle = when {
                    extractionHealth.checking -> stringResource(R.string.settings_extraction_health_checking)
                    !extractionHealth.summary.isNullOrBlank() -> extractionHealth.summary.orEmpty()
                    else -> stringResource(
                        R.string.settings_extraction_health_desc,
                        ExtractorHealthCheck.PINNED
                    )
                },
                onClick = { viewModel.checkExtractionHealth() },
                testTag = "settings-extraction-health",
                trailingBadge = when {
                    extractionHealth.checking -> stringResource(R.string.settings_health_checking)
                    extractionHealth.summary?.contains("available", ignoreCase = true) == true ->
                        stringResource(R.string.settings_health_update)
                    !extractionHealth.summary.isNullOrBlank() ->
                        stringResource(R.string.settings_health_ready)
                    else -> null
                }
            )
        }
    }
}

@Composable
private fun CobaltConfigDialog(
    initialUrl: String,
    initialApiKey: String,
    onDismiss: () -> Unit,
    onClear: () -> Unit,
    onSave: (String, String) -> Unit
) {
    var urlInput by rememberSaveable(initialUrl) { mutableStateOf(initialUrl) }
    var apiKeyInput by rememberSaveable(initialApiKey) { mutableStateOf(initialApiKey) }
    var invalidUrl by remember { mutableStateOf(false) }

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedContainerColor = novaClayWell(),
        unfocusedContainerColor = novaClayWell(),
        focusedTextColor = novaPrimaryInk(),
        unfocusedTextColor = novaPrimaryInk(),
        cursorColor = novaPapaya(),
        focusedBorderColor = novaPapaya(),
        unfocusedBorderColor = novaGhostBorderColor(),
        focusedPlaceholderColor = novaTextSecondary(),
        unfocusedPlaceholderColor = novaTextSecondary(),
        focusedLabelColor = novaPapaya(),
        unfocusedLabelColor = novaTextSecondary()
    )

    NovaAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_cobalt_dialog_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(NovaSpacing.sm)) {
                OutlinedTextField(
                    value = urlInput,
                    onValueChange = {
                        urlInput = it
                        invalidUrl = false
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("cobalt-endpoint-input"),
                    singleLine = true,
                    label = { Text(stringResource(R.string.settings_cobalt_url_label)) },
                    placeholder = { Text(stringResource(R.string.settings_cobalt_url_hint)) },
                    isError = invalidUrl,
                    colors = fieldColors
                )
                OutlinedTextField(
                    value = apiKeyInput,
                    onValueChange = { apiKeyInput = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("cobalt-apikey-input"),
                    singleLine = true,
                    label = { Text(stringResource(R.string.settings_cobalt_key_label)) },
                    colors = fieldColors
                )
                if (invalidUrl) {
                    Text(
                        text = stringResource(R.string.settings_cobalt_url_invalid),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
                Text(
                    text = stringResource(R.string.settings_cobalt_privacy_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = novaTextSecondary()
                )
            }
        },
        dismissButton = {
            if (initialUrl.isNotBlank()) {
                TextButton(
                    colors = novaDialogButtonColors(),
                    onClick = onClear
                ) { Text(stringResource(R.string.action_clear)) }
            } else {
                TextButton(
                    colors = novaDialogButtonColors(),
                    onClick = onDismiss
                ) { Text(stringResource(R.string.action_cancel)) }
            }
        },
        confirmButton = {
            TextButton(
                colors = novaDialogButtonColors(),
                modifier = Modifier.testTag("cobalt-save-btn"),
                onClick = {
                    val normalized = CobaltExtractor.normalizeEndpoint(urlInput)
                    if (normalized == null) {
                        invalidUrl = true
                    } else {
                        onSave(normalized, apiKeyInput)
                    }
                }
            ) { Text(stringResource(R.string.action_save)) }
        }
    )
}

@Composable
private fun DownloadLocationSection(
    customTreeUri: String = "",
    onCustomTreeSelected: (String?) -> Unit = {}
) {
    val context = LocalContext.current
    val storagePermission = Manifest.permission.WRITE_EXTERNAL_STORAGE
    var storageGranted by remember {
        mutableStateOf(
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q ||
                ContextCompat.checkSelfPermission(
                    context,
                    storagePermission
                ) == PackageManager.PERMISSION_GRANTED
        )
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        storageGranted = granted
        if (!granted) {
            Toast.makeText(
                context,
                R.string.settings_storage_permission_denied,
                Toast.LENGTH_SHORT
            ).show()
        }
    }
    val treePickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or
                Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            runCatching {
                context.contentResolver.takePersistableUriPermission(uri, flags)
            }
            onCustomTreeSelected(uri.toString())
        }
    }
    val customLabel = remember(customTreeUri) {
        if (customTreeUri.isBlank()) {
            null
        } else {
            runCatching {
                Uri.parse(customTreeUri).lastPathSegment
                    ?.substringAfter(':', "")
                    ?.ifBlank { null }
            }.getOrNull()
        }
    }

    SettingsSection(stringResource(R.string.settings_download_location)) {
        StorageLocationRow(
            subtitleOverride = customLabel?.let { it }
                ?: if (customTreeUri.isNotBlank()) {
                    stringResource(R.string.settings_storage_custom_active)
                } else {
                    null
                },
            onOpen = {
                if (!openNovaFolder(context)) {
                    Toast.makeText(
                        context,
                        R.string.settings_storage_open_failed,
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        )
        RowDivider()
        NavRow(
            icon = Icons.Outlined.FolderOpen,
            title = stringResource(R.string.settings_storage_choose),
            subtitle = customLabel ?: stringResource(R.string.settings_storage_choose_desc),
            onClick = {
                runCatching { treePickerLauncher.launch(null) }.onFailure {
                    Toast.makeText(
                        context,
                        R.string.settings_storage_picker_unavailable,
                        Toast.LENGTH_SHORT
                    ).show()
                }
            },
            testTag = "settings-choose-download-folder"
        )
        if (customTreeUri.isNotBlank()) {
            RowDivider()
            NavRow(
                icon = Icons.Outlined.Close,
                title = stringResource(R.string.settings_storage_reset),
                subtitle = stringResource(R.string.settings_storage_location_value),
                onClick = { onCustomTreeSelected(null) },
                testTag = "settings-reset-download-folder"
            )
        }
        Text(
            text = stringResource(R.string.settings_storage_gallery_note),
            style = MaterialTheme.typography.bodySmall,
            color = novaTextSecondary(),
            modifier = Modifier.padding(
                start = SettingsRowTextStart,
                end = NovaSpacing.modulePadding,
                bottom = NovaSpacing.sm
            )
        )
        if (!storageGranted) {
            RowDivider()
            StoragePermissionRow(
                onRequest = { permissionLauncher.launch(storagePermission) }
            )
        }
    }
}

@Composable
fun PermissionsSettingsScreen(
    onBack: () -> Unit,
    onOpenBackgroundSetup: () -> Unit,
    onOpenNotificationSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var notificationsGranted by remember { mutableStateOf(notificationsEnabled(context)) }
    var batteryIgnored by remember { mutableStateOf(isBatteryOptimizationIgnored(context)) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                notificationsGranted = notificationsEnabled(context)
                batteryIgnored = isBatteryOptimizationIgnored(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    SettingsPage(
        title = stringResource(R.string.settings_permissions),
        onBack = onBack,
        modifier = modifier
    ) {
        SettingsSection(stringResource(R.string.settings_permissions_section)) {
            NavRow(
                icon = Icons.Outlined.Notifications,
                title = stringResource(R.string.notification_style_title),
                subtitle = stringResource(
                    if (notificationsGranted) R.string.background_setup_notifications_granted
                    else R.string.notification_style_subtitle
                ),
                onClick = onOpenNotificationSettings
            )
            RowDivider()
            NavRow(
                icon = Icons.Outlined.BatteryStd,
                title = stringResource(R.string.settings_battery_title),
                subtitle = stringResource(
                    if (batteryIgnored) R.string.background_setup_battery_granted
                    else R.string.settings_battery_desc
                ),
                onClick = { openBatterySettings(context) }
            )
            RowDivider()
            NavRow(
                icon = Icons.AutoMirrored.Outlined.MenuBook,
                title = stringResource(R.string.settings_setup_guide),
                subtitle = stringResource(R.string.background_setup_subtitle),
                onClick = onOpenBackgroundSetup
            )
        }
    }
}

@Composable
fun StoragePrivacySettingsScreen(
    onBack: () -> Unit,
    onOpenVault: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val storageUsedBytes by viewModel.storageUsedBytes.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    var showLicensesDialog by remember { mutableStateOf(false) }

    if (showLicensesDialog) {
        NovaAlertDialog(
            onDismissRequest = { showLicensesDialog = false },
            title = { Text(stringResource(R.string.settings_open_source_licenses)) },
            text = {
                val baseNotices = stringResource(R.string.settings_open_source_licenses_body)
                val fullAddon = if (BuildConfig.FULL_EXTRACTION_ENABLED) {
                    stringResource(R.string.settings_open_source_licenses_full_addon)
                } else {
                    ""
                }
                Text(
                    text = baseNotices + fullAddon,
                    style = MaterialTheme.typography.bodySmall,
                    color = novaTextSecondary()
                )
            },
            confirmButton = {
                TextButton(
                    colors = novaDialogButtonColors(),
                    onClick = { showLicensesDialog = false }
                ) { Text(stringResource(R.string.browser_done)) }
            }
        )
    }

    SettingsPage(
        title = stringResource(R.string.settings_storage_privacy),
        onBack = onBack,
        modifier = modifier
    ) {
        StorageSummaryCard(storedBytes = storageUsedBytes)
        Spacer(Modifier.height(NovaSpacing.sectionGap))
        SettingsSection(stringResource(R.string.settings_storage_section)) {
            NavRow(
                icon = Icons.Outlined.Folder,
                title = stringResource(R.string.settings_folder),
                subtitle = stringResource(R.string.settings_folder_desc),
                onClick = { openAppDetails(context) }
            )
            RowDivider()
            NavRow(
                icon = Icons.Outlined.Lock,
                title = stringResource(R.string.vault_title),
                subtitle = stringResource(R.string.settings_vault_desc),
                onClick = onOpenVault
            )
            RowDivider()
            SwitchRow(
                icon = Icons.Outlined.Security,
                title = stringResource(R.string.settings_secure_dns),
                subtitle = stringResource(R.string.settings_secure_dns_desc),
                checked = settings.secureDnsEnabled,
                onCheckedChange = viewModel::setSecureDns
            )
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                RowDivider()
                AllFilesAccessRow()
            }
            RowDivider()
            NavRow(
                icon = Icons.AutoMirrored.Outlined.MenuBook,
                title = stringResource(R.string.settings_open_source_licenses),
                subtitle = stringResource(R.string.settings_open_source_licenses_desc),
                onClick = { showLicensesDialog = true }
            )
        }
    }
}

@Composable
private fun AllFilesAccessRow() {
    val context = LocalContext.current
    var granted by remember { mutableStateOf(hasAllFilesAccess()) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                granted = hasAllFilesAccess()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    Column(
        Modifier
            .fillMaxWidth()
            .clickable { openAllFilesAccessSettings(context) }
            .testTag("settings-all-files-access")
    ) {
        SettingsRow(
            icon = Icons.Outlined.Folder,
            title = stringResource(R.string.settings_all_files_title),
            subtitle = stringResource(
                if (granted) {
                    R.string.settings_all_files_on
                } else {
                    R.string.settings_all_files_off
                }
            )
        ) {
            Icon(
                imageVector = Icons.Outlined.ChevronRight,
                contentDescription = null,
                tint = novaTextSecondary(),
                modifier = Modifier.size(20.dp)
            )
        }
        Text(
            text = stringResource(R.string.settings_all_files_note),
            style = MaterialTheme.typography.bodySmall,
            color = novaTextSecondary(),
            modifier = Modifier.padding(
                start = SettingsRowTextStart,
                end = NovaSpacing.modulePadding,
                bottom = NovaSpacing.sm
            )
        )
    }
}

@Composable
private fun settingsCategories(
    settings: NovaSettings,
    freeBytes: Long,
    onOpenAppearance: () -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenPermissions: () -> Unit,
    onOpenStoragePrivacy: () -> Unit
): List<SettingsCategory> {
    val on = stringResource(R.string.settings_state_on)
    val off = stringResource(R.string.settings_state_off)
    val appearance = stringResource(
        R.string.settings_summary_pair,
        themeName(settings.themeMode),
        stringResource(
            R.string.settings_text_size_value,
            (settings.fontScale * 100).roundToInt()
        )
    )
    val downloads = if (settings.wifiOnly) {
        // Wi-Fi-only gates every transfer, so it outranks the parallelism
        // count in the one-line summary.
        stringResource(
            R.string.settings_summary_pair,
            stringResource(R.string.settings_wifi_only),
            on
        )
    } else {
        stringResource(
            R.string.settings_summary_pair,
            stringResource(R.string.settings_parallel_downloads),
            if (settings.concurrency > 1) on else off
        )
    }
    val permissions = stringResource(
        R.string.settings_summary_pair,
        "${stringResource(R.string.settings_notifications)} ${if (notificationsEnabled(LocalContext.current)) on else off}",
        stringResource(R.string.settings_setup_guide)
    )
    val storage = stringResource(
        R.string.settings_storage_free,
        NovaFormatters.bytes(freeBytes)
    )

    return listOf(
        SettingsCategory(
            title = stringResource(R.string.settings_appearance),
            summary = appearance,
            icon = Icons.Outlined.Palette,
            keywords = "theme light dark amoled text size font accessibility",
            onClick = onOpenAppearance
        ),
        SettingsCategory(
            title = stringResource(R.string.settings_downloads),
            summary = downloads,
            icon = Icons.Outlined.FileDownload,
            keywords = "parallel concurrency transfers downloads wifi wi-fi network location folder directory path yt-dlp ytdlp cobalt extractor",
            onClick = onOpenDownloads
        ),
        SettingsCategory(
            title = stringResource(R.string.settings_permissions),
            summary = permissions,
            icon = Icons.Outlined.Notifications,
            keywords = "notifications battery setup guide onboarding",
            onClick = onOpenPermissions
        ),
        SettingsCategory(
            title = stringResource(R.string.settings_storage_privacy),
            summary = storage,
            icon = Icons.Outlined.Storage,
            keywords = "storage app media vault private files free space",
            onClick = onOpenStoragePrivacy
        )
    )
}

@Composable
private fun CategoryRows(categories: List<SettingsCategory>) {
    categories.forEachIndexed { index, category ->
        if (index > 0) RowDivider()
        NavRow(
            icon = category.icon,
            title = category.title,
            subtitle = category.summary,
            onClick = category.onClick,
            testTag = "settings-category-${category.keywords.substringBefore(' ')}"
        )
    }
}

@Composable
private fun SettingsPage(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    showBack: Boolean = true,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(novaBoneCanvas())
            .verticalScroll(rememberScrollState())
    ) {
        if (showBack) {
            NovaEditorialHeader(
                eyebrow = null,
                title = title,
                onBack = onBack
            )
        } else {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = NovaSpacing.screenMargin)
                    .padding(top = NovaSpacing.md)
            ) {
                Text(
                    text = title,
                    style = NovaSerifDisplay,
                    color = novaPrimaryInk(),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.semantics { heading() }
                )
            }
        }
        Spacer(Modifier.height(NovaSpacing.sectionGap))
        Column(Modifier.padding(horizontal = NovaSpacing.screenMargin)) {
            content()
            Spacer(
                Modifier.height(
                    if (showBack) NovaSpacing.xl else NovaSpacing.bottomBarClearance
                )
            )
        }
    }
}

@Composable
private fun SettingsSearchField(query: String, onQueryChange: (String) -> Unit) {
    OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .testTag("settings-search"),
        singleLine = true,
        shape = CircleShape,
        placeholder = {
            Text(
                text = stringResource(R.string.settings_search_hint),
                color = novaTextSecondary()
            )
        },
        leadingIcon = {
            Icon(
                imageVector = Icons.Outlined.Search,
                contentDescription = null,
                tint = novaTextSecondary()
            )
        },
        trailingIcon = if (query.isNotEmpty()) {
            {
                IconButton(onClick = { onQueryChange("") }) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = stringResource(R.string.action_clear),
                        tint = novaTextSecondary()
                    )
                }
            }
        } else {
            null
        },
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = novaClayWell(),
            unfocusedContainerColor = novaClayWell(),
            disabledContainerColor = novaClayWell(),
            focusedTextColor = novaPrimaryInk(),
            unfocusedTextColor = novaPrimaryInk(),
            cursorColor = novaPapaya(),
            focusedBorderColor = novaPapaya(),
            unfocusedBorderColor = novaGhostBorderColor(),
            focusedLeadingIconColor = novaAccentText(),
            unfocusedLeadingIconColor = novaTextSecondary(),
            focusedPlaceholderColor = novaTextSecondary(),
            unfocusedPlaceholderColor = novaTextSecondary()
        )
    )
}

@Composable
private fun ThemePicker(themeMode: String, onSelect: (String) -> Unit) {
    val selectedTheme = ThemeOption.entries.firstOrNull { it.value == themeMode } ?: ThemeOption.Dark
    val useGrid = LocalDensity.current.fontScale > 1.25f
    val container = Modifier
        .fillMaxWidth()
        .selectableGroup()
        .padding(horizontal = NovaSpacing.modulePadding, vertical = NovaSpacing.sm)
    if (useGrid) {
        Column(container, verticalArrangement = Arrangement.spacedBy(NovaSpacing.sm)) {
            ThemeOption.entries.chunked(2).forEach { row ->
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(NovaSpacing.sm)
                ) {
                    row.forEach { option ->
                        ThemeOptionCell(
                            option = option,
                            selected = option == selectedTheme,
                            modifier = Modifier.weight(1f),
                            onSelect = onSelect
                        )
                    }
                    if (row.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
    } else {
        Row(container, horizontalArrangement = Arrangement.spacedBy(NovaSpacing.sm)) {
            ThemeOption.entries.forEach { option ->
                ThemeOptionCell(
                    option = option,
                    selected = option == selectedTheme,
                    modifier = Modifier.weight(1f),
                    onSelect = onSelect
                )
            }
        }
    }
}

@Composable
private fun ThemeOptionCell(
    option: ThemeOption,
    selected: Boolean,
    modifier: Modifier,
    onSelect: (String) -> Unit
) {
    Column(
        modifier = modifier
            .clip(SettingsPreviewShape)
            .selectable(
                selected = selected,
                role = Role.RadioButton,
                onClick = { onSelect(option.value) }
            ),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        ThemePreview(selected, option)
        Text(
            text = stringResource(option.label),
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) novaPrimaryInk() else novaTextSecondary(),
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = NovaSpacing.sm, bottom = NovaSpacing.sm)
        )
    }
}

private data class PreviewPalette(
    val background: Color,
    val primary: Color,
    val onSurface: Color,
    val card: Color,
    val muted: Color
)

private val PreviewLight = PreviewPalette(
    background = NovaBoneCanvas,
    primary = NovaLightAccentText,
    onSurface = NovaLightText,
    card = NovaCardPedestal,
    muted = NovaTextSecondary
)

private val PreviewDark = PreviewPalette(
    background = NovaWarmCanvasDark,
    primary = NovaPapaya,
    onSurface = NovaNightInk,
    card = NovaWarmCardDark,
    muted = NovaNightInkSecondary
)

private val PreviewAmoled = PreviewPalette(
    background = NovaAmoledCanvas,
    primary = NovaPapaya,
    onSurface = NovaNightInk,
    card = NovaAmoledSurface,
    muted = NovaNightInkSecondary
)

@Composable
private fun ThemePreview(selected: Boolean, option: ThemeOption) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 78.dp)
            .clip(SettingsPreviewShape)
            .border(
                width = if (selected) 2.dp else 1.dp,
                color = if (selected) novaPapaya() else novaGhostBorderColor(),
                shape = SettingsPreviewShape
            )
    ) {
        if (option == ThemeOption.System) {
            // Two real halves instead of one clipped canvas: the split preview
            // renders reliably on every device/theme.
            Row(Modifier.fillMaxSize()) {
                Canvas(Modifier.weight(1f).fillMaxHeight()) {
                    drawThemePreview(PreviewLight)
                }
                Canvas(Modifier.weight(1f).fillMaxHeight()) {
                    drawThemePreview(PreviewDark)
                }
            }
        } else {
            val palette = when (option) {
                ThemeOption.Light -> PreviewLight
                ThemeOption.AMOLED -> PreviewAmoled
                else -> PreviewDark
            }
            Canvas(Modifier.fillMaxSize()) {
                drawThemePreview(palette)
            }
        }
        if (selected) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(4.dp)
                    .size(18.dp)
                    .background(novaPapayaFill(), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.Check,
                    contentDescription = null,
                    tint = novaPapayaInk(),
                    modifier = Modifier.size(14.dp)
                )
            }
        }
    }
}

private fun DrawScope.drawThemePreview(palette: PreviewPalette) {
    val inset = size.width * 0.12f
    val contentWidth = size.width - 2 * inset
    val lineRadius = CornerRadius(2.dp.toPx())

    drawRect(palette.background)
    drawCircle(
        color = palette.primary,
        radius = 3.dp.toPx(),
        center = Offset(inset + 3.dp.toPx(), 15.dp.toPx())
    )
    drawRoundRect(
        color = palette.onSurface,
        topLeft = Offset(inset + 10.dp.toPx(), 13.dp.toPx()),
        size = Size(contentWidth * 0.42f, 4.dp.toPx()),
        cornerRadius = lineRadius
    )
    drawRoundRect(
        color = palette.card,
        topLeft = Offset(inset, 24.dp.toPx()),
        size = Size(contentWidth, 26.dp.toPx()),
        cornerRadius = CornerRadius(5.dp.toPx())
    )
    drawRoundRect(
        color = palette.muted.copy(alpha = 0.65f),
        topLeft = Offset(inset, 57.dp.toPx()),
        size = Size(contentWidth * 0.55f, 3.dp.toPx()),
        cornerRadius = lineRadius
    )
    drawRoundRect(
        color = palette.muted.copy(alpha = 0.4f),
        topLeft = Offset(inset, 65.dp.toPx()),
        size = Size(contentWidth * 0.38f, 3.dp.toPx()),
        cornerRadius = lineRadius
    )
}

@Composable
private fun TextSizePicker(scale: Float, onSelect: (Float) -> Unit) {
    val steps = SettingsDataStore.FONT_SCALE_STEPS
    val nearest = steps.indices.minByOrNull { kotlin.math.abs(steps[it] - scale) } ?: 1
    var sliderValue by remember(scale) { mutableStateOf(nearest.toFloat()) }
    val inactiveTrack = if (LocalNovaDarkTheme.current) {
        Color.White.copy(alpha = 0.24f)
    } else {
        novaClayWell()
    }
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = NovaSpacing.modulePadding, vertical = NovaSpacing.sm)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(R.string.settings_text_size),
                style = MaterialTheme.typography.labelMedium,
                color = novaPrimaryInk()
            )
            Spacer(Modifier.weight(1f))
            Text(
                text = stringResource(
                    R.string.settings_text_size_value,
                    (scale * 100).roundToInt()
                ),
                style = MaterialTheme.typography.labelMedium.copy(
                    fontFeatureSettings = "tnum"
                ),
                color = novaPrimaryInk()
            )
        }
        Slider(
            value = sliderValue,
            onValueChange = { sliderValue = it },
            onValueChangeFinished = {
                val index = sliderValue.roundToInt().coerceIn(0, steps.lastIndex)
                onSelect(steps[index])
            },
            valueRange = 0f..steps.lastIndex.toFloat(),
            steps = steps.size - 2,
            // Same rail language as the player: a lime played segment with an
            // on-accent capsule thumb. The discrete ticks mark the four real
            // text-size steps instead of implying a continuous scale.
            colors = SliderDefaults.colors(
                thumbColor = Color.Transparent,
                activeTrackColor = novaPapayaFill(),
                inactiveTrackColor = inactiveTrack,
                activeTickColor = novaPapayaInk(),
                inactiveTickColor = novaTextSecondary()
            ),
            thumb = {
                Box(
                    Modifier
                        .width(5.dp)
                        .height(48.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        Modifier
                            .width(5.dp)
                            .height(28.dp)
                            .clip(RoundedCornerShape(percent = 50))
                            .background(novaPapayaInk())
                            .border(
                                1.dp,
                                NovaMediaInk.copy(alpha = 0.9f),
                                RoundedCornerShape(percent = 50)
                            )
                    )
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .testTag("settings-text-size")
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = stringResource(
                    R.string.settings_text_size_value,
                    (steps.first() * 100).roundToInt()
                ),
                style = MaterialTheme.typography.labelSmall,
                color = novaTextSecondary()
            )
            Text(
                text = stringResource(
                    R.string.settings_text_size_value,
                    (steps.last() * 100).roundToInt()
                ),
                style = MaterialTheme.typography.labelSmall,
                color = novaTextSecondary()
            )
        }
    }
}

private enum class ThemeOption(val value: String, @param:StringRes val label: Int) {
    System("system", R.string.theme_system),
    Light("light", R.string.theme_light),
    Dark("dark", R.string.theme_dark),
    AMOLED("amoled", R.string.theme_amoled)
}

@Composable
private fun themeName(value: String): String =
    stringResource((ThemeOption.entries.firstOrNull { it.value == value } ?: ThemeOption.Dark).label)

@Suppress("DEPRECATION")
@Composable
private fun rememberDeviceStorage(storedBytes: Long): DeviceStorageInfo {
    val context = LocalContext.current
    return remember(context, storedBytes) { deviceStorageInfo(storedBytes) }
}

private fun storageShareOf(bytes: Long): Float =
    if (bytes > 0L) bytes.toFloat().coerceAtLeast(0.001f) else 0.001f

@Composable
private fun StorageSummaryCard(storedBytes: Long) {
    val storage = rememberDeviceStorage(storedBytes)
    val usedPercent = if (storage.total > 0L) {
        (storage.used * 100L / storage.total).toInt()
    } else {
        0
    }
    // A nearly-full disk is a warning, not an accent/achievement. Keep the
    // number neutral below 85% and switch it to the amber warning ink above
    // that threshold (AA-safe on the light canvas via novaStatusInk).
    val usedInk = if (usedPercent >= 85) {
        novaStatusInk(NovaAmber)
    } else {
        novaPrimaryInk()
    }

    NovaGhostCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("settings-storage-summary")
    ) {
        Column(Modifier.padding(NovaSpacing.modulePadding)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(SettingsRowIconSize)
                        .clip(SettingsClayWellShape)
                        .background(novaClayWell()),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Storage,
                        contentDescription = null,
                        tint = novaAccentText(),
                        modifier = Modifier.size(20.dp)
                    )
                }
                Spacer(Modifier.width(NovaSpacing.md))
                val largeText = LocalDensity.current.fontScale > 1.5f
                Column(Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.settings_storage),
                        style = MaterialTheme.typography.titleMedium,
                        color = novaPrimaryInk()
                    )
                    Text(
                        text = stringResource(
                            R.string.settings_storage_free_of_total,
                            NovaFormatters.bytes(storage.free),
                            NovaFormatters.bytes(storage.total)
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = novaTextSecondary(),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (largeText) {
                        Spacer(Modifier.height(NovaSpacing.xs))
                        Text(
                            text = stringResource(
                                R.string.settings_storage_used_percent,
                                usedPercent
                            ),
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontWeight = FontWeight.Bold,
                                fontFeatureSettings = "tnum"
                            ),
                            color = usedInk,
                            maxLines = 1
                        )
                    }
                }
                if (!largeText) {
                    Text(
                        text = stringResource(R.string.settings_storage_used_percent, usedPercent),
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontWeight = FontWeight.Bold,
                            fontFeatureSettings = "tnum"
                        ),
                        color = usedInk,
                        maxLines = 2,
                        textAlign = TextAlign.End
                    )
                }
            }
            Spacer(Modifier.height(NovaSpacing.md))
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(10.dp)
                    .clip(CircleShape)
                    .background(novaClayWell())
            ) {
                Box(
                    Modifier
                        .weight(storageShareOf(storage.nova))
                        .fillMaxHeight()
                        .background(novaPapayaFill())
                )
                Box(
                    Modifier
                        .weight(storageShareOf(storage.system))
                        .fillMaxHeight()
                        .background(novaPrimaryInk())
                )
                Box(
                    Modifier
                        .weight(storageShareOf(storage.free))
                        .fillMaxHeight()
                        .background(Color.Transparent)
                )
            }
            Spacer(Modifier.height(NovaSpacing.sm))
            Row(verticalAlignment = Alignment.CenterVertically) {
                StorageLegend(
                    color = novaPapayaFill(),
                    label = stringResource(R.string.p2fix_downloads_legend_nova),
                    bytes = storage.nova,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(NovaSpacing.md))
                StorageLegend(
                    color = novaPrimaryInk(),
                    label = stringResource(R.string.p2fix_downloads_legend_system),
                    bytes = storage.system,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun StorageLocationRow(
    subtitleOverride: String? = null,
    onOpen: () -> Unit
) {
    NavRow(
        icon = Icons.Outlined.Folder,
        title = stringResource(R.string.settings_storage_location),
        subtitle = subtitleOverride ?: stringResource(R.string.settings_storage_location_value),
        onClick = onOpen,
        testTag = "settings-storage-location"
    )
}

@Composable
private fun StoragePermissionRow(onRequest: () -> Unit) {
    SettingsRow(
        icon = Icons.Outlined.Security,
        title = stringResource(R.string.settings_storage_permission_title),
        subtitle = stringResource(R.string.settings_storage_permission_body),
        modifier = Modifier
            .clickable(onClick = onRequest)
            .testTag("settings-storage-permission")
    ) {
        Text(
            text = stringResource(R.string.settings_storage_permission_action),
            style = MaterialTheme.typography.labelLarge,
            color = novaAccentText()
        )
    }
}

@Composable
private fun StorageLegend(
    color: Color,
    label: String,
    bytes: Long,
    modifier: Modifier = Modifier
) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(color)
        )
        Spacer(Modifier.width(NovaSpacing.xs))
        Column {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                color = novaTextSecondary(),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = NovaFormatters.bytes(bytes),
                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                color = novaTextSecondary(),
                maxLines = 1
            )
        }
    }
}

@Composable
private fun SettingsSection(
    title: String,
    content: @Composable ColumnScope.() -> Unit
) {
    Column {
        NovaMicroCaptionText(
            text = title,
            color = novaAccentText(),
            modifier = Modifier
                .padding(start = NovaSpacing.xs)
                .semantics { heading() }
        )
        Spacer(Modifier.height(NovaSpacing.sm))
        NovaGhostCard(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(vertical = NovaSpacing.sm),
                content = content
            )
        }
    }
}

@Composable
private fun RowDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(
            start = SettingsRowTextStart,
            end = NovaSpacing.modulePadding
        ),
        color = novaGhostBorderColor()
    )
}

@Composable
private fun SwitchRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String? = null
) {
    SettingsRow(
        icon = icon,
        title = title,
        subtitle = subtitle,
        modifier = Modifier
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier)
            .toggleable(
                value = checked,
                role = Role.Switch,
                onValueChange = onCheckedChange
            )
    ) {
        Switch(
            checked = checked,
            onCheckedChange = null,
            colors = novaSwitchColors()
        )
    }
}

@Composable
private fun NavRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    testTag: String? = null,
    trailingBadge: String? = null
) {
    SettingsRow(
        icon = icon,
        title = title,
        subtitle = subtitle,
        modifier = Modifier
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier)
            .clickable(onClick = onClick)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(NovaSpacing.sm)
        ) {
            if (!trailingBadge.isNullOrBlank()) {
                Box(Modifier.testTag("settings-health-badge")) {
                    NovaBadge(text = trailingBadge)
                }
            }
            Icon(
                imageVector = Icons.Outlined.ChevronRight,
                contentDescription = null,
                tint = novaTextSecondary(),
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun SettingsRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    trailing: @Composable () -> Unit = {}
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .padding(horizontal = NovaSpacing.modulePadding, vertical = NovaSpacing.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(NovaSpacing.md)
    ) {
        // Flat glyph, fixed 38dp slot. The repeated tinted tile carried no
        // category meaning and made every row look like an app icon.
        Box(
            modifier = Modifier.size(SettingsRowIconSize),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = novaTextSecondary(),
                modifier = Modifier.size(22.dp)
            )
        }
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = novaPrimaryInk(),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(NovaSpacing.xs))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = novaTextSecondary(),
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )
        }
        trailing()
    }
}
