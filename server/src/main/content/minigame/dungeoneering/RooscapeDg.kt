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

    /** One member's share of the start room: a set of each combat style's first tier, as names and counts. */
    val TABLE_SET: List<Pair<String, Int>> = listOf("full helm", "platebody", "platelegs", "kiteshield", "warhammer", "longsword").map { "${Supplies.METALS[0]} $it" to 1 } +
        listOf("coif", "body", "chaps").map { "${Supplies.LEATHERS[0]} $it" to 1 } + listOf("${Supplies.WOODS[0]} shortbow" to 1, "${Supplies.METALS[0]} arrows" to 150) +
        listOf("hood", "robe top", "robe bottom").map { "${Supplies.CLOTHS[0]} $it" to 1 } +
        listOf("${Supplies.WOODS[0]} staff" to 1, "Air rune" to 150, "Mind rune" to 100, "Water rune" to 60, "Earth rune" to 60, "Fire rune" to 60)

    /** What the start room holds for a party of [party], at every complexity: a set of each style a member. */
    @JvmStatic fun table(party: Int): List<Pair<String, Int>> = (1..party.coerceIn(1, 5)).flatMap { TABLE_SET }

    /** Lays [d]'s start room's [table] on the open tiles nearest its middle, one stack a tile, the middle itself left clear. */
    @JvmStatic fun lay(d: Dungeon) {
        // each kind on a tile of its own, every member's of it together there
        val kinds = table(d.players.size).groupBy({ it.first }, { it.second }).mapNotNull { (n, cs) -> Supplies.byName[n]?.let { it to cs } }
        val tiles = (1..14).flatMap { x -> (1..14).map { y -> x to y } }.filter { it != 7 to 7 }
            .sortedBy { (x, y) -> (x - 7) * (x - 7) + (y - 7) * (y - 7) }.map { (x, y) -> d.map.tile(d.layout.start, x, y) }
            .filter { !Bosses.blocked(it) }
        kinds.forEachIndexed { i, (id, counts) -> tiles.getOrNull(i)?.let { t -> counts.forEach { c -> DungeonDrops.place(id, c, t) } } }
    }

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
