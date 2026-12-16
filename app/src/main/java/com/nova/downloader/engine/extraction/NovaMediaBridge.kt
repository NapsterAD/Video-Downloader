package com.nova.downloader.engine.extraction

import android.webkit.JavascriptInterface
import com.nova.downloader.core.common.MediaRequestReplay
import com.nova.downloader.core.common.UrlValidator
import com.nova.downloader.core.model.MediaRequestData
import org.json.JSONArray
import org.json.JSONObject

/**
 * One media URL reported by the page, with the response evidence the page
 * observed for it.
 *
 * [mimeType] is set when the page actually saw a `Content-Type` (a fetch/XHR
 * response or a player library call). [declaredType] carries the DOM-declared
 * type (`<source type="...">` / element type attribute) when present. Both are
 * evidence, not promises: the native side still validates the URL, and a segment
 * URL is rejected even if the page claims it is video.
 */
data class MediaObservation(
    val url: String,
    val mimeType: String? = null,
    val declaredType: String? = null,
    /** DOM/player/structured-data evidence even when the URL has no suffix. */
    val trusted: Boolean = false,
    /** Exact request contract for POST/custom-header backed responses. */
    val requestData: MediaRequestData? = null,
    /** Page/video title captured beside the request (OG → Twitter → DOM). */
    val pageTitle: String? = null,
    /** Exact response total from Content-Length or Content-Range, when visible. */
    val sizeBytes: Long? = null,
    /** The URL was re-observed from the media element that actually started playing. */
    val activePlayback: Boolean = false
)

/** Page-level signals used to disambiguate feeds and pages with many players. */
sealed interface BrowserMediaEvent {
    /** The document currently contains [count] video/audio elements. */
    data class Inventory(val count: Int, val frameId: String = "main") : BrowserMediaEvent

    /** A real `playing` event fired for one media element. */
    data class PlaybackStarted(
        val count: Int,
        val sourceUrl: String?,
        val title: String?,
        val durationSec: Long = 0L,
        val posterUrl: String? = null
    ) : BrowserMediaEvent
}

sealed interface MseRecordingEvent {
    data class Detected(val mimeType: String?) : MseRecordingEvent
    data class Started(val id: String, val mimeType: String) : MseRecordingEvent
    data class Chunk(val id: String, val base64: String) : MseRecordingEvent
    data class Finished(val id: String) : MseRecordingEvent
    data class Failed(val id: String?, val reason: String) : MseRecordingEvent
}

/**
 * Narrow JavaScript bridge for media detection.
 *
 * It exposes exactly one method that accepts a JSON array. Each entry is
 * either a URL string (legacy) or `{"u": "<url>", "m": "<content-type>",
 * "t": "<source type>", "p": "<page title>"}`. The bridge never evaluates page-provided code,
 * returns no data to the page, and rejects non-http(s) URLs and oversized
 * payloads. No generic native functionality is exposed to untrusted websites —
 * [PageDetectionScript] only *reports* observations.
 */
