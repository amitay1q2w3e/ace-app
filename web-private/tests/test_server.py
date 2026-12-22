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
        self.assertIn(b"Paste a link to start", body)
        self.assertIn(b"All features", body)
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


class TestDecisionsBackend(unittest.TestCase):
    """Amitay's 2026-12-20 decisions: pause/resume, search, playlists,
    cover art. Fixtures/mocks only; no live downloads."""

    def manager(self, tmp):
        cfg = server.Config()
        cfg.token = "t"
        cfg.download_dir = Path(tmp).resolve()
        return server.JobManager(cfg)

    def done_job(self, mgr, name="Song.m4a", quality="audio"):
        job = server.Job("https://example.com/x", quality, title="Song")
        job_dir = mgr.cfg.download_dir / job.id
        job_dir.mkdir(parents=True, exist_ok=True)
        f = job_dir / name
        f.write_bytes(b"x" * 1024)
        job.status, job.stage = "done", "ready"
        job.file_path, job.filename, job.size_bytes = f, name, 1024
        with mgr.lock:
            mgr.jobs[job.id] = job
        return job

    def test_args_continue_and_cover(self):
        args = server.build_ytdlp_args("https://example.com/x", "audio",
                                       "/tmp/x.%(ext)s", cover_art=True)
        self.assertIn("--continue", args)
        self.assertIn("--write-thumbnail", args)
        self.assertNotIn("--embed-thumbnail", args)
        plain = server.build_ytdlp_args("https://example.com/x", "best",
                                        "/tmp/x.%(ext)s")
        self.assertIn("--continue", plain)
        self.assertNotIn("--write-thumbnail", plain)

    def test_search_args_and_parse(self):
        args = server.build_search_args("-lofi beats", "youtube")
        self.assertEqual(args[-2], "--")
        self.assertEqual(args[-1], "ytsearch12:-lofi beats")
        self.assertNotIn("--cookies", args)
        with self.assertRaises(ValueError):
            server.build_search_args("x", "piratebay")
        with self.assertRaises(ValueError):
            server.validate_search_query("https://example.com/x")
        with self.assertRaises(ValueError):
            server.validate_search_query("a")
        results = server.parse_search_info({"entries": [
            {"id": "abc123", "title": "Song A", "duration": 187,
             "uploader": "Artist", "thumbnails": [
                 {"url": "https://i/small.jpg", "width": 120},
                 {"url": "https://i/mid.jpg", "width": 480},
                 {"url": "https://i/huge.jpg", "width": 1280}]},
            {"id": "abc123", "title": "Dupe"},
            {"url": "http://127.0.0.1/secret", "title": "Private"},
            {"webpage_url": "https://soundcloud.com/a/b", "title": "B",
             "channel": "Chan", "thumbnail": "https://i/b.jpg"},
            "junk",
        ]}, "youtube")
        self.assertEqual([r["title"] for r in results], ["Song A", "B"])
        self.assertEqual(results[0]["url"],
                         "https://www.youtube.com/watch?v=abc123")
        self.assertEqual(results[0]["thumbnail"], "https://i/mid.jpg")
        self.assertEqual(results[0]["duration"], 187)
        self.assertEqual(results[1]["uploader"], "Chan")

    def test_pause_resume_cancel_state(self):
        with tempfile.TemporaryDirectory() as tmp:
            mgr = self.manager(tmp)
            spawned = []
            mgr._spawn = lambda job: spawned.append(job.id)
            job = server.Job("https://example.com/x", "best")
            with mgr.lock:
                mgr.jobs[job.id] = job
            # Pause a queued job: partials kept, no spawn on resume while
            # a worker is waiting at the gate.
            job.worker_active = True
            self.assertEqual(mgr.pause(job.id).status, "paused")
            self.assertTrue(job.paused)
            self.assertEqual(mgr.resume(job.id).status, "queued")
            self.assertEqual(spawned, [])
            # Pause again, worker gone (was running): resume respawns.
            mgr.pause(job.id)
            job.worker_active = False
            job.proc = None
            self.assertEqual(mgr.resume(job.id).status, "queued")
            self.assertEqual(spawned, [job.id])
            # Resume a non-paused job is a no-op (route maps to 409).
            self.assertEqual(mgr.resume(job.id).status, "queued")
            # Pause-all / resume-all.
            other = server.Job("https://example.com/y", "best")
            with mgr.lock:
                mgr.jobs[other.id] = other
            self.assertEqual(len(mgr.pause_all()), 2)
            self.assertEqual(len(mgr.resume_all()), 2)
            # Cancel a paused job with no worker cleans partials.
            mgr.pause(job.id)
            job.worker_active = False
            job_dir = mgr.cfg.download_dir / job.id
            job_dir.mkdir(parents=True)
            (job_dir / "x.mp4.part").write_bytes(b"partial")
            self.assertEqual(mgr.cancel(job.id).status, "cancelled")
            self.assertFalse(job_dir.exists())
            self.assertIsNone(mgr.pause("nope"))
            done = self.done_job(mgr)
            self.assertEqual(mgr.pause(done.id).status, "done")

    def test_playlists_crud_reorder_retention(self):
        import time as _time
        with tempfile.TemporaryDirectory() as tmp:
            mgr = self.manager(tmp)
            a = self.done_job(mgr, "A.m4a")
            b = self.done_job(mgr, "B.m4a")
            c = self.done_job(mgr, "C.m4a")
            pl = mgr.create_playlist("Road trip")
            with self.assertRaises(ValueError):
                mgr.create_playlist("road trip")
            with self.assertRaises(ValueError):
                mgr.create_playlist("  ")
            mgr.playlist_add(pl["id"], a.id)
            mgr.playlist_add(pl["id"], b.id)
            mgr.playlist_add(pl["id"], a.id)  # dupe ignored
            listed = mgr.list_playlists()
            self.assertEqual([i["id"] for i in listed[0]["items"]],
                             [a.id, b.id])
            mgr.playlist_move(pl["id"], b.id, -1)
            self.assertEqual(
                [i["id"] for i in mgr.list_playlists()[0]["items"]],
                [b.id, a.id])
            mgr.playlist_add(pl["id"], c.id)
            mgr.playlist_reorder(pl["id"], [c.id, a.id, "bogus"])
            self.assertEqual(
                [i["id"] for i in mgr.list_playlists()[0]["items"]],
                [c.id, a.id, b.id])
            mgr.rename_playlist(pl["id"], "Thailand roads")
            self.assertEqual(mgr.list_playlists()[0]["name"],
                             "Thailand roads")
            # Persistence round-trip.
            mgr.save_library()
            mgr2 = self.manager(tmp)
            mgr2.load_library()
            mgr2.load_playlists()
            self.assertEqual(mgr2.list_playlists()[0]["count"], 3)
            # Playlist membership protects from TTL cleanup.
            for job in (a, b, c):
                job.created = _time.time() - 100 * 3600
            mgr.playlist_remove(pl["id"], c.id)
            mgr.cleanup()
            self.assertIsNotNone(mgr.get(a.id))
            self.assertIsNotNone(mgr.get(b.id))
            self.assertIsNone(mgr.get(c.id))  # removed + expired: gone
            self.assertTrue(mgr.delete_playlist(pl["id"]))
            self.assertFalse(mgr.delete_playlist(pl["id"]))

    def test_cover_embed_args_and_real_ffmpeg(self):
        args = server.build_cover_embed_args(
            "ffmpeg", Path("/tmp/song.m4a"), Path("/tmp/song.jpg"),
            Path("/tmp/out.m4a"), title="Song", artist="Artist")
        self.assertIn("attached_pic", args)
        self.assertIn("title=Song", args)
        self.assertIn("artist=Artist", args)
        mp3 = server.build_cover_embed_args(
            "ffmpeg", Path("/tmp/s.mp3"), Path("/tmp/s.jpg"),
            Path("/tmp/o.mp3"))
        self.assertIn("-id3v2_version", mp3)
        # Real embed on locally generated tone + image (no media download).
        import shutil as _shutil
        import subprocess as _sp
        if not _shutil.which("ffmpeg"):
            self.skipTest("ffmpeg not available")
        with tempfile.TemporaryDirectory() as tmp:
            audio, cover = Path(tmp) / "tone.m4a", Path(tmp) / "tone.jpg"
            _sp.run(["ffmpeg", "-y", "-f", "lavfi",
                     "-i", "sine=frequency=440:duration=1",
                     "-c:a", "aac", str(audio)],
                    capture_output=True, check=True)
            _sp.run(["ffmpeg", "-y", "-f", "lavfi",
                     "-i", "color=c=coral:s=64x64:d=0.1",
                     "-frames:v", "1", str(cover)],
                    capture_output=True, check=True)
            before = audio.stat().st_size
            self.assertTrue(server.embed_cover_art(
                "ffmpeg", audio, cover, title="Tone", artist="Ace"))
            self.assertGreater(audio.stat().st_size, before)
            # Missing/broken cover keeps the original file.
            bad = Path(tmp) / "bad.jpg"
            bad.write_bytes(b"not an image")
            size = audio.stat().st_size
            self.assertFalse(server.embed_cover_art(
                "ffmpeg", audio, bad))
            self.assertEqual(audio.stat().st_size, size)
            # find_cover_file prefers the media's own stem.
            (Path(tmp) / "other.png").write_bytes(b"x" * 9999)
            self.assertEqual(
                server.find_cover_file(Path(tmp), "tone.m4a").name,
                "tone.jpg")


