package rt4;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

/** Rooscape: the login screen's Discord button opens Rooscape's own Discord, not upstream's (AcademyLinks.DISCORD). */
public class RooscapeDiscordTest {
	@Test
	public void theButtonOpensRooscapesDiscord() {
		assertEquals("https://discord.gg/3ayfKjtVEv", AcademyLinks.DISCORD);
	}
}
