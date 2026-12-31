package com.ohansoftwares.ohanpass.ui

import android.app.Activity
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ohansoftwares.ohanpass.EmergencyKit
import com.ohansoftwares.ohanpass.Files
import com.ohansoftwares.ohanpass.Model
import com.ohansoftwares.ohanpass.State
import com.ohansoftwares.ohanpass.Tab
import com.ohansoftwares.ohanpass.Qr
import com.ohansoftwares.ohanpass.ScanFor
import com.ohansoftwares.ohanpass.core.Kind
import android.Manifest
import android.content.pm.PackageManager
import android.provider.DocumentsContract
import androidx.activity.result.PickVisualMediaRequest
import androidx.compose.runtime.rememberCoroutineScope
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private sealed interface Screen
private data object Home : Screen
private data class Open(val id: String) : Screen
private data class Edit(val id: String) : Screen
private data class Page(val name: String) : Screen

@Composable
fun App(model: Model, activity: Activity) {
    val context = LocalContext.current
    // Files waiting for the picker to say where they go.
    var pendingBytes by remember { mutableStateOf<ByteArray?>(null) }
    var kitWords by remember { mutableStateOf<List<String>?>(null) }
    var adding by remember { mutableStateOf(false) }
    var trashing by remember { mutableStateOf(false) }
    var emptying by remember { mutableStateOf(false) }
    var qr by remember { mutableStateOf(false) }
    var history by remember { mutableStateOf(false) }
    var sharing by remember { mutableStateOf(false) }
    var autoLock by remember { mutableStateOf(false) }
    var clipTime by remember { mutableStateOf(false) }
    var changing by remember { mutableStateOf(false) }
    var newKitAsk by remember { mutableStateOf(false) }
    var addingCode by remember { mutableStateOf(false) }
    var purpose by remember { mutableStateOf(ScanFor.CODE) }
    val scope = rememberCoroutineScope()

    fun saved(where: String) { model.note = "Saved to $where" }
    var filling by remember { mutableStateOf(isAutofill(context)) }
    // Checked again each time OhanPass comes back, as the service can be changed in the phone's settings.
    androidx.lifecycle.compose.LifecycleResumeEffect(Unit) { filling = isAutofill(context); onPauseOrDispose {} }
    val setAutofill = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        model.away = false
        filling = isAutofill(context)
        if (filling) model.note = "OhanPass fills your sign-ins now"
    }
    val onSetAutofill = {
        model.away = true
        runCatching {
            setAutofill.launch(android.content.Intent(android.provider.Settings.ACTION_REQUEST_SET_AUTOFILL_SERVICE).setData(Uri.parse("package:${context.packageName}")))
        }.onFailure { model.away = false; model.note = "Pick OhanPass in the phone's autofill settings" }
        Unit
    }
    val create = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri: Uri? ->
        model.away = false
        val b = pendingBytes; pendingBytes = null
        if (uri != null && b != null) runCatching { Files.write(context, uri, b) }.onSuccess { saved("the folder you picked") }.onFailure { model.note = "Couldn't save the file" }
    }
    val createPdf = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri: Uri? ->
        model.away = false
        val b = pendingBytes; pendingBytes = null
        if (uri != null && b != null) runCatching { Files.write(context, uri, b) }.onSuccess { saved("the folder you picked") }.onFailure { model.note = "Couldn't save the file" }
    }
    /** Saves through the file picker, or straight to Downloads on phones without one. */
    fun save(name: String, mime: String, bytes: ByteArray) {
        model.away = true
        pendingBytes = bytes
        runCatching { if (mime == "application/pdf") createPdf.launch(name) else create.launch(name) }.onFailure {
            pendingBytes = null; model.away = false
            runCatching { Files.toDownloads(context, name, mime, bytes) }.onSuccess { saved("Downloads") }.onFailure { model.note = "Couldn't save the file" }
        }
    }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        model.away = false
        uri?.let { runCatching { Files.read(context, it) }.onSuccess { b -> model.peek(b, it, backupOnly = true) }.onFailure { model.note = "Couldn't read that file" } }
    }
    val getFile = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        model.away = false
        uri?.let { runCatching { Files.read(context, it) }.onSuccess { b -> model.peek(b, it, backupOnly = true) }.onFailure { model.note = "Couldn't read that file" } }
    }
    fun restore() {
        model.away = true
        runCatching { pick.launch(arrayOf("application/octet-stream", "*/*")) }
            .recoverCatching { getFile.launch("application/octet-stream") }
            .onFailure { model.away = false; model.note = "Open the .ohanpass file from your files app" }
    }
    // ---------- Codes: the camera, screenshots and export files ----------
    // Each result clears "away": a permission dialog or a picker sheet over OhanPass doesn't stop it,
    // so coming back doesn't clear it, and leaving later wouldn't lock.
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        model.away = false
        if (ok) model.scanning = purpose else model.note = "OhanPass needs the camera to scan QR codes"
    }
    fun scan(p: ScanFor) {
        addingCode = false; purpose = p
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) model.scanning = p
        else { model.away = true; camera.launch(Manifest.permission.CAMERA) }
    }
    val pictures = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
        model.away = false
        if (uri == null) return@rememberLauncherForActivityResult
        val p = purpose
        scope.launch {
            val found = withContext(Dispatchers.Default) { runCatching { Qr.picture(context, uri) }.getOrNull() }
            when {
                found == null -> model.note = "Couldn't open that picture"
                found.isEmpty() -> model.note = "No QR code in that picture"
                // Every code in it is tried: a screenshot can hold more than one.
                found.map { model.link(it, p) }.none { it } -> model.note = "That QR code isn't a 2FA code"
            }
        }
    }
    fun picture(p: ScanFor) {
        addingCode = false; purpose = p; model.away = true
        runCatching { pictures.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }.onFailure { model.away = false; model.note = "No photo picker on this phone" }
    }
    val exportFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        model.away = false
        uri?.let { runCatching { Files.read(context, it) }.onSuccess { b -> model.peek(b, it) }.onFailure { model.note = "Couldn't read that file" } }
    }
    fun pickExport() {
        model.away = true
        runCatching { exportFile.launch(arrayOf("*/*")) }.onFailure { model.away = false; model.note = "Share the export to OhanPass from your files app" }
    }
    fun brought(delete: Boolean) {
        val file = model.importing?.file
        val r = model.bringIn() ?: return
        model.importing = null
        val gone = delete && file != null && runCatching { DocumentsContract.deleteDocument(context.contentResolver, file) }.getOrDefault(false)
        model.note = listOfNotNull(
            "${r.added} added",
            r.attached.takeIf { it > 0 }?.let { "$it code${if (it == 1) "" else "s"} on logins" },
            if (delete && file != null) (if (gone) "file deleted" else "delete the file yourself") else null,
        ).joinToString(" · ")
    }

    fun backup() { model.backupBytes()?.let { save(model.backupName(), "application/octet-stream", it) } }
    fun kitPdf(words: List<String>) = save(EmergencyKit.name(), "application/pdf", EmergencyKit.pdf(context, words))

    LaunchedEffect(model.note) { if (model.note != null) { delay(2200); model.note = null } }

    Box(Modifier.fillMaxSize().background(Black)) {
        // Unlocking zooms through the keyhole: the lock screen grows and fades as the vault comes in.
        AnimatedContent(
            if (model.state == State.OPEN && model.needsPassword) "new" else model.state.name, label = "gate",
            transitionSpec = {
                if (targetState == State.OPEN.name) (fadeIn(tween(260, 120)) + scaleIn(spring(dampingRatio = 0.85f, stiffness = 300f), 0.94f)) togetherWith (fadeOut(tween(220)) + scaleOut(tween(320), 1.5f))
                else fadeIn(tween(200)) togetherWith fadeOut(tween(200))
            },
        ) { s ->
            when (s) {
                State.SETUP.name -> Setup(model, activity, onRestore = ::restore, onPdf = ::kitPdf)
                State.LOCKED.name -> Lock(model, activity)
                "new" -> NewPassword(model)
                else -> Vault(model, activity, onNew = { adding = true }, onAddCode = { addingCode = true }, onPickExport = ::pickExport, onScanTransfer = { scan(ScanFor.CODE) }, onScanForEditor = { scan(ScanFor.EDITOR) }, onTrash = { trashing = true }, onQr = { qr = true }, onHistory = { history = true }, onShare = { model.shared = null; model.error = null; sharing = true },
                    onAutoLock = { autoLock = true }, onClip = { clipTime = true }, onChange = { changing = true }, onNewKit = { newKitAsk = true },
                    onBackup = ::backup, onRestore = ::restore, onEmpty = { emptying = true }, filling = filling, onSetAutofill = onSetAutofill)
            }
        }

        // ---------- Panels ----------
        val open = model.state == State.OPEN
        Panel(adding && open, onClose = { adding = false }, title = "Add") {
            Kind.entries.chunked(2).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(bottom = 10.dp)) {
                    row.forEach { k ->
                        Column(Modifier.weight(1f).press(k.label, sink = 0.96f) { adding = false; if (k == Kind.CODE) addingCode = true else model.startNew(k) }.card(24.dp, Raised).padding(18.dp)) {
                            Icon(k.icon, size = 26.dp)
                            Spacer(Modifier.height(18.dp))
                            Say(k.label, size = 16.sp, weight = 500)
                            Say(when (k) { Kind.LOGIN -> "Site or app"; Kind.CARD -> "Bank or credit"; Kind.NOTE -> "Sealed text"; Kind.WIFI -> "Network to share"; Kind.CODE -> "Sign-in codes"; Kind.ADDRESS -> "For checkouts" }, size = 13.sp, color = Grey)
                        }
                    }
                }
            }
        }
        val item = model.open
        Panel(trashing && item != null, onClose = { trashing = false }, title = "Move to the trash?") {
            Say("${item?.title ?: ""} stays in the trash for 30 days, then it's gone for good.", color = Grey)
            Spacer(Modifier.height(20.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Pill("Keep", Modifier.weight(1f), dark = true) { trashing = false }
                Pill("Move", Modifier.weight(1f), danger = true) { item?.let(model::trash); trashing = false }
            }
        }
        Panel(emptying, onClose = { emptying = false }, title = "Empty the trash?") {
            Say("Everything in the trash is deleted for good. A backup is the only way back.", color = Grey)
            Spacer(Modifier.height(20.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Pill("Keep", Modifier.weight(1f), dark = true) { emptying = false }
                Pill("Empty", Modifier.weight(1f), danger = true) { model.emptyTrash(); emptying = false }
            }
        }
        Panel(qr && item != null, onClose = { qr = false }) { item?.let { WifiQr(it) } }
        Panel(sharing && item != null, onClose = { sharing = false; model.shared = null; model.error = null }, title = "Share") {
            item?.let { ShareSheet(model, it, activity, onSave = { name, bytes -> save(name, "application/octet-stream", bytes) }) }
        }
        Panel(history && item != null, onClose = { history = false }, title = "Earlier") {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()).card(24.dp, Raised)) { item?.let { HistoryList(model, it) } }
        }
        Panel(autoLock, onClose = { autoLock = false }, title = "Lock") {
            LOCK_TIMES.forEach { (s, name) ->
                Entry(name, null, onClick = { model.prefs.autoLock = s; autoLock = false }) { if (model.prefs.autoLock == s) Icon(Icons.CHECK) }
            }
            Say("After you leave OhanPass. Locking wipes the vault key from memory.", Modifier.padding(horizontal = 20.dp, vertical = 8.dp), size = 13.sp, color = Grey)
        }
        Panel(clipTime, onClose = { clipTime = false }, title = "Clear copied passwords") {
            CLIP_TIMES.forEach { (s, name) ->
                Entry(name, null, onClick = { model.prefs.clipSeconds = s; clipTime = false }) { if (model.prefs.clipSeconds == s) Icon(Icons.CHECK) }
            }
        }
        Panel(changing, onClose = { changing = false; model.error = null }, title = "Change master password") {
            if (changing) ChangePassword(model) { changing = false }
        }
        Panel(newKitAsk, onClose = { newKitAsk = false }, title = "New Emergency Kit?") {
            Say("You'll get 12 new words. The old kit stops working, so throw it away once the new one is safe.", color = Grey)
            Spacer(Modifier.height(20.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Pill("Not now", Modifier.weight(1f), dark = true) { newKitAsk = false }
                Pill(if (model.busy) "Making…" else "Make it", Modifier.weight(1f), enabled = !model.busy) { model.newKit { kitWords = it; newKitAsk = false } }
            }
        }
        Panel(addingCode && open, onClose = { addingCode = false }, title = "Add a code") {
            AddCodeOptions(model, onScan = { scan(ScanFor.CODE) }, onPicture = { picture(ScanFor.CODE) },
                onType = { addingCode = false; model.startNew(Kind.CODE) }, onImport = { addingCode = false; model.page = "import" })
        }
        val nc = model.newCode
        Panel(nc != null && open, onClose = { model.newCode = null }, title = "New code") { nc?.let { NewCodeSheet(model, it.otp) } }
        val inc = model.importing
        Panel(inc != null && open, onClose = { model.importing = null }, title = "Import") { inc?.let { IncomingSheet(model, it, ::brought) } }
        val sealed = model.sealedImport
        Panel(sealed != null && open, onClose = { model.sealedImport = null; model.error = null }, title = if (sealed?.first == com.ohansoftwares.ohanpass.core.Share.SOURCE) "Shared with you" else "Export password") { sealed?.let { SealedSheet(model, it.first, it.second) } }
        val incoming = model.incoming
        Panel(incoming != null && model.state != State.LOCKED, onClose = { model.incoming = null; model.error = null }, title = "Restore backup") {
            var secret by remember(incoming) { mutableStateOf("") }
            Say(
                if (model.state == State.SETUP) "This backup becomes your vault. Type the master password it was made with, or its Emergency Kit words."
                else "What's in this backup is added to your vault, and the newest copy of each item is kept. Type the backup's master password or kit words.",
                color = Grey,
            )
            Spacer(Modifier.height(16.dp))
            Field(secret, { secret = it; model.error = null }, "Master password or kit words", secret = true, hidden = true, peek = true, mono = true, onDone = { model.restore(secret) {} })
            model.error?.let { Spacer(Modifier.height(10.dp)); Say(it, color = Red, size = 14.sp) }
            Spacer(Modifier.height(16.dp))
            Pill(if (model.busy) "Opening…" else "Restore", Modifier.fillMaxWidth(), enabled = secret.isNotEmpty() && !model.busy) { model.restore(secret) {} }
        }

        // The camera covers everything while it's open.
        AnimatedVisibility(model.scanning != null && open, enter = fadeIn(), exit = fadeOut()) {
            model.scanning?.let { p -> Scanner(model, activity as LifecycleOwner, p, onPicture = { picture(p) }) }
        }

        // A new kit from Settings covers everything until it's saved.
        AnimatedVisibility(kitWords != null, enter = fadeIn(), exit = fadeOut()) {
            Box(Modifier.fillMaxSize().background(Black)) {
                BackHandler {}
                kitWords?.let { w -> KitWords(w, onPdf = { kitPdf(w) }, onDone = { kitWords = null; model.note = "New Emergency Kit ready" }) }
            }
        }

        AnimatedVisibility(
            model.note != null, Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 12.dp),
            enter = fadeIn() + slideInVertically { -it }, exit = fadeOut() + slideOutVertically { -it },
        ) { Box(Modifier.clip(CircleShape).background(Raised).padding(horizontal = 18.dp, vertical = 10.dp)) { Say(model.note ?: "", size = 14.sp, weight = 500) } }
    }
}

