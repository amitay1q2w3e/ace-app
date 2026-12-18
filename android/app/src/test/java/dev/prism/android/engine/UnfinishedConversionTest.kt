package dev.prism.android.engine

import org.junit.Assert.assertEquals
import org.junit.Test

/** A cut-off audio conversion must never be published as a finished file. */
class UnfinishedConversionTest {
    private fun drop(format: String, vararg names: String) = MediaEngine.unfinishedConversions(names.toList(), format)

    @Test
    fun cutOffMp3IsDroppedWhileTheOriginalIsStillThere() {
        assertEquals(listOf("Big Buck Bunny [BigBuckBunny_124].mp3"), drop("mp3", "Big Buck Bunny [BigBuckBunny_124].ogg", "Big Buck Bunny [BigBuckBunny_124].mp3"))
    }

    @Test
    fun finishedMp3IsKept() {
        // yt-dlp deletes the original only after the conversion succeeded.
        assertEquals(emptyList<String>(), drop("mp3", "Song [abc].mp3"))
    }

    @Test
    fun partsAndSideFilesAreNotOriginals() {
        assertEquals(emptyList<String>(), drop("mp3", "Song [abc].webm.part", "Song [abc].mp3", "Song [abc].jpg", "Song [abc].webm.ytdl"))
    }

    @Test
    fun nothingToDropBeforeTheConversionStarts() {
        assertEquals(emptyList<String>(), drop("mp3", "Song [abc].webm"))
    }

    @Test
    fun sameFormatConversionsUseTempNamesAndAreLeftToYtDlp() {
        // For m4a from m4a, yt-dlp writes "<name>.temp.m4a" and keeps "<name>.orig.m4a"; neither is a final name.
        assertEquals(emptyList<String>(), drop("m4a", "Song [abc].orig.m4a", "Song [abc].temp.m4a"))
    }

    @Test
    fun formatsCompareWithoutCase() {
        assertEquals(listOf("Song [abc].MP3"), drop("mp3", "Song [abc].m4a", "Song [abc].MP3"))
    }

    @Test
    fun filesOfOtherDownloadsAreIgnored() {
        assertEquals(emptyList<String>(), drop("mp3", ".prism-result", "notes.txt", "Song [abc].mp3"))
    }
}
