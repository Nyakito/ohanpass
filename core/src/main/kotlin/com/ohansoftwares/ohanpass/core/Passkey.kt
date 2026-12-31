package com.ohansoftwares.ohanpass.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.io.ByteArrayOutputStream
import java.math.BigInteger
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.Signature
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec
import java.security.spec.PKCS8EncodedKeySpec
import java.util.Base64

/**
 * A passkey: a P-256 key pair made for one site and account. The private key is kept (as PKCS#8)
 * inside the sealed vault like any password; the site only ever gets the public half.
 */
@Serializable
data class Passkey(
    /** The credential ID the site knows it by, base64url. */
    val id: String,
    val rpId: String,
    val rpName: String = "",
    /** The site's own handle for the account, base64url. */
    val userId: String,
    val userName: String = "",
    val displayName: String = "",
    /** The private key, PKCS#8, base64url. */
    val key: String,
    val created: Long = 0,
    val used: Long = 0,
    /**
     * The sign count. Passkeys made here stay at 0, as synced passkeys do. One brought in from
     * another app that counted keeps counting up, because a site that saw a count may refuse a lower one.
     */
    val counter: Long = 0,
)

/**
 * WebAuthn for a passkey provider: reads the site's request (the JSON Android passes on) and
 * answers it. Only ES256 keys, "none" attestation and a sign count of 0, as synced passkeys do.
 */
object WebAuthn {
    class Refused(message: String, val invalidState: Boolean = false) : Exception(message)

    class Create(
        val rpId: String, val rpName: String, val userId: String, val userName: String, val displayName: String,
        val challenge: String, val exclude: List<String>,
    )

    class Get(val rpId: String, val challenge: String, val allow: List<String>)

    private val json = Json { ignoreUnknownKeys = true }

    fun b64(b: ByteArray): String = Base64.getUrlEncoder().withoutPadding().encodeToString(b)
    fun unb64(s: String): ByteArray = Base64.getUrlDecoder().decode(s.trim().trimEnd('=').replace('+', '-').replace('/', '_'))

    private fun JsonObject.str(k: String) = (get(k) as? JsonPrimitive)?.takeIf { it.isString }?.content
    private fun ids(o: JsonObject, k: String) = (o[k] as? JsonArray).orEmpty().mapNotNull { (it as? JsonObject)?.str("id") }

    /** A request to make a passkey. [fallbackRp] is the caller's host, for a request that names no rp.id. */
    fun create(request: String, fallbackRp: String?): Create {
        val o = json.parseToJsonElement(request).jsonObject
        val rp = o["rp"]?.jsonObject ?: throw Refused("No site in the request")
        val user = o["user"]?.jsonObject ?: throw Refused("No account in the request")
        val algs = (o["pubKeyCredParams"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonObject)?.get("alg")?.jsonPrimitive?.int }
        if (algs.isNotEmpty() && -7 !in algs) throw Refused("The site doesn't take ES256 keys")
        val rpId = (rp.str("id") ?: fallbackRp)?.lowercase() ?: throw Refused("No site in the request")
        return Create(
            rpId, rp.str("name").orEmpty(), user.str("id") ?: throw Refused("No account in the request"),
            user.str("name").orEmpty(), user.str("displayName").orEmpty(), o.str("challenge") ?: throw Refused("No challenge"),
            ids(o, "excludeCredentials"),
        )
    }

    /** A request to sign in with a passkey. */
    fun get(request: String, fallbackRp: String?): Get {
        val o = json.parseToJsonElement(request).jsonObject
        val rpId = (o.str("rpId") ?: fallbackRp)?.lowercase() ?: throw Refused("No site in the request")
        return Get(rpId, o.str("challenge") ?: throw Refused("No challenge"), ids(o, "allowCredentials"))
    }

    /**
     * Whether a page at [origin] may use passkeys for [rpId]: the same host, or a site it's under
     * (login.example.com may use example.com), never a bare public suffix like co.uk.
     */
    fun allowed(rpId: String, origin: String): Boolean {
        val host = origin.lowercase().removePrefix("https://").substringBefore('/').substringBefore(':')
        if (!origin.lowercase().startsWith("https://") && host != "localhost") return false
        val rp = rpId.lowercase()
        if (host != rp && !host.endsWith(".$rp")) return false
        return rp.length >= Health.site(host).length
    }

