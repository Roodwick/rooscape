package content.minigame.dungeoneering

import core.api.addDialogueAction
import core.api.sendDialogueOptions
import core.game.node.entity.Entity
import core.game.node.entity.player.Player
import core.game.system.task.Pulse
import core.game.world.GameWorld
import core.game.world.map.Location
import core.game.world.map.RegionManager

/**
 * Rooscape: two of Daemonheim's rules that upstream's code states and then does not reach (found 2026-12-16).
 *
 * A floor's monster fights only who stands in its own room (DungeonMonster.canSelectTarget), but the engine's
 * aggression asks its AggressiveBehavior, which never asked the monster: one beside a door picked a player in the
 * next room every tick, and a ranged or magic one hit them through the door before its own tick called the fight
 * off. The shadow silk hood's hiding went unasked the same way.
 *
 * The boss's ladder rises in the room's Strange wall and is the same model (601's locs 49695 and 49696). The
 * templates turn that wall a half turn from the way a door on the same side is turned (north wall: 3, a door
 * there: 1), and the ladder took the door's turn, so it stood back to front.
 *
 * And from the puzzle review of the same day: a chatbox menu holds two to five choices and opens nothing for any
 * other count, so the poltergeist room's six herbs could never be picked ([choose] pages them). A block of the
 * coloured recess room stands on its new tile only after its step, so a last push onto its recess left the room
 * unsolved ([later] has it look again), and the ring's Quick-switch showed nothing with one other class to switch
 * to (KinshipClasses).
 *
 * And from Toddwick's floor of 2026-12-17: a room picked any of its theme's kinds and then the kind's definition
 * nearest the room's level, or its lowest when every one is above it, so a floor made for level 8 met a frost dragon
 * of 84, the lowest 601 has, as its guardian ([fitting] keeps a room to the kinds that come at its level).
 *
 * And the same evening: a room built from its template kept the template's blocked tiles but not its floor (the
 * chunk flags' landscape, which only the map's terrain sets), so the engine took nearly every tile of a floor for
 * one with nothing under it, as a table: a drop was taken from the tile beside it with a reach, and code that asks
 * for a free tile (RegionManager.isClipped, isTeleportPermitted) found few or none, so a reborn mage raised no
 * warriors and some bosses' moves had nowhere to land ([ground] copies the floor).
 *
 * And Toddwick's ask of 2026-12-17 to make it as it was: "A party with one person will encounter a maximum of three
 * monsters in a room. This number is increased by one for each additional party member" (the wiki's
 * Dungeoneering/Monsters); every room allowed four whoever came ([mostInRoom]).
 *
 * And Toddwick's of the same evening: a thrower troll's axe, thrown as they walked out through its room's door, hit
 * them on the other side, and auto retaliate set them on the troll in the room behind them, a fight the monster's own
 * rule calls off (DungeonMonster.isAttackable: fought only from its room), so they walked at the wall for it
 * ([retaliates] lets the hit land but starts no fight beyond the door).
 *
 * And the gluttonous behemoth, the same evening: it stopped its fight to walk to its carcass and eat, but each hit on it
 * set it fighting back (an npc always retaliates), so it shook between the carcass and its attacker and kept swinging
 * as it ate ([feeding] keeps it at its meal till it stops).
 *
 * And a hydra's spit started high above its head: 601's model of it (spot 1488, model 31470) stands 30 to 95 units
 * off the ground already, and the config gave no start height, so it took the usual 42 (data/configs/npc_configs.json
 * now gives floors' hydras 0; guard RooscapeDgHydraTest).
 *
 * And a floor's kit put on all it could, so at complexity 3 (armour but no weapon) the pickaxe went into the weapon
 * slot; the pages give the kit to the pack, and Rooscape wears its armour and weapon only ([worn]).
 *
 * And Toddwick's choice of 2026-12-17: the start room lays a set of every combat style's first-tier gear for each
 * member at every complexity, armour and a weapon each, to pick from, and the kit in the pack keeps only food and
 * tools. The pages gave every style's gear at complexities 1 and 2 (RuneHQ, 2011.rs, tip.it), armour alone at 3, and
 * from 4 "a small selection" on the start room's tables; Rooscape gives the same basic set at every one ([table], [lay]).
 *
 * And Toddwick's check of monster levels the same evening: a floor's level was the party's best combat level capped at
 * 10 + 3 a floor, so a level 39 met level 7 to 10 monsters on floor 2 and a level 100 met level 5 to 8 on floor 1, where
 * the wiki (Dungeoneering/Monsters) has "on complexity 1, a level 100 player rarely meets monsters above about level
 * 60, especially on early floors", and a lone monster of level 100 for a level 95 player. [monsterLevel] follows the
 * party's level, with the floor's size and depth adding a little, as the page has it.
 *
 * And the Smuggler's Value: the shop window's value check asked ItemDefinition.hasShopCurrencyValue, which knows coins,
 * tokkul and tickets but not rusty coins, so he said "This shop will not buy that item." of everything, though he buys
 * (Shops.kt now asks Smuggler.pays for him, as Shop.getSellPrice does).
 * And what he is sold went into whichever of his tabs stood open (a pickaxe among the ores); it now goes into the tab it
 * belongs in (Smuggler.tabFor, one marked line in Shop.sell), as a shop of this world keeps what it is sold in its grid.
 */
