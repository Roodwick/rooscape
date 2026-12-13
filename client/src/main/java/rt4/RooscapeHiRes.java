package rt4;

/**
 * Rooscape: Stretched Mode's sharp 3D world. Stretched, the game is laid out for a smaller size than the window and
 * every frame is enlarged to fill it, so the 3D world is drawn at the small size and enlarged with the interface: soft
 * on a large screen. With this on, the standard (software) renderer draws the 3D world straight at the screen's own
 * resolution, into a picture the window's size, while the interface is still laid out and drawn at the game's size
 * and enlarged sharp (RooscapeSharpStretch).
 *
 * How: in the scene's draw (ScriptRunner.renderGameScene, software) [begin] points the rasteriser at the big picture,
 * at the viewport's place there, and widens the projection by the same factor ([focal], the distance from the eye to
 * the screen in pixels: 512 in the game's own size; SoftwareModel, SceneGraph and Rasteriser's textures read it where
 * they had 512). [end] points it back at the game's frame and puts a reduced copy of the big picture into the
 * viewport, so whatever the game draws over the world afterwards (names, hitsplats, the see-through chat box, the
 * interface) blends with it as before; the copy is remembered. When the frame is shown, a screen pixel whose game
 * pixels are still that copy (nothing drawn over them) is the big picture's own pixel; any other is the enlarged game
 * frame. Mouse picking works in the big picture's pixels; the walk point, RuneLite's hover tile, hulls and outlines
 * are moved between the two sizes here.
 *
 * Only while stretched in a window, in software, with the option on and Increased performance mode off; otherwise
 * nothing here does anything and [focal] stays 512.
 */
public final class RooscapeHiRes {
	/** The projection's distance from the eye to the screen, in pixels: 512 at the game's size, larger in the big picture. */
	public static int focal = 512;

	/** The big picture (the window's size) and its size. */
	static int[] hi;
	static int hiW, hiH;
	/** The viewport in the big picture's pixels: [hl, hr) x [ht, hb). */
	static int hl, ht, hr, hb;
	/** The reduced copy put into the game's frame, laid out as the frame (rows [downW] long); -1 outside the viewport. */
	static int[] down;
	static int downW, downH;
	/** When the last big picture was finished (System.nanoTime), 0 for never. */
	static long drawnAt;

	private static boolean drawing;
	private static double scale;
	private static int[] gamePixels;
	private static int gameW, gameH;
	private static int left, top, width, height;
	private static int walkX, walkY, hoverX, hoverY;
	private static boolean walkMoved, hoverMoved;
	/** Per game column and row of the viewport: the big picture's column and row it takes its colour from. */
	private static int[] sampleX = new int[0], sampleY = new int[0];

	private RooscapeHiRes() {
	}

	/** Whether the 3D world is drawn at the screen's resolution now. */
	static boolean on() {
		return RooscapeStretch.hiRes() && !GlRenderer.enabled;
	}

	/** Whether the big picture can stand in for the viewport's untouched pixels when the frame is shown. */
	static boolean live() {
		return on() && hi != null && down != null && drawnAt != 0 && System.nanoTime() - drawnAt < 250_000_000L && client.gameState == 30;
	}

	/** A coordinate in the big picture's pixels (relative to its viewport) back in the game's, while it is drawn; else as it is. */
	public static int down(int v) {
		return focal == 512 || v == -5000 ? v : Math.floorDiv(v * 512, focal);
	}

	/** A per-pixel texture step for the widened projection (Rasteriser's textured triangles). */
	public static int step(int v) {
		return (int) ((long) v * 512 / focal);
	}

