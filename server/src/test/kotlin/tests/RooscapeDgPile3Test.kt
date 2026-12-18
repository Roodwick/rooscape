package tests

import content.minigame.dungeoneering.RooscapeDgBinds
import content.minigame.dungeoneering.RooscapeDgFloor
import content.minigame.dungeoneering.RooscapeDgRooms
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import java.util.Random

/**
 * Rooscape: Toddwick's third Dungeoneering fix pile (2026-12-18): whole floors multi-combat as in 2010, the ghosts room
 * (one ghost more a member, half their life, harmless magic, the left ghost healed, the spirit seen flying), coloured
 * ferrets that wait, run and settle on any step onto their plate, pondskaters that swim and gather, the lodestone room's
 * diagonal sphere and stumbles, 2010's binds, no toolbelt on a floor, the step off a lit fire. No game cache needed.
 */
class RooscapeDgPile3Test {
    private val dg = File("src/main/content/minigame/dungeoneering")
    private fun has(f: String, line: String) = assertTrue(File(dg, f).readText().contains(line), "$f still has: $line")

    @Test fun the_whole_floor_is_multi_combat() {
        has("Dungeon.kt", "RooscapeDgFloor.multi(this) // Rooscape:")
    }

    @Test fun ghosts_are_three_and_one_a_member_up_to_eight() {
        val three = listOf(4 to 10, 11 to 10, 7 to 5)
        var n = 0
        val near = { _: Int, _: Int -> n++; 1 + n % 14 to 1 + n / 14 }
        assertEquals(4, RooscapeDgRooms.ghostSpots(three, 1, near).size)
        assertEquals(8, RooscapeDgRooms.ghostSpots(three, 5, near).size)
        assertEquals(8, RooscapeDgRooms.ghostSpots(three, 5) { _, _ -> 7 to 7 }.size, "a crowded room still gets its ghosts")
        has("Guardians.kt", "RooscapeDgRooms.ghostSpots(SPOTS, dungeon.partySize)")
        has("Guardians.kt", "override fun spawned() = RooscapeDgRooms.halfLife(npc) // Rooscape:")
        has("Guardians.kt", "RooscapeDgRooms.ghostHit(state, hit) // Rooscape:")
        has("Guardians.kt", "RooscapeDgRooms.spiritLeaves(left)")
        has("Guardians.kt", "RooscapeDgRooms.spiritFlies(from, g)")
    }

    @Test fun a_ferret_waits_two_ticks_then_runs_two_tiles_away() {
        val f = RooscapeDgRooms.Ferret()
        assertNull(RooscapeDgRooms.ferretTick(f, 5 to 5, listOf(9 to 9)), "out of sight")
        assertNull(RooscapeDgRooms.ferretTick(f, 5 to 5, listOf(6 to 5)), "seen")
        assertNull(RooscapeDgRooms.ferretTick(f, 5 to 5, listOf(6 to 5)), "a tick later")
        assertEquals(6 to 5, RooscapeDgRooms.ferretTick(f, 5 to 5, listOf(6 to 5)))
        assertEquals(listOf(4 to 5, 3 to 5), RooscapeDgRooms.ferretRun(5 to 5, 6 to 5, 2) { true })
        assertEquals(listOf(4 to 4, 3 to 3), RooscapeDgRooms.ferretRun(5 to 5, 6 to 6, 2) { true }, "diagonally from a diagonal")
        // blocked straight on: west or east first, then south before north, never nearer the player
        assertEquals(listOf(5 to 4, 5 to 3), RooscapeDgRooms.ferretRun(5 to 5, 5 to 6, 2) { it.first == 5 })
        assertEquals(listOf(4 to 5), RooscapeDgRooms.ferretRun(5 to 5, 5 to 4, 1) { it != (5 to 6) })
        assertEquals(3, RooscapeDgRooms.ferretRun(5 to 5, null, 3, Random(1)) { true }.size, "a scatter runs its steps")
        has("Critters.kt", "RooscapeDgRooms.ferretRun(")
    }

