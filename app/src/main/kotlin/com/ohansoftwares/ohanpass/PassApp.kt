package com.ohansoftwares.ohanpass

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Holds the one vault for the whole app, so it stays open (or locked) across screens. */
class PassApp : Application() {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var model: Model? = null

    fun model(demo: Boolean): Model {
        model?.let { if (it.demo == demo) return it; it.lock() }
        val m = if (demo) Model(this, MemoryStore(null), Prefs(this, "demo"), scope, demo = true)
        else Model(this, FileStore(this), Prefs(this, "pass"), scope, demo = false)
        model = m
        return m
    }

    override fun onCreate() {
        super.onCreate()
        // The strength meter's word lists load once, off the main thread, before they're needed.
        scope.launch(Dispatchers.Default) { com.ohansoftwares.ohanpass.core.Strength.check("warm up") }
        scope.launch(Dispatchers.Default) { Outside.shortcuts(this@PassApp) }
        // Turning the screen off locks the vault (Settings can change this).
        registerReceiver(object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) { model?.screenOff() }
        }, IntentFilter(Intent.ACTION_SCREEN_OFF))
    }
}
