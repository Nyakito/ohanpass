package com.ohansoftwares.ohanpass.core

import kotlinx.serialization.builtins.ListSerializer
import java.security.MessageDigest

/**
 * Two copies of one vault made one: this phone's and the sync file. Both must be sealed with the
 * same vault key; a file that isn't opens with nothing and changes nothing.
 *
 * The key slots (master password, Emergency Kit) sit outside the sealed contents, so anyone who
 * can write to the sync folder could put back an old slot. The contents vouch for their slots
 * ([Vouch]): the other copy's slots are taken only when its contents vouch for exactly them with
 * a higher generation. A password changed on one phone reaches the others; a rolled-back or
 * swapped slot doesn't.
 */
object Sync {
    /**
     * The result: this phone's new [file] and [contents], how many items changed here ([taken]),
     * whether the master password or kit came from the other copy ([newSlots]), and whether the
     * other copy lacks something this phone has ([write]). Writing only then keeps two phones
     * from rewriting the file back and forth.
     */
    class Merged(val file: VaultFile, val contents: Contents, val taken: Int, val newSlots: Boolean, val write: Boolean)

    fun digest(slots: List<Slot>): String =
        MessageDigest.getInstance("SHA-256").digest(VaultFile.json.encodeToString(ListSerializer(Slot.serializer()), slots).toByteArray())
            .joinToString("") { "%02x".format(it) }

    /** Contents that vouch for [f]'s slots, one generation on: after a new master password or kit. */
    fun vouch(f: VaultFile, c: Contents): Contents = c.copy(vouch = Vouch((c.vouch?.generation ?: 0) + 1, digest(f.slots)))

    private fun vouches(f: VaultFile, c: Contents) = c.vouch?.slots == digest(f.slots)

    /**
     * [remote] merged into this phone's [local] file and its open [contents]. Throws [WrongKey]
     * when [remote] is another vault.
     */
    fun merge(local: VaultFile, contents: Contents, remote: VaultFile, key: ByteArray, now: Long): Merged {
        val theirs = remote.read(key)
        val (merged, taken) = Vault.merge(contents, theirs, now)
        val adopt = vouches(remote, theirs) && newer(theirs.vouch!!, contents.vouch)
        val slots = if (adopt) remote.slots else local.slots
        val final = merged.copy(vouch = if (adopt) theirs.vouch else contents.vouch)
        return Merged(local.copy(slots = slots).with(key, final), final, taken, adopt, !same(final, theirs) || slots != remote.slots)
    }

    /**
     * A higher generation wins. When both phones changed the master password offline, the two
     * share a generation, and the same one wins on both: the one whose digest sorts last.
     */
    private fun newer(theirs: Vouch, mine: Vouch?) =
        mine == null || theirs.generation > mine.generation || (theirs.generation == mine.generation && theirs.slots > mine.slots)

    /** The same contents, whatever order the items are in. */
    fun same(a: Contents, b: Contents) =
        a.copy(items = a.items.sortedBy { it.id }) == b.copy(items = b.items.sortedBy { it.id })
}
