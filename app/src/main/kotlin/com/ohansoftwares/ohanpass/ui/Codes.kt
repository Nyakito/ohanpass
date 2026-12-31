package com.ohansoftwares.ohanpass.ui

import android.app.Activity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ohansoftwares.ohanpass.Bio
import com.ohansoftwares.ohanpass.Model
import com.ohansoftwares.ohanpass.core.Item
import com.ohansoftwares.ohanpass.core.Kind
import com.ohansoftwares.ohanpass.core.Otp
import com.ohansoftwares.ohanpass.core.OtpType
import com.ohansoftwares.ohanpass.core.Search
import com.ohansoftwares.ohanpass.core.Vault
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.launch

/** The last seconds of a code, when its dial turns red. */
private const val HURRY_MS = 5_000L
/** When the next code shows under the current one. */
private const val NEXT_MS = 10_000L

/** The wall clock, moving every frame while it's on screen. Read it in drawing, not in composition. */
@Composable
fun rememberClock(): State<Long> {
    val now = remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) withFrameMillis { now.longValue = System.currentTimeMillis() } }
    return now
}

/** "482913" → "482 913"; "48291301" → "4829 1301". Steam's five letters stay together. */
fun grouped(code: String) = when (code.length) {
    6 -> "${code.take(3)} ${code.drop(3)}"
    7 -> "${code.take(3)} ${code.drop(3)}"
    8 -> "${code.take(4)} ${code.drop(4)}"
    else -> code
}

/**
 * The dial: a site's tile inside a ring of dots that empties as the code's time runs out.
 * In the last five seconds the dots turn red. An HOTP code's ring stays full.
 */
@Composable
fun Dial(otp: Otp, title: String, clock: State<Long>, modifier: Modifier = Modifier, size: Dp = 60.dp, picture: androidx.compose.ui.graphics.ImageBitmap? = null) {
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val now = clock.value
            val n = 32
            val total = otp.period * 1000f
            val left = if (otp.type == OtpType.HOTP) total else otp.remaining(now).toFloat()
            val lit = left / total * n
            val hurry = otp.type != OtpType.HOTP && left <= HURRY_MS
            val r = this.size.minDimension / 2 - 2.dp.toPx()
            val c = Offset(this.size.width / 2, this.size.height / 2)
            for (i in 0 until n) {
                // Clockwise from the top; the ring empties from the end, so the dot at twelve goes last.
                val a = -PI / 2 + 2 * PI * i / n
                val on = (lit - i).coerceIn(0f, 1f)
                val color = when {
                    on <= 0f -> Raised
                    hurry -> Red.copy(alpha = 0.3f + 0.7f * on)
                    else -> White.copy(alpha = 0.3f + 0.7f * on)
                }
                drawCircle(color, 1.6.dp.toPx(), Offset(c.x + r * cos(a).toFloat(), c.y + r * sin(a).toFloat()))
            }
        }
        Tile(title, Kind.CODE, size = size * 0.66f, picture = picture)
    }
}

/** The code in dot-matrix figures, red while it's about to run out. */
@Composable
fun CodeText(otp: Otp, clock: State<Long>, modifier: Modifier = Modifier, size: TextUnit = 34.sp, showNext: Boolean = true) {
    val step by remember(otp) { derivedStateOf { if (otp.type == OtpType.HOTP) otp.counter else otp.step(clock.value) } }
    val hurry by remember(otp) { derivedStateOf { otp.type != OtpType.HOTP && otp.remaining(clock.value) <= HURRY_MS } }
    val soon by remember(otp) { derivedStateOf { otp.type != OtpType.HOTP && otp.remaining(clock.value) <= NEXT_MS } }
    val code = remember(otp, step) { otp.at(step) }
    val next = remember(otp, step) { otp.at(step + 1) }
    Column(modifier.semantics { contentDescription = "Code ${code.toList().joinToString(" ")}" }) {
        DotText(grouped(code), size = size, color = if (hurry) Red else White)
        if (showNext) AnimatedVisibility(soon, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
            Say("Next  ${grouped(next)}", Modifier.padding(top = 2.dp), size = 13.sp, color = Grey, weight = 500)
        }
    }
}

