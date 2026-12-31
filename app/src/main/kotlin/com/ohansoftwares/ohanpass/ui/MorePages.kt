package com.ohansoftwares.ohanpass.ui

import android.app.Activity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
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
import com.ohansoftwares.ohanpass.BuildConfig
import com.ohansoftwares.ohanpass.Model
import com.ohansoftwares.ohanpass.core.Generator
import com.ohansoftwares.ohanpass.core.Recipe
import com.ohansoftwares.ohanpass.core.Strength
import com.ohansoftwares.ohanpass.core.Vault

// ---------- Generator ----------

@Composable
fun GeneratorPage(model: Model) {
    val r = model.recipe
    var pw by remember(r) { mutableStateOf(Generator.make(r)) }
    val bits = Generator.bits(r)
    fun set(n: Recipe) = model.changeRecipe(n)
    Column(Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(bottom = 120.dp)) {
        Header("Generator")
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).card(30.dp).padding(22.dp)) {
            Settling(pw, Modifier.fillMaxWidth().heightIn(min = 66.dp), size = if (pw.length > 28) 20.sp else 25.sp)
            Spacer(Modifier.height(18.dp))
            StrengthDots(bits)
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Say(Strength.LABELS[when { bits < 28 -> 0; bits < 40 -> 1; bits < 56 -> 2; bits < 72 -> 3; else -> 4 }], Modifier.weight(1f), size = 14.sp, weight = 500)
                Say("${bits.toInt()} bits · ${Strength.time(bits).let { if (it == "instantly") it else "$it to crack" }}", size = 14.sp, color = Grey)
            }
            Spacer(Modifier.height(20.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Pill("Copy", Modifier.weight(1f)) { model.copy("Password", pw); model.generated(pw) }
                RoundButton(Icons.REFRESH, "Make another", size = 52.dp) { pw = Generator.make(r) }
            }
        }
        Spacer(Modifier.height(16.dp))
        Choice(listOf(Recipe.Mode.RANDOM, Recipe.Mode.WORDS), r.mode, { if (it == Recipe.Mode.RANDOM) "Characters" else "Words" }, Modifier.padding(horizontal = 16.dp)) { set(r.copy(mode = it)) }
        Spacer(Modifier.height(16.dp))
        if (r.mode == Recipe.Mode.RANDOM) {
            Group(null) {
                Row(Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Say("Length", Modifier.weight(1f))
                    DotText("${r.length}", size = 24.sp)
                }
                DotSlider(r.length, Generator.LENGTHS, Modifier.padding(horizontal = 16.dp, vertical = 6.dp), "Length") { set(r.copy(length = it)) }
                Rule()
                Switch("Capitals  A–Z", r.upper) { set(r.copy(upper = it)) }
                Switch("Small letters  a–z", r.lower) { set(r.copy(lower = it)) }
                Switch("Numbers  0–9", r.digits) { set(r.copy(digits = it)) }
                Switch("Symbols  ! # \$ %", r.symbols) { set(r.copy(symbols = it)) }
                Rule()
                Switch("Leave out look-alikes  I l 1 O 0", r.clear) { set(r.copy(clear = it)) }
            }
        } else {
            Group(null) {
                Row(Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Say("Words", Modifier.weight(1f))
                    DotText("${r.words}", size = 24.sp)
                }
                DotSlider(r.words, Generator.WORD_COUNTS, Modifier.padding(horizontal = 16.dp, vertical = 6.dp), "Words") { set(r.copy(words = it)) }
                Rule()
                Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    Say("Between words", Modifier.padding(start = 4.dp, bottom = 8.dp), size = 14.sp, color = Grey)
                    Choice(listOf("-", ".", "_", " "), r.separator, { if (it == " ") "space" else it }) { set(r.copy(separator = it)) }
                }
                Rule()
                Switch("Capital first letters", r.capitals) { set(r.copy(capitals = it)) }
                Switch("Add a number", r.number) { set(r.copy(number = it)) }
            }
            Say("Words are easier to type and remember, and five of them are as strong as 12 random characters. The list is the EFF's 7,776 plain words.", Modifier.padding(horizontal = 28.dp, vertical = 12.dp), size = 13.sp, color = Grey)
        }
        if (model.contents.generated.isNotEmpty()) {
            Spacer(Modifier.height(20.dp))
            Row(Modifier.padding(start = 24.dp, end = 16.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Caption("Made recently", Modifier.weight(1f))
                Say("Clear", Modifier.press { model.clearGenerated() }.padding(8.dp), size = 13.sp, color = Grey, weight = 500)
            }
            Group(null) {
                model.contents.generated.forEachIndexed { n, g ->
                    if (n > 0) Rule()
                    FieldRow(date(g.at), g.password, mono = true, onCopy = { model.copy("Password", g.password) })
                }
            }
        }
    }
}

@Composable
private fun Switch(text: String, on: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().press(sink = 0.98f) { onChange(!on) }.padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Say(text, Modifier.weight(1f))
        Toggle(on, onChange = onChange)
    }
}

// ---------- Settings ----------

val LOCK_TIMES = listOf(0 to "Right away", 60 to "After 1 minute", 300 to "After 5 minutes", 900 to "After 15 minutes", 3600 to "After 1 hour")
val CLIP_TIMES = listOf(30 to "After 30 seconds", 60 to "After 1 minute", 120 to "After 2 minutes", 0 to "Never")

