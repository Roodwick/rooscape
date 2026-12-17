package content.minigame.dungeoneering

import core.api.addItemOrDrop
import core.api.getStatLevel
import core.cache.def.impl.ItemDefinition
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.world.map.RegionManager
import core.tools.Log
import core.api.log
import kotlin.random.Random

/**
 * Rooscape: what a floor's start room and each pack hold, as Daemonheim gave them (the wiki's Dungeoneering pages;
 * Toddwick's choice over upstream's tables of 2026-12-17, two random pieces a member at any tier: Supplies.lay asks here first).
 *
 * Complexity 4 to 6: the start room's tables hold ONE set for the whole party, whatever its size: seven cooked fish,
 * one armour piece and a primary weapon roll of the party's best combat style, a lower-tier secondary roll of any
 * style, a pickaxe and a hatchet only where the floor asks for them, an anti-dragon shield only where a dragon can
 * come, and 490 to 510 rusty coins. Complexity 1 to 3: nine cooked fish on the tables, and each member's own pack
 * gets a melee, a ranged and a magic set fitted to their own levels.
 *
 * Tiers stop at the level less 20 (Novite for 1 to 29, then one more every ten levels, at most tier 8, Katagon: every
 * player here is a member). This game has no throwing knives, wands or orbs (601's objs): bows and staves stand in, as
 * in 2010 to 2012. The personal starting items (achievement coins or the feathers kit) came in 2012-13 and are left
 * out (2010 rules); the pack keeps its 2010 tools (Supplies.kit).
 */
object RooscapeDgStart {
    private val M = Supplies.METALS; private val L = Supplies.LEATHERS; private val C = Supplies.CLOTHS; private val W = Supplies.WOODS

    /** The highest tier (0-7) a level of [level] finds: the level less 20, one tier a ten levels, at most tier 8 (Katagon). */
    @JvmStatic fun cap(level: Int): Int = ((level - 20) / 10).coerceIn(0, 7)

    /** The levels a set is fitted to. */
    data class Stats(val attack: Int, val strength: Int, val defence: Int, val ranged: Int, val magic: Int,
                     val hitpoints: Int = 10, val mining: Int = 1, val woodcutting: Int = 1) {
        val melee: Int get() = maxOf(attack, strength)
        /** The style of the best combat skill (melee on a tie) and its level. */
        val best: Pair<Style, Int> get() = listOf(Style.MELEE to melee, Style.RANGED to ranged, Style.MAGIC to magic).maxByOrNull { it.second }!!

        companion object {
            fun of(p: Player) = Stats(getStatLevel(p, Skills.ATTACK), getStatLevel(p, Skills.STRENGTH), getStatLevel(p, Skills.DEFENCE),
                getStatLevel(p, Skills.RANGE), getStatLevel(p, Skills.MAGIC), getStatLevel(p, Skills.HITPOINTS),
                getStatLevel(p, Skills.MINING), getStatLevel(p, Skills.WOODCUTTING))
            /** A party's best in each skill. */
            fun best(all: List<Stats>) = Stats(all.maxOf { it.attack }, all.maxOf { it.strength }, all.maxOf { it.defence },
                all.maxOf { it.ranged }, all.maxOf { it.magic }, all.maxOf { it.hitpoints }, all.maxOf { it.mining }, all.maxOf { it.woodcutting })
        }
    }

    enum class Style { MELEE, RANGED, MAGIC }

    /** What a floor asks for: a pickaxe, a hatchet, an anti-dragon shield. */
    data class Needs(val pickaxe: Boolean = false, val hatchet: Boolean = false, val dragon: Boolean = false)

    /** The piles on the tables: each a list of (obj name, count). */
    data class Tables(val armour: List<Pair<String, Int>>, val primary: List<Pair<String, Int>>, val secondary: List<Pair<String, Int>>,
                      val tools: List<Pair<String, Int>>, val food: List<Pair<String, Int>>)

    val ELEMENTAL_STAVES = listOf("Air staff", "Water staff", "Earth staff", "Fire staff")
    val MELEE_WEAPONS = listOf("battleaxe", "dagger", "longsword", "maul", "rapier", "spear", "warhammer", "2h sword")
    val FISH = listOf("Heim crab", "Red-eye", "Dusk eel", "Giant flatfish", "Short-finned eel", "Web snipper", "Bouldabass", "Salve eel")
    const val COINS = "Coins"
    const val FISH_HIGH = 7
    const val FISH_LOW = 9

    /** [tier]'s armour piece [piece] of [style]: 601 names each "<material> <piece>", Ecto's run together (Ectorobe top). */
    fun armourName(style: Style, tier: Int, piece: String): String {
        val mat = when (style) { Style.MELEE -> M; Style.RANGED -> L; Style.MAGIC -> C }[tier]
        return if (mat == "Ecto") "$mat$piece" else "$mat $piece"
    }

    private fun pieces(style: Style, rnd: Random): List<String> = when (style) {
        Style.MELEE -> listOf("full helm", if (rnd.nextBoolean()) "platebody" else "chainbody", "platelegs", "gauntlets", "boots", "kiteshield")
        Style.RANGED -> listOf("coif", "body", "chaps", "vambraces", "boots")
        Style.MAGIC -> listOf("hood", "robe top", "robe bottom", "gloves", "shoes")
    }

