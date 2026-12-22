# Ace Web (private iPhone prototype)

A **private, single-user** Ace for iPhone. Not a public product.

Share a link → **Save with Ace** Shortcut → Ace Web (**Simple mode** by
default: paste → Download, Best quality pre-picked; **All features**
reveals search, exact formats, subtitles, recents) → Safari saves the
finished file into **Files** → open it from Files in **VLC**.
One-tap **Save for trip** = Smaller file + subtitles. Settings has a
**Yalla Labs** hub (Ace / Library / Derech private beta / feedback).

Full Android-APK feature parity matrix (done / iOS equivalent /
impossible on iOS / planned): **[PARITY.md](PARITY.md)**. In short, the
web app now has: paste/clipboard offer, **Check link** analyze (title,
thumbnail, duration, exact formats with sizes), **Search** (YouTube /
SoundCloud via yt-dlp search extractors only), batch paste, presets,
subtitles (English/עברית), M4A/MP3, **cover art** (shown in Ace,
embedded into audio, downloadable separately; Settings toggle), a server
**Queue** (pause/resume with `--continue`, pause-all/resume-all,
cancel/retry, 1–4 parallel), a persistent **Library** (search/filter/
sort, Keep vs auto-delete, rename/delete, storage, re-download,
stream/play with resume), **Playlists** (create/rename/delete,
add/remove/reorder, play in order; playlist files never auto-delete
while listed), a **Music** player (queue/shuffle/repeat/speed),
first-run guide, feedback/problem-report mail, settings, and version
display. Dropped by decision: watch-while-downloading, push
notifications, WhatsApp Status saver (see PARITY.md).

- Video: MP4, preferring H.264 + AAC (remux when possible) so Files/VLC play it.
- Audio: M4A.
- **No artificial file-size limit in this code.** Real limits are the
  server's disk and bandwidth, your connection, and iPhone storage.
- No accounts (one private access token), no analytics, no ads.
- Respect site terms: **no login cookies, no DRM bypass.** Links that need
  a login or are DRM-protected will fail with a clear message.

## Architecture

```
iPhone Share Sheet
  └─ Shortcut "Save with Ace"  →  https://YOUR-HOST/?url=<encoded link>
        └─ PWA (Add to Home Screen)  →  paste/pick quality
              └─ Private backend (this folder, Python stdlib)
                    ├─ yt-dlp  (extraction)
                    └─ ffmpeg  (merge/remux to MP4, audio to M4A)
                          └─ Safari download → Files → VLC
```

Why a backend? iOS Safari/PWAs cannot reliably run yt-dlp + ffmpeg,
merge separate video/audio streams, or register as a share target.
The Shortcut solves sharing; the backend does the heavy work;
Safari/Files/VLC handle saving and playback with no size cap from us.

## Run it

### Docker (recommended)

```bash
cd web-private
cp .env.example .env
# edit .env: set ACE_TOKEN to a long random value, e.g. openssl rand -hex 32
docker compose up -d --build
curl http://127.0.0.1:8765/healthz
```

Compose binds to `127.0.0.1:8765` only. Put HTTPS in front (below);
never expose plain HTTP or the token to the internet.

### Without Docker

Requires Python 3.10+, `yt-dlp`, and `ffmpeg` on PATH.

```bash
ACE_TOKEN='a-long-random-token' python3 server.py
# http://127.0.0.1:8765
```

## Keep it private

**Chosen default (free): AWS Free plan EC2 + Tailscale-only
access.** Up to $200 credits for 6 months (payment method reportedly
not required for most new Free-plan customers; the plan cannot
auto-charge), small Ubuntu instance, no public app port, iPhone
reaches Ace over the tailnet with HTTPS via Tailscale Serve. It is a
6-month bridge — credit/expiry tracking and a migration deadline are
part of the guide. Full step-by-step (signup stop-rules, region,
instance sizing, security group, iPhone setup, cost traps,
shutdown): **[deploy/aws-free.md](deploy/aws-free.md)**, with the
idempotent installer **[deploy/install-vm.sh](deploy/install-vm.sh)**
(`bash deploy/install-vm.sh` from this folder on the VM; works on
any Ubuntu VM, ARM or x86).

