package com.nova.downloader.navigation

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nova.downloader.R
import com.nova.downloader.core.common.UrlValidator
import com.nova.downloader.core.designsystem.LocalReduceMotion
import com.nova.downloader.core.designsystem.NovaSpacing
import com.nova.downloader.core.designsystem.novaPapayaFill
import com.nova.downloader.core.designsystem.novaPapayaInk
import kotlinx.coroutines.delay

/**
 * Live feedback for the link-grab pipeline ("paste a link → download"). Matches
 * the clipboard banner's language: a tonal primaryContainer surface, a soft
 * circular anchor (spinner while resolving, check-mark once started) and one
 * clear action. [Started] is honest about what began: the queue is the truth,
 * the banner is only the receipt.
 */
@Composable
fun LinkGrabBanner(
    state: LinkGrabState,
    onViewDownloads: () -> Unit,
    onFinished: () -> Unit,
    modifier: Modifier = Modifier
) {
    val reduceMotion = LocalReduceMotion.current
    AnimatedVisibility(
        visible = state != LinkGrabState.Idle,
        enter = if (reduceMotion) EnterTransition.None else expandVertically() + fadeIn(),
        exit = if (reduceMotion) ExitTransition.None else shrinkVertically() + fadeOut()
    ) {
        when (val active = state) {
            is LinkGrabState.Resolving -> GrabSurface(
                anchor = { colors ->
                    CircularProgressIndicator(
                        strokeWidth = 2.5.dp,
                        color = colors,
                        modifier = Modifier.size(20.dp)
                    )
                },
                title = stringResource(R.string.link_grab_resolving),
                subtitle = UrlValidator.displayUrl(active.url),
                action = null,
                modifier = modifier
            )
            is LinkGrabState.Started -> {
                // Success receipts do not linger: auto-clear after a beat,
                // exactly like the Library's status banners.
                LaunchedEffect(active) {
                    delay(4_000L)
                    onFinished()
                }
                GrabSurface(
                    anchor = { tint ->
                        Icon(
                            imageVector = Icons.Rounded.DownloadDone,
                            contentDescription = null,
                            tint = tint,
                            modifier = Modifier.size(20.dp)
                        )
                    },
                    title = stringResource(R.string.link_grab_started),
                    subtitle = active.title,
                    action = {
                        Button(
                            onClick = onViewDownloads,
                            shape = MaterialTheme.shapes.small,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = novaPapayaFill(),
                                contentColor = novaPapayaInk()
                            ),
                            contentPadding = PaddingValues(
                                horizontal = NovaSpacing.lg,
                                vertical = NovaSpacing.sm
                            )
                        ) {
                            Text(
                                text = stringResource(R.string.link_grab_view),
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 1
                            )
                        }
                    },
                    modifier = modifier
                )
            }
            is LinkGrabState.Failed -> {
                // The server definitively rejected the link: say so once, in
                // the error role, and get out of the way. No retry theatre.
                LaunchedEffect(active) {
                    delay(6_000L)
                    onFinished()
                }
                GrabSurface(
                    anchor = { tint ->
                        Icon(
                            imageVector = Icons.Rounded.LinkOff,
                            contentDescription = null,
                            tint = tint,
                            modifier = Modifier.size(20.dp)
                        )
                    },
                    // code 0 is the resolver timeout (offline / no route):
                    // show a connection message, not "HTTP 0".
                    title = if (active.code == 0) {
                        stringResource(R.string.link_grab_offline)
                    } else {
                        stringResource(R.string.link_grab_failed, active.code)
                    },
                    subtitle = stringResource(
                        if (active.code == 0) R.string.link_grab_offline_hint
                        else R.string.link_grab_failed_hint
                    ),
                    action = null,
                    modifier = modifier,
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer
                )
            }
            LinkGrabState.Idle -> Unit
        }
    }
}

@Composable
private fun GrabSurface(
    anchor: @Composable (anchorTint: androidx.compose.ui.graphics.Color) -> Unit,
    title: String,
    subtitle: String,
    action: (@Composable () -> Unit)?,
    modifier: Modifier = Modifier,
    containerColor: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.primaryContainer,
    contentColor: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.onPrimaryContainer
) {
    Surface(
        shape = MaterialTheme.shapes.large,
        color = containerColor,
        tonalElevation = 2.dp,
        shadowElevation = 6.dp,
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            Modifier.padding(horizontal = NovaSpacing.md, vertical = NovaSpacing.sm),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(NovaSpacing.md)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .background(contentColor.copy(alpha = 0.16f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                anchor(contentColor)
            }
            Column(Modifier.weight(1f)) {
                // At 200% "Couldn't reach this link / Check your connection
                // and try again." was cut to "Couldn't reach thi…" and
                // "Check your connecti…" on one line each.
                val largeText = LocalDensity.current.fontScale > 1.4f
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = contentColor,
                    maxLines = if (largeText) 2 else 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (subtitle.isNotBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = contentColor.copy(alpha = 0.75f),
                        maxLines = if (largeText) 3 else 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            action?.invoke()
        }
    }
}
