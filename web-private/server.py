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
import signal
import socket
import subprocess
import threading
import time
import unicodedata
import struct
import zlib
from contextlib import contextmanager
import uuid
from http import HTTPStatus
from http.cookies import SimpleCookie
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from urllib.parse import parse_qs, quote, unquote, urlparse
import urllib.error
import urllib.request

APP_VERSION = "1.7.0"
BASE_DIR = Path(__file__).resolve().parent
STATIC_DIR = BASE_DIR / "static"


# ---------------------------------------------------------------- PWA icons
# PNG icons generated in code (no binary assets in repo): navy rounded
# square + coral/amber Y, same geometry as static/icon.svg (512 grid).
_ICON_CACHE: dict[int, bytes] = {}
_Y_ARMS = [(112,104),(256,304),(400,104),(336,104),(256,216),(176,104)]
_Y_STEM = [(224,272),(288,272),(256,416)]

def _in_poly(x: float, y: float, poly) -> bool:
    inside = False
    j = len(poly) - 1
    for i in range(len(poly)):
        xi, yi = poly[i]; xj, yj = poly[j]
        if (yi > y) != (yj > y) and x < (xj - xi) * (y - yi) / (yj - yi) + xi:
            inside = not inside
        j = i
    return inside

def icon_png(size: int) -> bytes:
    """Valid RGB PNG at exact size (180/192/512 for iOS/manifest)."""
    if size in _ICON_CACHE:
        return _ICON_CACHE[size]
    k = size / 512.0
    raw = bytearray()
    for yy in range(size):
        raw.append(0)
        for xx in range(size):
            x, y = xx / k, yy / k
            if _in_poly(x, y, _Y_ARMS):
                raw += bytes((255, 107, 74))
            elif _in_poly(x, y, _Y_STEM):
                raw += bytes((255, 176, 32))
            else:
                raw += bytes((13, 21, 48))
    def chunk(tag: bytes, data: bytes) -> bytes:
        return (struct.pack(">I", len(data)) + tag + data
                + struct.pack(">I", zlib.crc32(tag + data) & 0xffffffff))
    png = (b"\x89PNG\r\n\x1a\n"
           + chunk(b"IHDR", struct.pack(">IIBBBBB", size, size, 8, 2, 0, 0, 0))
           + chunk(b"IDAT", zlib.compress(bytes(raw), 9))
           + chunk(b"IEND", b""))
    _ICON_CACHE[size] = png
    return png

# ---------------------------------------------------------------- config
def _env_float(name: str, default: float) -> float:
    try:
        return float(os.environ.get(name, "") or default)
    except ValueError:
        return default


def resolve_tool_path(name: str) -> str:
    """Absolute executable path for a tool name/path, or "" if absent.

    yt-dlp --ffmpeg-location needs a real path: passing the bare name
    "ffmpeg" makes its postprocessor check report ffmpeg unavailable
    even when /usr/bin/ffmpeg exists.
    """
    if not name:
        return ""
    p = Path(name)
    if p.is_absolute():
        return str(p) if p.is_file() and os.access(p, os.X_OK) else ""
    return shutil.which(name) or ""


class Config:
    def __init__(self) -> None:
        self.token = os.environ.get("ACE_TOKEN", "")
        self.host = os.environ.get("ACE_HOST", "0.0.0.0")
        self.port = int(os.environ.get("ACE_PORT", "8765"))
        self.download_dir = Path(
            os.environ.get("ACE_DOWNLOAD_DIR", str(BASE_DIR / "downloads"))
        ).resolve()
        self.ttl_hours = _env_float("ACE_TTL_HOURS", 6)
        # Default 1 job x 8 connections = APK per-file socket budget.
        self.max_concurrent = max(1, int(os.environ.get("ACE_MAX_CONCURRENT", "1")))
        # 0 = no quota guard. There is deliberately NO per-file size cap.
        self.disk_quota_gb = _env_float("ACE_DISK_QUOTA_GB", 0)
        self.ytdlp = resolve_tool_path(os.environ.get("ACE_YTDLP", "yt-dlp")) \
            or os.environ.get("ACE_YTDLP", "yt-dlp")
        # BUG1 fix: yt-dlp's postprocessor check fails on a bare "ffmpeg"
        # name, so always resolve to an absolute path (or "" if absent).
        self.ffmpeg = resolve_tool_path(os.environ.get("ACE_FFMPEG", "ffmpeg"))
        self.aria2c = resolve_tool_path(os.environ.get("ACE_ARIA2C", "aria2c"))
        self.cookie_secure = os.environ.get("ACE_COOKIE_SECURE", "").lower() in (
            "1", "true", "yes",
        )
        self.default_quality = "best"
        self.subtitles_default = False
        # Download cover art alongside media and embed it into audio.
        self.cover_art = True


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


def ascii_filename(name: str, fallback: str = "ace-download") -> str:
    """ASCII-safe download name (iOS bidi-mangles Hebrew/Latin mixes:
    extension lands mid-name). Latin words survive, other scripts drop,
    extension always last. UTF-8 original rides in filename*."""
    name = sanitize_filename(name, fallback)
    stem, dot, ext = name.rpartition(".")
    if not (dot and 1 <= len(ext) <= 5 and ext.isascii()):
        stem, ext = name, ""
    stem = unicodedata.normalize("NFKD", stem).encode("ascii", "ignore").decode()
    stem = re.sub(r"[^A-Za-z0-9 _-]+", " ", stem)
    stem = re.sub(r"\s+", " ", stem).strip(" .-_")
    if not stem:
        stem = fallback
    return stem[:120].rstrip(" .-_") + ("." + ext.lower() if ext else "")


def content_disposition(filename: str, disposition: str = "attachment",
                        fallback: str = "ace-download") -> str:
    """RFC 6266: ASCII filename= for iOS + filename*=UTF-8 original."""
    safe = sanitize_filename(filename, fallback)
    return (f'{disposition}; filename="{ascii_filename(safe, fallback)}"; '
            f"filename*=UTF-8''{quote(safe)}")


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
    if resolve and _resolves_only_private(parsed.hostname):
        raise ValueError("Private/local addresses are blocked.")
    return url


def _resolves_only_private(host: str) -> bool:
    """SSRF guard: True if DNS resolves and every answer is private.

    If DNS fails, return False and let the real fetch produce its error.
    """
    try:
        infos = socket.getaddrinfo(host, None)
    except OSError:
        return False
    ips = {info[4][0] for info in infos}
    return bool(ips) and all(_host_is_private(ip) for ip in ips)


# ---------------------------------------------------------------- thumbnails
# Same-origin /thumb proxy: iOS Safari + CSP blocked hotlinked thumbs
# (the broken "?" images). Only known cover-art hosts are proxied.
THUMB_HOSTS = {"i.ytimg.com", "yt3.googleusercontent.com",
               "lh3.googleusercontent.com"}
THUMB_HOST_SUFFIXES = (".sndcdn.com",)
THUMB_MAX_BYTES = 2 * 1024 * 1024


def is_thumb_host_allowed(host: str) -> bool:
    host = (host or "").lower().rstrip(".")
    return host in THUMB_HOSTS or host == "sndcdn.com" \
        or host.endswith(THUMB_HOST_SUFFIXES)


def normalize_thumbnail_url(url: str) -> str:
    """Clean a thumbnail URL: http->https, else "" if unusable. Pure."""
    url = (url or "").strip()[:1000]
    if not url:
        return ""
    parsed = urlparse(url)
    if parsed.scheme not in ("http", "https") or not parsed.hostname:
        return ""
    if parsed.username or parsed.password \
            or _host_is_private(parsed.hostname):
        return ""
    if parsed.scheme == "http":
        url = "https://" + url[len("http://"):]
    return url


def thumb_proxy_url(url: str) -> str:
    """Same-origin proxy URL for an allowlisted thumb, else ""."""
    url = normalize_thumbnail_url(url)
    if not url or not is_thumb_host_allowed(urlparse(url).hostname or ""):
        return ""
    return "/thumb?u=" + quote(url, safe="")


