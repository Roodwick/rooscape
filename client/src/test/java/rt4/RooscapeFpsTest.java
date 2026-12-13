package rt4;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import org.junit.After;
import org.junit.Test;

/** Rooscape: the frame rate, Unlock FPS (RooscapeFps) and the sharp picture on all cores. */
public class RooscapeFpsTest {
	private final int state = client.gameState;
	private final int size = NpcList.size;
	private final int camX = Camera.cameraX, camY = Camera.cameraY, camType = Camera.cameraType;
	private final long rate = GameShell.VARIABLE_RENDER_RATE_NS;

	@After
	public void back() {
		RooscapeFps.restore();
		RooscapeFps.set(false, 0);
		RooscapeFps.drawNow(0);
		client.gameState = state;
		NpcList.npcs[7] = null;
		NpcList.npcs[8] = null;
		NpcList.size = size;
		Camera.cameraX = camX;
		Camera.cameraY = camY;
		Camera.cameraType = camType;
		GameShell.VARIABLE_RENDER_RATE_NS = rate;
	}

	private static String src(String f) throws Exception {
		return new String(Files.readAllBytes(Paths.get("src/main/java/" + f)), StandardCharsets.UTF_8);
	}

	private static int count(String s, String what) {
		return s.split(java.util.regex.Pattern.quote(what), -1).length - 1;
	}

	@Test
	public void offDrawsOnlyAfterTheGameMoved() {
		RooscapeFps.set(false, 0);
		RooscapeFps.drawNow(0);
		assertFalse("no step, no frame, however long since the last", RooscapeFps.drawNow(1_000_000_000L));
		RooscapeFps.stepped(1);
		assertTrue(RooscapeFps.drawNow(0));
		assertFalse("one frame per step", RooscapeFps.drawNow(0));
		assertEquals("off waits only for the next step", 20_000_000L, RooscapeFps.waitNs(20_000_000L, 3_000_000L));
	}

	@Test
	public void unlockedDrawsOnTheFrameClock() {
		GameShell.setFpsTarget(144);
		RooscapeFps.set(true, 0);
		assertEquals(6_944_444L, RooscapeFps.frameNs(), 1);
		assertFalse(RooscapeFps.drawNow(6_000_000L));
		assertTrue(RooscapeFps.drawNow(7_000_000L));
		assertEquals("the sooner of step and frame", 3_000_000L, RooscapeFps.waitNs(20_000_000L, 3_000_000L));
		RooscapeFps.set(true, 60);
		assertEquals("the plugin's limit", 16_666_666L, RooscapeFps.frameNs());
	}

	@Test
	public void pauseWaitsToTheTime() {
		RooscapeFps.set(true, 0);
		long t = System.nanoTime();
		RooscapeFps.pause(3_500_000L);
		long took = System.nanoTime() - t;
		assertTrue("waited " + took, took >= 3_500_000L && took < 40_000_000L);
	}

	@Test
	public void behindAndAlpha() {
		assertEquals(1.0, RooscapeFps.alpha(5, 0), 0);
		assertEquals(0.5, RooscapeFps.alpha(110_000_000L, 100_000_000L), 1e-9);
		assertEquals(1.0, RooscapeFps.alpha(200_000_000L, 100_000_000L), 0);
		assertEquals(0.0, RooscapeFps.alpha(90_000_000L, 100_000_000L), 0);
		assertEquals("half a step behind", 8, RooscapeFps.behind(100, 116, 0.5));
		assertEquals(-8, RooscapeFps.behind(116, 100, 0.5));
		assertEquals("at the step's end, where the game has it", 0, RooscapeFps.behind(100, 116, 1.0));
		assertEquals("a jump is not smoothed", 0, RooscapeFps.behind(100, 100 + RooscapeFps.JUMP + 1, 0.5));
	}

