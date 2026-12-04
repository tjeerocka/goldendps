package com.goldendps.model;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.StringJoiner;

/**
 * The defence (and magic level) of monsters after special attacks that lower it (yours and your party's),
 * with the rules of the OSRS Wiki. Drained stats come back 1 level a minute; some bosses have a lowest defence;
 * raids scale the stats first. Not yet: monsters that restore faster.
 */
public class DefenceDrains
{
	/** One special attack that lowered the defence. */
	public static final class Drain
	{
		public final String player;
		public final String weapon;
		public final int amount;
		public final Stat stat;

		Drain(String player, String weapon, int amount, Stat stat)
		{
			this.player = player;
			this.weapon = weapon;
			this.amount = amount;
			this.stat = stat;
		}
	}

	/** What a special attack lowered. */
	public enum Stat
	{
		DEFENCE(""),
		/** Seercull, Accursed sceptre: the magic level blocks spells. */
		MAGIC_LEVEL(" magic defence"),
		/** Eye of ayak: the magic defence bonus. */
		MAGIC_BONUS(" magic defence");

		/** Behind the amount: "-30 magic defence". */
		public final String suffix;

		Stat(String suffix)
		{
			this.suffix = suffix;
		}

		public boolean isMagic()
		{
			return this != DEFENCE;
		}
	}

	/** One level of a monster: specs lower it, and it comes back 1 level a minute from the first drain. */
	static final class Level
	{
		final int base;
		/** Some bosses cannot go lower than this. */
		final int floor;
		int current;
		/** The tick the next level comes back is counted from; -1 while it is not lowered. */
		int restoreTick = -1;

		Level(int base, int floor)
		{
			this.base = base;
			this.floor = floor;
			current = base;
		}

		/** Lowers it by up to the amount, not below the floor; returns how much it went down. */
		int lower(int tick, int amount)
		{
			int drop = Math.max(0, Math.min(amount, current - floor));
			current -= drop;
			if (drop > 0 && restoreTick < 0)
			{
				restoreTick = tick;
			}
			return drop;
		}

		void restore(int tick)
		{
			while (restoreTick >= 0 && tick - restoreTick >= RESTORE_TICKS)
			{
				current++;
				restoreTick = current < base ? restoreTick + RESTORE_TICKS : -1;
			}
		}
	}

	/** The defence and magic of one monster, and the levels specs lower after the defence. */
	public static final class Target
	{
		public final String name;
		public final int base;
		public final int magicBase;
		public final int magicBonusBase;
		private final boolean demon;
		private final boolean tekton;
		private final Level defence;
		private final Level magic;
		/** Not shown: only the Bandos godsword and Barrelchest anchor lower them, before the magic level. */
		private final Level attack;
		private final Level strength;
		private final Level ranged;
		/** Bonuses do not come back over time like levels do. */
		private int magicBonusCurrent;
		private final List<Drain> drains = new ArrayList<>();

