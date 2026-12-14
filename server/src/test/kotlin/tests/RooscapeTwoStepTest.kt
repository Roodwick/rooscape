package tests

import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import platform.accounts.LoginGuard
import platform.accounts.LoginTokens
import platform.accounts.RooscapeTwoStep
import platform.accounts.TwoFactor
import platform.accounts.WebSessions
import platform.live.Guesses
import java.io.File
import java.sql.DriverManager

/**
 * Rooscape: two-factor at every login (platform.accounts.RooscapeTwoStep): the client's sign-in asks a login with it
 * on for its code before its token, the game port takes such a login's token only, staff must have it on, the Account
 * page turns it on and off and asks for the code too, and upstream's four files still call it.
 */
class RooscapeTwoStepTest {
    private val db = File.createTempFile("twostep", ".db")
    private val was = listOf<Any?>(LoginTokens.connect, TwoFactor.key, TwoFactor.clock, LoginGuard.wrong, LoginGuard.codes, LoginGuard.tries, LoginGuard.ownTries,
        RooscapeTwoStep.read, RooscapeTwoStep.names, RooscapeTwoStep.owner, RooscapeTwoStep.ownerLogin, RooscapeTwoStep.passwordOf, RooscapeTwoStep.issuer)
    private var now = 1_800_000_000_000L
    private var staff = setOf<String>()
    private val joined = HashMap<String, String>() // character -> login
    private val away = "203.0.113.9"

    @BeforeEach fun fresh() {
        LoginTokens.connect = { DriverManager.getConnection("jdbc:sqlite:${db.path}") }
        TwoFactor.key = { "a test's key" }
        TwoFactor.clock = { now }
        LoginGuard.wrong = Guesses(LoginGuard.PER_ADDRESS, Int.MAX_VALUE, LoginGuard.WINDOW_MS)
        LoginGuard.codes = Guesses(LoginGuard.PER_ACCOUNT_CODES, Int.MAX_VALUE, LoginGuard.WINDOW_MS)
        LoginGuard.tries = Guesses(LoginGuard.PER_ACCOUNT, Int.MAX_VALUE, LoginGuard.WINDOW_MS)
        LoginGuard.ownTries = Guesses(LoginGuard.PER_KNOWN_ADDRESS, Int.MAX_VALUE, LoginGuard.WINDOW_MS)
        RooscapeTwoStep.read = { staff }
        RooscapeTwoStep.names = { login -> listOf(login) + joined.filterValues { it == login }.keys }
        RooscapeTwoStep.owner = { joined[it] ?: it }
        RooscapeTwoStep.ownerLogin = { it == "theowner" }
        RooscapeTwoStep.passwordOf = { n, p -> p == "pw of $n" }
        RooscapeTwoStep.issuer = { "Rooscape" }
        RooscapeTwoStep.forget()
    }

    @Suppress("UNCHECKED_CAST")
    @AfterEach fun back() {
        LoginTokens.connect = was[0] as (() -> java.sql.Connection)?
        TwoFactor.key = was[1] as () -> String
        TwoFactor.clock = was[2] as () -> Long
        LoginGuard.wrong = was[3] as Guesses; LoginGuard.codes = was[4] as Guesses; LoginGuard.tries = was[5] as Guesses; LoginGuard.ownTries = was[6] as Guesses
        RooscapeTwoStep.read = was[7] as () -> Set<String>
        RooscapeTwoStep.names = was[8] as (String) -> List<String>
        RooscapeTwoStep.owner = was[9] as (String) -> String
        RooscapeTwoStep.ownerLogin = was[10] as (String) -> Boolean
        RooscapeTwoStep.passwordOf = was[11] as (String, String) -> Boolean
        RooscapeTwoStep.issuer = was[12] as () -> String
        RooscapeTwoStep.forget()
        db.delete()
    }

    private val secrets = HashMap<String, ByteArray>()
    private fun unbase32(text: String): ByteArray {
        val bits = text.map { "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567".indexOf(it).toString(2).padStart(5, '0') }.joinToString("")
        return ByteArray(bits.length / 8) { bits.substring(it * 8, it * 8 + 8).toInt(2).toByte() }
    }
    /** The next unused code of [login]'s app: each step's code is taken once, so the clock moves on a step. */
    private fun code(login: String): String { now += TwoFactor.STEP_S * 1000; return TwoFactor.code(secrets[login]!!, now / 1000 / TwoFactor.STEP_S) }