class NovaMediaBridge(
    private val onRecording: (MseRecordingEvent) -> Unit = {},
    private val onBrowserMediaEvent: (BrowserMediaEvent) -> Unit = {},
    private val onMedia: (List<MediaObservation>) -> Unit
) {

    @JavascriptInterface
    fun report(json: String) {
        if (json.isBlank() || json.length > MAX_JSON_LENGTH) return
        try {
            val trimmed = json.trimStart()
            if (trimmed.startsWith('{')) {
                parseBrowserMediaEvent(JSONObject(trimmed))?.let(onBrowserMediaEvent)
                    ?: parseControl(JSONObject(trimmed))?.let(onRecording)
                return
            }
            val array = JSONArray(trimmed)
            val observations = mutableListOf<MediaObservation>()
            for (index in 0 until minOf(array.length(), MAX_URLS)) {
                val item = array.opt(index)
                val url: String
                val mime: String?
                val declaredType: String?
                val trusted: Boolean
                val requestData: MediaRequestData?
                val pageTitle: String?
                val sizeBytes: Long?
                val activePlayback: Boolean
                when (item) {
                    is JSONObject -> {
                        url = item.optString("u", "")
                        mime = item.optString("m", "").takeIf { it.isNotBlank() }
                        declaredType = item.optString("t", "").takeIf { it.isNotBlank() }
                        trusted = item.optBoolean("x", false)
                        val rawHeaders = item.optJSONObject("h")
                        val headers = buildMap {
                            rawHeaders?.keys()?.forEach { name ->
                                rawHeaders.optString(name, "")
                                    .takeIf { it.isNotBlank() }
                                    ?.let { put(name, it) }
                            }
                        }
                        requestData = MediaRequestReplay.sanitize(
                            MediaRequestData(
                                method = item.optString("q", "GET"),
                                body = item.optString("b", "").takeIf { it.isNotEmpty() },
                                headers = headers
                            )
                        )
                        pageTitle = item.optString("p", "")
                            .filterNot { it.isISOControl() }
                            .trim()
                            .take(MAX_TITLE_LENGTH)
                            .takeIf { it.isNotBlank() }
                        sizeBytes = item.optLong("n", -1L).takeIf { it > 0L }
                        activePlayback = item.optBoolean("a", false)
                    }
                    is String -> {
                        url = item
                        mime = null
                        declaredType = null
                        trusted = false
                        requestData = null
                        pageTitle = null
                        sizeBytes = null
                        activePlayback = false
                    }
                    else -> continue
                }
                if (url.length > MAX_URL_LENGTH || !UrlValidator.isSafe(url)) continue
                observations.add(
                    MediaObservation(
                        url = url,
                        mimeType = mime?.take(MAX_MIME_LENGTH)?.takeIf { it.contains('/') },
                        declaredType = declaredType?.take(MAX_MIME_LENGTH)?.takeIf { it.contains('/') },
                        trusted = trusted,
                        requestData = requestData,
                        pageTitle = pageTitle,
                        sizeBytes = sizeBytes,
                        activePlayback = activePlayback
                    )
                )
            }
            if (observations.isNotEmpty()) onMedia(observations)
        } catch (@Suppress("TooGenericExceptionCaught") ignored: Throwable) {
            // Malformed page input is ignored; never propagated into the app.
        }
    }

    private fun parseBrowserMediaEvent(json: JSONObject): BrowserMediaEvent? {
        val count = json.optInt("count", 0).coerceIn(0, MAX_MEDIA_ELEMENTS)
        return when (json.optString("kind", "")) {
            "media-inventory" -> BrowserMediaEvent.Inventory(
                count,
                json.optString("frame", "main")
                    .filter { it.isLetterOrDigit() || it == '-' || it == '_' }
                    .take(64)
                    .ifBlank { "main" }
            )
            "playback-start" -> BrowserMediaEvent.PlaybackStarted(
                count = count,
                sourceUrl = json.optString("src", "")
                    .take(MAX_URL_LENGTH)
                    .takeIf { UrlValidator.isSafe(it) },
                title = json.optString("title", "")
                    .filterNot { it.isISOControl() }
                    .trim()
                    .take(MAX_TITLE_LENGTH)
                    .takeIf { it.isNotBlank() },
                durationSec = json.optDouble("duration", 0.0)
                    .takeIf { it.isFinite() && it > 0.0 }
                    ?.toLong()
                    ?.coerceIn(0L, MAX_DURATION_SECONDS)
                    ?: 0L,
                posterUrl = json.optString("poster", "")
                    .take(MAX_URL_LENGTH)
                    .takeIf { UrlValidator.isSafe(it) }
            )
            else -> null
        }
    }

    private fun parseControl(json: JSONObject): MseRecordingEvent? {
        val kind = json.optString("kind", "")
        val id = json.optString("id", "").takeIf { RECORDING_ID.matches(it) }
        return when (kind) {
            "mse-detected" -> MseRecordingEvent.Detected(
                json.optString("mime", "").take(MAX_MIME_LENGTH).takeIf { it.contains('/') }
            )
            "record-start" -> MseRecordingEvent.Started(
                id ?: return null,
                json.optString("mime", "video/webm").take(MAX_MIME_LENGTH)
            )
            "record-chunk" -> MseRecordingEvent.Chunk(
                id ?: return null,
                json.optString("data", "").takeIf { it.length <= MAX_RECORDING_CHARS } ?: return null
            )
            "record-end" -> MseRecordingEvent.Finished(id ?: return null)
            "record-error" -> MseRecordingEvent.Failed(
                id,
                json.optString("message", "Recording failed").take(256)
            )
            else -> null
        }
    }

    private companion object {
        const val MAX_JSON_LENGTH = 128_000
        const val MAX_URLS = 50
        const val MAX_URL_LENGTH = 2_000
        const val MAX_MIME_LENGTH = 128
        const val MAX_TITLE_LENGTH = 256
        const val MAX_MEDIA_ELEMENTS = 100
        const val MAX_RECORDING_CHARS = 70_000
        const val MAX_DURATION_SECONDS = 7L * 24 * 60 * 60
        val RECORDING_ID = Regex("^[A-Za-z0-9_-]{1,64}$")
    }
}

/**
 * Injected into every page **at document start** (via
 * `WebViewCompat.addDocumentStartJavaScript`) and again on page finish as a
 * rescan. Six observation layers:
 *
 *  1. **DOM** — `<video>/<audio>/<source>` (also ones inserted later via
 *     MutationObserver, `src` setter hook and `play()` hook), plain
 *     `<a href>` links to media files and Open Graph / twitter hints.
 *  2. **Data** — inline JSON (`application/json`, `ld+json`, SPA bootstrap
 *     blobs) and `fetch`/XHR response bodies scanned for media URLs, with
 *     `\/`, `\uXXXX` and `&amp;` unescaping — this is how Instagram, Facebook
 *     and X keep their playable URLs inside JSON that never appears in the DOM.
 *  3. **Response headers** — a `fetch`/XHR response whose `Content-Type` is
 *     `video/…`, `audio/…` or an adaptive manifest is itself a candidate even
 *     when the URL has no media extension. This is SnapTube's single sharpest
 *     trick (decode: docs/SNAPTUBE_SNIFFER_ROUND2_DECODE.md §1b).
 *  4. **Player libraries** — `Hls.js.loadSource`, Shaka `Player.load` and
 *     Video.js `Player.src` are wrapped as they appear. Those calls carry the
 *     manifest URL even when it is fetched by a worker outside our fetch hook.
 *  5. **Resource timing** — `PerformanceObserver` plus a buffered
 *     `performance.getEntriesByType('resource')` sweep catches late-start
 *     media that a pre-roll ad loaded before our hooks.
 *  6. **MSE marker** — `MediaSource.addSourceBuffer` is observed to mark
 *     `window.__novaMse`. A blob-only stream has no downloadable URL; the
 *     marker lets diagnostics distinguish "nothing found" from "segments are
 *     fed to MSE" instead of inventing a fake candidate.
 *
 * Segments (`.ts`, `.m4s`, `/seg-…`, byte-range windows) are dropped at the
 * source: the sheet lists streams, not hundreds of transport chunks.
 *
 * Dedup + batching — batches of at most 12 are flushed to the bridge, which
 * validates every observation. A URL-only report can be enriched once when
 * its response MIME becomes available.
 *
 * The page never learns anything: the bridge only accepts reports. Images are
 * intentionally ignored (NOVA is a video/audio downloader); `data:` sources
 * are dropped, while `blob:`/MSE playback is handled by detection plus an
 * explicit user-controlled recording fallback.
 */
