package rt4;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.nio.file.Files;
import java.nio.file.Paths;

import org.junit.Test;

/** Rooscape: a wide animated loc at the scene's edge no longer stops the game. */
public class RooscapeSceneEdgeTest {
	@Test
	public void aLocInsideTheSceneKeepsItsMiddle() {
		assertEquals(52, RooscapeSceneEdge.near(50, 5, 52));
		assertEquals(53, RooscapeSceneEdge.far(50, 5, 53));
		// the last place a loc five wide still fits: tiles 99 to 103, corners up to 104
		assertEquals(101, RooscapeSceneEdge.near(99, 5, 101));
		assertEquals(102, RooscapeSceneEdge.far(99, 5, 102));
	}

	@Test
	public void aLocPastTheSceneKeepsToItsFirstTile() {
		// the login that failed: 102 + (5 + 1 >> 1) = 105, one past the height map's 105 corners
		assertEquals(102, RooscapeSceneEdge.near(102, 5, 104));
		assertEquals(103, RooscapeSceneEdge.far(102, 5, 105));
	}

	@Test
	public void noLocTheMapReaderLetsInReadsPastTheHeightMap() {
		// SceneGraph.readLocs lets in tiles 1 to 102; no loc is wider than 255
		for (int tile = 1; tile <= 102; tile++) {
			for (int size = 1; size <= 255; size++) {
				int near = RooscapeSceneEdge.near(tile, size, tile + (size >> 1));
				int far = RooscapeSceneEdge.far(tile, size, tile + (size + 1 >> 1));
				assertTrue(tile + " " + size, near >= 0 && near <= RooscapeSceneEdge.SIZE && far >= 0 && far <= RooscapeSceneEdge.SIZE);
			}
		}
	}

	@Test
	public void theHookIsInPlace() throws Exception {
		String loc = new String(Files.readAllBytes(Paths.get("src/main/java/rt4/Loc.java")), "UTF-8");
		assertTrue("Loc.getOrBuildEntity must keep its corners inside the scene",
			loc.contains("sampleX2 = RooscapeSceneEdge.far(this.tileX, effectiveWidth, sampleX2); sampleX1 = RooscapeSceneEdge.near(this.tileX, effectiveWidth, sampleX1);")
				&& loc.contains("sampleY2 = RooscapeSceneEdge.far(this.tileY, effectiveLength, sampleY2); sampleY1 = RooscapeSceneEdge.near(this.tileY, effectiveLength, sampleY1);"));
		String scene = new String(Files.readAllBytes(Paths.get("src/main/java/rt4/SceneGraph.java")), "UTF-8");
		assertTrue("the map reader's bounds changed: check RooscapeSceneEdge against them", scene.contains("if (tileX > 0 && tileY > 0 && tileX < 103 && tileY < 103) {"));
	}

	@Test
	public void theLastRowOfCornersHasNoTile() {
		int[][] heights = new int[105][105];
		assertFalse(RooscapeSceneEdge.outside(heights, 0, 0));
		assertFalse(RooscapeSceneEdge.outside(heights, 103, 103));
		assertTrue(RooscapeSceneEdge.outside(heights, 104, 50));
		assertTrue(RooscapeSceneEdge.outside(heights, 50, 104));
		assertTrue(RooscapeSceneEdge.outside(heights, -1, 50));
		// the read that went one too far: fine x 104 tiles and a bit
		assertEquals(0, Model.interpolateHeight(heights, 104 * 128 + 5, 50 * 128));
		assertEquals(0, RawModel.interpolateHeight(heights, 50 * 128, 104 * 128 + 5));
		heights[103][103] = heights[104][103] = heights[103][104] = heights[104][104] = -240;
		assertEquals(-240, Model.interpolateHeight(heights, 103 * 128 + 64, 103 * 128 + 64));
	}

	@Test
	public void aLocThatFailsIsLeftOutAndTheLoadGoesOn() {
		// no scene is set up here, so the loader fails on its first read: it must not reach the caller
		int before = RooscapeSceneEdge.skipped;
		RooscapeSceneEdge.addLoc(0, true, 0, false, null, 1, 10, 500, 500, 0);
		assertEquals(before + 1, RooscapeSceneEdge.skipped);
	}

	@Test
	public void everyMapLoaderGoesThroughTheNet() throws Exception {
		String scene = new String(Files.readAllBytes(Paths.get("src/main/java/rt4/SceneGraph.java")), "UTF-8");
		String login = new String(Files.readAllBytes(Paths.get("src/main/java/rt4/LoginManager.java")), "UTF-8");
		assertTrue(scene.contains("RooscapeSceneEdge.addLoc(plane, !highmem, plane, highmem, map, locIndex, type, tileX, tileY, orientation);"));
		assertTrue(scene.contains("RooscapeSceneEdge.addLoc(transformedPlane, false, plane, false, PathFinder.collisionMaps[plane], locIndex, locType, x, y, orientation);"));
		assertTrue(login.contains("RooscapeSceneEdge.addLoc(destLevel, !underwater, destLevel, underwater, collisionMap, locId, locShape, destX, destY, locRotation + chunkRotation & 0x3);"));
		// no loader calls the ten-argument addLoc directly any more (a new one upstream must be routed here too)
		java.util.regex.Matcher m = java.util.regex.Pattern.compile("(?<!RooscapeSceneEdge\\.)(?<!static void )\\baddLoc\\(([^;{]*);").matcher(scene + login);
		while (m.find()) {
			assertTrue("an addLoc call outside the net: " + m.group(), m.group(1).split(",").length != 10);
		}
		String model = new String(Files.readAllBytes(Paths.get("src/main/java/rt4/Model.java")), "UTF-8");
		String raw = new String(Files.readAllBytes(Paths.get("src/main/java/rt4/RawModel.java")), "UTF-8");
		assertTrue(model.contains("if (RooscapeSceneEdge.outside(heightMap, tileX, tileY)) {"));
		assertTrue(raw.contains("if (RooscapeSceneEdge.outside(heightmap, tileX, tileZ)) {"));
	}
}
