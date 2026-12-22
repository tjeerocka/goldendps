package com.goldendps;

import com.goldendps.model.HitsplatTint;
import java.awt.Color;
import java.util.ArrayList;
import java.util.List;
import net.runelite.api.Client;
import net.runelite.api.SpritePixels;

/**
 * Gives the game's red hitsplat images your colours. The game uses one image for the damage you deal and the
 * damage you take, so both change; other players' hits use their own image. The game keeps a hitsplat image once
 * it has drawn it, and RuneLite cannot make it load it again, so a new colour shows after logging in again.
 * Client thread only.
 */
class HitsplatColours
{
	/** The red hitsplat. */
	private static final int HITSPLAT = 1359;
	/**
	 * The game's other hitsplat images (RuneLite's SpriteID.Hitmark). Which one is the red max hit is not known,
	 * so the one that is red with a gold trim gets the max hit colour.
	 */
	private static final int[] OTHER_HITSPLATS = {
		1358, 1360, 1361, 1362, 1363, 1419, 1628, 1629, 1630, 1631, 1632, 1633, 1634, 1339, 2270, 3405, 3512,
		3519, 3520, 3569, 3570, 3571, 3572, 3573, 4556, 4557, 4558, 4559, 4560, 4561, 4562, 4563, 4564, 2245,
		4763, 4764, 4765, 4766, 4767, 4768, 4769, 4770, 6829, 6830, 6831, 6832, 6833, 6834, 6835, 6836, 6837};

	private final Client client;
	private final GoldenDpsConfig config;
	/** The images given a colour, to give them back. */
	private final List<Integer> recoloured = new ArrayList<>();

	HitsplatColours(Client client, GoldenDpsConfig config)
	{
		this.client = client;
		this.config = config;
	}

	/** Uses the colours from the settings, or the game's own when the setting is off. */
	void apply()
	{
		remove();
		if (!config.recolourHitsplats())
		{
			return;
		}
		SpritePixels hitsplat = image(HITSPLAT);
		if (hitsplat != null)
		{
			recolour(HITSPLAT, hitsplat, config.hitsplatColour());
		}
		for (int id : OTHER_HITSPLATS)
		{
			SpritePixels image = image(id);
			if (image != null && HitsplatTint.isRedWithGoldTrim(image.getPixels()))
			{
				recolour(id, image, config.maxHitColour());
			}
		}
	}

	void remove()
	{
		recoloured.forEach(client.getSpriteOverrides()::remove);
		recoloured.clear();
	}

	/** Null until the game has loaded its images; logging in applies the colours again. */
	private SpritePixels image(int spriteId)
	{
		SpritePixels[] sprites = client.getSprites(client.getIndexSprites(), spriteId, 0);
		return sprites == null || sprites.length == 0 ? null : sprites[0];
	}

	private void recolour(int spriteId, SpritePixels original, Color color)
	{
		if (color == null)
		{
			return;
		}
		int[] pixels = HitsplatTint.tint(original.getPixels(), color.getRGB());
		client.getSpriteOverrides().put(spriteId,
			client.createSpritePixels(pixels, original.getWidth(), original.getHeight()));
		recoloured.add(spriteId);
	}
}
