package tests

import content.minigame.dungeoneering.RooscapeDg
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

/**
 * Rooscape: the faults the puzzle review of 2026-12-16 found. A menu never asks for more than five lines, and
 * the marked lines stand in upstream's files.
 */
class RooscapeDgPuzzlesTest {
    private val herbs = listOf("Corianger", "Explosemary", "Parslay", "Cardamaim", "Papreaper", "Slaughtercress")

    @Test fun six_herbs_are_paged_into_menus_the_chatbox_can_show() {
        assertEquals(herbs.take(4) + RooscapeDg.MORE, RooscapeDg.page(herbs, 0))
        assertEquals(herbs.drop(4), RooscapeDg.page(herbs, 4))
        // every herb can be reached, and each exactly once
        val reached = ArrayList<Int>()
        var from = 0
        while (true) {
            val page = RooscapeDg.page(herbs, from)
            assertTrue(page.size in 2..5, "a menu of ${page.size} lines opens nothing")
            var more = false
            for (i in page.indices) when (val k = RooscapeDg.picked(herbs, from, i)) { -1 -> more = true; null -> error("line $i picks nothing"); else -> reached += k }
            if (!more) break
            from += 4
        }
        assertEquals(herbs.indices.toList(), reached)
        assertNull(RooscapeDg.picked(herbs, 4, 2), "a button past the page picks nothing")
    }

    @Test fun any_count_of_choices_pages_into_menus_of_two_to_five() {
        for (n in 2..40) {
            val labels = (0 until n).map { "c$it" }
            var from = 0
            val reached = ArrayList<Int>()
            while (true) {
                val page = RooscapeDg.page(labels, from)
                assertTrue(page.size in 2..5, "$n choices: a page of ${page.size}")
                val picks = page.indices.map { RooscapeDg.picked(labels, from, it) }
                reached += picks.filterNotNull().filter { it >= 0 }
                if (-1 !in picks) break
                from += 4
            }
            assertEquals(labels.indices.toList(), reached, "$n choices")
        }
    }

    private fun source(name: String): String? = listOf("src/main/content/minigame/dungeoneering/$name", "server/src/main/content/minigame/dungeoneering/$name")
        .map(::File).firstOrNull { it.isFile }?.readText()

    @Test fun the_herb_patch_pages_its_herbs() {
        val poltergeist = source("Poltergeist.kt") ?: return
        assertTrue("RooscapeDg.choose(p, \"Which herb?\", Herb.values().map { it.title }) { take(p, Herb.values()[it]) } // Rooscape:" in poltergeist, "the herb patch pages its herbs")
        assertFalse("sendDialogueOptions(p, \"Which herb?\"" in poltergeist, "the six-line menu is gone")
    }

    @Test fun a_moved_blocks_room_looks_again_once_it_has_stepped() {
        val recess = source("ColouredRecess.kt") ?: return
        assertTrue("RooscapeDg.later(2) { check() } // Rooscape:" in recess)
        // not as the block's own task: that would take the place of the one that shuts its new tile
        assertFalse("runTask(n, 2)" in recess)
    }

    @Test fun quick_switch_with_one_other_class_switches() {
        val kinship = source("KinshipClasses.kt") ?: return
        assertTrue("if (list.size == 1) { say(p, switchTo(p, list[0])" in kinship)
        assertTrue(kinship.indexOf("if (list.size == 1) { say(p, switchTo(p, list[0])") < kinship.indexOf("pick(p, list.map { it.title })"), "before the menu is asked for")
    }
}
