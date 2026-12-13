package rt4;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import java.awt.Canvas;
import java.awt.event.InputEvent;
import java.awt.event.MouseEvent;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import org.junit.After;
import org.junit.Test;

/** Rooscape: the Camera plugin (RooscapeCamera), and the places in upstream's files that call it. */
public class RooscapeCameraTest {
	private final int zoom = Camera.ZOOM, pitch = Camera.cameraPitch;
	private final double pitchTarget = Camera.pitchTarget, yawTarget = Camera.yawTarget;
	private final int menuSize = MiniMenu.size;

	@After
	public void off() {
		RooscapeCamera.setControls(false, true, false, true, false, false, false, 100, false, RooscapeCamera.CTRL_NONE, 600, false);
		RooscapeCamera.set(false, true, 1200, 50, false, true);
		RooscapeCamera.loop(); // nothing left over
		Keyboard.pressedKeys[Keyboard.KEY_CTRL] = false;
		RooscapeCamera.loop();
		MiniMenu.size = menuSize;
		Camera.yawTarget = yawTarget;
		Camera.ZOOM = zoom;
		Camera.cameraPitch = pitch;
		Camera.pitchTarget = pitchTarget;
	}

	private static void on() {
		RooscapeCamera.set(true, true, 1200, 50, true, true);
	}

	@Test
	public void offEverythingIsUpstreams() {
		RooscapeCamera.set(false, true, 2400, 200, true, true);
		assertEquals(250, RooscapeCamera.minZoom());
		assertEquals(1200, RooscapeCamera.maxZoom());
		assertEquals("the wheel's step stays 50", 650, RooscapeCamera.wheel(600, 1));
		assertEquals(250, RooscapeCamera.wheel(260, -1));
		assertEquals(1200, RooscapeCamera.wheel(1190, 1));
		assertEquals(128, RooscapeCamera.minPitch());
		assertEquals(383, RooscapeCamera.maxPitch());
		assertEquals(250, RooscapeCamera.clampZoom(-100));
		assertEquals(40, RooscapeCamera.tiles(40));
		Camera.ZOOM = 1200;
		Camera.cameraPitch = 383;
		assertEquals(5600, RooscapeCamera.depth(5600));
		assertEquals(3500, RooscapeCamera.modelFar);
	}

	@Test
	public void onTheZoomGoesCloserAndFurther() {
		on();
		assertEquals(RooscapeCamera.INNER_MIN, RooscapeCamera.minZoom());
		assertEquals(2400, RooscapeCamera.maxZoom());
		assertEquals(2400, RooscapeCamera.wheel(2390, 1));
		assertEquals(-150, RooscapeCamera.wheel(-100, -3));
		RooscapeCamera.set(true, false, 0, 25, false, false); // RuneLite's own defaults: the game's limits, slower wheel
		assertEquals(250, RooscapeCamera.minZoom());
		assertEquals(1200, RooscapeCamera.maxZoom());
		assertEquals(625, RooscapeCamera.wheel(600, 1));
		RooscapeCamera.set(true, true, 99999, 0, false, false);
		assertEquals("the outer limit is capped", 3600, RooscapeCamera.maxZoom());
		assertEquals("a step is at least 1", 601, RooscapeCamera.wheel(600, 1));
	}

	@Test
	public void switchingOffBringsTheZoomAndPitchBack() {
		on();
		Camera.ZOOM = 2000;
		Camera.pitchTarget = 500;
		RooscapeCamera.set(false, true, 1200, 50, true, true);
		assertEquals(1200, Camera.ZOOM);
		assertEquals(383, Camera.pitchTarget, 0);
		on();
		Camera.ZOOM = -150;
		RooscapeCamera.set(true, false, 1200, 50, true, true); // inner limit off
		assertEquals(250, Camera.ZOOM);
	}

	@Test
	public void aSavedZoomIsKeptForThePluginThatStartsLater() {
		assertEquals(3000, RooscapeCamera.clampSaved(3000));
		assertEquals(-150, RooscapeCamera.clampSaved(-999));
		assertEquals(3600, RooscapeCamera.clampSaved(99999));
	}

