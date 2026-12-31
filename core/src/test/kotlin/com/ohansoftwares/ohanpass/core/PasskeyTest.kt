package com.ohansoftwares.ohanpass.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.Signature
import java.security.interfaces.ECPublicKey
import java.security.spec.X509EncodedKeySpec
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PasskeyTest {
    private val create = """{"rp":{"id":"webauthn.io","name":"webauthn.io"},"user":{"id":"dXNlcg","name":"ann","displayName":"Ann"},
        "challenge":"Y2hhbGxlbmdl","pubKeyCredParams":[{"type":"public-key","alg":-8},{"type":"public-key","alg":-7}],
        "excludeCredentials":[],"authenticatorSelection":{"residentKey":"required","userVerification":"preferred"}}"""

    private fun sha(b: ByteArray) = MessageDigest.getInstance("SHA-256").digest(b)
    private fun field(json: String, vararg path: String): String {
        var o = Json.parseToJsonElement(json).jsonObject
        for (k in path.dropLast(1)) o = o[k]!!.jsonObject
        return o[path.last()]!!.jsonPrimitive.content
    }

    @Test fun makesAPasskeyASiteCanCheck() {
        val r = WebAuthn.create(create, null)
        val made = WebAuthn.make(r, "https://webauthn.io", null, verified = true, now = 5)
        val data = WebAuthn.unb64(field(made.response, "response", "authenticatorData"))
        assertContentEquals(sha("webauthn.io".toByteArray()), data.copyOfRange(0, 32))
        assertEquals(0x5D, data[32].toInt() and 0xff, "UP, UV, BE, BS and AT")
        assertContentEquals(ByteArray(4), data.copyOfRange(33, 37), "sign count 0")
        val idLen = ((data[53].toInt() and 0xff) shl 8) or (data[54].toInt() and 0xff)
        assertContentEquals(WebAuthn.unb64(made.passkey.id), data.copyOfRange(55, 55 + idLen))
        // The COSE key: a map of 5, then x and y, which must be the public key the site is given.
        val cose = data.copyOfRange(55 + idLen, data.size)
        assertEquals(0xA5, cose[0].toInt() and 0xff)
        val pub = KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(WebAuthn.unb64(field(made.response, "response", "publicKey")))) as ECPublicKey
        fun pad(b: ByteArray) = if (b.size > 32) b.copyOfRange(b.size - 32, b.size) else ByteArray(32 - b.size) + b
        assertContentEquals(pad(pub.w.affineX.toByteArray()), cose.copyOfRange(cose.size - 32 - 3 - 32, cose.size - 32 - 3))
        assertContentEquals(pad(pub.w.affineY.toByteArray()), cose.copyOfRange(cose.size - 32, cose.size))
        val client = String(WebAuthn.unb64(field(made.response, "response", "clientDataJSON")))
        assertEquals("webauthn.create", field(client, "type")); assertEquals("Y2hhbGxlbmdl", field(client, "challenge"))
        assertEquals("ann", made.passkey.userName); assertEquals("webauthn.io", made.passkey.rpId)

        // Signing in: the signature checks out against that public key.
        val get = WebAuthn.get("""{"rpId":"webauthn.io","challenge":"YWdhaW4","allowCredentials":[{"type":"public-key","id":"${made.passkey.id}"}]}""", null)
        val answer = WebAuthn.sign(made.passkey, get, "https://webauthn.io", null, null, verified = false)
        val authData = WebAuthn.unb64(field(answer, "response", "authenticatorData"))
        assertEquals(0x19, authData[32].toInt() and 0xff, "UP, BE, BS: no UV without a check")
        val cd = WebAuthn.unb64(field(answer, "response", "clientDataJSON"))
        val ok = Signature.getInstance("SHA256withECDSA").run { initVerify(pub); update(authData + sha(cd)); verify(WebAuthn.unb64(field(answer, "response", "signature"))) }
        assertTrue(ok)
        assertEquals("dXNlcg", field(answer, "response", "userHandle"))

        // A browser's own client data hash is what gets signed, when it sends one.
        val hash = sha("browser".toByteArray())
        val b = WebAuthn.sign(made.passkey, get, "https://webauthn.io", null, hash, verified = true)
        val bd = WebAuthn.unb64(field(b, "response", "authenticatorData"))
        assertTrue(Signature.getInstance("SHA256withECDSA").run { initVerify(pub); update(bd + hash); verify(WebAuthn.unb64(field(b, "response", "signature"))) })
    }

    @Test fun anAppCantHaveItsOwnHashSigned() {
        val made = WebAuthn.make(WebAuthn.create(create, null), "https://webauthn.io", null, true, 5)
        val pub = KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(WebAuthn.unb64(field(made.response, "response", "publicKey"))))
        val get = WebAuthn.Get("webauthn.io", "Y2hhbGxlbmdl", emptyList())
        // An app's hash of client data that claims to be https://webauthn.io.
        val forged = sha("""{"type":"webauthn.get","challenge":"Y2hhbGxlbmdl","origin":"https://webauthn.io"}""".toByteArray())
        val answer = WebAuthn.sign(made.passkey, get, "android:apk-key-hash:abc", "com.evil.app", forged, verified = true)
        val data = WebAuthn.unb64(field(answer, "response", "authenticatorData"))
        val sig = WebAuthn.unb64(field(answer, "response", "signature"))
        val client = WebAuthn.unb64(field(answer, "response", "clientDataJSON"))
        fun verifies(h: ByteArray) = Signature.getInstance("SHA256withECDSA").run { initVerify(pub); update(data + h); verify(sig) }
        assertFalse(verifies(forged), "the app's own hash isn't signed")
        assertTrue(verifies(sha(client)), "OhanPass's own client data is")
        assertEquals("android:apk-key-hash:abc", field(String(client), "origin"))
        assertEquals("com.evil.app", field(String(client), "androidPackageName"))
    }

    @Test fun findsOnlyThisSitesPasskeys() {
        val made = WebAuthn.make(WebAuthn.create(create, null), "https://webauthn.io", null, true, 5)
        val c = Contents(listOf(Item("a", Kind.LOGIN, "W", passkeys = listOf(made.passkey)), Item("b", Kind.LOGIN, "X", passkeys = listOf(made.passkey.copy(id = "eA", rpId = "example.com")))))
        assertEquals(listOf("a"), WebAuthn.find(c, WebAuthn.Get("webauthn.io", "x", emptyList())).map { it.first.id })
        assertTrue(WebAuthn.find(c, WebAuthn.Get("webauthn.io", "x", listOf("other"))).isEmpty())
        assertTrue(WebAuthn.exists(c, WebAuthn.create(create.replace("\"excludeCredentials\":[]", "\"excludeCredentials\":[{\"type\":\"public-key\",\"id\":\"${made.passkey.id}\"}]"), null)))
    }

    @Test fun checksTheSiteAgainstThePage() {
        assertTrue(WebAuthn.allowed("webauthn.io", "https://webauthn.io"))
        assertTrue(WebAuthn.allowed("example.com", "https://login.example.com"))
        assertFalse(WebAuthn.allowed("example.com", "https://example.com.evil.net"))
        assertFalse(WebAuthn.allowed("co.uk", "https://bank.co.uk"))
        assertFalse(WebAuthn.allowed("example.com", "http://example.com"))
        assertFailsWith<WebAuthn.Refused> { WebAuthn.create(create.replace("-7}", "-257}"), null) }
    }
}
