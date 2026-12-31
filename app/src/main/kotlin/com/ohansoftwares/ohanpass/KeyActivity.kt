package com.ohansoftwares.ohanpass

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.annotation.RequiresApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.credentials.CreatePublicKeyCredentialRequest
import androidx.credentials.CreatePublicKeyCredentialResponse
import androidx.credentials.GetCredentialResponse
import androidx.credentials.GetPublicKeyCredentialOption
import androidx.credentials.PublicKeyCredential
import androidx.credentials.exceptions.CreateCredentialCancellationException
import androidx.credentials.exceptions.CreateCredentialUnknownException
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialUnknownException
import androidx.credentials.exceptions.domerrors.InvalidStateError
import androidx.credentials.exceptions.publickeycredential.CreatePublicKeyCredentialDomException
import androidx.credentials.provider.BeginGetCredentialResponse
import androidx.credentials.provider.BeginGetPublicKeyCredentialOption
import androidx.credentials.provider.CallingAppInfo
import androidx.credentials.provider.PendingIntentHandler
import com.ohansoftwares.ohanpass.core.WebAuthn
import com.ohansoftwares.ohanpass.keys.Keys
import com.ohansoftwares.ohanpass.ui.Black
import com.ohansoftwares.ohanpass.ui.KeyCheck
import com.ohansoftwares.ohanpass.ui.KeyProblem
import com.ohansoftwares.ohanpass.ui.KeySave
import com.ohansoftwares.ohanpass.ui.Lock

/**
 * What passkeys open: saving a new passkey, signing in with one, or unlocking so Android can
 * list them. A passkey is only made or used after you've shown it's you, just now: the unlock
 * itself, a fingerprint, or the master password. Only then is the site told you were verified.
 */
@RequiresApi(34)
class KeyActivity : ComponentActivity() {
    companion object {
        const val MODE = "mode"
        const val CREATE = "create"
        const val GET = "get"
        const val UNLOCK = "unlock"
        /** How recent an unlock counts as the check, so you aren't asked twice in a row. */
        private const val FRESH = 30_000L
    }

