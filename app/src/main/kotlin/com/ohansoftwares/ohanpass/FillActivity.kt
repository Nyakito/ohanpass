package com.ohansoftwares.ohanpass

import android.app.Activity
import android.content.Intent
import android.app.assist.AssistStructure
import android.os.Build
import android.os.Bundle
import android.view.inputmethod.InlineSuggestionsRequest
import com.ohansoftwares.ohanpass.fill.Browsers
import com.ohansoftwares.ohanpass.fill.Forms
import android.service.autofill.FillResponse
import android.view.View
import android.view.WindowManager
import android.view.autofill.AutofillManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import com.ohansoftwares.ohanpass.core.Fill
import com.ohansoftwares.ohanpass.core.Item
import com.ohansoftwares.ohanpass.fill.Present
import com.ohansoftwares.ohanpass.ui.Black
import com.ohansoftwares.ohanpass.ui.FillPicker
import com.ohansoftwares.ohanpass.ui.FillSave
import com.ohansoftwares.ohanpass.ui.FillSetup
import com.ohansoftwares.ohanpass.ui.FillSuggest
import com.ohansoftwares.ohanpass.ui.Lock

/**
 * What autofill opens: the lock screen when the vault is locked, a list to pick a login from,
 * a check that it's you before a card fills, or the question whether to save a sign-in. It answers Android and closes.
 */
class FillActivity : ComponentActivity() {
    companion object {
        const val MODE = "mode"
        const val UNLOCK = "unlock"
        const val PICK = "pick"
        const val SAVE = "save"
        const val SUGGEST = "suggest"
        const val CARD = "card"
        const val ITEM = "item"
        /** A check this recent (an unlock included) is enough to fill a card. */
        private const val FRESH = 30_000L
        const val PKG = "pkg"
        const val DOMAIN = "domain"
        const val BROWSER = "browser"
        const val USER = "user"
        const val PASS = "pass"
    }

    private lateinit var model: Model
    private var inline: InlineSuggestionsRequest? = null

    private fun structure(): AssistStructure? = intent.parcel(AutofillManager.EXTRA_ASSIST_STRUCTURE)

    @Suppress("DEPRECATION")
    private inline fun <reified T : android.os.Parcelable> Intent.parcel(key: String): T? =
        if (Build.VERSION.SDK_INT >= 33) getParcelableExtra(key, T::class.java) else getParcelableExtra(key) as? T

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(SystemBarStyle.dark(0), SystemBarStyle.dark(0))
        window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        window.decorView.importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
        model = (application as PassApp).model(false)
        val mode = intent.getStringExtra(MODE) ?: UNLOCK
        // What to fill comes with the intent Android sends, so it's always this request's form.
        val form = if (mode == SAVE) Present.saved(intent) else structure()?.let { s -> Forms.read(s) { Browsers.trusted(this, it) } }
        inline = if (Build.VERSION.SDK_INT >= 31) intent.parcel(AutofillManager.EXTRA_INLINE_SUGGESTIONS_REQUEST) else null
        if (form == null) { finish(); return }
        setContent {
            Box(Modifier.fillMaxSize().background(Black)) {
                when {
                    model.state == State.SETUP -> FillSetup { finish() }
                    model.state != State.OPEN -> Lock(model, this@FillActivity)
                    mode == SAVE -> FillSave(model, form, onDone = { finish() })
                    mode == SUGGEST -> FillSuggest(model, form, onUse = { pw, user -> reply(Present.password(this@FillActivity, form, pw, user)) }, onClose = { finish() })
                    // Just unlocked: answer with what's here (logins, a suggested password, search).
                    mode == UNLOCK -> androidx.compose.runtime.LaunchedEffect(Unit) {
                        reply(Present.open(this@FillActivity, form, model.contents, model.codesLocked, inline))
                    }
                    mode == CARD -> {
                        val card = model.contents.items.firstOrNull { it.id == intent.getStringExtra(ITEM) && !it.inTrash }
                        var checked by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
                        when {
                            card == null -> androidx.compose.runtime.LaunchedEffect(Unit) { finish() }
                            checked || System.currentTimeMillis() - model.verifiedAt < FRESH -> androidx.compose.runtime.LaunchedEffect(Unit) {
                                val d = Present.card(this@FillActivity, form, card) ?: return@LaunchedEffect finish()
                                model.usedItem(card.id)
                                reply(d)
                            }
                            else -> com.ohansoftwares.ohanpass.ui.KeyCheck(model, this@FillActivity, "Fill ${card.title}", onOk = { checked = true }, onCancel = { finish() }, why = "Your card number goes into the form only after OhanPass checks it's you.")
                        }
                    }
                    else -> FillPicker(model, form, onPick = { pick(form, it, mode) }, onClose = { finish() })
                }
            }
        }
    }

    private fun pick(form: com.ohansoftwares.ohanpass.fill.Form, i: Item, mode: String) {
        val r = model.rememberFill(i, form.where)
        // The code goes to the clipboard too, for the page that asks for it next.
        if (r.otp != null && !model.codesLocked) model.copyCode(r)
        val d = Present.login(this, form, r)
        if (mode == UNLOCK) reply(FillResponse.Builder().addDataset(d).build()) else reply(d)
    }

    private fun reply(result: android.os.Parcelable) {
        setResult(Activity.RESULT_OK, Intent().putExtra(AutofillManager.EXTRA_AUTHENTICATION_RESULT, result))
        finish()
    }

    override fun onStart() { super.onStart(); model.back() }

    /** The vault opened here locks on the same timer as in the app. */
    override fun onStop() { super.onStop(); if (!isChangingConfigurations) model.left() }
}
