# External Downloader — Link-Handling Patterns (study only)

Source: `C:\Users\AD\Desktop\downloader` (Python + Node + yt-dlp project). Study of the
**link-dispatch architecture only** — no media files, titles or site-specific content were
opened. This is an approach reference, not code reuse (the project's helper libraries and
yt-dlp are not dependencies NOVA ships).

## How that project routes a pasted link (decoded from code)

```
POST /api/download {url, engine, quality}
        │
        ▼ dispatchJob()
   ┌────┴─────────────────────────────────────────────────────────────┐
   │ 1. forced engine === 'curl_cffi'       → TLS-impersonating fetch │
   │ 2. specific challenge-host in URL      → direct page-regex parse │
   │    (video_url: '*.mp4' + title from JSON-LD, filename sanitized) │
   │ 3. gallery host list OR quality=gallery → gallery-dl engine      │
   │ 4. everything else                     → yt-dlp (1000+ sites)    │
   └───────────────────────────────────────────────────────────────────┘
        │
        ▼ unblock_url() — ISP-blocked domains remapped to mirror domains
        ▼ socket.getaddrinfo monkey-patched → DoH (Cloudflare → Google) with cache
        ▼ progress hooks print PROGRESS:pct|done|total|speed|eta → Node broadcasts to UI
```

Quality tiers are format strings: `bestaudio/best` + MP3-320 postprocess (audio),
`bestvideo[height<=N]+bestaudio/best[height<=N]/best` (1080/720/480), `mp4` merge.
Engine knobs: `concurrent_fragment_downloads=8`, `socket_timeout=25`, `retries=3`,
browser UA, extractor args (per-site player clients / generic impersonation).
Job model: id/url/engine/quality/status/progress/speed/eta/file/title/error + REST status,
cancel, files, delete.

## NOVA comparison — adopt / adapt / avoid

| Pattern | NOVA status | Verdict |
|---|---|---|
| Host-based dispatch + explicit **engine_used** outcome | ✅ `MediaUrlClassifier` → `ExtractorRegistry`; `LinkGrabResolver` returns Direct / Formats / Browser (commit f908b2b) | Parity — keep |
| Direct page-regex resolver with browser-like TLS + JSON-LD title | ✅ NOVA's `PageDetectionScript` (DOM+JSON+XHR/fetch, `\uXXXX` unescape) + `CandidateProber` range probe; `PageContextHeaders` replays cookies/referer | NOVA broader + honest (proves before showing). Do NOT ship browser-impersonation tricks |
| Gallery-engine selection by host list | ❌ | P2 idea: a "gallery" mode for image sets in the options sheet (bounded, no new engine) |
| Quality tiers as real format filters | 🟡 sheet chips are labels; tiers exist in classifier | P1: map quality chips to actual detected `MediaFormat` heights/bitrates (data already in the engine) |
| `concurrent_fragment_downloads=8` | ❌ segments still sequential | **Validates NOVA's P1 segment-concurrency backlog** (planned 3-4, keep it conservative) |
| DoH fallback when DNS is blocked | ⛔ NOVA uses OkHttp/system DNS | Avoid: monkey-patching DNS / mirror-domain remapping is a policy gray area and conflicts with NOVA's honest-UI stance; document as limitation instead |
| Progress protocol (pct/done/total/speed/eta) | ✅ 250 ms throttled `ProgressEmitter` + notification actions | Parity |
| Job model + cancel/status REST | ✅ Room queue + coordinator (pending/finished, pause/resume/cancel/retry) + FGS notification | NOVA stronger (persists across process kill) |
| Filename sanitization + extension probing | ✅ `UrlValidator.safeFileName` + per-worker finalize fallbacks | Parity |

## Net takeaway
That project's strength is **breadth of host coverage** via yt-dlp + per-site bypasses; NOVA's
strength is **verified, persistent, privacy-preserving transfers**. The genuinely useful
ideas for NOVA are (1) explicit engine/quality selection surfaced in the sheet, (2) gallery
mode as an optional bounded feature, and (3) confirmation that parallel fragment downloads
matter — already queued as NOVA's P1 engine gap. Everything involving domain mirrors,
DNS-interception or browser-impersonation bypass stays out by policy.
