package com.nova.downloader.feature.browser

import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.ZeroCornerSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.AlternateEmail
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Facebook
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.SmartDisplay
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nova.downloader.R
import com.nova.downloader.core.designsystem.NovaSerifDisplay
import com.nova.downloader.core.designsystem.NovaSpacing
import com.nova.downloader.core.designsystem.components.NovaMicroCaptionText
import com.nova.downloader.core.designsystem.novaAccentText
import com.nova.downloader.core.designsystem.novaCardPedestal
import com.nova.downloader.core.designsystem.novaClayWell
import com.nova.downloader.core.designsystem.novaGhostBorderColor
import com.nova.downloader.core.designsystem.novaPapaya
import com.nova.downloader.core.designsystem.novaTextSecondary

/** A supported site the browser can open for media detection. */
data class BrowserSource(
    @param:StringRes val nameRes: Int,
    val url: String,
    val icon: ImageVector,
    val group: SourceGroup
) {
    val host: String
        get() = url.substringAfter("://").substringBefore('/')
}

enum class SourceGroup(@param:StringRes val labelRes: Int) {
    VIDEO(R.string.browser_sources_video),
    SOCIAL(R.string.browser_sources_social),
    MUSIC(R.string.browser_sources_audio)
}

/**
 * Real sources the extraction stack supports. The list mirrors the site
 * parsers plus the NewPipe-backed sites; it is curated, not scraped, so it
 * never promises a source the engine cannot handle.
 */
val BrowserSources: List<BrowserSource> = listOf(
    BrowserSource(R.string.home_shortcut_youtube, "https://m.youtube.com", Icons.Rounded.PlayArrow, SourceGroup.VIDEO),
    BrowserSource(R.string.home_shortcut_vimeo, "https://vimeo.com", Icons.Rounded.Movie, SourceGroup.VIDEO),
    BrowserSource(R.string.home_shortcut_dailymotion, "https://www.dailymotion.com", Icons.Rounded.SmartDisplay, SourceGroup.VIDEO),
    BrowserSource(R.string.browser_source_twitch, "https://m.twitch.tv", Icons.Rounded.LiveTv, SourceGroup.VIDEO),
    BrowserSource(R.string.home_shortcut_facebook, "https://m.facebook.com", Icons.Rounded.Facebook, SourceGroup.SOCIAL),
    BrowserSource(R.string.home_shortcut_instagram, "https://www.instagram.com", Icons.Rounded.PhotoCamera, SourceGroup.SOCIAL),
    BrowserSource(R.string.home_shortcut_tiktok, "https://www.tiktok.com", Icons.Rounded.MusicNote, SourceGroup.SOCIAL),
    BrowserSource(R.string.browser_source_x, "https://x.com", Icons.Rounded.AlternateEmail, SourceGroup.SOCIAL),
    BrowserSource(R.string.home_shortcut_reddit, "https://www.reddit.com", Icons.Rounded.Forum, SourceGroup.SOCIAL),
    BrowserSource(R.string.browser_source_soundcloud, "https://m.soundcloud.com", Icons.Rounded.GraphicEq, SourceGroup.MUSIC),
    // NewPipe-backed services that were missing from the curated directory.
    // Appended after the featured six so the new-tab chips stay unchanged.
    BrowserSource(R.string.browser_source_bandcamp, "https://bandcamp.com", Icons.Rounded.Album, SourceGroup.MUSIC),
    BrowserSource(R.string.browser_source_peertube, "https://framatube.org", Icons.Rounded.Public, SourceGroup.VIDEO),
    BrowserSource(R.string.browser_source_mediaccc, "https://media.ccc.de", Icons.Rounded.VideoLibrary, SourceGroup.VIDEO)
)

/** Sources shown as quick chips on the new-tab page. */
val FeaturedBrowserSources: List<BrowserSource> = BrowserSources.take(6)

/** Full source directory as a bottom sheet, opened from the menu or "See all". */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BrowserSourcesSheet(
    onOpen: (String) -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = MaterialTheme.shapes.extraLarge.copy(
            bottomStart = ZeroCornerSize,
            bottomEnd = ZeroCornerSize
        ),
        containerColor = novaCardPedestal()
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = NovaSpacing.screenMargin)
                .padding(bottom = NovaSpacing.xl)
        ) {
            Text(
                text = stringResource(R.string.browser_sources),
                style = NovaSerifDisplay,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(Modifier.height(NovaSpacing.xs))
            Text(
                text = stringResource(R.string.browser_sources_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = novaTextSecondary()
            )
            Spacer(Modifier.height(NovaSpacing.md))
            SourceGroup.entries.forEach { group ->
                NovaMicroCaptionText(
                    text = stringResource(group.labelRes),
                    color = novaAccentText()
                )
                Spacer(Modifier.height(NovaSpacing.xs))
                BrowserSources.filter { it.group == group }.forEach { source ->
                    SourceRow(source = source, onOpen = onOpen)
                    Spacer(Modifier.height(NovaSpacing.xs))
                }
                Spacer(Modifier.height(NovaSpacing.sm))
            }
        }
    }
}

@Composable
private fun SourceRow(source: BrowserSource, onOpen: (String) -> Unit) {
    Surface(
        onClick = { onOpen(source.url) },
        shape = RoundedCornerShape(16.dp),
        color = novaCardPedestal(),
        border = BorderStroke(1.dp, novaGhostBorderColor()),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = NovaSpacing.md, vertical = NovaSpacing.sm),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(shape = RoundedCornerShape(12.dp), color = novaClayWell()) {
                Box(Modifier.size(38.dp), contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = source.icon,
                        contentDescription = null,
                        tint = novaPapaya(),
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
            Spacer(Modifier.width(NovaSpacing.md))
            Column(Modifier.weight(1f)) {
                Text(
                    text = stringResource(source.nameRes),
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontWeight = FontWeight.SemiBold
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = source.host.removePrefix("www."),
                    style = MaterialTheme.typography.bodySmall,
                    color = novaTextSecondary(),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = novaTextSecondary(),
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

/** Compact chip used on the new-tab page; opens the source directly. */
@Composable
fun BrowserSourceChip(source: BrowserSource, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = novaClayWell(),
        border = BorderStroke(1.dp, novaGhostBorderColor()),
        modifier = Modifier.heightIn(min = 48.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = NovaSpacing.md, vertical = NovaSpacing.sm),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = source.icon,
                contentDescription = null,
                tint = novaPapaya(),
                modifier = Modifier.size(16.dp)
            )
            Spacer(Modifier.width(NovaSpacing.xs))
            Text(
                text = stringResource(source.nameRes),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
