# In-app updates

Ace looks at `latest.json` here about every hour. If `version` is newer than the installed app, it offers the update,
downloads the APK for the phone (`arm64` or `32bit`), checks its size and SHA-256, and installs it over the old app.
Downloads and settings stay (same package name, same signing key).

To release, follow `docs/RELEASE_WORKFLOW.md` (and `HANDOFF.md`, section 3). Don't change these files by hand.