def validate_thumb_url(url: str) -> str:
    """Return normalized allowlisted thumb URL or raise ValueError."""
    url = normalize_thumbnail_url(url)
    if not url:
        raise ValueError("Bad thumbnail URL.")
    host = urlparse(url).hostname or ""
    if not is_thumb_host_allowed(host):
        raise ValueError("Thumbnail host not allowed.")
    if _resolves_only_private(host):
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
                     audio_format: str = "m4a",
                     cover_art: bool = False,
                     aria2c: str = "") -> list[str]:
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
        # APK parity (fast protocol): 8 concurrent fragments, 64KiB
        # buffer, 20s socket timeout, 10 retries/fragment-retries.
        "--socket-timeout", "20",
        "--retries", "10",
        "--fragment-retries", "10",
        "--concurrent-fragments", "8",
        "--buffer-size", "64K",
        # Pause/resume: a paused job keeps its .part files; resuming
        # re-runs yt-dlp in the same folder and --continue picks up
        # where it left off instead of starting over.
        "--continue",
        # No --cookies / --cookies-from-browser: no login sessions, ever.
        "-f", selector,
        "-o", out_template,
    ]
    ffmpeg_abs = resolve_tool_path(ffmpeg)
    if ffmpeg_abs:  # absolute path only; bare names break postprocessing
        args += ["--ffmpeg-location", ffmpeg_abs]
    aria2c_abs = resolve_tool_path(aria2c)
    if aria2c_abs:
        # Direct files: 8 connections like the APK segmented downloader
        # (APK segment >=512KiB; aria2 floor is 1MiB). Outbound only.
        args += ["--downloader", "aria2c",
                 "--downloader-args",
                 "aria2c:-x 8 -s 8 -k 1M -c --max-tries=8 "
                 "--retry-wait=2 --file-allocation=none"]
    if cover_art:
        # Saved next to the media as <title>.jpg/.webp/...; Ace then
        # embeds it into audio files itself (see embed_cover_art) and
        # offers it as its own download. --embed-thumbnail is avoided:
        # it needs extra Python packages on some formats.
        args += ["--write-thumbnail"]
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
        "thumbnail": normalize_thumbnail_url(str(info.get("thumbnail") or "")),
        "duration": int(info.get("duration") or 0) if isinstance(info.get("duration"), (int, float)) else 0,
        "uploader": str(info.get("uploader") or info.get("channel") or "")[:120],
        "site": str(info.get("extractor_key") or info.get("extractor") or "")[:60],
        "formats": formats[:40],
    }


# ---------------------------------------------------------------- search
# Discovery search goes through yt-dlp's own search extractors only
# (YouTube / SoundCloud). No piracy indexes, no login cookies, no DRM
# bypass: a result is just a normal public link fed into Analyze.
SEARCH_SOURCES = {"youtube": "ytsearch", "soundcloud": "scsearch"}
SEARCH_LIMIT = 12


def validate_search_query(query: str) -> str:
    query = re.sub(r"\s+", " ", (query or "")).strip()
    if len(query) < 2:
        raise ValueError("Type at least 2 characters to search.")
    if len(query) > 120:
        raise ValueError("That search is too long.")
    if "://" in query:
        raise ValueError("That looks like a link — paste it in the link box "
                         "above and tap Check link.")
    return query


def build_search_args(query: str, source: str = "youtube",
                      limit: int = SEARCH_LIMIT,
                      ytdlp: str = "yt-dlp") -> list[str]:
    if source not in SEARCH_SOURCES:
        raise ValueError("Search YouTube or SoundCloud.")
    limit = min(20, max(1, int(limit)))
    # The whole "ytsearch12:<query>" is one argv after "--", so a query
    # starting with "-" can never become a yt-dlp option.
    target = f"{SEARCH_SOURCES[source]}{limit}:{query}"
    return [ytdlp, "--flat-playlist", "--no-warnings",
            "--socket-timeout", "20", "-J", "--", target]


def _best_thumbnail(entry: dict) -> str:
    thumb = normalize_thumbnail_url(str(entry.get("thumbnail") or ""))
    if thumb:
        return thumb
    thumbs = [t for t in (entry.get("thumbnails") or [])
              if isinstance(t, dict) and t.get("url")]
    if not thumbs:
        return ""
    # Prefer a mid-size thumb: big enough for a card, not the huge one.
    thumbs.sort(key=lambda t: (t.get("width") or 0))
    pick = next((t for t in thumbs if (t.get("width") or 0) >= 320),
                thumbs[-1])
    return normalize_thumbnail_url(str(pick["url"]))


def parse_search_info(info: dict, source: str = "youtube") -> list[dict]:
    """Trim yt-dlp search -J output to result cards. Pure."""
    results, seen = [], set()
    for entry in info.get("entries") or []:
        if not isinstance(entry, dict):
            continue
        url = str(entry.get("webpage_url") or entry.get("url") or "")
        if source == "youtube" and not url.startswith("http") \
                and entry.get("id"):
            url = f"https://www.youtube.com/watch?v={entry['id']}"
        try:
            url = validate_url(url, resolve=False)
        except ValueError:
            continue
        if url in seen:
            continue
        seen.add(url)
        duration = entry.get("duration")
        results.append({
            "title": str(entry.get("title") or "Untitled")[:300],
            "url": url,
            "thumbnail": _best_thumbnail(entry),
            "duration": int(duration) if isinstance(duration, (int, float)) else 0,
            "uploader": str(entry.get("uploader") or entry.get("channel")
                            or "")[:120],
            "site": "YouTube" if source == "youtube" else "SoundCloud",
        })
        if len(results) >= SEARCH_LIMIT:
            break
    return results


# ---------------------------------------------------------------- playlists import
# Public metadata only: Spotify embed page JSON, YouTube flat playlist.
# No DRM bypass, no login cookies. Spotify tracks are matched to public
# YouTube/SoundCloud results; unmatched tracks stay honestly unmatched.
PLAYLIST_MAX_TRACKS = 50
_SPOTIFY_RE = re.compile(
    r"open\.spotify\.com/(?:intl-[a-z-]+/)?(playlist|album)/([A-Za-z0-9]+)")
_YT_PLAYLIST_RE = re.compile(r"(?:youtube\.com|music\.youtube\.com)/playlist\?[^#]*\blist=([A-Za-z0-9_-]+)")


def classify_input(text: str) -> dict:
    """One-bar routing: playlist link / link / search query. Pure."""
    t = (text or "").strip()
    m = _SPOTIFY_RE.search(t)
    if m:
        return {"kind": "playlist", "source": "spotify",
                "playlist_type": m.group(1), "id": m.group(2)}
    m = _YT_PLAYLIST_RE.search(t)
    if m or ("list=" in t and ("youtube.com" in t or "youtu.be" in t)):
        return {"kind": "playlist", "source": "youtube",
                "playlist_type": "playlist", "id": m.group(1) if m else ""}
    urls = re.findall(r"https?://[^\s<>\"']+", t)
    if urls:
        return {"kind": "url", "url": urls[0].rstrip("),.;")}
    return {"kind": "query", "query": re.sub(r"\s+", " ", t)}


def _norm_tokens(text: str) -> set[str]:
    text = unicodedata.normalize("NFKD", (text or "").lower())
    text = re.sub(r"\(.*?\)|\[.*?\]", " ", text)
    stop = {"official", "video", "audio", "lyrics", "lyric", "hd", "hq",
            "remaster", "remastered", "feat", "ft", "the", "a", "an"}
    return {w for w in re.findall(r"[^\W_]+", text, re.UNICODE)
            if len(w) > 1 and w not in stop}


