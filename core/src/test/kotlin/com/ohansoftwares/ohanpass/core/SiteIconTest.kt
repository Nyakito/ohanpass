package com.ohansoftwares.ohanpass.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SiteIconTest {
    private fun login(id: String, vararg urls: String) = Item(id, Kind.LOGIN, id, urls = urls.toList(), created = 1, modified = 1)

    @Test fun sitesAreOnePerSiteAndPublicOnly() {
        val c = Contents(listOf(
            login("a", "https://accounts.google.com/signin"), login("b", "google.com"), login("c", "https://github.com"),
            login("d", "androidapp://com.example.bank"), login("e", "http://192.168.1.1"), login("f", "https://router.local"),
            login("g", "https://localhost:8080"), login("h", "https://www.bbc.co.uk/account"),
            login("i", "https://trashed.example").copy(trashed = 5),
        ))
        assertEquals(setOf("google.com", "github.com", "bbc.co.uk"), SiteIcon.sites(c))
    }

    @Test fun appsAndSitesOfALogin() {
        assertEquals("com.example.bank", SiteIcon.app(login("a", "androidapp://com.example.bank", "https://bank.example")))
        assertEquals("bank.example", SiteIcon.site(login("a", "androidapp://com.example.bank", "https://www.bank.example/login")))
        assertNull(SiteIcon.site(login("a", "androidapp://com.example.bank")))
        assertNull(SiteIcon.app(login("a", "https://bank.example")))
    }

    @Test fun picksTheBestIconOnAPage() {
        val html = """<html><head>
            <link rel="stylesheet" href="/site.css">
            <link rel="icon" href="/favicon-16.png" sizes="16x16">
            <LINK REL='shortcut icon' href='/favicon.ico'>
            <link rel="icon" type="image/svg+xml" href="/logo.svg">
            <link rel="icon" href="/favicon-192.png" sizes="192x192">
            <link rel=apple-touch-icon href=https://cdn.example.com/touch.png>
            <link rel="icon" href="http://insecure.example/i.png" sizes="192x192">
            <link rel="icon" href="data:image/png;base64,AAAA">
            </head></html>"""
        assertEquals(
            listOf("https://cdn.example.com/touch.png", "https://example.com/favicon-192.png", "https://example.com/favicon-16.png", "https://example.com/favicon.ico"),
            SiteIcon.links(html, "https://example.com/home"),
        )
        assertTrue(SiteIcon.links("<p>no icons</p>", "https://example.com/").isEmpty())
        assertEquals(listOf("https://example.com/a/b/i.png"), SiteIcon.links("""<link rel="icon" href="i.png">""", "https://example.com/a/b/page"))
    }

    @Test fun onlyPublicNames() {
        assertTrue(SiteIcon.public("github.com"))
        assertTrue(SiteIcon.public("xn--80ak6aa92e.com"))
        listOf("", "localhost", "printer.local", "nas.lan", "10.0.0.1", "intranet", "a b.com", "fe80::1").forEach { assertTrue(!SiteIcon.public(it), it) }
    }

    @Test fun keptSealedAndAskedAgainInTime() {
        val k = randomBytes(32)
        val icons = mapOf("github.com" to SiteIcon.Kept("iVBOR", 10), "none.example" to SiteIcon.Kept("", 10))
        val text = SiteIcon.seal(k, icons)
        assertTrue("github" !in text, "site names are sealed")
        assertEquals(icons, SiteIcon.open(k, text))
        val day = 86_400_000L
        assertTrue(!SiteIcon.due(icons["none.example"], 10 + 6 * day))
        assertTrue(SiteIcon.due(icons["none.example"], 10 + 8 * day))
        assertTrue(!SiteIcon.due(icons["github.com"], 10 + 20 * day))
        assertTrue(SiteIcon.due(null, 0))
    }

    private fun code(issuer: String, title: String = issuer) = Item(title, Kind.CODE, title, otp = Otp("JBSWY3DPEHPK3PXP", issuer = issuer), created = 1, modified = 1)

    @Test fun codesGetTheirIssuersSite() {
        assertEquals("github.com", SiteIcon.site(code("GitHub")))
        assertEquals("google.com", SiteIcon.site(code("Google Account")))
        assertEquals("google.com", SiteIcon.site(code("accounts.google.com")))
        assertEquals("microsoft.com", SiteIcon.site(code("Microsoft account")))
        assertEquals("proton.me", SiteIcon.site(code("Proton Mail")))
        assertEquals("steampowered.com", SiteIcon.site(code("Steam")))
        assertEquals("epicgames.com", SiteIcon.site(code("Epic Games")))
        assertEquals("steampowered.com", SiteIcon.site(code("My Steam")))
        assertEquals("github.com", SiteIcon.site(code("Work GitHub")))
        assertEquals("steampowered.com", SiteIcon.site(code("Anything").let { it.copy(otp = it.otp!!.copy(type = OtpType.STEAM)) }))
        // A one-word name OhanPass doesn't know is tried as a .com.
        assertEquals("tradera.com", SiteIcon.site(code("Tradera")))
        // A code with no issuer goes by its name.
        assertEquals("discord.com", SiteIcon.site(code("", title = "Discord")))
        // Names it can't tell, and addresses that aren't on the open internet, keep their letters.
        assertEquals(null, SiteIcon.site(code("Kenya Revenue Authority")))
        assertEquals(null, SiteIcon.site(code("192.168.1.1")))
        assertEquals(null, SiteIcon.site(code("Wise Owl Bank")))
        assertEquals(null, SiteIcon.site(code("Project X")))
        assertEquals(null, SiteIcon.site(code("Crypto Club Savings")))
        assertEquals(null, SiteIcon.site(code("")))
    }

    @Test fun codesCountAmongTheSites() {
        val c = Contents(listOf(login("a", "https://github.com"), code("GitHub"), code("Steam"), code("Kenya Revenue Authority")))
        assertEquals(setOf("github.com", "steampowered.com"), SiteIcon.sites(c))
    }
}
