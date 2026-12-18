package content.minigame.dungeoneering

import core.api.addItemOrDrop
import core.api.inInventory
import core.api.removeItem
import core.game.node.entity.combat.BattleState
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.impl.Projectile
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.world.map.Location
import core.game.world.update.flag.context.Graphics
import java.util.Random

/**
 * Rooscape: Toddwick's third Dungeoneering fix pile (2026-12-18): the rooms that played wrong, set to the wiki's
 * Dungeoneering/Puzzles page, tip.it's puzzle guide and Toddwick's notes.
 *
 *  - Ghosts: "several ghosts" (wiki), ours three and one more for each party member, at most eight (Toddwick: 3 to 8 by
 *    party); half the health of Occult's ghosts, their magic harmless and their melee not (wiki); the ghost the spirit
 *    leaves when too slow heals (Toddwick; tip.it: "The ghost heals when the spirit transfers"); the spirit seen flying.
 *  - Coloured ferrets: a ferret two tiles from a player waits two ticks, then runs two tiles straight away from where
 *    they stood, round what blocks it west or east first, then south before north; stepped on or scared, it scatters
 *    two or three tiles; it settles on its own plate the moment it touches it, not only where its run ends.
 *  - Pondskaters: four, gathered in the pond's middle with the key's south-west, where only it yawns (the key on its
 *    tongue); they swim out to the edges and back about every 17 seconds; caught from two tiles away (wiki).
 *  - Lodestone power: a sphere for each jumper, moving only diagonally, a step at each of their moves; a stumble sends
 *    the jumper back to the start; the group gatestone carried when caught goes back to the start room (wiki).
 */
object RooscapeDgRooms {
    // ---- ghosts ----

    /** At most this many ghosts, whatever the party (Toddwick: "between 3 and 8"). */
    const val MOST_GHOSTS = 8

    /** Where a room of ghosts for a party of [party] stands them: the template's three, then [near] its middle for each member. */
    fun ghostSpots(three: List<Pair<Int, Int>>, party: Int, near: (Int, Int) -> Pair<Int, Int>): List<Pair<Int, Int>> {
        val spots = three.toMutableList()
        val want = minOf(three.size + maxOf(party, 1), MOST_GHOSTS)
        for (k in 0 until 50) { if (spots.size >= want) break; near(7, 8).let { if (it !in spots) spots += it } }
        while (spots.size < want) spots += near(7, 8) // a crowded room: two may share a tile
        return spots
    }

    /** Half the life points its kind has (wiki: "50% reduced health"). */
    fun halfLife(n: NPC) {
        val half = maxOf(1, n.skills.maximumLifepoints / 2)
        n.skills.setStaticLevel(Skills.HITPOINTS, half)
        n.skills.lifepoints = half
    }

    /** A ghost's hit: none by magic (wiki: "cannot damage the player with their magic attacks"), melee as it is. */
    fun ghostHit(state: BattleState, hit: Double): Double = if (state.style == CombatStyle.MAGIC) 0.0 else hit

    /** The ghost the spirit leaves for being too slow to kill heals to full. */
    fun spiritLeaves(g: NPC) { if (g.isActive && g.skills.lifepoints > 0) g.skills.lifepoints = g.skills.maximumLifepoints }

    /** The spirit flies from [from] to [to], and glows in it as it enters. */
    fun spiritFlies(from: NPC, to: NPC) {
        Projectile.create(from, to, Dg.spot(GhostsPuzzle.SPIRIT), 40, 40, 0, 60).send()
        to.graphics(Graphics(Dg.spot(GhostsPuzzle.SPIRIT), 0, 60))
    }

    // ---- coloured ferrets ----

    /** How near a player sets a ferret off, how long it waits, how far it runs. */
    const val FERRET_SIGHT = 2
    const val FERRET_WAIT = 2

    /** A ferret's watch: ticks left before it runs (0, none), and the tile of the player it saw last. */
    class Ferret { var wait = 0; var from: Pair<Int, Int>? = null; fun reset() { wait = 0; from = null } }

    /**
     * One tick of [f] at [at] with the room's [players]: the tile to run from once its wait is over, else null. The wait
     * starts when a player comes within two tiles, and follows them while it lasts; one who goes off ends it.
     */
    fun ferretTick(f: Ferret, at: Pair<Int, Int>, players: List<Pair<Int, Int>>): Pair<Int, Int>? {
        val near = players.filter { cheb(it, at) <= FERRET_SIGHT }.minByOrNull { cheb(it, at) }
        if (near == null) { f.reset(); return null }
        f.from = near
        if (f.wait == 0) { f.wait = FERRET_WAIT; return null }
        if (--f.wait > 0) return null
        return near.also { f.reset() }
    }