// ---------- The Codes tab ----------

@Composable
fun CodesPage(model: Model, activity: Activity, onAdd: () -> Unit, onImport: () -> Unit) {
    val all = Vault.codes(model.contents)
    var query by remember { mutableStateOf("") }
    val shown = Search.find(all, query)
    val clock = rememberClock()
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Header("Codes") {
            RoundButton(Icons.LOCK, "Lock now", size = 44.dp) { model.lockable = true; model.lock() }
            RoundButton(Icons.PLUS, "Add a code", size = 44.dp, on = true, onClick = onAdd)
        }
        if (model.codesLocked) { CodesGate(model, activity); return@Column }
        if (all.isEmpty()) {
            Spacer(Modifier.height(40.dp))
            Empty("No codes", "Scan the QR code a site shows when you turn on two-factor sign-in, or bring your codes over from another app.")
            Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Pill("Add a code", Modifier.fillMaxWidth(), onClick = onAdd)
                Pill("Import from another app", Modifier.fillMaxWidth(), dark = true, onClick = onImport)
            }
            return@Column
        }
        if (all.size > 4) {
            Field(query, { query = it }, "Search ${all.size} codes", Modifier.padding(horizontal = 16.dp), lead = Icons.SEARCH, secret = true, end = if (query.isEmpty()) null else ({
                RoundButton(Icons.CLOSE, "Clear search", size = 36.dp, tint = Raised) { query = "" }
            }))
            Spacer(Modifier.height(8.dp))
        }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 120.dp)) {
            if (shown.isEmpty()) item("none") { Empty("None", "No code matches \"${query.trim()}\".") }
            items(shown, key = { it.id }) { i -> CodeRow(model, i, clock) }
            item("hint") { Say("Tap or swipe right to copy. Hold to open.", Modifier.fillMaxWidth().padding(24.dp), size = 13.sp, color = Faint, align = TextAlign.Center) }
        }
    }
}

/** One code: its dial, its name and the code. Tap or swipe right to copy; hold to open its item. */
@Composable
private fun CodeRow(model: Model, i: Item, clock: State<Long>) {
    val otp = i.otp ?: return
    val scope = rememberCoroutineScope()
    val dx = remember { Animatable(0f) }
    val far = with(LocalDensity.current) { 96.dp.toPx() }
    val tick = rememberTick()
    Box(Modifier.fillMaxWidth()) {
        // Behind the row while it's dragged: what letting go will do.
        if (dx.value > 0f) Row(Modifier.matchParentSize().padding(start = 28.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.COPY, color = if (dx.value >= far) White else Faint)
            Spacer(Modifier.width(10.dp))
            Say("Copy", size = 14.sp, color = if (dx.value >= far) White else Faint, weight = 500)
        }
        Row(
            Modifier.fillMaxWidth().offset { IntOffset(dx.value.roundToInt(), 0) }.background(Black)
                .pointerInput(i.id) {
                    var armed = false
                    detectHorizontalDragGestures(
                        onDragStart = { armed = false },
                        onDragEnd = {
                            if (dx.value >= far) model.copyCode(i)
                            scope.launch { dx.animateTo(0f, spring(dampingRatio = 0.6f, stiffness = 500f)) }
                        },
                        onDragCancel = { scope.launch { dx.animateTo(0f) } },
                    ) { change, d ->
                        change.consume()
                        scope.launch { dx.snapTo((dx.value + d * if (dx.value > far) 0.35f else 1f).coerceAtLeast(0f)) }
                        if (!armed && dx.value >= far) { armed = true; tick(true) }
                        if (dx.value < far) armed = false
                    }
                }
                .press(sink = 0.98f, onLongClick = { model.openId = i.id }) { model.copyCode(i) }
                .padding(start = 16.dp, end = 12.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Dial(otp, i.title, clock, picture = model.icons.of(i, model.siteIcons))
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Say(i.title, Modifier.weight(1f, fill = false), size = 15.sp, weight = 500, lines = 1)
                    if (otp.account.isNotBlank()) Say("  ${otp.account}", Modifier.weight(1f, fill = false), size = 13.sp, color = Grey, lines = 1)
                }
                Spacer(Modifier.height(2.dp))
                CodeText(otp, clock)
            }
            if (otp.type == OtpType.HOTP) RoundButton(Icons.REFRESH, "Next code for ${i.title}", size = 40.dp, tint = Card) { model.nextCode(i) }
        }
    }
}

