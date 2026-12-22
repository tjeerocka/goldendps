package com.goldendps;

import static com.goldendps.FakeGame.fake;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import com.google.common.collect.ImmutableList;
import com.google.common.collect.ImmutableMap;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import net.runelite.api.NPC;
import net.runelite.api.Point;
import org.junit.Test;

/** The label above a monster leaves the line of the monster's name free, also with the drains. */
public class DefenceOverlayTest
{
	/** The bottom of the name's letters. */
	private static final int NAME_Y = 100;
	private static final int LETTER_HEIGHT = 8;
	private static final Color HIT_CHANCE = CombatColor.HIT_CHANCE.color();

	private final BufferedImage screen = new BufferedImage(300, 150, BufferedImage.TYPE_INT_ARGB);
	private final NPC monster = fake(NPC.class, ImmutableMap.of("getCanvasTextLocation", () -> new Point(20, NAME_Y)));

	@Test
	public void theHitChanceIsAboveTheName()
	{
		draw(null);
		assertTrue(isDrawn(HIT_CHANCE, 0, NAME_Y - LETTER_HEIGHT));
		assertNameLineIsFree();
	}

	@Test
	public void theDrainsAreBetweenTheHitChanceAndTheName()
	{
		draw("DWH x2 -126");
		int drainsTop = NAME_Y;
		while (isDrawn(Color.WHITE, 0, drainsTop))
		{
			drainsTop--;
		}
		assertTrue(isDrawn(HIT_CHANCE, 0, drainsTop));
		assertFalse(isDrawn(HIT_CHANCE, drainsTop, screen.getHeight()));
		assertNameLineIsFree();
	}

	private void draw(String drains)
	{
		Graphics2D g = screen.createGraphics();
		g.setFont(new Font(Font.DIALOG, Font.PLAIN, 10));
		DefenceLabel.Part hitChance = new DefenceLabel.Part("Hit chance 55%", CombatColor.HIT_CHANCE);
		DefenceOverlay.draw(g, monster, new DefenceLabel(ImmutableList.of(hitChance), drains));
		g.dispose();
	}

	private void assertNameLineIsFree()
	{
		assertFalse(isDrawn(HIT_CHANCE, NAME_Y - LETTER_HEIGHT, screen.getHeight()));
		assertFalse(isDrawn(Color.WHITE, NAME_Y - LETTER_HEIGHT, screen.getHeight()));
	}

	/** Something in this color is on the screen from row {@code top} up to {@code bottom}. */
	private boolean isDrawn(Color color, int top, int bottom)
	{
		for (int y = top; y < bottom; y++)
		{
			for (int x = 0; x < screen.getWidth(); x++)
			{
				if (screen.getRGB(x, y) == color.getRGB())
				{
					return true;
				}
			}
		}
		return false;
	}
}
