package com.ohansoftwares.ohanpass.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ohansoftwares.ohanpass.Model
import androidx.compose.runtime.LaunchedEffect
import com.ohansoftwares.ohanpass.core.Address
import com.ohansoftwares.ohanpass.core.Algo
import com.ohansoftwares.ohanpass.core.Base32
import com.ohansoftwares.ohanpass.core.Card
import com.ohansoftwares.ohanpass.core.Otp
import com.ohansoftwares.ohanpass.core.OtpType
import com.ohansoftwares.ohanpass.core.Extra
import com.ohansoftwares.ohanpass.core.Generator
import com.ohansoftwares.ohanpass.core.Item
import com.ohansoftwares.ohanpass.core.Kind
import com.ohansoftwares.ohanpass.core.Strength
import com.ohansoftwares.ohanpass.core.Wifi
import com.ohansoftwares.ohanpass.core.host

/** Adding or changing an item, as a full page. Leaving with changes asks first. */
@Composable
fun Editor(model: Model, start: Item, onScan: () -> Unit) {
    var d by remember { mutableStateOf(start) }
    // The code's key as typed, and its other settings; together they make the item's otp.
    var key by remember { mutableStateOf(start.otp?.secret.orEmpty()) }
    var opts by remember { mutableStateOf(start.otp ?: Otp("")) }
    LaunchedEffect(model.editorCode) { model.editorCode?.let { o -> opts = o; key = o.secret; model.editorCode = null } }
    var hidden by remember { mutableStateOf(start.id.isNotEmpty()) }
    var leaving by remember { mutableStateOf(false) }
    var newTag by remember { mutableStateOf("") }
    val isNew = start.id.isEmpty()
    // A login with only a website gets the site's name as its title.
    val title = d.title.ifBlank {
        when (d.kind) {
            Kind.LOGIN -> d.urls.firstOrNull()?.let(::host)?.substringBefore('.')?.replaceFirstChar(Char::uppercase).orEmpty()
            Kind.WIFI -> d.ssid
            Kind.CODE -> opts.issuer.ifBlank { opts.account }
            Kind.ADDRESS -> d.address?.name.orEmpty()
            else -> ""
        }
    }
    val coded = d.kind == Kind.LOGIN || d.kind == Kind.CODE
    val cleanKey = Base32.clean(key)
    val keyBad = coded && key.isNotBlank() && cleanKey == null
    val otp = if (!coded || cleanKey == null) null else opts.copy(
        secret = cleanKey,
        issuer = if (d.kind == Kind.CODE) title.trim() else opts.issuer.ifBlank { title.trim() },
        account = if (d.kind == Kind.CODE) opts.account.trim() else opts.account.ifBlank { d.username.trim() },
    )
    val final = d.copy(otp = otp)
    val changed = final != start
    val canSave = title.isNotBlank() && !keyBad && (otp == null || otp.valid) && (d.kind != Kind.CODE || otp != null)
    fun save() { if (canSave) model.commit(clean(final.copy(title = title.trim()), newTag)) }
    fun close() { if (changed) leaving = true else model.editing = null }
    BackHandler { close() }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().statusBarsPadding().imePadding()) {
            Header(if (!isNew) "Edit" else if (d.kind == Kind.CODE) "New code" else "New ${d.kind.label.lowercase()}", onBack = ::close) {
                RoundButton(Icons.CHECK, "Save", size = 44.dp, on = canSave, enabled = canSave, onClick = ::save)
            }
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(horizontal = 16.dp).padding(bottom = 40.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Label("Name")
                Field(d.title, { d = d.copy(title = it) }, if (title.isNotBlank() && d.title.isBlank()) title else if (d.kind == Kind.CODE) "Site or app, like GitHub" else if (d.kind == Kind.ADDRESS) "Like Home or Work" else "Name", words = true, autoFocus = isNew, next = true)
                when (d.kind) {
                    Kind.LOGIN -> {
                        Label("Sign in")
                        Field(d.username, { d = d.copy(username = it) }, "Username or email", lead = Icons.PERSON, keyboard = KeyboardType.Email, next = true)
                        PasswordField(model, d.password, hidden, { hidden = it }) { d = d.copy(password = it) }
                        Label("Websites")
                        val urls = d.urls.ifEmpty { listOf("") }
                        urls.forEachIndexed { n, u ->
                            Field(u, { v -> d = d.copy(urls = urls.toMutableList().also { it[n] = v }) }, "example.com", lead = Icons.GLOBE, keyboard = KeyboardType.Uri, end = if (urls.size > 1) ({
                                RoundButton(Icons.CLOSE, "Remove website", size = 36.dp, tint = Raised) { d = d.copy(urls = urls.toMutableList().also { it.removeAt(n) }) }
                            }) else null)
                        }
                        Add("Add a website") { d = d.copy(urls = urls + "") }
                        Label("2FA code (optional)")
                        CodeFields(key, opts, hidden, onScan, showAccount = false, onKey = { k -> fromLink(k)?.let { opts = it; key = it.secret } ?: run { key = k } }) { opts = it }
                        if (d.passkeys.isNotEmpty()) {
                            Label("Passkeys")
                            d.passkeys.forEach { p ->
                                Row(Modifier.fillMaxWidth().card(20.dp).padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.KEY, size = 20.dp, color = Grey)
                                    Spacer(Modifier.width(14.dp))
                                    Column(Modifier.weight(1f)) {
                                        Say(p.userName.ifEmpty { p.displayName.ifEmpty { "Passkey" } }, size = 15.sp, lines = 1)
                                        Say(p.rpId, size = 13.sp, color = Grey, lines = 1)
                                    }
                                    RoundButton(Icons.CLOSE, "Remove passkey", size = 36.dp, tint = Raised) { d = d.copy(passkeys = d.passkeys - p) }
                                }
                            }
                            Say("Removing one here doesn't take it off your account on the site.", Modifier.padding(start = 10.dp), size = 13.sp, color = Grey)
                        }
                    }
                    Kind.CODE -> {
                        Label("Code")
                        Field(opts.account, { opts = opts.copy(account = it) }, "Account, like you@mail.com", lead = Icons.PERSON, keyboard = KeyboardType.Email, next = true)
                        CodeFields(key, opts, hidden, onScan, showAccount = true, onKey = { k -> fromLink(k)?.let { opts = it; key = it.secret; if (d.title.isBlank()) d = d.copy(title = it.issuer) } ?: run { key = k } }) { opts = it }
                    }
                    Kind.CARD -> {
                        Label("Card")
                        Field(d.cardName, { d = d.copy(cardName = it.uppercase()) }, "Name on card", words = true, next = true)
                        Field(Card.grouped(d.cardNumber), { d = d.copy(cardNumber = Card.digits(it).take(19)) }, "Card number", keyboard = KeyboardType.Number, mono = true, secret = true, lead = Icons.CARD, next = true)
                        val digits = Card.digits(d.cardNumber)
                        if (digits.length >= 13 && !Card.luhn(digits)) Say("This number doesn't look right. Check for a typo.", Modifier.padding(start = 10.dp), size = 13.sp, color = Red)
                        else Card.brand(digits)?.let { Say(it, Modifier.padding(start = 10.dp), size = 13.sp, color = Grey) }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Field(d.cardExpiry, { d = d.copy(cardExpiry = it.take(7)) }, "MM/YY", Modifier.weight(1f), keyboard = KeyboardType.Number, mono = true, next = true)
                            Field(d.cardCode, { d = d.copy(cardCode = it.filter(Char::isDigit).take(4)) }, "Security code", Modifier.weight(1f), keyboard = KeyboardType.NumberPassword, secret = true, hidden = hidden, mono = true, next = true)
                        }
                        Field(d.cardPin, { d = d.copy(cardPin = it.filter(Char::isDigit).take(12)) }, "PIN (optional)", keyboard = KeyboardType.NumberPassword, secret = true, hidden = hidden, mono = true)
                    }
                    Kind.WIFI -> {
                        Label("Network")
                        Field(d.ssid, { d = d.copy(ssid = it) }, "Network name", lead = Icons.WIFI, next = true)
                        Choice(Wifi.Security.entries, d.wifiSecurity, { if (it == Wifi.Security.WPA) "WPA" else it.label }) { d = d.copy(wifiSecurity = it) }
                        if (d.wifiSecurity != Wifi.Security.OPEN) PasswordField(model, d.password, hidden, { hidden = it }) { d = d.copy(password = it) }
                        Row(Modifier.fillMaxWidth().press(sink = 0.98f) { d = d.copy(hiddenNetwork = !d.hiddenNetwork) }.padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Say("Hidden network", Modifier.weight(1f))
                            Toggle(d.hiddenNetwork) { d = d.copy(hiddenNetwork = it) }
                        }
                    }
                    Kind.ADDRESS -> {
                        val a = d.address ?: Address()
                        fun set(x: Address) { d = d.copy(address = x) }
                        Label("Who")
                        Field(a.name, { set(a.copy(name = it)) }, "Full name", lead = Icons.PERSON, words = true, next = true)
                        Field(a.company, { set(a.copy(company = it)) }, "Company (optional)", words = true, next = true)
                        Label("Address")
                        Field(a.street, { set(a.copy(street = it)) }, "Street and number\nFlat, floor or building", lead = Icons.PIN, single = false, words = true)
                        Field(a.city, { set(a.copy(city = it)) }, "Town or city", words = true, next = true)
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Field(a.region, { set(a.copy(region = it)) }, "County or state", Modifier.weight(1f), words = true, next = true)
                            Field(a.postcode, { set(a.copy(postcode = it.uppercase())) }, "Postcode", Modifier.weight(1f), keyboard = KeyboardType.Ascii, mono = true, next = true)
                        }
                        Field(a.country, { set(a.copy(country = it)) }, "Country", lead = Icons.GLOBE, words = true, next = true)
                        Label("Contact")
                        Field(a.phone, { set(a.copy(phone = it)) }, "Phone", lead = Icons.PHONE, keyboard = KeyboardType.Phone, mono = true, next = true)
                        Field(a.email, { set(a.copy(email = it.trim())) }, "Email", lead = Icons.MAIL, keyboard = KeyboardType.Email)
                        Say("OhanPass offers it on checkout and delivery forms in apps and browsers.", Modifier.padding(start = 10.dp), size = 13.sp, color = Grey)
                    }
                    Kind.NOTE -> {}
                }
                Label(if (d.kind == Kind.NOTE) "Note" else "Note (optional)")
                Field(d.note, { d = d.copy(note = it) }, if (d.kind == Kind.NOTE) "Write anything. It's sealed like a password." else "Anything else to remember", single = false)

                if (d.extras.isNotEmpty()) Label("More fields")
                d.extras.forEachIndexed { n, e ->
                    fun set(x: Extra) { d = d.copy(extras = d.extras.toMutableList().also { it[n] = x }) }
                    Column(Modifier.fillMaxWidth().card(24.dp).padding(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Field(e.name, { set(e.copy(name = it)) }, "Field name, like PIN", words = true, end = {
                            RoundButton(Icons.CLOSE, "Remove field", size = 36.dp, tint = Raised) { d = d.copy(extras = d.extras.toMutableList().also { it.removeAt(n) }) }
                        })
                        Field(e.value, { set(e.copy(value = it)) }, "Value", secret = e.secret, hidden = e.secret && hidden, mono = e.secret)
                        Row(Modifier.fillMaxWidth().press(sink = 0.98f) { set(e.copy(secret = !e.secret)) }.padding(horizontal = 10.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Say("Hide it like a password", Modifier.weight(1f), size = 14.sp, color = Grey)
                            Toggle(e.secret) { set(e.copy(secret = it)) }
                        }
                    }
                }
                Add("Add a field") { d = d.copy(extras = d.extras + Extra("", "")) }

                Label("Tags")
                if (d.tags.isNotEmpty()) Chips(d.tags.map { "#$it ×" }, emptySet()) { t ->
                    d = d.copy(tags = d.tags - t.removePrefix("#").removeSuffix(" ×"))
                }
                Field(newTag, { newTag = it.replace("#", "").replace(",", "") }, "Add a tag, like Work", lead = Icons.TAG, words = true, onDone = {
                    if (newTag.isNotBlank()) { d = d.copy(tags = (d.tags + newTag.trim()).distinct()); newTag = "" }
                })
                Spacer(Modifier.height(6.dp))
                Pill(if (isNew) "Add to the vault" else "Save", Modifier.fillMaxWidth(), enabled = canSave, onClick = ::save)
            }
        }
        Panel(leaving, onClose = { leaving = false }, title = "Discard changes?") {
            Say("What you typed here won't be saved.", color = Grey)
            Spacer(Modifier.height(20.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Pill("Keep editing", Modifier.weight(1f), dark = true) { leaving = false }
                Pill("Discard", Modifier.weight(1f), danger = true) { leaving = false; model.editing = null }
            }
        }
    }
}

