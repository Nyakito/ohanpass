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

    @Test fun websitesAlsoGetStandaloneCodes() {
        val ghCode = Item("c1", Kind.CODE, "GitHub", otp = Otp("AAAAAAAAAAAAAAAA", issuer = "GitHub"))
        val discord = Item("c2", Kind.CODE, "Discord", otp = Otp("BBBBBBBBBBBBBBBB", issuer = "Discord"))
        val vault = Contents(listOf(gh, gm, ghCode, discord))
        val chrome = { host: String -> Fill.Where("com.android.chrome", host, browser = true) }
        // github.com's 2FA page gets the standalone GitHub code, even though the gh login has none.
        assertEquals(listOf("c1"), Fill.codes(vault, chrome("github.com")).map { it.id })
        assertEquals(listOf("c1"), Fill.codes(vault, chrome("gist.github.com")).map { it.id })
        assertEquals(listOf("c2"), Fill.codes(vault, chrome("discord.com")).map { it.id })
        // A login that already carries the code (Gmail) isn't doubled by a standalone of the same secret.
        val gmCode = Item("c3", Kind.CODE, "Gmail", otp = Otp("JBSWY3DPEHPK3PXP", issuer = "Google"))
        assertEquals(listOf("gm"), Fill.codes(Contents(listOf(gm, gmCode)), chrome("mail.google.com")).map { it.id })
        // No code for an unrelated site.
        assertTrue(Fill.codes(vault, chrome("example.com")).isEmpty())
        // An app (not a browser) still gets only codes on its own logins.
        assertTrue(Fill.codes(vault, Fill.Where("com.github.android", null)).isEmpty())
        // A one-word issuer OhanPass can't place is never guessed onto <word>.com (that site may be someone else's).
        val nova = Item("c4", Kind.CODE, "Nova", otp = Otp("CCCCCCCCCCCCCCCC", issuer = "Nova"))
        assertTrue(Fill.codes(Contents(listOf(nova)), chrome("nova.com")).isEmpty())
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

    @Test fun suggestedPasswordsGoTheRightWay() {
        val web = Fill.Where("com.android.chrome", "github.com", browser = true)
        // A sign-up on a site with no login for that account: a new login.
        assertEquals(null, Fill.target(c, web, "new@mail.com", changing = false))
        val fresh = Fill.suggested(web, "new@mail.com", "S3cret!", null, 5)
        assertEquals("", fresh.id); assertEquals("Github", fresh.title); assertEquals(listOf("https://github.com"), fresh.urls)
        // The same username: that login's password changes.
        val mine = c.items.first { it.id == "gh" }
        assertEquals("gh", Fill.target(c, web, mine.username, changing = false)?.id)
        // A change-password form with no username shown: the only login here.
        assertEquals("gh", Fill.target(c, web, "", changing = true)?.id)
        assertEquals(null, Fill.target(c, web, "", changing = false), "a sign-up with no username is a new login")
        val changed = Fill.suggested(web, "", "N3w!", mine, 5)
        assertEquals("gh", changed.id); assertEquals("N3w!", changed.password); assertEquals(mine.username, changed.username)
        // Saved before the username was typed: the next save adds the username, not a second login.
        val early = Fill.suggested(web, "", "S3cret!", null, 5).copy(id = "new")
        val later = Fill.saving(Contents(c.items + early), web, "late@mail.com", "S3cret!", 6)!!
        assertEquals("new", later.id); assertEquals("late@mail.com", later.username)
    }

    @Test fun newLoginsAreNamedForTheirSite() {
        assertEquals("Github", Fill.title(Fill.Where("org.mozilla.firefox", "www.github.com", browser = true)))
        assertEquals("Bbc", Fill.title(Fill.Where("org.mozilla.firefox", "account.bbc.co.uk", browser = true)))
        // An address with no name keeps all of it, not its last number.
        assertEquals("192.168.1.1", Fill.title(Fill.Where("org.mozilla.firefox", "192.168.1.1", browser = true)))
    }
}
