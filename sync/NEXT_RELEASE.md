# Next release: candidate list (FYI, suggestions for Yosef to consider)

Plan as written by Amitay: Muse may write fixes as PRs on muse/* branches before Tue Dec 22 12:00 Bangkok. Code reviews, runs the tests (the launch test must pass), and publishes one release on Tuesday after Amitay's OK.

## Candidate items
1. The 8 findings in sync/T2_review.md. The high one first: the safe screen on a startup crash.
2. Mini-player X stops playback, clears the queue and releases the player. Swipe-away stops the service when nothing is playing.
3. Leaving Browse or closing the player stops loading, prefetch, buffering and download previews, and clears the cache. Suggested pieces: WebView stopLoading/onPause/destroy; pause iframe and shadow-DOM audio; cancellable stream-link prefetch; StreamLinks.get() can block up to 90 s.
4. Faster first launch; find the slowdown since 3.0.5.
5. Review and reduce network traffic.
6. Recommended sites for quick launch in the in-app browser. Open question: only official, legal sites should be listed. Amitay to decide the list.
7. (Left off for now; see note.)
8. Settings: roll back to a recent version. Open question: Android won't install an older version over a newer one, so this would stay an uninstall-then-install path, as in 3.0.8. Amitay to decide whether to offer more than the last version.
9. Idea from Muse: a free GitHub Actions emulator launch check on each push and PR. The signing key stays out of CI.
10. Release notes include a short personal note for Yosef, written by Muse. Yosef reviews it.

## Note on item 7
The "paste a magnet link" download was left off. It is the torrent download path that was turned down earlier, and it would not go into this release.
