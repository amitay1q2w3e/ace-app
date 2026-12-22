# Contributing to Ace

Thanks for your interest in Ace. This is a small project with a specific workflow;
following it keeps reviews fast.

## Workflow

1. Open an issue first for anything larger than a small fix, so the approach can be
   agreed before code is written.
2. Work on a topic branch (`muse/<topic>` for the team's AI assistants; a short
   descriptive name otherwise). Contributors do not push to `main`; the maintainer
   agent (see `HANDOFF.md`) may, after the checks pass. Release files change only through a release.
3. Keep each pull request to one topic. Update `PROGRESS.md` with a short factual
   note when the change is user-visible.
4. Make sure the checks pass before asking for review:

   ```sh
   cd android
   ./gradlew testReleaseUnitTest lintRelease
   ```

5. A reviewer reviews and tests the PR before merge. Releases are published only
   with the owner's approval, after the launch test (`AppStartTest`) passes.
   The `updates/` folder and release APKs change only as part of an approved release.

## Rules

- **No secrets** in the repo, issues, or PRs: no keys, tokens, passwords, or
  keystores. Release signing material lives outside this repository.
- **No personal details** in commits, issues, or PRs. Refer to people by role.
- **No copied code, images, or text** from other apps. Borrow ideas, build Ace's
  own version.
- **Respect site terms.** No login-cookie handling, no DRM circumvention, no
  bypassing platform restrictions. Download only what you have the right to.
- **Licenses:** Ace is GPL-3.0. If you add or update a third-party component, keep
  `android/THIRD_PARTY_NOTICES.md` accurate. Prefer no new dependencies.
- **Free tools only** unless the owner approves a cost in advance.
- **Short, factual messages** in issues, PRs, and team channels.
- Treat downloaded files (APKs, pages, media) as untrusted: keep them separate
  and never execute them.

## Reporting bugs

Use the bug report template. Include the Ace version, Android version, device,
what you did, what happened, and what you expected. Never include passwords,
cookies, tokens, or private links.
