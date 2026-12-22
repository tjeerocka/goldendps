package com.goldendps;

import java.awt.Color;
import net.runelite.client.ui.ColorScheme;

/**
 * The colors of the side panel, and of lowered defence and thralls (above monsters too). Each theme keeps
 * melee, magic and ranged apart; the colour-blind one uses orange, blue and white instead of red and green.
 */
public enum PanelTheme
{
	CLASSIC("Classic", ColorScheme.DARK_GRAY_COLOR, ColorScheme.DARKER_GRAY_COLOR, new Color(255, 196, 0),
		ColorScheme.LIGHT_GRAY_COLOR, Color.WHITE, new Color(255, 75, 75), new Color(111, 200, 255),
		new Color(90, 220, 90)),
	GOLDEN("Golden", new Color(42, 36, 25), new Color(33, 28, 19), new Color(255, 210, 74),
		new Color(217, 201, 163), new Color(255, 243, 208), new Color(255, 106, 75), new Color(127, 208, 255),
		new Color(127, 224, 127)),
	MIDNIGHT("Midnight", new Color(21, 26, 36), new Color(15, 19, 27), new Color(143, 180, 255),
		new Color(170, 180, 200), Color.WHITE, new Color(255, 92, 108), new Color(111, 200, 255),
		new Color(90, 220, 138)),
	COLOUR_BLIND("Colour-blind friendly", ColorScheme.DARK_GRAY_COLOR, ColorScheme.DARKER_GRAY_COLOR,
		new Color(255, 196, 0), ColorScheme.LIGHT_GRAY_COLOR, Color.WHITE, new Color(255, 159, 28),
		new Color(90, 180, 255), new Color(232, 232, 232));

	/** The theme in use: set from the config, read by the panel and the overlays. */
	private static volatile PanelTheme current = CLASSIC;

	private final String name;
	final Color background;
	/** Behind the cards. */
	final Color card;
	/** Behind buttons, fields and bars, and the lines that divide a card. */
	final Color control;
	/** Headings, your own name and new personal bests. */
	final Color heading;
	final Color label;
	final Color value;
	final Color melee;
	final Color magic;
	final Color ranged;

	PanelTheme(String name, Color background, Color card, Color heading, Color label, Color value, Color melee,
		Color magic, Color ranged)
	{
		this.name = name;
		this.background = background;
		this.card = card;
		this.control = background.brighter();
		this.heading = heading;
		this.label = label;
		this.value = value;
		this.melee = melee;
		this.magic = magic;
		this.ranged = ranged;
	}

	static PanelTheme current()
	{
		return current;
	}

	static void use(PanelTheme theme)
	{
		current = theme == null ? CLASSIC : theme;
	}

	/** The name in the settings dropdown. */
	@Override
	public String toString()
	{
		return name;
	}
}
