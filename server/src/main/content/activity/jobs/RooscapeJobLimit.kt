package content.activity.jobs

import core.ServerStore
import core.ServerStore.Companion.getInt
import core.api.log
import core.tools.Log
import org.json.simple.JSONArray
import org.json.simple.JSONObject
import org.json.simple.parser.JSONParser
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * Rooscape (local change, not upstream): a character takes at most [LIMIT] jobs in any [WINDOW_MS] (24 hours), all
 * employers together, and no stop of the world changes how many are left.
 *
 * Upstream counts a day's jobs in the server store's "daily-jobs-tracking", which is emptied for everyone at midnight
 * (three jobs before it and three after), written only when the world stops cleanly (a crash gives back every job
 * taken since the start) and not emptied at all when the world is down at midnight. Here the time of each job taken is
 * kept instead and written to [file] at once, so there is nothing to empty and nothing that waits for a clean stop:
 * a job counts for exactly [WINDOW_MS] from when it was taken, by the wall clock, whether the world ran or not.
 *
 * [JobManager.hasReachedJobLimit] asks [reached] and [JobManager.generate] tells [took]; upstream's own count goes on
 * beside it, unread.
 */
object RooscapeJobLimit {
    const val LIMIT = 3
    const val WINDOW_MS = 86_400_000L
    private const val UPSTREAM_STORE = "daily-jobs-tracking"

    /** Where the times are kept (a test's own). */
    @JvmField var file = File("data/rooscape/job-times.json")
    /** The wall clock (a test's own). */
    @JvmField var clock: () -> Long = { platform.clock.GameClock.wallMillis() }

    private var times: HashMap<String, MutableList<Long>>? = null

    private fun key(name: String) = name.trim().lowercase()

    /** The times of [name]'s jobs that still count at [now], oldest first. A time ahead of the clock counts until the clock has passed it by a day. */
    @Synchronized fun taken(name: String, now: Long = clock()): List<Long> =
        loaded(now)[key(name)]?.filter { now - it < WINDOW_MS } ?: emptyList()

    /** Whether [name] has taken [LIMIT] jobs in the [WINDOW_MS] before [now]. */
    @Synchronized fun reached(name: String, now: Long = clock()): Boolean = taken(name, now).size >= LIMIT

    /** How long from [now] until [name] may take a job again; 0 when one is free now. */
    @Synchronized fun waitMs(name: String, now: Long = clock()): Long {
        val t = taken(name, now)
        return if (t.size < LIMIT) 0 else t[t.size - LIMIT] + WINDOW_MS - now
    }

    /** [name] was given a job at [now]: kept and written before anything else happens. */
    @Synchronized fun took(name: String, now: Long = clock()) {
        val all = loaded(now)
        all.getOrPut(key(name)) { ArrayList() }.add(now)
        prune(all, now)
        write(all)
    }

    /** The times are read from [file] again at the next ask (a test's restart of the world). */
    @Synchronized fun forget() { times = null }

    private fun prune(all: HashMap<String, MutableList<Long>>, now: Long) {
        all.values.forEach { list -> list.removeAll { now - it >= WINDOW_MS }; list.sort() }
        all.values.removeAll { it.isEmpty() }
    }

    private fun loaded(now: Long): HashMap<String, MutableList<Long>> {
        times?.let { return it }
        val all = HashMap<String, MutableList<Long>>()
        var read = false
        if (file.isFile) {
            try {
                val data = file.reader().use { JSONParser().parse(it) } as JSONObject
                for ((name, list) in data) all[key(name.toString())] = (list as JSONArray).mapNotNull { (it as? Number)?.toLong() }.toMutableList()
                read = true
            } catch (e: Exception) {
                all.clear()
                log(this::class.java, Log.ERR, "Rooscape: ${file.path} could not be read ($e); kept as ${file.name}.unreadable")
                try { Files.copy(file.toPath(), File(file.absoluteFile.parentFile, file.name + ".unreadable").toPath(), StandardCopyOption.REPLACE_EXISTING) } catch (ignored: Exception) {}
            }
        }
        if (!read) {
            // the first start with this change (or a file that cannot be read): what upstream's count holds for today
            // was taken at some time today, so it counts from now, never less than a day from when it was really taken
            try {
                val old = ServerStore.getArchive(UPSTREAM_STORE)
                for (name in old.keys) {
                    val n = minOf(old.getInt(name.toString()), LIMIT)
                    if (n > 0) all[key(name.toString())] = MutableList(n) { now }
                }
                write(all)
            } catch (e: Exception) {
                log(this::class.java, Log.ERR, "Rooscape: upstream's job count could not be carried over ($e)")
            }
        }
        prune(all, now)
        times = all
        return all
    }

    /** The whole of it to a file beside [file], forced to the disk, then moved over [file] in one step: a stop of any kind leaves the old file or the new one, never half of one. */
    private fun write(all: HashMap<String, MutableList<Long>>) {
        try {
            val data = JSONObject()
            for ((name, list) in all) data[name] = JSONArray().also { it.addAll(list) }
            file.absoluteFile.parentFile.mkdirs()
            val next = File(file.absoluteFile.parentFile, file.name + ".next")
            java.io.FileOutputStream(next).use { out ->
                out.write(data.toJSONString().toByteArray(Charsets.UTF_8))
                out.fd.sync()
            }
            Files.move(next.toPath(), file.absoluteFile.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        } catch (e: Exception) {
            log(this::class.java, Log.ERR, "Rooscape: ${file.path} could not be written ($e); the job still counts until the world stops")
        }
    }
}
