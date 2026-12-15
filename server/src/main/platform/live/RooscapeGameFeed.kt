package platform.live

import content.data.Quests
import core.api.Event
import core.api.LoginListener
import core.api.LogoutListener
import core.api.TickListener
import core.game.event.EventHook
import core.game.event.XPGainEvent
import core.game.node.entity.Entity
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.world.GameWorld
import core.game.world.map.zone.ZoneType
import core.game.world.repository.Repository
import org.json.simple.JSONValue
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * Rooscape (local change, not upstream): what people do in the world, written down for the Discord channel "game-feed".
 *
 * One line of JSON for each thing that happens to a person goes to data/logs/live/gamefeed.jsonl: a level gained, a
 * million of experience passed (in a skill, and over all skills), a quest finished (with the quest points it brings the
 * player to and whether that was the last quest), a death (who or what killed, and whether it was a safe one), and each
 * item an NPC dropped for them or another source handed them (the collection log's sources: the Barrows chest, clue
 * caskets, minigame rewards). The world decides nothing about what is worth telling and never talks to Discord: the
 * host's deploy/rooscape/gamefeed.py reads the file, keeps the lines its rules name (every fifth level, the drops on
 * its lists) and posts them, so the rules change without a restart and Discord being slow or away never touches a tick.
 *
 * Only people are written: no bot, no trained fighter, nobody in a task's kit ([counts]). Levels and experience come
 * from the engine's own XP event, quests from a look at each person's quest stages every [EVERY] ticks (as
 * Progress looks), deaths and drops from one marked line each in Player.finalizeDeath, NPCDropTables.drop and
 * CollectionLog.obtain. Lines are written off the game thread; the file is renamed to gamefeed.1.jsonl at [MAX_BYTES].
 */
class RooscapeGameFeed : LoginListener, LogoutListener, TickListener {
    override fun login(player: Player) {
        if (player.isArtificial) return
        seen[player.username] = Seen(player)
        player.hook(Event.XpGained, xpHook)
    }

    override fun logout(player: Player) {
        seen.remove(player.username)
    }

    override fun tick() {
        val slot = GameWorld.ticks % EVERY
        for (p in Repository.players) if (p != null && p.isActive && !p.isArtificial && p.index % EVERY == slot) quests(p)
    }

    /** What a person had when last looked at: levels, experience and quest stages. */
    class Seen(p: Player) {
        val levels = IntArray(Skills.NUM_SKILLS) { p.skills.getStaticLevel(it) }
        val xp = DoubleArray(Skills.NUM_SKILLS) { p.skills.getExperience(it) }
        var stages: IntArray = Progress.stages(p)
    }

