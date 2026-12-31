package com.ohansoftwares.ohanpass.fill

import android.app.assist.AssistStructure
import android.text.InputType
import android.view.View
import android.view.autofill.AutofillId
import com.ohansoftwares.ohanpass.core.Fill

/** A sign-in form on someone else's screen: where it is, its fields, and what's typed in them. */
class Form(
    val where: Fill.Where,
    val user: List<AutofillId>,
    val pass: List<AutofillId>,
    val otp: List<AutofillId>,
    val userValue: String,
    val passValue: String,
) {
    val all get() = (user + pass + otp).distinct()
    val empty get() = all.isEmpty()
}

/** Reads the fields Android shows us: their hints, their web form attributes, their input types, and their names. */
object Forms {
    private enum class Role { USER, PASS, OTP }

    private val OTP = Regex("otp|totp|2fa|mfa|one.?time|verif|auth.?code|security.?code|sms.?code|\\bcode\\b|token", RegexOption.IGNORE_CASE)
    private val PASS = Regex("pass|pwd|kennwort|contrase|mot.de.passe|senha|parol", RegexOption.IGNORE_CASE)
    private val USER = Regex("user|e.?mail|login|account|phone|mobile|identifier|\\bid\\b|nick", RegexOption.IGNORE_CASE)
    private val SKIP = setOf("hidden", "submit", "button", "checkbox", "radio", "search", "image", "reset", "file")

    private class Seen(val node: AssistStructure.ViewNode, val role: Role?)

    /** [browser] says whether a package is a browser whose web addresses can be believed. */
    fun read(s: AssistStructure, browser: (String) -> Boolean): Form? {
        val pkg = s.activityComponent?.packageName ?: return null
        var domain: String? = null
        val seen = mutableListOf<Seen>()
        fun walk(n: AssistStructure.ViewNode) {
            if (domain == null) n.webDomain?.takeIf { it.isNotBlank() }?.let { domain = it }
            if (n.visibility == View.VISIBLE && n.autofillId != null && editable(n)) seen += Seen(n, role(n))
            for (i in 0 until n.childCount) walk(n.getChildAt(i))
        }
        for (w in 0 until s.windowNodeCount) walk(s.getWindowNodeAt(w).rootViewNode)
        val pass = seen.filter { it.role == Role.PASS }
        val otp = seen.filter { it.role == Role.OTP }
        var user = seen.filter { it.role == Role.USER }
        // A password with no username field named as one: the text field just before it.
        if (pass.isNotEmpty() && user.isEmpty()) {
            val before = seen.takeWhile { it !== pass.first() }.lastOrNull { it.role == null }
            if (before != null) user = listOf(before)
        }
        if (pass.isEmpty() && user.isEmpty() && otp.isEmpty()) return null
        fun text(l: List<Seen>) = l.firstNotNullOfOrNull { v -> v.node.autofillValue?.takeIf { it.isText }?.textValue?.toString()?.takeIf { it.isNotEmpty() } }.orEmpty()
        return Form(Fill.Where(pkg, domain, browser = domain != null && browser(pkg)), user.map { it.node.autofillId!! }, pass.map { it.node.autofillId!! }, otp.map { it.node.autofillId!! }, text(user), text(pass))
    }

    private fun editable(n: AssistStructure.ViewNode): Boolean {
        val html = n.htmlInfo
        if (html != null) return html.tag.equals("input", true) && attrs(n)["type"]?.lowercase() !in SKIP
        return n.autofillType == View.AUTOFILL_TYPE_TEXT && (n.className?.contains("EditText") == true || n.autofillHints != null || n.inputType != 0)
    }

    private fun attrs(n: AssistStructure.ViewNode): Map<String, String> =
        n.htmlInfo?.attributes.orEmpty().associate { it.first.lowercase() to (it.second ?: "") }

    private fun role(n: AssistStructure.ViewNode): Role? {
        n.autofillHints?.map { it.lowercase() }?.let { hints ->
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
