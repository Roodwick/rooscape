package tests

import TestUtils
import content.minigame.dungeoneering.DgSpellbook
import content.minigame.dungeoneering.RooscapeDg
import content.skill.magic.SpellUtils
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.SpellBookManager.SpellBook
import core.game.node.item.Item
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

/**
 * Rooscape: every Daemonheim elemental staff, plain, empowered or bound, is endless runes of its element in Daemonheim's
 * book, and the book's counts say so (the cache tool's RooscapeStaffRunes edits clientscript 19). Toddwick 2026-12-17:
 * a wielded water staff showed "0/2" water runes in red.
 */
class RooscapeDgStaffTest {
    companion object { init { TestUtils.preTestSetup() } }

    private val made = ArrayList<Player>()
    @AfterEach fun after() { made.forEach { (it as AutoCloseable).close() } }

    /** A Daemonheim mage wielding [staff], with [pack] in the pack. */
    private fun mage(name: String, staff: Int?, vararg pack: Item) = TestUtils.getMockPlayer("rdgs-$name").also { p ->
        made.add(p)
        p.inventory.clear(); p.equipment.clear()
        p.spellBookManager.setSpellBook(SpellBook.DUNGEONEERING)
        if (staff != null) p.equipment.replace(Item(staff), 3)
        pack.forEach { p.inventory.add(it) }
    }

    private val ELEMENTS = mapOf(19180 to 556, 19181 to 555, 19182 to 557, 19183 to 554) // Daemonheim's rune to the surface's
    private val CHAOS = 19185

    private fun staves(rune: Int) = DgSpellbook.STAVES.getValue(rune).toList() + RooscapeDg.BOUND_STAVES.getValue(rune).toList()

    @Test fun every_elemental_staff_is_endless_runes_of_its_element() {
        for ((rune, surface) in ELEMENTS) for (staff in staves(rune)) {
            val p = mage("$staff", staff, Item(CHAOS, 1))
            assertNull(SpellUtils.hasRunes(p, arrayOf(Item(surface, 2), Item(562, 1))), "staff $staff gives rune $rune")
            assertEquals(listOf(CHAOS), p.getAttribute<List<Item>>("spell:runes").map { it.id }, "staff $staff: only the chaos rune is taken")
        }
    }

    @Test fun a_staff_gives_no_other_element() {
        val p = mage("other", RooscapeDg.BOUND_STAVES.getValue(19181)[0], Item(CHAOS, 1))
        assertNotNull(SpellUtils.hasRunes(p, arrayOf(Item(556, 2), Item(562, 1))), "a bound water staff is no air runes")
    }

    @Test fun without_a_staff_the_pack_pays() {
        val p = mage("none", null, Item(19181, 2), Item(CHAOS, 1))
        assertNull(SpellUtils.hasRunes(p, arrayOf(Item(555, 2), Item(562, 1))))
        assertEquals(setOf(19181, CHAOS), p.getAttribute<List<Item>>("spell:runes").map { it.id }.toSet())
    }

    /** 601's obj files (ours - 1400) name each bound staff "<Element> staff (b)", empowered second. */
    @Test fun the_bound_staves_are_the_cache_s_own() {
        val names = mapOf(19180 to "Air", 19181 to "Water", 19182 to "Earth", 19183 to "Fire")
        for ((rune, ids) in RooscapeDg.BOUND_STAVES) {
            fun named(id: Int) = String(File("tools/cache/rs601/obj/${id - 1400}.dat").readBytes(), Charsets.ISO_8859_1)
            assertTrue(named(ids[0]).contains("${names[rune]} staff (b)"), "${ids[0]}")
            assertTrue(named(ids[1]).contains("Empowered ${names[rune]!!.lowercase()} staff (b)"), "${ids[1]}")
        }
    }

    /** The book's counts (the cache tool) name the same staves the server casts with. */
    @Test fun the_book_counts_the_same_staves() {
        val tool = File("tools/cache/src/RooscapeStaffRunes.kt").readText()
        for (rune in ELEMENTS.keys) {
            val line = tool.lines().first { it.trim().startsWith("$rune to listOf(") }
            assertEquals(staves(rune).toSet(), Regex("\\d+").findAll(line.substringAfter("listOf(").substringBefore(")")).map { it.value.toInt() }.toSet(), "$rune")
        }
        assertTrue(File("tools/cache/src/CacheEdit.kt").readText().contains("    editStaffRunes(root, dryRun) // Rooscape:"))
        assertTrue(File("src/main/content/minigame/dungeoneering/DgSpellbook.kt").readText()
            .contains("return weapon.id in staves || RooscapeDg.boundStaff(rune, weapon.id) // Rooscape:"))
    }
}
