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
from contextlib import contextmanager
import uuid
from http import HTTPStatus
from http.cookies import SimpleCookie
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from urllib.parse import parse_qs, quote, unquote, urlparse

APP_VERSION = "1.1.0"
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
        self.default_quality = "best"
        self.subtitles_default = False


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


FORMAT_ID_RE = re.compile(r"^[A-Za-z0-9._+\-]{1,64}$")
SUBTITLE_LANGS = {"en": "en.*", "he": "he.*", "both": "en.*,he.*"}


def build_ytdlp_args(url: str, quality: str, out_template: str,
                     ytdlp: str = "yt-dlp", ffmpeg: str = "ffmpeg",
                     format_id: str = "", subtitles: bool = False,
                     subtitle_langs: str = "en",
                     audio_format: str = "m4a") -> list[str]:
    """Construct yt-dlp argv safely (list form, never a shell string)."""
    if quality not in FORMATS:
        raise ValueError("Unknown quality choice.")
    if format_id and not FORMAT_ID_RE.match(format_id):
        raise ValueError("Unknown format choice.")
    if audio_format not in ("m4a", "mp3"):
        raise ValueError("Audio format must be M4A or MP3.")
    if format_id:
        # Exact format from Analyze; pair video-only with best audio,
        # fall back to the format alone (combined/audio formats).
        selector = format_id if quality == "audio" else \
            f"{format_id}+ba[ext=m4a]/{format_id}+ba/{format_id}"
    else:
        selector = FORMATS[quality]
    args = [
        ytdlp,
        "--no-playlist",
        "--no-progress", "--progress", "--newline",
        "--no-warnings",
        "--socket-timeout", "30",
        "--retries", "3",
        "--fragment-retries", "3",
        # No --cookies / --cookies-from-browser: no login sessions, ever.
        "-f", selector,
        "-o", out_template,
    ]
    if ffmpeg:
        args += ["--ffmpeg-location", ffmpeg]
    if quality == "audio":
        args += ["--extract-audio", "--audio-format", audio_format]
    else:
        args += ["--merge-output-format", "mp4", "--remux-video", "mp4"]
        if subtitles:
            args += ["--write-subs", "--write-auto-subs",
                     "--sub-langs", SUBTITLE_LANGS.get(subtitle_langs, "en.*"),
                     "--embed-subs"]
    args += ["--", url]
    return args


def build_analyze_args(url: str, ytdlp: str = "yt-dlp") -> list[str]:
    return [ytdlp, "--no-playlist", "--no-warnings", "--socket-timeout", "30",
            "-J", "--", url]


def parse_analyze_info(info: dict) -> dict:
    """Trim yt-dlp -J output to what the Analyze sheet needs. Pure."""
    formats = []
    seen = set()
    for f in info.get("formats") or []:
        fid = str(f.get("format_id") or "")
        if not fid or fid in seen or not FORMAT_ID_RE.match(fid):
            continue
        vcodec = str(f.get("vcodec") or "none")
        acodec = str(f.get("acodec") or "none")
        if vcodec == "none" and acodec == "none":
            continue
        seen.add(fid)
        height = f.get("height") or 0
        size = f.get("filesize") or f.get("filesize_approx") or 0
        formats.append({
            "format_id": fid, "ext": str(f.get("ext") or ""),
            "height": int(height) if isinstance(height, (int, float)) else 0,
            "width": int(f.get("width") or 0) if isinstance(f.get("width"), (int, float)) else 0,
            "fps": f.get("fps") or 0,
            "vcodec": vcodec.split(".")[0], "acodec": acodec.split(".")[0],
            "audio_only": vcodec == "none",
            "size_bytes": int(size) if isinstance(size, (int, float)) else 0,
            "note": str(f.get("format_note") or "")[:40],
        })
    formats.sort(key=lambda x: (x["audio_only"], -x["height"], -x["size_bytes"]))
    return {
        "title": str(info.get("title") or "")[:300],
        "thumbnail": str(info.get("thumbnail") or "")[:1000],
        "duration": int(info.get("duration") or 0) if isinstance(info.get("duration"), (int, float)) else 0,
        "uploader": str(info.get("uploader") or info.get("channel") or "")[:120],
        "site": str(info.get("extractor_key") or info.get("extractor") or "")[:60],
        "formats": formats[:40],
    }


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
# UI stages, in order. The client renders these as a stepper; progress is
# only shown as a percentage when yt-dlp actually reports one.
STAGES = ("checking", "downloading", "preparing", "ready")


