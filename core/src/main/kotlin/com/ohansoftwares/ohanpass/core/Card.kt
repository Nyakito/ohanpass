package com.ohansoftwares.ohanpass.core

object Card {
    fun digits(number: String) = number.filter(Char::isDigit)

    /** The network, from the first digits. */
    fun brand(number: String): String? {
        val d = digits(number)
        if (d.length < 2) return if (d.startsWith("4")) "Visa" else null
        val two = d.take(2).toInt()
        val four = d.take(4).toIntOrNull() ?: 0
        return when {
            d.startsWith("4") -> "Visa"
            two in 51..55 || four in 2221..2720 -> "Mastercard"
            two == 34 || two == 37 -> "American Express"
            d.startsWith("6011") || two == 65 || four in 6440..6499 -> "Discover"
            four in 3528..3589 -> "JCB"
            two == 36 || two == 38 || four in 3000..3059 -> "Diners Club"
            two == 62 -> "UnionPay"
            else -> null
        }
    }

    /** The Luhn check every card number passes; a failure usually means a typo. */
    fun luhn(number: String): Boolean {
        val d = digits(number)
        if (d.length < 12) return false
        var sum = 0
        d.reversed().forEachIndexed { i, c ->
            var n = c - '0'
            if (i % 2 == 1) { n *= 2; if (n > 9) n -= 9 }
            sum += n
        }
        return sum % 10 == 0
    }

    /** Groups of four, or 4-6-5 for American Express. */
    fun grouped(number: String): String {
        val d = digits(number)
        val sizes = if (brand(d) == "American Express") listOf(4, 6, 5) else List(5) { 4 }
        val out = mutableListOf<String>()
        var i = 0
        for (s in sizes) { if (i >= d.length) break; out += d.substring(i, minOf(d.length, i + s)); i += s }
        if (i < d.length) out += d.substring(i)
        return out.joinToString(" ")
    }

    /** "•••• 4242" */
    fun masked(number: String): String = digits(number).takeLast(4).let { if (it.isEmpty()) "" else "•••• $it" }

    /** Accepts "0428", "04/28", "4/2028" and writes it as "04/28"; null when it isn't a month and year. */
    fun expiry(text: String): String? {
        val d = text.filter(Char::isDigit)
        val (m, y) = when {
            text.contains('/') -> text.substringBefore('/').filter(Char::isDigit) to text.substringAfter('/').filter(Char::isDigit)
            d.length == 4 -> d.take(2) to d.drop(2)
            d.length == 6 -> d.take(2) to d.drop(2)
            else -> return null
        }
        val month = m.toIntOrNull() ?: return null
        if (month !in 1..12) return null
        val year = when (y.length) { 2 -> y; 4 -> y.drop(2); else -> return null }
        return "%02d/%s".format(month, year)
    }
}