    /** The combat runes a Magic level of [magic] casts with: mind for strikes, chaos for bolts, blood from waves. */
    fun combatRune(magic: Int): String = when { magic < 17 -> "Mind rune"; magic < 62 -> "Chaos rune"; else -> "Blood rune" }

    private fun runes(magic: Int, each: IntRange, rnd: Random): List<Pair<String, Int>> {
        val kinds = (listOf("Air rune", combatRune(magic)) + listOf("Water rune", "Earth rune", "Fire rune").shuffled(rnd).take(1)).take(2 + rnd.nextInt(2))
        return kinds.map { it to each.random(rnd) }
    }

    private fun essence(rnd: Random): List<Pair<String, Int>> = (0 until rnd.nextInt(3)).map { "Rune essence" to (20..40).random(rnd) }

    /** A weapon roll of [style] at [tier]: [arrows] with a longbow; [runes] of each kind and a staff [staff] of the time. */
    private fun roll(style: Style, tier: Int, magic: Int, arrows: IntRange, runes: IntRange, staff: Boolean, rnd: Random): List<Pair<String, Int>> = when (style) {
        Style.MELEE -> listOf("${M[tier]} ${MELEE_WEAPONS.random(rnd)}" to 1)
        Style.RANGED -> listOf("${W[tier]} longbow" to 1, "${M[tier]} arrows" to arrows.random(rnd))
        Style.MAGIC -> runes(magic, runes, rnd) + essence(rnd) + (if (staff) listOf(ELEMENTAL_STAVES.random(rnd) to 1) else emptyList())
    }

    /** The complexity 4 to 6 tables for a party whose best levels are [party]. */
    @JvmStatic fun high(party: Stats, needs: Needs, rnd: Random = Random): Tables {
        val (style, level) = party.best
        val top = cap(level)
        val second = Style.values().random(rnd)
        // the spare is a lower tier than the party could use in ITS style (Attack wields a melee weapon)
        val secondLevel = when (second) { Style.MELEE -> party.attack; Style.RANGED -> party.ranged; Style.MAGIC -> party.magic }
        val low = cap(secondLevel).let { if (it == 0) 0 else rnd.nextInt(it) }
        val tools = (if (needs.pickaxe) listOf("${M[cap(party.mining)]} pickaxe" to 1) else emptyList()) +
            (if (needs.hatchet) listOf("${M[cap(party.woodcutting)]} hatchet" to 1) else emptyList()) +
            (if (needs.dragon) listOf("Anti-dragon shield" to 1) else emptyList()) +
            listOf(COINS to (490..510).random(rnd))
        return Tables(
            armour = listOf(armourName(style, top, pieces(style, rnd).random(rnd)) to 1),
            primary = roll(style, top, party.magic, 100..110, 20..40, true, rnd),
            secondary = roll(second, low, minOf(secondLevel, party.magic), 30..39, 10..20, rnd.nextInt(5) == 0, rnd),
            tools = tools,
            food = fish(FISH_HIGH, party.hitpoints, rnd))
    }

    /** The complexity 1 to 3 tables: only food. */
    @JvmStatic fun low(party: Stats, rnd: Random = Random): Tables = Tables(emptyList(), emptyList(), emptyList(), emptyList(), fish(FISH_LOW, party.hitpoints, rnd))

    private fun fish(n: Int, hitpoints: Int, rnd: Random): List<Pair<String, Int>> =
        (0 until n).map { FISH[rnd.nextInt(cap(hitpoints) + 1)] }.groupingBy { it }.eachCount().toList()

    /** A member's own complexity 1 to 3 pack gear, each style fitted to their own [s]. */
    @JvmStatic fun pack(s: Stats, rnd: Random = Random): List<Pair<String, Int>> {
        val d = cap(s.defence); val a = cap(s.attack); val r = cap(s.ranged); val m = cap(s.magic)
        return listOf(
            armourName(Style.MELEE, d, if (rnd.nextBoolean()) "platebody" else "chainbody") to 1, armourName(Style.MELEE, d, "platelegs") to 1,
            "${M[a]} rapier" to 1, "${M[a]} battleaxe" to 1,
            armourName(Style.RANGED, r, "body") to 1, armourName(Style.RANGED, r, "chaps") to 1,
            "${W[r]} shortbow" to 1, "${M[r]} arrows" to (100..110).random(rnd),
            armourName(Style.MAGIC, m, "robe top") to 1, armourName(Style.MAGIC, m, "robe bottom") to 1,
            ELEMENTAL_STAVES.random(rnd) to 1, "Air rune" to (86..165).random(rnd), combatRune(s.magic) to (87..119).random(rnd))
    }

    /** [p]'s own pack gear for a floor of [complexity]: only at 1 to 3. */
    @JvmStatic fun give(p: Player, complexity: Int) {
        if (complexity > 3) return
        for ((name, n) in pack(Stats.of(p))) Supplies.byName[name]?.let { addItemOrDrop(p, it, n) }
    }

