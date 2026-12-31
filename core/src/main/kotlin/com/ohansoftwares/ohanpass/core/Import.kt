package com.ohansoftwares.ohanpass.core

import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import org.bouncycastle.crypto.generators.SCrypt

/** What a file from another app held, ready to go into the vault. [skipped] couldn't be brought over. */
data class Haul(val source: String, val items: List<Item>, val skipped: Int = 0)

/** The file is sealed with a password: ask for it and read again. */
class NeedsPassword(val source: String) : Exception("$source export with a password")

class CantImport(message: String) : Exception(message)

/**
 * Reads exports from other apps. Codes: Aegis (plain or with a password), 2FAS (plain or with a
 * password), Proton Authenticator (plain or with a password), Google Authenticator's transfer codes (see [Migration]) and any list of `otpauth://`
 * links. Passwords: Bitwarden's JSON, and CSV files from Chrome, Bitwarden, 1Password, Proton Pass
 * and most others, matched by their column names.
 */
object Import {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    fun read(bytes: ByteArray, password: String? = null): Haul {
        val text = bytes.decodeToString().removePrefix("﻿")
        val t = text.trimStart()
        if (Share.isShare(t)) return share(t, password)
        if (t.startsWith("{") || t.startsWith("[")) {
            val root = runCatching { json.parseToJsonElement(t) }.getOrNull() as? JsonObject ?: throw CantImport("That file isn't one OhanPass can read")
            return when {
                "header" in root && "db" in root -> aegis(root, password)
                "schemaVersion" in root && ("services" in root || "servicesEncrypted" in root) -> twoFas(root, password)
                root.bool("encrypted") == true -> throw CantImport("This Bitwarden export has a password. Export again as .json without one.")
                "items" in root -> bitwarden(root)
                // Proton Authenticator: {"version":1,"entries":[…]}, or with a password {"version":1,"salt":…,"content":…}.
                "version" in root && ("entries" in root || ("salt" in root && "content" in root)) -> proton(root, password)
                else -> throw CantImport("That file isn't one OhanPass can read")
            }
        }
        if (Regex("otpauth(-migration)?://", RegexOption.IGNORE_CASE).containsMatchIn(t.take(4096)) && !looksLikeCsvHeader(t)) return links(t)
        if (looksLikeCsvHeader(t)) return csv(t)
        throw CantImport("That file isn't one OhanPass can read")
    }

