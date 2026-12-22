package com.goldendps.model;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import org.junit.Test;

public class HitsplatTintTest
{
	private static final int SEE_THROUGH = 0;
	private static final int OUTLINE = 0x200000;
	private static final int RED = 0xC80000;
	private static final int DARK_RED = 0x640000;
	private static final int GOLD_TRIM = 0xFFCC33;
	private static final int PURPLE = 0x8A3FE0;

	@Test
	public void onlyTheRedChangesWithItsShading()
	{
		int[] tinted = HitsplatTint.tint(new int[]{SEE_THROUGH, OUTLINE, RED, DARK_RED, GOLD_TRIM}, PURPLE);
		assertEquals(SEE_THROUGH, tinted[0]);
		assertEquals("the outline is too dark to count as red", OUTLINE, tinted[1]);
		assertEquals(PURPLE, tinted[2]);
		assertEquals("half as bright", 0x451F70, tinted[3]);
		assertEquals(GOLD_TRIM, tinted[4]);
	}

	@Test
	public void lightColoursStayDarkEnoughForTheWhiteNumber()
	{
		int white = HitsplatTint.readable(0xFFFFFF);
		assertEquals(HitsplatTint.MAX_BRIGHTNESS, white & 0xFF);
		assertEquals("dark colours stay", PURPLE, HitsplatTint.readable(PURPLE));
	}

	@Test
	public void anImageWithoutRedStaysTheSame()
	{
		int[] blue = {0x0000C8, SEE_THROUGH};
		assertArrayEquals(blue, HitsplatTint.tint(blue, PURPLE));
	}

	@Test
	public void blackNeverBecomesSeeThrough()
	{
		assertEquals(1, HitsplatTint.tint(new int[]{RED}, 0x000000)[0]);
	}

	@Test
	public void aMaxHitIsRedWithAGoldTrim()
	{
		assertTrue(HitsplatTint.isRedWithGoldTrim(image(RED, GOLD_TRIM)));
		assertFalse("the normal hitsplat has no trim", HitsplatTint.isRedWithGoldTrim(image(RED, OUTLINE)));
		assertFalse("a yellow max hit has no red", HitsplatTint.isRedWithGoldTrim(image(0xE0C000, GOLD_TRIM)));
	}

	private static int[] image(int fill, int trim)
	{
		int[] pixels = new int[40];
		for (int i = 0; i < pixels.length; i++)
		{
			pixels[i] = i < 20 ? fill : trim;
		}
		return pixels;
	}
}
