package tests

import TestUtils
import content.minigame.dungeoneering.RooscapeDg
import core.game.node.entity.player.Player
import core.game.world.map.Location
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

/**
 * Rooscape: the toxin maze's toxin hurts only those alive in the maze (the 2010 rule: no new timer, the chest stops it).
 * Toddwick 2026-12-17 died in the maze and took toxin damage again after waking in the start room: a hit given while he
 * was dying, or woken but not yet moved out, landed after he woke.
 */
class RooscapeDgToxinTest {
    companion object { init { TestUtils.preTestSetup() } }
    private val made = ArrayList<Player>()
    @AfterEach fun after() { made.forEach { (it as AutoCloseable).close() } }
    private fun player(n: String) = TestUtils.getMockPlayer("rdgt-$n").also { made.add(it); it.properties.teleportLocation = null }

    @Test fun one_alive_in_the_room_breathes_the_toxin() = assertTrue(RooscapeDg.breathes(player("alive")))

    @Test fun one_dying_does_not() {
        val p = player("dying"); p.setAttribute("state:death", true)
        assertFalse(RooscapeDg.breathes(p))
    }

    @Test fun one_at_no_life_points_does_not() {
        val p = player("down"); p.skills.lifepoints = 0
        assertFalse(RooscapeDg.breathes(p))
    }

    @Test fun one_woken_and_on_the_way_to_the_start_room_does_not() {
        val p = player("woken"); p.properties.teleportLocation = Location.create(3222, 3222, 0)
        assertFalse(RooscapeDg.breathes(p))
    }

    @Test fun the_maze_asks_it() {
        assertTrue(File("src/main/content/minigame/dungeoneering/ToxinMaze.kt").readText()
            .contains("                for (m in party().filter { RooscapeDg.breathes(it) }) { // Rooscape:"))
    }
}
