#!/usr/bin/env python3
"""Ace Web (private) - a tiny private downloader backend + PWA for one user.

Python stdlib only. External tools: yt-dlp and ffmpeg.
Private by design: single access token, no accounts, no analytics.
Respect site terms: no login cookies are used, no DRM bypass.
"""
from __future__ import annotations

import hashlib
import hmac
import ipaddress
import json
import os
import re
import shutil
import socket
import subprocess
import threading
import time
import unicodedata
import uuid
from http import HTTPStatus
from http.cookies import SimpleCookie
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from urllib.parse import quote, unquote, urlparse

BASE_DIR = Path(__file__).resolve().parent
STATIC_DIR = BASE_DIR / "static"

# ---------------------------------------------------------------- config
def _env_float(name: str, default: float) -> float:
    try:
        return float(os.environ.get(name, "") or default)
    except ValueError:
        return default


class Config:
    def __init__(self) -> None:
        self.token = os.environ.get("ACE_TOKEN", "")
        self.host = os.environ.get("ACE_HOST", "0.0.0.0")
        self.port = int(os.environ.get("ACE_PORT", "8765"))
        self.download_dir = Path(
            os.environ.get("ACE_DOWNLOAD_DIR", str(BASE_DIR / "downloads"))
        ).resolve()
        self.ttl_hours = _env_float("ACE_TTL_HOURS", 6)
        self.max_concurrent = max(1, int(os.environ.get("ACE_MAX_CONCURRENT", "2")))
        # 0 = no quota guard. There is deliberately NO per-file size cap.
        self.disk_quota_gb = _env_float("ACE_DISK_QUOTA_GB", 0)
        self.ytdlp = os.environ.get("ACE_YTDLP", "yt-dlp")
        self.ffmpeg = os.environ.get("ACE_FFMPEG", "ffmpeg")
        self.cookie_secure = os.environ.get("ACE_COOKIE_SECURE", "").lower() in (
            "1", "true", "yes",
        )


CONFIG = Config()

# ---------------------------------------------------------------- helpers
_UNSAFE = re.compile(r'[<>:"/\\|?*\x00-\x1f]')


def sanitize_filename(name: str, fallback: str = "ace-download") -> str:
    """Make a title safe as a single filename (no path separators)."""
    name = unicodedata.normalize("NFKC", name or "")
    name = _UNSAFE.sub(" ", name)
    name = re.sub(r"\s+", " ", name).strip(" .")
    if not name:
        return fallback
    # Keep extension, cap total length (bytes-safe enough for Files/VLC).
    if len(name) > 180:
        stem, dot, ext = name.rpartition(".")
        if dot and len(ext) <= 5:
            name = stem[: 180 - len(ext) - 1].rstrip(" .") + "." + ext
        else:
            name = name[:180].rstrip(" .")
    return name or fallback


def _host_is_private(host: str) -> bool:
    host = host.strip("[]").lower()
    if host in ("localhost",) or host.endswith((".local", ".internal", ".lan")):
        return True
    try:
        ip = ipaddress.ip_address(host)
        return bool(
            ip.is_private or ip.is_loopback or ip.is_link_local
            or ip.is_reserved or ip.is_multicast or ip.is_unspecified
        )
    except ValueError:
        return False


def validate_url(url: str, resolve: bool = True) -> str:
    """Return cleaned URL or raise ValueError with a user-facing message."""
    url = (url or "").strip()
    if not url or len(url) > 4096:
        raise ValueError("Paste a link first.")
    parsed = urlparse(url)
    if parsed.scheme not in ("http", "https"):
        raise ValueError("Only http/https links are supported.")
    if not parsed.hostname:
        raise ValueError("That link has no host name.")
    if parsed.username or parsed.password:
        raise ValueError("Links with embedded credentials are not accepted.")
    if _host_is_private(parsed.hostname):
        raise ValueError("Private/local addresses are blocked.")
    if resolve:
        # SSRF guard: block hosts that resolve only to private addresses.
        # If DNS fails here, let yt-dlp produce the real error later.
        try:
            infos = socket.getaddrinfo(parsed.hostname, None)
        except OSError:
            infos = []
        ips = {info[4][0] for info in infos}
        if ips and all(_host_is_private(ip) for ip in ips):
            raise ValueError("Private/local addresses are blocked.")
    return url


