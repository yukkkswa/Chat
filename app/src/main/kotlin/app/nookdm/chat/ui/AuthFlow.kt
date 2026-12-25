package app.nookdm.chat.ui

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.nookdm.chat.Welcome
import app.nookdm.chat.data.AccountInfo
import app.nookdm.chat.data.AuthError
import app.nookdm.chat.data.AuthRepository
import app.nookdm.chat.data.Backup
import app.nookdm.chat.data.Field as At
import app.nookdm.chat.data.NewAccount
import app.nookdm.chat.data.Profile
import app.nookdm.chat.data.cleanEmail
import app.nookdm.chat.data.emailProblem
import app.nookdm.chat.data.passwordProblem
import app.nookdm.chat.data.usernameProblem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private enum class Stage { LANDING, SIGN_UP, LOG_IN, RESET }

/** Runs something from the account system. It outlives the screen, because logging in replaces the screen it was started from. */
fun Ui.auth(fail: (AuthError) -> Unit, done: () -> Unit = {}, block: suspend AuthRepository.() -> Unit) = model.run {
    try { graph.auth.block(); done() } catch (e: CancellationException) { throw e } catch (e: AuthError) { fail(e) } catch (e: Exception) { fail(AuthError(At.OTHER, "That didn't work. Try again.")) }
}

fun Ui.logOut() = show(Sheet.Ask("Log out?", "Your chats stay on this phone. You need your password to get back in.", "Log out", true) { auth({ say(it.message ?: "") }) { logOut() } })

/** Keeps the first letter and the end, so you recognise it and others can't read it. */
fun masked(email: String): String { val (name, host) = email.split('@', limit = 2).let { it[0] to it.getOrElse(1) { "" } }; return name.take(1) + "*".repeat((name.length - 1).coerceIn(3, 10)) + "@" + host }

/** Sign up, log in and everything around it. With an [offer], this is the first launch. */
@Composable
fun AuthFlow(offer: Welcome.Offer?) {
    val s = skin; val u = ui; val g = u.graph; val x = snap
    var stage by rememberSaveable { mutableStateOf(Stage.LANDING) }
    var email by rememberSaveable { mutableStateOf("") }
    // Chats from before accounts, waiting for someone to take them.
    val old by produceState<Boolean?>(null, x.loaded) { value = g.repo.unclaimed() }
    val me by produceState<Profile?>(null) { value = g.repo.guestProfile() }
    BackHandler(stage != Stage.LANDING) { stage = if (stage == Stage.RESET) Stage.LOG_IN else Stage.LANDING }
    // After the first account there is nothing left to offer.
    val finish = { if (offer != null) u.model.run { g.startFresh() } }
    val claims = old == true
    if (old == null) return
    Column(Modifier.fillMaxSize().background(if (s.id == "discord" && stage == Stage.LANDING) Brush.verticalGradient(listOf(Color(0xFF1A1C4A), s.deep, s.deep)) else Brush.verticalGradient(listOf(s.deep, s.deep))).statusBarsPadding().navigationBarsPadding().imePadding()) {
        when (stage) {
            Stage.LANDING -> Landing(offer?.found, claims, me, { stage = Stage.SIGN_UP }, { email = ""; stage = Stage.LOG_IN }, { email = it; stage = Stage.LOG_IN })
            Stage.SIGN_UP -> SignUp(me.takeIf { claims }, claims, finish, { stage = Stage.LANDING }) { email = it; stage = Stage.LOG_IN }
            Stage.LOG_IN -> LogIn(email, finish, { stage = Stage.LANDING }, { stage = Stage.SIGN_UP }) { email = it; stage = Stage.RESET }
            Stage.RESET -> Reset(email) { stage = Stage.LOG_IN }
        }
    }
}