	@Test
	public void theSliderSpansTheLimitsOfTheMoment() {
		assertEquals(0, RooscapeCamera.toSlider(250));
		assertEquals(1000, RooscapeCamera.toSlider(1200));
		assertEquals(250, RooscapeCamera.fromSlider(0));
		assertEquals(1200, RooscapeCamera.fromSlider(1000));
		assertEquals("upstream's start, 600, comes back where it was", 600, RooscapeCamera.fromSlider(RooscapeCamera.toSlider(600)));
		on();
		assertEquals(-150, RooscapeCamera.fromSlider(0));
		assertEquals(2400, RooscapeCamera.fromSlider(1000));
		assertEquals(2400, RooscapeCamera.fromSlider(5000));
		for (int z = -150; z <= 2400; z += 7) {
			assertTrue("within a step of the slider: " + z, Math.abs(RooscapeCamera.fromSlider(RooscapeCamera.toSlider(z)) - z) <= 3);
		}
	}

	@Test
	public void thePitchCanGoLowAndStraightDown() {
		on();
		assertEquals(64, RooscapeCamera.minPitch());
		assertEquals(512, RooscapeCamera.maxPitch());
		Camera.pitchTarget = 600;
		Camera.cameraX = Camera.cameraY = 0; // clampCameraAngle also looks at the ground under the camera
		Camera.clampCameraAngle();
		assertEquals(512, Camera.pitchTarget, 0);
		Camera.pitchTarget = 10;
		Camera.clampCameraAngle();
		assertEquals(64, Camera.pitchTarget, 0);
	}

	@Test
	public void farZoomDrawsTheCamerasOwnDistanceFurther() {
		on();
		assertEquals(72, RooscapeCamera.tiles(40));
		Camera.ZOOM = 2400;
		Camera.cameraPitch = 300;
		assertEquals(5600 + 3300, RooscapeCamera.depth(5600));
		assertEquals("models as deep as the ground", 8900, RooscapeCamera.modelFar);
		Camera.ZOOM = -150;
		Camera.cameraPitch = 128;
		assertEquals(3500 + 234, RooscapeCamera.depth(3500));
		assertEquals(3734, RooscapeCamera.modelFar);
		Camera.ZOOM = 3600;
		Camera.cameraPitch = 512;
		assertTrue("fits the scene's short", RooscapeCamera.depth(30000) <= Short.MAX_VALUE);
		RooscapeCamera.set(true, true, 1200, 50, true, false); // far drawing off
		assertEquals(40, RooscapeCamera.tiles(40));
		assertEquals(5600, RooscapeCamera.depth(5600));
		assertEquals(3500, RooscapeCamera.modelFar);
	}

	private static MouseEvent press(int button, int x, int y) {
		int mask = button == MouseEvent.BUTTON2 ? InputEvent.BUTTON2_DOWN_MASK : button == MouseEvent.BUTTON3 ? InputEvent.BUTTON3_DOWN_MASK : InputEvent.BUTTON1_DOWN_MASK;
		return new MouseEvent(new Canvas(), MouseEvent.MOUSE_PRESSED, 0, mask, x, y, 1, false, button);
	}

	private static MouseEvent drag(int button, int x, int y) {
		int mask = button == MouseEvent.BUTTON2 ? InputEvent.BUTTON2_DOWN_MASK : InputEvent.BUTTON3_DOWN_MASK;
		return new MouseEvent(new Canvas(), MouseEvent.MOUSE_DRAGGED, 0, mask, x, y, 1, false, 0);
	}

	private static MouseEvent release(int button) {
		return new MouseEvent(new Canvas(), MouseEvent.MOUSE_RELEASED, 0, 0, 0, 0, 1, false, button);
	}

	private static void menu(int... actions) {
		MiniMenu.size = actions.length;
		System.arraycopy(shorts(actions), 0, MiniMenu.actions, 0, actions.length);
	}

	private static short[] shorts(int... v) {
		short[] s = new short[v.length];
		for (int i = 0; i < v.length; i++) {
			s[i] = (short) v[i];
		}
		return s;
	}

