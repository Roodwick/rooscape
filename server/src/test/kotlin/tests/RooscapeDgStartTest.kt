package tests

import org.json.simple.JSONArray
import org.json.simple.JSONObject
import org.json.simple.parser.JSONParser
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.io.File

/**
 * Rooscape: the start room's tables and each pack, as Daemonheim gave them (RooscapeDgStart): one set for the
 * whole party on the tables at complexity 4 to 6; at 1 to 3 fish and one tier-1 set of each style on the side tables,
 * nothing in a pack; tiers stop at the level less 20, at most tier 8.
 */
class RooscapeDgStartTest {
    private val S = content.minigame.dungeoneering.RooscapeDgStart
    private fun stats(a: Int, s: Int, d: Int, r: Int, m: Int, hp: Int = 10, mi: Int = 1, wc: Int = 1) = content.minigame.dungeoneering.RooscapeDgStart.Stats(a, s, d, r, m, hp, mi, wc)
    private val names: Set<String> by lazy {
        val f = listOf("data/configs/item_configs.json", "server/data/configs/item_configs.json").map(::File).first { it.isFile }
        (JSONParser().parse(f.readText()) as JSONArray).mapNotNull { (it as JSONObject)["name"] as? String }.toSet()
    }
    private fun tierOf(name: String): Int? = listOf(content.minigame.dungeoneering.Supplies.METALS, content.minigame.dungeoneering.Supplies.LEATHERS,
        content.minigame.dungeoneering.Supplies.CLOTHS, content.minigame.dungeoneering.Supplies.WOODS)
        .map { l -> l.indexOfFirst { name.startsWith(it) } }.firstOrNull { it >= 0 }

    @Test fun a_tier_stops_at_the_level_less_twenty() {
        assertEquals(0, S.cap(1)); assertEquals(0, S.cap(29)); assertEquals(1, S.cap(30)); assertEquals(4, S.cap(60))
        assertEquals(7, S.cap(99)); assertEquals(7, S.cap(120))
    }

    @Test fun the_high_tables_hold_one_set_for_the_whole_party() {
        for (seed in 0 until 300) {
            val t = S.high(stats(70, 75, 60, 40, 30, hp = 60), content.minigame.dungeoneering.RooscapeDgStart.Needs(), kotlin.random.Random(seed))
            assertEquals(7, t.food.sumOf { it.second }, "seven fish")
            assertEquals(1, t.armour.size); assertEquals(5, tierOf(t.armour[0].first), "armour of the best style (melee 75) at its cap: ${t.armour}")
            org.junit.jupiter.api.Assertions.assertTrue(t.armour[0].first.startsWith("Zephyrium"), t.armour.toString())
            assertEquals(1, t.primary.size, "a melee primary is one weapon"); assertEquals(5, tierOf(t.primary[0].first))
            assertEquals(listOf(S.COINS), t.tools.map { it.first }, "no tools or shield the floor does not ask for")
            org.junit.jupiter.api.Assertions.assertTrue(t.tools[0].second in 490..510)
            org.junit.jupiter.api.Assertions.assertTrue(S.gearSpots(t).size <= 4 && S.foodSpots(t).all { it.first in S.MIDDLE })
            for ((name, _) in t.secondary) tierOf(name)?.let { org.junit.jupiter.api.Assertions.assertTrue(it < 5, "the second roll is a lower tier: $name") }
        }
    }

    @Test fun each_fish_lands_on_a_random_tile_of_the_middle_table() {
        val t = S.high(stats(40, 40, 40, 1, 1, hp = 70), content.minigame.dungeoneering.RooscapeDgStart.Needs(), kotlin.random.Random(5))
        val layouts = (0 until 50).map { seed ->
            val f = S.foodSpots(t, kotlin.random.Random(seed))
            org.junit.jupiter.api.Assertions.assertTrue(f.all { it.first in S.MIDDLE })
            assertEquals(t.food.sumOf { it.second }, f.sumOf { it.second.second }, "every fish laid")
            f.toSet()
        }.toSet()
        org.junit.jupiter.api.Assertions.assertTrue(layouts.size > 40, "the tiles differ floor to floor: ${layouts.size} of 50")
    }

