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
import android.view.View
import com.ohansoftwares.ohanpass.core.Address
import com.ohansoftwares.ohanpass.core.Card
import com.ohansoftwares.ohanpass.core.Checkout
import com.ohansoftwares.ohanpass.core.Contents
import com.ohansoftwares.ohanpass.core.Kind
import com.ohansoftwares.ohanpass.core.Vault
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
    private fun dataset(c: Context, id: String?, texts: List<Pair<AutofillId, String?>>, s: Shown, spec: InlinePresentationSpec?, auth: IntentSender? = null) =
        filled(c, id, texts.map { (f, v) -> f to v?.let(AutofillValue::forText) }, s, spec, auth)

    @Suppress("DEPRECATION")
    private fun filled(c: Context, id: String?, values: List<Pair<AutofillId, AutofillValue?>>, s: Shown, spec: InlinePresentationSpec?, auth: IntentSender? = null): Dataset {
        val rv = menu(c, s)
        val ip = inline(c, spec, s)
        val b = if (Build.VERSION.SDK_INT >= 33) {
            val p = Presentations.Builder().setMenuPresentation(rv).apply { if (ip != null) setInlinePresentation(ip) }.build()
            Dataset.Builder(p).also { d ->
                values.forEach { (f, v) -> d.setField(f, Field.Builder().apply { if (v != null) setValue(v) }.build()) }
            }
        } else {
            Dataset.Builder(rv).also { d ->
                if (ip != null && Build.VERSION.SDK_INT >= 30) d.setInlinePresentation(ip)
                values.forEach { (f, v) -> d.setValue(f, v, rv) }
            }
        }
        if (id != null) b.setId(id)
        if (auth != null) b.setAuthentication(auth)
        return b.build()
    }

    /** A login's username and password for this form's fields. */
    fun login(c: Context, f: Form, i: Item, spec: InlinePresentationSpec? = null): Dataset =
        dataset(c, i.id, f.user.map { it to i.username } + (if (f.early) emptyList() else f.current).map { it to i.password }, Shown(i.title, i.username.ifEmpty { "Password" }), spec)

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
        // One field takes the whole code; a row of single-digit boxes (as many as the code is long) takes a digit each.
        val fills = if (f.otp.size == code.length) f.otp.mapIndexed { k, id -> id to code[k].toString() } else f.otp.map { it to code }
        return dataset(c, "code-" + i.id, fills, Shown("2FA code · ${i.title}", grouped(code)), spec)
    }

    /** What goes in one card or address field: text, a pick from its menu, or a date. */
    private fun value(t: Target, card: Item?, address: Address?): AutofillValue? = when (t.type) {
        View.AUTOFILL_TYPE_LIST -> Checkout.option(t.part, card, address, t.options)?.let(AutofillValue::forList)
        View.AUTOFILL_TYPE_DATE -> if (t.part == Checkout.Part.CARD_EXPIRY) Checkout.date(card)?.let(AutofillValue::forDate) else null
        else -> Checkout.text(t.part, card, address, t.shape)?.let(AutofillValue::forText)
    }

    /** The fields a card fills: its own, and on a form with no address, the name. */
    private fun cardFields(f: Form) = f.card + if (f.place) emptyList() else f.address

    private fun cardShown(i: Item) = Shown(i.title, listOfNotNull(Card.brand(i.cardNumber), Card.masked(i.cardNumber).ifEmpty { null }).joinToString(" "))

    /** A card's number, expiry and code in this form's card fields, once you've confirmed it's you. */
    fun card(c: Context, f: Form, i: Item): Dataset? {
        val values = cardFields(f).mapNotNull { t -> value(t, i, null)?.let { t.id to it } }
        return if (values.isEmpty()) null else filled(c, "card-" + i.id, values, cardShown(i), null)
    }

    /**
     * A card on the list: picking it opens OhanPass to check it's you, so a card number is
     * only handed over once you've used your fingerprint or the master password.
     */
    private fun cardAsk(c: Context, f: Form, i: Item, n: Int, spec: InlinePresentationSpec?): Dataset =
        filled(c, null, cardFields(f).map { it.id to null }, cardShown(i), spec, sender(c, FillActivity.CARD, 100 + n) { putExtra(FillActivity.ITEM, i.id) })

    /** An address in this form's address fields. Null when it has nothing for them. */
    fun address(c: Context, f: Form, i: Item, spec: InlinePresentationSpec?): Dataset? {
        val a = i.address ?: return null
        val values = f.address.mapNotNull { t -> value(t, null, a)?.let { t.id to it } }
        return if (values.isEmpty()) null else filled(c, "address-" + i.id, values, Shown(i.title, a.short.ifEmpty { a.name }), spec)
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

    private fun sender(c: Context, mode: String, n: Int, extra: Intent.() -> Unit = {}): IntentSender =
        PendingIntent.getActivity(
            c, n, Intent(c, FillActivity::class.java).putExtra(FillActivity.MODE, mode).apply(extra),
            PendingIntent.FLAG_CANCEL_CURRENT or PendingIntent.FLAG_MUTABLE, mayOpen(),
        ).intentSender

    /**
     * Asks to save a sign-in when the form is sent, if it has a password field. A screen with only
     * a username is held, not saved, so the password screen after it brings the username along.
     */
    private fun save(f: Form): SaveInfo? {
        // The password fields' own request brings the save, with them and the username.
        if (f.early) return null
        if (f.pass.isEmpty()) {
            if (f.user.isEmpty() || f.card.isNotEmpty() || f.address.isNotEmpty()) return null
            return SaveInfo.Builder(SaveInfo.SAVE_DATA_TYPE_USERNAME, f.user.toTypedArray()).setFlags(SaveInfo.FLAG_DELAY_SAVE).build()
        }
        val type = SaveInfo.SAVE_DATA_TYPE_PASSWORD or if (f.user.isNotEmpty()) SaveInfo.SAVE_DATA_TYPE_USERNAME else 0
        return SaveInfo.Builder(type, f.pass.toTypedArray()).apply {
            if (f.user.isNotEmpty()) setOptionalIds(f.user.toTypedArray())
            setFlags(SaveInfo.FLAG_SAVE_ON_ALL_VIEWS_INVISIBLE)
        }.build()
    }

    /**
     * The open vault's answer: your cards and addresses on a checkout, the logins that belong
     * here, their codes for a code field, and "Search OhanPass" to pick any other login.
     */
    fun open(c: Context, f: Form, contents: Contents, codesLocked: Boolean, req: InlineSuggestionsRequest?): FillResponse {
        val now = System.currentTimeMillis()
        val sets = mutableListOf<Dataset>()
        var n = 0
        if (f.otp.isNotEmpty() && !codesLocked) {
            Fill.codes(contents, f.where).filter { it.otp!!.type != OtpType.HOTP }.take(3).forEach { i -> code(c, f, i, now, spec(req, n++))?.let(sets::add) }
        }
        if (f.card.isNotEmpty()) {
            Vault.shelf(contents).filter { it.kind == Kind.CARD && it.cardNumber.isNotEmpty() }.sortedByDescending { it.used }.take(4)
                .forEach { i -> sets += cardAsk(c, f, i, n, spec(req, n++)) }
        }
        if (f.place) {
            Vault.shelf(contents).filter { it.kind == Kind.ADDRESS }.sortedByDescending { it.used }.take(4)
                .forEach { i -> address(c, f, i, spec(req, n))?.let { sets += it; n++ } }
        }
        // On a sign-up or change-password form the suggestion comes first; elsewhere after your logins.
        if (f.signup && !f.early) sets += suggest(c, f, spec(req, n++))
        if (f.user.isNotEmpty() || (f.pass.isNotEmpty() && !f.early)) {
            Fill.logins(contents, f.where).take(4).forEach { i -> sets += login(c, f, i, spec(req, n++)) }
        }
        if (f.pass.isNotEmpty() && !f.signup) sets += suggest(c, f, spec(req, n++))
        if (f.user.isNotEmpty() || f.pass.isNotEmpty()) {
            sets += dataset(c, null, f.reach.map { it to null }, Shown("Search OhanPass", "Pick a login for ${place(c, f.where)}"), spec(req, n++), sender(c, FillActivity.PICK, 2))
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
            val ids = f.reach.toTypedArray()
            if (Build.VERSION.SDK_INT >= 33) setAuthentication(ids, auth, Presentations.Builder().setMenuPresentation(rv).apply { if (ip != null) setInlinePresentation(ip) }.build())
            else if (Build.VERSION.SDK_INT >= 30 && ip != null) setAuthentication(ids, auth, rv, ip)
            else setAuthentication(ids, auth, rv)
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
