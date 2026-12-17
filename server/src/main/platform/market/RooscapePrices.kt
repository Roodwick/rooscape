package platform.market

import java.util.concurrent.atomic.AtomicBoolean

/**
 * Rooscape: the full price list (Prices.all: /api/prices?full=1, the website's and wiki's price queries) is answered at
 * once from the last one built, and rebuilt in the background once it is [MAX_AGE_MS] old. Building it reads every
 * item's market-maker book from the exchange's database, one item at a time: 9 to 18 seconds on toddserver
 * (2026-12-16), longer than the client's 10 s and the wiki's 5 s wait, so they hung up and the world logged a
 * "Broken pipe" for each. Only the first ask after a start waits for a build. Guard: tests/RooscapePricesTest.
 */
object RooscapePrices {
    const val MAX_AGE_MS = 60_000L
}

/** The last [build] at once; a new one in the [background] once it is [maxAgeMs] old, one at a time; the very first waits. */
class RooscapeServeLast<T : Any>(
    private val maxAgeMs: Long,
    private val build: () -> T,
    private val clock: () -> Long = System::currentTimeMillis,
    private val background: (Runnable) -> Unit = { Thread(it, "rooscape-prices").apply { isDaemon = true }.start() },
) {
    @Volatile private var last: Pair<Long, T>? = null
    private val building = AtomicBoolean(false)

    fun get(): T {
        val l = last ?: synchronized(this) { last ?: (clock() to build()).also { last = it } }
        if (clock() - l.first >= maxAgeMs && building.compareAndSet(false, true)) {
            val job = Runnable {
                try { last = clock() to build() } catch (e: Exception) { e.printStackTrace() } finally { building.set(false) }
            }
            try { background(job) } catch (e: Exception) { building.set(false) }
        }
        return l.second
    }
}