def match_score(track: dict, cand: dict) -> float:
    """0..1 title+artist token overlap with duration tolerance. Pure."""
    want = _norm_tokens(f"{track.get('artist','')} {track.get('title','')}")
    got = _norm_tokens(f"{cand.get('uploader','')} {cand.get('title','')}")
    if not want or not got:
        return 0.0
    score = len(want & got) / max(1, len(want))
    td, cd = track.get("duration") or 0, cand.get("duration") or 0
    if td and cd:
        diff = abs(td - cd)
        if diff <= 5:
            score = min(1.0, score + 0.15)
        elif diff <= 15:
            score = min(1.0, score + 0.05)
        elif diff > 60:
            score *= 0.55
    return round(score, 3)


def best_match(track: dict, candidates: list[dict]) -> dict:
    scored = sorted(((match_score(track, c), c) for c in candidates),
                    key=lambda x: -x[0])
    if not scored or scored[0][0] < 0.5:
        return {"matched": False,
                "confidence": scored[0][0] if scored else 0.0,
                "match": None}
    conf, cand = scored[0]
    return {"matched": True, "confidence": conf, "match": cand}


def parse_spotify_embed(html_text: str) -> dict:
    """Extract playlist name + tracks from Spotify embed __NEXT_DATA__. Pure."""
    m = re.search(r'<script id="__NEXT_DATA__"[^>]*>(.*?)</script>',
                  html_text or "", re.S)
    if not m:
        raise ValueError("Could not read that Spotify playlist. "
                         "Is it public?")
    try:
        data = json.loads(m.group(1))
    except json.JSONDecodeError:
        raise ValueError("Could not read that Spotify playlist.")
    entity = {}
    def walk(node):
        nonlocal entity
        if isinstance(node, dict):
            if isinstance(node.get("trackList"), list) and node["trackList"]:
                entity = node
                return True
            return any(walk(v) for v in node.values())
        if isinstance(node, list):
            return any(walk(v) for v in node)
        return False
    walk(data)
    tracks = []
    for item in (entity.get("trackList") or [])[:PLAYLIST_MAX_TRACKS]:
        if not isinstance(item, dict):
            continue
        title = str(item.get("title") or "").strip()
        if not title:
            continue
        dur_ms = item.get("duration") or 0
        tracks.append({
            "title": title[:300],
            "artist": str(item.get("subtitle") or "")[:200],
            "duration": int(dur_ms / 1000) if isinstance(dur_ms, (int, float)) else 0,
        })
    if not tracks:
        raise ValueError("No tracks found in that Spotify playlist. "
                         "Is it public?")
    return {"name": str(entity.get("name") or "Spotify playlist")[:120],
            "tracks": tracks}


def parse_yt_playlist_info(info: dict) -> dict:
    tracks = []
    for entry in (info.get("entries") or [])[:PLAYLIST_MAX_TRACKS]:
        if not isinstance(entry, dict) or not entry.get("id"):
            continue
        dur = entry.get("duration")
        url = str(entry.get("webpage_url") or
                  f"https://www.youtube.com/watch?v={entry['id']}")
        tracks.append({
            "title": str(entry.get("title") or "Untitled")[:300],
            "artist": str(entry.get("uploader") or entry.get("channel") or "")[:200],
            "duration": int(dur) if isinstance(dur, (int, float)) else 0,
            "url": url,
            "thumbnail": _best_thumbnail(entry),
        })
    return {"name": str(info.get("title") or "YouTube playlist")[:120],
            "tracks": tracks}


def run_search(query: str, source: str, limit: int = SEARCH_LIMIT) -> list[dict]:
    args = build_search_args(query, source, limit=limit, ytdlp=CONFIG.ytdlp)
    proc = subprocess.run(args, capture_output=True, text=True, timeout=60)
    if proc.returncode != 0:
        tail = (proc.stderr or proc.stdout or "").strip().splitlines()
        raise RuntimeError(JobManager._friendly_error(tail[-12:]))
    return parse_search_info(json.loads(proc.stdout), source)


def search_all(query: str) -> dict:
    """YouTube + SoundCloud together, interleaved, partial failure honest."""
    results, errors = [], {}
    per_source = {}
    def fetch(source):
        try:
            per_source[source] = run_search(query, source, limit=8)
        except Exception as exc:  # noqa: BLE001 - reported to user
            errors[source] = str(exc)[:200]
            per_source[source] = []
    threads = [threading.Thread(target=fetch, args=(s,))
               for s in ("youtube", "soundcloud")]
    for t in threads:
        t.start()
    for t in threads:
        t.join(timeout=70)
    seen = set()
    for i in range(8):
        for source in ("youtube", "soundcloud"):
            lst = per_source.get(source) or []
            if i < len(lst) and lst[i]["url"] not in seen:
                seen.add(lst[i]["url"])
                results.append(lst[i])
    artists, seen_a = [], set()
    for r in results:
        name = (r.get("uploader") or "").strip()
        if name and name.lower() not in seen_a:
            seen_a.add(name.lower())
            artists.append({"name": name, "site": r["site"],
                            "thumbnail": r.get("thumbnail", "")})
    return {"results": results, "artists": artists[:8], "errors": errors}


def import_playlist(url: str) -> dict:
    """Read public playlist metadata and align tracks to sources."""
    info = classify_input(url)
    if info["kind"] != "playlist":
        raise ValueError("That is not a Spotify or YouTube playlist link.")
    if info["source"] == "youtube":
        proc = subprocess.run(
            [CONFIG.ytdlp, "--flat-playlist", "--no-warnings",
             "--socket-timeout", "20", "-J", "--", validate_url(url)],
            capture_output=True, text=True, timeout=90)
        if proc.returncode != 0:
            tail = (proc.stderr or proc.stdout or "").strip().splitlines()
            raise RuntimeError(JobManager._friendly_error(tail[-12:]))
        parsed = parse_yt_playlist_info(json.loads(proc.stdout))
        tracks = []
        for tr in parsed["tracks"]:
            tracks.append({**tr, "matched": True, "confidence": 1.0,
                           "match": {"title": tr["title"], "url": tr["url"],
                                     "site": "YouTube",
                                     "duration": tr["duration"],
                                     "uploader": tr["artist"],
                                     "thumbnail": tr.get("thumbnail", "")}})
        return {"name": parsed["name"], "source": "youtube",
                "tracks": tracks}
    # Spotify: public embed metadata only.
    embed = (f"https://open.spotify.com/embed/{info['playlist_type']}/"
             f"{info['id']}")
    req = urllib.request.Request(embed, headers={
        "User-Agent": "Mozilla/5.0 (compatible; AceWebPrivate/1.6.2)"})
    try:
        with urllib.request.urlopen(req, timeout=30) as resp:
            html_text = resp.read(2_000_000).decode("utf-8", "replace")
    except OSError:
        raise RuntimeError("Spotify did not answer. Try again in a bit.")
    parsed = parse_spotify_embed(html_text)
    tracks: list[dict] = [None] * len(parsed["tracks"])  # type: ignore
    def align(idx, track):
        query = f"{track['artist']} {track['title']}".strip()
        cands = []
        for source, limit in (("youtube", 5), ("soundcloud", 3)):
            try:
                cands += run_search(query, source, limit=limit)
            except Exception:  # noqa: BLE001 - unmatched stays honest
                pass
        tracks[idx] = {**track, **best_match(track, cands)}
    pool = []
    for i, tr in enumerate(parsed["tracks"]):
        t = threading.Thread(target=align, args=(i, tr))
        t.start()
        pool.append(t)
        if len(pool) >= 4:
            pool.pop(0).join(timeout=90)
    for t in pool:
        t.join(timeout=90)
    return {"name": parsed["name"], "source": "spotify",
            "tracks": [t for t in tracks if t]}



# ---------------------------------------------------------------- cover art
COVER_EXTS = (".jpg", ".jpeg", ".png", ".webp")
COVER_MIME = {".jpg": "image/jpeg", ".jpeg": "image/jpeg",
              ".png": "image/png", ".webp": "image/webp"}


