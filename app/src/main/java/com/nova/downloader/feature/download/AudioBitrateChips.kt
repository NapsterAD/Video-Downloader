package com.nova.downloader.feature.download

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nova.downloader.R
import com.nova.downloader.core.designsystem.NovaSpacing
import com.nova.downloader.core.designsystem.components.novaPrimaryInk
import com.nova.downloader.core.designsystem.novaClayWell
import com.nova.downloader.core.designsystem.novaGhostBorderColor
import com.nova.downloader.core.designsystem.novaPapaya
import com.nova.downloader.core.designsystem.novaPapayaFill
import com.nova.downloader.core.designsystem.novaPapayaInk
import com.nova.downloader.core.model.OutputProfile
import com.nova.downloader.engine.conversion.ConversionBitrates

/** Shared bitrate option list (including LAME VBR V0/V2 for MP3). */
internal fun bitrateOptionsFor(profile: OutputProfile): List<Int?> =
    if (profile == OutputProfile.AUDIO_MP3) {
        listOf(
            null,
            ConversionBitrates.VBR_V0,
            ConversionBitrates.VBR_V2,
            96,
            128,
            192,
            256,
            320
        )
    } else {
        listOf(null, 96, 128, 192, 256, 320)
    }

@Composable
internal fun outputProfileLabel(profile: OutputProfile): String = when (profile) {
    OutputProfile.ORIGINAL -> stringResource(R.string.download_output_original)
    OutputProfile.COMPATIBLE_MP4 -> stringResource(R.string.download_output_compatible)
    OutputProfile.EFFICIENT_MP4 -> stringResource(R.string.download_output_efficient)
    OutputProfile.AUDIO_M4A -> stringResource(R.string.download_output_audio)
    OutputProfile.AUDIO_MP3 -> stringResource(R.string.download_output_mp3)
    OutputProfile.AUDIO_OPUS -> stringResource(R.string.download_output_opus)
}

@Composable
internal fun bitrateChipLabel(kbps: Int?): String = when (kbps) {
    null -> stringResource(R.string.download_bitrate_auto)
    ConversionBitrates.VBR_V0 -> stringResource(R.string.download_bitrate_vbr_v0)
    ConversionBitrates.VBR_V2 -> stringResource(R.string.download_bitrate_vbr_v2)
    else -> stringResource(R.string.download_bitrate_kbps, kbps)
}

internal fun bitrateTagSuffix(kbps: Int?): String = when (kbps) {
    null -> "auto"
    ConversionBitrates.VBR_V0 -> "v0"
    ConversionBitrates.VBR_V2 -> "v2"
    else -> kbps.toString()
}

/**
 * Shared wrap row of bitrate & LAME VBR chips used by the Download sheet,
 * Playlist batch sheet, and Library audio converter dialog.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AudioBitrateChipFlow(
    profile: OutputProfile,
    selectedKbps: Int?,
    onSelect: (Int?) -> Unit,
    modifier: Modifier = Modifier,
    chipMinHeight: Dp = 48.dp,
    tagPrefix: String = "audio-bitrate-"
) {
    val options = bitrateOptionsFor(profile)
    FlowRow(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(NovaSpacing.sm),
        verticalArrangement = Arrangement.spacedBy(NovaSpacing.sm)
    ) {
        options.forEach { kbps ->
            val selected = kbps == selectedKbps
            Surface(
                onClick = { onSelect(kbps) },
                shape = CircleShape,
                color = if (selected) novaPapayaFill() else novaClayWell(),
                contentColor = if (selected) novaPapayaInk() else novaPrimaryInk(),
                border = BorderStroke(
                    1.dp,
                    if (selected) novaPapaya() else novaGhostBorderColor()
                ),
                modifier = Modifier
                    .heightIn(min = chipMinHeight)
                    .testTag("$tagPrefix${bitrateTagSuffix(kbps)}")
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(NovaSpacing.xs),
                    modifier = Modifier.padding(horizontal = NovaSpacing.md, vertical = NovaSpacing.xs)
                ) {
                    if (selected) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    Text(
                        text = bitrateChipLabel(kbps),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                    )
                }
            }
        }
    }
}
