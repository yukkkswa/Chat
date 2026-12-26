package app.nookdm.chat.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

private fun icon(name: String, vararg paths: Pair<String, Float>): ImageVector = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
    for ((d, w) in paths) addPath(PathParser().parsePathString(d).toNodes(), stroke = SolidColor(Color.White), strokeLineWidth = w, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
}.build()

private fun solid(name: String, d: String): ImageVector = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply { addPath(PathParser().parsePathString(d).toNodes(), pathFillType = PathFillType.EvenOdd, fill = SolidColor(Color.White)) }.build()

/** Line icons drawn for Nook. */
object Ic {
    val back = icon("back", "M15 5l-7 7 7 7" to 1.9f)
    val x = icon("x", "M6 6l12 12M18 6L6 18" to 1.9f)
    val reply = icon("reply", "M10 7L4 12.5 10 18M4.5 12.5H13c4 0 7 2 7 6" to 1.9f)
    val copy = icon("copy", "M11 8h6a3 3 0 0 1 3 3v6a3 3 0 0 1 -3 3h-6a3 3 0 0 1 -3 -3v-6a3 3 0 0 1 3 -3z" to 1.9f, "M16 5.5A2.5 2.5 0 0 0 13.5 4h-7A2.5 2.5 0 0 0 4 6.5v7A2.5 2.5 0 0 0 5.5 16" to 1.9f)
    val trash = icon("trash", "M4 7h16M9 7V4.5h6V7M6.5 7l1 13h9l1-13M10 11v5M14 11v5" to 1.9f)
    val edit = icon("edit", "M4 20l1-4.5L16 4.5l3.5 3.5L8.5 19z" to 1.9f)
    val msg = icon("msg", "M12 4c5 0 8.5 3.2 8.5 7.5S17 19 12 19c-1 0-2-.1-2.9-.4L4.5 20.5l1.2-4C4.3 15.2 3.5 13.5 3.5 11.5 3.5 7.2 7 4 12 4z" to 1.9f)
    val smile = icon("smile", "M3 12a9 9 0 1 0 18 0a9 9 0 1 0 -18 0" to 1.9f, "M8.5 14.5c1 1.3 2.2 1.9 3.5 1.9s2.5-.6 3.5-1.9M9 9.5v.01M15 9.5v.01" to 1.9f)
    val img = icon("img", "M6.5 4.5h11a3 3 0 0 1 3 3v9a3 3 0 0 1 -3 3h-11a3 3 0 0 1 -3 -3v-9a3 3 0 0 1 3 -3z" to 1.9f, "M7.4 10a1.6 1.6 0 1 0 3.2 0a1.6 1.6 0 1 0 -3.2 0" to 1.9f, "M4 17l5-4 3.5 3 3-2.5 5 4" to 1.9f)
    val link = icon("link", "M10 14a4 4 0 0 0 6 .4l2.7-2.7a4 4 0 0 0-5.7-5.7L11.7 7.3M14 10a4 4 0 0 0-6-.4l-2.7 2.7A4 4 0 0 0 11 18l1.3-1.3" to 1.9f)
    val dice = icon("dice", "M8 4h8a4 4 0 0 1 4 4v8a4 4 0 0 1 -4 4h-8a4 4 0 0 1 -4 -4v-8a4 4 0 0 1 4 -4z" to 1.9f, "M8.5 8.5v.01M15.5 15.5v.01M12 12v.01M15.5 8.5v.01M8.5 15.5v.01" to 2.8f)
    val gear = icon("gear", "M8.8 12a3.2 3.2 0 1 0 6.4 0a3.2 3.2 0 1 0 -6.4 0" to 1.9f, "M12 3.5v2.3M12 18.2v2.3M3.5 12h2.3M18.2 12h2.3M6 6l1.6 1.6M16.4 16.4L18 18M18 6l-1.6 1.6M7.6 16.4L6 18" to 1.9f)
    val shop = icon("shop", "M4.5 10V19a1.5 1.5 0 0 0 1.5 1.5h12a1.5 1.5 0 0 0 1.5-1.5v-9M3.5 9l1.7-5h13.6l1.7 5a2.8 2.8 0 0 1-5.6.2 2.9 2.9 0 0 1-5.8 0A2.8 2.8 0 0 1 3.5 9zM10 20v-5h4v5" to 1.9f)
    val bell = icon("bell", "M6 16.5V11a6 6 0 0 1 12 0v5.5l1.5 1.5h-15zM10 20.5h4" to 1.9f)
    val sound = icon("sound", "M4 9.5v5h3.5L12 18.5v-13L7.5 9.5zM15.5 9a4 4 0 0 1 0 6M18 6.5a8 8 0 0 1 0 11" to 1.9f)
    val key = icon("key", "M4 15a4 4 0 1 0 8 0a4 4 0 1 0 -8 0" to 1.9f, "M11 12l8.5-8.5M16 7l3 3" to 1.9f)
    val down = icon("down", "M12 4v11M7 11l5 5 5-5M4.5 20h15" to 1.9f)
    val up = icon("up", "M12 16V5M7 9l5-5 5 5M4.5 20h15" to 1.9f)
    val search = icon("search", "M4 11a7 7 0 1 0 14 0a7 7 0 1 0 -14 0" to 1.9f, "M20 20l-4-4" to 1.9f)
    val pin = icon("pin", "M9 4h6l-.8 6 3.3 3.5H6.5L9.8 10zM12 13.5V20" to 1.9f)
    val user = icon("user", "M8 8a4 4 0 1 0 8 0a4 4 0 1 0 -8 0" to 1.9f, "M4.5 20c.8-4 3.8-6 7.5-6s6.7 2 7.5 6" to 1.9f)
    val users = icon("users", "M5.5 8.5a3.5 3.5 0 1 0 7 0a3.5 3.5 0 1 0 -7 0" to 1.9f, "M2.5 19.5c.6-3.5 3.2-5.2 6.5-5.2s5.9 1.7 6.5 5.2M15.5 5.3a3.5 3.5 0 0 1 0 6.4M18 14.8c2 .7 3.2 2.3 3.6 4.7" to 1.9f)
    val check = icon("check", "M5 12.5l4.5 4.5L19 7.5" to 1.9f)
    val paint = icon("paint", "M12 3.5a8.5 8.5 0 1 0 0 17c1.5 0 2-1 1.5-2.2-.6-1.6.3-2.8 2-2.8h2A3.3 3.3 0 0 0 20.5 12c0-4.7-3.8-8.5-8.5-8.5z" to 1.9f, "M8 11v.01M11 7.5v.01M15.5 9v.01" to 3f)
    val play = icon("play", "M8 5.5v13l10.5-6.5z" to 1.9f)
    val pause = icon("pause", "M8.5 5.5v13M15.5 5.5v13" to 3.5f)
    val lock = icon("lock", "M7.5 10.5h9a2.5 2.5 0 0 1 2.5 2.5v4.5a2.5 2.5 0 0 1 -2.5 2.5h-9a2.5 2.5 0 0 1 -2.5 -2.5v-4.5a2.5 2.5 0 0 1 2.5 -2.5z" to 1.9f, "M8 10.5V8a4 4 0 0 1 8 0v2.5" to 1.9f)
    val gift = icon("gift", "M4.5 11h15v9h-15zM3.5 7.5h17V11h-17zM12 7.5V20M12 7.5C9 7.5 7 6.5 7 5s3.5-2 5 2.5C13.5 3 17 3.5 17 5s-2 2.5-5 2.5z" to 1.9f)
    val eye = icon("eye", "M2.5 12S6 5.5 12 5.5 21.5 12 21.5 12 18 18.5 12 18.5 2.5 12 2.5 12z" to 1.9f, "M9 12a3 3 0 1 0 6 0a3 3 0 1 0 -6 0" to 1.9f)
    val box = icon("box", "M4 8l8-4 8 4v8.5l-8 4-8-4zM4 8l8 4 8-4M12 12v8.5" to 1.9f)
    val spark = icon("spark", "M12 3.5l1.8 6.7 6.7 1.8-6.7 1.8L12 20.5l-1.8-6.7L3.5 12l6.7-1.8z" to 1.9f)
    val text = icon("text", "M4.5 18L9.5 6l5 12M6.2 14h6.6M16 18l2.2-6 2.3 6" to 1.9f)
    val up2 = icon("up2", "M6 15l6-6 6 6" to 1.9f)
    val down2 = icon("down2", "M6 9l6 6 6-6" to 1.9f)
    val ban = icon("ban", "M3.5 12a8.5 8.5 0 1 0 17 0a8.5 8.5 0 1 0 -17 0" to 1.9f, "M6 6l12 12" to 1.9f)
    val mute = icon("mute", "M4 9.5v5h3.5L12 18.5v-13L7.5 9.5zM16 9.5l5 5M21 9.5l-5 5" to 1.9f)
    val menu = icon("menu", "M4 7h16M4 12h16M4 17h16" to 1.9f)
    val plus = icon("plus", "M12 5v14M5 12h14" to 1.9f)
    val useradd = icon("useradd", "M6.2 8a3.8 3.8 0 1 0 7.6 0a3.8 3.8 0 1 0 -7.6 0" to 1.9f, "M3 20c.7-3.8 3.5-5.7 7-5.7s6.3 1.9 7 5.7M19 7v6M16 10h6" to 1.9f)
    val clock = icon("clock", "M3.5 12a8.5 8.5 0 1 0 17 0a8.5 8.5 0 1 0 -17 0" to 1.9f, "M12 7v5l3.5 2" to 1.9f)
    val heart = icon("heart", "M12 20S3.8 15.2 3.8 9.3A4.5 4.5 0 0 1 12 6.8 4.5 4.5 0 0 1 20.2 9.3C20.2 15.2 12 20 12 20z" to 1.9f)
    val poll = icon("poll", "M5 6h14M5 12h9M5 18h6" to 3.4f)
    val story = icon("story", "M12 3.5a8.5 8.5 0 0 1 7.8 5.1M20.4 13a8.5 8.5 0 0 1 -6.2 7.2M9.8 20.2A8.5 8.5 0 0 1 9 4" to 1.9f, "M8.6 12a3.4 3.4 0 1 0 6.8 0a3.4 3.4 0 1 0 -6.8 0" to 1.9f)
    val note = icon("note", "M9 18V6l10-2v12" to 1.9f, "M4 18a2.5 2.5 0 1 0 5 0a2.5 2.5 0 1 0 -5 0" to 1.9f, "M14 16a2.5 2.5 0 1 0 5 0a2.5 2.5 0 1 0 -5 0" to 1.9f)
    val compose = icon("compose", "M20 12v6a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2V6a2 2 0 0 1 2-2h6M10 14l1-3.5L18.5 3 21 5.5 13.5 13z" to 1.9f)
    val info = icon("info", "M3 12a9 9 0 1 0 18 0a9 9 0 1 0 -18 0" to 1.9f, "M12 11v5.5M12 7.5v.01" to 1.9f)
    val dots = icon("dots", "M5 12v.01M12 12v.01M19 12v.01" to 3.4f)
    val next = icon("next", "M9 5l7 7-7 7" to 1.9f)

