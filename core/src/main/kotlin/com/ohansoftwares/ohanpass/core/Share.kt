package com.ohansoftwares.ohanpass.core

import java.io.ByteArrayOutputStream
import java.util.Base64
import java.util.zip.Deflater
import java.util.zip.Inflater
import kotlinx.serialization.Serializable

/**
 * One item sealed for someone else, without the rest of the vault. The same text goes in a QR
 * code or in a .ohanshare file:
 *
 *     OHANSHARE1.<base64url(salt 16 ‖ nonce 12 ‖ AES-256-GCM ciphertext and tag)>
 *
 * The key comes from [WORDS] random words (about 64 bits) through Argon2id at the recovery
 * settings. The words never travel with the share: the sender passes them on another way.
 * The sealed part holds the item and the time it stops opening. Nothing goes online.
 */
object Share {
    const val PREFIX = "OHANSHARE1."
    const val SOURCE = "OhanPass share"
    const val WORDS = 5
    const val DAY = 24 * 60 * 60 * 1000L
    /** Above this many characters the app's dotted QR code stops reading reliably off a phone screen (checked by drawing, shrinking and blurring it): send the file instead. */
    const val QR_LIMIT = 700
    private const val AAD = "ohanpass/share/1"
    private const val MAX = 64 * 1024

    @Serializable
    private data class Body(val expires: Long, val item: Item)

    class Expired(val at: Long) : Exception("This share has expired")

    /** A share and the words that open it. */
    data class Made(val text: String, val words: List<String>) {
        val fitsQr get() = text.length <= QR_LIMIT
    }

    fun isShare(text: String) = text.trimStart().startsWith(PREFIX)

    /**
     * Seals [item] for [days]. Left behind: its id, old passwords, passkeys (they hold private
     * keys), tags, favourite and use dates; the 2FA secret too unless [withCode].
     */
    fun make(item: Item, days: Int, withCode: Boolean, now: Long, words: List<String> = List(WORDS) { Words.pick() }): Made {
        require(days in 1..30)
        val plain = deflate(VaultFile.json.encodeToString(Body.serializer(), Body(now + days * DAY, strip(item, withCode))).toByteArray())
        val salt = randomBytes(16)
        val key = key(words, salt)
        val s = try { Aes.seal(key, plain, AAD) } finally { key.wipe(); plain.wipe() }
        val blob = salt + s.nonce.unb64() + s.data.unb64()
        return Made(PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(blob), words)
    }

    /** What goes out: the item's own fields, nothing of the vault around it. */
    fun strip(i: Item, withCode: Boolean) = i.copy(
        id = "", tags = emptyList(), favourite = false, created = 0, modified = 0, used = 0, trashed = 0,
        history = emptyList(), passkeys = emptyList(), otp = if (withCode) i.otp else null,
    )

    /** The words as typed, in any case and spacing; null unless they're [WORDS] words from the list. */
    fun read(text: String): List<String>? {
        val w = text.lowercase().split(Regex("[^a-z-]+")).filter(String::isNotEmpty)
        return w.takeIf { it.size == WORDS && it.all(Words.set::contains) }
    }

    /** Opens a share into a new item. Throws [WrongKey] for the wrong words or a changed share, [Expired] when it's too late. */
    fun open(text: String, words: List<String>, now: Long): Item {
        val t = text.trim()
        if (!t.startsWith(PREFIX)) throw CantImport("That isn't an OhanPass share")
        val blob = try { Base64.getUrlDecoder().decode(t.removePrefix(PREFIX).filterNot(Char::isWhitespace)) } catch (e: IllegalArgumentException) { throw CantImport("That share is damaged") }
        if (blob.size < 16 + 12 + 16 || blob.size > MAX) throw CantImport("That share is damaged")
        val key = key(words, blob.copyOfRange(0, 16))
        val plain = try {
            Aes.open(key, Sealed(blob.copyOfRange(16, 28).b64(), blob.copyOfRange(28, blob.size).b64()), AAD)
        } finally { key.wipe() }
        val body = try { VaultFile.json.decodeFromString(Body.serializer(), inflate(plain).decodeToString()) } catch (e: Exception) { throw CantImport("That share is damaged") } finally { plain.wipe() }
        if (now > body.expires) throw Expired(body.expires)
        return body.item.copy(id = Item.newId(), created = now, modified = now)
    }

    private fun key(words: List<String>, salt: ByteArray): ByteArray {
        val k = Kdf.recovery()
        return argon2id(words.joinToString(" ").toByteArray(), salt, k.memoryKiB, k.iterations, k.parallelism, 32)
    }

    private fun deflate(b: ByteArray): ByteArray {
        val d = Deflater(Deflater.BEST_COMPRESSION, true).apply { setInput(b); finish() }
        val out = ByteArrayOutputStream(); val buf = ByteArray(4096)
        while (!d.finished()) out.write(buf, 0, d.deflate(buf))
        d.end(); return out.toByteArray()
    }

    private fun inflate(b: ByteArray): ByteArray {
        val f = Inflater(true).apply { setInput(b) }
        val out = ByteArrayOutputStream(); val buf = ByteArray(4096)
        while (!f.finished()) {
            val n = f.inflate(buf)
            if (n == 0 && (f.needsInput() || f.needsDictionary())) break
            out.write(buf, 0, n)
            require(out.size() <= MAX)
        }
        f.end(); return out.toByteArray()
    }
}
