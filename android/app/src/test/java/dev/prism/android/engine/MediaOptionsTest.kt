package dev.prism.android.engine

import dev.prism.android.data.Kind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.roundToLong

class MediaOptionsTest {
    private fun v(id: String, ext: String, codec: String, w: Int, h: Int, fps: Int, size: Long) =
        Fmt(id, ext, codec, "none", h, fps, size, 0, w)

    private fun a(id: String, ext: String, codec: String, size: Long) = Fmt(id, ext, "none", codec, 0, 0, size, 0, 0)

    /** archive.org/details/BigBuckBunny_124 as yt-dlp 2026.12 reports it: no codecs, no fps. */
    private val archive = listOf(
        Fmt("0", "ogv", null, null, 300, 0, 46_935_223, 0, 533),
        Fmt("1", "mp4", null, null, 360, 0, 61_878_609, 0, 640),
        Fmt("2", "avi", null, null, 720, 0, 332_243_668, 0, 1280),
    )

    /** The shape of a YouTube watch page: separate streams in three codecs, one progressive 360p. */
    private val youtube = listOf(
        a("139", "m4a", "mp4a.40.5", 1_200_000), a("140", "m4a", "mp4a.40.2", 3_300_000), a("251", "webm", "opus", 4_000_000),
        v("160", "mp4", "avc1.4d400c", 256, 144, 30, 1_000_000),
        v("133", "mp4", "avc1.4d4015", 426, 240, 30, 2_000_000),
        v("134", "mp4", "avc1.4d401e", 640, 360, 30, 5_000_000),
        v("243", "webm", "vp9", 640, 360, 30, 4_500_000),
        Fmt("18", "mp4", "avc1.42001E", "mp4a.40.2", 360, 30, 7_000_000, 0, 640),
        v("135", "mp4", "avc1.4d401f", 854, 480, 30, 9_000_000),
        v("298", "mp4", "avc1.4d4020", 1280, 720, 60, 20_000_000),
        v("302", "webm", "vp9", 1280, 720, 60, 18_000_000),
        v("137", "mp4", "avc1.640028", 1920, 1080, 30, 30_000_000),
        v("248", "webm", "vp9", 1920, 1080, 30, 25_000_000),
        v("399", "mp4", "av01.0.08M.08", 1920, 1080, 30, 20_000_000),
        v("299", "mp4", "avc1.64002a", 1920, 1080, 60, 45_000_000),
        v("303", "webm", "vp9", 1920, 1080, 60, 40_000_000),
        Fmt("sb0", "mhtml", "none", "none", 45, 0, 0, 0, 80),
    )

    @Test
    fun archiveOrgGetsOneOptionPerHeightAndAudio() {
        val opts = MediaOptions.build(archive, 596, preferH264 = true)
        assertEquals(listOf("720p", "360p", "300p", "MP3", "M4A"), opts.map { it.label })
        assertEquals("HD · AVI", opts[0].detail)
        assertEquals(332_243_668L, opts[0].sizeBytes)
        assertEquals(1, opts[0].streams)
        assertEquals("bv*[height<=360]+ba/b[height<=360]/bv*+ba/b", opts[1].formatSelector)
        assertEquals("Audio only · AAC", opts[4].detail)
        assertEquals(Kind.AUDIO, opts[3].kind)
        assertEquals("mp3", opts[3].audioFormat)
        assertEquals(MediaOptions.AUDIO_SELECTOR, opts[3].formatSelector)

        assertEquals("720p", MediaOptions.defaultOption(opts, 1080)?.label)
        assertEquals("360p", MediaOptions.defaultOption(opts, 480)?.label)
        assertEquals("720p", MediaOptions.defaultOption(opts, 0)?.label)
        assertEquals("300p", MediaOptions.defaultOption(opts, 240)?.label) // nothing that small: the smallest
        assertEquals("MP3", MediaOptions.defaultOption(opts, 1080, audioFirst = true)?.label)
    }

    @Test
    fun youtubePrefersH264AndAddsTheAudioItWillMerge() {
        val opts = MediaOptions.build(youtube, 300, preferH264 = true)
        assertEquals(listOf("1080p60", "720p60", "480p", "360p", "240p", "144p", "MP3", "M4A"), opts.map { it.label })
        val top = opts[0]
        assertEquals("HD · H.264 · MP4", top.detail)
        assertEquals(2, top.streams)
        assertEquals(45_000_000L + 3_300_000L, top.sizeBytes) // 299 + the m4a audio, not the bigger opus
        // At 360p the progressive stream wins (it has audio), so there is nothing to merge.
        val p360 = opts.first { it.label == "360p" }
        assertEquals(1, p360.streams)
        assertEquals("H.264 · MP4", p360.detail)
        assertEquals(7_000_000L, p360.sizeBytes)
        assertEquals("Audio only · original AAC", opts.last().detail)
        assertEquals(3_300_000L, opts.last().sizeBytes)
    }

