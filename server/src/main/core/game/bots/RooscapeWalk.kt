package core.game.bots

import core.ServerConstants
import core.api.utils.Vector
import core.game.world.map.Location

/**
 * Rooscape: a scripted bot's walk ([ScriptAPI.walkTo]) reaches a goal that is near, also one diagonal step away.
 *
 * Found 2026-12-13 (bot health check): six green dragon bots stood for good on one tile beside the Grand Exchange's
 * underwall tunnel (3137, 3515), each walking every tick to the tunnel's start tile (3138, 3516). Upstream's walk aims
 * at `here + floor(unit vector * whole tiles)`: for one diagonal step that is floor(0.707) = 0 on both axes, so the bot
 * walks to the tile it stands on and never arrives. The same happens to any goal a step or two away up and to the right.
 * A goal within the pathfinder's reach is now walked to as it is, on the bot's own plane; a far one keeps
 * upstream's step along the line towards it.
 */
object RooscapeWalk {
    /** Where a walk from [from] towards [to] should aim this time. */
    @JvmStatic fun target(from: Location, to: Location): Location {
        val vec = Vector.betweenLocs(from, to)
        if (vec.magnitude() < ServerConstants.MAX_PATHFIND_DISTANCE - 1) return Location.create(to.x, to.y, from.z)
        val tiles = kotlin.math.min(kotlin.math.floor(vec.magnitude()).toInt(), ServerConstants.MAX_PATHFIND_DISTANCE - 1)
        return from.transform(vec.normalized() * tiles)
    }
}
