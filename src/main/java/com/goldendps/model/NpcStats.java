package com.goldendps.model;

import java.io.IOException;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * The defensive stats of monsters, from npc_stats.tsv (made from the OSRS Wiki). The wiki lists one NPC id
 * per monster version, the game has more, so an unknown id is looked up by the name. The stats some bosses change
 * to during the fight are in npc_phases.tsv, and how fast monsters get drained levels back in npc_recovery.tsv.
 */
public class NpcStats
{
	/** How fast a monster gets drained levels back. */
	public static final class Recovery
	{
		/** Most monsters, like players: a level a minute. */
		public static final Recovery NORMAL = new Recovery(100, 100);

		/** Ticks for each level after the first. */
		public final int ticks;
		/** Ticks from the first drain until the first level comes back. */
		public final int firstTicks;

		Recovery(int ticks, int firstTicks)
		{
			this.ticks = ticks;
			this.firstTicks = firstTicks;
		}
	}

	/** One monster. */
	public static final class Npc
	{
		/** Phase names of npc_phases.tsv (the wiki calculator's). */
		public static final String ENRAGED = "Enraged";
		private static final String YAMA_LAST_THIRD = "Phase 3";
		private static final String YAMA_TANK_USES_MAGIC = "Tank using magic";
		private static final String YAMA_TANK_USES_OTHER = "Tank not using magic";

		public final String name;
		public final int defence;
		public final int magicLevel;
		/** Magic attack bonus; the Twisted bow uses it. */
		public final int magicAttack;
		/** Defence bonuses: stab, slash, crush, magic, ranged light, standard, heavy. */
		public final int stab;
		public final int slash;
		public final int crush;
		public final int magic;
		public final int light;
		public final int standard;
		public final int heavy;
		/** "demon", "dragon", "undead"... */
		private final Set<String> attributes;
		/** "fire", "water", "earth" or "air": elemental spells of it hit more often and harder; or null. */
		public final String weakElement;
		/** How much better, in percent. */
		public final int weaknessPercent;
		/** Own rules: "always-hit", "magic-uses-defence", "defence-floor:120", raid scaling... */
		private final Set<String> rules;
		/** The Tombs of Amascut raid level: it makes the defence roll bigger. 0 outside ToA. */
		public final int toaLevel;
		/** Levels some specs lower after the defence (Bandos godsword, Barrelchest anchor). */
		public final int attackLevel;
		public final int strengthLevel;
		public final int rangedLevel;

		private final int maxHp;
		private final int endDefence;
		/** Its stats in other phases of the fight, by phase name. */
		private final Map<String, Npc> phases;

		Npc(String[] cells)
		{
			name = cells[1];
			maxHp = cells.length > 19 ? Integer.parseInt(cells[19]) : 0;
			endDefence = cells.length > 20 && !cells[20].isEmpty() ? Integer.parseInt(cells[20]) : -1;
			defence = Integer.parseInt(cells[2]);
			magicLevel = Integer.parseInt(cells[3]);
			magicAttack = Integer.parseInt(cells[4]);
			stab = Integer.parseInt(cells[5]);
			slash = Integer.parseInt(cells[6]);
			crush = Integer.parseInt(cells[7]);
			magic = Integer.parseInt(cells[8]);
			light = Integer.parseInt(cells[9]);
			standard = Integer.parseInt(cells[10]);
			heavy = Integer.parseInt(cells[11]);
			attributes = new HashSet<>(Arrays.asList(cells[12].split(",")));
			String[] weakness = cells[13].split(":");
			weakElement = weakness.length == 2 ? weakness[0] : null;
			weaknessPercent = weakness.length == 2 ? Integer.parseInt(weakness[1]) : 0;
			rules = new HashSet<>(Arrays.asList(cells[14].split(",")));
			toaLevel = 0;
			attackLevel = Integer.parseInt(cells[16]);
			strengthLevel = Integer.parseInt(cells[17]);
			rangedLevel = Integer.parseInt(cells[18]);
			phases = new HashMap<>();
		}

		/** A copy with the stats a raid gives it. */
		Npc(Npc from, int defence, int magicLevel, int toaLevel)
		{
			this(from, defence, magicLevel, from.magic, toaLevel);
		}

		private Npc(Npc from, int defence, int magicLevel, int magic, int toaLevel)
		{
			name = from.name;
			maxHp = from.maxHp;
			endDefence = from.endDefence;
			this.defence = defence;
			this.magicLevel = magicLevel;
			magicAttack = from.magicAttack;
			stab = from.stab;
			slash = from.slash;
			crush = from.crush;
			this.magic = magic;
			light = from.light;
			standard = from.standard;
			heavy = from.heavy;
			attributes = from.attributes;
			weakElement = from.weakElement;
			weaknessPercent = from.weaknessPercent;
			rules = from.rules;
			this.toaLevel = toaLevel;
			attackLevel = from.attackLevel;
			strengthLevel = from.strengthLevel;
			rangedLevel = from.rangedLevel;
			phases = from.phases;
		}

		/** A copy whose magic defence bonus a special attack lowered (Eye of ayak). */
		public Npc withMagicBonus(int magic)
		{
			return magic == this.magic ? this : new Npc(this, defence, magicLevel, magic, toaLevel);
		}

		/** Its stats in this phase of the fight, or null when it has no such phase. */
		public Npc phase(String name)
		{
			return phases.get(name);
		}

