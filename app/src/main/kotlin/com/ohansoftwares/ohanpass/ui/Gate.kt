package com.ohansoftwares.ohanpass.ui

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ohansoftwares.ohanpass.Bio
import com.ohansoftwares.ohanpass.Model
import com.ohansoftwares.ohanpass.core.Generator
import com.ohansoftwares.ohanpass.core.Recipe
import com.ohansoftwares.ohanpass.core.Recovery
import com.ohansoftwares.ohanpass.core.Strength

/** The weakest master password allowed: "Fair", about 40 bits. */
private const val MIN_BITS = 40.0

/** A full screen with room for the keyboard, content pushed to the bottom like the family's start screens. */
@Composable
private fun Screen(onBack: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    if (onBack != null) BackHandler(onBack = onBack)
    Column(
        Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 16.dp),
    ) {
        if (onBack != null) RoundButton(Icons.BACK, "Back", size = 44.dp, onClick = onBack) else Spacer(Modifier.height(44.dp))
        Spacer(Modifier.weight(1f))
        content()
    }
}

// ---------- First run ----------

@Composable
fun Setup(model: Model, activity: Activity, onRestore: () -> Unit, onPdf: (List<String>) -> Unit) {
    var step by rememberSaveable { mutableIntStateOf(0) }
    var password by remember { mutableStateOf("") }
    var words by remember { mutableStateOf<List<String>>(emptyList()) }
    AnimatedContent(step, label = "setup", transitionSpec = {
        if (targetState > initialState) (slideInHorizontally { it / 4 } + fadeIn()) togetherWith (slideOutHorizontally { -it / 4 } + fadeOut())
        else (slideInHorizontally { -it / 4 } + fadeIn()) togetherWith (slideOutHorizontally { it / 4 } + fadeOut())
    }) { s ->
        when (s) {
            0 -> Welcome(onMake = { step = 1 }, onRestore = onRestore)
            1 -> ChoosePassword(title = "Choose a master password", line = "It's the one password you'll need to remember. OhanPass can't see it or reset it.", start = password, onBack = { step = 0 }) { password = it; step = 2 }
            2 -> ConfirmPassword(password, busy = model.busy, onBack = { step = 1 }) {
                model.create(password) { w -> password = ""; words = w; step = 3 }
            }
            3 -> KitWords(words, onPdf = { onPdf(words) }, onDone = { step = if (Bio.available(activity)) 4 else 5 })
            4 -> OfferFingerprint(model, activity) { step = 5 }
            else -> LaunchedEffect(Unit) { model.finishSetup() }
        }
    }
}

@Composable
private fun Welcome(onMake: () -> Unit, onRestore: () -> Unit) = Screen {
    KeyDial(Modifier.align(Alignment.CenterHorizontally), size = 168.dp)
    Spacer(Modifier.height(36.dp))
    DotText("OhanPass", size = 44.sp)
    Spacer(Modifier.height(12.dp))
    Say("Your passwords, cards, notes and Wi-Fi in one vault that only opens for you. It lives on this phone, sealed with AES-256.", color = Grey, size = 17.sp)
    Spacer(Modifier.height(32.dp))
    Pill("Make a vault", Modifier.fillMaxWidth(), onClick = onMake)
    Spacer(Modifier.height(10.dp))
    Pill("Restore a backup", Modifier.fillMaxWidth(), dark = true, onClick = onRestore)
}

