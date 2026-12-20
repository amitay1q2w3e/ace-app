# Next release: candidate list (FYI, suggestions for Yosef to consider)

Timing (A approved on 2026-12-20): ASAP, not Tuesday. Muse writes fixes as PRs on muse/* branches. When Yosef or Amitay says "sync", Code reviews, runs the tests (the launch test must pass), merges, and publishes after Amitay's OK.

## Candidate items
1. The 8 findings in sync/T2_review.md. The high one first: the safe screen on a startup crash.
2. Mini-player X stops playback, clears the queue and releases the player. Swipe-away stops the service when nothing is playing.
3. Leaving Browse or closing the player stops loading, prefetch, buffering and download previews, and clears the cache. Suggested pieces: WebView stopLoading/onPause/destroy; pause iframe and shadow-DOM audio; cancellable stream-link prefetch; StreamLinks.get() can block up to 90 s.
4. Faster first launch; find the slowdown since 3.0.5.
5. Review and reduce network traffic.
6. Quick-launch sites in the in-app browser: the 8 sites the app already offers (YouTube, Instagram, TikTok, Facebook, X, Vimeo, SoundCloud, Archive). Amitay's answer: "Everything", legal sources only, Code's pick. Before release, Code checks each site's terms for the way the app uses it.
7. (Left off for now; see note.)
8. Settings: roll back to any of the last 3 versions, skipping known-broken builds (3.0.6 is skipped). Amitay's answer: OK. Each rollback is an uninstall-then-install path, as in 3.0.8. Versions offered: 3.0.7 (commit d60288c), 3.0.5 (commit 9c1184f), 3.0.1 (commit c2bfae7). Code verifies each old APK is in its commit before offering it.
9. Idea from Muse: a free GitHub Actions emulator launch check on each push and PR. The signing key stays out of CI.
10. Release notes include a short personal note for Yosef, written by Muse. Yosef reviews it.

## Note on item 7
The "paste a magnet link" download was left off. It is the torrent download path that was turned down earlier, and it would not go into this release.
