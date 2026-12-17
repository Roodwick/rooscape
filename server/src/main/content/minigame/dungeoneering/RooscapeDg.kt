package content.minigame.dungeoneering

/**
 * Rooscape: Daemonheim's rules that upstream's code states and then does not reach. (The first ones, found 2026-12-16,
 * were taken by upstream on 2026-12-17 and are upstream's now.)
 *
 * Toddwick's floor of 2026-12-17: a bound elemental staff ("Water staff (b)") was no endless rune as its unbound staff is
 * ([boundStaff]); the cache tool's RooscapeStaffRunes makes the spellbook's counts say so. The toxin maze's toxin
 * hit one dying in the maze after they woke in the start room ([breathes]). The Frozen and Warped statue bridges never
 * showed across their gap ([stillBridge]).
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

    /**
     * Rooscape (Toddwick, 2026-12-17: mages cast fast, some melee and rangers attack fast): each Daemonheim kind's
     * swing every so many ticks, from the RS wiki's Attack rate page (its F2P-marked rows are the 2010-era free
     * Dungeoneering's). Every config had 4, the page's standard rate: right for skeletons, dragons and most bosses,
     * one or two ticks fast for these. Bosses the page calls random take their own page's rate (Astea Frostweb and the
     * Necrolord 5; To'Kash and the Gravecreeper 4, the configs'); only the Unholy cursebearer is irregular, 3 to 5.
     */
    val ATTACK_TICKS: Map<String, Int> = mapOf(
        "Forgotten warrior" to 5, "Forgotten ranger" to 5, "Forgotten mage" to 5, "Zombie" to 5, "Necromancer" to 5,
        "Ice giant" to 5, "Fire giant" to 5, "Mercenary leader" to 5, "Gluttonous behemoth" to 5, "Warped Gulega" to 5,
        "Hill giant" to 6, "Brute" to 6, "Runebound behemoth" to 6, "Dreadnaut" to 6, "Rammernaut" to 6,
        "Shadow-Forger Ihlakhizan" to 3, "Yk'Lagor the Thunderous" to 3, "Blink" to 3, "Astea Frostweb" to 5, "Necrolord" to 5,
    )
    val RANDOM_TICKS = setOf("Unholy cursebearer")

    /** Npc [name]'s ticks between swings, or null to keep its config's. */
    @JvmStatic fun attackTicks(name: String?): Int? {
        val n = name?.trim() ?: return null
        return when {
            n in RANDOM_TICKS -> (3..5).random() // its page: usually 4, a tick more or less at random
            n.startsWith("Ramokee ") -> 6 // the ramokee familiars' page row
            else -> ATTACK_TICKS[n]
        }
    }

    /** Ticks a floor's tinderbox works before branches catch (Rooscape: the surface's first try, three ticks). */
    const val LIGHT_TICKS = 3

    /** The surface's herb-cleaning sound (HerbCleanListener's 5153), for herbs piled into a poltergeist censer. */
    const val HERB_SOUND = 5153

    /**
     * Rooscape (Toddwick, 2026-12-17: from inside the boss room, the door back out to the dungeon looked invisible, a
     * black gap in the wall): the boss room's own doorway to the room it is entered from gets the floor's plain door,
     * the one every other room shows from inside, in place of whatever the template stands there (a boss door, or
     * none), as the server places it and so sends it to the client over the template's own.
     */
    @JvmStatic fun bossDoor(d: Dungeon, room: Int): core.game.node.scenery.Scenery? {
        val parent = d.layout.parent.getOrNull(room)?.takeIf { it >= 0 } ?: return null
        val side = Side.values().firstOrNull { d.layout.neighbour(room, it) == parent } ?: return null
        val door = core.game.node.scenery.Scenery(d.loc(Dungeon.PLAIN_DOOR), d.doorAt(room, side), 10, Dungeon.rotation(side))
        val there = d.door(room, side)
        if (there != null) core.game.node.scenery.SceneryBuilder.replace(there, door) else core.game.node.scenery.SceneryBuilder.add(door)
        return door
    }

    /**
     * The statue bridge laid out across its gap, by theme (Theme.ordinal): Frozen's and Warped's bridges are 634's, held in
     * a pose that stacks the bridge at the near edge, and the cache tool's twin of each (server/tools/cache/src/
     * RooscapeStillBridges.kt, keep the ids in step) is the bridge out and walkable. The other themes' bridges hold no pose.
     */
    val STILL_BRIDGES = mapOf(Theme.FROZEN.ordinal to 65399, Theme.WARPED.ordinal to 65398)

    /** Our loc that statue bridge [bridge] becomes once slid out, or null for one already drawn out. */
    @JvmStatic fun stillBridge(bridge: Int): Int? = STILL_BRIDGES[Dg.themeOf(bridge)]
}
