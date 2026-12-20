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
        self.assertEqual(status, 200)
        self.assertTrue(json.loads(body)["ok"])
        self.assertIn("version", json.loads(body))
        status, _, body = self.req("/?url=https%3A%2F%2Fexample.com%2Fx")
        self.assertEqual(status, 200)
        self.assertIn(b"Download with Ace", body)
        self.assertIn(b"Check link", body)
        self.assertIn(b"Library", body)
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



class TestParityBackend(unittest.TestCase):
    def test_parse_ytdlp_line_stages(self):
        self.assertEqual(server.parse_ytdlp_line("[youtube] abc: Downloading webpage"),
                         ("checking", None))
        self.assertEqual(server.parse_ytdlp_line("[download] Destination: x.mp4"),
                         ("downloading", None))
        stage, pct = server.parse_ytdlp_line("[download]  42.5% of 10MiB")
        self.assertEqual((stage, pct), ("downloading", 42.5))
        self.assertEqual(server.parse_ytdlp_line("[Merger] Merging formats"),
                         ("preparing", None))
        self.assertEqual(server.parse_ytdlp_line("random noise"), (None, None))

    def test_format_subtitles_audio_args(self):
        args = server.build_ytdlp_args(
            "https://example.com/x", "best", "/tmp/x.%(ext)s",
            format_id="137", subtitles=True, subtitle_langs="both")
        self.assertIn("137+ba[ext=m4a]/137+ba/137", args)
        self.assertIn("--embed-subs", args)
        self.assertIn("en.*,he.*", args)
        mp3 = server.build_ytdlp_args("https://example.com/x", "audio",
                                      "/tmp/x.%(ext)s", audio_format="mp3")
        self.assertIn("mp3", mp3)
        with self.assertRaises(ValueError):
            server.build_ytdlp_args("https://example.com/x", "best",
                                    "/tmp/x", format_id="137; rm -rf /")
        with self.assertRaises(ValueError):
            server.build_ytdlp_args("https://example.com/x", "audio",
                                    "/tmp/x", audio_format="wav")

    def test_parse_analyze_info(self):
        info = server.parse_analyze_info({
            "title": "Song", "thumbnail": "https://i/x.jpg", "duration": 187,
            "uploader": "Artist", "extractor_key": "Youtube",
            "formats": [
                {"format_id": "137", "ext": "mp4", "height": 1080,
                 "vcodec": "avc1.640028", "acodec": "none",
                 "filesize_approx": 50_000_000},
                {"format_id": "140", "ext": "m4a", "vcodec": "none",
                 "acodec": "mp4a.40.2", "filesize": 3_000_000},
                {"format_id": "sb0", "ext": "mhtml", "vcodec": "none",
                 "acodec": "none"},
                {"format_id": "bad id!", "ext": "mp4", "vcodec": "avc1",
                 "acodec": "mp4a"},
            ]})
        self.assertEqual(info["title"], "Song")
        self.assertEqual(info["duration"], 187)
        self.assertEqual([f["format_id"] for f in info["formats"]],
                         ["137", "140"])
        self.assertTrue(info["formats"][1]["audio_only"])
        self.assertEqual(info["formats"][0]["vcodec"], "avc1")

    def test_job_public_and_media_type(self):
        job = server.Job("https://example.com/x", "audio", title="T")
        job.filename = "song.m4a"
        pub = job.public(6)
        self.assertEqual(pub["media_type"], "audio")
        self.assertEqual(pub["stage"], "checking")
        self.assertGreater(pub["expires_at"], pub["created_at"])
        self.assertFalse(pub["kept"])


