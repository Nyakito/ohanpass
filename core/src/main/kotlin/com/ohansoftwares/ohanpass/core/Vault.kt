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
    /** Marks one of a login's passkeys used, without counting as an edit. */
    fun usedKey(c: Contents, id: String, key: String, now: Long) =
        change(c, id) { i -> i.copy(used = now, passkeys = i.passkeys.map { if (it.id == key) it.copy(used = now) else it }) }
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

    // ---------- Codes ----------

    /** Items with a 2FA code, logins and codes alike, A to Z. */
    fun codes(c: Contents) = shelf(c).filter { it.otp != null }

    /** HOTP: on to the next code. */
    fun nextCounter(c: Contents, id: String, now: Long) = change(c, id) { i -> i.otp?.let { i.copy(otp = it.copy(counter = it.counter + 1), modified = now) } ?: i }

    fun attach(c: Contents, loginId: String, otp: Otp, now: Long) = change(c, loginId) { it.copy(otp = otp, modified = now) }

    /** Whether the vault already holds this code, on a login or on its own. */
    fun has(c: Contents, otp: Otp) = c.items.any { !it.inTrash && it.otp?.sameAs(otp) == true }

    /**
     * Logins a new code probably belongs to: the site's name matches the code's issuer, and the
     * username matches its account when both are known. Logins that have a code already aren't offered.
     */
    fun matches(c: Contents, otp: Otp): List<Item> = matches(shelf(c).filter { it.kind == Kind.LOGIN && it.otp == null }, otp)

    private fun matches(logins: List<Item>, otp: Otp): List<Item> {
        val want = names(otp.issuer).ifEmpty { if (otp.account.contains('@')) emptySet() else names(otp.account) }
        if (want.isEmpty()) return emptyList()
        val acct = otp.account.trim().lowercase()
        return logins.filter { l ->
            val user = l.username.trim().lowercase()
            (names(l.title) + l.urls.flatMap { names(host(it)) }).any { it in want } && (acct.isEmpty() || user.isEmpty() || user == acct || user.substringBefore('@') == acct.substringBefore('@'))
        }
    }

    /** The words a site goes by: "mail.google.com" → google; "GitHub" → github. */
    private fun names(s: String): Set<String> {
        val t = s.trim().lowercase()
        val parts = if (t.contains('.') && !t.contains(' ')) t.split('.').dropLast(1) else listOf(t)
        return (parts.map { p -> p.filter(Char::isLetterOrDigit) } + t.filter(Char::isLetterOrDigit))
            .filter { it.length >= 3 && it !in GENERIC }.toSet()
    }

    private val GENERIC = setOf("www", "mail", "login", "accounts", "account", "app", "auth", "secure", "signin", "sso", "com", "org", "net", "the")

    data class Brought(val contents: Contents, val added: Int, val attached: Int, val skipped: Int)

    /**
     * Another app's items, brought in. What's already here is skipped, codes go onto their logins when
     * exactly one login matches, and the rest is added.
     */
    fun bring(c: Contents, incoming: List<Item>, now: Long): Brought {
        var items = c.items.toMutableList()
        var added = 0; var attached = 0; var skipped = 0
        fun live() = items.filter { !it.inTrash }
        fun hasCode(o: Otp) = live().any { it.otp?.sameAs(o) == true }
        // Logins and notes first, so codes can find their logins among them.
        for (i in incoming.sortedBy { it.kind == Kind.CODE }) {
            val otp = i.otp?.takeIf { !hasCode(it) }
            if (i.kind == Kind.CODE) {
                if (otp == null) { skipped++; continue }
                val m = matches(live().filter { it.kind == Kind.LOGIN && it.otp == null }, otp)
                if (m.size == 1) {
                    val id = m[0].id
                    items = items.map { if (it.id == id) it.copy(otp = otp, modified = now) else it }.toMutableList(); attached++
                } else { items += i.copy(id = Item.newId(), created = now, modified = now); added++ }
                continue
            }
            val same = live().firstOrNull { it.kind == i.kind && sameEntry(it, i) }
            if (same != null) {
                if (otp != null && same.otp == null) { items = items.map { if (it.id == same.id) it.copy(otp = otp, modified = now) else it }.toMutableList(); attached++ }
                else skipped++
                continue
            }
            items += i.copy(id = Item.newId(), otp = otp, created = now, modified = now); added++
        }
        return Brought(c.copy(items = items), added, attached, skipped)
    }

    private fun sameEntry(a: Item, b: Item): Boolean = when (a.kind) {
        Kind.LOGIN -> a.username.equals(b.username, true) && a.password == b.password &&
            (a.title.equals(b.title, true) || a.urls.map(::host).intersect(b.urls.map(::host).toSet()).isNotEmpty())
        Kind.CARD -> Card.digits(a.cardNumber) == Card.digits(b.cardNumber)
        Kind.NOTE -> a.title.equals(b.title, true) && a.note == b.note
        Kind.WIFI -> a.ssid == b.ssid && a.password == b.password
        Kind.CODE -> false
    }

    private fun change(c: Contents, id: String, f: (Item) -> Item) = c.copy(items = c.items.map { if (it.id == id) f(it) else it })
}
