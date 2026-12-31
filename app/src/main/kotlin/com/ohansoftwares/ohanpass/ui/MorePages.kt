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
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import com.ohansoftwares.ohanpass.AppName
import com.ohansoftwares.ohanpass.Bio
import com.ohansoftwares.ohanpass.R
import com.ohansoftwares.ohanpass.BuildConfig
import com.ohansoftwares.ohanpass.Model
import com.ohansoftwares.ohanpass.core.Generator
import com.ohansoftwares.ohanpass.core.Health
import com.ohansoftwares.ohanpass.core.host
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
                Say("Clear", Modifier.press { model.clearGenerated() }.padding(8.dp), size = 13.sp, color = Red, weight = 500)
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
// Laid out like N files, as in the other Ohan apps: captioned groups of icon rows, and an About
// card. Switches and the chosen tab are red, as in N files, and the app's name is picked here.

val LOCK_TIMES = listOf(0 to "Right away", 60 to "After 1 minute", 300 to "After 5 minutes", 900 to "After 15 minutes", 3600 to "After 1 hour")
val CLIP_TIMES = listOf(30 to "After 30 seconds", 60 to "After 1 minute", 120 to "After 2 minutes", 0 to "Never")

private const val CHEVRON = "M9.500 6l6 6-6 6"
private const val SOURCE = "M8.500 7 3.500 12l5 5M15.500 7l5 5-5 5"
private const val NAME = "M4 18.500 8.500 5.500h1L14 18.500M5.700 14h6.600M16 9.500h4.500M16 14h4.500M16 18.500h4.500"
private const val SHIELD_OK = "M12 3.500 5 6v5.500c0 4.500 3 7.800 7 9 4-1.200 7-4.500 7-9V6zM9 12l2 2 4-4"
private const val SCREEN = "M7 3.500h10v17H7zM11 17.500h2"
private const val SYNC = "M4.500 10a7.700 7.700 0 0 1 13.600-3.300M19.500 14a7.700 7.700 0 0 1-13.600 3.300M18.500 3v4h-4M5.500 21v-4h4"
private const val FOLDER = "M3.500 6.500a1.500 1.500 0 0 1 1.500-1.500h4.500l2 2.500h7.500a1.500 1.500 0 0 1 1.500 1.500v8.500a1.500 1.500 0 0 1-1.500 1.500h-14a1.500 1.500 0 0 1-1.500-1.500z"
private const val PULSE = "M3.500 12h4l2-5 4 10 2-5h5"

/** A caption and a card of rows; put a [Rule] between rows. */
@Composable
fun SettingsGroup(caption: String, content: @Composable ColumnScope.() -> Unit) {
    Spacer(Modifier.height(20.dp))
    Caption(caption, Modifier.padding(start = 6.dp, bottom = 9.dp))
    Column(Modifier.fillMaxWidth().card(24.dp), content = content)
}

/** One row: a line icon, a title, a grey line under it, and a chevron or a control. */
@Composable
fun Setting(
    icon: String, title: String, detail: String? = null, enabled: Boolean = true, onClick: (() -> Unit)? = null,
    end: @Composable RowScope.() -> Unit = { if (onClick != null) Icon(CHEVRON, size = 18.dp, color = Faint) },
) {
    Row(
        Modifier.fillMaxWidth().alpha(if (enabled) 1f else 0.4f)
            .then(if (onClick != null) Modifier.press(title, enabled = enabled, sink = 0.98f, onClick = onClick) else Modifier)
            .padding(horizontal = 18.dp, vertical = 15.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, size = 20.dp, color = Grey)
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Say(title, size = 16.sp)
            if (detail != null) Say(detail, size = 13.sp, color = Grey)
        }
        Spacer(Modifier.width(12.dp))
        end()
    }
}

/** A row with a switch; the whole row flips it. */
@Composable
fun SettingSwitch(icon: String, title: String, detail: String?, on: Boolean, onChange: (Boolean) -> Unit) =
    Setting(icon, title, detail, onClick = { onChange(!on) }) { Toggle(on, onChange = onChange) }

