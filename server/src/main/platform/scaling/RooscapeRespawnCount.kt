package platform.scaling

import core.api.LoginListener
import core.api.TickListener
import core.api.getVarp
import core.api.setVarp
import core.game.node.entity.player.Player
import core.game.world.GameWorld
import core.game.world.repository.Repository

/**
 * Rooscape (local change, not upstream): the number the world's respawn sums count as online, sent to each person's
 * client for its Woodcutting and Mining respawn timers (the client's RooscapeRespawn.COUNT_VARP).
 *
 * A felled tree or mined rock comes back after min + (max - min) * online / 2000 ticks (WoodcuttingNode, MiningNode,
 * SkillingResource: ServerConstants.RESPAWN_FULL_WORLD), and online is [Repository.players], bots included. Upstream's
 * client timers run the minimum, right only on an empty world: with some 700 bots a tree's timer ended eleven seconds
 * before the tree was back. The client works the same sum from this number. Sent at login and again every [EVERY]
 * ticks to whoever holds an older number; bots have no client and are sent nothing.
 */
class RooscapeRespawnCount : LoginListener, TickListener {
    override fun login(player: Player) = send(player, counted())

    override fun tick() {
        if (GameWorld.ticks % EVERY != 0) return
        val n = counted()
        for (p in Repository.players) send(p, n)
    }

    companion object {
        const val VARP = 3459

        /** Ticks between refreshes: half a minute. */
        const val EVERY = 50

        /** The very number the respawn sums divide by 2000. */
        @JvmStatic fun counted(): Int = Repository.players.size

        @JvmStatic fun send(player: Player, n: Int) {
            if (player.isArtificial || getVarp(player, VARP) == n) return
            setVarp(player, VARP, n)
        }
    }
}
