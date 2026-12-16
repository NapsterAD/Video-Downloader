package com.nova.downloader.feature.settings

import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BatteryStd
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.nova.downloader.R
import com.nova.downloader.core.designsystem.NovaSpacing
import com.nova.downloader.core.designsystem.NovaStatMetricSmall
import com.nova.downloader.core.designsystem.components.NovaEditorialHeader
import com.nova.downloader.core.designsystem.components.NovaGhostCard
import com.nova.downloader.core.designsystem.components.NovaMicroCaptionText
import com.nova.downloader.core.designsystem.components.NovaPrimaryButton
import com.nova.downloader.core.designsystem.components.NovaProgressBar
import com.nova.downloader.core.designsystem.components.novaDialogButtonColors
import com.nova.downloader.core.designsystem.components.novaPrimaryInk
import com.nova.downloader.core.designsystem.novaAccentText
import com.nova.downloader.core.designsystem.novaBoneCanvas
import com.nova.downloader.core.designsystem.novaClayWell
import com.nova.downloader.core.designsystem.novaGhostBorderColor
import com.nova.downloader.core.designsystem.novaObsidian
import com.nova.downloader.core.designsystem.novaOnObsidian
import com.nova.downloader.core.designsystem.NovaPapaya
import com.nova.downloader.core.designsystem.NovaMediaTrack
import com.nova.downloader.core.designsystem.novaPapayaWash
import com.nova.downloader.core.designsystem.novaSuccessText
import com.nova.downloader.core.designsystem.novaTextSecondary

/**
 * Revamped Onboarding & System Access guide (`FIRST_RUN_SETUP` and `BACKGROUND_SETUP`).
 *
 * Guides the user through every permission/exemption NOVA uses outside private Vault PIN setup
 * (Notifications, Battery Optimization, Save Storage, and optional API 30+ All Files access)
 * without requesting broad media read permissions (`READ_MEDIA_*`).
 */
