package rt4;

/**
 * Rooscape: upstream hid any component with a quick chat option at the first hover. A friend's row (interface 550,
 * options Message, Quick Message, Delete) is such a component, so the friend's name vanished until the list was
 * rebuilt. Now only a component whose every option is quick chat is hidden; any other loses just its quick chat
 * options and stays.
 */
final class RooscapeQuickChat {
	private RooscapeQuickChat() {
	}

	/** True (and hidden) if every option of the component is quick chat; otherwise its quick chat options are removed. */
	static boolean onlyQuickChat(Component component) {
		boolean quick = false, other = false;
		for (JagString op : component.ops) {
			if (AcademyChat.quickChat(op)) {
				quick = true;
			} else if (op != null && op.trim().length() > 0) {
				other = true;
			}
		}
		if (!quick) {
			return false;
		}
		if (!other) {
			component.hidden = true;
			return true;
		}
		for (int i = 0; i < component.ops.length; i++) {
			if (AcademyChat.quickChat(component.ops[i])) {
				component.ops[i] = null; // keeps the other options at their own numbers
			}
		}
		return false;
	}
}