@Composable
fun SettingsPage(
    model: Model, activity: Activity,
    onAutoLock: () -> Unit, onClip: () -> Unit, onChangePassword: () -> Unit, onNewKit: () -> Unit, onBackup: () -> Unit, onRestore: () -> Unit,
    top: @Composable ColumnScope.() -> Unit = {},
) {
    val p = model.prefs
    val context = LocalContext.current
    // Away while the mail app is open, so the vault doesn't lock under it; back when it closes.
    val mailer = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()) { model.away = false }
    var mailing by remember { mutableStateOf<android.content.Intent?>(null) }
    var mailApps by remember { mutableStateOf(emptyList<Pair<String, String>>()) }
    fun send(i: android.content.Intent) {
        mailing = null
        model.away = true
        runCatching { mailer.launch(i) }.onFailure { model.away = false; model.note = "No app on this phone can send it" }
    }
    /** One mail app: straight to it. More: you pick. None: any app that takes a file. */
    fun mail() {
        val bytes = model.backupBytes() ?: return
        val i = runCatching { com.ohansoftwares.ohanpass.Files.mail(context, model.backupName(), bytes) }.getOrElse { model.note = "Couldn't make the backup"; return }
        val apps = com.ohansoftwares.ohanpass.Files.mailApps(context, i)
        when (apps.size) {
            0 -> send(android.content.Intent.createChooser(i, "Send the backup"))
            1 -> send(android.content.Intent(i).setPackage(apps[0].first))
            else -> { mailApps = apps; mailing = i }
        }
    }
    var screenOff by remember { mutableStateOf(p.lockOnScreenOff) }
    var name by remember { mutableStateOf(AppName.current(context)) }
    var naming by remember { mutableStateOf(false) }
    val trash = model.contents.items.count { it.inTrash }
    var joinPassword by remember { mutableStateOf("") }
    val folder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        model.away = false
        if (uri != null) model.syncTo(uri)
    }
    fun pickFolder() { model.away = true; runCatching { folder.launch(null) }.onFailure { model.away = false; model.note = "This phone has no folder picker" } }
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            Header("Settings", onBack = { model.page = null })
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).navigationBarsPadding().padding(horizontal = 16.dp).padding(bottom = 40.dp)) {
                top()
                SettingsGroup("General") {
                    Setting(NAME, "App name", name.label, onClick = { naming = true })
                    Rule()
                    SettingSwitch(Icons.GLOBE, "Site icons", if (model.siteIcons) "Each website's icon, fetched from that site only" else "Off: letters. App logins show their app's icon either way", model.siteIcons) { model.useSiteIcons(it) }
                }
                SettingsGroup("Unlocking") {
                    if (Bio.available(activity) || model.bioOn) {
                        SettingSwitch(Icons.FINGER, "Unlock with fingerprint", if (model.bioOn) "The master password every two weeks" else "Off", model.bioOn) {
                            if (it) turnOnFingerprint(model, activity) else model.bioTurnOff()
                        }
                        Rule()
                    }
                    Setting(Icons.TIMER, "Lock", LOCK_TIMES.firstOrNull { it.first == p.autoLock }?.second, onClick = onAutoLock)
                    Rule()
                    SettingSwitch(SCREEN, "Lock when the screen turns off", null, screenOff) { screenOff = it; p.lockOnScreenOff = it }
                }
                SettingsGroup("2FA codes") {
                    SettingSwitch(Icons.DIAL, "Codes need their own unlock", "A fingerprint or the master password before they show", model.codesLock) { model.lockCodes(it) }
                    Rule()
                    Setting(Icons.DOWNLOAD, "Import from another app", "Google Authenticator, Aegis, 2FAS, Proton Authenticator, Bitwarden, Chrome, 1Password, Proton Pass", onClick = { model.page = "import" })
                }
                SettingsGroup("Vault") {
                    Setting(PULSE, "Password health", "Weak, reused and old passwords", onClick = { model.page = "health" })
                    Rule()
                    Setting(Icons.COPY, "Clear copied passwords", CLIP_TIMES.firstOrNull { it.first == p.clipSeconds }?.second, onClick = onClip)
                    Rule()
                    Setting(Icons.TRASH, "Trash", if (trash == 0) "Empty" else "$trash item${if (trash == 1) "" else "s"} · emptied after ${Vault.TRASH_DAYS} days", onClick = { model.page = "trash" })
                }
                SettingsGroup("Backup") {
                    Setting(Icons.DOWNLOAD, "Back up the vault", "One sealed .ohanpass file", onClick = onBackup)
                    Rule()
                    Setting(Icons.MAIL, "Email a backup", "The sealed file, sent to yourself from your mail app", onClick = ::mail)
                    Rule()
                    Setting(Icons.UPLOAD, "Restore from a backup", "Adds what's missing; keeps the newest of each", onClick = onRestore)
                }
                SettingsGroup("Sync") {
                    val name = model.syncName
                    if (name == null) {
                        Setting(SYNC, "Sync with a folder", "Keeps your phones the same through one sealed file, in a folder Syncthing, Nextcloud or Google Drive keeps in step", onClick = ::pickFolder)
                    } else {
                        val last = model.syncedAt
                        Setting(SYNC, "Syncing through $name", model.syncProblem ?: if (last == 0L) "Not yet" else if (System.currentTimeMillis() - last < 60_000) "In step just now" else "Last in step " + android.text.format.DateUtils.getRelativeTimeSpanString(last, System.currentTimeMillis(), 60_000L), onClick = { model.sync(); if (model.syncProblem == null) model.note = "Syncing" })
                        Rule()
                        Setting(FOLDER, "Choose another folder", null, onClick = ::pickFolder)
                        Rule()
                        Setting(Icons.CLOSE, "Stop syncing", "This phone keeps everything; the file stays in the folder", onClick = { model.syncOff() })
                    }
                }
                SettingsGroup("Master password") {
                    Setting(Icons.KEY, "Change master password", null, onClick = onChangePassword)
                    Rule()
                    Setting(Icons.PRINT, "Make a new Emergency Kit", "The old kit's words stop working", onClick = onNewKit)
                }
                About(model)
            }
        }
        Panel(model.joining != null, onClose = { model.dontJoin(); joinPassword = ""; model.error = null }, title = "Another vault is in that folder") {
            Say("It was made on another phone. To sync with it, join it: what's in this phone's vault goes into it, and from then on this phone opens with that vault's master password and Emergency Kit. This phone's own password and kit stop working, and fingerprint unlock needs turning on again.", size = 14.sp, color = Grey)
            Spacer(Modifier.height(16.dp))
            Field(joinPassword, { joinPassword = it; model.error = null }, "That vault's master password", secret = true, hidden = true, peek = true, mono = true,
                onDone = { if (joinPassword.isNotEmpty()) model.join(joinPassword) { joinPassword = "" } })
            model.error?.let { Spacer(Modifier.height(8.dp)); Say(it, color = Red, size = 14.sp) }
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Pill("Not this folder", Modifier.weight(1f), dark = true) { model.dontJoin(); joinPassword = ""; model.error = null }
                Pill(if (model.busy) "Joining…" else "Join it", Modifier.weight(1f), enabled = joinPassword.isNotEmpty() && !model.busy) { model.join(joinPassword) { joinPassword = "" } }
            }
        }
        Panel(naming, onClose = { naming = false }, title = "App name") {
            Say("The name under the icon on your home screen. It changes when you leave the app, and your launcher may move the icon.", size = 14.sp, color = Grey)
            Spacer(Modifier.height(12.dp))
            Column(Modifier.fillMaxWidth().card(24.dp, Raised)) {
                AppName.all.forEachIndexed { i, n ->
                    if (i > 0) Rule()
                    Entry(n.label, onClick = { AppName.choose(context, n); name = n; naming = false; model.note = "${n.label.trim()} when you leave the app" }) {
                        if (n === name) Icon(Icons.CHECK, size = 20.dp)
                    }
                }
            }
        }
        Panel(mailing != null, onClose = { mailing = null }, title = "Email a backup") {
            Say("Pick your mail app, then send it to yourself. The file is sealed: it opens only with your master password or Emergency Kit.", size = 14.sp, color = Grey)
            Spacer(Modifier.height(12.dp))
            Column(Modifier.fillMaxWidth().card(24.dp, Raised)) {
                mailApps.forEachIndexed { n, (pkg, label) ->
                    if (n > 0) Rule()
                    Entry(label, onClick = { mailing?.let { send(android.content.Intent(it).setPackage(pkg)) } }) { Icon(Icons.MAIL, size = 20.dp, color = Grey) }
                }
            }
        }
    }
}

