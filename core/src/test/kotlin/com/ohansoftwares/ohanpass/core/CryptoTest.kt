package com.ohansoftwares.ohanpass.core

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertFailsWith

class CryptoTest {
    private fun hex(s: String) = s.replace(" ", "").chunked(2).map { it.toInt(16).toByte() }.toByteArray()

    @Test fun argon2idMatchesRfc9106() {
        // RFC 9106, section 5.3.
        val tag = argon2id(ByteArray(32) { 1 }, ByteArray(16) { 2 }, 32, 3, 4, 32, secret = ByteArray(8) { 3 }, ad = ByteArray(12) { 4 })
        assertContentEquals(hex("0d 64 0d f5 8d 78 76 6c 08 c0 37 a3 4a 8b 53 c9 d0 1e f0 45 2d 75 b6 5e b5 25 20 e9 6b 01 e6 59"), tag)
    }

    @Test fun sealsAndOpens() {
        val k = randomBytes(32)
        val s = Aes.seal(k, "hello".toByteArray(), "a")
        assertContentEquals("hello".toByteArray(), Aes.open(k, s, "a"))
    }

    @Test fun refusesWrongKeyAadOrTampering() {
        val k = randomBytes(32)
        val s = Aes.seal(k, "hello".toByteArray(), "a")
        assertFailsWith<WrongKey> { Aes.open(randomBytes(32), s, "a") }
        assertFailsWith<WrongKey> { Aes.open(k, s, "b") }
        val bytes = s.data.unb64().also { it[0] = (it[0] + 1).toByte() }
        assertFailsWith<WrongKey> { Aes.open(k, s.copy(data = bytes.b64()), "a") }
    }

    @Test fun freshNonceEachTime() {
        val k = randomBytes(32)
        kotlin.test.assertNotEquals(Aes.seal(k, ByteArray(4), "a").nonce, Aes.seal(k, ByteArray(4), "a").nonce)
    }

    @Test fun calibrationKeepsAtLeastTwoIterations() {
        var t = 0L
        val k = Kdf.calibrate(targetMs = 700) { t += 2_000_000_000L; t } // a "slow" 2 s probe
        kotlin.test.assertEquals(2, k.iterations)
        kotlin.test.assertEquals(65536, k.memoryKiB)
    }
}
