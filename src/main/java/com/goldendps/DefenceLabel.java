package com.goldendps;

import java.util.List;

/** The text above one monster: "Def 120/246  Magic defence 119/200  Hit chance 85%" in colors, and the drains below it. */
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

	final List<Part> top;
	/** "DWH x2 -126, Seercull -20 magic defence", or null. */
	final String drains;

	DefenceLabel(List<Part> top, String drains)
	{
		this.top = top;
		this.drains = drains;
	}
}
