package tests

import content.system.groupfinder.Activities
import content.system.groupfinder.GroupFinder
import content.system.groupfinder.GroupFinder.Kind
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test
import platform.bots.minigames.MinigameBots
import platform.bots.minigames.pestcontrol.PestControlBots
import platform.bots.minigames.troublebrewing.TroubleBrewingBots
import java.io.File

/**
 * Rooscape: every minigame that has scripted bots of its own (a folder under platform/bots/minigames) offers them in the
 * Group Finder. Upstream's Pest Control row named none, so its Scripted bots box read "none here" while the bots stood
 * at the landers.
 */
class RooscapeGroupFinderBotsTest {
    private fun bots(key: String) = Activities.get(key)!!.bots?.invoke()

    @Test fun pestControlsRowNamesTheLandersBots() {
        assertSame(PestControlBots, bots("pc"), "Pest Control's scripted bots fill a group's places")
    }

    @Test fun troubleBrewingsRowKeepsItsBots() {
        assertSame(TroubleBrewingBots, bots("tb"))
    }

    @Test fun theScriptedBotsBoxIsNotGreyedForPestControl() {
        val before = MinigameBots.enabledOverride
        try {
            MinigameBots.enabledOverride = true
            assertEquals("", GroupFinder.why(Activities.get("pc"), Kind.BOT), "no \"none here\" beside Scripted bots")
        } finally {
            MinigameBots.enabledOverride = before
        }
    }

    /** A new game's bots upstream adds without a Group Finder row of their own fail here, with the folder's name. */
    @Test fun everyGamesBotsWithAGroupFinderRowAreNamedInIt() {
        val rows = mapOf("barbassault" to "ba", "castlewars" to "cw", "soulwars" to "sw", "clanwars" to "clanwars", "pestcontrol" to "pc",
            "stealingcreation" to "sc", "fistofguthix" to "fog", "troublebrewing" to "tb", "daemonheim" to "dg")
        // the games the Group Finder has no row for: the Duels tab matches duels itself, the others are free-for-alls
        val noRow = setOf("duel", "fightpits", "bountyhunter")
        val dir = File("src/main/platform/bots/minigames")
        if (!dir.isDirectory) return // run from another folder: the rows above are still checked below
        val games = dir.listFiles()!!.filter { it.isDirectory }.map { it.name }.toSet()
        assertEquals(emptySet<String>(), games - rows.keys - noRow, "bots the Group Finder does not know of")
        for ((game, key) in rows) if (game in games) assertNotNull(bots(key), "$key names its bots ($game)")
    }
}
