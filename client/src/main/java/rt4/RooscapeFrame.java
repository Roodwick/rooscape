package rt4;

/**
 * Rooscape: efficiency. Two things the standard renderer does every frame, done with less work and to the same end
 * (RooscapeFrameTest compares each with the game's own way).
 *
 * The scene's clear: ScriptRunner.renderGameScene blacks out the whole viewport before the world is drawn, one pixel
 * at a time (SoftwareRaster.fillRect). [clear] writes the same black to the same pixels a row at a time, many rows on
 * all cores (RooscapeHiRes.rows).
 *
 * The interfaces' redraw marks: in the resizable layout, the only one here, client.mainRedraw marks every interface
 * rectangle to be drawn again each frame, since the world is drawn under all of them. It did so by walking every
 * component of every loaded interface (InterfaceList.fullRedrawAllInterfaces: over 800 interfaces, each frame) to
 * mark the rectangle of each one drawn last frame. [redrawAll] loads what is not loaded, as that walk did, and marks
 * every rectangle, as the game itself does each frame in HD (client.mainRedraw, GlRenderer.enabled).
 */
public final class RooscapeFrame {
	private RooscapeFrame() {
	}

	/**
	 * The viewport [x, y, w, h] of the frame being drawn, black, within the raster's clip: what
	 * SoftwareRaster.fillRect(x, y, w, h, 0) writes. True when it is done (also when RooscapeHiRes.begin has cleared
	 * the sharp 3D world's own picture, which is drawn in the viewport's place); false: the caller clears it itself.
	 */
	public static boolean clear(int x, int y, int w, int h) {
		if (RooscapeHiRes.cleared()) {
			return true;
		}
		final int[] pixels = SoftwareRaster.pixels;
		final int width = SoftwareRaster.width;
		if (pixels == null || width <= 0) {
			return false;
		}
		if (x < SoftwareRaster.clipLeft) {
			w -= SoftwareRaster.clipLeft - x;
			x = SoftwareRaster.clipLeft;
		}
		if (y < SoftwareRaster.clipTop) {
			h -= SoftwareRaster.clipTop - y;
			y = SoftwareRaster.clipTop;
		}
		if (x + w > SoftwareRaster.clipRight) {
			w = SoftwareRaster.clipRight - x;
		}
		if (y + h > SoftwareRaster.clipBottom) {
			h = SoftwareRaster.clipBottom - y;
		}
		if (w <= 0 || h <= 0) {
			return true; // nothing inside the clip: fillRect writes nothing either
		}
		if (x < 0 || y < 0 || x + w > width || (long) (y + h - 1) * width + x + w > pixels.length) {
			return false; // a clip past the picture: left to the game's own loop
		}
		final int left = x, right = x + w;
		RooscapeHiRes.rows(y, y + h, (y0, y1) -> {
			for (int row = y0; row < y1; row++) {
				java.util.Arrays.fill(pixels, row * width + left, row * width + right, 0);
			}
		});
		return true;
	}

	/**
	 * Every interface is loaded and every interface rectangle is marked to be drawn again this frame (client.mainRedraw,
	 * resizable layout): the marks InterfaceList.fullRedrawAllInterfaces leaves, and never fewer.
	 */
	public static void redrawAll() {
		Component[][] all = InterfaceList.components;
		for (int i = 0; i < all.length; i++) {
			if (all[i] == null) {
				InterfaceList.load(i); // as the walk did: an interface not loaded yet is asked for
			}
		}
		java.util.Arrays.fill(InterfaceList.rectangleDirty, true);
	}
}
