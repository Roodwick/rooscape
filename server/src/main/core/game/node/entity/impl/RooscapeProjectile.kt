package core.game.node.entity.impl

/**
 * Rooscape: every projectile sent is its own. A combat spell keeps one Projectile for everyone who casts it
 * (FireSpell.STRIKE_PROJECTILE and the like) and aims it anew at each cast (Projectile.transform), but the packet is
 * written from it only when the tick ends (ProjectileUpdateFlag.write, by RegionChunk.update). Two casts of one spell
 * in one tick, anywhere in the world, so both went out as the later one: the first caster's fireball left from
 * another tile, in another direction, at another target, while its hit landed as it should.
 *
 * [own] is what Projectile.send queues instead: a copy of the projectile as it is aimed now, which no later cast can
 * touch. Where it ends is still read when the packet is written (the victim's tile then), as before.
 */
object RooscapeProjectile {
    @JvmStatic fun own(p: Projectile): Projectile {
        val c = Projectile()
        c.source = p.source
        c.sourceLocation = p.sourceLocation
        c.victim = p.victim
        c.projectileId = p.projectileId
        c.startHeight = p.startHeight
        c.endHeight = p.endHeight
        c.startDelay = p.startDelay
        c.speed = p.speed
        c.angle = p.angle
        c.distance = p.distance
        c.endLocation = p.endLocation
        return c
    }
}
