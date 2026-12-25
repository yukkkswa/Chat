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

/** How a theme moves between the main screens: Discord's side rail, Signal's bottom bar, or Telegram's floating glass. */
enum class Nav { RAIL, BAR, GLASS }

/** One full app theme. The colors live here. The layouts branch on [id] in each screen. */
@Immutable
class Skin(
    val id: String, val name: String, val note: String, val nav: Nav,
    /** Flat themes line every message up on the left. The others use bubbles. */
    val flat: Boolean,
    /** Surfaces from back to front: the page, a card on it, and a sheet over both. */
    val deep: Color, val card: Color, val sheet: Color, val chat: Color, val input: Color, val header: Color, val accent: Color, val onAccent: Color,
    val text: Color, val bright: Color, val muted: Color, val soft: Color, val line: Color, val hover: Color, val button: Color, val link: Color,
    val me: Color, val onMe: Color, val them: Color, val onThem: Color, val radius: Dp, val corner: Dp, val font: FontFamily, val send: ImageVector, val titleWeight: FontWeight, val badge: Color, val onBadge: Color,
)

private fun c(hex: Long) = Color(0xFF000000 or hex)

@OptIn(ExperimentalTextApi::class)
private fun variable(res: Int) = FontFamily(listOf(400, 500, 600, 700, 800, 900).map { Font(res, FontWeight(it), variationSettings = FontVariation.Settings(FontVariation.weight(it.coerceAtMost(800)))) })
private val Figtree = variable(R.font.figtree)

val Online = c(0x23A55A)
val Idle = c(0xF0B232)
val Dnd = c(0xF23F43)
val Offline = c(0x80848E)
val Danger = c(0xF23F43)

object Skins {
    val discord = Skin("discord", "Discord", "Side rail, grouped messages, profile sheet", Nav.RAIL, flat = true,
        deep = c(0x0A0A0C), card = c(0x151517), sheet = c(0x1C1D21), chat = c(0x000000), input = c(0x19191B), header = c(0x000000), accent = c(0x5865F2), onAccent = Color.White,
        text = c(0xDFE0E4), bright = c(0xF2F3F5), muted = c(0x85868E), soft = c(0xB4B5BC), line = c(0x232327), hover = c(0x242426), button = c(0x2A2A2F), link = c(0x5CA8F0),
        me = c(0x5865F2), onMe = Color.White, them = c(0x19191B), onThem = c(0xDFE0E4), radius = 14.dp, corner = 14.dp, font = Figtree, send = Ic.send, titleWeight = FontWeight.SemiBold, badge = Danger, onBadge = Color.White)
    val signal = Skin("signal", "Signal", "Flat and quiet, circle ticks, bottom bar", Nav.BAR, flat = false,
        deep = c(0x1B1C20), card = c(0x272A31), sheet = c(0x272A31), chat = c(0x1B1C20), input = c(0x303239), header = c(0x1B1C20), accent = c(0x2C6BED), onAccent = Color.White,
        text = c(0xE2E2E9), bright = c(0xEDEDF4), muted = c(0x9A9CA5), soft = c(0xC4C6D0), line = c(0x303133), hover = c(0x33363F), button = c(0x414659), link = c(0xB6C4FF),
        me = c(0x315FF4), onMe = Color.White, them = c(0x303239), onThem = c(0xE2E2E9), radius = 18.dp, corner = 18.dp, font = FontFamily.Default, send = Ic.sendUp, titleWeight = FontWeight.Normal, badge = c(0xB6C6FA), onBadge = c(0x1D2C55))
    val telegram = Skin("telegram", "Telegram", "Floating glass bars, tails, patterned chats", Nav.GLASS, flat = false,
        deep = c(0x131B23), card = c(0x1D2733), sheet = c(0x151E27), chat = c(0x0E1621), input = c(0x1D2733), header = c(0x1A2430), accent = c(0x4A9BE8), onAccent = Color.White,
        text = c(0xF1F4F7), bright = Color.White, muted = c(0x7C8E9F), soft = c(0xA8B8C7), line = c(0x0C1218), hover = c(0x26323F), button = c(0x2C3B4A), link = c(0x6AB7F5),
        me = c(0x2B5F8E), onMe = Color.White, them = c(0x1B2836), onThem = c(0xF1F4F7), radius = 17.dp, corner = 20.dp, font = FontFamily.Default, send = Ic.sendPlane, titleWeight = FontWeight.Medium, badge = c(0x4A9BE8), onBadge = Color.White)
    val all = listOf(discord, signal, telegram)
    fun of(id: String) = all.find { it.id == id } ?: discord
}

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
            background = skin.deep, onBackground = skin.text, surface = skin.deep, onSurface = skin.text, surfaceVariant = skin.card, onSurfaceVariant = skin.soft, surfaceContainer = skin.card, surfaceContainerLow = skin.card, surfaceContainerLowest = skin.deep, surfaceContainerHigh = skin.sheet, surfaceContainerHighest = skin.input,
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
