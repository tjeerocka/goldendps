package com.goldendps;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import com.goldendps.model.SameAttack;
import com.google.gson.Gson;
import org.junit.Test;

public class PartyMessageTest
{
	@Test
	public void impossibleAmountsRejectTheEntireTick()
	{
		GoldenDpsUpdate u = new GoldenDpsUpdate();
		GoldenDpsUpdate.Hit hit = new GoldenDpsUpdate.Hit();
		u.hits.add(hit);
		hit.amount = Integer.MAX_VALUE;
		assertFalse(u.validAmounts());
		hit.amount = -1;
		assertFalse(u.validAmounts());
		hit.amount = 40;
		hit.miss = true;
		assertFalse(u.validAmounts());
		hit.miss = false;
		assertTrue(u.validAmounts());
		u.foodOverheal = -1;
		assertFalse(u.validAmounts());
	}

	@Test
	public void messageSurvivesJson()
	{
		GoldenDpsUpdate u = new GoldenDpsUpdate();
		assertTrue(u.isEmpty());
		u.world = 302;
		u.name = "Zezima";
		u.hits.add(new GoldenDpsUpdate.Hit(1234, 8061, "Vorkath", 47, false, true, new net.runelite.api.coords.WorldPoint(2272, 4065, 0)));
		u.hits.add(new GoldenDpsUpdate.Hit(1234, 8061, "Vorkath", 0, true, true, null));
		u.food = 20;
		u.setMemberId(99);
		assertFalse(u.isEmpty());

		Gson gson = new Gson();
		String json = gson.toJson(u);
		assertFalse("member id is set by the party server, not sent", json.contains("memberId"));
		assertTrue("short field names on the wire", json.contains("\"h\":[") && json.contains("\"a\":47"));

		GoldenDpsUpdate back = gson.fromJson(json, GoldenDpsUpdate.class);
		assertEquals(302, back.world);
		assertEquals("Zezima", back.name);
		assertEquals(2, back.hits.size());
		assertEquals(47, back.hits.get(0).amount);
		assertTrue(back.hits.get(1).miss);
		assertTrue(back.hits.get(0).boss);
		assertEquals(20, back.food);
		assertEquals(2272, back.hits.get(0).x);
		assertEquals(4065, back.hits.get(0).y);
	}

	@Test
	public void targetKeyUsesWorldAndIndex()
	{
		assertEquals("302:1234", com.goldendps.model.TargetMatcher.key(302, 1234));
	}

	@Test
	public void bossesByIdAndName()
	{
		Bosses b = new Bosses();
		assertTrue(b.isBoss(net.runelite.api.gameval.NpcID.VORKATH, "Vorkath"));
		assertTrue(b.isBoss(-1, "Duke Sucellus"));
		assertFalse(b.isBoss(-1, "Goblin"));
		assertFalse(b.isBoss(-1, null));
	}

	@Test
	public void textFromOtherClientsIsCheckedBeforeItIsShown()
	{
		assertEquals("Vorkath", PartyUpdates.fromParty("<col=ffff00>Vorkath</col>", 64));
		assertEquals("Kurt Yoghurt", PartyUpdates.fromParty("Kurt\u00A0Yoghurt", 12));
		assertNull("longer than a RuneScape name", PartyUpdates.fromParty("Thirteen char", 12));
		assertNull(PartyUpdates.fromParty(null, 12));
		assertNull(PartyUpdates.fromParty(new String(new char[100_000]).replace('\0', 'x'), 64));
	}

	@Test
	public void twoMissesOfASpellInOneUpdateAreTwoCasts()
	{
		SameAttack theirAttacks = new SameAttack();
		assertFalse(PartyUpdates.isSameAttack(theirAttacks, "302:5", "Fire Wave"));
		assertFalse(PartyUpdates.isSameAttack(theirAttacks, "302:5", "Fire Wave"));
	}

	@Test
	public void aScytheSwingInOneUpdateIsOneAttack()
	{
		SameAttack theirAttacks = new SameAttack();
		assertFalse(PartyUpdates.isSameAttack(theirAttacks, "302:5", "Scythe of vitur"));
		assertTrue(PartyUpdates.isSameAttack(theirAttacks, "302:5", "Scythe of vitur"));
	}

	@Test
	public void spellDrainsDoNotAddAttacksToOldOrNewUpdates()
	{
		Gson gson = new Gson();
		GoldenDpsUpdate old = gson.fromJson("{\"v\":3,\"h\":[]}", GoldenDpsUpdate.class);
		assertTrue(old.isEmpty());
		assertNull(old.spellDrains);
		GoldenDpsUpdate.Hit drain = new GoldenDpsUpdate.Hit();
		drain.source = "Vulnerability (tome)";
		old.spellDrains = java.util.Collections.singletonList(drain);
		assertFalse(old.isEmpty());
		GoldenDpsUpdate back = gson.fromJson(gson.toJson(old), GoldenDpsUpdate.class);
		assertTrue(back.hits.isEmpty());
		assertEquals("Vulnerability (tome)", back.spellDrains.get(0).source);
	}
}