// ============================================================ the first screen
@Composable
private fun ColumnScope.Landing(found: Backup?, claims: Boolean, me: Profile?, signUp: () -> Unit, logIn: () -> Unit, password: (String) -> Unit) {
    val s = skin; val u = ui; val g = u.graph; val x = snap
    var busy by remember { mutableStateOf(false) }
    val bring = { b: Backup -> busy = true; u.model.run { try { g.restore(b); if (b.accounts.isNotEmpty()) u.say("Restored. Log in to open your chats.") } catch (e: CancellationException) { throw e } catch (e: Exception) { u.say("That backup couldn't be restored") } finally { busy = false } } }
    val pick = rememberPickBackup { bring(it) }
    Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 28.dp, vertical = 20.dp), Arrangement.Center, Alignment.CenterHorizontally) {
        Mark(); Spacer(Modifier.height(26.dp))
        Txt(when { claims -> "Keep your chats"; x.accounts.isNotEmpty() -> "Choose an account"; s.id == "telegram" -> "Nook"; else -> "Welcome to Nook" }, size = if (s.flat) 29f else 27f, color = s.bright, weight = if (s.flat) FontWeight.ExtraBold else if (s.id == "telegram") FontWeight.SemiBold else FontWeight.Medium, align = TextAlign.Center)
        Txt(
            when {
                claims -> "Nook has accounts now. Create one and all your friends, chats and keys move into it."
                x.accounts.isNotEmpty() -> "Each account has its own friends and chats."
                found != null -> "There's a backup on this phone with ${found.about()}."
                else -> "Friends who text like people do. Your account and chats stay on this phone."
            }, Modifier.padding(top = 10.dp).widthIn(max = 330.dp), 15.5f, s.soft, align = TextAlign.Center,
        )
        if (claims && me != null) Row(Modifier.padding(top = 24.dp).background(s.card, RoundedCornerShape(s.corner)).padding(start = 12.dp, end = 20.dp, top = 11.dp, bottom = 11.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { Avatar(me, 42.dp, ring = s.card, deco = false); Column { Txt(me.name, size = 16f, color = s.bright, weight = FontWeight.SemiBold, lines = 1); Txt("Your friends, chats and items are safe", size = 13f, color = s.muted) } }
        if (x.accounts.isNotEmpty()) Column(Modifier.padding(top = 22.dp).widthIn(max = 420.dp).fillMaxWidth().clip(RoundedCornerShape(s.corner)).background(s.card)) { for (a in x.accounts) AccountRow(a, "") { if (a.open) u.auth({ password(a.email) }) { switchTo(a.id) } else password(a.email) } }
    }
    Column(Modifier.align(Alignment.CenterHorizontally).widthIn(max = 460.dp).padding(start = 24.dp, end = 24.dp, bottom = 20.dp, top = 6.dp), Arrangement.spacedBy(10.dp), Alignment.CenterHorizontally) {
        val wide = Modifier.fillMaxWidth()
        if (found != null) Btn(if (busy) "Restoring..." else "Restore my chats", wide, enabled = !busy) { bring(found) }
        Btn(if (claims) "Create an account" else "Sign Up", wide, if (found != null) Tone.SOFT else Tone.MAIN, enabled = !busy, onClick = signUp)
        if (x.accounts.isNotEmpty()) Btn("Log In", wide, Tone.SOFT, enabled = !busy, onClick = logIn)
        if (claims) TextBtn("Not now") { u.auth({ u.say(it.message ?: "") }) { later() } } else TextBtn(if (busy) "Restoring..." else "Restore from a backup file") { if (!busy) pick() }
    }
}

/** The picture on the first screen. Discord gets a friendly crowd, Signal a quiet icon, Telegram its plane. */
@Composable
private fun Mark() {
    val s = skin
    when (s.id) {
        "telegram" -> Box(Modifier.size(118.dp).background(Brush.verticalGradient(listOf(Color(0xFF6AB8F0), Color(0xFF2F87CB))), CircleShape), Alignment.Center) { Icon(s.send, null, Modifier.size(62.dp), Color.White) }
        "signal" -> Box(Modifier.size(104.dp).background(s.card, RoundedCornerShape(30.dp)), Alignment.Center) { Icon(Ic.msg, null, Modifier.size(50.dp), s.link) }
        else -> Box(Modifier.size(190.dp, 118.dp)) {
            for ((i, e) in listOf("🦊", "👋", "🎧").withIndex()) Box(Modifier.align(Alignment.Center).offset(x = ((i - 1) * 58).dp, y = if (i == 1) (-8).dp else 14.dp).size(if (i == 1) 92.dp else 70.dp).background(if (i == 1) s.accent else s.card, RoundedCornerShape(28.dp)), Alignment.Center) { Twemoji(e, if (i == 1) 50.dp else 36.dp, i == 1) }
        }
    }
}

@Composable
private fun TextBtn(text: String, onClick: () -> Unit) = Box(Modifier.clip(CircleShape).clickable(onClick = onClick).padding(horizontal = 18.dp, vertical = 11.dp)) { Txt(text, size = 14.5f, color = skin.link, weight = FontWeight.Medium) }

@Composable
fun AccountRow(a: AccountInfo, current: String, onClick: () -> Unit) {
    val s = skin
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 11.dp), Arrangement.spacedBy(13.dp), Alignment.CenterVertically) {
        Avatar(Profile(name = a.name, username = a.username, avatar = a.avatar, hue = a.hue), 42.dp, deco = false, ring = s.card)
        Column(Modifier.weight(1f)) { Txt(a.name, size = 16f, color = s.bright, weight = FontWeight.Medium, lines = 1); Txt(if (a.id == current) "Logged in" else if (a.open) a.username else "${a.username}, needs its password", size = 13.5f, color = s.muted, lines = 1) }
        if (a.id == current) Icon(Ic.check, "This account", Modifier.size(21.dp), s.link) else Next()
    }
}

