package com.ohansoftwares.ohanpass.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class VaultTest {
    private val day = 86_400_000L
    private fun login(id: String, title: String, pw: String = "pw", modified: Long = 1) =
        Item(id = id, kind = Kind.LOGIN, title = title, password = pw, created = 1, modified = modified)

    @Test fun editKeepsOldPasswordInHistory() {
        var c = Contents(listOf(login("a", "Mail", "one")))
        c = Vault.update(c, login("a", "Mail", "two"), now = 50)
        val i = c.items.single()
        assertEquals("two", i.password)
        assertEquals(listOf(OldPassword("one", 50)), i.history)
        assertEquals(50, i.modified)
        c = Vault.update(c, i.copy(title = "Email"), now = 60)
        assertEquals(1, c.items.single().history.size, "renaming doesn't add history")
    }

    @Test fun historyIsCapped() {
        var c = Contents(listOf(login("a", "x", "0")))
        for (n in 1..30) c = Vault.update(c, c.items.single().copy(password = "$n"), n.toLong())
        assertEquals(Item.MAX_HISTORY, c.items.single().history.size)
        assertEquals("29", c.items.single().history.first().password)
    }

    @Test fun trashEmptiesAfterThirtyDays() {
        var c = Contents(listOf(login("a", "x"), login("b", "y")))
        val t = 1_767_000_000_000L
        c = Vault.trash(c, "a", now = t)
        assertEquals(listOf("y"), Vault.shelf(c).map { it.title })
        assertEquals(30, Vault.daysLeft(c.items.first(), t))
        assertEquals(2, Vault.purge(c, t + 29 * day).items.size)
        assertEquals(listOf("b"), Vault.purge(c, t + 30 * day).items.map { it.id })
        assertEquals(2, Vault.shelf(Vault.restore(c, "a", t)).size)
    }

    @Test fun mergeAddsNewAndKeepsTheLatest() {
        val mine = Contents(listOf(login("a", "A", modified = 5), login("b", "B", modified = 5)))
        val theirs = Contents(listOf(login("a", "A old", modified = 1), login("b", "B new", modified = 9), login("c", "C")))
        val (m, n) = Vault.merge(mine, theirs, 10)
        assertEquals(listOf("A", "B new", "C"), m.items.map { it.title })
        assertEquals(2, n)
    }

    @Test fun shelfIsAToZAndRecentIsByUse() {
        var c = Contents(listOf(login("a", "zoom"), login("b", "Apple"), login("c", "mail")))
        c = Vault.used(Vault.used(c, "a", 10), "c", 20)
        assertEquals(listOf("Apple", "mail", "zoom"), Vault.shelf(c).map { it.title })
        assertEquals(listOf("mail", "zoom"), Vault.recent(c).map { it.title })
    }

    @Test fun generatorHistoryNewestFirstWithoutRepeats() {
        var c = Contents()
        c = Vault.generated(c, "x", 1); c = Vault.generated(c, "y", 2); c = Vault.generated(c, "x", 3)
        assertEquals(listOf("x", "y"), c.generated.map { it.password })
        repeat(40) { c = Vault.generated(c, "p$it", 10L + it) }
        assertTrue(c.generated.size == Vault.MAX_GENERATED)
    }
}
