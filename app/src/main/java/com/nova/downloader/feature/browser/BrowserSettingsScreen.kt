package com.nova.downloader.feature.browser

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Computer
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nova.downloader.R
import com.nova.downloader.core.designsystem.NovaSpacing
import com.nova.downloader.core.designsystem.components.NovaAlertDialog
import com.nova.downloader.core.designsystem.components.NovaEditorialHeader
import com.nova.downloader.core.designsystem.components.NovaGhostCard
import com.nova.downloader.core.designsystem.components.NovaMicroCaptionText
import com.nova.downloader.core.designsystem.components.novaDialogButtonColors
import com.nova.downloader.core.designsystem.components.novaPrimaryInk
import com.nova.downloader.core.designsystem.components.novaSwitchColors
import com.nova.downloader.core.designsystem.novaAccentText
import com.nova.downloader.core.designsystem.novaBoneCanvas
import com.nova.downloader.core.designsystem.novaClayWell
import com.nova.downloader.core.designsystem.novaGhostBorderColor
import com.nova.downloader.core.designsystem.novaPapayaFill
import com.nova.downloader.core.designsystem.novaPapayaInk
import com.nova.downloader.core.designsystem.novaTextSecondary
import com.nova.downloader.feature.settings.SettingsViewModel
import kotlinx.coroutines.launch

/**
 * Browser-only preferences, opened from the Browser overflow menu.
 * It intentionally holds browser controls only: app-wide settings live in the
 * Settings tab, and this screen must not duplicate that navigation.
 */
@Composable
fun BrowserSettingsScreen(
    onBack: () -> Unit,
    onClearBrowsingData: suspend () -> Boolean = { true },
    modifier: Modifier = Modifier,
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    var confirmClear by remember { mutableStateOf(false) }
    val clearedMessage = stringResource(R.string.settings_clear_data_done)
    val clearFailedMessage = stringResource(R.string.settings_clear_data_failed)

    if (confirmClear) {
        NovaAlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text(stringResource(R.string.settings_clear_data_confirm_title)) },
            text = { Text(stringResource(R.string.settings_clear_data_confirm_text)) },
            confirmButton = {
                TextButton(
                    colors = novaDialogButtonColors(destructive = true),
                    onClick = {
                        confirmClear = false
                        scope.launch {
                            val ok = onClearBrowsingData()
                            Toast.makeText(
                                context,
                                if (ok) clearedMessage else clearFailedMessage,
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    }
                ) {
                    Text(stringResource(R.string.action_clear))
                }
            },
            dismissButton = {
                TextButton(
                    colors = novaDialogButtonColors(),
                    onClick = { confirmClear = false }
                ) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    Column(
        modifier
            .fillMaxSize()
            .background(novaBoneCanvas())
            .verticalScroll(rememberScrollState())
    ) {
        NovaEditorialHeader(
            eyebrow = stringResource(R.string.neo_rest_browser_notify_eyebrow),
            title = stringResource(R.string.browser_settings),
            onBack = onBack
        )
        Spacer(Modifier.height(NovaSpacing.sectionGap))

        Column(Modifier.padding(horizontal = NovaSpacing.screenMargin)) {
            NovaGhostCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(NovaSpacing.modulePadding)
                        .selectableGroup()
                ) {
                    NovaMicroCaptionText(
                        text = stringResource(R.string.browser_search_engine),
                        color = novaAccentText()
                    )
                    Spacer(Modifier.height(NovaSpacing.xs))
                    Text(
                        text = stringResource(R.string.browser_search_engine_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = novaTextSecondary()
                    )
                    Spacer(Modifier.height(NovaSpacing.md))
                    val engines = listOf(
                        "duckduckgo" to R.string.browser_engine_duckduckgo,
                        "google" to R.string.browser_engine_google,
                        "bing" to R.string.browser_engine_bing
                    )
                    engines.forEachIndexed { idx, (key, label) ->
                        if (idx > 0) RowDivider()
                        EngineRow(
                            title = stringResource(label),
                            selected = settings.searchEngine == key,
                            onClick = { viewModel.setSearchEngine(key) }
                        )
                    }
                }
            }
            Spacer(Modifier.height(NovaSpacing.sectionGap))

            NovaGhostCard(modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.fillMaxWidth().padding(NovaSpacing.modulePadding)) {
                    NovaMicroCaptionText(
                        text = stringResource(R.string.browser_section_browsing),
                        color = novaAccentText()
                    )
                    Spacer(Modifier.height(NovaSpacing.sm))
                    SwitchRow(
                        icon = Icons.Outlined.Computer,
                        title = stringResource(R.string.browser_desktop_site),
                        checked = settings.desktopMode,
                        onCheckedChange = viewModel::setDesktopMode
                    )
                    RowDivider()
                    SwitchRow(
                        icon = Icons.Outlined.Block,
                        title = stringResource(R.string.browser_ad_blocker),
                        checked = settings.adBlockEnabled,
                        onCheckedChange = viewModel::setAdBlockEnabled
                    )
                    RowDivider()
                    NavRow(
                        icon = Icons.Outlined.DeleteSweep,
                        title = stringResource(R.string.settings_clear_data),
                        subtitle = stringResource(R.string.settings_clear_data_desc),
                        onClick = { confirmClear = true }
                    )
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
private fun EngineRow(title: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(vertical = NovaSpacing.xs),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconWell(Icons.Outlined.Search, tint = if (selected) novaAccentText() else novaTextSecondary())
        Spacer(Modifier.width(NovaSpacing.md))
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            color = if (selected) novaAccentText() else novaPrimaryInk(),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        Spacer(Modifier.width(NovaSpacing.sm))
        Box(
            modifier = Modifier
                .size(24.dp)
                .clip(CircleShape)
                .background(if (selected) novaPapayaFill() else Color.Transparent),
            contentAlignment = Alignment.Center
        ) {
            if (selected) {
                Icon(
                    imageVector = Icons.Outlined.Check,
                    contentDescription = null,
                    tint = novaPapayaInk(),
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

@Composable
private fun SwitchRow(
    icon: ImageVector,
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange)
            .padding(vertical = NovaSpacing.xs),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconWell(icon, tint = if (checked) novaAccentText() else novaTextSecondary())
        Spacer(Modifier.width(NovaSpacing.md))
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            color = novaPrimaryInk(),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        Spacer(Modifier.width(NovaSpacing.sm))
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
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .clickable(onClick = onClick)
            .padding(vertical = NovaSpacing.sm),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconWell(icon, tint = novaAccentText())
        Spacer(Modifier.width(NovaSpacing.md))
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = novaPrimaryInk()
            )
            Spacer(Modifier.height(NovaSpacing.xs))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = novaTextSecondary()
            )
        }
        Icon(
            imageVector = Icons.Outlined.ChevronRight,
            contentDescription = null,
            tint = novaTextSecondary()
        )
    }
}
