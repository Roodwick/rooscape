package platform.market

import core.ServerConstants
import core.api.log
import core.cache.def.impl.ItemDefinition
import core.game.ge.GEDB
import core.tools.Log
import org.json.simple.JSONObject
import org.json.simple.parser.JSONParser
import java.io.File

/**
 * Rooscape's own item values (data/academy/rooscape-item-values.json), set over the remap's ([Values]) at startup.
 * The remap prices each item on its own from one of three sources (2009's exchange, today's OSRS exchange, the cache's
 * value), so two forms of one item could land far apart: an Amulet of glory(4) at 11,830 beside the uncharged one at
 * 45,700, a worn-out Dharok's helm at 270,253 that Bob mends into a 3,300,000 one. Where one form turns into the other
 * for little or nothing (charges, a mend, a cleaning cloth, a keg poured into glasses, an enchantment), the bots sold
 * the cheap form and bought the dear one. The file holds one value per item, grouped by the rule that set it (its
 * "rules"); everyday tools are back at the cache's own shop price. RooscapeValuesTest holds the rules themselves and
 * fails when a later remap opens such a gap again.
 *
 * Like the remap, a value is the item's everywhere (shops, the guide the bots trade around); alchemy keeps paying the
 * cache's own. The guide of each item in the file is set to its value once per version of the file (the version is
 * remembered beside the exchange's database, apart from the remap's).
 */
object RooscapeValues {
    var version: String? = null; private set
    var items: Map<Int, Int> = emptyMap(); private set

    /** After [Values.apply]: the file's values onto the item definitions, a note's with its item's. */
    @JvmStatic fun apply() {
        val f = File(ServerConstants.DATA_PATH, "academy/rooscape-item-values.json")
        if (!f.exists()) return
        val root = f.reader().use { JSONParser().parse(it) } as JSONObject
        version = root["version"]?.toString()
        items = (root["items"] as Map<*, *>).entries.associate { (k, v) -> k.toString().toInt() to (v as Number).toInt() }
        var set = 0
        for ((id, value) in items) {
            val def = ItemDefinition.forId(id) ?: continue
            if (value < 1) continue
            def.value = value
            if (def.noteId > -1) ItemDefinition.forId(def.noteId)?.value = value
            set++
        }
        Classes.valuesChanged() // a shop's price is its item's value
        log(RooscapeValues::class.java, Log.INFO, "Rooscape item values $version: $set items set")
    }

    /** After [Values.resetGuides]: once per version of the file, the guide of each of its items becomes its value. */
    @JvmStatic fun resetGuides() {
        val v = version ?: return
        val mark = File(ServerConstants.GRAND_EXCHANGE_DATA_PATH ?: return, "rooscape-values-version")
        if (mark.exists() && mark.readText().trim() == v) return
        GEDB.run { conn ->
            val u = conn.prepareStatement("UPDATE price_index SET value = ?, total_value = ?, unique_trades = ${Values.GUIDE_WEIGHT} WHERE item_id = ?")
            for (id in items.keys) {
                val value = ItemDefinition.forId(id)?.value ?: continue
                if (value < 1) continue
                u.setInt(1, value); u.setLong(2, value.toLong() * Values.GUIDE_WEIGHT); u.setInt(3, id); u.addBatch()
            }
            u.executeBatch()
        }
        mark.parentFile?.mkdirs()
        mark.writeText(v)
        log(RooscapeValues::class.java, Log.INFO, "GE guide prices of ${items.size} items set to the Rooscape values $v")
    }
}
