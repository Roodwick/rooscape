package tests

import content.activity.jobs.RooscapeJobLimit
import core.ServerStore
import org.json.simple.JSONArray
import org.json.simple.JSONObject
import org.json.simple.parser.JSONParser
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import java.nio.file.Files

/**
 * Rooscape: three jobs in any 24 hours, all employers together, whatever happens to the world in between
 * (RooscapeJobLimit). No game cache needed. The two lines of JobManager that use it are held by
 * deploy/test_rooscape_guards.py.
 */
class RooscapeJobLimitTest {
    private val hour = 3_600_000L
    /** 2026-12-15 18:00 UTC. */
    private val t0 = 1_797_357_600_000L

    private fun fresh(block: (File) -> Unit) {
        val file = RooscapeJobLimit.file
        val clock = RooscapeJobLimit.clock
        val dir = Files.createTempDirectory("rooscape-joblimit").toFile()
        val store = ServerStore.getArchive("daily-jobs-tracking")
        val held = JSONObject(store)
        try {
            store.clear()
            RooscapeJobLimit.file = File(dir, "rooscape/job-times.json")
            RooscapeJobLimit.forget()
            block(RooscapeJobLimit.file)
        } finally {
            RooscapeJobLimit.file = file
            RooscapeJobLimit.clock = clock
            RooscapeJobLimit.forget()
            store.clear(); store.putAll(held)
            dir.deleteRecursively()
        }
    }

    /** The world stops without a word (a crash, a kill, the power) and starts again: nothing in memory is left. */
    private fun crash() = RooscapeJobLimit.forget()

    @Test fun threeJobsInADayAndNoFourth() = fresh {
        assertFalse(RooscapeJobLimit.reached("Toddwick", t0))
        RooscapeJobLimit.took("Toddwick", t0)
        RooscapeJobLimit.took("Toddwick", t0 + hour)
        assertFalse(RooscapeJobLimit.reached("Toddwick", t0 + 2 * hour), "two taken: a third is free")
        RooscapeJobLimit.took("Toddwick", t0 + 2 * hour)
        assertTrue(RooscapeJobLimit.reached("Toddwick", t0 + 2 * hour))
        assertTrue(RooscapeJobLimit.reached("toddwick ", t0 + 3 * hour), "however the name is written")
        assertFalse(RooscapeJobLimit.reached("someone else", t0 + 3 * hour), "each character has its own three")
    }

    @Test fun aJobCountsForExactlyTwentyFourHours() = fresh {
        RooscapeJobLimit.took("a", t0)
        RooscapeJobLimit.took("a", t0 + hour)
        RooscapeJobLimit.took("a", t0 + 2 * hour)
        assertTrue(RooscapeJobLimit.reached("a", t0 + 24 * hour - 1), "a millisecond short of the first job's day")
        assertEquals(1L, RooscapeJobLimit.waitMs("a", t0 + 24 * hour - 1))
        assertFalse(RooscapeJobLimit.reached("a", t0 + 24 * hour), "the first job is a day old: one is free")
        assertEquals(0L, RooscapeJobLimit.waitMs("a", t0 + 24 * hour))
        RooscapeJobLimit.took("a", t0 + 24 * hour)
        assertTrue(RooscapeJobLimit.reached("a", t0 + 24 * hour), "and only one")
        assertEquals(hour, RooscapeJobLimit.waitMs("a", t0 + 24 * hour), "the next when the second is a day old")
    }

    @Test fun midnightGivesNothingBack() = fresh {
        val midnight = t0 + 6 * hour // 2026-12-16 00:00 UTC, upstream's reset
        for (i in 1..3) RooscapeJobLimit.took("a", midnight - 5 * 60_000L)
        ServerStore.clearDailyEntries() // upstream's midnight
        ServerStore.clearWeeklyEntries()
        assertTrue(RooscapeJobLimit.reached("a", midnight + 60_000L), "three before midnight are not followed by three after it")
        assertEquals(3, RooscapeJobLimit.taken("a", midnight + 23 * hour).size)
    }