    private fun clientData(type: String, challenge: String, origin: String, pkg: String?) = buildJsonObject {
        put("type", type); put("challenge", challenge); put("origin", origin); put("crossOrigin", false)
        if (pkg != null) put("androidPackageName", pkg)
    }.toString().toByteArray()

    private fun sha256(b: ByteArray) = MessageDigest.getInstance("SHA-256").digest(b)

    // Flags: user present, user verified, backup eligible, backed up (it lives in the vault, which you back up), attested data.
    private const val UP = 0x01; private const val UV = 0x04; private const val BE = 0x08; private const val BS = 0x10; private const val AT = 0x40

    /** The count to sign with now: 0 for a passkey that never counted, else past both its last count and the time in seconds. */
    fun count(p: Passkey, now: Long): Long = if (p.counter <= 0) 0 else maxOf(p.counter + 1, now / 1000).coerceAtMost(0xFFFFFFFFL)

    /** Whether [key] (PKCS#8, base64url) is a P-256 private key, the only kind OhanPass signs with. */
    fun usable(key: String): Boolean = runCatching {
        val k = KeyFactory.getInstance("EC").generatePrivate(PKCS8EncodedKeySpec(unb64(key))) as java.security.interfaces.ECPrivateKey
        k.params.curve.field.fieldSize == 256 && k.params.order == P256_ORDER
    }.getOrDefault(false)

    private val P256_ORDER = java.math.BigInteger("FFFFFFFF00000000FFFFFFFFFFFFFFFFBCE6FAADA7179E84F3B9CAC2FC632551", 16)

    private fun authData(rpId: String, verified: Boolean, attested: ByteArray?, count: Long = 0): ByteArray {
        val flags = UP or BE or BS or (if (verified) UV else 0) or (if (attested != null) AT else 0)
        val c = byteArrayOf((count ushr 24).toByte(), (count ushr 16).toByte(), (count ushr 8).toByte(), count.toByte())
        return sha256(rpId.toByteArray()) + byteArrayOf(flags.toByte()) + c + (attested ?: ByteArray(0))
    }

    private fun coord(n: BigInteger): ByteArray {
        val b = n.toByteArray()
        return when {
            b.size == 32 -> b
            b.size > 32 -> b.copyOfRange(b.size - 32, b.size)
            else -> ByteArray(32 - b.size) + b
        }
    }

    /** The public key as COSE: EC2, ES256, P-256, x, y. */
    private fun cose(k: ECPublicKey): ByteArray = Cbor().apply {
        map(5); int(1); int(2); int(3); int(-7); int(-1); int(1)
        int(-2); bytes(coord(k.w.affineX)); int(-3); bytes(coord(k.w.affineY))
    }.out()

    class Made(val passkey: Passkey, val response: String)

    /** Makes the passkey and the answer for the site, for a page or app at [origin]. Nothing is signed: "none" attestation. */
    fun make(r: Create, origin: String, pkg: String?, verified: Boolean, now: Long): Made {
        val pair = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()
        val pub = pair.public as ECPublicKey
        val id = randomBytes(16)
        val attested = ByteArray(16) + byteArrayOf((id.size shr 8).toByte(), id.size.toByte()) + id + cose(pub)
        val data = authData(r.rpId, verified, attested)
        val attestation = Cbor().apply { map(3); text("fmt"); text("none"); text("attStmt"); map(0); text("authData"); bytes(data) }.out()
        val client = clientData("webauthn.create", r.challenge, origin, pkg)
        val passkey = Passkey(b64(id), r.rpId, r.rpName, r.userId, r.userName, r.displayName, b64(pair.private.encoded), now, 0)
        val response = buildJsonObject {
            put("id", passkey.id); put("rawId", passkey.id); put("type", "public-key"); put("authenticatorAttachment", "platform")
            putJsonObject("response") {
                put("clientDataJSON", b64(client)); put("attestationObject", b64(attestation)); put("authenticatorData", b64(data))
                put("publicKey", b64(pub.encoded)); put("publicKeyAlgorithm", -7)
                putJsonArray("transports") { add(JsonPrimitive("internal")) }
            }
            putJsonObject("clientExtensionResults") { putJsonObject("credProps") { put("rk", true) } }
        }.toString()
        return Made(passkey, response)
    }

