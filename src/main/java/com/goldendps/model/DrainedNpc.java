package com.goldendps.model;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.StringJoiner;

/**
 * A monster whose stats special attacks or spells lowered: its levels, how they come back, and who lowered them.
 */
public final class DrainedNpc
{
	/** One level of a monster: specs lower it, and recovery starts with the first drain. */
	static final class Level
	{
		final int base;
		/** Some bosses cannot go lower than this. */
		final int floor;
		final NpcStats.Recovery recovery;
		int current;
		/** The tick the next level comes back is counted from; -1 while it is not lowered. */
		int restoreTick = -1;

		Level(int base, int floor, NpcStats.Recovery recovery)
		{
			this.base = base;
			this.floor = floor;
			this.recovery = recovery;
			current = base;
		}

		/** Lowers it by up to the amount, not below the floor; returns how much it went down. */
		int lower(int tick, int amount)
		{
			int drop = Math.max(0, Math.min(amount, current - floor));
			current -= drop;
			if (drop > 0 && restoreTick < 0)
			{
				// counted so the first level comes back after firstTicks, the next ones every ticks
				restoreTick = tick + recovery.firstTicks - recovery.ticks;
			}
			return drop;
		}

		int shadow(int tick, int perThousand)
		{
			// Shadow ancient sceptre boosts the 10% or 15% drain by 10%. Each stat is independent.
			return current == base ? lower(tick, base * perThousand / 1000) : 0;
		}

		void carryFrom(Level previous)
		{
			current = base - (previous.base - previous.current);
			restoreTick = previous.restoreTick;
		}

		void restore(int tick)
		{
			while (restoreTick >= 0 && tick - restoreTick >= recovery.ticks)
			{
				current++;
				restoreTick = current < base ? restoreTick + recovery.ticks : -1;
			}
		}
	}

	public final String name;
	public final int base;
	public final int magicBase;
	int magicBonusBase;
	final boolean demon;
	final boolean tekton;
	int diveTick = -1;
	final Level defence;
	final Level magic;
	/** Not shown: only the Bandos godsword and Barrelchest anchor lower them, before the magic level. */
	final Level attack;
	final Level strength;
	final Level ranged;
	/** Bonuses do not come back over time like levels do. */
	int magicBonusCurrent;
	int bonusReduction;
	final int maxBonus;
	final List<DefenceDrains.Drain> drains = new ArrayList<>();

	DrainedNpc(NpcStats.Npc npc, NpcStats.Recovery recovery)
	{
		name = npc.name;
		base = npc.defence;
		magicBase = npc.magicLevel;
		demon = npc.is("demon");
		tekton = npc.hasRule("tekton");
		defence = new Level(npc.defence, npc.defenceFloor(), recovery);
		magic = new Level(npc.magicLevel, 0, recovery);
		attack = new Level(npc.attackLevel, 0, recovery);
		strength = new Level(npc.strengthLevel, 0, recovery);
		ranged = new Level(npc.rangedLevel, 0, recovery);
		maxBonus = npc.highestMagicBonus();
		magicBonusBase = npc.magic;
		magicBonusCurrent = npc.magic;
	}

	public int getCurrent()
	{
		return defence.current;
	}

	/** The magic level blocks spells, so a lower one helps your magic hit chance. */
	public int getMagicCurrent()
	{
		return magic.current;
	}

	/** Eye of Ayak's reduction persists when Yama changes stance, even from a negative bonus. */
	public void updateMagicBonus(int bonus)
	{
		magicBonusBase = bonus;
		magicBonusCurrent = bonus <= 0 ? bonus : Math.max(0, bonus - bonusReduction);
	}

	public int getMagicBonusCurrent()
	{
		return magicBonusCurrent;
	}

	public boolean isMagicLowered()
	{
		return magic.current < magicBase || magicBonusCurrent < magicBonusBase;
	}

	List<Level> levels()
	{
		return Arrays.asList(defence, magic, attack, strength, ranged);
	}

	/**
	 * The Bandos godsword takes its damage off the defence; when a level reaches 0, the rest goes on to
	 * strength, attack, magic and ranged (the OSRS Wiki DPS calculator's order). A floor stops it.
	 * @return how much the defence went down
	 */
	int bandosGodsword(int tick, int damage)
	{
		int left = damage;
		int defenceDrop = 0;
		for (Level level : Arrays.asList(defence, strength, attack, magic, ranged))
		{
			int start = level.current;
			int drop = level.lower(tick, left);
			defenceDrop = level == defence ? drop : defenceDrop;
			left -= start;
			if (level.current > 0 || left <= 0)
			{
				break;
			}
		}
		return defenceDrop;
	}

	/**
	 * The Barrelchest anchor lowers one level: the first of defence, attack, ranged and magic that is above 1
	 * (Mod Ash on the OSRS Wiki).
	 * @return how much the defence went down
	 */
	int anchor(int tick, int amount)
	{
		for (Level level : Arrays.asList(defence, attack, ranged, magic))
		{
			if (level.current > 1)
			{
				int drop = level.lower(tick, amount);
				return level == defence ? drop : 0;
			}
		}
		return 0;
	}

	/**
	 * The magic defence as a magic level, so it reads like the defence: the game blocks spells with
	 * (magic level + 9) x (magic defence bonus + 64), so a lowered bonus (Eye of ayak) counts as the magic
	 * level that blocks as well with the full bonus.
	 */
	public int magicDefenceLevel()
	{
		int fullBonus = magicBonusBase + 64;
		if (fullBonus <= 0)
		{
			return magic.current;
		}
		return Math.max(0, (magic.current + 9) * (magicBonusCurrent + 64) / fullBonus - 9);
	}

	public List<DefenceDrains.Drain> getDrains()
	{
		return Collections.unmodifiableList(drains);
	}

	/**
	 * "DWH x2 -126, BGS -34, Seercull -30 magic defence": the drains per weapon and stat, in the order they first
	 * hit.
	 */
	public String summary()
	{
		Map<String, int[]> perWeapon = new LinkedHashMap<>();
		for (DefenceDrains.Drain d : drains)
		{
			int[] countAndTotal = perWeapon.computeIfAbsent(DefenceDrains.shortName(d.weapon) + "|" + d.stat.suffix,
				k -> new int[2]);
			countAndTotal[0]++;
			countAndTotal[1] += d.amount;
		}
		StringJoiner out = new StringJoiner(", ");
		perWeapon.forEach((weaponAndSuffix, countAndTotal) ->
		{
			String[] parts = weaponAndSuffix.split("\\|", -1);
			out.add(parts[0] + (countAndTotal[0] > 1 ? " x" + countAndTotal[0] : "") + " -" + countAndTotal[1]
				+ parts[1]);
		});
		return out.toString();
	}
}
