package tests

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import platform.market.RooscapePrices
import platform.market.RooscapeServeLast
import java.io.File

/**
 * Rooscape: the full price list is answered at once from the last one built and rebuilt in the background
 * (platform.market.RooscapePrices); building it took 9-18 s and the client and wiki hung up ("Broken pipe").
 */
class RooscapePricesTest {
    private var now = 0L
    private var builds = 0
    private val jobs = mutableListOf<Runnable>()
    private fun serve(maxAge: Long = 60_000L) = RooscapeServeLast(maxAge, { ++builds }, { now }, { jobs += it })

    @Test fun theFirstAskWaitsForABuild() {
        val s = serve()
        assertEquals(1, s.get()); assertEquals(1, builds); assertTrue(jobs.isEmpty())
    }

    @Test fun aFreshListIsServedWithoutBuilding() {
        val s = serve(); s.get()
        now = 59_999; assertEquals(1, s.get()); assertEquals(1, builds); assertTrue(jobs.isEmpty())
    }

    @Test fun anOldListIsServedAtOnceWhileOneRebuildRunsBehindIt() {
        val s = serve(); s.get()
        now = 60_000
        assertEquals(1, s.get(), "the old list, at once"); assertEquals(1, s.get())
        assertEquals(1, jobs.size, "one rebuild at a time"); assertEquals(1, builds, "nothing built on the asker's thread")
        jobs.removeAt(0).run()
        assertEquals(2, s.get(), "the new list once built"); assertTrue(jobs.isEmpty(), "and it is fresh")
        now = 120_000; s.get(); assertEquals(1, jobs.size, "old again: another rebuild")
    }

    @Test fun aFailedRebuildKeepsTheLastListAndTriesAgain() {
        var fail = false
        val s = RooscapeServeLast(1_000L, { if (fail) error("db busy") else ++builds }, { now }, { jobs += it })
        s.get(); fail = true; now = 1_000
        s.get(); jobs.removeAt(0).run()
        assertEquals(1, s.get(), "still the last list"); assertEquals(1, jobs.size, "and a new try")
    }

    @Test fun pricesServesTheFullListThroughIt() {
        assertEquals(60_000L, RooscapePrices.MAX_AGE_MS)
        val src = File("src/main/platform/market/Prices.kt").readText()
        assertTrue("RooscapeServeLast(RooscapePrices.MAX_AGE_MS, ::build)" in src, "Prices keeps its served list")
        assertTrue("fun all(): Map<String, Any?> = served.get()" in src, "Prices.all() answers from it")
    }
}