@Composable
fun BackgroundSetupScreen(
    onBack: () -> Unit,
    onComplete: () -> Unit = onBack,
    autoRequestNotifications: Boolean = false,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var notificationsGranted by remember { mutableStateOf(notificationsEnabled(context)) }
    var batteryIgnored by remember { mutableStateOf(isBatteryOptimizationIgnored(context)) }
    var storageGranted by remember { mutableStateOf(hasDownloadStorageAccess(context)) }
    var allFilesGranted by remember { mutableStateOf(hasAllFilesAccess()) }

    var notificationsPrompted by rememberSaveable { mutableStateOf(false) }
    var storagePrompted by rememberSaveable { mutableStateOf(false) }

    fun refreshStates() {
        notificationsGranted = notificationsEnabled(context)
        batteryIgnored = isBatteryOptimizationIgnored(context)
        storageGranted = hasDownloadStorageAccess(context)
        allFilesGranted = hasAllFilesAccess()
    }

    val multiPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        refreshStates()
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                refreshStates()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val canRequestNotifications =
        postNotificationsPermission != null && !notificationsGranted && !notificationsPrompted
    val canRequestLegacyStorage =
        needsLegacyStoragePermission() && !storageGranted && !storagePrompted
    val hasUnpromptedRuntime = canRequestNotifications || canRequestLegacyStorage
    val pendingRuntimePermissions = remember(notificationsGranted, storageGranted) {
        requestableEssentialPermissions(context)
    }
    val essentialReadyCount = listOf(
        notificationsGranted,
        batteryIgnored,
        storageGranted
    ).count { it }
    val essentialTotal = 3

    Column(
        modifier
            .fillMaxSize()
            .background(novaBoneCanvas())
            .verticalScroll(rememberScrollState())
    ) {
        NovaEditorialHeader(
            eyebrow = stringResource(
                if (autoRequestNotifications) R.string.onboarding_eyebrow
                else R.string.neo_rest_setup_eyebrow
            ),
            title = stringResource(
                if (autoRequestNotifications) R.string.background_setup_onboarding_title
                else R.string.background_setup_title
            ),
            subtitle = stringResource(R.string.background_setup_subtitle),
            onBack = onBack
        )

        Spacer(Modifier.height(NovaSpacing.sectionGap))

        Column(Modifier.padding(horizontal = NovaSpacing.screenMargin)) {
            OnboardingReadinessHero(
                readyCount = essentialReadyCount,
                totalCount = essentialTotal
            )

            Spacer(Modifier.height(NovaSpacing.sectionGap))
            NovaMicroCaptionText(
                text = stringResource(R.string.background_setup_recommended),
                color = novaAccentText(),
                modifier = Modifier
                    .padding(start = NovaSpacing.xs)
                    .semantics { heading() }
            )
            Spacer(Modifier.height(NovaSpacing.sm))

            // 1. Notifications
            SetupPermissionCard(
                icon = Icons.Outlined.Notifications,
                title = stringResource(R.string.background_setup_notifications),
                subtitle = stringResource(
                    if (notificationsGranted) R.string.background_setup_notifications_granted
                    else R.string.background_setup_notifications_needed
                ),
                statusLabel = stringResource(
                    if (notificationsGranted) R.string.background_setup_status_ready
                    else R.string.background_setup_status_allow
                ),
                ready = notificationsGranted,
                modifier = Modifier.testTag("setup-card-notifications"),
                onClick = {
                    val perm = postNotificationsPermission
                    if (perm != null && !notificationsGranted && !notificationsPrompted) {
                        notificationsPrompted = true
                        multiPermissionLauncher.launch(arrayOf(perm))
                    } else {
                        openAppNotificationSettings(context)
                    }
                }
            )
            Spacer(Modifier.height(NovaSpacing.md))

            // 2. Background battery exemption
            SetupPermissionCard(
                icon = Icons.Outlined.BatteryStd,
                title = stringResource(R.string.background_setup_battery),
                subtitle = stringResource(
                    if (batteryIgnored) R.string.background_setup_battery_granted
                    else R.string.background_setup_battery_missing
                ),
                statusLabel = stringResource(
                    if (batteryIgnored) R.string.background_setup_status_ready
                    else R.string.background_setup_status_allow
                ),
                ready = batteryIgnored,
                modifier = Modifier.testTag("setup-card-battery"),
                onClick = { openBatterySettings(context) }
            )
            Spacer(Modifier.height(NovaSpacing.md))

            // 3. Download folder / storage access
            val legacyRequired = needsLegacyStoragePermission()
            SetupPermissionCard(
                icon = Icons.Outlined.Folder,
                title = stringResource(R.string.background_setup_storage),
                subtitle = stringResource(
                    when {
                        !legacyRequired -> R.string.background_setup_storage_granted_scoped
                        storageGranted -> R.string.background_setup_storage_granted_legacy
                        else -> R.string.background_setup_storage_missing_legacy
                    }
                ),
                statusLabel = stringResource(
                    if (storageGranted) R.string.background_setup_status_ready
                    else R.string.background_setup_status_allow
                ),
                ready = storageGranted,
                modifier = Modifier.testTag("setup-card-storage"),
                onClick = {
                    if (legacyRequired && !storageGranted && !storagePrompted) {
                        storagePrompted = true
                        multiPermissionLauncher.launch(
                            arrayOf(
                                android.Manifest.permission.WRITE_EXTERNAL_STORAGE,
                                android.Manifest.permission.READ_EXTERNAL_STORAGE
                            )
                        )
                    } else if (legacyRequired && !storageGranted) {
                        openAppDetails(context)
                    } else {
                        if (!openNovaFolder(context)) openAppDetails(context)
                    }
                }
            )

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                Spacer(Modifier.height(NovaSpacing.sectionGap))
                NovaMicroCaptionText(
                    text = stringResource(R.string.background_setup_optional_section),
                    color = novaAccentText(),
                    modifier = Modifier
                        .padding(start = NovaSpacing.xs)
                        .semantics { heading() }
                )
                Spacer(Modifier.height(NovaSpacing.sm))
                SetupPermissionCard(
                    icon = Icons.Outlined.FolderOpen,
                    title = stringResource(R.string.settings_all_files_title),
                    subtitle = stringResource(
                        if (allFilesGranted) R.string.settings_all_files_on
                        else R.string.background_setup_all_files_desc
                    ),
                    statusLabel = stringResource(
                        if (allFilesGranted) R.string.background_setup_status_ready
                        else R.string.background_setup_status_optional
                    ),
                    ready = allFilesGranted,
                    optional = true,
                    modifier = Modifier.testTag("setup-card-all-files"),
                    onClick = { openAllFilesAccessSettings(context) }
                )
            }

            Spacer(Modifier.height(NovaSpacing.sectionGap))
            NovaGhostCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("setup-note-vault")
            ) {
                Row(
                    modifier = Modifier.padding(NovaSpacing.modulePadding),
                    verticalAlignment = Alignment.Top
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(novaClayWell()),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Lock,
                            contentDescription = null,
                            tint = novaAccentText(),
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Spacer(Modifier.width(NovaSpacing.md))
                    Column(Modifier.weight(1f)) {
                        NovaMicroCaptionText(
                            text = stringResource(R.string.neo_rest_setup_note_label),
                            color = novaAccentText()
                        )
                        Spacer(Modifier.height(NovaSpacing.xs))
                        Text(
                            text = stringResource(R.string.background_setup_note_title),
                            style = MaterialTheme.typography.titleSmall,
                            color = novaPrimaryInk()
                        )
                        Spacer(Modifier.height(NovaSpacing.xs))
                        Text(
                            text = stringResource(R.string.background_setup_note_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = novaTextSecondary()
                        )
                    }
                }
            }

            Spacer(Modifier.height(NovaSpacing.xl))
            if (pendingRuntimePermissions.isNotEmpty() && hasUnpromptedRuntime) {
                NovaPrimaryButton(
                    text = stringResource(R.string.background_setup_allow_cta),
                    leadingIcon = Icons.Outlined.Security,
                    warmGlow = true,
                    modifier = Modifier.testTag("onboarding-allow-cta"),
                    onClick = {
                        if (canRequestNotifications) notificationsPrompted = true
                        if (canRequestLegacyStorage) storagePrompted = true
                        multiPermissionLauncher.launch(pendingRuntimePermissions.toTypedArray())
                    }
                )
                Spacer(Modifier.height(NovaSpacing.sm))
                TextButton(
                    onClick = onComplete,
                    colors = novaDialogButtonColors(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("onboarding-skip-cta")
                ) {
                    Text(
                        text = stringResource(R.string.background_setup_skip_cta),
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            } else {
                NovaPrimaryButton(
                    text = stringResource(R.string.background_setup_finish),
                    leadingIcon = Icons.Outlined.Bolt,
                    warmGlow = true,
                    modifier = Modifier.testTag("onboarding-finish-cta"),
                    onClick = onComplete
                )
            }
            Spacer(Modifier.height(NovaSpacing.xl))
        }
    }
}

@Composable
private fun OnboardingReadinessHero(
    readyCount: Int,
    totalCount: Int
) {
    val shape = MaterialTheme.shapes.large
    val fraction = (readyCount.toFloat() / totalCount.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(novaObsidian(), shape)
            .border(BorderStroke(1.dp, novaGhostBorderColor()), shape)
            .padding(NovaSpacing.modulePadding)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(novaObsidian()),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.Bolt,
                    contentDescription = null,
                    tint = NovaPapaya,
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(Modifier.width(NovaSpacing.md))
            Column(Modifier.weight(1f)) {
                NovaMicroCaptionText(
                    text = stringResource(R.string.background_setup_feature),
                    color = NovaPapaya
                )
                Spacer(Modifier.height(NovaSpacing.xs))
                Text(
                    text = stringResource(R.string.background_setup_head_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = novaOnObsidian(),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Spacer(Modifier.height(NovaSpacing.md))
        Text(
            text = stringResource(R.string.background_setup_head_desc),
            style = MaterialTheme.typography.bodySmall,
            color = novaOnObsidian().copy(alpha = 0.82f)
        )
        Spacer(Modifier.height(NovaSpacing.md))
        NovaProgressBar(
            progress = fraction,
            color = NovaPapaya,
            trackColor = NovaMediaTrack
        )
        Spacer(Modifier.height(NovaSpacing.xs))
        Text(
            text = stringResource(R.string.background_setup_progress_ready, readyCount, totalCount),
            style = NovaStatMetricSmall,
            color = novaOnObsidian()
        )
    }
}

@Composable
private fun SetupPermissionCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    statusLabel: String,
    ready: Boolean,
    optional: Boolean = false,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val ink = novaPrimaryInk()
    NovaGhostCard(onClick = onClick, modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 64.dp)
                .padding(NovaSpacing.modulePadding),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(novaClayWell()),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (ready) Icons.Outlined.CheckCircle else icon,
                    contentDescription = null,
                    tint = if (ready) novaSuccessText() else novaAccentText(),
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(Modifier.width(NovaSpacing.md))
            Column(Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = ink,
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
            Spacer(Modifier.width(NovaSpacing.sm))
            Surface(
                shape = CircleShape,
                color = when {
                    ready -> novaSuccessText().copy(alpha = 0.12f)
                    optional -> novaClayWell()
                    else -> novaPapayaWash()
                }
            ) {
                Text(
                    text = statusLabel,
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = when {
                        ready -> novaSuccessText()
                        optional -> novaTextSecondary()
                        else -> novaAccentText()
                    },
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    modifier = Modifier.padding(horizontal = NovaSpacing.sm, vertical = NovaSpacing.xs)
                )
            }
        }
    }
}
