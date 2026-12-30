package dev.prism.android.lang

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import dev.prism.android.BuildConfig
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** [en] in the chosen language, with {0}, {1}… replaced by [args]. The English text is the key. */
fun tr(en: String, vararg args: Any?): String = Lang.text(en, args)

/** [one] when [n] is 1, else [many]. */
fun trn(n: Number, one: String, many: String, vararg args: Any?): String = Lang.text(if (n.toLong() == 1L) one else many, args)

/** A language a person wrote themselves: English text to their words. What they left out stays English. */
@Serializable
data class CustomLanguage(val id: String, val name: String, val rtl: Boolean? = null, val words: Map<String, String> = emptyMap()) {
    /** Their choice, else by the letters they used most. */
    val isRtl: Boolean get() = rtl ?: guessRtl()
    private fun guessRtl(): Boolean {
        var r = 0; var l = 0
        for (w in words.values) for (c in w) when {
            Lang.isRtlLetter(c) -> r++
            c.isLetter() -> l++
        }
        return r > l
    }
}

/**
 * The language of Ace's own text: English, Hebrew (assets/lang/he.json), or one the person made.
 * Screens read it through [tr], so a change shows at once, without a restart. Nothing here may stop
 * Ace from opening: whatever can't be read falls back to English.
 */
object Lang {
    const val EN = "en"
    const val HE = "he"

    private class Dict(val id: String, val words: Map<String, String>, val rtl: Boolean)

    private val json = Json { ignoreUnknownKeys = true }
    private var app: Context? = null
    private var dict by mutableStateOf(Dict(EN, emptyMap(), false))
    var customs by mutableStateOf<List<CustomLanguage>>(emptyList())
        private set

    val id: String get() = dict.id
    val rtl: Boolean get() = dict.rtl

    /** Loads the saved choice. Safe to call again. */
    fun init(context: Context) {
        app = context.applicationContext
        runCatching {
            customs = json.decodeFromString<List<CustomLanguage>>(sp().getString(CUSTOMS, "[]")!!)
        }
        runCatching { dict = load(sp().getString(CHOSEN, if (BuildConfig.MOM) HE else EN)!!) }.onFailure { dict = Dict(EN, emptyMap(), false) }
    }

    fun choose(id: String) {
        val d = runCatching { load(id) }.getOrNull() ?: return
        dict = d
        sp().edit { putString(CHOSEN, d.id) }
    }

    /** True until a language was picked in this version: asked on a new install and after every update. */
    fun shouldAsk(context: Context) = !BuildConfig.MOM && context.getSharedPreferences(FILE, Context.MODE_PRIVATE).getInt(ASKED, 0) != BuildConfig.VERSION_CODE
    fun asked(context: Context) = context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit { putInt(ASKED, BuildConfig.VERSION_CODE) }

    /** Adds or replaces a language the person made; when it is the one in use, it shows at once. */
    fun save(c: CustomLanguage) {
        customs = if (customs.any { it.id == c.id }) customs.map { if (it.id == c.id) c else it } else customs + c
        store()
        if (id == c.id) dict = Dict(c.id, c.words, c.isRtl)
    }

    fun delete(id: String) {
        customs = customs.filterNot { it.id == id }
        store()
        if (this.id == id) choose(EN)
    }

    /** Every English text of Ace, in the order of the screens. */
    fun english(): List<String> = runCatching { hebrew().keys.toList() }.getOrDefault(emptyList())

    fun nameOf(id: String) = when (id) { EN -> "English"; HE -> "עברית"; else -> customs.firstOrNull { it.id == id }?.name ?: "English" }

    private fun load(id: String): Dict = when (id) {
        EN -> Dict(EN, emptyMap(), false)
        HE -> Dict(HE, hebrew(), true)
        else -> customs.firstOrNull { it.id == id }?.let { Dict(it.id, it.words, it.isRtl) } ?: Dict(EN, emptyMap(), false)
    }

    private fun hebrew(): Map<String, String> = app!!.assets.open("lang/he.json").use { json.decodeFromString(it.readBytes().decodeToString()) }
    private fun store() = sp().edit { putString(CUSTOMS, json.encodeToString(customs)) }
    private fun sp() = app!!.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    // ---- Text ----

    internal fun text(en: String, args: Array<out Any?>): String {
        val d = dict
        return finish(d, fill(d.words[en]?.takeIf { it.isNotBlank() } ?: en, args, d.rtl))
    }

    /** In place of {n} its value. A number the person typed that has no value stays as they wrote it. */
    private fun fill(s: String, args: Array<out Any?>, rtl: Boolean): String =
        if (args.isEmpty()) s else SLOT.replace(s) { m ->
            val i = m.groupValues[1].toInt()
            if (i !in args.indices) m.value else args[i].toString().let { a ->
                // A name in Latin letters keeps its own direction inside a right-to-left sentence.
                if (rtl && a.any { it.isLetter() && !isRtlLetter(it) }) "\u2068$a\u2069" else a
            }
        }

    /** A right-to-left sentence that begins with "Ace" must still run from the right. */
    private fun finish(d: Dict, s: String): String {
        if (!d.rtl) return s
        val first = s.firstOrNull { it.isLetter() } ?: return s
        return if (isRtlLetter(first)) s else "\u200F$s"
    }

    /**
     * Text the download engine wrote in English (errors, "Merging video and audio"): the same words in the
     * chosen language if Ace knows them, else as it is.
     */
    fun any(en: String?): String {
        if (en.isNullOrEmpty()) return en.orEmpty()
        val d = dict
        if (d.words.isEmpty()) return en
        d.words[en]?.takeIf { it.isNotBlank() }?.let { return finish(d, it) }
        if (en.length > 2_000) return en
        for ((key, regex) in patterns) {
            val m = regex.matchEntire(en) ?: continue
            val t = d.words[key]?.takeIf { it.isNotBlank() } ?: return en
            return finish(d, fill(t, m.groupValues.drop(1).map { any(it) }.toTypedArray(), d.rtl))
        }
        return if ('\n' in en) en.split('\n').joinToString("\n") { any(it) } else en
    }

    /** The engine's texts with values in them, as patterns; the values may come in any order in a translation. */
    private val patterns: List<Pair<String, Regex>> by lazy {
        EngineText.all.filter { "{0}" in it }.map { k ->
            k to Regex(k.split(SLOT).joinToString("(.+?)") { Regex.escape(it) })
        }
    }

    internal fun isRtlLetter(c: Char) = when (Character.getDirectionality(c)) {
        Character.DIRECTIONALITY_RIGHT_TO_LEFT, Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC -> true
        else -> false
    }

    private val SLOT = Regex("""\{(\d)\}""")
    private const val FILE = "ace_lang"
    private const val CHOSEN = "chosen"
    private const val CUSTOMS = "customs"
    private const val ASKED = "askedVersionCode"
}