    @Test fun the_spare_roll_is_one_the_party_can_use() {
        // a mage of 55 with Ranged and Attack 1: a ranged or melee spare must be tier 1 (Novite, Tangle gum)
        for (seed in 0 until 300) {
            val t = S.high(stats(1, 1, 1, 1, 55), content.minigame.dungeoneering.RooscapeDgStart.Needs(), kotlin.random.Random(seed))
            for ((name, _) in t.secondary) tierOf(name)?.let { assertEquals(0, it, "a spare the party cannot use: $name") }
        }
    }

    @Test fun tools_and_the_shield_only_where_the_floor_asks() {
        val t = S.high(stats(1, 1, 1, 99, 1, mi = 61, wc = 35), content.minigame.dungeoneering.RooscapeDgStart.Needs(true, true, true), kotlin.random.Random(1))
        assertEquals(listOf("Fractite pickaxe", "Bathus hatchet", "Anti-dragon shield", S.COINS), t.tools.map { it.first })
        assertEquals("Katagon arrows", t.primary[1].first, "a ranger's primary: a longbow and its arrows")
        org.junit.jupiter.api.Assertions.assertTrue(t.primary[1].second in 100..110)
    }

    @Test fun a_mage_rolls_runes_essence_and_a_staff() {
        for (seed in 0 until 200) {
            val t = S.high(stats(1, 1, 1, 1, 70), content.minigame.dungeoneering.RooscapeDgStart.Needs(), kotlin.random.Random(seed))
            val runes = t.primary.filter { it.first.endsWith(" rune") }
            org.junit.jupiter.api.Assertions.assertTrue(runes.size in 2..3 && runes.all { it.second in 20..40 }, t.primary.toString())
            org.junit.jupiter.api.Assertions.assertTrue(t.primary.count { it.first == "Rune essence" } <= 2)
            assertEquals(1, t.primary.count { it.first in S.ELEMENTAL_STAVES })
        }
    }

    @Test fun the_low_tables_hold_one_tier_1_set_of_each_style_and_fish() {
        for (seed in 0 until 50) {
            val t = S.low(stats(99, 99, 99, 99, 99), kotlin.random.Random(seed))
            assertEquals(9, t.food.sumOf { it.second })
            val gear = t.armour + t.primary + t.secondary
            org.junit.jupiter.api.Assertions.assertTrue(gear.all { (n, _) -> listOf("Novite", "Protoleather", "Salve", "Tangle gum", "Air", "Mind").any { n.startsWith(it) } || n in S.ELEMENTAL_STAVES }, gear.toString())
            assertEquals(1, t.armour.count { (n, _) -> S.MELEE_WEAPONS.any { n == "Novite $it" } }, "one melee weapon")
            assertEquals(1, t.primary.count { (n, _) -> n == "Tangle gum longbow" || n == "Tangle gum shortbow" }, "one bow")
            assertEquals(75, t.primary.single { it.first == "Novite arrows" }.second)
            assertEquals(1, t.secondary.count { it.first in S.ELEMENTAL_STAVES })
            assertEquals(75, t.secondary.single { it.first == "Mind rune" }.second); assertEquals(150, t.secondary.single { it.first == "Air rune" }.second)
            assertEquals(3, S.gearSpots(t).size, "on the side tables")
        }
    }

    @Test fun every_item_named_is_a_real_obj() {
        for (seed in 0 until 400) for (lv in listOf(1, 35, 64, 99)) {
            val r = kotlin.random.Random(seed)
            val st = stats(lv, lv - r.nextInt(lv), lv, (1..lv).random(r), (1..lv).random(r), lv, lv, lv)
            val t = S.high(st, content.minigame.dungeoneering.RooscapeDgStart.Needs(true, true, true), r)
            for ((n, _) in t.armour + t.primary + t.secondary + t.tools + t.food + S.low(st, r).let { it.armour + it.primary + it.secondary }) org.junit.jupiter.api.Assertions.assertTrue(n == S.COINS || n in names, n)
        }
    }

