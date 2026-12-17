package tests

import content.minigame.dungeoneering.Monsters
import content.minigame.dungeoneering.RooscapeDgSounds
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

/**
 * Rooscape: Daemonheim's food and potions sound as the surface's do (Toddwick 2026-12-17: no eating sound on red-eye or
 * Heim crab). Provisions' own eat and drink handlers played no sound; the surface's (Food, Potion) play these.
 */
class RooscapeDgSoundsTest {
    private val provisions = File("src/main/content/minigame/dungeoneering/Provisions.kt").readText()

    @Test fun eating_plays_the_surfaces_eating_sound() {
        assertTrue(File("src/main/core/game/consumable/Food.java").readText().contains("playAudio(player, Sounds.EAT_2393);"))
        assertTrue(provisions.contains("            animate(p, Provisions.EAT_ANIM)\n            playAudio(p, org.rs09.consts.Sounds.EAT_2393) // Rooscape:"))
    }

    @Test fun drinking_plays_the_surfaces_drinking_sound() {
        assertTrue(File("src/main/core/game/consumable/Potion.java").readText().contains("playAudio(player, Sounds.LIQUID_2401);"))
        assertTrue(provisions.contains("            animate(p, Provisions.DRINK_ANIM)\n            playAudio(p, org.rs09.consts.Sounds.LIQUID_2401) // Rooscape:"))
    }

    /** Every floor monster, Slayer creature and boss attacks, is hit and dies with a sound (Toddwick: the hydra's spit was silent). */
    @Test fun every_daemonheim_monster_has_its_three_sounds() {
        val names = Monsters.EVERY_FLOOR + Monsters.THEMED.values.flatten() + Monsters.SLAYER.map { it.name } +
            Monsters.BOSS_NAMES.values + listOf("Skeletal sorcerer", "Skeletal archer", "Reborn warrior")
        for (n in names) for (i in 0..2) assertNotNull(RooscapeDgSounds.audio(n, i), "$n sound $i")
        assertEquals(791, RooscapeDgSounds.audio("Hydra", 0)!!.id, "a hydra attacks with a big sea snake's sound")
        assertEquals(703, RooscapeDgSounds.audio("Giant rat", 0)!!.id, "a giant rat as the surface's")
        assertNull(RooscapeDgSounds.audio("Smuggler", 0))
    }

    @Test fun a_floor_monster_takes_them() {
        assertTrue(File("src/main/content/minigame/dungeoneering/Monsters.kt").readText()
            .contains("    override fun getAudio(index: Int): core.game.node.entity.player.link.audio.Audio? = RooscapeDgSounds.audio(name, index) ?: super.getAudio(index) // Rooscape:"))
    }
}
