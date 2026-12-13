package rt4;

import org.junit.After;
import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.Random;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/**
 * Rooscape: the standard renderer's two per-frame shortcuts (RooscapeFrame) leave what the game's own code leaves.
 * The scene's clear writes the very pixels SoftwareRaster.fillRect writes; the interfaces' redraw marks are every
 * mark InterfaceList.fullRedrawAllInterfaces sets, and never fewer. The last test holds the two hook lines and the
 * forms of the game's code the shortcuts stand on: an upstream update that changes one fails here.
 */
public class RooscapeFrameTest {
	private final int[] pixels = SoftwareRaster.pixels;
	private final int width = SoftwareRaster.width, height = SoftwareRaster.height;
	private final int cl = SoftwareRaster.clipLeft, ct = SoftwareRaster.clipTop, cr = SoftwareRaster.clipRight, cb = SoftwareRaster.clipBottom;
	private final Component[][] components = InterfaceList.components;
	private final boolean[] loaded = InterfaceList.interfaceLoaded;
	private final boolean[] dirty = InterfaceList.rectangleDirty.clone();
	private final int renderLoop = InterfaceList.currentRenderLoop, rectangles = InterfaceList.rectangles;

	@After
	public void back() {
		if (pixels != null) {
			SoftwareRaster.setSize(pixels, width, height);
		} else {
			SoftwareRaster.pixels = null;
			SoftwareRaster.width = width;
			SoftwareRaster.height = height;
		}
		SoftwareRaster.clipLeft = cl;
		SoftwareRaster.clipTop = ct;
		SoftwareRaster.clipRight = cr;
		SoftwareRaster.clipBottom = cb;
		InterfaceList.components = components;
		InterfaceList.interfaceLoaded = loaded;
		System.arraycopy(dirty, 0, InterfaceList.rectangleDirty, 0, dirty.length);
		InterfaceList.currentRenderLoop = renderLoop;
		InterfaceList.rectangles = rectangles;
	}

	private static int[] noise(int n, Random r) {
		int[] p = new int[n];
		for (int i = 0; i < n; i++) {
			p[i] = r.nextInt() | 1; // never the clear's black
		}
		return p;
	}

	/** One clear, the game's way and Rooscape's, on the same picture, clip and box. */
	private static void same(int w, int h, int[] clip, int[] box, Random r) {
		int[] before = noise(w * h + 1, r); // the frame's one pixel past its end, as BufferedImageFrameBuffer makes it
		int[] game = before.clone(), ours = before.clone();
		SoftwareRaster.setSize(game, w, h);
		SoftwareRaster.setClip(clip[0], clip[1], clip[2], clip[3]);
		SoftwareRaster.fillRect(box[0], box[1], box[2], box[3], 0);
		SoftwareRaster.setSize(ours, w, h);
		SoftwareRaster.setClip(clip[0], clip[1], clip[2], clip[3]);
		assertTrue("cleared " + Arrays.toString(box) + " in " + Arrays.toString(clip) + " of " + w + "x" + h,
			RooscapeFrame.clear(box[0], box[1], box[2], box[3]));
		assertArrayEquals("the same pixels for " + Arrays.toString(box) + " in " + Arrays.toString(clip) + " of " + w + "x" + h, game, ours);
	}

	@Test
	public void theClearWritesWhatTheGamesWrites() {
		Random r = new Random(61);
		// whole viewports at players' window sizes: the large ones are cleared in bands on all cores
		for (int[] s : new int[][] {{765, 503}, {1024, 768}, {1889, 1080}, {2560, 1400}, {3840, 2100}}) {
			same(s[0], s[1], new int[] {0, 0, s[0], s[1]}, new int[] {0, 0, s[0], s[1]}, r);
			same(s[0], s[1], new int[] {4, 4, s[0] - 253, s[1] - 169}, new int[] {4, 4, s[0] - 257, s[1] - 173}, r); // a fixed layout's viewport
		}
		// any box against any clip: partly or wholly outside it, empty, one pixel
		for (int k = 0; k < 400; k++) {
			int w = 1 + r.nextInt(700), h = 1 + r.nextInt(500);
			int l = r.nextInt(w), t = r.nextInt(h);
			int[] clip = {l, t, l + r.nextInt(w - l + 1), t + r.nextInt(h - t + 1)};
			int[] box = {r.nextInt(w + 40) - 20, r.nextInt(h + 40) - 20, r.nextInt(w + 40) - 10, r.nextInt(h + 40) - 10};
			same(w, h, clip, box, r);
		}
	}

	@Test
	public void theClearLeavesTheRestAlone() {
		Random r = new Random(62);
		int w = 2560, h = 1400;
		int[] before = noise(w * h + 1, r), ours = before.clone();
		SoftwareRaster.setSize(ours, w, h);
		SoftwareRaster.setClip(0, 0, w, h);
		assertTrue(RooscapeFrame.clear(300, 200, 1800, 1000));
		for (int y = 0; y < h; y++) {
			for (int x = 0; x < w; x++) {
				boolean in = x >= 300 && x < 2100 && y >= 200 && y < 1200;
				if (ours[y * w + x] != (in ? 0 : before[y * w + x])) {
					throw new AssertionError("pixel " + x + "," + y);
				}
			}
		}
		assertEquals(before[w * h], ours[w * h]);
	}