/** A login's code on its page: a small dial, the code, and copy. */
@Composable
fun CodeLine(model: Model, i: Item, activity: Activity) {
    val otp = i.otp ?: return
    if (model.codesLocked) {
        Entry("2FA code", "Locked · tap to show", onClick = { askCodes(model, activity) }) { Icon(Icons.LOCK, size = 20.dp, color = Grey) }
        return
    }
    val clock = rememberClock()
    Row(Modifier.fillMaxWidth().press(sink = 0.98f) { model.copyCode(i) }.padding(start = 14.dp, end = 10.dp, top = 10.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Dial(otp, i.title, clock, size = 48.dp, picture = model.icons.of(i, model.siteIcons))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Say("2FA code", size = 12.sp, color = Grey, weight = 500)
            CodeText(otp, clock, size = 26.sp)
        }
        if (otp.type == OtpType.HOTP) RoundButton(Icons.REFRESH, "Next code", size = 40.dp, tint = Card) { model.nextCode(i) }
        RoundButton(Icons.COPY, "Copy code", size = 40.dp, tint = Card) { model.copyCode(i) }
    }
}

/** How a code is made, in words: "TOTP · SHA-1 · 6 digits · every 30 s". */
fun describe(o: Otp) = when (o.type) {
    OtpType.STEAM -> "Steam Guard · 5 letters · every 30 s"
    OtpType.HOTP -> "HOTP · ${o.algorithm.name.replace("SHA", "SHA-")} · ${o.digits} digits · counter ${o.counter}"
    OtpType.TOTP -> "TOTP · ${o.algorithm.name.replace("SHA", "SHA-")} · ${o.digits} digits · every ${o.period} s"
}

// ---------- Their own unlock ----------

fun askCodes(model: Model, activity: Activity) {
    if (!Bio.available(activity)) { model.tab = com.ohansoftwares.ohanpass.Tab.CODES; model.openId = null; return }
    Bio.confirm(activity, "Show 2FA codes", ok = { model.codesOpen = true }, failed = { m -> if (m != null) model.note = m })
}

/** "Codes need their own unlock": a fingerprint, or the master password, before codes show. */
@Composable
private fun CodesGate(model: Model, activity: Activity) {
    var pw by remember { mutableStateOf("") }
    val bio = Bio.available(activity)
    LaunchedEffect(Unit) { if (bio) askCodes(model, activity) }
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Spacer(Modifier.height(24.dp))
        KeyDial(size = 110.dp, working = model.busy)
        Spacer(Modifier.height(24.dp))
        DotText("Codes locked", size = 24.sp)
        Spacer(Modifier.height(8.dp))
        Say("Codes have their own unlock. Settings can turn it off.", color = Grey, align = TextAlign.Center)
        Spacer(Modifier.height(24.dp))
        if (bio) { Pill("Use fingerprint", Modifier.fillMaxWidth()) { askCodes(model, activity) }; Spacer(Modifier.height(12.dp)) }
        Field(pw, { pw = it; model.error = null }, "Master password", secret = true, hidden = true, peek = true, mono = true, onDone = { if (pw.isNotEmpty()) model.unlockCodes(pw) })
        model.error?.let { Spacer(Modifier.height(10.dp)); Say(it, color = Red, size = 14.sp) }
        Spacer(Modifier.height(12.dp))
        Pill(if (model.busy) "Checking…" else "Show codes", Modifier.fillMaxWidth(), dark = bio, enabled = pw.isNotEmpty() && !model.busy) { model.unlockCodes(pw) }
    }
}

