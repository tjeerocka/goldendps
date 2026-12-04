package com.goldendps.model;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import java.util.Arrays;
import org.junit.Before;
import org.junit.Test;

public class DefenceDrainsTest
{
	private static final int VORKATH = 8059;
	private static final int SIRE = 5886;
	private static final int TEKTON = 7540;
	private static final String KEY = "1:5";

	private DefenceDrains drains;
	private NpcStats.Npc tekton;
	private int tick;

	@Before
	public void setUp()
	{
		NpcStats stats = new NpcStats(Arrays.asList(
			"# id\tname\tdefence",
			"8058\tVorkath\t164\t150\t150\t66\t126\t126\t204\t80\t80\t80\tdragon,undead\t\t\t0\t1\t1\t1",
			VORKATH + "\tVorkath\t214\t150\t150\t26\t108\t108\t240\t26\t26\t26\tdragon,undead\t\t\t1\t1\t1\t1",
			SIRE + "\tAbyssal Sire\t250\t200\t0\t40\t60\t50\t20\t60\t60\t60\tdemon\t\t\t1\t180\t136\t1",
			TEKTON + "\tTekton\t200\t205\t0\t155\t165\t105\t0\t0\t0\t0\txerician\t\ttekton\t1\t1\t1\t1"));
		tekton = stats.get(TEKTON, "Tekton");
		drains = new DefenceDrains(stats, new RaidScaling());
	}

	private void spec(int npcId, String player, String weapon, int damage)
	{
		drains.hit(tick, KEY, npcId, npcId == VORKATH ? "Vorkath" : "Abyssal Sire", player, weapon + " (spec)", damage,
			damage <= 0);
	}

	private int defence()
	{
		return drains.get(KEY).getCurrent();
	}

	@Test
	public void warhammerTakes30PercentOfTheCurrentDefenceEachTime()
	{
		spec(VORKATH, "Me", "Dragon warhammer", 40);
		assertEquals("214 - 64", 150, defence());
		spec(VORKATH, "Friend", "Dragon warhammer", 35);
		assertEquals("150 - 45", 105, defence());
		assertEquals("DWH x2 -109", drains.get(KEY).summary());
		assertEquals("Friend", drains.get(KEY).getDrains().get(1).player);
	}

	@Test
	public void aMissedWarhammerDoesNothing()
	{
		spec(VORKATH, "Me", "Dragon warhammer", 0);
		assertNull(drains.get(KEY));
	}

	@Test
	public void elderMaulTakes35Percent()
	{
		spec(VORKATH, "Me", "Elder maul", 50);
		assertEquals("214 - 74", 140, defence());
		assertEquals("Elder maul -74", drains.get(KEY).summary());
	}

	@Test
	public void bandosGodswordTakesTheDamageAndTheRestGoesOnToMagic()
	{
		spec(VORKATH, "Me", "Bandos godsword", 60);
		assertEquals(154, defence());
		spec(VORKATH, "Me", "Bandos godsword (or)", 200);
		assertEquals(0, defence());
		assertEquals("200 - 154 defence - 1 strength - 1 attack", 150 - 44, drains.get(KEY).getMagicCurrent());
		assertEquals("BGS x2 -214, BGS -44 magic defence", drains.get(KEY).summary());
	}

	@Test
	public void aBandosGodswordStopsAtTheDefenceFloor()
	{
		spec(TEKTON, "Me", "Bandos godsword", 500);
		assertEquals(0, defence());
		DefenceDrains floored = new DefenceDrains(new NpcStats(java.util.Collections.singletonList(
			"1\tFloored\t200\t100\t0\t0\t0\t0\t0\t0\t0\t0\t\t\tdefence-floor:150\t1\t1\t1\t1")),
			new RaidScaling());
		floored.hit(tick, KEY, 1, "Floored", "Me", "Bandos godsword (spec)", 500, false);
		assertEquals(150, floored.get(KEY).getCurrent());
		assertEquals("the floor stops it before magic", 100, floored.get(KEY).getMagicCurrent());
	}

	@Test
	public void theAnchorLowersTheFirstLevelAboveOne()
	{
		spec(SIRE, "Me", "Barrelchest anchor", 300);
		assertEquals(220, defence());
		DefenceDrains low = new DefenceDrains(new NpcStats(java.util.Collections.singletonList(
			"1\tLow\t1\t100\t0\t0\t0\t0\t0\t0\t0\t0\t\t\t\t1\t1\t1\t1")), new RaidScaling());
		low.hit(tick, KEY, 1, "Low", "Me", "Barrelchest anchor (spec)", 300, false);
		assertEquals("defence, attack and ranged are on 1", 70, low.get(KEY).getMagicCurrent());
	}

	@Test
	public void summaryPerWeaponInTheOrderTheyHit()
	{
		spec(VORKATH, "Me", "Dragon warhammer", 40);
		spec(VORKATH, "Me", "Bandos godsword", 30);
		spec(VORKATH, "Friend", "Dragon warhammer", 40);
		assertEquals("64 + 36 (30% of 120)", "DWH x2 -100, BGS -30", drains.get(KEY).summary());
	}