	/**
	 * The scene's draw is about to start, the rasteriser on the game's viewport [left, top, width, height]
	 * (ScriptRunner.renderGameScene, software, after Rasteriser.prepare): from here it draws into the big picture.
	 */
	public static void begin(int left, int top, int width, int height) {
		if (drawing || !on() || SoftwareRaster.pixels == null || SoftwareRaster.width < GameShell.canvasWidth || SoftwareRaster.height < GameShell.canvasHeight || width <= 0 || height <= 0) {
			return;
		}
		double s = RooscapeStretch.scale;
		int sw = RooscapeStretch.shownW(GameShell.canvasWidth), sh = RooscapeStretch.shownH(GameShell.canvasHeight);
		if (sw <= GameShell.canvasWidth || sh <= GameShell.canvasHeight) {
			return;
		}
		if (hi == null || hiW != sw || hiH != sh) {
			hi = new int[sw * sh];
			hiW = sw;
			hiH = sh;
		}
		RooscapeHiRes.scale = s;
		RooscapeHiRes.left = left;
		RooscapeHiRes.top = top;
		RooscapeHiRes.width = width;
		RooscapeHiRes.height = height;
		gamePixels = SoftwareRaster.pixels;
		gameW = SoftwareRaster.width;
		gameH = SoftwareRaster.height;
		hl = Math.max(0, (int) Math.round(left * s));
		ht = Math.max(0, (int) Math.round(top * s));
		hr = Math.min(sw, (int) Math.round((left + width) * s));
		hb = Math.min(sh, (int) Math.round((top + height) * s));
		SoftwareRaster.setSize(hi, sw, sh);
		SoftwareRaster.setClip(hl, ht, hr, hb);
		SoftwareRaster.fillRect(hl, ht, hr - hl, hb - ht, 0);
		focal = (int) Math.round(512 * s);
		Rasteriser.prepare();
		// the walk click's and RuneLite's hover points are offsets from the viewport's middle, in the game's pixels
		walkMoved = MiniMenu.walkPending;
		if (walkMoved) {
			walkX = MiniMenu.walkDestTileX;
			walkY = MiniMenu.walkDestTileY;
			MiniMenu.walkDestTileX = up(walkX);
			MiniMenu.walkDestTileY = up(walkY);
		}
		hoverMoved = AcademyRuneLite.hoverPending;
		if (hoverMoved) {
			hoverX = AcademyRuneLite.hoverX;
			hoverY = AcademyRuneLite.hoverY;
			AcademyRuneLite.hoverX = up(hoverX);
			AcademyRuneLite.hoverY = up(hoverY);
		}
		drawing = true;
	}

	private static int up(int v) {
		return (int) Math.round(v * scale);
	}

	/**
	 * The scene's 3D world is drawn (after SceneGraph.setPlainTile): the rasteriser goes back to the game's frame and
	 * viewport, which gets the big picture reduced.
	 */
	public static void end() {
		if (!drawing) {
			return;
		}
		drawing = false;
		focal = 512;
		if (walkMoved) {
			MiniMenu.walkDestTileX = walkX;
			MiniMenu.walkDestTileY = walkY;
		}
		if (hoverMoved) {
			AcademyRuneLite.hoverX = hoverX;
			AcademyRuneLite.hoverY = hoverY;
		}
		SoftwareRaster.setSize(gamePixels, gameW, gameH);
		SoftwareRaster.setClip(left, top, left + width, top + height);
		Rasteriser.prepare();
		reduce();
		drawnAt = System.nanoTime();
	}

	/** The big picture's viewport, reduced into the game's viewport (one sample per game pixel), and remembered. */
	static void reduce() {
		int x0 = Math.max(0, left), y0 = Math.max(0, top);
		int x1 = Math.min(gameW, left + width), y1 = Math.min(gameH, top + height);
		if (down == null || downW != gameW || downH != gameH || down.length < gameW * gameH) {
			down = new int[gameW * gameH];
			downW = gameW;
			downH = gameH;
		}
		if (sampleX.length < gameW) {
			sampleX = new int[gameW];
		}
		if (sampleY.length < gameH) {
			sampleY = new int[gameH];
		}
		for (int x = x0; x < x1; x++) {
			sampleX[x] = Math.max(hl, Math.min(hr - 1, (int) ((x + 0.5) * scale)));
		}
		for (int y = y0; y < y1; y++) {
			sampleY[y] = Math.max(ht, Math.min(hb - 1, (int) ((y + 0.5) * scale)));
		}
		java.util.Arrays.fill(down, -1); // only the viewport is the world's
		if (hr <= hl || hb <= ht) {
			return;
		}
		for (int y = y0; y < y1; y++) {
			int o = y * gameW, h = sampleY[y] * hiW;
			for (int x = x0; x < x1; x++) {
				int c = hi[h + sampleX[x]] & 0xFFFFFF;
				gamePixels[o + x] = c;
				down[o + x] = c;
			}
		}
	}
}
