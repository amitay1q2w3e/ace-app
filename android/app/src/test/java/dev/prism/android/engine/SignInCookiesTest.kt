package dev.prism.android.engine

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** A sign-in's cookies must never go out with a download. */
class SignInCookiesTest {
    @Test fun tellsASignInFromAVisit() {
        assertTrue(PageExtractor.isSignedIn("mid=1; sessionid=abc"))
        assertTrue(PageExtractor.isSignedIn("c_user=42; xs=1"))
        assertTrue(PageExtractor.isSignedIn("auth_token=t"))
        assertFalse(PageExtractor.isSignedIn("csrftoken=1; mid=2; ig_did=3"))
        assertFalse(PageExtractor.isSignedIn(null))
    }
}
