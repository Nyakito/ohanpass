package com.ohansoftwares.ohanpass.fill

import android.app.assist.AssistStructure
import android.text.InputType
import android.view.View
import android.view.autofill.AutofillId
import com.ohansoftwares.ohanpass.core.Checkout
import com.ohansoftwares.ohanpass.core.Fill

/**
 * A card or address field: what it wants, and how it takes it. [type] is the field's
 * [View.AUTOFILL_TYPE_TEXT], LIST (a menu, with its [options]) or DATE.
 */
class Target(val id: AutofillId, val part: Checkout.Part, val type: Int, val options: List<String>, val shape: Checkout.Shape)

/** A form on someone else's screen: where it is, its fields, and what's typed in them. */
class Form(
    val where: Fill.Where,
    val user: List<AutofillId>,
    val pass: List<AutofillId>,
    val otp: List<AutofillId>,
    val userValue: String,
    val passValue: String,
    /** The password fields that want a new password: on a sign-up or change-password form. */
    val fresh: List<AutofillId> = emptyList(),
    /** A card form's fields. */
    val card: List<Target> = emptyList(),
    /** An address form's fields (name, email and phone included). */
    val address: List<Target> = emptyList(),
    /** The field you're in as Android asks. */
    val focused: AutofillId? = null,
) {
    /** It asks where to send things, not only the name on a card. */
    val place get() = address.any { it.part.place }
    val all get() = (user + pass + otp + card.map { it.id } + address.map { it.id }).distinct()
    val empty get() = all.isEmpty()
    /** The fields a saved password goes in: the current-password ones, or all of them. */
    val current get() = (pass - fresh.toSet()).ifEmpty { pass }
    /** Where a suggested password goes: the new-password fields (and their "confirm"), or the one password field. */
    val forNew get() = fresh.ifEmpty { pass }
    /** A form for making an account or changing its password, not for signing in. */
    val signup get() = fresh.isNotEmpty()
    /**
     * A sign-up form you've started above the password, in the email or name. Its password fields
     * are left for a request of their own: once you've typed here, Android no longer shows this
     * answer's suggestions in a later field, but it does ask again for a field the answer left out.
     */
    val early get() = signup && focused != null && focused !in pass && focused in all
    /** The fields this answer covers. */
    val reach get() = if (early) all - pass.toSet() else all
}

/** Reads the fields Android shows us: their hints, their web form attributes, their input types, and their names. */
object Forms {
    private enum class Role { USER, PASS, OTP }

    private val OTP = Regex("otp|totp|2fa|mfa|one.?time|verif|auth.?code|security.?code|sms.?code|\\bcode\\b|token", RegexOption.IGNORE_CASE)
    private val PASS = Regex("pass|pwd|kennwort|contrase|mot.de.passe|senha|parol", RegexOption.IGNORE_CASE)
    private val USER = Regex("user|e.?mail|login|account|phone|mobile|identifier|\\bid\\b|nick", RegexOption.IGNORE_CASE)
    private val NEW = Regex("new|confirm|repeat|retype|re.?enter|again|create|choose|register|sign.?up|neu|nouveau|nuevo", RegexOption.IGNORE_CASE)
    private val CURRENT = Regex("current|old|existing|actual", RegexOption.IGNORE_CASE)
    private val SKIP = setOf("hidden", "submit", "button", "checkbox", "radio", "search", "image", "reset", "file")

    private class Seen(val node: AssistStructure.ViewNode, val role: Role?)

    /**
     * The form on the last of a sign-in's screens, with the username from an earlier one when
     * this one has none: sign-ins that ask for the email first, then the password.
     */
    fun latest(screens: List<AssistStructure>, browser: (String) -> Boolean): Form? {
        val forms = screens.mapNotNull { read(it, browser) }
        val last = forms.lastOrNull() ?: return null
        if (last.userValue.isNotEmpty()) return last
        val earlier = forms.dropLast(1).lastOrNull { it.where.pkg == last.where.pkg && it.where.domain == last.where.domain && it.userValue.isNotEmpty() } ?: return last
        return Form(last.where, last.user, last.pass, last.otp, earlier.userValue, last.passValue, last.fresh, last.card, last.address, last.focused)
    }

