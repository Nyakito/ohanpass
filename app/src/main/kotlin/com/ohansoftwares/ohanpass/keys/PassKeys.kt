package com.ohansoftwares.ohanpass.keys

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.CancellationSignal
import android.os.OutcomeReceiver
import androidx.annotation.RequiresApi
import androidx.credentials.exceptions.ClearCredentialException
import androidx.credentials.exceptions.CreateCredentialException
import androidx.credentials.exceptions.CreateCredentialUnknownException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.provider.AuthenticationAction
import androidx.credentials.provider.BeginCreateCredentialRequest
import androidx.credentials.provider.BeginCreateCredentialResponse
import androidx.credentials.provider.BeginCreatePublicKeyCredentialRequest
import androidx.credentials.provider.BeginGetCredentialRequest
import androidx.credentials.provider.BeginGetCredentialResponse
import androidx.credentials.provider.BeginGetPublicKeyCredentialOption
import androidx.credentials.provider.CallingAppInfo
import androidx.credentials.provider.CreateEntry
import androidx.credentials.provider.CredentialEntry
import androidx.credentials.provider.CredentialProviderService
import androidx.credentials.provider.ProviderClearCredentialStateRequest
import androidx.credentials.provider.PublicKeyCredentialEntry
import com.ohansoftwares.ohanpass.KeyActivity
import com.ohansoftwares.ohanpass.PassApp
import com.ohansoftwares.ohanpass.R
import com.ohansoftwares.ohanpass.State
import com.ohansoftwares.ohanpass.core.WebAuthn
import com.ohansoftwares.ohanpass.fill.Browsers
import java.security.MessageDigest
import java.time.Instant

/**
 * OhanPass as a passkey provider (Android 14 and newer). Android asks what OhanPass has for a
 * site; the answers here only list what's there. Making or using a passkey happens in
 * [KeyActivity], after a check that it's you.
 */
@RequiresApi(34)
class PassKeys : CredentialProviderService() {
    private val model get() = (application as PassApp).model(false)

    override fun onBeginCreateCredentialRequest(request: BeginCreateCredentialRequest, cancellationSignal: CancellationSignal, callback: OutcomeReceiver<BeginCreateCredentialResponse, CreateCredentialException>) {
        if (request !is BeginCreatePublicKeyCredentialRequest || model.state == State.SETUP) return callback.onResult(BeginCreateCredentialResponse())
        val entry = CreateEntry.Builder("OhanPass", Keys.intent(this, KeyActivity.CREATE, 10))
            .setDescription("The passkey is kept in your OhanPass vault, on this phone.")
            .setIcon(Icon.createWithResource(this, R.drawable.fill_icon))
            .build()
        callback.onResult(BeginCreateCredentialResponse(listOf(entry)))
    }

    override fun onBeginGetCredentialRequest(request: BeginGetCredentialRequest, cancellationSignal: CancellationSignal, callback: OutcomeReceiver<BeginGetCredentialResponse, GetCredentialException>) {
        val options = request.beginGetCredentialOptions.filterIsInstance<BeginGetPublicKeyCredentialOption>()
        val m = model
        if (options.isEmpty() || m.state == State.SETUP) return callback.onResult(BeginGetCredentialResponse())
        if (m.state != State.OPEN) {
            // Nothing about the vault can be known until it's open: one "Unlock" row.
            return callback.onResult(BeginGetCredentialResponse(authenticationActions = listOf(AuthenticationAction("Unlock OhanPass", Keys.intent(this, KeyActivity.UNLOCK, 11)))))
        }
        callback.onResult(BeginGetCredentialResponse(credentialEntries = Keys.entries(this, m.contents, options, request.callingAppInfo)))
    }

    override fun onClearCredentialStateRequest(request: ProviderClearCredentialStateRequest, cancellationSignal: CancellationSignal, callback: OutcomeReceiver<Void?, ClearCredentialException>) {
        callback.onResult(null)
    }
}

/** What the service and the screen share. */
@RequiresApi(34)
object Keys {
    const val PASSKEY = "passkey"

    fun intent(c: Context, mode: String, code: Int, passkey: String? = null): PendingIntent =
        PendingIntent.getActivity(
            c, code, Intent(c, KeyActivity::class.java).putExtra(KeyActivity.MODE, mode).apply { if (passkey != null) putExtra(PASSKEY, passkey) },
            PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

    /**
     * Where a request comes from: a browser on the list gives its page's origin; any other app
     * gets the origin WebAuthn defines for apps, from its signing certificate. Null when a
     * browser's certificate doesn't match the list.
     */
    fun origin(c: Context, app: CallingAppInfo): String? {
        val listed = runCatching { app.getOrigin(Browsers.json(c)) }.getOrElse { return null }
        if (listed != null) return listed.trimEnd('/')
        if (Browsers.listed(c, app.packageName)) return null
        val info = app.signingInfo
        val cert = (if (info.hasMultipleSigners()) info.apkContentsSigners.firstOrNull() else info.signingCertificateHistory.lastOrNull()) ?: return null
        return "android:apk-key-hash:" + WebAuthn.b64(MessageDigest.getInstance("SHA-256").digest(cert.toByteArray()))
    }

    /** The site a request names, if the page it comes from may use it. */
    fun rpFor(c: Context, rpId: String, app: CallingAppInfo?): Boolean {
        val o = app?.let { origin(c, it) } ?: return app == null
        return if (o.startsWith("https://")) WebAuthn.allowed(rpId, o) else true
    }

    fun entries(c: Context, contents: com.ohansoftwares.ohanpass.core.Contents, options: List<BeginGetPublicKeyCredentialOption>, app: CallingAppInfo?): List<CredentialEntry> {
        var code = 100
        return options.flatMap { o ->
            val r = runCatching { WebAuthn.get(o.requestJson, null) }.getOrNull() ?: return@flatMap emptyList()
            if (!rpFor(c, r.rpId, app)) return@flatMap emptyList()
            WebAuthn.find(contents, r).map { (i, p) ->
                PublicKeyCredentialEntry.Builder(c, p.userName.ifEmpty { i.username.ifEmpty { i.title } }, intent(c, KeyActivity.GET, code++, p.id), o)
                    .setDisplayName(p.displayName.ifEmpty { i.title })
                    .setIcon(Icon.createWithResource(c, R.drawable.fill_icon))
                    .apply { if (p.used > 0) setLastUsedTime(Instant.ofEpochMilli(p.used)) }
                    .build()
            }
        }
    }
}