object RooscapeDg {
    /** Whether [monster] itself would pick [target]: the monster's own rule, asked where the engine picks a target. */
    @JvmStatic fun sees(monster: Entity, target: Entity): Boolean = monster.canSelectTarget(target)

    /** Whether [victim], hit by [attacker], fights back: not at a floor's monster it could not fight from where it stands. */
    @JvmStatic fun retaliates(victim: Entity, attacker: Entity?): Boolean = attacker !is DungeonMonster || attacker.isAttackable(victim, victim.getSwingHandler(false).type, false)

    /** [npc] eats ([on]) and so does not fight back, or has stopped and does again. */
    @JvmStatic fun feeding(npc: Entity, on: Boolean) { npc.properties.isRetaliating = !on }

    /** Whether the kit's [name] is put on as it is given: armour and weapons, not the floor's tools. */
    @JvmStatic fun worn(name: String): Boolean = TOOLS.none { name.endsWith(it) }
    private val TOOLS = listOf("hatchet", "pickaxe", "Hammer", "Tinderbox")

    /** Lays [d]'s start room's tables (RooscapeDgStart, Toddwick's rules of 2026-12-17). */
    @JvmStatic fun lay(d: Dungeon) = RooscapeDgStart.lay(d)

    /** Whether [p] is alive, not dying and not on the way out of the room (a death's wake-up teleport is set): a hit
     *  queued on one dying, or one woken but not yet moved, lands after they wake at the start room. */
    @JvmStatic fun breathes(p: core.game.node.entity.player.Player): Boolean =
        p.isActive && p.skills.lifepoints > 0 && !core.game.node.entity.combat.DeathTask.isDead(p) && p.properties.teleportLocation == null

    /**
     * The bound copies of Daemonheim's elemental staves ("Water staff (b)", 601's 16163-16170, ours + 1400), by the rune
     * each is endless of, as their unbound staves are (DgSpellbook.STAVES): a staff bound to the player is the same staff.
     */
    val BOUND_STAVES = mapOf(19180 to intArrayOf(17569, 17570), 19181 to intArrayOf(17563, 17564), 19182 to intArrayOf(17565, 17566), 19183 to intArrayOf(17567, 17568))

    /** Whether [weapon] is a bound staff endless of [rune]. */
    @JvmStatic fun boundStaff(rune: Int, weapon: Int): Boolean = BOUND_STAVES[rune]?.contains(weapon) == true

    /**
     * The statue bridge laid out across its gap, by theme (Theme.ordinal): Frozen's and Warped's bridges are 634's, held in
     * a pose that stacks the bridge at the near edge, and the cache tool's twin of each (server/tools/cache/src/
     * RooscapeStillBridges.kt, keep the ids in step) is the bridge out and walkable. The other themes' bridges hold no pose.
     */
    val STILL_BRIDGES = mapOf(Theme.FROZEN.ordinal to 65399, Theme.WARPED.ordinal to 65398)

    /** Our loc that statue bridge [bridge] becomes once slid out, or null for one already drawn out. */
    @JvmStatic fun stillBridge(bridge: Int): Int? = STILL_BRIDGES[Dg.themeOf(bridge)]

    /**
     * Where the [n]th key (from 0) of a room lies, [first] being the room's key tile: the first there, each further one
     * on an open tile of its own close by in the same room, so keys never lie stacked (wiki Dungeoneering/Rooms: a room
     * holds one or two keys).
     */
    @JvmStatic fun keySpot(d: Dungeon, room: Int, first: Location, n: Int): Location {
        if (n == 0) return first
        return KEY_STEPS.map { (dx, dy) -> first.transform(dx * n, dy * n, 0) }
            .firstOrNull { d.map.roomAt(it) == room && !Bosses.blocked(it) && RegionManager.isTeleportPermitted(it) } ?: first
    }
    private val KEY_STEPS = listOf(1 to 0, -1 to 0, 0 to 1, 0 to -1, 1 to 1, -1 to -1, 1 to -1, -1 to 1)

