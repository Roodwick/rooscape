package content.minigame.dungeoneering

import core.game.node.entity.Entity

/**
 * Rooscape: two of Daemonheim's rules that upstream's code states and then does not reach (found 2026-12-16).
 *
 * A floor's monster fights only who stands in its own room (DungeonMonster.canSelectTarget), but the engine's
 * aggression asks its AggressiveBehavior, which never asked the monster: one beside a door picked a player in the
 * next room every tick, and a ranged or magic one hit them through the door before its own tick called the fight
 * off. The shadow silk hood's hiding went unasked the same way.
 *
 * The boss's ladder rises in the room's Strange wall and is the same model (601's locs 49695 and 49696). The
 * templates turn that wall a half turn from the way a door on the same side is turned (north wall: 3, a door
 * there: 1), and the ladder took the door's turn, so it stood back to front.
 */
object RooscapeDg {
    /** Whether [monster] itself would pick [target]: the monster's own rule, asked where the engine picks a target. */
    @JvmStatic fun sees(monster: Entity, target: Entity): Boolean = monster.canSelectTarget(target)

    /** The ladder's rotation in the wall on [side] of the boss room: the Strange wall's, a half turn from a door's. */
    @JvmStatic fun ladderRotation(side: Side): Int = (side.ordinal + 3) and 3
}
