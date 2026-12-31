package com.ohansoftwares.ohanpass

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PersistableBundle

/**
 * Copying secrets: marked sensitive, so Android's copy preview and the keyboard's
 * clipboard strip don't show them, and wiped after a while unless you copied something else since.
 */
class Clip(context: Context) {
    private val cm = context.getSystemService(ClipboardManager::class.java)
    private val main = Handler(Looper.getMainLooper())
    private var ours = false
    private val wipe = Runnable { if (ours) { runCatching { cm.clearPrimaryClip() }; ours = false } }

    init {
        // Another copy, from any app, replaces ours: don't wipe theirs later. Android tells us
        // a moment after our own copy too, so ours carry a tag. If the tag can't be read
        // (Android hides the clipboard from apps in the background), it's treated as theirs.
        cm.addPrimaryClipChangedListener {
            val mine = runCatching { cm.primaryClipDescription?.extras?.getBoolean(TAG) == true }.getOrDefault(false)
            if (!mine) { ours = false; main.removeCallbacks(wipe) }
        }
    }

    fun copy(label: String, text: String, secret: Boolean, seconds: Int) {
        val clip = ClipData.newPlainText(label, text)
        clip.description.extras = PersistableBundle().apply {
            putBoolean(TAG, true)
            if (secret) putBoolean(if (Build.VERSION.SDK_INT >= 33) ClipDescription.EXTRA_IS_SENSITIVE else "android.content.extra.IS_SENSITIVE", true)
        }
        cm.setPrimaryClip(clip)
        main.removeCallbacks(wipe)
        ours = secret
        if (secret && seconds > 0) main.postDelayed(wipe, seconds * 1000L)
    }

    private companion object { const val TAG = "com.ohansoftwares.ohanpass.copied" }

    /** On locking: anything of ours goes now. */
    fun wipeNow() { main.removeCallbacks(wipe); wipe.run() }
}
