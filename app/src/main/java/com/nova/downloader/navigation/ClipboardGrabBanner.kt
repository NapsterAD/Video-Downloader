package com.nova.downloader.navigation

import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nova.downloader.R
import com.nova.downloader.core.common.UrlValidator
import com.nova.downloader.core.designsystem.NovaSpacing
import com.nova.downloader.core.designsystem.novaThumbContainer
import com.nova.downloader.feature.download.RemoteThumbnail

/** Reads the clipboard and returns its http(s) link, or null. */
fun clipboardUrl(context: Context): String? {
    val text = runCatching {
        val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        manager?.primaryClip?.getItemAt(0)?.text?.toString()
    }.getOrNull() ?: return null
    val candidate = text?.trim().orEmpty()
    if (candidate.isEmpty()) return null
    // Shared text may wrap the link; take the first http(s) token.
    val token = candidate.split(Regex("\\s+")).firstOrNull {
        it.startsWith("http://", ignoreCase = true) || it.startsWith("https://", ignoreCase = true)
    } ?: return null
    return token.takeIf { UrlValidator.isSafe(it) }
}

/**
 * Compact "grab the copied link" pill. Shown only on the Home and Browser
 * surfaces when a fresh http(s) link sits in the clipboard; one tap feeds it
 * straight into the link-grab resolver.
 *
 * It used to be a full card with a second full-width CTA, repeated above every
 * destination. On Downloads, Library, Settings and the player that pushed the
 * real content down for a hint the user had already seen. The single row keeps
 * the poster, title, download action and dismissal in ~72dp.
 *
 * A resolved candidate (title/thumbnail) is optional: when present the row
 * shows its poster and title, otherwise it falls back to a tinted link glyph
 * and the display URL. The caller owns dismissal (including the "already
 * dismissed URL" guard), so [onDismiss] stays exactly as before.
 */
@Composable
fun ClipboardGrabBanner(
    url: String,
    onOpen: (String) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    /** Candidate title when one has been resolved; the display URL is the fallback. */
    title: String? = null,
    /** Candidate poster; when blank the tinted link placeholder is used. */
    thumbUrl: String? = null
) {
    val largeText = LocalDensity.current.fontScale > 1.5f
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 2.dp,
        shadowElevation = 4.dp,
        modifier = modifier
            .fillMaxWidth()
            .testTag("clipboard-card")
    ) {
        Row(
            modifier = Modifier.padding(
                start = NovaSpacing.sm,
                end = NovaSpacing.xs,
                top = NovaSpacing.xs,
                bottom = NovaSpacing.xs
            ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(NovaSpacing.sm)
        ) {
            // Poster when known, otherwise the instant tinted placeholder.
            if (!thumbUrl.isNullOrBlank()) {
                RemoteThumbnail(
                    url = thumbUrl,
                    fallbackSeed = url,
                    fallbackIcon = Icons.Rounded.Link,
                    modifier = Modifier
                        .size(44.dp)
                        .clip(MaterialTheme.shapes.small)
                        .testTag("clipboard-thumbnail")
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(MaterialTheme.shapes.small)
                        .background(novaThumbContainer(url))
                        .testTag("clipboard-thumbnail"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Link,
                        contentDescription = stringResource(R.string.clipboard_link_cd),
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
            Row(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 44.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    // Small eyebrow above the actual title/URL.
                    Text(
                        text = stringResource(R.string.clipboard_link_title),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        // At 200% one line cuts the eyebrow and the URL into
                        // fragments; let both wrap and the row grow instead.
                        maxLines = if (largeText) 2 else 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = title?.takeIf { it.isNotBlank() }
                            ?: UrlValidator.displayUrl(url),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = if (largeText) 2 else 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            IconButton(
                onClick = onDismiss,
                modifier = Modifier
                    .size(40.dp)
                    .testTag("clipboard-dismiss")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = stringResource(R.string.clipboard_grab_dismiss),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
            val downloadLabel = stringResource(R.string.action_download)
            Surface(
                onClick = { onOpen(url) },
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier
                    .size(44.dp)
                    .testTag("clipboard-download")
                    .semantics { contentDescription = downloadLabel }
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.Download,
                        contentDescription = null,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
        }
    }
}
