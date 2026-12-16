package content.event.random

import core.game.world.map.Location
import core.tools.RandomFunction

/**
 * Rooscape: Molly's rooms as the map has them (region 7504, read from the game cache 2026-12-15).
 *
 * Molly's room is x 1859-1864, y 5134-5139. Its door (14982) stands on the room's own last tile, (1864, 5137), on that
 * tile's east edge, so a player who walks up to it from Molly stands on x 1864. Upstream counted only x 1863 and less
 * as Molly's side: the door then took the player for someone coming back from the pen and Molly said "You need to
 * finish grabbing my twin before you come back through!", and nobody could reach the claw.
 *
 * The hall beyond is x 1865-1875, y 5123-5139: the control panel's half north of the fence (y 5134 and up), the pen
 * south of it, and the cage in the pen's south-west corner (x 1865-1867, y 5123-5125, walls 14979). Upstream put the
 * caught twin on (1873, 5137), beside the panel, and let a suspect start inside the cage.
 */
object RooscapeEvilTwin {
    /** The last tile of Molly's room; the door is on its east edge. */
    const val ROOM_LAST_X = 1864

    /** The middle of the cage. */
    @JvmField val CAGE: Location = Location.create(1866, 5124, 0)

    /** A player's copy of the rooms keeps each tile's place inside the region, so the low six bits tell the side. */
    @JvmStatic fun mollySide(x: Int): Boolean = (x and 63) <= (ROOM_LAST_X and 63)

    @JvmStatic fun inCage(x: Int, y: Int): Boolean = x in 1865..1867 && y in 5123..5125

    /** A tile of the pen for a suspect to start on, never inside the cage. */
    @JvmStatic fun penTile(sw: Location, ne: Location): Location {
        repeat(50) {
            val x = RandomFunction.random(sw.x, ne.x + 1)
            val y = RandomFunction.random(sw.y, ne.y + 1)
            if (!inCage(x, y)) return Location.create(x, y, 0)
        }
        return Location.create(ne.x, ne.y, 0)
    }
}
