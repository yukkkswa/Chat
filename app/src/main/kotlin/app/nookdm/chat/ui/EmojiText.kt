package app.nookdm.chat.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import app.nookdm.chat.engine.Emoji
import coil3.compose.AsyncImage

/** One Twemoji picture. Falls back to the phone's own emoji when it can't load. */
@Composable
fun Twemoji(emoji: String, modifier: Modifier = Modifier, big: Boolean = false) {
    var failed by remember(emoji) { mutableStateOf(false) }
    Box(modifier, Alignment.Center) {
        if (failed) Text(emoji, fontSize = if (big) 34.sp else 16.sp, textAlign = TextAlign.Center, maxLines = 1, softWrap = false)
        else AsyncImage(Emoji.url(emoji, big), emoji, Modifier.fillMaxSize(), contentScale = ContentScale.Fit, onError = { failed = true })
    }
}

@Composable
fun Twemoji(emoji: String, size: Dp, big: Boolean = false) = Twemoji(emoji, Modifier.size(size), big)

/** Only for the app's own words. Friends can't hide a link behind other text. */
private val MASKED = Regex("\\[([^\\]\\n]+)]\\((https://[^\\s)]+)\\)")
private val MARK = Regex("(https?://[^\\s<>\"]+[^\\s<>\".,!?)'])|\\*\\*(.+?)\\*\\*|(?<![\\w*])\\*([^\\s*](?:[^*\\n]*[^\\s*])?)\\*(?![\\w*])|`([^`\\n]+)`|~~(.+?)~~")

/** Text with Twemoji in place of the phone's emoji. With [rich] on, links work and simple marks such as **bold** show. */
@Composable
fun EmojiText(
    text: String, modifier: Modifier = Modifier, color: Color = Color.Unspecified, fontSize: TextUnit = TextUnit.Unspecified, fontWeight: FontWeight? = null, maxLines: Int = Int.MAX_VALUE,
    textAlign: TextAlign? = null, lineHeight: TextUnit = TextUnit.Unspecified, style: TextStyle = LocalTextStyle.current, rich: Boolean = false, linkColor: Color = Color.Unspecified, /** Small and quiet, after the last word. */ tail: String = "", emojiSize: Float = 1.28f, masked: Boolean = false, onLayout: ((TextLayoutResult) -> Unit)? = null,
) {
    val hits = remember(text) { Emoji.find(text) }
    if (hits.isEmpty() && !rich && tail.isEmpty()) { Text(text, modifier, color, fontSize = fontSize, fontWeight = fontWeight, maxLines = maxLines, overflow = TextOverflow.Ellipsis, textAlign = textAlign, lineHeight = lineHeight, style = style, onTextLayout = onLayout ?: {}); return }
    val out = remember(text, rich, linkColor, tail, color) {
        fun AnnotatedString.Builder.plain(from: Int, to: Int) {
            var i = from
            for (h in hits) if (h.start >= from && h.end <= to) { append(text, i, h.start); appendInlineContent(h.text, h.text); i = h.end }
            append(text, i, to)
        }
        buildAnnotatedString {
            var i = 0
            if (rich) for (m in (if (masked) (MASKED.findAll(text) + MARK.findAll(text).filter { a -> MASKED.findAll(text).none { a.range.first in it.range } }).sortedBy { it.range.first } else MARK.findAll(text))) {
                plain(i, m.range.first)
                val g = m.groups
                when {
                    m.value.startsWith("[") -> withLink(LinkAnnotation.Url(m.groupValues[2], TextLinkStyles(SpanStyle(color = linkColor, fontWeight = FontWeight.SemiBold)))) { append(m.groupValues[1]) }
                    g[1] != null -> withLink(LinkAnnotation.Url(m.value, TextLinkStyles(SpanStyle(color = linkColor, textDecoration = TextDecoration.Underline)))) { append(m.value) }
                    g[2] != null -> withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { plain(g[2]!!.range.first, g[2]!!.range.last + 1) }
                    g[3] != null -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { plain(g[3]!!.range.first, g[3]!!.range.last + 1) }
                    g[4] != null -> withStyle(SpanStyle(background = Color.Black.copy(alpha = .28f), fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace, fontSize = .92.em)) { append(g[4]!!.value) }
                    else -> withStyle(SpanStyle(textDecoration = TextDecoration.LineThrough)) { plain(g[5]!!.range.first, g[5]!!.range.last + 1) }
                }
                i = m.range.last + 1
            }
            plain(i, text.length)
            if (tail.isNotEmpty()) withStyle(SpanStyle(fontSize = 10.5.sp, fontWeight = FontWeight.Normal, color = color.copy(alpha = .5f))) { append(tail) }
        }
    }
    val inline = remember(hits, emojiSize) { hits.map { it.text }.distinct().associateWith { e -> InlineTextContent(Placeholder(emojiSize.em, emojiSize.em, PlaceholderVerticalAlign.TextCenter)) { Twemoji(e, Modifier.fillMaxSize()) } } }
    Text(out, modifier, color, fontSize = fontSize, fontWeight = fontWeight, maxLines = maxLines, overflow = TextOverflow.Ellipsis, inlineContent = inline, textAlign = textAlign, lineHeight = lineHeight, style = style, onTextLayout = onLayout ?: {})
}
