package com.ohansoftwares.ohanpass.core

import java.net.URLDecoder
import java.net.URLEncoder
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import kotlinx.serialization.Serializable

@Serializable
enum class OtpType { TOTP, HOTP, STEAM }

@Serializable
enum class Algo(val mac: String) { SHA1("HmacSHA1"), SHA256("HmacSHA256"), SHA512("HmacSHA512") }

/**
 * A 2FA code's setup: the shared secret and how codes are made from it.
 * TOTP (RFC 6238) changes every [period] seconds; HOTP (RFC 4226) changes when [counter] moves on;
 * Steam is TOTP with five letters instead of digits.
 */
@Serializable
data class Otp(
    /** Base32, upper case, no spaces or padding. */
    val secret: String,
    val type: OtpType = OtpType.TOTP,
    val algorithm: Algo = Algo.SHA1,
    val digits: Int = 6,
    val period: Int = 30,
    val counter: Long = 0,
    val issuer: String = "",
    val account: String = "",
) {
    private val key: ByteArray get() = Base32.decode(secret) ?: ByteArray(0)

    val length get() = if (type == OtpType.STEAM) 5 else digits

    /** Which step of time [now] (ms) falls in. */
    fun step(now: Long): Long = Math.floorDiv(now / 1000, period.toLong())

    /** Milliseconds until the code changes. HOTP never runs out. */
    fun remaining(now: Long): Long = if (type == OtpType.HOTP) Long.MAX_VALUE else period * 1000L - Math.floorMod(now, period * 1000L)

    /** The code now, for TOTP and Steam; HOTP's current code. */
    fun code(now: Long): String = at(if (type == OtpType.HOTP) counter else step(now))

    /** The code after this one. */
    fun next(now: Long): String = at(if (type == OtpType.HOTP) counter + 1 else step(now) + 1)

    /** The code for one value of the moving factor. */
    fun at(factor: Long): String {
        val k = key
        if (k.isEmpty()) return "-".repeat(length)
        val msg = ByteArray(8) { i -> (factor ushr (56 - 8 * i)).toByte() }
        val alg = if (type == OtpType.STEAM) Algo.SHA1 else algorithm
        val h = Mac.getInstance(alg.mac).run { init(SecretKeySpec(k, alg.mac)); doFinal(msg) }
        val o = h.last().toInt() and 0x0f
        val bin = ((h[o].toInt() and 0x7f) shl 24) or ((h[o + 1].toInt() and 0xff) shl 16) or ((h[o + 2].toInt() and 0xff) shl 8) or (h[o + 3].toInt() and 0xff)
        if (type == OtpType.STEAM) {
            var v = bin
            return buildString { repeat(5) { append(STEAM[v % STEAM.length]); v /= STEAM.length } }
        }
        var mod = 1L
        repeat(digits) { mod *= 10 }
        return (bin % mod).toString().padStart(digits, '0')
    }

    /** What it's called: the issuer, or the account when there's no issuer. */
    val name get() = issuer.ifBlank { account }.ifBlank { "Code" }

    /** The same setup as an `otpauth://` link, as apps put in their QR codes. */
    fun uri(): String {
        fun e(s: String) = URLEncoder.encode(s, "UTF-8").replace("+", "%20")
        val label = if (issuer.isNotBlank()) "${e(issuer)}:${e(account)}" else e(account)
        return buildString {
            append("otpauth://").append(if (type == OtpType.HOTP) "hotp" else "totp").append('/').append(label)
            append("?secret=").append(secret)
            if (issuer.isNotBlank()) append("&issuer=").append(e(issuer))
            if (type == OtpType.STEAM) append("&encoder=steam")
            else {
                if (algorithm != Algo.SHA1) append("&algorithm=").append(algorithm.name)
                if (digits != 6) append("&digits=").append(digits)
            }
            if (type == OtpType.HOTP) append("&counter=").append(counter) else if (period != 30) append("&period=").append(period)
        }
    }

    /** The same secret and kind, whatever it's called: for spotting a code that's already in the vault. */
    fun sameAs(o: Otp) = secret == o.secret && type == o.type && (type == OtpType.STEAM || (algorithm == o.algorithm && digits == o.digits))

    /** Whether the settings can make codes. */
    val valid get() = (Base32.decode(secret)?.isNotEmpty() == true) && digits in 6..8 && period in 5..300 && counter >= 0

    companion object {
        private const val STEAM = "23456789BCDFGHJKMNPQRTVWXY"

        /**
         * A code from what you'd paste: an `otpauth://` link, a `steam://` link, or the setup key itself
         * (any case, with spaces or dashes). Null when it's none of these.
         */
        fun parse(text: String, issuer: String = "", account: String = ""): Otp? {
            val t = text.trim()
            if (t.startsWith("otpauth://", ignoreCase = true)) return fromUri(t)
            if (t.startsWith("steam://", ignoreCase = true)) {
                val s = Base32.clean(t.substring(8)) ?: return null
                return Otp(s, OtpType.STEAM, issuer = issuer.ifBlank { "Steam" }, account = account).takeIf { it.valid }
            }
            // A typed key is at least 80 bits, so a stray word isn't taken for one.
            val s = Base32.clean(t)?.takeIf { it.length >= 16 } ?: return null
            return Otp(s, issuer = issuer, account = account).takeIf { it.valid }
        }

        /** `otpauth://totp/Issuer:account?secret=…&issuer=…&algorithm=…&digits=…&period=…&counter=…` */
        fun fromUri(uri: String): Otp? {
            val rest = uri.trim().substringAfter("://")
            val kind = rest.substringBefore('/').lowercase()
            val type = when (kind) { "totp" -> OtpType.TOTP; "hotp" -> OtpType.HOTP; "steam" -> OtpType.STEAM; else -> return null }
            val label = unpercent(rest.substringAfter('/', "").substringBefore('?'))
            val q = query(rest.substringAfter('?', ""))
            val secret = Base32.clean(q["secret"] ?: return null) ?: return null
            val labelIssuer = if (label.contains(':')) label.substringBefore(':').trim() else ""
            val account = (if (label.contains(':')) label.substringAfter(':') else label).trim()
            val issuer = q["issuer"]?.trim()?.ifEmpty { null } ?: labelIssuer
            val steam = type == OtpType.STEAM || q["encoder"].equals("steam", true)
            val algo = when (q["algorithm"]?.uppercase()?.replace("-", "")) { null, "", "SHA1" -> Algo.SHA1; "SHA256" -> Algo.SHA256; "SHA512" -> Algo.SHA512; else -> return null }
            val o = Otp(
                secret, if (steam) OtpType.STEAM else type, algo,
                digits = q["digits"]?.toIntOrNull() ?: 6,
                period = q["period"]?.toIntOrNull() ?: 30,
                counter = q["counter"]?.toLongOrNull() ?: 0,
                issuer = issuer, account = account,
            )
            return o.takeIf { it.valid }
        }

        internal fun query(q: String): Map<String, String> = q.split('&').filter { '=' in it }.associate { p ->
            p.substringBefore('=').lowercase() to runCatching { URLDecoder.decode(p.substringAfter('='), "UTF-8") }.getOrDefault(p.substringAfter('='))
        }

        /** Percent-decoding that leaves "+" alone, as in a link's path. */
        internal fun unpercent(s: String): String = runCatching { URLDecoder.decode(s.replace("+", "%2B"), "UTF-8") }.getOrDefault(s)
    }
}

