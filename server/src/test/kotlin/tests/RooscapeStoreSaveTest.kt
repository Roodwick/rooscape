import core.api.PersistWorld
import core.game.system.RooscapeStoreSave
import core.game.system.SystemManager
import core.game.world.GameWorld
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import java.util.concurrent.LinkedBlockingQueue

/**
 * Rooscape: the world's stores (daily job counts and the other daily limits) are saved at every shutdown, also a
 * warned stop, whose terminate runs on the tick thread it interrupts. Needs no game cache (the upstream check runs it).
 */
class RooscapeStoreSaveTest {
    private class Recorder(val fail: Boolean = false) : PersistWorld {
        var saves = 0
        var interruptedWhenSaved = false
        override fun save() {
            interruptedWhenSaved = Thread.currentThread().isInterrupted
            saves++
            if (fail) throw IllegalStateException("broken store")
        }
        override fun parse() {}
    }

    /** What went wrong: an interrupted thread cannot even take from a full queue (the player-log flush at shutdown). */
    @Test fun anInterruptedThreadCannotTakeFromAQueue() {
        val q = LinkedBlockingQueue(listOf(1))
        Thread.currentThread().interrupt()
        var threw = false
        try { q.take() } catch (e: InterruptedException) { threw = true }
        assertTrue(threw)
        Thread.interrupted()
    }

    @Test fun saveWorldSavesEveryStoreOnAnInterruptedThreadPastAFailure() {
        val broken = Recorder(fail = true)
        val good = Recorder()
        Thread.currentThread().interrupt()
        RooscapeStoreSave.saveWorld(listOf(broken, good))
        assertEquals(1, broken.saves)
        assertEquals(1, good.saves)
        assertFalse(good.interruptedWhenSaved)
        assertFalse(Thread.currentThread().isInterrupted)
    }

    /** The whole shutdown, here failing early (no network in a test) on an interrupted thread: the stores still save. */
    @Test fun terminateSavesTheStoresWhenAStepFailsOnAnInterruptedThread() {
        val store = Recorder()
        GameWorld.worldPersists.add(store)
        try {
            Thread.currentThread().interrupt()
            SystemManager.getTerminator().terminate()
            assertTrue(store.saves >= 1)
            assertFalse(store.interruptedWhenSaved)
        } finally {
            GameWorld.worldPersists.remove(store)
            Thread.interrupted()
        }
    }

    /** The two lines Rooscape adds to upstream's SystemTermination: an update that drops or moves one fails here. */
    @Test fun theHooksAreInUpstreamsFile() {
        val s = File("src/main/core/game/system/SystemTermination.java").readText()
        val stop = s.indexOf("GameWorld.getMajorUpdateWorker().stop();")
        val clear = s.indexOf("RooscapeStoreSave.clearInterrupt();")
        assertTrue(stop > 0 && clear > stop)
        assertTrue(s.substring(stop, clear).count { it == ';' } == 1) // right after the worker is stopped
        val save = s.indexOf("RooscapeStoreSave.saveWorld(GameWorld.getWorldPersists());")
        val catchAll = s.indexOf("} catch (Throwable e) {", stop)
        assertTrue(catchAll > 0 && save > catchAll) // outside the try, so no error above can skip it
        assertTrue(save < s.indexOf("platform.live.Update.setSaved(true)")) // before the ship is told the world saved
        assertTrue(s.contains("for (PersistWorld wld : GameWorld.getWorldPersists())")) // upstream's own save is still there
    }
}
