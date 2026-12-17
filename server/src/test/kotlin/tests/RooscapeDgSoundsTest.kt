package tests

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
}
