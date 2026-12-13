package net.runelite.client.plugins.camera;

import javax.inject.Inject;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.events.ConfigChanged;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import rt4.RooscapeCamera;

/**
 * Rooscape: RuneLite's Camera plugin: zoom much further out and closer in, and a wider camera angle. The work is the
 * client's own (rt4.RooscapeCamera); this is its switch and options. Off, the camera is the game's own.
 */
@PluginDescriptor(
	name = "Camera",
	description = "Expands zoom limits, the camera's angle and draw distance when zoomed out",
	tags = {"zoom", "limit", "vertical", "pitch", "camera"},
	enabledByDefault = false
)
public class CameraPlugin extends Plugin
{
	@Inject
	private CameraConfig config;

	@Override
	protected void startUp()
	{
		update(true);
	}

	@Override
	protected void shutDown()
	{
		update(false);
	}

	@Subscribe
	public void onConfigChanged(ConfigChanged e)
	{
		if (CameraConfig.GROUP.equals(e.getGroup()))
		{
			update(true);
		}
	}

	private void update(boolean on)
	{
		RooscapeCamera.set(on, config.innerLimit(), config.outerLimit(), config.zoomIncrement(), config.relaxCameraPitch(), config.farDraw());
	}
}
