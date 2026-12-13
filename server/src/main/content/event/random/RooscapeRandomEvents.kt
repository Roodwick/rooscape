package content.event.random

import core.api.*
import core.game.node.entity.player.Player
import org.rs09.consts.Items

/**
 * Rooscape: random events switched off on this server, each for a reason recorded here.
 *
 * STRANGE_BOX (2026-12-13, Toddwick): its window asks which shape holds which number, but the box's models
 * (3678-3680, 11031-11033) carry shapes only, no number anywhere, and upstream's FACES table is a guess
 * (RandomEvents.kt's open notes). A player can only guess, and a wrong guess multiplies the box. Off, the Mysterious
 * Old Man no longer hands it out, and a box a player already holds opens straight to a prize or drops away, and no
 * longer multiplies. To bring it back: take STRANGE_BOX out of OFF.
 */
object RooscapeRandomEvents {
    /** By name, not by entry: RandomEvents' own setup reads this, so it must not need RandomEvents to be set up first. */
    @JvmField val OFF: Set<String> = setOf("STRANGE_BOX")

    fun off(event: RandomEvents) = event.name in OFF

    fun strangeBoxOff() = "STRANGE_BOX" in OFF

    /** A box held from before: one goes, and its prize comes, as for a right answer, with no puzzle. */
    fun openStrangeBox(player: Player) {
        if (!removeItem(player, Items.STRANGE_BOX_3062)) return
        val prize = StrangeBox.LOOT.roll(player).firstOrNull()
        if (prize == null) {
            sendMessage(player, "The box falls apart in your hands.")
            return
        }
        addItemOrDrop(player, prize.id, prize.amount)
        sendItemDialogue(player, prize.id, "The box falls open, leaving you with ${if (prize.id == Items.COINS_995) "${prize.amount} coins" else "a ${getItemName(prize.id).lowercase()}"}.")
    }

    /** A box held from before, dropped: it is gone, and no other appears. */
    fun dropStrangeBox(player: Player) {
        if (removeItem(player, Items.STRANGE_BOX_3062)) sendMessage(player, "The box crumbles to dust.")
    }
}
