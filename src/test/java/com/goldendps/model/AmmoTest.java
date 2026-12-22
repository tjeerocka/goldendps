package com.goldendps.model;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import org.junit.Test;

public class AmmoTest
{
	@Test
	public void weaponsFireOnlyTheirOwnAmmunition()
	{
		assertTrue(Ammo.fires(9185, 9144)); // rune crossbow, runite bolts
		assertFalse(Ammo.fires(9185, 21905)); // rune crossbow, dragon bolts
		assertTrue(Ammo.fires(21012, 21905)); // dragon hunter crossbow, dragon bolts
		assertTrue(Ammo.fires(859, 892)); // magic longbow, rune arrows
		assertFalse(Ammo.fires(859, 11212)); // magic longbow, dragon arrows
		assertTrue(Ammo.fires(19481, 19484)); // heavy ballista, dragon javelins
	}

	@Test
	public void variantsOfAWeaponFireTheSameAmmunition()
	{
		assertTrue(Ammo.fires(4938, 4740)); // degraded Karil's crossbow, bolt racks
		assertTrue(Ammo.fires(25916, 21905)); // dragon hunter crossbow (t)
	}

	@Test
	public void weaponsWithoutAmmunitionFireNothing()
	{
		assertFalse(Ammo.fires(12926, 11230)); // blowpipe, dragon darts
		assertFalse(Ammo.fires(0, 892)); // no weapon
	}
}
