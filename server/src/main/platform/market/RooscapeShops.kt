package platform.market

import core.cache.def.impl.ItemDefinition

/**
 * Rooscape: what a coin shop sells an item for, at full stock, before its stock curve and the diary discount.
 *
 * Upstream (d54d86c1b, 2026-12-15) moved shops from the item's value to its 2009 store price (ItemDefinition.cost): a
 * needle 1 coin, not 144. Authentic, but with the exchange's bots still paying an item's value for what is made from shop
 * goods, Rooscape's economy test (RooscapeEconomyTest) found 368 buy-make-sell loops under its rule (an uncut emerald at
 * the gem shop for 50, cut and sold for 400). Toddwick's choice of 2026-12-16 (thread "Merge upstream and post Discord
 * update"): keep shops at the item's value, as before that change, until a price pass is done for store prices. To take
 * upstream's store prices: [STORE_PRICES] = true, then make RooscapeEconomyTest green again by values, never by an exception.
 */
object RooscapeShops {
    const val STORE_PRICES = false

    /** The base a shop prices [def] from: its value (Rooscape), or its store price (upstream's, with [STORE_PRICES]). */
    @JvmStatic fun base(def: ItemDefinition): Int = if (STORE_PRICES) def.cost else def.value
}
