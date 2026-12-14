package rt4;

import static org.junit.Assert.assertEquals;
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
}
