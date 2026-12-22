package com.goldendps.model;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import org.junit.BeforeClass;
import org.junit.Test;

public class RaidScalingTest
{
	private static NpcStats npcs;

	@BeforeClass
	public static void load() throws Exception
	{
		npcs = NpcStats.load();
	}

	private static NpcStats.Npc cox(String name, int partySize, boolean challengeMode)
	{
		RaidScaling raid = new RaidScaling();
		raid.update(RaidZone.COX, partySize, challengeMode, 99, 0);
		return raid.apply(npcs.get(-1, name));
	}

	@Test
	public void monkeyRoomUsesTheInvocationLevel()
	{
		RaidScaling raid = new RaidScaling();
		raid.update(RaidZone.TOA, 2, false, 99, 300);
		for (int id : new int[]{11781, 11709, 11712, 11711, 11714, 11715, 11718, 11710, 11713, 11717, 11716})
		{
			assertEquals("Baboon " + id, 300, raid.apply(npcs.get(id, null)).toaLevel);
		}
	}

	@Test
	public void ocellusFinalPhaseHasAFixedFloor()
	{
		assertEquals(150, npcs.get(16677, "Ocellus").defenceFloor());
	}

	@Test
	public void olmMageHandHalvesTheScaledDefenceOnce()
	{
		RaidScaling raid = new RaidScaling();
		NpcStats.Npc hand = npcs.get(7553, "Great Olm (Right claw)");
		raid.update(RaidZone.COX, 1, false, 99, 0);
		assertEquals(87, raid.apply(hand).magicLevel);
		raid.update(RaidZone.COX, 3, true, 99, 0);
		assertEquals(267, raid.apply(hand).defence);
		assertEquals(133, raid.apply(hand).magicLevel);
	}

	@Test
	public void tektonInChallengeModeLikeTheCalculator()
	{
		// the OSRS Wiki DPS calculator's own test values
		assertEquals(246, cox("Tekton", 1, true).defence);
		assertEquals(248, cox("Tekton", 2, true).defence);
		assertEquals(250, cox("Tekton", 3, true).defence);
		assertEquals(284, cox("Tekton", 4, true).defence);
		assertEquals(287, cox("Tekton", 5, true).defence);
		assertEquals("magic is a defence stat for Tekton", 287, cox("Tekton", 5, true).magicLevel);
	}

	@Test
	public void soloWith99HitpointsChangesNothingInTheChambers() throws Exception
	{
		RaidScaling raid = new RaidScaling();
		raid.update(RaidZone.COX, 1, false, 99, 0);
		int checked = 0;
		try (BufferedReader reader = new BufferedReader(new InputStreamReader(
			NpcStats.class.getResourceAsStream("/com/goldendps/npc_stats.tsv"), StandardCharsets.UTF_8)))
		{
			for (String line; (line = reader.readLine()) != null; )
			{
				String[] cells = line.split("\t", -1);
				NpcStats.Npc npc = line.startsWith("#") ? null : npcs.get(Integer.parseInt(cells[0]), cells[1]);
				if (npc != null && npc.is("xerician"))
				{
					NpcStats.Npc scaled = raid.apply(npc);
					assertEquals(npc.name, npc.defence, scaled.defence);
					assertEquals(npc.name, npc.magicLevel, scaled.magicLevel);
					checked++;
				}
			}
		}
		assertEquals("all Chambers monsters", true, checked > 10);
	}

	@Test
	public void chambersMonstersAreFoundByTheirGameIds()
	{
		// the game names differ from the wiki names, so only the id finds them
		assertEquals(true, npcs.get(7553, "Great Olm (Right claw)").hasRule("olm-mage-hand"));
		assertEquals(150, npcs.get(7554, "Great Olm").defence);
		assertEquals(true, npcs.get(7555, "Great Olm (Left claw)").is("xerician"));
		assertEquals(true, npcs.get(7544, "Tekton (enraged)").hasRule("tekton"));
		assertEquals(100, npcs.get(7570, "Guardian").defence);
		assertEquals(210, npcs.get(7574, "Lizardman shaman").defence);
	}

	@Test
	public void outsideRaidsNothingChanges()
	{
		NpcStats.Npc tekton = npcs.get(-1, "Tekton");
		assertSame(tekton, new RaidScaling().apply(tekton));
	}

	@Test
	public void theTombsMakeTheDefenceRollBigger()
	{
		RaidScaling raid = new RaidScaling();
		raid.update(RaidZone.TOA, 1, false, 99, 300);
		NpcStats.Npc zebak = npcs.get(-1, "Zebak");
		NpcStats.Npc scaled = raid.apply(zebak);
		assertEquals(zebak.defence, scaled.defence);
		long normal = HitChance.defenceRoll(WeaponStyles.Type.STAB, zebak, zebak.defence, zebak.magicLevel);
		assertEquals(normal * 550 / 250, HitChance.defenceRoll(WeaponStyles.Type.STAB, scaled, zebak.defence,
			zebak.magicLevel));
	}

	@Test
	public void someBossesHaveALowestDefence()
	{
		assertEquals(250, npcs.get(-1, "Nex").defenceFloor());
		NpcStats.Npc vardorvis = npcs.get(-1, "Vardorvis");
		assertEquals("cannot be lowered", vardorvis.defence, vardorvis.defenceFloor());
		assertEquals(0, npcs.get(-1, "Vorkath").defenceFloor());
	}

	@Test
	public void sharedBossIdsDefaultToPostQuestUnlessMaxHpMatchesAwakened()
	{
		assertEquals(275, npcs.get(12191, null, 485).defence);
		assertEquals(45, npcs.get(-1, "Duke Sucellus").slash);
		assertEquals(316, npcs.get(12191, null, 1697).defence);
		assertEquals(160, npcs.get(12214, null, 0).magicLevel);
		assertEquals(280, npcs.get(12214, null, 2700).magicLevel);
		assertEquals(250, npcs.get(12204, null, 900).defence);
		assertEquals(300, npcs.get(12204, null, 2700).defence);
		assertEquals(200, npcs.get(12206, null, 2700).defence);
	}

	@Test
	public void vardorvisUsesExactHpThenRatioThenFullHealth()
	{
		NpcStats.Npc normal = npcs.get(12223, null);
		assertEquals(215, normal.defenceAtHealth(0, 0, -1, 0));
		assertEquals(180, normal.defenceAtHealth(0, 0, 5, 10));
		assertEquals(179, normal.defenceAtHealth(349, 700, 5, 10));
		assertEquals(145, normal.defenceAtHealth(0, 700, 1, 10));
		NpcStats.Npc awakened = npcs.get(12223, null, 1400);
		assertEquals(268, awakened.defenceFloor());
		assertEquals(224, awakened.defenceAtHealth(700, 1400, -1, 0));
		assertEquals(155, npcs.get(12224, null).defenceAtHealth(250, 500, -1, 0));
	}

	@Test
	public void awakenedDukeIsImmuneToStatDrains()
	{
		DefenceDrains drains = new DefenceDrains(npcs, new RaidScaling());
		drains.hit(1, "duke", 12191, "Duke Sucellus", "Me", "Bandos godsword (spec)", 20, false, 1697);
		org.junit.Assert.assertNull(drains.get("duke"));
		drains.hit(2, "duke", 12191, "Duke Sucellus", "Me", "Bandos godsword (spec)", 20, false, 485);
		assertEquals(255, drains.get("duke").getCurrent());
	}
}
