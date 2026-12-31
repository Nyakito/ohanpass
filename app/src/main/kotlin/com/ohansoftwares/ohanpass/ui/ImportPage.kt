package com.ohansoftwares.ohanpass.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ohansoftwares.ohanpass.Incoming
import com.ohansoftwares.ohanpass.Model
import com.ohansoftwares.ohanpass.core.Kind

private data class Source(val name: String, val what: String, val steps: String)

private val SOURCES = listOf(
    Source("Google Authenticator", "Codes", "☰ › Transfer accounts › Export accounts. Scan its QR codes with this phone's camera, from a second phone or a computer screen. Google Authenticator blocks screenshots, so it can't be read on the same phone."),
    Source("Aegis", "Codes", "Settings › Import & export › Export, as an Aegis (.json) file, with or without a password. Then pick the file here."),
    Source("2FAS", "Codes", "Settings › 2FAS Backup › Export to file, with or without a password. Then pick the .2fas file here."),
    Source("Proton Authenticator", "Codes", "Settings › Export, as a .json file, with or without a password. Then pick the file here."),
    Source("Bitwarden", "Passwords, codes, cards and addresses", "Settings › Vault › Export vault, as .json or .csv. Choose the file type, not \"Password protected\". Logins keep their 2FA codes and passkeys; cards and identities come too, from .json."),
    Source("Chrome", "Passwords", "Settings › Password Manager › Settings › Export passwords. You get a .csv file."),
    Source("1Password", "Passwords and codes", "On a computer: File › Export › your account, as CSV."),
    Source("Proton Pass", "Passwords and codes", "Settings › Export, as CSV."),
    Source("Someone's OhanPass share", "One item", "Pick the .ohanshare file they sent you, or scan the QR code on their screen with Scan transfer QR codes. Then type the five words they gave you."),
    Source("Any other app", "Passwords or codes", "A .csv file with name, url, username and password columns, or a file of otpauth:// links, one a line."),
)

/** Bringing passwords and codes over from another app. Nothing goes online: it all reads files and QR codes. */
@Composable
fun ImportPage(model: Model, onPick: () -> Unit, onScan: () -> Unit) {
    Column(Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 40.dp)) {
        Header("Import", onBack = { model.page = if (model.tab == com.ohansoftwares.ohanpass.Tab.CODES) null else "settings" })
        Say("Bring your passwords and codes from another app. OhanPass reads the export here on the phone, then you decide what comes in.",
            Modifier.padding(horizontal = 24.dp, vertical = 4.dp), color = Grey, size = 14.sp)
        Spacer(Modifier.height(16.dp))
        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Pill("Pick an export file", Modifier.fillMaxWidth(), onClick = onPick)
            Pill("Scan transfer QR codes", Modifier.fillMaxWidth(), dark = true, onClick = onScan)
        }
        Spacer(Modifier.height(24.dp))
        Group("Where to find the export") {
            var open by remember { mutableStateOf<String?>(null) }
            SOURCES.forEachIndexed { n, s ->
                if (n > 0) Rule()
                Entry(s.name, if (open == s.name) s.steps else s.what, onClick = { open = if (open == s.name) null else s.name }) {
                    Icon(if (open == s.name) Icons.CLOSE else Icons.INFO, size = 18.dp, color = Grey)
                }
            }
        }
        Say("An export file holds your passwords or codes unsealed. Delete it once they're in.",
            Modifier.padding(horizontal = 28.dp, vertical = 16.dp), size = 13.sp, color = Grey)
    }
}

