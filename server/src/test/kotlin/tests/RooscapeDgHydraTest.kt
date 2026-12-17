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
 * Rooscape: the start room's four tables hold one style each (melee, ranged, magic, then arrows and runes): for every
 * member one piece of each style's armour, sometimes two, and one of its weapons; the pack keeps no gear.
 */
class RooscapeDgTableTest {
    private val Dg = content.minigame.dungeoneering.RooscapeDg
    private val names: Set<String> by lazy {
        val f = listOf("data/configs/item_configs.json", "server/data/configs/item_configs.json").map(::File).first { it.isFile }
        (JSONParser().parse(f.readText()) as JSONArray).mapNotNull { (it as JSONObject)["name"] as? String }.toSet()
    }

    @Test fun each_table_holds_its_own_style() {
        repeat(200) { seed ->
            val t = Dg.table(1, kotlin.random.Random(seed))
            for (st in listOf(content.minigame.dungeoneering.RooscapeDg.Style.MELEE, content.minigame.dungeoneering.RooscapeDg.Style.RANGED, content.minigame.dungeoneering.RooscapeDg.Style.MAGIC)) {
                val got = t.getValue(st).map { it.first }
                val armour = got.filter { it in Dg.ARMOUR.getValue(st) }
                org.junit.jupiter.api.Assertions.assertTrue(armour.size in 1..2 && armour.toSet().size == armour.size, "$st armour $got")
                assertEquals(1, got.count { it in Dg.WEAPONS.getValue(st) }, "$st weapon $got")
                assertEquals(got.size, armour.size + 1, "$st holds nothing else: $got")
            }
            assertEquals(Dg.AMMO, t.getValue(content.minigame.dungeoneering.RooscapeDg.Style.AMMO))
        }
    }

    @Test fun the_ammo_is_toddwicks_pick() {
        assertEquals(listOf("Novite arrows" to 50, "Air rune" to 50, "Mind rune" to 30), Dg.AMMO)
    }

    @Test fun a_second_piece_is_the_exception() {
        val seconds = (0 until 2000).count { Dg.table(1, kotlin.random.Random(it)).getValue(content.minigame.dungeoneering.RooscapeDg.Style.MELEE).size == 3 }
        org.junit.jupiter.api.Assertions.assertTrue(seconds in 350..650, "about one in four: $seconds of 2000")
    }

    @Test fun every_member_gets_a_share() {
        val t = Dg.table(3, kotlin.random.Random(1))
        assertEquals(3 * Dg.AMMO.size, t.getValue(content.minigame.dungeoneering.RooscapeDg.Style.AMMO).size)
        org.junit.jupiter.api.Assertions.assertTrue(t.getValue(content.minigame.dungeoneering.RooscapeDg.Style.MAGIC).count { it.first.endsWith("staff") } == 3)
    }

    @Test fun every_item_is_a_real_obj() {
        val all = (Dg.ARMOUR.values.flatten() + Dg.WEAPONS.values.flatten() + Dg.AMMO.map { it.first })
        for (n in all) org.junit.jupiter.api.Assertions.assertTrue(n in names, n)
    }

    /** Every start template's four table tiles hold a table piece (601's own locs, read from the template squares). */
    @Test fun every_start_room_has_its_tables_there() {
        val base = listOf("tools/cache/rs601", "server/tools/cache/rs601").map(::File).firstOrNull { File(it, "map").isDirectory } ?: return
        val rooms = listOf("data/dungeoneering/rooms.json", "server/data/dungeoneering/rooms.json").map(::File).first { it.isFile }
        val starts = (JSONParser().parse(rooms.readText()) as JSONArray).map { it as JSONObject }.filter { it["kind"] == "start" }
        assertEquals(100, starts.size)
        // the table pieces of the five themes' start rooms (frozen, abandoned, furnished, occult, warped)
        val tables = setOf(51598, 51599, 51600, 51050, 51051, 51052, 52143, 52144, 52145, 55044, 55045, 55046, 55946, 55947, 55948)
        for (o in starts) {
            val x = (o["x"] as Number).toInt(); val y = (o["y"] as Number).toInt()
            val locs = locs(File(base, "map/${(x shr 6) shl 8 or (y shr 6)}.locs.dat").readBytes())
            for ((st, xy) in Dg.TABLE_TILES) {
                val here = locs.filter { it[1] == (x and 63) + xy.first && it[2] == (y and 63) + xy.second && it[3] == 0 && it[4] == 10 }.map { it[0] }
                org.junit.jupiter.api.Assertions.assertTrue(here.any { it in tables }, "$st table at $xy of the start room at $x,$y: $here")
            }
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

    @Test fun the_pack_keeps_no_gear() {
        val f = listOf("src/main/content/minigame/dungeoneering/Supplies.kt", "server/src/main/content/minigame/dungeoneering/Supplies.kt").map(::File).firstOrNull { it.isFile } ?: return
        org.junit.jupiter.api.Assertions.assertTrue("val armour = false; val weapons = false // Rooscape:" in f.readText())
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