object PageDetectionScript {
    // NOTE: the ${'$'} escapes below keep Kotlin from interpolating the JS
    // regex anchors.
    const val JS: String = """
        (function () {
          if (window.__novaSniffer) { window.__novaRescan && window.__novaRescan(); return; }
          window.__novaSniffer = true;

          // Best-effort media title for the download sheet. Social metadata
          // usually names the video itself, while document.title often carries
          // a site suffix ("… | Home"). An HLS manifest carries no title, so
          // this DOM read is the only source for the real name.
          window.__novaMediaTitle = function () {
            try {
              function meta(sel) {
                try {
                  var el = document.querySelector(sel);
                  var v = el && (el.getAttribute('content') || el.getAttribute('value'));
                  return v && typeof v === 'string' ? v.trim() : '';
                } catch (e) { return ''; }
              }
              var t = meta('meta[property="og:title"]') ||
                      meta('meta[name="og:title"]') ||
                      meta('meta[name="twitter:title"]') ||
                      meta('meta[property="twitter:title"]') ||
                      meta('meta[itemprop="name"]');
              if (t) return t;
              try {
                var v = document.querySelector('video[title]');
                if (v && v.getAttribute('title')) return ('' + v.getAttribute('title')).trim();
                var a = document.querySelector('video[aria-label]');
                if (a && a.getAttribute('aria-label')) return ('' + a.getAttribute('aria-label')).trim();
              } catch (e) {}
              try {
                var h = document.querySelector('h1');
                var ht = h && h.textContent ? ('' + h.textContent).replace(/\s+/g, ' ').trim() : '';
                if (ht && ht.length <= 180) return ht;
              } catch (e) {}
              return (document.title || '').trim();
            } catch (e) { return ''; }
          };

          var seen = Object.create(null);
          // SnapTube-style burst window: same absolute URL re-reported inside
          // 100 ms is a re-injection burst, not a new candidate.
          var lastAt = Object.create(null);
          var pending = [];
          var flushTimer = null;
          var tracked = 0;
          var MAX_TOTAL = 500;
          var playbackSerial = 0;
          var lastInventoryCount = -1;
          var frameId = 'f-' + Math.random().toString(36).slice(2, 12);

          var MEDIA_EXT = /\.(mp4|m4v|webm|mkv|mov|flv|ogv|avi|mpeg|mpg|3gp|mp3|m4a|aac|ogg|opus|wav|flac|m3u8|m3u|mpd)(\?|${'$'})/i;
          var SEGMENT_EXT = /\.(ts|m4s|cmfv|cmfa|cmft)(\?|${'$'})/i;
          var JSON_URL = /https?:\/\/[^"'\s<>\\]+?\.(mp4|m4v|webm|mkv|mov|flv|ogv|avi|mpeg|mpg|3gp|mp3|m4a|aac|ogg|opus|wav|flac|m3u8|m3u|mpd)(\?[^"'\s<>\\]*)?/gi;

          function isSegmentUrl(u) {
            try {
              var p = new URL(u, document.baseURI);
              if (SEGMENT_EXT.test(p.pathname)) return true;
              var path = p.pathname.toLowerCase();
              if (/\/(seg|segment|chunk|frag|init)[-_]/.test(path)) return true;
              if (path.indexOf('/init.') >= 0) return true;
              var q = (p.search || '').toLowerCase();
              if (q.indexOf('range=') >= 0 || q.indexOf('bytestart=') >= 0 ||
                  q.indexOf('byteend=') >= 0) return true;
              if (/\.aac${'$'}/.test(path) &&
                  (q.indexOf('seg=') >= 0 || q.indexOf('segment=') >= 0 ||
                   q.indexOf('sq=') >= 0)) return true;
            } catch (e) {}
            return false;
          }

          function sendBatch(batch) {
            try {
              var payload = JSON.stringify(batch);
              if (window.NovaMediaPort && window.NovaMediaPort.postMessage) {
                window.NovaMediaPort.postMessage(payload);
                return;
              }
              if (window.NovaMediaBridge && window.NovaMediaBridge.report) {
                window.NovaMediaBridge.report(payload);
              }
            } catch (e) {}
          }

          function sendControl(message) {
            try {
              var payload = JSON.stringify(message);
              if (window.NovaMediaPort && window.NovaMediaPort.postMessage) {
                window.NovaMediaPort.postMessage(payload);
                return;
              }
              if (window.NovaMediaBridge && window.NovaMediaBridge.report) {
                window.NovaMediaBridge.report(payload);
              }
            } catch (e) {}
          }

          function flush() {
            flushTimer = null;
            try {
              if (!pending.length) return;
              // 12 × 2 000-char URLs keeps each media batch comfortably bounded.
              var batch = pending.splice(0, 12);
              sendBatch(batch);
              if (pending.length) {
                if (!flushTimer) flushTimer = setTimeout(flush, 50);
              }
            } catch (e) {}
          }

          function post(url, trust, mime, declaredType, requestMeta, activePlayback, total) {
            try {
              if (!url || typeof url !== 'string') return;
              if (tracked >= MAX_TOTAL) return;
              if (url.indexOf('data:') === 0 || url.indexOf('blob:') === 0 ||
                  url.indexOf('javascript:') === 0) return;
              var abs;
              try { abs = new URL(url, document.baseURI).href; } catch (e) { return; }
              if (abs.indexOf('http') !== 0 && abs.indexOf('https://') !== 0) return;
              if (isSegmentUrl(abs)) return;
              var explicitType = (!declaredType || declaredType === true) ? '' : ('' + declaredType);
              var trusted = trust || !!explicitType;
              if (!trusted && !MEDIA_EXT.test(abs)) return;
              var method = requestMeta && requestMeta.q ? requestMeta.q : 'GET';
              var evidence = (mime || '') + '|' + explicitType + '|' + method + '|' +
                             (total > 0 ? total : '');
              var requestSignature = '';
              try { requestSignature = requestMeta ? JSON.stringify(requestMeta) : ''; } catch (e) {}
              var mediaTitle = '';
              try {
                mediaTitle = window.__novaMediaTitle ? window.__novaMediaTitle() : '';
                if (mediaTitle && mediaTitle.length > 256) mediaTitle = mediaTitle.substring(0, 256);
              } catch (e) { mediaTitle = ''; }
              var evidenceKey = abs + '\n' + evidence + '\n' + requestSignature + '\n' + mediaTitle;
              // A played element must be allowed to re-report a URL already
              // seen during passive page scanning. The playback serial keeps
              // one active selection distinct without disabling normal dedup.
              if (activePlayback) evidenceKey += '\nactive:' + playbackSerial;
              // Deduplicate the full request identity, not just its URL. APIs
              // commonly reuse one endpoint with different POST bodies/tokens.
              if (seen[evidenceKey]) return;
              var now = Date.now();
              if (evidence === '||GET' && !requestSignature && lastAt[abs] && now - lastAt[abs] < 100) return;
              seen[evidenceKey] = true;
              lastAt[abs] = now;
              tracked++;
              var obj = { u: abs };
              if (mime) obj.m = mime;
              if (explicitType) obj.t = explicitType;
              if (trusted) obj.x = true;
              if (mediaTitle) obj.p = mediaTitle;
              if (total > 0) obj.n = total;
              if (activePlayback) obj.a = true;
              if (requestMeta) {
                if (requestMeta.q && requestMeta.q !== 'GET') obj.q = requestMeta.q;
                if (requestMeta.b) obj.b = requestMeta.b;
                if (requestMeta.h) obj.h = requestMeta.h;
              }
              pending.push(obj);
              if (pending.length >= 12) { flush(); return; }
              if (!flushTimer) flushTimer = setTimeout(flush, 250);
            } catch (e) {}
          }

          function sourceType(el) {
            try {
              if (!el) return '';
              var t = el.getAttribute && el.getAttribute('type');
              return (t && typeof t === 'string') ? t : '';
            } catch (e) { return ''; }
          }

          function mediaCount() {
            try { return document.querySelectorAll('video,audio').length; }
            catch (e) { return 0; }
          }

          function reportInventory() {
            try {
              var count = mediaCount();
              if (count === lastInventoryCount) return;
              lastInventoryCount = count;
              sendControl({ kind: 'media-inventory', count: count, frame: frameId });
            } catch (e) {}
          }

          function elementTitle(el) {
            try {
              var own = (el.getAttribute('title') || el.getAttribute('aria-label') || '').trim();
              if (own) return own.substring(0, 256);
            } catch (e) {}
            try {
              var host = el.closest && el.closest('article,figure,[role="article"],.video,.player');
              var label = host && host.querySelector &&
                host.querySelector('figcaption,h1,h2,h3,[aria-label]');
              var text = label && (label.getAttribute('aria-label') || label.textContent || '');
              text = (text || '').replace(/\s+/g, ' ').trim();
              if (text) return text.substring(0, 256);
            } catch (e) {}
            try { return (window.__novaMediaTitle ? window.__novaMediaTitle() : '').substring(0, 256); }
            catch (e) { return ''; }
          }

          function elementPoster(el) {
            try {
              var own = (el.getAttribute('poster') || '').trim();
              if (/^https?:/i.test(own)) return own.substring(0, 2000);
            } catch (e) {}
            try {
              var meta = document.querySelector(
                'meta[property="og:image"],meta[name="og:image"],meta[name="twitter:image"]'
              );
              var url = meta && (meta.getAttribute('content') || meta.getAttribute('value'));
              if (url) {
                url = new URL(('' + url).trim(), document.baseURI).href;
                if (/^https?:/i.test(url)) return url.substring(0, 2000);
              }
            } catch (e) {}
            return '';
          }

          function playbackStarted(el) {
            try {
              var now = Date.now();
              if (el.__novaLastPlaying && now - el.__novaLastPlaying < 1500) return;
              el.__novaLastPlaying = now;
              playbackSerial++;
              var src = el.currentSrc || el.src || '';
              var duration = Number(el.duration);
              if (!isFinite(duration) || duration <= 0) duration = 0;
              sendControl({
                kind: 'playback-start',
                count: mediaCount(),
                src: /^https?:/i.test(src) ? src : '',
                title: elementTitle(el),
                duration: duration,
                poster: elementPoster(el)
              });
              mediaEl(el, true);
            } catch (e) {}
          }

          function mediaEl(el, activePlayback) {
            try {
              var elType = sourceType(el);
              if (el.currentSrc) post(el.currentSrc, true, null, sourceType(el.currentSource) || elType, null, activePlayback);
              if (el.src) post(el.src, true, null, elType, null, activePlayback);
              var sources = el.querySelectorAll('source');
              for (var i = 0; i < sources.length; i++) {
                var st = sourceType(sources[i]);
                if (sources[i].src) post(sources[i].src, true, null, st || elType, null, activePlayback);
              }
              if (!el.__novaHooked) {
                el.__novaHooked = true;
                ['play', 'playing', 'loadedmetadata', 'loadeddata', 'durationchange'].forEach(function (ev) {
                  el.addEventListener(ev, function () {
                    if (ev === 'play') {
                      el.__novaPendingSelection = true;
                      mediaEl(el, false);
                    } else if (ev === 'playing' && el.__novaPendingSelection) {
                      el.__novaPendingSelection = false;
                      playbackStarted(el);
                    } else {
                      mediaEl(el, false);
                    }
                  }, true);
                });
              }
            } catch (e) {}
          }

          var STRUCTURED_MEDIA_KEYS = /^(contenturl|content_url|videourl|video_url|streamurl|stream_url|playbackurl|playback_url|manifesturl|manifest_url|hlsurl|hls_url|dashurl|dash_url|file)${'$'}/i;
          var GENERIC_MEDIA_KEYS = /^(src|source|url)${'$'}/i;
          function structuredType(obj) {
            try {
              var t = obj && (obj.mimeType || obj.mime_type || obj.contentType ||
                    obj.content_type || obj.encodingFormat || obj.type);
              return (typeof t === 'string' && /^(video|audio)\/|mpegurl|dash\+xml|application\/mp4/i.test(t)) ? t : '';
            } catch (e) { return ''; }
          }
          function looksLikeResolvableUrl(value) {
            return typeof value === 'string' && value.length < 2000 &&
              (/^https?:\/\//i.test(value) || /^\/\//.test(value) || /^\//.test(value) ||
               (value.indexOf('/') >= 0 && value.indexOf(' ') < 0));
          }
          function scanStructured(value, depth, budget, parentKey, inheritedType) {
            try {
              if (depth > 12 || budget.n++ > 1200 || value == null) return;
              if (Array.isArray(value)) {
                for (var i = 0; i < value.length && i < 100; i++) {
                  var child = value[i];
                  if (typeof child === 'string' && STRUCTURED_MEDIA_KEYS.test(parentKey || '') && looksLikeResolvableUrl(child)) {
                    post(child, true, null, inheritedType || '');
                  } else scanStructured(child, depth + 1, budget, parentKey, inheritedType);
                }
                return;
              }
              if (typeof value !== 'object') return;
              var type = structuredType(value) || inheritedType || '';
              var keys = Object.keys(value);
              for (var k = 0; k < keys.length && k < 100; k++) {
                var key = keys[k], childValue = value[key];
                if (typeof childValue === 'string' && looksLikeResolvableUrl(childValue)) {
                  var strong = STRUCTURED_MEDIA_KEYS.test(key);
                  var generic = GENERIC_MEDIA_KEYS.test(key) && (!!type || MEDIA_EXT.test(childValue));
                  if (strong || generic) post(childValue, true, null, type);
                }
                if (childValue && typeof childValue === 'object') {
                  scanStructured(childValue, depth + 1, budget, key, type);
                }
              }
            } catch (e) {}
          }

          // Media URLs carried inside JSON: GraphQL/XHR responses and inline
          // data blobs. Known media keys are parsed even when the URL is
          // extensionless; the regex fallback still handles JS bootstrap text.
          function scanText(text) {
            try {
              if (!text || typeof text !== 'string' || text.length > 8000000) return;
              var s = text.replace(/\\\//g, '/')
                          .replace(/\\u([0-9a-fA-F]{4})/g, function (_, h) {
                            return String.fromCharCode(parseInt(h, 16));
                          })
                          .replace(/&amp;/g, '&');
              var first = s.trim().charAt(0);
              if ((first === '{' || first === '[') && s.length <= 2000000) {
                try { scanStructured(JSON.parse(s), 0, { n: 0 }, '', ''); } catch (e) {}
              }
              if (s.indexOf('.mp4') < 0 && s.indexOf('.m3u8') < 0 &&
                  s.indexOf('.mpd') < 0 && s.indexOf('.webm') < 0 &&
                  s.indexOf('.mp3') < 0 && s.indexOf('.m4a') < 0) return;
              JSON_URL.lastIndex = 0;
              var m, n = 0;
              while ((m = JSON_URL.exec(s)) && n < 80) {
                n++;
                post(m[0], true);
              }
            } catch (e) {}
          }

          function bytesTotal(r) {
            try {
              var cr = r.headers && r.headers.get('content-range');
              if (cr) { var m = /\/(\d+)/.exec(cr); if (m) return parseInt(m[1], 10); }
              var cl = r.headers && r.headers.get('content-length');
              if (cl) return parseInt(cl, 10);
            } catch (e) {}
            return -1;
          }
          function ctIsManifest(ct) {
            return /mpegurl|dash\+xml|vnd\.ms-sstr/i.test(ct);
          }
          function ctIsMedia(ct) {
            return /^(video|audio)\//i.test(ct) ||
                   /application\/mp4/i.test(ct) || ctIsManifest(ct);
          }
          function ctIsOctet(ct) { return /application\/octet-stream/i.test(ct); }
          function sniffableByUrl(u) {
            try { return MEDIA_EXT.test(new URL(u, document.baseURI).pathname); }
            catch (e) { return MEDIA_EXT.test(u); }
          }
          function allowedRequestHeaders(raw) {
            var out = {};
            try {
              if (!raw) return out;
              var headers = new Headers(raw);
              headers.forEach(function (value, name) {
                var n = (name || '').toLowerCase();
                if (n === 'authorization' || n === 'content-type' || n === 'accept' ||
                    n === 'x-requested-with' || n.indexOf('x-') === 0) {
                  if (name.length <= 64 && value.length <= 2048 && Object.keys(out).length < 16) {
                    out[name] = value;
                  }
                }
              });
            } catch (e) {}
            return out;
          }
          function hasOwnValues(obj) {
            try { return obj && Object.keys(obj).length > 0; } catch (e) { return false; }
          }
          function buildFetchMeta(input, init) {
            try {
              var method = ((init && init.method) || (input && input.method) || 'GET').toUpperCase();
              var headers = allowedRequestHeaders(input && input.headers);
              var override = allowedRequestHeaders(init && init.headers);
              Object.keys(override).forEach(function (key) { headers[key] = override[key]; });
              var meta = { q: method };
              if (hasOwnValues(headers)) meta.h = headers;
              var body = init && init.body;
              if (typeof body === 'string') {
                if (body.length <= 65536) meta.b = body;
                return Promise.resolve(meta);
              }
              if (typeof URLSearchParams !== 'undefined' && body instanceof URLSearchParams) {
                var encoded = body.toString();
                if (encoded.length <= 65536) meta.b = encoded;
                return Promise.resolve(meta);
              }
              if (method !== 'GET' && method !== 'HEAD' && input && typeof input.clone === 'function') {
                return input.clone().text().then(function (text) {
                  if (text && text.length <= 65536) meta.b = text;
                  return meta;
                }).catch(function () { return meta; });
              }
              return Promise.resolve(meta);
            } catch (e) { return Promise.resolve({ q: 'GET' }); }
          }
          function usefulRequestMeta(meta) {
            if (!meta) return null;
            return (meta.q && meta.q !== 'GET') || meta.b || hasOwnValues(meta.h) ? meta : null;
          }
          function reportMediaResponse(reqUrl, respUrl, ct, total, requestMeta) {
            try {
              var replay = usefulRequestMeta(requestMeta);
              // A POST/body belongs to the submitted URL, not a redirected
              // response URL. Plain GETs may use the final response URL.
              var candidate = (replay && replay.q !== 'GET') ? (reqUrl || respUrl || '')
                                                             : (respUrl || reqUrl || '');
              if (isSegmentUrl(candidate)) return;
              if (!ctIsMedia(ct) && !(ctIsOctet(ct) && sniffableByUrl(candidate))) return;
              // Small unambiguous media (e.g. a segment) is noisy; size-less is
              // allowed because CDNs often omit Content-Length on 200.
              if (!ctIsManifest(ct) && total > 0 && total < 102400) return;
              post(candidate, true, ct, null, replay, false, total);
            } catch (e) {}
          }

          try {
            var ofetch = window.fetch;
            if (ofetch && !ofetch.__nova) {
              window.fetch = function () {
                var reqUrl = '';
                try {
                  reqUrl = (typeof arguments[0] === 'string') ? arguments[0]
                         : (arguments[0] && arguments[0].url) || '';
                } catch (e) {}
                var metaPromise = buildFetchMeta(arguments[0], arguments[1]);
                var p = ofetch.apply(this, arguments);
                try {
                  p.then(function (r) {
                    metaPromise.then(function (requestMeta) { try {
                      var ct = (r.headers && r.headers.get('content-type')) || '';
                      reportMediaResponse(reqUrl, r.url, ct, bytesTotal(r), requestMeta);
                      if (ct.indexOf('json') >= 0 || ct.indexOf('text') >= 0 ||
                          ct.indexOf('javascript') >= 0) {
                        r.clone().text().then(scanText).catch(function () {});
                      }
                    } catch (e) {} }).catch(function () {});
                  }).catch(function () {});
                } catch (e) {}
                return p;
              };
              window.fetch.__nova = 1;
            }
          } catch (e) {}

          try {
            var oopen = XMLHttpRequest.prototype.open;
            var osend = XMLHttpRequest.prototype.send;
            var osetHeader = XMLHttpRequest.prototype.setRequestHeader;
            if (!osend.__nova) {
              XMLHttpRequest.prototype.open = function (method, url) {
                try {
                  this.__novaUrl = url;
                  this.__novaMethod = (method || 'GET').toUpperCase();
                  this.__novaHeaders = {};
                } catch (e) {}
                return oopen.apply(this, arguments);
              };
              XMLHttpRequest.prototype.setRequestHeader = function (name, value) {
                try {
                  var captured = allowedRequestHeaders([[name, value]]);
                  var self = this;
                  Object.keys(captured).forEach(function (key) { self.__novaHeaders[key] = captured[key]; });
                } catch (e) {}
                return osetHeader.apply(this, arguments);
              };
              XMLHttpRequest.prototype.send = function (body) {
                try {
                  var requestMeta = { q: this.__novaMethod || 'GET' };
                  if (hasOwnValues(this.__novaHeaders)) requestMeta.h = this.__novaHeaders;
                  if (typeof body === 'string' && body.length <= 65536) requestMeta.b = body;
                  else if (typeof URLSearchParams !== 'undefined' && body instanceof URLSearchParams) {
                    var encoded = body.toString();
                    if (encoded.length <= 65536) requestMeta.b = encoded;
                  }
                  this.__novaRequestMeta = requestMeta;
                  this.addEventListener('load', function () {
                    try {
                      var ct = (this.getResponseHeader && this.getResponseHeader('Content-Type')) || '';
                      var total = -1;
                      try {
                        var cr = this.getResponseHeader && this.getResponseHeader('Content-Range');
                        if (cr) { var m = /\/(\d+)/.exec(cr); if (m) total = parseInt(m[1], 10); }
                        if (total < 0) {
                          var cl = this.getResponseHeader && this.getResponseHeader('Content-Length');
                          if (cl) total = parseInt(cl, 10);
                        }
                      } catch (e) {}
                      var respUrl = this.responseURL || this.__novaUrl || '';
                      reportMediaResponse(this.__novaUrl || '', respUrl, ct, total, this.__novaRequestMeta);
                      if (this.responseType === '' || this.responseType === 'text') {
                        scanText(this.responseText);
                      }
                    } catch (e) {}
                  });
                } catch (e) {}
                return osend.apply(this, arguments);
              };
              XMLHttpRequest.prototype.open.__nova = 1;
              XMLHttpRequest.prototype.setRequestHeader.__nova = 1;
              XMLHttpRequest.prototype.send.__nova = 1;
            }
          } catch (e) {}

          // Player libraries loaded after document-start: wrap the method that
          // receives the manifest URL. Poll for the document lifetime because
          // gesture-gated players can initialize much later; wrappers are idempotent.
          function hookPlayerLibraries() {
            try {
              var H = window.Hls;
              if (H && H.prototype && typeof H.prototype.loadSource === 'function' &&
                  !H.prototype.loadSource.__novaLoadSource) {
                var hlsLoad = H.prototype.loadSource;
                H.prototype.loadSource = function (u) {
                  try { post(u, true, 'application/vnd.apple.mpegurl'); } catch (e) {}
                  return hlsLoad.apply(this, arguments);
                };
                H.prototype.loadSource.__novaLoadSource = 1;
              }
            } catch (e) {}
            try {
              var S = window.shaka;
              if (S && S.Player && S.Player.prototype &&
                  typeof S.Player.prototype.load === 'function' &&
                  !S.Player.prototype.load.__novaLoad) {
                var shakaLoad = S.Player.prototype.load;
                S.Player.prototype.load = function (u) {
                  try { if (typeof u === 'string') post(u, true); } catch (e) {}
                  return shakaLoad.apply(this, arguments);
                };
                S.Player.prototype.load.__novaLoad = 1;
              }
            } catch (e) {}
            try {
              var V = window.videojs;
              if (V && V.Player && V.Player.prototype &&
                  typeof V.Player.prototype.src === 'function' &&
                  !V.Player.prototype.src.__novaSrc) {
                var videoSrc = V.Player.prototype.src;
                V.Player.prototype.src = function (source) {
                  try {
                    if (typeof source === 'string') post(source, true);
                    else if (source && typeof source.src === 'string') post(source.src, true, null, source.type || '');
                  } catch (e) {}
                  return videoSrc.apply(this, arguments);
                };
                V.Player.prototype.src.__novaSrc = 1;
              }
            } catch (e) {}
          }
          hookPlayerLibraries();
          // Some players are lazy-loaded only after a user gesture. Keep the
          // idempotent poll alive for the document lifetime, then release it.
          var playerHookTimer = setInterval(hookPlayerLibraries, 1000);

          // MSE/blob streams: observe createObjectURL/addSourceBuffer/
          // appendBuffer, and expose an explicit user-triggered recording
          // fallback. No recording starts until native UI calls the function.
          try {
            if (window.MediaSource && !window.MediaSource.__novaMse) {
              var oAdd = window.MediaSource.prototype.addSourceBuffer;
              if (typeof oAdd === 'function') {
                window.MediaSource.prototype.addSourceBuffer = function (mime) {
                  try {
                    window.__novaMse = true;
                    sendControl({ kind: 'mse-detected', mime: mime || '' });
                  } catch (e) {}
                  var sourceBuffer = oAdd.apply(this, arguments);
                  try {
                    if (sourceBuffer && typeof sourceBuffer.appendBuffer === 'function' && !sourceBuffer.__novaAppend) {
                      var append = sourceBuffer.appendBuffer;
                      sourceBuffer.appendBuffer = function (bytes) {
                        try {
                          window.__novaMse = true;
                          window.__novaMseBytes = (window.__novaMseBytes || 0) +
                            ((bytes && bytes.byteLength) || 0);
                        } catch (e) {}
                        return append.apply(this, arguments);
                      };
                      sourceBuffer.__novaAppend = 1;
                    }
                  } catch (e) {}
                  return sourceBuffer;
                };
                window.MediaSource.prototype.addSourceBuffer.__novaMse = 1;
              }
              window.MediaSource.__novaMse = 1;
            }
          } catch (e) {}

          try {
            if (window.URL && typeof URL.createObjectURL === 'function' && !URL.createObjectURL.__nova) {
              var createObjectURL = URL.createObjectURL;
              URL.createObjectURL = function (object) {
                var value = createObjectURL.apply(this, arguments);
                try {
                  if ((window.MediaSource && object instanceof MediaSource) ||
                      (window.Blob && object instanceof Blob)) {
                    window.__novaMse = true;
                    sendControl({ kind: 'mse-detected', mime: (object && object.type) || '' });
                  }
                } catch (e) {}
                return value;
              };
              URL.createObjectURL.__nova = 1;
            }
          } catch (e) {}

          function bytesToBase64(bytes) {
            var binary = '';
            for (var i = 0; i < bytes.length; i += 8192) {
              var end = Math.min(i + 8192, bytes.length);
              for (var j = i; j < end; j++) binary += String.fromCharCode(bytes[j]);
            }
            return btoa(binary);
          }
          function recorderMime() {
            var choices = [
              'video/webm;codecs=vp9,opus', 'video/webm;codecs=vp8,opus',
              'video/webm', 'audio/webm;codecs=opus', 'audio/webm'
            ];
            for (var i = 0; i < choices.length; i++) {
              try { if (MediaRecorder.isTypeSupported(choices[i])) return choices[i]; } catch (e) {}
            }
            return '';
          }
          window.__novaStartMseRecording = function () {
            try {
              if (window.__novaRecorder && window.__novaRecorder.state !== 'inactive') return false;
              if (typeof MediaRecorder === 'undefined') throw new Error('MediaRecorder unavailable');
              var elements = document.querySelectorAll('video,audio');
              var media = null;
              for (var i = 0; i < elements.length; i++) {
                if (!elements[i].paused && elements[i].readyState >= 2) { media = elements[i]; break; }
              }
              if (!media && elements.length) media = elements[0];
              if (!media) throw new Error('No playable media element');
              var capture = media.captureStream || media.mozCaptureStream;
              if (!capture) throw new Error('captureStream unavailable');
              var stream = capture.call(media);
              var mime = recorderMime();
              var recorder = mime ? new MediaRecorder(stream, { mimeType: mime }) : new MediaRecorder(stream);
              var id = 'mse_' + Date.now().toString(36) + '_' + Math.random().toString(36).slice(2, 10);
              var chain = Promise.resolve();
              window.__novaRecorder = recorder;
              window.__novaRecorderId = id;
              recorder.ondataavailable = function (event) {
                if (!event.data || !event.data.size) return;
                chain = chain.then(function () { return event.data.arrayBuffer(); }).then(function (buffer) {
                  var all = new Uint8Array(buffer);
                  for (var offset = 0; offset < all.length; offset += 49152) {
                    var slice = all.subarray(offset, Math.min(offset + 49152, all.length));
                    sendControl({ kind: 'record-chunk', id: id, data: bytesToBase64(slice) });
                  }
                }).catch(function (error) {
                  sendControl({ kind: 'record-error', id: id, message: '' + error });
                });
              };
              recorder.onerror = function (event) {
                sendControl({ kind: 'record-error', id: id, message: '' + ((event && event.error) || 'Recorder error') });
              };
              recorder.onstop = function () {
                chain.then(function () { sendControl({ kind: 'record-end', id: id }); });
              };
              sendControl({ kind: 'record-start', id: id, mime: recorder.mimeType || mime || 'video/webm' });
              recorder.start(1000);
              return true;
            } catch (error) {
              sendControl({ kind: 'record-error', message: '' + error });
              return false;
            }
          };
          window.__novaStopMseRecording = function () {
            try {
              var recorder = window.__novaRecorder;
              if (!recorder || recorder.state === 'inactive') return false;
              recorder.stop();
              return true;
            } catch (error) {
              sendControl({ kind: 'record-error', id: window.__novaRecorderId || '', message: '' + error });
              return false;
            }
          };

          function scanInlineJson() {
            try {
              var nodes = document.querySelectorAll(
                'script[type="application/json"],script[type="application/ld+json"],script[data-sjs],script[data-content-len]'
              );
              for (var i = 0; i < nodes.length; i++) scanText(nodes[i].textContent);
            } catch (e) {}
          }

          // Hook src assignments so SPA players that set src later are caught.
          function hookSrc(proto, scan) {
            try {
              var d = Object.getOwnPropertyDescriptor(proto, 'src');
              if (!d || !d.set) return;
              Object.defineProperty(proto, 'src', {
                configurable: true, enumerable: d.enumerable,
                get: d.get,
                set: function (v) {
                  d.set.call(this, v);
                  try {
                    setTimeout(function (el) { return function () { scan(el); }; }(this), 0);
                  } catch (e) {}
                }
              });
            } catch (e) {}
          }
          hookSrc(HTMLMediaElement.prototype, mediaEl);

          try {
            var play = HTMLMediaElement.prototype.play;
            HTMLMediaElement.prototype.play = function () {
              try { mediaEl(this); } catch (e) {}
              return play.apply(this, arguments);
            };
          } catch (e) {}

          function scanDoc(doc) {
            try {
              var media = doc.querySelectorAll ? doc.querySelectorAll('video,audio') : [];
              for (var i = 0; i < media.length; i++) mediaEl(media[i]);
              if (doc === document) reportInventory();
              // Lazy/player wrappers often keep the real source in data-*
              // until the user presses play. Resolve these through post(),
              // which still applies URL validation, segment filtering and
              // native-side classification.
              var dataNodes = doc.querySelectorAll ? doc.querySelectorAll(
                '[data-video-src],[data-video-url],[data-src],[data-mp4],[data-hls],[data-dash],[data-stream],[data-file]'
              ) : [];
              var dataAttrs = ['data-video-src','data-video-url','data-src','data-mp4','data-hls','data-dash','data-stream','data-file'];
              for (var d = 0; d < dataNodes.length; d++) {
                for (var a = 0; a < dataAttrs.length; a++) {
                  var candidate = dataNodes[d].getAttribute(dataAttrs[a]);
                  if (candidate) post(candidate, true);
                }
              }
              // Plain links to media files (download pages, listings, forums).
              var links = doc.querySelectorAll ? doc.querySelectorAll('a[href]') : [];
              for (var k = 0; k < links.length; k++) {
                var href = links[k].getAttribute('href') || '';
                var path = href.split('?')[0].split('#')[0].toLowerCase();
                if (MEDIA_EXT.test(path)) post(href, true);
              }
            } catch (e) {}
          }

          function scanIframes(root) {
            try {
              var iframes = root.querySelectorAll ? root.querySelectorAll('iframe') : [];
              for (var i = 0; i < iframes.length; i++) {
                try {
                  var d = iframes[i].contentDocument;
                  if (d) scanDoc(d);
                } catch (e) {} // cross-origin: inaccessible, ignore
              }
            } catch (e) {}
          }

          // Resource timing history catches media a pre-roll ad loaded before
          // the observer existed, or a player that bypassed fetch/XHR.
          function sweepResources() {
            try {
              if (!window.performance || !performance.getEntriesByType) return;
              var entries = performance.getEntriesByType('resource');
              for (var i = 0; i < entries.length; i++) {
                var n = entries[i].name || '';
                var initiator = entries[i].initiatorType || '';
                var entryTotal = Number(entries[i].encodedBodySize || entries[i].transferSize || 0);
                if (MEDIA_EXT.test(n) ||
                    ((initiator === 'video' || initiator === 'audio') && n.indexOf('http') === 0)) {
                  post(n, true, null, '', null, false, entryTotal);
                }
              }
            } catch (e) {}
          }

          function scan(root) {
            root = root || document;
            scanDoc(root);
            try {
              // Open Graph / twitter hints often carry the direct media URL.
              var metas = document.querySelectorAll(
                'meta[property="og:video"],meta[property="og:video:url"],meta[property="og:video:secure_url"],meta[name="twitter:player:stream"]'
              );
              for (var j = 0; j < metas.length; j++) {
                var content = metas[j].getAttribute('content');
                if (content && content.indexOf('http') === 0) post(content, true);
              }
            } catch (e) {}
            scanIframes(document);
            sweepResources();
          }

          function installObserver() {
            try {
              if (!document.documentElement) return false;
              var pendingScan = false;
              var mo = new MutationObserver(function () {
                if (pendingScan) return;
                pendingScan = true;
                setTimeout(function () { pendingScan = false; scan(document); }, 400);
              });
              mo.observe(document.documentElement, {
                childList: true, subtree: true, attributes: true,
                attributeFilter: ['src', 'srcset', 'poster']
              });
              return true;
            } catch (e) { return false; }
          }
          if (!installObserver()) {
            document.addEventListener('DOMContentLoaded', installObserver, { once: true });
          }

          try {
            if (typeof PerformanceObserver !== 'undefined') {
              var po = new PerformanceObserver(function (list) {
                try {
                  var entries = list.getEntries();
                  for (var i = 0; i < entries.length; i++) {
                    var n = entries[i].name || '';
                    if (MEDIA_EXT.test(n)) post(n, true);
                  }
                } catch (e) {}
              });
              try { po.observe({ type: 'resource', buffered: true }); }
              catch (e) { po.observe({ entryTypes: ['resource'] }); }
            }
          } catch (e) {}

          try {
            window.addEventListener('pagehide', function () {
              flush();
              try { clearInterval(playerHookTimer); } catch (e) {}
              try {
                if (window.__novaRecorder && window.__novaRecorder.state !== 'inactive') {
                  window.__novaRecorder.stop();
                }
              } catch (e) {}
            });
          } catch (e) {}

          window.__novaRescan = function () {
            // WebView can deliver a document-start bridge message before its
            // native onPageStarted callback clears the previous generation.
            // Force one inventory announcement during the page-finish rescan
            // so reloads cannot lose the multi-player prompt to that race.
            lastInventoryCount = -1;
            scan(document);
            scanInlineJson();
            sweepResources();
            hookPlayerLibraries();
          };
          scan(document);
          scanInlineJson();
          // SPAs render late; rescan twice more.
          setTimeout(function () { scan(document); }, 1500);
          setTimeout(function () { scan(document); scanInlineJson(); }, 4000);
        })();
    """
}
