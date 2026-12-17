package tests

import core.cache.def.impl.ItemDefinition
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import platform.market.RooscapeShops
import java.io.File

/** Rooscape: shops price from the item's value, not upstream's store price, until a price pass is done (RooscapeShops). */
class RooscapeShopsTest {
    @Test fun shopsPriceFromTheItemsValue() {
        assertFalse(RooscapeShops.STORE_PRICES, "store prices are on: RooscapeEconomyTest must be green by values first")
        val def = ItemDefinition()
        def.value = 144 // a remap from the cache's 1 (the definition keeps that as its store price)
        assertEquals(1, def.cost)
        assertEquals(144, RooscapeShops.base(def))
    }

    /** The lines Rooscape adds to upstream's files: an update that drops one fails here. */
    @Test fun theHooksAreInUpstreamsFiles() {
        val shop = File("src/main/core/game/shops/Shop.kt").readText()
        assertTrue(shop.contains("val price: Int = ceil(platform.market.RooscapeShops.base(item.definition) * mod.toDouble() / 100.0).toInt() // Rooscape"))
        assertTrue(shop.contains("fixedPriceItems[id] ?: max(1, platform.market.RooscapeShops.base(itemDefinition(id))), true) // Rooscape"))
        assertTrue(File("src/main/platform/market/Classes.kt").readText().contains("?: max(1, RooscapeShops.base(def)) // the shop's base price"))
    }
}
