package net.runelite.client.plugins.skillcalculator;

import java.awt.GridLayout;
import javax.swing.JPanel;
import javax.swing.JSpinner;

/**
 * Rooscape: the world pays 1x XP, so the Skill Calculator has no XP multiplier to show or change. The sidebar's input
 * area loses its "XP Multiplier" box (and the empty row it would leave), and both the sidebar and the phone's form count
 * every action at 1x, whatever rate the world sends in XP_RATE_VARP. One marked line each in UICalculatorInputArea,
 * SkillCalculator.openCalculator and SkillCalculatorPhone.rows; RooscapeOneXTest guards them.
 */
final class RooscapeOneX
{
	/** 1x, in the hundredths XP_RATE_VARP carries. */
	static final int RATE = 100;

	private RooscapeOneX()
	{
	}

	/** The rate the calculator counts at: always 1x, whatever the world sent. */
	static int rate(int sent)
	{
		return RATE;
	}

	/** Takes the XP multiplier's box out of the input area, which keeps two rows: levels, then experience. */
	static void hide(JPanel inputArea, JSpinner multiplier)
	{
		multiplier.setValue(1.0);
		multiplier.setEnabled(false);
		inputArea.remove(multiplier.getParent());
		inputArea.setLayout(new GridLayout(2, 2, 7, 7));
	}
}
