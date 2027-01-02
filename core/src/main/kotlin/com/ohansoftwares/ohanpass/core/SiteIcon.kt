package com.ohansoftwares.ohanpass.core

import java.net.URI
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Which websites get an icon, and where on a site to find it. Icons come straight from each
 * site over HTTPS, only when you turn them on; no icon service is asked, so nobody else learns
 * which sites you use.
 */
object SiteIcon {
    /** The sites a vault's logins and codes are for: "accounts.google.com" and "google.com" are one site. */
    fun sites(c: Contents): Set<String> = Vault.shelf(c).mapNotNull(::site).toSet()

    /** The app a login is for, from its `androidapp://` address, if it has one. */
    fun app(i: Item): String? = i.urls.firstOrNull { it.startsWith(Fill.APP) }?.removePrefix(Fill.APP)?.trim()?.takeIf(String::isNotEmpty)

    /**
     * The site an item's icon comes from: a login's first web address, or for a 2FA code (and a
     * login with only a code) the site its issuer names.
     */
    fun site(i: Item, guess: Boolean = true): String? = when (i.kind) {
        Kind.LOGIN -> i.urls.firstOrNull { !it.startsWith(Fill.APP) }?.let { Health.site(host(it)) }?.takeIf(::public)
            ?: if (app(i) == null) i.otp?.let { issuer(it.issuer.ifBlank { i.title }, guess) } else null
        Kind.CODE -> if (i.otp?.type == OtpType.STEAM) "steampowered.com" else issuer(i.otp?.issuer?.ifBlank { null } ?: i.title, guess)
        else -> null
    }

    /**
     * The site a code's issuer is: "accounts.google.com" as written, a name OhanPass knows
     * ("Google", "Steam", "Proton Mail"), or a one-word name as a .com ("Discord" → discord.com).
     * Null when it can't tell, and the code keeps its letters.
     */
    fun issuer(name: String, guess: Boolean = true): String? {
        val n = name.trim().lowercase()
        if (n.isEmpty()) return null
        if (' ' !in n && '.' in n) return Health.site(host(n)).takeIf(::public)
        val words = n.split(Regex("[^a-z0-9]+")).filter(String::isNotEmpty)
        if (words.isEmpty()) return null
        val all = words.joinToString("")
        // Words that say what kind of thing it is, not whose: "Google Account", "Proton Mail".
        val own = words.filterNot { it in GENERIC }
        // The whole name first, then each word on its own: "My Steam", "Work GitHub".
        // A word alone counts only when it's surely a name, not an everyday word ("Wise Owl Bank").
        val alone = own.filter { it.length >= 5 && it !in WORDS }
        for (k in (listOf(all, own.joinToString("")) + alone).filter(String::isNotEmpty).distinct()) {
            ALIASES[k]?.let { return it }
            Health.TWO_FA.firstOrNull { it.substringBefore('.') == k }?.let { return Health.site(it) }
        }
        // Icons may guess a one-word name as a .com; autofill must not, so a wrong guess can't hand a code to an unrelated site.
        return if (guess && words.size == 1 && all.length >= 3 && all.any(Char::isLetter)) "$all.com" else null
    }

    private val WORDS = setOf("crypto", "slack", "gemini", "kraken", "notion", "patreon", "trello", "asana", "heroku", "booking", "shopify")

    private val GENERIC = setOf("account", "accounts", "mail", "email", "login", "sign", "signin", "id", "inc", "llc", "ltd", "the", "app", "2fa", "mfa", "auth", "authenticator")

    /** Names whose site isn't simply the name: the rest are found in [Health]'s list. */
    private val ALIASES = mapOf(
        "steam" to "steampowered.com", "proton" to "proton.me", "protonmail" to "proton.me", "protonpass" to "proton.me",
        "protonvpn" to "proton.me", "twitter" to "x.com", "x" to "x.com", "aws" to "amazon.com", "amazonwebservices" to "amazon.com",
        "gmail" to "google.com", "youtube" to "youtube.com", "battlenet" to "battle.net", "psn" to "playstation.com",
        "playstationnetwork" to "playstation.com", "electronicarts" to "ea.com", "zoom" to "zoom.us", "notion" to "notion.so",
        "twitch" to "twitch.tv", "mega" to "mega.nz", "tutanota" to "tuta.com", "tuta" to "tuta.com", "microsoftaccount" to "microsoft.com",
        "outlook" to "microsoft.com", "hotmail" to "microsoft.com", "xbox" to "xbox.com", "epic" to "epicgames.com",
        "1password" to "1password.com", "digitalocean" to "digitalocean.com", "cloudflare" to "cloudflare.com",
    )

