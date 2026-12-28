# In-app updates

Ace looks at `latest.json` here about every hour. If `version` is newer than the installed app, it offers the update,
downloads the APK for the phone (`arm64` or `32bit`), checks its size and SHA-256, and installs it over the old app.
Downloads and settings stay (same package name, same signing key).

To release, follow `docs/RELEASE_WORKFLOW.md` (and `HANDOFF.md`, section 3). Don't change these files by hand.

## Windows (Ace-windows.exe)

Ace for Windows reads `windows-latest.json` at start and every hour. If `version` is newer, it offers the update,
downloads `Ace-windows.exe`, checks its size and SHA-256, swaps it in and restarts. Downloads and settings live in the
user's own folders, so they stay. To release: raise the version in the app, build, replace the exe, then update
`version`, `notes`, `size` and `sha256` here.
