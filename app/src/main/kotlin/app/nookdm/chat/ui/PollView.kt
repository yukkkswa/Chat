package app.nookdm.chat.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.nookdm.chat.data.Choice
import app.nookdm.chat.data.ME
import app.nookdm.chat.data.Media
import app.nookdm.chat.data.Message
import app.nookdm.chat.data.Poll

/** The mark in front of an answer: a circle for one pick, a rounded square when there can be more. */
@Composable
private fun Pick(on: Boolean, many: Boolean, size: Dp, line: Color, fill: Color, tick: Color, modifier: Modifier = Modifier) {
    val shape = if (many && skin.id != "signal") RoundedCornerShape(size / 4) else CircleShape
    Box(modifier.size(size).clip(shape).background(if (on) fill else Color.Transparent).border(1.8.dp, if (on) fill else line, shape), Alignment.Center) { if (on) Icon(Ic.check, null, Modifier.size(size * .72f), tick) }
}

@Composable
private fun Fill(share: Float, color: Color, track: Color, height: Dp, modifier: Modifier = Modifier) {
    val w by animateFloatAsState(share, label = "votes")
    Box(modifier.fillMaxWidth().height(height).clip(CircleShape).background(track)) { Box(Modifier.fillMaxHeight().fillMaxWidth(w).background(color, CircleShape)) }
}

private fun votes(n: Int) = if (n == 0) "No votes" else if (n == 1) "1 vote" else "$n votes"