    @Test fun every_start_room_has_its_tables_there() {
        val base = listOf("tools/cache/rs601", "server/tools/cache/rs601").map(::File).firstOrNull { File(it, "map").isDirectory } ?: return
        val rooms = listOf("data/dungeoneering/rooms.json", "server/data/dungeoneering/rooms.json").map(::File).first { it.isFile }
        val starts = (JSONParser().parse(rooms.readText()) as JSONArray).map { it as JSONObject }.filter { it["kind"] == "start" }
        assertEquals(100, starts.size)
        // the 1x2 tables' pieces and the three by two middle table (from 9,10) of the five themes' start rooms
        val side = setOf(51598, 51050, 52143, 55044, 55946); val middle = setOf(51577, 51030, 52123, 55024, 55926)
        for (o in starts) {
            val x = (o["x"] as Number).toInt(); val y = (o["y"] as Number).toInt()
            val locs = locs(File(base, "map/${(x shr 6) shl 8 or (y shr 6)}.locs.dat").readBytes())
            fun at(t: Pair<Int, Int>) = locs.filter { it[1] == (x and 63) + t.first && it[2] == (y and 63) + t.second && it[3] == 0 && it[4] == 10 }.map { it[0] }
            for (t in S.SIDE) org.junit.jupiter.api.Assertions.assertTrue(at(t).any { it in side }, "side table at $t of the start room at $x,$y: ${at(t)}")
            org.junit.jupiter.api.Assertions.assertTrue(at(9 to 10).any { it in middle }, "middle table at 9,10 of the start room at $x,$y")
            org.junit.jupiter.api.Assertions.assertEquals((9..11).flatMap { i -> (10..11).map { i to it } }.toSet(), S.MIDDLE.toSet())
        }
    }

    /** A map square's locs as (id, x, y in the square, plane, type). */
    private fun locs(b: ByteArray): List<IntArray> {
        var p = 0
        fun u(i: Int) = b[i].toInt() and 0xff
        fun smart(): Int = if (u(p) < 128) u(p++) else (((u(p) shl 8) or u(p + 1)) - 32768).also { p += 2 }
        fun big(): Int { var t = 0; while (true) { val v = smart(); t += v; if (v != 32767) return t } }
        val out = ArrayList<IntArray>(); var id = -1
        while (true) {
            val d = big(); if (d == 0) break
            id += d; var pos = 0
            while (true) {
                val d2 = smart(); if (d2 == 0) break
                pos += d2 - 1; val a = u(p++)
                out += intArrayOf(id, pos shr 6 and 63, pos and 63, pos shr 12, a shr 2)
            }
        }
        return out
    }

    /** The three marked lines in upstream's Supplies.kt: the pack keeps no gear nor food, our tables. */
    @Test fun the_marked_lines_are_in_upstreams_file() {
        val f = listOf("src/main/content/minigame/dungeoneering/Supplies.kt", "server/src/main/content/minigame/dungeoneering/Supplies.kt").map(::File).firstOrNull { it.isFile } ?: return
        val s = f.readText()
        org.junit.jupiter.api.Assertions.assertTrue("val armour = false; val weapons = false // Rooscape:" in s)
        org.junit.jupiter.api.Assertions.assertTrue("val food = false // Rooscape:" in s)
        org.junit.jupiter.api.Assertions.assertTrue("RooscapeDgStart.give" !in s, "nothing tiered goes in a pack at the start")
        org.junit.jupiter.api.Assertions.assertTrue("if (RooscapeDgStart.lay(d)) return // Rooscape:" in s)
        val dungeon = File(f.parentFile, "Dungeon.kt").readText()
        org.junit.jupiter.api.Assertions.assertTrue("Supplies.lay(this)" in dungeon, "the floor still lays its start room through Supplies.lay")
    }
}
