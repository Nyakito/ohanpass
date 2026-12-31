package com.ohansoftwares.ohanpass.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ShareTest {
    private val now = 1_800_000_000_000L
    private val otp = Otp.parse("otpauth://totp/GitHub:me@example.com?secret=JBSWY3DPEHPK3PXPJBSWY3DPEHPK3PXP&issuer=GitHub")!!
    private val login = Item(
        "abc", Kind.LOGIN, "GitHub", username = "me@example.com", password = "correct horse battery staple 42!",
        urls = listOf("https://github.com/login"), note = "Work account", tags = listOf("work"), favourite = true,
        created = 5, modified = 6, used = 7, history = listOf(OldPassword("old-one", 3)), otp = otp,
        passkeys = listOf(Passkey(id = "k", rpId = "github.com", userId = "u", key = "PRIVATE")),
    )

    @Test fun aShareOpensWithItsWordsAndOnlyCarriesTheItem() {
        val m = Share.make(login, 7, withCode = true, now = now)
        assertEquals(Share.WORDS, m.words.size)
        assertTrue(Share.isShare(m.text))
        m.words.forEach { assertFalse(it in m.text) }
        val got = Share.open(m.text, m.words, now + 1000)
        assertEquals("GitHub", got.title); assertEquals(login.username, got.username); assertEquals(login.password, got.password)
        assertEquals(login.urls, got.urls); assertEquals(login.note, got.note); assertEquals(otp.secret, got.otp?.secret)
        assertNotEquals("abc", got.id); assertTrue(got.id.isNotEmpty())
        assertTrue(got.history.isEmpty()); assertTrue(got.passkeys.isEmpty()); assertTrue(got.tags.isEmpty()); assertFalse(got.favourite)
        assertEquals(now + 1000, got.created)
    }

    @Test fun theCodeStaysBehindUnlessAskedFor() {
        val m = Share.make(login, 1, withCode = false, now = now)
        assertNull(Share.open(m.text, m.words, now).otp)
    }

    @Test fun wrongWordsOrAChangedShareDontOpen() {
        val m = Share.make(login, 1, withCode = false, now = now)
        val other = m.words.reversed().takeIf { it != m.words } ?: List(Share.WORDS) { "abacus" }
        assertFailsWith<WrongKey> { Share.open(m.text, other, now) }
        val i = m.text.length - 5
        val changed = m.text.substring(0, i) + (if (m.text[i] == 'A') 'B' else 'A') + m.text.substring(i + 1)
        assertFailsWith<WrongKey> { Share.open(changed, m.words, now) }
        assertFailsWith<CantImport> { Share.open(Share.PREFIX + "!!", m.words, now) }
        assertFailsWith<CantImport> { Share.open(Share.PREFIX + "AAAA", m.words, now) }
    }

    @Test fun aShareStopsOpeningWhenItExpires() {
        val m = Share.make(login, 1, withCode = false, now = now)
        Share.open(m.text, m.words, now + Share.DAY)
        val e = assertFailsWith<Share.Expired> { Share.open(m.text, m.words, now + Share.DAY + 1) }
        assertEquals(now + Share.DAY, e.at)
    }

    @Test fun wordsAreReadAsTyped() {
        val w = listOf("abacus", "zoom", "panda", "tiger", "relic").filter(Words.set::contains)
        if (w.size == Share.WORDS) assertEquals(w, Share.read("  Abacus, ZOOM panda\ntiger  relic "))
        assertNull(Share.read("abacus zoom"))
        assertNull(Share.read("abacus zoom panda tiger qqqqq"))
    }

    @Test fun aLoginWithACodeFitsInAQrCode() {
        val m = Share.make(login.copy(note = "Work account, ask Sam for the recovery email if needed."), 7, withCode = true, now = now)
        assertTrue(m.fitsQr, "${m.text.length} characters")
        val wifi = Item("w", Kind.WIFI, "Home", ssid = "Home 5G", password = "a long wifi password here")
        assertTrue(Share.make(wifi, 1, false, now).fitsQr)
        val big = login.copy(note = randomBytes(2000).b64())
        assertFalse(Share.make(big, 1, false, now).fitsQr)
    }

    @Test fun importReadsAShareWithItsWords() {
        val m = Share.make(login, 7, withCode = false, now = System.currentTimeMillis())
        val e = assertFailsWith<NeedsPassword> { Import.read(m.text.toByteArray()) }
        assertEquals(Share.SOURCE, e.source)
        assertFailsWith<WrongKey> { Import.read(m.text.toByteArray(), "not five words") }
        val h = Import.read(("\n" + m.text + "\n").toByteArray(), m.words.joinToString(" ").uppercase())
        assertEquals(Share.SOURCE, h.source); assertEquals(listOf("GitHub"), h.items.map { it.title })
        val old = Share.make(login, 1, withCode = false, now = System.currentTimeMillis() - 2 * Share.DAY)
        val x = assertFailsWith<CantImport> { Import.read(old.text.toByteArray(), old.words.joinToString(" ")) }
        assertTrue(x.message!!.startsWith("This share expired"))
    }

    @Test fun broughtTwiceIsAddedOnce() {
        val m = Share.make(login, 7, withCode = true, now = now)
        val a = Share.open(m.text, m.words, now); val b = Share.open(m.text, m.words, now)
        val once = Vault.bring(Contents(), listOf(a), now).contents
        val r = Vault.bring(once, listOf(b), now)
        assertEquals(1, r.contents.items.size)
    }
}