private fun fromLink(text: String): Otp? = if (text.trim().startsWith("otpauth://", true)) Otp.fromUri(text) else null

/** A 2FA code's setup key (or a pasted link), a scan button, its live code, and its settings. */
@Composable
private fun CodeFields(key: String, opts: Otp, hidden: Boolean, onScan: () -> Unit, showAccount: Boolean, onKey: (String) -> Unit, onOpts: (Otp) -> Unit) {
    var more by remember { mutableStateOf(opts.type != OtpType.TOTP || opts.algorithm != Algo.SHA1 || opts.digits != 6 || opts.period != 30) }
    Field(key, onKey, "Setup key or otpauth:// link", lead = Icons.DIAL, secret = true, hidden = hidden && key.isNotEmpty(), mono = true, end = {
        if (key.isNotEmpty()) { RoundButton(Icons.CLOSE, "Remove the code", size = 36.dp, tint = Raised) { onKey("") }; Spacer(Modifier.width(4.dp)) }
        RoundButton(Icons.CAMERA, "Scan its QR code", size = 36.dp, tint = Raised, onClick = onScan)
    })
    val clean = Base32.clean(key)
    when {
        key.isBlank() -> Say(if (showAccount) "Scan the site's QR code, or type the key it shows." else "Scan the QR code the site shows when you turn on two-factor sign-in, and the code lives with this login.",
            Modifier.padding(horizontal = 10.dp), size = 13.sp, color = Grey)
        clean == null -> Say("That key isn't right: it's letters A to Z and numbers 2 to 7.", Modifier.padding(horizontal = 10.dp), size = 13.sp, color = Red)
        else -> {
            val o = opts.copy(secret = clean)
            if (o.valid) Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Say("Now", Modifier.width(48.dp), size = 13.sp, color = Grey)
                CodeText(o, rememberClock(), size = 22.sp, showNext = false)
            }
        }
    }
    if (key.isNotBlank()) {
        if (!more) Add("Code settings") { more = true }
        else Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Choice(OtpType.entries, opts.type, { when (it) { OtpType.TOTP -> "Time"; OtpType.HOTP -> "Counter"; OtpType.STEAM -> "Steam" } }) { onOpts(opts.copy(type = it)) }
            if (opts.type != OtpType.STEAM) {
                Choice(Algo.entries, opts.algorithm, { it.name.replace("SHA", "SHA-") }) { onOpts(opts.copy(algorithm = it)) }
                Choice(listOf(6, 7, 8), opts.digits, { "$it digits" }) { onOpts(opts.copy(digits = it)) }
            }
            if (opts.type == OtpType.HOTP) Field(opts.counter.toString(), { v -> v.filter(Char::isDigit).take(12).toLongOrNull()?.let { onOpts(opts.copy(counter = it)) } }, "Counter", keyboard = KeyboardType.Number, mono = true)
            else if (opts.type == OtpType.TOTP) Choice(listOf(30, 60), opts.period, { "Every $it s" }) { onOpts(opts.copy(period = it)) }
        }
    }
}

