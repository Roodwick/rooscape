package tests

import org.json.simple.JSONArray
import org.json.simple.JSONObject
import org.json.simple.parser.JSONParser
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.io.File

/**
 * Rooscape: a floor's hydra spits from its own head. 601's model of the spit (spot 1488, model 31470) already stands 30
 * to 95 units off the ground, so the usual start height (42, a person's chest) drew it above the player's head.
 */
class RooscapeDgHydraTest {
    @Test fun every_floors_hydra_spits_from_low() {
        val f = listOf("data/configs/npc_configs.json", "server/data/configs/npc_configs.json").map(::File).first { it.isFile }
        val all = (JSONParser().parse(f.readText()) as JSONArray).map { it as JSONObject }
        for (id in 10899..10907) {
            val e = all.single { it["id"] == id.toString() }
            assertEquals("Hydra", e["name"])
            assertEquals("1488", e["projectile"], "hydra $id spits 601's spot")
            assertEquals("0", e["prj_height"], "hydra $id spits from its own height")
        }
    }
}

/** Rooscape: a floor's kit wears its armour and weapon, and keeps its tools in the pack. */
class RooscapeDgKitTest {
    @Test fun tools_stay_in_the_pack() {
        for (t in listOf("Novite hatchet", "Novite pickaxe", "Hammer", "Tinderbox")) org.junit.jupiter.api.Assertions.assertFalse(content.minigame.dungeoneering.RooscapeDg.worn(t), t)
        for (w in listOf("Novite warhammer", "Novite platebody", "Salve robe top", "Tangle gum staff", "Protoleather coif", "Tangle gum shortbow"))
            org.junit.jupiter.api.Assertions.assertTrue(content.minigame.dungeoneering.RooscapeDg.worn(w), w)
    }

    @Test fun the_marked_line_is_in_upstreams_file() {
        val f = listOf("src/main/content/minigame/dungeoneering/Supplies.kt", "server/src/main/content/minigame/dungeoneering/Supplies.kt").map(::File).firstOrNull { it.isFile } ?: return
        org.junit.jupiter.api.Assertions.assertTrue("RooscapeDg.worn(name)) equip(p, id) else addItemOrDrop(p, id, n) // Rooscape:" in f.readText())
    }
}

/**
 * Rooscape: the start room's tables and each pack, as Daemonheim gave them (RooscapeDgStart): one set for the
 * whole party on the tables at complexity 4 to 6, fish only at 1 to 3, where each member's pack gets a set of every
 * style fitted to their own levels; tiers stop at the level less 20, at most tier 8.
 */
class RooscapeDgTableTest {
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

    @Test fun the_low_tables_hold_only_fish_and_each_pack_every_style() {
        val t = S.low(stats(1, 1, 1, 1, 1), kotlin.random.Random(3))
        assertEquals(9, t.food.sumOf { it.second }); org.junit.jupiter.api.Assertions.assertTrue(S.gearSpots(t).isEmpty())
        val p = S.pack(stats(45, 40, 52, 30, 64), kotlin.random.Random(3)).map { it.first }
        assertEquals(13, p.size)
        org.junit.jupiter.api.Assertions.assertTrue(p.any { it == "Marmaros rapier" } && p.any { it == "Marmaros battleaxe" }, p.toString())
        org.junit.jupiter.api.Assertions.assertTrue(p.any { it == "Kratonite platelegs" } && p.any { it == "Bathus body" || it == "Subleather body" }, p.toString())
        org.junit.jupiter.api.Assertions.assertTrue("Subleather chaps" in p && "Seeping elm shortbow" in p && "Bathus arrows" in p, p.toString())
        org.junit.jupiter.api.Assertions.assertTrue("Bryll robe top" in p && "Blood rune" in p && p.any { it in S.ELEMENTAL_STAVES }, p.toString())
    }

