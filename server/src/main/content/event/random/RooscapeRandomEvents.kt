package content.event.random

import core.api.*
import core.game.activity.Cutscene
import core.game.node.entity.player.Player
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.map.build.DynamicRegion
import core.game.world.map.zone.MapZone
import core.game.world.map.zone.ZoneBorders
import core.game.world.map.zone.ZoneRestriction
import org.rs09.consts.Items

/**
 * Rooscape: random events switched off on this server, each for a reason recorded here.
 *
 * STRANGE_BOX (2026-12-13, Toddwick): its window asks which shape holds which number, but the box's models
 * (3678-3680, 11031-11033) carry shapes only, no number anywhere, and upstream's FACES table is a guess
 * (RandomEvents.kt's open notes). A player can only guess, and a wrong guess multiplies the box. Off, the Mysterious
 * Old Man no longer hands it out, and a box a player already holds opens straight to a prize or drops away, and no
 * longer multiplies. To bring it back: take STRANGE_BOX out of OFF.
 *
 * WHERE RANDOM EVENTS NEVER COME (2026-12-13, Toddwick): not in a quest's places, where being taken away can break the
 * quest (the desert mining camp above all: a teleport out with Ana in her barrel jails the player and puts The Tourist
 * Trap back), and not in or close to a bank. [blocked] is asked before an event is rolled (AntiMacro.canSpawn); an
 * event already following a player who walks into a quest place or up to a bank leaves quietly, with no penalty
 * ([walkedInto], RandomEventNPC.tick). The rules:
 * - a quest's own area: every map zone written in quest code (content.quest), Java/Kotlin zones and MapAreas alike,
 *   so a quest upstream adds later is covered with no change here; less [NOT_QUEST_PLACES];
 * - [PLACES], named here by hand (the desert mining camp, above and below ground, with a margin);
 * - an instanced area (a dynamic region), a zone that forbids teleports, a cutscene (spawning only);
 * - within [BANK_DISTANCE] tiles of a bank booth, bank chest, deposit box or banker, on the same floor.
 */
object RooscapeRandomEvents {
    /** By name, not by entry: RandomEvents' own setup reads this, so it must not need RandomEvents to be set up first. */
    @JvmField val OFF: Set<String> = setOf("STRANGE_BOX")

    fun off(event: RandomEvents) = event.name in OFF

    fun strangeBoxOff() = "STRANGE_BOX" in OFF

    /** A box held from before: one goes, and its prize comes, as for a right answer, with no puzzle. */
    fun openStrangeBox(player: Player) {
        if (!removeItem(player, Items.STRANGE_BOX_3062)) return
        val prize = StrangeBox.LOOT.roll(player).firstOrNull()
        if (prize == null) {
            sendMessage(player, "The box falls apart in your hands.")
            return
        }
        addItemOrDrop(player, prize.id, prize.amount)
        sendItemDialogue(player, prize.id, "The box falls open, leaving you with ${if (prize.id == Items.COINS_995) "${prize.amount} coins" else "a ${getItemName(prize.id).lowercase()}"}.")
    }

    /** A box held from before, dropped: it is gone, and no other appears. */
    fun dropStrangeBox(player: Player) {
        if (removeItem(player, Items.STRANGE_BOX_3062)) sendMessage(player, "The box crumbles to dust.")
    }

    // ---- Where random events never come ----

    /** Tiles from a bank booth, bank chest, deposit box or banker inside which no random event comes. */
    const val BANK_DISTANCE = 8

    class Place(val name: String, val borders: ZoneBorders)

    /** Quest places named by hand, beside the quest code's own zones. Add a place here to keep random events out. */
    @JvmField val PLACES: List<Place> = listOf(
        Place("Desert mining camp, The Tourist Trap (the camp and its gate, 4 tiles round)", ZoneBorders(3270, 3010, 3309, 3045)),
        Place("Desert mining camp's mine, The Tourist Trap", ZoneBorders(3260, 9408, 3331, 9472)),
    )

    /** Zones in quest code that are no quest's place (by zone name): random events come there as anywhere. */
    @JvmField val NOT_QUEST_PLACES: Set<String> = setOf(
        "DMC Zone", // Dwarf Cannon's list of places a cannon may not stand (Dwarven Mine, Entrana, KBD...), not a quest place
        "EnlightenedJourneyListenersMapArea", // all of Taverley; leaving it only remembers that Auguste's balloon moved
    )

    /** The simple names of the MapArea classes in quest code: their zones are named simpleName + "MapArea". */
    @Volatile private var questAreas: Set<String> = emptySet()

    /** Reads which MapAreas are quests' (at startup: the classpath scan of startup is closed by then). */
    @JvmStatic fun learnQuestAreas() {
        io.github.classgraph.ClassGraph().enableClassInfo().acceptPackages("content.quest").scan().use { scan ->
            questAreas = scan.getClassesImplementing("core.api.MapArea").map { it.simpleName + "MapArea" }.toSet()
        }
    }

    /** [zone] is a quest's own place. */
    @JvmStatic fun questPlace(zone: MapZone): Boolean {
        val name = zone.name ?: return false
        if (name in NOT_QUEST_PLACES) return false
        return zone.javaClass.name.startsWith("content.quest.") || name in questAreas
    }

    /** No random event may start for [player] where they stand now. */
    @JvmStatic fun blocked(player: Player): Boolean {
        if (player.location.region is DynamicRegion) return true // an instance: taken out, it is gone
        if (player.zoneMonitor.isRestricted(ZoneRestriction.TELEPORT)) return true
        if (getAttribute<Any?>(player, Cutscene.ATTRIBUTE_CUTSCENE, null) != null) return true
        return walkedInto(player)
    }

    /** [player] stands in a quest place or near a bank: an event following them leaves. Not instances or teleport-free
     *  zones: the instanced random events (the maze, the drill demon...) are both. */
    @JvmStatic fun walkedInto(player: Player): Boolean {
        val l = player.location
        if (PLACES.any { it.borders.insideBorder(l) }) return true
        if (player.zoneMonitor.zones.any { questPlace(it.zone) }) return true
        return nearBank(l)
    }

    /** A bank booth, bank chest, deposit box or banker within [BANK_DISTANCE] tiles of [l], on its floor. Reads only
     *  regions already loaded (the player's own are). */
    @JvmStatic fun nearBank(l: Location, distance: Int = BANK_DISTANCE): Boolean {
        for (x in l.x - distance..l.x + distance) for (y in l.y - distance..l.y + distance) {
            val chunk = RegionManager.peekRegionChunk(Location(x, y, l.z)) ?: continue
            for (obj in chunk.getObjects(x and 7, y and 7)) if (obj != null && bankScenery(obj.definition)) return true
        }
        return RegionManager.getLocalNPCs(l, distance).any { it.location.z == l.z && it.definition?.hasAction("bank") == true }
    }

    private fun bankScenery(def: core.cache.def.impl.SceneryDefinition?): Boolean {
        if (def == null || !def.hasActions()) return false // a booth with no options is scenery only (closed booths)
        val name = def.name?.lowercase() ?: return false
        return "bank booth" in name || "bank chest" in name || "deposit box" in name || def.hasAction("bank") || def.hasAction("use-quickly")
    }
}

/** Rooscape: learns at startup which MapAreas are quests' ([RooscapeRandomEvents.learnQuestAreas]). */
class RooscapeRandomEventPlaces : StartupListener {
    override fun startup() = RooscapeRandomEvents.learnQuestAreas()
}
