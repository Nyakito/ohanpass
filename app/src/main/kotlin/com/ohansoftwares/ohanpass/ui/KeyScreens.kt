package com.ohansoftwares.ohanpass.ui

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ohansoftwares.ohanpass.Bio
import com.ohansoftwares.ohanpass.Model
import com.ohansoftwares.ohanpass.core.Item
import com.ohansoftwares.ohanpass.core.Kind

/** "Save a passkey for webauthn.io?": on the login for it, or on a new one. */
@Composable
fun KeySave(site: String, account: String, home: Item?, onSave: () -> Unit, onCancel: () -> Unit) {
    BackHandler(onBack = onCancel)
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(24.dp), verticalArrangement = Arrangement.Center) {
        Tile(home?.title ?: site, Kind.LOGIN, size = 64.dp)
        Spacer(Modifier.height(18.dp))
        DotText("Save passkey?", size = 26.sp)
        Spacer(Modifier.height(8.dp))
        Say(
            if (home != null) "For ${account.ifEmpty { "your account" }} on $site. It goes on your login ${home.title}, and you sign in with it instead of the password."
            else "For ${account.ifEmpty { "your account" }} on $site. It's kept in your vault, and you sign in with it instead of a password.",
            color = Grey,
        )
        Spacer(Modifier.height(24.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Pill("Not now", Modifier.weight(1f), dark = true, onClick = onCancel)
            Pill("Save", Modifier.weight(1f), onClick = onSave)
        }
    }
}

/** With the vault already open: a fingerprint or the master password, so a passkey or a card is only used by you. */
@Composable
fun KeyCheck(model: Model, activity: Activity, title: String, onOk: () -> Unit, onCancel: () -> Unit, why: String = "A passkey signs you in, so OhanPass checks first.") {
    BackHandler(onBack = onCancel)
    var pw by remember { mutableStateOf("") }
    val bio = Bio.available(activity) && model.bioOn
    fun ask() = Bio.confirm(activity, title, ok = { model.verifiedAt = System.currentTimeMillis(); onOk() }, failed = { m -> if (m != null) model.error = m })
    LaunchedEffect(Unit) { model.error = null; if (bio) ask() }
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding().padding(24.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        KeyDial(size = 110.dp, working = model.busy)
        Spacer(Modifier.height(24.dp))
        DotText("Is it you?", size = 26.sp)
        Spacer(Modifier.height(8.dp))
        Say(why, color = Grey, align = TextAlign.Center)
        Spacer(Modifier.height(24.dp))
        if (bio) { Pill("Use fingerprint", Modifier.fillMaxWidth()) { ask() }; Spacer(Modifier.height(12.dp)) }
        Field(pw, { pw = it; model.error = null }, "Master password", secret = true, hidden = true, peek = true, mono = true, onDone = { if (pw.isNotEmpty()) model.checkPassword(pw, onOk) })
        model.error?.let { Spacer(Modifier.height(10.dp)); Say(it, color = Red, size = 14.sp) }
        Spacer(Modifier.height(12.dp))
        Pill(if (model.busy) "Checking…" else "Continue", Modifier.fillMaxWidth(), dark = bio, enabled = pw.isNotEmpty() && !model.busy) { model.checkPassword(pw, onOk) }
        Spacer(Modifier.height(10.dp))
        Pill("Cancel", Modifier.fillMaxWidth(), dark = true, onClick = onCancel)
    }
}

/** A request OhanPass won't answer, and why. */
@Composable
fun KeyProblem(message: String, onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(24.dp), verticalArrangement = Arrangement.Center) {
        DotText("No passkey", size = 26.sp)
        Spacer(Modifier.height(8.dp))
        Say(message, color = Grey)
        Spacer(Modifier.height(24.dp))
        Pill("Close", Modifier.fillMaxWidth(), onClick = onClose)
    }
}