/** Base32 (RFC 4648), the way setup keys are written. */
object Base32 {
    private const val ABC = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"

    /** A key as typed, upper-cased with spaces, dashes and padding taken out; null if it isn't Base32. */
    fun clean(s: String): String? {
        val c = s.uppercase().filter { !it.isWhitespace() && it != '-' && it != '=' }
        return if (c.isNotEmpty() && c.all { it in ABC } && decode(c)?.isNotEmpty() == true) c else null
    }

    fun decode(s: String): ByteArray? {
        val out = java.io.ByteArrayOutputStream()
        var buf = 0; var bits = 0
        for (ch in s) {
            if (ch == '=') break
            val v = ABC.indexOf(ch.uppercaseChar()).takeIf { it >= 0 } ?: return null
            buf = (buf shl 5) or v; bits += 5
            if (bits >= 8) { bits -= 8; out.write((buf shr bits) and 0xff) }
        }
        return out.toByteArray()
    }

    fun encode(b: ByteArray): String = buildString {
        var buf = 0; var bits = 0
        for (x in b) {
            buf = (buf shl 8) or (x.toInt() and 0xff); bits += 8
            while (bits >= 5) { bits -= 5; append(ABC[(buf shr bits) and 31]) }
        }
        if (bits > 0) append(ABC[(buf shl (5 - bits)) and 31])
    }
}