	@Test
	public void offTheMouseIsTheGamesOwn() {
		RooscapeCamera.setControls(true, true, false, true, false, false, false, 300, true, RooscapeCamera.CTRL_RESET, 600, true);
		MouseEvent e = press(MouseEvent.BUTTON2, 10, 10);
		assertSame(e, RooscapeCamera.pressed(e));
		menu(MiniMenu.WALK_HERE, 1005);
		e = press(MouseEvent.BUTTON3, 10, 10);
		assertSame(e, RooscapeCamera.pressed(e));
		assertFalse(RooscapeCamera.dragged(drag(MouseEvent.BUTTON3, 50, 10)));
		assertEquals(1.0, RooscapeCamera.speed(), 0);
		assertTrue(RooscapeCamera.shake());
		assertEquals(300, RooscapeCamera.pushUp(300));
	}

	@Test
	public void theMiddleButtonTurnsTheCamera() {
		on();
		Camera.cameraX = Camera.cameraY = 0;
		Camera.yawTarget = 100;
		Camera.pitchTarget = 200;
		assertNull("the camera takes the press", RooscapeCamera.pressed(press(MouseEvent.BUTTON2, 100, 100)));
		assertTrue(RooscapeCamera.dragged(drag(MouseEvent.BUTTON2, 140, 80))); // right 40, up 20
		assertEquals("applied on the game's thread, not before", 100, Camera.yawTarget, 0);
		RooscapeCamera.loop();
		assertEquals(100 + 40 * RooscapeCamera.YAW_PER_PIXEL, Camera.yawTarget, 0.001);
		assertEquals("up raises the camera", 200 + 20 * RooscapeCamera.PITCH_PER_PIXEL, Camera.pitchTarget, 0.001);
		RooscapeCamera.released(release(MouseEvent.BUTTON2));
		assertFalse(RooscapeCamera.dragged(drag(MouseEvent.BUTTON2, 200, 80)));
		// inverted and twice as fast
		RooscapeCamera.setControls(false, true, false, true, false, true, true, 200, false, RooscapeCamera.CTRL_NONE, 600, false);
		Camera.yawTarget = 500;
		Camera.pitchTarget = 200;
		RooscapeCamera.pressed(press(MouseEvent.BUTTON2, 0, 0));
		RooscapeCamera.dragged(drag(MouseEvent.BUTTON2, 10, 10));
		RooscapeCamera.loop();
		assertEquals(500 - 10 * RooscapeCamera.YAW_PER_PIXEL * 2, Camera.yawTarget, 0.001);
		assertEquals(200 + 10 * RooscapeCamera.PITCH_PER_PIXEL * 2, Camera.pitchTarget, 0.001);
		assertEquals("the arrow keys too", 2.0, RooscapeCamera.speed(), 0);
	}

	@Test
	public void middleButtonOpensMenuIsARightPress() {
		on();
		RooscapeCamera.setControls(false, true, false, true, true, false, false, 100, false, RooscapeCamera.CTRL_NONE, 600, false);
		MouseEvent e = RooscapeCamera.pressed(press(MouseEvent.BUTTON2, 30, 40));
		assertEquals(MouseEvent.BUTTON3, e.getButton());
		assertTrue("Mouse.mousePressed reads the right button from the modifiers", (e.getModifiersEx() & InputEvent.BUTTON3_DOWN_MASK) != 0);
		assertEquals(0, e.getModifiersEx() & InputEvent.BUTTON2_DOWN_MASK);
		assertEquals(30, e.getX());
		assertEquals(40, e.getY());
	}