    /**
     * The most keys a room is picked for while another room the party reaches first has room (the wiki's one or two).
     * When every such room holds two, a third goes in one of them anyway: the floor keeps all its key doors (upstream's
     * DungeonLayoutTest counts them), and the keys lie apart (keySpot). On 900 test floors that left 60 with a room of
     * three, where without the rule 228 had three or more.
     */
    const val KEYS_IN_A_ROOM = 2

    /** Of [ok] rooms, those with fewer than [KEYS_IN_A_ROOM] of [doors]' keys, or all of [ok] if none has. */
    @JvmStatic fun keyRooms(ok: List<Int>, doors: Collection<Door>): List<Int> =
        ok.filter { r -> doors.count { it is Door.Key && it.keyRoom == r } < KEYS_IN_A_ROOM }.ifEmpty { ok }

    /**
     * A floor's monster level for a party whose best combat level is [best]: upstream's factors for the size the dungeon is
     * set for (60% for one, 8% more a player) and complexity (70% at 1, 6% more a step), times the floor's depth (95% on
     * floor 1 to 120% on 60) and size (small 100%, medium 105%, large 110%). Hard mode asks it for a level 138 party of
     * five at complexity 6: the floor's most.
     */
    @JvmStatic fun monsterLevel(best: Int, s: DungeonSettings): Int {
        val b = minOf(best, 138)
        val depth = 0.95 + 0.25 * (s.floor.coerceIn(1, 60) - 1) / 59
        val size = when (s.size) { DungeonSize.SMALL -> 1.0; DungeonSize.MEDIUM -> 1.05; DungeonSize.LARGE -> 1.1 }
        return (b * (0.52 + 0.08 * s.difficulty) * (0.64 + 0.06 * s.complexity) * depth * size).toInt().coerceAtLeast(1)
    }

    /** The ladder's rotation in the wall on [side] of the boss room: the Strange wall's, a half turn from a door's. */
    @JvmStatic fun ladderRotation(side: Side): Int = (side.ordinal + 3) and 3

    const val MORE = "More..."

    /** The choices of [labels] a menu shows from [from] on: all that are left when five or fewer, else four and [MORE]. */
    @JvmStatic fun page(labels: List<String>, from: Int): List<String> =
        if (labels.size - from <= 5) labels.drop(from) else labels.subList(from, from + 4) + MORE

    /** Which of [labels] the [i]th choice of the page from [from] picks, -1 for [MORE] (the next page starts four on), or null for none. */
    @JvmStatic fun picked(labels: List<String>, from: Int, i: Int): Int? = when {
        i !in page(labels, from).indices -> null
        labels.size - from > 5 && i == 4 -> -1
        else -> from + i
    }

    /** Asks [p] to pick one of [labels] in chatbox menus of five lines at most; [then] gets its index. One label is picked unasked. */
    fun choose(p: Player, title: String, labels: List<String>, from: Int = 0, then: (Int) -> Unit) {
        val page = page(labels, from)
        if (page.isEmpty()) return
        if (page.size == 1) { then(from); return }
        sendDialogueOptions(p, title, *page.toTypedArray())
        addDialogueAction(p) { _, button ->
            when (val i = picked(labels, from, button - 2)) {
                null -> {}
                -1 -> choose(p, title, labels, from + 4, then)
                else -> then(i)
            }
        }
    }

    /**
     * Runs [task] once, [ticks] ticks on, as the world's own task: a task given to an npc (runTask) takes the place of
     * the one it already has, and a pushed block's is the one that shuts its new tile.
     */
    fun later(ticks: Int, task: () -> Unit) {
        GameWorld.Pulser.submit(object : Pulse(ticks) { override fun pulse(): Boolean { task(); return true } })
    }

    /**
     * Of a room's kinds [names], those whose weakest definition ([lowest], its combat level) is at most [level]; all of
     * [names] if none is (a room is never left empty for it).
     */
    @JvmStatic fun fitting(names: List<String>, level: Int, lowest: (String) -> Int?): List<String> =
        names.filter { n -> lowest(n)?.let { it <= level } == true }.ifEmpty { names }

    /** Marks [l] as floor (its chunk's landscape flag), as the map's terrain marks the tiles it gives a floor. */
    @JvmStatic fun ground(l: Location) {
        RegionManager.getRegionChunk(l).flags.landscape[l.chunkOffsetX][l.chunkOffsetY] = true
    }

    /** The most monsters a room holds for a party of [party]: three alone, one more a member (five at most). */
    @JvmStatic fun mostInRoom(party: Int): Int = 2 + party.coerceIn(1, 5)
}