    /**
     * Signs in: signs the site's challenge with the passkey's private key. A browser makes its own
     * client data and sends its hash ([clientDataHash]); that's believed only for a web [origin],
     * which comes from a browser whose certificate was checked. For an app the hash is ignored and
     * the client data is built here, naming the app's own origin, so an app can't pass off a
     * hash that claims to be some website.
     */
    fun sign(p: Passkey, r: Get, origin: String, pkg: String?, clientDataHash: ByteArray?, verified: Boolean, now: Long = System.currentTimeMillis()): String {
        val data = authData(p.rpId, verified, null, count(p, now))
        val client = clientData("webauthn.get", r.challenge, origin, pkg)
        val key = KeyFactory.getInstance("EC").generatePrivate(PKCS8EncodedKeySpec(unb64(p.key)))
        val hash = clientDataHash?.takeIf { origin.startsWith("https://") } ?: sha256(client)
        val sig = Signature.getInstance("SHA256withECDSA").run { initSign(key); update(data + hash); sign() }
        return buildJsonObject {
            put("id", p.id); put("rawId", p.id); put("type", "public-key"); put("authenticatorAttachment", "platform")
            putJsonObject("response") {
                put("clientDataJSON", b64(client)); put("authenticatorData", b64(data)); put("signature", b64(sig)); put("userHandle", p.userId)
            }
            putJsonObject("clientExtensionResults") {}
        }.toString()
    }

    /** The passkeys in the vault for a request: this site's, and only those it names if it names any. */
    fun find(c: Contents, r: Get): List<Pair<Item, Passkey>> =
        Vault.shelf(c).flatMap { i -> i.passkeys.map { i to it } }
            .filter { (_, p) -> p.rpId.equals(r.rpId, true) && (r.allow.isEmpty() || p.id in r.allow) }
            .sortedByDescending { (_, p) -> maxOf(p.used, p.created) }

    /** Whether the vault already has one of the passkeys the site asks not to make again. */
    fun exists(c: Contents, r: Create): Boolean =
        r.exclude.isNotEmpty() && c.items.filter { !it.inTrash }.any { i -> i.passkeys.any { it.rpId.equals(r.rpId, true) && it.id in r.exclude } }

    /** The login a new passkey goes on: one for this site with the same user name, if there is one. */
    fun home(c: Contents, r: Create): Item? {
        val site = Health.site(r.rpId)
        return Vault.shelf(c).filter { it.kind == Kind.LOGIN }
            .filter { l -> l.urls.any { !it.startsWith(Fill.APP) && Health.site(host(it)) == site } }
            .firstOrNull { it.username.isNotEmpty() && it.username.equals(r.userName, true) }
    }
}

/** Just enough CBOR (RFC 8949) for an attestation and a COSE key. */
private class Cbor {
    private val b = ByteArrayOutputStream()
    private fun head(major: Int, n: Long) {
        val m = major shl 5
        when {
            n < 24 -> b.write(m or n.toInt())
            n < 0x100 -> { b.write(m or 24); b.write(n.toInt()) }
            n < 0x10000 -> { b.write(m or 25); b.write((n shr 8).toInt()); b.write(n.toInt() and 0xff) }
            else -> { b.write(m or 26); for (s in 24 downTo 0 step 8) b.write(((n shr s) and 0xff).toInt()) }
        }
    }
    fun int(n: Int) = if (n >= 0) head(0, n.toLong()) else head(1, (-1L - n))
    fun bytes(x: ByteArray) { head(2, x.size.toLong()); b.write(x) }
    fun text(s: String) { val x = s.toByteArray(); head(3, x.size.toLong()); b.write(x) }
    fun map(n: Int) = head(5, n.toLong())
    fun out(): ByteArray = b.toByteArray()
}
