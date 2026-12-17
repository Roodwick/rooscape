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