    val send = solid("send", "M3.4 20.4l17.9-7.7a.8.8 0 0 0 0-1.4L3.4 3.6a.7.7 0 0 0-1 .8l1.9 6.1 9.2 1.5-9.2 1.5-1.9 6.1a.7.7 0 0 0 1 .8z")
    val sendUp = icon("sendUp", "M12 19V5.5M6 11l6-6 6 6" to 2.7f)
    val sendPlane = solid("sendPlane", "M3 11.2L20.5 4.3c.8-.3 1.5.2 1.2 1.4l-3 13.6c-.2 1-.8 1.2-1.6.8l-4.4-3.3-2.2 2.1c-.6.6-1 .5-1.1-.3l-.9-5.1 8.4-7.3-10.2 6.4-3.7-1.2c-.9-.3-.9-.9 0-1.2z")
    val clip = icon("clip", "M19.5 11.5l-7.6 7.6a4.8 4.8 0 0 1-6.8-6.8l8-8a3.200 3.2 0 0 1 4.600 4.600l-7.900 7.900a1.600 1.600 0 0 1-2.300-2.300l7.200-7.200" to 1.8f)
    val logout = icon("logout", "M10 4H6.500A2.500 2.500 0 0 0 4 6.500v11A2.500 2.500 0 0 0 6.500 20H10M15.500 7.500L20 12l-4.500 4.500M20 12H9.500" to 1.9f)
    val code = icon("code", "M8.500 7L3.500 12l5 5M15.500 7l5 5-5 5M13.500 5l-3 14" to 1.9f)
    val swap = icon("swap", "M4 9h14M14.500 5l4 4-4 4M20 15.500H6M9.500 11.500l-4 4 4 4" to 1.9f)
    val mail = icon("mail", "M6 5h12a2.500 2.500 0 0 1 2.500 2.500v9a2.500 2.500 0 0 1 -2.500 2.500H6a2.500 2.500 0 0 1 -2.500 -2.500v-9A2.500 2.500 0 0 1 6 5zM4 7.500l8 5.500 8-5.500" to 1.9f)
    val eyeOff = icon("eyeOff", "M5 5l14 14M9.500 6a9.500 9.500 0 0 1 2.500-.4c6 0 9.500 6.400 9.500 6.400a17 17 0 0 1-2.700 3.300M6.600 7.700A16.500 16.500 0 0 0 2.500 12S6 18.400 12 18.400c1.500 0 2.800-.4 4-1M10 10.200a3 3 0 0 0 4 4" to 1.9f)
    val face = icon("face", "M3 12a9 9 0 1 0 18 0a9 9 0 1 0 -18 0" to 1.9f, "M8.900 10a3.100 3.100 0 1 0 6.200 0a3.100 3.100 0 1 0 -6.200 0M6 18.500c1-2.600 3.200-3.900 6-3.900s5 1.300 6 3.900" to 1.9f)
    val filter = icon("filter", "M4 7.500h16M7 12h10M10 16.500h4" to 1.9f)
    val eyeRead = icon("eyeRead", "M12 3.500a8.500 8.500 0 1 0 8.500 8.500M8.500 11.500l3.200 3.200L20.500 5" to 1.9f)
    val phone = icon("phone", "M6.5 4h3l1.5 4-2 1.500a11 11 0 0 0 5.500 5.500l1.500-2 4 1.500v3A2 2 0 0 1 18 19.500 14 14 0 0 1 4.500 6 2 2 0 0 1 6.500 4z" to 1.9f)
    val phoneAdd = icon("phoneAdd", "M6.5 4h3l1.5 4-2 1.500a11 11 0 0 0 5.500 5.500l1.500-2 4 1.500v3A2 2 0 0 1 18 19.500 14 14 0 0 1 4.500 6 2 2 0 0 1 6.500 4zM17.500 3.500v6M14.500 6.500h6" to 1.9f)
    val phoneDown = solid("phoneDown", "M12 8.500c4.200 0 7.800 1.500 9.600 4 .5.700.5 1.500.2 2.300l-.7 1.700c-.3.700-1 1-1.700.800l-3-.900c-.600-.200-1-.700-1-1.300v-2.100a11.500 11.500 0 0 0-6.800 0v2.100c0 .600-.400 1.100-1 1.300l-3 .900c-.700.200-1.400-.100-1.700-.800l-.700-1.700c-.300-.800-.300-1.600.200-2.300 1.800-2.500 5.400-4 9.600-4z")
    val mic = icon("mic", "M12 3.500a3 3 0 0 1 3 3v5a3 3 0 0 1-6 0v-5a3 3 0 0 1 3-3zM5.500 11.500a6.500 6.500 0 0 0 13 0M12 18v3" to 1.9f)
    val micOff = icon("micOff", "M15 9.500v-3a3 3 0 0 0-5.700-1.300M9 9v2.500a3 3 0 0 0 4.600 2.500M5.500 11.500a6.500 6.500 0 0 0 10.300 5.300M18.500 11.500a6.500 6.500 0 0 1-.6 2.700M12 18v3M4 4l16 16" to 1.9f)
    val watch = icon("watch", "M6 5h12a2.500 2.500 0 0 1 2.500 2.500v7A2.500 2.500 0 0 1 18 17H6a2.500 2.500 0 0 1-2.500-2.500v-7A2.500 2.500 0 0 1 6 5zM8.500 20.500h7M10.300 8.500l4 2.500-4 2.500z" to 1.9f)
    val callOut = icon("callOut", "M6.500 17.500L17.500 6.500M9 6.500h8.500V15" to 2.1f)
    val callIn = icon("callIn", "M17.500 6.500L6.500 17.500M6.500 9v8.500H15" to 2.1f)
    val callMissed = icon("callMissed", "M4 7.500l8 8 8-8M4 13V7.500h5.500" to 2.1f)
    // Filled, for the cards and bars that use solid shapes.
    val msgFill = solid("msgFill", "M12 3.500c5.300 0 9 3.400 9 8s-3.700 8-9 8c-1 0-2-.1-2.900-.4L4.600 21c-.6.200-1.100-.3-.9-.9l1-3.500C3.600 15.200 3 13.500 3 11.500c0-4.600 3.700-8 9-8z")
    val usersFill = solid("usersFill", "M9 12.200a3.900 3.900 0 1 0 0-7.800 3.900 3.900 0 0 0 0 7.800zM1.800 19.200c.5-3.700 3.300-5.600 7.200-5.600s6.700 1.900 7.200 5.600c.1.700-.4 1.200-1.100 1.200H2.900c-.7 0-1.200-.5-1.100-1.200zM16 12.200a3.900 3.900 0 0 0 1-7.500c-.6-.2-1.100-.2-1.600-.1a5.800 5.800 0 0 1 .1 7.500zM18 20.400h3.200c.7 0 1.200-.5 1.100-1.200-.4-2.900-2.200-4.700-4.900-5.300 1.200 1.500 1.700 3.500 1.600 5.200 0 .5-.4 1-1 1.300z")
    val shopFill = solid("shopFill", "M5.600 3.500h12.800c.6 0 1.100.4 1.300 1l1.700 4.700c.1.300.1.600 0 .8a3 3 0 0 1-5.300 1 3.100 3.100 0 0 1-4.100.9 3.100 3.100 0 0 1-4.100-.9 3 3 0 0 1-5.300-1c-.1-.2-.1-.5 0-.8l1.700-4.700c.2-.6.700-1 1.300-1zM4.500 13.600V19c0 .8.700 1.500 1.500 1.500h3.500V16h5v4.500H18c.8 0 1.500-.7 1.500-1.500v-5.400a4.600 4.600 0 0 1-3.500-.9 4.700 4.700 0 0 1-4 .9 4.700 4.700 0 0 1-4-.9 4.600 4.600 0 0 1-3.500.9z")
    val gearFill = solid("gearFill", "M10.300 2.700h3.400l.5 2.500c.6.200 1.200.5 1.700.9l2.400-.9 1.700 3-1.900 1.700a7 7 0 0 1 0 2.200l1.900 1.700-1.700 3-2.400-.9c-.5.400-1.100.7-1.700.9l-.5 2.500h-3.400l-.5-2.500c-.6-.2-1.200-.5-1.700-.9l-2.400.9-1.700-3 1.900-1.700a7 7 0 0 1 0-2.200L4 8.200l1.700-3 2.400.9c.5-.4 1.100-.7 1.700-.9zM12 8a3 3 0 1 0 0 6 3 3 0 0 0 0-6z")
    val smileFill = solid("smileFill", "M12 2.500a9.500 9.500 0 1 0 0 19 9.500 9.500 0 0 0 0-19zM8.500 8.200a1.400 1.400 0 1 1 0 2.800 1.400 1.400 0 0 1 0-2.800zM15.500 8.200a1.400 1.400 0 1 1 0 2.800 1.400 1.400 0 0 1 0-2.800zM7 13.300h10c.3 0 .6.300.5.700-.6 2.700-2.700 4.500-5.500 4.500S7.100 16.700 6.500 14c-.1-.4.200-.7.5-.7z")
    val giftFill = solid("giftFill", "M4 7.500h2.400A2.700 2.700 0 0 1 6 6c0-1.500 1.200-2.700 2.700-2.700 1.400 0 2.500.9 3.300 2.200.8-1.300 1.900-2.200 3.300-2.200C16.800 3.300 18 4.500 18 6c0 .5-.1 1-.4 1.500H20c.6 0 1 .4 1 1V11h-8V7.500h-2V11H3V8.500c0-.6.4-1 1-1zM4 12.500h7v8H5.500c-.8 0-1.500-.7-1.500-1.500zM13 12.500h7V19c0 .8-.7 1.500-1.500 1.500H13z")
}