		Target(NpcStats.Npc npc)
		{
			name = npc.name;
			base = npc.defence;
			magicBase = npc.magicLevel;
			demon = npc.is("demon");
			tekton = npc.hasRule("tekton");
			defence = new Level(npc.defence, npc.defenceFloor());
			magic = new Level(npc.magicLevel, 0);
			attack = new Level(npc.attackLevel, 0);
			strength = new Level(npc.strengthLevel, 0);
			ranged = new Level(npc.rangedLevel, 0);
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

		public int getMagicBonusCurrent()
		{
			return magicBonusCurrent;
		}

		public boolean isMagicLowered()
		{
			return magic.current < magicBase || magicBonusCurrent < magicBonusBase;
		}

		private List<Level> levels()
		{
			return Arrays.asList(defence, magic, attack, strength, ranged);
		}

		/**
		 * The Bandos godsword takes its damage off the defence; when a level reaches 0, the rest goes on to
		 * strength, attack, magic and ranged (the OSRS Wiki DPS calculator's order). A floor stops it.
		 * @return how much the defence went down
		 */
		private int bandosGodsword(int tick, int damage)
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
		private int anchor(int tick, int amount)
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

		public List<Drain> getDrains()
		{
			return Collections.unmodifiableList(drains);
		}

		/** "DWH x2 -126, BGS -34, Seercull -30 magic defence": the drains per weapon and stat, in the order they first hit. */
		public String summary()
		{
			Map<String, int[]> perWeapon = new LinkedHashMap<>();
			for (Drain d : drains)
			{
				int[] countAndTotal = perWeapon.computeIfAbsent(shortName(d.weapon) + "|" + d.stat.suffix,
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

	private static final String SPEC = " (spec)";
	/** One minute. */
	static final int RESTORE_TICKS = 100;

	private final NpcStats stats;
	private final RaidScaling raid;
	private final Map<String, Target> byKey = new HashMap<>();
	/**
	 * Target key to the tick it walked out of view. Kept only a minute: after that the same key may be another
	 * NPC (a new instance, for example).
	 */
	private final Map<String, Integer> outOfView = new HashMap<>();
	static final int KEEP_OUT_OF_VIEW_TICKS = 100;

	public DefenceDrains(NpcStats stats, RaidScaling raid)
	{
		this.stats = stats;
		this.raid = raid;
	}

	/**
	 * A hit by you or a party member.
	 * @param source weapon or spell, "Dragon warhammer (spec)" for a spec
	 */
	public void hit(int tick, String targetKey, int npcId, String npcName, String player, String source, int damage,
		boolean miss)
	{
		if (source == null || !source.endsWith(SPEC))
		{
			return;
		}
		Target t = byKey.get(targetKey);
		if (t == null)
		{
			NpcStats.Npc npc = raid.apply(stats.get(npcId, npcName));
			if (npc == null)
			{
				return;
			}
			t = new Target(npc);
		}
		String weapon = source.substring(0, source.length() - SPEC.length());
		String w = weapon.toLowerCase(Locale.ROOT);
		int dealt = miss ? 0 : damage;
		int magicBefore = t.magic.current;
		int defenceDrain;
		if (w.startsWith("bandos godsword"))
		{
			defenceDrain = t.bandosGodsword(tick, dealt);
		}
		else if (w.startsWith("barrelchest anchor"))
		{
			// 10% of the damage; the wiki does not say how it rounds
			defenceDrain = t.anchor(tick, dealt / 10);
		}
		else
		{
			defenceDrain = t.defence.lower(tick, drain(weapon, t, dealt, miss));
			t.magic.lower(tick, magicDrain(weapon, t, dealt));
		}
		int magicDrain = magicBefore - t.magic.current;
		int magicBonusDrain = Math.min(t.magicBonusCurrent, magicBonusDrain(weapon, dealt));
		if (defenceDrain > 0)
		{
			t.drains.add(new Drain(player, weapon, defenceDrain, Stat.DEFENCE));
		}
		if (magicDrain > 0)
		{
			t.drains.add(new Drain(player, weapon, magicDrain, Stat.MAGIC_LEVEL));
		}
		if (magicBonusDrain > 0)
		{
			t.magicBonusCurrent -= magicBonusDrain;
			t.drains.add(new Drain(player, weapon, magicBonusDrain, Stat.MAGIC_BONUS));
		}
		if (!t.drains.isEmpty())
		{
			byKey.put(targetKey, t);
		}
	}

	/** Eye of ayak lowers the magic defence bonus by the damage, not below 0 (OSRS Wiki, Special attacks). */
	static int magicBonusDrain(String weapon, int damage)
	{
		return weapon.toLowerCase(Locale.ROOT).startsWith("eye of ayak") ? damage : 0;
	}

	/** How much Magic level this special attack takes away. */
	static int magicDrain(String weapon, Target t, int damage)
	{
		String w = weapon.toLowerCase(Locale.ROOT);
		if (w.startsWith("seercull"))
		{
			// only when the magic level is not lowered yet
			return t.magic.current >= t.magicBase ? damage : 0;
		}
		if (w.startsWith("accursed sceptre") && damage > 0)
		{
			// does not stack: at most 15% below the base in total
			return t.magic.current - (t.magicBase - t.magicBase * 15 / 100);
		}
		return 0;
	}

	/** The first Dragon warhammer spec on Tekton always hits (OSRS Wiki, Dragon warhammer). */
	public static boolean warhammerSpecSurelyHits(NpcStats.Npc npc, String weapon, Target lowered)
	{
		return npc.hasRule("tekton") && isWarhammer(weapon)
			&& (lowered == null || lowered.drains.stream().noneMatch(d -> isWarhammer(d.weapon)));
	}

	private static boolean isWarhammer(String weapon)
	{
		return weapon != null && weapon.toLowerCase(Locale.ROOT).startsWith("dragon warhammer");
	}

	/** How much defence this special attack takes away. */
	static int drain(String weapon, Target t, int damage, boolean miss)
	{
		String w = weapon.toLowerCase(Locale.ROOT);
		if (miss)
		{
			// a Dragon warhammer spec that misses Tekton still takes 5% (OSRS Wiki, Dragon warhammer)
			return t.tekton && isWarhammer(weapon) ? t.defence.current * 5 / 100 : 0;
		}
		if (w.startsWith("dragon warhammer"))
		{
			return t.defence.current * 30 / 100;
		}
		if (w.startsWith("statius's warhammer"))
		{
			// 75% of the current defence (OSRS Wiki, Statius's warhammer)
			return t.defence.current * 75 / 100;
		}
		if (w.startsWith("elder maul"))
		{
			return t.defence.current * 35 / 100;
		}
		if (w.startsWith("arclight"))
		{
			return t.base * (t.demon ? 10 : 5) / 100 + 1;
		}
		if (w.startsWith("emberlight"))
		{
			return t.base * (t.demon ? 15 : 5) / 100 + 1;
		}
		if (w.startsWith("accursed sceptre"))
		{
			// does not stack: at most 15% below the base in total
			return t.defence.current - (t.base - t.base * 15 / 100);
		}
		if (w.startsWith("bone dagger") || w.startsWith("dorgeshuun crossbow"))
		{
			// only when the defence is not lowered yet
			return t.defence.current >= t.base ? damage : 0;
		}
		if (w.startsWith("tonalztics of ralos"))
		{
			// each hit that deals damage takes 12.5% of the magic level (OSRS Wiki, Special attacks)
			return damage > 0 ? t.magic.current / 8 : 0;
		}
		return 0;
	}

	/** "DWH" and "BGS", the names players use; other weapons keep their own name. */
	public static String shortName(String weapon)
	{
		String w = weapon.toLowerCase(Locale.ROOT);
		if (w.startsWith("dragon warhammer"))
		{
			return "DWH";
		}
		if (w.startsWith("bandos godsword"))
		{
			return "BGS";
		}
		return weapon;
	}

	/** The lowered defence of this NPC, or null when no special attack lowered it. */
	public Target get(String targetKey)
	{
		return byKey.get(targetKey);
	}

	/**
	 * Every minute (100 ticks) a drained stat comes back 1 level; a monster with all stats back is forgotten.
	 * Call each game tick.
	 */
	public void restore(int tick)
	{
		for (Iterator<Map.Entry<String, Target>> it = byKey.entrySet().iterator(); it.hasNext(); )
		{
			Map.Entry<String, Target> entry = it.next();
			Target t = entry.getValue();
			t.levels().forEach(level -> level.restore(tick));
			boolean restored = t.levels().stream().allMatch(level -> level.current >= level.base)
				&& t.magicBonusCurrent >= t.magicBonusBase;
			Integer gone = outOfView.get(entry.getKey());
			if (restored || gone != null && tick - gone > KEEP_OUT_OF_VIEW_TICKS)
			{
				it.remove();
				outOfView.remove(entry.getKey());
			}
		}
	}

	/** The NPC walked out of view, alive: it keeps its drains for a while, as it may come back. */
	public void outOfView(int tick, String targetKey)
	{
		if (byKey.containsKey(targetKey))
		{
			outOfView.put(targetKey, tick);
		}
	}

	/** An NPC came into view with this key: if it is one that walked away, it is back. */
	public void inView(String targetKey)
	{
		outOfView.remove(targetKey);
	}

	/** The NPC died or is gone. */
	public void remove(String targetKey)
	{
		byKey.remove(targetKey);
		outOfView.remove(targetKey);
	}

	public void clear()
	{
		byKey.clear();
		outOfView.clear();
	}

	/** Every NPC with lowered defence, by target key. */
	public Map<String, Target> all()
	{
		return Collections.unmodifiableMap(byKey);
	}
}
