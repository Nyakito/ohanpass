package com.ohansoftwares.ohanpass.core

/**
 * How the vault's passwords are doing, worked out on the phone: weak ones, ones used on more
 * than one login, ones not changed for a year, and logins whose site offers 2FA codes that
 * have none here. Nothing is looked up online.
 */
object Health {
    const val OLD_DAYS = 365
    private const val DAY = 86_400_000L

    data class Report(
        val weak: List<Item>,
        /** Logins sharing one password, a list for each password. */
        val reused: List<List<Item>>,
        val old: List<Item>,
        val noCode: List<Item>,
        val checked: Int,
    ) {
        /** Logins with something to fix. */
        val flagged: Set<String> get() = (weak + reused.flatten() + old + noCode).map { it.id }.toSet()
        /** The share of logins with nothing to fix, 0 to 100. */
        val score: Int get() = if (checked == 0) 100 else ((checked - flagged.size) * 100 / checked)
    }

    fun check(c: Contents, now: Long, strength: (String) -> Double = { Strength.check(it).bits }): Report {
        val logins = Vault.shelf(c).filter { it.kind == Kind.LOGIN && it.password.isNotEmpty() }
        val weak = logins.filter { strength(it.password) < 40 }
        val reused = logins.groupBy { it.password }.values.filter { it.size > 1 }.sortedByDescending { it.size }
        val old = logins.filter { now - since(it) > OLD_DAYS * DAY }.sortedBy(::since)
        val noCode = Vault.shelf(c).filter { it.kind == Kind.LOGIN && it.otp == null && offersCodes(it) }
        return Report(weak, reused, old, noCode, logins.size)
    }

    /**
     * When the password was set: the newest replaced one's end, or when the login was made.
     * Not [Item.modified]: renaming a login doesn't make its password new.
     */
    fun since(i: Item): Long = i.history.maxOfOrNull { it.until } ?: i.created

    /** Whether one of the login's sites is known to offer authenticator codes. */
    fun offersCodes(i: Item): Boolean = i.urls.any { u -> site(host(u)) in TWO_FA }

    /** A host's own name, without subdomains: "mail.google.com" → "google.com"; "www.bbc.co.uk" → "bbc.co.uk". */
    fun site(h: String): String {
        val p = h.split('.').filter(String::isNotEmpty)
        if (p.size <= 2) return h
        val two = p.takeLast(2).joinToString(".")
        return if (p[p.size - 2] in setOf("co", "com", "org", "net", "ac", "go", "gov", "or", "ne")) p.takeLast(3).joinToString(".") else two
    }

    /** Sites that let you add an authenticator app (TOTP). Kept short and certain. */
    internal val TWO_FA = setOf(
        "google.com", "youtube.com", "gmail.com", "microsoft.com", "live.com", "outlook.com", "office.com", "xbox.com",
        "apple.com", "icloud.com", "amazon.com", "amazon.co.uk", "aws.amazon.com", "facebook.com", "instagram.com", "meta.com",
        "twitter.com", "x.com", "linkedin.com", "github.com", "gitlab.com", "bitbucket.org", "atlassian.com", "dropbox.com",
        "box.com", "mega.nz", "paypal.com", "stripe.com", "wise.com", "revolut.com", "payoneer.com", "skrill.com",
        "binance.com", "coinbase.com", "kraken.com", "okx.com", "bybit.com", "kucoin.com", "gemini.com", "crypto.com", "robinhood.com",
        "discord.com", "slack.com", "reddit.com", "twitch.tv", "steampowered.com", "steamcommunity.com", "epicgames.com",
        "playstation.com", "nintendo.com", "ea.com", "ubisoft.com", "battle.net", "blizzard.com", "roblox.com",
        "tiktok.com", "snapchat.com", "pinterest.com", "tumblr.com", "yahoo.com", "proton.me", "protonmail.com", "tuta.com",
        "zoho.com", "fastmail.com", "cloudflare.com", "digitalocean.com", "heroku.com", "netlify.com", "vercel.com",
        "godaddy.com", "namecheap.com", "shopify.com", "wordpress.com", "squarespace.com", "wix.com", "npmjs.com", "pypi.org",
        "docker.com", "figma.com", "notion.so", "canva.com", "adobe.com", "evernote.com", "trello.com", "asana.com", "zoom.us",
        "salesforce.com", "hubspot.com", "mailchimp.com", "airbnb.com", "booking.com", "ebay.com", "etsy.com", "openai.com",
        "nordvpn.com", "1password.com", "bitwarden.com", "lastpass.com", "dashlane.com", "kickstarter.com", "patreon.com",
        "upwork.com", "fiverr.com", "namesilo.com", "hetzner.com", "ovh.com", "linode.com", "backblaze.com",
    )
}
