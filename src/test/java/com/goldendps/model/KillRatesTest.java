package com.goldendps.model;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import java.util.Collections;
import java.util.List;
import org.junit.Test;

public class KillRatesTest
{
	private static final double D = 0.01;

	/** A Vorkath kill from start to start + 60 s, hitting every 5 s. */
	private static void vorkath(FightTracker t, long start, String key)
	{
		for (long ms = start; ms < start + 60_000; ms += 5000)
		{
			t.playerHit(ms, "Me", PlayerKind.LOCAL, key, 1, "Vorkath", true, 50, false, null, false);
		}
		t.npcDied(start + 60_000, key, true);
	}

	@Test
	public void leavingAfterTheFirstRoomDoesNotGiveARaidPb()
	{
		FightTracker t = new FightTracker();
		t.startRaid(0, RaidZone.COX);
		t.playerHit(1000, "Me", PlayerKind.LOCAL, "1:1", 1, "Tekton", true, 50, false, null, false);
		t.npcDied(5000, "1:1", true);
		t.endRaid(9000, "Left the raid");
		Fight raid = t.getHistory().get(0);
		assertTrue(BossRecords.record(raid) == null);
		assertTrue(KillRates.of(t.getSessionFights(), 9000).stream().noneMatch(r -> r.kind == KillRates.Kind.RAID));
	}

	@Test
	public void killsPerHourFromTheFirstStartUntilNow()
	{
		FightTracker t = new FightTracker();
		vorkath(t, 0, "1:1");
		vorkath(t, 120_000, "1:2");
		vorkath(t, 240_000, "1:3");
		List<KillRates.Rate> rates = KillRates.of(t.getSessionFights(), 300_000);
		assertEquals(1, rates.size());
		KillRates.Rate r = rates.get(0);
		assertEquals(KillRates.Kind.BOSS, r.kind);
		assertEquals("Vorkath", r.name);
		assertEquals(3, r.kills);
		// 3 kills in 300 s = 36 per hour
		assertEquals(36.0, r.perHour, D);
		assertTrue(r.averageMs >= 55_000 && r.averageMs <= 60_000);
	}

	@Test
	public void theRateDropsWhileYouDoSomethingElse()
	{
		FightTracker t = new FightTracker();
		vorkath(t, 0, "1:1");
		assertEquals(60.0, KillRates.of(t.getSessionFights(), 60_000).get(0).perHour, D);
		assertEquals(1.0, KillRates.of(t.getSessionFights(), 3_600_000).get(0).perHour, D);
	}

	@Test
	public void raidsCountCompletionsAndTheirBossesCountAsKills()
	{
		FightTracker t = new FightTracker();
		for (int run = 0; run < 2; run++)
		{
			long start = run * 1_800_000L;
			t.startRaid(start, "Theatre of Blood");
			t.playerHit(start + 1000, "Me", PlayerKind.LOCAL, "1:" + run, 1, "Verzik Vitur", true,
				50, false, null, false);
			t.npcDied(start + 61_000, "1:" + run, true);
			t.endRaid(start + 900_000, "Left the raid");
		}
		Fight last = t.getHistory().get(0);
		List<KillRates.Rate> rates = KillRates.of(t.getSessionFights(), last.endMs);
		KillRates.Rate raid = rates.stream().filter(r -> r.kind == KillRates.Kind.RAID).findFirst().get();
		assertEquals(2, raid.kills);
		assertEquals("Theatre of Blood", raid.name);
		// 2 completions from the first raid start to the last hit of the second raid
		assertTrue("a raid ends with its last hit", last.endMs < 2_700_000);
		assertEquals(2 * 3_600_000.0 / (last.endMs - 1000), raid.perHour, D);
		assertEquals(2, rates.stream().filter(r -> r.kind == KillRates.Kind.BOSS).findFirst().get().kills);
	}

	@Test
	public void aNewSessionStartsFromZero()
	{
		FightTracker t = new FightTracker();
		vorkath(t, 0, "1:1");
		t.resetSession(70_000);
		assertTrue(KillRates.of(t.getSessionFights(), 80_000).isEmpty());
	}

	@Test
	public void monstersCountPerName()
	{
		FightTracker t = new FightTracker();
		t.playerHit(1000, "Me", PlayerKind.LOCAL, "1:1", 2, "Cow", false, 8, false, null, false);
		t.npcDied(4000, "1:1", false);
		t.playerHit(5000, "Me", PlayerKind.LOCAL, "1:2", 2, "Cow", false, 8, false, null, false);
		t.npcDied(9000, "1:2", false);
		t.playerHit(9000, "Me", PlayerKind.LOCAL, "1:3", 3, "Goblin", false, 5, false, null, false);
		t.endNow(12_000, "test");
		List<KillRates.Rate> rates = KillRates.of(t.getSessionFights(), 9000);
		KillRates.Rate cow = rates.get(0);
		assertEquals("Cow", cow.name);
		assertEquals(KillRates.Kind.MONSTER, cow.kind);
		assertEquals(2, cow.kills);
		// 2 cows in 8 s = 900 per hour
		assertEquals(900.0, cow.perHour, D);
		assertEquals("the goblin did not die", 1, rates.size());
	}

	@Test
	public void monstersThatRespawnAtTheSameIndexCountEveryKill()
	{
		FightTracker t = new FightTracker();
		for (int kill = 0; kill < 13; kill++)
		{
			long start = 1000 + kill * 30_000L;
			t.playerHit(start, "Me", PlayerKind.LOCAL, "1:7", 2, "Frost dragon", false, 50, false, null, false);
			t.playerHit(start + 12_000, "Me", PlayerKind.LOCAL, "1:7", 2, "Frost dragon", false, 50, false, null, false);
			t.npcDied(start + 12_000, "1:7", false);
		}
		// the fight is still running, like in the panel
		KillRates.Rate r = KillRates.of(Collections.singletonList(t.getCurrent()), 391_000).get(0);
		assertEquals(13, r.kills);
		assertEquals(12_000, r.averageMs);
		// 13 kills in 6.5 minutes
		assertEquals(120.0, r.perHour, D);
		assertEquals(13, FightReport.of(t.getCurrent(), false, 391_000).getKills());
	}

	@Test
	public void aLatePartyHitDoesNotStartANewMonster()
	{
		FightTracker t = new FightTracker();
		t.playerHit(1000, "Me", PlayerKind.LOCAL, "1:7", 2, "Frost dragon", false, 50, false, null, false);
		t.npcDied(5000, "1:7", false);
		t.playerHit(6000, "Friend", PlayerKind.PARTY, "1:7", 2, "Frost dragon", false, 50, false, null, false);
		TargetStats dragon = t.getCurrent().targets.get("1:7");
		assertTrue(dragon.died);
		assertEquals(1, dragon.killCount());
	}
}