    companion object {
        private const val EVERY = 10
        const val MILLION = 1_000_000L
        private const val MAX_BYTES = 8L shl 20
        private val seen = ConcurrentHashMap<String, Seen>()
        @JvmField var file = File("data/logs/live/gamefeed.jsonl")
        /** A test's reader of every line, in place of the file. */
        @JvmField var tap: ((Map<String, Any?>) -> Unit)? = null
        private val writer: ExecutorService = Executors.newSingleThreadExecutor { r -> Thread(r, "rooscape-gamefeed").apply { isDaemon = true } }
        /** The NPC drops of this tick, by player and item: CollectionLog.obtain is told of the same items right after. */
        private val dropped = HashSet<Long>()
        private var droppedAt = -1

        /** Whether [p] is a person playing their own character: no bot, no trained fighter, nobody in a task's kit. */
        @JvmStatic fun counts(p: Player?): Boolean =
            p != null && !p.isArtificial && Actor.of(p) == Actor.PERSON && !platform.rl.Duel.arenaCharacter(p) && !platform.rl.Seat.seated(p)

        private val xpHook = object : EventHook<XPGainEvent> {
            override fun process(entity: Entity, event: XPGainEvent) {
                try { gained(entity as? Player ?: return, event.skillId) } catch (e: Exception) { e.printStackTrace() }
            }
        }

        /** The millions in [xp]: 13,034,431 is 13. */
        @JvmStatic fun millions(xp: Double): Long = (xp / MILLION).toLong()

        /** [p] gained experience in [skill]: a line for a level gained and for each million passed, against the last look. */
        @JvmStatic fun gained(p: Player, skill: Int) {
            val was = seen[p.username] ?: return
            val level = p.skills.getStaticLevel(skill)
            val xp = p.skills.getExperience(skill)
            val fromLevel = was.levels[skill]
            val fromXp = was.xp[skill]
            was.levels[skill] = level
            was.xp[skill] = xp
            if (!counts(p) || !p.getAttribute("tutorial:complete", false)) return
            val name = Skills.SKILL_NAME[skill]
            if (level > fromLevel) {
                val total = p.skills.totalLevel
                write(p, "level", "skill" to name, "from" to fromLevel, "level" to level, "total" to total, "totalFrom" to total - (level - fromLevel),
                    "combat" to p.properties.currentCombatLevel, "maxed" to (0 until Skills.NUM_SKILLS).all { p.skills.getStaticLevel(it) >= 99 })
            }
            if (millions(xp) > millions(fromXp)) write(p, "xp", "skill" to name, "from" to fromXp.toLong(), "xp" to xp.toLong())
            val all = was.xp.sum()
            if (millions(all) > millions(all - (xp - fromXp))) write(p, "totalxp", "from" to (all - (xp - fromXp)).toLong(), "xp" to all.toLong())
        }

        /** [p]'s quest stages against the last look: a line for each quest that is now complete. */
        @JvmStatic fun quests(p: Player) {
            val was = seen[p.username] ?: return
            val now = Progress.stages(p)
            val before = was.stages
            was.stages = now
            if (!counts(p)) return
            val qs = Quests.values()
            for (i in now.indices) if (now[i] >= 100 && before[i] < 100) {
                val repo = p.questRepository
                write(p, "quest", "quest" to qs[i].questName, "points" to (try { repo.getQuest(qs[i])?.questPoints } catch (_: Exception) { null }),
                    "qp" to repo.points, "qpMax" to repo.availablePoints, "done" to now.count { it >= 100 }, "quests" to now.size,
                    "all" to repo.hasCompletedAll())
            }
        }

        /** Player.finalizeDeath: [p] died to [killer] (itself when nothing did the killing); [zoneHandled] when the
         *  place took the death as its own (a minigame's). */
        @JvmStatic fun died(p: Player, killer: Entity?, zoneHandled: Boolean) {
            try {
                if (!counts(p)) return
                val safe = zoneHandled || p.properties.isSafeZone || p.zoneMonitor.type == ZoneType.SAFE.id || content.minigame.questing.QuestingRules.safeDeath(p)
                val by = when {
                    killer == null || killer === p -> null
                    killer is Player -> mapOf("kind" to if (killer.isArtificial) "bot" else "player", "name" to killer.username, "combat" to killer.properties.currentCombatLevel)
                    killer is NPC -> mapOf("kind" to "npc", "name" to killer.name, "id" to killer.id, "combat" to killer.definition.combatLevel)
                    else -> mapOf("kind" to "other", "name" to killer.name)
                }
                write(p, "death", "by" to by, "safe" to safe, "combat" to p.properties.currentCombatLevel, "total" to p.skills.totalLevel,
                    "x" to p.location.x, "y" to p.location.y, "z" to p.location.z)
            } catch (e: Exception) { e.printStackTrace() }
        }

        private fun key(p: Player, item: Int) = (p.details.uid.toLong() shl 32) or item.toLong()

        /** NPCDropTables.drop: what [npc] dropped for [p], before any of it lands. */
        @JvmStatic fun npcDrops(p: Player?, npc: NPC?, drops: List<Item?>) {
            try {
                if (p == null || !counts(p)) return
                if (droppedAt != GameWorld.ticks) { dropped.clear(); droppedAt = GameWorld.ticks }
                for (d in drops) {
                    if (d == null || d.id <= 0 || d.amount <= 0) continue
                    dropped.add(key(p, content.system.CollectionLog.canonical(d.id)))
                    write(p, "drop", "item" to d.id, "name" to d.name, "amount" to d.amount, "from" to npc?.name, "npc" to npc?.id)
                }
            } catch (e: Exception) { e.printStackTrace() }
        }

        /** CollectionLog.obtain: [p] was handed [amount] of a collection log [item]; an NPC's drop was written already. */
        @JvmStatic fun obtained(p: Player?, item: Int, amount: Int, first: Boolean) {
            try {
                if (p == null || !counts(p)) return
                if (droppedAt == GameWorld.ticks && key(p, item) in dropped) return
                write(p, "drop", "item" to item, "name" to core.cache.def.impl.ItemDefinition.forId(item)?.name, "amount" to amount, "from" to null, "first" to first)
            } catch (e: Exception) { e.printStackTrace() }
        }

        /** One line: when, what kind, who (the name as the world keeps it, and the account's rights), then [more]. */
        @JvmStatic fun line(at: Long, kind: String, player: String, rights: Int, vararg more: Pair<String, Any?>): Map<String, Any?> =
            linkedMapOf<String, Any?>("t" to at, "kind" to kind, "player" to player, "rights" to rights).apply { putAll(more) }

        private fun write(p: Player, kind: String, vararg more: Pair<String, Any?>) {
            val rec = line(System.currentTimeMillis(), kind, p.username, p.details.rights.ordinal, *more)
            tap?.let { it(rec); return }
            val text = JSONValue.toJSONString(rec) + "\n"
            writer.execute {
                try {
                    file.parentFile?.mkdirs()
                    if (file.length() > MAX_BYTES) file.renameTo(File(file.parentFile, "gamefeed.1.jsonl"))
                    file.appendText(text)
                } catch (_: Exception) {}
            }
        }
    }
}
