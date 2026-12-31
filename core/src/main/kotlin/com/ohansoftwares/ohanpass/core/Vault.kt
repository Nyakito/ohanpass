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

    /**
     * An edit, saved. [started] is the item as it was when the editor opened: a sync may have
     * changed it since, and what the sync brought (a passkey, a counter) isn't undone by the edit.
     */
    fun update(c: Contents, item: Item, now: Long, started: Item? = null): Contents {
        val old = c.items.firstOrNull { it.id == item.id }
        val before = started ?: old
        // Passkeys taken off in the editor are noted, so syncing doesn't put them back.
        val removed = before?.passkeys.orEmpty().map { it.id } - item.passkeys.map { it.id }.toSet()
        val keys = if (old == null) item.passkeys
            else old.passkeys.filter { it.id !in removed } + item.passkeys.filter { k -> old.passkeys.none { it.id == k.id } }
        val otp = item.otp?.let { o -> old?.otp?.takeIf { it.secret == o.secret && it.counter > o.counter }?.let { o.copy(counter = it.counter) } ?: o }
        val saved = item.copy(passkeys = keys, otp = otp)
        return c.copy(
            items = c.items.map { if (it.id == item.id) it.edited(saved, now) else it },
            deleted = if (removed.isEmpty()) c.deleted else c.deleted + removed.associate { "key:$it" to now },
        )
    }

    fun favourite(c: Contents, id: String, on: Boolean, now: Long) = change(c, id) { it.copy(favourite = on, modified = it.stamp(now)) }
    fun used(c: Contents, id: String, now: Long) = change(c, id) { it.copy(used = now) }
    /** Marks one of a login's passkeys used, without counting as an edit. */
    fun usedKey(c: Contents, id: String, key: String, now: Long) =
        change(c, id) { i -> i.copy(used = now, passkeys = i.passkeys.map { if (it.id == key) it.copy(used = now, counter = WebAuthn.count(it, now)) else it }) }
    fun trash(c: Contents, id: String, now: Long) = change(c, id) { it.copy(trashed = now.coerceAtLeast(1), modified = it.stamp(now)) }
    fun restore(c: Contents, id: String, now: Long) = change(c, id) { it.copy(trashed = 0, modified = it.stamp(now)) }
    fun delete(c: Contents, id: String, now: Long) = forget(c, now) { it.id == id }
    fun emptyTrash(c: Contents, now: Long) = forget(c, now) { it.inTrash }

    /** Things in the trash longer than 30 days are gone for good. */
    fun purge(c: Contents, now: Long) = forget(c, now) { it.inTrash && now - it.trashed >= TRASH_DAYS * DAY }

    /** Removes items for good, leaving a note of each so other phones remove theirs too. */
    private fun forget(c: Contents, now: Long, gone: (Item) -> Boolean): Contents {
        val out = c.items.filter(gone)
        // Noted as after the item's last change, even if that came from a clock running ahead.
        return c.copy(items = c.items - out.toSet(), deleted = prune(c.deleted + out.associate { it.id to it.stamp(now) }, now))
    }

    const val FORGET_DAYS = 90

    private fun prune(d: Map<String, Long>, now: Long) = d.filterValues { now - it < FORGET_DAYS * DAY }

    fun daysLeft(item: Item, now: Long): Int = (TRASH_DAYS - ((now - item.trashed) / DAY).toInt()).coerceAtLeast(0)

    fun generated(c: Contents, password: String, now: Long) =
        c.copy(generated = (listOf(Generated(password, now)) + c.generated.filter { it.password != password }).take(MAX_GENERATED))

    fun clearGenerated(c: Contents) = c.copy(generated = emptyList())

    /**
     * Another copy's contents (a backup, or the sync file), merged in. For an item in both, the
     * one changed last wins, but nothing that only adds is lost: passkeys from both are kept,
     * "last used" is the later one, and a counter code's counter the higher one, so no code
     * comes round again. Something deleted for good stays deleted unless it was changed after.
     * With [revive] (restoring a backup), what the backup holds comes back even if it was deleted here.
     * Returns the merged contents and how many items differ from [mine].
     */
    fun merge(mine: Contents, theirs: Contents, now: Long, revive: Boolean = false): Pair<Contents, Int> {
        val back = if (!revive) emptySet() else theirs.items.flatMap { i -> listOf(i.id) + i.passkeys.map { "key:${it.id}" } }.toSet()
        val deleted = prune((mine.deleted.keys + theirs.deleted.keys - back).associateWith { maxOf(mine.deleted[it] ?: 0, theirs.deleted[it] ?: 0) }, now)
        val m = mine.items.associateBy { it.id }
        val t = theirs.items.associateBy { it.id }
        val order = (mine.items.map { it.id } + theirs.items.map { it.id }).distinct()
        var taken = 0
        val items = order.mapNotNull { id ->
            val a = m[id]; val b = t[id]
            val won = when {
                a == null -> b!!
                b == null -> a
                else -> join(a, b, deleted)
            }
            if ((deleted[id] ?: -1) >= won.modified) null.also { if (a != null) taken++ }
            else won.also { if (it != a) taken++ }
        }
        val gen = (mine.generated + theirs.generated).sortedByDescending { it.at }.distinctBy { it.password }.take(MAX_GENERATED)
        // The vouch for the slots is chosen with the slots themselves (see Sync); keep mine here.
        return Contents(items, gen, deleted, mine.vouch) to taken
    }

    /** One item from two copies: the later change, with both copies' passkeys, use and counter. */
    private fun join(a: Item, b: Item, deleted: Map<String, Long>): Item {
        val base = if (b.modified > a.modified) b else a
        val keys = (a.passkeys + b.passkeys).groupBy { it.id }
            .filterKeys { "key:$it" !in deleted }
            .map { (_, same) -> same.maxBy { it.used }.copy(used = same.maxOf { it.used }, counter = same.maxOf { it.counter }) }
        val otp = base.otp?.let { o ->
            val other = listOf(a.otp, b.otp).filterNotNull().filter { it.secret == o.secret }
            o.copy(counter = other.maxOf { it.counter })
        }
        return base.copy(used = maxOf(a.used, b.used), passkeys = keys, otp = otp)
    }

    /** Items in the list, A to Z by title. */
    fun shelf(c: Contents) = c.items.filter { !it.inTrash }.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.title })

    fun recent(c: Contents, n: Int = 6) = c.items.filter { !it.inTrash && it.used > 0 }.sortedByDescending { it.used }.take(n)

    fun tags(c: Contents) = c.items.filter { !it.inTrash }.flatMap { it.tags }.distinct().sortedWith(String.CASE_INSENSITIVE_ORDER)

    // ---------- Codes ----------

    /** Items with a 2FA code, logins and codes alike, A to Z. */
    fun codes(c: Contents) = shelf(c).filter { it.otp != null }

    /** HOTP: on to the next code. */
    fun nextCounter(c: Contents, id: String, now: Long) = change(c, id) { i -> i.otp?.let { i.copy(otp = it.copy(counter = it.counter + 1), modified = i.stamp(now)) } ?: i }

    fun attach(c: Contents, loginId: String, otp: Otp, now: Long) = change(c, loginId) { it.copy(otp = otp, modified = it.stamp(now)) }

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
                    items = items.map { if (it.id == id) it.copy(otp = otp, modified = it.stamp(now)) else it }.toMutableList(); attached++
                } else { items += i.copy(id = Item.newId(), created = now, modified = now); added++ }
                continue
            }
            val same = live().firstOrNull { it.kind == i.kind && sameEntry(it, i) }
            if (same != null) {
                // What the login here lacks comes onto it: the code, and passkeys it doesn't have.
                val code = otp?.takeIf { same.otp == null }
                val keys = i.passkeys.filter { k -> items.none { h -> h.passkeys.any { it.id == k.id } } }
                if (code != null || keys.isNotEmpty()) {
                    items = items.map { if (it.id == same.id) it.copy(otp = code ?: it.otp, passkeys = it.passkeys + keys, modified = it.stamp(now)) else it }.toMutableList(); attached++
                } else skipped++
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
        Kind.ADDRESS -> a.title.equals(b.title, true) && a.address == b.address
    }

    private fun change(c: Contents, id: String, f: (Item) -> Item) = c.copy(items = c.items.map { if (it.id == id) f(it) else it })
}
