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
			damage <= 0, 0);
	}

	private int defence()
	{
		return drains.get(KEY).getCurrent();
	}

	@Test
	public void yamaChangesBonusesWithoutLosingSoulRend() throws Exception
	{
		NpcStats stats = NpcStats.load();
		NpcStats.Npc yama = stats.get(14176, "Yama");
		drains = new DefenceDrains(stats, new RaidScaling());
		drains.hit(1, KEY, 14176, "Yama", "Me", "Eye of ayak (spec)", 50, false, 0);
		drains.restore(2);
		DrainedNpc t = drains.get(KEY);
		t.updateMagicBonus(yama.yamaPhase(834, 2500, false).magic);
		assertEquals(-30, t.getMagicBonusCurrent());
		t.updateMagicBonus(yama.yamaPhase(834, 2500, true).magic);
		assertEquals(10, t.getMagicBonusCurrent());
		NpcStats.Npc last = yama.yamaPhase(833, 2500, null);
		t.updateMagicBonus(last.magic);
		assertEquals(31, t.getMagicBonusCurrent());
		assertEquals(225, last.defence);
		assertEquals(145, last.defenceFloor());
		assertEquals(108, last.withMagicBonus(31).slash);
		assertEquals(135, last.stab);
		assertEquals(449, last.crush);
		assertEquals(297, last.standard);
		assertEquals(0, yama.yamaPhase(-1, -1, null).magic);
		drains.remove(KEY);
		assertNull(drains.get(KEY));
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
		floored.hit(tick, KEY, 1, "Floored", "Me", "Bandos godsword (spec)", 500, false, 0);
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
		low.hit(tick, KEY, 1, "Low", "Me", "Barrelchest anchor (spec)", 300, false, 0);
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
		assertEquals(212, defence());
		spec(SIRE, "Me", "Accursed sceptre", 30);
		assertEquals(212, defence());
		assertEquals("magic 200 - 15%", 170, drains.get(KEY).getMagicCurrent());
		assertEquals("one defence and one magic drain", 2, drains.get(KEY).getDrains().size());
		assertEquals("Accursed sceptre -38, Accursed sceptre -30 magic defence", drains.get(KEY).summary());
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
		drains.hit(0, KEY, VORKATH, "Vorkath", "Me", "Dragon warhammer", 40, false, 0);
		drains.hit(0, KEY, VORKATH, "Vorkath", "Me", null, 40, false, 0);
		drains.hit(0, KEY, 99999, "Unknown thing", "Me", "Dragon warhammer (spec)", 40, false, 0);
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
		drains.restore(NpcStats.Recovery.NORMAL.ticks);
		assertEquals(249, defence());
		drains.restore(2 * NpcStats.Recovery.NORMAL.ticks);
		assertNull(drains.get(KEY));
	}

	@Test
	public void nexCannotGoBelow250Defence() throws Exception
	{
		DefenceDrains real = new DefenceDrains(NpcStats.load(), new RaidScaling());
		for (int i = 0; i < 3; i++)
		{
			real.hit(0, KEY, 11278, "Nex", "Me", "Dragon warhammer (spec)", 40, false, 0);
		}
		assertEquals("260, then the lowest is 250", 250, real.get(KEY).getCurrent());
	}

	@Test
	public void raidStatsAreLoweredFromTheScaledDefence() throws Exception
	{
		RaidScaling raid = new RaidScaling();
		raid.update(RaidZone.COX, 5, true, 99, 0);
		DefenceDrains real = new DefenceDrains(NpcStats.load(), raid);
		real.hit(0, KEY, 7540, "Tekton", "Me", "Dragon warhammer (spec)", 40, false, 0);
		assertEquals("Challenge Mode, 5 players: 287", 287, real.get(KEY).base);
		assertEquals(287 - 287 * 30 / 100, real.get(KEY).getCurrent());
	}

	@Test
	public void missedSpecialsStillDrainTekton()
	{
		drains.hit(tick, KEY, TEKTON, "Tekton", "Me", "Dragon warhammer (spec)", 0, true, 0);
		assertEquals(190, defence());
		drains.hit(tick, KEY, TEKTON, "Tekton", "Me", "Elder maul (spec)", 0, true, 0);
		assertEquals(181, defence());
		spec(TEKTON, "Me", "Bandos godsword", 0);
		assertEquals(171, defence());
	}

	@Test
	public void hammerAndMaulShareTheFirstGuaranteedHitOnTekton()
	{
		assertEquals(true, drains.tektonSpecSurelyHits(tekton, "Dragon warhammer", KEY));
		assertEquals(true, drains.tektonSpecSurelyHits(tekton, "Elder maul", KEY));
		drains.hit(tick, KEY, TEKTON, "Tekton", "Me", "Dragon warhammer (spec)", 40, false, 0);
		assertEquals(140, defence());
		assertEquals(false, drains.tektonSpecSurelyHits(tekton, "Dragon warhammer", KEY));
		assertEquals(false, drains.tektonSpecSurelyHits(tekton, "Elder maul", KEY));
		drains.restore(tick + 100000);
		assertEquals(null, drains.get(KEY));
		assertEquals(false, drains.tektonSpecSurelyHits(tekton, "Elder maul", KEY));
		drains.remove(KEY);
		assertEquals(true, drains.tektonSpecSurelyHits(tekton, "Elder maul", KEY));
	}

	@Test
	public void eyeOfAyakLowersTheMagicDefenceBonusByItsDamage()
	{
		drains.hit(tick, KEY, SIRE, "Abyssal Sire", "Me", "Eye of ayak (spec)", 12, false, 0);
		DrainedNpc t = drains.get(KEY);
		assertEquals(8, t.getMagicBonusCurrent());
		assertEquals("Eye of ayak -12 magic defence", t.summary());
		assertEquals("(200 + 9) x (8 + 64) / (20 + 64) - 9", 170, t.magicDefenceLevel());
		drains.hit(tick, KEY, SIRE, "Abyssal Sire", "Me", "Eye of ayak (spec)", 30, false, 0);
		assertEquals("not below 0", 0, t.getMagicBonusCurrent());
		assertEquals(250, t.getCurrent());
	}

	@Test
	public void magicDefenceCountsTheLevelAndTheBonus()
	{
		drains.hit(tick, KEY, SIRE, "Abyssal Sire", "Me", "Seercull (spec)", 41, false, 0);
		DrainedNpc t = drains.get(KEY);
		assertEquals(true, t.isMagicLowered());
		assertEquals(159, t.magicDefenceLevel());
		drains.hit(tick, KEY, SIRE, "Abyssal Sire", "Me", "Eye of ayak (spec)", 20, false, 0);
		assertEquals("168 x 64 / 84 - 9", 119, t.magicDefenceLevel());
	}

	@Test
	public void eachRalosSpecHitThatDealsDamageTakesAnEighthOfTheMagicLevel()
	{
		drains.hit(tick, KEY, SIRE, "Abyssal Sire", "Me", "Tonalztics of ralos (spec)", 20, false, 0);
		drains.hit(tick, KEY, SIRE, "Abyssal Sire", "Me", "Tonalztics of ralos (spec)", 0, false, 0);
		assertEquals("200 / 8 once: the second hit dealt no damage", 225, defence());
		drains.hit(tick, KEY, SIRE, "Abyssal Sire", "Me", "Tonalztics of ralos (spec)", 15, false, 0);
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

	@Test
	public void darklightUsesBaseLevelsAndMissesDoNothing()
	{
		spec(VORKATH, "Me", "Darklight", 0);
		assertNull(drains.get(KEY));
		spec(VORKATH, "Me", "Darklight", 10);
		spec(VORKATH, "Me", "Darklight", 10);
		assertEquals(192, defence());
	}

	@Test
	public void swordDrainsAffectLaterGodswordOverflow()
	{
		spec(SIRE, "Me", "Darklight", 10);
		assertEquals(224, defence());
		// 224 defence, 122 strength and 161 attack leave 3 damage for Magic.
		spec(SIRE, "Me", "Bandos godsword", 510);
		assertEquals(197, drains.get(KEY).getMagicCurrent());
	}

	@Test
	public void vulnerabilityRoundsRemainingDefenceAndDoesNotStack()
	{
		drains.spellDrain(0, KEY, VORKATH, "Vorkath", 0, "Me", "Vulnerability");
		assertEquals(192, defence());
		drains.spellDrain(1, KEY, VORKATH, "Vorkath", 0, "Me", "Vulnerability (tome)");
		assertEquals(192, defence());
		assertEquals(1, drains.get(KEY).getDrains().size());
		drains.restore(2200);
		assertNull(drains.get(KEY));
		drains.spellDrain(2201, KEY, VORKATH, "Vorkath", 0, "Me", "Vulnerability (tome)");
		assertEquals(181, defence());
	}

	@Test
	public void vulnerabilityRespectsImmunityAndExistingDrains() throws Exception
	{
		DefenceDrains real = new DefenceDrains(NpcStats.load(), new RaidScaling());
		real.spellDrain(0, KEY, 12223, "Vardorvis", 700, "Me", "Vulnerability (tome)");
		assertNull(real.get(KEY));
		spec(SIRE, "Me", "Bandos godsword", 1);
		drains.spellDrain(1, KEY, SIRE, "Abyssal Sire", 0, "Me", "Vulnerability");
		assertEquals(249, defence());
	}

	@Test
	public void araxxorKeepsDrainsAndRestoreTimerThroughEnrage() throws Exception
	{
		DefenceDrains real = new DefenceDrains(NpcStats.load(), new RaidScaling());
		real.hit(1, KEY, 13668, "Araxxor", "Me", "Bandos godsword (spec)", 40, false, 0);
		real.hit(2, KEY, 13668, "Araxxor", "Me", "Seercull (spec)", 10, false, 0);
		real.enrage(KEY, 13668);
		real.enrage(KEY, 13668);
		assertEquals(130, real.get(KEY).getCurrent());
		assertEquals(208, real.get(KEY).getMagicCurrent());
		assertEquals(241, real.currentStats(KEY, 13668, null, 0).rangedLevel);
		real.restore(101);
		assertEquals(131, real.get(KEY).getCurrent());
		real.remove(KEY);
		assertEquals(135, real.currentStats(KEY, 13668, null, 0).defence);
	}

	@Test
	public void wardensResetOnlyOnceAndKeepTheirFloor() throws Exception
	{
		DefenceDrains real = new DefenceDrains(NpcStats.load(), new RaidScaling());
		for (int id : new int[]{11761, 11762})
		{
			real.hit(1, KEY, id, null, "Me", "Bandos godsword (spec)", 20, false, 0);
			real.enrage(KEY, id);
			assertNull(real.get(KEY));
			assertEquals(180, real.currentStats(KEY, id, null, 0).defence);
			real.hit(2, KEY, id, null, "Me", "Bandos godsword (spec)", 70, false, 0);
			real.enrage(KEY, id);
			assertEquals(120, real.get(KEY).getCurrent());
			real.clear();
		}
	}

	@Test
	public void enrageWithoutDrainsExpiresOutOfView() throws Exception
	{
		DefenceDrains real = new DefenceDrains(NpcStats.load(), new RaidScaling());
		real.enrage(KEY, 13668);
		assertEquals(170, real.currentStats(KEY, 13668, null, 0).defence);
		real.outOfView(0, KEY);
		real.restore(DefenceDrains.KEEP_OUT_OF_VIEW_TICKS + 1);
		assertEquals(135, real.currentStats(KEY, 13668, null, 0).defence);
	}

	@Test
	public void spellDrainsRequireFullDefence()
	{
		String[] spells = {"Curse", "Curse (tome)", "Shadow Rush", "Shadow Burst", "Shadow Blitz"};
		int[] expected = {237, 231, 223, 223, 209};
		for (int i = 0; i < spells.length; i++)
		{
			drains.clear();
			drains.spellDrain(0, KEY, SIRE, null, 0, "Me", spells[i]);
			drains.spellDrain(1, KEY, SIRE, null, 0, "Me", "Vulnerability");
			assertEquals(spells[i], expected[i], defence());
		}
	}

	@Test
	public void shadowBarrageDoesNotStackAndLowersAllThreeLevels()
	{
		drains.spellDrain(0, KEY, SIRE, null, 0, "Me", "Shadow Barrage");
		drains.spellDrain(1, KEY, SIRE, null, 0, "Me", "Shadow Barrage");
		assertEquals(209, defence());
		assertEquals(1, drains.get(KEY).getDrains().size());
		// 209 defence + 114 strength + 151 attack.
		spec(SIRE, "Me", "Bandos godsword", 480);
		assertEquals(194, drains.get(KEY).getMagicCurrent());
	}

	@Test
	public void bossesRecoverAtTheirOwnRates() throws Exception
	{
		DefenceDrains real = new DefenceDrains(NpcStats.load(), new RaidScaling());
		for (int[] boss : new int[][]{{9416, 5}, {9425, 5}, {2215, 10}, {7540, 15}, {11789, 20}, {11278, 50}, {415, 100}})
		{
			int interval = boss[1];
			real.hit(3, KEY, boss[0], null, "Me", "Bandos godsword (spec)", 3, false, 0);
			int start = real.get(KEY).base;
			real.restore(3 + interval - 1);
			assertEquals(start - 3, real.get(KEY).getCurrent());
			real.restore(3 + interval);
			assertEquals(start - 2, real.get(KEY).getCurrent());
			real.restore(3 + 3 * interval);
			assertNull(real.get(KEY));
		}
	}

	@Test
	public void doomStopsAtSixtyAndCorpUsesDamageBeforeHalving() throws Exception
	{
		DefenceDrains real = new DefenceDrains(NpcStats.load(), new RaidScaling());
		real.hit(0, KEY, 14707, null, "Me", "Bandos godsword (spec)", 55, false, 0);
		assertEquals(60, real.get(KEY).getCurrent());
		real.clear();
		real.hit(0, KEY, 319, null, "Me", "Bandos godsword (spec)", 20, false, 0);
		assertEquals(real.get(KEY).base - 40, real.get(KEY).getCurrent());
	}

	@Test
	public void vorkathRecoversSlowlyFirstThenFast() throws Exception
	{
		DefenceDrains real = new DefenceDrains(NpcStats.load(), new RaidScaling());
		real.hit(0, KEY, 8059, null, "Me", "Dragon warhammer (spec)", 30, false, 0);
		int drained = real.get(KEY).getCurrent();
		real.restore(99);
		assertEquals("the timer of his sleep runs first", drained, real.get(KEY).getCurrent());
		real.restore(100);
		assertEquals(drained + 1, real.get(KEY).getCurrent());
		real.restore(110);
		assertEquals("then a level every 5 ticks", drained + 3, real.get(KEY).getCurrent());
	}

	@Test
	public void slayerMonstersRecoverAtTheirOwnRates() throws Exception
	{
		NpcStats stats = NpcStats.load();
		assertEquals(5, stats.recovery("Gargoyle").ticks);
		assertEquals(20, stats.recovery("Black demon").ticks);
		assertEquals(100, stats.recovery("Abyssal demon").ticks);
	}

	@Test
	public void mazeResetsOnlySotetsegDefence() throws Exception
	{
		NpcStats stats = NpcStats.load();
		assertEquals(150, stats.get(10865, null).defence);
		assertEquals(100, stats.get(10868, null).defenceFloor());
		DefenceDrains real = new DefenceDrains(stats, new RaidScaling());
		real.hit(0, KEY, 8388, null, "Me", "Bandos godsword (spec)", 40, false, 0);
		real.hit(0, KEY, 8388, null, "Me", "Seercull (spec)", 20, false, 0);
		real.hit(0, "bloat", 8359, null, "Me", "Bandos godsword (spec)", 40, false, 0);
		real.sotetsegMaze();
		assertEquals(200, real.get(KEY).getCurrent());
		assertEquals(230, real.get(KEY).getMagicCurrent());
		assertEquals(1, real.get(KEY).getDrains().size());
		assertEquals(real.get("bloat").base - 40, real.get("bloat").getCurrent());
		real.restoreDefence("bloat");
		real.restore(1);
		assertNull(real.get("bloat"));
	}

	@Test
	public void divingPausesZulrahRecovery() throws Exception
	{
		DefenceDrains real = new DefenceDrains(NpcStats.load(), new RaidScaling());
		real.hit(5, KEY, 2042, null, "Me", "Bandos godsword (spec)", 30, false, 0);
		real.zulrahDive(KEY, 7, true);
		for (int tick = 7; tick < 12; tick++)
		{
			real.restore(tick);
		}
		real.zulrahDive(KEY, 12, false);
		real.restore(14);
		assertEquals(270, real.get(KEY).getCurrent());
		real.restore(15);
		assertEquals(271, real.get(KEY).getCurrent());
	}
}
