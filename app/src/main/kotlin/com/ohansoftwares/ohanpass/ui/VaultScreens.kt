package com.ohansoftwares.ohanpass.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import com.ohansoftwares.ohanpass.Filter
import com.ohansoftwares.ohanpass.Model
import com.ohansoftwares.ohanpass.core.Card as Cards
import com.ohansoftwares.ohanpass.core.Item
import com.ohansoftwares.ohanpass.core.Kind
import com.ohansoftwares.ohanpass.core.Strength
import com.ohansoftwares.ohanpass.core.Vault
import com.ohansoftwares.ohanpass.core.Wifi
import com.ohansoftwares.ohanpass.core.host
import com.ohansoftwares.ohanpass.core.openable
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

// ---------- The list ----------

@Composable
fun VaultList(model: Model, onNew: () -> Unit) {
    val items = model.shown
    val tags = Vault.tags(model.contents)
    val searching = model.query.isNotBlank() || model.filter != Filter.ALL || model.tag != null
    val recent = if (searching) emptyList() else Vault.recent(model.contents)
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Header("Vault") {
            RoundButton(Icons.LOCK, "Lock now", size = 44.dp) { model.lockable = true; model.lock() }
            RoundButton(Icons.SETTINGS, "Settings", size = 44.dp) { model.page = "settings" }
            RoundButton(Icons.PLUS, "Add", size = 44.dp, on = true, onClick = onNew)
        }
        Field(model.query, { model.query = it }, "Search ${Vault.shelf(model.contents).size} items", Modifier.padding(horizontal = 16.dp), lead = Icons.SEARCH, secret = true, end = if (model.query.isEmpty()) null else ({
            RoundButton(Icons.CLOSE, "Clear search", size = 36.dp, tint = Raised) { model.query = "" }
        }))
        Spacer(Modifier.height(12.dp))
        val chosen = setOfNotNull(model.filter.label.takeIf { model.filter != Filter.ALL }, model.tag?.let { "#$it" })
        Chips(Filter.entries.drop(1).map { it.label } + tags.map { "#$it" }, chosen) { n ->
            if (n.startsWith("#")) { val t = n.drop(1); model.tag = if (model.tag == t) null else t }
            else { val f = Filter.entries.first { it.label == n }; model.filter = if (model.filter == f) Filter.ALL else f }
        }
        Spacer(Modifier.height(8.dp))
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 120.dp)) {
            if (recent.isNotEmpty()) {
                item("recent-caption") { Caption("Recently used", Modifier.padding(start = 24.dp, top = 12.dp, bottom = 10.dp)) }
                item("recent") { RecentRow(model, recent) }
                item("all-caption") { Caption("Everything", Modifier.padding(start = 24.dp, top = 22.dp, bottom = 6.dp)) }
            }
            if (items.isEmpty()) item("empty") {
                if (model.contents.items.none { !it.inTrash }) Empty("Empty", "Tap + to add your first password, card, note or Wi-Fi network.")
                else Empty("None", if (model.query.isNotBlank()) "Nothing matches \"${model.query.trim()}\"." else "Nothing here yet.")
            }
            items(items, key = { it.id }) { i -> ItemRow(model, i) }
        }
    }
}

@Composable
private fun RecentRow(model: Model, recent: List<Item>) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        recent.forEach { i ->
            Column(Modifier.width(96.dp).press(i.title, sink = 0.96f) { model.openId = i.id }.card(22.dp).padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                ItemTile(model, i, size = 44.dp)
                Spacer(Modifier.height(10.dp))
                Say(i.title, size = 13.sp, weight = 500, lines = 1, align = TextAlign.Center)
            }
        }
    }
}