FORMATS = {
    # Prefer H.264 + AAC in MP4 so Files/VLC/Photos all play it.
    "best": (
        "bv*[ext=mp4][vcodec^=avc1]+ba[ext=m4a]/"
        "bv*[vcodec^=avc1]+ba/b[ext=mp4]/bv*+ba/b"
    ),
    "smaller": (
        "bv*[height<=720][ext=mp4][vcodec^=avc1]+ba[ext=m4a]/"
        "bv*[height<=720]+ba/b[height<=720][ext=mp4]/b[height<=720]/b"
    ),
    "audio": "ba[ext=m4a]/ba/b",
}


def build_ytdlp_args(url: str, quality: str, out_template: str,
                     ytdlp: str = "yt-dlp", ffmpeg: str = "ffmpeg") -> list[str]:
    """Construct yt-dlp argv safely (list form, never a shell string)."""
    if quality not in FORMATS:
        raise ValueError("Unknown quality choice.")
    args = [
        ytdlp,
        "--no-playlist",
        "--no-progress", "--progress", "--newline",
        "--no-warnings",
        "--socket-timeout", "30",
        "--retries", "3",
        "--fragment-retries", "3",
        # No --cookies / --cookies-from-browser: no login sessions, ever.
        "-f", FORMATS[quality],
        "-o", out_template,
    ]
    if ffmpeg:
        args += ["--ffmpeg-location", ffmpeg]
    if quality == "audio":
        args += ["--extract-audio", "--audio-format", "m4a"]
    else:
        args += ["--merge-output-format", "mp4", "--remux-video", "mp4"]
    args += ["--", url]
    return args


def session_cookie_value(token: str) -> str:
    return hmac.new(token.encode(), b"ace-web-session-v1", hashlib.sha256).hexdigest()


def token_ok(supplied: str, expected: str) -> bool:
    return bool(expected) and hmac.compare_digest(supplied or "", expected)


def parse_range(header: str | None, size: int) -> tuple[int, int] | None:
    """Parse a single HTTP Range. Returns (start, end_inclusive) or None.

    Raises ValueError for an unsatisfiable range.
    """
    if not header:
        return None
    m = re.fullmatch(r"bytes=(\d*)-(\d*)", header.strip())
    if not m or (m.group(1) == "" and m.group(2) == ""):
        return None  # ignore malformed/multi-range; serve full file
    if m.group(1) == "":  # suffix range
        n = int(m.group(2))
        if n <= 0:
            raise ValueError("range not satisfiable")
        return (max(0, size - n), size - 1)
    start = int(m.group(1))
    end = int(m.group(2)) if m.group(2) else size - 1
    if start >= size or end < start:
        raise ValueError("range not satisfiable")
    return (start, min(end, size - 1))


# ---------------------------------------------------------------- jobs
class Job:
    def __init__(self, url: str, quality: str) -> None:
        self.id = uuid.uuid4().hex[:16]
        self.url = url
        self.quality = quality
        self.status = "queued"  # queued|running|done|error
        self.progress = 0.0
        self.error = ""
        self.filename = ""
        self.file_path: Path | None = None
        self.created = time.time()

    def public(self) -> dict:
        return {
            "id": self.id, "status": self.status,
            "progress": round(self.progress, 1), "error": self.error,
            "filename": self.filename,
            "download_url": f"/download/{self.id}" if self.status == "done" else "",
        }