		/** Yama's stats at this health, while the tank attacks with magic or not (null: not known). */
		public Npc yamaPhase(int ratio, int scale, Boolean tankUsesMagic)
		{
			String phase;
			if (scale > 0 && ratio >= 0 && 3 * ratio <= scale)
			{
				// the health bar only shows it roughly
				phase = YAMA_LAST_THIRD;
			}
			else if (tankUsesMagic != null)
			{
				phase = tankUsesMagic ? YAMA_TANK_USES_MAGIC : YAMA_TANK_USES_OTHER;
			}
			else
			{
				return this;
			}
			return phases.getOrDefault(phase, this);
		}

		/** The highest magic defence bonus it has in any phase: specs cannot lower the bonus by more. */
		int highestMagicBonus()
		{
			int highest = magic;
			for (Npc phase : phases.values())
			{
				highest = Math.max(highest, phase.magic);
			}
			return highest;
		}

		/** How well demonbane works on it, in percent (wiki calculator BaseCalc.demonbaneVulnerability). */
		public int demonbaneVulnerability()
		{
			return ruleNumber("demonbane", 100);
		}

		public boolean is(String attribute)
		{
			return attributes.contains(attribute);
		}

		/** Vardorvis loses defence with HP, independently of special attacks. */
		public int defenceAtHealth(int hp, int baseHp, int ratio, int scale)
		{
			if (endDefence < 0)
			{
				return defence;
			}
			if (baseHp == maxHp && hp >= 0 && hp <= maxHp)
			{
				ratio = hp;
				scale = maxHp;
			}
			if (scale <= 0 || ratio < 0 || ratio > scale)
			{
				return defence;
			}
			return endDefence + (defence - endDefence) * ratio / scale;
		}

		public boolean hasRule(String rule)
		{
			return rules.contains(rule);
		}

		/** The lowest defence that special attacks can lower it to; most monsters go down to 0. */
		public int defenceFloor()
		{
			if (hasRule("no-defence-drain"))
			{
				return defence;
			}
			int percent = ruleNumber("defence-floor-percent", -1);
			return percent >= 0 ? defence * percent / 100 : ruleNumber("defence-floor", 0);
		}

		/** The number of a rule like "defence-floor:120", or the default when it does not have the rule. */
		private int ruleNumber(String rule, int otherwise)
		{
			for (String r : rules)
			{
				if (r.startsWith(rule + ":"))
				{
					return Integer.parseInt(r.substring(rule.length() + 1));
				}
			}
			return otherwise;
		}
	}

	private final Map<Integer, Npc> awakened = new HashMap<>();
	private final Map<Integer, Npc> byNpcId = new HashMap<>();
	private final Map<String, Npc> byName = new HashMap<>();
	private final Map<String, Recovery> recoveryByName = new HashMap<>();

	/** @param lines the lines of npc_stats.tsv; no phases, and every monster recovers at the normal rate */
	public NpcStats(List<String> lines)
	{
		this(lines, Collections.emptyList(), Collections.emptyList());
	}

	/**
	 * @param lines         the lines of npc_stats.tsv
	 * @param phaseLines    the lines of npc_phases.tsv
	 * @param recoveryLines the lines of npc_recovery.tsv
	 */
	public NpcStats(List<String> lines, List<String> phaseLines, List<String> recoveryLines)
	{
		for (String[] cells : DataFile.rows(recoveryLines))
		{
			int ticks = Integer.parseInt(cells[1]);
			int firstTicks = cells.length > 2 ? Integer.parseInt(cells[2]) : ticks;
			recoveryByName.put(cells[0], new Recovery(ticks, firstTicks));
		}
		for (String[] cells : DataFile.rows(lines))
		{
			Npc npc = new Npc(cells);
			if (cells.length > 21 && Boolean.parseBoolean(cells[21]))
			{
				awakened.put(Integer.parseInt(cells[0]), npc);
				continue;
			}
			byNpcId.put(Integer.parseInt(cells[0]), npc);
			if ("1".equals(cells[15]))
			{
				byName.put(npc.name.toLowerCase(Locale.ROOT), npc);
			}
		}
		for (String[] cells : DataFile.rows(phaseLines))
		{
			String[] stats = Arrays.copyOfRange(cells, 1, cells.length);
			byNpcId.get(Integer.parseInt(stats[0])).phases.put(cells[0], new Npc(stats));
		}
	}

	/** The monsters of npc_stats.tsv, npc_phases.tsv and npc_recovery.tsv, which ship inside the plugin. */
	public static NpcStats load() throws IOException
	{
		return new NpcStats(DataFile.lines("npc_stats.tsv"), DataFile.lines("npc_phases.tsv"),
			DataFile.lines("npc_recovery.tsv"));
	}

	/** How fast the monster with this name gets drained levels back. */
	public Recovery recovery(String name)
	{
		return recoveryByName.getOrDefault(name, Recovery.NORMAL);
	}

	/** Awakened DT2 bosses share their normal NPC id. Only use a matching boss health bar. */
	public Npc get(int npcId, String name, int baseHp)
	{
		Npc boss = awakened.get(npcId);
		return boss != null && boss.maxHp == baseHp ? boss : get(npcId, name);
	}

	/** The monster with this NPC id, else with this name; or null. */
	public Npc get(int npcId, String name)
	{
		Npc npc = byNpcId.get(npcId);
		if (npc == null && name != null)
		{
			npc = byName.get(name.toLowerCase(Locale.ROOT));
		}
		return npc;
	}
}
