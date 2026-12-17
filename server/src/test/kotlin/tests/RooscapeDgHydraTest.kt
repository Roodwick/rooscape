package tests

import org.json.simple.JSONArray
import org.json.simple.JSONObject
import org.json.simple.parser.JSONParser
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.io.File

/**
 * Rooscape: a floor's hydra spits from its own head. 601's model of the spit (spot 1488, model 31470) already stands 30
 * to 95 units off the ground, so the usual start height (42, a person's chest) drew it above the player's head.
 */
class RooscapeDgHydraTest {
    @Test fun every_floors_hydra_spits_from_low() {
        val f = listOf("data/configs/npc_configs.json", "server/data/configs/npc_configs.json").map(::File).first { it.isFile }
        val all = (JSONParser().parse(f.readText()) as JSONArray).map { it as JSONObject }
        for (id in 10899..10907) {
            val e = all.single { it["id"] == id.toString() }
            assertEquals("Hydra", e["name"])
            assertEquals("1488", e["projectile"], "hydra $id spits 601's spot")
            assertEquals("0", e["prj_height"], "hydra $id spits from its own height")
        }
    }
}

/** Rooscape: a floor's kit wears its armour and weapon, and keeps its tools in the pack. */
class RooscapeDgKitTest {
    @Test fun tools_stay_in_the_pack() {
        for (t in listOf("Novite hatchet", "Novite pickaxe", "Hammer", "Tinderbox")) org.junit.jupiter.api.Assertions.assertFalse(content.minigame.dungeoneering.RooscapeDg.worn(t), t)
        for (w in listOf("Novite warhammer", "Novite platebody", "Salve robe top", "Tangle gum staff", "Protoleather coif", "Tangle gum shortbow"))
            org.junit.jupiter.api.Assertions.assertTrue(content.minigame.dungeoneering.RooscapeDg.worn(w), w)
    }

    @Test fun the_marked_line_is_in_upstreams_file() {
        val f = listOf("src/main/content/minigame/dungeoneering/Supplies.kt", "server/src/main/content/minigame/dungeoneering/Supplies.kt").map(::File).firstOrNull { it.isFile } ?: return
        org.junit.jupiter.api.Assertions.assertTrue("RooscapeDg.worn(name)) equip(p, id) else addItemOrDrop(p, id, n) // Rooscape:" in f.readText())
    }
}
