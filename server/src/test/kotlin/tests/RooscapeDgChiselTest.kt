package tests

import content.minigame.dungeoneering.MagicalConstruct
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

/**
 * Rooscape: the magical construct room's chisel lies in front of its crate of magic rocks. It was placed by finding the
 * crate, and in play (Toddwick 2026-12-17) none lay there, so the lump could not be carved. The crate stands at template
 * tile (2, 6) in all seven construct room templates (601's map squares, read 2026-12-17), so the chisel goes to (2, 5).
 */
class RooscapeDgChiselTest {
    @Test fun the_chisel_lies_in_front_of_the_crate() = assertEquals(2 to 5, MagicalConstruct.CHISEL_TILE)

    @Test fun the_room_places_it_there() {
        assertTrue(File("src/main/content/minigame/dungeoneering/Critters.kt").readText()
            .contains("        DungeonDrops.place(Dg.obj(StoneWeapons.CHISEL), 1, tile(CHISEL_TILE.first, CHISEL_TILE.second)) // Rooscape:"))
    }
}