def find_cover_file(job_dir: Path, media_name: str = "") -> Path | None:
    """The thumbnail yt-dlp wrote next to the media, if any."""
    if not job_dir.is_dir():
        return None
    images = [p for p in job_dir.iterdir()
              if p.is_file() and p.suffix.lower() in COVER_EXTS]
    if not images:
        return None
    stem = Path(media_name).stem
    for p in images:
        if stem and p.stem == stem:
            return p
    return max(images, key=lambda p: p.stat().st_size)


def build_cover_embed_args(ffmpeg: str, audio: Path, cover: Path,
                           out: Path, title: str = "",
                           artist: str = "") -> list[str]:
    """ffmpeg argv: copy audio + attach cover as album art. Pure."""
    args = [ffmpeg, "-y", "-i", str(audio), "-i", str(cover),
            "-map", "0:a", "-map", "1:v", "-c", "copy",
            "-disposition:v", "attached_pic"]
    if audio.suffix.lower() == ".mp3":
        args += ["-id3v2_version", "3"]
    if title:
        args += ["-metadata", f"title={title[:200]}"]
    if artist:
        args += ["-metadata", f"artist={artist[:120]}"]
    args += [str(out)]
    return args


def embed_cover_art(ffmpeg: str, audio: Path, cover: Path,
                    title: str = "", artist: str = "") -> bool:
    """Embed cover into an M4A/MP3 in place. False = kept original.

    Never destroys the download: the embedded copy is built beside it
    and only replaces it after ffmpeg succeeds with a sane size.
    """
    if audio.suffix.lower() not in (".m4a", ".mp3") or not ffmpeg:
        return False
    tmp = audio.with_name(audio.stem + ".cover-tmp" + audio.suffix)
    try:
        proc = subprocess.run(
            build_cover_embed_args(ffmpeg, audio, cover, tmp, title, artist),
            capture_output=True, timeout=120)
        if proc.returncode != 0 or not tmp.is_file() \
                or tmp.stat().st_size < audio.stat().st_size // 2:
            tmp.unlink(missing_ok=True)
            return False
        tmp.replace(audio)
        return True
    except (OSError, subprocess.TimeoutExpired):
        tmp.unlink(missing_ok=True)
        return False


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
    # aria2c readout: "[#8a3f 1.2MiB/10MiB(12%) CN:8 DL:2MiB ETA:4s]"
    m = re.search(r"\[#\w+[^\]]*\((\d{1,3}(?:\.\d+)?)%\)", line)
    if m:
        return "downloading", min(99.0, float(m.group(1)))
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


def terminate_proc(proc: subprocess.Popen | None) -> None:
    """SIGTERM the whole process group (yt-dlp + aria2c/ffmpeg kids).

    Jobs run with start_new_session=True, so pause/cancel cannot leave
    an orphaned aria2c still holding connections or partial files.
    """
    if proc is None or proc.poll() is not None:
        return
    try:
        os.killpg(os.getpgid(proc.pid), signal.SIGTERM)
    except (ProcessLookupError, PermissionError, OSError):
        try:
            proc.terminate()
        except OSError:
            pass


def finished_media_files(job_dir: Path) -> list[Path]:
    """Completed media in a job folder (partials/control files excluded)."""
    if not job_dir.is_dir():
        return []
    return [f for f in job_dir.iterdir()
            if f.is_file() and not f.name.startswith(".")
            and not f.name.endswith((".part", ".ytdl", ".aria2"))
            and f.suffix.lower() not in COVER_EXTS]


def redact_log_line(line: str) -> str:
    # Secret-redactor mindset: never log tokens/passwords/cookies/signed URLs.
    line = re.sub(r"(?i)(token|password|authorization|cookie)=\S+", r"\1=…", line)
    line = re.sub(r"(?i)\bBearer\s+\S+", "Bearer …", line)
    line = re.sub(r"(?i)ace_session=[^;\s]+", "ace_session=…", line)
    return re.sub(r"(?i)([?&](?:token|sig|signature)=)[^&\s]+", r"\1…", line)


class Job:
    def __init__(self, url: str, quality: str, format_id: str = "",
                 subtitles: bool = False, subtitle_langs: str = "en",
                 audio_format: str = "m4a", title: str = "",
                 thumbnail: str = "", duration: int = 0,
                 uploader: str = "", cover_art: bool = True) -> None:
        self.id = uuid.uuid4().hex[:16]
        self.url = url
        self.quality = quality
        # queued|running|paused|done|error|cancelled
        self.status = "queued"
        self.stage = "checking"  # checking|downloading|preparing|ready
        self.progress = 0.0
        self.error = ""
        self.filename = ""
        self.size_bytes = 0
        self.file_path: Path | None = None
        self.created = time.time()
        self.cancelled = False
        self.paused = False
        # Pause/resume bookkeeping: generation invalidates a worker that
        # was paused/cancelled mid-flight; resume_pending respawns it.
        self.generation = 0
        self.worker_active = False
        self.resume_pending = False
        self.proc: subprocess.Popen | None = None
        self.format_id = format_id
        self.subtitles = subtitles
        self.subtitle_langs = subtitle_langs
        self.audio_format = audio_format
        self.title = title[:300]
        self.thumbnail = normalize_thumbnail_url(thumbnail)
        self.duration = duration
        self.uploader = uploader[:120]
        self.cover_art = cover_art
        self.cover_filename = ""
        self.cover_path: Path | None = None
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
            "title": self.title,
            "thumbnail": thumb_proxy_url(self.thumbnail),
            "duration": self.duration, "kept": self.kept,
            "uploader": self.uploader,
            "cover_url": f"/cover/{self.id}"
                if self.status == "done" and self.cover_filename else "",
            "paused": self.status == "paused",
            "media_type": self.media_type, "format_id": self.format_id,
            "created_at": int(self.created),
            "expires_at": int(self.created + ttl_hours * 3600),
            "download_url": f"/download/{self.id}" if self.status == "done" else "",
        }