class TestLibraryHttp(unittest.TestCase):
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

    def req(self, path, data=None, headers=None, method=None):
        url = f"http://127.0.0.1:{self.port}{path}"
        body = json.dumps(data).encode() if data is not None else None
        r = urllib.request.Request(url, data=body, headers=headers or {},
                                   method=method)
        if body:
            r.add_header("Content-Type", "application/json")
        try:
            with urllib.request.urlopen(r, timeout=5) as resp:
                return resp.status, resp.headers, resp.read()
        except urllib.error.HTTPError as e:
            return e.code, e.headers, e.read()

    def cookie(self):
        status, headers, _ = self.req("/api/login", {"token": "test-token-123"})
        self.assertEqual(status, 200)
        return headers.get("Set-Cookie", "").split(";")[0]

    def make_done_job(self, name="Clip.mp4", quality="best"):
        job = server.Job("https://example.com/x", quality, title="Clip")
        job_dir = Path(self.tmp.name) / job.id
        job_dir.mkdir(parents=True, exist_ok=True)
        f = job_dir / name
        f.write_bytes(b"x" * 2048)
        job.status, job.stage = "done", "ready"
        job.file_path, job.filename = f, name
        job.size_bytes = 2048
        with server.JOBS.lock:
            server.JOBS.jobs[job.id] = job
        return job

    def test_library_keep_rename_delete_stream(self):
        job = self.make_done_job()
        c = {"Cookie": self.cookie()}
        status, _, body = self.req("/api/library", headers=c)
        self.assertEqual(status, 200)
        data = json.loads(body)
        self.assertTrue(any(i["id"] == job.id for i in data["items"]))
        self.assertGreater(data["storage_bytes"], 0)

        status, _, body = self.req(f"/api/library/{job.id}/keep",
                                   {"kept": True}, headers=c)
        self.assertTrue(json.loads(body)["kept"])

        status, _, body = self.req(f"/api/library/{job.id}/rename",
                                   {"filename": "My Clip"}, headers=c)
        self.assertEqual(json.loads(body)["filename"], "My Clip.mp4")

        status, headers, _ = self.req(f"/stream/{job.id}", headers=c)
        self.assertEqual(status, 200)
        self.assertIn("inline", headers.get("Content-Disposition", ""))

        status, _, _ = self.req(f"/api/library/{job.id}", headers=c,
                                method="DELETE")
        self.assertEqual(status, 200)
        status, _, _ = self.req(f"/stream/{job.id}", headers=c)
        self.assertEqual(status, 404)

    def test_settings_roundtrip_and_clamp(self):
        c = {"Cookie": self.cookie()}
        status, _, body = self.req("/api/settings", {
            "default_quality": "audio", "max_concurrent": 99,
            "ttl_hours": 9999, "subtitles_default": True}, headers=c)
        data = json.loads(body)
        self.assertEqual(data["default_quality"], "audio")
        self.assertEqual(data["max_concurrent"], 4)
        self.assertEqual(data["ttl_hours"], 168)
        self.assertTrue(data["subtitles_default"])
        # restore defaults for other tests
        self.req("/api/settings", {"default_quality": "best",
                 "max_concurrent": 2, "ttl_hours": 6,
                 "subtitles_default": False}, headers=c)

    def test_cancel_and_retry(self):
        c = {"Cookie": self.cookie()}
        job = server.Job("https://example.com/x", "best")
        with server.JOBS.lock:
            server.JOBS.jobs[job.id] = job
        status, _, body = self.req(f"/api/jobs/{job.id}/cancel", {},
                                   headers=c)
        self.assertEqual(json.loads(body)["status"], "cancelled")
        status, _, body = self.req(f"/api/jobs/{job.id}/retry", {},
                                   headers=c)
        self.assertEqual(status, 202)
        new_id = json.loads(body)["id"]
        self.req(f"/api/jobs/{new_id}/cancel", {}, headers=c)

    def test_jobs_list_and_logout(self):
        c = {"Cookie": self.cookie()}
        status, _, body = self.req("/api/jobs", headers=c)
        self.assertEqual(status, 200)
        self.assertIn("jobs", json.loads(body))
        status, headers, _ = self.req("/api/logout", {}, headers=c)
        self.assertEqual(status, 200)
        self.assertIn("Max-Age=0", headers.get("Set-Cookie", ""))

    def test_kept_survives_cleanup(self):
        import time as _time
        job = self.make_done_job("Old Kept.mp4")
        job.kept = True
        job.created = _time.time() - 100 * 3600
        server.JOBS.cleanup()
        self.assertIsNotNone(server.JOBS.get(job.id))
        self.assertTrue(job.file_path.is_file())


if __name__ == "__main__":
    unittest.main()
