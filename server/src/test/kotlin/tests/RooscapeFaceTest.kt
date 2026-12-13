import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import platform.bots.RooscapeFace
import java.io.File

/**
 * Rooscape: a bot stops facing its trade partner once the trade is over (bots that kept turning after whoever they had
 * traded with, a person or another bot). Needs no game cache (the upstream check runs it).
 */
class RooscapeFaceTest {
    private val partner = Any()
    private val someoneElse = Any()

    @Test fun theFaceStaysWhileTheTradeIsOn() {
        assertTrue(RooscapeFace.keep(true, partner, trading = partner, asked = null, partner = null), "trade screens open")
        assertTrue(RooscapeFace.keep(true, partner, trading = null, asked = partner, partner = null), "their request is waiting")
        assertTrue(RooscapeFace.keep(true, partner, trading = null, asked = null, partner = partner), "a crowd bot-to-bot trade")
    }

    @Test fun theFaceGoesOnceTheTradeIsOver() {
        assertFalse(RooscapeFace.keep(true, partner, null, null, null), "nothing left with them")
        assertFalse(RooscapeFace.keep(true, partner, someoneElse, someoneElse, someoneElse), "busy with someone else now")
        assertFalse(RooscapeFace.keep(false, partner, partner, partner, partner), "they logged out")
    }

    @Test fun theBotsFaceThroughRooscapeFace() {
        val trade = File("src/main/platform/bots/BotTrade.kt").readText()
        val crowd = File("src/main/platform/bots/minigames/Crowd.kt").readText()
        assertTrue(trade.contains("RooscapeFace.check(bot) // Rooscape"), "BotTrade.think no longer lets go of a finished trade's face")
        assertTrue(trade.contains("RooscapeFace.hold(bot, who) // Rooscape"), "BotTrade.think no longer faces a person's request through RooscapeFace")
        assertTrue(crowd.contains("platform.bots.RooscapeFace.hold(bot, other.player) // Rooscape"), "Crowd.trade no longer faces its partner through RooscapeFace")
        // a new plain face() on a trade partner (an upstream change) would be sticky again
        assertFalse(Regex("""\bp\.face\(who\)|player\.face\(other\.player\)""").containsMatchIn(trade.replace("was p.face(who)", "") + crowd.replace("was bot.player.face(other.player)", "")),
            "a plain face() on a trade partner is back: route it through RooscapeFace.hold")
        assertTrue(trade.contains("REQ = \"${RooscapeFace.REQ}\""), "BotTrade's waiting-request attribute changed name: update RooscapeFace.REQ")
    }
}
