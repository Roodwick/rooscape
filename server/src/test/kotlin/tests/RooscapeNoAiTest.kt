import platform.agent.Mcp
import platform.agent.RooscapeNoAi
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.net.HttpURLConnection
import java.net.URL

/** Rooscape: with ai_play = false the world answers 404 to every way AI play comes in, and to nothing else. */
class RooscapeNoAiTest {
    @AfterEach fun upstream() { RooscapeNoAi.off = { false } }

    private fun code(path: String, method: String = "GET", bearer: Boolean = false): Int {
        val c = URL("http://127.0.0.1:${Mcp.port}$path").openConnection() as HttpURLConnection
        c.requestMethod = method
        if (bearer) c.setRequestProperty("Authorization", "Bearer abc")
        if (method == "POST") { c.doOutput = true; c.setRequestProperty("Content-Type", "application/json"); c.outputStream.use { it.write("{}".toByteArray()) } }
        return c.responseCode.also { c.disconnect() }
    }

    @Test fun theAiRoutesAreRefusedAndNothingElse() {
        // paths of this test's own, under the AI routes (Mcp is one server for every test in the run: never a route another registers)
        Mcp.start(0)
        val ai = listOf("/connect/rooscape-test", "/api/devices/rooscape-test", "/authorize/rooscape-test")
        for (p in ai + listOf("/api/login-token/rooscape-test", "/api/rooscape-test"))
            Mcp.context(p) { ex -> ex.sendResponseHeaders(200, -1); ex.close() }
        RooscapeNoAi.off = { true }
        for (p in ai) assertEquals(404, code(p), p)
        assertEquals(404, code("/mcp", "POST", bearer = true))
        assertEquals(200, code("/api/login-token/rooscape-test"))
        assertEquals(200, code("/api/rooscape-test"))
        assertTrue(code("/mcp", "POST") != 404) // the world's own services (operator, research token, world_info) keep /mcp
        RooscapeNoAi.off = { false }
        for (p in ai) assertEquals(200, code(p), p)
    }

    @Test fun thePathsCoverWhatIsUnderThem() {
        assertTrue(RooscapeNoAi.aiPath("/api/copilot/panel"))
        assertTrue(RooscapeNoAi.aiPath("/api/agents/mine/stop"))
        assertTrue(RooscapeNoAi.aiPath("/.well-known/oauth-protected-resource/mcp"))
        assertFalse(RooscapeNoAi.aiPath("/api/characters"))
        assertFalse(RooscapeNoAi.aiPath("/api/devicesx"))
        assertFalse(RooscapeNoAi.aiPath("/tokenx"))
    }

    @Test fun playersReadBotsNeverAgents() {
        RooscapeNoAi.off = { true }
        assertEquals("Trained bots", content.system.groupfinder.GroupFinder.Kind.RL.label)
        assertEquals("trained bot", RooscapeNoAi.shown("RL agent"))
        assertEquals("Scripted bots", content.system.groupfinder.GroupFinder.Kind.BOT.label)
        RooscapeNoAi.off = { false }
        assertEquals("RL agents", content.system.groupfinder.GroupFinder.Kind.RL.label)
    }

    /** The Group Finder's player-facing lines name the trained bots only through RooscapeNoAi.shown: an upstream line that
     *  writes "RL agent" itself fails here. */
    @Test fun theGroupFinderSaysRlAgentOnlyThroughShown() {
        val dir = java.io.File("src/main/content/system/groupfinder")
        for (f in dir.listFiles()!!.filter { it.extension == "kt" }) {
            f.readLines().forEachIndexed { i, line ->
                if (line.trim().let { it.startsWith("*") || it.startsWith("/**") }) return@forEachIndexed
                val code = line.substringBefore("//").replace(Regex("""/\*.*?\*/"""), "")
                val bare = code.replace("RooscapeNoAi.shown(\"RL agent\")", "").replace("RL(\"RL agents\")", "")
                assertFalse(bare.contains("\"RL agent") || bare.contains("RL agent,"), "${f.name}:${i + 1}: $line")
            }
        }
    }
}
