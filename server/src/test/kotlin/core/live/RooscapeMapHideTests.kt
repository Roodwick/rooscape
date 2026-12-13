package core.live

import TestUtils
import core.game.node.entity.npc.NPC
import core.game.world.map.Location
import org.json.simple.JSONValue
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import platform.live.LiveMap
import platform.live.RooscapeMapHide

/** Rooscape: the website's live map never carries anyone in the Wilderness (platform.live.RooscapeMapHide). */
class RooscapeMapHideTests {
    init { TestUtils.preTestSetup() }

    private val world = LiveMap.Area(0, 0, 16383, 16383, null)
    private fun at(t: Long, area: LiveMap.Area? = world) = JSONValue.parse(LiveMap.players(area, 0, at = t)) as Map<*, *>
    private fun frames(d: Map<*, *>) = (d["frames"] as List<*>).map { it as Map<*, *> }
    private fun names(f: Map<*, *>, k: String) = (f[k] as List<*>).map { (it as Map<*, *>)["n"] }

    @Test
    fun nobodyInTheWildernessIsInAnyPartOfTheFeed() {
        LiveMap.clear()
        TestUtils.getMockPlayer("wildtown").use { town ->
            TestUtils.getMockPlayer("wildditch").use { ditch ->
                TestUtils.getMockPlayer("wilddeep").use { deep ->
                    TestUtils.getMockPlayer("wildcave").use { cave ->
                        TestUtils.getMockPlayer("wildflag").use { flag ->
                            val t0 = 50_000_000_000L
                            // Given one character in Lumbridge, one a step past the ditch (level 1), one at level 50, one
                            // in the Wilderness's dungeon, and one the game flags as in the Wilderness where it stands;
                            // a man in Lumbridge and a skeleton in the Wilderness
                            town.location = Location.create(3222, 3218, 0)
                            ditch.location = Location.create(3093, 3525, 0)
                            deep.location = Location.create(3200, 3920, 0)
                            cave.location = Location.create(3040, 10270, 0)
                            flag.location = Location.create(3230, 3230, 0)
                            flag.skullManager.isWilderness = true
                            val man = NPC.create(1, Location.create(3221, 3218, 0))
                            val skeleton = NPC.create(90, Location.create(3200, 3921, 0))
                            for (n in listOf(man, skeleton)) n.isActive = true
                            val all = listOf(town, ditch, deep, cave, flag)
                            LiveMap.tick(all, t0, npcs = listOf(man, skeleton))
                            LiveMap.tick(all, t0 + 600, npcs = listOf(man, skeleton))
                            // When the whole world is asked five minutes on
                            val d = at(t0 + 600 + LiveMap.DELAY_MS)
                            // Then only the one in Lumbridge is anywhere in it: rows, frames, roster and counts
                            assertEquals(listOf("wildtown"), (d["players"] as List<*>).map { (it as Map<*, *>)["n"] })
                            assertEquals(listOf("wildtown"), (d["roster"] as List<*>).map { (it as List<*>)[0] })
                            for (f in frames(d)) assertTrue(names(f, "e").all { it == "wildtown" })
                            assertEquals(1, (d["counts"] as Map<*, *>).values.sumOf { (it as Number).toInt() })
                            // and of the NPCs only the man in Lumbridge
                            assertEquals(1, frames(d).first().let { (it["n"] as List<*>).size })
                            assertEquals(3221L, ((frames(d).first()["n"] as List<*>)[0] as Map<*, *>)["x"])
                            val text = d.toString()
                            for (n in listOf("wildditch", "wilddeep", "wildcave", "wildflag")) assertFalse(n in text, "$n is not in the feed")
                            // And no panel for any of them
                            assertNotNull(LiveMap.player("wildtown", t0 + 600 + LiveMap.DELAY_MS))
                            for (n in listOf("wildditch", "wilddeep", "wildcave", "wildflag")) assertNull(LiveMap.player(n, t0 + 600 + LiveMap.DELAY_MS), n)
                            flag.skullManager.isWilderness = false
                        }
                    }
                }
            }
        }
    }

    @Test
    fun aCharacterWhoWalksIntoTheWildernessLeavesTheMapThere() {
        LiveMap.clear()
        TestUtils.getMockPlayer("wildwalker").use { p ->
            val t0 = 60_000_000_000L
            // Given a character south of the ditch, then a step north of it
            p.location = Location.create(3093, 3524, 0)
            LiveMap.tick(listOf(p), t0, npcs = emptyList())
            p.location = Location.create(3093, 3525, 0)
            LiveMap.tick(listOf(p), t0 + 600, npcs = emptyList())
            // When the map is asked once both are five minutes old
            val f = frames(at(t0 + 600 + LiveMap.DELAY_MS))
            // Then the first frame has them at the ditch's south side and the next says they left; the roster has nobody
            assertEquals(3524L, ((f.first()["e"] as List<*>)[0] as Map<*, *>)["y"])
            assertEquals(listOf("wildwalker"), f.last()["gone"])
            assertTrue(f.none { fr -> (fr["e"] as List<*>).any { (it as Map<*, *>)["y"] == 3525L } })
            assertEquals(emptyList<Any>(), at(t0 + 600 + LiveMap.DELAY_MS)["roster"])
            // and once a key has been kept since, no panel either
            LiveMap.tick(listOf(p), t0 + LiveMap.KEY_MS, npcs = emptyList())
            assertNull(LiveMap.player("wildwalker", t0 + LiveMap.KEY_MS + LiveMap.DELAY_MS))
        }
    }

    @Test
    fun aProjectileIntoOrOutOfTheWildernessIsHidden() {
        assertTrue(RooscapeMapHide.hidden(mapOf<String, Any?>("x" to 3093, "y" to 3530, "z" to 0, "toX" to 3093, "toY" to 3520)))
        assertTrue(RooscapeMapHide.hidden(mapOf<String, Any?>("x" to 3093, "y" to 3520, "z" to 0, "toX" to 3093, "toY" to 3530)))
        assertFalse(RooscapeMapHide.hidden(mapOf<String, Any?>("x" to 3222, "y" to 3218, "z" to 0, "toX" to 3225, "toY" to 3218)))
        assertFalse(RooscapeMapHide.hidden(mapOf<String, Any?>("x" to 3222, "y" to 3218, "z" to 0, "toX" to null, "toY" to null)))
    }
}
