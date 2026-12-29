package dev.prism.android.tour

/**
 * What each version added, newest first, in the words people see. The newest entry must be this
 * version (ChangelogTest checks it), so no release can go out without its own "What's new".
 * [Change.spot] is the button to light up when the person taps "Show me".
 */
object Changelog {
    data class Change(val text: String, val spot: Spot? = null)
    data class Version(val version: String, val changes: List<Change>)

    val all = listOf(
        Version("3.4.1", listOf(
            Change("A new Ace logo: on your home screen, on the start screen and inside the app."),
        )),
        Version("3.4.0", listOf(
            Change("A new glass look: a floating tab bar and mini player, rounder shapes and a new font."),
            Change("The mini player has shuffle, previous, next and repeat.", Spot.TAB_MUSIC),
            Change("Meet Ace: the monkey now moves with you, and dances to your music."),
        )),
        Version("3.3.0", listOf(
            Change("Movies has its own tab: free classic films and cartoons on shelves, in a dark cinema look.", Spot.FILMS),
            Change("Continue watching on Home: one tap goes on where you stopped."),
            Change("Files named like episodes are grouped into shows in My files, and the next episode plays by itself.", Spot.TAB_LIBRARY),
            Change("An optional size limit for videos, in Settings. It asks first and only removes videos you watched to the end.", Spot.TAB_SETTINGS),
            Change("Sign-ins in Browse stay after you close Ace. Downloads never use them."),
            Change("Safer downloads: every part is checked, and Ace tells you if your chosen folder or the player doesn't work."),
        )),
        Version("3.2.0", listOf(
            Change("One simple bar on Home: paste any link or type anything, and Ace works out what to do.", Spot.LINK),
            Change("Saving takes one tap: the video, or only the sound. Bigger buttons and clearer text everywhere."),
            Change("Music moves better: the cover grows into the player, and you can pull the player down to close it.", Spot.TAB_MUSIC),
            Change("Sleep timer in the player: books and music stop by themselves, with a soft fade."),
            Change("Ace speaks Hebrew. Pick your language when Ace opens, or in Settings."),
            Change("Make your own language: write your own words, in any language or with emoji, for every text in Ace."),
            Change("Updates take one tap. On Wi-Fi, Ace gets the new version ready before you tap."),
            Change("Paste one or more Spotify playlist links in Get music: every song downloads at once, and each list becomes a playlist in My music.", Spot.GET_MUSIC),
            Change("Have a song list in a file (CSV)? Get music can download all of it."),
            Change("Report a bug or send an idea from Settings. It opens your own email app."),
        )),
        Version("3.1.1", listOf(Change("Ace tells you about a new version sooner, usually within an hour or two. Allow notifications to get it."))),
        Version("3.1.0", listOf(
            Change("A guided tour of Ace, and this “What's new” after every update.", Spot.SETTINGS_TOUR),
            Change("Free audiobooks: thousands of classics, and Ace remembers where you stopped.", Spot.AUDIOBOOKS),
            Change("Paste a public Spotify playlist link in Get music, and Ace finds its songs.", Spot.GET_MUSIC),
            Change("Songs from YouTube skip the talking and sponsor parts (SponsorBlock). You can change it in Settings.", Spot.SPONSOR),
            Change("Closing a video, a song or a site stops it at once, and Ace uses less mobile data."),
            Change("Settings can take you back to any of the last 3 versions."),
        )),
        Version("3.0.12", listOf(
            Change("Torrents: paste a magnet link or open a .torrent file, and pick the files you want.", Spot.LINK),
            Change("Free films have a Torrent button.", Spot.FILMS),
        )),
        Version("3.0.11", listOf(
            Change("Ace tells you when a new version is out, even when it is closed."),
            Change("If an update is cancelled, you can try again right away."),
        )),
        Version("3.0.10", listOf(Change("An update keeps downloading when you leave Ace."))),
    )

    /** The last 3 versions. */
    val latest get() = all.take(3)
}
