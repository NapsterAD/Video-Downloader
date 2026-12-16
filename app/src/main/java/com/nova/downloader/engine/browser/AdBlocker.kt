package com.nova.downloader.engine.browser

import android.content.Context
import android.util.Log
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.File
import java.io.IOException
import java.net.URI
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import java.util.regex.Pattern

/**
 * Offline-first ABP/EasyList network filter.
 *
 * A small built-in host set protects first launch. The official EasyList is
 * cached under app-private storage and refreshed asynchronously every four
 * days; parsing never blocks WebView's interception thread. Network rules,
 * exceptions, domain/third-party constraints and common resource-type options
 * are supported. Cosmetic filters are intentionally ignored because NOVA is a
 * request blocker, not a DOM rewriter.
 */
object AdBlocker {
    private const val EASYLIST_URL = "https://easylist.to/easylist/easylist.txt"
    private const val REFRESH_MS = 4L * 24L * 60L * 60L * 1_000L
    private const val MAX_LIST_BYTES = 10L * 1024L * 1024L
    private const val MAX_RULES = 60_000

    private val initialized = AtomicBoolean(false)
    private val rules = AtomicReference(RuleSet.EMPTY)
    private val executor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "nova-easylist").apply { isDaemon = true }
    }

    private val blockedHosts = setOf(
        "doubleclick.net", "googlesyndication.com", "googleadservices.com",
        "adservice.google.com", "ads.yahoo.com", "amazon-adsystem.com",
        "adnxs.com", "adsrvr.org", "adform.net", "adroll.com",
        "bidswitch.net", "casalemedia.com", "criteo.com", "criteo.net",
        "inmobi.com", "media.net", "moatads.com", "openx.net",
        "pubmatic.com", "rubiconproject.com", "sharethrough.com",
        "smartadserver.com", "smaato.net", "taboola.com", "outbrain.com",
        "mgid.com", "revcontent.com", "zergnet.com", "33across.com",
        "adcolony.com", "applovin.com", "chartboost.com", "startapp.com",
        "unityads.unity3d.com", "vungle.com", "popads.net", "popcash.net",
        "propellerads.com", "propellerpops.com", "adcash.com",
        "scorecardresearch.com", "quantserve.com", "bluekai.com", "krxd.net",
        "demdex.net", "everesttech.net", "adsymptotic.com", "agkn.com",
        "mathtag.com", "turn.com", "rlcdn.com"
    )

    fun initialize(context: Context, client: OkHttpClient) {
        if (!initialized.compareAndSet(false, true)) return
        val cache = File(context.filesDir, "adblock/easylist.txt")
        executor.execute {
            if (cache.isFile) load(cache)
            if (!cache.isFile || System.currentTimeMillis() - cache.lastModified() >= REFRESH_MS) {
                refresh(cache, client)
            }
        }
    }

    /** True when [url] should be replaced with an empty subresource response. */
    fun shouldBlock(url: String, pageUrl: String? = null): Boolean {
        val host = hostOf(url) ?: return false
        if (blockedHosts.any { blocked -> host == blocked || host.endsWith(".$blocked") }) return true
        return rules.get().matches(url, pageUrl)
    }

    internal fun parseForTest(text: String): RuleSet = RuleSet.parse(text)

    private fun load(cache: File) {
        runCatching { cache.readText() }
            .onSuccess { rules.set(RuleSet.parse(it)) }
            .onFailure { Log.w("NovaAdBlock", "EasyList cache parse failed", it) }
    }

    private fun refresh(cache: File, client: OkHttpClient) {
        val request = Request.Builder().url(EASYLIST_URL).build()
        client.newCall(request).enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                Log.w("NovaAdBlock", "EasyList refresh failed", e)
            }

            override fun onResponse(call: Call, response: Response) {
                response.use {
                    if (!it.isSuccessful) return
                    val body = it.body ?: return
                    val declared = body.contentLength()
                    if (declared > MAX_LIST_BYTES) return
                    val text = body.source().readUtf8(MAX_LIST_BYTES)
                    if (!text.startsWith("[Adblock", ignoreCase = true)) return
                    val parsed = RuleSet.parse(text)
                    if (parsed.ruleCount == 0) return
                    rules.set(parsed)
                    runCatching {
                        cache.parentFile?.mkdirs()
                        val temp = File(cache.parentFile, "${cache.name}.tmp")
                        temp.writeText(text)
                        if (!temp.renameTo(cache)) {
                            cache.writeText(text)
                            temp.delete()
                        }
                    }.onFailure { error -> Log.w("NovaAdBlock", "EasyList cache write failed", error) }
                }
            }
        })
    }

    internal class RuleSet private constructor(
        private val blockHosts: Map<String, List<Rule>>,
        private val exceptionHosts: Map<String, List<Rule>>,
        private val blockIndex: Map<String, List<Rule>>,
        private val exceptionIndex: Map<String, List<Rule>>,
        private val unindexedBlocks: List<Rule>,
        private val unindexedExceptions: List<Rule>,
        val ruleCount: Int
    ) {
        fun matches(url: String, pageUrl: String?): Boolean {
            val lower = url.lowercase(Locale.US)
            val requestHost = hostOf(url) ?: return false
            val pageHost = pageUrl?.let(::hostOf)
            val thirdParty = pageHost != null && !sameSite(requestHost, pageHost)
            val type = ResourceType.fromUrl(lower)

            if (matchingRules(exceptionHosts, exceptionIndex, unindexedExceptions, lower, requestHost)
                    .any { it.matches(lower, pageHost, thirdParty, type) }
            ) return false
            return matchingRules(blockHosts, blockIndex, unindexedBlocks, lower, requestHost)
                .any { it.matches(lower, pageHost, thirdParty, type) }
        }

        private fun matchingRules(
            hosts: Map<String, List<Rule>>,
            index: Map<String, List<Rule>>,
            unindexed: List<Rule>,
            url: String,
            host: String
        ): Sequence<Rule> = sequence {
            val seen = HashSet<Rule>()
            var suffix: String? = host
            while (suffix != null) {
                hosts[suffix].orEmpty().forEach { if (seen.add(it)) yield(it) }
                suffix = suffix.substringAfter('.', "").takeIf { it.isNotEmpty() }
            }
            if (url.length >= 5) {
                for (indexInUrl in 0..url.length - 5) {
                    index[url.substring(indexInUrl, indexInUrl + 5)].orEmpty()
                        .forEach { if (seen.add(it)) yield(it) }
                }
            }
            unindexed.forEach { if (seen.add(it)) yield(it) }
        }

        companion object {
            val EMPTY = RuleSet(emptyMap(), emptyMap(), emptyMap(), emptyMap(), emptyList(), emptyList(), 0)

            fun parse(text: String): RuleSet {
                val blockHosts = mutableMapOf<String, MutableList<Rule>>()
                val exceptionHosts = mutableMapOf<String, MutableList<Rule>>()
                val blockIndex = mutableMapOf<String, MutableList<Rule>>()
                val exceptionIndex = mutableMapOf<String, MutableList<Rule>>()
                val unindexedBlocks = mutableListOf<Rule>()
                val unindexedExceptions = mutableListOf<Rule>()
                var count = 0
                text.lineSequence().forEach { raw ->
                    if (count >= MAX_RULES) return@forEach
                    val rule = Rule.parse(raw) ?: return@forEach
                    count++
                    val hostMap = if (rule.exception) exceptionHosts else blockHosts
                    val tokenMap = if (rule.exception) exceptionIndex else blockIndex
                    val unindexed = if (rule.exception) unindexedExceptions else unindexedBlocks
                    if (rule.hostAnchor != null) {
                        hostMap.getOrPut(rule.hostAnchor) { mutableListOf() }.add(rule)
                    } else if (rule.token != null) {
                        tokenMap.getOrPut(rule.token) { mutableListOf() }.add(rule)
                    } else {
                        unindexed += rule
                    }
                }
                return RuleSet(
                    blockHosts, exceptionHosts, blockIndex, exceptionIndex,
                    unindexedBlocks, unindexedExceptions, count
                )
            }
        }
    }

    internal data class Rule(
        val exception: Boolean,
        val regex: Pattern,
        val hostAnchor: String?,
        val token: String?,
        val includeDomains: Set<String>,
        val excludeDomains: Set<String>,
        val thirdParty: Boolean?,
        val includeTypes: Set<ResourceType>,
        val excludeTypes: Set<ResourceType>
    ) {
        fun matches(url: String, pageHost: String?, isThirdParty: Boolean, type: ResourceType): Boolean {
            if (thirdParty != null && thirdParty != isThirdParty) return false
            if (includeTypes.isNotEmpty() && type !in includeTypes) return false
            if (type in excludeTypes) return false
            if (pageHost != null) {
                if (excludeDomains.any { domainMatches(pageHost, it) }) return false
                if (includeDomains.isNotEmpty() && includeDomains.none { domainMatches(pageHost, it) }) return false
            } else if (includeDomains.isNotEmpty()) return false
            return regex.matcher(url).find()
        }

        companion object {
            fun parse(rawLine: String): Rule? {
                var line = rawLine.trim()
                if (line.isEmpty() || line.startsWith("!") || line.startsWith("[") ||
                    line.contains("##") || line.contains("#@#") || line.contains("#$#")
                ) return null
                val exception = line.startsWith("@@")
                if (exception) line = line.removePrefix("@@")
                val optionIndex = line.lastIndexOf('$')
                val optionText = if (optionIndex > 0) line.substring(optionIndex + 1) else ""
                val patternText = if (optionIndex > 0) line.substring(0, optionIndex) else line
                if (patternText.isBlank() || optionText.split(',').any { it == "badfilter" }) return null

                val includeDomains = mutableSetOf<String>()
                val excludeDomains = mutableSetOf<String>()
                val includeTypes = mutableSetOf<ResourceType>()
                val excludeTypes = mutableSetOf<ResourceType>()
                var thirdParty: Boolean? = null
                optionText.split(',').filter { it.isNotBlank() }.forEach { option ->
                    when {
                        option == "third-party" -> thirdParty = true
                        option == "~third-party" -> thirdParty = false
                        option.startsWith("domain=") -> option.removePrefix("domain=").split('|').forEach { domain ->
                            if (domain.startsWith("~")) excludeDomains += domain.drop(1).lowercase(Locale.US)
                            else includeDomains += domain.lowercase(Locale.US)
                        }
                        option.startsWith("~") -> ResourceType.fromOption(option.drop(1))?.let(excludeTypes::add)
                        else -> ResourceType.fromOption(option)?.let(includeTypes::add)
                    }
                }

                val hostAnchor = simpleHostAnchor(patternText)
                val regex = runCatching { Pattern.compile(toRegex(patternText), Pattern.CASE_INSENSITIVE) }.getOrNull()
                    ?: return null
                val longest = TOKEN.findAll(patternText.lowercase(Locale.US))
                    .map { it.value }
                    .filter { it.length >= 5 }
                    .maxByOrNull { it.length }
                return Rule(
                    exception, regex, hostAnchor, longest?.take(5), includeDomains,
                    excludeDomains, thirdParty, includeTypes, excludeTypes
                )
            }

            private fun simpleHostAnchor(pattern: String): String? {
                if (!pattern.startsWith("||")) return null
                val host = pattern.removePrefix("||").substringBefore('^').substringBefore('/').substringBefore('*')
                    .trim('.').lowercase(Locale.US)
                return host.takeIf { it.isNotBlank() && HOST.matches(it) }
            }

            private fun toRegex(pattern: String): String {
                if (pattern.length > 2 && pattern.startsWith('/') && pattern.endsWith('/')) {
                    return pattern.substring(1, pattern.length - 1)
                }
                var source = pattern
                val domainAnchor = source.startsWith("||")
                val startAnchor = !domainAnchor && source.startsWith('|')
                val endAnchor = source.endsWith('|')
                source = source.removePrefix("||").removePrefix("|").removeSuffix("|")
                val out = StringBuilder()
                if (domainAnchor) out.append("^(?:[^:/?#]+:)?(?://)?(?:[^/?#]*\\.)?")
                else if (startAnchor) out.append('^')
                source.forEach { char ->
                    when (char) {
                        '*' -> out.append(".*")
                        '^' -> out.append("(?:[^A-Za-z0-9_.%-]|$)")
                        else -> out.append(Pattern.quote(char.toString()))
                    }
                }
                if (endAnchor) out.append('$')
                return out.toString()
            }

            private val TOKEN = Regex("[a-z0-9%]{3,}")
            private val HOST = Regex("^[a-z0-9.-]+$")
        }
    }

    internal enum class ResourceType {
        SCRIPT, IMAGE, STYLESHEET, MEDIA, FONT, DOCUMENT, OTHER;

        companion object {
            fun fromOption(value: String): ResourceType? = when (value) {
                "script" -> SCRIPT
                "image" -> IMAGE
                "stylesheet" -> STYLESHEET
                "media", "object" -> MEDIA
                "font" -> FONT
                "document", "subdocument" -> DOCUMENT
                "xmlhttprequest", "ping", "websocket", "other" -> OTHER
                else -> null
            }

            fun fromUrl(url: String): ResourceType = when {
                Regex("\\.(?:js|mjs)(?:[?#]|$)").containsMatchIn(url) -> SCRIPT
                Regex("\\.(?:png|jpe?g|gif|webp|svg|avif)(?:[?#]|$)").containsMatchIn(url) -> IMAGE
                Regex("\\.css(?:[?#]|$)").containsMatchIn(url) -> STYLESHEET
                Regex("\\.(?:mp4|webm|m3u8|mpd|mp3|m4a|aac|ogg)(?:[?#]|$)").containsMatchIn(url) -> MEDIA
                Regex("\\.(?:woff2?|ttf|otf)(?:[?#]|$)").containsMatchIn(url) -> FONT
                else -> OTHER
            }
        }
    }

    private fun hostOf(url: String): String? = runCatching { URI(url).host }
        .getOrNull()?.lowercase(Locale.US)

    private fun sameSite(first: String, second: String): Boolean =
        domainMatches(first, second) || domainMatches(second, first)

    private fun domainMatches(host: String, domain: String): Boolean =
        host == domain || host.endsWith(".$domain")
}
