import core.game.system.communication.ClanRank
import core.game.system.communication.CommunicationInfo
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

/**
 * Rooscape: the friends list loads and the global chat channel can be joined (platform.accounts.RooscapeSocial).
 * Needs no game cache (the upstream check runs it in a bare container).
 */
class RooscapeSocialTest {
    private val src = File("src/main")

    /** The server's own channel ("-1,-1,7,7"): anyone joins and talks, and no rank is ever null (enter threw on it). */
    @Test fun theDefaultChannelLetsAnyoneIn() {
        val reqs = CommunicationInfo.parseClanRequirements("-1,-1,7,7")
        assertEquals(ClanRank.NONE, reqs[0])
        assertEquals(ClanRank.NONE, reqs[1])
        assertTrue(reqs.all { it != null })
    }

    /** A player's own settings read as before. */
    @Test fun aPlayersSettingsAreUnchanged() {
        val reqs = CommunicationInfo.parseClanRequirements("1,0,8,9,0")
        assertEquals(listOf(ClanRank.FRIEND, ClanRank.NONE, ClanRank.OWNER, ClanRank.ADMINISTRATOR), reqs.toList())
    }

    @Test fun nothingIsLeftEmpty() {
        assertEquals(listOf(ClanRank.NONE, ClanRank.NONE, ClanRank.OWNER, ClanRank.ADMINISTRATOR), CommunicationInfo.parseClanRequirements("-1,-1,-1,-1").toList())
    }

    @Test fun noSessionIsNotInGame() {
        assertTrue(!platform.accounts.RooscapeSocial.inGame(null))
    }

    /** The lines Rooscape adds to upstream's files: an update that drops one fails here. */
    @Test fun theHooksAreInUpstreamsFiles() {
        val login = File(src, "core/net/packet/in/Login.kt").readText()
        assertTrue(login.contains("platform.accounts.RooscapeSocial.afterLogin(player) { sendMSEvents(player.details) }"))
        assertTrue(!Regex("\\n\\s*sendMSEvents\\(player\\.details\\)\\s*\\n").containsMatchIn(login)) // not also sent at once
        val info = File(src, "core/game/system/communication/CommunicationInfo.java").readText()
        assertTrue(info.contains("return platform.accounts.RooscapeSocial.filled(requirements);"))
        // what inGame tells by: the login's producer drops every packet but the login's answer
        val session = File(src, "core/net/IoSession.java").readText()
        assertTrue(session.contains("if (!(context instanceof AuthResponse) && producer instanceof LoginEventProducer) {"))
        assertTrue(File(src, "core/net/event/LoginWriteEvent.java").readText().contains("session.setProducer(GAME_PRODUCER);"))
    }
}