    @Test
    fun withoutH264PreferenceTheLabelFollowsYtDlpsCodecOrder() {
        val opts = MediaOptions.build(youtube, 300, preferH264 = false)
        assertEquals("HD · VP9 · MP4", opts[0].detail) // 60 fps beats AV1 at 30
        val p360 = opts.first { it.label == "360p" }
        assertEquals("VP9 · MP4", p360.detail)
        assertEquals(2, p360.streams)
    }

    @Test
    fun uprightVideosAreNamedAndLimitedByTheirShortSide() {
        val shorts = listOf(
            a("140", "m4a", "mp4a.40.2", 1_000_000),
            v("137", "mp4", "avc1", 1080, 1920, 30, 12_000_000),
            v("136", "mp4", "avc1", 720, 1280, 30, 6_000_000),
            v("135", "mp4", "avc1", 480, 854, 30, 3_000_000),
        )
        val opts = MediaOptions.build(shorts, 40, preferH264 = true)
        assertEquals(listOf("1080p", "720p", "480p", "MP3", "M4A"), opts.map { it.label })
        assertEquals("bv*[width<=1080]+ba/b[width<=1080]/bv*+ba/b", opts[0].formatSelector)
        assertEquals(1080, opts[0].height)
    }

    @Test
    fun unknownShapesStillOfferSomething() {
        val noHeights = listOf(Fmt("hls", "mp4", null, null, 0, 0, 0, 0))
        assertEquals("Best", MediaOptions.build(noHeights, 0, true).first().label)
        assertEquals("Best", MediaOptions.build(emptyList(), 0, true).single().label)
    }

    @Test
    fun quickChoicesArePlainAndOnlyRealOptions() {
        val opts = MediaOptions.build(youtube, 300, preferH264 = true)
        val quick = MediaOptions.quickChoices(opts, "mp3")
        assertEquals(listOf("Best quality", "Smaller file", "Audio only"), quick.map { it.first })
        assertEquals(listOf("1080p60", "360p", "MP3"), quick.map { it.second.label })
        // The saved audio format wins the audio choice.
        assertEquals("M4A", MediaOptions.quickChoices(opts, "m4a").last().second.label)
        // One video quality only: no duplicate Smaller file row.
        val single = listOf(QualityOption("v360", Kind.VIDEO, "360p", "MP4", 100, "b", height = 360))
        assertEquals(listOf("Best quality"), MediaOptions.quickChoices(single).map { it.first })
        val lowResolution = listOf(
            QualityOption("v720", Kind.VIDEO, "720p", "HD", 700, "b", height = 720),
            QualityOption("v240", Kind.VIDEO, "240p", "MP4", 200, "b", height = 240),
        )
        assertEquals("v240", MediaOptions.quickChoices(lowResolution).last().second.id)
        // Audio-only media: just the audio choice.
        val audioOnly = opts.filter { it.kind == Kind.AUDIO }
        assertEquals(listOf("Audio only"), MediaOptions.quickChoices(audioOnly).map { it.first })
    }

    @Test
    fun parsesRealProgressLines() {
        val first = MediaOptions.parseProgress("[download]   0.0% of   59.01MiB at  Unknown B/s ETA Unknown")!!
        assertEquals(0f, first.percent)
        assertEquals((59.01 * 1024 * 1024).roundToLong(), first.totalBytes)
        assertEquals(-1L, first.speedBps)
        assertEquals(-1L, first.etaSec)

        val mid = MediaOptions.parseProgress("[download]  54.2% of   59.01MiB at   10.70MiB/s ETA 00:02")!!
        assertEquals(54.2f, mid.percent)
        assertEquals((10.70 * 1024 * 1024).roundToLong(), mid.speedBps)
        assertEquals(2L, mid.etaSec)

        val end = MediaOptions.parseProgress("[download] 100% of   59.01MiB in 00:00:25 at 2.29MiB/s")!!
        assertEquals(100f, end.percent)

        val frag = MediaOptions.parseProgress("[download]  12.5% of ~ 120.33MiB at    2.10MiB/s ETA 01:02:03 (frag 5/40)")!!
        assertEquals(12.5f, frag.percent)
        assertEquals((120.33 * 1024 * 1024).roundToLong(), frag.totalBytes)
        assertEquals(3723L, frag.etaSec)

        assertNull(MediaOptions.parseProgress("[download] Destination: x.mp4"))
        assertNull(MediaOptions.parseProgress("[Merger] Merging formats into \"x.mp4\""))
    }

    @Test
    fun namesTheStages() {
        assertEquals("Downloading", MediaOptions.phaseOf("[download] Destination: a/b.mp4"))
        assertEquals("Converting audio", MediaOptions.phaseOf("[ExtractAudio] Destination: a/b.mp3"))
        assertEquals("Merging video and audio", MediaOptions.phaseOf("[Merger] Merging formats into \"a.mp4\""))
        assertEquals("Finishing", MediaOptions.phaseOf("[Metadata] Adding metadata to \"a.mp4\""))
        assertNull(MediaOptions.phaseOf("[info] Writing '%(filepath)s' to: x"))
    }

