package net.runelite.client.plugins.camera;

import net.runelite.client.config.Config;
import net.runelite.client.config.ConfigGroup;
import net.runelite.client.config.ConfigItem;
import net.runelite.client.config.Range;

/**
 * Rooscape: RuneLite's Camera options, under its own keys, in this client's units: the zoom is how far the camera
 * sits from you (the game's own 250 to 1200 without the plugin).
 */
@ConfigGroup(CameraConfig.GROUP)
public interface CameraConfig extends Config
{
	String GROUP = "zoom";

	@ConfigItem(
		keyName = "inner",
		name = "Expand inner zoom limit",
		description = "Lets the camera come in much closer to you, to about two tiles.",
		position = 1
	)
	default boolean innerLimit()
	{
		return true;
	}

	@ConfigItem(
		keyName = "outerLimit",
		name = "Expand outer zoom limit",
		description = "How much further out the camera can go than the game's own limit (1200). 2400 is three times as far.",
		position = 2
	)
	@Range(min = 0, max = 2400)
	default int outerLimit()
	{
		return 1200;
	}

	@ConfigItem(
		keyName = "farDraw",
		name = "Draw far when zoomed out",
		description = "Zoomed far out, keeps drawing the world to your Draw distance setting (All Settings, Graphics) in front of you, trees, people and all, instead of the engine's shorter cutoff. Draws more, so it can be slower on a weak computer. A change shows fully after the next map load.",
		position = 3
	)
	default boolean farDraw()
	{
		return true;
	}

	@ConfigItem(
		keyName = "zoomIncrement",
		name = "Zoom speed",
		description = "How far one notch of the mouse wheel zooms (the game's own is 50).",
		position = 4
	)
	@Range(min = 5, max = 300)
	default int zoomIncrement()
	{
		return 50;
	}

	@ConfigItem(
		keyName = "relaxCameraPitch",
		name = "Expand pitch limit",
		description = "Lets the camera go lower, nearly level with the ground, and higher, to straight down from above.",
		position = 5
	)
	default boolean relaxCameraPitch()
	{
		return false;
	}
}