class JobManager:
    def __init__(self, cfg: Config) -> None:
        self.cfg = cfg
        self.jobs: dict[str, Job] = {}
        self.lock = threading.Lock()
        self.semaphore = threading.Semaphore(cfg.max_concurrent)

    def submit(self, url: str, quality: str) -> Job:
        job = Job(url, quality)
        with self.lock:
            self.jobs[job.id] = job
        threading.Thread(target=self._run, args=(job,), daemon=True).start()
        return job

    def get(self, job_id: str) -> Job | None:
        with self.lock:
            return self.jobs.get(job_id)

    def disk_used_bytes(self) -> int:
        total = 0
        if self.cfg.download_dir.exists():
            for p in self.cfg.download_dir.rglob("*"):
                if p.is_file():
                    try:
                        total += p.stat().st_size
                    except OSError:
                        pass
        return total

    def _run(self, job: Job) -> None:
        with self.semaphore:
            job.status = "running"
            job_dir = self.cfg.download_dir / job.id
            try:
                if self.cfg.disk_quota_gb > 0 and (
                    self.disk_used_bytes() >= self.cfg.disk_quota_gb * 1024**3
                ):
                    raise RuntimeError(
                        "Server download folder is full (disk quota). "
                        "Wait for old files to auto-delete or raise ACE_DISK_QUOTA_GB."
                    )
                job_dir.mkdir(parents=True, exist_ok=True)
                out_template = str(job_dir / "%(title).180s.%(ext)s")
                args = build_ytdlp_args(
                    job.url, job.quality, out_template,
                    ytdlp=self.cfg.ytdlp, ffmpeg=self.cfg.ffmpeg,
                )
                proc = subprocess.Popen(
                    args, stdout=subprocess.PIPE, stderr=subprocess.STDOUT,
                    text=True, errors="replace",
                )
                tail: list[str] = []
                assert proc.stdout is not None
                for line in proc.stdout:
                    line = line.strip()
                    if not line:
                        continue
                    tail.append(line)
                    tail = tail[-12:]
                    m = re.search(r"(\d{1,3}(?:\.\d+)?)%", line)
                    if m:
                        job.progress = min(99.0, float(m.group(1)))
                proc.wait()
                if proc.returncode != 0:
                    raise RuntimeError(self._friendly_error(tail))
                files = [p for p in job_dir.iterdir()
                         if p.is_file() and not p.name.endswith((".part", ".ytdl"))]
                if not files:
                    raise RuntimeError("Download finished but no file was produced. Try again.")
                src = max(files, key=lambda p: p.stat().st_size)
                safe = sanitize_filename(src.name)
                dest = job_dir / safe
                if dest != src:
                    if dest.exists():
                        dest.unlink()
                    src.rename(dest)
                job.file_path = dest
                job.filename = safe
                job.progress = 100.0
                job.status = "done"
            except Exception as exc:  # surfaced to the single user in the UI
                job.status = "error"
                job.error = str(exc)[:600]

    @staticmethod
    def _friendly_error(tail: list[str]) -> str:
        text = " ".join(tail)
        low = text.lower()
        if "drm" in low:
            return "This content is DRM-protected; Ace Web will not bypass DRM."
        if "sign in" in low or "login" in low or "cookies" in low:
            return "This link needs a login. Ace Web does not use login cookies."
        if "unsupported url" in low:
            return "That site/link is not supported by yt-dlp."
        if "video unavailable" in low or "private video" in low:
            return "That video is unavailable or private."
        last = tail[-1] if tail else "yt-dlp failed."
        # Strip anything that looks like a token just in case.
        last = re.sub(r"(?i)(token|password)=\S+", r"\1=…", last)
        return f"Download failed: {last[:400]}"

    def cleanup(self) -> None:
        cutoff = time.time() - self.cfg.ttl_hours * 3600
        with self.lock:
            stale = [j for j in self.jobs.values() if j.created < cutoff]
            for j in stale:
                self.jobs.pop(j.id, None)
        if self.cfg.download_dir.exists():
            for child in self.cfg.download_dir.iterdir():
                try:
                    if child.is_dir() and child.stat().st_mtime < cutoff:
                        shutil.rmtree(child, ignore_errors=True)
                except OSError:
                    pass


JOBS = JobManager(CONFIG)

