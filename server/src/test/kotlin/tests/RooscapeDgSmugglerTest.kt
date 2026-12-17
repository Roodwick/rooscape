package tests

import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

/** Rooscape: the Smuggler's Value check says what he pays, not "will not buy" for everything. */
class RooscapeDgSmugglerTest {
    @Test fun the_value_check_skips_the_config_price_for_him() {
        val f = listOf("src/main/core/game/shops/Shops.kt", "server/src/main/core/game/shops/Shops.kt").map(::File).firstOrNull { it.isFile } ?: return
        assertTrue("(price.id != content.minigame.dungeoneering.Smuggler.COINS && !def.hasShopCurrencyValue(price.id)) // Rooscape:" in f.readText())
    }

    @Test fun rusty_coins_have_no_config_price_so_the_old_check_refused_all() {
        // the fault: hasShopCurrencyValue's switch knows only coins, tokkul and the two tickets
        val f = listOf("src/main/core/cache/def/impl/ItemDefinition.java", "server/src/main/core/cache/def/impl/ItemDefinition.java").map(::File).firstOrNull { it.isFile } ?: return
        val body = f.readText().substringAfter("public boolean hasShopCurrencyValue(int currency)").substringBefore("\n\t}")
        assertTrue("default:" in body && "return false" in body && "Smuggler" !in body)
    }

    @Test fun what_he_is_sold_goes_to_its_own_tab() {
        val dg = content.minigame.dungeoneering.Dg
        val sm = content.minigame.dungeoneering.Smuggler
        org.junit.jupiter.api.Assertions.assertEquals(0, sm.tabIndex(dg.obj(17630)), "an ore: Resources")
        org.junit.jupiter.api.Assertions.assertEquals(2, sm.tabIndex(dg.obj(16295)), "a tool: Tools")
        org.junit.jupiter.api.Assertions.assertEquals(1, sm.tabIndex(dg.obj(17797)), "the rest: Supplies")
        val f = listOf("src/main/core/game/shops/Shop.kt", "server/src/main/core/game/shops/Shop.kt").map(::File).firstOrNull { it.isFile } ?: return
        assertTrue("Smuggler.tabFor(tabs, id)?.getContainer(player) else null) ?: container // Rooscape:" in f.readText())
    }
}