    /**
     * The start room's table tiles in a start template (x, y from its south-west, unturned; the same in all 100 start
     * templates, rooms.json): the two tables either side of the north-east pillar, (10,14)-(11,14) and (14,10)-(14,11),
     * and the middle table (601's loc 51577, three by two from (9,10)).
     */
    val SIDE = listOf(10 to 14, 11 to 14, 14 to 10, 14 to 11)
    val MIDDLE = listOf(9 to 10, 10 to 10, 11 to 10, 9 to 11, 10 to 11, 11 to 11)

    /** Which side-table tile each gear pile lies on: armour, primary, secondary, tools/shield/coins. */
    fun gearSpots(t: Tables): List<Pair<Pair<Int, Int>, List<Pair<String, Int>>>> =
        listOf(SIDE[0] to t.armour, SIDE[1] to t.primary, SIDE[2] to t.secondary, SIDE[3] to t.tools).filter { it.second.isNotEmpty() }

    /** Each fish on a middle-table tile of its own picking: (tile, (fish, how many there)). */
    fun foodSpots(t: Tables, rnd: Random = Random): List<Pair<Pair<Int, Int>, Pair<String, Int>>> =
        t.food.flatMap { (n, c) -> List(c) { MIDDLE.random(rnd) to n } }.groupingBy { it }.eachCount().map { (k, c) -> k.first to (k.second to c) }

    /** What [d] asks for: a pickaxe, a hatchet, an anti-dragon shield. */
    fun needs(d: Dungeon): Needs {
        val doors = d.layout.doors.values.filterIsInstance<Door.Skill>()
        val puzzles = d.map.plan.values.mapNotNull { Puzzle.of(it.template) }.toSet()
        val dragon = comes(d).any { "dragon" in it.lowercase() }
        return Needs(
            pickaxe = doors.any { it.skill == Skills.MINING } || puzzles.any { it in PICKAXE_PUZZLES } || d.boss in PICKAXE_BOSSES,
            hatchet = doors.any { it.skill == Skills.WOODCUTTING } || puzzles.any { it in HATCHET_PUZZLES },
            dragon = dragon)
    }
    /** The puzzles a pickaxe or a hatchet is used in (their code asks Mining or Woodcutting), and the bosses a pickaxe is. */
    val PICKAXE_PUZZLES = setOf(Puzzle.COLLAPSING_ROOM, Puzzle.KEYSTONE_BRIDGE, Puzzle.STATUE_BRIDGE, Puzzle.RETURN_THE_FLOW, Puzzle.THREE_STATUE_WEAPON, Puzzle.TEN_STATUE_WEAPON)
    val HATCHET_PUZZLES = setOf(Puzzle.FLOWER_ROOTS, Puzzle.HUNTER_FERRET)
    val PICKAXE_BOSSES = setOf(Boss.GLUTTONOUS_BEHEMOTH, Boss.BULWARK_BEAST)

    /** The kinds a room of [d] may hold alone (one monster: the most a room asks), as Monsters.room picks them. */
    private fun comes(d: Dungeon): List<String> {
        val names = Monsters.EVERY_FLOOR + Monsters.THEMED[d.theme].orEmpty()
        val each = (d.monsterLevel * 1.5).toInt().coerceAtLeast(1)
        val weakest = names.associateWith { n -> Monsters.pick(n, 1, d.theme)?.let { core.cache.def.impl.NPCDefinition.forId(it).combatLevel } ?: Int.MAX_VALUE }
        val most = maxOf(each * 3 / 2, weakest.values.minOrNull() ?: 0)
        return names.filter { weakest.getValue(it) <= most }
    }

    /** Lays [d]'s start room's tables, every pile on its own table tile; true when laid (Supplies.lay then lays nothing). */
    @JvmStatic fun lay(d: Dungeon): Boolean {
        val party = Stats.best(d.players.map(Stats::of))
        val t = if (d.settings.complexity >= 4) high(party, needs(d)) else low(party)
        fun at(xy: Pair<Int, Int>) = d.map.tile(d.layout.start, xy.first, xy.second).also { l ->
            if (RegionManager.getObject(l)?.name != "Table") log(this::class.java, Log.WARN, "start room table tile $xy of room ${d.layout.start} (turns ${d.map.plan[d.layout.start]?.turns}) holds ${RegionManager.getObject(l)?.let { "${it.id} ${it.name}" }}")
        }
        for ((xy, pile) in gearSpots(t)) { val l = at(xy); for ((n, c) in pile) put(n, c, l) }
        for ((xy, f) in foodSpots(t)) put(f.first, f.second, at(xy))
        return true
    }

    /** [n] of [name] on [l]: a stack as one, anything else one by one. */
    private fun put(name: String, n: Int, l: core.game.world.map.Location) {
        val id = (if (name == COINS) Smuggler.COINS else Supplies.byName[name]) ?: return
        if (ItemDefinition.forId(id).isStackable) DungeonDrops.place(id, n, l) else repeat(n) { DungeonDrops.place(id, 1, l) }
    }
}
