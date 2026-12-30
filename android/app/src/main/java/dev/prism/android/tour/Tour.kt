package dev.prism.android.tour

import android.content.Context
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import dev.prism.android.BuildConfig
import dev.prism.android.ui.components.Tab

/** A real button or row of the app the tour can light up: the tab it is on, and what to say about it. */
enum class Spot(val tab: Tab, val title: String, val text: String) {
    LINK(Tab.DOWNLOADS, "Start here", "Paste any link, or type what you want: a song, a video, a question. Ace works out what it is."),
    TAB_DOWNLOADS(Tab.DOWNLOADS, "Home", "What you are saving shows here. You can pause, resume or cancel it."),
    TAB_BROWSE(Tab.BROWSE, "Browse", "Open a site inside Ace. When a video plays, a Download button appears."),
    SITES(Tab.BROWSE, "Your sites", "Tap a site to open it. Tap Edit to add your own or remove one."),
    TAB_LIBRARY(Tab.LIBRARY, "My files", "Your finished files: play, share or delete them."),
    FILMS(Tab.MOVIES, "Movies", "Free classic films and cartoons. Search or pick a shelf, then watch or save."),
    TAB_MUSIC(Tab.MUSIC, "Music", "A full music player for the songs on your phone."),
    GET_MUSIC(Tab.MUSIC, "Get music", "Find songs, albums and artists, or paste a public Spotify playlist link. Tap a song to hear it, or the arrow to save it."),
    AUDIOBOOKS(Tab.MUSIC, "Audiobooks", "Free classics read aloud. Ace remembers where you stopped in every book."),
    TAB_SETTINGS(Tab.SETTINGS, "Settings", "Quality, folders, the look of Ace, and updates."),
    SPONSOR(Tab.SETTINGS, "Skip talking and sponsors", "Choose what Ace cuts out of the YouTube songs and videos you save."),
    SETTINGS_TOUR(Tab.SETTINGS, "See this again", "The tour and What's new are always here."),
    ;

    companion object {
        /** The full tour, in order. */
        val full = listOf(LINK, TAB_DOWNLOADS, TAB_BROWSE, SITES, FILMS, TAB_LIBRARY, TAB_MUSIC, GET_MUSIC, AUDIOBOOKS, TAB_SETTINGS, SPONSOR, SETTINGS_TOUR)
    }
}

/** What is shown over the app when it opens after an install or an update. */
sealed interface Welcome {
    /** Pick a language: first of all after an install or an update ([next] follows), or from Settings. */
    data class Language(val next: Welcome?) : Welcome
    /** "Is this your first time with Ace?" */
    data object Ask : Welcome
    /** What the last 3 versions added. */
    data object News : Welcome
    /** The guided tour. With [backToNews] it is one stop, opened from What's new. */
    data class Guide(val stops: List<Spot>, val backToNews: Boolean = false) : Welcome

    companion object {
        private const val ASKED = "asked"
        private const val DONE = "doneVersionCode"

        /** The question once, then What's new after every update. Null when this version's was already seen. */
        fun onStart(context: Context): Welcome? {
            if (BuildConfig.MOM) return null // Ace for Mom opens on Home, with the Spotify guide
            val sp = sp(context)
            val next = when {
                sp.getInt(DONE, 0) == BuildConfig.VERSION_CODE -> return null
                sp.getBoolean(ASKED, false) -> News
                else -> Ask
            }
            return if (dev.prism.android.lang.Lang.shouldAsk(context)) Language(next) else next
        }

        /** The question was answered. */
        fun answered(context: Context) = sp(context).edit { putBoolean(ASKED, true) }

        /** Closed: nothing opens by itself until the next update. */
        fun done(context: Context) = sp(context).edit { putBoolean(ASKED, true); putInt(DONE, BuildConfig.VERSION_CODE) }

        private fun sp(context: Context) = context.applicationContext.getSharedPreferences("ace_welcome", Context.MODE_PRIVATE)
    }
}

/** Where the tour's buttons are on the screen right now. */
object TourSpots {
    internal val bounds = mutableStateMapOf<Spot, Rect>()
    internal var current by mutableStateOf<Spot?>(null)
}

/** Marks a button or row as [spot], so the tour can find it, scroll to it and light it up. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Modifier.spot(spot: Spot): Modifier {
    val scroll = remember { BringIntoViewRequester() }
    val density = LocalDensity.current
    val size = remember { floatArrayOf(0f, 0f) }
    val active = TourSpots.current == spot
    LaunchedEffect(active) {
        // With room above and below, so it isn't left under the tab bar.
        if (active) with(density) { scroll.bringIntoView(Rect(0f, -120.dp.toPx(), size[0], size[1] + 180.dp.toPx())) }
    }
    DisposableEffect(spot) { onDispose { TourSpots.bounds.remove(spot) } }
    return this.bringIntoViewRequester(scroll).onGloballyPositioned {
        size[0] = it.size.width.toFloat(); size[1] = it.size.height.toFloat()
        val r = it.boundsInRoot()
        if (r.width > 1 && r.height > 1) TourSpots.bounds[spot] = r else TourSpots.bounds.remove(spot)
    }
}
