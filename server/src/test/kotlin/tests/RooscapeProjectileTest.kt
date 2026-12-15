import core.game.node.entity.impl.Projectile
import core.game.node.entity.impl.RooscapeProjectile
import core.game.world.map.Location
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNotSame
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import java.lang.reflect.Modifier

/**
 * Rooscape: a projectile is sent as it was aimed at its own cast (a Fire Strike that left from another tile and flew
 * off in another direction, because someone else cast the same spell in the same tick). Needs no game cache (the
 * upstream check runs it).
 */
class RooscapeProjectileTest {
    private val fields = Projectile::class.java.declaredFields.filter { !Modifier.isStatic(it.modifiers) }.onEach { it.isAccessible = true }

    /** An entity that is only itself (no world, no game cache): the test needs who, never what. */
    private fun someone(): Any {
        val u = Class.forName("sun.misc.Unsafe").getDeclaredField("theUnsafe").apply { isAccessible = true }.get(null) as sun.misc.Unsafe
        return u.allocateInstance(core.game.node.entity.npc.NPC::class.java)
    }

    /** A projectile with a different value in every field: an upstream field [own] does not copy fails the tests. */
    private fun filled(seed: Int): Projectile {
        val p = Projectile()
        var n = seed
        for (f in fields) {
            n++
            when {
                f.type == Int::class.javaPrimitiveType -> f.setInt(p, n)
                f.type == Location::class.java -> f.set(p, Location.create(3000 + n, 3000 + n, 0))
                f.type == core.game.node.entity.Entity::class.java -> f.set(p, someone())
                else -> throw AssertionError("Projectile.${f.name} is of a kind this test does not fill: ${f.type}")
            }
        }
        return p
    }

    @Test fun theCopyHoldsEveryField() {
        val p = filled(10)
        val c = RooscapeProjectile.own(p)
        assertNotSame(p, c)
        for (f in fields) {
            if (f.type == Int::class.javaPrimitiveType) assertEquals(f.getInt(p), f.getInt(c), "Projectile.${f.name} is not copied")
            else assertSame(f.get(p), f.get(c), "Projectile.${f.name} is not copied")
        }
    }

    @Test fun aLaterAimLeavesTheCopyAlone() {
        val spell = filled(10) // the one projectile a spell keeps
        val asAimed = fields.map { it.get(spell) }
        val first = RooscapeProjectile.own(spell) // the first cast, queued
        val other = filled(500) // someone else's cast re-aims the spell's projectile in the same tick
        for (f in fields) f.set(spell, f.get(other))
        fields.forEachIndexed { i, f ->
            assertNotEquals(asAimed[i], f.get(spell), "the test's second cast must differ in ${f.name}")
            if (f.type == Int::class.javaPrimitiveType) assertEquals(asAimed[i], f.get(first), "the first cast's ${f.name} followed the later cast")
            else assertSame(asAimed[i], f.get(first), "the first cast's ${f.name} followed the later cast")
        }
    }

    @Test fun everyProjectileIsQueuedAsACopy() {
        val src = File("src/main/core/game/node/entity/impl/Projectile.java").readText()
        assertTrue(src.contains("flag(new ProjectileUpdateFlag(RooscapeProjectile.own(p))); // Rooscape"), "Projectile.send no longer queues a copy")
        // the flag is made nowhere else: a new place that queues a shared projectile would bring the fault back
        val makers = File("src/main").walkTopDown().filter { it.isFile && (it.name.endsWith(".kt") || it.name.endsWith(".java")) }
            .filter { Regex("""ProjectileUpdateFlag\s*\(""").containsMatchIn(it.readText().replace("was ProjectileUpdateFlag(p)", "")) }
            .map { it.name }.sorted().toList()
        assertEquals(listOf("Projectile.java", "ProjectileUpdateFlag.java"), makers, "ProjectileUpdateFlag is made somewhere new: queue a RooscapeProjectile.own copy there too")
        // and the packet is still written when the tick ends, from the flag's own projectile
        val flag = File("src/main/core/game/world/update/flag/chunk/ProjectileUpdateFlag.java").readText()
        assertTrue(flag.contains("Projectile p = context;"), "ProjectileUpdateFlag.write changed: check that it still reads the queued copy")
    }
}
