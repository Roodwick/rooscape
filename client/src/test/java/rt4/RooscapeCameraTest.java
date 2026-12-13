package rt4;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import org.junit.After;
import org.junit.Test;

/** Rooscape: the Camera plugin (RooscapeCamera), and the places in upstream's files that call it. */
public class RooscapeCameraTest {
	private final int zoom = Camera.ZOOM, pitch = Camera.cameraPitch;
	private final double pitchTarget = Camera.pitchTarget;

	@After
	public void off() {
		RooscapeCamera.set(false, true, 1200, 50, false, true);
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
