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

    @Test fun bitwardenPasskeysComeInAndStillSign() {
        val gen = java.security.KeyPairGenerator.getInstance("EC").apply { initialize(java.security.spec.ECGenParameterSpec("secp256r1")) }
        val pair = gen.generateKeyPair()
        val pkcs8 = WebAuthn.b64(pair.private.encoded)
        val rsa = java.security.KeyPairGenerator.getInstance("RSA").apply { initialize(1024) }.generateKeyPair()
        fun cred(id: String, key: String, counter: String) = """{"credentialId":"$id","keyType":"public-key","keyAlgorithm":"ECDSA","keyCurve":"P-256",
            "keyValue":"$key","rpId":"webauthn.io","userHandle":"dXNlcg","userName":"ann","counter":"$counter","rpName":"webauthn.io",
            "userDisplayName":"Ann","discoverable":"true","creationDate":"2026-05-01T10:00:00.000Z"}"""
        val h = Import.read("""{"encrypted":false,"items":[{"type":1,"name":"webauthn.io","login":{"username":"ann","password":"",
            "uris":[{"uri":"https://webauthn.io"}],"fido2Credentials":[
            ${cred("0e7a6c1f-3b2d-4c5e-9f8a-1b2c3d4e5f60", pkcs8, "0")},
            ${cred("b64.AQIDBA", pkcs8, "41")},
            ${cred("not-an-id", pkcs8, "0")},
            ${cred("1e7a6c1f-3b2d-4c5e-9f8a-1b2c3d4e5f60", WebAuthn.b64(rsa.private.encoded), "0")}]}}]}""".toByteArray())
        val keys = h.items.single().passkeys
        assertEquals(2, keys.size, "a bad ID and a key that isn't P-256 are left out")
        assertEquals(WebAuthn.b64(byteArrayOf(0x0e, 0x7a, 0x6c, 0x1f, 0x3b, 0x2d, 0x4c, 0x5e, 0x9f.toByte(), 0x8a.toByte(), 0x1b, 0x2c, 0x3d, 0x4e, 0x5f, 0x60)), keys[0].id)
        assertEquals("AQIDBA", keys[1].id)
        assertEquals("dXNlcg", keys[0].userId); assertEquals("Ann", keys[0].displayName)
        assertEquals(java.time.Instant.parse("2026-05-01T10:00:00Z").toEpochMilli(), keys[0].created)
        assertEquals(41, keys[1].counter)
        // A counting passkey signs with a higher count, and the signature checks out with the original public key.
        val r = WebAuthn.Get("webauthn.io", "Y2hhbGxlbmdl", emptyList())
        val now = 1_798_000_000_000L
        val answer = WebAuthn.sign(keys[1], r, "https://webauthn.io", null, null, verified = true, now = now)
        val data = WebAuthn.unb64(field(answer, "response", "authenticatorData"))
        val count = data.copyOfRange(33, 37).fold(0L) { a, b -> (a shl 8) or (b.toLong() and 0xff) }
        assertEquals(now / 1000, count)
        val cd = WebAuthn.unb64(field(answer, "response", "clientDataJSON"))
        assertTrue(Signature.getInstance("SHA256withECDSA").run { initVerify(pair.public); update(data + sha(cd)); verify(WebAuthn.unb64(field(answer, "response", "signature"))) })
        assertEquals(0, WebAuthn.count(keys[0], now), "a passkey that never counted stays at 0")
        // Brought into a vault that has the login already, the passkeys go onto it.
        val here = Contents(listOf(Item("a", Kind.LOGIN, "webauthn.io", username = "ann", password = "", urls = listOf("https://webauthn.io"))))
        val b = Vault.bring(here, h.items, now)
        assertEquals(1, b.attached); assertEquals(2, b.contents.items.single().passkeys.size)
        assertEquals(1, Vault.bring(b.contents, h.items, now).skipped, "and not twice")
    }
}
