package tests

import TestUtils
import content.minigame.dungeoneering.RooscapeDg
import core.game.world.map.Location
import core.game.world.map.Region
import core.game.world.map.RegionManager
import core.game.world.map.build.DynamicRegion
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

/**
 * Rooscape: a Dungeoneering room's tiles are floor (2026-12-17: every drop on a floor was taken from the tile beside it).
 * A room is built as DungeonMap.open builds it: a reserved dynamic region whose chunk's flags are made anew.
 */
class RooscapeDgFloorTest {
    companion object { init { TestUtils.preTestSetup() } }

    @Test fun a_rebuilt_chunk_is_no_floor_until_its_floor_is_copied() {
        val borders = DynamicRegion.reserveArea(8, 8)
        val r = DynamicRegion(-1, borders.southWestX shr 6, borders.southWestY shr 6)
        r.borders = borders
        RegionManager.addRegion(r.id, r)
        Region.load(r)
        val l = Location.create(borders.southWestX + 3, borders.southWestY + 4, 0)
        val chunk = RegionManager.getRegionChunk(l)
        chunk.resetClippingFlags()
        assertFalse(RegionManager.isTeleportPermitted(l), "the fault: an open tile of a new room reads as one with nothing under it")
        assertTrue(RegionManager.isClipped(l))
        RooscapeDg.ground(l)
        assertTrue(RegionManager.isTeleportPermitted(l), "once its floor is marked a drop on it is stood on")
        assertFalse(RegionManager.isClipped(l))
        assertFalse(RegionManager.isTeleportPermitted(l.transform(1, 0, 0)), "only the tile marked")
    }

    @Test fun the_marked_line_is_in_upstreams_file() {
        val f = listOf("src/main/content/minigame/dungeoneering/DungeonMap.kt", "server/src/main/content/minigame/dungeoneering/DungeonMap.kt").map(::File).firstOrNull { it.isFile } ?: return
        assertTrue("if (from.flags.landscape[x][y]) RooscapeDg.ground(map.tile(room, rx, ry)) // Rooscape:" in f.readText())
    }
}