/** A poll, the way each app draws one. */
@Composable
fun PollCard(m: Message, med: Media, fg: Color) {
    val s = skin; val u = ui; val poll = med.poll ?: return
    val all = poll.voters.size; val voted = ME in poll.voters
    fun share(o: Choice) = if (all == 0) 0f else o.by.size / all.toFloat()
    fun vote(i: Int) { u.graph.engine.vote(m.id, i); u.tick() }
    fun part(o: Choice) = "${Math.round(share(o) * 100)}%"
    // Where several answers are allowed, Discord and Telegram collect them first and send them with a button.
    var marked by remember(m.id) { mutableStateOf(emptySet<Int>()) }
    var peek by remember(m.id) { mutableStateOf(false) }
    fun mark(i: Int) { marked = if (i in marked) marked - i else if (poll.many) marked + i else setOf(i) }
    fun send() { for (i in marked) vote(i); marked = emptySet() }
    fun undo() { for ((i, o) in poll.options.withIndex()) if (ME in o.by) vote(i) }
    val who = { u.show(Sheet.Votes(m.id)) }

    when (s.id) {
        "discord" -> Column(Modifier.widthIn(max = 330.dp).fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(s.card).border(1.dp, s.line, RoundedCornerShape(10.dp)).padding(14.dp), Arrangement.spacedBy(8.dp)) {
            val open = voted || peek
            Txt(med.title, size = 16f, color = s.bright, weight = FontWeight.SemiBold)
            Txt(if (poll.many) "Select one or more answers" else "Select one answer", size = 12.5f, color = s.soft)
            for ((i, o) in poll.options.withIndex()) {
                val mine = ME in o.by; val on = i in marked; val shape = RoundedCornerShape(8.dp)
                val w by animateFloatAsState(if (open) share(o) else 0f, label = "votes")
                Box(Modifier.fillMaxWidth().clip(shape).background(s.hover).border(1.dp, if (mine || on) s.accent else Color.Transparent, shape).clickable(enabled = !open, role = if (poll.many) Role.Checkbox else Role.RadioButton) { mark(i) }.semantics { selected = mine || on }) {
                    Box(Modifier.matchParentSize()) { Box(Modifier.fillMaxHeight().fillMaxWidth(w).background(if (mine) s.accent.copy(alpha = .42f) else s.button)) }
                    Row(Modifier.heightIn(min = 46.dp).padding(horizontal = 13.dp, vertical = 9.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                        Txt(o.text, Modifier.weight(1f), 14.5f, s.bright, FontWeight.SemiBold)
                        if (open) { Txt(votes(o.by.size), size = 12f, color = s.soft); Txt(part(o), size = 13f, color = s.bright, weight = FontWeight.Bold) }
                        if (!open || mine) Pick(mine || on, poll.many, 21.dp, s.muted, s.accent, Color.White)
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 3.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
                Txt(votes(all), Modifier.clickable(enabled = all > 0, onClick = who).padding(vertical = 8.dp), 13f, s.soft); Spacer(Modifier.weight(1f))
                if (voted) Link("Remove vote", s.link) { undo() } else { Link(if (peek) "Go back to vote" else "Show results", s.link) { peek = !peek }; if (!peek) Btn("Vote", small = true, enabled = marked.isNotEmpty()) { send() } }
            }
        }
        "telegram" -> Column(Modifier.width(264.dp), Arrangement.spacedBy(3.dp)) {
            val tint = if (m.mine) Color.White else s.link
            Txt(med.title, size = 16f, color = fg, weight = FontWeight.SemiBold)
            Txt("Public Poll", Modifier.padding(bottom = 3.dp), 13f, fg.copy(alpha = .62f))
            for ((i, o) in poll.options.withIndex()) {
                val mine = ME in o.by
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable(enabled = !voted, role = if (poll.many) Role.Checkbox else Role.RadioButton) { if (poll.many) mark(i) else vote(i) }.semantics { selected = mine || i in marked }.heightIn(min = 42.dp).padding(vertical = 5.dp), Arrangement.spacedBy(9.dp), Alignment.CenterVertically) {
                    Box(Modifier.width(36.dp), Alignment.Center) { if (voted) Txt(part(o), size = 13.5f, color = fg, weight = FontWeight.SemiBold, lines = 1) else Pick(i in marked, poll.many, 20.dp, fg.copy(alpha = .5f), tint, s.them) }
                    Column(Modifier.weight(1f), Arrangement.spacedBy(5.dp)) {
                        Txt(o.text, size = 15.5f, color = fg)
                        if (voted) Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) { Fill(share(o), tint, Color.Transparent, 4.dp, Modifier.weight(1f)); if (mine) Pick(true, false, 13.dp, tint, tint, if (m.mine) s.me else s.them) }
                    }
                }
            }
            val (label, go) = if (voted) "View Results" to who else if (poll.many && marked.isNotEmpty()) "Vote" to ::send else votes(all) to null
            Txt(label, Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable(enabled = go != null) { go?.invoke() }.padding(vertical = 8.dp), 14.5f, if (go == null) fg.copy(alpha = .62f) else tint, if (go == null) null else FontWeight.Medium, 1, TextAlign.Center)
            if (voted) Txt("Retract Vote", Modifier.fillMaxWidth().clickable { undo() }.padding(bottom = 6.dp), 13f, fg.copy(alpha = .62f), align = TextAlign.Center)
        }
        else -> Column(Modifier.width(252.dp).padding(top = 2.dp), Arrangement.spacedBy(4.dp)) {
            Txt(med.title, size = 16.5f, color = fg, weight = FontWeight.SemiBold)
            Txt(if (poll.many) "Poll • Select one or more" else "Poll • Select one", Modifier.padding(bottom = 4.dp), 13f, fg.copy(alpha = .72f))
            for ((i, o) in poll.options.withIndex()) {
                val mine = ME in o.by
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable(role = if (poll.many) Role.Checkbox else Role.RadioButton) { vote(i) }.semantics { selected = mine }.padding(vertical = 7.dp), Arrangement.spacedBy(11.dp)) {
                    Pick(mine, poll.many, 23.dp, fg.copy(alpha = .6f), fg, if (m.mine) s.me else s.them)
                    Column(Modifier.weight(1f), Arrangement.spacedBy(7.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Txt(o.text, Modifier.weight(1f), 15.5f, fg); Txt("${o.by.size}", size = 15.5f, color = fg) }
                        Fill(share(o), fg, fg.copy(alpha = .2f), 7.dp)
                    }
                }
            }
            Box(Modifier.padding(top = 7.dp).fillMaxWidth().clip(CircleShape).background(fg.copy(alpha = .14f)).clickable(enabled = all > 0, onClick = who).padding(vertical = 10.dp), Alignment.Center) { Txt(if (all > 0) "View votes" else "No votes", size = 14.5f, color = fg, weight = FontWeight.Medium) }
        }
    }
}

