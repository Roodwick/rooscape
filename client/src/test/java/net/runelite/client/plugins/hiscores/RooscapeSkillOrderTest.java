package net.runelite.client.plugins.hiscores;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.awt.Component;
import java.awt.Container;
import java.awt.GridLayout;
import java.awt.image.BufferedImage;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import javax.swing.JLabel;
import javax.swing.JPanel;
import net.runelite.api.Skill;
import org.junit.Test;

/**
 * Rooscape: the hiscores sidebar lays the skills out as the game's Skills tab does (build 530), three to a row. An
 * upstream update that moves the marked line in HiscoresPanel, changes the grid's three columns, or adds a skill the
 * tab's list does not name fails here.
 */
public class RooscapeSkillOrderTest
{
	// the world's order: by skill id (core.game.node.entity.skill.Skills.SKILL_NAME, Runecrafting sent as Runecraft)
	private static final String[] WORLD = {"Overall", "Attack", "Defence", "Strength", "Hitpoints", "Ranged", "Prayer", "Magic", "Cooking",
		"Woodcutting", "Fletching", "Fishing", "Firemaking", "Crafting", "Smithing", "Mining", "Herblore", "Agility", "Thieving", "Slayer",
		"Farming", "Runecraft", "Hunter", "Construction", "Summoning", "Dungeoneering"};

	// the Skills tab as the game draws it, row by row
	private static final String[][] ROWS = {
		{"Attack", "Hitpoints", "Mining"},
		{"Strength", "Agility", "Smithing"},
		{"Defence", "Herblore", "Fishing"},
		{"Ranged", "Thieving", "Cooking"},
		{"Prayer", "Crafting", "Firemaking"},
		{"Magic", "Fletching", "Woodcutting"},
		{"Runecraft", "Slayer", "Farming"},
		{"Construction", "Hunter", "Summoning"},
		{"Dungeoneering", "Combat", "Overall"}};

	private static HiscoresProfile page(String... names)
	{
		HiscoresProfile p = new HiscoresProfile();
		p.name = "hero";
		p.combat = 3;
		p.skills = new ArrayList<>();
		for (String n : names)
		{
			HiscoresProfile.Skill s = new HiscoresProfile.Skill();
			s.skill = n;
			s.level = 1;
			p.skills.add(s);
		}
		return p;
	}

	private static List<String> names(List<HiscoresProfile.Skill> skills)
	{
		List<String> out = new ArrayList<>();
		for (HiscoresProfile.Skill s : skills)
		{
			out.add(s.skill);
		}
		return out;
	}

	@Test
	public void theWorldsSkillsComeOutInTheTabsOrder()
	{
		List<String> want = new ArrayList<>();
		for (String[] row : ROWS)
		{
			for (String n : row)
			{
				if (!n.equals("Combat"))
				{
					want.add(n);
				}
			}
		}
		assertEquals(want, names(RooscapeSkillOrder.sorted(page(WORLD).skills)));
		// each skill once, none lost
		assertEquals(new HashSet<>(Arrays.asList(WORLD)), new HashSet<>(names(RooscapeSkillOrder.sorted(page(WORLD).skills))));
	}

	@Test
	public void namesAreMatchedLooselyAndAnUnknownSkillIsKept()
	{
		assertEquals(RooscapeSkillOrder.place("Runecraft"), RooscapeSkillOrder.place("runecrafting"));
		assertEquals(0, RooscapeSkillOrder.place(" ATTACK "));
		assertEquals(-1, RooscapeSkillOrder.place(null));
		// a skill the list does not know stays, after the known ones, in the world's order
		assertEquals(Arrays.asList("Attack", "Mining", "Defence", "Sailing", "Overall", "Archaeology"),
			names(RooscapeSkillOrder.sorted(page("Sailing", "Defence", "Overall", "Mining", "Archaeology", "Attack").skills)));
	}

	@Test
	public void theTabNamesEverySkillTheClientKnows()
	{
		for (Skill s : Skill.values())
		{
			assertTrue("the Skills tab's list has no place for " + s.getName() + ": add it to RooscapeSkillOrder.TAB where the game's tab shows it",
				RooscapeSkillOrder.place(s.getName()) >= 0);
		}
		assertEquals("no skill twice", RooscapeSkillOrder.TAB.size(), new HashSet<>(RooscapeSkillOrder.TAB).size());
	}

	@Test
	public void thePanelsGridReadsAsTheSkillsTab()
	{
		List<String> asked = new ArrayList<>();
		HiscoresPanel panel = new HiscoresPanel(n -> { }, name ->
		{
			asked.add(name);
			return new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB);
		});
		panel.show(page(WORLD), null);
		JPanel grid = grid(panel);
		assertEquals("three skills to a row", 3, ((GridLayout) grid.getLayout()).getColumns());
		assertEquals(ROWS.length * 3, grid.getComponentCount());
		for (int r = 0; r < ROWS.length; r++)
		{
			for (int c = 0; c < 3; c++)
			{
				assertEquals("row " + (r + 1) + ", column " + (c + 1), ROWS[r][c], asked.get(r * 3 + c));
				assertTrue(grid.getComponent(r * 3 + c) instanceof JLabel);
			}
		}
	}

	private static JPanel grid(Container in)
	{
		for (Component c : in.getComponents())
		{
			if (c instanceof JPanel && ((JPanel) c).getLayout() instanceof GridLayout && ((GridLayout) ((JPanel) c).getLayout()).getColumns() == 3)
			{
				return (JPanel) c;
			}
			if (c instanceof Container)
			{
				JPanel found = grid((Container) c);
				if (found != null)
				{
					return found;
				}
			}
		}
		return null;
	}

	@Test
	public void theHookIsInPlace() throws Exception
	{
		String panel = new String(Files.readAllBytes(Paths.get("src/main/java/net/runelite/client/plugins/hiscores/HiscoresPanel.java")), StandardCharsets.UTF_8);
		assertEquals("the panel walks the skills in the tab's order", 1, count(panel,
			"\t\tfor (HiscoresProfile.Skill s : RooscapeSkillOrder.sorted(p.skills)) // Rooscape: the Skills tab's order"));
		assertEquals("the skills are walked in one place only", 1, count(panel, "p.skills"));
		assertEquals("three skills to a row", 1, count(panel, "JPanel skills = new JPanel(new GridLayout(0, 3, 2, 2));"));
	}

	private static int count(String in, String what)
	{
		int n = 0;
		for (int at = in.indexOf(what); at >= 0; at = in.indexOf(what, at + 1))
		{
			n++;
		}
		return n;
	}
}
