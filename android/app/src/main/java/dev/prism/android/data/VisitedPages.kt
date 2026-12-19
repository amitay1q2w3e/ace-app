package dev.prism.android.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

/** Pages opened in the browser, newest first, kept on the phone only. */
object VisitedPages {
    data class Page(val url: String, val title: String)

    private const val MAX = 60
    private const val FILE = "ace_visited"
    private const val KEY = "pages"
    @Volatile private var state: MutableStateFlow<List<Page>>? = null

    fun flow(context: Context): StateFlow<List<Page>> = state(context).asStateFlow()

    /** Records [url] (http/https only); a page opened again moves to the front with its newest title. */
    fun add(context: Context, url: String, title: String?) {
        if (!url.startsWith("http://") && !url.startsWith("https://")) return
        val s = state(context)
        save(context, s, push(s.value, Page(url.take(2000), title?.trim().orEmpty().take(200))))
    }

    fun remove(context: Context, url: String) {
        val s = state(context)
        save(context, s, s.value.filterNot { it.url == url })
    }

    fun clear(context: Context) {
        val s = state(context)
        save(context, s, emptyList())
    }

    /** [page] at the front; the same address (ignoring a trailing slash and #part) only once. */
    internal fun push(list: List<Page>, page: Page): List<Page> {
        val key = norm(page.url)
        val old = list.firstOrNull { norm(it.url) == key }
        val merged = if (page.title.isBlank() && old != null) page.copy(title = old.title) else page
        return (listOf(merged) + list.filterNot { norm(it.url) == key }).take(MAX)
    }

    internal fun norm(url: String) = url.substringBefore('#').trimEnd('/').lowercase()

    private fun state(context: Context): MutableStateFlow<List<Page>> = state ?: synchronized(this) {
        state ?: MutableStateFlow(load(context)).also { state = it }
    }

    private fun load(context: Context): List<Page> = runCatching {
        val a = JSONArray(context.getSharedPreferences(FILE, Context.MODE_PRIVATE).getString(KEY, null) ?: "[]")
        List(a.length()) { a.getJSONObject(it).let { o -> Page(o.getString("u"), o.optString("t")) } }
    }.getOrDefault(emptyList())

    private fun save(context: Context, s: MutableStateFlow<List<Page>>, list: List<Page>) {
        s.value = list
        val a = JSONArray().apply { list.forEach { put(JSONObject().put("u", it.url).put("t", it.title)) } }
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putString(KEY, a.toString()).apply()
    }
}