def parse_ytdlp_line(line: str) -> tuple[str | None, float | None]:
    """Map one yt-dlp output line to (stage, progress_pct_or_None).

    Pure helper so the stage logic is unit-testable without yt-dlp.
    """
    low = line.lower()
    if any(tag in low for tag in ("[merger]", "[extractaudio]",
                                  "[videoconvertor]", "[fixup")):
        return "preparing", None
    m = re.search(r"(\d{1,3}(?:\.\d+)?)%", line)
    if m:
        return "downloading", min(99.0, float(m.group(1)))
    if "[download] destination" in low or "[download] downloading" in low:
        return "downloading", None
    if line.startswith("[") and "]" in line:
        # Extractor chatter before any download starts.
        return "checking", None
    return None, None


class Job:
    def __init__(self, url: str, quality: str, format_id: str = "",
                 subtitles: bool = False, subtitle_langs: str = "en",
                 audio_format: str = "m4a", title: str = "",
                 thumbnail: str = "", duration: int = 0) -> None:
        self.id = uuid.uuid4().hex[:16]
        self.url = url
        self.quality = quality
        self.status = "queued"  # queued|running|done|error|cancelled
        self.stage = "checking"  # checking|downloading|preparing|ready
        self.progress = 0.0
        self.error = ""
        self.filename = ""
        self.size_bytes = 0
        self.file_path: Path | None = None
        self.created = time.time()
        self.cancelled = False
        self.proc: subprocess.Popen | None = None
        self.format_id = format_id
        self.subtitles = subtitles
        self.subtitle_langs = subtitle_langs
        self.audio_format = audio_format
        self.title = title[:300]
        self.thumbnail = thumbnail[:1000]
        self.duration = duration
        self.kept = False  # kept Library items never auto-expire

    @property
    def media_type(self) -> str:
        ext = Path(self.filename).suffix.lower()
        if ext in (".m4a", ".mp3", ".aac", ".ogg", ".opus", ".wav", ".flac"):
            return "audio"
        if ext in (".mp4", ".webm", ".mkv", ".mov"):
            return "video"
        return "audio" if self.quality == "audio" else "video"

    def public(self, ttl_hours: float = 6) -> dict:
        return {
            "id": self.id, "status": self.status, "stage": self.stage,
            "quality": self.quality,
            "progress": round(self.progress, 1), "error": self.error,
            "filename": self.filename, "size_bytes": self.size_bytes,
            "title": self.title, "thumbnail": self.thumbnail,
            "duration": self.duration, "kept": self.kept,
            "media_type": self.media_type, "format_id": self.format_id,
            "created_at": int(self.created),
            "expires_at": int(self.created + ttl_hours * 3600),
            "download_url": f"/download/{self.id}" if self.status == "done" else "",
        }


