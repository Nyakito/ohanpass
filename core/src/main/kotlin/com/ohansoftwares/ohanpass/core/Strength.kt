package com.ohansoftwares.ohanpass.core

import kotlin.math.log2
import kotlin.math.pow

/**
 * How hard a password is to guess, worked out on the phone.
 *
 * It looks for the parts attackers try first (common passwords, dictionary words, any run of letters,
 * sequences like "abcd", repeats, keyboard runs like "qwerty", and years), then finds
 * the cheapest way to build the password from those parts and random characters.
 * The result is in bits: each bit doubles the guesses needed.
 */
object Strength {
    data class Result(val bits: Double, val score: Int, val label: String, val time: String, val hint: String?)

    val LABELS = listOf("Very weak", "Weak", "Fair", "Strong", "Very strong")

    /** Ranked from the most common (SecLists' 10k most common passwords, MIT). */
    private val common: Map<String, Int> by lazy {
        val s = Strength::class.java.getResourceAsStream("/common.txt") ?: error("Common list missing")
        val m = HashMap<String, Int>()
        s.bufferedReader().useLines { lines -> lines.map(String::trim).filter(String::isNotEmpty).forEachIndexed { i, w -> m.putIfAbsent(w.lowercase(), i + 1) } }
        m
    }

    private val rows = listOf("qwertyuiop", "asdfghjkl", "zxcvbnm", "1234567890", "qazwsxedc", "!@#$%^&*()")
    private val leet = mapOf('@' to 'a', '4' to 'a', '3' to 'e', '1' to 'i', '!' to 'i', '0' to 'o', '$' to 's', '5' to 's', '7' to 't', '+' to 't')

    fun check(password: String): Result {
        if (password.isEmpty()) return Result(0.0, 0, LABELS[0], "instantly", null)
        val bits = bits(password)
        val score = when { bits < 28 -> 0; bits < 40 -> 1; bits < 56 -> 2; bits < 72 -> 3; else -> 4 }
        return Result(bits, score, LABELS[score], time(bits), hint(password, bits))
    }

    fun bits(password: String): Double {
        val lower = password.lowercase()
        common[lower]?.let { return log2(it + 1.0) + caseBits(password) }
        val n = password.length
        val brute = log2(pool(password).toDouble())
        val best = DoubleArray(n + 1) { Double.MAX_VALUE }.also { it[0] = 0.0 }
        val parts = parts(password)
        for (end in 1..n) {
            best[end] = best[end - 1] + brute
            for ((start, cost) in parts[end]) best[end] = minOf(best[end], best[start] + cost)
        }
        return best[n]
    }

    /** For each end position, the known parts that end there: (start, bits). */
    private fun parts(p: String): Array<MutableList<Pair<Int, Double>>> {
        val n = p.length
        val out = Array(n + 1) { mutableListOf<Pair<Int, Double>>() }
        val lower = p.lowercase()
        val plain = String(CharArray(n) { leet[lower[it]] ?: lower[it] })
        for (i in 0 until n) for (j in i + 3..minOf(n, i + 24)) {
            val raw = p.substring(i, j)
            val sub = lower.substring(i, j)
            val unleet = plain.substring(i, j)
            val subs = (i until j).count { plain[it] != lower[it] }
            val variation = caseBits(raw) + subs
            common[sub]?.let { out[j] += i to log2(it + 1.0) + variation }
            if (subs > 0) common[unleet]?.let { out[j] += i to log2(it + 1.0) + variation }
            if (j - i >= 4 && (sub in Words.set || unleet in Words.set)) out[j] += i to log2(Words.list.size.toDouble()) + variation
            // A run of letters may be a word from a bigger dictionary than ours, which attackers have.
            if (j - i <= 12 && wordLike(raw)) out[j] += i to log2(50_000.0) + caseBits(raw)
            if (j - i >= 4 && rows.any { it.contains(sub) || it.reversed().contains(sub) }) out[j] += i to log2(100.0 * (j - i))
            if (sub.all { it == sub[0] }) out[j] += i to log2(pool(raw).toDouble()) + log2((j - i).toDouble())
            if (sequence(sub)) out[j] += i to log2(52.0) + log2((j - i).toDouble())
            if (j - i == 4 && sub.all(Char::isDigit) && sub.toInt() in 1900..2039) out[j] += i to log2(140.0)
        }
        return out
    }

    /**
     * Letters that could be a word not in the lists (a name, a place): written one way (lower,
     * Capitalised or UPPER), with vowels, and no long run of consonants. Random letters rarely are,
     * so they aren't priced as one cheap word.
     */
    private fun wordLike(raw: String): Boolean {
        if (!raw.all(Char::isLetter)) return false
        val tail = raw.drop(1)
        if (!(raw.all(Char::isLowerCase) || raw.all(Char::isUpperCase) || raw[0].isUpperCase() && tail.all(Char::isLowerCase))) return false
        val l = raw.lowercase()
        val vowels = l.count { it in "aeiouy" }
        if (vowels == 0 || vowels * 4 < l.length) return false
        var run = 0
        for (c in l) { run = if (c in "aeiouy") 0 else run + 1; if (run > 3) return false }
        return true
    }

    private fun sequence(s: String): Boolean {
        val d = s[1] - s[0]
        return (d == 1 || d == -1) && (1 until s.length).all { s[it] - s[it - 1] == d }
    }

    private fun caseBits(s: String): Double {
        val ups = s.count(Char::isUpperCase)
        return when {
            ups == 0 -> 0.0
            ups == s.count(Char::isLetter) -> 1.0
            ups == 1 && s.first().isUpperCase() -> 1.0
            else -> ups.toDouble()
        }
    }

    private fun pool(s: String): Int {
        var p = 0
        if (s.any(Char::isLowerCase)) p += 26
        if (s.any(Char::isUpperCase)) p += 26
        if (s.any(Char::isDigit)) p += 10
        if (s.any { it.code < 128 && !it.isLetterOrDigit() }) p += 33
        if (s.any { it.code >= 128 }) p += 100
        return p.coerceAtLeast(10)
    }

    /** How long a computer trying ten billion guesses a second would need, on average. */
    fun time(bits: Double): String {
        val seconds = 2.0.pow(bits - 1) / 1e10
        val units = listOf(60.0 to "second", 60.0 to "minute", 24.0 to "hour", 365.0 to "day", 100.0 to "year")
        if (seconds < 1) return "instantly"
        var v = seconds
        for ((size, name) in units) {
            if (v < size) return "${v.toLong()} ${name}${if (v.toLong() == 1L) "" else "s"}"
            v /= size
        }
        return "centuries"
    }

    private fun hint(p: String, bits: Double): String? = when {
        bits >= 56 -> null
        common.containsKey(p.lowercase()) -> "One of the most used passwords"
        p.length < 12 -> "Make it longer: length helps most"
        else -> "Add words or characters that don't follow a pattern"
    }
}
