package com.goldendps.model;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import org.junit.Test;

public class NpcStatsTest
{
	@Test
	public void bossesHaveTheirPhasesFromTheDataFile() throws Exception
	{
		NpcStats stats = NpcStats.load();
		NpcStats.Npc araxxor = stats.get(13668, null).phase(NpcStats.Npc.ENRAGED);
		assertEquals(170, araxxor.defence);
		assertEquals(218, araxxor.magicLevel);
		assertEquals(241, araxxor.rangedLevel);
		for (int chargingWarden : new int[]{11763, 11764})
		{
			NpcStats.Npc warden = stats.get(chargingWarden, null).phase(NpcStats.Npc.ENRAGED);
			assertEquals(180, warden.defence);
			assertEquals(120, warden.defenceFloor());
		}
		assertNull(stats.get(11753, null).phase(NpcStats.Npc.ENRAGED));
		assertNull(stats.get(415, null).phase(NpcStats.Npc.ENRAGED));
	}

	@Test
	public void demonbaneWorksDifferentlyOnSomeDemons() throws Exception
	{
		NpcStats stats = NpcStats.load();
		assertEquals(120, stats.get(14176, null).demonbaneVulnerability());
		assertEquals(120, stats.get(14176, null).yamaPhase(0, 30, null).demonbaneVulnerability());
		assertEquals(115, stats.get(-1, "Ice demon").demonbaneVulnerability());
		assertEquals(70, stats.get(-1, "Duke Sucellus").demonbaneVulnerability());
		assertEquals(100, stats.get(415, null).demonbaneVulnerability());
	}

	@Test
	public void defenceFloorsComeFromTheRules() throws Exception
	{
		NpcStats stats = NpcStats.load();
		assertEquals(145, stats.get(14176, null).defenceFloor());
		assertEquals(102, stats.get(16684, null).defenceFloor());
		assertEquals(0, stats.get(415, null).defenceFloor());
	}
}
