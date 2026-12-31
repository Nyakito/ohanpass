package com.ohansoftwares.ohanpass.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ohansoftwares.ohanpass.Model
import com.ohansoftwares.ohanpass.core.Fill
import com.ohansoftwares.ohanpass.core.Item
import com.ohansoftwares.ohanpass.core.Kind
import com.ohansoftwares.ohanpass.core.Search
import com.ohansoftwares.ohanpass.core.Vault
import com.ohansoftwares.ohanpass.fill.Form
import com.ohansoftwares.ohanpass.fill.place
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll

/** Autofill before there's a vault. */
@Composable
fun FillSetup(onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(24.dp), verticalArrangement = Arrangement.Center) {
        KeyDial(Modifier.align(Alignment.CenterHorizontally), size = 110.dp)
        Spacer(Modifier.height(24.dp))
        DotText("No vault yet", size = 26.sp)
        Spacer(Modifier.height(8.dp))
        Say("Open OhanPass and make your vault first. Then it can fill your sign-ins here.", color = Grey)
        Spacer(Modifier.height(24.dp))
        Pill("Close", Modifier.fillMaxWidth(), onClick = onClose)
    }
}

/** Every login, to pick one for a form that has none of its own yet. The pick is remembered for it. */
@Composable
fun FillPicker(model: Model, form: Form, onPick: (Item) -> Unit, onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    var query by remember { mutableStateOf("") }
    val context = LocalContext.current
    val where = remember { place(context, form.where) }
    val logins = Vault.shelf(model.contents).filter { it.kind == Kind.LOGIN }
    val mine = Fill.logins(model.contents, form.where)
    val shown = if (query.isBlank()) (mine + logins.filter { it !in mine }) else Search.find(logins, query)
    Column(Modifier.fillMaxSize().statusBarsPadding().imePadding()) {
        Header("Fill", onBack = onClose)
        Say("Pick the login for $where. OhanPass will offer it here from now on.", Modifier.padding(horizontal = 24.dp), size = 14.sp, color = Grey)
        Spacer(Modifier.height(12.dp))
        Field(query, { query = it }, "Search ${logins.size} logins", Modifier.padding(horizontal = 16.dp), lead = Icons.SEARCH, secret = true, autoFocus = mine.isEmpty())
        Spacer(Modifier.height(8.dp))
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 40.dp)) {
            if (shown.isEmpty()) item { Empty("None", if (logins.isEmpty()) "No logins in the vault yet." else "Nothing matches \"${query.trim()}\".") }
            items(shown, key = { it.id }) { i ->
                Row(Modifier.fillMaxWidth().press(sink = 0.98f) { onPick(i) }.padding(horizontal = 20.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    ItemTile(model, i)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Say(i.title, size = 16.sp, weight = 500, lines = 1)
                        if (i.subtitle.isNotEmpty()) Say(i.subtitle, size = 13.sp, color = Grey, lines = 1)
                    }
                    if (i in mine) Icon(Icons.CHECK, size = 18.dp, color = Grey)
                }
            }
        }
    }
}

/** A sign-in another app sent: save it as a new login, or as a new password for one that's here. */
@Composable
fun FillSave(model: Model, form: Form, onDone: () -> Unit) {
    BackHandler(onBack = onDone)
    val context = LocalContext.current
    val where = remember { place(context, form.where) }
    // The username as the form had it; when the form didn't say, or said wrong, you type it here.
    var user by remember { mutableStateOf(form.userValue) }
    val found = remember(model.contents) {
        Fill.saving(model.contents, form.where, form.userValue, form.passValue, System.currentTimeMillis())
            ?.let { if (it.id.isEmpty() && !form.where.web) it.copy(title = where) else it }
    }
    // A new login takes what's typed here; an update keeps the login's own username unless it had none.
    val plan = found?.let { p -> if (p.id.isEmpty() || p.username.isEmpty()) p.copy(username = user.trim()) else p }
    // Only the username is new, on the login OhanPass just saved with a suggested password: you've
    // said Save already, so it goes straight in, with no second question.
    val added = remember {
        plan?.takeIf { p -> p.id.isNotEmpty() && p.username.isNotEmpty() && model.contents.items.firstOrNull { it.id == p.id }?.let { it.username.isEmpty() && it.password == p.password } == true }
    }
    if (added != null) androidx.compose.runtime.LaunchedEffect(Unit) {
        model.saveFill(added)
        kotlinx.coroutines.delay(1_400)
        onDone()
    }
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(24.dp), verticalArrangement = Arrangement.Center) {
        if (added != null) {
            DotText("Saved", size = 26.sp)
            Spacer(Modifier.height(8.dp))
            Say("${added.username} is now the username of ${added.title}.", color = Grey)
            return@Column
        }
        if (plan == null) {
            DotText("Saved", size = 26.sp)
            Spacer(Modifier.height(8.dp))
            Say("This sign-in is in the vault already.", color = Grey)
            Spacer(Modifier.height(24.dp))
            Pill("Close", Modifier.fillMaxWidth(), onClick = onDone)
            return@Column
        }
        val update = plan.id.isNotEmpty()
        // Only the username is new: a login saved with a suggested password before you typed it.
        val nameOnly = update && model.contents.items.firstOrNull { it.id == plan.id }?.password == plan.password
        Tile(plan.title, Kind.LOGIN, size = 64.dp)
        Spacer(Modifier.height(18.dp))
        DotText(if (nameOnly) "Add username?" else if (update) "New password?" else "Save login?", size = 26.sp)
        Spacer(Modifier.height(8.dp))
        Say(if (nameOnly) "Add ${plan.username} to ${plan.title}, the login OhanPass saved with this password." else if (update) "Replace the password of ${plan.title} with the one you just used. The old one stays in its history." else "Keep this sign-in for $where in OhanPass.", color = Grey)
        Spacer(Modifier.height(20.dp))
        val typed = found?.let { it.id.isEmpty() || it.username.isEmpty() } == true
        if (typed) {
            Field(user, { user = it }, "Username or email", lead = Icons.PERSON, keyboard = androidx.compose.ui.text.input.KeyboardType.Email)
            Spacer(Modifier.height(10.dp))
        }
        Column(Modifier.fillMaxWidth().card(24.dp)) {
            if (!typed && plan.username.isNotEmpty()) { FieldRow("Username", plan.username); Rule() }
            FieldRow("Password", plan.password, secret = true)
        }
        Spacer(Modifier.height(24.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Pill("Not now", Modifier.weight(1f), dark = true, onClick = onDone)
            Pill(if (nameOnly) "Add" else if (update) "Update" else "Save", Modifier.weight(1f)) { model.saveFill(plan); onDone() }
        }
    }
}