    /** Two-factor turned on for [login] as the Account page does it: its recovery codes. */
    private fun turnOn(login: String): List<String> {
        val session = WebSessions.issue(login)!!
        val (status, begun) = RooscapeTwoStep.account("totp_begin", mapOf("name" to login, "password" to "pw of $login", "session" to session), away) { error("its own") }
        assertEquals(200, status, "$begun")
        secrets[login] = unbase32(begun["secret"].toString())
        val (ok, d) = RooscapeTwoStep.account("totp_confirm", mapOf("name" to login, "session" to session, "code" to code(login)), away) { error("its own") }
        assertEquals(200, ok, "$d")
        @Suppress("UNCHECKED_CAST") return d["codes"] as List<String>
    }

    // ---- the client's sign-in ----

    @Test fun aPlayerWithoutItSignsInAsBefore() {
        assertNull(RooscapeTwoStep.signIn("someone", mapOf("password" to "x"), away))
        assertTrue(RooscapeTwoStep.gameLogin("someone", "its password"))
    }

    @Test fun aLoginWithItOnGivesItsCodeBeforeItsToken() {
        turnOn("careful")
        val ask = RooscapeTwoStep.signIn("careful", mapOf("password" to "x"), away)!!
        assertEquals(401, ask.first); assertEquals("code", ask.second["kind"])
        val wrong = RooscapeTwoStep.signIn("Careful", mapOf("code" to "000000"), away)!!
        assertEquals("code", wrong.second["kind"]); assertEquals(RooscapeTwoStep.WRONG, wrong.second["error"])
        assertNull(RooscapeTwoStep.signIn("careful", mapOf("code" to code("careful")), away), "the right code lets its token be issued")
    }

    @Test fun aCodeWorksOnceAndARecoveryCodeOnce() {
        val recovery = turnOn("careful")
        val c = code("careful")
        assertNull(RooscapeTwoStep.signIn("careful", mapOf("code" to c), away))
        assertNotNull(RooscapeTwoStep.signIn("careful", mapOf("code" to c), away), "seen over a shoulder, it is not taken twice")
        assertNull(RooscapeTwoStep.signIn("careful", mapOf("code" to recovery[0]), away), "a lost device: a recovery code")
        assertNotNull(RooscapeTwoStep.signIn("careful", mapOf("code" to recovery[0]), away))
    }

    @Test fun wrongCodesAreCountedAndThenNoneIsChecked() {
        turnOn("careful")
        repeat(LoginGuard.PER_ACCOUNT_CODES) { i -> assertEquals("code", RooscapeTwoStep.signIn("careful", mapOf("code" to "00000$i"), "198.51.100.$i")!!.second["kind"]) }
        val held = RooscapeTwoStep.signIn("careful", mapOf("code" to code("careful")), "198.51.100.77")!!
        assertEquals(429, held.first); assertEquals("wait", held.second["kind"], "six digits are not guessed by someone with the password")
    }

    // ---- the game port ----

    @Test fun theGamePortTakesOnlyADevicesTokenOfALoginWithItOn() {
        turnOn("careful")
        val token = LoginTokens.issue("careful", "a computer")!!
        assertFalse(RooscapeTwoStep.gameLogin("careful", "pw of careful"), "the bare password does not go round the code")
        assertFalse(RooscapeTwoStep.gameLogin("careful", "A".repeat(LoginTokens.LENGTH)), "nor a password shaped like a token")
        assertTrue(RooscapeTwoStep.gameLogin("careful", token))
        joined["alt"] = "careful"
        assertFalse(RooscapeTwoStep.gameLogin("alt", "pw of careful"), "a character of the login is the login's")
        assertTrue(RooscapeTwoStep.gameLogin("Alt", token))
    }

    @Test fun turningItOnEndsEveryRememberedDevice() {
        joined["alt"] = "careful"
        val before = LoginTokens.issue("careful", "a computer")!!
        turnOn("careful")
        assertFalse(LoginTokens.check("careful", before), "each device gives a code once")
    }

    // ---- staff ----

