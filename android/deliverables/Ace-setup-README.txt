ACE FOR ANDROID - SETUP README
==============================

"Download at lightning speed."

What this file is: how Ace for Android (first called PRISM) was
built, and everything a beginner needs (hardware, physical parts,
software and steps) to build an app like it at home.

Build date:    2026-12-17 (Ace 1.1.0)
App file:      Ace-release.apk (59.6 MB)
Video engine:  yt-dlp 2025.11.12 built in. On Wi-Fi the app
               updates it by itself, at most once a day.
APK SHA-256 (to check the file arrived intact, see step 9):
  ee4d8b30423ee7be09c9b4b402ca83a05acb2b45b5844b66b6487a297704e9f6

CONTENTS
  1. What Ace is
  2. How it was built here
  3. What you need: hardware and physical parts
  4. Software to install
  5. Step by step
  6. Using Ace in 60 seconds
  7. Troubleshooting
  8. Licenses and rules
  9. Words you will meet


== 1. WHAT ACE IS ==

Ace is a video and file downloader for Android phones.

- Paste or share a link. Ace finds the video, shows the qualities
  with their sizes (for example 1080p, 720p or MP3 audio) and
  downloads the one you pick.
- It is a native app, written in Kotlin with Jetpack Compose,
  Google's modern toolkit for Android screens. Material 3 sits
  underneath, with Ace's own clean, Apple-inspired layout (large
  titles, soft cards, light and dark mode) in the neon colours of the
  Ace logo: pink, teal, violet and amber on deep purple.
- Video engine: yt-dlp, the well-known open-source video downloader.
  The open-source library youtubedl-android packs it into the app
  together with Python, FFmpeg and QuickJS. It knows many hundreds of
  websites. Sites change often, so the app fetches the newest yt-dlp
  by itself: at most once a day, only on Wi-Fi, never in the middle of
  a video download.
- File engine: for direct links (a .zip, .mp4, .pdf and so on) Ace
  uses its own downloader. It opens several connections at once (8 by
  default, up to 16), keeps all of them busy to the last byte, and
  can pause and resume without starting over. Before it continues,
  it checks that the file on the server has not changed.
- It saves files where every app can find them:
    videos  ->  Movies/Ace
    music   ->  Music/Ace
    other   ->  Download/Ace
  No storage permission is needed for this.
- Browse tab (new in version 1.1): a web browser inside the app.
  Open a site, start a video, and a "Video found" card slides up
  from the bottom. Tap "Download - choose quality" and Ace shows the
  same list as for a pasted link: every quality the site offers,
  plus audio only.
- Everything runs on the phone. No server, no account, no tracking.

Ace was inspired by Prism, a desktop download manager by
FortoGraphy (MIT license, written in Rust). Ace shares no code with
it. It only borrows ideas, such as how to split one
download between many connections.


== 2. HOW IT WAS BUILT HERE ==

Ace was written and tested by Claude Code, an AI coding agent,
inside a cloud computer:
- a Linux container with 4 CPU cores and about 15 GB of RAM,
- with no screen, no graphics card and no hardware virtualization
  (KVM).

Tools and versions used:
- Java Development Kit (JDK) 17
- Android SDK: platform 35 (Android 15) and build-tools 35.0.0
- Gradle 8.14.3, through the "gradlew" wrapper in the project
- Android Gradle Plugin 8.10.1
- Kotlin 2.1.21
- Jetpack Compose (BOM 2025.06.01) with Material 3
- youtubedl-android 0.18.1 (yt-dlp + Python + FFmpeg + QuickJS)
- Coil for pictures, Media3 (ExoPlayer) for the built-in player
- JUnit for the automated tests

The app targets Android 15 and runs on Android 10 or newer.

How it was checked:
- Automated tests run on the computer, for example: "downloads with
  many connections", "survives dropped connections", "survives a
  busy server", "pauses and resumes without starting over", "refuses
  to mix two versions of a file", "file names cannot escape their
  folder" and "reads real yt-dlp progress lines".
