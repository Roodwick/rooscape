package rt4;

/**
 * Rooscape: no AI plays on this server (the world refuses it: server RooscapeNoAi), so the client shows none of it: no
 * co-pilot tab (its stone, last on the bottom row, shows the Ignore list: AcademySidePanel) and its tab key is the Ignore
 * list's, no co-pilot commands or settings, no AI Spectator plugin, no co-pilot fill in the Group Finder, and no AI or RL
 * on the bots' name chips or the leaderboards. The server's own bots stay, called bots.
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

	/** The Ignore list's tab, which shows on the co-pilot's freed stone (AcademySidePanel): its button's first op. */
	static final String IGNORE_TAB = "Ignore List";

	/** The tab key row of the co-pilot's tab [copilot] (AcademyHotkeys.TABS): the Ignore list's, the tab on its stone. */
	static String tabKey(String copilot) {
		return AI ? copilot : IGNORE_TAB;
	}

	/** A leaderboard's kind label as the world sends it ("RL" is upstream's for the trained bots). */
	static String kindLabel(String kind) {
		return !AI && "RL".equals(kind) ? "trained bot" : kind;
	}

	/** Whether the Group Finder lists fill kind [k] (GroupFinder.Kind: 1 is co-pilots, players' AI; the world's bots stay). */
	static boolean kind(int k) {
		return AI || k != 1;
	}
}
