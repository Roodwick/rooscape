package tests

import TestUtils
import content.minigame.dungeoneering.Door
import content.minigame.dungeoneering.DungeonGenerator
import content.minigame.dungeoneering.DungeonSettings
import content.minigame.dungeoneering.DungeonSize
import content.minigame.dungeoneering.Floors
import content.minigame.dungeoneering.RooscapeDgKeys
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

/** Rooscape (Toddwick 2026-12-17): one key at most on any room's floor; every floor keeps its key doors and stays solvable. */
class RooscapeDgKeysTest {
    companion object { init { TestUtils.preTestSetup() } }

    @Test fun one_key_a_room_every_key_door_kept_and_solvable() {
        for (size in DungeonSize.values()) for (c in 1..6) for (seed in 0L until 120L) {
            val rules = Floors.rules(DungeonSettings(1, c, size, size.minParty)) { 60 }
            val d = DungeonGenerator.generate(rules, seed)
            val keys = d.doors.values.filterIsInstance<Door.Key>()
            val at = "$size c$c seed $seed"
            assertEquals(rules.keyDoors, keys.size, at)
            assertEquals(keys.size, keys.map { it.keyRoom }.toSet().size, "$at: two keys in one room")
            assertTrue(RooscapeDgKeys.solvable(d.rooms, d.parent, d.doors.filterValues { it !is Door.Skill }), at)
        }
    }

    @Test fun the_marked_lines_stand() {
        val s = File("src/main/content/minigame/dungeoneering/DungeonLayout.kt").readText()
        assertTrue("val free = ok.filter { r -> doors.values.none { it is Door.Key && it.keyRoom == r } } // Rooscape" in s)
        assertTrue("if (free.isEmpty()) return RooscapeDgKeys.behindKeys(door, rooms, parent, doors, rnd) // Rooscape" in s)
    }
}