    /**
     * The [steps] tiles a ferret at [at] runs: straight away from [from] (diagonally from a diagonal), or a random way if
     * [from] is null; where that is blocked, west or east first, then south before north, never back toward [from].
     */
    fun ferretRun(at: Pair<Int, Int>, from: Pair<Int, Int>?, steps: Int, rnd: Random = Random(), free: (Pair<Int, Int>) -> Boolean): List<Pair<Int, Int>> {
        val ways = listOf(1 to 0, -1 to 0, 0 to 1, 0 to -1, 1 to 1, -1 to -1, 1 to -1, -1 to 1)
        val dir = if (from == null || from == at) ways[rnd.nextInt(ways.size)] else Integer.signum(at.first - from.first) to Integer.signum(at.second - from.second)
        val path = ArrayList<Pair<Int, Int>>()
        var t = at
        repeat(steps) {
            val tries = listOf(dir, -1 to 0, 1 to 0, 0 to -1, 0 to 1).distinct()
            val next = tries.map { (dx, dy) -> t.first + dx to t.second + dy }.firstOrNull { n ->
                free(n) && n !in path && n != at && (from == null || cheb(n, from) >= cheb(t, from))
            } ?: return path
            path += next; t = next
        }
        return path
    }

    private fun cheb(a: Pair<Int, Int>, b: Pair<Int, Int>) = maxOf(kotlin.math.abs(a.first - b.first), kotlin.math.abs(a.second - b.second))

    // ---- pondskaters ----

    /** Ticks of one gather-and-spread round (17 seconds, Toddwick's notes), the first [GATHER] of them gathered. */
    const val SKATE_CYCLE = 28
    const val GATHER = 8
    /** A pondskater is caught from two tiles away (wiki). */
    const val CATCH_RANGE = 2

    /** The pond's middle four tiles, south-west, south-east, north-west, north-east, from its [ledges] round it. */
    fun pondMiddle(ledges: List<Pair<Int, Int>>): List<Pair<Int, Int>> {
        val x = if (ledges.isEmpty()) 7 else kotlin.math.floor(ledges.map { it.first }.average() - 0.5).toInt()
        val y = if (ledges.isEmpty()) 7 else kotlin.math.floor(ledges.map { it.second }.average() - 0.5).toInt()
        return listOf(x to y, x + 1 to y, x to y + 1, x + 1 to y + 1)
    }

    // ---- lodestone power ----

    /** The stepping stones' grid in template tiles: columns 4 to 10, rows 3 to 9 (the gaps on its even squares). */
    val STONES_X = 4..10
    val STONES_Y = 3..9

    /** A jumper's sphere and the template tile it hovers over. */
    class Sphere(val npc: NPC, var at: Pair<Int, Int>)

    /** Where a sphere first comes for one landed at [at]: the far row, on a stone of the same colour as theirs. */
    fun sphereStart(at: Pair<Int, Int>): Pair<Int, Int> {
        val y = STONES_Y.last
        val x = if ((at.first + y) % 2 == (at.first + at.second) % 2) at.first else if (at.first + 1 <= STONES_X.last) at.first + 1 else at.first - 1
        return x to y
    }

    /** [s] takes one diagonal step toward [to] (the wiki: it "moves only diagonally"), staying over the stones. */
    fun sphereStep(s: Sphere, to: Pair<Int, Int>, tile: (Int, Int) -> Location) {
        val (x, y) = s.at
        fun way(d: Int, lo: Int, hi: Int, v: Int) = if (d != 0) Integer.signum(d) else if (v + 1 <= hi) 1 else -1
        var dx = way(to.first - x, STONES_X.first, STONES_X.last, x); var dy = way(to.second - y, STONES_Y.first, STONES_Y.last, y)
        if (x + dx !in STONES_X) dx = -dx
        if (y + dy !in STONES_Y) dy = -dy
        s.at = x + dx to y + dy
        s.npc.properties.teleportLocation = tile(s.at.first, s.at.second)
    }

    /** [p]'s group gatestone, if carried, back to the start room's floor. */
    fun dropGroupGatestone(p: Player, d: Dungeon) {
        if (!inInventory(p, DgSpellbook.GROUP_GATESTONE) || !removeItem(p, DgSpellbook.GROUP_GATESTONE)) return
        DungeonDrops.place(DgSpellbook.GROUP_GATESTONE, 1, d.home)
        core.api.sendMessage(p, "The group gatestone is torn from you, back to the start room.")
    }
}

/**
 * Rooscape: the floor's own rules of 2010 (Toddwick, 2026-12-18). The whole of a floor is multi-combat (the wiki's
 * Multicombat area page lists "The entirety of the dungeons of Daemonheim" among its former areas; a party fought its
 * bosses together, and their summoned helpers joined in). No toolbelt works on a floor: 2010 had none, and its tools are
 * carried. A fire lit steps its lighter away as on the surface (west, then south, east, north).
 */
object RooscapeDgFloor {
    /** Every region of [d]'s floor multi-combat; its release takes the zone off again (DynamicRegion.flagInactive). */
    @JvmStatic fun multi(d: Dungeon) = d.map.regions.forEach { if (!it.isMulticombat) it.toggleMulticombat() }

    /** No toolbelt stands in for a floor's tools (Supplies.beltCovers); the floor's zone shuts the belt out (Toolbelt.holds). */
    const val TOOLBELT = false

    /** [p], whose fire just caught, steps off it as the surface's firemaking does (Entity.moveStep: west, south, east, north). */
    @JvmStatic fun stepOff(p: Player) {
        core.api.unlock(p) // the tinderbox's lock (Provisions.light) is over as the fire catches
        p.moveStep()
    }
}
