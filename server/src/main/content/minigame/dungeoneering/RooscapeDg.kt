package content.minigame.dungeoneering

/**
 * Rooscape: Daemonheim's rules that upstream's code states and then does not reach. (The first ones, found 2026-12-16,
 * were taken by upstream on 2026-12-17 and are upstream's now.)
 *
 * Toddwick's floor of 2026-12-17: a bound elemental staff ("Water staff (b)") was no endless rune as its unbound staff is
 * ([boundStaff]); the cache tool's RooscapeStaffRunes makes the spellbook's counts say so. The toxin maze's toxin
 * hit one dying in the maze after they woke in the start room ([breathes]).
 */
object RooscapeDg {
    /**
     * The bound copies of Daemonheim's elemental staves ("Water staff (b)", 601's 16163-16170, ours + 1400), by the rune
     * each is endless of, as their unbound staves are (DgSpellbook.STAVES): a staff bound to the player is the same staff.
     */
    val BOUND_STAVES = mapOf(19180 to intArrayOf(17569, 17570), 19181 to intArrayOf(17563, 17564), 19182 to intArrayOf(17565, 17566), 19183 to intArrayOf(17567, 17568))

    /** Whether [weapon] is a bound staff endless of [rune]. */
    @JvmStatic fun boundStaff(rune: Int, weapon: Int): Boolean = BOUND_STAVES[rune]?.contains(weapon) == true

    /** Whether [p] is alive, not dying and not on the way out of the room (a death's wake-up teleport is set): a hit
     *  queued on one dying, or one woken but not yet moved, lands after they wake at the start room. */
    @JvmStatic fun breathes(p: core.game.node.entity.player.Player): Boolean =
        p.isActive && p.skills.lifepoints > 0 && !core.game.node.entity.combat.DeathTask.isDead(p) && p.properties.teleportLocation == null
}
