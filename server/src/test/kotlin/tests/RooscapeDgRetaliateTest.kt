package tests

import TestUtils
import content.minigame.dungeoneering.DungeonMonster
import content.minigame.dungeoneering.RooscapeDg
import core.game.node.entity.combat.BattleState
import core.game.node.entity.npc.NPC
import core.game.world.map.Location
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

/** Rooscape: a hit from a floor's monster the player could not fight from where they stand starts no fight back. */
class RooscapeDgRetaliateTest {
    companion object { init { TestUtils.preTestSetup() } }

    @Test fun only_a_monster_it_could_fight_is_fought_back() {
        TestUtils.getMockPlayer("rdg-retaliate").use { p ->
            p.location = Location.create(3222, 3222, 0)
            assertTrue(RooscapeDg.retaliates(p, NPC(1, Location.create(3223, 3222, 0))), "any other npc is fought back as before")
            assertTrue(RooscapeDg.retaliates(p, null), "and a hit from no one changes nothing")
            val near = DungeonMonster(1, Location.create(3223, 3222, 0))
            assertTrue(RooscapeDg.retaliates(p, near), "a floor's monster it can fight is fought back")
            // one it cannot fight (as one beyond its room's door): DungeonMonster.isAttackable says no
            val beyond = DungeonMonster(1, Location.create(3223, 3222, 0)).also { it.isInvisible = true }
            assertFalse(RooscapeDg.retaliates(p, beyond), "one it could not fight from where it stands is not")
        }
    }

    @Test fun the_hit_lands_but_starts_no_walk_at_the_wall() {
        TestUtils.getMockPlayer("rdg-retaliate2").use { p ->
            p.location = Location.create(3222, 3222, 0)
            p.properties.isRetaliating = true
            val beyond = DungeonMonster(1, Location.create(3226, 3222, 0)).also { it.isInvisible = true }
            p.onImpact(beyond, BattleState(beyond, p))
            assertFalse(p.properties.combatPulse.isAttacking, "auto retaliate does not set off at it")
            val near = NPC(1, Location.create(3223, 3222, 0)).also { it.init() }
            p.onImpact(near, BattleState(near, p))
            assertTrue(p.properties.combatPulse.isAttacking, "it still does at one it can fight")
            p.properties.combatPulse.stop(); near.clear()
        }
    }

    @Test fun the_marked_line_is_in_upstreams_file() {
        val f = listOf("src/main/core/game/node/entity/Entity.java", "server/src/main/core/game/node/entity/Entity.java").map(::File).firstOrNull { it.isFile } ?: return
        assertTrue("&& content.minigame.dungeoneering.RooscapeDg.retaliates(this, entity)) { // Rooscape:" in f.readText(), "Entity.onImpact asks before fighting back")
    }
}

/** Rooscape: the gluttonous behemoth eats without fighting back, then fights back again. */
class RooscapeDgBehemothTest {
    companion object { init { TestUtils.preTestSetup() } }

    @Test fun it_eats_without_fighting_back() {
        TestUtils.getMockPlayer("rdg-behemoth").use { p ->
            p.location = Location.create(3222, 3222, 0)
            val b = NPC(1, Location.create(3223, 3222, 0)).also { it.init() }
            RooscapeDg.feeding(b, true)
            b.onImpact(p, BattleState(p, b))
            assertFalse(b.properties.combatPulse.isAttacking, "a hit while it eats does not turn it from its meal")
            RooscapeDg.feeding(b, false)
            b.onImpact(p, BattleState(p, b))
            assertTrue(b.properties.combatPulse.isAttacking, "once it stops eating it fights back again")
            b.properties.combatPulse.stop(); b.clear()
        }
    }

    @Test fun the_marked_lines_are_in_upstreams_file() {
        val f = listOf("src/main/content/minigame/dungeoneering/Bosses.kt", "server/src/main/content/minigame/dungeoneering/Bosses.kt").map(::File).firstOrNull { it.isFile } ?: return
        val s = f.readText()
        assertTrue("RooscapeDg.feeding(npc, true) // Rooscape:" in s, "it stops fighting back when it goes to eat")
        assertTrue("RooscapeDg.feeding(npc, false) // Rooscape:" in s, "and starts again when it stops")
    }
}
