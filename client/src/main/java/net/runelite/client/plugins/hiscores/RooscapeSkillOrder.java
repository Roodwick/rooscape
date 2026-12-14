package net.runelite.client.plugins.hiscores;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Rooscape: the hiscores sidebar shows a character's skills in the order of the game's own Skills tab (build 530),
 * read row by row, three to a row: Attack, Hitpoints, Mining, then Strength, Agility, Smithing and so on. The world
 * sends them by skill id (Attack, Defence, Strength, ...). Dungeoneering, the tab's ninth row, comes last, so the
 * panel's last row is Dungeoneering, Combat, Overall. A skill this list does not name keeps the world's order after
 * the named ones. One marked line in HiscoresPanel.show; RooscapeSkillOrderTest guards it.
 */
final class RooscapeSkillOrder
{
	/** The Skills tab, row by row. Names as the world's page writes them (its Runecrafting is "Runecraft"). */
	static final List<String> TAB = Arrays.asList(
		"Attack", "Hitpoints", "Mining",
		"Strength", "Agility", "Smithing",
		"Defence", "Herblore", "Fishing",
		"Ranged", "Thieving", "Cooking",
		"Prayer", "Crafting", "Firemaking",
		"Magic", "Fletching", "Woodcutting",
		"Runecraft", "Slayer", "Farming",
		"Construction", "Hunter", "Summoning",
		"Dungeoneering");

	private RooscapeSkillOrder()
	{
	}

	/** Where [name] stands in the tab, or -1 for a skill the tab's list does not name. */
	static int place(String name)
	{
		if (name == null)
		{
			return -1;
		}
		String n = name.trim().toLowerCase(Locale.ROOT);
		if (n.equals("runecrafting"))
		{
			n = "runecraft";
		}
		for (int i = 0; i < TAB.size(); i++)
		{
			if (TAB.get(i).toLowerCase(Locale.ROOT).equals(n))
			{
				return i;
			}
		}
		return -1;
	}

	/** [skills] in the tab's order; the ones the tab does not name (Overall among them) after, in the order given. */
	static List<HiscoresProfile.Skill> sorted(List<HiscoresProfile.Skill> skills)
	{
		List<HiscoresProfile.Skill> out = new ArrayList<>(skills.size());
		for (String name : TAB)
		{
			int at = place(name);
			for (HiscoresProfile.Skill s : skills)
			{
				if (s != null && place(s.skill) == at)
				{
					out.add(s);
				}
			}
		}
		for (HiscoresProfile.Skill s : skills)
		{
			if (s != null && place(s.skill) < 0)
			{
				out.add(s);
			}
		}
		return out;
	}
}
