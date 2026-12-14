package platform.accounts

import core.game.world.GameWorld
import platform.live.Signup
import platform.live.WorldPreset

/**
 * Rooscape (local change, not upstream): two-factor for every login, not the staff portal alone. It is upstream's own
 * [TwoFactor] (an authenticator app's code, ten recovery codes, one secret a login), asked where a password is taken:
 * - The client's sign-in ([signIn]; LoginTokens' /api/login-token/password): a login with two-factor on gives its code
 *   after its password and gets the device's token only then. A remembered device logs in with its token and is not
 *   asked again, so the code is asked once a computer.
 * - The game port ([gameLogin]; LoginReadEvent): such a login enters with a device's token only, never its bare
 *   password, so the old way in does not go round the code.
 * - The website's Account page ([account]; Account.register): its sign-in gives the code too, and whatever takes the
 *   password (email, new password, deleting) takes the sign-in's session with it. Two-factor is turned on and off
 *   there (totp_status, totp_begin, totp_confirm, totp_off), by any player.
 * - A name with two-factor on joins no other login by its password alone ([joinRefusal]; McpTokens.link).
 * A login that is staff ([required]: an owner, or it or one of its characters has rights) must have it on: without it
 * the game turns it away and says where to turn it on. Turning it on ends every remembered device of the login, so
 * each gives a code once. A lost device: a recovery code, or the host's operator (`mod.py ... twofactor <name>`).
 */
object RooscapeTwoStep {
    const val MODERATOR = 1
    const val REFRESH_MS = 10_000L
    const val ASK = "Enter the code from your\nauthenticator app."
    const val WRONG = "That code is not right.\nTry the next one."
    const val WAIT = "Too many wrong codes.\nWait ten minutes."
    const val SETUP = "Staff need two-factor: turn it on\nat the website's Account page."
    val OWN = setOf("totp_status", "totp_begin", "totp_confirm", "totp_off")

    /** Every account with rights (a test's own). */
    @Volatile internal var read: () -> Set<String> = {
        WorldPreset.staffList().filter { ((it["rights"] as? Number)?.toInt() ?: 0) >= MODERATOR }.map { key(it["account"].toString()) }.toSet()
    }
    /** The names a login owns, and the login a name belongs to (a test's own). */
    @Volatile internal var names: (String) -> List<String> = { Characters.names(it) }
    @Volatile internal var owner: (String) -> String = { Characters.owner(it) }
    @Volatile internal var ownerLogin: (String) -> Boolean = { WorldPreset.ownerName(it) }
    @Volatile internal var passwordOf: (String, String) -> Boolean = { n, p -> GameWorld.authenticator.checkPassword(n, p) }
    @Volatile internal var issuer: () -> String = { core.ServerConstants.SERVER_NAME.ifEmpty { "Rooscape" } }
    @Volatile private var held: Pair<Long, Set<String>> = 0L to emptySet()

    private fun key(account: String) = account.trim().lowercase().replace(' ', '_')

    private fun staff(now: Long): Set<String> {
        held.let { (at, set) -> if (now - at in 0 until REFRESH_MS) return set }
        val set = try { read() } catch (e: Exception) { held.second }
        held = now to set
        return set
    }

    /** The staff are read again at the next ask (a test's change). */
    fun forget() { held = 0L to emptySet() }

    /** Whether [login] must have two-factor on: an owner, or it or a character of it has rights. */
    fun required(login: String, now: Long = System.currentTimeMillis()): Boolean {
        val all = try { names(key(login)) } catch (e: Exception) { listOf(key(login)) }
        return all.any { ownerLogin(it) || it in staff(now) }
    }

    /** [typed] against [login]'s two-factor from [address]: "ok", "wrong" or "wait". Wrong ones count as the staff portal's do. */
    private fun code(login: String, typed: String, address: String): String {
        if (LoginGuard.wrong.blocked(address) || LoginGuard.codes.blocked(login)) return "wait"
        if (TwoFactor.check(login, typed) != null) return "ok"
        LoginGuard.wrong.wrong(address); LoginGuard.codes.wrong(login)
        return "wrong"
    }

    // ---- the client's sign-in ----

    /**
     * [account] gave its right password at the client's sign-in with [body] from [address]: null when its token may be
     * issued, else the refusal (status, answer). The answer's "kind" is "code" while a code is wanted or was wrong (the
     * client asks for it and sends the sign-in again with "code"), "wait" past the wrong ones, "twofactor" for staff
     * who have not turned it on.
     */
    fun signIn(account: String, body: Map<*, *>, address: String): Pair<Int, Map<String, Any?>>? {
        val login = key(account)
        if (!TwoFactor.on(login)) return if (required(login)) 403 to mapOf("error" to SETUP, "kind" to "twofactor") else null
        val typed = body["code"]?.toString()?.trim().orEmpty().take(32)
        if (typed.isEmpty()) return 401 to mapOf("error" to ASK, "kind" to "code")
        return when (code(login, typed, address)) {
            "ok" -> null
            "wait" -> 429 to mapOf("error" to WAIT, "kind" to "wait")
            else -> 401 to mapOf("error" to WRONG, "kind" to "code")
        }
    }

    // ---- the game port ----

    /**
     * Whether [username], whose [password] the world has just found right, may enter by the game port: a login with
     * two-factor on only with a device's token (given after its code), staff without it not at all, anyone else as before.
     */
    fun gameLogin(username: String, password: String): Boolean {
        val login = owner(key(username))
        if (!TwoFactor.on(login)) return !required(login)
        return LoginTokens.looksLike(password) && LoginTokens.check(login, password)
    }

