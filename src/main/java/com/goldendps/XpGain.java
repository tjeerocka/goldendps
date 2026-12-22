package com.goldendps;

import net.runelite.api.Client;
import net.runelite.api.Skill;

/** Tells if you got XP in a skill this tick. Client thread only. */
class XpGain
{
	private final Client client;
	private final Skill skill;
	private int lastXp = Integer.MAX_VALUE;
	private boolean fakeDrop;

	XpGain(Client client, Skill skill)
	{
		this.client = client;
		this.skill = skill;
	}

	/** XP past 200M comes this way: the XP itself no longer goes up. */
	void fakeDrop(Skill dropSkill)
	{
		fakeDrop |= dropSkill == skill;
	}

	/** Call once, at the end of every tick. */
	boolean gainedThisTick()
	{
		int xp = client.getSkillExperience(skill);
		boolean gained = xp > lastXp || fakeDrop;
		lastXp = xp;
		fakeDrop = false;
		return gained;
	}

	void reset()
	{
		lastXp = Integer.MAX_VALUE;
		fakeDrop = false;
	}
}
