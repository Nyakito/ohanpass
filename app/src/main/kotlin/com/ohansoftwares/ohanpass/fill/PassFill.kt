package com.ohansoftwares.ohanpass.fill

import android.os.Build
import android.os.CancellationSignal
import android.service.autofill.AutofillService
import android.service.autofill.FillCallback
import android.service.autofill.FillRequest
import android.service.autofill.SaveCallback
import android.service.autofill.SaveRequest
import com.ohansoftwares.ohanpass.PassApp
import com.ohansoftwares.ohanpass.State

/**
 * OhanPass as Android's autofill service. While the vault is open it offers the logins that
 * belong to the form (and their 2FA codes for a code field). While it's locked it offers one
 * "Unlock OhanPass" suggestion; nothing about the vault can be known until then.
 */
class PassFill : AutofillService() {
    private val model get() = (application as PassApp).model(false)

    override fun onFillRequest(request: FillRequest, cancel: CancellationSignal, callback: FillCallback) {
        val structure = request.fillContexts.lastOrNull()?.structure ?: return callback.onSuccess(null)
        val form = Forms.read(structure) { Browsers.trusted(this, it) }
        if (form == null || form.empty || form.where.pkg == packageName) return callback.onSuccess(null)
        val inline = if (Build.VERSION.SDK_INT >= 30) request.inlineSuggestionsRequest else null
        val m = model
        val response = when (m.state) {
            State.SETUP -> null
            State.LOCKED -> Present.locked(this, form, inline)
            State.OPEN -> Present.open(this, form, m.contents, m.codesLocked, inline)
        }
        callback.onSuccess(response)
    }

    /**
     * A sign-in was sent: our screen asks whether to save it, unlocking first if needed. Android
     * hands over every screen of the sign-in, so a username typed a step before the password counts.
     */
    override fun onSaveRequest(request: SaveRequest, callback: SaveCallback) {
        val form = Forms.latest(request.fillContexts.map { it.structure }) { Browsers.trusted(this, it) }
        if (form == null || form.passValue.isEmpty() || form.where.pkg == packageName || model.state == State.SETUP) return callback.onSuccess()
        // With the vault open, a sign-in that's already in it needs no question.
        val m = model
        if (m.state == State.OPEN && com.ohansoftwares.ohanpass.core.Fill.saving(m.contents, form.where, form.userValue, form.passValue, System.currentTimeMillis()) == null) return callback.onSuccess()
        callback.onSuccess(Present.saveSender(this, form))
    }
}