// ---------- Adding a code ----------

/** The ways in: scan, a screenshot, a pasted link or key, typing it, or another app. */
@Composable
fun AddCodeOptions(model: Model, onScan: () -> Unit, onPicture: () -> Unit, onType: () -> Unit, onImport: () -> Unit) {
    var pasted by remember { mutableStateOf("") }
    var bad by remember { mutableStateOf(false) }
    Column(Modifier.card(24.dp, Raised)) {
        Entry("Scan a QR code", "The one a site shows when you turn on 2FA", onClick = onScan) { Icon(Icons.CAMERA, color = Grey) }
        Rule()
        Entry("From a screenshot", "A picture with the QR code in it", onClick = onPicture) { Icon(Icons.IMAGE, color = Grey) }
        Rule()
        Entry("Type the setup key", "When the site shows a key instead", onClick = onType) { Icon(Icons.KEYBOARD, color = Grey) }
        Rule()
        Entry("Import from another app", "Google Authenticator, Aegis, 2FAS, Bitwarden", onClick = onImport) { Icon(Icons.DOWNLOAD, color = Grey) }
    }
    Spacer(Modifier.height(14.dp))
    Field(pasted, { pasted = it; bad = false }, "Or paste an otpauth:// link or key", lead = Icons.LINK, secret = true, mono = true, onDone = {
        if (pasted.isNotBlank()) { bad = !model.link(pasted); if (!bad) pasted = "" }
    })
    if (bad) Say("That isn't a 2FA link or setup key", Modifier.padding(start = 12.dp, top = 8.dp), size = 13.sp, color = Red)
}

/** A code just read: its live preview, then a login to put it on, or on its own. */
@Composable
fun NewCodeSheet(model: Model, otp: Otp) {
    val clock = rememberClock()
    val matches = remember(otp, model.contents) { Vault.matches(model.contents, otp) }
    var all by remember { mutableStateOf(false) }
    val others = remember(model.contents) { Vault.shelf(model.contents).filter { it.kind == Kind.LOGIN && it.otp == null } }
    Row(Modifier.fillMaxWidth().card(24.dp, Raised).padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
        Dial(otp, otp.name, clock)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Say(otp.name, size = 16.sp, weight = 500, lines = 1)
            if (otp.account.isNotBlank() && otp.account != otp.name) Say(otp.account, size = 13.sp, color = Grey, lines = 1)
            CodeText(otp, clock, size = 28.sp, showNext = false)
        }
    }
    Spacer(Modifier.height(16.dp))
    val list = if (all) others else matches
    if (list.isNotEmpty()) {
        Caption(if (all) "Put it on a login" else if (list.size == 1) "Put it on its login" else "Put it on a login", Modifier.padding(start = 8.dp, bottom = 8.dp))
        Column(Modifier.heightIn(max = 260.dp).verticalScroll(rememberScrollState()).card(24.dp, Raised)) {
            list.forEachIndexed { n, l ->
                if (n > 0) Rule()
                Row(Modifier.fillMaxWidth().press(sink = 0.98f) { model.addCode(otp, l.id) }.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    ItemTile(model, l, size = 36.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Say(l.title, weight = 500, lines = 1)
                        if (l.subtitle.isNotEmpty()) Say(l.subtitle, size = 13.sp, color = Grey, lines = 1)
                    }
                    Icon(Icons.PLUS, size = 20.dp, color = Grey)
                }
            }
        }
        Spacer(Modifier.height(10.dp))
    }
    if (!all && others.size > matches.size) {
        Say(if (matches.isEmpty()) "Put it on a login…" else "Another login…", Modifier.press { all = true }.padding(horizontal = 8.dp, vertical = 10.dp), size = 14.sp, color = Grey, weight = 500)
        Spacer(Modifier.height(4.dp))
    }
    Pill("Keep it on its own", Modifier.fillMaxWidth(), dark = list.isNotEmpty()) { model.addCode(otp, null) }
}
