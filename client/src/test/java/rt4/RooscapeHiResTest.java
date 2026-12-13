package rt4;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.awt.Graphics;
import java.awt.image.BufferedImage;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import org.junit.After;
import org.junit.Test;

/** Rooscape: Stretched Mode's sharp 3D world (RooscapeHiRes). */
public class RooscapeHiResTest {
	private final int fw = GameShell.frameWidth, fh = GameShell.frameHeight, cw = GameShell.canvasWidth, ch = GameShell.canvasHeight;
	private final double cs = GameShell.canvasScale;
	private final int state = client.gameState;

	@After
	public void off() {
		RooscapeHiRes.focal = 512;
		RooscapeHiRes.drawnAt = 0;
		RooscapeStretch.set(false, 50, false, false);
		GameShell.frameWidth = GameShell.canvasWidth = 1024;
		GameShell.frameHeight = GameShell.canvasHeight = 768;
		RooscapeStretch.apply();
		GameShell.frameWidth = fw;
		GameShell.frameHeight = fh;
		GameShell.canvasWidth = cw;
		GameShell.canvasHeight = ch;
		GameShell.canvasScale = cs;
		client.gameState = state;
		SoftwareRaster.pixels = null;
	}

	private static void stretch(int w, int h, int percent, boolean integer, boolean fast, boolean sharp3d) {
		GameShell.canvasScale = 1.0;
		GameShell.frameWidth = GameShell.canvasWidth = w;
		GameShell.frameHeight = GameShell.canvasHeight = h;
		RooscapeStretch.set(true, percent, integer, fast, sharp3d);
		GameShell.frameWidth = w;
		RooscapeStretch.apply();
	}

	private static String src(String f) throws Exception {
		return new String(Files.readAllBytes(Paths.get("src/main/java/rt4/" + f)), StandardCharsets.UTF_8);
	}

	private static int count(String s, String what) {
		return s.split(java.util.regex.Pattern.quote(what), -1).length - 1;
	}

	@Test
	public void onOnlyWhenStretchedWithTheOptionAndNotTheFastOne() {
		stretch(2560, 1400, 50, false, false, true);
		assertTrue(RooscapeStretch.hiRes());
		assertTrue(RooscapeStretch.sharp());
		stretch(2560, 1400, 100, true, false, true);
		assertTrue("whole number scales too", RooscapeStretch.hiRes());
		assertTrue("drawn by RooscapeSharpStretch, which lays the world over", RooscapeStretch.sharp());
		stretch(2560, 1400, 50, false, true, true);
		assertFalse("Increased performance mode", RooscapeStretch.hiRes());
		stretch(2560, 1400, 50, false, false, false);
		assertFalse("the option off", RooscapeStretch.hiRes());
		RooscapeStretch.set(false, 50, false, false, true);
		GameShell.frameWidth = GameShell.canvasWidth = 2560;
		GameShell.canvasHeight = 1400;
		RooscapeStretch.apply();
		assertFalse("Stretched Mode off", RooscapeStretch.hiRes());
	}

	@Test
	public void theWidenedProjectionIsTheGamesAtItsSize() {
		assertEquals(512, RooscapeHiRes.focal);
		for (int x = -5000; x <= 5000; x += 37) {
			for (int z = 50; z < 9000; z += 211) {
				assertEquals((x << 9) / z, x * RooscapeHiRes.focal / z);
			}
		}
		assertEquals(77, RooscapeHiRes.down(77));
		RooscapeHiRes.focal = 768; // one and a half times
		assertEquals(100, RooscapeHiRes.down(150));
		assertEquals(-100, RooscapeHiRes.down(-150));
		assertEquals("behind the camera stays so", -5000, RooscapeHiRes.down(-5000));
		assertEquals("texture steps follow the pixels", 2000, RooscapeHiRes.step(3000));
	}