@Composable
private fun ItemRow(model: Model, i: Item) {
    Row(
        Modifier.fillMaxWidth().press(sink = 0.98f, onLongClick = { if (i.kind == Kind.CODE) model.copyCode(i) else model.copy(secretName(i), i.mainSecret, i) }) { model.openId = i.id }
            .padding(start = 20.dp, end = 12.dp, top = 9.dp, bottom = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ItemTile(model, i)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Say(i.title, Modifier.weight(1f, fill = false), size = 16.sp, weight = 500, lines = 1)
                if (i.favourite) { Spacer(Modifier.width(6.dp)); Icon(Icons.STAR, size = 13.dp, color = Red, stroke = 2f) }
            }
            val sub = i.subtitle
            if (sub.isNotEmpty()) Say(sub, size = 13.sp, color = Grey, lines = 1)
        }
        if (i.kind == Kind.CODE) RoundButton(Icons.COPY, "Copy code for ${i.title}", size = 40.dp, tint = Card) { model.copyCode(i) }
        else if (i.mainSecret.isNotEmpty() && i.kind != Kind.NOTE)
            RoundButton(Icons.COPY, "Copy ${secretName(i).lowercase()} for ${i.title}", size = 40.dp, tint = Card) { model.copy(secretName(i), i.mainSecret, i) }
    }
}

fun secretName(i: Item) = when (i.kind) { Kind.CARD -> "Card number"; Kind.ADDRESS -> "Address"; Kind.NOTE -> "Note"; Kind.CODE -> "Code"; else -> "Password" }

// ---------- One item ----------

