package rt4;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.awt.Frame;
import java.awt.Rectangle;
import java.io.File;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

/** Rooscape: the game window opens where and as large as it was last closed (RooscapeWindow). */
public class RooscapeWindowTest {
	private static final List<Rectangle> ONE = Arrays.asList(new Rectangle(0, 0, 1920, 1080));
	private static final List<Rectangle> TWO = Arrays.asList(new Rectangle(0, 0, 1920, 1080), new Rectangle(1920, 0, 2560, 1440));

	private static RooscapeWindow.Saved saved(int x, int y, int w, int h, boolean max) {
		RooscapeWindow.Saved s = new RooscapeWindow.Saved();
		s.x = x;
		s.y = y;
		s.w = w;
		s.h = h;
		s.max = max;
		return s;
	}

	@Test
	public void theSavedPlaceAndSizeComeBack() {
		assertEquals(new Rectangle(100, 80, 1400, 900), RooscapeWindow.fit(saved(100, 80, 1400, 900, false), ONE, 765, 534));
		assertEquals("on the second screen too", new Rectangle(2000, 50, 2000, 1200), RooscapeWindow.fit(saved(2000, 50, 2000, 1200, false), TWO, 765, 534));
	}

	@Test
	public void aFirstStartOrABrokenFileGivesNothing() {
		assertNull(RooscapeWindow.fit(null, ONE, 765, 534));
		assertNull(RooscapeWindow.fit(saved(0, 0, 0, 0, false), ONE, 765, 534));
		assertNull(RooscapeWindow.fit(saved(10, 10, -5, 600, false), ONE, 765, 534));
	}

	@Test
	public void aWindowLeftOnAScreenThatIsGoneIsCentredAndFitsTheScreen() {
		Rectangle r = RooscapeWindow.fit(saved(2000, 50, 2000, 1200, false), ONE, 765, 534); // the second monitor was unplugged
		assertEquals(new Rectangle(0, 0, 1920, 1080), r);
		r = RooscapeWindow.fit(saved(5000, 5000, 1000, 700, false), ONE, 765, 534);
		assertEquals(new Rectangle(460, 190, 1000, 700), r);
		r = RooscapeWindow.fit(saved(-900, 100, 1000, 700, false), ONE, 765, 534); // only 100 px of it left on the screen
		assertEquals(new Rectangle(460, 190, 1000, 700), r);
	}

	@Test
	public void neverSmallerThanTheGameNorLargerThanItsScreen() {
		assertEquals(new Rectangle(10, 10, 765, 534), RooscapeWindow.fit(saved(10, 10, 300, 200, false), ONE, 765, 534));
		assertEquals(new Rectangle(10, 10, 1920, 1080), RooscapeWindow.fit(saved(10, 10, 4000, 3000, false), ONE, 765, 534));
	}

	@Test
	public void aMaximisedWindowKeepsTheSizeItHadBeforeAndTheSidePanelIsLeftOut() {
		RooscapeWindow.Saved last = new RooscapeWindow.Saved();
		RooscapeWindow.note(last, new Rectangle(50, 60, 1300, 800), 36, Frame.NORMAL);
		assertEquals(1264, last.w);
		assertEquals(800, last.h);
		assertFalse(last.max);
		RooscapeWindow.note(last, new Rectangle(0, 0, 1920, 1050), 36, Frame.MAXIMIZED_BOTH);
		assertTrue(last.max);
		assertEquals("the size before it was maximised", 1264, last.w);
		assertEquals(50, last.x);
		RooscapeWindow.note(last, new Rectangle(-32000, -32000, 160, 28), 36, Frame.ICONIFIED); // Windows' minimised window
		assertEquals(50, last.x);
		assertEquals(1264, last.w);
	}

	@Test
	public void theFileIsWrittenAndReadBack() throws Exception {
		File dir = Files.createTempDirectory("rooscape-window").toFile();
		File f = new File(dir, RooscapeWindow.FILE);
		assertNull(RooscapeWindow.load(f));
		RooscapeWindow.save(f, saved(12, 34, 1500, 950, true));
		RooscapeWindow.Saved s = RooscapeWindow.load(f);
		assertEquals(12, s.x);
		assertEquals(34, s.y);
		assertEquals(1500, s.w);
		assertEquals(950, s.h);
		assertTrue(s.max);
		Files.write(f.toPath(), "not json {".getBytes());
		assertNull(RooscapeWindow.load(f));
		f.delete();
		dir.delete();
	}
}
