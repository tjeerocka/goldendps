package com.goldendps;

import java.util.List;
import java.util.StringJoiner;

/**
 * The text above one monster: "Def 120/246  Magic defence 119/200  Hit chance 85%" in colors, and the drains
 * below it.
 */
final class DefenceLabel
{
	/** One colored piece of the top line. */
	static final class Part
	{
		final String text;
		final CombatColor color;

		Part(String text, CombatColor color)
		{
			this.text = text;
			this.color = color;
		}
	}

	static final String GAP = "  ";
	final List<Part> top;
	final String topLine;
	/** "DWH x2 -126, Seercull -20 magic defence", or null. */
	final String drains;

	DefenceLabel(List<Part> top, String drains)
	{
		this.top = top;
		StringJoiner line = new StringJoiner(GAP);
		top.forEach(part -> line.add(part.text));
		topLine = line.toString();
		this.drains = drains;
	}
}
