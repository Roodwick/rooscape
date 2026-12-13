package platform.bots

import core.game.node.Node
import core.game.node.entity.Entity
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.world.GameWorld
import core.game.world.map.Location
import core.game.world.map.path.Pathfinder
import platform.bots.minigames.MinigameBot
import platform.bots.minigames.MinigameBots

/**
 * Rooscape: a bot only goes for what it can walk to, and a bot caught walking back and forth drops what it was after.
 *
 * Found 2026-12-13 (thread "Fix bots walking back and forth"): the bots chose their targets and spots by straight-line
 * distance and walked the real path. A Lumbridge resident training on goblins (WorldBots trip at 3247,3240) picked
 * the nearest monster it could beat, a duck swimming in the River Lum: it could never reach it, and as the duck swam
 * its nearest bank tile moved, so it walked up and down the bank for over a minute, again and again. A crowd bot's
 * spot was a tile inside the building beside it, and its idle steps into the building shuffled it against the wall.
 *
 * Three rules, for every scripted bot (the minigame and everyday-world bots, and upstream's bot scripts):
 * - [usable]: a target is one the bot can walk up to (a melee bot to beside it, a ranged or magic bot to within
 *   [SHOT] tiles) in at most [STEPS] steps, and one it has not given up on;
 * - [open]: a spot or idle step is one whose walk is not a detour (no farther than [DETOUR] steps more than the
 *   straight line), so a step beside a wall is never a walk round the building;
 * - [watch]: every [CHASE_CHECK] ticks, a fight's target the bot can no longer walk up to is given up; and once a tick, each bot's place is kept for [WINDOW] ticks; a bot that walked at least [MOVED] tiles in
 *   that time without leaving a box of [BOX] tiles, turning back at least [TURNS] times, is looping: its target is
 *   given up for [SKIP_TICKS] ticks and its walk and fight are stopped, so its brain chooses again.
 * [view] is the operator's look at what each bot is doing (/api/bots).
 */
object RooscapeReach {
    const val STEPS = 40
    const val SHOT = 7
    const val DETOUR = 4
    const val WINDOW = 50
    const val MOVED = 30
    const val BOX = 8
    const val TURNS = 4
    const val SKIP_TICKS = 300
    const val CHASE_CHECK = 5

    /** Loops caught since the world started, and targets given up (for /api/world). */
    @Volatile var loops = 0; private set
    @Volatile var skips = 0; private set

    private class Track { val xs = IntArray(WINDOW); val ys = IntArray(WINDOW); var n = 0; var z = -1; var lastLoop = -WINDOW }
    private val tracks = java.util.WeakHashMap<Player, Track>()
    private val skipped = java.util.WeakHashMap<Player, HashMap<Node, Int>>()
    private val lastLoopAt = java.util.WeakHashMap<Player, Location>()

    private fun cheb(a: Location, b: Location) = maxOf(Math.abs(a.x - b.x), Math.abs(a.y - b.y))

    /** True when a walk from [from] ends within [within] tiles of [to] on its plane, in at most [steps] steps. */
    @JvmStatic fun walks(from: Location, to: Location, within: Int, steps: Int): Boolean {
        if (from.z != to.z) return false
        if (cheb(from, to) <= within) return true
        val path = Pathfinder.find(from, to, true, Pathfinder.SMART)
        val end = path.points.peekLast() ?: return false
        return path.isSuccessful && path.points.size <= steps && cheb(Location(end.x, end.y, to.z), to) <= within
    }

    /** How near [p] must get to fight [target]: beside it in melee (a big monster's tiles counted), [SHOT] tiles otherwise. */
    private fun within(p: Player, target: Entity): Int {
        val size = (target as? NPC)?.size() ?: 1
        val melee = p.properties.combatPulse.style == CombatStyle.MELEE && p.properties.autocastSpell == null
        return (if (melee) 1 else SHOT) + (size - 1)
    }

    /** Whether [p] may go for [target]: not given up, and walkable to. */
    @JvmStatic fun usable(p: Player, target: Node): Boolean {
        if (skipped(p, target)) return false
        val within = if (target is Entity) within(p, target) else 1
        return walks(p.location, target.location, within, STEPS)
    }

    /** Whether a walk from [p] to [to] is no detour: it gets there, at most [DETOUR] steps longer than the straight line. */
    @JvmStatic fun open(p: Player, to: Location): Boolean = walks(p.location, to, 0, cheb(p.location, to) + DETOUR)

    /** The same from a place, for a spot chosen before the bot is near it (a crowd's spot from its centre). */
    @JvmStatic fun open(from: Location, to: Location, steps: Int): Boolean = walks(from, to, 0, steps)

    @JvmStatic fun skipped(p: Player, target: Node): Boolean {
        val m = skipped[p] ?: return false
        val until = m[target] ?: return false
        if (GameWorld.ticks < until) return true
        m.remove(target)
        return false
    }

    @JvmStatic fun skip(p: Player, target: Node) {
        skipped.getOrPut(p) { HashMap() }.also { m -> m.entries.removeIf { it.value <= GameWorld.ticks } }[target] = GameWorld.ticks + SKIP_TICKS
        skips++
    }

