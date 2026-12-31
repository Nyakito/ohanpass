package com.ohansoftwares.ohanpass.core

import java.time.LocalDate
import java.time.ZoneOffset

/**
 * Card and address fields on a checkout or delivery form: what each field wants, and what to
 * put in it. Fields say what they are through Android's autofill hints or the web's
 * `autocomplete` attribute; when they don't, their names are read, but only on a form that
 * clearly is one (see [card] and [address]), so a sign-in's "security code" stays a 2FA code.
 */
object Checkout {
    enum class Part(val card: Boolean = false, val place: Boolean = false) {
        CARD_NUMBER(card = true), CARD_NAME(card = true), CARD_EXPIRY(card = true), CARD_MONTH(card = true), CARD_YEAR(card = true), CARD_CODE(card = true),
        NAME, GIVEN, FAMILY, COMPANY, EMAIL, PHONE,
        STREET(place = true), LINE1(place = true), LINE2(place = true), CITY(place = true), REGION(place = true), POSTCODE(place = true), COUNTRY(place = true),
    }

    /** What a field wants, and whether it said so ([sure]) or its name only suggests it. */
    data class Guess(val part: Part, val sure: Boolean)

    // Android's hints (View.AUTOFILL_HINT_* and androidx HintConstants), lowercased with only letters and digits.
    private val HINTS = mapOf(
        "creditcardnumber" to Part.CARD_NUMBER, "creditcardsecuritycode" to Part.CARD_CODE,
        "creditcardexpirationdate" to Part.CARD_EXPIRY, "creditcardexpirationmonth" to Part.CARD_MONTH, "creditcardexpirationyear" to Part.CARD_YEAR,
        "personname" to Part.NAME, "personnamefull" to Part.NAME, "persongivenname" to Part.GIVEN, "personfamilyname" to Part.FAMILY,
        "postaladdress" to Part.STREET, "streetaddress" to Part.STREET, "postaladdressstreetaddress" to Part.STREET,
        "extendedaddress" to Part.LINE2, "postaladdressextendedaddress" to Part.LINE2, "aptnumber" to Part.LINE2, "postaladdressaptnumber" to Part.LINE2,
        "addresslocality" to Part.CITY, "postaladdresslocality" to Part.CITY, "addressregion" to Part.REGION, "postaladdressregion" to Part.REGION,
        "postalcode" to Part.POSTCODE, "addresscountry" to Part.COUNTRY, "postaladdresscountry" to Part.COUNTRY,
    )

    // The web's autocomplete tokens (after "section-…", "shipping" or "billing").
    private val TOKENS = mapOf(
        "cc-number" to Part.CARD_NUMBER, "cc-name" to Part.CARD_NAME, "cc-exp" to Part.CARD_EXPIRY, "cc-exp-month" to Part.CARD_MONTH,
        "cc-exp-year" to Part.CARD_YEAR, "cc-csc" to Part.CARD_CODE,
        "name" to Part.NAME, "given-name" to Part.GIVEN, "family-name" to Part.FAMILY, "organization" to Part.COMPANY,
        "street-address" to Part.STREET, "address-line1" to Part.LINE1, "address-line2" to Part.LINE2, "address-level2" to Part.CITY,
        "address-level1" to Part.REGION, "postal-code" to Part.POSTCODE, "country" to Part.COUNTRY, "country-name" to Part.COUNTRY,
        "tel" to Part.PHONE, "tel-national" to Part.PHONE, "email" to Part.EMAIL,
    )

    // What Chrome-based browsers work out for themselves (the "ua-autofill-hints" they pass on), even where the page says nothing.
    private val BROWSER = mapOf(
        "CREDIT_CARD_NUMBER" to Part.CARD_NUMBER, "CREDIT_CARD_NAME_FULL" to Part.CARD_NAME, "CREDIT_CARD_VERIFICATION_CODE" to Part.CARD_CODE,
        "CREDIT_CARD_EXP_MONTH" to Part.CARD_MONTH, "CREDIT_CARD_EXP_2_DIGIT_YEAR" to Part.CARD_YEAR, "CREDIT_CARD_EXP_4_DIGIT_YEAR" to Part.CARD_YEAR,
        "CREDIT_CARD_EXP_DATE_2_DIGIT_YEAR" to Part.CARD_EXPIRY, "CREDIT_CARD_EXP_DATE_4_DIGIT_YEAR" to Part.CARD_EXPIRY,
        "NAME_FULL" to Part.NAME, "NAME_FIRST" to Part.GIVEN, "NAME_LAST" to Part.FAMILY, "COMPANY_NAME" to Part.COMPANY, "EMAIL_ADDRESS" to Part.EMAIL,
        "ADDRESS_HOME_STREET_ADDRESS" to Part.STREET, "ADDRESS_HOME_LINE1" to Part.LINE1, "ADDRESS_HOME_LINE2" to Part.LINE2, "ADDRESS_HOME_LINE3" to Part.LINE2,
        "ADDRESS_HOME_CITY" to Part.CITY, "ADDRESS_HOME_STATE" to Part.REGION, "ADDRESS_HOME_ZIP" to Part.POSTCODE, "ADDRESS_HOME_COUNTRY" to Part.COUNTRY,
    )