    /** [browser] says whether a package is a browser whose web addresses can be believed. */
    fun read(s: AssistStructure, browser: (String) -> Boolean): Form? {
        val pkg = s.activityComponent?.packageName ?: return null
        var domain: String? = null
        var focused: AutofillId? = null
        val seen = mutableListOf<Seen>()
        val menus = mutableListOf<AssistStructure.ViewNode>()
        fun walk(n: AssistStructure.ViewNode) {
            if (domain == null) n.webDomain?.takeIf { it.isNotBlank() }?.let { domain = it }
            if (n.isFocused && n.autofillId != null) focused = n.autofillId
            if (n.visibility == View.VISIBLE && n.autofillId != null) {
                if (editable(n)) seen += Seen(n, role(n)) else if (menu(n)) menus += n
            }
            for (i in 0 until n.childCount) walk(n.getChildAt(i))
        }
        for (w in 0 until s.windowNodeCount) walk(s.getWindowNodeAt(w).rootViewNode)
        // Card and address fields, which on a form that clearly is one aren't a sign-in's.
        val guesses = (seen.map { it.node } + menus).mapNotNull { n -> guess(n)?.let { n to it } }
        val isCard = Checkout.card(guesses.map { it.second })
        val isPlace = Checkout.address(guesses.map { it.second })
        fun targets(keep: (Checkout.Part) -> Boolean) = guesses.filter { keep(it.second.part) }.map { (n, g) -> target(n, g.part) }
        val card = if (isCard) targets { it.card } else emptyList()
        // A name, email or phone goes with an address; on a card form without one, the name goes with the card.
        // On a sign-up form that also asks for an address, the email stays the username.
        val signin = seen.any { it.role == Role.PASS && guesses.none { g -> g.first === it.node } }
        val address = if (isPlace) targets { !it.card && !(signin && (it == Checkout.Part.EMAIL || it == Checkout.Part.PHONE)) } else if (isCard) targets { it == Checkout.Part.NAME || it == Checkout.Part.GIVEN || it == Checkout.Part.FAMILY } else emptyList()
        val taken = (card + address).map { it.id }.toSet()
        // A security code typed like a password is still the card's.
        if (taken.isNotEmpty()) seen.removeAll { it.node.autofillId in taken }
        val pass = seen.filter { it.role == Role.PASS }
        val otp = seen.filter { it.role == Role.OTP }
        var user = seen.filter { it.role == Role.USER }
        // A password with no username field named as one: the text field just before it.
        if (pass.isNotEmpty() && user.isEmpty() && taken.isEmpty()) {
            val before = seen.takeWhile { it !== pass.first() }.lastOrNull { it.role == null }
            if (before != null) user = listOf(before)
        }
        // On a checkout, a field before the card number isn't a username.
        if (pass.isEmpty() && user.isEmpty() && otp.isEmpty() && taken.isEmpty()) return null
        val fresh = fresh(pass.map { it.node })
        fun text(l: List<Seen>) = l.firstNotNullOfOrNull { v -> v.node.autofillValue?.takeIf { it.isText }?.textValue?.toString()?.takeIf { it.isNotEmpty() } }.orEmpty()
        return Form(Fill.Where(pkg, domain, browser = domain != null && browser(pkg)), user.map { it.node.autofillId!! }, pass.map { it.node.autofillId!! }, otp.map { it.node.autofillId!! }, text(user), text(pass), fresh, card, address, focused)
    }

    private fun guess(n: AssistStructure.ViewNode): Checkout.Guess? {
        val a = attrs(n)
        // An input of type email or tel says what it is as plainly as its name would.
        val type = when (a["type"]?.lowercase()) { "email" -> "email"; "tel" -> "phone"; else -> null }
        val words = listOfNotNull(n.idEntry, n.hint, a["name"], a["id"], a["placeholder"], a["aria-label"], a["label"], type).joinToString(" ")
        return Checkout.guess(n.autofillHints?.toList().orEmpty(), a["autocomplete"].orEmpty(), words, a["ua-autofill-hints"].orEmpty())
    }

    private fun target(n: AssistStructure.ViewNode, part: Checkout.Part): Target {
        val a = attrs(n)
        val options = n.autofillOptions?.map { it.toString() }.orEmpty()
        return Target(n.autofillId!!, part, n.autofillType, options, Checkout.Shape.of(a["maxlength"]?.toIntOrNull() ?: n.maxTextLength.takeIf { it > 0 }, a["placeholder"] ?: n.hint.orEmpty(), a["ua-autofill-hints"].orEmpty()))
    }

