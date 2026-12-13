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

	@Test
	public void theTabKeysHaveNoCopilotRowAndItsKeyOpensTheIgnoreList() {
		assertFalse(java.util.Arrays.asList(AcademyHotkeys.TABS).contains(AcademyCopilot.TAB_NAME));
		assertEquals("Ignore List", AcademyHotkeys.TABS[8]);
		assertEquals("F9 stays the key of the freed stone's tab", 9, AcademyHotkeys.keys[8]);
	}

	@Test
	public void noSettingAPlayerSeesNamesAiPlay() {
		java.util.regex.Pattern words = java.util.regex.Pattern.compile("\\bAIs?\\b|co-?pilot|\\bagents?\\b|\\bMCP\\b|\\bRL\\b", java.util.regex.Pattern.CASE_INSENSITIVE);
		for (AcademySettings.Setting s : AcademySettings.SETTINGS) {
			if (s.shown.getAsBoolean()) {
				assertFalse(s.name, words.matcher(s.name + " " + s.about + " " + s.section).find());
			}
		}
	}

	@Test
	public void leaderboardsCallTrainedBotsBots() {
		assertEquals("trained bot", RooscapeClient.kindLabel("RL"));
		assertEquals("resident", RooscapeClient.kindLabel("resident"));
	}

	/** The trained and resident bots' name chips carry the scripted bot's B (upstream's read RL and AI), in their own colours. */
	@Test
	public void theBotsNameChipsSayBNotAiOrRl() throws Exception {
		java.io.File dir = new java.io.File("sprites/academy/name_icons");
		java.awt.image.BufferedImage bot = javax.imageio.ImageIO.read(new java.io.File(dir, "bot.png"));
		for (String chip : new String[] {"rl_agent.png", "resident.png"}) {
			java.awt.image.BufferedImage img = javax.imageio.ImageIO.read(new java.io.File(dir, chip));
			assertEquals(chip, bot.getWidth(), img.getWidth());
			assertEquals(chip, bot.getHeight(), img.getHeight());
			for (int y = 0; y < bot.getHeight(); y++) {
				for (int x = 0; x < bot.getWidth(); x++) {
					boolean letter = (bot.getRGB(x, y) & 0xffffffff) == 0xffffffff, ours = (img.getRGB(x, y) & 0xffffffff) == 0xffffffff;
					assertEquals(chip + " at " + x + "," + y, letter, ours);
				}
			}
		}
	}
}
