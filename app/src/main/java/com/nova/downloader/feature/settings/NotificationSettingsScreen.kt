package com.nova.downloader.feature.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.NotificationsOff
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nova.downloader.R
import com.nova.downloader.core.designsystem.NovaSpacing
import com.nova.downloader.core.designsystem.components.NovaEditorialHeader
import com.nova.downloader.core.designsystem.components.NovaGhostCard
import com.nova.downloader.core.designsystem.components.NovaMicroCaptionText
import com.nova.downloader.core.designsystem.components.novaPrimaryInk
import com.nova.downloader.core.designsystem.components.novaSwitchColors
import com.nova.downloader.core.designsystem.novaAccentText
import com.nova.downloader.core.designsystem.novaBoneCanvas
import com.nova.downloader.core.designsystem.novaClayWell
import com.nova.downloader.core.designsystem.novaGhostBorderColor
import com.nova.downloader.core.designsystem.novaSuccessText
import com.nova.downloader.core.designsystem.novaTextSecondary
import com.nova.downloader.engine.downloader.DownloadNotifications

/** Notification style (Figma frame 12): four toggles plus an honest note. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NotificationSettingsScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    var notificationsGranted by remember { mutableStateOf(notificationsEnabled(context)) }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        notificationsGranted = granted || notificationsEnabled(context)
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                notificationsGranted = notificationsEnabled(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Column(
        modifier
            .fillMaxSize()
            .background(novaBoneCanvas())
            .verticalScroll(rememberScrollState())
    ) {
        NovaEditorialHeader(
            eyebrow = stringResource(R.string.neo_rest_browser_notify_eyebrow),
            title = stringResource(R.string.notification_style_title),
            subtitle = stringResource(R.string.notification_style_subtitle),
            onBack = onBack
        )
        Spacer(Modifier.height(NovaSpacing.sectionGap))

        Column(Modifier.padding(horizontal = NovaSpacing.screenMargin)) {
            NotificationPermissionRow(
                granted = notificationsGranted,
                onClick = {
                    val permission = postNotificationsPermission
                    if (permission != null && !notificationsGranted) {
                        permissionLauncher.launch(permission)
                    } else {
                        openAppNotificationSettings(context)
                    }
                }
            )
            Spacer(Modifier.height(NovaSpacing.md))

            // Preview the real Android rendering without starting a download.
            NovaGhostCard(modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.fillMaxWidth().padding(NovaSpacing.modulePadding)) {
                    NovaMicroCaptionText(
                        text = stringResource(R.string.notification_preview),
                        color = novaAccentText()
                    )
                    Spacer(Modifier.height(NovaSpacing.sm))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(NovaSpacing.sm),
                        verticalArrangement = Arrangement.spacedBy(NovaSpacing.xs)
                    ) {
                        PreviewChip(
                            label = stringResource(R.string.notification_preview_progress),
                            enabled = notificationsGranted,
                            onClick = {
                                DownloadNotifications.preview(
                                    context,
                                    DownloadNotifications.PreviewKind.PROGRESS
                                )
                            }
                        )
                        PreviewChip(
                            label = stringResource(R.string.notification_preview_done),
                            enabled = notificationsGranted,
                            onClick = {
                                DownloadNotifications.preview(
                                    context,
                                    DownloadNotifications.PreviewKind.DONE
                                )
                            }
                        )
                        PreviewChip(
                            label = stringResource(R.string.notification_preview_failed),
                            enabled = notificationsGranted,
                            onClick = {
                                DownloadNotifications.preview(
                                    context,
                                    DownloadNotifications.PreviewKind.FAILED
                                )
                            }
                        )
                    }
                }
            }
            Spacer(Modifier.height(NovaSpacing.md))

            NovaGhostCard(modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.fillMaxWidth().padding(NovaSpacing.modulePadding)) {
                    NovaMicroCaptionText(
                        text = stringResource(R.string.neo_rest_notify_section_events),
                        color = novaAccentText()
                    )
                    Spacer(Modifier.height(NovaSpacing.sm))
                    SwitchRow(
                        icon = Icons.Outlined.Speed,
                        title = stringResource(R.string.notification_progress),
                        subtitle = stringResource(R.string.notification_progress_desc),
                        checked = settings.progressNotifications,
                        onCheckedChange = viewModel::setProgressNotifications
                    )
                    RowDivider()
                    SwitchRow(
                        icon = Icons.Outlined.CheckCircle,
                        title = stringResource(R.string.notification_completed),
                        subtitle = stringResource(R.string.notification_completed_desc),
                        checked = settings.completionNotifications,
                        onCheckedChange = viewModel::setCompletionNotifications
                    )
                    RowDivider()
                    SwitchRow(
                        icon = Icons.Outlined.ErrorOutline,
                        title = stringResource(R.string.notification_failed),
                        subtitle = stringResource(R.string.notification_failed_desc),
                        checked = settings.failedNotifications,
                        onCheckedChange = viewModel::setFailedNotifications
                    )
                    RowDivider()
                    SwitchRow(
                        icon = Icons.Outlined.NotificationsOff,
                        title = stringResource(R.string.notification_quiet),
                        subtitle = stringResource(R.string.notification_quiet_desc),
                        checked = settings.quietNotifications,
                        onCheckedChange = viewModel::setQuietNotifications
                    )
                }
            }
            Spacer(Modifier.height(NovaSpacing.sectionGap))

            NovaGhostCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(NovaSpacing.modulePadding),
                    verticalAlignment = Alignment.Top
                ) {
                    IconWell(Icons.Outlined.Info, tint = novaAccentText())
                    Spacer(Modifier.width(NovaSpacing.md))
                    Column(Modifier.weight(1f)) {
                        NovaMicroCaptionText(
                            text = stringResource(R.string.neo_rest_notify_note_label),
                            color = novaAccentText()
                        )
                        Spacer(Modifier.height(NovaSpacing.xs))
                        Text(
                            text = stringResource(R.string.notification_note_title),
                            style = MaterialTheme.typography.titleSmall,
                            color = novaPrimaryInk()
                        )
                        Spacer(Modifier.height(NovaSpacing.xs))
                        Text(
                            text = stringResource(R.string.notification_note_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = novaTextSecondary()
                        )
                    }
                }
            }
            Spacer(Modifier.height(NovaSpacing.xl))
        }
    }
}

@Composable
private fun RowDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(start = 50.dp),
        thickness = 1.dp,
        color = novaGhostBorderColor()
    )
}

@Composable
private fun IconWell(icon: ImageVector, tint: Color = novaTextSecondary()) {
    Box(
        modifier = Modifier
            .size(38.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(novaClayWell()),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
private fun SwitchRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange)
            .padding(vertical = NovaSpacing.xs),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconWell(icon, tint = if (checked) novaAccentText() else novaTextSecondary())
        Spacer(Modifier.width(NovaSpacing.md))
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
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.width(NovaSpacing.sm))
        Switch(
            checked = checked,
            onCheckedChange = null,
            colors = novaSwitchColors()
        )
    }
}

@Composable
private fun NotificationPermissionRow(granted: Boolean, onClick: () -> Unit) {
    NovaGhostCard(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 64.dp)
                .padding(NovaSpacing.modulePadding),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconWell(
                icon = if (granted) Icons.Outlined.CheckCircle else Icons.Outlined.NotificationsOff,
                tint = if (granted) novaSuccessText() else novaAccentText()
            )
            Spacer(Modifier.width(NovaSpacing.md))
            Column(Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.background_setup_notifications),
                    style = MaterialTheme.typography.titleSmall,
                    color = novaPrimaryInk(),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(NovaSpacing.xs))
                Text(
                    text = stringResource(
                        if (granted) R.string.background_setup_notifications_granted
                        else R.string.background_setup_notifications_missing
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = novaTextSecondary(),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun PreviewChip(label: String, enabled: Boolean, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = CircleShape,
        color = novaClayWell(),
        border = BorderStroke(1.dp, novaGhostBorderColor()),
        modifier = Modifier
            .heightIn(min = 48.dp)
            .alpha(if (enabled) 1f else 0.5f)
    ) {
        Box(
            modifier = Modifier.padding(horizontal = NovaSpacing.md),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = if (enabled) novaAccentText() else novaTextSecondary(),
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