	@Test
	public void theSceneIsDrawnIntoTheBigPictureAndReducedBack() {
		stretch(1920, 1050, 50, false, false, true); // game 1280 x 700, screen 1920 x 1050
		int gw = GameShell.canvasWidth, gh = GameShell.canvasHeight;
		int[] frame = new int[gw * gh + 1];
		SoftwareRaster.setSize(frame, gw, gh);
		SoftwareRaster.setClip(100, 50, 100 + 600, 50 + 400);
		Rasteriser.prepare();
		RooscapeHiRes.begin(100, 50, 600, 400);
		assertEquals(768, RooscapeHiRes.focal);
		assertEquals(1920, SoftwareRaster.width);
		assertEquals("the viewport at its place in the big picture", 150, SoftwareRaster.clipLeft);
		assertEquals(75, SoftwareRaster.clipTop);
		assertEquals(1050, SoftwareRaster.clipRight);
		assertEquals(675, SoftwareRaster.clipBottom);
		assertEquals(450, Rasteriser.centerX);
		SoftwareRaster.fillRect(150, 75, 900, 600, 0x336699); // "the world"
		RooscapeHiRes.end();
		assertEquals(512, RooscapeHiRes.focal);
		assertTrue(SoftwareRaster.pixels == frame);
		assertEquals(100, SoftwareRaster.clipLeft);
		assertEquals(300, Rasteriser.centerX);
		assertEquals("reduced into the game's viewport", 0x336699, frame[60 * gw + 120]);
		assertEquals("nothing outside it", 0, frame[10 * gw + 10]);
		assertEquals(0x336699, RooscapeHiRes.down[60 * gw + 120]);
		assertEquals(-1, RooscapeHiRes.down[10 * gw + 10]);
	}

	@Test
	public void untouchedWorldPixelsShowTheBigPictureAndDrawnOverOnesTheFrame() {
		stretch(1920, 1050, 50, false, false, true);
		client.gameState = 30;
		int gw = GameShell.canvasWidth, gh = GameShell.canvasHeight;
		int[] frame = new int[gw * gh + 1];
		SoftwareRaster.setSize(frame, gw, gh);
		SoftwareRaster.setClip(0, 0, gw, gh);
		Rasteriser.prepare();
		RooscapeHiRes.begin(0, 0, gw, gh);
		// the world at the screen's size: one-pixel stripes the game's size could never hold
		for (int y = 0; y < 1050; y++) {
			for (int x = 0; x < 1920; x++) {
				RooscapeHiRes.hi[y * 1920 + x] = (x & 1) == 0 ? 0xffffff : 0x000080;
			}
		}
		RooscapeHiRes.end();
		SoftwareRaster.fillRect(400, 300, 100, 50, 0xff0000); // something drawn over the world (an interface)
		BufferedImage canvas = new BufferedImage(1920, 1050, BufferedImage.TYPE_INT_RGB);
		Graphics g = RooscapeStretch.graphics(canvas.createGraphics());
		assertTrue(RooscapeSharpStretch.draw(g, frame, gw, gh, 0, 0, gw, gh));
		g.dispose();
		assertEquals("the world's own pixel", 0xffffff, canvas.getRGB(100, 100) & 0xffffff);
		assertEquals(0x000080, canvas.getRGB(101, 100) & 0xffffff);
		assertEquals(0xffffff, canvas.getRGB(1000, 900) & 0xffffff);
		assertEquals("the interface over it, enlarged", 0xff0000, canvas.getRGB(675, 487) & 0xffffff);
		client.gameState = 10; // the title screen: never the world
		canvas = new BufferedImage(1920, 1050, BufferedImage.TYPE_INT_RGB);
		g = RooscapeStretch.graphics(canvas.createGraphics());
		RooscapeSharpStretch.draw(g, frame, gw, gh, 0, 0, gw, gh);
		g.dispose();
		assertEquals((canvas.getRGB(100, 100) & 0xffffff), (canvas.getRGB(101, 100) & 0xffffff));
	}

	@Test
	public void offItLeavesTheSceneAlone() {
		stretch(1920, 1050, 50, false, false, false);
		int gw = GameShell.canvasWidth, gh = GameShell.canvasHeight;
		int[] frame = new int[gw * gh + 1];
		SoftwareRaster.setSize(frame, gw, gh);
		RooscapeHiRes.begin(0, 0, gw, gh);
		assertEquals(512, RooscapeHiRes.focal);
		assertTrue(SoftwareRaster.pixels == frame);
		RooscapeHiRes.end();
		assertTrue(SoftwareRaster.pixels == frame);
	}

