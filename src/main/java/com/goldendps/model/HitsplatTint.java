package com.goldendps.model;

/**
 * Recolours the red of a hitsplat image. Only the red parts change, with the same shading, so the shape, the
 * dark outline and the gold trim of a max hit stay as they are.
 */
public final class HitsplatTint
{
	/** The game draws the number in white: a brighter colour than this would hide it. */
	static final int MAX_BRIGHTNESS = 150;
	/** A few stray pixels do not make a fill or a trim. */
	private static final int MIN_PIXELS = 10;

	private HitsplatTint()
	{
	}

	/** @param pixels RGB, 0 for see-through, as the game keeps its images; returns a new array */
	public static int[] tint(int[] pixels, int rgb)
	{
		int[] out = pixels.clone();
		int brightestRed = 0;
		for (int pixel : pixels)
		{
			if (isRed(pixel))
			{
				brightestRed = Math.max(brightestRed, red(pixel));
			}
		}
		if (brightestRed == 0)
		{
			return out;
		}
		int color = readable(rgb);
		for (int i = 0; i < pixels.length; i++)
		{
			if (isRed(pixels[i]))
			{
				out[i] = shade(color, red(pixels[i]), brightestRed);
			}
		}
		return out;
	}

	/** A red hitsplat with a gold trim: how the game draws your max hits. */
	public static boolean isRedWithGoldTrim(int[] pixels)
	{
		int red = 0;
		int gold = 0;
		for (int pixel : pixels)
		{
			if (isRed(pixel))
			{
				red++;
			}
			else if (isGold(pixel))
			{
				gold++;
			}
		}
		return red >= MIN_PIXELS && gold >= MIN_PIXELS;
	}

	/** Light colours get darker until the white number reads well on them. */
	static int readable(int rgb)
	{
		int r = red(rgb);
		int g = green(rgb);
		int b = blue(rgb);
		int brightness = (r * 299 + g * 587 + b * 114) / 1000;
		if (brightness <= MAX_BRIGHTNESS)
		{
			return rgb & 0xFFFFFF;
		}
		return rgb(r * MAX_BRIGHTNESS / brightness, g * MAX_BRIGHTNESS / brightness, b * MAX_BRIGHTNESS / brightness);
	}

	private static int shade(int color, int red, int brightestRed)
	{
		int shaded = rgb(red(color) * red / brightestRed, green(color) * red / brightestRed,
			blue(color) * red / brightestRed);
		// 0 means see-through to the game
		return shaded == 0 ? 1 : shaded;
	}

	/**
	 * Over twice as much red as green and blue, and not too dark: the gold trim of a max hit and the dark outline
	 * do not count.
	 */
	private static boolean isRed(int pixel)
	{
		return pixel != 0 && red(pixel) > 2 * green(pixel) && red(pixel) > 2 * blue(pixel) && red(pixel) >= 64;
	}

	/** Bright yellow to orange, as the trim of a max hit. */
	private static boolean isGold(int pixel)
	{
		return red(pixel) >= 180 && green(pixel) >= 110 && green(pixel) < red(pixel) && blue(pixel) < 100;
	}

	private static int rgb(int r, int g, int b)
	{
		return r << 16 | g << 8 | b;
	}

	private static int red(int rgb)
	{
		return rgb >> 16 & 0xFF;
	}

	private static int green(int rgb)
	{
		return rgb >> 8 & 0xFF;
	}

	private static int blue(int rgb)
	{
		return rgb & 0xFF;
	}
}
