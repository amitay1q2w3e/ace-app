# Third-party components and licences

Inter font (SIL Open Font License 1.1), and Haze by Chris Banes (Apache License 2.0).

Ace for Android (formerly PRISM) is free software under the **GNU General Public License v3.0** (see `LICENSE`),
because it includes youtubedl-android (GPL-3.0) and an FFmpeg build configured with
`--enable-gpl --enable-version3`. If you give the APK to anyone, offer them the complete
source code (this project) under the same licence.

Ace was inspired by **Prism**, a desktop download manager by FortoGraphy (MIT licence,
written in Rust). Ace for Android is a separate Kotlin implementation and shares no code with it.

## Libraries compiled into the app (resolved release versions)

| Component | Version | Licence | Used for |
|---|---|---|---|
| Kotlin standard library | 2.1.21 | Apache-2.0 | Language runtime |
| kotlinx-coroutines-android | 1.10.2 | Apache-2.0 | Background work |
| kotlinx-serialization-json | 1.8.1 | Apache-2.0 | Saving the download list |
| Jetpack Compose (BOM 2025.06.01: ui 1.8.3, material3 1.3.2, animation 1.8.3) | see left | Apache-2.0 | User interface |
| androidx.activity-compose | 1.10.1 | Apache-2.0 | Activity integration |
| androidx.core-ktx | 1.16.0 | Apache-2.0 | Android helpers |
| androidx.lifecycle (runtime-compose, viewmodel-compose, process) | 2.9.1 | Apache-2.0 | Lifecycle, view model |
| androidx.media3 (exoplayer, ui, session) | 1.7.1 | Apache-2.0 | Built-in player, music in the background |
| androidx.webkit | 1.18.0 | Apache-2.0 | Browse tab (scripts in every frame) |
| Coil 3 (coil-compose, coil-network-okhttp) | 3.2.0 | Apache-2.0 | Thumbnails |
| OkHttp / Okio | 4.12.0 / 3.11.0 | Apache-2.0 | Coil's network layer |
| youtubedl-android (library, ffmpeg, common) | 0.18.1 | GPL-3.0 | Runs yt-dlp, Python and FFmpeg on Android |
| Jackson databind | 2.17.2 (raised from 2.11.1 for CVE fixes) | Apache-2.0 | Used by youtubedl-android |
| Apache Commons IO | 2.16.1 (raised for CVE-2021-29425, CVE-2024-47554) | Apache-2.0 | Used by youtubedl-android |
| Apache Commons Compress | 1.26.2 (raised for CVE-2024-25710, CVE-2024-26308) | Apache-2.0 | Used by youtubedl-android |

## Torrent engine (`native/torrent`, built into `libacetorrent.so`)

| Component | Version | Licence |
|---|---|---|
| librqbit and its crates (https://github.com/ikatson/rqbit) | 9.1.0; `librqbit-tracker-comms` carries one change, see `native/torrent/vendor/librqbit-tracker-comms/ACE_CHANGES.md` | Apache-2.0 |
| Its Rust dependencies | pinned in `native/torrent/Cargo.lock` | MIT, Apache-2.0, BSD, ISC, Zlib, Unicode-3.0, MPL-2.0 (`option-ext`) |

Rebuild it with `tools/build-native.sh`; test it with `tools/test-torrent.sh`.

## Native programs bundled by youtubedl-android 0.18.1

| Component | Version | Licence |
|---|---|---|
| yt-dlp | 2025.11.12 (updatable in Settings → Video engine) | Unlicense (public domain) |
| Python | 3.12 | PSF-2.0 |
| OpenSSL | 3.x | Apache-2.0 |
| pycryptodomex (Python package) | bundled | BSD-2-Clause / public domain |
| mutagen (Python package) | bundled | GPL-2.0-or-later |
| QuickJS (qjs) | bundled | MIT |
| FFmpeg | 7.1.1, built with `--enable-gpl --enable-version3` | GPL-3.0-or-later as built |
| Libraries FFmpeg links: x264, x265 | bundled | GPL-2.0-or-later |
| LAME (MP3), GnuTLS, GLib, libiconv | bundled | LGPL-2.0/2.1-or-later |
| libvpx, libaom, dav1d, rav1e, SVT-AV1, Opus, Vorbis, libwebp | bundled | BSD-style |
| zlib, bzip2, xz/liblzma, libxml2, HarfBuzz, FreeType and others | bundled | permissive (zlib, bzip2, 0BSD, MIT, FTL) |
| Termux compatibility libraries (libandroid-support, libandroid-posix-semaphore) | bundled | Apache-2.0 / MIT |

## Fonts and artwork

Ace, the moving monkey (`buddy/BuddyArt.kt`), is drawn in code after the owner's own Ace logo. It uses no
animation engine and no outside asset.

The app uses Android's system font. The Ace logo and launcher icon
(`res/mipmap-xxxhdpi/ic_launcher_foreground.webp`, `res/drawable-nodpi/ace_logo.webp`) are made
from artwork supplied by the app's owner for this app. The status-bar lightning bolt
(`res/drawable/ic_stat_ace.xml`) is drawn for this project.

In-app icons (`ui/icons/AceIcons.kt`, since 1.3.2) use path data from Google's Material Symbols
(Rounded, weight 400, npm `@material-symbols/svg-400`), Apache License 2.0,
https://github.com/google/material-design-icons.
