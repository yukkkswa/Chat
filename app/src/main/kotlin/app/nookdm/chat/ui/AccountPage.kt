package app.nookdm.chat.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.nookdm.chat.data.AuthState
import app.nookdm.chat.data.Field as At
import app.nookdm.chat.data.passwordProblem

/** Settings, Account. */
@Composable
fun AccountPage() {
    val s = skin; val u = ui; val x = snap; val me = x.me; val a = (x.auth as? AuthState.SignedIn)?.account
    var open by rememberSaveable { mutableStateOf(false) }
    val old by produceState(false, x.device.session, x.people.size) { value = a != null && u.graph.repo.unclaimed() }
    @Composable fun Value(text: String) = Txt(text, Modifier.padding(start = 8.dp), 14f, s.muted, lines = 1)
    val shared: @Composable () -> Unit = { SwitchItem(Ic.key, "Share API keys", "Every account on this phone uses the same keys", x.device.sharedKeys) { v -> u.model.run { u.graph.repo.shareKeys(v) } } }
    if (a == null) {
        Column(Modifier.padding(horizontal = 24.dp, vertical = 20.dp).fillMaxWidth(), Arrangement.spacedBy(9.dp), Alignment.CenterHorizontally) {
            MeAvatar(76.dp); Spacer(Modifier.height(4.dp)); Txt("You don't have an account yet", size = 19f, color = s.bright, weight = FontWeight.SemiBold)
            Txt("Create one and your friends, chats and items move into it. Until then everything works as before.", color = s.soft, align = androidx.compose.ui.text.style.TextAlign.Center)
            Spacer(Modifier.height(6.dp)); Btn("Sign up or log in", Modifier.fillMaxWidth()) { u.auth({ u.say(it.message ?: "") }) { addAnother() } }
        }
        return
    }
    if (s.flat) Row(Modifier.padding(horizontal = 16.dp, vertical = 10.dp).fillMaxWidth(), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) { MeAvatar(60.dp, status = true); Column(Modifier.weight(1f)) { Name(me, size = 19f, weight = FontWeight.Bold); Txt(me.username, size = 14f, color = s.soft) }; Btn("Edit", small = true) { u.show(Sheet.EditMe) } }
    Label("Account Information")
    Card {
        Item(null, "Username", onClick = { u.show(Sheet.EditMe) }) { Value(me.username); Next() }; Gap(false)
        Item(null, "Display name", onClick = { u.show(Sheet.EditMe) }) { Value(me.name); Next() }; Gap(false)
        Item(null, "Email", if (open) a.email else masked(a.email), onClick = { open = !open }) { Txt(if (open) "Hide" else "Reveal", size = 14f, color = s.link, weight = FontWeight.Medium) }; Gap(false)
        Item(null, "Member since") { Value(Clock.long(a.created)) }
    }
    Label("Password and keys")
    Card { Item(Ic.lock, "Change password", onClick = { u.show(Sheet.NewPassword) }) { Next() }; Gap(); shared() }
    if (old) { Label("Chats from before"); Card { Item(Ic.box, "Bring in older chats", "Friends and chats that aren't in any account yet", onClick = { u.show(Sheet.Ask("Bring in older chats?", "Those friends, chats and items move into this account. What you have now stays.", "Bring them in") { u.auth({ u.say(it.message ?: "") }, { u.say("Your older chats are here now") }) { claim() } }) }) { Next() } } }
    Label("Account Management")
    Card {
        Item(Ic.swap, "Switch account", onClick = { u.show(Sheet.Accounts) }) { Next() }; Gap()
        Item(Ic.logout, "Log out", danger = true, onClick = { u.logOut() }); Gap()
        Item(Ic.trash, "Delete account", danger = true, onClick = { u.show(Sheet.DeleteAccount) })
    }
    Pad { Txt("This account only exists on this phone and in your backup file. Your password is stored as a salted hash, so nobody can read it, Nook included.", size = 13.5f, color = s.muted) }
}

@Composable
fun Accounts(close: () -> Unit) {
    val u = ui; val x = snap
    Title("Switch account")
    for (a in x.accounts) AccountRow(a, x.device.session ?: "") { close(); if (a.id != x.device.session) { if (a.open) u.auth({ u.say(it.message ?: "") }) { switchTo(a.id) } else u.auth({ u.say(it.message ?: "") }) { addAnother() } } }
    Item(Ic.plus, "Add an account", onClick = { close(); u.auth({ u.say(it.message ?: "") }) { addAnother() } })
}

@Composable
fun ColumnScope.NewPassword(close: () -> Unit) {
    val u = ui; val bad = remember { mutableStateMapOf<At, String>() }
    var was by remember { mutableStateOf("") }; var new by remember { mutableStateOf("") }; var busy by remember { mutableStateOf(false) }
    val go = { if (!busy) { bad.clear(); if (was.isEmpty()) bad[At.OTHER] = "Enter your current password"; passwordProblem(new)?.let { bad[At.PASSWORD] = it }; if (bad.isEmpty()) { busy = true; u.auth({ busy = false; bad[it.field] = it.message ?: "" }, { close(); u.say("Password changed") }) { changePassword(was, new) } } } }
    Title("Change password")
    Column(Modifier.padding(horizontal = 18.dp, vertical = 6.dp), Arrangement.spacedBy(15.dp)) { Password(was, { was = it; bad.remove(At.OTHER) }, "Current password", bad[At.OTHER] ?: ""); Password(new, { new = it; bad.remove(At.PASSWORD) }, "New password", bad[At.PASSWORD] ?: "", "At least 8 characters", go); Btn(if (busy) "One moment..." else "Save", Modifier.fillMaxWidth(), enabled = !busy, onClick = go) }
}

@Composable
fun ColumnScope.DeleteAccount(close: () -> Unit) {
    val u = ui; val x = snap
    var pass by remember { mutableStateOf("") }; var bad by remember { mutableStateOf("") }; var busy by remember { mutableStateOf(false) }
    val go = { if (!busy) { if (pass.isEmpty()) bad = "Enter your password" else { busy = true; u.auth({ busy = false; bad = it.message ?: "" }, close) { delete(pass) } } } }
    Title("Delete account")
    Column(Modifier.padding(horizontal = 18.dp, vertical = 6.dp), Arrangement.spacedBy(15.dp)) {
        Txt("This deletes **${x.me.username}** with ${count(x.friends.size, "friend")}, every chat, memory and item. The next automatic backup won't have them either. You can't undo it.", color = skin.soft, rich = true)
        Password(pass, { pass = it; bad = "" }, "Your password", bad, onDone = go); Btn(if (busy) "Deleting..." else "Delete account", Modifier.fillMaxWidth(), Tone.DANGER, enabled = !busy, onClick = go); Btn("Cancel", Modifier.fillMaxWidth(), Tone.SOFT, onClick = close)
    }
}
