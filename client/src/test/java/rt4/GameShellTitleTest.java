package rt4;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class GameShellTitleTest {

	/** The window says OSRS Academy and the world, as RuneLite's "RuneLite - name"; only a home build names its host. */
	@Test
	public void titleNamesTheGameAndWorld() {
		assertEquals("Rooscape", GameShell.windowTitle(null, null, null));
		assertEquals("Rooscape - Express", GameShell.windowTitle("Express", null, ""));
		assertEquals("Rooscape - Express - Zander", GameShell.windowTitle("Express", null, "Zander"));
		assertEquals("Rooscape - Zander", GameShell.windowTitle("Rooscape", null, "Zander"));
		assertEquals("Rooscape - Testing (192.0.2.7) - Zander", GameShell.windowTitle("Testing", "192.0.2.7", "Zander"));
	}
}
