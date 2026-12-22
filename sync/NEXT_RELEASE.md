# Open items for the next release (neutral list)

Status as of 2026-12-22. 3.0.9 to 3.1.1 are on main. Each item: area, what is wrong, done when.

| # | Area | What is wrong | Done when | Status |
|---|---|---|---|---|
| 1 | ui/PrismRoot, safe/ | Safe screen could not open when the crash happened in Application init | Crash in init opens the safe screen | Merged in 3.0.9 (PR #2) |
| 2 | playback/Playback.kt, PlaybackService.kt | Mini-player X hid the bar but kept playing | X stops playback and clears the queue | Merged in 3.0.9 (PR #3) |
| 3 | browser/, engine/ | Leaving Browse or closing the player keeps loading, prefetch, buffering and cache | Leaving stops loading and clears the cache; test on a phone | Released in 3.1.0; needs a phone test |
| 4 | app start | First launch is slower than 3.0.5 | Cold start time measured and within 3.0.5 level | Released in 3.1.0; cold start not measured yet, needs a phone |
| 5 | engine/, network | Network traffic is higher than needed | Traffic measured before and after a change | Reduced in 3.1.0; traffic not measured yet, needs a phone |
| 6 | browser/ quick-launch | Quick-launch list has 8 sites; each needs a terms check | Each site's terms checked and noted in the repo | Done in 3.1.0 (docs/SITES.md) |
| 7 | torrent/, native/torrent | Magnet links and .torrent files | Pick files, download, pause and resume; needs a phone test | Released in 3.0.12 |
| 8 | update/Updater.kt, ui/screens/SettingsScreen.kt | Rollback offers only 3.0.5; list should cover the last 3 versions, skipping 3.0.6 | Each offered version's APK is verified against its commit before it is offered | Released in 3.1.0 |
| 9 | sync/T2_review.md | Review findings on 3.0.8 (medium and low) | Each finding fixed or marked not applicable with a reason | Released (3.0.9, 3.0.10, 3.0.11) |
| 10 | release notes | Notes for Yosef | Notes reviewed by Yosef | Open |
| 11 | update/Updater.kt | Update download reset when leaving Ace | Download resumes from partial file | Merged in 3.0.10 (PR #5) |
| 12 | settings feedback inbox | Feedback opens email with placeholder recipient (PR #4) | Support address given by Amitay, then merged | Held (PR #4): the address needs Amitay's word |
| 13 | update/ | Notification when a new version is out | Shown even when Ace is closed; needs a phone test | Released in 3.0.11, hourly since 3.1.1 |
| 14 | tour/ | Guided tour and What's new after each update; every release adds its entry to tour/Changelog.kt | Needs a phone test | Released in 3.1.0 |
| 15 | music/, online/ | SponsorBlock, Spotify playlist links, audiobooks | Needs a phone test | Released in 3.1.0 |
| 16 | .github/workflows/release.yml | Release from GitHub | Amitay adds the secrets (docs/RELEASE_WORKFLOW.md), then a first run | Waiting for the secrets |
| 17 | open PRs | #6, 8, 9, 11 to 22 are written against older code | Each one checked against 3.1.0, then merged, updated or closed (#6 and #18 overlap with the new tour) | Open |

Notes:
- Code reviews, tests and publishes. The launch test (AppStartTest) must pass before any publish.
- Release only after Amitay's OK (RULES R2).