/** Whether OhanPass is the phone's autofill service. */
fun isAutofill(c: android.content.Context): Boolean =
    runCatching { c.getSystemService(android.view.autofill.AutofillManager::class.java)?.hasEnabledAutofillServices() == true }.getOrDefault(false)

/** At the top of Settings while OhanPass isn't the autofill service: one tap to the phone's picker. */
@Composable
fun AutofillCard(onSet: () -> Unit) {
    Spacer(Modifier.height(12.dp))
    Column(Modifier.fillMaxWidth().card(24.dp).padding(20.dp)) {
        Icon(Icons.KEY, size = 26.dp, color = White)
        Spacer(Modifier.height(12.dp))
        Say("Set as autofill", size = 18.sp, weight = 500)
        Spacer(Modifier.height(4.dp))
        val keys = if (android.os.Build.VERSION.SDK_INT >= 34) ", and make and use passkeys" else ""
        Say("Fill your sign-ins and 2FA codes in apps and browsers, save new ones$keys. In Chrome, also turn on Settings › Autofill services › Autofill using another service.", size = 14.sp, color = Grey)
        Spacer(Modifier.height(16.dp))
        Pill("Set as autofill", Modifier.fillMaxWidth(), onClick = onSet)
    }
}

/**
 * "Suggest a strong password": one made here, where it will be saved (a new login, or a new
 * password on a login for this place), and Use, which saves it and fills it in.
 */
@Composable
fun FillSuggest(model: Model, form: Form, onUse: (password: String, username: String) -> Unit, onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    val context = LocalContext.current
    val where = remember { place(context, form.where) }
    var plain by remember { mutableStateOf(false) }
    var pw by remember(plain) { mutableStateOf(com.ohansoftwares.ohanpass.core.Generator.make(com.ohansoftwares.ohanpass.core.Recipe(symbols = !plain))) }
    val here = remember(model.contents) { Fill.logins(model.contents, form.where) }
    // A change-password form has a current-password field besides the new ones.
    val changing = form.signup && form.pass.size > form.fresh.size
    var target by remember { mutableStateOf(Fill.target(model.contents, form.where, form.userValue, changing)) }
    // What the form had when Android asked, which may be from before you typed: check or type it here.
    var user by remember { mutableStateOf(form.userValue) }
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
        Header("Strong password", onBack = onClose)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            Row(Modifier.fillMaxWidth().card(24.dp).padding(start = 20.dp, end = 10.dp, top = 18.dp, bottom = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                Say(pw, Modifier.weight(1f), size = 19.sp, weight = 500)
                RoundButton(Icons.DICE, "Another one", size = 44.dp, tint = Raised) { pw = com.ohansoftwares.ohanpass.core.Generator.make(com.ohansoftwares.ohanpass.core.Recipe(symbols = !plain)) }
            }
            Spacer(Modifier.height(10.dp))
            Column(Modifier.fillMaxWidth().card(24.dp)) {
                SettingSwitch(Icons.KEY, "No symbols", "For sites that won't take them", plain) { plain = it }
            }
            Spacer(Modifier.height(20.dp))
            Caption("SAVE IT AS", Modifier.padding(start = 6.dp, bottom = 9.dp))
            if (target == null) {
                Field(user, { user = it }, "Username or email for $where", lead = Icons.PERSON, keyboard = androidx.compose.ui.text.input.KeyboardType.Email)
                Spacer(Modifier.height(10.dp))
            }
            Column(Modifier.fillMaxWidth().card(24.dp)) {
                Entry("A new login for $where", user.ifEmpty { null }, onClick = { target = null }) { if (target == null) Icon(Icons.CHECK, color = White) }
                here.forEach { i ->
                    Rule()
                    Entry("New password for ${i.title}", i.username.ifEmpty { null }, onClick = { target = i }) { if (target?.id == i.id) Icon(Icons.CHECK, color = White) }
                }
            }
            Spacer(Modifier.height(10.dp))
            Say(
                if (target != null) "OhanPass saves it now, as you use it. The old password stays in the login's history."
                else "OhanPass saves it now, as you use it, so it's kept even if the page doesn't finish.",
                Modifier.padding(horizontal = 8.dp), size = 13.sp, color = Grey,
            )
        }
        Pill("Use password", Modifier.fillMaxWidth().padding(16.dp)) {
            model.useSuggested(form.where, user.trim(), pw, target, if (form.where.web) null else where)
            onUse(pw, target?.username?.ifEmpty { null } ?: user.trim())
        }
    }
}
