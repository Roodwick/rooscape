package rt4;

/**
 * Rooscape: no AI plays on this server (the world refuses it: server RooscapeNoAi), so the client shows none of it: no
 * co-pilot tab (its stone is left blank, last on the bottom row: AcademySidePanel), no co-pilot commands or settings, no
 * AI Spectator plugin, and the Group Finder offers no co-pilot fill. The server's own bots stay, called bots.
 */
public final class RooscapeClient {
	/** Whether this client shows AI play: never, for Rooscape. */
	public static final boolean AI = false;

	private RooscapeClient() {
	}

	/** [commands] (AcademyChat.COMMANDS' rows: name, args, description, runner, group) without the co-pilot's. */
	static String[][] withoutAi(String[][] commands) {
		if (AI) {
			return commands;
		}
		return java.util.Arrays.stream(commands).filter(c -> !"Co-pilot".equals(c[4])).toArray(String[][]::new);
	}

	/** Whether the Group Finder lists fill kind [k] (GroupFinder.Kind: 1 is co-pilots, players' AI; the world's bots stay). */
	static boolean kind(int k) {
		return AI || k != 1;
	}
}
