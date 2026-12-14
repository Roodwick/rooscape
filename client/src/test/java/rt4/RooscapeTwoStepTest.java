package rt4;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.Map;

import org.junit.After;
import org.junit.Test;

/**
 * Rooscape: the login form asks a login with two-factor on for its code (rt4.RooscapeTwoStep), sends it with the
 * password it kept, and upstream's form still calls it.
 */
public class RooscapeTwoStepTest {
	private static final Map<String, String> ASK = AcademyCharacters.map("error", "Enter the code from your\nauthenticator app.", "kind", "code");

	@After
	public void clean() {
		RooscapeTwoStep.reset();
	}

	private static Map<String, String> signIn(String name, String typed) {
		return RooscapeTwoStep.body(AcademyCharacters.map("player", AcademyAccounts.key(name), "password", typed, "device", "test"), name, typed);
	}

	@Test
	public void aLoginWithoutTwoFactorSignsInAsBefore() {
		assertEquals(AcademyCharacters.map("player", "zander", "password", "hunter22", "device", "test"), signIn("Zander", "hunter22"));
		assertEquals("hunter22", RooscapeTwoStep.password("Zander", "hunter22"));
		assertEquals("Password: ********", RooscapeTwoStep.field("Password: ********", "Zander", "hunter22"));
		RooscapeTwoStep.answered("Zander", "hunter22", AcademyCharacters.map("token", "A", "account", "zander"));
		assertFalse(RooscapeTwoStep.asking("Zander"));
	}

	@Test
	public void theWorldsAskKeepsThePasswordAndTheNextLoginSendsTheCode() {
		RooscapeTwoStep.answered("Zander", "hunter22", ASK);
		assertTrue(RooscapeTwoStep.asking("zander"));
		assertTrue("however the name is typed", RooscapeTwoStep.asking("ZANDER"));
		assertEquals("the code is read as it is typed, not as stars", "Code: 1234", RooscapeTwoStep.field("Password: ****", "Zander", "1234"));
		Map<String, String> sent = signIn("Zander", " 123456 ");
		assertEquals("hunter22", sent.get("password"));
		assertEquals("123456", sent.get("code"));
		assertEquals("the game login a silent world falls back to gets the password, never the code", "hunter22", RooscapeTwoStep.password("Zander", "123456"));
	}

	@Test
	public void aWrongCodeAsksAgainAndAnyOtherAnswerLetsGo() {
		RooscapeTwoStep.answered("Zander", "hunter22", ASK);
		RooscapeTwoStep.answered("Zander", RooscapeTwoStep.password("Zander", "000000"), AcademyCharacters.map("error", "That code is not right.", "kind", "code"));
		assertEquals("hunter22", signIn("Zander", "654321").get("password"));
		RooscapeTwoStep.answered("Zander", "hunter22", AcademyCharacters.map("error", "Too many wrong codes.", "kind", "wait"));
		assertFalse(RooscapeTwoStep.asking("Zander"));
		assertEquals("typed", signIn("Zander", "typed").get("password"));
		RooscapeTwoStep.answered("Zander", "hunter22", ASK);
		RooscapeTwoStep.answered("Zander", "hunter22", AcademyCharacters.map("token", "A"));
		assertFalse("signed in: the password is held no longer", RooscapeTwoStep.asking("Zander"));
		RooscapeTwoStep.answered("Zander", "hunter22", ASK);
		RooscapeTwoStep.answered("Zander", "hunter22", null);
		assertFalse(RooscapeTwoStep.asking("Zander"));
	}

	@Test
	public void anotherNameInTheFormIsNotAsked() {
		RooscapeTwoStep.answered("Zander", "hunter22", ASK);
		assertFalse(RooscapeTwoStep.asking("Bramble"));
		assertEquals("Password: ***", RooscapeTwoStep.field("Password: ***", "Bramble", "abc"));
		Map<String, String> sent = signIn("Bramble", "its own");
		assertEquals("its own", sent.get("password"));
		assertFalse(sent.containsKey("code"));
		assertEquals("its own", RooscapeTwoStep.password("Bramble", "its own"));
	}

	@Test
	public void upstreamsLoginFormStillCallsIt() throws Exception {
		String s = new String(Files.readAllBytes(Paths.get("src/main/java/rt4/AcademyLogin.java")), "UTF-8");
		assertTrue("the form's second line", s.contains("p = RooscapeTwoStep.field(p, user.toString(), pass);"));
		assertTrue("the sign-in's body", s.contains("RooscapeTwoStep.body(AcademyCharacters.map(\"player\", AcademyAccounts.key(name), \"password\", password, \"device\""));
		assertTrue("the password kept for the answer", s.contains("signedIn = new Object[]{name, RooscapeTwoStep.password(name, password), remember, m};"));
		int answered = s.indexOf("RooscapeTwoStep.answered(typed, (String) r[1], m);");
		assertTrue("the answer is read before the form acts on it", answered > 0 && answered < s.indexOf("gameLogin(typed, (String) r[1]);"));
		// the world's ask is shown by the form's own refusal path: its error as the status, the field emptied and focused
		assertTrue(s.contains("status = String.valueOf(m.get(\"error\"));"));
		assertTrue("a password field takes a recovery code's eleven characters", AcademyLogin.typeable('-', 10, false));
	}
}
