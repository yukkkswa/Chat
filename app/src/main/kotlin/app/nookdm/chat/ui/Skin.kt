package app.nookdm.chat.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.nookdm.chat.R

/** How a theme moves between the four main screens. */
enum class Nav { TABS, CHIPS, PILL, DRAWER, NONE, RAIL, LAMP }

/** One full app theme. The colors live here. The layouts branch on [id] in each screen. */
@Immutable
class Skin(
    val id: String, val name: String, val note: String, val nav: Nav,
    /** Flat themes line every message up on the left. The others use bubbles. */
    val flat: Boolean,
    val deep: Color, val card: Color, val chat: Color, val input: Color, val header: Color, val accent: Color, val onAccent: Color,
    val text: Color, val bright: Color, val muted: Color, val soft: Color, val line: Color, val hover: Color, val button: Color, val link: Color,
    val me: Color, val onMe: Color, val them: Color, val onThem: Color, val radius: Dp, val corner: Dp, val font: FontFamily, val send: ImageVector, val titleWeight: FontWeight,
)

private fun c(hex: Long) = Color(0xFF000000 or hex)

@OptIn(ExperimentalTextApi::class)
private fun variable(res: Int) = FontFamily(listOf(400, 500, 600, 700, 800, 900).map { Font(res, FontWeight(it), variationSettings = FontVariation.Settings(FontVariation.weight(it.coerceAtMost(800)))) })
private val Figtree = variable(R.font.figtree)
private val Inter = variable(R.font.inter)
private val Bricolage = variable(R.font.bricolage)
private val Lato = FontFamily(Font(R.font.lato, FontWeight.Normal), Font(R.font.lato_bold, FontWeight.Bold), Font(R.font.lato_black, FontWeight.Black))

object Skins {
    val discord = Skin("discord", "Discord", "Tabs, grouped messages, profile sheet", Nav.TABS, true, c(0x1E1F22), c(0x2B2D31), c(0x313338), c(0x383A40), c(0x1E1F22), c(0x5865F2), Color.White, c(0xDBDEE1), c(0xF2F3F5), c(0x949BA4), c(0xB5BAC1), c(0x3F4147), c(0x35373C), c(0x4E5058), c(0x00A8FC), c(0x5865F2), Color.White, c(0x2B2D31), c(0xDBDEE1), 16.dp, 16.dp, Figtree, Ic.send, FontWeight.ExtraBold)
    val whatsapp = Skin("whatsapp", "WhatsApp", "Green header, filter chips, tails, blue ticks", Nav.CHIPS, false, c(0x0B141A), c(0x1F2C34), c(0x0B141A), c(0x1F2C34), c(0x064E43), c(0x00A884), c(0x0B141A), c(0xE9EDEF), c(0xF3F6F7), c(0x8696A0), c(0xAEBAC1), c(0x2A373F), c(0x2A3942), c(0x37474F), c(0x53BDEB), c(0x005C4B), c(0xE9EDEF), c(0x202C33), c(0xE9EDEF), 10.dp, 12.dp, FontFamily.Default, Ic.send, FontWeight.Bold)
    val telegram = Skin("telegram", "Telegram", "Folder tabs and a floating pill bar", Nav.PILL, false, c(0x17212B), c(0x202B36), c(0x0E1621), c(0x17212B), c(0x17212B), c(0x5288C1), Color.White, c(0xF5F5F5), Color.White, c(0x7F91A4), c(0xA5B6C7), c(0x101921), c(0x202B36), c(0x33475A), c(0x6AB2F2), c(0x2B5278), Color.White, c(0x182533), c(0xF5F5F5), 15.dp, 14.dp, FontFamily.Default, Ic.sendPlane, FontWeight.Medium)
    val signal = Skin("signal", "Signal", "Side drawer, circle ticks, no clutter", Nav.DRAWER, false, c(0x1B1C1F), c(0x2A2B2F), c(0x1B1C1F), c(0x303136), c(0x1B1C1F), c(0x2C6BED), Color.White, c(0xE9E9EA), Color.White, c(0x96979C), c(0xB9BABD), c(0x38393E), c(0x303136), c(0x46474D), c(0x6191F3), c(0x2C6BED), Color.White, c(0x303136), c(0xE9E9EA), 18.dp, 18.dp, Inter, Ic.sendUp, FontWeight.SemiBold)
    val imessage = Skin("imessage", "iMessage", "Large title, no tab bar, contact card", Nav.NONE, false, c(0x000000), c(0x1C1C1E), c(0x000000), c(0x1C1C1E), c(0x161617), c(0x0A84FF), Color.White, Color.White, Color.White, c(0x98989F), c(0xAEAEB2), c(0x38383A), c(0x1C1C1E), c(0x3A3A3C), c(0x0A84FF), c(0x0A84FF), Color.White, c(0x262629), Color.White, 19.dp, 12.dp, Inter, Ic.sendUp, FontWeight.Bold)
    val slack = Skin("slack", "Slack", "Side rail, sections, square pictures, member pane", Nav.RAIL, true, c(0x1A1D21), c(0x222529), c(0x1A1D21), c(0x222529), c(0x3F0E40), c(0x1264A3), Color.White, c(0xD1D2D3), Color.White, c(0x9A9B9E), c(0xB9BABD), c(0x35373B), c(0x27242C), c(0x4A4C52), c(0x1D9BD1), c(0x1264A3), Color.White, c(0x222529), c(0xD1D2D3), 8.dp, 8.dp, Lato, Ic.send, FontWeight.Black)
    val lantern = Skin("lantern", "Lantern", "Our own. Chats glow, then cool as they age", Nav.LAMP, false, c(0x0F1A1C), c(0x18282B), c(0x0F1A1C), c(0x18282B), c(0x0F1A1C), c(0xC8691D), Color.White, c(0xE6DDCF), c(0xFFF3E2), c(0x8EA3A3), c(0xB9C6C2), c(0x27403F), c(0x1D3033), c(0x2F4A4D), c(0xFFB35C), c(0x25484C), c(0xFFF6EA), c(0x1B2F32), c(0xFBEEDD), 20.dp, 20.dp, Bricolage, Ic.flame, FontWeight.ExtraBold)
    val all = listOf(discord, whatsapp, telegram, signal, imessage, slack, lantern)
    fun of(id: String) = all.find { it.id == id } ?: discord
}

