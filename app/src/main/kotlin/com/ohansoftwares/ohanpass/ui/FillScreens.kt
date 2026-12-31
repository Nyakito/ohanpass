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

/** Autofill before there's a vault. */
@Composable
fun FillSetup(onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(24.dp), verticalArrangement = Arrangement.Center) {
        Keyhole(Modifier.align(Alignment.CenterHorizontally), size = 110.dp)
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
                    Tile(i.title, i.kind)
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
    val plan = remember(model.contents) {
        Fill.saving(model.contents, form.where, form.userValue, form.passValue, System.currentTimeMillis())
            ?.let { if (it.id.isEmpty() && !form.where.web) it.copy(title = where) else it }
    }
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(24.dp), verticalArrangement = Arrangement.Center) {
        if (plan == null) {
            DotText("Saved", size = 26.sp)
            Spacer(Modifier.height(8.dp))
            Say("This sign-in is in the vault already.", color = Grey)
            Spacer(Modifier.height(24.dp))
            Pill("Close", Modifier.fillMaxWidth(), onClick = onDone)
            return@Column
        }
        val update = plan.id.isNotEmpty()
        Tile(plan.title, Kind.LOGIN, size = 64.dp)
        Spacer(Modifier.height(18.dp))
        DotText(if (update) "New password?" else "Save login?", size = 26.sp)
        Spacer(Modifier.height(8.dp))
        Say(if (update) "Replace the password of ${plan.title} with the one you just used. The old one stays in its history." else "Keep this sign-in for $where in OhanPass.", color = Grey)
        Spacer(Modifier.height(20.dp))
        Column(Modifier.fillMaxWidth().card(24.dp)) {
            if (plan.username.isNotEmpty()) { FieldRow("Username", plan.username); Rule() }
            FieldRow("Password", plan.password, secret = true)
        }
        Spacer(Modifier.height(24.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Pill("Not now", Modifier.weight(1f), dark = true, onClick = onDone)
            Pill(if (update) "Update" else "Save", Modifier.weight(1f)) { model.saveFill(plan); onDone() }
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
