package tests

import TestUtils
import content.minigame.dungeoneering.DgSpellbook
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.combat.equipment.WeaponInterface
import core.game.node.entity.player.Player
import core.game.node.entity.player.info.Rights
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

/**
 * Rooscape: a spell set to autocast from Daemonheim's own book is cast from a spell's range.
 *
 * The book's Autocast stored the spell and never told the fight, so the fight still measured the staff's reach,
 * walked the player beside the monster and only then cast (Toddwick, 2026-12-15).
 */
class RooscapeDgAutocastTest {
    companion object { init { TestUtils.preTestSetup(); content.skill.magic.AirSpell().newInstance(null) } } // a lean world's class scan does not find the spells

    private val made = ArrayList<Player>()

    /** A mage with a staff in hand and no autocast spell. The book's Autocast asks for no floor, so none is built. */
    private fun mage(name: String) = TestUtils.getMockPlayer("rdga-$name", rights = Rights.REGULAR_PLAYER).also { p ->
        made.add(p)
        p.inventory.clear(); p.equipment.clear()
        p.skills.setStaticLevel(Skills.MAGIC, 99); p.skills.setLevel(Skills.MAGIC, 99)
        p.equipment.replace(Item(STAFF_OF_AIR), 3)
        p.getExtension<WeaponInterface>(WeaponInterface::class.java).updateInterface()
        p.properties.autocastSpell = null
        p.properties.combatPulse.updateStyle()
        assertEquals(CombatStyle.MELEE, p.properties.combatPulse.style, "a staff with no spell is swung")
    }

    private val STAFF_OF_AIR = 1381

    /** The book's first button that is a combat spell. */
    private fun aSpellButton(): Int = (0..200).first { DgSpellbook.combat(it) != null }

    @AfterEach fun after() { made.forEach { (it as AutoCloseable).close() } }

    @Test fun autocast_from_the_book_makes_the_fight_a_magic_one_at_once() {
        val p = mage("on")
        assertTrue(DgSpellbook.button(p, 155, aSpellButton()))
        assertNotNull(p.properties.autocastSpell, "the spell is set")
        assertEquals(CombatStyle.MAGIC, p.properties.combatPulse.style, "and the fight measures a spell's range")
        assertEquals(CombatStyle.MAGIC, p.getSwingHandler(false).type, "the handler that decides how near to walk")
    }

    @Test fun autocast_turned_off_in_the_book_gives_the_staff_its_own_reach_back() {
        val p = mage("off")
        val c = aSpellButton()
        DgSpellbook.button(p, 155, c); DgSpellbook.button(p, 155, c)
        assertNull(p.properties.autocastSpell, "the same spell again turns it off")
        assertEquals(CombatStyle.MELEE, p.properties.combatPulse.style)
    }

    @Test fun the_marked_line_is_in_the_books_autocast() {
        val src = listOf("src/main/content/minigame/dungeoneering/DgSpellbook.kt", "server/src/main/content/minigame/dungeoneering/DgSpellbook.kt")
            .map(::File).firstOrNull { it.isFile } ?: return
        val body = src.readText().substringAfter("private fun autocast(p: Player, spell: CombatSpell) {").substringBefore("\n    }")
        assertTrue("combatPulse.updateStyle() // Rooscape:" in body, "DgSpellbook.autocast tells the fight (Rooscape's one line)")
    }
}
