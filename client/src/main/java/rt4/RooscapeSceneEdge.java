package rt4;

/**
 * Rooscape: a wide animated loc at the scene's edge no longer stops the game.
 *
 * <p>A loc's model takes its height from the four height-map corners round its middle. For scenery that stands still the
 * client keeps to the loc's first tile when the loc reaches past the scene (Loc.buildStaticShadow); for animated scenery
 * (Loc.getOrBuildEntity) it did not, and for a loc five or more tiles wide on the scene's last tiles the middle lies past
 * the height map: ArrayIndexOutOfBoundsException 105 while the map loads (SceneGraph.addEntity asks every wide loc for
 * its model), so a player standing where such a loc falls on the edge could not log in. Animated scenery now follows
 * the same rule as still scenery.
 *
 * <p>Two more of the kind: the height between four corners (Model/RawModel.interpolateHeight) checked its tile against
 * the height map's length but read the corner after it, one too far on the last row ([outside]); and so that no fault
 * of this kind in one piece of scenery can keep a player out again, a loc that fails while the map is built is left
 * out and the map loads without it ([addLoc]).
 */
final class RooscapeSceneEdge {
	/** The scene's tiles a side; its height maps have one corner more. */
	static final int SIZE = 104;

	private RooscapeSceneEdge() {
	}

	/** The nearer of a loc's two middle corners on one axis: [middle], or the loc's first tile when the loc reaches past the scene. */
	static int near(int tile, int size, int middle) {
		return tile + size > SIZE ? tile : middle;
	}

	/** The farther of a loc's two middle corners on one axis: [middle], or the corner after the loc's first tile when the loc reaches past the scene. */
	static int far(int tile, int size, int middle) {
		return tile + size > SIZE ? tile + 1 : middle;
	}

	/** Whether the tile ([x], [y]) has no four corners in [heights]: the tile's own and the next on each axis. */
	static boolean outside(int[][] heights, int x, int y) {
		return x < 0 || y < 0 || x + 1 >= heights.length || y + 1 >= heights[0].length;
	}

	/** The locs left out since the client started. */
	static int skipped;

	/** SceneGraph.addLoc, but a loc that fails is left out and told on the console; the rest of the map loads. */
	static void addLoc(int currentPlane, boolean lowmem, int plane, boolean highmem, CollisionMap map, int locIndex, int locType, int x, int y, int orientation) {
		try {
			SceneGraph.addLoc(currentPlane, lowmem, plane, highmem, map, locIndex, locType, x, y, orientation);
		} catch (RuntimeException e) {
			if (skipped++ < 20) {
				StackTraceElement[] at = e.getStackTrace();
				System.err.println("Rooscape: scenery " + locIndex + " (shape " + locType + ") at scene tile " + x + "," + y + " level " + plane + " left out: " + e + (at.length > 0 ? " at " + at[0] : ""));
			}
		}
	}
}
