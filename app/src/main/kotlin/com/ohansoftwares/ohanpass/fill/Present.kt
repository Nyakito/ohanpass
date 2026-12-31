package com.ohansoftwares.ohanpass.fill

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.app.slice.Slice
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.graphics.drawable.Icon
import android.os.Build
import android.service.autofill.Dataset
import android.service.autofill.Field
import android.service.autofill.FillResponse
import android.service.autofill.InlinePresentation
import android.service.autofill.Presentations
import android.service.autofill.SaveInfo
import android.view.autofill.AutofillId
import android.view.autofill.AutofillValue
import android.view.inputmethod.InlineSuggestionsRequest
import android.widget.RemoteViews
import android.widget.inline.InlinePresentationSpec
import androidx.autofill.inline.UiVersions
import androidx.autofill.inline.v1.InlineSuggestionUi
import com.ohansoftwares.ohanpass.FillActivity
import com.ohansoftwares.ohanpass.HomeActivity
import com.ohansoftwares.ohanpass.R
import com.ohansoftwares.ohanpass.core.Contents
import com.ohansoftwares.ohanpass.core.Fill
import com.ohansoftwares.ohanpass.core.Item
import com.ohansoftwares.ohanpass.core.OtpType
import com.ohansoftwares.ohanpass.ui.grouped


/** The name to show for where a form is: the website, or the app's own name. */
fun place(c: Context, w: Fill.Where): String =
    if (w.web) w.label else runCatching { c.packageManager.run { getApplicationLabel(getApplicationInfo(w.pkg, 0)).toString() } }.getOrDefault(w.pkg)

/** Suggestions in the dropdown and in the keyboard, and the answers we give Android. */
object Present {
    private class Shown(val title: String, val detail: String)

    private fun menu(c: Context, s: Shown) = RemoteViews(c.packageName, R.layout.fill_item).apply {
        setTextViewText(R.id.title, s.title)
        setTextViewText(R.id.detail, s.detail)
    }