val Online = c(0x23A55A)
val Idle = c(0xF0B232)
val Dnd = c(0xF23F43)
val Offline = c(0x80848E)
val Danger = c(0xF23F43)
fun statusColor(s: String) = when (s) { "online" -> Online; "idle" -> Idle; "dnd" -> Dnd; else -> Offline }

val LocalSkin = compositionLocalOf { Skins.discord }
/** Off when the person turned effects off in the app. */
val LocalMotion = staticCompositionLocalOf { true }

val skin: Skin @Composable get() = LocalSkin.current

@Composable
fun NookTheme(skin: Skin, motion: Boolean = true, content: @Composable () -> Unit) {
    val colors = remember(skin) {
        darkColorScheme(
            primary = skin.accent, onPrimary = skin.onAccent, primaryContainer = skin.accent, onPrimaryContainer = skin.onAccent, secondary = skin.accent, onSecondary = skin.onAccent, secondaryContainer = skin.hover, onSecondaryContainer = skin.bright,
            background = skin.deep, onBackground = skin.text, surface = skin.deep, onSurface = skin.text, surfaceVariant = skin.card, onSurfaceVariant = skin.soft, surfaceContainer = skin.card, surfaceContainerLow = skin.card, surfaceContainerLowest = skin.deep, surfaceContainerHigh = skin.card, surfaceContainerHighest = skin.input,
            outline = skin.muted, outlineVariant = skin.line, error = Danger, onError = Color.White,
        )
    }
    val type = remember(skin) {
        val d = Typography()
        fun TextStyle.f() = copy(fontFamily = skin.font)
        Typography(d.displayLarge.f(), d.displayMedium.f(), d.displaySmall.f(), d.headlineLarge.f(), d.headlineMedium.f(), d.headlineSmall.f(), d.titleLarge.f(), d.titleMedium.f(), d.titleSmall.f(), d.bodyLarge.f().copy(fontSize = 16.sp, letterSpacing = 0.sp), d.bodyMedium.f().copy(letterSpacing = 0.sp), d.bodySmall.f().copy(letterSpacing = 0.sp), d.labelLarge.f(), d.labelMedium.f(), d.labelSmall.f())
    }
    MaterialTheme(colors, typography = type) { CompositionLocalProvider(LocalSkin provides skin, LocalMotion provides motion, content = content) }
}