@Composable private fun Link(text: String, color: Color, go: () -> Unit) = Txt(text, Modifier.clip(RoundedCornerShape(6.dp)).clickable(onClick = go).padding(horizontal = 8.dp, vertical = 8.dp), 13.5f, color, FontWeight.SemiBold)

/** Who picked what. */
@Composable
fun VotesSheet(id: String, close: () -> Unit) {
    val u = ui; val x = snap
    val m by remember(id) { u.graph.repo.db.messages().watch(id) }.collectAsState(null)
    val med = m?.media ?: return
    Title(med.title)
    for (o in med.poll?.options.orEmpty()) {
        Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, top = 12.dp, bottom = 5.dp)) { Txt(o.text, Modifier.weight(1f), 14.5f, skin.soft, FontWeight.SemiBold); Txt(votes(o.by.size), size = 13.5f, color = skin.muted) }
        for (w in o.by) Row(Modifier.fillMaxWidth().clickable { close(); u.profile(w) }.padding(horizontal = 18.dp, vertical = 7.dp), Arrangement.spacedBy(13.dp), Alignment.CenterVertically) { Avatar(x.wearer(w), 36.dp, deco = false, ring = skin.sheet); Txt(if (w == ME) "You" else x.name(w), size = 16f, color = skin.bright) }
    }
}

/** Making one. */
@Composable
fun NewPoll(sheet: Sheet.NewPoll, close: () -> Unit) {
    val s = skin; val most = if (s.id == "telegram") 12 else 10
    var question by remember { mutableStateOf("") }; val answers = remember { mutableStateListOf("", "") }; var many by remember { mutableStateOf(false) }
    val real = answers.map { it.trim() }.filter { it.isNotEmpty() }.distinctBy { it.lowercase() }
    Title(when (s.id) { "discord" -> "Create a Poll"; "telegram" -> "New Poll"; else -> "New poll" })
    Column(Modifier.padding(horizontal = 18.dp, vertical = 4.dp), Arrangement.spacedBy(12.dp)) {
        Field(question, { question = it }, label = "Question", hint = if (s.id == "discord") "What question do you want to ask?" else "Ask a question", max = 300, lines = 3)
        for (i in answers.indices) Row(verticalAlignment = Alignment.Bottom) {
            Field(answers[i], { answers[i] = it; if (i == answers.lastIndex && it.isNotBlank() && answers.size < most) answers += "" }, Modifier.weight(1f), if (i == 0) (if (s.id == "discord") "Answers" else "Options") else "", if (s.id == "discord") "Type your answer" else "Option ${i + 1}", max = if (s.id == "discord") 55 else 100)
            if (answers.size > 2) IconBtn(Ic.x, "Remove option ${i + 1}", size = 18.dp, tint = s.muted, box = 44.dp) { answers.removeAt(i) }
        }
    }
    SwitchItem(Ic.check, if (s.id == "discord") "Allow multiple answers" else "Multiple votes", on = many) { many = it }
    Btn(if (s.id == "discord") "Post" else "Send", Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 8.dp), enabled = question.isNotBlank() && real.size > 1) { close(); sheet.onDone(Media(Media.POLL, title = question.trim(), poll = Poll(real.map { Choice(it) }, many))) }
}