    private lateinit var model: Model
    private var problem by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(SystemBarStyle.dark(0), SystemBarStyle.dark(0))
        window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        window.decorView.importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
        model = (application as PassApp).model(false)
        when (intent.getStringExtra(MODE)) {
            CREATE -> create()
            GET -> get()
            UNLOCK -> unlock()
            else -> finish()
        }
    }

    private fun fresh() = System.currentTimeMillis() - model.verifiedAt < FRESH

    private fun show(content: @androidx.compose.runtime.Composable () -> Unit) = setContent {
        Box(Modifier.fillMaxSize().background(Black)) {
            val p = problem
            when {
                p != null -> KeyProblem(p) { finish() }
                model.state == State.SETUP -> KeyProblem("Open OhanPass and make your vault first.") { finish() }
                model.state != State.OPEN -> Lock(model, this@KeyActivity)
                else -> content()
            }
        }
    }

    /** The page's origin, and for an app its package (which goes in the client data). */
    private fun where(app: CallingAppInfo): Pair<String, String?>? {
        val origin = Keys.origin(this, app) ?: return null
        return origin to (if (origin.startsWith("https://")) null else app.packageName)
    }

    private fun host(origin: String) = if (origin.startsWith("https://")) origin.removePrefix("https://").substringBefore('/').substringBefore(':') else null

    // ---------- A new passkey ----------

    private fun create() {
        val req = PendingIntentHandler.retrieveProviderCreateCredentialRequest(intent) ?: return finish()
        val call = req.callingRequest as? CreatePublicKeyCredentialRequest ?: return finish()
        val (origin, pkg) = where(req.callingAppInfo) ?: return refuse("OhanPass doesn't recognise the app that asked.")
        val r = try { WebAuthn.create(call.requestJson, host(origin)) } catch (e: Exception) { return refuse(e.message ?: "The site's request couldn't be read.") }
        if (origin.startsWith("https://") && !WebAuthn.allowed(r.rpId, origin)) return refuse("This page can't make a passkey for ${r.rpId}.")
        val wasOpen = model.state == State.OPEN
        var checked by mutableStateOf(false)
        show {
            if (WebAuthn.exists(model.contents, r)) {
                androidx.compose.runtime.LaunchedEffect(Unit) { answerCreateError(CreatePublicKeyCredentialDomException(InvalidStateError(), "A passkey for this account is in OhanPass already")) }
                return@show
            }
            val home = WebAuthn.home(model.contents, r)
            when {
                // Just unlocked here, or a moment ago: that was the check.
                checked || !wasOpen || fresh() -> KeySave(r.rpName.ifBlank { r.rpId }, r.userName.ifBlank { r.displayName }, home, onSave = {
                    val made = WebAuthn.make(r, origin, pkg, verified = true, now = System.currentTimeMillis())
                    model.addPasskey(made.passkey, home)
                    val result = Intent()
                    PendingIntentHandler.setCreateCredentialResponse(result, CreatePublicKeyCredentialResponse(made.response))
                    setResult(Activity.RESULT_OK, result); finish()
                }, onCancel = { answerCreateError(CreateCredentialCancellationException("Not saved")) })
                else -> KeyCheck(model, this, "Save a passkey", onOk = { checked = true }, onCancel = { answerCreateError(CreateCredentialCancellationException("Not saved")) })
            }
        }
    }

    private fun answerCreateError(e: androidx.credentials.exceptions.CreateCredentialException) {
        val result = Intent()
        PendingIntentHandler.setCreateCredentialException(result, e)
        setResult(Activity.RESULT_OK, result); finish()
    }

    // ---------- Signing in ----------

    private fun get() {
        val req = PendingIntentHandler.retrieveProviderGetCredentialRequest(intent) ?: return finish()
        val option = req.credentialOptions.filterIsInstance<GetPublicKeyCredentialOption>().firstOrNull() ?: return finish()
        val id = intent.getStringExtra(Keys.PASSKEY) ?: return finish()
        val (origin, pkg) = where(req.callingAppInfo) ?: return refuse("OhanPass doesn't recognise the app that asked.")
        val r = try { WebAuthn.get(option.requestJson, host(origin)) } catch (e: Exception) { return refuse(e.message ?: "The site's request couldn't be read.") }
        if (origin.startsWith("https://") && !WebAuthn.allowed(r.rpId, origin)) return refuse("This page can't use passkeys for ${r.rpId}.")
        val wasOpen = model.state == State.OPEN
        var checked by mutableStateOf(false)
        fun sign() {
            val (item, passkey) = WebAuthn.find(model.contents, r).firstOrNull { it.second.id == id } ?: return refuse("That passkey isn't in the vault any more.")
            val json = WebAuthn.sign(passkey, r, origin, pkg, option.clientDataHash, verified = true)
            model.usedPasskey(item.id, passkey.id)
            val result = Intent()
            PendingIntentHandler.setGetCredentialResponse(result, GetCredentialResponse(PublicKeyCredential(json)))
            setResult(Activity.RESULT_OK, result); finish()
        }
        show {
            if (checked || !wasOpen || fresh()) androidx.compose.runtime.LaunchedEffect(Unit) { sign() }
            else KeyCheck(model, this, "Sign in with a passkey", onOk = { checked = true }, onCancel = {
                val result = Intent()
                PendingIntentHandler.setGetCredentialException(result, GetCredentialCancellationException("Canceled"))
                setResult(Activity.RESULT_OK, result); finish()
            })
        }
    }

    // ---------- Unlocking, so the list can be shown ----------

    private fun unlock() {
        val req = PendingIntentHandler.retrieveBeginGetCredentialRequest(intent) ?: return finish()
        show {
            androidx.compose.runtime.LaunchedEffect(Unit) {
                val options = req.beginGetCredentialOptions.filterIsInstance<BeginGetPublicKeyCredentialOption>()
                val result = Intent()
                PendingIntentHandler.setBeginGetCredentialResponse(result, BeginGetCredentialResponse(credentialEntries = Keys.entries(this@KeyActivity, model.contents, options, req.callingAppInfo)))
                setResult(Activity.RESULT_OK, result); finish()
            }
        }
    }

    private fun refuse(message: String) {
        problem = message
        show {}
        val result = Intent()
        when (intent.getStringExtra(MODE)) {
            CREATE -> PendingIntentHandler.setCreateCredentialException(result, CreateCredentialUnknownException(message))
            else -> PendingIntentHandler.setGetCredentialException(result, GetCredentialUnknownException(message))
        }
        setResult(Activity.RESULT_OK, result)
    }

    override fun onStart() { super.onStart(); model.back() }

    override fun onStop() { super.onStop(); if (!isChangingConfigurations) model.left() }
}
