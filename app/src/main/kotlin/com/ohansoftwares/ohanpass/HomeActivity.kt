package com.ohansoftwares.ohanpass

import android.content.Intent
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

    /** A .ohanpass backup opened from a files app or a chat. */
    private fun opened(i: Intent?) {
        if (i?.action != Intent.ACTION_VIEW) return
        val uri = i.data ?: return
        runCatching { Files.read(this, uri) }.onSuccess(model::peek).onFailure { model.note = "Couldn't read that file" }
    }

    override fun onStart() { super.onStart(); model.back() }

    override fun onStop() { super.onStop(); if (!isChangingConfigurations) model.left() }
}
