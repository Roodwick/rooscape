package tests

import TestUtils
import content.minigame.dungeoneering.Dg
import content.minigame.dungeoneering.RooscapeDg
import content.minigame.dungeoneering.Theme
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

/**
 * Rooscape: the statue bridge comes out across its gap once the mended statue is pushed onto its plate. 634's bridge
 * stands in a held pose that stacks it at the near edge, and its "slide" was that same pose, so in play (Toddwick
 * 2026-12-17) the room said the bridge slid out while only the stack showed. The cache tool's twin (RooscapeStillBridges)
 * is the bridge laid out, and the room puts it in the bridge's place.
 */
class RooscapeDgStatueBridgeTest {
    companion object { init { TestUtils.preTestSetup() } }

    private val src = File("src/main/content/minigame/dungeoneering")

    @Test fun frozen_and_warped_bridges_are_laid_out() {
        assertEquals(65399, RooscapeDg.stillBridge(Dg.loc(39990, Theme.FROZEN)))
        assertEquals(65398, RooscapeDg.stillBridge(Dg.loc(39990, Theme.WARPED)))
    }

    @Test fun themes_whose_bridge_holds_no_pose_keep_it() {
        assertNull(RooscapeDg.stillBridge(Dg.loc(39990, Theme.ABANDONED)))
        assertNull(RooscapeDg.stillBridge(Dg.loc(39990, Theme.OCCULT)))
    }

    @Test fun the_cache_tool_makes_the_same_twins() {
        val tool = File("tools/cache/src/RooscapeStillBridges.kt").readText()
        assertTrue(tool.contains("val TWINS = mapOf(39990 to 65399, 40004 to 65398)"))
        assertTrue(File("tools/cache/src/CacheEdit.kt").readText().contains("    editStillBridges(root, dryRun) // Rooscape:"))
        assertEquals(40004, File("data/dungeoneering/themes.txt").readLines().first { it.startsWith("39990 ${Theme.WARPED.ordinal} ") }.split(' ')[2].toInt())
    }

    @Test fun the_room_lays_the_twin() {
        val room = File(src, "Bridges.kt").readText()
        assertTrue(room.contains("                val out = RooscapeDg.stillBridge(b.id) // Rooscape:"))
        assertTrue(room.contains("                if (out != null) { SceneryBuilder.replace(b, b.transform(out)); continue }"))
    }
}
