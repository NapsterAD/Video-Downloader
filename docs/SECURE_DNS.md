# Secure DNS (DoH 1.1.1.1) — Engine Network Layer

NOVA's engine resolves hostnames through **DNS-over-HTTPS** so sites blocked at
the local resolver (ISP/router DNS filtering) still work inside the download
engine. Shipped 2026-11-20.

## Why

Live emulator testing showed hosts like `pornhub.org`, `xvideos.com`,
`eporner.com`, `dailymotion.com`, `tiktok.com` failing with
`net::ERR_NAME_NOT_RESOLVED` / `ping: unknown host` while general internet
worked — a resolver-level block, not a site problem. The browser (WebView)
still uses the system resolver, but every **engine** path now resolves through
DoH first.

## How it works

```
OkHttp request ──► DohDns.lookup(host)
                     │ settings.secureDnsEnabled?  (Settings → NETWORK toggle)
                     │ TTL cache hit? ──► return addresses
                     │
                     ├─ 1.1.1.1 /dns-query  (Cloudflare, JSON API)   ─┐
                     ├─ 8.8.8.8 /resolve    (Google, JSON API)      ─┤ A + AAAA
                     │   (per-provider 60 s cooldown on failure)    ─┘
                     │
                     ├─ answer → cache for record TTL (clamped 30 s … 10 min)
                     └─ no answer ──► Dns.SYSTEM fallback (30 s negative cache)
```

Key properties:

- **No bootstrap deadlock**: the DoH endpoints are **literal IPs**
  (`https://1.1.1.1`, `https://8.8.8.8`), so OkHttp never needs DNS to reach
  the resolver that fixes DNS.
- **Never worse than before**: any DoH failure falls back to the system
  resolver; callers keep the normal `UnknownHostException` semantics.
- **Provider circuit breaker**: a failed endpoint is skipped for 60 s, so one
  blocked DoH provider costs one timeout, not one per lookup.
- **Cache**: positive answers honour the record TTL; misses are negative-cached
  for 30 s to avoid hammering.
- **JSON parsing without a dependency**: `MiniJson` balanced-brace scanner
  (shared with the site parsers) reads the RFC 8484 JSON answer.

## Wiring

| Client | Uses DohDns |
|---|---|
| Engine `OkHttpClient` (`DownloadModule`) — downloads, parallel ranges, `CandidateProber`, `SiteHttp`, playback `NovaHttpDataSource` | ✅ |
| NewPipe extraction client (`NewPipeOkHttpDownloader.extractionClient(dns)`) | ✅ |
| Remote thumbnail loader (installed with the shared client in `NovaApplication`) | ✅ |
| WebView browser | ❌ (system resolver — Android doesn't allow overriding it) |

Settings → **NETWORK → Secure DNS (1.1.1.1)** toggles the feature
(`SettingsDataStore.secureDnsEnabled`, default **on**). Off = system resolver
only, exactly the pre-feature behaviour.

## Privacy note

With Secure DNS on, hostnames are resolved by Cloudflare/Google instead of the
network's resolver — that is the point (encrypted, unblocked lookups), but it
does share the queried hostname with those providers. The toggle exists so the
choice is explicit; nothing else (URLs, cookies, media) is sent to them.

## Tests

`DohDnsTest` (plain JVM + MockWebServer):
- RFC 8484 JSON parse (A/AAAA kept, CNAME/NXDOMAIN dropped);
- provider request shape (`name`, `type`, `Accept: application/dns-json`);
- TTL cache (no provider call inside TTL, refresh after);
- system fallback on failure + negative cache;
- provider cooldown after a failure;
- Settings kill switch (system resolver only);
- first healthy provider wins when the first is down.

## Verification (emulator, 2026-11-20)

System resolver on the test network blocks `pornhub.org` / `xvideos.com` /
`eporner.com` (`ping: unknown host`), and `1.1.1.1:443` / `8.8.8.8:443` are
reachable.

- **DoH resolution proven on-device**:
  `NovaDns: www.pornhub.org -> 66.254.114.41 via cloudflare`;
  thumbnails too: `pix-egi.phncdn.com -> 67.22.52.20, … via cloudflare`.
- **End-to-end proven in a passing window**: the Mindgeek parser fetched the
  real page through the DoH-resolved address —
  `fetch www.pornhub.org/…: 200 headers 1347ms, body 1084294 chars in 707ms` —
  and produced the formats sheet (1080p/720p/480p/240p HLS). Even when the
  WebView could not load (system resolver), the engine path detected formats
  and showed the download FAB.
- **Honest limits seen live**: that network intermittently resets the TLS
  handshake for these SNI names (`SSLHandshakeException: connection closed`
  on all three retries, host `curl` failing the same way). That is
  **SNI-level filtering, not DNS** — out of scope for a DNS resolver; the app
  retries (400 ms / 1.2 s ladder, 18 s budget) and then falls back to the
  browser with honest feedback instead of stalling a grab forever.
- Settings → **NETWORK → Secure DNS (1.1.1.1)** verified on-device
  (`Encrypted DNS lets NOVA resolve sites this network blocks`).

Note: if the network blocks `1.1.1.1:443` / `8.8.8.8:443` too, the resolver
falls back to system DNS — the app then behaves exactly as before.