	@Test
	public void theWalkAndHoverPointsAreMovedForTheSceneAndBack() {
		stretch(1920, 1050, 50, false, false, true);
		int gw = GameShell.canvasWidth, gh = GameShell.canvasHeight;
		SoftwareRaster.setSize(new int[gw * gh + 1], gw, gh);
		MiniMenu.walkPending = true;
		MiniMenu.walkDestTileX = -40;
		MiniMenu.walkDestTileY = 20;
		RooscapeHiRes.begin(0, 0, gw, gh);
		assertEquals(-60, MiniMenu.walkDestTileX);
		assertEquals(30, MiniMenu.walkDestTileY);
		RooscapeHiRes.end();
		assertEquals(-40, MiniMenu.walkDestTileX);
		assertEquals(20, MiniMenu.walkDestTileY);
		MiniMenu.walkPending = false;
	}

	@Test
	public void aFrameTheWindowsSizeIsDrawnSharpToo() {
		// DisplayMode makes the software frame the window's size; the stretched game draws in its top left corner
		stretch(1920, 1050, 50, false, false, true);
		client.gameState = 30;
		int gw = GameShell.canvasWidth, gh = GameShell.canvasHeight, bw = 1920, bh = 1050;
		int[] frame = new int[bw * bh + 1];
		SoftwareRaster.setSize(frame, bw, bh);
		SoftwareRaster.setClip(0, 0, gw, gh);
		Rasteriser.prepare();
		RooscapeHiRes.begin(0, 0, gw, gh);
		assertEquals("the world is drawn big", 768, RooscapeHiRes.focal);
		java.util.Arrays.fill(RooscapeHiRes.hi, 0x00ff00);
		RooscapeHiRes.end();
		assertTrue(SoftwareRaster.pixels == frame);
		assertEquals(bw, SoftwareRaster.width);
		assertEquals(0x00ff00, frame[699 * bw + 1279]);
		SoftwareRaster.fillRect(400, 300, 100, 50, 0xff0000);
		BufferedImage canvas = new BufferedImage(1920, 1050, BufferedImage.TYPE_INT_RGB);
		Graphics g = RooscapeStretch.graphics(canvas.createGraphics());
		assertTrue(RooscapeSharpStretch.draw(g, frame, bw, bh, 0, 0, bw, bh));
		g.dispose();
		assertEquals(0xff0000, canvas.getRGB(675, 487) & 0xffffff);
		assertEquals(0x00ff00, canvas.getRGB(1900, 1000) & 0xffffff);
		assertEquals(0x00ff00, canvas.getRGB(100, 100) & 0xffffff);
	}

	/** The lines in upstream's files the sharp 3D world hangs on: an update that drops one fails here. */
	@Test
	public void upstreamsFilesStillCallIt() throws Exception {
		String model = src("SoftwareModel.java"), scene = src("SceneGraph.java");
		assertEquals("SoftwareModel's projection (render's cull, pick and vertices; the near-plane clip)", 20, count(model, "RooscapeHiRes.focal"));
		assertEquals("SceneGraph's tiles and visibility", 14, count(scene, "RooscapeHiRes.focal"));
		assertEquals("no tile is projected at the old fixed distance", 0, count(scene, "<< 9) /"));
		assertEquals("only setCamera's and renderOnInterface's (interfaces, never in the scene) keep it", 4, count(model, "<< 9) /"));
		assertEquals("both textured triangles", 2, count(src("Rasteriser.java"), "texScanStepC = RooscapeHiRes.step(texScanStepC)"));
		String sr = src("ScriptRunner.java");
		assertEquals(1, count(sr, "RooscapeHiRes.begin(left, top, width, height);"));
		assertEquals(1, count(sr, "RooscapeHiRes.end();"));
		assertEquals("hulls", 2, count(src("AcademyRuneLite.java"), "RooscapeHiRes.down(screen"));
		assertEquals("outlines", 6, count(src("AcademyOutline.java"), "RooscapeHiRes.down(screen"));
	}
}
