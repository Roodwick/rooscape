package net.runelite.client.plugins.woodcutting;

import java.util.HashMap;
import java.util.Map;
import net.runelite.api.Client;

/**
 * Rooscape (local change, not upstream): a felled tree's or mined rock's respawn as the world works it out, for the
 * Woodcutting and Mining timers.
 *
 * The world brings a tree or rock back after min + (max - min) * online / 2000 ticks, cut to a whole tick
 * (the server's WoodcuttingNode, MiningNode and SkillingResource), and its bots count as online. Upstream's tables
 * (Tree, Rock) hold only the minimum, which is the respawn on an empty world alone. The world sends the number it
 * counts as online (the server's RooscapeRespawnCount, varp {@link #COUNT_VARP}); the longest respawn of each kind is
 * here, by its shortest, since every tree or rock with the same shortest has the same longest
 * (deploy/test_rooscape_respawn.py holds both tables to the server's numbers).
 */
public final class RooscapeRespawn
{
	/** The server's RooscapeRespawnCount.VARP: how many the world counts as online, 0 from a world that doesn't send it. */
	public static final int COUNT_VARP = 3459;

	/** The server's ServerConstants.RESPAWN_FULL_WORLD. */
	static final int FULL_WORLD = 2000;

	/** A tree's shortest respawn in ticks: its longest. */
	static final Map<Integer, Integer> TREES = new HashMap<>();
	/** A rock's shortest respawn in ticks: its longest. */
	static final Map<Integer, Integer> ROCKS = new HashMap<>();

	static
	{
		TREES.put(50, 100);
		TREES.put(14, 22);
		TREES.put(35, 60);
		TREES.put(58, 100);
		TREES.put(62, 115);
		TREES.put(75, 130);
		TREES.put(80, 140);
		TREES.put(100, 162);
		TREES.put(200, 317);

		ROCKS.put(1, 1);
		ROCKS.put(4, 8);
		ROCKS.put(10, 20);
		ROCKS.put(15, 25);
		ROCKS.put(30, 60);
		ROCKS.put(50, 100);
		ROCKS.put(100, 200);
		ROCKS.put(166, 175);
		ROCKS.put(200, 400);
		ROCKS.put(400, 800);
		ROCKS.put(1250, 2500);
	}

	private RooscapeRespawn()
	{
	}

	/** A tree's respawn in ticks from its shortest, with the count this client was last sent. */
	public static int tree(int least, Client client)
	{
		return ticks(least, TREES.get(least), online(client));
	}

	/** A rock's respawn in ticks from its shortest, with the count this client was last sent. */
	public static int rock(int least, Client client)
	{
		return ticks(least, ROCKS.get(least), online(client));
	}

	private static int online(Client client)
	{
		return client == null ? 0 : client.getVarpValue(COUNT_VARP);
	}

	/**
	 * The world's own sum, step for step: (int) (min + (max - min) / max(1.0, 2000.0 / online)). The shortest stands
	 * where nothing is known: no respawn, no longest for it, or no count sent.
	 */
	static int ticks(int least, Integer most, int online)
	{
		if (least <= 0 || most == null || online <= 0)
		{
			return least;
		}
		double playerRatio = Math.max(1.0, (double) FULL_WORLD / online);
		return (int) (least + ((most - least) / playerRatio));
	}
}
