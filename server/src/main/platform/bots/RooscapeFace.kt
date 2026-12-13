package platform.bots

import core.game.node.entity.Entity
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.request.trade.TradeModule
import platform.bots.minigames.MinigameBot

/**
 * Rooscape: a bot stops facing its trade partner once the trade is over.
 *
 * Found 2026-12-13 (Toddwick: after a trade with a person or another bot, bots stay "looking at" the other one and seem
 * stuck, as if trying to follow). A bot turns to whoever it trades ([BotTrade.think] while a person's request waits,
 * [platform.bots.minigames.Crowd]'s bot-to-bot trades) with Entity.face, which is sticky: the world keeps sending it until
 * face(null), and a player's own click clears it (MovementPulse) but a bot's walk does not. Nothing ever cleared it, so
 * the bot kept turning after its old partner wherever they went, for as long as it stayed logged in.
 * Now [hold] faces and remembers who; [check], once a tick before the bot decides anything, lets go of the face as soon
 * as that one is no longer its trade, its waiting request or its crowd partner (or has logged out).
 */
object RooscapeFace {
    const val KEY = "rooscape:faces"
    /** BotTrade's waiting-request attribute (its REQ). */
    const val REQ = "bot:trade-req"

    /** Faces [who] for a trade, remembered so [check] can let go. */
    @JvmStatic fun hold(bot: MinigameBot, who: Entity) {
        bot.memory[KEY] = who
        bot.player.face(who)
    }

    /** Once a tick: lets go of a trade's face when that trade is over. */
    @JvmStatic fun check(bot: MinigameBot) {
        val held = bot.memory[KEY] as? Entity ?: return
        val p = bot.player
        val trading = TradeModule.getExtension(p)?.target
        val asked = p.getAttribute(REQ, null as Player?)
        val partner = (bot.memory["crowd:partner"] as? MinigameBot)?.player
        if (keep(held.isActive, held, trading, asked, partner)) return
        bot.memory.remove(KEY)
        p.face(null)
    }

    /** The face stays while [held] is still around and is the bot's trade, its waiting request or its crowd partner. */
    fun keep(active: Boolean, held: Any, trading: Any?, asked: Any?, partner: Any?): Boolean =
        active && (trading === held || asked === held || partner === held)
}