/** The open vault: the two tabs, and the pages over them. */
@Composable
private fun Vault(
    model: Model, activity: Activity, onNew: () -> Unit, onAddCode: () -> Unit, onPickExport: () -> Unit, onScanTransfer: () -> Unit, onScanForEditor: () -> Unit, onTrash: () -> Unit, onQr: () -> Unit, onHistory: () -> Unit, onShare: () -> Unit,
    onAutoLock: () -> Unit, onClip: () -> Unit, onChange: () -> Unit, onNewKit: () -> Unit, onBackup: () -> Unit, onRestore: () -> Unit, onEmpty: () -> Unit,
    filling: Boolean, onSetAutofill: () -> Unit,
) {
    val screen: Screen = when {
        model.editing != null -> Edit(model.editing!!.id)
        model.openId != null && model.open != null -> Open(model.openId!!)
        model.page != null -> Page(model.page!!)
        else -> Home
    }
    if (screen is Open) BackHandler { model.openId = null }
    if (screen is Page) BackHandler { model.page = if (model.page == "trash" || model.page == "health" || model.page == "import" && model.tab != Tab.CODES) "settings" else null }
    if (screen is Home && model.tab != Tab.VAULT) BackHandler { model.tab = Tab.VAULT }
    AnimatedContent(
        screen, label = "page",
        transitionSpec = {
            val deeper = depth(targetState) > depth(initialState)
            if (deeper) (slideInHorizontally(spring(dampingRatio = 0.9f, stiffness = 500f)) { it / 3 } + fadeIn(tween(180))) togetherWith (fadeOut(tween(140)) + scaleOut(tween(220), 0.96f))
            else (fadeIn(tween(200)) + scaleIn(tween(240), 0.96f)) togetherWith (slideOutHorizontally(tween(220)) { it / 3 } + fadeOut(tween(180)))
        },
        contentKey = { it },
    ) { s ->
        when (s) {
            is Edit -> model.editing?.let { Editor(model, it, onScan = onScanForEditor) }
            is Open -> model.contents.items.firstOrNull { it.id == s.id }?.let { i ->
                // With codes locked, editing an item with a code asks first: the editor shows the code and its key.
                ItemPage(model, i, activity, onEdit = { if (model.codesLocked && i.otp != null) askCodes(model, activity) else model.editing = i }, onDelete = onTrash, onQr = onQr, onHistory = onHistory, onShare = onShare)
            }
            is Page -> when (s.name) {
                "trash" -> TrashPage(model, onEmpty)
                "import" -> ImportPage(model, onPick = onPickExport, onScan = onScanTransfer)
                "health" -> HealthPage(model)
                else -> SettingsPage(model, activity, onAutoLock, onClip, onChange, onNewKit, onBackup, onRestore) {
                    if (!filling) AutofillCard(onSetAutofill)
                }
            }
            Home -> Box(Modifier.fillMaxSize()) {
                AnimatedContent(model.tab, label = "tab", transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(120)) }) { t ->
                    when (t) {
                        Tab.VAULT -> VaultList(model, onNew)
                        Tab.CODES -> CodesPage(model, activity, onAdd = onAddCode, onImport = { model.page = "import" })
                        Tab.GENERATOR -> GeneratorPage(model)
                    }
                }
                TabBar(listOf(Tab.VAULT to "Vault", Tab.CODES to "Codes", Tab.GENERATOR to "Generator"), listOf(Icons.VAULT, Icons.DIAL, Icons.DICE), model.tab,
                    Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 16.dp)) { model.tab = it }
            }
        }
    }
}