	/** Interfaces as a frame leaves them: components drawn this frame (each on a rectangle) among ones that were not. */
	private static void interfaces(Random r, int loop) {
		Component[][] all = new Component[12][];
		boolean[] loaded = new boolean[all.length];
		Arrays.fill(loaded, true); // nothing is asked of the cache: load() answers at once for a group left out
		InterfaceList.rectangles = 1 + r.nextInt(40);
		for (int i = 0; i < all.length; i++) {
			if (r.nextInt(4) == 0) {
				continue; // an interface with no components
			}
			all[i] = new Component[1 + r.nextInt(30)];
			for (int j = 0; j < all[i].length; j++) {
				if (r.nextInt(6) == 0) {
					continue;
				}
				Component c = all[i][j] = new Component();
				c.id = i << 16 | j;
				c.rectangleLoop = r.nextInt(3) == 0 ? loop - 1 - r.nextInt(50) : loop; // drawn an earlier frame, or this one
				c.rectangle = c.rectangleLoop == loop ? r.nextInt(InterfaceList.rectangles) : r.nextInt(100);
			}
		}
		InterfaceList.components = all;
		InterfaceList.interfaceLoaded = loaded;
		InterfaceList.currentRenderLoop = loop;
	}

	@Test
	public void theMarksAreAllTheGamesAndNeverFewer() {
		Random r = new Random(63);
		for (int k = 0; k < 300; k++) {
			interfaces(r, 1000 + k);
			boolean[] start = new boolean[100];
			for (int i = 0; i < 100; i++) {
				start[i] = r.nextInt(5) == 0;
			}
			System.arraycopy(start, 0, InterfaceList.rectangleDirty, 0, 100);
			InterfaceList.fullRedrawAllInterfaces();
			boolean[] game = InterfaceList.rectangleDirty.clone();
			System.arraycopy(start, 0, InterfaceList.rectangleDirty, 0, 100);
			RooscapeFrame.redrawAll();
			for (int i = 0; i < 100; i++) {
				assertTrue("rectangle " + i + " the game marks is marked", !game[i] || InterfaceList.rectangleDirty[i]);
				assertTrue("every rectangle is drawn again", InterfaceList.rectangleDirty[i]);
			}
		}
	}

	private static String src(String f) throws Exception {
		return new String(Files.readAllBytes(Paths.get("src/main/java/rt4/" + f)), StandardCharsets.UTF_8);
	}

	private static int count(String s, String what) {
		return s.split(java.util.regex.Pattern.quote(what), -1).length - 1;
	}

	/** The two lines in the game's own files, and the game's code as the shortcuts read it: a rebase that loses or changes one fails here. */
	@Test
	public void everyHookIsInPlace() throws Exception {
		String sr = src("ScriptRunner.java"), cl = src("client.java"), il = src("InterfaceList.java"), raster = src("SoftwareRaster.java"), own = src("RooscapeFrame.java");
		assertEquals("the scene's clear goes through RooscapeFrame, the game's own behind it", 1,
			count(sr, "if (!RooscapeFrame.clear(left, top, width, height)) /* Rooscape: efficiency */ if (!AcademyHiRes.cleared()) SoftwareRaster.fillRect(left, top, width, height, 0); // academy: AcademyHiRes.begin cleared the big picture the scene goes into\n"));
		assertEquals("the frame's redraw marks come from RooscapeFrame", 1,
			count(cl, "\t\t\tGameShell.fullRedraw = true;\n\t\t\tRooscapeFrame.redrawAll(); // Rooscape: efficiency"));
		assertEquals("and the walk is no longer run each frame", 0, count(cl, "InterfaceList.fullRedrawAllInterfaces();"));
		// what redrawAll stands on: the walk loads what is missing and marks only rectangles of components drawn this frame
		assertEquals("the walk as it was read", 1, count(il,
			"\t\tfor (int i = 0; i < components.length; i++) {\n\t\t\tif (components[i] == null) {\n\t\t\t\tload(i);\n\t\t\t}\n\t\t\tif (components[i] == null) {\n\t\t\t\tcontinue;\n\t\t\t}\n"
				+ "\t\t\tfor (int j = 0; j < components[i].length; j++) {\n\t\t\t\tif (components[i][j] != null) {\n\t\t\t\t\tredraw(components[i][j]);\n"));
		assertEquals("a redraw is a mark on the component's rectangle", 1, count(il,
			"\t\tif (currentRenderLoop == component.rectangleLoop) {\n\t\t\trectangleDirty[component.rectangle] = true;\n\t\t}"));
		assertEquals("a hundred rectangles", 1, count(il, "rectangleDirty = new boolean[100];"));
		assertEquals("the game marks them all each frame in HD", 1, count(cl,
			"\t\tif (GlRenderer.enabled) {\n\t\t\tfor (w = 0; w < 100; w++) {\n\t\t\t\tInterfaceList.rectangleDirty[w] = true;"));
		// what clear stands on: fillRect clips the box, then writes the colour to every pixel of it
		assertEquals("the game's clear as it was read", 1, count(raster,
			"\t\tfor (@Pc(52) int row = -h; row < 0; row++) {\n\t\t\tfor (@Pc(57) int col = -w; col < 0; col++) {\n\t\t\t\tpixels[offset++] = color;\n\t\t\t}\n\t\t\toffset += stride;\n\t\t}"));
		assertEquals("the sharp 3D world's own clear comes first", 1, count(own, "\t\tif (AcademyHiRes.cleared()) {\n\t\t\treturn true;\n\t\t}"));
		assertEquals("rows on all cores", 1, count(own, "AcademyHiRes.rows(y, y + h, (y0, y1) -> {"));
		assertEquals("what is not loaded is asked for, as the walk did", 1, count(own, "InterfaceList.load(i);"));
	}
}