@Composable
fun ChoosePassword(title: String, line: String, start: String = "", onBack: (() -> Unit)?, onNext: (String) -> Unit) = Screen(onBack) {
    var pw by remember { mutableStateOf(start) }
    var hidden by remember { mutableStateOf(true) }
    val s = remember(pw) { Strength.check(pw) }
    val ok = s.bits >= MIN_BITS
    DotText(title.substringBefore(' ').uppercase(), size = 14.sp, color = Grey)
    Spacer(Modifier.height(6.dp))
    Say(title, size = 28.sp, weight = 500)
    Spacer(Modifier.height(10.dp))
    Say(line, color = Grey)
    Spacer(Modifier.height(24.dp))
    Field(pw, { pw = it }, "Master password", secret = true, hidden = hidden, mono = true, autoFocus = true, onDone = { if (ok) onNext(pw) }, end = {
        RoundButton(if (hidden) Icons.EYE else Icons.EYE_OFF, if (hidden) "Show" else "Hide", size = 40.dp, tint = Raised) { hidden = !hidden }
    })
    Spacer(Modifier.height(14.dp))
    StrengthDots(s.bits, Modifier.padding(horizontal = 6.dp))
    Spacer(Modifier.height(10.dp))
    Row(Modifier.padding(horizontal = 6.dp)) {
        Say(if (pw.isEmpty()) "Use four or more words, or 12+ characters" else s.label, Modifier.weight(1f), size = 14.sp, color = if (pw.isEmpty()) Faint else White, weight = 500)
        if (pw.isNotEmpty()) Say("Cracked ${if (s.time == "instantly") "instantly" else "in ${s.time}"}", size = 14.sp, color = Grey)
    }
    val hint = s.hint
    if (pw.isNotEmpty() && hint != null) { Spacer(Modifier.height(4.dp)); Say(hint, Modifier.padding(horizontal = 6.dp), size = 14.sp, color = Grey) }
    Spacer(Modifier.height(24.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Pill("Suggest one", Modifier.weight(1f), dark = true) {
            pw = Generator.make(Recipe(mode = Recipe.Mode.WORDS, words = 4, capitals = true, number = true)); hidden = false
        }
        Pill("Next", Modifier.weight(1f), enabled = ok) { if (ok) onNext(pw) }
    }
}

@Composable
private fun ConfirmPassword(password: String, busy: Boolean, onBack: () -> Unit, onDone: () -> Unit) = Screen(if (busy) null else onBack) {
    var again by remember { mutableStateOf("") }
    val match = again == password
    if (busy) {
        KeyDial(Modifier.align(Alignment.CenterHorizontally), working = true)
        Spacer(Modifier.height(28.dp))
        Say("Sealing your vault", Modifier.fillMaxWidth(), size = 22.sp, weight = 500, align = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        Say("Making the key takes a moment on purpose: it makes guessing slow too.", Modifier.fillMaxWidth(), color = Grey, align = TextAlign.Center)
        Spacer(Modifier.height(60.dp))
        return@Screen
    }
    DotText("AGAIN", size = 14.sp, color = Grey)
    Spacer(Modifier.height(6.dp))
    Say("Type it once more", size = 28.sp, weight = 500)
    Spacer(Modifier.height(10.dp))
    Say("So a typo doesn't lock you out.", color = Grey)
    Spacer(Modifier.height(24.dp))
    Field(again, { again = it }, "Master password", secret = true, hidden = true, peek = true, mono = true, autoFocus = true, onDone = { if (match) onDone() })
    if (again.isNotEmpty() && !match && again.length >= password.length) { Spacer(Modifier.height(10.dp)); Say("They don't match", Modifier.padding(horizontal = 6.dp), color = Red, size = 14.sp) }
    Spacer(Modifier.height(24.dp))
    Pill("Make my vault", Modifier.fillMaxWidth(), enabled = match, onClick = onDone)
}

/** The 12 Emergency Kit words, shown once. */
@Composable
fun KitWords(words: List<String>, onPdf: () -> Unit, onDone: () -> Unit) = Screen {
    var saved by remember { mutableStateOf(false) }
    DotText("EMERGENCY KIT", size = 14.sp, color = Grey)
    Spacer(Modifier.height(6.dp))
    Say("Your 12 recovery words", size = 28.sp, weight = 500)
    Spacer(Modifier.height(10.dp))
    Say("If you forget the master password, these words open the vault. Write them down or print them, and keep them somewhere safe. This is the only time they're shown.", color = Grey)
    Spacer(Modifier.height(20.dp))
    Column(Modifier.fillMaxWidth().card().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        words.chunked(2).forEachIndexed { r, row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEachIndexed { c, w ->
                    Row(Modifier.weight(1f).card(16.dp, Raised).padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Say("%02d".format(r * 2 + c + 1), size = 12.sp, color = Faint)
                        Spacer(Modifier.width(10.dp))
                        Say(w, size = 16.sp, weight = 500, lines = 1)
                    }
                }
            }
        }
    }
    Spacer(Modifier.height(16.dp))
    Row(Modifier.fillMaxWidth().press(sink = 0.98f) { saved = !saved }.padding(horizontal = 6.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Say("I've written them down or saved them", Modifier.weight(1f), size = 15.sp)
        Toggle(saved) { saved = it }
    }
    Spacer(Modifier.height(16.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Pill("Save as PDF", Modifier.weight(1f), dark = true, onClick = onPdf)
        Pill("Done", Modifier.weight(1f), enabled = saved, onClick = onDone)
    }
}

@Composable
private fun OfferFingerprint(model: Model, activity: Activity, onDone: () -> Unit) = Screen {
    Icon(Icons.FINGER, Modifier.align(Alignment.CenterHorizontally), size = 72.dp, stroke = 1.2f)
    Spacer(Modifier.height(36.dp))
    Say("Unlock with your fingerprint?", size = 28.sp, weight = 500)
    Spacer(Modifier.height(10.dp))
    Say("The vault key is sealed by your phone's secure chip and only opens after a fingerprint check. You'll still type the master password every two weeks, and after a new fingerprint is added.", color = Grey)
    Spacer(Modifier.height(32.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Pill("Not now", Modifier.weight(1f), dark = true, onClick = onDone)
        Pill("Turn on", Modifier.weight(1f)) { turnOnFingerprint(model, activity, onDone) }
    }
}

fun turnOnFingerprint(model: Model, activity: Activity, done: () -> Unit = {}) {
    val c = model.bioSealer() ?: run { model.note = "Fingerprint unlock isn't available"; return }
    Bio.ask(activity, "Turn on fingerprint unlock", c, ok = { model.bioTurnOn(it); model.note = "Fingerprint unlock is on"; done() }, failed = { m -> if (m != null) model.note = m })
}

// ---------- Locked ----------

@Composable
fun Lock(model: Model, activity: Activity) {
    var pw by remember { mutableStateOf("") }
    var forgot by remember { mutableStateOf(false) }
    var words by remember { mutableStateOf("") }
    fun bio() {
        val c = model.bioOpener() ?: return
        Bio.ask(activity, "Unlock OhanPass", c, ok = model::bioUnlock, failed = { m -> if (m != null) model.error = m })
    }
    LaunchedEffect(Unit) { if (model.bioOn) bio() }
    Box(Modifier.fillMaxSize()) {
        Screen {
            KeyDial(Modifier.align(Alignment.CenterHorizontally), size = 150.dp, working = model.busy)
            Spacer(Modifier.height(40.dp))
            DotText("Locked", size = 40.sp)
            Spacer(Modifier.height(8.dp))
            Say(when {
                model.prefs.bioLost -> "A fingerprint was added to this phone, so OhanPass needs the master password once."
                model.bioOn && model.passwordDue -> "It's been two weeks, so type the master password once. It keeps it fresh in your mind."
                else -> "Type your master password to open the vault."
            }, color = Grey)
            Spacer(Modifier.height(24.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Field(pw, { pw = it; model.error = null }, "Master password", Modifier.weight(1f), secret = true, hidden = true, peek = true, mono = true, autoFocus = !model.bioOn || model.passwordDue, onDone = { if (pw.isNotEmpty()) model.unlock(pw) }, end = {
                    RoundButton(Icons.ARROW_RIGHT, "Unlock", size = 40.dp, on = pw.isNotEmpty(), enabled = pw.isNotEmpty() && !model.busy) { model.unlock(pw) }
                })
                if (model.bioOn && !model.passwordDue) { Spacer(Modifier.width(10.dp)); RoundButton(Icons.FINGER, "Use fingerprint", size = 56.dp, onClick = ::bio) }
            }
            Spacer(Modifier.height(12.dp))
            Row(Modifier.padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                val e = model.error
                Say(e ?: if (model.busy) "Opening…" else "", Modifier.weight(1f), size = 14.sp, color = if (e != null) Red else Grey)
                Say("Forgot it?", Modifier.press { forgot = true; model.error = null }.padding(8.dp), size = 14.sp, color = Grey, weight = 500)
            }
            Spacer(Modifier.height(8.dp))
        }
        Panel(forgot, onClose = { forgot = false }, title = "Emergency Kit") {
            Say("Type the 12 words from your Emergency Kit, in order. Then you'll choose a new master password.", color = Grey)
            Spacer(Modifier.height(16.dp))
            Field(words, { words = it; model.error = null }, "word word word …", single = false, secret = true)
            model.error?.let { Spacer(Modifier.height(10.dp)); Say(it, color = Red, size = 14.sp) }
            Spacer(Modifier.height(16.dp))
            Pill(if (model.busy) "Opening…" else "Open the vault", Modifier.fillMaxWidth(), enabled = !model.busy && Recovery.read(words) != null) { model.unlockWithWords(words) }
        }
    }
}

/** After opening with the kit: a new master password before anything else. */
@Composable
fun NewPassword(model: Model) {
    var chosen by remember { mutableStateOf<String?>(null) }
    val c = chosen
    if (c == null) ChoosePassword("Choose a new master password", "Your Emergency Kit opened the vault. Pick a new master password; the kit keeps working.", onBack = null) { chosen = it }
    else Screen(onBack = { chosen = null }) {
        var again by remember { mutableStateOf("") }
        Say("Type it once more", size = 28.sp, weight = 500)
        Spacer(Modifier.height(24.dp))
        Field(again, { again = it }, "New master password", secret = true, hidden = true, peek = true, mono = true, autoFocus = true, onDone = { if (again == c) model.setNewPassword(c) })
        Spacer(Modifier.height(24.dp))
        Pill(if (model.busy) "Saving…" else "Save", Modifier.fillMaxWidth(), enabled = again == c && !model.busy) { model.setNewPassword(c) }
    }
}
