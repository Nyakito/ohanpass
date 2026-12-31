package com.ohansoftwares.ohanpass.core

import kotlin.math.log2
import kotlinx.serialization.Serializable

/** What the generator makes, as you last set it. */
@Serializable
data class Recipe(
    val mode: Mode = Mode.RANDOM,
    val length: Int = 20,
    val upper: Boolean = true,
    val lower: Boolean = true,
    val digits: Boolean = true,
    val symbols: Boolean = true,
    /** Leaves out characters that look alike: I l 1 O 0 o. */
    val clear: Boolean = false,
    val words: Int = 5,
    val separator: String = "-",
    val capitals: Boolean = false,
    val number: Boolean = true,
) {
    @Serializable enum class Mode { RANDOM, WORDS }
}

object Generator {
    const val UPPER = "ABCDEFGHIJKLMNOPQRSTUVWXYZ"
    const val LOWER = "abcdefghijklmnopqrstuvwxyz"
    const val DIGITS = "0123456789"
    const val SYMBOLS = "!#$%&*+-=?@^_~"
    private const val LOOKALIKE = "Il1O0o"
    val LENGTHS = 8..64
    val WORD_COUNTS = 3..10

    fun make(r: Recipe): String = if (r.mode == Recipe.Mode.WORDS) words(r) else chars(r)

    private fun sets(r: Recipe): List<String> =
        listOfNotNull(UPPER.takeIf { r.upper }, LOWER.takeIf { r.lower }, DIGITS.takeIf { r.digits }, SYMBOLS.takeIf { r.symbols })
            .map { s -> if (r.clear) s.filter { it !in LOOKALIKE } else s }
            .ifEmpty { listOf(LOWER) }

    /** Random characters, with at least one from each set you turned on. */
    private fun chars(r: Recipe): String {
        val sets = sets(r)
        val all = sets.joinToString("")
        val n = r.length.coerceIn(LENGTHS)
        while (true) {
            val s = CharArray(n) { all[random.nextInt(all.length)] }
            // Redraw rather than force a character in, so every password that passes is equally likely.
            if (sets.all { set -> s.any { it in set } }) return String(s)
        }
    }

    private fun words(r: Recipe): String {
        val n = r.words.coerceIn(WORD_COUNTS)
        val w = MutableList(n) { Words.pick().let { if (r.capitals) it.replaceFirstChar(Char::uppercase) else it } }
        if (r.number) { val i = random.nextInt(n); w[i] = w[i] + random.nextInt(10) }
        return w.joinToString(r.separator)
    }

    /** How many bits of randomness a recipe gives, exactly. */
    fun bits(r: Recipe): Double = if (r.mode == Recipe.Mode.WORDS) {
        val n = r.words.coerceIn(WORD_COUNTS)
        n * log2(Words.list.size.toDouble()) + if (r.number) log2(10.0 * n) else 0.0
    } else r.length.coerceIn(LENGTHS) * log2(sets(r).sumOf { it.length }.toDouble())
}