class TestDecisionsHttp(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.tmp = tempfile.TemporaryDirectory()
        server.CONFIG.token = "test-token-123"
        server.CONFIG.download_dir = Path(cls.tmp.name).resolve()
        server.JOBS.cfg = server.CONFIG
        server.SEARCH_CACHE.clear()
        cls.httpd = ThreadingHTTPServer(("127.0.0.1", 0), server.Handler)
        cls.port = cls.httpd.server_address[1]
        cls.thread = threading.Thread(target=cls.httpd.serve_forever,
                                      daemon=True)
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
        status, headers, _ = self.req("/api/login",
                                      {"token": "test-token-123"})
        self.assertEqual(status, 200)
        return {"Cookie": headers.get("Set-Cookie", "").split(";")[0]}

    def test_search_endpoint_mocked_and_cached(self):
        import subprocess as _sp
        calls = []

        def fake_run(args, **kw):
            calls.append(args)
            payload = {"entries": [{
                "id": "vid1", "title": "Found Song", "duration": 200,
                "uploader": "Artist",
                "thumbnail": "https://i/x.jpg"}]}
            return _sp.CompletedProcess(args, 0,
                                        stdout=json.dumps(payload),
                                        stderr="")
        real_run = server.subprocess.run
        server.subprocess.run = fake_run
        try:
            c = self.cookie()
            status, _, body = self.req(
                "/api/search", {"query": "found song"}, headers=c)
            self.assertEqual(status, 200)
            results = json.loads(body)["results"]
            self.assertEqual(results[0]["title"], "Found Song")
            self.assertEqual(sorted(c[-1] for c in calls),
                             ["scsearch8:found song", "ytsearch8:found song"])
            status, _, body = self.req(
                "/api/search", {"query": "Found Song"}, headers=c)
            self.assertTrue(json.loads(body)["cached"])
            self.assertEqual(len(calls), 2)  # cache hit, no new calls
            status, _, _ = self.req("/api/search", {"query": "x"},
                                    headers=c)
            self.assertEqual(status, 400)
            status, _, _ = self.req("/api/search", {"query": "found song"})
            self.assertEqual(status, 401)
        finally:
            server.subprocess.run = real_run

    def test_pause_resume_playlist_cover_routes(self):
        c = self.cookie()
        # Paused job routes.
        job = server.Job("https://example.com/x", "best")
        job.worker_active = True  # worker waiting at gate; no real spawn
        with server.JOBS.lock:
            server.JOBS.jobs[job.id] = job
        status, _, body = self.req(f"/api/jobs/{job.id}/pause", {},
                                   headers=c)
        self.assertEqual(json.loads(body)["status"], "paused")
        status, _, body = self.req(f"/api/jobs/{job.id}/resume", {},
                                   headers=c)
        self.assertEqual(json.loads(body)["status"], "queued")
        status, _, _ = self.req(f"/api/jobs/{job.id}/resume", {},
                                headers=c)
        self.assertEqual(status, 409)
        self.req(f"/api/jobs/{job.id}/cancel", {}, headers=c)
        # Playlist + cover routes on a done job with cover art.
        done = server.Job("https://example.com/song", "audio",
                          title="Song", uploader="Artist")
        job_dir = Path(self.tmp.name) / done.id
        job_dir.mkdir(parents=True, exist_ok=True)
        media = job_dir / "Song.m4a"
        media.write_bytes(b"x" * 512)
        cover = job_dir / "Song.jpg"
        cover.write_bytes(b"\xff\xd8\xff" + b"y" * 128)
        done.status, done.stage = "done", "ready"
        done.file_path, done.filename = media, media.name
        done.cover_path, done.cover_filename = cover, cover.name
        done.size_bytes = 512
        with server.JOBS.lock:
            server.JOBS.jobs[done.id] = done
        status, _, body = self.req(
            "/api/playlists", {"name": "Faves", "job_id": done.id},
            headers=c)
        self.assertEqual(status, 200)
        playlists = json.loads(body)["playlists"]
        mine = [p for p in playlists if p["name"] == "Faves"]
        self.assertEqual(mine[0]["count"], 1)
        self.assertEqual(mine[0]["items"][0]["cover_url"],
                         f"/cover/{done.id}")
        status, headers, body = self.req(f"/cover/{done.id}", headers=c)
        self.assertEqual(status, 200)
        self.assertEqual(headers.get("Content-Type"), "image/jpeg")
        status, headers, _ = self.req(f"/cover/{done.id}?download=1",
                                      headers=c)
        self.assertIn("attachment", headers.get("Content-Disposition", ""))
        status, _, _ = self.req(f"/cover/{done.id}")
        self.assertEqual(status, 401)
        pid = mine[0]["id"]
        status, _, _ = self.req(f"/api/playlists/{pid}", headers=c,
                                method="DELETE")
        self.assertEqual(status, 200)
        # Settings cover-art toggle round-trips.
        status, _, body = self.req("/api/settings",
                                   {"cover_art": False}, headers=c)
        self.assertFalse(json.loads(body)["cover_art"])
        self.req("/api/settings", {"cover_art": True}, headers=c)


if __name__ == "__main__":
    unittest.main()


class TestV14Fixes(unittest.TestCase):
    """v1.4.0: ffmpeg absolute path, bot-check classifier, APK-parity
    speed args, aria2 progress, thumbnail proxy allowlist, kill group."""

    def test_ffmpeg_location_absolute_only(self):
        import shutil as _shutil
        args = server.build_ytdlp_args("https://example.com/x", "audio",
                                       "/tmp/x.%(ext)s", ffmpeg="ffmpeg")
        if _shutil.which("ffmpeg"):
            loc = args[args.index("--ffmpeg-location") + 1]
            self.assertTrue(loc.startswith("/"), loc)
            self.assertNotEqual(loc, "ffmpeg")
        else:
            self.assertNotIn("--ffmpeg-location", args)
        # Nonexistent bare name -> flag omitted entirely, never bare.
        args = server.build_ytdlp_args("https://example.com/x", "audio",
                                       "/tmp/x.%(ext)s",
                                       ffmpeg="ffmpeg-nope-xyz")
        self.assertNotIn("--ffmpeg-location", args)
        self.assertEqual(server.resolve_tool_path(""), "")
        self.assertEqual(server.resolve_tool_path("/nope/ffmpeg"), "")

    def test_bot_check_classifier(self):
        bot = server.JobManager._friendly_error(
            ["ERROR: [youtube] abc: Sign in to confirm you're not a bot. "
             "This helps protect our community."])
        self.assertIn("bot-checking the server", bot)
        self.assertIn("SoundCloud", bot)
        self.assertNotIn("needs a login", bot)
        # ffmpeg branch wins over login wording.
        ff = server.JobManager._friendly_error(
            ["ERROR: ffmpeg not found. Please install or provide the path "
             "using --ffmpeg-location", "sign in"])
        self.assertIn("ffmpeg is unavailable", ff)
        age = server.JobManager._friendly_error(
            ["ERROR: Sign in to confirm your age. This video may be "
             "inappropriate for some users."])
        self.assertIn("age-restricted", age)
        priv = server.JobManager._friendly_error(
            ["ERROR: Private video. Sign in if you've been granted access"])
        self.assertEqual(priv, "That video is private.")
        login = server.JobManager._friendly_error(
            ["ERROR: This video is available to this channel's members. "
             "Please sign in."])
        self.assertIn("needs a login", login)

    def test_apk_parity_speed_args(self):
        import shutil as _shutil
        aria = _shutil.which("aria2c") or "/usr/bin/aria2c"
        args = server.build_ytdlp_args("https://example.com/x", "best",
                                       "/tmp/x.%(ext)s", aria2c=aria)
        self.assertEqual(args[args.index("--concurrent-fragments") + 1], "8")
        self.assertEqual(args[args.index("--buffer-size") + 1], "64K")
        self.assertEqual(args[args.index("--socket-timeout") + 1], "20")
        self.assertEqual(args[args.index("--fragment-retries") + 1], "10")
        if _shutil.which("aria2c"):
            self.assertEqual(args[args.index("--downloader") + 1], "aria2c")
            dl = args[args.index("--downloader-args") + 1]
            for bit in ("-x 8", "-s 8", "-k 1M", "--file-allocation=none"):
                self.assertIn(bit, dl)
        # No aria2c resolved -> native downloader, fragments still 8.
        args = server.build_ytdlp_args("https://example.com/x", "best",
                                       "/tmp/x.%(ext)s",
                                       aria2c="aria2c-nope-xyz")
        self.assertNotIn("--downloader", args)
        self.assertIn("--concurrent-fragments", args)

    def test_aria2_progress_parse(self):
        stage, pct = server.parse_ytdlp_line(
            "[#8a3f2b 1.2MiB/10MiB(12%) CN:8 DL:2.1MiB ETA:4s]")
        self.assertEqual((stage, pct), ("downloading", 12.0))
        stage, pct = server.parse_ytdlp_line(
            "[#abc123 9.9MiB/10MiB(99%) CN:8 DL:0B]")
        self.assertEqual(pct, 99.0)

    def test_thumbnail_normalize_and_proxy_allowlist(self):
        self.assertEqual(
            server.normalize_thumbnail_url("http://i.ytimg.com/vi/x/hq.jpg"),
            "https://i.ytimg.com/vi/x/hq.jpg")
        self.assertEqual(server.normalize_thumbnail_url("javascript:alert(1)"), "")
        self.assertEqual(server.normalize_thumbnail_url("http://127.0.0.1/x.jpg"), "")
        # Sandbox DNS may resolve public hosts to private proxy IPs;
        # the allowlist logic is what is under test here.
        orig = server._resolves_only_private
        server._resolves_only_private = lambda host: False
        self.addCleanup(setattr, server, "_resolves_only_private", orig)
        for ok in ("https://i.ytimg.com/vi/x/hq.jpg",
                   "https://i1.sndcdn.com/artworks-x.jpg",
                   "https://yt3.googleusercontent.com/ytc/x",
                   "https://lh3.googleusercontent.com/x"):
            self.assertTrue(server.thumb_proxy_url(ok).startswith("/thumb?u="), ok)
            self.assertEqual(server.validate_thumb_url(ok), ok)
        for bad in ("https://evil.example.com/x.jpg",
                    "https://i.ytimg.com.evil.com/x.jpg",
                    "https://127.0.0.1/x.jpg",
                    "https://user:pass@i.ytimg.com/x.jpg"):
            self.assertEqual(server.thumb_proxy_url(bad), "", bad)
            with self.assertRaises(ValueError, msg=bad):
                server.validate_thumb_url(bad)
        # Job public view exposes only the same-origin proxy URL.
        job = server.Job("https://example.com/x", "audio",
                         thumbnail="http://i.ytimg.com/vi/x/hq.jpg")
        self.assertTrue(job.public(6)["thumbnail"].startswith("/thumb?u="))
        job2 = server.Job("https://example.com/x", "audio",
                          thumbnail="https://evil.example.com/x.jpg")
        self.assertEqual(job2.public(6)["thumbnail"], "")

    def test_finished_scan_excludes_aria2_and_partials(self):
        with tempfile.TemporaryDirectory() as tmp:
            d = Path(tmp)
            for name in ("Song.mp3", "Song.mp3.aria2", "Song.mp3.part",
                         "Song.ytdl", "Song.jpg", ".ace-hidden"):
                (d / name).write_bytes(b"x")
            names = [f.name for f in server.finished_media_files(d)]
            self.assertEqual(names, ["Song.mp3"])

    def test_terminate_proc_kills_process_group(self):
        import subprocess as _sp
        import time as _time
        proc = _sp.Popen(
            ["python3", "-c",
             "import subprocess,time; "
             "subprocess.Popen(['sleep','30']); time.sleep(30)"],
            start_new_session=True)
        _time.sleep(0.5)
        server.terminate_proc(proc)
        self.assertIsNotNone(proc.wait(timeout=5))
        server.terminate_proc(None)  # no-op, must not raise


class TestV15Simplify(unittest.TestCase):
    def test_unsupported_error_plain_no_jargon(self):
        msg = server.JobManager._friendly_error(
            ["ERROR: Unsupported URL: https://example.com/x"])
        self.assertNotIn("yt-dlp", msg)
        self.assertIn("original video page", msg)

    def test_clear_failed_only_removes_failed(self):
        with tempfile.TemporaryDirectory() as tmp:
            cfg = server.Config(); cfg.download_dir = Path(tmp)
            mgr = server.JobManager(cfg)
            for status in ("error", "cancelled", "done", "queued"):
                job = server.Job("https://example.com/x", "audio")
                job.status = status
                mgr.jobs[job.id] = job
            self.assertEqual(mgr.clear_failed(), 2)
            self.assertEqual(sorted(j.status for j in mgr.jobs.values()),
                             ["done", "queued"])


class TestV16UnifiedPlaylist(unittest.TestCase):
    def test_classify_input(self):
        self.assertEqual(server.classify_input(
            "https://open.spotify.com/playlist/abc123?si=x")["kind"],
            "playlist")
        self.assertEqual(server.classify_input(
            "https://music.youtube.com/playlist?list=PLxyz")["source"],
            "youtube")
        self.assertEqual(server.classify_input(
            "https://www.youtube.com/watch?v=x&list=PL1")["kind"],
            "playlist")
        self.assertEqual(server.classify_input(
            "https://youtu.be/abc")["kind"], "url")
        self.assertEqual(server.classify_input("אייל גולן")["kind"], "query")
        self.assertEqual(server.classify_input("Eyal Golan")["query"],
                         "Eyal Golan")

    def test_parse_spotify_embed_fixture(self):
        html = ('<script id="__NEXT_DATA__" type="application/json">'
                + json.dumps({"props": {"pageProps": {"state": {"data": {
                    "entity": {"name": "Trip", "trackList": [
                        {"title": "Song One", "subtitle": "Artist A",
                         "duration": 201000},
                        {"title": "שיר שני", "subtitle": "אייל גולן",
                         "duration": 180000}]}}}}}})
                + "</script>")
        parsed = server.parse_spotify_embed(html)
        self.assertEqual(parsed["name"], "Trip")
        self.assertEqual(parsed["tracks"][0]["duration"], 201)
        self.assertEqual(parsed["tracks"][1]["artist"], "אייל גולן")
        with self.assertRaises(ValueError):
            server.parse_spotify_embed("<html>nope</html>")

    def test_matching_confidence_and_unmatched(self):
        track = {"title": "Beauty And A Beat", "artist": "Justin Bieber",
                 "duration": 229}
        good = {"title": "Justin Bieber - Beauty And A Beat (Official)",
                "uploader": "Justin Bieber", "duration": 231,
                "url": "https://youtube.com/watch?v=x", "site": "YouTube"}
        bad = {"title": "Cooking show episode 4", "uploader": "Chef",
               "duration": 3600, "url": "https://youtube.com/watch?v=y",
               "site": "YouTube"}
        self.assertTrue(server.best_match(track, [bad, good])["matched"])
        self.assertGreater(server.match_score(track, good), 0.75)
        self.assertFalse(server.best_match(track, [bad])["matched"])

    def test_parse_yt_playlist_fixture(self):
        parsed = server.parse_yt_playlist_info({"title": "Mix", "entries": [
            {"id": "a1", "title": "One", "duration": 100,
             "uploader": "A"},
            {"title": "no id"}]})
        self.assertEqual(len(parsed["tracks"]), 1)
        self.assertIn("watch?v=a1", parsed["tracks"][0]["url"])


class TestShellConsistency(unittest.TestCase):
    """v1.6.1 blank-screen regression: boot called removed setSearchSource,
    and stale cached HTML + new app.js threw on missing elements."""

    def test_assets_versioned_and_guard_present(self):
        static = Path(__file__).resolve().parent.parent / "static"
        index = (static / "index.html").read_text()
        sw = (static / "sw.js").read_text()
        app = (static / "app.js").read_text()
        v = server.APP_VERSION
        self.assertIn(f"/app.js?v={v}", index)
        self.assertIn(f"/style.css?v={v}", index)
        self.assertIn(f"/boot-guard.js?v={v}", index)
        self.assertLess(index.index("boot-guard"), index.index("/app.js"))
        self.assertIn(f"/app.js?v={v}", sw)
        self.assertTrue((static / "boot-guard.js").is_file())
        self.assertNotIn("setSearchSource", app)
        # No unguarded top-level element binding that a stale shell breaks.
        self.assertNotIn('$("qualitySummary").addEventListener', app)
        self.assertIn('on("qualitySummary", "click"', app)


class TestV163PrinciplesPass(unittest.TestCase):
    """davila7/Jeffallan principles applied to Ace Web: OWASP headers,
    secret-redactor logging, a11y focus, lightweight motion only."""

    def test_redact_log_line_secrets(self):
        cases = [
            ("token=abc123 next", "abc123"),
            ("Authorization: Bearer xyz789", "xyz789"),
            ("Cookie: ace_session=deadbeef; x=1", "deadbeef"),
            ("https://x.test/v?sig=signed123&y=1", "signed123"),
            ("password=hunter2", "hunter2"),
        ]
        for raw, secret in cases:
            self.assertNotIn(secret, server.redact_log_line(raw), raw)

    def test_security_headers_source(self):
        src = (Path(__file__).resolve().parent.parent
               / "server.py").read_text()
        for needle in ["object-src 'none'", "base-uri 'none'",
                       "frame-ancestors 'none'", "form-action 'self'",
                       "Permissions-Policy", "Cross-Origin-Opener-Policy",
                       "redact_log_line(job.error)"]:
            self.assertIn(needle, src)

    def test_lightweight_motion_and_a11y_css(self):
        css = (Path(__file__).resolve().parent.parent
               / "static" / "style.css").read_text()
        self.assertIn(":focus-visible", css)
        self.assertIn(".chip{min-height:44px}", css)
        self.assertIn("prefers-reduced-motion", css)
        # No heavy 3D engine in the app shell.
        index = (Path(__file__).resolve().parent.parent
                 / "static" / "index.html").read_text().lower()
        for heavy in ["three.js", "three.min", "babylon", "spline"]:
            self.assertNotIn(heavy, index)


class TestV17CoverSimplePwa(unittest.TestCase):
    """v1.7: cover lightbox, Simple really simple, iOS PWA protocols."""

    def setUp(self):
        self.static = Path(__file__).resolve().parent.parent / "static"
        self.index = (self.static / "index.html").read_text()
        self.app = (self.static / "app.js").read_text()
        self.css = (self.static / "style.css").read_text()
        self.sw = (self.static / "sw.js").read_text()

    def test_ascii_filename_bidi_safe(self):
        name = "אייל גולן - באתי אלייך Eyal Golan.jpg"
        self.assertEqual(server.ascii_filename(name), "Eyal Golan.jpg")
        self.assertEqual(server.ascii_filename("באתי אלייך.jpg", "ace-cover"),
                         "ace-cover.jpg")
        cd = server.content_disposition(name, fallback="ace-cover")
        self.assertIn('filename="Eyal Golan.jpg"', cd)
        self.assertIn("filename*=UTF-8''", cd)
        self.assertNotIn("אייל", cd.split("filename*")[0])

    def test_cover_opens_in_app_never_navigates(self):
        self.assertIn('id="coverSheet"', self.index)
        self.assertIn('id="coverSave"', self.index)
        self.assertIn('data-act="cover"', self.app)
        self.assertIn("function openCover", self.app)
        self.assertNotIn('href="${esc(job.cover_url)}?download=1">Cover art', self.app)
        self.assertNotIn('id="playerCoverDownload" class="secondary wide btnlink"', self.index)

    def test_simple_really_simple(self):
        self.assertNotIn('class="steps"', self.index)
        self.assertNotIn("footerNote", self.index)
        self.assertNotIn("Share → Save with Ace → pick quality", self.index)
        self.assertNotIn('toast(mode === "simple"', self.app)
        self.assertIn('body[data-mode="simple"] .brand p', self.css)
        self.assertIn("scroll-padding-bottom", self.css)
        self.assertIn(".hero-card{padding-bottom:", self.css)

    def test_toast_navy_glass_above_tabbar(self):
        self.assertIn("#toast{bottom:calc(92px", self.css)
        self.assertIn("backdrop-filter:blur(18px)", self.css)
        self.assertNotIn("background:var(--text); color:var(--bg); font-weight:700; font-size:15px;\n  padding:13px 18px; border-radius:99px", self.css)

    def test_pwa_manifest_icons_meta(self):
        manifest = json.loads((self.static / "manifest.webmanifest").read_text())
        self.assertEqual(manifest["name"], "Ace (private)")
        self.assertEqual(manifest["short_name"], "Ace")
        self.assertEqual(manifest["display"], "standalone")
        self.assertEqual(manifest["start_url"], "/")
        self.assertEqual(manifest["scope"], "/")
        sizes = {i["sizes"] for i in manifest["icons"]}
        self.assertIn("192x192", sizes); self.assertIn("512x512", sizes)
        for size in (180, 192, 512):
            data = server.icon_png(size)
            self.assertEqual(data[:8], b"\x89PNG\r\n\x1a\n")
            self.assertEqual(int.from_bytes(data[16:20], "big"), size)
        self.assertIn('apple-touch-icon" sizes="180x180" href="/icon-180.png"', self.index)
        self.assertIn("apple-mobile-web-app-capable", self.index)
        self.assertIn("viewport-fit=cover", self.index)
        self.assertIn("100dvh", self.css)
        self.assertIn("env(safe-area-inset-bottom)", self.css)

    def test_sw_offline_fallback_and_lifecycle(self):
        self.assertIn('const CACHE = "ace-web-v9"', self.sw)
        self.assertIn('caches.match("/index.html")', self.sw)
        self.assertIn("Ace is offline", self.sw)
        self.assertIn("skipWaiting", self.sw)
        self.assertIn("clients.claim", self.sw)
        for needle in ["visibilitychange", "stopPolling()", '"online"',
                       '"offline"', "pageshow", "navigator.share",
                       "display-mode: standalone", "updateNotice",
                       "bootLoading", "Add to Home Screen"]:
            self.assertIn(needle, self.app + self.index)
        # Push dropped by Amitay: never built.
        self.assertNotIn("PushManager", self.app)
        self.assertNotIn("pushManager", self.app)
        # No secrets in localStorage: token never stored client-side.
        self.assertNotIn('store.set("token"', self.app)