private fun depth(s: Screen) = when (s) { Home -> 0; is Page -> if (s.name == "trash" || s.name == "import" || s.name == "health") 2 else 1; is Open -> 1; is Edit -> 2 }

@Composable
private fun ChangePassword(model: Model, done: () -> Unit) {
    var old by remember { mutableStateOf("") }
    var new by remember { mutableStateOf("") }
    var again by remember { mutableStateOf("") }
    val s = remember(new) { com.ohansoftwares.ohanpass.core.Strength.check(new) }
    val ok = old.isNotEmpty() && s.bits >= 40 && new == again && !model.busy
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Field(old, { old = it; model.error = null }, "Current master password", secret = true, hidden = true, peek = true, mono = true, next = true)
        Field(new, { new = it }, "New master password", secret = true, hidden = true, peek = true, mono = true, next = true)
        if (new.isNotEmpty()) Row(Modifier.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            StrengthDots(s.bits, Modifier.weight(1f), count = 18); Spacer(Modifier.padding(6.dp)); Say(s.label, size = 13.sp, color = Grey)
        }
        Field(again, { again = it }, "New one again", secret = true, hidden = true, peek = true, mono = true, onDone = { if (ok) model.changePassword(old, new, done) })
        model.error?.let { Say(it, color = Red, size = 14.sp) }
        Spacer(Modifier.height(6.dp))
        Pill(if (model.busy) "Saving…" else "Change", Modifier.fillMaxWidth(), enabled = ok) { model.changePassword(old, new, done) }
    }
}