/** Blank websites and nameless empty fields go; a tag still being typed is kept. */
private fun clean(i: Item, pendingTag: String) = i.copy(
    urls = i.urls.map(String::trim).filter(String::isNotEmpty),
    extras = i.extras.filter { it.name.isNotBlank() || it.value.isNotBlank() },
    tags = if (pendingTag.isNotBlank()) (i.tags + pendingTag.trim()).distinct() else i.tags,
    cardExpiry = if (i.kind == Kind.CARD) Card.expiry(i.cardExpiry) ?: i.cardExpiry else i.cardExpiry,
    address = i.address?.let { a -> a.copy(name = a.name.trim(), street = a.lines.joinToString("\n"), city = a.city.trim(), region = a.region.trim(), postcode = a.postcode.trim(), country = a.country.trim(), phone = a.phone.trim()) },
)

@Composable
private fun Label(text: String) = Caption(text, Modifier.padding(start = 10.dp, top = 12.dp))

@Composable
private fun Add(text: String, onClick: () -> Unit) {
    Row(Modifier.press(sink = 0.97f, onClick = onClick).padding(horizontal = 10.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.PLUS, size = 18.dp, color = Grey)
        Spacer(Modifier.width(8.dp))
        Say(text, size = 14.sp, color = Grey, weight = 500)
    }
}

/** A password field with show/hide and a generate button, and its strength under it. */
@Composable
private fun PasswordField(model: Model, value: String, hidden: Boolean, onHidden: (Boolean) -> Unit, onChange: (String) -> Unit) {
    Field(value, onChange, "Password", lead = Icons.LOCK, secret = true, hidden = hidden, mono = true, end = {
        RoundButton(if (hidden) Icons.EYE else Icons.EYE_OFF, if (hidden) "Show" else "Hide", size = 36.dp, tint = Raised) { onHidden(!hidden) }
        Spacer(Modifier.width(4.dp))
        RoundButton(Icons.DICE, "Make a strong password", size = 36.dp, tint = Raised) {
            val p = Generator.make(model.recipe); onChange(p); onHidden(false); model.generated(p)
        }
    })
    if (value.isNotEmpty()) {
        val s = remember(value) { Strength.check(value) }
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            StrengthDots(s.bits, Modifier.weight(1f), count = 18)
            Spacer(Modifier.width(12.dp))
            Say(s.label, size = 13.sp, color = Grey, weight = 500)
        }
    }
}
