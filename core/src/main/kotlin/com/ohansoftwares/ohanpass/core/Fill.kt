package com.ohansoftwares.ohanpass.core

/**
 * Which logins a sign-in form in another app or a browser should be offered.
 *
 * Any app can claim a web domain for its fields, so a web domain counts only when it comes from
 * a browser whose signing certificate the app has checked ([Where.browser]). An app is matched
 * only to logins that name it (`androidapp://<package>`), which you set by picking a login for it
 * once. Names that merely look alike never match.
 */
object Fill {
    const val APP = "androidapp://"

    /**
     * The site a form belongs to: the web domain from a browser, or the app itself. [browser] is
     * true only for a browser on the phone's list whose signing certificate matched.
     */
    data class Where(val pkg: String, val domain: String?, val browser: Boolean = false) {
        val web get() = domain != null && browser
        /** What to show: "github.com", or the app's package. */
        val label get() = if (web) domain!!.removePrefix("www.") else pkg
        /** The address a login keeps to be found here again. */
        val address get() = if (web) "https://${domain!!.removePrefix("www.")}" else "$APP$pkg"
    }

    fun logins(c: Contents, w: Where): List<Item> {
        val all = Vault.shelf(c).filter { it.kind == Kind.LOGIN }
        val found = if (w.web) {
            val site = Health.site(host(w.domain!!))
            all.filter { l -> l.urls.any { !it.startsWith(APP) && Health.site(host(it)) == site } }
        } else all.filter { l -> l.urls.any { it.trim().equals(APP + w.pkg, ignoreCase = true) } }
        return found.sortedByDescending { it.used }
    }

    /**
     * Codes for a one-time-code field: the matched logins' codes, and on a website the standalone
     * 2FA codes (imported ones, say) whose issuer is that site. Apps match only their own logins,
     * because a standalone code keeps no package to match on.
     */
    fun codes(c: Contents, w: Where): List<Item> {
        val onLogins = logins(c, w).filter { it.otp != null }
        if (!w.web) return onLogins
        val site = Health.site(host(w.domain!!))
        val taken = onLogins.mapNotNull { it.otp?.secret }.toHashSet()
        val standalone = Vault.shelf(c)
            .filter { it.kind == Kind.CODE && it.otp != null && it.otp!!.secret !in taken && SiteIcon.site(it, guess = false)?.let { s -> Health.site(host(s)) } == site }
            .sortedByDescending { it.used }
        return onLogins + standalone
    }

    /** A login that lets this form find it next time. */
    fun remember(i: Item, w: Where): Item = if (i.urls.any { it.equals(w.address, true) || (w.web && Health.site(host(it)) == Health.site(host(w.domain!!))) }) i else i.copy(urls = i.urls + w.address)

    /**
     * What saving a sign-in should do: update the login that has this username here, or make
     * a new one. Null when the vault already has exactly this.
     */
    fun saving(c: Contents, w: Where, username: String, password: String, now: Long): Item? {
        val same = logins(c, w).firstOrNull { it.username.equals(username, true) || username.isEmpty() && logins(c, w).size == 1 }
        if (same != null) return if (same.password == password) null else same.copy(password = password)
        // A suggested password saved before its username was typed: give that login the username.
        logins(c, w).firstOrNull { it.username.isEmpty() && it.password == password && username.isNotEmpty() }?.let { return it.copy(username = username) }
        return Item("", Kind.LOGIN, title(w), username = username, password = password, urls = listOf(w.address), created = now, modified = now)
    }

    /** A new login's name: the site's ("github.com" is GitHub's "Github"), or the app's. */
    fun title(w: Where): String =
        if (w.web) w.label.takeIf { h -> h.all { it.isDigit() || it == '.' || it == ':' } } ?: Health.site(w.label).substringBefore('.').replaceFirstChar(Char::uppercase)
        else w.pkg.split('.').filter { it !in setOf("com", "android", "app", "org", "net", "mobile") }.firstOrNull()?.replaceFirstChar(Char::uppercase) ?: w.pkg

    /**
     * Where a suggested password should go: a login here with this username, or on a
     * change-password form ([signup] with a current-password field) the only login here.
     * Null means a new login.
     */
    fun target(c: Contents, w: Where, username: String, changing: Boolean): Item? {
        val here = logins(c, w)
        return here.firstOrNull { username.isNotEmpty() && it.username.equals(username, true) }
            ?: here.singleOrNull()?.takeIf { changing }
    }

    /** Using a suggested password: the new password on [target], or a new login for this place. */
    fun suggested(w: Where, username: String, password: String, target: Item?, now: Long): Item =
        target?.copy(password = password, username = target.username.ifEmpty { username })
            ?: Item("", Kind.LOGIN, title(w), username = username, password = password, urls = listOf(w.address), created = now, modified = now)
}
