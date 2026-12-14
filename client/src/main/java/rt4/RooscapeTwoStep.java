package rt4;

import java.util.Map;

/**
 * Rooscape (local change, not upstream): the login form's second step for a login with two-factor on (the server's
 * platform.accounts.RooscapeTwoStep). The world answers such a login's right password with the kind "code": the form
 * then keeps the password in memory, shows "Code:" where the password was, and the next Login sends the sign-in again
 * with what was typed there as its code (an authenticator app's six digits, or a recovery code). A right code brings
 * the device's token as any sign-in does, so with Remember me this computer is not asked again. The held password is
 * dropped by any other answer, and is never written anywhere.
 */
public final class RooscapeTwoStep {
	static final String KIND = "code", LABEL = "Code: ";
	private static volatile String heldName, heldPassword;

	private RooscapeTwoStep() {
	}

	/** The world answered [typed]'s sign-in, made with [password], with [m] (null: no answer): a code is wanted, or not. */
	static void answered(String typed, String password, Map<?, ?> m) {
		if (m != null && m.get("token") == null && KIND.equals(m.get("kind")) && typed != null && password != null) {
			heldName = AcademyAccounts.key(typed);
			heldPassword = password;
		} else {
			heldName = null;
			heldPassword = null;
		}
	}

	/** Whether the form, with [user] in its name field, is waiting for that login's code. */
	static boolean asking(String user) {
		String held = heldName;
		return held != null && user != null && held.equals(AcademyAccounts.key(user));
	}

	/** The sign-in's [body] for [user]: while its code is asked, the held password and what was typed as the code. */
	static Map<String, String> body(Map<String, String> body, String user, String typed) {
		String password = heldPassword;
		if (asking(user) && password != null) {
			body.put("password", password);
			body.put("code", typed.trim());
		}
		return body;
	}

	/** The password of [user]'s sign-in: the held one while its code is asked, else what was [typed]. */
	static String password(String user, String typed) {
		String password = heldPassword;
		return asking(user) && password != null ? password : typed;
	}

	/** The form's second line: [own] (the password as stars), or the code as typed while [user]'s is asked. */
	static String field(String own, String user, CharSequence typed) {
		return asking(user) ? LABEL + typed : own;
	}

	/** For tests: as a client just started. */
	static void reset() {
		heldName = null;
		heldPassword = null;
	}
}
