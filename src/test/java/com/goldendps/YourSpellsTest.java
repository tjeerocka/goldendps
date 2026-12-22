package com.goldendps;

import static com.goldendps.FakeGame.fake;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import com.google.common.collect.ImmutableMap;
import net.runelite.api.Client;
import org.junit.Test;

public class YourSpellsTest
{
	private static final int AUTOCAST_SLOT = 4;

	private int styleSlot = AUTOCAST_SLOT;
	private int autocast;
	private final YourSpells spells = new YourSpells(fake(Client.class, ImmutableMap.of(
		"getVarpValue", () -> styleSlot,
		"getVarbitValue", () -> autocast)));

	@Test
	public void autocastSpellsHaveTheirNameAndElement()
	{
		assertAutocast(1, "Wind Strike", "air");
		assertAutocast(16, "Fire Wave", "fire");
		assertAutocast(20, "Flames of Zamorak", null);
		assertAutocast(31, "Smoke Rush", null);
		assertAutocast(46, "Ice Barrage", null);
		assertAutocast(49, "Water Surge", "water");
		assertAutocast(58, "Undead Grasp", null);
	}

	@Test
	public void demonbaneIsKnownBeforeTheFirstCast()
	{
		autocast = 55;
		assertEquals("Dark Demonbane", spells.autocastSpell());
		assertTrue(spells.autocastDemonbane());
		autocast = 16;
		assertFalse(spells.autocastDemonbane());
	}

	@Test
	public void noSpellWhenYouDoNotAutocastOrItIsUnknown()
	{
		autocast = 999;
		assertNull(spells.autocastSpell());
		assertNull(spells.autocastElement());
		// the game remembers the spell while you hit with the staff
		autocast = 16;
		styleSlot = 0;
		assertNull(spells.autocastSpell());
		assertNull(spells.autocastElement());
	}

	private void assertAutocast(int number, String name, String element)
	{
		autocast = number;
		assertEquals(name, spells.autocastSpell());
		assertEquals(element, spells.autocastElement());
	}
}
