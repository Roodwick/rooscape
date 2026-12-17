package tests

import content.minigame.dungeoneering.RooscapeDgDrops
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

/** Rooscape: a floor monster's drops as the wiki's table, the chances DungeonDrops rolls. */
class RooscapeDgDropsTest {
    /** A stand-in for the built cache's obj ids: one id a name. */
    private val ids = HashMap<String, Int>()
    private val names get() = ids.entries.associate { it.value to it.key }
    private fun id(n: String): Int = ids.getOrPut(n) { 900_000 + ids.size }

    private fun source(path: String) = listOf(path, "server/$path").map(::File).firstOrNull { it.isFile }?.readText()

    @Test fun the_numbers_mirrored_are_dungeon_drops_own() {
        val s = source("src/main/content/minigame/dungeoneering/DungeonDrops.kt") ?: return
        for (line in listOf("listOf(0, 0, 0, 1, 1, 1, 2, 2, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11)", "rnd.nextInt(if (forgotten) 2 else 5)",
                "repeat(if (forgotten) 2 else 1)", "UNIQUES[name]?.let { if (rnd.nextInt(8) == 0)", "if (rnd.nextInt(2) == 0) out += shared(t, rnd)",
                "rnd.nextInt(5, 31)", "rnd.nextInt(5, 11 + 5 * t)", "rnd.nextInt(10, 101 + 100 * t)", "rnd.nextInt(5, 21)", "rnd.nextInt(1, 4)",
                "setOf(\"Sagittare\", \"Skeletal warrior\", \"Skeletal sorcerer\", \"Skeletal archer\")", "rnd.nextInt(2) == 0) out += id(if (t == 10)"))
            assertTrue(line in s, "DungeonDrops still has: $line")
    }

    @Test fun a_forgotten_warrior_drops_its_bones_its_tier_and_the_shared_table() {
        val rows = RooscapeDgDrops.monster("Forgotten warrior", 20, ::id).associateBy { names[it.item] ?: it.item.toString() }
        assertEquals(1.0, rows.getValue("Bones").chance)
        assertTrue("Novite rapier" in rows && "Bathus rapier" !in rows, "tier 1 at level 20")
        val rapier = rows.getValue("Novite rapier").chance
        assertTrue(rapier > 1.0 / 17 && rapier < 1.0 / 16, "two tries at one in two, one of 16 pieces: $rapier")
        val coins = rows.values.single { it.item == content.minigame.dungeoneering.Smuggler.COINS }
        assertEquals(10, coins.lo); assertEquals(100, coins.hi)
        assertEquals("1/12", RooscapeDgDrops.rate(coins.chance), "half the kills, three in 18")
        assertEquals("always", RooscapeDgDrops.rate(rows.getValue("Bones").chance))
    }

    @Test fun a_boss_drops_its_piece_of_its_tier_mostly() {
        val rows = RooscapeDgDrops.boss("Gluttonous behemoth", 30, ::id).associateBy { names.getValue(it.item) }
        assertEquals(11, rows.size)
        assertTrue(rows.getValue("Bathus boots").chance > 0.9)
        assertEquals("1/110", RooscapeDgDrops.rate(rows.getValue("Primal boots").chance))
    }

    @Test fun the_dump_carries_them() {
        val s = source("src/test/kotlin/tests/knowledge/KnowledgeDumpTest.kt") ?: return
        assertTrue("root[\"dgDrops\"] = dgDrops() // Rooscape:" in s)
    }
}
