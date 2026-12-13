package core.bots

import TestUtils
import core.game.node.entity.npc.NPC
import core.game.node.entity.skill.Skills
import core.game.world.map.Location
import core.game.world.map.RegionManager
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import platform.bots.RooscapeReach
import platform.bots.minigames.MinigameBot
import platform.bots.minigames.MinigameBots
import platform.bots.world.WorldBots

/**
 * Rooscape (RooscapeReach), on the real map: the Lumbridge cases of 2026-12-13. A goblin trainer east of the River Lum
 * walked up and down the bank after a duck it could never reach; a crowd bot shuffled against the wall of the building
 * beside its spot. Needs the game cache (server/data/cache), so it is named ...Tests: the daily upstream check, which has no cache, runs only Rooscape*Test.
 */
class RooscapeReachMapTests {
    companion object { init { TestUtils.preTestSetup(); java.io.File("reach_test.db").delete(); core.game.ge.GEDB.init("reach_test.db") } }

    private val lumbridge = WorldBots.HOMES.first { it.name == "lumbridge" }
    private val goblins = lumbridge.trips.first { it.skill == Skills.ATTACK && it.at == Location(3247, 3240, 0) }

    @AfterEach fun tidy() { MinigameBots.controllers.forEach { it.clear() }; MinigameBots.enabledOverride = null; MinigameBots.countOverride.clear() }

    private fun fighter(at: Location): MinigameBot {
        val base = WorldBots.spawn(at)
        return MinigameBot(base.player, base.profile.copy(role = "SKILLER", levels = mapOf(Skills.ATTACK to 12, Skills.STRENGTH to 12, Skills.DEFENCE to 12, Skills.HITPOINTS to 12))).also {
            it.applyLevels(); it.player.equipment.clear() // a melee fighter (one in five residents dresses as a ranger)
            it.memory["w:home"] = lumbridge; it.memory["w:trip"] = goblins; it.memory["w:leg"] = "out"
            WorldBots.bots[WorldBots.bots.indexOf(base)] = it
        }
    }

    private fun ducks() = RegionManager.getLocalNPCs(goblins.at, goblins.radius).filter { it.name == "Duck" }

    /** What went wrong: the river's ducks are among the trip's nearest monsters; out on the water none can be walked up
     *  to (one by the west bank can, over the bridge). Whatever the trainer picks, it can walk up to. */
    @Test fun theTrainerOnlyPicksWhatItCanWalkUpTo() {
        val bot = fighter(Location(3249, 3230, 0))
        assertTrue(ducks().isNotEmpty(), "no ducks on the River Lum by the goblins")
        repeat(30) {
            WorldBots.prey(bot, goblins)?.let { assertTrue(RooscapeReach.usable(bot.player, it), "picked ${it.name} at ${it.location}, out of reach") }
            TestUtils.advanceTicks(1, false)
        }
    }

    /** The trainer as the world runs it (its brain and the watch, once a tick): never a back-and-forth after a duck. */
    @Test fun aGoblinTrainerNeverWalksBackAndForthAfterADuck() {
        MinigameBots.enabledOverride = true; MinigameBots.countOverride["world"] = 0
        TestUtils.getMockPlayer("reach-watcher").use { person ->
            person.location = Location(3221, 3219, 0)
            val bot = fighter(Location(3247, 3232, 0))
            val loops = RooscapeReach.loops
            var duckTicks = 0; var longest = 0
            repeat(600) {
                WorldBots.organise()
                if (!RooscapeReach.watch(bot.player, bot)) WorldBots.think(bot)
                TestUtils.advanceTicks(1, false)
                duckTicks = if (bot.task.contains("Duck") && bot.player.properties.combatPulse.isAttacking) duckTicks + 1 else 0
                longest = maxOf(longest, duckTicks)
            }
            assertEquals(loops, RooscapeReach.loops, "it was caught looping: ${RooscapeReach.view(mapOf("name" to bot.name))}")
            assertTrue(longest <= 40, "it chased a duck for $longest ticks")
        }
    }

    /** A chase it can no longer finish (the duck it went for from the west bank swam off) is given up at once. */
    @Test fun aBotAfterADuckItCannotReachGivesItUp() {
        val bot = fighter(Location(3249, 3230, 0))
        // a duck held out on the water, where no bank tile is beside it (they swim about otherwise)
        val duck = ducks().first()
        duck.walkingQueue.reset(); duck.setWalks(false); duck.location = Location(3239, 3231, 0)
        assertFalse(RooscapeReach.usable(bot.player, duck), "the duck out on the water can be walked up to")
        bot.player.attack(duck)
        var gaveUp = -1
        for (t in 0 until 40) { if (RooscapeReach.watch(bot.player, bot)) { gaveUp = t; break }; TestUtils.advanceTicks(1, false) }
        assertTrue(gaveUp in 0..2 * RooscapeReach.CHASE_CHECK, "kept after the duck for $gaveUp ticks; at ${bot.player.location}")
        assertTrue(RooscapeReach.skipped(bot.player, duck), "the duck is not given up")
        assertFalse(bot.player.properties.combatPulse.isAttacking)
    }

    /** Jaymurplet75's corner: south-east of 3226,3217 is the building's inside; a step there is no step at all. */
    @Test fun noIdleStepOrSpotInsideTheBuildingBesideTheSquare() {
        val bot = WorldBots.spawn(Location(3226, 3217, 0))
        assertTrue(RooscapeReach.open(bot.player, Location(3225, 3217, 0)))
        assertFalse(RooscapeReach.open(bot.player, Location(3227, 3215, 0)), "a tile inside the building counts as a step")
        assertFalse(RooscapeReach.open(bot.player, Location(3227, 3210, 0)), "a walk round the building counts as a step")
        assertFalse(RooscapeReach.open(lumbridge.centre, Location(3228, 3214, 0), RooscapeReach.STEPS), "a spot inside the building")
        // idling about a spot by the wall: steps to the open tiles round it, never a walk into or round the building
        repeat(200) {
            bot.idleAround(Location(3227, 3215, 0), 1); TestUtils.advanceTicks(1, false)
            val at = bot.player.location
            assertFalse(at.x in 3227..3229 && at.y in 3212..3216, "idle steps took it into the building, to $at")
            assertTrue(at.withinDistance(Location(3227, 3215, 0), 4), "idle steps took it round the building, to $at")
        }
    }

    @Test fun theOperatorSeesWhatABotIsDoing() {
        val bot = fighter(Location(3247, 3232, 0))
        bot.task = "training"
        val seen = RooscapeReach.view(mapOf("near" to "3247,3232,3")).firstOrNull { it["name"] == bot.name }
        assertNotNull(seen)
        assertEquals("training", seen!!["task"])
        assertEquals("3247,3240 r10", seen["trip"])
        assertEquals(1, RooscapeReach.view(mapOf("name" to bot.name)).size)
    }
}