class JobManager:
    def __init__(self, cfg: Config) -> None:
        self.cfg = cfg
        self.jobs: dict[str, Job] = {}
        # Playlists: [{id, name, items: [job_id...], created, updated}]
        # Items in a playlist are protected from TTL auto-delete, like
        # Keep pins, for as long as they stay in the playlist.
        self.playlists: list[dict] = []
        self.lock = threading.Lock()
        self._gate = threading.Condition()
        self._active = 0

    # -- persistence (Library + settings live in the download volume)
    def _library_file(self) -> Path:
        return self.cfg.download_dir / ".ace-library.json"

    def _settings_file(self) -> Path:
        return self.cfg.download_dir / ".ace-settings.json"

    def _playlists_file(self) -> Path:
        return self.cfg.download_dir / ".ace-playlists.json"

    def _write_json(self, path: Path, data) -> None:
        try:
            self.cfg.download_dir.mkdir(parents=True, exist_ok=True)
            tmp = path.with_suffix(".tmp")
            tmp.write_text(json.dumps(data))
            tmp.replace(path)
        except OSError:
            pass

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
                "uploader": j.uploader,
                "cover_filename": j.cover_filename,
                "audio_format": j.audio_format,
            })
        self._write_json(self._library_file(), items)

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
                          duration=int(it.get("duration", 0)),
                          uploader=str(it.get("uploader", "")),
                          audio_format=str(it.get("audio_format", "m4a")))
                job.id = str(it["id"])
                job.filename = sanitize_filename(str(it["filename"]))
                job.file_path = self.cfg.download_dir / job.id / job.filename
                if not job.file_path.is_file():
                    continue
                cover_name = sanitize_filename(
                    str(it.get("cover_filename", "")))
                cover = self.cfg.download_dir / job.id / cover_name
                if cover_name and cover.is_file() \
                        and cover.suffix.lower() in COVER_EXTS:
                    job.cover_filename = cover_name
                    job.cover_path = cover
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
        if isinstance(data.get("cover_art"), bool):
            self.cfg.cover_art = data["cover_art"]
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
                "subtitles_default": self.cfg.subtitles_default,
                "cover_art": self.cfg.cover_art}

    # -- playlists (persisted beside the Library index)
    def save_playlists(self) -> None:
        with self.lock:
            data = [dict(p, items=list(p["items"])) for p in self.playlists]
        self._write_json(self._playlists_file(), data)

    def load_playlists(self) -> None:
        try:
            data = json.loads(self._playlists_file().read_text())
        except (OSError, json.JSONDecodeError):
            return
        playlists = []
        for p in data if isinstance(data, list) else []:
            try:
                items = [str(i) for i in p.get("items", [])]
                playlists.append({
                    "id": str(p["id"]),
                    "name": str(p["name"])[:60],
                    "items": list(dict.fromkeys(items)),
                    "created": float(p.get("created", time.time())),
                    "updated": float(p.get("updated", time.time())),
                })
            except (KeyError, TypeError, ValueError):
                continue
        with self.lock:
            self.playlists = playlists

    def playlist_job_ids(self) -> set[str]:
        with self.lock:
            return {i for p in self.playlists for i in p["items"]}

    def list_playlists(self) -> list[dict]:
        """Playlists with live item details; dead ids are pruned."""
        out, pruned = [], False
        with self.lock:
            playlists = [dict(p, items=list(p["items"]))
                         for p in self.playlists]
        for p in playlists:
            items = []
            for job_id in p["items"]:
                job = self.get(job_id)
                if job and job.status == "done":
                    items.append(job.public(self.cfg.ttl_hours))
                elif not job:
                    pruned = True
            out.append({"id": p["id"], "name": p["name"],
                        "items": items, "count": len(items),
                        "created": int(p["created"]),
                        "updated": int(p["updated"])})
        if pruned:
            live = {j.id for j in self.jobs.values()}
            with self.lock:
                for p in self.playlists:
                    p["items"] = [i for i in p["items"] if i in live]
            self.save_playlists()
        return out

    @staticmethod
    def _clean_playlist_name(name: str) -> str:
        name = re.sub(r"\s+", " ", (name or "")).strip()[:60]
        if not name:
            raise ValueError("Give the playlist a name.")
        return name

    def create_playlist(self, name: str) -> dict:
        playlist = {"id": uuid.uuid4().hex[:12],
                    "name": self._clean_playlist_name(name),
                    "items": [], "created": time.time(),
                    "updated": time.time()}
        with self.lock:
            if any(p["name"].lower() == playlist["name"].lower()
                   for p in self.playlists):
                raise ValueError("A playlist with that name already exists.")
            self.playlists.append(playlist)
        self.save_playlists()
        return playlist

    def _find_playlist(self, playlist_id: str) -> dict | None:
        with self.lock:
            return next((p for p in self.playlists
                         if p["id"] == playlist_id), None)

    def rename_playlist(self, playlist_id: str, name: str) -> dict | None:
        playlist = self._find_playlist(playlist_id)
        if playlist is None:
            return None
        name = self._clean_playlist_name(name)
        with self.lock:
            if any(p is not playlist
                   and p["name"].lower() == name.lower()
                   for p in self.playlists):
                raise ValueError("A playlist with that name already exists.")
            playlist["name"] = name
            playlist["updated"] = time.time()
        self.save_playlists()
        return playlist

    def delete_playlist(self, playlist_id: str) -> bool:
        with self.lock:
            before = len(self.playlists)
            self.playlists = [p for p in self.playlists
                              if p["id"] != playlist_id]
            removed = len(self.playlists) != before
        if removed:
            self.save_playlists()
        return removed

    def playlist_add(self, playlist_id: str, job_id: str) -> dict | None:
        playlist = self._find_playlist(playlist_id)
        job = self.get(job_id)
        if playlist is None or job is None:
            return None
        with self.lock:
            if job_id not in playlist["items"]:
                playlist["items"].append(job_id)
                playlist["updated"] = time.time()
        self.save_playlists()
        return playlist

    def playlist_remove(self, playlist_id: str,
                        job_id: str) -> dict | None:
        playlist = self._find_playlist(playlist_id)
        if playlist is None:
            return None
        with self.lock:
            playlist["items"] = [i for i in playlist["items"]
                                 if i != job_id]
            playlist["updated"] = time.time()
        self.save_playlists()
        return playlist

    def playlist_reorder(self, playlist_id: str,
                         item_ids: list[str]) -> dict | None:
        """Set exact order; ids not in the playlist are ignored,
        items missing from the list keep their place at the end."""
        playlist = self._find_playlist(playlist_id)
        if playlist is None:
            return None
        with self.lock:
            current = list(playlist["items"])
            ordered = [i for i in dict.fromkeys(item_ids) if i in current]
            ordered += [i for i in current if i not in ordered]
            playlist["items"] = ordered
            playlist["updated"] = time.time()
        self.save_playlists()
        return playlist

    def playlist_move(self, playlist_id: str, job_id: str,
                      direction: int) -> dict | None:
        playlist = self._find_playlist(playlist_id)
        if playlist is None:
            return None
        with self.lock:
            items = playlist["items"]
            if job_id in items:
                i = items.index(job_id)
                j = min(len(items) - 1, max(0, i + direction))
                items[i], items[j] = items[j], items[i]
                playlist["updated"] = time.time()
        self.save_playlists()
        return playlist

    def submit(self, url: str, quality: str, **kw) -> Job:
        job = Job(url, quality, **kw)
        with self.lock:
            self.jobs[job.id] = job
        self._spawn(job)
        return job

    def _spawn(self, job: Job) -> None:
        job.worker_active = True
        threading.Thread(target=self._run, args=(job,), daemon=True).start()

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

    def pause(self, job_id: str) -> Job | None:
        """Pause a queued/running job, keeping partial files.

        Queued: the worker waits at the gate. Running: yt-dlp is
        terminated; its .part files stay in the job folder and resume
        continues them with --continue. Finished jobs return unchanged
        (caller maps to 409); unknown returns None.
        """
        job = self.get(job_id)
        if job is None:
            return None
        if job.status in ("queued", "running"):
            job.paused = True
            job.generation += 1
            job.status = "paused"
            job.error = ""
            proc = job.proc
            if proc is not None and proc.poll() is None:
                terminate_proc(proc)
            with self._gate:
                self._gate.notify_all()
        return job

    def resume(self, job_id: str) -> Job | None:
        """Resume a paused job. None if unknown; unchanged if not paused."""
        job = self.get(job_id)
        if job is None or job.status != "paused":
            return job
        job.paused = False
        job.status = "queued"
        job.error = ""
        if job.worker_active and job.proc is not None:
            # Old worker is still unwinding after terminate(); it will
            # respawn the job from its finally block.
            job.resume_pending = True
        elif not job.worker_active:
            self._spawn(job)
        with self._gate:
            self._gate.notify_all()
        return job

    def pause_all(self) -> list[Job]:
        return [j for j in self.list_jobs()
                if j.status in ("queued", "running")
                and self.pause(j.id) is not None]

    def resume_all(self) -> list[Job]:
        return [j for j in self.list_jobs()
                if j.status == "paused" and self.resume(j.id) is not None]

    def _delete_job_dir(self, job: Job) -> None:
        job_dir = self.cfg.download_dir / job.id
        try:
            if job_dir.is_dir() \
                    and self.cfg.download_dir in job_dir.resolve().parents:
                shutil.rmtree(job_dir, ignore_errors=True)
        except OSError:
            pass

    def cancel(self, job_id: str) -> Job | None:
        """Cancel a queued/running/paused job and clean up partials.

        Finished jobs are returned unchanged (caller maps to 409).
        If a worker is alive it deletes the folder as it unwinds;
        a paused job with no worker is cleaned up immediately.
        """
        job = self.get(job_id)
        if job is None:
            return None
        if job.status in ("queued", "running", "paused"):
            job.cancelled = True
            job.paused = False
            job.resume_pending = False
            job.generation += 1
            job.status = "cancelled"
            job.error = "Cancelled."
            proc = job.proc
            if proc is not None and proc.poll() is None:
                terminate_proc(proc)
            with self._gate:
                self._gate.notify_all()
            if not job.worker_active:
                self._delete_job_dir(job)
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
            while (self._active >= self.cfg.max_concurrent or job.paused) \
                    and not job.cancelled:
                self._gate.wait(timeout=0.5)
            self._active += 1
        try:
            yield
        finally:
            with self._gate:
                self._active -= 1
                self._gate.notify_all()

    def _run(self, job: Job) -> None:
        generation = job.generation
        try:
            with self._slot(job):
                if job.cancelled or generation != job.generation:
                    return
                job.status = "running"
                tail: list[str] = []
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
                        cover_art=job.cover_art,
                        aria2c=self.cfg.aria2c,
                    )
                    proc = subprocess.Popen(
                        args, stdout=subprocess.PIPE, stderr=subprocess.STDOUT,
                        text=True, errors="replace",
                        start_new_session=True,
                    )
                    job.proc = proc
                    if job.cancelled or job.paused:
                        terminate_proc(proc)
                    tail = []
                    assert proc.stdout is not None
                    for line in proc.stdout:
                        line = line.strip()
                        if not line:
                            continue
                        tail.append(line)
                        tail = tail[-12:]
                        stage, pct = parse_ytdlp_line(line)
                        # Stages only move forward; a second stream
                        # restarting at 0% must not go back to "checking".
                        if stage and STAGES.index(stage) > STAGES.index(job.stage):
                            job.stage = stage
                        if pct is not None:
                            job.progress = max(job.progress, pct) \
                                if job.stage == "downloading" else pct
                    proc.wait()
                    job.proc = None
                    if job.cancelled or generation != job.generation:
                        # Paused (partials kept for --continue resume)
                        # or cancelled (folder cleaned in finally).
                        return
                    if proc.returncode != 0:
                        raise RuntimeError(self._friendly_error(tail))
                    files = finished_media_files(job_dir)
                    if not files:
                        raise RuntimeError(
                            "Download finished but no file was produced. Try again.")
                    src = max(files, key=lambda f: f.stat().st_size)
                    safe = sanitize_filename(src.name)
                    dest = job_dir / safe
                    if dest != src:
                        if dest.exists():
                            dest.unlink()
                        src.rename(dest)
                    if job.cancelled or generation != job.generation:
                        return
                    # Cover art: keep the image beside the media for the
                    # Library/player and its own download; embed it into
                    # audio so VLC/Files show it too. Missing art is fine.
                    cover = find_cover_file(job_dir, safe) if job.cover_art else None
                    if cover is not None:
                        cover_safe = sanitize_filename(
                            Path(safe).stem + cover.suffix.lower())
                        cover_dest = job_dir / cover_safe
                        if cover_dest != cover:
                            if cover_dest.exists():
                                cover_dest.unlink()
                            cover.rename(cover_dest)
                        job.cover_filename = cover_safe
                        job.cover_path = cover_dest
                        if job.media_type == "audio":
                            embed_cover_art(
                                self.cfg.ffmpeg, dest, cover_dest,
                                title=job.title or Path(safe).stem,
                                artist=job.uploader)
                    job.file_path = dest
                    job.filename = safe
                    job.size_bytes = dest.stat().st_size
                    job.progress = 100.0
                    job.stage = "ready"
                    job.status = "done"
                    self.save_library()
                except Exception as exc:  # surfaced to the user in the UI
                    job.proc = None
                    if job.cancelled or generation != job.generation:
                        return
                    job.status = "error"
                    job.error = str(exc)[:600]
                    # Persist the yt-dlp tail to stdout (redacted) so a
                    # failure is diagnosable from container logs later.
                    print(f"[ace] job {job.id} failed: "
                            f"{redact_log_line(job.error)[:300]}",
                          flush=True)
                    for line in tail[-6:]:
                        print(f"[ace] job {job.id} | "
                              f"{redact_log_line(line)[:300]}", flush=True)
        finally:
            job.worker_active = False
            job.proc = None
            if job.cancelled:
                self._delete_job_dir(job)
            elif job.resume_pending and job.status == "queued":
                job.resume_pending = False
                self._spawn(job)

    @staticmethod
    def _friendly_error(tail: list[str]) -> str:
        text = " ".join(tail)
        low = text.lower().replace("’", "'")
        # Bot-check first: "Sign in to confirm you're not a bot" is
        # YouTube flagging the server's datacenter IP, NOT a login wall.
        if "not a bot" in low or "confirm you're not" in low \
                or "bot-check" in low or "unusual traffic" in low:
            return ("YouTube is bot-checking the server right now. "
                    "Wait a bit and retry, or try SoundCloud.")
        if "ffmpeg" in low or "ffprobe" in low:
            return ("The server's ffmpeg is unavailable, so converting/"
                    "merging can't finish. Try again later, or tell "
                    "Muse to check the server.")
        if "drm" in low:
            return "This content is DRM-protected; Ace Web will not bypass DRM."
        if "age-restricted" in low or "confirm your age" in low \
                or "inappropriate for some users" in low:
            return ("This video is age-restricted and needs a signed-in "
                    "account. Ace Web does not use login cookies.")
        if "private video" in low or "this video is private" in low:
            return "That video is private."
        if "video unavailable" in low or "has been removed" in low:
            return "That video is unavailable or was removed."
        if "sign in" in low or "login" in low or "cookies" in low:
            return "This link needs a login. Ace Web does not use login cookies."
        if "unsupported url" in low:
            return "Ace can’t save from that site yet. Try the original video page link."
        last = tail[-1] if tail else "yt-dlp failed."
        return f"Download failed: {redact_log_line(last)[:400]}"

    def clear_failed(self) -> int:
        """AriaNg-style: drop failed/cancelled queue cards only."""
        with self.lock:
            dead = [j for j in self.jobs.values()
                    if j.status in ("error", "cancelled")]
            for j in dead:
                self.jobs.pop(j.id, None)
        for j in dead:
            self._delete_job_dir(j)
        return len(dead)

    def cleanup(self) -> None:
        # Kept and playlist items never auto-expire while kept/listed;
        # queued/running/paused jobs (partials included) are untouched.
        cutoff = time.time() - self.cfg.ttl_hours * 3600
        protected = self.playlist_job_ids()
        with self.lock:
            stale = [j for j in self.jobs.values()
                     if j.created < cutoff and not j.kept
                     and j.id not in protected
                     and j.status not in ("queued", "running", "paused")]
            for j in stale:
                self.jobs.pop(j.id, None)
            kept_ids = {j.id for j in self.jobs.values()
                        if j.kept or j.id in protected
                        or j.status in ("queued", "running", "paused")}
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
SEARCH_LIMITER = RateLimiter(30)
# Search results cache: {(source, query_lower): (fetched_at, results)}
SEARCH_CACHE: dict[tuple[str, str], tuple[float, list[dict]]] = {}
SEARCH_CACHE_TTL = 300.0