    @Test fun staffMustHaveItOn() {
        staff = setOf("the_mod", "modchar")
        joined["modchar"] = "holder"
        for (login in listOf("the_mod", "holder", "theowner")) {
            assertTrue(RooscapeTwoStep.required(login), login)
            val no = RooscapeTwoStep.signIn(login, emptyMap<String, Any>(), away)!!
            assertEquals(403, no.first); assertEquals("twofactor", no.second["kind"]); assertEquals(RooscapeTwoStep.SETUP, no.second["error"])
            assertFalse(RooscapeTwoStep.gameLogin(login, "pw of $login"), "nor by the game port")
        }
        assertFalse(RooscapeTwoStep.gameLogin("modchar", "pw of holder"), "a character with rights binds its login")
        assertFalse(RooscapeTwoStep.required("someone"))
        turnOn("the_mod")
        assertEquals("code", RooscapeTwoStep.signIn("the_mod", emptyMap<String, Any>(), away)!!.second["kind"], "on: asked for its code like anyone")
        val session = WebSessions.issue("the_mod")!!
        val off = RooscapeTwoStep.account("totp_off", mapOf("name" to "the_mod", "password" to "pw of the_mod", "session" to session, "code" to code("the_mod")), away) { error("its own") }
        assertEquals(409, off.first, "staff do not turn it off")
        assertTrue(TwoFactor.on("the_mod"))
    }

    @Test fun rightsGivenHoldWithinTheRefresh() {
        assertFalse(RooscapeTwoStep.required("riser", 1_000_000L))
        staff = setOf("riser")
        assertFalse(RooscapeTwoStep.required("riser", 1_000_000L + RooscapeTwoStep.REFRESH_MS - 1))
        assertTrue(RooscapeTwoStep.required("riser", 1_000_000L + RooscapeTwoStep.REFRESH_MS))
    }

    // ---- the Account page ----

    private val made = ArrayList<String>()
    /** Upstream's own answer to a right password at the Account page's login: a new session. */
    private fun upstreamLogin(n: String): () -> Pair<Int, Map<String, Any?>> = { 200 to mapOf("ok" to true, "name" to n, "session" to WebSessions.issue(n)!!.also { made += it }) }

    @Test fun theAccountPagesSignInAsksForTheCodeToo() {
        assertEquals(200, RooscapeTwoStep.account("login", mapOf("name" to "careful", "password" to "p"), away, upstreamLogin("careful")).first, "off: as upstream")
        turnOn("careful")
        val ask = RooscapeTwoStep.account("login", mapOf("name" to "Careful", "password" to "p"), away, upstreamLogin("careful"))
        assertEquals(401 to "code", ask.first to ask.second["error"])
        assertNull(WebSessions.account(made.last()), "the session a right password made is ended until the code is given")
        val wrong = RooscapeTwoStep.account("login", mapOf("name" to "careful", "password" to "p", "code" to "000000"), away, upstreamLogin("careful"))
        assertEquals(401 to "code_wrong", wrong.first to wrong.second["error"])
        assertNull(WebSessions.account(made.last()))
        val refused = RooscapeTwoStep.account("login", mapOf("name" to "careful", "password" to "bad", "code" to "000000"), away) { 401 to mapOf("error" to "login") }
        assertEquals("login", refused.second["error"], "a wrong password is upstream's plain refusal, code or not")
        val ok = RooscapeTwoStep.account("login", mapOf("name" to "careful", "password" to "p", "code" to code("careful")), away, upstreamLogin("careful"))
        assertEquals(200, ok.first)
        assertEquals("careful", WebSessions.account(made.last()))
        assertTrue(TwoFactor.passed(made.last(), "careful"), "the staff portal does not ask this sign-in again")
    }

    @Test fun whatTakesThePasswordTakesTheSignInToo() {
        turnOn("careful")
        var ran = 0
        val run = { ran++; 200 to mapOf<String, Any?>("ok" to true) }
        for (action in listOf("password", "email", "delete", "delete_character", "attach", "characters"))
            assertEquals(401 to "session", RooscapeTwoStep.account(action, mapOf("name" to "careful", "password" to "pw of careful"), away, run).let { it.first to it.second["error"] }, action)
        assertEquals(0, ran, "a stolen password alone changes nothing")
        val session = WebSessions.issue("careful")!!
        assertEquals(200, RooscapeTwoStep.account("password", mapOf("name" to "careful", "password" to "pw of careful", "session" to session), away, run).first)
        assertEquals(200, RooscapeTwoStep.account("characters", mapOf("name" to "careful", "session" to session), away, run).first, "the session's own actions are upstream's")
        assertEquals(200, RooscapeTwoStep.account("reset", mapOf("token" to "t", "password" to "new"), away, run).first, "a mailed link names no account here")
        assertEquals(200, RooscapeTwoStep.account("password", mapOf("name" to "someone", "password" to "p"), away, run).first, "a login without it: as upstream")
        assertEquals(4, ran)
        joined["alt"] = "careful"
        assertEquals(401, RooscapeTwoStep.account("login", mapOf("name" to "alt", "password" to "an old one"), away, run).first, "a character's name signs in as its login only")
    }