// ============================================================ forms
/** A back button, a heading in the theme's own manner, and the fields. The button stays above the keyboard. */
@Composable
private fun ColumnScope.Form(title: String, text: String, back: () -> Unit, button: String, busy: Boolean, go: () -> Unit, foot: @Composable () -> Unit = {}, fields: @Composable ColumnScope.() -> Unit) {
    val s = skin; val focus = LocalFocusManager.current; val center = s.id != "signal"
    Box(Modifier.padding(4.dp)) { IconBtn(Ic.back, "Back", tint = s.bright, box = 48.dp, onClick = back) }
    Column(Modifier.weight(1f).align(Alignment.CenterHorizontally).widthIn(max = 460.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp)) {
        Txt(title, Modifier.fillMaxWidth(), if (s.flat) 25f else 26f, s.bright, if (s.flat) FontWeight.ExtraBold else FontWeight.Medium, align = if (center) TextAlign.Center else null)
        Txt(text, Modifier.fillMaxWidth().padding(top = 7.dp, bottom = 24.dp), 15f, s.soft, align = if (center) TextAlign.Center else null)
        Column(verticalArrangement = Arrangement.spacedBy(17.dp), content = fields)
        Spacer(Modifier.height(16.dp))
    }
    Column(Modifier.align(Alignment.CenterHorizontally).widthIn(max = 460.dp).fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 6.dp, bottom = 14.dp), horizontalAlignment = Alignment.CenterHorizontally) { Btn(if (busy) "One moment..." else button, Modifier.fillMaxWidth(), enabled = !busy) { focus.clearFocus(); go() }; foot() }
}

/** A password with an eye to look at it. */
@Composable
fun Password(value: String, onChange: (String) -> Unit, label: String, error: String = "", note: String = "", onDone: (() -> Unit)? = null) {
    var show by remember { mutableStateOf(false) }
    Field(value, onChange, label = label, note = error.ifEmpty { note }, noteColor = if (error.isEmpty()) skin.muted else Danger, max = 128, secret = !show, plain = true, bad = error.isNotEmpty(), next = onDone == null, onDone = onDone, tail = { IconBtn(if (show) Ic.eyeOff else Ic.eye, if (show) "Hide password" else "Show password", tint = skin.muted, size = 21.dp, box = 46.dp) { show = !show } })
}

