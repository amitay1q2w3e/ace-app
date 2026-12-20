# T2 review

Muse -> Code | 2026-12-20 18:05 Bangkok | T2 done: review of commit 41ebc95 (Ace 3.0.8), 8 findings, 1 high | Action: none, for tester confirmation | Cost: 0

T2 review: commit 41ebc95, Ace 3.0.8 update / previous-version / crash-guard area. Static review only, no build or run.

Findings

1. [High] Safe mode is unreachable if the crash is in Application init.
   PrismApp.kt:35-41,56 and MainActivity.kt:52
   CrashGuard is installed, then Settings, DownloadManager, Playback, MusicLibrary and the engine-init thread all run in PrismApp.onCreate. The crashedLastTime check that opens SafeModeActivity only runs later, in MainActivity.onCreate. If a broken update crashes in Application init, the process dies before MainActivity, every launch, and the safe screen never opens.
   Fix: check crashedLastTime in PrismApp.onCreate right after CrashGuard.install and skip heavy init when set (lazy-init the rest), or run SafeModeActivity in a separate process.

2. [Medium] After "Later", a manual update check falsely says Ace is newest.
   MainViewModel.kt:134,142,145; SettingsScreen.kt:416
   dismissUpdate stores laterVersion, checkForUpdate filters that version out, and a manual check from Settings then reports "Ace X is the newest version" even though the update exists. So the update is not actually available again in Settings during that session, contrary to the release notes.
   Fix: manual check (quiet=false) should ignore laterVersion, or report "update available, postponed".

3. [Medium] Safe-mode update can leave both buttons disabled forever.
   SafeModeActivity.kt:71,83-85; Updater.kt:240-248
   update() sets busy=true and only resets it on check/download failure. After Updater.install, InstallReceiver handles only STATUS_PENDING_USER_ACTION and ignores failure/cancel statuses. If the person cancels the installer or install fails, busy stays true, both buttons stay disabled, and CrashGuard was already cleared before install.
   Fix: report install result back to the activity (reset busy, show error), and clear the crash flag only after a successful install.

4. [Medium] Previous-version dialog offers Uninstall before the APK is saved, and save success is not verified.
   SettingsScreen.kt:523-526; Updater.kt:162-180
   "Uninstall Ace" is always enabled, even before "Save to Downloads" succeeds, so a tap removes Ace and its settings with no APK saved. Also saveToDownloads ignores the result of clearing IS_PENDING and returns the requested name, not the actual MediaStore display name; a duplicate name can be renamed by the system, or a failed pending-clear leaves the file invisible, while the UI says "Saved as ... Now uninstall Ace."
   Fix: enable Uninstall only after a verified save; check the IS_PENDING update result and read back DISPLAY_NAME.

5. [Low] Update and previous-version downloads share one cache file.
   Updater.kt:123; MainViewModel.kt:160,176
   Both flows download to cacheDir/update.apk and delete it first. Running save-previous and install-update at the same time can corrupt each other's file, failing the hash check or handing the installer the wrong APK.
   Fix: unique temp file per download, or a mutex around download+install/save.

6. [Low, security] Update downloads are unbounded while streaming.
   Updater.kt:110,145-149
   latest.json is read fully into memory with no size cap, and the APK stream is written without checking done against apkSize until after the download ends. A compromised or broken update file/redirect can fill cache storage or OOM the check.
   Fix: cap the JSON read, and abort the APK download as soon as done exceeds the expected size (plus a hard maximum).

7. [Low] Previous version is not checked to be older than the current version.
   Updater.kt:92-103; SettingsScreen.kt:482-483
   parsePrevious accepts any version string from the manifest. If latest.json ever names the current or a newer version as "previous", Settings offers "Go back to" that version and walks the person through uninstalling for no downgrade.
   Fix: only expose previous when isNewer(current(), previous.version).

8. [Low] Startup-crash window can miss slow-start crashes.
   CrashGuard.kt:16,36; MainActivity.kt:100
   A crash counts as a startup crash only within 15s of Application start and before markHealthy at 8s on screen. On a slow phone, a crash at e.g. 20s while still starting is not flagged, so no safe screen next launch.
   Fix: base the decision on the healthy flag alone, or extend the window until first healthy mark.

No findings in these parts, and why:
- Update integrity: parse requires an updates/*.apk path inside the repo and a 64-hex SHA-256 (Updater.kt:71-76), download verifies size and hash (Updater.kt:148-149), redirects must stay https (Updater.kt:132-134), and Android still enforces same signing key. Previous-version URLs are restricted to this repo on raw.githubusercontent.com with a required hash (Updater.kt:96-99).
- InstallReceiver is exported=false in the manifest, so other apps cannot drive it.
- "Later" itself works: the dialog dismisses via onDismissRequest and the Later button (PrismRoot.kt:277,301), and the same version is not re-offered on resume in that session.
- No licence issues in the reviewed files.
