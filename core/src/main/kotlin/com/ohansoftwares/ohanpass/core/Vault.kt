package com.ohansoftwares.ohanpass.core

/**
 * The open vault's contents and every change to them, as plain values: each change
 * returns new contents, which the app then seals and saves.
 */
object Vault {
    const val TRASH_DAYS = 30
    private const val DAY = 86_400_000L
    const val MAX_GENERATED = 20

    fun add(c: Contents, item: Item, now: Long) =
        c.copy(items = c.items + item.copy(id = item.id.ifEmpty { Item.newId() }, created = now, modified = now))

    fun update(c: Contents, item: Item, now: Long) =
        c.copy(items = c.items.map { if (it.id == item.id) it.edited(item, now) else it })

    fun favourite(c: Contents, id: String, on: Boolean) = change(c, id) { it.copy(favourite = on) }
    fun used(c: Contents, id: String, now: Long) = change(c, id) { it.copy(used = now) }
    fun trash(c: Contents, id: String, now: Long) = change(c, id) { it.copy(trashed = now.coerceAtLeast(1)) }
    fun restore(c: Contents, id: String) = change(c, id) { it.copy(trashed = 0) }
    fun delete(c: Contents, id: String) = c.copy(items = c.items.filter { it.id != id })
    fun emptyTrash(c: Contents) = c.copy(items = c.items.filter { !it.inTrash })

    /** Things in the trash longer than 30 days are gone for good. */
    fun purge(c: Contents, now: Long) = c.copy(items = c.items.filter { !it.inTrash || now - it.trashed < TRASH_DAYS * DAY })

    fun daysLeft(item: Item, now: Long): Int = (TRASH_DAYS - ((now - item.trashed) / DAY).toInt()).coerceAtLeast(0)

    fun generated(c: Contents, password: String, now: Long) =
        c.copy(generated = (listOf(Generated(password, now)) + c.generated.filter { it.password != password }).take(MAX_GENERATED))

    fun clearGenerated(c: Contents) = c.copy(generated = emptyList())

    /**
     * A backup's contents, merged in: new items are added, and for an item in both,
     * the one changed last wins. Returns the merged contents and how many items came in.
     */
    fun merge(mine: Contents, theirs: Contents): Pair<Contents, Int> {
        val byId = mine.items.associateBy { it.id }.toMutableMap()
        var taken = 0
        for (t in theirs.items) {
            val m = byId[t.id]
            if (m == null || t.modified > m.modified) { byId[t.id] = t; taken++ }
        }
        val order = mine.items.map { it.id } + theirs.items.map { it.id }.filter { it !in mine.items.map(Item::id).toSet() }
        val gen = (mine.generated + theirs.generated).distinctBy { it.password }.sortedByDescending { it.at }.take(MAX_GENERATED)
        return Contents(order.distinct().mapNotNull(byId::get), gen) to taken
    }

    /** Items in the list, A to Z by title. */
    fun shelf(c: Contents) = c.items.filter { !it.inTrash }.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.title })

    fun recent(c: Contents, n: Int = 6) = c.items.filter { !it.inTrash && it.used > 0 }.sortedByDescending { it.used }.take(n)

    fun tags(c: Contents) = c.items.filter { !it.inTrash }.flatMap { it.tags }.distinct().sortedWith(String.CASE_INSENSITIVE_ORDER)

    private fun change(c: Contents, id: String, f: (Item) -> Item) = c.copy(items = c.items.map { if (it.id == id) f(it) else it })
}
