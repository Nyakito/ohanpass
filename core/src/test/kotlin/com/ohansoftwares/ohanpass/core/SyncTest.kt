package com.ohansoftwares.ohanpass.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SyncTest {
    private val day = 86_400_000L
    private val t = 1_767_000_000_000L
    private val fast = Kdf(memoryKiB = 8192, iterations = 1)
    private val words = Recovery.make()
    private fun login(id: String, title: String = id, modified: Long = t) =
        Item(id = id, kind = Kind.LOGIN, title = title, password = "pw", created = t, modified = modified)
    private fun key(id: String, used: Long = 0) = Passkey(id = id, rpId = "example.com", userId = "u", key = "k", used = used)

    @Test fun twoPhonesEditingOfflineKeepBoth() {
        val start = Contents(listOf(login("a"), login("b")))
        val phone1 = Vault.update(start, login("a", "A from 1"), t + 10)
        val phone2 = Vault.add(Vault.update(start, login("b", "B from 2"), t + 20), login("c"), t + 20)
        val (m, n) = Vault.merge(phone1, phone2, t + 30)
        assertEquals(listOf("A from 1", "B from 2", "c"), m.items.map { it.title })
        assertEquals(2, n)
        assertEquals(m.items, Vault.merge(phone2, phone1, t + 30).first.items.sortedBy { it.id }, "the same either way round")
    }

    @Test fun deletedStaysDeleted() {
        val both = Contents(listOf(login("a"), login("b")))
        val here = Vault.delete(Vault.trash(both, "a", t + 5), "a", t + 6)
        assertEquals(listOf("b"), Vault.merge(here, both, t + 7).first.items.map { it.id }, "the other phone's copy doesn't bring it back")
        assertEquals(listOf("b"), Vault.merge(both, here, t + 7).first.items.map { it.id }, "and the other phone deletes it too")
        val emptied = Vault.emptyTrash(Vault.trash(both, "b", t + 5), t + 6)
        assertEquals(listOf("a"), Vault.merge(both, emptied, t + 7).first.items.map { it.id })
        val purged = Vault.purge(Vault.trash(both, "b", t), t + 31 * day)
        assertEquals(listOf("a"), Vault.merge(both, purged, t + 31 * day).first.items.map { it.id })
    }

    @Test fun anEditAfterTheDeleteWins() {
        val both = Contents(listOf(login("a")))
        val gone = Vault.delete(both, "a", t + 5)
        val edited = Vault.update(both, login("a", "kept"), t + 9)
        assertEquals(listOf("kept"), Vault.merge(gone, edited, t + 10).first.items.map { it.title })
    }

    @Test fun deletionNotesAreForgottenAfterNinetyDays() {
        val gone = Vault.delete(Contents(listOf(login("a"))), "a", t)
        assertTrue("a" in Vault.merge(gone, Contents(), t + 89 * day).first.deleted)
        assertFalse("a" in Vault.merge(gone, Contents(), t + 91 * day).first.deleted)
    }

    @Test fun trashRestoreAndFavouriteTravel() {
        val both = Contents(listOf(login("a")))
        val trashed = Vault.trash(both, "a", t + 5)
        assertTrue(Vault.merge(both, trashed, t + 6).first.items.single().inTrash)
        val restored = Vault.restore(trashed, "a", t + 7)
        assertFalse(Vault.merge(trashed, restored, t + 8).first.items.single().inTrash)
        val fav = Vault.favourite(both, "a", true, t + 5)
        assertTrue(Vault.merge(both, fav, t + 6).first.items.single().favourite)
    }

    @Test fun aChangeHereBeatsAClockThatRunsAhead() {
        val ahead = Contents(listOf(login("a", "from the fast phone", modified = t + 3_600_000)))
        val here = Vault.update(ahead, login("a", "made here later"), t)
        assertEquals("made here later", Vault.merge(here, ahead, t).first.items.single().title)
    }

    @Test fun passkeysUseAndCountersAreNeverLost() {
        val base = login("a").copy(passkeys = listOf(key("k1")), otp = Otp("JBSWY3DPEHPK3PXP", OtpType.HOTP, counter = 3))
        val one = base.copy(passkeys = listOf(key("k1", used = t + 9), key("k2")), modified = t + 1, used = t + 9)
        val two = base.copy(passkeys = listOf(key("k1"), key("k3")), otp = base.otp!!.copy(counter = 7), modified = t + 2)
        val m = Vault.merge(Contents(listOf(one)), Contents(listOf(two)), t + 10).first.items.single()
        assertEquals(setOf("k1", "k2", "k3"), m.passkeys.map { it.id }.toSet())
        assertEquals(t + 9, m.passkeys.first { it.id == "k1" }.used)
        assertEquals(t + 9, m.used)
        assertEquals(7, m.otp!!.counter)
        val c1 = Contents(listOf(base.copy(otp = base.otp!!.copy(counter = 9), modified = t + 1)))
        val c2 = Contents(listOf(base.copy(title = "renamed", modified = t + 2)))
        assertEquals(9, Vault.merge(c1, c2, t + 3).first.items.single().otp!!.counter, "a rename elsewhere doesn't wind the counter back")
    }

    @Test fun aRemovedPasskeyStaysRemoved() {
        val both = Contents(listOf(login("a").copy(passkeys = listOf(key("k1"), key("k2")))))
        val here = Vault.update(both, both.items.single().copy(passkeys = listOf(key("k2"))), t + 5)
        assertEquals(listOf("k2"), Vault.merge(here, both, t + 6).first.items.single().passkeys.map { it.id })
        assertEquals(listOf("k2"), Vault.merge(both, here, t + 6).first.items.single().passkeys.map { it.id })
    }

    @Test fun aNewMasterPasswordReachesTheOtherPhone() {
        val k = randomBytes(32)
        val first = VaultFile.create(k, "old password".toByteArray(), Recovery.secret(words), fast, Contents(listOf(login("a"))))
        val changed = first.withSlot(k, VaultFile.PASSWORD, "new password".toByteArray(), fast)
        val remote = changed.with(k, Sync.vouch(changed, changed.read(k)))
        val r = Sync.merge(first, first.read(k), remote, k, t)
        assertTrue(r.newSlots)
        r.file.unlock(VaultFile.PASSWORD, "new password".toByteArray())
        assertFailsWith<WrongKey> { r.file.unlock(VaultFile.PASSWORD, "old password".toByteArray()) }
        // And the changed phone keeps its slots when the other phone's (older) copy comes back.
        val back = Sync.merge(remote, remote.read(k), r.file, k, t)
        assertFalse(back.newSlots)
        back.file.unlock(VaultFile.PASSWORD, "new password".toByteArray())
    }

    @Test fun anOldOrSwappedSlotIsRefused() {
        val k = randomBytes(32)
        val first = VaultFile.create(k, "old password".toByteArray(), Recovery.secret(words), fast, Contents(listOf(login("a"))))
        val v1 = first.with(k, Sync.vouch(first, first.read(k)))
        val v2 = v1.withSlot(k, VaultFile.PASSWORD, "new password".toByteArray(), fast).let { it.with(k, Sync.vouch(it, it.read(k))) }
        // Someone puts the old password's slot onto the newest contents.
        val swapped = v2.copy(slots = v1.slots)
        val r = Sync.merge(v1, v1.read(k), swapped, k, t)
        assertFalse(r.newSlots)
        // And an old file whole doesn't wind a changed phone back.
        val old = Sync.merge(v2, v2.read(k), v1, k, t)
        assertFalse(old.newSlots)
        old.file.unlock(VaultFile.PASSWORD, "new password".toByteArray())
    }

    @Test fun anotherVaultIsRefused() {
        val k = randomBytes(32)
        val mine = VaultFile.create(k, "a".toByteArray(), Recovery.secret(words), fast)
        val other = VaultFile.create(randomBytes(32), "a".toByteArray(), Recovery.secret(words), fast)
        assertFailsWith<WrongKey> { Sync.merge(mine, mine.read(k), other, k, t) }
    }

    @Test fun aDeleteBeatsAClockThatRanAhead() {
        val ahead = Contents(listOf(login("a", modified = t + 3_600_000), login("b", modified = t + 3_600_000)))
        for (gone in listOf(
            Vault.delete(ahead, "a", t),
            Vault.emptyTrash(Vault.trash(ahead, "a", t), t),
            Vault.purge(Vault.trash(ahead, "a", t - 31 * day), t),
        )) assertEquals(listOf("b"), Vault.merge(gone, ahead, t).first.items.map { it.id })
    }

    @Test fun restoringABackupBringsBackWhatWasDeleted() {
        val backup = Contents(listOf(login("a").copy(passkeys = listOf(key("k1")))))
        var here = Vault.delete(backup, "a", t + 5)
        assertTrue(Vault.merge(here, backup, t + 6).first.items.isEmpty(), "syncing keeps it deleted")
        val back = Vault.merge(here, backup, t + 6, revive = true).first
        assertEquals(listOf("a"), back.items.map { it.id })
        assertFalse("a" in back.deleted)
        here = Vault.update(backup, backup.items.single().copy(passkeys = emptyList()), t + 5)
        assertEquals(listOf("k1"), Vault.merge(here, backup, t + 6, revive = true).first.items.single().passkeys.map { it.id })
    }

    @Test fun twoPasswordChangesAtOnceEndTheSameOnBoth() {
        val k = randomBytes(32)
        val first = VaultFile.create(k, "start".toByteArray(), Recovery.secret(words), fast, Contents(listOf(login("a"))))
        fun changed(pw: String) = first.withSlot(k, VaultFile.PASSWORD, pw.toByteArray(), fast).let { it.with(k, Sync.vouch(it, it.read(k))) }
        val one = changed("one"); val two = changed("two")
        val onOne = Sync.merge(one, one.read(k), two, k, t).file
        val onTwo = Sync.merge(two, two.read(k), one, k, t).file
        assertEquals(onOne.slots, onTwo.slots)
    }

    @Test fun theFileIsWrittenOnlyWhenItLacksSomething() {
        val k = randomBytes(32)
        val f = VaultFile.create(k, "a".toByteArray(), Recovery.secret(words), fast, Contents(listOf(login("a"), login("b"))))
        val c = f.read(k)
        val reordered = f.with(k, c.copy(items = c.items.reversed()))
        assertFalse(Sync.merge(f, c, reordered, k, t).write, "the same items in another order, sealed afresh")
        val more = Vault.add(c, login("c"), t)
        val r = Sync.merge(f.with(k, more), more, f, k, t)
        assertTrue(r.write)
        assertEquals(0, r.taken)
        val back = Sync.merge(f, c, r.file, k, t)
        assertEquals(1, back.taken)
        assertFalse(back.write)
    }

    @Test fun anEditorOpenDuringASyncDoesntUndoIt() {
        val start = login("a").copy(passkeys = listOf(key("k1")), otp = Otp("JBSWY3DPEHPK3PXP", OtpType.HOTP, counter = 3))
        val opened = start
        // While the editor is open, a sync brings a new passkey and a higher counter.
        val synced = Contents(listOf(start.copy(passkeys = listOf(key("k1"), key("k2")), otp = start.otp!!.copy(counter = 8), modified = t + 5)))
        val saved = Vault.update(synced, opened.copy(title = "renamed"), t + 9, started = opened).items.single()
        assertEquals("renamed", saved.title)
        assertEquals(listOf("k1", "k2"), saved.passkeys.map { it.id })
        assertEquals(8, saved.otp!!.counter)
        // Taking a passkey off in the editor still takes it off.
        val c = Vault.update(synced, opened.copy(passkeys = emptyList()), t + 9, started = opened)
        assertEquals(listOf("k2"), c.items.single().passkeys.map { it.id })
        assertEquals(setOf("key:k1"), c.deleted.keys)
    }

    @Test fun nothingNewIsNoChange() {
        val c = Contents(listOf(login("a")))
        assertEquals(0, Vault.merge(c, c, t).second)
        assertNull(Vault.merge(c, c, t).first.vouch)
    }
}
