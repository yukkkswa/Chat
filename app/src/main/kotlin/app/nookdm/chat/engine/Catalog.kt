package app.nookdm.chat.engine

enum class Rarity(val label: String, val color: Long, val weight: Int) {
    COMMON("Common", 0xFFAEB6C2, 50), RARE("Rare", 0xFF4B8BFF, 27), EPIC("Epic", 0xFFB65CFF, 15), LEGENDARY("Legendary", 0xFFFF9D2E, 6), RELIC("Relic", 0xFFFF3F5F, 2)
}

/** A store item. How it looks is drawn in ui/Cosmetics.kt. */
data class Item(val kind: String, val id: String, val name: String, val rarity: Rarity, val colors: List<Long> = emptyList()) {
    val key get() = "$kind:$id"
}

data class Case(val id: String, val name: String, val note: String, val kinds: List<String>, val colors: List<Long>)

object Catalog {
    const val DECO = "deco"
    const val BANNER = "banner"
    const val FX = "fx"
    const val PLATE = "plate"
    const val THEME = "theme"
    const val BADGE = "badge"
    val KINDS = listOf(DECO to "Decorations", BANNER to "Banners", FX to "Profile effects", PLATE to "Nameplates", THEME to "Profile themes", BADGE to "Badges")

    private val C = Rarity.COMMON
    private val R = Rarity.RARE
    private val E = Rarity.EPIC
    private val L = Rarity.LEGENDARY
    private val X = Rarity.RELIC
    private fun colors(hex: String) = hex.split(",").map { 0xFF000000L or it.toLong(16) }

    val decos = listOf(
        "glow" to ("Blurple Glow" to C), "pixel" to ("Pixel Spark" to C), "mono" to ("Monochrome" to C), "phones" to ("Late Mix" to C),
        "stars" to ("Starry Halo" to R), "sakura" to ("Sakura Petals" to R), "cat" to ("Cat Ears" to R), "moon" to ("Cloud Nap" to R), "wave" to ("Wave Trail" to R), "aura" to ("Pulsing Aura" to R), "frost" to ("First Snow" to R),
        "neon" to ("Neon Cyber" to E), "ember" to ("Fire Ember" to E), "glitch" to ("Glitch Frame" to E), "arc" to ("Electric Arc" to E), "liquid" to ("Liquid Neon" to E),
        "crown" to ("Golden Crown" to L), "prism" to ("Prism Sweep" to L), "cosmic" to ("Cosmic Halo" to L), "seraph" to ("Seraph Wings" to X), "eclipse" to ("Total Eclipse" to X),
    ).map { (id, v) -> Item(DECO, id, v.first, v.second) }

    val banners = listOf(
        "blurple" to ("Blurple Wash" to C), "dusk" to ("Late Dusk" to C), "mint" to ("Mint Soda" to C), "peach" to ("Peach Fuzz" to C), "dots" to ("Polka Night" to C), "stripes" to ("Candy Stripe" to C), "paper" to ("Quiet Paper" to C),
        "deepsea" to ("Deep Sea" to R), "mesh" to ("Soft Mesh" to R), "grid" to ("Synth Grid" to R), "snowfall" to ("Snowfall" to R),
        "aura" to ("Dark Aura" to E), "aurora" to ("Aurora" to E), "petals" to ("Petal Storm" to E), "starfield" to ("Warp Starfield" to E),
        "matrix" to ("Code Rain" to L), "foil" to ("Holographic Foil" to L), "forge" to ("The Forge" to X), "storm" to ("Thunderhead" to X),
    ).map { (id, v) -> Item(BANNER, id, v.first, v.second) }

    val plates = listOf(
        Item(PLATE, "blurple", "Blurple Shift", C, colors("8ea1ff,c9a7ff,8ea1ff")), Item(PLATE, "sunset", "Sunset", C, colors("ff9966,ff5e8a,ff9966")), Item(PLATE, "ice", "Ice Water", C, colors("9be7ff,e3f8ff,7cc9ff")),
        Item(PLATE, "lime", "Lime Pop", C, colors("c6ff6b,4dffa6,c6ff6b")), Item(PLATE, "rose", "Rose Milk", C, colors("ffb3cf,ffe3ee,ff8fb8")), Item(PLATE, "matcha", "Matcha", C, colors("a8c686,e6f0c9,7da453")),
        Item(PLATE, "gold", "Gold Leaf", R, colors("ffd76b,fff3c4,f0b232")), Item(PLATE, "blood", "Dark Cherry", R, colors("ff4d5e,a3132f,ff4d5e")), Item(PLATE, "steel", "Brushed Steel", R, colors("aab4c3,ffffff,7f8a9b")),
        Item(PLATE, "holo", "Holographic", E, colors("ff9ff3,7efff5,fffa9e,a29bfe,ff9ff3")), Item(PLATE, "magma", "Magma", E, colors("ffdf6b,ff7a1a,b3160b,ff7a1a,ffdf6b")), Item(PLATE, "circuit", "Live Wire", E, colors("ffffff,48b8ff,1236ff,48b8ff,ffffff")),
        Item(PLATE, "foil", "Foil Stamp", L, colors("ffd6f6,b7fff8,fffcc9,cfc8ff,ffd6f6")), Item(PLATE, "slice", "RGB Slice", L, colors("ffffff,e8f7ff,ffffff")), Item(PLATE, "corona", "Corona", X, colors("fff2d0,ff5a3c,ffc24b,ff2e63,fff2d0")),
    )

