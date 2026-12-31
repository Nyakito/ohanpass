package com.ohansoftwares.ohanpass.core

import kotlinx.serialization.Serializable

@Serializable
enum class Kind(val label: String) { LOGIN("Login"), CARD("Card"), NOTE("Note"), WIFI("Wi-Fi"), CODE("2FA code"), ADDRESS("Address") }

/** An extra field you add yourself, such as a PIN or a security answer. */
@Serializable
data class Extra(val name: String, val value: String, val secret: Boolean = false)

/** Where you live or get things sent, with the name, phone and email a checkout asks for. */
@Serializable
data class Address(
    val name: String = "",
    val company: String = "",
    /** The street lines, one per line: house and street, then flat or building. */
    val street: String = "",
    val city: String = "",
    /** State, county or province. */
    val region: String = "",
    val postcode: String = "",
    val country: String = "",
    val phone: String = "",
    val email: String = "",
) {
    val lines get() = street.lines().map(String::trim).filter(String::isNotEmpty)
    /** "Amani Otieno" → "Amani"; the family name is the last word. */
    val given get() = name.trim().substringBeforeLast(' ', name.trim())
    val family get() = name.trim().let { if (' ' in it) it.substringAfterLast(' ') else "" }
    /** One line for a list: "12 Kenyatta Ave, Nairobi". */
    val short get() = (lines.take(1) + listOf(city).filter(String::isNotBlank)).joinToString(", ")
    /** The whole address as it goes on an envelope. */
    val written get() = (listOf(name, company) + lines + listOf(listOf(city, region, postcode).filter(String::isNotBlank).joinToString(" "), country))
        .map(String::trim).filter(String::isNotEmpty).joinToString("\n")
}

/** A password that was replaced, and when. */
@Serializable
data class OldPassword(val password: String, val until: Long)

/**
 * One thing in the vault. Every kind uses [title], [note], [extras] and [tags];
 * the rest belongs to one kind (a Wi-Fi network keeps its password in [password]).
 * A login can carry its site's 2FA code in [otp]; a [Kind.CODE] item is a code kept on its own.
 */
@Serializable
data class Item(
    val id: String,
    val kind: Kind,
    val title: String,
    val username: String = "",
    val password: String = "",
    val urls: List<String> = emptyList(),
    val cardName: String = "",
    val cardNumber: String = "",
    val cardExpiry: String = "",
    val cardCode: String = "",
    val cardPin: String = "",
    val ssid: String = "",
    val wifiSecurity: Wifi.Security = Wifi.Security.WPA,
    val hiddenNetwork: Boolean = false,
    val note: String = "",
    val extras: List<Extra> = emptyList(),
    val tags: List<String> = emptyList(),
    val favourite: Boolean = false,
    val created: Long = 0,
    val modified: Long = 0,
    /** When it was last copied from or opened, for "Recently used". */
    val used: Long = 0,
    /** When it went to the trash, or 0. */
    val trashed: Long = 0,
    val history: List<OldPassword> = emptyList(),
    val otp: Otp? = null,
    /** A login's passkeys: sign-ins with a key that never leaves the vault, instead of a password. */
    val passkeys: List<Passkey> = emptyList(),
    /** An [Kind.ADDRESS] item's address. */
    val address: Address? = null,
) {
    val inTrash get() = trashed > 0

    /** What a row shows under the title. */
    val subtitle: String get() = when (kind) {
        Kind.LOGIN -> username.ifBlank { urls.firstOrNull()?.let(::host).orEmpty() }
        Kind.CARD -> Card.masked(cardNumber).ifBlank { cardName }
        Kind.NOTE -> note.lineSequence().firstOrNull { it.isNotBlank() }?.trim().orEmpty()
        Kind.WIFI -> ssid
        Kind.CODE -> otp?.account.orEmpty()
        Kind.ADDRESS -> address?.short.orEmpty().ifBlank { address?.name.orEmpty() }
    }

    /** The one secret a row's copy button copies. */
    val mainSecret: String get() = when (kind) {
        Kind.LOGIN, Kind.WIFI -> password
        Kind.CARD -> Card.digits(cardNumber)
        Kind.NOTE -> note
        Kind.CODE -> ""
        Kind.ADDRESS -> address?.written.orEmpty()
    }

    /** Saves an edit, keeping the replaced password in the history. */
    fun edited(new: Item, now: Long): Item {
        val changed = kind != Kind.NOTE && kind != Kind.CODE && kind != Kind.ADDRESS && password.isNotEmpty() && new.password != password
        val history = if (changed) (listOf(OldPassword(password, now)) + history).take(MAX_HISTORY) else history
        return new.copy(id = id, created = created, modified = stamp(now), used = used, trashed = trashed, history = history)
    }

    /**
     * When a change made now counts as made: never before the last change this phone has seen,
     * so an edit here beats what came from a phone whose clock runs ahead.
     */
    fun stamp(now: Long) = maxOf(now, modified + 1)

    companion object {
        const val MAX_HISTORY = 20
        fun newId(): String = randomBytes(12).joinToString("") { "%02x".format(it) }
    }
}

/** The host of a web address, without "www.": "https://www.github.com/login" → "github.com". */
fun host(url: String): String {
    val s = url.trim().substringAfter("://").substringBefore('/').substringBefore('?').substringBefore('#').substringAfterLast('@').substringBefore(':')
    return s.removePrefix("www.").lowercase()
}

/** A web address that opens in a browser: "github.com" → "https://github.com". */
fun openable(url: String): String = url.trim().let { if (it.contains("://")) it else "https://$it" }

/** One or two letters for a tile: "GitHub" → "G", "Bank of Kenya" → "BK". */
fun monogram(title: String): String {
    val words = title.trim().split(Regex("[\\s._-]+")).filter { it.isNotEmpty() && it.first().isLetterOrDigit() }
    val skip = setOf("of", "the", "and", "&")
    val main = words.filter { it.lowercase() !in skip }.ifEmpty { words }
    return when {
        main.isEmpty() -> "?"
        main.size == 1 -> main[0].first().uppercase()
        else -> "${main[0].first()}${main[1].first()}".uppercase()
    }
}
