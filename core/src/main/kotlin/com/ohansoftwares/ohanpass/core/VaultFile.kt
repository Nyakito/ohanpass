package com.ohansoftwares.ohanpass.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * What's inside the vault once it's open: every item, and the generator's history.
 */
@Serializable
data class Contents(
    val items: List<Item> = emptyList(),
    val generated: List<Generated> = emptyList(),
    /**
     * What was deleted for good, and when: item IDs, and "key:<id>" for a passkey taken off its
     * login. Kept [Vault.FORGET_DAYS] days, so a phone that syncs learns of it instead of bringing it back.
     */
    val deleted: Map<String, Long> = emptyMap(),
    /** The key slots these contents vouch for (see [Sync]). */
    val vouch: Vouch? = null,
)

/**
 * The slots a vault's contents vouch for: a digest of them and a number that goes up with each
 * change of master password or kit. It's sealed inside the contents, so a sync file whose slots
 * were swapped or rolled back can't pass for a newer change.
 */
@Serializable
data class Vouch(val generation: Int, val slots: String)

@Serializable
data class Generated(val password: String, val at: Long)

/**
 * A way in to the vault key: a key made from the master password or the recovery words
 * by Argon2id, and the vault key sealed with it.
 */
@Serializable
data class Slot(val kind: String, val kdf: Kdf, val key: Sealed)

/**
 * The vault file (`.ohanpass`), as JSON. See docs/vault-format.md.
 *
 * The contents are sealed with a random 256-bit vault key. Each slot seals that
 * same key under a key derived from one secret, so changing the master password
 * only rewrites its slot, and the recovery words still work.
 */
@Serializable
data class VaultFile(
    val format: String = FORMAT,
    val version: Int = VERSION,
    val slots: List<Slot>,
    val contents: Sealed,
) {
    fun slot(kind: String) = slots.firstOrNull { it.kind == kind }

    fun encode(): String = json.encodeToString(serializer(), this)

    /** The vault key, from a secret that fits [kind]'s slot. Throws [WrongKey] if it doesn't. */
    fun unlock(kind: String, secret: ByteArray): ByteArray {
        val s = slot(kind) ?: throw WrongKey()
        val k = s.kdf.derive(secret)
        try { return Aes.open(k, s.key, slotAad(kind)) } finally { k.wipe() }
    }

    fun read(vaultKey: ByteArray): Contents =
        json.decodeFromString(Contents.serializer(), Aes.open(vaultKey, contents, CONTENTS_AAD).decodeToString())

    /** The same slots around new contents, written as this version: older readers then refuse it rather than misread it. */
    fun with(vaultKey: ByteArray, c: Contents) = copy(version = VERSION, contents = seal(vaultKey, c))

    /** A new or replaced slot. */
    fun withSlot(vaultKey: ByteArray, kind: String, secret: ByteArray, kdf: Kdf) =
        copy(version = VERSION, slots = slots.filter { it.kind != kind } + makeSlot(vaultKey, kind, secret, kdf))

    companion object {
        const val FORMAT = "ohanpass"
        /**
         * 2 since OhanPass 0.5, which added addresses: OhanPass 0.4 can't read a kind it doesn't
         * know, and took such a sync file for a damaged one. A new kind means a new version.
         */
        const val VERSION = 2
        const val PASSWORD = "password"
        const val RECOVERY = "recovery"
        private const val CONTENTS_AAD = "ohanpass/1/contents"
        private fun slotAad(kind: String) = "ohanpass/1/slot/$kind"

        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; explicitNulls = false }

        fun decode(text: String): VaultFile {
            val f = try { json.decodeFromString(serializer(), text) } catch (e: Exception) { throw NotAVault() }
            if (f.format != FORMAT) throw NotAVault()
            if (f.version > VERSION) throw NewerVault()
            return f
        }

        /** A new vault: a fresh vault key, a password slot and a recovery slot. */
        fun create(vaultKey: ByteArray, password: ByteArray, recovery: ByteArray, kdf: Kdf = Kdf(), contents: Contents = Contents()) =
            VaultFile(
                slots = listOf(makeSlot(vaultKey, PASSWORD, password, kdf), makeSlot(vaultKey, RECOVERY, recovery, Kdf.recovery())),
                contents = seal(vaultKey, contents),
            )

        private fun makeSlot(vaultKey: ByteArray, kind: String, secret: ByteArray, kdf: Kdf): Slot {
            val k = kdf.derive(secret)
            try { return Slot(kind, kdf, Aes.seal(k, vaultKey, slotAad(kind))) } finally { k.wipe() }
        }

        private fun seal(vaultKey: ByteArray, c: Contents) =
            Aes.seal(vaultKey, json.encodeToString(Contents.serializer(), c).toByteArray(), CONTENTS_AAD)
    }
}

class NotAVault : Exception("This isn't an OhanPass file")
class NewerVault : Exception("This file is from a newer OhanPass. Update the app to open it.")