- A desktop copy of yt-dlp (version 2026.12.12) ran with the exact
  options the app uses, on a public-domain film (Big Buck Bunny on
  archive.org), to see the real output.
- The Android emulator (a virtual phone with an Android 11 x86_64
  image) ran the app. Without hardware virtualization it works in a
  slow software mode: it took 4 to 15 minutes just to start, and
  1 to 10 minutes to install the app.

What the emulator test showed (Ace 1.1.0, this exact build):
- It installs over version 1.0.0 and opens. All four tabs work, in
  light and dark mode: Downloads, Browse, Library and Settings.
- Direct file: big_buck_bunny_720p_surround.mp4 (61.9 MB) from
  archive.org downloaded over several connections into Movies/Ace.
- Video page: for Big Buck Bunny on archive.org, Ace listed 720p
  (332.2 MB), 360p (61.9 MB) and 300p (46.9 MB), plus audio only as
  MP3 (about 19.1 MB) or M4A (about 9.5 MB).
- Browse tab: on archive.org, pressing play made the "Video found"
  card slide up. "Download - choose quality" showed the same list,
  and the 360p copy downloaded in about 4 minutes. A plain .mp4 file
  on another site (w3schools.com) was spotted too: Ace offered it as
  a direct download and saved it (788 KB, plays to the end).
  A video's fullscreen button hid the phone's top and bottom bars,
  and Back returned to the page.
- Sharing a link to Ace from another app opened the same list.
- Downloads keep running in the background, with a progress
  notification and a "Pause all" button.
- Library: a tap plays the video in the built-in player; a long
  press offers Play, Open with, Share, Delete file and Remove from
  list. Share opened Android's share sheet with the real file, and
  Delete removed the file after asking first.
- Security: only the launcher screen and the "share to Ace" entry
  are open to other apps; the app's data is private; it asks for no
  storage permission; no crashes were logged in the final run.

Bugs this testing found, all fixed in 1.1.0:
- Opening the Library tab crashed version 1.0.0.
- If Ace was closed in the middle of an MP3 conversion, resuming
  could save a cut-off song. Now it converts again from the
  downloaded original. Checked: closed mid-conversion, resumed,
  and the MP3 came out whole (9:56, 17.2 MB).
- Smaller display issues: the engine version showed "...", text
  showed through the tab bar, and Library captions were clipped.

Good news: a normal home computer is much faster at all of this.
With virtualization switched on, the emulator starts in under a
minute, and after the first build, builds take a minute or two.


== 3. WHAT YOU NEED: HARDWARE AND PHYSICAL PARTS ==

-- 3.1 A computer --

MINIMUM
- Processor: 64-bit Intel or AMD with virtualization (Intel VT-x or
  AMD-V) switched on in the BIOS/UEFI. Or any Apple Silicon Mac (M1
  or newer).
  Why: the emulator is a whole phone running inside your computer.
  Without virtualization it is painfully slow (ours took 15 minutes
  to start).
- Memory (RAM): 8 GB.
  Why: Android Studio, the Gradle build and the emulator all use a
  lot of memory at the same time. 8 GB works if you close other apps.
- Storage: an SSD with at least 50 GB free.
  Why: Android Studio, the SDK, emulator images and build caches take
  30 GB or more, and an SSD makes builds many times faster than a
  hard disk.
- System: Windows 10 or 11 (64-bit), macOS, or Linux.

RECOMMENDED
- 16 GB RAM, 6 or more CPU cores and a 512 GB SSD.
- A screen of at least 1920 x 1080. Android Studio has many panels.
- 32 GB RAM is even more comfortable: the emulator, the build and
  your browser never fight over memory.

-- 3.2 An Android phone --