class JobManager:
    def __init__(self, cfg: Config) -> None:
        self.cfg = cfg
        self.jobs: dict[str, Job] = {}
        self.lock = threading.Lock()
        self._gate = threading.Condition()
        self._active = 0

    # -- persistence (Library + settings live in the download volume)
    def _library_file(self) -> Path:
        return self.cfg.download_dir / ".ace-library.json"

    def _settings_file(self) -> Path:
        return self.cfg.download_dir / ".ace-settings.json"

    def save_library(self) -> None:
        items = []
        with self.lock:
            done = [j for j in self.jobs.values() if j.status == "done"]
        for j in done:
            items.append({
                "id": j.id, "url": j.url, "quality": j.quality,
                "filename": j.filename, "size_bytes": j.size_bytes,
                "title": j.title, "thumbnail": j.thumbnail,
                "duration": j.duration, "kept": j.kept,
                "created": j.created, "format_id": j.format_id,
            })
        try:
            self.cfg.download_dir.mkdir(parents=True, exist_ok=True)
            tmp = self._library_file().with_suffix(".tmp")
            tmp.write_text(json.dumps(items))
            tmp.replace(self._library_file())
        except OSError:
            pass

    def load_library(self) -> None:
        try:
            items = json.loads(self._library_file().read_text())
        except (OSError, json.JSONDecodeError):
            return
        for it in items if isinstance(items, list) else []:
            try:
                job = Job(str(it["url"]), str(it.get("quality", "best")),
                          format_id=str(it.get("format_id", "")),
                          title=str(it.get("title", "")),
                          thumbnail=str(it.get("thumbnail", "")),
                          duration=int(it.get("duration", 0)))
                job.id = str(it["id"])
                job.filename = sanitize_filename(str(it["filename"]))
                job.file_path = self.cfg.download_dir / job.id / job.filename
                if not job.file_path.is_file():
                    continue
                job.size_bytes = job.file_path.stat().st_size
                job.kept = bool(it.get("kept"))
                job.created = float(it.get("created", time.time()))
                job.progress, job.stage, job.status = 100.0, "ready", "done"
                with self.lock:
                    self.jobs[job.id] = job
            except (KeyError, TypeError, ValueError):
                continue

    def load_settings(self) -> None:
        try:
            data = json.loads(self._settings_file().read_text())
        except (OSError, json.JSONDecodeError):
            return
        self.apply_settings(data, save=False)

    def apply_settings(self, data: dict, save: bool = True) -> dict:
        if data.get("default_quality") in FORMATS:
            self.cfg.default_quality = data["default_quality"]
        try:
            ttl = float(data.get("ttl_hours", self.cfg.ttl_hours))
            self.cfg.ttl_hours = min(168.0, max(1.0, ttl))
        except (TypeError, ValueError):
            pass
        try:
            mc = int(data.get("max_concurrent", self.cfg.max_concurrent))
            self.cfg.max_concurrent = min(4, max(1, mc))
        except (TypeError, ValueError):
            pass
        if isinstance(data.get("subtitles_default"), bool):
            self.cfg.subtitles_default = data["subtitles_default"]
        settings = self.settings()
        if save:
            try:
                self.cfg.download_dir.mkdir(parents=True, exist_ok=True)
                tmp = self._settings_file().with_suffix(".tmp")
                tmp.write_text(json.dumps(settings))
                tmp.replace(self._settings_file())
            except OSError:
                pass
        with self._gate:
            self._gate.notify_all()
        return settings

    def settings(self) -> dict:
        return {"default_quality": self.cfg.default_quality,
                "ttl_hours": self.cfg.ttl_hours,
                "max_concurrent": self.cfg.max_concurrent,
                "subtitles_default": self.cfg.subtitles_default}

    def submit(self, url: str, quality: str, **kw) -> Job:
        job = Job(url, quality, **kw)
        with self.lock:
            self.jobs[job.id] = job
        threading.Thread(target=self._run, args=(job,), daemon=True).start()
        return job

    def list_jobs(self) -> list[Job]:
        with self.lock:
            return sorted(self.jobs.values(), key=lambda j: -j.created)

    def library(self, query: str = "", media: str = "all",
                sort: str = "newest") -> list[Job]:
        items = [j for j in self.list_jobs() if j.status == "done"]
        if media in ("video", "audio"):
            items = [j for j in items if j.media_type == media]
        if query:
            q = query.lower()
            items = [j for j in items
                     if q in j.filename.lower() or q in j.title.lower()]
        if sort == "oldest":
            items.sort(key=lambda j: j.created)
        elif sort == "largest":
            items.sort(key=lambda j: -j.size_bytes)
        elif sort == "name":
            items.sort(key=lambda j: j.filename.lower())
        return items

    def get(self, job_id: str) -> Job | None:
        with self.lock:
            return self.jobs.get(job_id)

    def cancel(self, job_id: str) -> Job | None:
        """Cancel a queued/running job. Returns None if unknown.

        Finished jobs are returned unchanged (caller maps to 409).
        """
        job = self.get(job_id)
        if job is None:
            return None
        if job.status in ("queued", "running"):
            job.cancelled = True
            job.status = "cancelled"
            job.error = "Cancelled."
            proc = job.proc
            if proc is not None and proc.poll() is None:
                proc.terminate()
        return job

    def disk_used_bytes(self) -> int:
        total = 0
        if self.cfg.download_dir.exists():
            for p in self.cfg.download_dir.rglob("*"):
                if p.is_file() and not p.name.startswith(".ace-"):
                    try:
                        total += p.stat().st_size
                    except OSError:
                        pass
        return total

    @contextmanager
    def _slot(self, job: Job):
        # Concurrency gate honoring live settings changes (1-4).
        with self._gate:
            while self._active >= self.cfg.max_concurrent and not job.cancelled:
                self._gate.wait(timeout=0.5)
            self._active += 1
        try:
            yield
        finally:
            with self._gate:
                self._active -= 1
                self._gate.notify_all()

    def _run(self, job: Job) -> None:
        with self._slot(job):
            if job.cancelled:
                return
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
                    format_id=job.format_id, subtitles=job.subtitles,
                    subtitle_langs=job.subtitle_langs,
                    audio_format=job.audio_format,
                )
                proc = subprocess.Popen(
                    args, stdout=subprocess.PIPE, stderr=subprocess.STDOUT,
                    text=True, errors="replace",
                )
                job.proc = proc
                if job.cancelled:
                    proc.terminate()
                tail: list[str] = []
                assert proc.stdout is not None
                for line in proc.stdout:
                    line = line.strip()
                    if not line:
                        continue
                    tail.append(line)
                    tail = tail[-12:]
                    stage, pct = parse_ytdlp_line(line)
                    # Stages only move forward; a second stream restarting
                    # at 0% must not send the UI back to "checking".
                    if stage and STAGES.index(stage) > STAGES.index(job.stage):
                        job.stage = stage
                    if pct is not None:
                        job.progress = max(job.progress, pct) \
                            if job.stage == "downloading" else pct
                proc.wait()
                if job.cancelled:
                    return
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
                if job.cancelled:
                    return
                job.file_path = dest
                job.filename = safe
                job.size_bytes = dest.stat().st_size
                job.progress = 100.0
                job.stage = "ready"
                job.status = "done"
                self.save_library()
            except Exception as exc:  # surfaced to the single user in the UI
                if job.cancelled:
                    return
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
        # Kept Library items never auto-expire; everything else does.
        cutoff = time.time() - self.cfg.ttl_hours * 3600
        with self.lock:
            stale = [j for j in self.jobs.values()
                     if j.created < cutoff and not j.kept
                     and j.status not in ("queued", "running")]
            for j in stale:
                self.jobs.pop(j.id, None)
            kept_ids = {j.id for j in self.jobs.values() if j.kept}
        if self.cfg.download_dir.exists():
            for child in self.cfg.download_dir.iterdir():
                try:
                    if (child.is_dir() and child.name not in kept_ids
                            and child.stat().st_mtime < cutoff):
                        shutil.rmtree(child, ignore_errors=True)
                except OSError:
                    pass
        self.save_library()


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
            return self._send_json(200, {"ok": True, "version": APP_VERSION})
        if path == "/api/me":
            return self._send_json(200, {"authed": self._authed(),
                                         "version": APP_VERSION,
                                         "ttl_hours": CONFIG.ttl_hours})
        if path == "/api/jobs":
            if not self._require_auth():
                return
            return self._send_json(200, {"jobs": [
                j.public(CONFIG.ttl_hours) for j in JOBS.list_jobs()]})
        if path == "/api/library":
            if not self._require_auth():
                return
            qs = parse_qs(urlparse(self.path).query)
            items = JOBS.library(qs.get("q", [""])[0],
                                 qs.get("type", ["all"])[0],
                                 qs.get("sort", ["newest"])[0])
            return self._send_json(200, {
                "items": [j.public(CONFIG.ttl_hours) for j in items],
                "storage_bytes": JOBS.disk_used_bytes(),
                "ttl_hours": CONFIG.ttl_hours})
        if path == "/api/settings":
            if not self._require_auth():
                return
            return self._send_json(200, JOBS.settings())
        if path.startswith("/api/jobs/"):
            if not self._require_auth():
                return
            job = JOBS.get(path.rsplit("/", 1)[-1])
            if not job:
                return self._send_json(404, {"error": "Job not found (maybe it expired)."})
            return self._send_json(200, job.public(CONFIG.ttl_hours))
        if path.startswith("/download/"):
            if not self._require_auth():
                return
            return self._download(path.rsplit("/", 1)[-1])
        if path.startswith("/stream/"):
            if not self._require_auth():
                return
            return self._download(path.rsplit("/", 1)[-1], inline=True)
        return self._static(path)

    def do_DELETE(self) -> None:  # noqa: N802
        path = urlparse(self.path).path
        if path.startswith("/api/library/"):
            if not self._require_auth():
                return
            job = JOBS.get(path.rsplit("/", 1)[-1])
            if not job or job.status != "done":
                return self._send_json(404, {"error": "Library item not found."})
            with JOBS.lock:
                JOBS.jobs.pop(job.id, None)
            job_dir = CONFIG.download_dir / job.id
            if job_dir.is_dir() and CONFIG.download_dir in job_dir.resolve().parents:
                shutil.rmtree(job_dir, ignore_errors=True)
            JOBS.save_library()
            return self._send_json(200, {"ok": True})
        return self._send_json(404, {"error": "Not found."})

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
        if path == "/api/logout":
            return self._send_json(
                200, {"ok": True},
                {"Set-Cookie": "ace_session=; Path=/; Max-Age=0; HttpOnly; SameSite=Lax"})
        if path.startswith("/api/jobs/") and path.endswith("/cancel"):
            if not self._require_auth():
                return
            job_id = path[len("/api/jobs/"):-len("/cancel")]
            job = JOBS.cancel(job_id)
            if job is None:
                return self._send_json(404, {"error": "Job not found (maybe it expired)."})
            if job.status in ("done", "error"):
                return self._send_json(409, {"error": "That download already finished.",
                                             "job": job.public(CONFIG.ttl_hours)})
            return self._send_json(200, job.public(CONFIG.ttl_hours))
        if path == "/api/analyze":
            if not self._require_auth():
                return
            if not SUBMIT_LIMIT.allow(ip):
                return self._send_json(429, {"error": "Too many checks. Wait a minute."})
            data = self._read_json()
            try:
                url = validate_url(str(data.get("url", "")))
            except ValueError as exc:
                return self._send_json(400, {"error": str(exc)})
            try:
                proc = subprocess.run(
                    build_analyze_args(url, CONFIG.ytdlp),
                    capture_output=True, text=True, timeout=90)
            except (OSError, subprocess.TimeoutExpired):
                return self._send_json(502, {"error":
                    "Could not check that link. It may be slow, private, "
                    "or unsupported. You can still try downloading it."})
            if proc.returncode != 0:
                tail = (proc.stderr or proc.stdout or "").strip().splitlines()
                friendly = JobManager._friendly_error(tail[-12:])
                return self._send_json(422, {"error": friendly})
            try:
                info = json.loads(proc.stdout)
            except json.JSONDecodeError:
                return self._send_json(502, {"error":
                    "Could not read that link's details. "
                    "You can still try downloading it."})
            return self._send_json(200, parse_analyze_info(info))
        if path == "/api/settings":
            if not self._require_auth():
                return
            return self._send_json(200, JOBS.apply_settings(self._read_json()))
        if path.startswith("/api/jobs/") and path.endswith("/retry"):
            if not self._require_auth():
                return
            old = JOBS.get(path[len("/api/jobs/"):-len("/retry")])
            if not old:
                return self._send_json(404, {"error": "Job not found (maybe it expired)."})
            job = JOBS.submit(old.url, old.quality, format_id=old.format_id,
                              subtitles=old.subtitles,
                              subtitle_langs=old.subtitle_langs,
                              audio_format=old.audio_format, title=old.title,
                              thumbnail=old.thumbnail, duration=old.duration)
            return self._send_json(202, job.public(CONFIG.ttl_hours))
        if path.startswith("/api/library/"):
            if not self._require_auth():
                return
            parts = path.strip("/").split("/")
            job = JOBS.get(parts[2]) if len(parts) == 4 else None
            if not job or job.status != "done":
                return self._send_json(404, {"error": "Library item not found."})
            data = self._read_json()
            if parts[3] == "keep":
                job.kept = bool(data.get("kept"))
            elif parts[3] == "rename":
                new_name = sanitize_filename(str(data.get("filename", "")))
                # Keep the real extension so players still recognize it.
                ext = Path(job.filename).suffix
                if ext and not new_name.lower().endswith(ext.lower()):
                    new_name = sanitize_filename(
                        Path(new_name).stem + ext)
                dest = job.file_path.parent / new_name
                if dest != job.file_path:
                    if dest.exists():
                        return self._send_json(409, {"error":
                            "Another file already has that name."})
                    job.file_path.rename(dest)
                    job.file_path = dest
                job.filename = new_name
                if job.title:
                    job.title = Path(new_name).stem
            else:
                return self._send_json(404, {"error": "Not found."})
            JOBS.save_library()
            return self._send_json(200, job.public(CONFIG.ttl_hours))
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
                format_id = str(data.get("format_id", ""))
                if format_id and not FORMAT_ID_RE.match(format_id):
                    raise ValueError("Unknown format choice.")
                audio_format = str(data.get("audio_format", "m4a"))
                if audio_format not in ("m4a", "mp3"):
                    raise ValueError("Audio format must be M4A or MP3.")
                subtitle_langs = str(data.get("subtitle_langs", "en"))
                if subtitle_langs not in SUBTITLE_LANGS:
                    raise ValueError("Unknown subtitle language.")
            except ValueError as exc:
                return self._send_json(400, {"error": str(exc)})
            duration = data.get("duration", 0)
            job = JOBS.submit(
                url, quality, format_id=format_id,
                subtitles=bool(data.get("subtitles")),
                subtitle_langs=subtitle_langs, audio_format=audio_format,
                title=str(data.get("title", ""))[:300],
                thumbnail=str(data.get("thumbnail", ""))[:1000],
                duration=int(duration) if isinstance(duration, (int, float)) else 0)
            return self._send_json(202, job.public(CONFIG.ttl_hours))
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

    def _download(self, job_id: str, inline: bool = False) -> None:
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
        disposition = "inline" if inline else "attachment"
        self.send_header(
            "Content-Disposition",
            f"{disposition}; filename=\"{filename.encode('ascii', 'replace').decode()}\"; "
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
    JOBS.load_settings()
    JOBS.load_library()
    JOBS.cleanup()
    threading.Thread(target=_cleanup_loop, daemon=True).start()
    server = ThreadingHTTPServer((CONFIG.host, CONFIG.port), Handler)
    print(f"Ace Web (private) listening on {CONFIG.host}:{CONFIG.port}")
    server.serve_forever()


if __name__ == "__main__":
    main()