    // Names, ids, placeholders and labels. Order matters: the first that matches wins.
    private val WORDS = listOf(
        Regex("card.?num|cc.?num|cardnumber|credit.?card|kartennummer|num[eé]ro.?de.?(la.?)?(tarjeta|carte)", RegexOption.IGNORE_CASE) to Part.CARD_NUMBER,
        Regex("cvv|cvc|csc|\\bcid\\b|security.?code|card.?code|card.?verif|sicherheitscode", RegexOption.IGNORE_CASE) to Part.CARD_CODE,
        Regex("exp.*(month|mm\\b)|(month|mm\\b).*exp|card.?month", RegexOption.IGNORE_CASE) to Part.CARD_MONTH,
        Regex("exp.*(year|yy)|(year|yy).*exp|card.?year", RegexOption.IGNORE_CASE) to Part.CARD_YEAR,
        Regex("expir|exp.?date|mm.?/.?yy|valid.?thru", RegexOption.IGNORE_CASE) to Part.CARD_EXPIRY,
        Regex("name.?on.?card|card.?holder|holder.?name|cc.?name", RegexOption.IGNORE_CASE) to Part.CARD_NAME,
        Regex("zip|post.?code|postal|plz\\b|code.?postal", RegexOption.IGNORE_CASE) to Part.POSTCODE,
        Regex("address.?(line)?.?2|addr.?2|apartment|\\bapt\\b|suite|flat\\b|building", RegexOption.IGNORE_CASE) to Part.LINE2,
        Regex("address.?(line)?.?1|addr.?1|street|address", RegexOption.IGNORE_CASE) to Part.LINE1,
        Regex("city|town|locality|suburb|stadt|ville|ciudad", RegexOption.IGNORE_CASE) to Part.CITY,
        Regex("\\bstate\\b|province|county|region", RegexOption.IGNORE_CASE) to Part.REGION,
        Regex("country|pa[ií]s|pays", RegexOption.IGNORE_CASE) to Part.COUNTRY,
        Regex("first.?name|given.?name|fname|forename|vorname|pr[eé]nom", RegexOption.IGNORE_CASE) to Part.GIVEN,
        Regex("last.?name|family.?name|surname|lname|nachname", RegexOption.IGNORE_CASE) to Part.FAMILY,
        Regex("company|organi[sz]ation|business", RegexOption.IGNORE_CASE) to Part.COMPANY,
        Regex("full.?name|^name$|your.?name|recipient", RegexOption.IGNORE_CASE) to Part.NAME,
    )

    /**
     * What a field wants. [hints] are Android's autofill hints, [autocomplete] the web attribute,
     * [words] the field's name, id, placeholder and label. Email and phone count only when the
     * field says so: they're just as often a sign-in's username.
     */
    fun guess(hints: List<String>, autocomplete: String, words: String, browser: String = ""): Guess? {
        hints.map { h -> h.lowercase().filter(Char::isLetterOrDigit) }.firstNotNullOfOrNull { HINTS[it] }?.let { return Guess(it, true) }
        // Browsers pass a page's autocomplete on as hints, a word each: "shipping", "address-line1".
        (hints.map(String::lowercase) + autocomplete.lowercase().split(' ')).filter(String::isNotEmpty).firstNotNullOfOrNull { TOKENS[it] }?.let { return Guess(it, true) }
        val b = browser.trim().uppercase()
        BROWSER[b]?.let { return Guess(it, true) }
        if (b.startsWith("PHONE_HOME")) return Guess(Part.PHONE, true)
        if (words.isBlank()) return null
        if (Regex("e.?mail", RegexOption.IGNORE_CASE).containsMatchIn(words)) return Guess(Part.EMAIL, false)
        if (Regex("phone|\\btel\\b|mobile", RegexOption.IGNORE_CASE).containsMatchIn(words)) return Guess(Part.PHONE, false)
        // A web address isn't where you live.
        if (Regex("web|url|ip.?addr", RegexOption.IGNORE_CASE).containsMatchIn(words)) return null
        return WORDS.firstOrNull { it.first.containsMatchIn(words) }?.let { Guess(it.second, false) }
    }

    /** A card form: a card number field, said or named. Without one, the other card names mean nothing. */
    fun card(parts: List<Guess>) = parts.any { it.part == Part.CARD_NUMBER }