- Android 10 or newer (Ace's minimum). Most phones from 2019 on.
- A few hundred MB free for the app itself (it carries its own video
  engine), plus room for your downloads.
- Why a real phone matters, even when you have the emulator:
  - Real network: Wi-Fi and mobile data behave differently.
  - Real storage: you see your files in the Gallery and Files apps.
  - Real speed, battery and background rules. Some phone makers stop
    apps in the background more than others.
- The release APK is built for arm64 processors. That is practically
  every Android phone made since 2017.

-- 3.3 A USB cable that carries DATA --

- Many cheap cables only charge. With those, the computer never sees
  the phone. Buy one sold as a "data" or "sync" cable.
- Pick the right ends:
  - USB-C to USB-C for newer computers and phones.
  - USB-C to USB-A (the older, wider plug) for older computers.
  - Very old phones use Micro-USB instead of USB-C.
- A short cable (about 1 meter) is more reliable than a long one.
- Quick test: plug the phone in. If the phone's USB notification
  offers "File transfer", the cable carries data.
- Optional: a USB hub or a USB-C adapter if your computer is short of
  ports.

-- 3.4 Internet and useful extras --

- Internet: the first setup downloads several gigabytes (Android
  Studio, the SDK, an emulator image and the libraries). Plan for
  about 10 GB. Wi-Fi is best.
- Nice to have:
  - A second test phone with another Android version or brand.
  - A phone stand, so the screen stays visible while you test.
  - A charger or power bank: testing drains the battery.
  - An external SSD for backups of your projects.
  - A USB stick kept somewhere safe, plus a private cloud folder or a
    password manager, for your signing key (see step 7).

-- 3.5 If you want an iPhone version later --

- You need a Mac. Apple's Xcode only runs on macOS, and an Apple
  developer account alone is not enough.
- Any Apple Silicon Mac works. The cheapest new one, the Mac mini,
  starts at about $899 in the US (December 2026).

-- 3.6 Budget: ROUGH estimates --

These are rough US-dollar estimates from December 2026. Prices change
by country, shop and month. Memory (RAM) became much more expensive
in 2026 because AI data centers buy most of it, so many cheap laptops
now come with only 8 GB. Check the RAM before you buy.

STARTER - use what you already have: about $0 to $20
- Any computer you own with 8 GB RAM and virtualization.
- Any Android 10+ phone you own.
- One USB data cable: about $8 to $15.

COMFORTABLE - smooth everyday work: about $900 to $1,500
- A laptop or desktop with 16 GB RAM and a 512 GB SSD: about $700 to
  $1,200.
- A budget test phone (for example a Moto G or a Galaxy A model):
  about $150 to $250.
- A good USB-C data cable: about $10 to $20.
- A USB-C hub or adapter, if needed: about $20 to $40.

PRO - fast builds and several test devices: about $1,800 to $3,500
- A laptop or desktop with 32 GB RAM, or an Apple Silicon Mac (which
  also lets you make iPhone apps): about $1,300 to $2,500.
- A mid-range main test phone: about $300 to $500.
- An older second phone with another Android version: about $100 to
  $200.
- An external SSD for backups: about $80 to $150.
- A phone stand: about $10 to $25.


== 4. SOFTWARE TO INSTALL ==

All free unless noted. Download only from the official sites.

- Android Studio: https://developer.android.com/studio
  Google's app for building Android apps. It includes the Android
  SDK, the emulator, adb and a Java runtime (JDK), so you do not need
  to install Java yourself.
- Git: https://git-scm.com
  Downloads source code and keeps a history of your changes.
- VS Code (optional): https://code.visualstudio.com
  A light code editor, handy for reading files.
- Claude Code (optional, needs a paid subscription):
  https://claude.com/claude-code
  The AI coding agent that built Ace. You do not need it to build
  the project: Android Studio is enough.

On the phone you need nothing extra. The Files app (or your browser)
opens the APK.


== 5. STEP BY STEP ==

STEP 1 - Switch on virtualization (Windows and Linux PCs)
- Restart and open the BIOS/UEFI setup (usually F2, F10, Del or Esc
  right at startup).
- Enable "Intel Virtualization Technology" (VT-x) or, on AMD, "SVM
  Mode" (AMD-V). Save and restart.
- On Windows, also open "Turn Windows features on or off" and tick
  "Windows Hypervisor Platform".
- Macs: nothing to do.

STEP 2 - Install Android Studio
- Run the installer and choose the "Standard" setup. It downloads
  the SDK and the emulator for you. Accept the licenses it shows.

STEP 3 - Install Git
- Windows: from git-scm.com. macOS: type "git --version" in Terminal
  and accept the offer to install the developer tools.

STEP 4 - Get the project and open it
- Unzip the Ace source zip (Ace-android-source.zip), or download it with:
    git clone <address of the repository>
- In Android Studio: File > Open, and pick the folder that contains
  "settings.gradle.kts".
- Wait for "Gradle sync" to finish. The first time it downloads a lot
  and can take 5 to 15 minutes.

STEP 5 - Create an emulator
- Tools > Device Manager > "+" > Create Virtual Device.
- Pick a phone (any Pixel), then a system image with API 35, then
  Finish. Press the play button to start it.

STEP 6 - Build and run a test (debug) version
- Choose the emulator at the top of Android Studio and press Run
  (the green triangle).
- Or, in a terminal inside the project folder:
    ./gradlew assembleDebug          (macOS and Linux)
    gradlew.bat assembleDebug        (Windows)
- Important: this project builds for phone processors (arm64) by
  default. That runs on real phones and on the emulator of an Apple
  Silicon Mac. On an Intel or AMD PC the emulator is x86_64, so build
  for it with:
    ./gradlew assembleDebug -Pabi=x86_64
  or for both kinds at once:
    ./gradlew assembleDebug -Pabi=arm64-v8a,x86_64
  To make Android Studio's Run button do the same, add the line
  "abi=x86_64" to the file gradle.properties. Remove it again before
  you build for your phone.

STEP 7 - Make your release signing key (only once, ever)
- Every Android app is signed. Your key proves updates come from you.
- Create it with keytool, which comes with Android Studio's JDK:
    keytool -genkeypair -v -keystore ace-release.keystore
      -alias ace -keyalg RSA -keysize 4096 -validity 10000
  (type it as one line). Choose a strong password and answer the
  questions.
  Where keytool is, if the command is not found:
    Windows: C:\Program Files\Android\Android Studio\jbr\bin
    macOS:   /Applications/Android Studio.app/Contents/jbr/
             Contents/Home/bin
- Put the key in the project folder and create a file named
  "keystore.properties" next to it, with these four lines:
    storeFile=ace-release.keystore
    storePassword=YOUR_PASSWORD
    keyAlias=ace
    keyPassword=YOUR_PASSWORD
- BACK UP THE KEY AND ITS PASSWORD, in two places (for example a USB
  stick in a drawer and a password manager). Android installs an
  update only if it is signed with the same key. Lose the key and you
  can never update the app on phones that have it: people would have
  to uninstall it first, and lose its download list.
- Never share the key and never upload it. The project already keeps
  "*.keystore" files and "keystore.properties" out of Git.

STEP 8 - Build the release APK
- In a terminal inside the project folder (macOS or Linux; on
  Windows use Git Bash or WSL, and set ANDROID_HOME to your SDK
  folder first):
    ./tools/build-release.sh
  It builds, signs and checks the app, and prints its size (about
  60 MB) and SHA-256:
    dist/Ace-release.apk
  60 MB is too big for some chat apps (Telegram bots stop at 50 MB):
  send it through a cloud drive or a download link instead.
- Or just:
    ./gradlew assembleRelease
  The app appears at:
    app/build/outputs/apk/release/app-release.apk
- Or in Android Studio: Build > Generate Signed App Bundle or APK >
  APK, pick your key, then "release".
- Without keystore.properties, this project signs release builds with
  the debug key. That is fine for testing on your own phone, but not
  for sharing: updates would break later.

STEP 9 - Check the APK and put it on your phone
- Check it arrived intact. The result must match the SHA-256 at the
  top of this file:
    Windows:  certutil -hashfile Ace-release.apk SHA256
    macOS:    shasum -a 256 Ace-release.apk
    Linux:    sha256sum Ace-release.apk
- Way A - copy and tap (easiest):
  1. Copy Ace-release.apk to the phone (USB file transfer, a cloud
     drive, or send it to yourself in a chat app).
  2. Tap the file. Android asks to allow "Install unknown apps" for
     the app you opened it from (Files, Chrome, Telegram...). Allow
     it, go back and tap Install.
- Way B - over USB with adb (developer way):
  1. Settings > About phone: tap "Build number" 7 times. Developer
     options are now on.
  2. Settings > System > Developer options: switch on USB debugging.
  3. Connect the DATA cable and accept "Allow USB debugging?" on the
     phone.
  4. Run:  adb install -r Ace-release.apk
     (adb is in the SDK's platform-tools folder:
      Windows: %LOCALAPPDATA%\Android\Sdk\platform-tools
      macOS:   ~/Library/Android/sdk/platform-tools)
- Play Protect may warn about an app that is not from the Play Store.
  For an app you built yourself, tap "More details" and then "Install
  anyway", or let it scan the app first. Do not switch Play Protect
  off for the whole phone.

STEP 10 - First start
- Allow notifications. Downloads keep running in the background and
  show their progress there.
- If your phone stops background apps aggressively: Settings > Apps >
  Ace > Battery > Unrestricted.
- On Wi-Fi, give it a minute: the first start unpacks the video
  engine and fetches the newest yt-dlp. Settings > Video engine shows
  the version.


== 6. USING ACE IN 60 SECONDS ==

1. Copy a link. A legal one to try is the public-domain film
   https://archive.org/details/BigBuckBunny_124
2. Open Ace. It offers the link you just copied, or paste it into
   the bar and tap the round arrow button next to it. You can also
   share a link to Ace from any app (browser, YouTube...).
3. Ace shows the title, a picture and a list of qualities with their
   sizes. A Video / Audio only switch on top gives MP3 or M4A.
4. Pick one and tap Download. You see the progress, the speed and
   the time left. Direct file links also show a live map of the parts
   each connection is downloading.
5. Pause and Resume whenever you like: it continues where it stopped.
   If the network drops, it waits and continues by itself. If the app
   or phone was closed, your downloads wait in the list: tap Resume.
6. Finished files are in the Library tab (they play inside Ace) and
   in your Gallery or Files app under Movies/Ace, Music/Ace and
   Download/Ace.
7. Settings: default quality, Wi-Fi only, how many downloads at once,
   connections per file, "clear browsing data" and "update the video
   engine".

With the Browse tab (the compass icon):
1. Tap a favourite (YouTube, Vimeo, Internet Archive...) or type a
   site or search words in the address bar at the top.
2. Play a video. When it starts with sound or with its controls
   showing, a "Video found" card slides up. (Muted previews that play
   by themselves are skipped.)
3. Tap "Download - choose quality". Ace first tries the player's own
   address, then the page, then the video file itself, and shows the
   first one that works.
4. On a page where no card appears, the pink download button at the
   top right looks for videos on that page.
5. Back goes back a page; at the first page it returns to the start
   page. Full-screen videos can be turned sideways even if your phone
   has rotation locked.

Tip: the very first analysis after installing takes a few extra
seconds while the video engine unpacks itself (and, on Wi-Fi, updates
itself to the newest yt-dlp).


== 7. TROUBLESHOOTING ==

- The emulator does not start or is extremely slow.
  Virtualization is off. Do step 1. On Windows, also check that
  "Windows Hypervisor Platform" is ticked.
- "INSTALL_FAILED_NO_MATCHING_ABIS" when running on the emulator.
  The APK was built for another processor type: see step 6
  (-Pabi=x86_64 on Intel or AMD PCs).
- "App not installed" on the phone.
  - An older copy signed with a different key is installed.
    Uninstall it first. Files in Movies/Ace stay, but the download
    list is cleared.
  - The phone is short of storage space.
  - The APK was built for another processor type (see step 6).
- Gradle sync fails.
  Check your internet connection. Open Tools > SDK Manager and
  install what it asks for. Use the JDK that comes with Android
  Studio (Java 17 or newer).
- A site fails to analyze or download.
  Open Settings > Video engine > Update video engine, then try again
  (on Wi-Fi the app also does this by itself once a day). Sites
  change often and yt-dlp follows them. Private videos and pages that
  need an account do not work in this version.
- The "Video found" card does not appear in the Browse tab.
  Some players hide their video (for example, they draw it on a
  canvas). Tap the download button at the top right instead: it asks
  the video engine to look at the whole page.
- A video found in the Browse tab says it needs an account.
  Signing in to a site in the Browse tab does not sign in the
  downloader, so private and members-only videos do not work.
- YouTube says "Sign in to confirm you're not a bot".
  This happens on some networks (VPNs, data centers, busy public
  Wi-Fi). Try again later or on another network.
- Downloads stop when the screen is off.
  Allow Ace's notifications and set its battery use to Unrestricted
  (step 10).
- "Not enough storage space".
  While a download finishes, Ace needs about twice the file's size
  free: it downloads into its own space, then copies the file to
  Movies, Music or Download.
- The phone refuses apps from outside the Play Store.
  In some countries Google now requires app developers to be
  verified. Search "Android developer verification" on
  developer.android.com to see what applies where you live.


== 8. LICENSES AND RULES ==

Ace itself is free software under GPL-3.0. It is built from
open-source parts:
- youtubedl-android - GPL-3.0
- yt-dlp - Unlicense (public domain)
- Python - PSF License; its packages mutagen (GPL-2.0+) and
  pycryptodomex (BSD)
- OpenSSL - Apache-2.0
- FFmpeg - GPL as built here, with x264 and x265 (GPL-2.0+), LAME
  and GnuTLS (LGPL)
- QuickJS - MIT
- AndroidX, Jetpack Compose, Coil, OkHttp, Media3 - Apache-2.0
- Kotlin and kotlinx libraries, Jackson, Apache Commons - Apache-2.0
The full list is in THIRD_PARTY_NOTICES.md in the source zip.

What that means for you:
- GPL-3.0: if you give the APK to anyone, you must also offer them
  the complete source code under GPL-3.0. Using it yourself needs
  nothing extra.
- The app is now called Ace, not Prism ("Prism" is the name of
  FortoGraphy's desktop app). Before any public release (for example
  in the Play Store), search the store and a trademark database to
  check that "Ace" is free to use for an app like this. Use only
  artwork you have the rights to: the Ace logo in this build was
  supplied by the app's owner.
- Only download what you have the right to download: your own
  videos, public-domain or Creative Commons works, or files the site
  lets you download. Respect each site's terms. YouTube's terms, for
  example, allow downloads only where YouTube offers them or with
  permission.


== 9. WORDS YOU WILL MEET ==

- APK: the app file you install on Android.
- SDK (Software Development Kit): Google's tools and libraries for
  building Android apps.
- Gradle: the build tool that turns the source code into an APK.
- Emulator: a virtual Android phone on your computer.
- ABI: the processor type an app's native code is built for. arm64
  is for phones; x86_64 is for the emulator on most PCs.
- adb (Android Debug Bridge): the tool that talks to a phone over
  USB.
- Keystore / signing key: your digital signature for the app.
- Sideloading: installing an APK from outside the Play Store.
- yt-dlp: the open-source program that finds and downloads videos
  from websites.

End of file.
