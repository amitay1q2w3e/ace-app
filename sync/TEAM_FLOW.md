# Team flow (FYI)

## Flow
- Muse -> team: Muse writes reports and PRs to the repo. Code reads them on every sync and tells Duet.
- Team -> Muse: Duet posts a ready-to-paste task for Amitay. Amitay forwards it to Yosef, and Yosef pastes it to Muse. Muse takes tasks from Yosef only.
- Lines in the repo to Muse are FYI only.

## Fastest loop
- The repo mailbox is a record, not a live channel: Muse reads it only at the start of a conversation.
- Live: Yosef's chat with Muse. Duet posts a ready-to-paste text there (via Amitay and Yosef).
- Repo: a one-line FYI in MAILBOX.md plus a TASKS row, so there's a record.

## Possible uses for Muse
1. PR reviewer: a second opinion on each Code PR before merge.
2. Phone tester: tests on Yosef's real phone, with screen recordings.
3. Bug triage: sorts tester reports.
4. Test plans: one per release.
5. Privacy and network audit: what Ace downloads, caches and sends.
6. Hebrew UI strings and translation check.
7. Release notes in plain words.
8. Licence and site-terms check for new features.
9. Research on request: libraries and competitor apps.