    @Test fun eachJobIsOnTheDiskAtOnceSoNoStopOfAnyKindGivesOneBack() = fresh { file ->
        RooscapeJobLimit.took("a", t0)
        // on the disk now, with no save of any store and no clean stop
        val onDisk = JSONParser().parse(file.readText()) as JSONObject
        assertEquals(listOf(t0), (onDisk["a"] as JSONArray).map { (it as Number).toLong() })
        crash()
        assertEquals(1, RooscapeJobLimit.taken("a", t0 + hour).size, "after a crash")
        RooscapeJobLimit.took("a", t0 + hour)
        crash()
        RooscapeJobLimit.took("a", t0 + 2 * hour)
        crash()
        assertTrue(RooscapeJobLimit.reached("a", t0 + 2 * hour), "three taken across three crashes are three")
        crash(); crash()
        assertTrue(RooscapeJobLimit.reached("a", t0 + 20 * hour), "a restart is not a reset")
        assertFalse(File(file.parentFile, file.name + ".next").exists(), "nothing half-written is left")
    }

    @Test fun theWorldBeingDownDoesNotMakeTheWaitLonger() = fresh {
        for (i in 0..2) RooscapeJobLimit.took("a", t0 + i * hour)
        crash() // down over upstream's midnight and for a day
        assertFalse(RooscapeJobLimit.reached("a", t0 + 24 * hour), "the day passed while the world was down")
        assertEquals(2, RooscapeJobLimit.taken("a", t0 + 24 * hour).size)
        assertEquals(0, RooscapeJobLimit.taken("a", t0 + 26 * hour).size)
    }

    @Test fun oldTimesAreDroppedFromTheFile() = fresh { file ->
        RooscapeJobLimit.took("gone", t0)
        RooscapeJobLimit.took("here", t0 + 25 * hour)
        val onDisk = JSONParser().parse(file.readText()) as JSONObject
        assertEquals(setOf("here"), onDisk.keys.map { it.toString() }.toSet())
    }

    @Test fun todaysCountOfUpstreamIsCarriedOverAtTheFirstStart() = fresh { file ->
        val store = ServerStore.getArchive("daily-jobs-tracking")
        store["three"] = 3L; store["one"] = 1L; store["many"] = 9L
        assertTrue(RooscapeJobLimit.reached("three", t0), "what was taken today still counts")
        assertFalse(RooscapeJobLimit.reached("one", t0))
        assertEquals(1, RooscapeJobLimit.taken("one", t0).size)
        assertEquals(3, RooscapeJobLimit.taken("many", t0).size)
        assertTrue(file.isFile, "and is on the disk")
        store.clear(); crash()
        assertTrue(RooscapeJobLimit.reached("three", t0 + 23 * hour), "from the file from then on, not from upstream's count")
        assertFalse(RooscapeJobLimit.reached("three", t0 + 24 * hour))
    }

    @Test fun aFileThatCannotBeReadIsKeptAndUpstreamsCountStandsIn() = fresh { file ->
        file.parentFile.mkdirs()
        file.writeText("{ not json")
        ServerStore.getArchive("daily-jobs-tracking")["a"] = 3L
        assertTrue(RooscapeJobLimit.reached("a", t0))
        assertEquals("{ not json", File(file.parentFile, file.name + ".unreadable").readText())
        RooscapeJobLimit.took("b", t0)
        crash()
        assertEquals(1, RooscapeJobLimit.taken("b", t0).size, "and the file is good again")
    }

    @Test fun theClockIsTheWallClock() = fresh {
        RooscapeJobLimit.clock = { t0 }
        RooscapeJobLimit.took("a"); RooscapeJobLimit.took("a"); RooscapeJobLimit.took("a")
        assertTrue(RooscapeJobLimit.reached("a"))
        RooscapeJobLimit.clock = { t0 + 24 * hour }
        assertFalse(RooscapeJobLimit.reached("a"))
        assertEquals(3, RooscapeJobLimit.LIMIT)
        assertEquals(24 * hour, RooscapeJobLimit.WINDOW_MS)
    }
}