    @Test
    fun tracksOverallProgressAcrossStreamsAndStages() {
        val t = MediaEngine.Tracker(streams = 2, estimate = 100_000_000)
        assertTrue(t.feed("[download] Destination: x.f299.mp4"))
        assertTrue(t.feed("[download]  50.0% of   40.00MiB at    2.00MiB/s ETA 00:10"))
        assertEquals(0.25f, t.snapshot().fraction)
        assertEquals(25_000_000L, t.snapshot().downloadedBytes)
        assertEquals(10L, t.snapshot().etaSec)
        assertFalse(t.feed("[info] something unrelated"))
        assertEquals(2L * 1024 * 1024, t.snapshot().speedBps) // keeps the last speed
        t.feed("[download] 100% of   40.00MiB in 00:00:20 at 2.00MiB/s")
        t.feed("[download] Destination: x.f140.m4a")
        assertEquals(0.5f, t.snapshot().fraction)
        t.feed("[download]  50.0% of    3.00MiB at    1.00MiB/s ETA 00:01")
        assertEquals(0.75f, t.snapshot().fraction)
        t.feed("[Merger] Merging formats into \"x.mp4\"")
        val merging = t.snapshot()
        assertEquals(1f, merging.fraction)
        assertEquals("Merging video and audio", merging.phase)
        assertEquals(0L, merging.speedBps)
    }

    @Test
    fun aResumedDownloadCountsStreamsThatAreAlreadyThere() {
        val t = MediaEngine.Tracker(streams = 2, estimate = -1)
        t.feed("[download] /w/x [id].f299.mp4 has already been downloaded")
        assertEquals(0.5f, t.snapshot().fraction)
        t.feed("[download] Destination: /w/x [id].f140.m4a")
        assertEquals(0.5f, t.snapshot().fraction)
        t.feed("[download] 100% of    3.00MiB in 00:00:02 at 1.50MiB/s")
        assertEquals(1f, t.snapshot().fraction)
        assertEquals(-1L, t.snapshot().totalBytes) // two streams and no estimate: size unknown
    }

    @Test
    fun audioConversionReportsItsStage() {
        val t = MediaEngine.Tracker(streams = 1, estimate = -1)
        t.feed("[download] Destination: a/Big Buck Bunny [BigBuckBunny_124].mp4")
        t.feed("[download]  94.9% of   59.01MiB at   19.11MiB/s ETA 00:00")
        assertEquals((59.01 * 1024 * 1024).roundToLong(), t.snapshot().totalBytes)
        t.feed("[ExtractAudio] Destination: a/Big Buck Bunny [BigBuckBunny_124].mp3")
        assertEquals("Converting audio", t.snapshot().phase)
        assertEquals(1f, t.snapshot().fraction)
    }

    @Test
    fun findsTheLinkInSharedText() {
        assertEquals("https://youtu.be/abc123", MediaOptions.extractUrl("Check this out https://youtu.be/abc123!"))
        assertEquals("https://example.com/a?b=1", MediaOptions.extractUrl("(see https://example.com/a?b=1)."))
        assertNull(MediaOptions.extractUrl("no link here"))
        assertNull(MediaOptions.extractUrl("ftp://example.com/file"))
    }

    @Test
    fun onlyWebLinksReachYtDlp() {
        assertTrue(MediaEngine.isWebLink("https://archive.org/details/BigBuckBunny_124"))
        assertTrue(MediaEngine.isWebLink("HTTP://EXAMPLE.COM/A"))
        assertFalse(MediaEngine.isWebLink("--exec=rm -rf /"))
        assertFalse(MediaEngine.isWebLink("https://a.com/x --exec y"))
        assertFalse(MediaEngine.isWebLink("file:///data/data/x"))
        assertFalse(MediaEngine.isWebLink("javascript:alert(1)"))
    }

    @Test
    fun errorsAreWordedForPeople() {
        assertEquals(
            "The site asked to confirm you're not a bot. Try again later or on another network.",
            MediaEngine.friendlyError("WARNING: x\nERROR: [youtube] abc123: Sign in to confirm you’re not a bot. Use --cookies"),
        )
        assertEquals("This site isn't supported.", MediaEngine.friendlyError("ERROR: Unsupported URL: https://example.com/"))
        assertEquals(
            "The video engine stopped with an internal error (AttributeError). Update it in Settings and try again.",
            MediaEngine.friendlyError(
                "Traceback (most recent call last):\n  File \"yt_dlp/dependencies/__init__.py\", line 47, in <module>\n" +
                    "AttributeError: module 'sqlite3' has no attribute 'sqlite_version'\n",
            ),
        )
        assertEquals(
            "Nothing was found at this link (HTTP 404).",
            MediaEngine.friendlyError("ERROR: [generic] Unable to download webpage: HTTP Error 404: Not Found"),
        )
        assertEquals("Some odd failure", MediaEngine.friendlyError("ERROR: [vimeo] 12345: Some odd failure"))
    }
}