	@Test
	public void rightClickMovesCameraOverTheGameUnlessThereIsAMenuWorthOpening() {
		on();
		RooscapeCamera.setControls(true, true, false, true, false, false, false, 100, false, RooscapeCamera.CTRL_NONE, 600, false);
		menu(1005, MiniMenu.WALK_HERE); // bare ground
		assertNull(RooscapeCamera.pressed(press(MouseEvent.BUTTON3, 5, 5)));
		RooscapeCamera.released(release(MouseEvent.BUTTON3));
		menu(1005, MiniMenu.WALK_HERE, MiniMenu.NPC_EXAMINE, 2000 + MiniMenu.NPC_ACTION_2); // a monster (Attack put below)
		MouseEvent e = press(MouseEvent.BUTTON3, 5, 5);
		assertSame("its menu opens", e, RooscapeCamera.pressed(e));
		assertFalse("and blocks the camera", RooscapeCamera.dragged(drag(MouseEvent.BUTTON3, 50, 5)));
		menu(1005, MiniMenu.WALK_HERE, MiniMenu.LOC_ACTION_EXAMINE); // scenery with Examine only
		assertNull(RooscapeCamera.pressed(press(MouseEvent.BUTTON3, 5, 5)));
		RooscapeCamera.released(release(MouseEvent.BUTTON3));
		RooscapeCamera.setControls(true, true, true, false, false, false, false, 100, false, RooscapeCamera.CTRL_NONE, 600, false);
		e = press(MouseEvent.BUTTON3, 5, 5);
		assertSame("Right-click examine", e, RooscapeCamera.pressed(e));
		assertTrue("the menu does not block the camera", RooscapeCamera.dragged(drag(MouseEvent.BUTTON3, 50, 5)));
		RooscapeCamera.released(release(MouseEvent.BUTTON3));
		menu(1005, MiniMenu.COMPONENT_ACTION_CLOSE); // over an interface
		e = press(MouseEvent.BUTTON3, 5, 5);
		assertSame(e, RooscapeCamera.pressed(e));
		e = press(MouseEvent.BUTTON1, 5, 5);
		assertSame("a left click is the game's", e, RooscapeCamera.pressed(e));
	}

	@Test
	public void theMenuIsReadForWhatIsUnderTheCursor() {
		assertEquals(RooscapeCamera.NOT_SCENE, RooscapeCamera.sceneMenu(1, shorts(1005)));
		assertEquals(RooscapeCamera.NOTHING, RooscapeCamera.sceneMenu(2, shorts(1005, MiniMenu.WALK_HERE)));
		assertEquals(RooscapeCamera.NOTHING, RooscapeCamera.sceneMenu(2, shorts(1005, 2000 + MiniMenu.WALK_HERE)));
		assertEquals(RooscapeCamera.EXAMINE, RooscapeCamera.sceneMenu(3, shorts(1005, MiniMenu.WALK_HERE, MiniMenu.OBJ_EXAMINE)));
		assertEquals(RooscapeCamera.ENTITY, RooscapeCamera.sceneMenu(3, shorts(1005, MiniMenu.WALK_HERE, MiniMenu.PLAYER_ACTION_TRADE)));
		assertEquals("only the first size entries", RooscapeCamera.NOTHING, RooscapeCamera.sceneMenu(2, shorts(1005, MiniMenu.WALK_HERE, MiniMenu.LOC_ACTION_1)));
	}

	@Test
	public void ctrlZoomsToTheResetPosition() {
		on();
		RooscapeCamera.setControls(false, true, false, true, false, false, false, 100, false, RooscapeCamera.CTRL_HOLD, 2000, false);
		Camera.ZOOM = 700;
		Keyboard.pressedKeys[Keyboard.KEY_CTRL] = true;
		RooscapeCamera.loop();
		assertEquals("held: the reset zoom", 2000, Camera.ZOOM);
		RooscapeCamera.loop();
		assertEquals(2000, Camera.ZOOM);
		Keyboard.pressedKeys[Keyboard.KEY_CTRL] = false;
		RooscapeCamera.loop();
		assertEquals("let go: back", 700, Camera.ZOOM);
		RooscapeCamera.setControls(false, true, false, true, false, false, false, 100, false, RooscapeCamera.CTRL_RESET, 9999, false);
		Keyboard.pressedKeys[Keyboard.KEY_CTRL] = true;
		RooscapeCamera.loop();
		assertEquals("pressed: reset, inside the limits", 2400, Camera.ZOOM);
		Camera.ZOOM = 800;
		RooscapeCamera.loop();
		assertEquals("only once a press", 800, Camera.ZOOM);
		RooscapeCamera.setControls(false, true, false, true, false, false, false, 100, false, RooscapeCamera.CTRL_NONE, 2000, false);
		Keyboard.pressedKeys[Keyboard.KEY_CTRL] = false;
		RooscapeCamera.loop();
		Keyboard.pressedKeys[Keyboard.KEY_CTRL] = true;
		RooscapeCamera.loop();
		assertEquals("None: Ctrl is the game's", 800, Camera.ZOOM);
	}