	@Test
	public void arclightAndEmberlightTakeMoreFromDemons()
	{
		spec(VORKATH, "Me", "Arclight", 20);
		assertEquals("5% of 214 + 1", 214 - 11, defence());
		drains.clear();
		spec(SIRE, "Me", "Arclight", 20);
		assertEquals("10% of 250 + 1", 250 - 26, defence());
		drains.clear();
		spec(SIRE, "Me", "Emberlight", 20);
		assertEquals("15% of 250 + 1", 250 - 38, defence());
	}

	@Test
	public void accursedSceptreDoesNotStack()
	{
		spec(SIRE, "Me", "Accursed sceptre", 30);
		assertEquals(213, defence());
		spec(SIRE, "Me", "Accursed sceptre", 30);
		assertEquals(213, defence());
		assertEquals("magic 200 - 15%", 170, drains.get(KEY).getMagicCurrent());
		assertEquals("one defence and one magic drain", 2, drains.get(KEY).getDrains().size());
		assertEquals("Accursed sceptre -37, Accursed sceptre -30 magic defence", drains.get(KEY).summary());
	}

	@Test
	public void boneDaggerOnlyWhenTheDefenceIsNotLowered()
	{
		spec(VORKATH, "Me", "Bone dagger (p++)", 20);
		assertEquals(194, defence());
		spec(VORKATH, "Me", "Bone dagger (p++)", 20);
		assertEquals(194, defence());
	}

	@Test
	public void normalHitsAndUnknownMonstersAreIgnored()
	{
		drains.hit(0, KEY, VORKATH, "Vorkath", "Me", "Dragon warhammer", 40, false);
		drains.hit(0, KEY, VORKATH, "Vorkath", "Me", null, 40, false);
		drains.hit(0, KEY, 99999, "Unknown thing", "Me", "Dragon warhammer (spec)", 40, false);
		assertNull(drains.get(KEY));
	}

	@Test
	public void goneNpcsAreForgotten()
	{
		spec(VORKATH, "Me", "Dragon warhammer", 40);
		drains.remove(KEY);
		assertNull(drains.get(KEY));
	}

	@Test
	public void theStatsFileHasBossesAndMonsters() throws Exception
	{
		NpcStats stats = NpcStats.load();
		assertEquals("Abyssal demon", 135, stats.get(415, "Abyssal demon").defence);
		assertEquals(214, stats.get(VORKATH, "Vorkath").defence);
		assertEquals("an id the wiki does not list", 214, stats.get(8061, "Vorkath").defence);
		assertEquals("the quest version", 164, stats.get(8058, "Vorkath").defence);
		assertNull(stats.get(99999, "Unknown thing"));
	}

	@Test
	public void seercullLowersTheMagicLevelOnce()
	{
		spec(SIRE, "Me", "Seercull", 40);
		assertEquals(160, drains.get(KEY).getMagicCurrent());
		assertEquals("defence stays", 250, defence());
		spec(SIRE, "Me", "Seercull", 40);
		assertEquals(160, drains.get(KEY).getMagicCurrent());
		assertEquals("Seercull -40 magic defence", drains.get(KEY).summary());
	}

	@Test
	public void dorgeshuunCrossbowAndBarrelchestAnchor()
	{
		spec(VORKATH, "Me", "Dorgeshuun crossbow", 20);
		assertEquals(194, defence());
		spec(VORKATH, "Me", "Dorgeshuun crossbow", 20);
		assertEquals("only when not lowered yet", 194, defence());
		spec(VORKATH, "Me", "Barrelchest anchor", 47);
		assertEquals("10% of 47", 190, defence());
	}

	@Test
	public void drainedStatsComeBackOneLevelAMinute()
	{
		tick = 1000;
		spec(VORKATH, "Me", "Dragon warhammer", 40);
		assertEquals(150, defence());
		drains.restore(1099);
		assertEquals(150, defence());
		drains.restore(1100);
		assertEquals(151, defence());
		tick = 1150;
		spec(VORKATH, "Me", "Bandos godsword", 10);
		assertEquals(141, defence());
		drains.restore(1350);
		assertEquals("the timer keeps going from the first drain: +1 at 1200 and 1300", 143, defence());
	}

	@Test
	public void aFullyRestoredMonsterIsForgotten()
	{
		spec(SIRE, "Me", "Bandos godsword", 2);
		drains.restore(DefenceDrains.RESTORE_TICKS);
		assertEquals(249, defence());
		drains.restore(2 * DefenceDrains.RESTORE_TICKS);
		assertNull(drains.get(KEY));
	}

	@Test
	public void nexCannotGoBelow250Defence() throws Exception
	{
		DefenceDrains real = new DefenceDrains(NpcStats.load(), new RaidScaling());
		for (int i = 0; i < 3; i++)
		{
			real.hit(0, KEY, 11278, "Nex", "Me", "Dragon warhammer (spec)", 40, false);
		}
		assertEquals("260, then the lowest is 250", 250, real.get(KEY).getCurrent());
	}

