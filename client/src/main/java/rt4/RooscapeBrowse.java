package rt4;

/**
 * Rooscape: java.awt.Desktop's browse needs GNOME's libraries on Linux, so on KDE and the like it throws and the
 * login screen's Discord button (and the wiki's links) did nothing. Then the desktop's own opener is asked instead:
 * xdg-open on Linux, open on a Mac, the URL handler on Windows.
 */
final class RooscapeBrowse {
	/** Opens [url] with the system's opener: true if one started. */
	static boolean open(String url) {
		if (!url.startsWith("https://") && !url.startsWith("http://")) return false;
		String os = System.getProperty("os.name", "").toLowerCase();
		String[] cmd = os.contains("win") ? new String[] {"rundll32", "url.dll,FileProtocolHandler", url}
			: os.contains("mac") ? new String[] {"open", url} : new String[] {"xdg-open", url};
		try {
			new ProcessBuilder(cmd).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
			return true;
		} catch (Exception e) {
			return false;
		}
	}

	private RooscapeBrowse() {
	}
}