@Composable
fun SettingsPage(
    model: Model, activity: Activity,
    onAutoLock: () -> Unit, onClip: () -> Unit, onChangePassword: () -> Unit, onNewKit: () -> Unit, onBackup: () -> Unit, onRestore: () -> Unit,
) {
    val p = model.prefs
    var screenOff by remember { mutableStateOf(p.lockOnScreenOff) }
    val trash = model.contents.items.count { it.inTrash }
    Column(Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 40.dp)) {
        Header("Settings", onBack = { model.page = null })
        Spacer(Modifier.height(8.dp))
        Group("Unlocking") {
            if (Bio.available(activity) || model.bioOn) {
                Entry("Unlock with fingerprint", if (model.bioOn) "On" else "Off", onClick = { if (model.bioOn) model.bioTurnOff() else turnOnFingerprint(model, activity) }) {
                    Toggle(model.bioOn) { if (it) turnOnFingerprint(model, activity) else model.bioTurnOff() }
                }
                Rule()
            }
            Entry("Lock", LOCK_TIMES.firstOrNull { it.first == p.autoLock }?.second ?: "", onClick = onAutoLock) { Icon(Icons.ARROW_RIGHT, size = 18.dp, color = Grey) }
            Rule()
            Entry("Lock when the screen turns off", null, onClick = { screenOff = !screenOff; p.lockOnScreenOff = screenOff }) {
                Toggle(screenOff) { screenOff = it; p.lockOnScreenOff = it }
            }
        }
        Spacer(Modifier.height(20.dp))
        Group("Copying") {
            Entry("Clear copied passwords", CLIP_TIMES.firstOrNull { it.first == p.clipSeconds }?.second ?: "", onClick = onClip) { Icon(Icons.ARROW_RIGHT, size = 18.dp, color = Grey) }
        }
        Spacer(Modifier.height(20.dp))
        Group("2FA codes") {
            Entry("Codes need their own unlock", "A fingerprint or the master password before they show", onClick = { model.lockCodes(!model.codesLock) }) {
                Toggle(model.codesLock) { model.lockCodes(it) }
            }
            Rule()
            Entry("Import from another app", "Google Authenticator, Aegis, 2FAS, Bitwarden, Chrome, 1Password, Proton Pass", onClick = { model.page = "import" }) { Icon(Icons.ARROW_RIGHT, size = 18.dp, color = Grey) }
        }
        Spacer(Modifier.height(20.dp))
        Group("Master password") {
            Entry("Change master password", null, onClick = onChangePassword) { Icon(Icons.ARROW_RIGHT, size = 18.dp, color = Grey) }
            Rule()
            Entry("Make a new Emergency Kit", "The old kit's words stop working", onClick = onNewKit) { Icon(Icons.ARROW_RIGHT, size = 18.dp, color = Grey) }
        }
        Spacer(Modifier.height(20.dp))
        Group("Backup") {
            Entry("Back up the vault", "One sealed .ohanpass file", onClick = onBackup) { Icon(Icons.DOWNLOAD, size = 20.dp, color = Grey) }
            Rule()
            Entry("Restore from a backup", "Adds what's missing; keeps the newest of each", onClick = onRestore) { Icon(Icons.UPLOAD, size = 20.dp, color = Grey) }
        }
        Spacer(Modifier.height(20.dp))
        Group(null) {
            Entry("Trash", if (trash == 0) "Empty" else "$trash item${if (trash == 1) "" else "s"} · emptied after ${Vault.TRASH_DAYS} days", onClick = { model.page = "trash" }) { Icon(Icons.TRASH, size = 20.dp, color = Grey) }
        }
        Spacer(Modifier.height(28.dp))
        DotText("OhanPass ${BuildConfig.VERSION_NAME}", Modifier.fillMaxWidth(), size = 16.sp, color = Faint, align = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        Say("Sealed with AES-256-GCM. The key comes from your master password through Argon2id. The vault stays on this phone unless you save a backup.", Modifier.fillMaxWidth().padding(horizontal = 36.dp), size = 13.sp, color = Faint, align = TextAlign.Center)
    }
}

// ---------- Trash ----------

@Composable
fun TrashPage(model: Model, onEmpty: () -> Unit) {
    val now = System.currentTimeMillis()
    val items = model.contents.items.filter { it.inTrash }.sortedByDescending { it.trashed }
    Column(Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 40.dp)) {
        Header("Trash", onBack = { model.page = "settings" })
        if (items.isEmpty()) { Empty("Empty", "Things you delete wait here for ${Vault.TRASH_DAYS} days."); return@Column }
        Say("Things here are deleted for good after ${Vault.TRASH_DAYS} days.", Modifier.padding(horizontal = 24.dp, vertical = 8.dp), color = Grey, size = 14.sp)
        Spacer(Modifier.height(8.dp))
        Group(null) {
            items.forEachIndexed { n, i ->
                if (n > 0) Rule()
                Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 10.dp, top = 10.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Tile(i.title, i.kind, size = 40.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Say(i.title, weight = 500, lines = 1)
                        val left = Vault.daysLeft(i, now)
                        Say(if (left <= 1) "Deleted tomorrow" else "$left days left", size = 13.sp, color = Grey)
                    }
                    RoundButton(Icons.UNDO, "Put back ${i.title}", size = 40.dp, tint = Raised) { model.restore(i) }
                    Spacer(Modifier.width(6.dp))
                    RoundButton(Icons.CLOSE, "Delete ${i.title} for good", size = 40.dp, tint = Raised) { model.deleteForGood(i) }
                }
            }
        }
        Spacer(Modifier.height(20.dp))
        Pill("Empty the trash", Modifier.fillMaxWidth().padding(horizontal = 16.dp), danger = true, onClick = onEmpty)
    }
}
