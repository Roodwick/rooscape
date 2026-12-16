import core.game.world.map.Location
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import platform.live.RooscapeMapHide
import java.io.File

/**
 * Rooscape: nobody in the Wilderness on the website's live map (platform.live.RooscapeMapHide). Needs no game cache
 * (the upstream check runs it in a bare container); core.live.RooscapeMapHideTests, with the cache, checks the feed.
 */
class RooscapeMapHideTest {
    @Test fun everyWildernessTileIsHidden() {
        // the ditch's first row (level 1), Edgeville's side of it, the deep north (level 56), the edges of the zone
        for ((x, y) in listOf(3093 to 3525, 3300 to 3600, 3200 to 3975, 2944 to 3525, 3400 to 3975, 3240 to 3700)) {
            for (z in 0..3) assertTrue(RooscapeMapHide.hidden(Location.create(x, y, z)), "($x, $y, $z) is in the Wilderness")
        }
        // the dungeon under Edgeville's Wilderness half, and the deep Wilderness dungeons (regions 12192, 12193, 11937)
        for ((x, y) in listOf(3100 to 9950, 3070 to 9924, 3135 to 10002, 3040 to 10270, 3040 to 10330, 2980 to 10330)) {
            assertTrue(RooscapeMapHide.hidden(Location.create(x, y, 0)), "($x, $y) is in the Wilderness")
        }
    }

    @Test fun theRestOfTheWorldIsShown() {
        // Edgeville south of the ditch, Lumbridge, Varrock, Falador, the Grand Exchange, Edgeville's dungeon south half
        for ((x, y) in listOf(3093 to 3524, 3222 to 3218, 3213 to 3424, 2965 to 3380, 3164 to 3487, 3100 to 9900, 3401 to 3700, 2943 to 3600)) {
            assertFalse(RooscapeMapHide.hidden(Location.create(x, y, 0)), "($x, $y) is not in the Wilderness")
        }
        assertFalse(RooscapeMapHide.hidden(null as Location?))
    }

    /** The lines Rooscape adds to upstream's files: an update that drops one fails here. */
    @Test fun theHooksAreInUpstreamsFiles() {
        val map = File("src/main/platform/live/LiveMap.kt").readText()
        assertTrue(map.contains("val visible = online.filter { !it.isInvisible && !RooscapeMapHide.hidden(it) } // Rooscape"))
        assertTrue(map.contains("val awake = npcs.filter { it.isActive && !it.isInvisible && !RooscapeMapHide.hidden(it.location) } // Rooscape"))
        assertTrue(map.contains("val sent = generateSequence { shots.poll() }.filterNot { RooscapeMapHide.hidden(it) }.toList() // Rooscape"))
        assertTrue(map.contains("if (!RooscapeMapHide.onMap(key, synchronized(lock) { keys.lastOrNull { it.t <= now - DELAY_MS } })) return null // Rooscape"))
        // the website's second lock reads these borders: the zone must still be built from them
        assertTrue(File("src/main/core/game/world/map/zone/impl/WildernessZone.java").readText().contains(
            "new WildernessZone(new ZoneBorders(2944, 3525, 3400, 3975), new ZoneBorders(3070, 9924, 3135, 10002), ZoneBorders.forRegion(12192), ZoneBorders.forRegion(12193), ZoneBorders.forRegion(11937))"))
    }
}
