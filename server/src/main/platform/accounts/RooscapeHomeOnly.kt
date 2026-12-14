package platform.accounts

import platform.live.WorldPreset

/**
 * Rooscape (local change, not upstream): who may be checked only from home ([LoginGuard.ownerMayTryFrom], the networks
 * in world.owner_networks): an owner, and an account with administrator rights. A moderator and a player are checked
 * from anywhere. The administrators are the accounts' own rows (members.rights 2), read again every [REFRESH_MS] as
 * the staff portal's owners are (WorldPreset.granted), so a login never waits on more than that one short read and an
 * account made an administrator is bound within ten seconds; the last read stands while the accounts cannot be read.
 */
object RooscapeHomeOnly {
    const val ADMINISTRATOR = 2
    const val REFRESH_MS = 10_000L

    /** Every account with administrator rights (a test's own). */
    @Volatile internal var read: () -> Set<String> = {
        WorldPreset.staffList().filter { ((it["rights"] as? Number)?.toInt() ?: 0) >= ADMINISTRATOR }.map { key(it["account"].toString()) }.toSet()
    }
    @Volatile private var held: Pair<Long, Set<String>> = 0L to emptySet()

    private fun key(account: String) = account.trim().lowercase().replace(' ', '_')

    /** The administrators as last read; read again once [REFRESH_MS] old. */
    fun administrators(now: Long = System.currentTimeMillis()): Set<String> {
        held.let { (at, set) -> if (now - at in 0 until REFRESH_MS) return set }
        val set = try { read() } catch (e: Exception) { held.second }
        held = now to set
        return set
    }

    /** The administrators are read again at the next ask (a test's change). */
    fun forget() { held = 0L to emptySet() }

    /** Whether [account] logs in only from world.owner_networks: an owner or an administrator. */
    fun bound(account: String, now: Long = System.currentTimeMillis()): Boolean =
        WorldPreset.ownerName(account) || key(account) in administrators(now)
}