    /** An item someone shared: it opens with the words they gave you. */
    private fun share(text: String, words: String?): Haul {
        if (words == null) throw NeedsPassword(Share.SOURCE)
        val w = Share.read(words) ?: throw WrongKey()
        val item = try { Share.open(text, w, System.currentTimeMillis()) } catch (e: Share.Expired) {
            throw CantImport("This share expired on " + java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM).format(java.util.Date(e.at)) + ". Ask for a new one.")
        }
        return Haul(Share.SOURCE, listOf(item))
    }

    // ---------- Codes ----------

    fun code(otp: Otp, note: String = "", favourite: Boolean = false, tags: List<String> = emptyList()) =
        Item(Item.newId(), Kind.CODE, otp.name, otp = otp, note = note, favourite = favourite, tags = tags)

    /** One `otpauth://` link per line, as Aegis, 2FAS and others write plain-text exports. */
    private fun links(text: String): Haul {
        val items = mutableListOf<Item>(); var skipped = 0
        for (line in text.lineSequence().map(String::trim).filter { it.isNotEmpty() }) {
            if (Migration.isMigration(line)) {
                val b = Migration.read(line)
                if (b == null) skipped++ else { items += b.codes.map { code(it) }; skipped += b.skipped }
            } else if (line.startsWith("otpauth://", true)) {
                Otp.fromUri(line)?.let { items += code(it) } ?: skipped++
            }
        }
        if (items.isEmpty()) throw CantImport("No codes in that file")
        return Haul("Links", items, skipped)
    }

    /** Aegis: docs/vault.md in its repository. The password slots use scrypt; the database is AES-256-GCM. */
    private fun aegis(root: JsonObject, password: String?): Haul {
        val header = root["header"] as? JsonObject
        val slots = header?.get("slots") as? JsonArray
        val db: JsonObject = when (val d = root["db"]) {
            is JsonObject -> d
            is JsonPrimitive -> {
                if (password == null) throw NeedsPassword("Aegis")
                val params = header?.obj("params") ?: throw CantImport("This Aegis file is damaged")
                val master = slots.orEmpty().map { it.jsonObject }.filter { it.int("type") == 1 }.firstNotNullOfOrNull { s ->
                    runCatching {
                        val k = SCrypt.generate(password.toByteArray(), hex(s.str("salt")), s.int("n") ?: 32768, s.int("r") ?: 8, s.int("p") ?: 1, 32)
                        val kp = s.obj("key_params")!!
                        gcm(k, hex(kp.str("nonce")), hex(s.str("key")) + hex(kp.str("tag")))
                    }.getOrNull()
                } ?: throw WrongKey()
                val plain = gcm(master, hex(params.str("nonce")), Base64.getDecoder().decode(d.content) + hex(params.str("tag")))
                master.wipe()
                json.parseToJsonElement(plain.decodeToString()).jsonObject
            }
            else -> throw CantImport("This Aegis file is damaged")
        }
        val groups = (db["groups"] as? JsonArray).orEmpty().map { it.jsonObject }.associate { it.str("uuid") to it.str("name") }
        val items = mutableListOf<Item>(); var skipped = 0
        for (e in (db["entries"] as? JsonArray).orEmpty().map { it.jsonObject }) {
            val info = e.obj("info") ?: run { skipped++; continue }
            val type = when (e.str("type").lowercase()) { "totp" -> OtpType.TOTP; "hotp" -> OtpType.HOTP; "steam" -> OtpType.STEAM; else -> null }
            val algo = algo(info.str("algo"))
            val secret = Base32.clean(info.str("secret"))
            if (type == null || algo == null || secret == null) { skipped++; continue }
            val otp = Otp(secret, type, algo, info.int("digits") ?: 6, info.int("period") ?: 30, info.long("counter") ?: 0, e.str("issuer").trim(), e.str("name").trim())
            if (!otp.valid) { skipped++; continue }
            val tags = (e["groups"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.let(groups::get) }.filter(String::isNotBlank)
            items += code(otp, e.str("note"), e.bool("favorite") == true, tags)
        }
        return Haul("Aegis", items, skipped)
    }

    /** 2FAS (.2fas): services in the clear, or `servicesEncrypted` as "data:salt:iv" in Base64, PBKDF2-SHA256 and AES-GCM. */
    private fun twoFas(root: JsonObject, password: String?): Haul {
        val services: JsonArray = (root["services"] as? JsonArray)?.takeIf { it.isNotEmpty() || root["servicesEncrypted"] == null }
            ?: run {
                val sealed = root.str("servicesEncrypted").ifEmpty { throw CantImport("No codes in that file") }
                if (password == null) throw NeedsPassword("2FAS")
                val p = sealed.split(':')
                if (p.size < 3) throw CantImport("This 2FAS file is damaged")
                val d = Base64.getDecoder()
                val key = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                    .generateSecret(PBEKeySpec(password.toCharArray(), d.decode(p[1]), 10_000, 256)).encoded
                val plain = gcm(key, d.decode(p[2]), d.decode(p[0]))
                key.wipe()
                json.parseToJsonElement(plain.decodeToString()).jsonArray
            }
        val items = mutableListOf<Item>(); var skipped = 0
        for (s in services.map { it.jsonObject }) {
            val o = s.obj("otp") ?: JsonObject(emptyMap())
            val type = when (o.str("tokenType").uppercase()) { "", "TOTP" -> OtpType.TOTP; "HOTP" -> OtpType.HOTP; "STEAM" -> OtpType.STEAM; else -> null }
            val algo = algo(o.str("algorithm"))
            val secret = Base32.clean(s.str("secret"))
            if (type == null || algo == null || secret == null) { skipped++; continue }
            val otp = Otp(secret, type, algo, o.int("digits") ?: 6, o.int("period") ?: 30, o.long("counter") ?: 0,
                s.str("name").trim().ifEmpty { o.str("issuer").trim() }, o.str("account").trim())
            if (otp.valid) items += code(otp) else skipped++
        }
        return Haul("2FAS", items, skipped)
    }

    /**
     * Proton Authenticator's export (proton-pass-common, proton-authenticator/src/entry). Each entry
     * holds an `otpauth://` or `steam://` link, a name and a note. With a password, the list is
     * sealed with AES-256-GCM (the 12-byte nonce first) under an Argon2id key: 19 MiB, 2 passes, 1 lane.
     */
    private fun proton(root: JsonObject, password: String?): Haul {
        val list = if ("entries" in root) root else {
            if (password == null) throw NeedsPassword("Proton Authenticator")
            val salt = Base64.getDecoder().decode(root.str("salt"))
            val data = Base64.getDecoder().decode(root.str("content"))
            if (salt.size != 16 || data.size < 28) throw CantImport("This Proton Authenticator file is damaged")
            val key = argon2id(password.toByteArray(), salt, 19 * 1024, 2, 1, 32)
            val plain = try {
                Cipher.getInstance("AES/GCM/NoPadding").run {
                    init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, data, 0, 12))
                    updateAAD("proton.authenticator.export.v1".toByteArray())
                    doFinal(data, 12, data.size - 12)
                }
            } catch (e: javax.crypto.AEADBadTagException) { throw WrongKey() } finally { key.fill(0) }
            runCatching { json.parseToJsonElement(plain.decodeToString()) as JsonObject }.getOrNull() ?: throw CantImport("This Proton Authenticator file is damaged")
        }
        val items = mutableListOf<Item>(); var skipped = 0
        for (e in (list["entries"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }) {
            val c = e.obj("content") ?: JsonObject(emptyMap())
            val name = c.str("name").trim()
            var otp = Otp.parse(c.str("uri"), issuer = if (c.str("entry_type").equals("Steam", true)) name else "")
            if (otp == null) { skipped++; continue }
            // A code with no issuer of its own goes by the name it had in Proton.
            if (otp.issuer.isBlank() && name.isNotEmpty() && !name.equals(otp.account, true)) otp = otp.copy(issuer = name)
            items += code(otp, note = e.str("note"))
        }
        if (items.isEmpty() && skipped == 0) throw CantImport("No codes in that file")
        return Haul("Proton Authenticator", items, skipped)
    }

    // ---------- Passwords ----------

    /** Bitwarden's unencrypted JSON export: logins (with their codes and passkeys), notes, cards and identities. */
    private fun bitwarden(root: JsonObject): Haul {
        val folders = (root["folders"] as? JsonArray).orEmpty().map { it.jsonObject }.associate { it.str("id") to it.str("name") }
        val items = mutableListOf<Item>(); var skipped = 0
        for (b in (root["items"] as? JsonArray).orEmpty().map { it.jsonObject }) {
            val tags = listOfNotNull(folders[b.str("folderId")]?.takeIf(String::isNotBlank))
            val extras = (b["fields"] as? JsonArray).orEmpty().map { it.jsonObject }.map { Extra(it.str("name"), it.str("value"), secret = it.int("type") == 1) }
                .filter { it.name.isNotBlank() || it.value.isNotBlank() }
            val base = Item(Item.newId(), Kind.NOTE, b.str("name").trim(), note = b.str("notes"), favourite = b.bool("favorite") == true, tags = tags, extras = extras)
            items += when (b.int("type")) {
                1 -> {
                    val l = b.obj("login") ?: JsonObject(emptyMap())
                    val urls = (l["uris"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonObject)?.str("uri")?.trim()?.takeIf(String::isNotEmpty) }
                    val keys = (l["fido2Credentials"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonObject)?.let(::bitwardenKey) }
                    login(base, l.str("username"), l.str("password"), urls, l.str("totp")).copy(passkeys = keys)
                }
                2 -> base
                3 -> {
                    val c = b.obj("card") ?: JsonObject(emptyMap())
                    val m = c.str("expMonth").padStart(2, '0'); val y = c.str("expYear").takeLast(2)
                    base.copy(kind = Kind.CARD, cardName = c.str("cardholderName").uppercase(), cardNumber = Card.digits(c.str("number")),
                        cardExpiry = if (c.str("expMonth").isNotBlank() && y.isNotBlank()) "$m/$y" else "", cardCode = c.str("code"))
                }
                4 -> {
                    val d = b.obj("identity") ?: JsonObject(emptyMap())
                    val name = listOf("firstName", "middleName", "lastName").map { d.str(it) }.filter(String::isNotBlank).joinToString(" ")
                    // What isn't an address stays with it, hidden like a password.
                    val ids = listOf("ssn" to "National ID", "passportNumber" to "Passport", "licenseNumber" to "Licence", "username" to "Username")
                        .mapNotNull { (k, label) -> d.str(k).takeIf(String::isNotBlank)?.let { Extra(label, it, secret = k != "username") } }
                    base.copy(kind = Kind.ADDRESS, extras = base.extras + ids, address = Address(
                        name = name, company = d.str("company"),
                        street = listOf("address1", "address2", "address3").map { d.str(it) }.filter(String::isNotBlank).joinToString("\n"),
                        city = d.str("city"), region = d.str("state"), postcode = d.str("postalCode"), country = d.str("country"),
                        phone = d.str("phone"), email = d.str("email"),
                    ))
                }
                else -> { skipped++; continue }
            }
        }
        return Haul("Bitwarden", items.map(::titled), skipped)
    }

    /**
     * A Bitwarden passkey. Its ID is a UUID written as text, or "b64." and the ID in base64url;
     * the key is PKCS#8 and the user handle base64url. Only P-256 keys come in.
     */
    private fun bitwardenKey(k: JsonObject): Passkey? {
        val raw = k.str("credentialId").trim()
        val id = when {
            raw.startsWith("b64.") -> runCatching { WebAuthn.b64(WebAuthn.unb64(raw.removePrefix("b64."))) }.getOrNull()
            UUID.matches(raw) -> WebAuthn.b64(hex(raw.replace("-", "")))
            else -> null
        } ?: return null
        val key = runCatching { WebAuthn.b64(WebAuthn.unb64(k.str("keyValue"))) }.getOrNull() ?: return null
        if (!WebAuthn.usable(key) || k.str("rpId").isBlank()) return null
        val user = runCatching { WebAuthn.b64(WebAuthn.unb64(k.str("userHandle"))) }.getOrDefault("")
        return Passkey(
            id = id, rpId = k.str("rpId").trim(), rpName = k.str("rpName"), userId = user, userName = k.str("userName"),
            displayName = k.str("userDisplayName"), key = key,
            created = runCatching { java.time.Instant.parse(k.str("creationDate")).toEpochMilli() }.getOrDefault(0),
            counter = k.str("counter").toLongOrNull()?.coerceAtLeast(0) ?: 0,
        )
    }

    private val UUID = Regex("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$")

    private val COLUMNS = mapOf(
        "title" to listOf("name", "title"),
        "url" to listOf("url", "login_uri", "website", "uri", "urls", "web site", "login url"),
        "username" to listOf("username", "login_username", "user name", "login", "user"),
        "email" to listOf("email", "e-mail"),
        "password" to listOf("password", "login_password"),
        "note" to listOf("note", "notes", "extra", "comments"),
        "totp" to listOf("totp", "login_totp", "otpauth", "otp", "one-time password", "2fa", "otp secret"),
        "favourite" to listOf("favorite", "favourite"),
        "tags" to listOf("tags"),
        "archived" to listOf("archived"),
        "folder" to listOf("folder", "grouping", "group"),
        "type" to listOf("type"),
        "fields" to listOf("fields"),
    )

    private fun looksLikeCsvHeader(text: String): Boolean {
        val first = Csv.read(text.lineSequence().firstOrNull().orEmpty()).firstOrNull().orEmpty().map { it.trim().lowercase() }
        return first.any { it in COLUMNS.getValue("password") || it in COLUMNS.getValue("totp") } && first.any { it in COLUMNS.getValue("title") || it in COLUMNS.getValue("url") }
    }

    /** Any password CSV, read by its column names. */
    private fun csv(text: String): Haul {
        val rows = Csv.read(text)
        val head = rows.first().map { it.trim().lowercase() }
        fun col(k: String) = COLUMNS.getValue(k).map(head::indexOf).firstOrNull { it >= 0 }
        val at = COLUMNS.keys.associateWith(::col)
        val items = mutableListOf<Item>(); var skipped = 0
        for (r in rows.drop(1)) {
            fun v(k: String) = at[k]?.let(r::getOrNull)?.trim().orEmpty()
            val type = v("type").lowercase()
            // 1Password's archive isn't a trash: archived items come in, tagged so they can be found.
            val archived = if (v("archived").equals("true", true) || v("archived") == "1") listOf("Archived") else emptyList()
            val tags = (v("tags").split(',', ';').map { it.trim() } + v("folder").replace('\\', '/').substringAfterLast('/').trim() + archived).filter(String::isNotEmpty).distinct()
            val extras = v("fields").lines().mapNotNull { l -> l.indexOf(": ").takeIf { it > 0 }?.let { Extra(l.substring(0, it), l.substring(it + 2)) } }
            val base = Item(Item.newId(), Kind.NOTE, v("title"), note = v("note"), favourite = v("favourite").let { it == "1" || it.equals("true", true) }, tags = tags, extras = extras)
            when {
                type == "note" || type == "securenote" || type == "secure note" -> if (base.title.isBlank() && base.note.isBlank()) skipped++ else items += base
                type.isEmpty() || type == "login" -> {
                    val urls = v("url").split(',', '\n').map(String::trim).filter(String::isNotEmpty)
                    val user = v("username").ifEmpty { v("email") }
                    if (user.isEmpty() && v("password").isEmpty() && v("totp").isEmpty()) {
                        // With no type column (1Password's CSV), a row with only a note is a note.
                        if (type.isEmpty() && base.note.isNotBlank()) items += base else skipped++
                        continue
                    }
                    items += login(base, user, v("password"), urls, v("totp"))
                }
                else -> skipped++
            }
        }
        val source = when {
            "login_uri" in head -> "Bitwarden"
            "otpauth" in head -> "1Password"
            "vault" in head && "email" in head -> "Proton Pass"
            head.take(5) == listOf("name", "url", "username", "password", "note") -> "Chrome"
            else -> "CSV"
        }
        return Haul(source, items.map(::titled), skipped)
    }

    private fun login(base: Item, user: String, password: String, urls: List<String>, totp: String): Item {
        val otp = totp.takeIf(String::isNotBlank)?.let { Otp.parse(it) }?.let { o ->
            o.copy(issuer = o.issuer.ifBlank { base.title.ifBlank { urls.firstOrNull()?.let(::host).orEmpty() } }, account = o.account.ifBlank { user })
        }
        // A code that couldn't be read is kept in the note rather than lost.
        val note = if (totp.isNotBlank() && otp == null) listOf(base.note, "2FA: $totp").filter(String::isNotBlank).joinToString("\n") else base.note
        return base.copy(kind = Kind.LOGIN, username = user, password = password, urls = urls, otp = otp, note = note)
    }

    /** An item with no name gets its site's. */
    private fun titled(i: Item) = if (i.title.isNotBlank()) i else i.copy(title = i.urls.firstOrNull()?.let(::host)?.ifEmpty { null } ?: i.username.ifBlank { i.kind.label })

    // ---------- Helpers ----------

    private fun algo(s: String) = when (s.uppercase().replace("-", "")) { "", "SHA1" -> Algo.SHA1; "SHA256" -> Algo.SHA256; "SHA512" -> Algo.SHA512; else -> null }

    private fun gcm(key: ByteArray, nonce: ByteArray, data: ByteArray): ByteArray =
        try {
            Cipher.getInstance("AES/GCM/NoPadding").run { init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, nonce)); doFinal(data) }
        } catch (e: javax.crypto.AEADBadTagException) { throw WrongKey() }

    private fun hex(s: String): ByteArray = ByteArray(s.length / 2) { s.substring(it * 2, it * 2 + 2).toInt(16).toByte() }

    private fun JsonArray?.orEmpty(): List<JsonElement> = this ?: emptyList()
    private fun JsonObject.str(k: String): String = (this[k] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.contentOrNull.orEmpty()
    private fun JsonObject.int(k: String): Int? = (this[k] as? JsonPrimitive)?.intOrNull
    private fun JsonObject.long(k: String): Long? = (this[k] as? JsonPrimitive)?.longOrNull
    private fun JsonObject.bool(k: String): Boolean? = (this[k] as? JsonPrimitive)?.booleanOrNull
    private fun JsonObject.obj(k: String): JsonObject? = this[k] as? JsonObject
}