@Composable
fun ItemPage(model: Model, i: Item, activity: android.app.Activity, onEdit: () -> Unit, onDelete: () -> Unit, onQr: () -> Unit, onHistory: () -> Unit, onShare: () -> Unit) {
    val context = LocalContext.current
    Column(Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 32.dp)) {
        Header("", onBack = { model.openId = null }) {
            RoundButton(Icons.STAR, if (i.favourite) "Remove from favourites" else "Add to favourites", size = 44.dp, tint = if (i.favourite) Red else null) { model.favourite(i) }
            RoundButton(Icons.EDIT, "Edit", size = 44.dp, onClick = onEdit)
            RoundButton(Icons.TRASH, "Move to the trash", size = 44.dp, onClick = onDelete)
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp)) {
            ItemTile(model, i, size = 72.dp)
            Spacer(Modifier.height(18.dp))
            Say(i.title, size = 28.sp, weight = 500, lines = 2)
            Spacer(Modifier.height(2.dp))
            Say(listOfNotNull(i.kind.label, if (i.kind == Kind.CARD) Cards.brand(i.cardNumber) else null, i.urls.firstOrNull()?.let(::host)).joinToString(" · "), color = Grey, size = 14.sp)
        }
        Spacer(Modifier.height(20.dp))
        fun copy(label: String, v: String, secret: Boolean = true) = { model.copy(label, v, i, secret) }
        when (i.kind) {
            Kind.LOGIN -> Group(null) {
                if (i.username.isNotEmpty()) { FieldRow("Username", i.username, onCopy = copy("Username", i.username, secret = false)); Rule() }
                PasswordRow(i, copy("Password", i.password), onHistory)
                if (i.otp != null) { Rule(); CodeLine(model, i, activity) }
            }
            Kind.CODE -> Group(null) {
                CodeLine(model, i, activity)
                i.otp?.takeIf { !model.codesLocked }?.let { o ->
                    if (o.account.isNotBlank()) { Rule(); FieldRow("Account", o.account, onCopy = copy("Account", o.account, secret = false)) }
                    Rule(); FieldRow("Setup key", o.secret, secret = true, mono = true, onCopy = copy("Setup key", o.secret))
                }
            }
            Kind.CARD -> Group(null) {
                if (i.cardName.isNotEmpty()) { FieldRow("Name on card", i.cardName, onCopy = copy("Name", i.cardName, secret = false)); Rule() }
                FieldRow("Number", Cards.grouped(i.cardNumber), secret = true, onCopy = copy("Card number", Cards.digits(i.cardNumber)))
                if (i.cardExpiry.isNotEmpty()) { Rule(); FieldRow("Expires", i.cardExpiry, mono = true, onCopy = copy("Expiry", i.cardExpiry, secret = false)) }
                if (i.cardCode.isNotEmpty()) { Rule(); FieldRow("Security code", i.cardCode, secret = true, onCopy = copy("Security code", i.cardCode)) }
                if (i.cardPin.isNotEmpty()) { Rule(); FieldRow("PIN", i.cardPin, secret = true, onCopy = copy("PIN", i.cardPin)) }
            }
            Kind.WIFI -> Group(null) {
                FieldRow("Network", i.ssid, onCopy = copy("Network name", i.ssid, secret = false))
                if (i.wifiSecurity != Wifi.Security.OPEN) { Rule(); PasswordRow(i, copy("Password", i.password), onHistory) }
                Rule()
                FieldRow("Security", i.wifiSecurity.label + if (i.hiddenNetwork) " · hidden" else "")
            }
            Kind.NOTE -> Group(null) { FieldRow("Note", i.note, lines = Int.MAX_VALUE, onCopy = copy("Note", i.note)) }
            Kind.ADDRESS -> Group(null) {
                val a = i.address ?: com.ohansoftwares.ohanpass.core.Address()
                // Each row on its own, so any one of them can be copied into a form autofill doesn't reach.
                val rows = listOf("Name" to a.name, "Company" to a.company).filter { it.second.isNotBlank() } +
                    listOf("Address" to (a.lines + listOf(listOf(a.city, a.region, a.postcode).filter(String::isNotBlank).joinToString(" "), a.country)).filter(String::isNotBlank).joinToString("\n")).filter { it.second.isNotBlank() } +
                    listOf("Phone" to a.phone, "Email" to a.email).filter { it.second.isNotBlank() }
                rows.forEachIndexed { n, (label, v) ->
                    if (n > 0) Rule()
                    FieldRow(label, v, lines = Int.MAX_VALUE, mono = label == "Phone", onCopy = copy(label, v, secret = false))
                }
            }
        }
        if (i.kind == Kind.WIFI) {
            Spacer(Modifier.height(12.dp))
            Pill("Share as QR code", Modifier.fillMaxWidth().padding(horizontal = 16.dp), dark = true, onClick = onQr)
        }
        i.otp?.let { o ->
            if (model.codesLocked) return@let
            Spacer(Modifier.height(10.dp))
            Say(describe(o), Modifier.padding(horizontal = 28.dp), size = 13.sp, color = Grey)
            Spacer(Modifier.height(12.dp))
            // To move the code to another phone or app: its setup QR code, shown only when asked.
            Pill("Show setup QR code", Modifier.fillMaxWidth().padding(horizontal = 16.dp), dark = true, onClick = onQr)
        }
        // One item for someone else, sealed with five words: never the rest of the vault.
        Spacer(Modifier.height(10.dp))
        Pill("Share with someone", Modifier.fillMaxWidth().padding(horizontal = 16.dp), dark = true, onClick = onShare)
        if (i.kind == Kind.LOGIN && i.urls.isNotEmpty()) {
            Spacer(Modifier.height(20.dp))
            Group(if (i.urls.size > 1) "Websites" else "Website") {
                i.urls.forEachIndexed { n, u ->
                    if (n > 0) Rule()
                    val app = u.trim().removePrefix("androidapp://").takeIf { it != u.trim() }
                    if (app != null) {
                        // A login remembered for an app by autofill: its name, not a link to open.
                        val name = remember(app) { runCatching { context.packageManager.run { getApplicationLabel(getApplicationInfo(app, 0)).toString() } }.getOrDefault(app) }
                        FieldRow("App", name, onCopy = copy("App", app, secret = false))
                        return@forEachIndexed
                    }
                    FieldRow(if (host(u) == u.trim().lowercase()) "Address" else host(u).ifEmpty { "Address" }, u, onCopy = copy("Website", u, secret = false)) {
                        RoundButton(Icons.GLOBE, "Open ${host(u)}", size = 40.dp, tint = Card) {
                            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(openable(u)))) }.onFailure { model.note = "No browser to open it" }
                        }
                    }
                }
            }
        }
        if (i.kind == Kind.LOGIN && i.passkeys.isNotEmpty()) {
            Spacer(Modifier.height(20.dp))
            Group(if (i.passkeys.size > 1) "Passkeys" else "Passkey") {
                i.passkeys.forEachIndexed { n, p ->
                    if (n > 0) Rule()
                    FieldRow(p.rpId, p.userName.ifEmpty { p.displayName.ifEmpty { "Passkey" } })
                }
            }
        }
        if (i.extras.isNotEmpty()) {
            Spacer(Modifier.height(20.dp))
            Group("More") {
                i.extras.forEachIndexed { n, e ->
                    if (n > 0) Rule()
                    FieldRow(e.name.ifBlank { "Field" }, e.value, secret = e.secret, onCopy = copy(e.name.ifBlank { "Field" }, e.value, e.secret))
                }
            }
        }
        if (i.note.isNotEmpty() && i.kind != Kind.NOTE) {
            Spacer(Modifier.height(20.dp))
            Group("Note") { FieldRow("", i.note, lines = Int.MAX_VALUE) }
        }
        if (i.tags.isNotEmpty()) {
            Spacer(Modifier.height(20.dp))
            Caption("Tags", Modifier.padding(start = 24.dp, bottom = 8.dp))
            Chips(i.tags.map { "#$it" }, emptySet()) { t -> model.openId = null; model.tag = t.drop(1) }
        }
        Spacer(Modifier.height(28.dp))
        Say(dates(i), Modifier.fillMaxWidth().padding(horizontal = 24.dp), size = 13.sp, color = Faint, align = TextAlign.Center)
    }
}

