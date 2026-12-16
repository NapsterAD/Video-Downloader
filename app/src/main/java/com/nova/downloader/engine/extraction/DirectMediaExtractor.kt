package com.nova.downloader.engine.extraction

import com.nova.downloader.core.common.UrlValidator
import com.nova.downloader.core.model.MediaFormat

/**
 * Extracts downloadable-looking media URLs from observed DOM/network values and
 * from raw HTML (`<video src>`, `<source src>`). No page is trusted: every URL
 * must be an absolute http(s) URL before it becomes a candidate.
 */
class DirectMediaExtractor : MediaExtractor {

    override val name: String = "direct"

    private val htmlUrlPattern = Regex(
        """(?:src|href)\s*=\s*["']([^"']+)["']""",
        RegexOption.IGNORE_CASE
    )

    override fun extract(context: ExtractionContext): List<MediaFormat> {
        val raw = buildList {
            addAll(context.observedUrls)
            context.html?.let { html ->
                htmlUrlPattern.findAll(html).forEach { add(it.groupValues[1]) }
            }
        }

        return raw.mapNotNull { url ->
            if (!UrlValidator.isSafe(url)) return@mapNotNull null
            val kind = MediaUrlClassifier.classify(url) ?: return@mapNotNull null
            MediaFormat(
                id = "${name}-${MediaUrlClassifier.normalize(url)}",
                label = MediaNames.prettyName(url) ?: kind.label,
                mimeType = kind.mimeType,
                quality = kind.quality,
                url = url
            )
        }
    }
}
