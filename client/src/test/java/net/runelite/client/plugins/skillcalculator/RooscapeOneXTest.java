package net.runelite.client.plugins.skillcalculator;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import java.awt.Component;
import java.awt.Container;
import java.awt.GridLayout;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import javax.swing.AbstractButton;
import javax.swing.JLabel;
import javax.swing.JSpinner;
import org.junit.Test;

/**
 * Rooscape is 1x XP only: the Skill Calculator shows no XP multiplier and counts every action at 1x. An upstream update
 * that brings the option back, moves one of the three marked lines, or adds a new rate or multiplier text to the
 * calculator fails here.
 */
public class RooscapeOneXTest
{
	private static final Path DIR = Paths.get("src/main/java/net/runelite/client/plugins/skillcalculator");
	private static final Pattern RATE_WORDS = Pattern.compile("(?i)\\b(multiplier|rates?|xp ?rate)\\b");
	private static final Pattern LITERAL = Pattern.compile("\"(?:[^\"\\\\]|\\\\.)*\"");

	@Test
	public void theInputAreaHasNoMultiplier()
	{
		UICalculatorInputArea area = new UICalculatorInputArea();
		List<Component> all = new ArrayList<>();
		walk(area, all);
		for (Component c : all)
		{
			assertFalse("no spinner (the XP multiplier was one) in the input area", c instanceof JSpinner);
			String text = c instanceof JLabel ? ((JLabel) c).getText() : c instanceof AbstractButton ? ((AbstractButton) c).getText() : null;
			assertFalse("no rate or multiplier words in the input area: " + text, text != null && RATE_WORDS.matcher(text).find());
		}
		assertEquals("four boxes: current and target level and experience", 4, area.getComponentCount());
		assertEquals("in two rows, no empty row", 2, ((GridLayout) area.getLayout()).getRows());
	}

	@Test
	public void everyRateCountsAsOneX()
	{
		for (int sent : new int[]{0, 50, 100, 150, 250, 1000, 100_000})
		{
			assertEquals(100, RooscapeOneX.rate(sent));
		}
		// logs are 25 XP at 1x, whatever the world sends
		assertEquals(250, SkillCalculator.actionXpTenths(25, 1f, RooscapeOneX.rate(250) / 100.0));
	}

	@Test
	public void everyHookIsInPlace() throws Exception
	{
		assertEquals("the sidebar's input area hides the multiplier", 1, count(src("UICalculatorInputArea.java"),
			"\t\tuiFieldXPMultiplier = addMultiplicationSpinnerComponent(\"XP Multiplier\", MAX_XP_MULTIPLIER);\n\t\tRooscapeOneX.hide(this, uiFieldXPMultiplier); // Rooscape: 1x only"));
		String calc = src("SkillCalculator.java");
		assertEquals("the sidebar counts at 1x", 1, count(calc,
			"\t\tint rate = RooscapeOneX.rate(client.getVarpValue(XP_RATE_VARP)); // Rooscape: 1x only\n\t\tif (rate > 0 && rate != worldRate)\n\t\t{\n\t\t\tworldRate = rate;\n\t\t\txpMultiplier = rate / 100.0;"));
		assertEquals("the world's rate is read in one place only", 1, count(calc, "XP_RATE_VARP)"));
		String phone = src("SkillCalculatorPhone.java");
		assertEquals("the phone's form counts at 1x", 1, count(phone,
			"\t\tint rate = RooscapeOneX.rate(client.getVarpValue(SkillCalculator.XP_RATE_VARP)); // Rooscape: 1x only\n\t\tdouble multiplier = rate > 0 ? rate / 100.0 : 1;"));
		assertEquals("and reads the world's rate nowhere else", 1, count(phone, "XP_RATE_VARP"));
		assertEquals("and names no rate", 1, count(phone, "\" xp to go\" /* Rooscape: 1x only, no rate to name */)"));
	}

	/** No text a player could see in the calculator speaks of a rate or multiplier, but the one hidden box's label. */
	@Test
	public void noNewRateText() throws Exception
	{
		List<String> found = new ArrayList<>();
		try (Stream<Path> files = Files.list(DIR))
		{
			for (Path f : (Iterable<Path>) files::iterator)
			{
				if (!f.toString().endsWith(".java") || f.getFileName().toString().equals("RooscapeOneX.java"))
				{
					continue;
				}
				Matcher m = LITERAL.matcher(new String(Files.readAllBytes(f), StandardCharsets.UTF_8));
				while (m.find())
				{
					if (RATE_WORDS.matcher(m.group()).find())
					{
						found.add(f.getFileName() + ": " + m.group());
					}
				}
			}
		}
		assertEquals("only the hidden box's label", List.of("UICalculatorInputArea.java: \"XP Multiplier\""), found);
	}

	private static void walk(Container c, List<Component> out)
	{
		for (Component k : c.getComponents())
		{
			out.add(k);
			if (k instanceof Container)
			{
				walk((Container) k, out);
			}
		}
	}

	private static String src(String f) throws Exception
	{
		return new String(Files.readAllBytes(DIR.resolve(f)), StandardCharsets.UTF_8);
	}

	private static int count(String s, String what)
	{
		return s.split(Pattern.quote(what), -1).length - 1;
	}
}