    /**
     * A name on the open internet: with a dot, letters in it, not an address on a home or office
     * network. Asking a router or a printer for an icon would tell it nothing useful and could reach a device you didn't mean to.
     */
    fun public(site: String): Boolean {
        val s = site.lowercase().trim()
        if (s.isEmpty() || '.' !in s || s.endsWith(".local") || s.endsWith(".lan") || s.endsWith(".home") || s.endsWith(".internal") || s == "localhost") return false
        if (s.all { it.isDigit() || it == '.' } || ':' in s) return false
        return Regex("^[a-z0-9.-]+$").matches(s) && s.any(Char::isLetter)
    }

    /**
     * Icons a page names, best first: Apple touch icons (large, made for a home screen), then
     * others by size. SVG is left out: Android can't draw it from a file. Only HTTPS addresses.
     */
    fun links(html: String, page: String): List<String> {
        data class Found(val url: String, val score: Int)
        val base = runCatching { URI(page) }.getOrNull() ?: return emptyList()
        val found = Regex("<link\\b[^>]*>", RegexOption.IGNORE_CASE).findAll(html.take(256 * 1024)).mapNotNull { m ->
            val tag = m.value
            fun attr(name: String) = Regex("\\b$name\\s*=\\s*(\"([^\"]*)\"|'([^']*)'|([^\\s>]+))", RegexOption.IGNORE_CASE).find(tag)
                ?.groupValues?.let { g -> g[2].ifEmpty { g[3] }.ifEmpty { g[4] } }?.trim()
            val rel = attr("rel")?.lowercase() ?: return@mapNotNull null
            if ("icon" !in rel.split(' ') && "apple-touch-icon" !in rel && "apple-touch-icon-precomposed" !in rel) return@mapNotNull null
            val href = attr("href")?.takeIf(String::isNotEmpty) ?: return@mapNotNull null
            if (attr("type")?.contains("svg") == true || href.substringBefore('?').endsWith(".svg", true) || href.startsWith("data:")) return@mapNotNull null
            val url = runCatching { base.resolve(href.replace(" ", "%20")).toString() }.getOrNull()?.takeIf { it.startsWith("https://") } ?: return@mapNotNull null
            val size = attr("sizes")?.lowercase()?.split(' ')?.mapNotNull { it.substringBefore('x').toIntOrNull() }?.maxOrNull() ?: 0
            // Big enough to look sharp on a 72 dp tile, without being huge.
            val fit = when { size == 0 -> 0; size in 96..256 -> 300; size > 256 -> 200; else -> size }
            Found(url, (if ("apple-touch-icon" in rel) 1000 else 0) + fit)
        }.toList()
        return found.sortedByDescending { it.score }.map { it.url }.distinct()
    }

    /** Where to look when a page names no icon, or when the page can't be read. */
    fun guesses(site: String) = listOf("https://$site/apple-touch-icon.png", "https://$site/favicon.ico")

    /** Days before a site is asked again: an icon rarely changes; a site that had none may add one. */
    const val KEEP_DAYS = 30
    const val RETRY_DAYS = 7

    /** One site's icon as a small PNG (Base64), or none found; and when it was asked. */
    @Serializable
    data class Kept(val png: String = "", val at: Long = 0)

    /** Whether a site should be asked (again) now. */
    fun due(k: Kept?, now: Long) = k == null || now - k.at > (if (k.png.isEmpty()) RETRY_DAYS else KEEP_DAYS) * 86_400_000L

    private val json = Json { ignoreUnknownKeys = true }
    private const val AAD = "ohanpass/icons"

    /**
     * The icons, sealed with the vault key: which sites you use can't be read from the phone's
     * storage while the vault is locked. Kept apart from the vault, so backups and sync don't carry them.
     */
    fun seal(key: ByteArray, icons: Map<String, Kept>): String =
        json.encodeToString(Sealed.serializer(), Aes.seal(key, json.encodeToString(icons).toByteArray(), AAD))

    fun open(key: ByteArray, text: String): Map<String, Kept> =
        json.decodeFromString(json.decodeFromString(Sealed.serializer(), text).let { Aes.open(key, it, AAD) }.decodeToString())
}