    /** An address form: one field that says it's part of an address, or two whose names do. */
    fun address(parts: List<Guess>) = parts.filter { it.part.place }.let { p -> p.any { it.sure } || p.map { it.part }.distinct().size >= 2 }

    /** How a text field takes a date or year: its maximum length and placeholder, when it has them. */
    data class Shape(val maxLength: Int? = null, val placeholder: String = "") {
        companion object {
            /** A browser that says "2-digit year" or "4-digit year" knows better than a guess from the length. */
            fun of(maxLength: Int?, placeholder: String, browser: String = ""): Shape = when {
                "4_DIGIT_YEAR" in browser.uppercase() -> Shape(maxLength, "$placeholder yyyy")
                "2_DIGIT_YEAR" in browser.uppercase() -> Shape(if ("EXP_DATE" in browser.uppercase()) 5 else 2, placeholder.replace(Regex("y{3,4}", RegexOption.IGNORE_CASE), "yy"))
                else -> Shape(maxLength, placeholder)
            }
        }
    }

    /** What goes in a text field for [part], from a card or an address. Null leaves it alone. */
    fun text(part: Part, card: Item?, address: Address?, shape: Shape = Shape()): String? {
        if (part.card) {
            val c = card ?: return null
            val exp = Card.expiry(c.cardExpiry)
            val month = exp?.take(2); val year = exp?.takeLast(2)
            val long = (shape.maxLength ?: 0) >= 4 && part == Part.CARD_YEAR || "yyyy" in shape.placeholder.lowercase()
            return when (part) {
                Part.CARD_NUMBER -> Card.digits(c.cardNumber)
                Part.CARD_NAME -> c.cardName
                Part.CARD_CODE -> c.cardCode
                Part.CARD_MONTH -> month
                Part.CARD_YEAR -> year?.let { if (long || shape.maxLength == null) "20$it" else it }
                Part.CARD_EXPIRY -> if (month == null) null else when {
                    "yyyy" in shape.placeholder.lowercase() || (shape.maxLength ?: 5) >= 7 -> "$month/20$year"
                    shape.maxLength == 4 -> "$month$year"
                    else -> "$month/$year"
                }
                else -> null
            }?.takeIf(String::isNotEmpty)
        }
        val a = address ?: card?.let { Address(name = it.cardName) } ?: return null
        val lines = a.lines
        return when (part) {
            Part.NAME -> a.name
            Part.GIVEN -> a.given
            Part.FAMILY -> a.family
            Part.COMPANY -> a.company
            Part.EMAIL -> a.email
            Part.PHONE -> a.phone
            Part.STREET -> lines.joinToString("\n")
            Part.LINE1 -> lines.firstOrNull()
            Part.LINE2 -> lines.drop(1).joinToString(", ")
            Part.CITY -> a.city
            Part.REGION -> a.region
            Part.POSTCODE -> a.postcode
            Part.COUNTRY -> a.country
            else -> null
        }?.trim()?.takeIf(String::isNotEmpty)
    }

    private val MONTHS = listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec")

    /**
     * Which of a list's [options] to pick (a month, year or country menu), or null when none fits.
     * The options are what the list shows, or its values.
     */
    fun option(part: Part, card: Item?, address: Address?, options: List<String>): Int? {
        val o = options.map { it.trim().lowercase() }
        fun first(test: (String) -> Boolean) = o.indexOfFirst(test).takeIf { it >= 0 }
        return when (part) {
            Part.CARD_MONTH -> {
                val m = card?.let { Card.expiry(it.cardExpiry) }?.take(2)?.toInt() ?: return null
                first { it.filter(Char::isDigit).toIntOrNull() == m && it.filter(Char::isDigit).length <= 2 } ?: first { it.startsWith(MONTHS[m - 1]) }
            }
            Part.CARD_YEAR -> {
                val y = card?.let { Card.expiry(it.cardExpiry) }?.takeLast(2) ?: return null
                first { it == "20$y" } ?: first { it == y }
            }
            Part.COUNTRY, Part.REGION -> {
                val want = (if (part == Part.COUNTRY) address?.country else address?.region)?.trim()?.lowercase()?.takeIf(String::isNotEmpty) ?: return null
                first { it == want } ?: first { want.length > 3 && it.startsWith(want) }
            }
            else -> null
        }
    }

    /** A date field for the expiry: the first day of the month it runs out, at noon UTC. */
    fun date(card: Item?): Long? {
        val e = card?.let { Card.expiry(it.cardExpiry) } ?: return null
        return LocalDate.of(2000 + e.takeLast(2).toInt(), e.take(2).toInt(), 1).atTime(12, 0).toInstant(ZoneOffset.UTC).toEpochMilli()
    }
}
