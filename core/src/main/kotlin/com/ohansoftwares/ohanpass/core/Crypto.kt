package com.ohansoftwares.ohanpass.core

import java.security.SecureRandom
import java.util.Base64
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlinx.serialization.Serializable
import org.bouncycastle.crypto.generators.Argon2BytesGenerator
import org.bouncycastle.crypto.params.Argon2Parameters

/** The one random source: the system's, never a seeded one. */
val random = SecureRandom()

fun randomBytes(n: Int): ByteArray = ByteArray(n).also(random::nextBytes)

internal fun ByteArray.b64(): String = Base64.getEncoder().encodeToString(this)
internal fun String.unb64(): ByteArray = Base64.getDecoder().decode(this)

/** Overwrites a secret once it isn't needed, so it doesn't linger in memory. */
fun ByteArray.wipe() = fill(0)

/**
 * Argon2id settings, kept in the vault file so a vault made on one phone opens on another.
 * Memory is in KiB.
 */
@Serializable
data class Kdf(
    val name: String = "argon2id",
    val memoryKiB: Int = 65536,
    val iterations: Int = 3,
    val parallelism: Int = 1,
    val salt: String = randomBytes(16).b64(),
) {
    /** Turns a password (as UTF-8) into a 32-byte key. */
    fun derive(password: ByteArray): ByteArray {
        require(name == "argon2id") { "Unknown key function $name" }
        require(memoryKiB in 8192..1048576 && iterations in 1..64 && parallelism in 1..16) { "Key settings out of range" }
        return argon2id(password, salt.unb64(), memoryKiB, iterations, parallelism, 32)
    }

    companion object {
        /** Lighter settings for the recovery words: they carry 155 random bits, so they need no stretching to be safe. */
        fun recovery() = Kdf(memoryKiB = 19456, iterations = 2)

        /**
         * Picks iterations at 64 MiB so a key takes about [targetMs] on this device,
         * never fewer than 2.
         */
        fun calibrate(targetMs: Long = 700, clock: () -> Long = System::nanoTime): Kdf {
            val probe = Kdf(iterations = 1)
            val start = clock()
            probe.derive(ByteArray(8)).wipe()
            val ms = ((clock() - start) / 1_000_000).coerceAtLeast(1)
            return Kdf(iterations = (targetMs / ms).toInt().coerceIn(2, 10))
        }
    }
}

fun argon2id(password: ByteArray, salt: ByteArray, memoryKiB: Int, iterations: Int, parallelism: Int, length: Int, secret: ByteArray? = null, ad: ByteArray? = null): ByteArray {
    val p = Argon2Parameters.Builder(Argon2Parameters.ARGON2_id)
        .withVersion(Argon2Parameters.ARGON2_VERSION_13)
        .withSalt(salt).withMemoryAsKB(memoryKiB).withIterations(iterations).withParallelism(parallelism)
        .apply { if (secret != null) withSecret(secret); if (ad != null) withAdditional(ad) }
        .build()
    val out = ByteArray(length)
    Argon2BytesGenerator().apply { init(p) }.generateBytes(password, out)
    return out
}

/** Data sealed with AES-256-GCM: a fresh 12-byte nonce and the ciphertext with its tag. */
@Serializable
data class Sealed(val nonce: String, val data: String)

class WrongKey : Exception("The password or key doesn't open this")

object Aes {
    fun seal(key: ByteArray, plain: ByteArray, aad: String): Sealed {
        require(key.size == 32)
        val nonce = randomBytes(12)
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, nonce))
        c.updateAAD(aad.toByteArray())
        return Sealed(nonce.b64(), c.doFinal(plain).b64())
    }

    fun open(key: ByteArray, s: Sealed, aad: String): ByteArray {
        require(key.size == 32)
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, s.nonce.unb64()))
        c.updateAAD(aad.toByteArray())
        return try { c.doFinal(s.data.unb64()) } catch (e: AEADBadTagException) { throw WrongKey() }
    }
}