    /** True when the places kept for [p] (oldest first) show it looping. */
    @JvmStatic fun looping(xs: IntArray, ys: IntArray): Boolean {
        var moved = 0; var turns = 0; var px = 0; var py = 0
        for (i in 1 until xs.size) {
            val dx = xs[i] - xs[i - 1]; val dy = ys[i] - ys[i - 1]
            if (Math.abs(dx) > 3 || Math.abs(dy) > 3) return false // a teleport or a floor change: not a walk
            if (dx == 0 && dy == 0) continue
            moved += maxOf(Math.abs(dx), Math.abs(dy))
            if (px * dx + py * dy < 0) turns++
            px = dx; py = dy
        }
        val box = maxOf(xs.max() - xs.min(), ys.max() - ys.min())
        return moved >= MOVED && box <= BOX && turns >= TURNS
    }

    /**
     * Once a tick for each scripted bot: keeps its place, and when it is looping gives up its fight's target (an NPC, for
     * [SKIP_TICKS]) and stops its walk and fight. True when it acted. A bot the seat server drives is its policy's.
     */
    @JvmStatic fun watch(p: Player, bot: MinigameBot? = null): Boolean {
        if (platform.rl.Seats.driven(p)) return false
        val t = tracks.getOrPut(p) { Track() }
        val here = p.location
        if (here.z != t.z) { t.n = 0; t.z = here.z }
        if (t.n == WINDOW) { System.arraycopy(t.xs, 1, t.xs, 0, WINDOW - 1); System.arraycopy(t.ys, 1, t.ys, 0, WINDOW - 1); t.n-- }
        t.xs[t.n] = here.x; t.ys[t.n] = here.y; t.n++
        // a chase that can no longer get there (the monster swam off, walked behind a fence): given up at once
        val victim = p.properties.combatPulse.getVictim() as? NPC
        if (victim != null && p.properties.combatPulse.isAttacking && GameWorld.ticks % CHASE_CHECK == 0 && !walks(here, victim.location, within(p, victim), STEPS)) {
            skip(p, victim); p.properties.combatPulse.stop(); p.walkingQueue.reset()
            if (bot != null) bot.task = "gave up on ${victim.name} (no way to it)"
            return true
        }
        if (t.n < WINDOW || GameWorld.ticks - t.lastLoop < WINDOW || !looping(t.xs, t.ys)) return false
        t.lastLoop = GameWorld.ticks
        t.n = 0
        loops++
        lastLoopAt[p] = Location(here.x, here.y, here.z)
        (p.properties.combatPulse.getVictim() as? NPC)?.let { skip(p, it) }
        p.properties.combatPulse.stop()
        p.pulseManager.clear()
        p.walkingQueue.reset()
        if (bot != null) {
            platform.bots.minigames.Route.stop(bot)
            for (k in listOf("crowd:spot", "w:node")) (bot.memory.remove(k) as? Node)?.let { skip(p, it) }
            bot.task = "gave up (walking back and forth)"
        }
        return true
    }

    /**
     * /api/bots: each scripted bot within [r] tiles of `x,y` (`?near=x,y,r`), or the one named (`?name=`): its name,
     * controller, role, habit, task, place, spot, trip and leg, fight target, planner goal, the targets it has given up
     * and where it was last caught looping. Upstream's script bots give their script and its state.
     */
    fun view(q: Map<String, String>): List<Map<String, Any?>> {
        val name = q["name"]?.lowercase()?.replace(' ', '_')
        val near = q["near"]?.split(',')?.mapNotNull { it.trim().toIntOrNull() }
        fun wanted(p: Player): Boolean = when {
            name != null -> p.username.lowercase().replace(' ', '_') == name
            near != null && near.size >= 2 -> p.location.withinDistance(Location(near[0], near[1], p.location.z), near.getOrElse(2) { 15 })
            else -> false
        }
        fun common(p: Player) = linkedMapOf<String, Any?>(
            "name" to p.username, "at" to listOf(p.location.x, p.location.y, p.location.z),
            "target" to p.properties.combatPulse.getVictim()?.let { v -> "${(v as? Player)?.username ?: v.name} at ${v.location.x},${v.location.y}" },
            "givenUp" to (skipped[p]?.filterValues { it > GameWorld.ticks }?.keys?.map { "${it.name} at ${it.location.x},${it.location.y}" } ?: emptyList<String>()),
            "lastLoop" to lastLoopAt[p]?.let { listOf(it.x, it.y, it.z) })
        val out = ArrayList<Map<String, Any?>>()
        for (c in MinigameBots.controllers) for (b in c.bots.toList()) {
            if (!wanted(b.player)) continue
            out.add(common(b.player) + linkedMapOf(
                "controller" to c.key, "role" to b.profile.role, "habit" to b.memory["crowd:habit"]?.toString(), "task" to b.task,
                "spot" to (b.memory["crowd:spot"] as? Location)?.let { listOf(it.x, it.y, it.z) },
                "trip" to (b.memory["w:trip"] as? platform.bots.world.WorldBots.Trip)?.let { "${it.at.x},${it.at.y} r${it.radius}" },
                "leg" to b.memory["w:leg"], "goal" to (b.memory["route:goal"] as? Location)?.let { listOf(it.x, it.y, it.z) }))
        }
        for ((_, pulse) in core.game.bots.AIRepository.PulseRepository.toList()) {
            val s = pulse.botScript
            if (!wanted(s.bot)) continue
            val state = runCatching { s.javaClass.getMethod("getState").invoke(s)?.toString() }.getOrNull()
            out.add(common(s.bot) + linkedMapOf("script" to s.javaClass.simpleName, "state" to state))
        }
        return out
    }
}
