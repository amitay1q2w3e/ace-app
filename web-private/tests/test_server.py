"""Unit + smoke tests for Ace Web (private). No copyrighted media:
the download test uses a locally generated file only."""
import json
import os
import sys
import tempfile
import threading
import unittest
import urllib.error
import urllib.request
from http.server import ThreadingHTTPServer
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent.parent))
os.environ.setdefault("ACE_TOKEN", "test-token-123")

import server  # noqa: E402


class TestHelpers(unittest.TestCase):
    def test_sanitize_filename(self):
        self.assertEqual(server.sanitize_filename('a/b\\c:d*e?f"g<h>i|j.mp4'),
                         "a b c d e f g h i j.mp4")
        self.assertEqual(server.sanitize_filename("..."), "ace-download")
        self.assertEqual(server.sanitize_filename(""), "ace-download")
        long = server.sanitize_filename("x" * 300 + ".mp4")
        self.assertTrue(long.endswith(".mp4") and len(long) <= 180)
        self.assertNotIn("/", server.sanitize_filename("../../etc/passwd"))

    def test_validate_url(self):
        self.assertEqual(
            server.validate_url("https://example.com/watch?v=1", resolve=False),
            "https://example.com/watch?v=1")
        for bad in ["", "ftp://example.com/x", "javascript:alert(1)",
                    "http://127.0.0.1/admin", "http://192.168.1.1/",
                    "http://[::1]/", "https://user:pass@example.com/",
                    "http://printer.local/"]:
            with self.assertRaises(ValueError, msg=bad):
                server.validate_url(bad, resolve=False)

    def test_ytdlp_args(self):
        url = "https://example.com/watch?v=1; rm -rf /"
        args = server.build_ytdlp_args(url, "best", "/tmp/%(title)s.%(ext)s")
        self.assertIsInstance(args, list)
        self.assertEqual(args[-1], url)          # single argv, no shell
        self.assertEqual(args[-2], "--")
        self.assertIn("--no-playlist", args)
        self.assertNotIn("--cookies", args)
        self.assertNotIn("--cookies-from-browser", args)
        fmt = args[args.index("-f") + 1]
        self.assertIn("avc1", fmt)
        self.assertIn("mp4", args)               # merge to mp4
        audio = server.build_ytdlp_args(url, "audio", "/tmp/x.%(ext)s")
        self.assertIn("--extract-audio", audio)
        self.assertIn("m4a", audio)
        smaller = server.build_ytdlp_args(url, "smaller", "/tmp/x.%(ext)s")
        self.assertIn("height<=720", smaller[smaller.index("-f") + 1])
        with self.assertRaises(ValueError):
            server.build_ytdlp_args(url, "huge", "/tmp/x")

    def test_auth_helpers(self):
        self.assertTrue(server.token_ok("abc", "abc"))
        self.assertFalse(server.token_ok("abd", "abc"))
        self.assertFalse(server.token_ok("abc", ""))
        self.assertNotEqual(server.session_cookie_value("abc"), "abc")

    def test_parse_range(self):
        self.assertIsNone(server.parse_range(None, 100))
        self.assertEqual(server.parse_range("bytes=0-9", 100), (0, 9))
        self.assertEqual(server.parse_range("bytes=90-", 100), (90, 99))
        self.assertEqual(server.parse_range("bytes=-10", 100), (90, 99))
        self.assertEqual(server.parse_range("bytes=0-9999", 100), (0, 99))
        with self.assertRaises(ValueError):
            server.parse_range("bytes=100-", 100)


class TestHttpSmoke(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.tmp = tempfile.TemporaryDirectory()
        server.CONFIG.token = "test-token-123"
        server.CONFIG.download_dir = Path(cls.tmp.name).resolve()
        server.JOBS.cfg = server.CONFIG
        cls.httpd = ThreadingHTTPServer(("127.0.0.1", 0), server.Handler)
        cls.port = cls.httpd.server_address[1]
        cls.thread = threading.Thread(target=cls.httpd.serve_forever, daemon=True)
        cls.thread.start()

    @classmethod
    def tearDownClass(cls):
        cls.httpd.shutdown()
        cls.tmp.cleanup()

    def req(self, path, data=None, headers=None):
        url = f"http://127.0.0.1:{self.port}{path}"
        body = json.dumps(data).encode() if data is not None else None
        r = urllib.request.Request(url, data=body, headers=headers or {})
        if body:
            r.add_header("Content-Type", "application/json")
        try:
            with urllib.request.urlopen(r, timeout=5) as resp:
                return resp.status, resp.headers, resp.read()
        except urllib.error.HTTPError as e:
            return e.code, e.headers, e.read()

    def login_cookie(self):
        status, headers, _ = self.req("/api/login", {"token": "test-token-123"})
        self.assertEqual(status, 200)
        cookie = headers.get("Set-Cookie", "")
        self.assertIn("HttpOnly", cookie)
        self.assertIn("SameSite=Lax", cookie)
        return cookie.split(";")[0]

    def test_health_and_ui(self):
        status, _, body = self.req("/healthz")
        self.assertEqual((status, json.loads(body)), (200, {"ok": True}))
        status, _, body = self.req("/?url=https%3A%2F%2Fexample.com%2Fx")
        self.assertEqual(status, 200)
        self.assertIn(b"Download with Ace", body)
        self.assertIn(b"Audio only", body)
        status, _, body = self.req("/manifest.webmanifest")
        self.assertEqual(status, 200)
        self.assertEqual(json.loads(body)["short_name"], "Ace")

    def test_auth_required_and_login(self):
        status, _, _ = self.req("/api/jobs", {"url": "https://example.com/x",
                                              "quality": "best"})
        self.assertEqual(status, 401)
        status, _, _ = self.req("/api/login", {"token": "wrong"})
        self.assertEqual(status, 401)
        cookie = self.login_cookie()
        status, _, body = self.req("/api/me", headers={"Cookie": cookie})
        self.assertTrue(json.loads(body)["authed"])

    def test_submit_validation(self):
        cookie = self.login_cookie()
        status, _, body = self.req(
            "/api/jobs", {"url": "http://127.0.0.1/secret", "quality": "best"},
            headers={"Cookie": cookie})
        self.assertEqual(status, 400)
        self.assertIn(b"blocked", body)

    def test_download_and_range(self):
        # Locally generated sample file (not downloaded media).
        job = server.Job("https://example.com/x", "best")
        job_dir = Path(self.tmp.name) / job.id
        job_dir.mkdir(parents=True)
        payload = bytes(range(256)) * 40  # 10240 bytes
        f = job_dir / "Sample Video.mp4"
        f.write_bytes(payload)
        job.status, job.file_path, job.filename = "done", f, f.name
        with server.JOBS.lock:
            server.JOBS.jobs[job.id] = job
        cookie = self.login_cookie()

        status, headers, body = self.req(f"/download/{job.id}",
                                         headers={"Cookie": cookie})
        self.assertEqual(status, 200)
        self.assertEqual(body, payload)
        self.assertIn("attachment", headers.get("Content-Disposition", ""))
        self.assertEqual(headers.get("Accept-Ranges"), "bytes")

        status, headers, body = self.req(
            f"/download/{job.id}",
            headers={"Cookie": cookie, "Range": "bytes=100-199"})
        self.assertEqual(status, 206)
        self.assertEqual(body, payload[100:200])
        self.assertEqual(headers.get("Content-Range"),
                         f"bytes 100-199/{len(payload)}")

        status, _, _ = self.req(f"/download/{job.id}")  # no auth
        self.assertEqual(status, 401)


if __name__ == "__main__":
    unittest.main()
