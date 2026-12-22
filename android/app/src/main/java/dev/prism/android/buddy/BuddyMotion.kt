package dev.prism.android.buddy

import dev.prism.android.data.DownloadTask
import dev.prism.android.data.Status
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

/** What Ace, the monkey from the logo, is doing. A Rive file could take the same two inputs: this and the progress. */
enum class BuddyPhase { IDLE, SEARCHING, DOWNLOADING, PLAYING, PAUSED, DONE, OOPS }

/** The one place that turns the app's state into a [BuddyPhase]. [moment] is a short DONE or OOPS, or null. */
fun buddyPhase(moment: BuddyPhase?, searching: Boolean, downloading: Boolean, playing: Boolean, song: Boolean, inMusic: Boolean): BuddyPhase = when {
    moment != null -> moment
    searching -> BuddyPhase.SEARCHING
    playing && inMusic -> BuddyPhase.PLAYING
    downloading -> BuddyPhase.DOWNLOADING
    playing -> BuddyPhase.PLAYING
    song && inMusic -> BuddyPhase.PAUSED
    else -> BuddyPhase.IDLE
}

/** Something just finished or failed since [before]; null when nothing did. A finished file wins over a failed one. */
fun buddyMoment(before: Map<String, Status>, now: List<DownloadTask>): BuddyPhase? {
    val turned = now.filter { t -> before[t.id].let { it != null && it != t.status } }
    return when {
        turned.any { it.status == Status.COMPLETED } -> BuddyPhase.DONE
        turned.any { it.status == Status.FAILED } -> BuddyPhase.OOPS
        else -> null
    }
}

/** How far the running downloads are together, 0 to 1. */
fun buddyProgress(tasks: List<DownloadTask>): Float =
    tasks.filter { it.status.isActive }.takeIf { it.isNotEmpty() }?.map { it.progress.coerceIn(0f, 1f) }?.average()?.toFloat() ?: 0f

/**
 * Ace's body as numbers, each on its own spring. A new [phase] only moves the springs' targets, so any
 * state flows into any other from wherever the body is: nothing ever starts over. Not tied to Android.
 */
class BuddyMotion {
    private enum class C { LX, LY, RX, RY, TILT, SMILE, OPEN, HAPPY, WORRY, PHONES, BOX, LENS, SPARK, NOTES, BOUNCE, SWAY, TEMPO, LOOK, FILL, SQUASH }

    private val at = FloatArray(C.entries.size)
    private val speed = FloatArray(C.entries.size)
    private val to = FloatArray(C.entries.size)

    var phase = BuddyPhase.IDLE
        set(v) { if (field != v) { field = v; quiet = 0f; aim() } }
    var progress = 0f
        set(v) { field = v.coerceIn(0f, 1f); to[C.FILL.ordinal] = field }

    /** Seconds since the start, and the place in the rhythm (which only ever moves on). */
    var time = 0f; private set
    private var beat = 0f
    private var quiet = 0f
    private var jump = 0f

    /** Resting with closed eyes: nothing to draw until something happens. */
    val asleep get() = phase.calm && quiet > SLEEP_AFTER + 3f && jump <= 0f

    /** Only breathing and blinking: that looks the same at 30 pictures a second and costs half. */
    val slow get() = phase.calm && quiet > 1.5f && jump <= 0f

    private val BuddyPhase.calm get() = this == BuddyPhase.IDLE || this == BuddyPhase.PAUSED

    init { aim(); settle() }

    // ---- What is drawn (a 100 × 100 space) ----
    val leftX get() = this[C.LX] + dance * 3f
    val leftY get() = this[C.LY] - this[C.NOTES] * sin(beat) * 5f
    val rightX get() = this[C.RX] + dance * 3f
    val rightY get() = this[C.RY] + this[C.NOTES] * sin(beat) * 5f
    val tilt get() = this[C.TILT] + dance * 7f
    val smile get() = this[C.SMILE]
    val happy get() = this[C.HAPPY].coerceIn(0f, 1f)
    val worry get() = this[C.WORRY].coerceIn(0f, 1f)
    val phones get() = this[C.PHONES].coerceIn(0f, 1.15f)
    val box get() = this[C.BOX].coerceIn(0f, 1.15f)
    val lens get() = this[C.LENS].coerceIn(0f, 1.15f)
    val spark get() = this[C.SPARK].coerceIn(0f, 1f)
    val notes get() = this[C.NOTES].coerceIn(0f, 1f)
    val fill get() = this[C.FILL].coerceIn(0f, 1f)
    val tail get() = sin(time * 1.7f) * 4f + dance * 6f
    val rhythm get() = beat

    /** 1 is standing, less is pressed down, more is stretched. */
    val stretch get() = 1f + this[C.SQUASH] + sin(time * 2.2f) * 0.012f

    /** How far above the ground, in the drawing's units. */
    val lift get() = this[C.BOUNCE].coerceAtLeast(0f) * abs(sin(beat)) + if (jump > 0f) sin((1f - jump) * PI.toFloat()) * 13f else 0f

