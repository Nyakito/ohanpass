package com.ohansoftwares.ohanpass.core

import java.util.Base64

/**
 * Google Authenticator's "Transfer accounts" QR codes: `otpauth-migration://offline?data=…`,
 * where data is a small protobuf (MigrationPayload). Many accounts come as several codes,
 * one batch each.
 */
object Migration {
    data class Batch(val codes: List<Otp>, val index: Int, val size: Int, val id: Int, val skipped: Int)

    fun isMigration(text: String) = text.trim().startsWith("otpauth-migration://", ignoreCase = true)

    fun read(text: String): Batch? {
        if (!isMigration(text)) return null
        val raw = text.trim().substringAfter('?', "").split('&').firstOrNull { it.startsWith("data=") }?.substringAfter('=') ?: return null
        // The data is URL-encoded Base64; a "+" left unencoded must stay a "+".
        val b64 = Otp.unpercent(raw).replace(' ', '+')
        val bytes = runCatching { Base64.getDecoder().decode(b64) }.recoverCatching { Base64.getUrlDecoder().decode(b64) }.getOrNull() ?: return null
        return runCatching { payload(bytes) }.getOrNull()
    }

    private fun payload(b: ByteArray): Batch {
        val codes = mutableListOf<Otp>()
        var skipped = 0
        var size = 1; var index = 0; var id = 0
        Proto(b).fields { n, v ->
            when (n) {
                1 -> { val o = parameters(v as ByteArray); if (o != null) codes += o else skipped++ }
                3 -> size = (v as Long).toInt()
                4 -> index = (v as Long).toInt()
                5 -> id = (v as Long).toInt()
            }
        }
        return Batch(codes, index, size.coerceAtLeast(1), id, skipped)
    }

    private fun parameters(b: ByteArray): Otp? {
        var secret = ByteArray(0); var name = ""; var issuer = ""
        var algo = 1L; var digits = 1L; var type = 2L; var counter = 0L
        Proto(b).fields { n, v ->
            when (n) {
                1 -> secret = v as ByteArray
                2 -> name = (v as ByteArray).decodeToString()
                3 -> issuer = (v as ByteArray).decodeToString()
                4 -> algo = v as Long
                5 -> digits = v as Long
                6 -> type = v as Long
                7 -> counter = v as Long
            }
        }
        if (secret.isEmpty()) return null
        val a = when (algo) { 0L, 1L -> Algo.SHA1; 2L -> Algo.SHA256; 3L -> Algo.SHA512; else -> return null }
        val t = when (type) { 1L -> OtpType.HOTP; 0L, 2L -> OtpType.TOTP; else -> return null }
        // The name is often "Issuer:account"; the issuer field wins when both are there.
        val account = if (name.contains(':')) name.substringAfter(':').trim() else name.trim()
        val iss = issuer.trim().ifEmpty { if (name.contains(':')) name.substringBefore(':').trim() else "" }
        return Otp(Base32.encode(secret), t, a, digits = if (digits == 2L) 8 else 6, counter = counter, issuer = iss, account = account)
    }
}

/** Just enough protobuf to read: varints and length-delimited fields; the rest is skipped. */
internal class Proto(private val b: ByteArray) {
    private var i = 0

    private fun varint(): Long {
        var r = 0L; var shift = 0
        while (true) {
            require(i < b.size && shift < 64) { "Bad varint" }
            val x = b[i++].toInt() and 0xff
            r = r or ((x and 0x7f).toLong() shl shift)
            if (x and 0x80 == 0) return r
            shift += 7
        }
    }

    fun fields(f: (Int, Any) -> Unit) {
        while (i < b.size) {
            val tag = varint()
            val n = (tag ushr 3).toInt()
            when ((tag and 7).toInt()) {
                0 -> f(n, varint())
                1 -> { require(i + 8 <= b.size); i += 8 }
                2 -> {
                    val len = varint().toInt()
                    require(len >= 0 && i + len <= b.size) { "Bad length" }
                    f(n, b.copyOfRange(i, i + len)); i += len
                }
                5 -> { require(i + 4 <= b.size); i += 4 }
                else -> error("Unknown wire type")
            }
        }
    }
}