    // ---- joining a name to another login ----

    /** Why [account] may not join another login by its password: it has two-factor on. Null when it may. */
    fun joinRefusal(account: String): String? =
        if (TwoFactor.on(key(account))) "${key(account)} has two-factor on: turn it off at its own Account page first" else null

    // ---- the website's Account page ----

    /** The website's sign-in of [login] that came with [b]: `signed` (the website sends its cookie's session so with
     *  every action), else upstream's `session`. Null when it is not that login's. */
    private fun session(b: Map<*, *>, login: String) = (b["signed"] ?: b["session"])?.toString().orEmpty().takeIf { it.isNotEmpty() && WebSessions.account(it) == login }

    /**
     * The Account page's [action] with [b] from [address]; [run] is upstream's own answer to it. Its own actions
     * ([OWN]) are answered here. For a login with two-factor on: `login` gives its `code` after its password (401
     * {error: code} asks for it, {error: code_wrong} says it was wrong; the session a right password made is ended
     * until then), and every other action that takes the password takes the sign-in's session too (`signed`). A character's
     * name whose login has it on signs in as the login only.
     */
    fun account(action: String, b: Map<*, *>, address: String, run: () -> Pair<Int, Map<String, Any?>>): Pair<Int, Map<String, Any?>> {
        fun s(k: String) = b[k]?.toString() ?: ""
        if (s("name").isBlank()) return run() // a mailed link's actions, a sign-out, a world's own
        val n = Signup.name(s("name"))
        if (action in OWN) return own(action, n, b, address)
        val login = try { owner(n) } catch (e: Exception) { n }
        if (!TwoFactor.on(login)) return run()
        if (s("password").isEmpty()) return run() // the session's own actions: it was given only after a code
        if (login != n) return 401 to mapOf("error" to "login")
        if (action != "login") return if (session(b, n) == null) 401 to mapOf("error" to "session") else run()
        val out = run()
        val made = out.second["session"]?.toString().orEmpty()
        if (out.first != 200 || made.isEmpty()) return out
        val typed = s("code").trim().take(32)
        val answer = if (typed.isEmpty()) "ask" else code(n, typed, address)
        if (answer == "ok") { TwoFactor.pass(made, n); return out }
        WebSessions.end(made)
        return when (answer) {
            "wait" -> 429 to mapOf("error" to "limit")
            "wrong" -> 401 to mapOf("error" to "code_wrong")
            else -> 401 to mapOf("error" to "code")
        }
    }

    private fun refused(why: String) = 409 to mapOf<String, Any?>("error" to "refused", "why" to why)

    /** [n]'s password, counted as the Account page's own checks are. Null when right, else the refusal. */
    private fun password(n: String, password: String, address: String): Pair<Int, Map<String, Any?>>? {
        if (LoginGuard.wrong.blocked(address) || !LoginGuard.mayTry(n, address)) return 429 to mapOf("error" to "limit")
        if (password.isEmpty() || !passwordOf(n, password)) { LoginGuard.wrong.wrong(address); return 401 to mapOf("error" to "login") }
        return null
    }

    private fun state(n: String): Map<String, Any?> {
        val on = TwoFactor.on(n)
        return mapOf("ok" to true, "name" to n, "on" to on, "required" to required(n), "recovery" to if (on) TwoFactor.left(n) else null)
    }

    /** Two-factor's own actions for the signed-in [n] (its session; its password too to begin or to turn it off). */
    private fun own(action: String, n: String, b: Map<*, *>, address: String): Pair<Int, Map<String, Any?>> {
        fun s(k: String) = b[k]?.toString() ?: ""
        session(b, n) ?: return 401 to mapOf("error" to "session")
        if (owner(n) != n) return refused("$n is a character of ${owner(n)}: two-factor is the login's")
        return when (action) {
            "totp_status" -> 200 to state(n)
            "totp_begin" -> {
                password(n, s("password"), address)?.let { return it }
                val (secret, uri) = TwoFactor.begin(n, issuer()) ?: return refused("Two-factor is already on.")
                200 to mapOf("ok" to true, "secret" to secret, "uri" to uri)
            }
            "totp_confirm" -> {
                if (LoginGuard.wrong.blocked(address) || LoginGuard.codes.blocked(n)) return 429 to mapOf("error" to "limit")
                val codes = TwoFactor.confirm(n, s("code").trim().take(32))
                    ?: run { LoginGuard.wrong.wrong(address); LoginGuard.codes.wrong(n); return 401 to mapOf("error" to "code_wrong") }
                TwoFactor.pass(session(b, n)!!, n)
                // every remembered device gives a code once: its token ends here
                for (name in try { names(n) } catch (e: Exception) { listOf(n) }) LoginTokens.revokeAll(name)
                200 to state(n) + ("codes" to codes)
            }
            else -> { // totp_off
                if (required(n)) return refused("This login is staff: two-factor stays on.")
                if (!TwoFactor.on(n)) return refused("Two-factor is not on.")
                password(n, s("password"), address)?.let { return it }
                when (code(n, s("code").trim().take(32), address)) {
                    "ok" -> { TwoFactor.reset(n); 200 to state(n) }
                    "wait" -> 429 to mapOf("error" to "limit")
                    else -> 401 to mapOf("error" to "code_wrong")
                }
            }
        }
    }
}
