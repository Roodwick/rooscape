package tests

import content.minigame.dungeoneering.DungeonSettings
import content.minigame.dungeoneering.DungeonSize
import content.minigame.dungeoneering.Monsters
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

/** Rooscape: a floor's monsters follow the party's level, as the wiki's Dungeoneering/Monsters page has them. */
class RooscapeDgScalingTest {
    /** The strongest one monster a room of [level] holds: alone, half again its level (Monsters.room). */
    private fun lone(level: Int) = (level * 1.5).toInt()

    @Test fun a_level_100_on_an_early_complexity_1_floor_meets_about_60_at_most() {
        val l = lone(Monsters.level(100, DungeonSettings(1, 1, DungeonSize.SMALL, 1)))
        assertTrue(l in 50..65, "lone monster $l")
    }

    @Test fun a_level_95_can_meet_a_lone_level_100() {
        val l = lone(Monsters.level(95, DungeonSettings(30, 6, DungeonSize.MEDIUM, 1)))
        assertTrue(l in 90..110, "lone monster $l")
    }

    @Test fun a_level_39_on_floor_2_meets_its_own_kind_and_a_level_4_no_level_100() {
        val l = Monsters.level(39, DungeonSettings(2, 3, DungeonSize.SMALL, 1))
        assertTrue(l in 15..25, "room level $l")
        assertTrue(lone(Monsters.level(4, DungeonSettings(60, 6, DungeonSize.LARGE, 5))) < 20)
    }

    @Test fun deeper_bigger_more_complex_and_more_players_mean_stronger() {
        val base = DungeonSettings(5, 3, DungeonSize.SMALL, 1)
        val at = Monsters.level(100, base)
        for (s in listOf(base.copy(floor = 40), base.copy(complexity = 6), base.copy(size = DungeonSize.LARGE), base.copy(difficulty = 4)))
            assertTrue(Monsters.level(100, s) > at, "$s")
        assertTrue(Monsters.level(138, base.copy(hard = true)) >= Monsters.level(138, base.copy(complexity = 6, difficulty = 5)), "hard mode is the floor's most")
    }

    @Test fun the_marked_line_is_in_upstreams_file() {
        val f = listOf("src/main/content/minigame/dungeoneering/Monsters.kt", "server/src/main/content/minigame/dungeoneering/Monsters.kt").map(::File).firstOrNull { it.isFile } ?: return
        assertTrue("RooscapeDg.monsterLevel(best, s) // Rooscape:" in f.readText())
    }
}
