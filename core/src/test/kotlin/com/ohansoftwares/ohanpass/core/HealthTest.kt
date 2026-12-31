package com.ohansoftwares.ohanpass.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class HealthTest {
    private val day = 86_400_000L
    private val now = 1000 * day
    private fun login(id: String, pw: String, url: String = "", created: Long = now, otp: Otp? = null, history: List<OldPassword> = emptyList()) =
        Item(id, Kind.LOGIN, id, password = pw, urls = listOfNotNull(url.ifEmpty { null }), created = created, modified = now, otp = otp, history = history)

    @Test fun findsWhatToFix() {
        val strong = "Ridge-Velvet-4-Orchid-Tundra"
        val c = Contents(listOf(
            login("weak", "1234"),
            login("a", "Same-Pass-Word-Here-77"), login("b", "Same-Pass-Word-Here-77"),
            login("old", strong + "1", created = now - 400 * day),
            login("renewed", strong + "2", created = now - 900 * day, history = listOf(OldPassword("x", now - 30 * day))),
            login("gh", strong + "3", url = "https://github.com/login"),
            login("ghCoded", strong + "4", url = "github.com", otp = Otp("JBSWY3DPEHPK3PXP")),
            login("mail", strong + "5", url = "mail.google.com"),
            login("local", strong + "6", url = "itax.kra.go.ke"),
        ))
        val r = Health.check(c, now)
        assertEquals(listOf("weak"), r.weak.map { it.id })
        assertEquals(listOf(listOf("a", "b")), r.reused.map { g -> g.map { it.id } })
        assertEquals(listOf("old"), r.old.map { it.id }, "a password changed last month isn't old, however old the login")
        assertEquals(setOf("gh", "mail"), r.noCode.map { it.id }.toSet())
        assertEquals(9, r.checked)
        assertEquals((9 - 6) * 100 / 9, r.score)
    }

    @Test fun sitesWithoutSubdomains() {
        assertEquals("google.com", Health.site("mail.google.com"))
        assertEquals("bbc.co.uk", Health.site("www.bbc.co.uk"))
        assertEquals("kra.go.ke", Health.site("itax.kra.go.ke"))
        assertEquals("github.com", Health.site("github.com"))
        assertTrue(Health.check(Contents(), now).score == 100)
    }
}