	@Test
	public void raidStatsAreLoweredFromTheScaledDefence() throws Exception
	{
		RaidScaling raid = new RaidScaling();
		raid.update(RaidZone.COX, 5, true, 99, 0);
		DefenceDrains real = new DefenceDrains(NpcStats.load(), raid);
		real.hit(0, KEY, 7540, "Tekton", "Me", "Dragon warhammer (spec)", 40, false);
		assertEquals("Challenge Mode, 5 players: 287", 287, real.get(KEY).base);
		assertEquals(287 - 287 * 30 / 100, real.get(KEY).getCurrent());
	}

	@Test
	public void aWarhammerSpecThatMissesTektonStillTakesFivePercent()
	{
		drains.hit(tick, KEY, TEKTON, "Tekton", "Me", "Dragon warhammer (spec)", 0, true);
		assertEquals(190, defence());
		drains.hit(tick, KEY, TEKTON, "Tekton", "Me", "Elder maul (spec)", 0, true);
		assertEquals("only the warhammer", 190, defence());
	}

	@Test
	public void onlyTheFirstWarhammerSpecOnTektonSurelyHits()
	{
		assertEquals(true, DefenceDrains.warhammerSpecSurelyHits(tekton, "Dragon warhammer", null));
		assertEquals(false, DefenceDrains.warhammerSpecSurelyHits(tekton, "Elder maul", null));
		drains.hit(tick, KEY, TEKTON, "Tekton", "Me", "Dragon warhammer (spec)", 40, false);
		assertEquals(140, defence());
		assertEquals(false, DefenceDrains.warhammerSpecSurelyHits(tekton, "Dragon warhammer", drains.get(KEY)));
	}

	@Test
	public void eyeOfAyakLowersTheMagicDefenceBonusByItsDamage()
	{
		drains.hit(tick, KEY, SIRE, "Abyssal Sire", "Me", "Eye of ayak (spec)", 12, false);
		DefenceDrains.Target t = drains.get(KEY);
		assertEquals(8, t.getMagicBonusCurrent());
		assertEquals("Eye of ayak -12 magic defence", t.summary());
		assertEquals("(200 + 9) x (8 + 64) / (20 + 64) - 9", 170, t.magicDefenceLevel());
		drains.hit(tick, KEY, SIRE, "Abyssal Sire", "Me", "Eye of ayak (spec)", 30, false);
		assertEquals("not below 0", 0, t.getMagicBonusCurrent());
		assertEquals(250, t.getCurrent());
	}

	@Test
	public void magicDefenceCountsTheLevelAndTheBonus()
	{
		drains.hit(tick, KEY, SIRE, "Abyssal Sire", "Me", "Seercull (spec)", 41, false);
		DefenceDrains.Target t = drains.get(KEY);
		assertEquals(true, t.isMagicLowered());
		assertEquals(159, t.magicDefenceLevel());
		drains.hit(tick, KEY, SIRE, "Abyssal Sire", "Me", "Eye of ayak (spec)", 20, false);
		assertEquals("168 x 64 / 84 - 9", 119, t.magicDefenceLevel());
	}

	@Test
	public void eachRalosSpecHitThatDealsDamageTakesAnEighthOfTheMagicLevel()
	{
		drains.hit(tick, KEY, SIRE, "Abyssal Sire", "Me", "Tonalztics of ralos (spec)", 20, false);
		drains.hit(tick, KEY, SIRE, "Abyssal Sire", "Me", "Tonalztics of ralos (spec)", 0, false);
		assertEquals("200 / 8 once: the second hit dealt no damage", 225, defence());
		drains.hit(tick, KEY, SIRE, "Abyssal Sire", "Me", "Tonalztics of ralos (spec)", 15, false);
		assertEquals(200, defence());
		assertEquals("Tonalztics of ralos x2 -50", drains.get(KEY).summary());
	}

	@Test
	public void statiusWarhammerTakes75PercentOfTheCurrentDefence()
	{
		spec(VORKATH, "Me", "Statius's warhammer", 40);
		assertEquals("214 - 160", 54, defence());
		spec(VORKATH, "Me", "Statius's warhammer", 0);
		assertEquals("a miss takes nothing", 54, defence());
	}

	@Test
	public void aMonsterThatWalksOutOfViewKeepsItsDrainsForAMinute()
	{
		spec(VORKATH, "Me", "Dragon warhammer", 40);
		drains.outOfView(tick, KEY);
		drains.restore(tick + 50);
		drains.inView(KEY);
		drains.restore(tick + 150);
		assertEquals("came back: still lowered", 151, defence());
		drains.outOfView(tick + 150, KEY);
		drains.restore(tick + 251);
		assertNull("gone over a minute: forgotten", drains.get(KEY));
	}
}
