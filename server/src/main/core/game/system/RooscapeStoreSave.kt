package core.game.system

import core.ServerStore
import core.api.PersistWorld
import core.api.log
import core.tools.Log

/**
 * Rooscape: the world's stores (the server store: daily job counts and every other daily or weekly limit, graves, NPC
 * stocks) are saved at every shutdown, whichever way the world stops.
 *
 * Found 2026-12-13: a warned stop or restart (the update countdown, nightly-restart.sh) ends in [SystemTermination.terminate]
 * on the tick thread, and terminate stops the tick worker by interrupting that same thread. The next interruptible call
 * (the player-log queue's take()) then threw, the one catch around the whole shutdown swallowed it, and the world
 * stores were never written, while the log still said "successfully terminated". A Docker stop runs terminate on the
 * shutdown hook's thread, so it saved; a warned stop lost the day's job counts. Two lines in terminate fix it:
 * [clearInterrupt] right after the worker is stopped, and [saveWorld] once more after the catch, so an error anywhere
 * earlier in the shutdown can no longer skip the stores.
 */
object RooscapeStoreSave {
    /** Clears the calling thread's interrupt flag (set when terminate runs on the tick thread it just stopped). */
    @JvmStatic fun clearInterrupt() {
        Thread.interrupted()
    }

    /** Saves every world store, each in its own try: the others first, the server store last (graves write into it). */
    @JvmStatic fun saveWorld(persists: List<PersistWorld>) {
        clearInterrupt()
        for (p in persists.filter { it !is ServerStore } + persists.filterIsInstance<ServerStore>()) {
            try {
                p.save()
            } catch (e: Throwable) {
                log(RooscapeStoreSave::class.java, Log.ERR, "Rooscape: saving ${p.javaClass.simpleName} at shutdown failed: $e")
                e.printStackTrace()
            }
        }
    }
}
