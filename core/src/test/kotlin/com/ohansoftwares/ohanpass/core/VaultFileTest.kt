package com.ohansoftwares.ohanpass.core

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class VaultFileTest {
    private val fast = Kdf(memoryKiB = 8192, iterations = 1)
    private val words = Recovery.make()
    private val item = Item(id = "1", kind = Kind.LOGIN, title = "GitHub", username = "amani", password = "s3cret", urls = listOf("github.com"))

    private fun vault(key: ByteArray) = VaultFile.create(key, "correct horse".toByteArray(), Recovery.secret(words), fast, Contents(listOf(item)))

    @Test fun opensWithPasswordOrRecoveryWords() {
        val key = randomBytes(32)
        val f = VaultFile.decode(vault(key).encode())
        assertContentEquals(key, f.unlock(VaultFile.PASSWORD, "correct horse".toByteArray()))
        assertContentEquals(key, f.unlock(VaultFile.RECOVERY, Recovery.secret(words)))
        assertEquals(listOf(item), f.read(key).items)
    }

    @Test fun wrongPasswordFails() {
        val f = vault(randomBytes(32))
        assertFailsWith<WrongKey> { f.unlock(VaultFile.PASSWORD, "wrong".toByteArray()) }
        assertFailsWith<WrongKey> { f.unlock(VaultFile.RECOVERY, Recovery.secret(Recovery.make())) }
    }

    @Test fun newPasswordKeepsRecoveryAndContents() {
        val key = randomBytes(32)
        val f = vault(key).withSlot(key, VaultFile.PASSWORD, "new one".toByteArray(), fast)
        assertFailsWith<WrongKey> { f.unlock(VaultFile.PASSWORD, "correct horse".toByteArray()) }
        assertContentEquals(key, f.unlock(VaultFile.PASSWORD, "new one".toByteArray()))
        assertContentEquals(key, f.unlock(VaultFile.RECOVERY, Recovery.secret(words)))
        assertEquals(2, f.slots.size)
        assertEquals("GitHub", f.read(key).items.single().title)
    }

    @Test fun nothingReadableInTheFile() {
        val text = vault(randomBytes(32)).encode()
        listOf("GitHub", "amani", "s3cret", "github", "correct").forEach { assertTrue(it !in text, it) }
    }

    @Test fun refusesOtherFiles() {
        assertFailsWith<NotAVault> { VaultFile.decode("hello") }
        assertFailsWith<NotAVault> { VaultFile.decode("""{"format":"other","version":1,"slots":[],"contents":{"nonce":"","data":""}}""") }
        val newer = vault(randomBytes(32)).copy(version = 99).encode()
        assertFailsWith<NewerVault> { VaultFile.decode(newer) }
    }

    @Test fun readsUnknownFieldsFromNewerMinorVersions() {
        val key = randomBytes(32)
        val text = vault(key).encode().replaceFirst("{", """{"future":true,""")
        assertEquals("GitHub", VaultFile.decode(text).read(key).items.single().title)
    }
}
