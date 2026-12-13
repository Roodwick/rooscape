package platform.accounts

import core.game.node.entity.player.Player
import core.game.system.communication.ClanRank
import core.game.system.task.Pulse
import core.game.world.GameWorld
import core.net.IoSession
import core.net.producer.LoginEventProducer

/**
 * Rooscape (local change, not upstream): the friends list loads and the global chat channel can be joined.
 *
 * 1. Login (core.net.packet.in.Login): the friends list, its "loaded" state (ContactPackets 197), the player's online
 *    status for others and the channel rejoin went to the management queue as soon as the login was handed to the tick
 *    (LoginParser.initialize only submits a pulse). The queue answered at once, while the session still had its login
 *    producer, and IoSession.write drops every packet but the login's answer then: the client never heard its list was
 *    loaded (FriendsList.state stayed 0), so a friend added showed until the list redrew, then went blank. [afterLogin]
 *    holds those events until the login's answer has gone (the session's producer is the game's), then sends them.
 *
 * 2. Channel settings (CommunicationInfo.parseClanRequirements): the server's default channel is stored "-1,-1,7,7"
 *    (ManagementEvents: "any join, any message"), but the tokens are ClanRank ordinals and -1 was taken as no value: a
 *    null join requirement, and ClanRepository.enter threw on it for anyone not an administrator, silently (the queue
 *    swallows exceptions). [filled] reads a missing join or message requirement as NONE ("Anyone", whose value is -1:
 *    what "-1" meant), a missing kick as OWNER and a missing loot share as ADMINISTRATOR (ClanRepository's own defaults).
 */
object RooscapeSocial {
    /** Ticks a login's events wait at most for the login's answer (LoginBudget can hold a login a few ticks). */
    const val WAIT_TICKS = 100

    private val DEFAULTS = arrayOf(ClanRank.NONE, ClanRank.NONE, ClanRank.OWNER, ClanRank.ADMINISTRATOR)

    /** [reqs] (join, message, kick, loot) with each missing one at its default: never a null rank. */
    @JvmStatic fun filled(reqs: Array<ClanRank?>): Array<ClanRank?> {
        for (i in reqs.indices) if (reqs[i] == null && i < DEFAULTS.size) reqs[i] = DEFAULTS[i]
        return reqs
    }

    /** Whether [session] has had its login answered: packets written now reach the client. */
    @JvmStatic fun inGame(session: IoSession?): Boolean = session != null && session.producer !is LoginEventProducer

    /** [send] once [player]'s login has been answered: at once if it has, else on the first tick after; never for a
     *  session that closed or a login that did not go through in [WAIT_TICKS] ticks. */
    @JvmStatic fun afterLogin(player: Player, send: () -> Unit) {
        if (inGame(player.details.session)) return send()
        GameWorld.Pulser.submit(object : Pulse(1) {
            var waited = 0
            override fun pulse(): Boolean {
                val session = player.details.session
                if (session == null || !session.isActive) return true
                if (inGame(session)) { send(); return true }
                return ++waited >= WAIT_TICKS
            }
        })
    }
}
