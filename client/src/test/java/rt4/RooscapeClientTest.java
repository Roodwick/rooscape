package rt4;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.List;
import org.junit.Test;

/** Rooscape: the client shows no AI play (RooscapeClient). */
public class RooscapeClientTest {
	@Test
	public void noCopilotCommandsAndMcpIsUnknown() {
		Component[][] saved = InterfaceList.components;
		java.util.function.Consumer<String> send = AcademyChat.send, say = AcademyChat.say;
		java.util.function.BooleanSupplier inClan = AcademyChat.inClan;
		List<String> sent = new java.util.ArrayList<>(), said = new java.util.ArrayList<>();
		try {
			InterfaceList.components = new Component[800][];
			AcademyChat.send = sent::add;
			AcademyChat.say = said::add;
			AcademyChat.inClan = () -> false;
			assertFalse(RooscapeClient.AI);
			assertTrue(AcademyChat.matches("/cop").isEmpty());
			assertTrue(AcademyChat.matches("/mcp").isEmpty());
			assertTrue(AcademyChat.runCommand("/copilot chop some logs"));
			assertTrue(AcademyChat.runCommand("/mcp chop some logs"));
			assertTrue("nothing reaches the world", sent.isEmpty());
			assertEquals("Unknown command: /mcp (try /help)", said.get(said.size() - 1));
			said.clear();
			AcademyChat.runCommand("/help");
			String help = said.toString().toLowerCase();
			assertFalse(help, help.contains("co-pilot") || help.contains("copilot") || help.contains("/mcp"));
		} finally {
			InterfaceList.components = saved;
			AcademyChat.send = send;
			AcademyChat.say = say;
			AcademyChat.inClan = inClan;
			VarcDomain.varcstrs[1] = null;
		}
	}

	@Test
	public void anAccountsSyncedSettingNeverShowsTheTab() {
		AcademySettings.take(java.util.Collections.singletonMap("Co-pilot tab", 1));
		assertFalse(AcademyCopilot.shown);
	}

	@Test
	public void noCopilotTabOrSettingsAndNoCopilotFill() {
		assertFalse(AcademyCopilot.shown);
		assertFalse(AcademyCopilot.on());
		assertFalse(RooscapeClient.kind(1));
		assertTrue(RooscapeClient.kind(0) && RooscapeClient.kind(2) && RooscapeClient.kind(3) && RooscapeClient.kind(4));
	}
}
