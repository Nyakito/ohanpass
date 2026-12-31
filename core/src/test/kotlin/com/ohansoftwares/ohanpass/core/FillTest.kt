package com.ohansoftwares.ohanpass.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FillTest {
    private val gh = Item("gh", Kind.LOGIN, "GitHub", username = "me", password = "pw", urls = listOf("https://github.com/login"))
    private val gm = Item("gm", Kind.LOGIN, "Gmail", username = "me@x.com", password = "pw2", urls = listOf("mail.google.com", "androidapp://com.google.android.gm"),
        otp = Otp("JBSWY3DPEHPK3PXP"))
    private val c = Contents(listOf(gh, gm))

    @Test fun browsersMatchBySite() {
        assertEquals(listOf("gh"), Fill.logins(c, Fill.Where("com.android.chrome", "github.com", browser = true)).map { it.id })
        assertEquals(listOf("gh"), Fill.logins(c, Fill.Where("com.android.chrome", "gist.github.com", browser = true)).map { it.id })
        assertEquals(listOf("gm"), Fill.logins(c, Fill.Where("org.mozilla.firefox", "accounts.google.com", browser = true)).map { it.id })
        assertTrue(Fill.logins(c, Fill.Where("com.android.chrome", "github.com.evil.example", browser = true)).isEmpty())
        assertTrue(Fill.logins(c, Fill.Where("com.android.chrome", "githu8.com", browser = true)).isEmpty())
    }

    @Test fun appsMatchOnlyWhatNamesThem() {
        // An app claiming github.com as its web domain isn't a browser: no match.
        assertTrue(Fill.logins(c, Fill.Where("com.evil.app", "github.com")).isEmpty())
        assertTrue(Fill.logins(c, Fill.Where("com.android.chrome", "github.com")).isEmpty(), "a browser's name alone isn't trusted")
        assertTrue(Fill.logins(c, Fill.Where("com.github.android", null)).isEmpty(), "no look-alike matching")
        assertEquals(listOf("gm"), Fill.logins(c, Fill.Where("com.google.android.gm", null)).map { it.id })
        assertEquals(listOf("gm"), Fill.codes(c, Fill.Where("com.google.android.gm", null)).map { it.id })
    }

    @Test fun rememberingAndSaving() {
        val w = Fill.Where("com.github.android", null)
        val r = Fill.remember(gh, w)
        assertEquals(listOf("https://github.com/login", "androidapp://com.github.android"), r.urls)
        assertEquals(r, Fill.remember(r, w), "only once")
        val web = Fill.Where("com.android.chrome", "www.github.com", browser = true)
        assertEquals(gh, Fill.remember(gh, web))

        assertNull(Fill.saving(c, web, "me", "pw", 5), "already saved")
        assertEquals("new", Fill.saving(c, web, "me", "new", 5)!!.password)
        assertEquals("gh", Fill.saving(c, web, "me", "new", 5)!!.id)
        val fresh = Fill.saving(c, Fill.Where("com.android.chrome", "www.example.co.uk", browser = true), "a", "b", 5)!!
        assertEquals("", fresh.id); assertEquals("Example", fresh.title); assertEquals(listOf("https://example.co.uk"), fresh.urls)
        assertEquals("Spotify", Fill.saving(c, Fill.Where("com.spotify.music", null), "a", "b", 5)!!.title)
    }
}
