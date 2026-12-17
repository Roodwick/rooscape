package tests

import TestUtils
import core.game.node.item.GroundItem
import core.game.node.item.Item
import core.game.world.map.Location
import core.game.world.update.flag.chunk.ItemUpdateFlag
import core.net.packet.IoBuffer
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

/** Rooscape: what a player drops on a Daemonheim floor (put down for everyone at once) shows to the dropper too. */
class RooscapeDgDropTest {
    companion object { init { TestUtils.preTestSetup() } }

    private fun sent(g: GroundItem, to: core.game.node.entity.player.Player): Int {
        val b = IoBuffer()
        ItemUpdateFlag(g, ItemUpdateFlag.CONSTRUCT_TYPE).writeDynamic(b, to)
        return b.toByteBuffer().position()
    }

    @Test fun an_item_put_down_for_everyone_is_sent_to_its_dropper() {
        TestUtils.getMockPlayer("rdg-drop").use { p ->
            val at = Location.create(3222, 3222, 0)
            val shared = GroundItem(Item(1351), at, p).also { it.forceVisible = true }
            assertTrue(sent(shared, p) > 0, "the dropper is told of an item everyone sees at once")
            val own = GroundItem(Item(1351), at, p)
            assertEquals(0, sent(own, p), "an ordinary drop the dropper was already sent privately is not sent twice")
        }
    }

    @Test fun the_marked_line_is_in_upstreams_file() {
        val s = File("src/main/core/game/world/update/flag/chunk/ItemUpdateFlag.java").readText()
        assertTrue(s.contains("!item.forceVisible && item.droppedBy((Player) e)) { // Rooscape:"))
    }
}