    /** Where the head turns, -1 to 1 each way. */
    val yaw: Float get() = this[C.LOOK] * sin(time * 2.6f) * 0.75f + (1f - this[C.LOOK]) * sin(time * 0.55f) * 0.28f + dance * 0.22f
    val pitch: Float get() = this[C.BOX] * 0.42f + this[C.LOOK] * sin(time * 1.3f) * 0.2f - this[C.SPARK] * 0.25f

    /** 1 open, 0 closed; blinks by itself. */
    val eyes: Float get() {
        val since = time % BLINK_EVERY
        val blink = if (since < 0.16f) abs(since - 0.08f) / 0.08f else 1f
        return this[C.OPEN].coerceIn(0f, 1f) * blink
    }

    private val dance get() = this[C.SWAY] * sin(beat)
    private operator fun get(c: C) = at[c.ordinal]

    /** A small jump, for a tap. */
    fun hop() { if (jump <= 0f) { jump = 1f; speed[C.SQUASH.ordinal] -= 1.4f }; quiet = 0f; aim() }

    /** Moves everything on by [dt] seconds. */
    fun step(dt: Float) {
        val d = dt.coerceIn(0f, 0.1f)
        time += d
        quiet += d
        beat += d * this[C.TEMPO].coerceAtLeast(0f)
        if (jump > 0f) { jump = (jump - d / 0.42f).coerceAtLeast(0f); if (jump == 0f) speed[C.SQUASH.ordinal] -= 1.6f }
        if (phase.calm && quiet > SLEEP_AFTER) to[C.OPEN.ordinal] = 0f
        var left = d
        while (left > 0f) {
            val h = minOf(left, 1f / 120f)
            for (i in at.indices) {
                speed[i] += (STIFF * (to[i] - at[i]) - DAMP * speed[i]) * h
                at[i] += speed[i] * h
            }
            left -= h
        }
    }

    /** Straight to where the springs are going, for people who turned motion off. */
    fun settle() { to.copyInto(at); speed.fill(0f); jump = 0f; time = 1f; beat = 0f }

    private fun aim() {
        val p = phase
        fun set(c: C, v: Float) { to[c.ordinal] = v }
        fun hands(lx: Float, ly: Float, rx: Float, ry: Float) { set(C.LX, lx); set(C.LY, ly); set(C.RX, rx); set(C.RY, ry) }
        fun on(c: C, vararg phases: BuddyPhase, v: Float = 1f) = set(c, if (p in phases) v else 0f)
        when (p) {
            BuddyPhase.IDLE, BuddyPhase.PAUSED -> hands(33f, 82f, 67f, 82f)
            BuddyPhase.SEARCHING -> hands(34f, 83f, 77f, 62f)
            BuddyPhase.DOWNLOADING -> hands(36f, 83f, 64f, 83f)
            BuddyPhase.PLAYING -> hands(25f, 66f, 75f, 66f)
            BuddyPhase.DONE -> hands(20f, 42f, 80f, 42f)
            BuddyPhase.OOPS -> hands(29f, 53f, 71f, 53f)
        }
        set(C.TILT, when (p) { BuddyPhase.SEARCHING -> 5f; BuddyPhase.OOPS -> -7f; else -> 0f })
        set(C.SMILE, when (p) { BuddyPhase.DONE -> 1.35f; BuddyPhase.PLAYING -> 1.15f; BuddyPhase.OOPS -> -0.6f; BuddyPhase.SEARCHING -> 0.45f; else -> 0.9f })
        set(C.OPEN, if (p == BuddyPhase.PAUSED) 0.72f else 1f)
        on(C.HAPPY, BuddyPhase.PLAYING, BuddyPhase.DONE)
        on(C.WORRY, BuddyPhase.OOPS)
        on(C.PHONES, BuddyPhase.PLAYING, BuddyPhase.PAUSED)
        on(C.BOX, BuddyPhase.DOWNLOADING)
        on(C.LENS, BuddyPhase.SEARCHING)
        on(C.LOOK, BuddyPhase.SEARCHING)
        on(C.SPARK, BuddyPhase.DONE)
        on(C.NOTES, BuddyPhase.PLAYING)
        on(C.SWAY, BuddyPhase.PLAYING)
        set(C.BOUNCE, when (p) { BuddyPhase.DONE -> 9f; BuddyPhase.PLAYING -> 3f; else -> 0f })
        set(C.TEMPO, when (p) { BuddyPhase.DONE -> 8f; BuddyPhase.PLAYING -> 5.2f; BuddyPhase.DOWNLOADING -> 3f; else -> 0f })
    }

    companion object {
        /** Calm for this many seconds: Ace nods off, and the drawing stops until something happens. */
        const val SLEEP_AFTER = 20f
        private const val BLINK_EVERY = 3.7f
        private const val STIFF = 150f
        private const val DAMP = 17f
    }
}