@Composable
private fun PasswordRow(i: Item, onCopy: () -> Unit, onHistory: () -> Unit) {
    // The strength goes in the label as words: a second row of dots would read as another password.
    val s = remember(i.password) { if (i.password.isEmpty()) null else Strength.check(i.password) }
    FieldRow(if (s == null) "Password" else "Password · ${s.label}", i.password, secret = true, onCopy = onCopy)
    if (i.history.isNotEmpty()) {
        Rule()
        Entry(if (i.history.size == 1) "1 earlier password" else "${i.history.size} earlier passwords", null, onClick = onHistory) { Icon(Icons.HISTORY, size = 20.dp, color = Grey) }
    }
}

private val day = DateTimeFormatter.ofPattern("d MMM yyyy")
fun date(ms: Long): String = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).format(day)

private fun dates(i: Item) = buildList {
    if (i.modified > 0 && i.modified != i.created) add("Changed ${date(i.modified)}")
    if (i.created > 0) add("Added ${date(i.created)}")
}.joinToString(" · ")

/** The earlier passwords, newest first. */
@Composable
fun HistoryList(model: Model, i: Item) {
    i.history.forEachIndexed { n, h ->
        if (n > 0) Rule()
        FieldRow("Until ${date(h.until)}", h.password, secret = true, onCopy = { model.copy("Old password", h.password, i) })
    }
}

/** A Wi-Fi network as a QR code any phone camera can join; or a 2FA code's setup, for moving it to another app. */
@Composable
fun WifiQr(i: Item) {
    val o = i.otp
    if (o != null) QrCode(o.uri(), o.name, "Scan it in another authenticator to move this code. Anyone who sees it can make your codes.")
    else QrCode(Wifi.qr(i.ssid, i.password, i.wifiSecurity, i.hiddenNetwork), i.ssid, "Point a phone's camera at it to join")
}

/** A QR code drawn in dots on white, so every camera reads it. */
@Composable
fun QrCode(text: String, title: String, line: String) {
    val m = remember(text) { QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 0, 0, mapOf(EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M, EncodeHintType.MARGIN to 0)) }
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.fillMaxWidth(0.82f).aspectRatio(1f).clip(RoundedCornerShape(28.dp)).background(White).padding(22.dp)) {
            Canvas(Modifier.fillMaxSize()) {
                val n = m.width
                val cell = size.width / n
                fun finder(x: Int, y: Int) = (x < 7 && y < 7) || (x >= n - 7 && y < 7) || (x < 7 && y >= n - 7)
                for (y in 0 until n) for (x in 0 until n) {
                    if (m.get(x, y) && !finder(x, y)) drawCircle(Color.Black, cell * 0.46f, Offset((x + 0.5f) * cell, (y + 0.5f) * cell))
                }
                // The three corner squares stay solid, with round corners, so cameras lock on.
                for ((fx, fy) in listOf(0 to 0, n - 7 to 0, 0 to n - 7)) {
                    val o = Offset(fx * cell, fy * cell)
                    drawRoundRect(Color.Black, o, Size(7 * cell, 7 * cell), CornerRadius(cell * 2))
                    drawRoundRect(Color.White, o + Offset(cell, cell), Size(5 * cell, 5 * cell), CornerRadius(cell * 1.4f))
                    drawRoundRect(Color.Black, o + Offset(2 * cell, 2 * cell), Size(3 * cell, 3 * cell), CornerRadius(cell))
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        Say(title, size = 18.sp, weight = 500)
        Say(line, Modifier.padding(horizontal = 12.dp), color = Grey, size = 14.sp, align = TextAlign.Center)
    }
}
