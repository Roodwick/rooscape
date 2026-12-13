package rt4;

/**
 * Rooscape: RuneLite's Camera plugin for this client (the Camera plugin's switch and options). Off, every answer here
 * is upstream's own: the wheel zooms 250 to 1200 in steps of 50 (AcademyZoom), the camera's pitch stays 128 to 383 and
 * the scene is drawn as before.
 *
 * Zoom: Camera.ZOOM is how far the camera sits from the character on top of 3 x the pitch (ScriptRunner), so 250 to
 * 1200 is about 5 to 18 tiles away. The plugin lets it come in to [INNER_MIN] (about two tiles at the lowest pitch:
 * nearer and the camera is inside the character) and go out [OUTER_MAX] further.
 *
 * Far zoom drawn: the 2009 engine draws the ground [SceneGraph] to the Draw distance setting from the camera, around
 * the camera's tile, and every model (scenery, people) only to 3500 from the camera (SoftwareModel.render). Zoomed
 * far out, the camera itself is up to 30 tiles back, so the world in front of the character would end early and
 * trees, NPCs and players beyond 27 tiles would vanish while their ground stays. With "Draw far when zoomed out" the
 * ground is drawn to the Draw distance plus the camera's own distance, models as far as the ground, and the scene
 * keeps [EXTRA_TILES] more tiles around the camera (from the next map load: [tiles]). The Draw distance setting still
 * decides how far past the character the world goes, and past the loaded map it is black, as at the map's edge in OSRS.
 */
public final class RooscapeCamera {
	/** Upstream's zoom: AcademyZoom's limits and step, Camera.ZOOM's start. */
	static final int ZOOM_MIN = 250, ZOOM_MAX = 1200, ZOOM_STEP = 50;
	/** The nearest zoom with "Expand inner zoom limit". */
	static final int INNER_MIN = -150;
	/** The most "Expand outer zoom limit" adds to [ZOOM_MAX]. */
	static final int OUTER_MAX = 2400;
	/** The game's pitch limits (Camera.clampCameraAngle), and the plugin's wider ones: nearly level, and straight down. */
	static final int PITCH_MIN = 128, PITCH_MAX = 383, RELAXED_PITCH_MIN = 64, RELAXED_PITCH_MAX = 512;
	/** The engine's own depth past which no model is drawn. */
	static final int MODEL_FAR = 3500;
	/** Tiles the scene keeps around the camera beyond the Draw distance, for the camera's own distance zoomed far out. */
	static final int EXTRA_TILES = 32;
	/** The All Settings slider: 0 to this, over the zoom limits of the moment. */
	static final int SLIDER = 1000;

	private static volatile boolean on, inner, relaxPitch, far;
	private static volatile int outer, step = ZOOM_STEP;

	/** SoftwareModel.render: no model whose near side is this deep or deeper is drawn (set each frame by [depth]). */
	public static volatile int modelFar = MODEL_FAR;

	private RooscapeCamera() {
	}

	/** The plugin's switch and its zoom and angle options. A zoom outside the new limits is brought inside them. */
	public static synchronized void set(boolean on, boolean inner, int outer, int step, boolean relaxPitch, boolean far) {
		RooscapeCamera.on = on;
		RooscapeCamera.inner = inner;
		RooscapeCamera.outer = Math.max(0, Math.min(OUTER_MAX, outer));
		RooscapeCamera.step = Math.max(1, step);
		RooscapeCamera.relaxPitch = relaxPitch;
		RooscapeCamera.far = far;
		if (!on || !far) {
			modelFar = MODEL_FAR;
		}
		Camera.ZOOM = clampZoom(Camera.ZOOM);
		Camera.pitchTarget = Math.max(minPitch(), Math.min(maxPitch(), Camera.pitchTarget));
	}

	public static boolean on() {
		return on;
	}

	public static int minZoom() {
		return on && inner ? INNER_MIN : ZOOM_MIN;
	}

	public static int maxZoom() {
		return on ? ZOOM_MAX + outer : ZOOM_MAX;
	}

	/** A zoom asked for now (the wheel, the slider, ::zoom), inside the limits of the moment. */
	public static int clampZoom(int zoom) {
		return Math.max(minZoom(), Math.min(maxZoom(), zoom));
	}

	/**
	 * AcademySettings.load: the saved zoom, inside the widest limits the plugin has. The plugin may start after the
	 * settings are read; switching it off brings the zoom back inside upstream's limits ([set]).
	 */
	public static int clampSaved(int zoom) {
		return Math.max(INNER_MIN, Math.min(ZOOM_MAX + OUTER_MAX, zoom));
	}

	/** AcademyZoom: the zoom after [rotation] notches of the wheel (up, negative, comes closer). */
	public static int wheel(int zoom, int rotation) {
		return clampZoom(zoom + rotation * (on ? step : ZOOM_STEP));
	}

	/** All Settings' Camera zoom slider: where the knob is, 0 to [SLIDER] over the limits of the moment. */
	public static int toSlider(int zoom) {
		int min = minZoom(), max = maxZoom();
		return Math.round((clampZoom(zoom) - min) * (float) SLIDER / (max - min));
	}

	/** And the zoom for a place of the knob. */
	public static int fromSlider(int v) {
		int min = minZoom(), max = maxZoom();
		return clampZoom(min + Math.round(Math.max(0, Math.min(SLIDER, v)) * (float) (max - min) / SLIDER));
	}

	/** Camera.clampCameraAngle: the lowest and highest pitch. */
	public static int minPitch() {
		return on && relaxPitch ? RELAXED_PITCH_MIN : PITCH_MIN;
	}

	public static int maxPitch() {
		return on && relaxPitch ? RELAXED_PITCH_MAX : PITCH_MAX;
	}

	/** LoginManager: the tiles the scene keeps around the camera, for a Draw distance of [drawDistance]. */
	public static int tiles(int drawDistance) {
		return on && far ? drawDistance + EXTRA_TILES : drawDistance;
	}

	/**
	 * SceneGraph, each frame: how deep from the camera the ground is drawn, for upstream's [base] (the Draw distance x
	 * 140). With far drawing, the camera's own distance is added, and models are drawn as deep ([modelFar]).
	 */
	public static int depth(int base) {
		if (!on || !far) {
			modelFar = MODEL_FAR;
			return base;
		}
		int d = Math.min(Short.MAX_VALUE, base + distance());
		modelFar = Math.max(MODEL_FAR, d);
		return d;
	}

	/** How far the camera is from the point it looks at (ScriptRunner: Camera.ZOOM + 3 x the pitch). */
	static int distance() {
		return Math.max(0, Camera.ZOOM + Camera.cameraPitch * 3);
	}
}
