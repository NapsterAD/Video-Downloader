"""Range-capable fixture server for NOVA Phase 4 device verification.

Serves an 8 MB deterministic payload with ETag/Last-Modified and HTTP Range
support, plus an HTML5 detection page. Used only for local testing.
"""
import http.server
import re
import time

TOTAL = 8 * 1024 * 1024
DATA = bytes((i * 37 + 11) % 256 for i in range(65536)) * (TOTAL // 65536)
ETAG = '"nova-fixture-v1"'
LAST_MODIFIED = "Mon, 01 Jan 2024 00:00:00 GMT"

PAGE = b"""<!doctype html><html><body>
<h1>Download engine fixture</h1>
<video id="v" src="http://localhost:8899/video.mp4"></video>
</body></html>"""


class Handler(http.server.BaseHTTPRequestHandler):
    def do_GET(self):
        if self.path.startswith('/video.mp4'):
            self.serve_video()
        elif self.path.startswith('/detect.html'):
            self.send_response(200)
            self.send_header('Content-Type', 'text/html')
            self.send_header('Content-Length', str(len(PAGE)))
            self.end_headers()
            self.wfile.write(PAGE)
        else:
            self.send_error(404)

    def serve_video(self):
        header = self.headers.get('Range')
        if header:
            match = re.match(r'bytes=(\d+)-', header)
            if not match:
                self.send_error(400)
                return
            start = int(match.group(1))
            if start >= TOTAL:
                self.send_response(416)
                self.send_header('Content-Range', 'bytes */%d' % TOTAL)
                self.end_headers()
                return
            end = min(TOTAL - 1, start + 16 * 1024 - 1)
            status = 206
        else:
            start, end, status = 0, TOTAL - 1, 200

        body = DATA[start:end + 1]
        self.send_response(status)
        self.send_header('Content-Type', 'application/octet-stream')
        self.send_header('Content-Length', str(len(body)))
        self.send_header('Accept-Ranges', 'bytes')
        self.send_header('ETag', ETAG)
        self.send_header('Last-Modified', LAST_MODIFIED)
        if status == 206:
            self.send_header('Content-Range', 'bytes %d-%d/%d' % (start, end, TOTAL))
        self.end_headers()
        # Deliberate throttling so pause/resume can be exercised on device.
        for offset in range(0, len(body), 8192):
            self.wfile.write(body[offset:offset + 8192])
            self.wfile.flush()
            time.sleep(0.02)

    def log_message(self, fmt, *args):
        pass


if __name__ == '__main__':
    http.server.ThreadingHTTPServer(('0.0.0.0', 8899), Handler).serve_forever()
