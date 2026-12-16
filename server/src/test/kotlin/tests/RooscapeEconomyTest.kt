package tests

import TestUtils
import content.skill.cooking.CookableItems
import content.skill.crafting.BattlestaffListener
import content.skill.crafting.Gems
import content.skill.crafting.GlassProduct
import content.skill.crafting.SpinningItem
import content.skill.crafting.TanningProduct
import content.skill.fletching.GemBoltsCraftInfo
import content.skill.fletching.LogCraftInfo
import content.skill.fletching.StringableCraftInfo
import content.skill.herblore.FinishedPotion
import content.skill.herblore.Herbs
import content.skill.herblore.UnfinishedPotion
import content.skill.magic.PlankType
import content.skill.magic.StringJewelleryItems
import content.skill.smithing.Bar
import core.ServerConstants
import core.cache.def.impl.ItemDefinition
import core.game.ge.GEDB
import core.game.ge.GEItemSet
import core.game.ge.PriceIndex
import core.game.node.item.Item
import core.game.shops.Shops
import core.plugin.ClassScanner
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.rs09.consts.Items
import platform.market.BotMarket
import platform.market.Classes
import platform.market.RooscapeValues
import platform.market.Values
import platform.scaling.Batching
import java.io.File

/**
 * Rooscape's economy rule: coins come into the world only for what a player gathered, was dropped or was rewarded.
 * Nothing a player can BUY (from the exchange's bots or a coin shop a player can open) turns into coins for more than
 * it cost: not sold straight back, not alched, and not after being made into something else, whether the making is
 * free (RooscapeValuesTest's turns) or a skill's recipe (here, from the skills' own tables). A recipe that would pay
 * is closed by a value in rooscape-item-values.json, never by a line here: [ALLOWED] is empty and stays empty unless
 * Toddwick decides a recipe may pay.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS) class RooscapeEconomyTest {
    companion object {
        private const val DB = "rooscape_economy_test.db"
        private const val GE = "rooscape_economy_ge/"
        /** Recipes Toddwick has decided may pay, by their label here. */
        private val ALLOWED = setOf<String>()
        init {
            TestUtils.preTestSetup()
            ClassScanner.scanClasspath(); ClassScanner.loadPureInterfaces(); ClassScanner.loadSideEffectfulPlugins()
            if (Shops.shopsById.isEmpty()) Shops().startup()
            File(DB).delete(); GEDB.init(DB)
            File(GE).deleteRecursively(); ServerConstants.GRAND_EXCHANGE_DATA_PATH = GE
            Values.apply(); RooscapeValues.apply(); content.skill.herblore.Overload.price(); Batching.apply()
            Values.ensureGuides(); Values.resetGuides(); RooscapeValues.resetGuides(); BotMarket.correctOutliers()
            Classes.valuesChanged()
        }
        @AfterAll @JvmStatic fun cleanup() { File(DB).delete(); File(GE).deleteRecursively() }
    }

    private class Make(val what: String, val from: List<Pair<Int, Int>>, val to: List<Pair<Int, Int>>, val fee: Int = 0)

    private fun def(id: Int): ItemDefinition? = ItemDefinition.forId(id)
    private fun name(id: Int) = "${def(id)?.name} ($id)"
    private fun listed(id: Int) = def(id) != null && PriceIndex.canTrade(id)

    /** The least a player pays for one: the bots' ask when they sell it, a coin shop's price when one stocks it; null when neither does. */
    private fun cost(id: Int): Long? {
        val bots = if (listed(id) && BotMarket.alwaysSells(id)) BotMarket.ask(id).toLong() else null
        return listOfNotNull(bots, shopCost[id]).minOrNull()
    }

    /**
     * What each item costs at the cheapest coin shop a player can open that has it in stock, at full stock. (The
     * diary's discount in its own town is upstream's LoopCheckTest's to guard.)
     */
    private val shopCost: Map<Int, Long> by lazy {
        val p = TestUtils.getMockPlayer("rooscape-economy")
        val out = HashMap<Int, Long>()
        for ((id, shop) in Shops.shopsById) {
            if (shop.currency != Items.COINS_995 || id in Classes.UNOPENED_SHOPS) continue
            for ((slot, si) in shop.stock.withIndex()) {
                if (si.amount < 1 || def(si.itemId) == null) continue
                p.setAttribute("shop-cont", shop.getContainer(p))
                val buy = shop.getBuyPrice(p, slot).amount.toLong()
                if (buy > 0) out[si.itemId] = minOf(out[si.itemId] ?: buy, buy)
            }
        }
        out
    }

    private val nature by lazy { cost(Items.NATURE_RUNE_561)!! }

    /** The most coins one turns into: the bots' bid, or high alchemy less its nature rune. */
    private fun pays(id: Int): Long {
        val d = def(id) ?: return 0
        val bots = if (listed(id)) BotMarket.bid(id).toLong() else 0L
        val alch = if (d.isTradeable || d.isAlchemizable) d.getAlchemyValue(true) - nature else 0L
        return maxOf(bots, alch, 0L)
    }

    /**
     * The least one costs a player who buys: bought as it is ([cost]), or made by any recipe from inputs that are
     * themselves bought or made so, however many steps back. A recipe with several products (a set opened) makes none
     * of them cheaper here; it is judged whole.
     */
    private val least: Map<Int, Double> by lazy {
        val out = HashMap<Int, Double>()
        for (d in ItemDefinition.getDefinitions().values) if (d.isUnnoted) cost(d.id)?.let { out[d.id] = it.toDouble() }
        val all = recipes().filter { it.to.size == 1 }
        var moved = true; var rounds = 0
        while (moved && rounds++ < 50) {
            moved = false
            for (m in all) {
                val spent = m.from.sumOf { (id, n) -> (out[id] ?: return@sumOf Double.NaN) * n } + m.fee
                if (spent.isNaN()) continue
                val (id, n) = m.to[0]
                val each = spent / n
                if (each < (out[id] ?: Double.MAX_VALUE) - 0.001) { out[id] = each; moved = true }
            }
        }
        assertTrue(rounds < 50, "the costs never settled: a recipe chain makes something from nothing")
        out
    }

    /** What the recipe gains with every input bought or made at its least cost; null when an input can't be had so. */
    private fun gain(m: Make): Long? {
        val spent = m.from.sumOf { (id, n) -> (least[id] ?: return null) * n } + m.fee
        return Math.floor(m.to.sumOf { (id, n) -> pays(id) * n } - spent + 0.0001).toLong()
    }

    private fun recipes(): List<Make> {
        val out = ArrayList<Make>()
        fun add(what: String, from: List<Pair<Int, Int>>, to: List<Pair<Int, Int>>, fee: Int = 0) { out.add(Make(what, from, to, fee)) }
        fun items(l: Iterable<Item>) = l.map { it.id to it.amount }
        // Smithing, cannonballs, gold and silver work, scrolls, arrows, darts, bolts, crossbows (the batching chain's steps)
        for (s in Batching.chain) add("make ${s.name}", items(s.inputs), listOf(s.product to s.made))
        for (b in Bar.values()) add("smelt ${b.name}", items(b.ores.toList()), listOf(b.product.id to 1))
        // Herblore
        for (h in Herbs.values()) add("clean ${h.name}", listOf(h.herb.id to 1), listOf(h.product.id to 1))
        for (u in UnfinishedPotion.values()) add("mix ${u.name} (unf)", listOf(u.base.id to 1, u.ingredient.id to 1), listOf(u.potion.id to 1))
        for (f in FinishedPotion.values()) add("mix ${f.name}", listOf(f.unfinished.id to 1, f.ingredient.id to 1), listOf(f.potion.id to 1))
        // Crafting
        for (g in Gems.values()) add("cut ${g.name}", listOf(g.uncut.id to 1), listOf(g.gem.id to 1))
        for (t in TanningProduct.values()) add("tan ${t.name}", listOf(t.item to 1), listOf(t.product to 1))
        for (s in SpinningItem.values()) add("spin ${s.name}", listOf(s.need to 1), listOf(s.product to 1))
        for (g in GlassProduct.values()) add("blow ${g.name}", listOf(Items.MOLTEN_GLASS_1775 to 1), listOf(g.producedItemId to g.amount))
        for (b in BattlestaffListener.BattlestaffProduct.values()) add("staff ${b.name}", listOf(b.requiredOrbItemId to 1, Items.BATTLESTAFF_1391 to 1), listOf(b.producedItemId to b.amountProduced))
        for (s in StringJewelleryItems.values()) add("string ${s.name}", listOf(s.unstrung to 1, Items.BALL_OF_WOOL_1759 to 1), listOf(s.strung to 1))
        // Fletching
        for (s in StringableCraftInfo.values()) add("string ${s.name}", listOf(s.unstrungItemId to 1, (if (s.isCrossbow) Items.CROSSBOW_STRING_9438 else Items.BOW_STRING_1777) to 1), listOf(s.strungItemId to 1))
        for (l in LogCraftInfo.values()) if (!l.name.contains("SHAFT")) add("fletch ${l.name}", listOf(l.logItemId to 1), listOf(l.finishedItemId to 1))
        for (g in GemBoltsCraftInfo.values()) add("tip ${g.name}", listOf(g.untippedBoltItemId to 1, g.tipItemId to 1), listOf(g.tippedBoltItemId to 1))
        // Cooking, planks
        for (c in CookableItems.values()) add("cook ${c.name}", listOf(c.raw to 1), listOf(c.cooked to 1))
        for (p in PlankType.values()) add("plank ${p.name}", listOf(p.log.id to 1), listOf(p.plank.id to 1), p.price * 10 / 7) // the sawmill's fee; the Lunar spell's is 70% of it and its runes cost more than the rest
        // The exchange's clerks swap a set and its pieces for nothing
        for (s in GEItemSet.values()) {
            if (s.itemId < 0) continue
            add("open ${s.name}", listOf(s.itemId to 1), s.components.map { it to 1 })
            add("box ${s.name}", s.components.map { it to 1 }, listOf(s.itemId to 1))
        }
        // The turns that take no skill at all (RooscapeValuesTest judges each alone; here they join the chains)
        for (set in content.item.BarrowsEquipment.getAllEquipmentSets()) {
            val d = content.item.BarrowsEquipment.getDefinition(set.first()) ?: continue
            add("mend ${d.repairedId}", listOf(d.brokenId to 1), listOf(d.repairedId to 1), d.baseRepairCost)
        }
        val restored = setOf(content.data.ChargedItem.AMULET_OF_GLORY, content.data.ChargedItem.SKILLS_NECKLACE, content.data.ChargedItem.COMBAT_BRACELET)
        for (c in content.data.ChargedItem.values()) for (a in c.ids) for (b in c.ids) {
            if (a == b) continue
            val down = (content.data.ChargedItem.getCharge(a) ?: 0) > (content.data.ChargedItem.getCharge(b) ?: 0)
            if (down || c in restored) add("charges $a", listOf(a to 1), listOf(b to 1))
        }
        for ((a, b) in listOf(1637 to 2550, 1656 to 3853, 1694 to 1727, 11072 to 11074, 1639 to 2552, 1658 to 5521, 1696 to 1729,
            11076 to 11079, 1641 to 2568, 1660 to 11194, 1698 to 1725, 11085 to 11088, 1643 to 2570, 1662 to 11090, 1700 to 1731,
            11092 to 11095, 1645 to 2572, 1664 to 11113, 1702 to 1704, 11115 to 11126, 6575 to 6583, 6577 to 11128, 6581 to 6585, 11130 to 11133))
            add("enchant $a", listOf(a to 1), listOf(b to 1))
        for (k in content.skill.cooking.CalquatDecant.calquatDrinks.values) {
            for ((i, keg) in listOf(k.oneDose, k.twoDose, k.threeDose, k.fourDose).withIndex()) add("pour $keg", listOf(keg to 1, Items.BEER_GLASS_1919 to i + 1), listOf(k.glass to i + 1))
            for ((i, keg) in listOf(k.oneMature, k.twoMature, k.threeMature, k.fourMature).withIndex()) add("pour $keg", listOf(keg to 1, Items.BEER_GLASS_1919 to i + 1), listOf(k.matureGlass to i + 1))
        }
        add("bless", listOf(13754 to 1, 13734 to 1), listOf(13736 to 1))
        add("split 2kg", listOf(6981 to 1), listOf(6979 to 4))
        for ((a, b) in listOf(229 to 227, 1925 to 1929, 1935 to 1937, 1923 to 1921)) add("fill $a", listOf(a to 1), listOf(b to 1))
        // Pieces put together by hand
        add("godsword blade", listOf(11710 to 1, 11712 to 1, 11714 to 1), listOf(11690 to 1))
        for ((hilt, sword) in listOf(11702 to 11694, 11704 to 11696, 11706 to 11698, 11708 to 11700)) add("godsword $sword", listOf(11690 to 1, hilt to 1), listOf(sword to 1))
        add("dragon sq shield", listOf(2366 to 1, 2368 to 1), listOf(1187 to 1))
        add("dragonfire shield", listOf(11286 to 1, 1540 to 1), listOf(11284 to 1))
        for ((sigil, shield) in listOf(13746 to 13738, 13748 to 13740, 13750 to 13742, 13752 to 13744)) add("spirit shield $shield", listOf(13736 to 1, sigil to 1), listOf(shield to 1))
        add("crystal key", listOf(985 to 1, 987 to 1), listOf(989 to 1))
        add("dragon platebody", listOf(14472 to 1, 14474 to 1, 14476 to 1), listOf(14479 to 1))
        return out
    }

    private fun show(m: Make, g: Long) = "${m.what}: ${m.from.joinToString(" + ") { "${it.second} x ${name(it.first)} ${if ((least[it.first] ?: 0.0) < (cost(it.first) ?: Long.MAX_VALUE) - 0.001) "made at" else "at"} ${Math.ceil(least[it.first] ?: 0.0).toLong()}" }}${if (m.fee > 0) " + ${m.fee} coins" else ""} -> ${m.to.joinToString(" + ") { "${it.second} x ${name(it.first)} at ${pays(it.first)}" }} gains $g"

    @Test fun nothingMadeFromBoughtGoodsTurnsIntoMoreCoinsThanTheyCost() {
        val all = recipes()
        val judged = all.mapNotNull { m -> gain(m)?.let { m to it } }
        assertTrue(judged.size > 400, "only ${judged.size} of ${all.size} recipes could be judged")
        val paying = judged.filter { it.second > 0 && it.first.what !in ALLOWED }.sortedByDescending { it.second }
        assertEquals(emptyList<String>(), paying.map { (m, g) -> show(m, g) }, "${paying.size} of ${judged.size} recipes pay")
    }

    @Test fun nothingBoughtAlchsOrSellsToTheBotsForMoreThanItCost() {
        val loops = ArrayList<String>()
        for (d in ItemDefinition.getDefinitions().values) {
            if (!d.isUnnoted || !d.isTradeable || d.id == Items.COINS_995) continue
            val c = cost(d.id) ?: continue
            val p = pays(d.id)
            if (p > c) loops.add("${name(d.id)}: bought for $c, turns into $p")
        }
        assertEquals(emptyList<String>(), loops)
    }

    @Test fun theBotsNeverPayMoreForAnItemThanTheySellItFor() {
        val wrong = ArrayList<String>()
        var seen = 0
        for (d in ItemDefinition.getDefinitions().values) {
            if (!d.isUnnoted || !listed(d.id)) continue
            seen++
            val bid = BotMarket.bid(d.id)
            if (BotMarket.alwaysSells(d.id) && bid >= BotMarket.ask(d.id) && bid > 1) wrong.add("${name(d.id)}: bid $bid, ask ${BotMarket.ask(d.id)}")
        }
        assertTrue(seen > 2500, "only $seen items on the exchange")
        assertEquals(emptyList<String>(), wrong)
    }

    @Test fun everyItemOnTheExchangeHasABuyLimitAndABoundedHourlySale() {
        val wrong = ArrayList<String>()
        for (d in ItemDefinition.getDefinitions().values) {
            if (!d.isUnnoted || !listed(d.id)) continue
            if (platform.market.BuyLimit.limit(d.id) < 1) wrong.add("${name(d.id)}: no buy limit")
            // what one account can sell the bots of one item in an hour is the cap dial, or a single item when one is dearer
            val hour = BotMarket.capPerHour(d.id).toLong() * BotMarket.bid(d.id)
            if (BotMarket.capPerHour(d.id) > 1 && hour > 2L * platform.scaling.Preset.long("ge_bot_hourly_cap")) wrong.add("${name(d.id)}: $hour coins an hour")
        }
        assertEquals(emptyList<String>(), wrong)
    }
}
