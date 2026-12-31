package com.ohansoftwares.ohanpass.ui

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ohansoftwares.ohanpass.Bio
import com.ohansoftwares.ohanpass.Files
import com.ohansoftwares.ohanpass.Model
import com.ohansoftwares.ohanpass.core.Item
import com.ohansoftwares.ohanpass.core.Kind
import com.ohansoftwares.ohanpass.core.Share

/**
 * Sharing one item: sealed with five words, as a QR code for someone next to you or as a file
 * to send. The words go another way. Nothing goes online, and the rest of the vault stays here.
 */
@Composable
fun ShareSheet(model: Model, i: Item, activity: Activity, onSave: (String, ByteArray) -> Unit) {
    val context = LocalContext.current
    val made = model.shared
    var days by remember(i.id) { mutableIntStateOf(1) }
    var withCode by remember(i.id) { mutableStateOf(i.kind == Kind.CODE) }
    var typing by remember(i.id) { mutableStateOf(false) }
    var pw by remember(i.id) { mutableStateOf("") }
    val sender = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { model.away = false }
    val bio = Bio.available(activity) && model.bioOn
    val codeOnly = i.kind == Kind.CODE
    val blocked = codeOnly && model.codesLocked

    fun seal() = model.makeShare(i, days, withCode)
    // The password check runs as one slow step and sealing as the next, so it waits for the first to end.
    var checked by remember(i.id) { mutableStateOf(false) }
    LaunchedEffect(checked, model.busy) { if (checked && !model.busy) { checked = false; seal() } }
    // It's you sending a secret away, so OhanPass checks first, as it does before filling a card.
    fun go() {
        when {
            System.currentTimeMillis() - model.verifiedAt < FRESH -> seal()
            // A cancelled or failed fingerprint falls back to the master password, as at unlock.
            bio -> Bio.confirm(activity, "Share ${i.title}", ok = { model.verifiedAt = System.currentTimeMillis(); seal() }, failed = { m -> if (m != null) model.error = m; typing = true })
            else -> typing = true
        }
    }

    Column(Modifier.heightIn(max = 620.dp).verticalScroll(rememberScrollState())) {
        if (made == null) {
            Say("A sealed copy of ${i.title} for one person, without the rest of your vault. It opens in their OhanPass with five words that you give them another way: say them, or send them in a different app.", color = Grey)
            Spacer(Modifier.height(18.dp))
            Say("Opens for", size = 13.sp, color = Grey)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                listOf(1 to "1 day", 7 to "7 days").forEach { (d, name) -> Pill(name, Modifier.weight(1f), dark = days != d) { days = d } }
            }
            if (i.otp != null && !codeOnly) {
                Spacer(Modifier.height(14.dp))
                if (model.codesLocked) Say("The 2FA code stays behind while codes are locked.", size = 14.sp, color = Grey)
                else Row(Modifier.fillMaxWidth().press(sink = 0.98f) { withCode = !withCode }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Say("Include the 2FA code")
                        Say("They could then make your sign-in codes too.", size = 13.sp, color = Grey)
                    }
                    Toggle(withCode) { withCode = it }
                }
            }
            if (i.passkeys.isNotEmpty()) { Spacer(Modifier.height(10.dp)); Say("Passkeys stay behind: they can't be shared.", size = 14.sp, color = Grey) }
            Spacer(Modifier.height(20.dp))
            when {
                blocked -> Say("Codes are locked. Open them on the Codes tab to share this one.", color = Grey)
                typing -> {
                    Field(pw, { pw = it; model.error = null }, "Master password", secret = true, hidden = true, peek = true, mono = true, onDone = { if (pw.isNotEmpty()) model.checkPassword(pw) { checked = true } })
                    model.error?.let { Spacer(Modifier.height(10.dp)); Say(it, color = Red, size = 14.sp) }
                    Spacer(Modifier.height(12.dp))
                    Pill(if (model.busy) "Checking…" else "Seal it", Modifier.fillMaxWidth(), enabled = pw.isNotEmpty() && !model.busy) { model.checkPassword(pw) { checked = true } }
                }
                else -> {
                    model.error?.let { Say(it, color = Red, size = 14.sp); Spacer(Modifier.height(10.dp)) }
                    Pill(if (model.busy) "Sealing…" else "Seal it", Modifier.fillMaxWidth(), enabled = !model.busy) { go() }
                }
            }
        } else {
            val words = made.words.joinToString(" ")
            if (made.fitsQr) {
                QrCode(made.text, i.title, "For someone next to you: they scan it in OhanPass, on the Codes tab › + › Scan a QR code.")
                Spacer(Modifier.height(18.dp))
            } else {
                Say("Too much to fit in a QR code: send it as a file.", color = Grey)
                Spacer(Modifier.height(14.dp))
            }
            Column(Modifier.fillMaxWidth().card(24.dp, Raised).padding(18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Say("The five words", size = 13.sp, color = Grey)
                Spacer(Modifier.height(8.dp))
                DotText(words, size = 20.sp, align = TextAlign.Center)
            }
            Spacer(Modifier.height(10.dp))
            Say("Give them the words another way than the share. Anyone with both gets ${i.title}. After ${if (days == 1) "a day" else "$days days"} it won't open.", size = 14.sp, color = Grey)
            Spacer(Modifier.height(16.dp))
            Pill("Copy the words", Modifier.fillMaxWidth(), dark = true) { model.copy("Share words", words) }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Pill("Save file", Modifier.weight(1f), dark = true) { onSave(fileName(i), made.text.toByteArray()) }
                Pill("Send file", Modifier.weight(1f)) {
                    val send = runCatching { Files.share(context, fileName(i), made.text) }.getOrElse { model.note = "Couldn't make the file"; return@Pill }
                    model.away = true
                    runCatching { sender.launch(send) }.onFailure { model.away = false; model.note = "No app on this phone can send it" }
                }
            }
        }
    }
}

fun fileName(i: Item) = i.title.replace(Regex("[^A-Za-z0-9 ._-]"), "").trim().ifEmpty { "Item" }.take(40) + ".ohanshare"

private const val FRESH = 30_000L
