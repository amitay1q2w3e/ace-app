package dev.prism.android.playback

import android.content.Context
import android.media.AudioManager
import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer

/**
 * The phone's own sound effects on Ace's player: an equalizer preset and a bass boost. Phones
 * differ: when a phone has no equalizer, nothing is offered and nothing changes.
 */
class Sound(private val session: Int) {
    private var eq: Equalizer? = null
    private var bass: BassBoost? = null

    /** [preset] -1 = off (flat sound); [bassBoost] 0..1000. */
    fun apply(preset: Int, bassBoost: Int) {
        runCatching {
            if (preset < 0) {
                eq?.enabled = false
            } else {
                val e = eq ?: Equalizer(0, session).also { eq = it }
                if (preset < e.numberOfPresets) { e.usePreset(preset.toShort()); e.enabled = true } else e.enabled = false
            }
        }
        runCatching {
            if (bassBoost <= 0) {
                bass?.enabled = false
            } else {
                val b = bass ?: BassBoost(0, session).also { bass = it }
                if (b.strengthSupported) b.setStrength(bassBoost.coerceIn(0, 1000).toShort())
                b.enabled = true
            }
        }
    }

    fun release() {
        runCatching { eq?.release() }
        runCatching { bass?.release() }
        eq = null; bass = null
    }

    companion object {
        @Volatile private var names: List<String>? = null

        /** The equalizer presets this phone has (Normal, Rock, Pop...), empty when it has none. */
        fun presets(context: Context): List<String> = names ?: runCatching {
            val id = (context.getSystemService(Context.AUDIO_SERVICE) as AudioManager).generateAudioSessionId()
            val e = Equalizer(0, id)
            try { List(e.numberOfPresets.toInt()) { e.getPresetName(it.toShort()) } } finally { e.release() }
        }.getOrDefault(emptyList()).also { names = it }
    }
}
