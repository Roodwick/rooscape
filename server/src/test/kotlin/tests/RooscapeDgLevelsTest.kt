package tests

import content.minigame.dungeoneering.RooscapeDg
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

/** Rooscape: a floor's room picks only the kinds of monster that come at its level (Toddwick's level 84 frost dragon, 2026-12-17). */
class RooscapeDgLevelsTest {
    /** Each Frozen kind's weakest combat level in 601's npcs (server/tools/cache/rs601/npc, read 2026-12-17). */
    private val frozen = mapOf("Forgotten warrior" to 5, "Forgotten ranger" to 7, "Forgotten mage" to 5, "Giant rat" to 2, "Mysterious shade" to 1,
        "Ice warrior" to 2, "Ice spider" to 2, "Thrower troll" to 42, "Ice giant" to 37, "Ice troll" to 60, "Ice elemental" to 20,
        "Frost dragon" to 84, "Icefiend" to 12, "Hydra" to 11)

    @Test fun an_early_room_meets_no_dragon() {
        val picked = RooscapeDg.fitting(frozen.keys.toList(), 12) { frozen[it] }
        assertTrue("Frost dragon" !in picked && "Ice troll" !in picked && "Thrower troll" !in picked && "Ice giant" !in picked)
        assertEquals(listOf("Forgotten warrior", "Forgotten ranger", "Forgotten mage", "Giant rat", "Mysterious shade", "Ice warrior", "Ice spider", "Icefiend", "Hydra"), picked)
    }

    @Test fun a_strong_room_keeps_every_kind() {
        assertEquals(frozen.keys.toList(), RooscapeDg.fitting(frozen.keys.toList(), 84) { frozen[it] })
    }

    @Test fun a_room_is_never_left_without_kinds() {
        assertEquals(listOf("Frost dragon"), RooscapeDg.fitting(listOf("Frost dragon"), 3) { frozen[it] })
        assertEquals(listOf("Unknown"), RooscapeDg.fitting(listOf("Unknown"), 50) { null })
    }

    @Test fun a_room_holds_three_alone_and_one_more_a_member() {
        assertEquals(listOf(3, 4, 5, 6, 7), (1..5).map { RooscapeDg.mostInRoom(it) })
        assertEquals(3, RooscapeDg.mostInRoom(0))
    }

    @Test fun the_room_count_lines_are_in_upstreams_files() {
        val dir = listOf("src/main/content/minigame/dungeoneering", "server/src/main/content/minigame/dungeoneering").map(::File).firstOrNull { it.isDirectory } ?: return
        assertTrue("else 1 + rnd.nextInt(most) // Rooscape:" in File(dir, "Monsters.kt").readText())
        assertTrue("RooscapeDg.mostInRoom(partySize)).withIndex()) { // Rooscape:" in File(dir, "Dungeon.kt").readText())
    }

    @Test fun the_marked_line_is_in_upstreams_file() {
        val f = listOf("src/main/content/minigame/dungeoneering/Monsters.kt", "server/src/main/content/minigame/dungeoneering/Monsters.kt").map(::File).firstOrNull { it.isFile } ?: return
        assertTrue("val names = RooscapeDg.fitting(EVERY_FLOOR + THEMED[theme].orEmpty()" in f.readText())
    }
}