    /** A suggestion in the keyboard's strip (Android 11 and newer), when the keyboard asked for them. */
    @SuppressLint("RestrictedApi")
    private fun inline(c: Context, spec: InlinePresentationSpec?, s: Shown): InlinePresentation? {
        if (Build.VERSION.SDK_INT < 30 || spec == null) return null
        if (!UiVersions.getVersions(spec.style).contains(UiVersions.INLINE_UI_VERSION_1)) return null
        val tap = PendingIntent.getActivity(c, 0, Intent(c, HomeActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val slice: Slice = InlineSuggestionUi.newContentBuilder(tap)
            .setTitle(s.title).setSubtitle(s.detail)
            // A line icon, which the keyboard tints to match its own colours.
            .setStartIcon(Icon.createWithResource(c, R.drawable.fill_icon))
            .setContentDescription("${s.title}, ${s.detail}")
            .build().slice
        return InlinePresentation(slice, spec, false)
    }

    private fun spec(req: InlineSuggestionsRequest?, i: Int): InlinePresentationSpec? {
        if (Build.VERSION.SDK_INT < 30 || req == null) return null
        if (i >= req.maxSuggestionCount) return null
        val specs = req.inlinePresentationSpecs
        return specs.getOrNull(i) ?: specs.lastOrNull()
    }

    /** One suggestion: [values] go in their fields, or, with [auth], it opens our screen first. */
    @Suppress("DEPRECATION")
    private fun dataset(c: Context, id: String?, values: List<Pair<AutofillId, String?>>, s: Shown, spec: InlinePresentationSpec?, auth: IntentSender? = null): Dataset {
        val rv = menu(c, s)
        val ip = inline(c, spec, s)
        val b = if (Build.VERSION.SDK_INT >= 33) {
            val p = Presentations.Builder().setMenuPresentation(rv).apply { if (ip != null) setInlinePresentation(ip) }.build()
            Dataset.Builder(p).also { d ->
                values.forEach { (f, v) -> d.setField(f, Field.Builder().apply { if (v != null) setValue(AutofillValue.forText(v)) }.build()) }
            }
        } else {
            Dataset.Builder(rv).also { d ->
                if (ip != null && Build.VERSION.SDK_INT >= 30) d.setInlinePresentation(ip)
                values.forEach { (f, v) -> d.setValue(f, v?.let(AutofillValue::forText), rv) }
            }
        }
        if (id != null) b.setId(id)
        if (auth != null) b.setAuthentication(auth)
        return b.build()
    }

    /** A login's username and password for this form's fields. */
    fun login(c: Context, f: Form, i: Item, spec: InlinePresentationSpec? = null): Dataset =
        dataset(c, i.id, f.user.map { it to i.username } + f.current.map { it to i.password }, Shown(i.title, i.username.ifEmpty { "Password" }), spec)

    /**
     * A suggested password, once you've chosen it: in the new-password field and its confirmation,
     * and the username it was saved with in the username field, so there's nothing left to save.
     */
    fun password(c: Context, f: Form, password: String, username: String): Dataset =
        dataset(c, "made", (if (username.isNotEmpty()) f.user.map { it to username } else emptyList()) + f.forNew.map { it to password }, Shown("Strong password", "Saved in OhanPass"), null)

    /** "Suggest a strong password": opens our screen, which makes one and saves it as you use it. */
    private fun suggest(c: Context, f: Form, spec: InlinePresentationSpec?): Dataset =
        dataset(c, null, f.forNew.map { it to null }, Shown("Suggest a strong password", "OhanPass saves it for ${place(c, f.where)}"), spec, sender(c, FillActivity.SUGGEST, 4))

    /** A login's 2FA code for this form's one-time-code fields. */
    fun code(c: Context, f: Form, i: Item, now: Long, spec: InlinePresentationSpec? = null): Dataset? {
        val o = i.otp ?: return null
        val code = o.code(now)
        return dataset(c, "code-" + i.id, f.otp.map { it to code }, Shown("2FA code · ${i.title}", grouped(code)), spec)
    }

    /**
     * Android sends these while OhanPass is in the background; since Android 14 an app must say
     * its own screens may open then, or Android blocks them (the "Save login?" screen was).
     */
    @Suppress("DEPRECATION")
    private fun mayOpen(): android.os.Bundle? = when {
        Build.VERSION.SDK_INT >= 36 -> android.app.ActivityOptions.makeBasic().setPendingIntentCreatorBackgroundActivityStartMode(android.app.ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOW_ALWAYS).toBundle()
        Build.VERSION.SDK_INT >= 34 -> android.app.ActivityOptions.makeBasic().setPendingIntentCreatorBackgroundActivityStartMode(android.app.ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED).toBundle()
        else -> null
    }

    private fun sender(c: Context, mode: String, n: Int): IntentSender =
        PendingIntent.getActivity(
            c, n, Intent(c, FillActivity::class.java).putExtra(FillActivity.MODE, mode),
            PendingIntent.FLAG_CANCEL_CURRENT or PendingIntent.FLAG_MUTABLE, mayOpen(),
        ).intentSender

    /** Asks to save a sign-in when the form is sent, if it has a password field. */
    private fun save(f: Form): SaveInfo? {
        if (f.pass.isEmpty()) return null
        val type = SaveInfo.SAVE_DATA_TYPE_PASSWORD or if (f.user.isNotEmpty()) SaveInfo.SAVE_DATA_TYPE_USERNAME else 0
        return SaveInfo.Builder(type, f.pass.toTypedArray()).apply {
            if (f.user.isNotEmpty()) setOptionalIds(f.user.toTypedArray())
            setFlags(SaveInfo.FLAG_SAVE_ON_ALL_VIEWS_INVISIBLE)
        }.build()
    }

    /**
     * The open vault's answer: the logins that belong here, their codes for a code field, and
     * "Search OhanPass" to pick any other login.
     */
    fun open(c: Context, f: Form, contents: Contents, codesLocked: Boolean, req: InlineSuggestionsRequest?): FillResponse {
        val now = System.currentTimeMillis()
        val sets = mutableListOf<Dataset>()
        var n = 0
        if (f.otp.isNotEmpty() && !codesLocked) {
            Fill.codes(contents, f.where).filter { it.otp!!.type != OtpType.HOTP }.take(3).forEach { i -> code(c, f, i, now, spec(req, n++))?.let(sets::add) }
        }
        // On a sign-up or change-password form the suggestion comes first; elsewhere after your logins.
        if (f.signup) sets += suggest(c, f, spec(req, n++))
        if (f.user.isNotEmpty() || f.pass.isNotEmpty()) {
            Fill.logins(contents, f.where).take(4).forEach { i -> sets += login(c, f, i, spec(req, n++)) }
        }
        if (f.pass.isNotEmpty() && !f.signup) sets += suggest(c, f, spec(req, n++))
        if (f.user.isNotEmpty() || f.pass.isNotEmpty()) {
            sets += dataset(c, null, f.all.map { it to null }, Shown("Search OhanPass", "Pick a login for ${place(c, f.where)}"), spec(req, n++), sender(c, FillActivity.PICK, 2))
        }
        return FillResponse.Builder().apply {
            sets.forEach(::addDataset)
            save(f)?.let(::setSaveInfo)
        }.build()
    }

    /** The locked vault's answer: one "Unlock OhanPass" suggestion, which opens the lock screen. */
    @Suppress("DEPRECATION")
    fun locked(c: Context, f: Form, req: InlineSuggestionsRequest?): FillResponse {
        val s = Shown("Unlock OhanPass", "To fill ${place(c, f.where)}")
        val rv = menu(c, s)
        val ip = inline(c, spec(req, 0), s)
        val auth = sender(c, FillActivity.UNLOCK, 1)
        return FillResponse.Builder().apply {
            if (Build.VERSION.SDK_INT >= 33) setAuthentication(f.all.toTypedArray(), auth, Presentations.Builder().setMenuPresentation(rv).apply { if (ip != null) setInlinePresentation(ip) }.build())
            else if (Build.VERSION.SDK_INT >= 30 && ip != null) setAuthentication(f.all.toTypedArray(), auth, rv, ip)
            else setAuthentication(f.all.toTypedArray(), auth, rv)
            save(f)?.let(::setSaveInfo)
        }.build()
    }

    /**
     * "Save login?" for a sign-in that was sent. The sign-in rides in the intent, to OhanPass's
     * own screen only and unchangeable, so it isn't lost if Android closes OhanPass meanwhile.
     * Android holds it until you answer, as it holds the form's values already.
     */
    fun saveSender(c: Context, f: Form): IntentSender =
        PendingIntent.getActivity(
            c, 3,
            Intent(c, FillActivity::class.java).putExtra(FillActivity.MODE, FillActivity.SAVE)
                .putExtra(FillActivity.PKG, f.where.pkg).putExtra(FillActivity.DOMAIN, f.where.domain).putExtra(FillActivity.BROWSER, f.where.browser)
                .putExtra(FillActivity.USER, f.userValue).putExtra(FillActivity.PASS, f.passValue),
            PendingIntent.FLAG_CANCEL_CURRENT or PendingIntent.FLAG_IMMUTABLE, mayOpen(),
        ).intentSender

    /** The sign-in [saveSender] carries, back as a form with no fields. */
    fun saved(i: Intent): Form? {
        val pkg = i.getStringExtra(FillActivity.PKG) ?: return null
        val pass = i.getStringExtra(FillActivity.PASS)?.takeIf { it.isNotEmpty() } ?: return null
        val w = Fill.Where(pkg, i.getStringExtra(FillActivity.DOMAIN), i.getBooleanExtra(FillActivity.BROWSER, false))
        return Form(w, emptyList(), emptyList(), emptyList(), i.getStringExtra(FillActivity.USER).orEmpty(), pass)
    }
}
