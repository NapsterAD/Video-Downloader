"""Neutral browser-sniffer fixture for NOVA device verification.

Run with ``py -3 docs/testmedia/sniffer_fixture.py``, then expose it to a
connected device with ``adb reverse tcp:8765 tcp:8765`` and open
``http://127.0.0.1:8765/`` in NOVA. No third-party network is used.
"""

from __future__ import annotations

import http.server
import re


PORT = 8765
MEDIA_SIZE = 256 * 1024
MP4 = b"\x00\x00\x00\x18ftypisom\x00\x00\x02\x00isomiso2" + bytes(MEDIA_SIZE - 24)

PAGE = r"""<!doctype html>
<meta charset="utf-8">
<title>NOVA Sniffer Fixture</title>
<h1>NOVA Sniffer Fixture</h1>
<p id="status">booting</p>
<video controls muted src="/media?id=dom"></video>
<!-- Different hostname = cross-origin to the 127.0.0.1 top-level page. -->
<iframe src="http://localhost:8765/frame"></iframe>
<script type="application/ld+json">{"contentUrl":"/media?id=json"}</script>
<script>
Promise.all([
  fetch('/media?id=fetch'),
  fetch('/post-media', {
    method: 'POST',
    headers: {'Content-Type':'application/x-www-form-urlencoded', 'X-Playback-Id':'fixture'},
    body: 'asset=42'
  }),
  fetch('/hls/master'),
  fetch('/dash/manifest')
]).then(function () { document.querySelector('#status').textContent = 'core-ready'; });

if ('serviceWorker' in navigator) {
  navigator.serviceWorker.register('/sw.js').then(function () {
    return navigator.serviceWorker.ready;
  }).then(function () {
    navigator.serviceWorker.controller && navigator.serviceWorker.controller.postMessage('probe');
  });
}

// Proves that player hooks remain alive past the old 15-second cutoff.
setTimeout(function () {
  window.Hls = function () {};
  window.Hls.prototype.loadSource = function () {};
  setTimeout(function () { new window.Hls().loadSource('/hls/delayed'); }, 1500);
}, 16000);

// Marker only: enough to exercise createObjectURL/MSE detection without a codec fixture.
try {
  if (window.MediaSource) URL.createObjectURL(new MediaSource());
} catch (e) {}
</script>
""".encode()

MSE_ONLY = r"""<!doctype html>
<meta charset="utf-8"><title>NOVA MSE Fixture</title>
<h1>NOVA MSE Fixture</h1><p>No direct media URL is exposed.</p>
<script>
try {
  if (window.MediaSource) URL.createObjectURL(new MediaSource());
} catch (e) {}
</script>
""".encode()

SINGLE_MEDIA = r"""<!doctype html>
<meta charset="utf-8">
<meta property="og:title" content="NOVA Single Response Size Fixture">
<meta property="og:image" content="/poster.jpg">
<title>Fixture shell title</title>
<h1>Single media fixture</h1>
<video controls muted src="/media?id=single"></video>
""".encode()

FRAME = b"""<!doctype html><title>Fixture frame</title>
<video muted src="/media?id=iframe"></video>"""

SERVICE_WORKER = r"""self.addEventListener('install', function (event) {
  event.waitUntil(self.skipWaiting());
});
self.addEventListener('activate', function (event) {
  event.waitUntil(self.clients.claim());
});
self.addEventListener('message', function (event) {
  if (event.data === 'probe') {
    event.waitUntil(fetch('/worker-only', {headers:{'Accept':'video/mp4'}}));
  }
});
""".encode()

HLS_MASTER = b"""#EXTM3U
#EXT-X-VERSION:3
#EXT-X-SESSION-DATA:DATA-ID="com.example.video.title",VALUE="NOVA Fixture HLS"
#EXT-X-STREAM-INF:BANDWIDTH=1600000,RESOLUTION=1280x720,CODECS="avc1.4d401f,mp4a.40.2"
/hls/720
"""