    /** A menu or date field a card or address can fill: a month, a year, a country. */
    private fun menu(n: AssistStructure.ViewNode): Boolean {
        val html = n.htmlInfo
        if (html != null) return html.tag.equals("select", true)
        return n.autofillType == View.AUTOFILL_TYPE_LIST || n.autofillType == View.AUTOFILL_TYPE_DATE
    }

    /**
     * Which password fields want a new password. Marked ones count first (autofill hints, the web
     * "new-password", or names like "confirm"); unmarked, two fields are a password and its
     * confirmation, and with three the first is the current one. One unmarked field is a sign-in.
     */
    private fun fresh(fields: List<AssistStructure.ViewNode>): List<AutofillId> {
        fun mark(n: AssistStructure.ViewNode): Boolean? {
            // Apps say "newPassword"; browsers pass on the web's "new-password".
            n.autofillHints?.map(::plain)?.let { h -> if (h.any { "newpassword" in it }) return true; if (h.any { it == "password" || "currentpassword" in it }) return false }
            val a = attrs(n)
            val auto = a["autocomplete"]?.lowercase().orEmpty()
            if ("new-password" in auto) return true
            if ("current-password" in auto) return false
            val words = listOfNotNull(n.idEntry, n.hint, a["name"], a["id"], a["placeholder"], a["aria-label"]).joinToString(" ")
            return when { CURRENT.containsMatchIn(words) -> false; NEW.containsMatchIn(words) -> true; else -> null }
        }
        val marks = fields.map(::mark)
        val picked = when {
            marks.any { it == true } -> fields.filterIndexed { i, _ -> marks[i] == true }
            marks.any { it == false } && fields.size > 1 -> fields.filterIndexed { i, _ -> marks[i] != false }
            fields.size == 2 -> fields
            fields.size >= 3 -> fields.drop(1)
            else -> emptyList()
        }
        return picked.mapNotNull { it.autofillId }
    }

    private fun plain(hint: String) = hint.lowercase().filter { it.isLetterOrDigit() }

    private fun editable(n: AssistStructure.ViewNode): Boolean {
        val html = n.htmlInfo
        if (html != null) return html.tag.equals("input", true) && attrs(n)["type"]?.lowercase() !in SKIP
        return n.autofillType == View.AUTOFILL_TYPE_TEXT && (n.className?.contains("EditText") == true || n.autofillHints != null || n.inputType != 0)
    }

    private fun attrs(n: AssistStructure.ViewNode): Map<String, String> =
        n.htmlInfo?.attributes.orEmpty().associate { it.first.lowercase() to (it.second ?: "") }

    private fun role(n: AssistStructure.ViewNode): Role? {
        n.autofillHints?.map(::plain)?.let { hints ->
            when {
                hints.any { "otp" in it || "onetimecode" in it || "2fa" in it } -> return Role.OTP
                hints.any { "password" in it } -> return Role.PASS
                hints.any { it == "username" || "email" in it || it == "phone" || "phonenumber" in it } -> return Role.USER
            }
        }
        val a = attrs(n)
        val type = a["type"]?.lowercase().orEmpty()
        val auto = a["autocomplete"]?.lowercase().orEmpty()
        when {
            "one-time-code" in auto -> return Role.OTP
            type == "password" || "password" in auto -> return Role.PASS
            "username" in auto || "email" in auto || type == "email" -> return Role.USER
        }
        val t = n.inputType
        val cls = t and InputType.TYPE_MASK_CLASS
        val v = t and InputType.TYPE_MASK_VARIATION
        if (cls == InputType.TYPE_CLASS_TEXT && v in setOf(InputType.TYPE_TEXT_VARIATION_PASSWORD, InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD, InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD)) return Role.PASS
        if (cls == InputType.TYPE_CLASS_TEXT && v in setOf(InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS, InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS)) return Role.USER
        val words = listOfNotNull(n.idEntry, n.hint, a["name"], a["id"], a["placeholder"], a["aria-label"]).joinToString(" ")
        return when {
            words.isBlank() -> null
            OTP.containsMatchIn(words) -> Role.OTP
            PASS.containsMatchIn(words) || cls == InputType.TYPE_CLASS_NUMBER && v == InputType.TYPE_NUMBER_VARIATION_PASSWORD -> Role.PASS
            USER.containsMatchIn(words) -> Role.USER
            else -> null
        }
    }
}
