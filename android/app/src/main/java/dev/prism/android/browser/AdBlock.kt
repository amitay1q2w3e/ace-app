package dev.prism.android.browser

import android.content.Context
import android.net.Uri
import android.webkit.WebResourceResponse
import java.io.ByteArrayInputStream

/**
 * The browser's ad and pop-up blocker. Requests to known ad, pop-under and tracking servers are
 * answered with nothing, so the ads never load; a site can be allowed (ads on) from the browser's
 * menu. Kept on the phone; no list is downloaded.
 */
class AdBlock(context: Context) {
    private val sp = context.getSharedPreferences("ace_adblock", Context.MODE_PRIVATE)
    @Volatile private var allowed: Set<String> = sp.getStringSet(ALLOWED, emptySet()).orEmpty().toSet()

    /** True when [requestUrl] should not load on a page from [pageHost]. */
    fun blocks(requestUrl: String, pageHost: String?): Boolean {
        val host = Uri.parse(requestUrl).host?.lowercase() ?: return false
        if (pageHost != null && isAllowed(pageHost)) return false
        return isAdHost(host)
    }

    fun isAllowed(pageHost: String) = siteOf(pageHost) in allowed

    /** Turns ads on (true) or off for the site [pageHost] belongs to. */
    fun setAllowed(pageHost: String, allow: Boolean) {
        val site = siteOf(pageHost)
        allowed = if (allow) allowed + site else allowed - site
        sp.edit().putStringSet(ALLOWED, allowed).apply()
    }

    companion object {
        private const val ALLOWED = "allowed"

        /** An empty answer: what a blocked request gets. */
        fun empty() = WebResourceResponse("text/plain", "utf-8", 204, "Blocked", emptyMap(), ByteArrayInputStream(ByteArray(0)))

        /** "m.example.co.uk" → "example.co.uk", "www.site.com" → "site.com". */
        fun siteOf(host: String): String {
            val parts = host.lowercase().removePrefix("www.").removePrefix("m.").split('.')
            if (parts.size <= 2) return parts.joinToString(".")
            val twoPartTld = parts[parts.size - 2] in setOf("co", "com", "net", "org", "gov", "ac", "edu") && parts.last().length == 2
            return parts.takeLast(if (twoPartTld) 3 else 2).joinToString(".")
        }

        /** [host] or any domain above it is a known ad, pop-up or tracking server. */
        fun isAdHost(host: String): Boolean {
            var h = host.lowercase().trimEnd('.')
            while (true) {
                if (h in HOSTS) return true
                val dot = h.indexOf('.')
                if (dot < 0 || h.indexOf('.', dot + 1) < 0) return false
                h = h.substring(dot + 1)
            }
        }

        /** Ad networks, pop-under networks and trackers. A domain covers everything under it. */
        val HOSTS: Set<String> = """
            doubleclick.net googlesyndication.com googleadservices.com adservice.google.com pagead2.googlesyndication.com
            googletagservices.com google-analytics.com googletagmanager.com imasdk.googleapis.com
            adnxs.com adsrvr.org advertising.com amazon-adsystem.com criteo.com criteo.net taboola.com outbrain.com
            rubiconproject.com pubmatic.com openx.net casalemedia.com smartadserver.com yieldmo.com teads.tv
            moatads.com scorecardresearch.com quantserve.com quantcount.com adform.net media.net bidswitch.net
            33across.com sharethrough.com triplelift.com indexww.com contextweb.com lijit.com sovrn.com gumgum.com
            adcolony.com applovin.com unityads.unity3d.com chartboost.com inmobi.com mopub.com vungle.com
            popads.net popcash.net propellerads.com propellerclick.com exoclick.com exosrv.com juicyads.com
            adsterra.com adsterratools.com hilltopads.net hilltopads.com clickadu.com trafficjunky.net trafficjunky.com
            onclickads.net onclkds.com onclickmega.com ad-maven.com admaven.com richpush.co pushame.com
            mgid.com revcontent.com adcash.com adskeeper.com adskeeper.co.uk bidvertiser.com yllix.com
            popunder.net popmyads.com zeropark.com galaksion.com monetag.com a-ads.com coinzilla.com
            clickaine.com adspyglass.com plugrush.com trafficstars.com tsyndicate.com realsrv.com
            betterads.co pemsrv.com aclktrkr.com acint.net admixer.net adtelligent.com vidazoo.com
            adpushup.com ezoic.net ezojs.com mediavine.com carbonads.com buysellads.com servedby-buysellads.com
            zedo.com yieldlove.com connatix.com primis.tech springserve.com spotxchange.com spotx.tv
            hotjar.com mixpanel.com segment.io crazyegg.com mouseflow.com fullstory.com clarity.ms
            facebook.net/tr ads.twitter.com analytics.twitter.com ads-twitter.com ads.linkedin.com
            ads.tiktok.com analytics.tiktok.com ads.yahoo.com adtech.de yieldmanager.com
            adsco.re adblockrecovery.com pushwhy.com notix.io pushnami.com onesignal.com/sdks/web
            dolohen.com whos.amung.us histats.com statcounter.com
        """.trim().split(Regex("\\s+")).filter { '/' !in it }.toSet()
    }
}