HLS_MEDIA = b"""#EXTM3U
#EXT-X-TARGETDURATION:4
#EXT-X-MEDIA-SEQUENCE:0
#EXTINF:4.0,
/segment-0.ts
#EXT-X-ENDLIST
"""

DASH = b"""<?xml version="1.0"?><MPD type="static" mediaPresentationDuration="PT4S"
xmlns="urn:mpeg:dash:schema:mpd:2011"><Period duration="PT4S"><AdaptationSet
mimeType="video/mp4"><Representation id="v" bandwidth="800000" width="640"
height="360"><BaseURL>/media?id=dash</BaseURL></Representation></AdaptationSet>
</Period></MPD>"""


class Handler(http.server.BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"

    def do_GET(self) -> None:
        path = self.path.split("?", 1)[0]
        if path == "/":
            self.send_bytes(PAGE, "text/html; charset=utf-8")
        elif path == "/single":
            self.send_bytes(SINGLE_MEDIA, "text/html; charset=utf-8")
        elif path == "/mse-only":
            self.send_bytes(MSE_ONLY, "text/html; charset=utf-8")
        elif path == "/frame":
            self.send_bytes(FRAME, "text/html; charset=utf-8")
        elif path == "/sw.js":
            self.send_bytes(SERVICE_WORKER, "application/javascript", {"Service-Worker-Allowed": "/"})
        elif path in {"/media", "/worker-only"}:
            self.send_media()
        elif path in {"/hls/master", "/hls/delayed"}:
            self.send_bytes(HLS_MASTER, "application/vnd.apple.mpegurl")
        elif path == "/hls/720":
            self.send_bytes(HLS_MEDIA, "application/vnd.apple.mpegurl")
        elif path == "/dash/manifest":
            self.send_bytes(DASH, "application/dash+xml")
        elif path == "/segment-0.ts":
            self.send_bytes(bytes(188 * 8), "video/mp2t")
        else:
            self.send_error(404)

    def do_POST(self) -> None:
        if self.path.split("?", 1)[0] != "/post-media":
            self.send_error(404)
            return
        length = min(int(self.headers.get("Content-Length", "0")), 65536)
        body = self.rfile.read(length)
        if body != b"asset=42" or self.headers.get("X-Playback-Id") != "fixture":
            self.send_error(403)
            return
        self.send_media(allow_range=False)

    def send_media(self, allow_range: bool = True) -> None:
        start, end, status = 0, len(MP4) - 1, 200
        range_header = self.headers.get("Range") if allow_range else None
        if range_header:
            match = re.fullmatch(r"bytes=(\d+)-(\d*)", range_header)
            if not match:
                self.send_error(400)
                return
            start = int(match.group(1))
            requested_end = int(match.group(2)) if match.group(2) else end
            if start >= len(MP4):
                self.send_response(416)
                self.send_header("Content-Range", f"bytes */{len(MP4)}")
                self.send_header("Content-Length", "0")
                self.end_headers()
                return
            end, status = min(requested_end, end), 206
        headers = {"Accept-Ranges": "bytes"}
        if status == 206:
            headers["Content-Range"] = f"bytes {start}-{end}/{len(MP4)}"
        self.send_bytes(MP4[start : end + 1], "video/mp4", headers, status)

    def send_bytes(
        self,
        body: bytes,
        content_type: str,
        headers: dict[str, str] | None = None,
        status: int = 200,
    ) -> None:
        self.send_response(status)
        self.send_header("Content-Type", content_type)
        self.send_header("Content-Length", str(len(body)))
        self.send_header("Cache-Control", "no-store")
        for name, value in (headers or {}).items():
            self.send_header(name, value)
        self.end_headers()
        self.wfile.write(body)

    def log_message(self, fmt: str, *args: object) -> None:
        print(f"{self.command} {self.path} - {fmt % args}")


if __name__ == "__main__":
    print(f"NOVA sniffer fixture: http://127.0.0.1:{PORT}/")
    http.server.ThreadingHTTPServer(("127.0.0.1", PORT), Handler).serve_forever()