    @Test fun aPlayerTurnsItOnAndOffAtTheAccountPage() {
        val session = WebSessions.issue("careful")!!
        fun act(action: String, vararg f: Pair<String, String>) = RooscapeTwoStep.account(action, mapOf("name" to "careful", "session" to session) + f, away) { error("its own") }
        assertEquals(false, act("totp_status").second["on"])
        assertEquals(401, RooscapeTwoStep.account("totp_status", mapOf("name" to "careful", "session" to "another's"), away) { error("its own") }.first)
        assertEquals(401, act("totp_begin", "password" to "wrong").first, "its key is said to its password only")
        val begun = act("totp_begin", "password" to "pw of careful").second
        assertTrue(begun["uri"].toString().startsWith("otpauth://totp/Rooscape:careful?secret="))
        secrets["careful"] = unbase32(begun["secret"].toString())
        assertEquals(401 to "code_wrong", act("totp_confirm", "code" to "000000").let { it.first to it.second["error"] })
        assertFalse(TwoFactor.on("careful"))
        val on = act("totp_confirm", "code" to code("careful")).second
        assertEquals(true, on["on"]); assertEquals(TwoFactor.RECOVERY, (on["codes"] as List<*>).size)
        assertEquals(TwoFactor.RECOVERY, act("totp_status").second["recovery"])
        assertEquals(401, act("totp_off", "password" to "pw of careful", "code" to "000000").first)
        assertEquals(401, act("totp_off", "password" to "wrong", "code" to code("careful")).first)
        assertTrue(TwoFactor.on("careful"))
        assertEquals(200, act("totp_off", "password" to "pw of careful", "code" to code("careful")).first)
        assertFalse(TwoFactor.on("careful"))
    }

    @Test fun aNameWithItOnJoinsNoOtherLogin() {
        assertNull(RooscapeTwoStep.joinRefusal("someone"))
        turnOn("careful")
        assertNotNull(RooscapeTwoStep.joinRefusal("Careful"), "its password alone would hand it to another login")
    }

    // ---- upstream's files still call it ----

    private fun source(path: String) = generateSequence(File("").absoluteFile) { it.parentFile }.map { File(it, path) }.first { it.isFile }.readText()

    @Test fun upstreamsFilesStillCallIt() {
        val tokens = source("server/src/main/platform/accounts/LoginTokens.kt")
        val hook = tokens.indexOf("RooscapeTwoStep.signIn(account, body, address)?.let { return Http.json(ex, it.second, it.first) }")
        assertTrue(hook > 0, "the client's sign-in asks for the code")
        assertTrue(hook < tokens.indexOf("issue(account, body[\"device\"]"), "before its token is issued")
        val login = source("server/src/main/core/net/event/LoginReadEvent.kt")
        val gate = login.indexOf("if (!platform.accounts.RooscapeTwoStep.gameLogin(info.username, info.password)) { session.write(AuthResponse.InvalidCredentials); return }")
        assertTrue(gate > login.indexOf("GameWorld.authenticator.checkLogin(info.username, info.password)"), "the game port asks once the password is right")
        assertTrue(gate < login.indexOf("platform.live.Watch.login(") && gate < login.indexOf("Login.proceedWith("), "before a watch or a login goes on")
        assertTrue("RooscapeTwoStep.joinRefusal(account)?.let { return it }" in source("server/src/main/platform/accounts/McpTokens.kt"))
        val account = source("server/src/main/platform/live/Account.kt")
        assertTrue("platform.accounts.RooscapeTwoStep.account(action, b, address) { when (action) {" in account, "the Account page's actions pass through it")
        // every action that takes a password is one this class knows how to hold: a new one upstream adds is looked at
        val actions = Regex("\"(\\w+)\" -> ").findAll(account.substringAfter("RooscapeTwoStep.account(action, b, address)")).map { it.groupValues[1] }.toSet()
        assertEquals(setOf("login", "email", "me", "logout", "password", "forgot", "link", "reset", "confirm", "characters", "create", "attach", "agents",
            "agent_give", "agent_take", "delete_character", "delete", "drop"), actions, "upstream's Account actions changed: check each against RooscapeTwoStep.account")
    }
}