    val themes = listOf(
        Item(THEME, "midnight", "Midnight", C, colors("1a1b3a,0c0d1c")), Item(THEME, "blurple", "Blurple", C, colors("4752c4,23265e")), Item(THEME, "cherry", "Cherry", C, colors("8f1d3f,2d0a17")), Item(THEME, "forest", "Forest", C, colors("1f5b45,0b2019")),
        Item(THEME, "peach", "Peach", C, colors("c0634d,4a2030")), Item(THEME, "lilac", "Lilac", C, colors("7a5ea8,2f2347")), Item(THEME, "ocean", "Ocean", C, colors("17637f,0a2233")), Item(THEME, "cocoa", "Cocoa", C, colors("6a4a3a,261a15")),
        Item(THEME, "bubblegum", "Bubblegum", C, colors("b8487f,4b1f4d")), Item(THEME, "graphite", "Graphite", C, colors("3c4048,17181b")), Item(THEME, "nebula", "Nebula", R, colors("5b2a86,10214d")), Item(THEME, "toxic", "Neon Moss", R, colors("2f6b1a,04140f")),
        Item(THEME, "solar", "Solar Flare", E, colors("c2410c,3b0a1c")), Item(THEME, "abyss", "Abyss", L, colors("0b4a6f,020409")), Item(THEME, "relic", "Oxblood and Gold", X, colors("8a6a1f,3a0710")),
    )

    val badges = listOf(
        Item(BADGE, "dev", "Developer", C, colors("3b82f6")), Item(BADGE, "verified", "Verified", C, colors("23a55a")), Item(BADGE, "star", "Star", C, colors("f0b232")), Item(BADGE, "music", "Music Lover", C, colors("eb459e")), Item(BADGE, "game", "Gamer", C, colors("5865f2")),
        Item(BADGE, "owl", "Night Owl", C, colors("312e81")), Item(BADGE, "cat", "Cat Person", C, colors("f97316")), Item(BADGE, "bug", "Bug Finder", C, colors("65a30d")), Item(BADGE, "coffee", "Caffeinated", C, colors("8b5e3c")),
        Item(BADGE, "early", "Early Supporter", R, colors("7c5cff")), Item(BADGE, "wave", "Wave Carried", R, colors("0f172a")), Item(BADGE, "bolt", "Live Wire", R, colors("0ea5e9")),
        Item(BADGE, "boost", "Nook Plus", E, colors("ff73fa")), Item(BADGE, "flame", "On Fire", E, colors("7f1d1d")), Item(BADGE, "gem", "Cut Gem", L, colors("164e63")), Item(BADGE, "sun", "First Light", X, colors("450a0a")),
    )

    val effects = listOf(
        Item(FX, "snow", "Quiet Snow", C), Item(FX, "confetti", "Paper Confetti", R), Item(FX, "sakura", "Falling Petals", R), Item(FX, "embers", "Rising Embers", E), Item(FX, "stars", "Star Drift", E),
        Item(FX, "matrix", "Code Rain", L), Item(FX, "prism", "Prism Glare", L), Item(FX, "arcs", "Storm Caller", X),
    )

    private val all: Map<String, List<Item>> = mapOf(DECO to decos, BANNER to banners, FX to effects, PLATE to plates, THEME to themes, BADGE to badges)
    private val index = all.values.flatten().associateBy { it.key }
    val size get() = index.size

    val cases = listOf(
        Case("neon", "Night Market Case", "Decorations and nameplates", listOf(DECO, PLATE), colors("ff2bd6,3b2a8c")),
        Case("bloom", "Greenhouse Case", "Banners and themes", listOf(BANNER, THEME), colors("34d399,14532d")),
        Case("vault", "Vault Case", "Effects, badges and a bit of everything", listOf(FX, BADGE, DECO, BANNER), colors("ff9d2e,5b1020")),
    )

    fun of(kind: String): List<Item> = all[kind] ?: emptyList()
    fun find(kind: String, id: String): Item? = index["$kind:$id"]
    fun byKey(key: String): Item? = index[key]

    /** Rarer items come up less often. */
    fun roll(list: List<Item>): Item {
        val tiers = Rarity.entries.filter { r -> list.any { it.rarity == r } }
        var x = between(0.0, tiers.sumOf { it.weight }.toDouble())
        val r = tiers.firstOrNull { x -= it.weight; x < 0 } ?: tiers.first()
        return list.filter { it.rarity == r }.pick()
    }
    fun roll(c: Case): Item = roll(c.kinds.flatMap { of(it) })
}