	@Test
	public void shakeAndPushUpCanBeSwitchedOff() {
		on();
		assertTrue(RooscapeCamera.shake());
		assertEquals(300, RooscapeCamera.pushUp(300));
		RooscapeCamera.setControls(false, true, false, true, false, false, false, 100, true, RooscapeCamera.CTRL_NONE, 600, true);
		assertFalse(RooscapeCamera.shake());
		assertEquals(0, RooscapeCamera.pushUp(300));
	}

	/**
	 * The lines in upstream's own files the Camera plugin hangs on. An upstream update that rewrites one of these places
	 * drops the line without a conflict anyone would notice until the plugin is switched on: this says which.
	 */
	@Test
	public void upstreamsFilesStillCallIt() throws Exception {
		assertEquals("the plugin is on the list", 1, count(src("net/runelite/client/plugins/PluginManager.java"), "camera.CameraPlugin.class"));
		assertEquals("AcademyZoom.apply: the wheel", 1, count(src("rt4/AcademyZoom.java"), "Camera.ZOOM = RooscapeCamera.wheel(Camera.ZOOM, wheel);"));
		String settings = src("rt4/AcademySettings.java");
		assertEquals("All Settings' Camera zoom slider", 1, count(settings, "() -> RooscapeCamera.toSlider(Camera.ZOOM), v -> Camera.ZOOM = RooscapeCamera.fromSlider(v)"));
		assertEquals("AcademySettings.load", 1, count(settings, "Camera.ZOOM = RooscapeCamera.clampSaved("));
		assertEquals("::zoom", 1, count(src("rt4/AcademyChat.java"), "Camera.ZOOM = RooscapeCamera.clampZoom("));
		String camera = src("rt4/Camera.java");
		assertEquals("Camera.clampCameraAngle", 2, count(camera, "pitchTarget = RooscapeCamera.minPitch();") + count(camera, "pitchTarget = RooscapeCamera.maxPitch();"));
		assertEquals(1, count(camera, "if (pitchTarget < RooscapeCamera.minPitch())"));
		assertEquals(1, count(camera, "if (pitchTarget > RooscapeCamera.maxPitch())"));
		assertEquals("LoginManager: the scene's tiles", 1, count(src("rt4/LoginManager.java"), "RooscapeCamera.tiles(GlobalJsonConfig.drawDistance())"));
		assertEquals("SceneGraph: the ground's depth", 1, count(src("rt4/SceneGraph.java"), "viewDistance = (short) RooscapeCamera.depth(GlobalJsonConfig.drawDistance() * 140);"));
		assertEquals("SoftwareModel.render: the models' far clip", 1, count(src("rt4/SoftwareModel.java"), "d >= RooscapeCamera.modelFar"));
		assertEquals("no 3500 left in SoftwareModel.render's clip", 0, count(src("rt4/SoftwareModel.java"), "d >= 3500"));
		String mouse = src("rt4/Mouse.java");
		assertEquals("Mouse.mousePressed", 1, count(mouse, "if ((event = RooscapeCamera.pressed(event)) == null) return;"));
		assertEquals("Mouse.mouseDragged", 1, count(mouse, "if (RooscapeCamera.dragged(event)) return;"));
		assertEquals("Mouse.mouseReleased", 1, count(mouse, "RooscapeCamera.released(event);"));
		assertEquals("Protocol: each loop", 1, count(src("rt4/Protocol.java"), "RooscapeCamera.loop();"));
		assertEquals("GameShell.mainInputLoop: the arrow keys' speed", 2, count(src("rt4/GameShell.java"), ") * RooscapeCamera.speed();"));
		String script = src("rt4/ScriptRunner.java");
		assertEquals("ScriptRunner: the push up near buildings", 1, count(script, "if (savedRenderX < RooscapeCamera.pushUp(Camera.maxPitchDistance / 256)) {"));
		assertEquals("ScriptRunner: camera shake", 1, count(script, "if (Camera.customCameraActive[i] && RooscapeCamera.shake()) {"));
	}

	static String src(String path) throws Exception {
		return new String(Files.readAllBytes(Paths.get("src/main/java", path)), StandardCharsets.UTF_8);
	}

	static int count(String s, String what) {
		int n = 0;
		for (int i = s.indexOf(what); i >= 0; i = s.indexOf(what, i + 1)) {
			n++;
		}
		return n;
	}
}
