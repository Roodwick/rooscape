package content.minigame.dungeoneering

/**
 * Rooscape (Toddwick, 2026-12-17): a floor monster's drops as a table with a chance a kill, for the knowledge dump
 * (KnowledgeDumpTest's "dgDrops") the wiki builds its pages from, so the client's Drops panel shows them in a dungeon.
 * [DungeonDrops] rolls them in code, not from a drop table, so the wiki knew none ("Drops nothing in this world").
 *
 * The chances follow [DungeonDrops.roll], [DungeonDrops.shared] and [DungeonDrops.boss] as they stand; an item that can
 * come two ways shows the chance of either. RooscapeDgDropsTest reads DungeonDrops' source for the numbers mirrored here.
 */
object RooscapeDgDrops {
    class Row(val item: Int, var lo: Int, var hi: Int, var chance: Double)

    /** The shared drop's kinds, out of 18, in DungeonDrops.shared's order: food, runes, coins three each, the rest one. */
    val SHARED_WEIGHTS = listOf(3, 3, 3, 1, 1, 1, 1, 1, 1, 1, 1, 1)

    private class Table { val rows = LinkedHashMap<Int, Row>()
        fun add(item: Int?, lo: Int, hi: Int, p: Double) {
            if (item == null || p <= 0) return
            val r = rows.getOrPut(item) { Row(item, lo, hi, 0.0) }
            r.lo = minOf(r.lo, lo); r.hi = maxOf(r.hi, hi); r.chance = 1 - (1 - r.chance) * (1 - p)
        }
    }

    /** What a floor monster [name] of [level] drops, by [id] of an obj's name (null: none such). */
    fun monster(name: String, level: Int, id: (String) -> Int?): List<Row> {
        val t = DungeonDrops.tier(level); val tb = Table()
        DungeonDrops.ALWAYS[name]?.let { tb.add(id(it), 1, 1, 1.0) }
        DungeonDrops.OWN[name]?.let { f ->
            val forgotten = name.startsWith("Forgotten"); val names = f.names(t)
            val each = (if (forgotten) 0.5 else 0.2) / names.size
            for (n in names) {
                val p = if (forgotten) 1 - (1 - each) * (1 - each) else each
                if (n.endsWith(" arrows")) tb.add(id(n), 5, 30, p) else tb.add(id(n), 1, 1, p)
            }
        }
        DungeonDrops.UNIQUES[name]?.let { u -> u.forEach { tb.add(id(it), 1, 1, 0.125 / u.size) } }
        shared(t, id, tb, 0.5)
        return tb.rows.values.toList()
    }

    private fun shared(t: Int, id: (String) -> Int?, tb: Table, roll: Double) {
        val M = Supplies.METALS; val L = Supplies.LEATHERS
        fun kind(k: Int, ids: List<Int?>, lo: Int, hi: Int) = ids.forEach { tb.add(it, lo, hi, roll * SHARED_WEIGHTS[k] / 18.0 / ids.size) }
        kind(0, (0..minOf(t, DungeonDrops.FOOD.size - 1)).map { id(DungeonDrops.FOOD[it]) }, 1, 1)
        kind(1, (0..minOf(4 + t, DungeonDrops.RUNES.size - 1)).map { id(DungeonDrops.RUNES[it]) }, 5, 10 + 5 * t)
        kind(2, listOf(Smuggler.COINS), 10, 100 + 100 * t)
        kind(3, (0..minOf(t, 4)).map { id("${M[it]} dagger") }, 1, 1)
        kind(4, (0..t).map { id("${L[it]} torn bag") }, 1, 1)
        kind(5, (0..minOf(t, 4)).map { Resource.ORE.product(it) }, 1, 3)
        kind(6, (0..minOf(t, 4)).map { Resource.TREE.product(it) }, 1, 3)
        kind(7, (0..minOf(t, 4)).map { Resource.TEXTILE.product(it) }, 1, 3)
        kind(8, (0..minOf(t, 8)).map { Dg.obj(ResourceListeners.GRIMY_HERBS + 2 * it) }, 1, 1)
        kind(9, DungeonDrops.SEEDS.map(id), 1, 1)
        kind(10, (0..3).map { Dg.obj(ResourceListeners.CHARMS + it) }, 1, 3)
        val many = setOf("Feather", "Rune essence")
        DungeonDrops.MISC.forEach { n -> tb.add(id(n), if (n in many) 5 else 1, if (n in many) 20 else 1, roll * SHARED_WEIGHTS[11] / 18.0 / DungeonDrops.MISC.size) }
    }

    /** What boss [name] of [level] drops: its piece at its level's tier, or one kill in ANY_TIER any of the eleven. */
    fun boss(name: String, level: Int, id: (String) -> Int?): List<Row> {
        val piece = DungeonDrops.BOSS[name] ?: return emptyList()
        val own = (level / 13).coerceIn(1, 11) - 1; val any = 1.0 / DungeonDrops.ANY_TIER
        val tb = Table()
        for (t in 0..10) {
            val p = any / 11 + if (t == own) 1 - any else 0.0
            tb.add(id(piece(t)), 1, 1, p)
            if (name in setOf("Sagittare", "Skeletal warrior", "Skeletal sorcerer", "Skeletal archer"))
                tb.add(id(if (t == 10) "Sagittarian arrows" else "${Supplies.METALS[t]} arrows"), 125, 125, p / 2)
        }
        return tb.rows.values.toList()
    }

    /** The floor's monsters and bosses whose drops these are: every room's kind, Slayer creature and boss. */
    val NAMES: Set<String> get() = (Monsters.EVERY_FLOOR + Monsters.THEMED.values.flatten() + Monsters.SLAYER.map { it.name } + "Reborn warrior").toSet()

    /** Each floor npc's table, by our npc id: (obj, "lo" or "lo-hi", chance as "1/n" or "always"). */
    fun all(id: (String) -> Int? = { Supplies.byName[it] }): Map<Int, List<Triple<Int, String, String>>> {
        val out = LinkedHashMap<Int, List<Triple<Int, String, String>>>()
        for ((name, steps) in Monsters.byName) {
            val bossName = name in DungeonDrops.BOSS
            if (!bossName && name !in NAMES) continue
            for ((npc, level) in steps) {
                val rows = if (bossName) boss(name, level, id) else monster(name, level, id)
                out[npc] = rows.map { r -> Triple(r.item, if (r.lo == r.hi) "${r.lo}" else "${r.lo}-${r.hi}", rate(r.chance)) }
            }
        }
        return out
    }

    /** A chance as the wiki's drop pages write it: "always", or one in so many. */
    fun rate(p: Double): String = if (p >= 0.999) "always" else "1/${maxOf(1, Math.round(1 / p))}"
}