/** The About card, then where the code lives and what the app keeps to itself. */
@Composable
private fun About(model: Model) {
    val context = LocalContext.current
    val repo = "https://github.com/Nyakito/ohanpass"
    fun open(url: String) = runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.onFailure { model.note = "No browser to open it" }
    SettingsGroup("About") {
        Column(Modifier.fillMaxWidth().padding(vertical = 26.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(68.dp).clip(RoundedCornerShape(22.dp)).background(Black), contentAlignment = Alignment.Center) {
                Image(painterResource(R.drawable.icon_front), null, Modifier.size(96.dp))
            }
            Spacer(Modifier.height(16.dp))
            DotText("OhanPass", size = 26.sp)
            Spacer(Modifier.height(4.dp))
            Say("Version ${BuildConfig.VERSION_NAME}", size = 13.sp, color = Grey)
            Spacer(Modifier.height(18.dp))
            Rule()
            Spacer(Modifier.height(16.dp))
            Say("Made by", size = 12.sp, color = Grey)
            Say("Ohan Softwares", size = 15.sp, weight = 500)
        }
    }
    Spacer(Modifier.height(10.dp))
    Column(Modifier.fillMaxWidth().card(24.dp)) {
        Setting(SHIELD_OK, "Privacy", "Sealed with AES-256-GCM under a key from your master password (Argon2id). It stays on this phone unless you save or email a backup or turn on sync, and then only sealed. Site icons, when on, ask each website for its own icon and nothing else. OhanPass has no servers. No ads, no tracking.")
        Rule()
        Setting(SOURCE, "Source code", "Free and open, GPL-3.0", onClick = { open(repo) })
        Rule()
        Setting(Icons.MESSAGE, "Report a problem", "Opens the issues page", onClick = { open("$repo/issues") })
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
                    ItemTile(model, i, size = 40.dp)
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

// ---------- Password health ----------

@Composable
fun HealthPage(model: Model) {
    val contents = model.contents
    val report by androidx.compose.runtime.produceState<Health.Report?>(null, contents) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { Health.check(contents, System.currentTimeMillis()) }
    }
    Column(Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 40.dp)) {
        Header("Health", onBack = { model.page = "settings" })
        val r = report ?: run { Say("Checking…", Modifier.padding(24.dp), color = Grey); return@Column }
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).card(30.dp).padding(22.dp)) {
            Row(verticalAlignment = Alignment.Bottom) {
                DotText("${r.score}", size = 56.sp, color = if (r.score < 50) Red else White)
                Say("  / 100", Modifier.padding(bottom = 8.dp), color = Grey)
            }
            Spacer(Modifier.height(12.dp))
            StrengthDots(r.score.toDouble())
            Spacer(Modifier.height(12.dp))
            Say(
                when {
                    r.checked == 0 -> "No logins with passwords yet."
                    r.flagged.isEmpty() -> "All ${r.checked} logins look good."
                    else -> "${r.flagged.size} of ${r.checked} logins could be safer."
                }, size = 15.sp,
            )
            Say("Worked out on this phone. Nothing is sent anywhere.", size = 13.sp, color = Grey)
        }
        @Composable
        fun list(caption: String, why: String, items: List<com.ohansoftwares.ohanpass.core.Item>, detail: (com.ohansoftwares.ohanpass.core.Item) -> String) {
            if (items.isEmpty()) return
            Spacer(Modifier.height(22.dp))
            Caption("$caption · ${items.size}", Modifier.padding(start = 24.dp, bottom = 4.dp))
            Say(why, Modifier.padding(horizontal = 24.dp).padding(bottom = 10.dp), size = 13.sp, color = Grey)
            Group(null) {
                items.forEachIndexed { n, i ->
                    if (n > 0) Rule()
                    Row(Modifier.fillMaxWidth().press(sink = 0.98f) { model.openId = i.id }.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        ItemTile(model, i, size = 38.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Say(i.title, weight = 500, lines = 1)
                            Say(detail(i), size = 13.sp, color = Grey, lines = 1)
                        }
                        Icon(Icons.ARROW_RIGHT, size = 18.dp, color = Faint)
                    }
                }
            }
        }
        list("Weak", "Easy to guess. Make a new one with the generator.", r.weak) { Strength.check(it.password).label }
        val reusedBy = r.reused.flatMap { g -> g.map { it to g.size } }.toMap()
        list("Reused", "One leak opens all of these. Give each its own.", r.reused.flatten()) { "Same password on ${(reusedBy[it] ?: 1) - 1} other login${if ((reusedBy[it] ?: 1) == 2) "" else "s"}" }
        list("Old", "Not changed for over a year.", r.old) { "Since ${date(Health.since(it))}" }
        list("No 2FA code", "These sites offer sign-in codes. Turn 2FA on there, then add the code here.", r.noCode) { it.urls.firstOrNull()?.let(::host).orEmpty() }
    }
}