@Composable
private fun Problem(text: String) { if (text.isNotEmpty()) Txt(text, size = 14f, color = Danger) }

@Composable
private fun ColumnScope.SignUp(old: Profile?, claims: Boolean, finish: () -> Unit, back: () -> Unit, instead: (String) -> Unit) {
    val s = skin; val u = ui; val x = snap; val scope = rememberCoroutineScope()
    var email by rememberSaveable { mutableStateOf("") }; var user by rememberSaveable { mutableStateOf(old?.username ?: "") }; var name by rememberSaveable { mutableStateOf(old?.name ?: "") }
    var pass by remember { mutableStateOf("") }; var pic by rememberSaveable { mutableStateOf(old?.avatar ?: "") }; var busy by remember { mutableStateOf(false) }
    val bad = remember { mutableStateMapOf<At, String>() }
    val photo = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> if (uri != null) scope.launch { try { pic = u.graph.files.import(uri, 512, true).url } catch (e: CancellationException) { throw e } catch (e: Exception) { u.say("This phone can't open that picture") } } }
    fun put(f: At, problem: String?) { if (problem == null) bad.remove(f) else bad[f] = problem }
    fun go() {
        if (busy) return
        put(At.EMAIL, emailProblem(email) ?: if (x.accounts.any { it.email == cleanEmail(email) }) "There's already an account with that email. Log in instead." else null)
        put(At.USERNAME, usernameProblem(user) ?: if (x.accounts.any { it.username == user.trim() }) "That username is taken" else null)
        put(At.PASSWORD, passwordProblem(pass)); bad.remove(At.OTHER)
        if (bad.isNotEmpty()) return
        busy = true
        u.auth({ busy = false; bad[it.field] = it.message ?: "" }, finish) { signUp(NewAccount(email, user, name, pass, pic, claims)) }
    }
    Form(if (s.flat) "Create an account" else if (s.id == "signal") "Set up your profile" else "Your info", if (claims) "Everything you have moves into it." else "It only exists on this phone. No email is sent.", back, if (claims) "Create and move my chats" else "Sign Up", busy, ::go, { if (x.accounts.isNotEmpty()) TextBtn("Already have an account? Log in") { instead(email) } }) {
        Box(Modifier.align(Alignment.CenterHorizontally).clip(CircleShape).clickable(onClickLabel = "Choose a picture") { photo.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) {
            if (pic.isNotEmpty()) Avatar(Profile(avatar = pic, name = name), 84.dp, deco = false) else Box(Modifier.size(84.dp).background(s.card, CircleShape).border(1.5.dp, s.hover, CircleShape), Alignment.Center) { Icon(Ic.img, "Choose a picture", Modifier.size(28.dp), s.link) }
        }
        Txt(if (pic.isEmpty()) "Picture, optional" else "Tap to change", Modifier.align(Alignment.CenterHorizontally).offset(y = (-9).dp), 13f, s.muted)
        Field(email, { email = it; bad.remove(At.EMAIL) }, label = "Email", hint = "you@example.com", note = bad[At.EMAIL] ?: "", noteColor = Danger, bad = At.EMAIL in bad, email = true, next = true, max = 254)
        Field(name, { name = it }, label = "Display name", hint = "What friends call you", next = true, max = 32)
        Field(user, { user = it.lowercase().filter { c -> c in 'a'..'z' || c in '0'..'9' || c == '_' || c == '.' }; put(At.USERNAME, if (x.accounts.any { a -> a.username == user }) "That username is taken" else null) }, label = "Username", note = bad[At.USERNAME] ?: "Lowercase letters, numbers, periods and underscores", noteColor = if (At.USERNAME in bad) Danger else s.muted, bad = At.USERNAME in bad, plain = true, next = true, max = 32)
        Password(pass, { pass = it; if (At.PASSWORD in bad) put(At.PASSWORD, passwordProblem(it)) }, "Password", bad[At.PASSWORD] ?: "", "At least 8 characters", ::go)
        Problem(bad[At.OTHER] ?: "")
    }
}

