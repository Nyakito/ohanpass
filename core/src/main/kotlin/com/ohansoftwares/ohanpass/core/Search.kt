package com.ohansoftwares.ohanpass.core

/**
 * Finds items by any word of their title, username, website, tags, card name,
 * network name, 2FA code's issuer and account, extra field names and notes. Every word typed must match somewhere.
 * Titles that start with the query come first.
 */
object Search {
    fun find(items: List<Item>, query: String): List<Item> {
        val words = query.lowercase().split(Regex("\\s+")).filter(String::isNotEmpty)
        if (words.isEmpty()) return items
        return items.mapNotNull { item ->
            val hay = haystack(item)
            if (words.all { w -> hay.any { it.contains(w) } }) item to rank(item, words) else null
        }.sortedWith(compareBy<Pair<Item, Int>> { it.second }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.first.title }).map { it.first }
    }

    private fun haystack(i: Item): List<String> = buildList {
        add(i.title); add(i.username); add(i.cardName); add(i.ssid); add(i.note)
        i.urls.forEach { add(it); add(host(it)) }
        addAll(i.tags)
        i.extras.forEach { add(it.name); if (!it.secret) add(it.value) }
        if (i.kind == Kind.CARD) Card.brand(i.cardNumber)?.let(::add)
        i.otp?.let { add(it.issuer); add(it.account) }
        i.address?.let { a -> listOf(a.name, a.company, a.street, a.city, a.region, a.postcode, a.country, a.email).forEach(::add) }
        add(i.kind.label)
    }.filter(String::isNotEmpty).map(String::lowercase)

    private fun rank(i: Item, words: List<String>): Int {
        val t = i.title.lowercase()
        val first = words.first()
        return when {
            t.startsWith(first) -> 0
            t.split(Regex("[\\s._-]+")).any { it.startsWith(first) } -> 1
            t.contains(first) -> 2
            i.urls.any { host(it).startsWith(first) } -> 3
            else -> 4
        }
    }
}
