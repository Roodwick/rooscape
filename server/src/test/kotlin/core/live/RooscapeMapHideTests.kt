package core.live

import TestUtils
import core.game.world.map.Location
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import platform.live.LiveMap

/** Rooscape: the website's live map never carries anyone in the Wilderness (platform.live.RooscapeMapHide). */
class RooscapeMapHideTests {
    init { TestUtils.preTestSetup() }

    private fun keys(at: Map<String, Any?>): Set<Any?> =
        (at["roster"] as List<*>).map { (it as List<*>)[0] }.toSet() + (at["players"] as List<*>).map { (it as Map<*, *>)["n"] }

    @Test
    fun nobodyInTheWildernessIsInAnyPartOfTheFeed() {
        TestUtils.getMockPlayer("wildtown").use { town ->
            TestUtils.getMockPlayer("wildditch").use { ditch ->
                TestUtils.getMockPlayer("wilddeep").use { deep ->
                    TestUtils.getMockPlayer("wildcave").use { cave ->
                        TestUtils.getMockPlayer("wildflag").use { flag ->
                            val t0 = 50_000_000_000L
                            // Given one character in Lumbridge, one a step past the ditch (level 1), one at level 50, one
                            // in the Wilderness's dungeon, and one the game flags as in the Wilderness where it stands
                            town.location = Location.create(3222, 3218, 0)
                            ditch.location = Location.create(3093, 3525, 0)
                            deep.location = Location.create(3200, 3920, 0)
                            cave.location = Location.create(3040, 10270, 0)
                            flag.location = Location.create(3230, 3230, 0)
                            flag.skullManager.isWilderness = true
                            val all = listOf(town, ditch, deep, cave, flag)
                            LiveMap.tick(all, t0)
                            // and also past the drawn cap, where the roster still lists everyone by tile
                            LiveMap.tick(all, t0 + LiveMap.SAMPLE_MS, max = 1)
                            // When the map is asked five minutes on
                            val at = LiveMap.players(t0 + LiveMap.SAMPLE_MS + LiveMap.DELAY_MS)
                            // Then only the one in Lumbridge is anywhere in it: rows, frames, roster and counts
                            assertEquals(setOf("wildtown"), keys(at))
                            for (f in at["frames"] as List<*>) for (p in (f as Map<*, *>)["p"] as List<*>) assertEquals(0, (p as List<*>)[0])
                            assertEquals(1, (at["counts"] as Map<*, *>).values.sumOf { (it as Number).toInt() })
                            val text = at.toString()
                            for (n in listOf("wildditch", "wilddeep", "wildcave", "wildflag")) assertTrue(n !in text, "$n is not in the feed")
                            // And no panel for any of them
                            assertNotNull(LiveMap.player("wildtown", t0 + LiveMap.SAMPLE_MS + LiveMap.DELAY_MS))
                            for (n in listOf("wildditch", "wilddeep", "wildcave", "wildflag")) assertNull(LiveMap.player(n, t0 + LiveMap.SAMPLE_MS + LiveMap.DELAY_MS), n)
                            flag.skullManager.isWilderness = false
                        }
                    }
                }
            }
        }
    }

    @Test
    fun aCharacterWhoWalksIntoTheWildernessLeavesTheMapThere() {
        TestUtils.getMockPlayer("wildwalker").use { p ->
            val t0 = 60_000_000_000L
            // Given a character south of the ditch, then a step north of it
            p.location = Location.create(3093, 3524, 0)
            LiveMap.tick(listOf(p), t0)
            p.location = Location.create(3093, 3525, 0)
            LiveMap.tick(listOf(p), t0 + LiveMap.SAMPLE_MS)
            // When the map is asked once both are five minutes old
            val at = LiveMap.players(t0 + LiveMap.SAMPLE_MS + LiveMap.DELAY_MS)
            val frames = (at["frames"] as List<*>).map { it as Map<*, *> }
            // Then the first frame has them at the ditch's south side, the last has nobody, the roster nobody
            assertEquals(listOf(0, 3093, 3524, 0), (frames.first()["p"] as List<*>)[0])
            assertEquals(emptyList<Any>(), frames.last()["p"])
            assertEquals(emptyList<Any>(), at["roster"])
            assertNull(LiveMap.player("wildwalker", t0 + LiveMap.SAMPLE_MS + LiveMap.DELAY_MS))
        }
    }
}
