package rt4;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.nio.file.Files;
import java.nio.file.Paths;

import org.junit.Test;

/** Rooscape: hovering a friend's name no longer hides it, and the friend's row still offers no quick chat. */
public class RooscapeQuickChatTest {
	private static Component row(String... ops) {
		Component c = new Component();
		c.ops = new JagString[ops.length];
		for (int i = 0; i < ops.length; i++) {
			c.ops[i] = ops[i] == null ? null : JagString.of(ops[i]);
		}
		return c;
	}

	@Test
	public void aFriendsRowStaysAndLosesOnlyQuickMessage() {
		Component friend = row("Message", "Quick Message", "Delete");
		assertFalse(AcademyChat.isQuickChatButton(friend));
		assertFalse(friend.hidden);
		assertEquals("Message", friend.ops[0].toString());
		assertNull(friend.ops[1]);
		assertEquals("Delete", friend.ops[2].toString());
		// a second hover changes nothing more
		assertFalse(AcademyChat.isQuickChatButton(friend));
		assertFalse(friend.hidden);
	}

	@Test
	public void aButtonThatIsOnlyQuickChatStillGoes() {
		Component button = row("Public Quick Chat", null, "Clan Quick Chat");
		assertTrue(AcademyChat.isQuickChatButton(button));
		assertTrue(button.hidden);
	}

	@Test
	public void theHookIsInPlace() throws Exception {
		String chat = new String(Files.readAllBytes(Paths.get("src/main/java/rt4/AcademyChat.java")), "UTF-8");
		assertTrue("AcademyChat.isQuickChatButton must hand ops to RooscapeQuickChat", chat.contains("return RooscapeQuickChat.onlyQuickChat(component);"));
		String menu = new String(Files.readAllBytes(Paths.get("src/main/java/rt4/MiniMenu.java")), "UTF-8");
		assertTrue("MiniMenu must still skip quick chat buttons", menu.contains("AcademyChat.isQuickChatButton(component)"));
	}
}