/** What's in an export, and what bringing it in will do. */
@Composable
fun IncomingSheet(model: Model, inc: Incoming, onDone: (deleteFile: Boolean) -> Unit) {
    val h = inc.haul
    val preview = remember(inc, model.contents) { model.preview(h) }
    val codes = h.items.count { it.otp != null }
    val logins = h.items.count { it.kind == Kind.LOGIN }
    val cards = h.items.count { it.kind == Kind.CARD }
    val addresses = h.items.count { it.kind == Kind.ADDRESS }
    val other = h.items.size - h.items.count { it.kind == Kind.LOGIN || it.kind == Kind.CODE || it.kind == Kind.CARD || it.kind == Kind.ADDRESS }
    val share = h.source == com.ohansoftwares.ohanpass.core.Share.SOURCE
    if (share) h.items.firstOrNull()?.let { i ->
        Say("Shared with you: ${i.title}, ${if (i.kind == Kind.ADDRESS) "an" else "a"} ${i.kind.label.lowercase().replace("2fa", "2FA").replace("wi-fi", "Wi-Fi")}${if (i.otp != null && i.kind != Kind.CODE) " with its 2FA code" else ""}.", size = 16.sp)
    } else Say("From ${h.source}: " + listOfNotNull(
        logins.takeIf { it > 0 }?.let { "$it login${if (it == 1) "" else "s"}" },
        codes.takeIf { it > 0 }?.let { "$it 2FA code${if (it == 1) "" else "s"}" },
        cards.takeIf { it > 0 }?.let { "$it card${if (it == 1) "" else "s"}" },
        addresses.takeIf { it > 0 }?.let { "$it address${if (it == 1) "" else "es"}" },
        other.takeIf { it > 0 }?.let { "$it other item${if (it == 1) "" else "s"}" },
    ).joinToString(", ") + ".", size = 16.sp)
    Spacer(Modifier.height(12.dp))
    Column(Modifier.card(24.dp, Raised)) {
        Entry("New items", null) { DotText("${preview.added}", size = 22.sp) }
        if (preview.attached > 0) { Rule(); Entry("Codes put on their logins", null) { DotText("${preview.attached}", size = 22.sp) } }
        if (preview.skipped > 0) { Rule(); Entry("Already in the vault", "Left out", null) { DotText("${preview.skipped}", size = 22.sp, color = Grey) } }
        if (h.skipped > 0) { Rule(); Entry("Couldn't be read", "Such as mOTP and Yandex codes", null) { DotText("${h.skipped}", size = 22.sp, color = Grey) } }
    }
    Spacer(Modifier.height(18.dp))
    val sealed = h.source in setOf("Google Authenticator")
    var delete by remember { mutableStateOf(inc.file != null && !sealed) }
    if (inc.file != null && !sealed) {
        Row(Modifier.fillMaxWidth().press(sink = 0.98f) { delete = !delete }.padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Say(if (share) "Delete the share file after" else "Delete the export file after", size = 15.sp)
                Say(if (share) "Once it's in your vault, the file isn't needed" else "It holds everything unsealed", size = 13.sp, color = Grey)
            }
            Toggle(delete) { delete = it }
        }
        Spacer(Modifier.height(12.dp))
    }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Pill("Not now", Modifier.weight(1f), dark = true) { model.importing = null }
        Pill(if (preview.added + preview.attached == 0) "Nothing new" else "Bring them in", Modifier.weight(1f), enabled = preview.added + preview.attached > 0) { onDone(delete) }
    }
}

/** An export sealed with a password: Aegis or 2FAS. */
@Composable
fun SealedSheet(model: Model, source: String, bytes: ByteArray) {
    var pw by remember(bytes) { mutableStateOf("") }
    val share = source == com.ohansoftwares.ohanpass.core.Share.SOURCE
    Say(if (share) "Someone shared an item with you. Type the five words they gave you." else "This $source export has a password. Type the one you chose when you exported it.", color = Grey)
    Spacer(Modifier.height(16.dp))
    Field(pw, { pw = it; model.error = null }, if (share) "The five words" else "Export password", secret = true, hidden = !share, peek = !share, mono = !share, onDone = { if (pw.isNotEmpty()) model.readImport(bytes, null, pw) })
    model.error?.let { Spacer(Modifier.height(10.dp)); Say(it, color = Red, size = 14.sp) }
    Spacer(Modifier.height(16.dp))
    Pill(if (model.busy) "Opening…" else "Open", Modifier.fillMaxWidth(), enabled = pw.isNotEmpty() && !model.busy) { model.readImport(bytes, null, pw) }
}
