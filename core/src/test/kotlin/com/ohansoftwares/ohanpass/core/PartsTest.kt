package com.ohansoftwares.ohanpass.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PartsTest {
    @Test fun search() {
        val items = listOf(
            Item(id = "1", kind = Kind.LOGIN, title = "GitHub", username = "amani@mail.com", urls = listOf("https://github.com/login")),
            Item(id = "2", kind = Kind.LOGIN, title = "My Git server", tags = listOf("work")),
            Item(id = "3", kind = Kind.CARD, title = "Equity", cardNumber = "4111 1111 1111 1111"),
            Item(id = "4", kind = Kind.WIFI, title = "Home", ssid = "Otieno-5G"),
            Item(id = "5", kind = Kind.NOTE, title = "Locker", extras = listOf(Extra("PIN", "4471", secret = true))),
        )
        assertEquals(listOf("GitHub", "My Git server"), Search.find(items, "git").map { it.title })
        assertEquals(listOf("GitHub"), Search.find(items, "amani git").map { it.title })
        assertEquals(listOf("Equity"), Search.find(items, "visa").map { it.title })
        assertEquals(listOf("Home"), Search.find(items, "otieno").map { it.title })
        assertEquals(listOf("My Git server"), Search.find(items, "WORK").map { it.title })
        assertEquals(listOf("Locker"), Search.find(items, "pin").map { it.title })
        assertTrue(Search.find(items, "4471").isEmpty(), "secret extras are not searched")
        assertEquals(5, Search.find(items, "  ").size)
    }

    @Test fun hostsAndMonograms() {
        assertEquals("github.com", host("https://www.GitHub.com/login?x=1"))
        assertEquals("mail.google.com", host("mail.google.com"))
        assertEquals("example.com", host("ftp://user@example.com:21/x"))
        assertEquals("https://github.com", openable("github.com"))
        assertEquals("G", monogram("GitHub"))
        assertEquals("BK", monogram("Bank of Kenya"))
        assertEquals("MP", monogram("m-pesa"))
        assertEquals("?", monogram("  "))
    }

    @Test fun cards() {
        assertEquals("Visa", Card.brand("4111 1111 1111 1111"))
        assertEquals("Mastercard", Card.brand("5500 0000 0000 0004"))
        assertEquals("Mastercard", Card.brand("2221000000000009"))
        assertEquals("American Express", Card.brand("3782 822463 10005"))
        assertTrue(Card.luhn("4111 1111 1111 1111"))
        assertFalse(Card.luhn("4111 1111 1111 1112"))
        assertEquals("4111 1111 1111 1111", Card.grouped("4111111111111111"))
        assertEquals("3782 822463 10005", Card.grouped("378282246310005"))
        assertEquals("•••• 1111", Card.masked("4111111111111111"))
        assertEquals("04/28", Card.expiry("0428"))
        assertEquals("04/28", Card.expiry("4/2028"))
        assertNull(Card.expiry("13/28"))
    }

    @Test fun wifiQr() {
        assertEquals("WIFI:T:WPA;S:Home;P:secret;;", Wifi.qr("Home", "secret", Wifi.Security.WPA, false))
        assertEquals("""WIFI:T:WPA;S:My\;Net;P:a\:b\\c;H:true;;""", Wifi.qr("My;Net", """a:b\c""", Wifi.Security.WPA, true))
        assertEquals("WIFI:T:nopass;S:Cafe;;", Wifi.qr("Cafe", "ignored", Wifi.Security.OPEN, false))
    }

    @Test fun recoveryWords() {
        val w = Recovery.make()
        assertEquals(12, w.size)
        assertEquals(w, Recovery.read(w.joinToString("  ").uppercase()))
        assertEquals(w, Recovery.read(w.joinToString("\n")))
        assertNull(Recovery.read(w.drop(1).joinToString(" ")))
        assertNull(Recovery.read((w.drop(1) + "notaword").joinToString(" ")))
        assertEquals(listOf("notaword"), Recovery.unknown("abacus notaword"))
    }

    @Test fun generator() {
        val r = Recipe(length = 24)
        repeat(200) {
            val p = Generator.make(r)
            assertEquals(24, p.length)
            assertTrue(p.any(Char::isUpperCase) && p.any(Char::isLowerCase) && p.any(Char::isDigit) && p.any { it in Generator.SYMBOLS })
        }
        val clear = Recipe(clear = true, length = 64)
        repeat(100) { assertTrue(Generator.make(clear).none { it in "Il1O0o" }) }
        val digitsOnly = Recipe(upper = false, lower = false, symbols = false, length = 8)
        assertTrue(Generator.make(digitsOnly).all(Char::isDigit))
        val none = Recipe(upper = false, lower = false, digits = false, symbols = false)
        assertTrue(Generator.make(none).all(Char::isLowerCase), "falls back to letters")
        val words = Recipe(mode = Recipe.Mode.WORDS, words = 5, separator = ".", capitals = true, number = true)
        val pp = Generator.make(words).split(".")
        assertEquals(5, pp.size)
        assertTrue(pp.all { it.first().isUpperCase() })
        assertEquals(1, pp.count { it.last().isDigit() })
        assertEquals(24 * kotlin.math.log2(76.0), Generator.bits(r), 1e-9)
        assertTrue(Generator.bits(Recipe(mode = Recipe.Mode.WORDS, words = 5)) > 64)
    }

    @Test fun strength() {
        fun s(p: String) = Strength.check(p)
        assertEquals(0, s("password").score)
        assertEquals(0, s("P@ssw0rd").score)
        assertEquals(0, s("qwerty123").score)
        assertEquals(0, s("aaaaaaaaaa").score)
        assertEquals(0, s("abcdefgh").score)
        assertTrue(s("Kenya2024").score <= 1)
        assertTrue(s("correct-horse").score <= 2)
        assertEquals(2, s("Orbit candle 7").score, "two words and a digit is fair, not strong")
        assertTrue(s("Juniper-Static-Harbor-61").score >= 3)
        assertTrue(s("orbit-candle-mosaic-7-ladder").score >= 3)
        // Random letters aren't a cheap "unknown word": every generated password is very strong.
        repeat(500) { val p = Generator.make(Recipe(length = 20)); assertEquals(4, s(p).score, p) }
        // But a name and a year still read as one.
        assertTrue(s("Jonathan1990").score <= 2)
        assertTrue(s("Nairobi2026!").score <= 2)
        assertEquals("instantly", s("123456").time)
        assertEquals("One of the most used passwords", s("letmein").hint)
        assertNull(s(Generator.make(Recipe())).hint)
        assertEquals("centuries", Strength.time(128.0))
    }
}
