package tests

import TestUtils
import content.minigame.dungeoneering.RooscapeDg
import content.minigame.dungeoneering.RooscapeDgSounds
import core.game.node.entity.combat.CombatStyle
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

/**
 * Rooscape: Toddwick's second Dungeoneering fix pile (2026-12-17): each kind's attack rate, no grunt before a spell or
 * a shot, a fire's catching (tinderbox stopped, its sound), cooking's and the poltergeist
 * room's sounds, and the boss room's way out shown from inside.
 */
class RooscapeDgPile2Test {
    companion object { init { TestUtils.preTestSetup() } }

    private val dg = File("src/main/content/minigame/dungeoneering")
    private fun has(f: File, line: String) = assertTrue(f.readText().contains(line), "${f.name} still has: $line")

    @Test fun kinds_swing_at_the_wiki_rate() {
        assertEquals(5, RooscapeDg.attackTicks("Forgotten mage"))
        assertEquals(5, RooscapeDg.attackTicks("Forgotten warrior"))
        assertEquals(5, RooscapeDg.attackTicks("Forgotten ranger"))
        assertEquals(6, RooscapeDg.attackTicks("Hill giant"))
        assertEquals(6, RooscapeDg.attackTicks("Ramokee deathslinger"))
        assertNull(RooscapeDg.attackTicks("Skeleton"), "4, its config's")
        assertNull(RooscapeDg.attackTicks("Frost dragon"), "4, its config's")
        assertEquals(5, RooscapeDg.attackTicks("Astea Frostweb")); assertEquals(5, RooscapeDg.attackTicks("Necrolord"))
        assertNull(RooscapeDg.attackTicks("To'Kash the Bloodchiller"), "4, its config's")
        repeat(50) { assertTrue(RooscapeDg.attackTicks("Unholy cursebearer")!! in 3..5) }
        has(File(dg, "Monsters.kt"), "    override fun initConfig() { super.initConfig(); RooscapeDg.attackTicks(name)?.let { properties.attackSpeed = it } } // Rooscape:")
        has(File(dg, "Monsters.kt"), "        if (name in RooscapeDg.RANDOM_TICKS) RooscapeDg.attackTicks(name)?.let { properties.attackSpeed = it } // Rooscape:")
    }

    @Test fun a_spell_or_a_shot_has_no_grunt_before_it() {
        assertNull(RooscapeDgSounds.attack("Forgotten mage", CombatStyle.MAGIC))
        assertNull(RooscapeDgSounds.attack("Icefiend", CombatStyle.MAGIC))
        assertEquals(RooscapeDgSounds.BOW_SHOT, RooscapeDgSounds.attack("Forgotten ranger", CombatStyle.RANGE)!!.id)
        assertEquals(RooscapeDgSounds.audio("Hydra", 0)!!.id, RooscapeDgSounds.attack("Hydra", CombatStyle.RANGE)!!.id, "a hydra's spit is its own")
        assertEquals(RooscapeDgSounds.audio("Forgotten warrior", 0)!!.id, RooscapeDgSounds.attack("Forgotten warrior", CombatStyle.MELEE)!!.id)
        has(File("src/main/core/game/node/entity/combat/CombatSwingHandler.kt"),
            "            val audio = if (npc is content.minigame.dungeoneering.DungeonMonster) content.minigame.dungeoneering.RooscapeDgSounds.attack(npc.name, state.style) else npc.getAudio(0) // Rooscape:")
    }

    @Test fun every_mastyx_drops_its_hide_and_bones_in_the_panel() {
        for (k in 0..9) {
            val id = content.minigame.dungeoneering.Dg.npc(content.minigame.dungeoneering.Hunting.MASTYX + k)
            val items = content.minigame.dungeoneering.DungeonDrops.rollsOf(id).flatMap { r -> r.kinds.flatMap { it.second.map { d -> d.id } } }
            assertEquals(listOf(content.minigame.dungeoneering.Dg.obj(content.minigame.dungeoneering.Hunting.HIDE + 2 * k),
                content.minigame.dungeoneering.Dg.obj(content.minigame.dungeoneering.Hunting.BIG_BONES)), items)
        }
    }

    @Test fun a_fire_catches_with_its_sound_and_the_tinderbox_stops() {
        val fm = File("src/main/content/skill/firemaking")
        has(File(fm, "FireMakingPulse.java"), "\t\tRooscapeFire.caught(player); // Rooscape:")
        has(File(fm, "BarbFirePulse.kt"), "        RooscapeFire.caught(player) // Rooscape:")
        has(File(dg, "Provisions.kt"), "        content.skill.firemaking.RooscapeFire.caught(p) // Rooscape:")
        has(File(dg, "Provisions.kt"), "lock(p, RooscapeDg.LIGHT_TICKS); submitWorldPulse(object : Pulse(RooscapeDg.LIGHT_TICKS) { override fun pulse(): Boolean { catches(p, t, l); return true } }) // Rooscape:")
        has(File(dg, "Provisions.kt"), "            content.skill.firemaking.RooscapeFire.strike(p) // Rooscape:")
        has(File(dg, "Poltergeist.kt"), "        content.skill.firemaking.RooscapeFire.strike(p) // Rooscape:")
        has(File(dg, "FurnishedBosses.kt"), "        p?.let { content.skill.firemaking.RooscapeFire.strike(it) } // Rooscape:")
        assertEquals(2596, content.skill.firemaking.RooscapeFire.LIT)
    }

    @Test fun cooking_and_the_poltergeist_room_sound() {
        has(File(dg, "Provisions.kt"), "                playAudio(p, org.rs09.consts.Sounds.FRY_2577) // Rooscape:")
        has(File(dg, "Poltergeist.kt"), "        playAudio(p, org.rs09.consts.Sounds.BONES_DOWN_2738) // Rooscape:")
        has(File(dg, "Poltergeist.kt"), "        playAudio(p, RooscapeDg.HERB_SOUND) // Rooscape:")
    }

    @Test fun the_boss_room_shows_its_way_out() {
        has(File(dg, "Dungeon.kt"), "        if (room == layout.boss) RooscapeDg.bossDoor(this, room) // Rooscape:")
    }
}
