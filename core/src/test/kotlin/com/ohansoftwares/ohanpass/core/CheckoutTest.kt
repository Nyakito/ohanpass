package com.ohansoftwares.ohanpass.core

import com.ohansoftwares.ohanpass.core.Checkout.Part
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CheckoutTest {
    private val card = Item("c", Kind.CARD, "Visa", cardName = "AMANI OTIENO", cardNumber = "4242 4242 4242 4242", cardExpiry = "08/29", cardCode = "123")
    private val home = Address(name = "Amani Wanjiru Otieno", street = "12 Kenyatta Avenue\nFlat 4", city = "Nairobi", region = "Nairobi County",
        postcode = "00100", country = "Kenya", phone = "+254 700 000000", email = "amani@example.com")

    private fun part(hints: List<String> = emptyList(), auto: String = "", words: String = "") = Checkout.guess(hints, auto, words)?.part

    @Test fun readsHintsAndAutocomplete() {
        assertEquals(Part.CARD_NUMBER, part(listOf("creditCardNumber")))
        assertEquals(Part.CARD_CODE, part(listOf("creditCardSecurityCode")))
        assertEquals(Part.POSTCODE, part(listOf("postalCode")))
        assertEquals(Part.CITY, part(auto = "shipping address-level2"))
        assertEquals(Part.CARD_EXPIRY, part(auto = "section-pay billing cc-exp"))
        assertEquals(Part.EMAIL, part(auto = "email"))
        assertEquals(Part.GIVEN, part(auto = "given-name"))
    }

    @Test fun readsWhatBrowsersPassOn() {
        // A page's autocomplete="shipping address-line1" arrives as two hints.
        assertEquals(Part.LINE1, part(listOf("shipping", "address-line1")))
        assertEquals(Part.PHONE, part(listOf("tel")))
        assertEquals(Part.CARD_EXPIRY, part(listOf("cc-exp")))
        // With nothing on the page, the browser's own guess.
        assertEquals(Part.CARD_NUMBER, Checkout.guess(emptyList(), "", "field7", "CREDIT_CARD_NUMBER")?.part)
        assertEquals(Part.PHONE, Checkout.guess(emptyList(), "", "", "PHONE_HOME_CITY_AND_NUMBER")?.part)
        assertTrue(Checkout.guess(emptyList(), "", "", "ADDRESS_HOME_ZIP")!!.sure)
        assertEquals(Part.CARD_YEAR, Checkout.guess(emptyList(), "", "", "CREDIT_CARD_EXP_2_DIGIT_YEAR")?.part)
        assertEquals("29", Checkout.text(Part.CARD_YEAR, card, null, Checkout.Shape.of(null, "", "CREDIT_CARD_EXP_2_DIGIT_YEAR")))
        assertEquals("08/2029", Checkout.text(Part.CARD_EXPIRY, card, null, Checkout.Shape.of(7, "", "CREDIT_CARD_EXP_DATE_4_DIGIT_YEAR")))
        assertEquals("08/29", Checkout.text(Part.CARD_EXPIRY, card, null, Checkout.Shape.of(null, "", "CREDIT_CARD_EXP_DATE_2_DIGIT_YEAR")))
        assertNull(Checkout.guess(emptyList(), "", "", "UNKNOWN_TYPE"))
    }

    @Test fun namesCountOnlyOnARealForm() {
        // A sign-in's "Security code" and a lone "Zip code" are guesses, so they don't make a form.
        val otp = Checkout.guess(emptyList(), "", "security code")!!
        assertEquals(Part.CARD_CODE, otp.part)
        assertTrue(!otp.sure)
        assertTrue(!Checkout.card(listOf(otp)))
        assertTrue(!Checkout.address(listOf(Checkout.guess(emptyList(), "", "zip code")!!)))
        // A card number next to it does.
        assertTrue(Checkout.card(listOf(otp, Checkout.guess(emptyList(), "", "cardnumber")!!)))
        assertTrue(Checkout.address(listOf(Checkout.guess(emptyList(), "", "zip")!!, Checkout.guess(emptyList(), "", "city")!!)))
        assertTrue(Checkout.address(listOf(Checkout.guess(listOf("postalCode"), "", "")!!)))
    }

    @Test fun emailAddressIsNotAStreet() {
        assertEquals(Part.EMAIL, part(words = "Email address"))
        assertNull(part(words = "Website address"))
        assertNull(part(words = "username"))
        assertNull(part(words = "password"))
        assertEquals(Part.LINE1, part(words = "Street address"))
        assertEquals(Part.LINE2, part(words = "Address line 2"))
        assertEquals(Part.FAMILY, part(words = "surname"))
        assertEquals(Part.CARD_MONTH, part(words = "exp-month"))
        assertEquals(Part.CARD_YEAR, part(words = "expiry year"))
    }

    @Test fun cardValuesFitTheirFields() {
        assertEquals("4242424242424242", Checkout.text(Part.CARD_NUMBER, card, null))
        assertEquals("08/29", Checkout.text(Part.CARD_EXPIRY, card, null))
        assertEquals("08/2029", Checkout.text(Part.CARD_EXPIRY, card, null, Checkout.Shape(placeholder = "MM / YYYY")))
        assertEquals("0829", Checkout.text(Part.CARD_EXPIRY, card, null, Checkout.Shape(maxLength = 4)))
        assertEquals("08", Checkout.text(Part.CARD_MONTH, card, null))
        assertEquals("29", Checkout.text(Part.CARD_YEAR, card, null, Checkout.Shape(maxLength = 2)))
        assertEquals("2029", Checkout.text(Part.CARD_YEAR, card, null))
        assertEquals("123", Checkout.text(Part.CARD_CODE, card, null))
        // A card form's name field gets the name on the card.
        assertEquals("AMANI OTIENO", Checkout.text(Part.NAME, card, null))
    }

    @Test fun addressValues() {
        assertEquals("Amani Wanjiru", Checkout.text(Part.GIVEN, null, home))
        assertEquals("Otieno", Checkout.text(Part.FAMILY, null, home))
        assertEquals("12 Kenyatta Avenue", Checkout.text(Part.LINE1, null, home))
        assertEquals("Flat 4", Checkout.text(Part.LINE2, null, home))
        assertEquals("12 Kenyatta Avenue\nFlat 4", Checkout.text(Part.STREET, null, home))
        assertNull(Checkout.text(Part.COMPANY, null, home), "empty stays alone")
        assertNull(Checkout.text(Part.CARD_NUMBER, null, home))
        assertEquals("12 Kenyatta Avenue, Nairobi", home.short)
    }

    @Test fun picksFromLists() {
        assertEquals(8, Checkout.option(Part.CARD_MONTH, card, null, listOf("Month") + (1..12).map { "$it" }))
        assertEquals(8, Checkout.option(Part.CARD_MONTH, card, null, listOf("--", "January", "February", "March", "April", "May", "June", "July", "August")))
        assertEquals(2, Checkout.option(Part.CARD_YEAR, card, null, listOf("2027", "2028", "2029")))
        assertEquals(1, Checkout.option(Part.CARD_YEAR, card, null, listOf("28", "29")))
        assertEquals(2, Checkout.option(Part.COUNTRY, null, home, listOf("Ghana", "Japan", "Kenya")))
        assertNull(Checkout.option(Part.COUNTRY, null, home, listOf("GH", "KE")))
    }

    @Test fun bitwardenIdentitiesBecomeAddresses() {
        val json = """{"folders":[],"items":[{"type":4,"name":"Home","notes":null,"favorite":false,"identity":{"firstName":"Amani","middleName":null,
            "lastName":"Otieno","address1":"12 Kenyatta Avenue","address2":"Flat 4","address3":null,"city":"Nairobi","state":"","postalCode":"00100",
            "country":"KE","company":null,"email":"amani@example.com","phone":"+254700000000","ssn":"12345678","username":"amani","passportNumber":null,"licenseNumber":null}}]}"""
        val i = Import.read(json.toByteArray()).items.single()
        assertEquals(Kind.ADDRESS, i.kind)
        assertEquals("Amani Otieno", i.address!!.name)
        assertEquals(listOf("12 Kenyatta Avenue", "Flat 4"), i.address!!.lines)
        assertEquals("00100", i.address!!.postcode)
        assertEquals(listOf(Extra("National ID", "12345678", true), Extra("Username", "amani", false)), i.extras)
    }

    @Test fun addressesAreVersionTwo() {
        val k = randomBytes(32)
        val fast = Kdf(memoryKiB = 8192, iterations = 1)
        val c = Contents(listOf(Item("a", Kind.ADDRESS, "Home", address = home)))
        val f = VaultFile.create(k, "pw".toByteArray(), "r".toByteArray(), fast, c)
        assertEquals(2, f.version)
        assertEquals(c, VaultFile.decode(f.encode()).read(k))
        // A version 1 file, as 0.4 wrote it, opens, and is written back as version 2.
        val old = VaultFile.decode(f.copy(version = 1).encode())
        assertEquals(2, old.with(k, c).version)
        // A reader that knows only version 2 refuses version 3, rather than misreading it.
        assertFailsWith<NewerVault> { VaultFile.decode(f.copy(version = 3).encode()) }
    }
}