# ---------------------------------------------------------------- rate limit
class RateLimiter:
    def __init__(self, limit: int, window: float = 60.0) -> None:
        self.limit, self.window = limit, window
        self.hits: dict[str, list[float]] = {}
        self.lock = threading.Lock()

    def allow(self, key: str) -> bool:
        now = time.time()
        with self.lock:
            lst = [t for t in self.hits.get(key, []) if now - t < self.window]
            if len(lst) >= self.limit:
                self.hits[key] = lst
                return False
            lst.append(now)
            self.hits[key] = lst
            return True


LOGIN_LIMIT = RateLimiter(10)
SUBMIT_LIMIT = RateLimiter(20)

MIME = {
    ".html": "text/html; charset=utf-8", ".js": "text/javascript; charset=utf-8",
    ".css": "text/css; charset=utf-8", ".webmanifest": "application/manifest+json",
    ".svg": "image/svg+xml", ".mp4": "video/mp4", ".m4a": "audio/mp4",
    ".mp3": "audio/mpeg", ".webm": "video/webm", ".mkv": "video/x-matroska",
}


class Handler(BaseHTTPRequestHandler):
    server_version = "AceWebPrivate/1.0"

    # -- plumbing
    def log_message(self, fmt: str, *args) -> None:  # no URLs/tokens in logs
        print(f"{self.client_address[0]} {self.command} "
              f"{urlparse(self.path).path} {args[1] if len(args) > 1 else ''}")

    def _send_json(self, code: int, obj: dict, extra: dict | None = None) -> None:
        body = json.dumps(obj).encode()
        self.send_response(code)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(body)))
        self._security_headers()
        for k, v in (extra or {}).items():
            self.send_header(k, v)
        self.end_headers()
        self.wfile.write(body)

    def _security_headers(self) -> None:
        self.send_header("X-Content-Type-Options", "nosniff")
        self.send_header("Referrer-Policy", "no-referrer")
        self.send_header("X-Frame-Options", "DENY")
        self.send_header(
            "Content-Security-Policy",
            "default-src 'self'; img-src 'self' data:; media-src 'self'; "
            "style-src 'self'; script-src 'self'",
        )

    def _authed(self) -> bool:
        if not CONFIG.token:
            return False
        cookie = SimpleCookie(self.headers.get("Cookie", ""))
        morsel = cookie.get("ace_session")
        return bool(morsel) and hmac.compare_digest(
            morsel.value, session_cookie_value(CONFIG.token)
        )

    def _require_auth(self) -> bool:
        if self._authed():
            return True
        self._send_json(HTTPStatus.UNAUTHORIZED, {"error": "Login required."})
        return False

    def _read_json(self) -> dict:
        length = min(int(self.headers.get("Content-Length", "0") or 0), 65536)
        raw = self.rfile.read(length) if length else b"{}"
        try:
            data = json.loads(raw or b"{}")
            return data if isinstance(data, dict) else {}
        except json.JSONDecodeError:
            return {}

    # -- routes
    def do_GET(self) -> None:  # noqa: N802
        path = urlparse(self.path).path
        if path == "/healthz":
            return self._send_json(200, {"ok": True})
        if path == "/api/me":
            return self._send_json(200, {"authed": self._authed()})
        if path.startswith("/api/jobs/"):
            if not self._require_auth():
                return
            job = JOBS.get(path.rsplit("/", 1)[-1])
            if not job:
                return self._send_json(404, {"error": "Job not found (maybe it expired)."})
            return self._send_json(200, job.public())
        if path.startswith("/download/"):
            if not self._require_auth():
                return
            return self._download(path.rsplit("/", 1)[-1])
        return self._static(path)

    def do_POST(self) -> None:  # noqa: N802
        path = urlparse(self.path).path
        ip = self.client_address[0]
        if path == "/api/login":
            if not LOGIN_LIMIT.allow(ip):
                return self._send_json(429, {"error": "Too many tries. Wait a minute."})
            data = self._read_json()
            if not token_ok(str(data.get("token", "")), CONFIG.token):
                return self._send_json(401, {"error": "Wrong access token."})
            secure = CONFIG.cookie_secure or (
                self.headers.get("X-Forwarded-Proto", "").lower() == "https"
            )
            cookie = (
                f"ace_session={session_cookie_value(CONFIG.token)}; Path=/; "
                f"Max-Age={30 * 24 * 3600}; HttpOnly; SameSite=Lax"
                + ("; Secure" if secure else "")
            )
            return self._send_json(200, {"ok": True}, {"Set-Cookie": cookie})
        if path == "/api/jobs":
            if not self._require_auth():
                return
            if not SUBMIT_LIMIT.allow(ip):
                return self._send_json(429, {"error": "Too many downloads. Wait a minute."})
            data = self._read_json()
            quality = str(data.get("quality", "best"))
            if quality not in FORMATS:
                return self._send_json(400, {"error": "Pick Best, Smaller, or Audio only."})
            try:
                url = validate_url(str(data.get("url", "")))
            except ValueError as exc:
                return self._send_json(400, {"error": str(exc)})
            job = JOBS.submit(url, quality)
            return self._send_json(202, job.public())
        return self._send_json(404, {"error": "Not found."})

    def _static(self, path: str) -> None:
        if path in ("/", ""):
            path = "/index.html"
        rel = unquote(path).lstrip("/")
        target = (STATIC_DIR / rel).resolve()
        if STATIC_DIR.resolve() not in target.parents and target != STATIC_DIR.resolve():
            return self._send_json(404, {"error": "Not found."})
        if not target.is_file():
            return self._send_json(404, {"error": "Not found."})
        data = target.read_bytes()
        self.send_response(200)
        self.send_header("Content-Type", MIME.get(target.suffix, "application/octet-stream"))
        self.send_header("Content-Length", str(len(data)))
        self.send_header("Cache-Control", "no-cache" if target.suffix == ".html" else "public, max-age=3600")
        self._security_headers()
        self.end_headers()
        self.wfile.write(data)

    def _download(self, job_id: str) -> None:
        job = JOBS.get(job_id)
        if not job or job.status != "done" or not job.file_path:
            return self._send_json(404, {"error": "File not ready or expired."})
        path = job.file_path.resolve()
        # Path-traversal guard: file must live inside the download dir.
        if CONFIG.download_dir not in path.parents or not path.is_file():
            return self._send_json(404, {"error": "File not found."})
        size = path.stat().st_size
        try:
            rng = parse_range(self.headers.get("Range"), size)
        except ValueError:
            self.send_response(416)
            self.send_header("Content-Range", f"bytes */{size}")
            self.end_headers()
            return
        start, end = rng if rng else (0, size - 1)
        length = end - start + 1
        self.send_response(206 if rng else 200)
        self.send_header("Content-Type", MIME.get(path.suffix.lower(), "application/octet-stream"))
        self.send_header("Content-Length", str(length))
        self.send_header("Accept-Ranges", "bytes")
        if rng:
            self.send_header("Content-Range", f"bytes {start}-{end}/{size}")
        filename = sanitize_filename(job.filename or path.name)
        self.send_header(
            "Content-Disposition",
            f"attachment; filename=\"{filename.encode('ascii', 'replace').decode()}\"; "
            f"filename*=UTF-8''{quote(filename)}",
        )
        self._security_headers()
        self.end_headers()
        with path.open("rb") as fh:  # stream; never load whole file in RAM
            fh.seek(start)
            remaining = length
            while remaining > 0:
                chunk = fh.read(min(64 * 1024, remaining))
                if not chunk:
                    break
                try:
                    self.wfile.write(chunk)
                except (BrokenPipeError, ConnectionResetError):
                    break
                remaining -= len(chunk)


def _cleanup_loop() -> None:
    while True:
        time.sleep(900)
        JOBS.cleanup()


def main() -> None:
    if not CONFIG.token:
        raise SystemExit("ACE_TOKEN is required (private access token). See .env.example")
    CONFIG.download_dir.mkdir(parents=True, exist_ok=True)
    JOBS.cleanup()
    threading.Thread(target=_cleanup_loop, daemon=True).start()
    server = ThreadingHTTPServer((CONFIG.host, CONFIG.port), Handler)
    print(f"Ace Web (private) listening on {CONFIG.host}:{CONFIG.port}")
    server.serve_forever()


if __name__ == "__main__":
    main()
