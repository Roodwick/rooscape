import core.ServerConstants
import core.api.utils.Vector
import core.game.bots.RooscapeWalk
import core.game.world.map.Location
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

/**
 * Rooscape: a scripted bot's walk reaches a near goal, also one diagonal step away (the green dragon bots that stood
 * for good beside the Grand Exchange's underwall tunnel). Needs no game cache (the upstream check runs it).
 */
class RooscapeWalkTest {
    private val stuck = Location.create(3137, 3515, 0)
    private val tunnel = Location.create(3138, 3516, 0)

    /** What went wrong: upstream's aim for one diagonal step is the tile the bot already stands on. */
    @Test fun upstreamsAimForOneDiagonalStepIsTheBotsOwnTile() {
        val vec = Vector.betweenLocs(stuck, tunnel)
        val tiles = kotlin.math.min(kotlin.math.floor(vec.magnitude()).toInt(), ServerConstants.MAX_PATHFIND_DISTANCE - 1)
        assertEquals(stuck, stuck.transform(vec.normalized() * tiles))
    }

    @Test fun aNearGoalIsAimedAtAsItIs() {
        assertEquals(tunnel, RooscapeWalk.target(stuck, tunnel))
        for (dx in -3..3) for (dy in -3..3) {
            val goal = stuck.transform(dx, dy, 0)
            assertEquals(goal, RooscapeWalk.target(stuck, goal))
        }
    }

    @Test fun theBotsOwnPlaneIsKept() {
        val upstairs = Location.create(3200, 3200, 1)
        assertEquals(Location.create(3201, 3201, 1), RooscapeWalk.target(upstairs, Location.create(3201, 3201, 1)))
    }

    @Test fun aFarGoalIsStillApproachedAStepAtATime() {
        val far = Location.create(3137 + 200, 3515, 0)
        val aim = RooscapeWalk.target(stuck, far)
        assertEquals(3515, aim.y)
        assertEquals(ServerConstants.MAX_PATHFIND_DISTANCE - 1, aim.x - stuck.x)
        assertTrue(aim.x > stuck.x)
    }

    @Test fun scriptApiWalksThroughIt() {
        val api = File("src/main/core/game/bots/ScriptAPI.kt").readText()
        assertTrue(api.contains("val loc = RooscapeWalk.target(bot.location, loc)"), "ScriptAPI.walkToIterator no longer aims through RooscapeWalk.target")
    }
}
