package tests

import TestUtils
import content.skill.woodcutting.WoodcuttingNode
import core.api.getVarp
import core.game.world.repository.Repository
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.Test
import platform.scaling.Preset
import platform.scaling.RooscapeRespawnCount
import kotlin.math.max

/** Rooscape: the number the respawn sums count as online reaches each person's client (RooscapeRespawnCount.VARP). */
class RooscapeRespawnCountTest {
    companion object {
        init { TestUtils.preTestSetup() }
    }

    @Test fun aPersonIsSentTheCountAtLoginAndABotIsNot() {
        TestUtils.getMockPlayer("respawncount").use { p ->
            TestUtils.getMockPlayer("respawncountbot", isBot = true).use { bot ->
                RooscapeRespawnCount().login(p)
                RooscapeRespawnCount().login(bot)
                Assertions.assertEquals(Repository.players.size, getVarp(p, RooscapeRespawnCount.VARP))
                Assertions.assertTrue(Repository.players.size >= 2, "the bot counts too")
                Assertions.assertEquals(0, getVarp(bot, RooscapeRespawnCount.VARP))
            }
        }
    }

    @Test fun aChangedCountIsSentAgain() {
        TestUtils.getMockPlayer("respawncount2").use { p ->
            RooscapeRespawnCount().login(p)
            val before = getVarp(p, RooscapeRespawnCount.VARP)
            TestUtils.getMockPlayer("respawncount3", isBot = true).use { _ ->
                RooscapeRespawnCount.send(p, RooscapeRespawnCount.counted())
                Assertions.assertEquals(before + 1, getVarp(p, RooscapeRespawnCount.VARP))
            }
        }
    }

    /** The client's sum (RooscapeRespawn.ticks) with the number sent is the tree's own respawn. */
    @Test fun theCountSentGivesTheTreesOwnRespawn() {
        TestUtils.getMockPlayer("respawncount4").use { _ ->
            val n = RooscapeRespawnCount.counted()
            for (tree in listOf(WoodcuttingNode.STANDARD_TREE_1, WoodcuttingNode.OAK_TREE_1, WoodcuttingNode.MAGIC_TREE_1)) {
                val ratio = max(1.0, 2000.0 / n)
                val clients = (tree.minimumRespawn + ((tree.maximumRespawn - tree.minimumRespawn) / ratio)).toInt()
                val dialled = if (Preset.dials["instant_resources"] == true) 1 else max(1, Math.round(clients / Preset.double("respawn")).toInt())
                Assertions.assertEquals(tree.respawnDuration, dialled)
            }
        }
    }
}