    @Test fun pondskaters_gather_in_the_ponds_middle_and_are_caught_close() {
        val ledges = listOf(4 to 9, 6 to 4, 8 to 11, 11 to 6, 11 to 8)
        assertEquals(listOf(7 to 7, 8 to 7, 7 to 8, 8 to 8), RooscapeDgRooms.pondMiddle(ledges), "the key one south-west")
        assertEquals(2, RooscapeDgRooms.CATCH_RANGE)
        assertEquals(28, RooscapeDgRooms.SKATE_CYCLE, "about 17 seconds")
        val critters = File(dg, "Critters.kt").readText()
        val skaters = critters.substring(critters.indexOf("class Pondskaters"))
        assertFalse(skaters.substring(0, skaters.indexOf("\nclass ").let { if (it < 0) skaters.length else it }).contains("teleportLocation"), "skaters swim, never teleport")
        has("Critters.kt", "sendChat(\"Yum!\")")
    }

    @Test fun the_sphere_moves_only_diagonally_over_the_stones() {
        for (from in listOf(4 to 3, 10 to 9, 7 to 6, 4 to 9))
            for (to in listOf(4 to 3, 10 to 9, 7 to 3, 4 to 6)) {
                var at = from
                val dx = RooscapeDgRooms.STONES_X; val dy = RooscapeDgRooms.STONES_Y
                // the step rule without an npc: each move one diagonal, kept in the grid
                fun way(d: Int, v: Int, hi: Int) = if (d != 0) Integer.signum(d) else if (v + 1 <= hi) 1 else -1
                var sx = way(to.first - at.first, at.first, dx.last); var sy = way(to.second - at.second, at.second, dy.last)
                if (at.first + sx !in dx) sx = -sx
                if (at.second + sy !in dy) sy = -sy
                at = at.first + sx to at.second + sy
                assertTrue(at.first in dx && at.second in dy)
                assertEquals(1, kotlin.math.abs(at.first - from.first)); assertEquals(1, kotlin.math.abs(at.second - from.second))
            }
        has("Crossings.kt", "You stumble, and scramble back to the start.")
        has("Crossings.kt", "RooscapeDgRooms.dropGroupGatestone(p, dungeon)")
        has("DungeonListeners.kt", "setDest(IntType.SCENERY, Dg.locs(LodestonePower.GAP), \"jump-over\") { mover, _ -> mover.location }")
    }

    @Test fun binds_are_2010s() {
        assertEquals(1, RooscapeDgBinds.AMMO_KINDS)
        assertFalse(RooscapeDgBinds.LOADOUTS)
        assertEquals("You've bound 3 of your 3 items. Destroy a bound item before you can bind another.", RooscapeDgBinds.full(3))
        assertEquals("You've bound 1 of your 1 item. Destroy a bound item before you can bind another.", RooscapeDgBinds.full(1))
        has("Binds.kt", "fun pool(p: Player) = active(p) // Rooscape:")
        has("Binds.kt", "fun worn(p: Player): List<Int> = items(p).take(active(p)) // Rooscape:")
        has("Binds.kt", "RooscapeDgBinds.switchOver(p) // Rooscape:")
        has("KinshipListeners.kt", "sendDestroyItem(node.id, RooscapeDgBinds.DESTROY) // Rooscape:")
        has("Smuggler.kt", "if (RooscapeDgBinds.LOADOUTS && Dungeon.of(player) != null) BindSetup.open(player) // Rooscape:")
        assertTrue(File("tools/cache/src/Edits.kt").readText().contains("val PORTED_NPC_EDITS get() = listOf<NpcEdit>() // Rooscape:"))
    }

    @Test fun no_toolbelt_on_a_floor_and_a_step_off_the_fire() {
        assertFalse(RooscapeDgFloor.TOOLBELT)
        has("Supplies.kt", "if (!RooscapeDgFloor.TOOLBELT) return false // Rooscape:")
        has("Dungeon.kt", "ZoneRestriction.TOOLBELT")
        has("Provisions.kt", "RooscapeDgFloor.stepOff(p) // Rooscape:")
    }
}
