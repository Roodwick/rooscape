package tests

import content.event.random.RooscapeEvilTwin
import core.game.world.map.Location
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.Test
import java.io.File

/** Rooscape: Molly's door lets a player through from her room, the caught twin stands in the cage (no game cache). */
class RooscapeEvilTwinTest {
    @Test fun theDoorsOwnTileIsMollysSide() {
        Assertions.assertTrue(RooscapeEvilTwin.mollySide(1864), "where a player stands to open the door")
        Assertions.assertTrue(RooscapeEvilTwin.mollySide(1862), "where the player arrives")
        Assertions.assertTrue(RooscapeEvilTwin.mollySide(1859))
        Assertions.assertFalse(RooscapeEvilTwin.mollySide(1865), "the first tile beyond the door")
        Assertions.assertFalse(RooscapeEvilTwin.mollySide(1875))
    }

    @Test fun aCopyOfTheRoomsTellsTheSidesTheSameWay() {
        for (base in intArrayOf(0, 64, 4096, 12800)) {
            Assertions.assertTrue(RooscapeEvilTwin.mollySide(base + (1864 and 63)), "base $base")
            Assertions.assertFalse(RooscapeEvilTwin.mollySide(base + (1865 and 63)), "base $base")
        }
    }

    @Test fun theCaughtTwinStandsInsideTheCage() {
        Assertions.assertTrue(RooscapeEvilTwin.inCage(RooscapeEvilTwin.CAGE.x, RooscapeEvilTwin.CAGE.y))
        Assertions.assertFalse(RooscapeEvilTwin.inCage(1873, 5137), "upstream's tile, beside the control panel")
    }

    @Test fun noSuspectStartsInsideTheCage() {
        val sw = Location.create(1866, 5124, 0)
        val ne = Location.create(1875, 5131, 0)
        repeat(5000) {
            val at = RooscapeEvilTwin.penTile(sw, ne)
            Assertions.assertFalse(RooscapeEvilTwin.inCage(at.x, at.y), "$at")
            Assertions.assertTrue(at.x in sw.x..ne.x && at.y in sw.y..ne.y, "$at")
        }
    }

    @Test fun theEventStillCallsRooscapesRooms() {
        val src = listOf("src/main/content/event/random/EvilTwin.kt", "server/src/main/content/event/random/EvilTwin.kt")
            .map { File(it) }.firstOrNull { it.exists() } ?: return
        val text = src.readText()
        for (hook in listOf("RooscapeEvilTwin.mollySide(player.location.x)", "RooscapeEvilTwin.CAGE", "RooscapeEvilTwin.penTile(PEN_SW, PEN_NE)"))
            Assertions.assertTrue(text.contains(hook), "EvilTwin.kt lost $hook")
    }
}
