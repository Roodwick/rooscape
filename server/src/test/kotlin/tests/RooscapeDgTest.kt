package tests

import TestUtils
import content.minigame.dungeoneering.RooscapeDg
import content.minigame.dungeoneering.Side
import core.game.node.entity.Entity
import core.game.node.entity.npc.NPC
import core.game.node.entity.npc.agg.AggressiveBehavior
import core.game.world.map.Location
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

/** Rooscape: a floor's monster picks only whom its own rule lets it, and the boss's ladder faces the room. */
class RooscapeDgTest {
    companion object { init { TestUtils.preTestSetup() } }

    /** An npc that will not pick anyone, as a floor's monster will not pick a player beyond a door. */
    private class Picky(val picks: Boolean) : NPC(1, Location.create(3222, 3222, 0)) {
        override fun canSelectTarget(target: Entity): Boolean = picks
    }

    /** The behaviour as DungeonMonster.init builds it. */
    private fun behaviour() = object : AggressiveBehavior() {
        override fun ignoreCombatLevelDifference() = true
        override fun canSelectTarget(entity: Entity, target: Entity) = RooscapeDg.sees(entity, target) && super.canSelectTarget(entity, target)
    }

    @Test fun the_engines_pick_asks_the_monster_itself() {
        TestUtils.getMockPlayer("rdg-door").use { p ->
            p.location = Location.create(3223, 3222, 0)
            val upstreams = object : AggressiveBehavior() { override fun ignoreCombatLevelDifference() = true }
            assertTrue(upstreams.canSelectTarget(Picky(false), p), "the behaviour as upstream built it never asks the npc: the fault")
            assertFalse(behaviour().canSelectTarget(Picky(false), p), "with Rooscape's line the npc's own rule holds")
            assertTrue(behaviour().canSelectTarget(Picky(true), p), "and one it may pick is still picked")
        }
    }

    @Test fun the_ladder_takes_the_strange_walls_turn_on_every_side() {
        // 601's boss templates (square 846 and the other themes'): the Strange wall in the north wall is turned 3
        assertEquals(3, RooscapeDg.ladderRotation(Side.NORTH))
        assertEquals(0, RooscapeDg.ladderRotation(Side.EAST))
        assertEquals(1, RooscapeDg.ladderRotation(Side.SOUTH))
        assertEquals(2, RooscapeDg.ladderRotation(Side.WEST))
    }

    private fun source(name: String): String? = listOf("src/main/content/minigame/dungeoneering/$name", "server/src/main/content/minigame/dungeoneering/$name")
        .map(::File).firstOrNull { it.isFile }?.readText()

    @Test fun the_marked_lines_are_in_upstreams_files() {
        val monsters = source("Monsters.kt") ?: return
        assertTrue("RooscapeDg.sees(entity, target) && super.canSelectTarget(entity, target) // Rooscape:" in monsters, "DungeonMonster's aggression asks the monster")
        val dungeon = source("Dungeon.kt")!!
        assertTrue("RooscapeDg.ladderRotation(side))) // Rooscape:" in dungeon, "the boss's ladder takes the Strange wall's turn")
    }
}
