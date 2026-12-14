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
}
