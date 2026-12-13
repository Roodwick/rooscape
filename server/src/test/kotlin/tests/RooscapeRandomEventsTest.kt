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

    /** Where random events never come: the two hooks in upstream's files, and the places named by hand. */
    @Test fun theNoEventPlaceHooksAreInUpstreamsFiles() {
        val macro = File("src/main/core/game/system/timer/impl/AntiMacro.kt").readText()
        val spawn = macro.substring(macro.indexOf("private fun canSpawn"))
        assertTrue(spawn.substring(0, spawn.indexOf("return true")).contains("if (entity is Player && content.event.random.RooscapeRandomEvents.blocked(entity)) return false"))
        val npc = File(src, "RandomEventNPC.kt").readText()
        val tick = npc.substring(npc.indexOf("override fun tick()"), npc.indexOf("override fun init()"))
        assertTrue(tick.contains("if (!finalized && RooscapeRandomEvents.walkedInto(player)) { terminate(); return }"))
        val camp = File("src/main/content/quest/thetouristrap/MiningCampZone.java").readText()
        assertTrue(camp.contains("package content.quest.")) // a quest zone by its package, as questPlace reads it
        assertTrue(RooscapeRandomEvents.PLACES.any { it.name.startsWith("Desert mining camp") && it.borders.insideBorder(3285, 3034) }) // the camp's jail
        assertTrue(RooscapeRandomEvents.PLACES.any { it.borders.insideBorder(3290, 9440) }) // its mine
        assertTrue(File("src/main/core/plugin/ClassScanner.kt").readText().contains("clazz.javaClass.simpleName + \"MapArea\"")) // MapArea zone names, as questPlace reads them
    }
}
