# Open items for the next release (neutral list)

Status as of 2026-12-20 (Bangkok). 3.0.9 and 3.0.10 are on main. Each item: area, what is wrong, done when.

| # | Area | What is wrong | Done when | Status |
|---|---|---|---|---|
| 1 | ui/PrismRoot, safe/ | Safe screen could not open when the crash happened in Application init | Crash in init opens the safe screen | Merged in 3.0.9 (PR #2) |
| 2 | playback/Playback.kt, PlaybackService.kt | Mini-player X hid the bar but kept playing | X stops playback and clears the queue | Merged in 3.0.9 (PR #3) |
| 3 | browser/, engine/ | Leaving Browse or closing the player keeps loading, prefetch, buffering and cache | Leaving stops loading and clears the cache; test on a phone | Open |
| 4 | app start | First launch is slower than 3.0.5 | Cold start time measured and within 3.0.5 level | Open |
| 5 | engine/, network | Network traffic is higher than needed | Traffic measured before and after a change | Open |
| 6 | browser/ quick-launch | Quick-launch list has 8 sites; each needs a terms check | Each site's terms checked and noted in the repo | Open |
| 7 | (left out) | Magnet-link download is not part of this release | n/a | Not planned |
| 8 | update/Updater.kt, ui/screens/SettingsScreen.kt | Rollback offers only 3.0.5; list should cover the last 3 versions, skipping 3.0.6 | Each offered version's APK is verified against its commit before it is offered | Open |
| 9 | sync/T2_review.md | Review findings on 3.0.8 (medium and low) | Each finding fixed or marked not applicable with a reason | Open |
| 10 | release notes | Notes for Yosef | Notes reviewed by Yosef | Open |
| 11 | update/Updater.kt | Update download reset when leaving Ace | Download resumes from partial file | Merged in 3.0.10 (PR #5) |
| 12 | settings feedback inbox | Feedback opens email with placeholder recipient (PR #4) | Support address given by Amitay, then merged | Held (PR #4) |

Notes:
- Code reviews, tests and publishes. The launch test (AppStartTest) must pass before any publish.
- Release only after Amitay's OK (RULES R2).
