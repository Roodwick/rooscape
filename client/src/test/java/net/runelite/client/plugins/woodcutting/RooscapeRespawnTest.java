package net.runelite.client.plugins.woodcutting;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** Rooscape: the Woodcutting and Mining timers run the world's respawn for the number it counts online. */
public class RooscapeRespawnTest {
	@Test
	public void aTreeTakesLongerTheMoreTheWorldCounts() {
		// a normal tree, 50 to 100 ticks: the video's world of some 730 bots brought it back after 68
		assertEquals(50, RooscapeRespawn.ticks(50, 100, 1));
		assertEquals(68, RooscapeRespawn.ticks(50, 100, 730));
		assertEquals(75, RooscapeRespawn.ticks(50, 100, 1000));
		assertEquals(100, RooscapeRespawn.ticks(50, 100, 2000));
		assertEquals(100, RooscapeRespawn.ticks(50, 100, 5000)); // never past the longest
	}

	@Test
	public void theSumIsCutToAWholeTickAsTheWorldCutsIt() {
		assertEquals(17, RooscapeRespawn.ticks(14, 22, 765)); // an oak: 14 + 8 * 765 / 2000 = 17.06
		assertEquals(16, RooscapeRespawn.ticks(14, 22, 740)); // 16.96
		assertEquals(169, RooscapeRespawn.ticks(166, 175, 730)); // a gem rock
	}

	@Test
	public void theShortestStandsWhereNothingIsKnown() {
		assertEquals(50, RooscapeRespawn.ticks(50, 100, 0)); // a world that sends no count
		assertEquals(77, RooscapeRespawn.ticks(77, null, 730)); // a respawn with no longest listed
		assertEquals(-1, RooscapeRespawn.ticks(-1, 100, 730)); // not a felling
		assertEquals(50, RooscapeRespawn.tree(50, null));
		assertEquals(1250, RooscapeRespawn.rock(1250, null));
	}

	@Test
	public void everyKindHasItsLongest() {
		assertEquals(Integer.valueOf(317), RooscapeRespawn.TREES.get(200)); // magic
		assertEquals(Integer.valueOf(2500), RooscapeRespawn.ROCKS.get(1250)); // runite
		assertEquals(Integer.valueOf(1), RooscapeRespawn.ROCKS.get(1)); // clay: the next tick, whoever is on
	}
}
