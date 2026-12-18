package dev.prism.android.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray

/** The last words searched, newest first, kept on the phone only. One list per place: the link bar and Get music. */
object RecentSearches {
    const val LINK = "link"
    const val MUSIC = "music"
    private const val MAX = 12
    private const val FILE = "ace_recent"
    private val lists = HashMap<String, MutableStateFlow<List<String>>>()

    fun flow(context: Context, key: String): StateFlow<List<String>> = state(context, key).asStateFlow()

    fun add(context: Context, key: String, query: String) {
        val q = query.trim().take(200)
        if (q.isEmpty()) return
        val s = state(context, key)
        save(context, key, s, push(s.value, q))
    }

    fun remove(context: Context, key: String, query: String) {
        val s = state(context, key)
        save(context, key, s, s.value - query)
    }

    fun clear(context: Context) {
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().clear().apply()
        synchronized(lists) { lists.values.forEach { it.value = emptyList() } }
    }

    /** [q] moved to the front (case ignored), the list cut to [MAX]. */
    internal fun push(list: List<String>, q: String): List<String> =
        (listOf(q) + list.filterNot { it.equals(q, ignoreCase = true) }).take(MAX)

    private fun state(context: Context, key: String) = synchronized(lists) {
        lists.getOrPut(key) {
            val raw = context.getSharedPreferences(FILE, Context.MODE_PRIVATE).getString(key, null)
            val list = runCatching { JSONArray(raw ?: "[]").let { a -> List(a.length()) { a.getString(it) } } }.getOrDefault(emptyList())
            MutableStateFlow(list.take(MAX))
        }
    }

    private fun save(context: Context, key: String, s: MutableStateFlow<List<String>>, list: List<String>) {
        s.value = list
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putString(key, JSONArray(list).toString()).apply()
    }
}
