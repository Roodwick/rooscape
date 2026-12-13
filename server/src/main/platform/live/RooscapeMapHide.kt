package platform.live

import core.game.node.entity.player.Player
import core.game.world.map.Location
import core.game.world.map.zone.impl.WildernessZone

/**
 * Rooscape (local change, not upstream): the website's live map never shows anyone in the Wilderness. [LiveMap.tick]
 * leaves them out of the sample itself, so their place never reaches a frame, the roster (the list and the dots), the
 * counts or a followed character's trail, and no answer of /api/map/players can carry it; /api/map/player answers
 * "not on the map" for them too. Everyone counts: people, bots and staff alike.
 *
 * In the Wilderness is the game's own test: inside the Wilderness zone's borders (every level, above ground and the
 * Wilderness's dungeons, its safe halls too: WildernessZone.isInZone), or flagged by the game as there
 * (SkullManager.isWilderness: set on entering the zone, and by the places the game treats as Wilderness for fighting,
 * such as Bounty Hunter's craters and the PvP minigames). Either one hides.
 */
object RooscapeMapHide {
    @JvmStatic fun hidden(p: Player): Boolean = hidden(p.location) || p.skullManager.isWilderness

    @JvmStatic fun hidden(l: Location?): Boolean = l != null && WildernessZone.isInZone(l)

    /** Whether [key] stands in [frame] (the newest frame /api/map/players serves): /api/map/player answers only for them. */
    internal fun onMap(key: String, frame: LiveMap.Frame?): Boolean =
        frame != null && (frame.rows.any { it.key == key } || frame.rest.any { it.key == key })
}
