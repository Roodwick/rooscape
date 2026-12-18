package content.minigame.dungeoneering

import core.api.removeAttribute
import core.api.setAttribute
import core.game.node.entity.player.Player

/**
 * Rooscape (Toddwick, 2026-12-18): binds as 2010 had them. Every bound item comes onto every floor; a player binds as
 * many as their Dungeoneering level allows (1, then 2 at 20, 3 at 50, 4 at 90, 5 at 120: the skill guide's levels,
 * Floors.binds), and must destroy one before binding another; one kind of arrows or runes, up to 125 of it, besides.
 * No pool of ten and no Smuggler's loadouts (13 November 2012's): his Bind option is gone (the cache tool's
 * PORTED_NPC_EDITS). A T3 rapier bound but left out of a full loadout came back as the old weapon after a restart; with
 * no loadouts that cannot happen.
 */
object RooscapeDgBinds {
    const val AMMO_KINDS = 1
    /** The Smuggler's Bind window (BindSetup) and its loadouts: off. */
    const val LOADOUTS = false
    const val AMMO_FULL = "You already have arrows or runes bound. Destroy them before binding another kind."
    const val DESTROY = "This is a Dungeoneering bound item. Destroying it unbinds it, and it won't come with you on later floors."

    /** The refusal of a bind past the [most] a player may hold. */
    fun full(most: Int) = "You've bound $most of your $most item${if (most == 1) "" else "s"}. Destroy a bound item before you can bind another."

    private const val DONE = "/save:dg:binds-2010"

    /**
     * Once, the first time [p]'s binds are read after the change (login listeners run before saved attributes are
     * read, so it can't be one): [p] keeps their start-with loadout's items, as many as their level allows, and their
     * first ammunition; the rest of the old pool is unbound.
     */
    @JvmStatic fun switchOver(p: Player) {
        if (p.getAttribute(DONE, false)) return
        setAttribute(p, DONE, true)
        val keep = Binds.loadout(p, Binds.start(p)).take(Binds.active(p))
        setAttribute(p, "/save:dg:binds", keep.joinToString(","))
        for (k in listOf("/save:dg:bound-ammo2", "/save:dg:bound-ammo2-count", "/save:dg:loadout-start") + (0 until Binds.LOADOUTS).map { "/save:dg:loadout-$it" }) removeAttribute(p, k)
    }
}
