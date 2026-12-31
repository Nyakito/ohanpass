package com.ohansoftwares.ohanpass

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.ohansoftwares.ohanpass.ui.App

class HomeActivity : ComponentActivity() {
    private lateinit var model: Model

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(SystemBarStyle.dark(0), SystemBarStyle.dark(0))
        // Debug builds only: `--ez demo true` opens a made-up vault, for screenshots.
        val demo = BuildConfig.DEBUG && intent.getBooleanExtra("demo", false)
        // Secure screens: no screenshots or screen recording, and a blank card in recent apps.
        // Only the demo vault can be captured.
        if (!demo) window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        // Nothing typed here goes to another autofill service: the master password above all.
        window.decorView.importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
        model = (application as PassApp).model(demo)
        if (demo && savedInstanceState == null) Demo.start(model, intent)
        setContent { App(model, this) }
        opened(intent)
    }

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); opened(intent) }

    /**
     * Something from another app: a .ohanpass backup opened from a files app or a chat, or a 2FA
     * code's link (`otpauth://`, or Google Authenticator's transfer link). Other apps' exports come in
     * through Import, so OhanPass isn't offered for every file and every shared text.
     */
    private fun opened(i: Intent?) {
        when (i?.action) {
            Outside.ACTION -> i.getStringExtra(Outside.WHERE)?.let(model::go)
            Intent.ACTION_VIEW -> {
                val uri = i.data ?: return
                if (uri.scheme?.startsWith("otpauth") == true) { if (!model.link(uri.toString())) model.note = "That link isn't a 2FA code" }
                else file(uri)
            }
        }
        // Handled once: turning the phone or coming back mustn't bring it in again.
        setIntent(Intent(this, HomeActivity::class.java))
    }

    private fun file(uri: Uri) = runCatching { Files.read(this, uri) }.onSuccess { model.peek(it, uri) }.onFailure { model.note = "Couldn't read that file" }

    override fun onStart() { super.onStart(); model.back() }

    override fun onStop() {
        super.onStop()
        if (isChangingConfigurations) return
        model.left()
        // A new name takes effect once you've left, since switching it closes this screen.
        if (AppName.apply(this)) Outside.shortcuts(this)
    }
}