    @Test fun every_item_named_is_a_real_obj() {
        for (seed in 0 until 400) for (lv in listOf(1, 35, 64, 99)) {
            val r = kotlin.random.Random(seed)
            val st = stats(lv, lv - r.nextInt(lv), lv, (1..lv).random(r), (1..lv).random(r), lv, lv, lv)
            val t = S.high(st, content.minigame.dungeoneering.RooscapeDgStart.Needs(true, true, true), r)
            for ((n, _) in t.armour + t.primary + t.secondary + t.tools + t.food + S.pack(st, r)) org.junit.jupiter.api.Assertions.assertTrue(n == S.COINS || n in names, n)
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

    @Test fun the_pack_keeps_no_gear_nor_food() {
        val f = listOf("src/main/content/minigame/dungeoneering/Supplies.kt", "server/src/main/content/minigame/dungeoneering/Supplies.kt").map(::File).firstOrNull { it.isFile } ?: return
        val s = f.readText()
        org.junit.jupiter.api.Assertions.assertTrue("val armour = false; val weapons = false // Rooscape:" in s)
        org.junit.jupiter.api.Assertions.assertTrue("val food = false // Rooscape:" in s)
        org.junit.jupiter.api.Assertions.assertTrue("RooscapeDgStart.give(p, s.complexity) // Rooscape:" in s)
    }

    @Test fun the_marked_line_is_in_upstreams_file() {
        val f = listOf("src/main/content/minigame/dungeoneering/Dungeon.kt", "server/src/main/content/minigame/dungeoneering/Dungeon.kt").map(::File).firstOrNull { it.isFile } ?: return
        org.junit.jupiter.api.Assertions.assertTrue("RooscapeDg.lay(this) // Rooscape:" in f.readText())
    }
}

/** Rooscape: a room is picked for one or two keys, not more, and each key lies on its own tile. */
class RooscapeDgKeysTest {
    private val Dg = content.minigame.dungeoneering.RooscapeDg
    private fun key(room: Int) = content.minigame.dungeoneering.Door.Key(0, 0, room)

    @Test fun a_room_with_two_keys_is_passed_over() {
        assertEquals(listOf(4, 5), Dg.keyRooms(listOf(3, 4, 5), listOf(key(3), key(3), key(4))))
    }

    @Test fun when_every_room_is_full_any_will_do() {
        assertEquals(listOf(3), Dg.keyRooms(listOf(3), listOf(key(3), key(3))))
    }

    /**
     * Over 900 floors a room holds three keys only where no room the party reaches first has space: 60 floors, where
     * without the rule 228 had three or more; every key door still comes.
     */
    @Test fun floors_keep_to_two_keys_a_room() {
        val sizes = listOf(content.minigame.dungeoneering.LayoutRules(4, 4, 12, 3, 2, 0, 1), content.minigame.dungeoneering.LayoutRules(4, 8, 24, 6, 4, 0, 2),
            content.minigame.dungeoneering.LayoutRules(8, 8, 48, 12, 6, 0, 3))
        var over = 0; var total = 0; var want = 0
        for (seed in 0L until 300L) for (rules in sizes) {
            val l = content.minigame.dungeoneering.DungeonGenerator.generate(rules, seed)
            val per = l.doors.values.filterIsInstance<content.minigame.dungeoneering.Door.Key>().groupingBy { it.keyRoom }.eachCount()
            if (per.values.any { it > Dg.KEYS_IN_A_ROOM }) over++
            total += per.values.sum(); want += rules.keyDoors
        }
        org.junit.jupiter.api.Assertions.assertTrue(over <= 90, "floors with a room of three or more keys: $over of 900")
        assertEquals(want, total, "every key door has its key")
    }

    @Test fun the_marked_lines_are_in_upstreams_files() {
        val dir = listOf("src/main/content/minigame/dungeoneering", "server/src/main/content/minigame/dungeoneering").map(::File).firstOrNull { it.isDirectory } ?: return
        org.junit.jupiter.api.Assertions.assertTrue("RooscapeDg.keySpot(this, room, keyTile(room), i)) // Rooscape:" in File(dir, "Dungeon.kt").readText())
        org.junit.jupiter.api.Assertions.assertTrue("RooscapeDg.keyRooms(it, doors.values) } // Rooscape:" in File(dir, "DungeonLayout.kt").readText())
    }
}
