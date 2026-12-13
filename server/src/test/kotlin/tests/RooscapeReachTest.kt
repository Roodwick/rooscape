import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import platform.bots.RooscapeReach
import java.io.File

/**
 * Rooscape: bots go only for what they can walk to, and one caught walking back and forth gives up (RooscapeReach).
 * Needs no game cache (the upstream check runs it); RooscapeReachMapTests replays the Lumbridge cases on the real map.
 */
class RooscapeReachTest {
    private fun track(f: (Int) -> Pair<Int, Int>): Pair<IntArray, IntArray> {
        val xs = IntArray(RooscapeReach.WINDOW); val ys = IntArray(RooscapeReach.WINDOW)
        for (i in xs.indices) { val (x, y) = f(i); xs[i] = x; ys[i] = y }
        return xs to ys
    }

    /** The duck case: up and down the bank, a tile a tick, six tiles each way. */
    @Test fun upAndDownTheBankIsALoop() {
        val (xs, ys) = track { i -> val k = i % 12; 3246 + (if (k < 6) k else 12 - k) to 3226 + (if (k < 6) k / 2 else (12 - k) / 2) }
        assertTrue(RooscapeReach.looping(xs, ys))
    }

    @Test fun aLongWalkIsNotALoop() {
        val (xs, ys) = track { i -> 3200 + i to 3200 }
        assertFalse(RooscapeReach.looping(xs, ys))
    }

    /** A lobby's milling: a tile now and then around one spot (Castle Wars, Pest Control, a bank's crowd). */
    @Test fun millingAboutASpotIsNotALoop() {
        val (xs, ys) = track { i -> 3220 + (if ((i / 4) % 2 == 0) 0 else 1) to 3218 }
        assertFalse(RooscapeReach.looping(xs, ys))
    }

    @Test fun aFightThatStaysPutIsNotALoop() {
        val (xs, ys) = track { _ -> 3250 to 3240 }
        assertFalse(RooscapeReach.looping(xs, ys))
    }

    @Test fun aTeleportResetsTheJudgement() {
        val (xs, ys) = track { i -> val k = i % 12; (if (i == 25) 1000 else 3246 + (if (k < 6) k else 12 - k)) to 3226 }
        assertFalse(RooscapeReach.looping(xs, ys))
    }

    /** Every hook is still in place after an upstream update. */
    @Test fun theHooksAreInPlace() {
        fun has(path: String, text: String) = assertTrue(File(path).readText().contains(text), "$path lost its RooscapeReach hook: $text")
        has("src/main/platform/bots/world/WorldBots.kt", "firstOrNull { platform.bots.RooscapeReach.usable(p, it) }")
        has("src/main/platform/bots/minigames/MinigameBot.kt", "platform.bots.RooscapeReach.open(player, to)) walkTo(to)")
        has("src/main/platform/bots/minigames/Crowd.kt", "platform.bots.RooscapeReach.open(centre, it, platform.bots.RooscapeReach.STEPS)")
        has("src/main/platform/bots/minigames/Crowd.kt", "platform.bots.RooscapeReach.open(bot.player, it.player.location)")
        has("src/main/platform/bots/minigames/PopulationController.kt", "if (platform.bots.RooscapeReach.watch(b.player, b)) continue")
        has("src/main/core/game/bots/GeneralBotCreator.kt", "platform.bots.RooscapeReach.watch(botScript.bot)")
        has("src/main/core/game/bots/ScriptAPI.kt", "platform.bots.RooscapeReach.usable(entity, it)")
        has("src/main/core/game/bots/ScriptAPI.kt", "!platform.bots.RooscapeReach.usable(bot, item)")
        has("src/main/platform/live/Health.kt", "\"botLoops\" to platform.bots.RooscapeReach.loops")
        has("src/main/platform/live/Live.kt", "route(\"/api/bots\")")
    }
}