	@Test
	public void placeMovesBetweenStepsAndRestorePutsBack() {
		client.gameState = 30;
		Npc walker = new Npc(), jumper = new Npc();
		walker.xFine = 1000;
		walker.yFine = 2000;
		jumper.xFine = 5000;
		jumper.yFine = 5000;
		NpcList.npcs[7] = walker;
		NpcList.npcs[8] = jumper;
		NpcList.ids[0] = 7;
		NpcList.ids[1] = 8;
		NpcList.size = 2;
		Camera.cameraType = 1;
		Camera.cameraX = 300;
		Camera.cameraY = 400;
		RooscapeFps.set(true, 0);
		RooscapeFps.beforeStep();
		walker.xFine += 16; // the step: a walk, a teleport and the camera's follow
		jumper.xFine += 1280;
		Camera.cameraX += 10;
		RooscapeFps.stepped(1);
		RooscapeFps.place();
		assertTrue(RooscapeFps.placed());
		assertTrue("between where it was and where it is", walker.xFine >= 1000 && walker.xFine < 1016);
		assertEquals(2000, walker.yFine);
		assertEquals("a teleport is shown where it ended", 6280, jumper.xFine);
		assertTrue(Camera.cameraX >= 300 && Camera.cameraX < 310);
		RooscapeFps.place();
		walker.yFine += 3; // anything the frame itself changes is kept
		RooscapeFps.restore();
		assertFalse(RooscapeFps.placed());
		assertEquals(1016, walker.xFine);
		assertEquals(2003, walker.yFine);
		assertEquals(6280, jumper.xFine);
		assertEquals(310, Camera.cameraX);
	}

	@Test
	public void offPlacesNothing() {
		client.gameState = 30;
		Npc walker = new Npc();
		walker.xFine = 1000;
		NpcList.npcs[7] = walker;
		NpcList.ids[0] = 7;
		NpcList.size = 1;
		RooscapeFps.set(false, 0);
		RooscapeFps.beforeStep();
		walker.xFine += 16;
		RooscapeFps.stepped(1);
		RooscapeFps.place();
		assertFalse(RooscapeFps.placed());
		assertEquals(1016, walker.xFine);
	}

	@Test
	public void sharpPictureOnAllCoresIsTheSame() {
		int gw = 1707, gh = 960, sw = 2560, sh = 1440;
		int[] px = new int[gw * gh];
		java.util.Random r = new java.util.Random(4);
		for (int i = 0; i < px.length; i++) {
			px[i] = r.nextInt(0x1000000);
		}
		int[] one = new int[sw * sh], all = new int[sw * sh];
		setTaps(gw, gh, sw, sh); // the column and row taps for 1.5 times
		RooscapeSharpStretch.fill(px, gw, one, sw, 0, 0, sw, sh);
		RooscapeSharpStretch.fillRows(px, gw, all, sw, 0, 0, sw, sh);
		assertArrayEquals(one, all);
		java.util.Arrays.fill(all, 0);
		RooscapeSharpStretch.fillRows(px, gw, all, sw, 10, 33, 2000, 1111);
		for (int y = 33; y < 1111; y++) {
			for (int x = 10; x < 2000; x++) {
				assertEquals(one[y * sw + x], all[y * sw + x]);
			}
		}
	}

	private static void setTaps(int gw, int gh, int sw, int sh) {
		try {
			java.lang.reflect.Method m = RooscapeSharpStretch.class.getDeclaredMethod("prepare", int.class, int.class, int.class, int.class, double.class);
			m.setAccessible(true);
			m.invoke(null, gw, gh, sw, sh, 1.5);
		} catch (ReflectiveOperationException e) {
			throw new AssertionError(e);
		}
	}

	@Test
	public void theHooksAreInPlace() throws Exception {
		String shell = src("rt4/GameShell.java");
		assertEquals("the main loop's seven hooks and the screen's rate", 8, count(shell, "RooscapeFps."));
		assertEquals(1, count(shell, "RooscapeFps.drawNow(renderDelta)"));
		assertEquals(1, count(shell, "RooscapeFps.pause(nextUpdate)"));
		assertEquals(1, count(shell, "RooscapeFps.beforeStep();"));
		assertEquals(1, count(shell, "RooscapeFps.restore();"));
		assertEquals(1, count(shell, "RooscapeFps.stepped(logicCycles);"));
		assertEquals("upstream's millisecond sleep is gone from the loop", 0, count(shell, "ThreadUtils.sleep(nextUpdate)"));
		assertEquals(1, count(src("rt4/ScriptRunner.java"), "RooscapeFps.place();"));
		assertEquals(1, count(src("rt4/RooscapeCamera.java"), "\t\tturn();"));
		assertEquals(1, count(src("rt4/RooscapeSharpStretch.java"), "fillRows(px, bw, out, sw, sx0, sy0, sx1, sy1);"));
		assertEquals("the plugin is on the list", 1, count(src("net/runelite/client/plugins/PluginManager.java"), "unlockfps.UnlockFpsPlugin.class"));
		assertTrue("off by default", src("net/runelite/client/plugins/unlockfps/UnlockFpsPlugin.java").contains("enabledByDefault = false"));
	}
}