Oracle Always Free was the original route and is **blocked**:
Oracle rejected Amitay's RedotPay prepaid card at signup on
2026-12-20, and a deletion request for the failed-signup/payment
info was submitted via Oracle's Data Privacy Inquiry form and
email-verified. Do not retry Oracle with that card.
[deploy/oracle-free.md](deploy/oracle-free.md) +
[deploy/terraform/](deploy/terraform/README.md) are kept for
reference only (`deploy/install-oracle.sh` is now a wrapper around
`install-vm.sh`).

Everything around it is scaffolded with blank placeholder holes —
start at **[deploy/SETUP_CHECKLIST.md](deploy/SETUP_CHECKLIST.md)**
(what's done / what Amitay must do / what Muse does after
credentials). Also:
[deploy/configure.sh](deploy/configure.sh) (post-credentials
automation; refuses placeholder values),
[deploy/ios-shortcut.md](deploy/ios-shortcut.md) (exact Shortcut
recipe; unsigned `.shortcut` files don't import reliably),
[deploy/SECRETS.md](deploy/SECRETS.md) (credentials only in Secure
Vault / server `.env`, never chat/repo), and
[deploy/ci/](deploy/ci/README.md) (CI workflow template + the
`.github/workflows/` permission hole).

Fallbacks if AWS signup also blocks: test **Back4app Containers**
free tier (no card; 256 MB RAM, US region, unpublished limits —
verify with a 1–2 GB file first), or a **~$5–8/month VPS**
(e.g. Vultr Singapore, hourly billing; exact total/term confirmed
and Amitay's explicit OK required before any payment).

Other options, briefly:

1. **Small VPS + HTTPS reverse proxy** (Caddy/Nginx + Let's Encrypt).
   Proxy to `127.0.0.1:8765`, set `ACE_COOKIE_SECURE=1`.
   Example Caddyfile: `ace.example.com { reverse_proxy 127.0.0.1:8765 }`
2. **Cloudflare Tunnel** to `127.0.0.1:8765` with Cloudflare Access
   in front, plus the Ace token as a second lock.
3. **Home machine** (mini-PC / Raspberry Pi / always-on laptop) +
   Tailscale. Downloads use your home bandwidth/disk.

In all cases: strong `ACE_TOKEN`, HTTPS (or tailnet-only), keep the
host updated. This is for one person — do not share the token/URL
as a public downloader.

## iPhone setup (once)

1. Open your Ace URL in **Safari**, enter the access token.
2. Share → **Add to Home Screen** → name it **Ace**.
3. Create the Shortcut **Save with Ace**:
   - Shortcuts app → **+** → name it `Save with Ace`
   - Shortcut settings (ⓘ): enable **Show in Share Sheet**,
     accept **URLs** (and Text).
   - Add action **URL Encode** → input: **Shortcut Input**
   - Add action **Text**: `https://YOUR-HOST/?url=` followed by the
     **URL Encoded Text** variable.
   - Add action **Open URLs** → input: that Text.
4. Use it: in any app, Share → **Save with Ace** → Ace opens with the
   link filled in → pick quality → **Download with Ace** → watch the
   Queue → **Save file to Files** → in Files, open/share the file to
   **VLC**. Finished files also stay in Ace's **Library**: tap **Keep**
   to stop auto-delete, or play/stream them in Ace itself.

Tip: in Safari Settings → Downloads, set the download location to a
Files folder you like (e.g. Downloads). Large files are fine — Safari
streams them to Files; keep enough free iPhone storage.

## Configuration

| Env var | Default | Meaning |
|---|---|---|
| `ACE_TOKEN` | *(required)* | Private access token (login). |
| `ACE_HOST` / `ACE_PORT` | `0.0.0.0` / `8765` | Listen address. |
| `ACE_DOWNLOAD_DIR` | `./downloads` | Job files (auto-deleted). |
| `ACE_TTL_HOURS` | `6` | Auto-delete finished files after this. |
| `ACE_MAX_CONCURRENT` | `1` | Simultaneous downloads (1 job × 8 connections = APK socket budget; Settings can raise to 4). |
| `ACE_DISK_QUOTA_GB` | `0` (off) | Optional guard so downloads can't fill the disk. No per-file cap. |
| `ACE_COOKIE_SECURE` | auto via HTTPS proxy | Force `Secure` session cookie. |
| `ACE_YTDLP` / `ACE_FFMPEG` | `yt-dlp` / `ffmpeg` | Tool paths. |

## Download speed — APK parity (v1.4.0)

The APK's fast protocol is the base; Ace Web replicates its numbers 1:1:

| APK | Ace Web |
|---|---|
| yt-dlp `-N` stream fragments: 8 (range 1–16) | `--concurrent-fragments 8` |
| Direct-file segmented downloader: 8 connections (1–16) | aria2c `-x 8 -s 8` |
| Segment size ≥ 512 KiB | aria2c `-k 1M` (aria2's minimum split size is 1 MiB; 512K is rejected) |
| 64 KiB buffer | `--buffer-size 64K` |
| Socket timeout 20s, retries/fragment-retries 10 | `--socket-timeout 20 --retries 10 --fragment-retries 10` |
| Parallel jobs: 2 default | Server `ACE_MAX_CONCURRENT=1`, so total sockets (8) equal **one** APK job — same speed per file, lower bot-check/rate-limit risk from a datacenter IP. Settings can raise jobs to 4 (up to 32 sockets). |

aria2c is outbound-only (no inbound/listening ports), runs in the job's
process group so Pause/Cancel kills it too, and its progress readout is
parsed into the Queue bar. Pause keeps partials; Resume continues them.

v1.4.0 also fixes: ffmpeg passed to yt-dlp as an absolute path (bare
`ffmpeg` made MP3/merge postprocessing report unavailable), YouTube
bot-checks classified honestly (not "needs login"), Deno JS runtime +
`yt-dlp[default]` in the image, and thumbnails served via a same-origin
`/thumb` proxy (host allowlist, auth, 2MB cap) so they stop rendering
as broken "?" images on iOS.

## Updating yt-dlp

Sites change and extractors break; yt-dlp updates fix most failures.

- Docker: `docker compose build --pull && docker compose up -d`
  (the image installs the latest yt-dlp at build time).
- Bare metal: `pip install --upgrade yt-dlp` (or your package manager).

## Tests

```bash
cd web-private
python3 -m unittest discover -s tests -v
```

38 tests cover auth, filename sanitizing, yt-dlp argument construction
(incl. exact formats/subtitles/MP3), Analyze parsing, stage parsing,
URL/SSRF validation, Range parsing, Library keep/rename/delete/stream,
settings clamping, cancel/retry, kept-files-survive-cleanup, ffmpeg absolute-path,
bot-check classification, APK-parity speed args, aria2 progress parsing,
thumbnail proxy allowlist, process-group kill, and HTTP smoke tests using locally generated files.
No copyrighted media is downloaded in tests.

## Honest limits

- Server disk/bandwidth and iPhone storage are the real size limits.
- Some sites/formats won't offer H.264+AAC; then Ace falls back to the
  best MP4-compatible option it can merge/remux. VLC plays almost
  anything, so this is rarely a problem.
- Extractors break when sites change — update yt-dlp first.
- Login-only, private, age-gated, or DRM content will not work, by design.
- Only download content you have the right to save; respect site terms
  and copyright law where you live.
- Single-user prototype: no user management, no public hardening review.
  Keep it private.

## v1.5.0 simplify (2026-12-21)
Cobalt-style one-action Simple screen (patterns only): link + quality
summary row + sticky Download; quality cards hidden until Change.
Stepper pills fixed, summary navy in dark UI, versioned assets +
service-worker v4 (no stale CSS mix). Queue: one title + one meta line
(MP3 · duration · size · expiry), Ready = one line + big Save button,
Clear failed (AriaNg pattern), plain short errors (no yt-dlp jargon).
All features unchanged in All features mode.

## v1.6.0 unified bar + playlists (2026-12-21)
One bar: paste link / Spotify or YouTube playlist link / type song or
artist (Hebrew+English). Search = YouTube+SoundCloud together with
source badges, category chips Top/Songs/Artists/Playlists/Albums +
source filter chips. Playlist import: public Spotify embed metadata or
YouTube flat playlist, tracks matched to YouTube/SoundCloud by
title+artist+duration with confidence, unmatched shown honestly,
per-track Download + Download all matched (audio) into an Ace playlist.
No DRM bypass, no login cookies.