MIME = {
    ".html": "text/html; charset=utf-8", ".js": "text/javascript; charset=utf-8",
    ".css": "text/css; charset=utf-8", ".webmanifest": "application/manifest+json",
    ".svg": "image/svg+xml", ".mp4": "video/mp4", ".m4a": "audio/mp4",
    ".mp3": "audio/mpeg", ".webm": "video/webm", ".mkv": "video/x-matroska",
    ".jpg": "image/jpeg", ".jpeg": "image/jpeg", ".png": "image/png",
    ".webp": "image/webp",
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
        self.send_header("Cross-Origin-Opener-Policy", "same-origin")
        self.send_header("Cross-Origin-Resource-Policy", "same-origin")
        # No camera/mic/location/payment in Ace; clipboard-write only.
        self.send_header(
            "Permissions-Policy",
            "camera=(), microphone=(), geolocation=(), payment=(), "
            "usb=(), clipboard-write=(self)",
        )
        self.send_header(
            "Content-Security-Policy",
            # Thumbs/cover art are same-origin (/thumb proxy, /cover).
            "default-src 'self'; img-src 'self' data:; media-src 'self'; "
            "style-src 'self'; script-src 'self'; connect-src 'self'; "
            "object-src 'none'; base-uri 'none'; form-action 'self'; "
            "frame-ancestors 'none'; worker-src 'self'",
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
        if path == "/api/playlists":
            if not self._require_auth():
                return
            return self._send_json(200,
                                   {"playlists": JOBS.list_playlists()})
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
        if path == "/thumb":
            if not self._require_auth():
                return
            qs = parse_qs(urlparse(self.path).query)
            return self._thumb(qs.get("u", [""])[0])
        if path.startswith("/cover/"):
            if not self._require_auth():
                return
            qs = parse_qs(urlparse(self.path).query)
            return self._cover(path.rsplit("/", 1)[-1],
                               download=qs.get("download", [""])[0] == "1")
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
                for p in JOBS.playlists:
                    p["items"] = [i for i in p["items"] if i != job.id]
            JOBS._delete_job_dir(job)
            JOBS.save_library()
            JOBS.save_playlists()
            return self._send_json(200, {"ok": True})
        if path.startswith("/api/playlists/"):
            if not self._require_auth():
                return
            parts = path.strip("/").split("/")
            # DELETE /api/playlists/<id>  |  .../<id>/items/<job_id>
            if len(parts) == 3:
                if not JOBS.delete_playlist(parts[2]):
                    return self._send_json(404,
                                           {"error": "Playlist not found."})
                return self._send_json(200, {"ok": True})
            if len(parts) == 5 and parts[3] == "items":
                if JOBS.playlist_remove(parts[2], parts[4]) is None:
                    return self._send_json(404,
                                           {"error": "Playlist not found."})
                return self._send_json(200,
                                       {"playlists": JOBS.list_playlists()})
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
        if path == "/api/jobs/clear-failed":
            if not self._require_auth():
                return
            removed = JOBS.clear_failed()
            return self._send_json(200, {"removed": removed,
                "jobs": [j.public(CONFIG.ttl_hours)
                         for j in JOBS.list_jobs()]})
        if path in ("/api/jobs/pause-all", "/api/jobs/resume-all"):
            if not self._require_auth():
                return
            changed = JOBS.pause_all() if path.endswith("pause-all") \
                else JOBS.resume_all()
            return self._send_json(200, {
                "changed": len(changed),
                "jobs": [j.public(CONFIG.ttl_hours)
                         for j in JOBS.list_jobs()]})
        if path.startswith("/api/jobs/") and (
                path.endswith("/pause") or path.endswith("/resume")):
            if not self._require_auth():
                return
            action = "pause" if path.endswith("/pause") else "resume"
            job_id = path[len("/api/jobs/"):-len("/" + action)]
            existing = JOBS.get(job_id)
            if existing is None:
                return self._send_json(404, {"error": "Job not found (maybe it expired)."})
            if action == "pause" and existing.status not in ("queued", "running"):
                return self._send_json(409, {
                    "error": "Only a waiting or downloading job can pause.",
                    "job": existing.public(CONFIG.ttl_hours)})
            if action == "resume" and existing.status != "paused":
                return self._send_json(409, {
                    "error": "Only a paused job can resume.",
                    "job": existing.public(CONFIG.ttl_hours)})
            job = JOBS.pause(job_id) if action == "pause" \
                else JOBS.resume(job_id)
            return self._send_json(200, job.public(CONFIG.ttl_hours))
        if path == "/api/search":
            if not self._require_auth():
                return
            if not SEARCH_LIMITER.allow(ip):
                return self._send_json(429, {"error": "Too many searches. Wait a minute."})
            data = self._read_json()
            source = str(data.get("source", "all"))
            category = str(data.get("category", "top"))
            try:
                query = validate_search_query(str(data.get("query", "")))
                if category in ("playlists", "albums"):
                    query = query + (" playlist" if category == "playlists"
                                     else " full album")
                if source == "all":
                    cache_key = ("all", category, query.lower())
                    cached = SEARCH_CACHE.get(cache_key)
                    if cached and time.time() - cached[0] < SEARCH_CACHE_TTL:
                        return self._send_json(200, {**cached[1],
                                                     "cached": True})
                    payload = search_all(query)
                    payload["source"] = "all"
                    payload["category"] = category
                    if len(SEARCH_CACHE) > 64:
                        SEARCH_CACHE.clear()
                    SEARCH_CACHE[cache_key] = (time.time(), payload)
                    return self._send_json(200, {**payload,
                                                 "cached": False})
                args = build_search_args(query, source, ytdlp=CONFIG.ytdlp)
            except ValueError as exc:
                return self._send_json(400, {"error": str(exc)})
            except RuntimeError as exc:
                return self._send_json(502, {"error": str(exc)})
            cache_key = (source, query.lower())
            cached = SEARCH_CACHE.get(cache_key)
            if cached and time.time() - cached[0] < SEARCH_CACHE_TTL:
                return self._send_json(200, {"results": cached[1],
                                             "source": source,
                                             "cached": True})
            try:
                proc = subprocess.run(args, capture_output=True, text=True,
                                      timeout=60)
            except (OSError, subprocess.TimeoutExpired):
                return self._send_json(502, {"error":
                    "Search is not answering right now. "
                    "You can still paste a link above."})
            if proc.returncode != 0:
                tail = (proc.stderr or proc.stdout or "") \
                    .strip().splitlines()
                friendly = JobManager._friendly_error(tail[-12:])
                if "bot-checking" in friendly or "ffmpeg" in friendly:
                    return self._send_json(502, {"error": friendly})
                return self._send_json(502, {"error":
                    "Search failed. Check the spelling, or paste a "
                    "link above instead."})
            try:
                info = json.loads(proc.stdout)
            except json.JSONDecodeError:
                return self._send_json(502, {"error":
                    "Search results could not be read. Try again."})
            results = parse_search_info(info, source)
            if len(SEARCH_CACHE) > 64:
                SEARCH_CACHE.clear()
            SEARCH_CACHE[cache_key] = (time.time(), results)
            return self._send_json(200, {"results": results,
                                         "source": source,
                                         "cached": False})
        if path == "/api/playlist":
            if not self._require_auth():
                return
            if not SEARCH_LIMITER.allow(ip):
                return self._send_json(429, {"error": "Too many playlist loads. Wait a minute."})
            data = self._read_json()
            try:
                url = validate_url(str(data.get("url", "")))
                payload = import_playlist(url)
            except ValueError as exc:
                return self._send_json(400, {"error": str(exc)})
            except RuntimeError as exc:
                return self._send_json(502, {"error": str(exc)})
            return self._send_json(200, payload)
        if path == "/api/playlist/download":
            if not self._require_auth():
                return
            if not SUBMIT_LIMIT.allow(ip):
                return self._send_json(429, {"error": "Too many downloads. Wait a minute."})
            data = self._read_json()
            tracks = data.get("tracks") or []
            if not isinstance(tracks, list) or not tracks:
                return self._send_json(400, {"error": "No matched tracks to download."})
            quality = str(data.get("quality", "audio"))
            if quality not in FORMATS:
                quality = "audio"
            name = str(data.get("name", "Imported playlist"))[:60]
            try:
                playlist = JOBS.create_playlist(name)
            except ValueError:
                playlist = JOBS.create_playlist(
                    name[:50] + " " + time.strftime("%H:%M"))
            queued = []
            for tr in tracks[:PLAYLIST_MAX_TRACKS]:
                if not isinstance(tr, dict):
                    continue
                try:
                    url = validate_url(str(tr.get("url", "")))
                except ValueError:
                    continue
                dur = tr.get("duration", 0)
                job = JOBS.submit(
                    url, quality, audio_format=str(
                        data.get("audio_format", "mp3")),
                    title=str(tr.get("title", ""))[:300],
                    thumbnail=str(tr.get("thumbnail", ""))[:1000],
                    duration=int(dur) if isinstance(dur, (int, float)) else 0,
                    uploader=str(tr.get("artist", ""))[:120])
                JOBS.playlist_add(playlist["id"], job.id)
                queued.append(job.id)
            return self._send_json(202, {"playlist": playlist["name"],
                                         "queued": len(queued)})
        if path == "/api/playlists" or path.startswith("/api/playlists/"):
            if not self._require_auth():
                return
            data = self._read_json()
            try:
                if path == "/api/playlists":
                    playlist = JOBS.create_playlist(str(data.get("name", "")))
                    job_id = str(data.get("job_id", ""))
                    if job_id:
                        JOBS.playlist_add(playlist["id"], job_id)
                else:
                    parts = path.strip("/").split("/")
                    # /api/playlists/<id>/<action>
                    if len(parts) != 4:
                        return self._send_json(404, {"error": "Not found."})
                    pid, action = parts[2], parts[3]
                    if action == "rename":
                        playlist = JOBS.rename_playlist(
                            pid, str(data.get("name", "")))
                    elif action == "add":
                        playlist = JOBS.playlist_add(
                            pid, str(data.get("job_id", "")))
                    elif action == "remove":
                        playlist = JOBS.playlist_remove(
                            pid, str(data.get("job_id", "")))
                    elif action == "reorder":
                        ids = data.get("items", [])
                        playlist = JOBS.playlist_reorder(
                            pid, [str(i) for i in ids]
                            if isinstance(ids, list) else [])
                    elif action == "move":
                        direction = -1 if data.get("direction") == "up" else 1
                        playlist = JOBS.playlist_move(
                            pid, str(data.get("job_id", "")), direction)
                    else:
                        return self._send_json(404, {"error": "Not found."})
                    if playlist is None:
                        return self._send_json(404, {
                            "error": "Playlist or file not found."})
            except ValueError as exc:
                return self._send_json(400, {"error": str(exc)})
            return self._send_json(200,
                                   {"playlists": JOBS.list_playlists()})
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
                              thumbnail=old.thumbnail, duration=old.duration,
                              uploader=old.uploader,
                              cover_art=old.cover_art)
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
                duration=int(duration) if isinstance(duration, (int, float)) else 0,
                uploader=str(data.get("uploader", ""))[:120],
                cover_art=bool(data.get("cover_art", CONFIG.cover_art)))
            return self._send_json(202, job.public(CONFIG.ttl_hours))
        return self._send_json(404, {"error": "Not found."})

    def _static(self, path: str) -> None:
        icon = re.fullmatch(r"/icon-(180|192|512)\.png", path)
        if icon:
            data = icon_png(int(icon.group(1)))
            self.send_response(200)
            self.send_header("Content-Type", "image/png")
            self.send_header("Content-Length", str(len(data)))
            self.send_header("Cache-Control", "public, max-age=86400")
            self._security_headers()
            self.end_headers()
            self.wfile.write(data)
            return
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
        versioned = "v=" in urlparse(self.path).query
        self.send_header("Cache-Control",
                         "public, max-age=31536000, immutable" if versioned
                         else "no-cache")
        self._security_headers()
        self.end_headers()
        self.wfile.write(data)

    def _thumb(self, raw_url: str) -> None:
        """Proxy an allowlisted cover thumbnail same-origin.

        Auth required, host allowlist + SSRF guard, redirects re-checked,
        image/* only, 2MB cap. Fixes broken hotlinked "?" thumbnails.
        """
        try:
            url = validate_thumb_url(raw_url)
        except ValueError:
            return self._send_json(400, {"error": "Thumbnail not allowed."})

        class _CheckedRedirect(urllib.request.HTTPRedirectHandler):
            def redirect_request(self, req, fp, code, msg, headers, newurl):
                validate_thumb_url(newurl)  # raises on non-allowlisted hop
                return super().redirect_request(
                    req, fp, code, msg, headers, newurl)

        req = urllib.request.Request(
            url, headers={"User-Agent": "AceWebPrivate/1.5"})
        opener = urllib.request.build_opener(_CheckedRedirect())
        try:
            with opener.open(req, timeout=10) as resp:
                ctype = (resp.headers.get("Content-Type") or "") \
                    .split(";")[0].strip().lower()
                if not ctype.startswith("image/"):
                    return self._send_json(
                        502, {"error": "Thumbnail was not an image."})
                data = resp.read(THUMB_MAX_BYTES + 1)
        except (OSError, ValueError, urllib.error.URLError):
            return self._send_json(502, {"error": "Thumbnail unavailable."})
        if len(data) > THUMB_MAX_BYTES:
            return self._send_json(502, {"error": "Thumbnail too large."})
        self.send_response(200)
        self.send_header("Content-Type", ctype)
        self.send_header("Content-Length", str(len(data)))
        self.send_header("Cache-Control", "private, max-age=86400")
        self._security_headers()
        self.end_headers()
        self.wfile.write(data)

    def _cover(self, job_id: str, download: bool = False) -> None:
        job = JOBS.get(job_id)
        if not job or job.status != "done" or not job.cover_path:
            return self._send_json(404, {"error": "No cover art for that file."})
        path = job.cover_path.resolve()
        if CONFIG.download_dir not in path.parents or not path.is_file():
            return self._send_json(404, {"error": "Cover art not found."})
        data = path.read_bytes()
        self.send_response(200)
        self.send_header("Content-Type",
                         COVER_MIME.get(path.suffix.lower(), "image/jpeg"))
        self.send_header("Content-Length", str(len(data)))
        self.send_header("Cache-Control", "private, max-age=86400")
        if download:
            self.send_header("Content-Disposition", content_disposition(
                job.cover_filename or path.name, fallback="ace-cover"))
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
        disposition = "inline" if inline else "attachment"
        self.send_header("Content-Disposition", content_disposition(
            job.filename or path.name, disposition))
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


