package tests

import com.moandjiezana.toml.Toml
import core.game.system.config.ServerConfigParser
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import platform.accounts.LoginGuard
import platform.accounts.RooscapeHomeOnly
import platform.live.WorldPreset

/** Rooscape: an owner and an administrator are checked only from world.owner_networks; a moderator and a player from anywhere. */
class RooscapeHomeOnlyTest {
    private val home = "192.168.20.28"
    private val away = "203.0.113.9"

    private fun with(staff: List<Map<String, Any>>, nets: String = "\"192.168.20.0/26\", \"127.0.0.0/8\"", block: () -> Unit) {
        val conf = ServerConfigParser.tomlData
        val list = WorldPreset.staffList
        try {
            ServerConfigParser.tomlData = Toml().read("[world]\nowners = [\"theowner\"]\nowner_networks = [$nets]")
            WorldPreset.staffList = { staff }
            RooscapeHomeOnly.forget()
            block()
        } finally {
            ServerConfigParser.tomlData = conf
            WorldPreset.staffList = list
            RooscapeHomeOnly.forget()
        }
    }

    private val staff = listOf(mapOf("account" to "the_admin", "rights" to 2), mapOf("account" to "the_mod", "rights" to 1))

    @Test fun anAdministratorIsCheckedOnlyFromHome() = with(staff) {
        assertTrue(LoginGuard.ownerMayTryFrom("the_admin", home))
        assertTrue(LoginGuard.ownerMayTryFrom("the_admin", "127.0.0.1"))
        assertFalse(LoginGuard.ownerMayTryFrom("the_admin", away))
        assertFalse(LoginGuard.ownerMayTryFrom("The Admin", away), "however the name is typed")
        assertFalse(LoginGuard.ownerMayTryFrom("the_admin", "2001:db8::1"), "no IPv6 address is home")
        assertFalse(LoginGuard.mayTry("the_admin", away), "so every login route turns it away")
    }

    @Test fun anOwnerStillIsAndAModeratorAndAPlayerAreNot() = with(staff) {
        assertFalse(LoginGuard.ownerMayTryFrom("theowner", away))
        assertTrue(LoginGuard.ownerMayTryFrom("theowner", home))
        assertTrue(LoginGuard.ownerMayTryFrom("the_mod", away), "a moderator from anywhere")
        assertTrue(LoginGuard.ownerMayTryFrom("someone", away), "a player from anywhere")
    }

    @Test fun rightsGivenOrTakenHoldWithinTheRefresh() {
        var now = listOf(mapOf<String, Any>("account" to "riser", "rights" to 1))
        with(emptyList()) {
            WorldPreset.staffList = { now }
            assertFalse(RooscapeHomeOnly.bound("riser", 1_000_000L))
            now = listOf(mapOf("account" to "riser", "rights" to 2))
            assertFalse(RooscapeHomeOnly.bound("riser", 1_000_000L + RooscapeHomeOnly.REFRESH_MS - 1), "the last read stands until it is old")
            assertTrue(RooscapeHomeOnly.bound("riser", 1_000_000L + RooscapeHomeOnly.REFRESH_MS))
            now = emptyList()
            assertFalse(RooscapeHomeOnly.bound("riser", 1_000_000L + 2 * RooscapeHomeOnly.REFRESH_MS))
        }
    }

    @Test fun theLastReadStandsWhileTheAccountsCannotBeRead() = with(staff) {
        assertTrue(RooscapeHomeOnly.bound("the_admin", 5_000_000L))
        WorldPreset.staffList = { throw IllegalStateException("no database") }
        assertTrue(RooscapeHomeOnly.bound("the_admin", 5_000_000L + 3 * RooscapeHomeOnly.REFRESH_MS))
    }

    @Test fun withNoNetworksListedNobodyIsBound() = with(staff, nets = "") {
        assertTrue(LoginGuard.ownerMayTryFrom("the_admin", away), "as upstream: an empty list allows every address")
    }
}