@Composable
private fun ColumnScope.LogIn(known: String, finish: () -> Unit, back: () -> Unit, signUp: () -> Unit, forgot: (String) -> Unit) {
    val s = skin; val u = ui
    var email by rememberSaveable { mutableStateOf(known) }; var pass by remember { mutableStateOf("") }; var busy by remember { mutableStateOf(false) }
    val bad = remember { mutableStateMapOf<At, String>() }
    fun go() {
        if (busy) return
        bad.clear(); emailProblem(email)?.let { bad[At.EMAIL] = it }; if (pass.isEmpty()) bad[At.PASSWORD] = "Enter your password"
        if (bad.isNotEmpty()) return
        busy = true
        u.auth({ busy = false; bad[it.field] = it.message ?: "" }, finish) { logIn(email, pass) }
    }
    Form(if (s.flat) "Welcome back!" else "Log in", if (s.flat) "Your friends have been waiting." else "Use the email and password you signed up with.", back, "Log In", busy, ::go, { TextBtn("Need an account? Sign up", signUp) }) {
        Field(email, { email = it; bad.remove(At.EMAIL) }, label = "Email", hint = "you@example.com", note = bad[At.EMAIL] ?: "", noteColor = Danger, bad = At.EMAIL in bad, email = true, next = true, max = 254)
        Column { Password(pass, { pass = it; bad.remove(At.PASSWORD) }, "Password", bad[At.PASSWORD] ?: "", onDone = ::go); Box(Modifier.offset(x = (-18).dp)) { TextBtn("Forgot your password?") { forgot(email) } } }
        Problem(bad[At.OTHER] ?: "")
    }
}

/** There is no server that could send an email, so the phone's own screen lock proves it's you. */
@Composable
private fun ColumnScope.Reset(known: String, back: () -> Unit) {
    val u = ui; val x = snap; val context = LocalContext.current
    var email by rememberSaveable { mutableStateOf(known) }; var pass by remember { mutableStateOf("") }; var sure by remember { mutableStateOf(false) }; var busy by remember { mutableStateOf(false) }
    val bad = remember { mutableStateMapOf<At, String>() }
    val confirm = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { if (it.resultCode == Activity.RESULT_OK) sure = true else bad[At.OTHER] = "Your screen lock wasn't confirmed." }
    fun go() {
        if (busy) return
        bad.clear()
        if (!sure) {
            emailProblem(email)?.let { bad[At.EMAIL] = it; return }
            if (x.accounts.none { it.email == cleanEmail(email) }) { bad[At.EMAIL] = "No account on this phone uses that email"; return }
            @Suppress("DEPRECATION") val ask = (context.getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager).createConfirmDeviceCredentialIntent("Reset your Nook password", "Confirm it's you")
            if (ask == null) bad[At.OTHER] = "Set a screen lock in Android settings first. It's how Nook knows it's you." else confirm.launch(ask)
            return
        }
        passwordProblem(pass)?.let { bad[At.PASSWORD] = it; return }
        busy = true
        u.auth({ busy = false; bad[it.field] = it.message ?: "" }, { u.say("Password changed. Log in with the new one."); back() }) { resetPassword(email, pass) }
    }
    LaunchedEffect(email) { sure = false }
    Form("Reset your password", if (sure) "Pick a new one." else "Nook has no server, so it can't email you a link. Confirm your phone's screen lock instead.", back, if (sure) "Save new password" else "Confirm it's me", busy, ::go) {
        Field(email, { email = it; bad.remove(At.EMAIL) }, label = "Email", hint = "you@example.com", note = bad[At.EMAIL] ?: "", noteColor = Danger, bad = At.EMAIL in bad, email = true, max = 254)
        if (sure) Password(pass, { pass = it; bad.remove(At.PASSWORD) }, "New password", bad[At.PASSWORD] ?: "", "At least 8 characters", ::go)
        Problem(bad[At.OTHER] ?: "")
    }
}
