package com.ohansoftwares.ohanpass.core

/**
 * The EFF large wordlist: 7,776 short, plain English words (CC BY 3.0, Electronic Frontier Foundation).
 * Each word picked at random adds 12.9 bits.
 */
object Words {
    val list: List<String> by lazy {
        val stream = Words::class.java.getResourceAsStream("/eff_large_wordlist.txt") ?: error("Wordlist missing")
        stream.bufferedReader().useLines { lines -> lines.map(String::trim).filter(String::isNotEmpty).toList() }.also { check(it.size == 7776) }
    }
    val set: Set<String> by lazy { list.toHashSet() }

    fun pick(): String = list[random.nextInt(list.size)]
}

/**
 * The Emergency Kit: 12 random words (155 bits) that open the vault when the master password is lost.
 */
object Recovery {
    const val COUNT = 12

    fun make(): List<String> = List(COUNT) { Words.pick() }

    /** Text as typed, in any case and spacing, to the words; null when any word isn't on the list. */
    fun read(text: String): List<String>? {
        val words = text.lowercase().split(Regex("[^a-z-]+")).filter(String::isNotEmpty)
        return words.takeIf { it.size == COUNT && it.all(Words.set::contains) }
    }

    /** The words that aren't on the list, to point at a typo. */
    fun unknown(text: String): List<String> = text.lowercase().split(Regex("[^a-z-]+")).filter { it.isNotEmpty() && it !in Words.set }

    fun secret(words: List<String>): ByteArray = words.joinToString(" ").toByteArray()
}
