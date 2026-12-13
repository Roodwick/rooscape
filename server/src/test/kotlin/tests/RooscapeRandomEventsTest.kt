import content.event.random.RooscapeRandomEvents
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

/**
 * Rooscape: the strange box random event stays off. Needs no game cache (the upstream check runs it in a bare
 * container); StrangeBoxOffTests, with the cache, checks what a player sees.
 */
class RooscapeRandomEventsTest {
    private val src = File("src/main/content/event/random")

    @Test fun theStrangeBoxIsOff() {
        assertTrue("STRANGE_BOX" in RooscapeRandomEvents.OFF)
        assertTrue(RooscapeRandomEvents.strangeBoxOff())
        assertTrue(File(src, "RandomEvents.kt").readText().contains("    STRANGE_BOX(npc = StrangeBoxNPC())")) // the name OFF holds
    }

    /** The lines Rooscape adds to upstream's files: an update that drops one fails here. */
    @Test fun theHooksAreInUpstreamsFiles() {
        val events = File(src, "RandomEvents.kt").readText()
        val hook = events.indexOf("if (RooscapeRandomEvents.off(event)) continue")
        assertTrue(hook > 0)
        assertTrue(hook < events.indexOf("nonSkillList.add (event)") && hook < events.indexOf("list.add (event)")) // before the pools are filled
        val box = File(src, "StrangeBox.kt").readText()
        assertTrue(box.contains("if (RooscapeRandomEvents.strangeBoxOff()) { RooscapeRandomEvents.openStrangeBox(player); return@on true }"))
        assertTrue(box.contains("if (RooscapeRandomEvents.strangeBoxOff()) { RooscapeRandomEvents.dropStrangeBox(player); return@on true }"))
        assertTrue(box.contains("inInventory(entity, Items.STRANGE_BOX_3062) && !RooscapeRandomEvents.strangeBoxOff()"))
    }
}