def startup_self_check(cfg: Config) -> dict:
    """Tool availability for the boot log (no secrets, paths only)."""
    ytdlp_version = ""
    try:
        out = subprocess.run([cfg.ytdlp, "--version"], capture_output=True,
                             text=True, timeout=10)
        ytdlp_version = out.stdout.strip().splitlines()[0][:40] \
            if out.stdout.strip() else ""
    except (OSError, subprocess.TimeoutExpired, IndexError):
        pass
    return {
        "version": APP_VERSION,
        "ytdlp": cfg.ytdlp, "ytdlp_version": ytdlp_version,
        "ffmpeg": cfg.ffmpeg or "MISSING",
        "postprocessor": "available" if cfg.ffmpeg else "UNAVAILABLE",
        "aria2c": cfg.aria2c or "absent (native downloader)",
        "deno": resolve_tool_path("deno") or "absent",
        "max_concurrent": cfg.max_concurrent,
    }


def main() -> None:
    if not CONFIG.token:
        raise SystemExit("ACE_TOKEN is required (private access token). See .env.example")
    CONFIG.download_dir.mkdir(parents=True, exist_ok=True)
    JOBS.load_settings()
    JOBS.load_library()
    JOBS.load_playlists()
    JOBS.cleanup()
    print("[ace] startup self-check: "
          + json.dumps(startup_self_check(CONFIG)), flush=True)
    threading.Thread(target=_cleanup_loop, daemon=True).start()
    server = ThreadingHTTPServer((CONFIG.host, CONFIG.port), Handler)
    print(f"Ace Web (private) listening on {CONFIG.host}:{CONFIG.port}")
    server.serve_forever()


if __name__ == "__main__":
    main()
