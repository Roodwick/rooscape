import content.event.random.RandomEvents
import content.event.random.RooscapeRandomEvents
import core.api.*
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.Items

/** Rooscape (with the game cache): the strange box is never rolled; a box already held opens to a prize or drops away. */
class StrangeBoxOffTests {
    init { TestUtils.preTestSetup() }

    @Test fun theStrangeBoxIsNeverRolled() {
        assertFalse(RandomEvents.nonSkillList.contains(RandomEvents.STRANGE_BOX))
        assertFalse(RandomEvents.skillMap.values.any { it.contains(RandomEvents.STRANGE_BOX) })
        repeat(500) { assertFalse(RandomEvents.getNonSkillRandom() == RandomEvents.STRANGE_BOX) }
        assertTrue(RandomEvents.nonSkillList.contains(RandomEvents.OLD_MAN_GIFT)) // every other event stays
    }

    @Test fun aHeldBoxOpensToAPrizeAndIsGone() {
        TestUtils.getMockPlayer("rsboxopen").use { p ->
            addItem(p, Items.STRANGE_BOX_3062)
            RooscapeRandomEvents.openStrangeBox(p)
            assertEquals(0, amountInInventory(p, Items.STRANGE_BOX_3062))
            assertTrue(freeSlots(p) < 28) // the prize
        }
    }

    @Test fun aHeldBoxDropsAwayWithNoNewOne() {
        TestUtils.getMockPlayer("rsboxdrop").use { p ->
            addItem(p, Items.STRANGE_BOX_3062)
            RooscapeRandomEvents.dropStrangeBox(p)
            assertEquals(0, amountInInventory(p, Items.STRANGE_BOX_3062))
            assertEquals(28, freeSlots(p))
        }
    }
}
