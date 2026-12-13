package platform.live

import core.game.node.entity.player.Player
import core.game.world.map.Location
import core.game.world.map.zone.impl.WildernessZone

/**
 * Rooscape (local change, not upstream): the website's live map never shows anyone in the Wilderness. [LiveMap.tick]
 * leaves them out of each tick itself, so their place never reaches a frame, the roster (the list and the dots), the
 * counts, a key or a followed character's trail, and no answer of /api/map/players can carry it; /api/map/player answers
 * "not on the map" for them too. Everyone counts: people, bots and staff alike. Since the map plays every tick (NPCs,
 * hitsplats, chat, projectiles), the NPCs standing in the Wilderness and the projectiles that start or land there are
 * left out too, so a fight there shows nothing: no NPC hit by someone unseen, no spell flying from an empty tile.
 *
 * In the Wilderness is the game's own test: inside the Wilderness zone's borders (every level, above ground and the
 * Wilderness's dungeons, its safe halls too: WildernessZone.isInZone), or flagged by the game as there
 * (SkullManager.isWilderness: set on entering the zone, and by the places the game treats as Wilderness for fighting,
 * such as Bounty Hunter's craters and the PvP minigames). Either one hides.
 */
object RooscapeMapHide {
    @JvmStatic fun hidden(p: Player): Boolean = hidden(p.location) || p.skullManager.isWilderness

    @JvmStatic fun hidden(l: Location?): Boolean = l != null && WildernessZone.isInZone(l)

    /** A projectile as the map keeps it (LeagueReplays.shot): hidden where it starts or lands in the Wilderness. */
    @JvmStatic fun hidden(shot: Map<String, Any?>): Boolean {
        val z = shot["z"] as? Int ?: 0
        fun at(x: Any?, y: Any?) = x is Int && y is Int && hidden(Location.create(x, y, z))
        return at(shot["x"], shot["y"]) || at(shot["toX"], shot["toY"])
    }

    /** Whether [key] stands in [key0] (everyone's state at the newest key the delay allows): /api/map/player answers only
     *  for them. */
    internal fun onMap(key: String, key0: LiveMap.Key?): Boolean = key0 != null && key0.snaps.any { it.n == key && it.npc < 0 }
}
