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
    /** The sites a vault's logins are for: "accounts.google.com" and "google.com" are one site. */
    fun sites(c: Contents): Set<String> = Vault.shelf(c).filter { it.kind == Kind.LOGIN }
        .flatMap { it.urls }.filterNot { it.startsWith(Fill.APP) }
        .map { Health.site(host(it)) }.filter(::public).toSet()

    /** The app a login is for, from its `androidapp://` address, if it has one. */
    fun app(i: Item): String? = i.urls.firstOrNull { it.startsWith(Fill.APP) }?.removePrefix(Fill.APP)?.trim()?.takeIf(String::isNotEmpty)

    /** The site a login's icon comes from: its first web address. */
    fun site(i: Item): String? = i.urls.firstOrNull { !it.startsWith(Fill.APP) }?.let { Health.site(host(it)) }?.takeIf(::public)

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
