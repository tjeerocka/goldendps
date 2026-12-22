package com.goldendps.model;

import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Set;
import java.util.Locale;
import java.util.Map;

/**
 * The defence (and magic level) of monsters after special attacks that lower it (yours and your party's),
 * with the rules of the OSRS Wiki. Drained stats come back at each monster's own rate (npc_recovery.tsv); some
 * bosses have a lowest defence; raids scale the stats first.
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

	private static final String SPEC = " (spec)";
	private final NpcStats stats;
	private final RaidScaling raid;
	private final Map<String, NpcStats.Npc> enraged = new HashMap<>();
	private final Set<String> hammerUsed = new HashSet<>();
	private final Map<String, DrainedNpc> byKey = new HashMap<>();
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
	 * @param baseHp the full HP on the boss health bar when it shows this NPC, else 0
	 */
	public void hit(int tick, String targetKey, int npcId, String npcName, String player, String source, int damage,
		boolean miss, int baseHp)
	{
		if (source == null || !source.endsWith(SPEC))
		{
			return;
		}
		DrainedNpc t = target(targetKey, npcId, npcName, baseHp);
		if (t == null)
		{
			return;
		}
		String weapon = source.substring(0, source.length() - SPEC.length());
		String w = weapon.toLowerCase(Locale.ROOT);
		if (t.tekton && isHammerOrMaul(weapon))
		{
			hammerUsed.add(targetKey);
		}
		int dealt = miss ? 0 : damage;
		int magicBefore = t.magic.current;
		int defenceDrain;
		if (w.startsWith("bandos godsword"))
		{
			// Tekton loses ten Defence on a miss. Corp halves the splat after the drain.
			if (miss && t.tekton)
			{
				defenceDrain = t.defence.lower(tick, 10);
			}
			else
			{
				defenceDrain = t.bandosGodsword(tick, "Corporeal Beast".equals(t.name) ? dealt * 2 : dealt);
			}
		}
		else if (w.startsWith("darklight") || w.startsWith("arclight") || w.startsWith("emberlight"))
		{
			// Attack and Strength matter when a later BGS hit reaches Magic.
			int percent = t.demon ? (w.startsWith("emberlight") ? 15 : 10) : 5;
			defenceDrain = 0;
			if (!miss)
			{
				t.attack.lower(tick, t.attack.base * percent / 100 + 1);
				t.strength.lower(tick, t.strength.base * percent / 100 + 1);
				defenceDrain = t.defence.lower(tick, t.base * percent / 100 + 1);
			}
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
		int magicBonusDrain = Math.min(t.maxBonus - t.bonusReduction, magicBonusDrain(weapon, dealt));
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
			t.bonusReduction += magicBonusDrain;
			t.updateMagicBonus(t.magicBonusBase);
			t.drains.add(new Drain(player, weapon, magicBonusDrain, Stat.MAGIC_BONUS));
		}
		if (!t.drains.isEmpty())
		{
			byKey.put(targetKey, t);
		}
	}

	public NpcStats.Npc currentStats(String key, int npcId, String name, int baseHp)
	{
		NpcStats.Npc phase = enraged.get(key);
		return phase != null ? phase : raid.apply(stats.get(npcId, name, baseHp));
	}

	/** Gives the monster its enraged stats, if it has them. The transition can play several animations. */
	public void enrage(String key, int npcId)
	{
		NpcStats.Npc normal = stats.get(npcId, null);
		NpcStats.Npc phase = normal == null ? null : raid.apply(normal.phase(NpcStats.Npc.ENRAGED));
		if (phase == null || enraged.containsKey(key))
		{
			return;
		}
		enraged.put(key, phase);
		DrainedNpc old = byKey.get(key);
		if (phase.hasRule("drains-reset"))
		{
			byKey.remove(key);
		}
		else if (old != null)
		{
			DrainedNpc next = newTarget(phase);
			next.defence.carryFrom(old.defence);
			next.magic.carryFrom(old.magic);
			next.attack.carryFrom(old.attack);
			next.strength.carryFrom(old.strength);
			next.ranged.carryFrom(old.ranged);
			next.bonusReduction = old.bonusReduction;
			next.updateMagicBonus(phase.magic);
			next.drains.addAll(old.drains);
			byKey.put(key, next);
		}
	}

	private DrainedNpc target(String key, int npcId, String name, int baseHp)
	{
		DrainedNpc existing = byKey.get(key);
		if (existing != null)
		{
			return existing;
		}
		NpcStats.Npc npc = currentStats(key, npcId, name, baseHp);
		return npc == null || npc.hasRule("no-stat-drain") ? null : newTarget(npc);
	}

	private DrainedNpc newTarget(NpcStats.Npc npc)
	{
		return new DrainedNpc(npc, stats.recovery(npc.name));
	}

	/** Accept only known spell names, including when a party member reports the cast. */
	public void spellDrain(int tick, String key, int npcId, String name, int baseHp, String player, String spell)
	{
		if (spell == null)
		{
			return;
		}
		int perThousand;
		boolean shadow = false;
		switch (spell)
		{
			case "Shadow Rush":
			case "Shadow Burst":
				shadow = true;
				perThousand = 110;
				break;
			case "Shadow Blitz":
			case "Shadow Barrage":
				shadow = true;
				perThousand = 165;
				break;
			case "Curse":
				perThousand = 50;
				break;
			case "Curse (tome)":
				perThousand = 75;
				break;
			case "Vulnerability":
				perThousand = 100;
				break;
			case "Vulnerability (tome)":
				perThousand = 150;
				break;
			default:
				return;
		}
		DrainedNpc t = target(key, npcId, name, baseHp);
		if (t == null)
		{
			return;
		}
		int drop;
		if (shadow)
		{
			t.attack.shadow(tick, perThousand);
			t.strength.shadow(tick, perThousand);
			drop = t.defence.shadow(tick, perThousand);
		}
		else
		{
			if (t.defence.current != t.base)
			{
				return;
			}
			// The Wiki calculator rounds remaining Defence down for Vulnerability.
			drop = t.defence.lower(tick, t.base - t.base * (1000 - perThousand) / 1000);
		}
		if (drop > 0)
		{
			t.drains.add(new Drain(player, spell.replace(" (tome)", ""), drop, Stat.DEFENCE));
			byKey.put(key, t);
		}
	}

	/** Eye of ayak lowers the magic defence bonus by the damage, not below 0 (OSRS Wiki, Special attacks). */
	static int magicBonusDrain(String weapon, int damage)
	{
		return weapon.toLowerCase(Locale.ROOT).startsWith("eye of ayak") ? damage : 0;
	}

	/** How much Magic level this special attack takes away. */
	static int magicDrain(String weapon, DrainedNpc t, int damage)
	{
		String w = weapon.toLowerCase(Locale.ROOT);
		if (w.startsWith("seercull"))
		{
			// only when the magic level is not lowered yet
			return t.magic.current >= t.magicBase ? damage : 0;
		}
		if (w.startsWith("accursed sceptre") && damage > 0)
		{
			// The Wiki calculator rounds the remaining 85% down.
			return t.magic.current - t.magicBase * 17 / 20;
		}
		return 0;
	}

	/** The first Dragon warhammer or Elder maul special on Tekton always lands. */
	public boolean tektonSpecSurelyHits(NpcStats.Npc npc, String weapon, String key)
	{
		return npc.hasRule("tekton") && isHammerOrMaul(weapon)
			&& !hammerUsed.contains(key);
	}

	private static boolean isHammerOrMaul(String weapon)
	{
		String name = weapon == null ? "" : weapon.toLowerCase(Locale.ROOT);
		return name.startsWith("dragon warhammer") || name.startsWith("elder maul");
	}

	/** How much defence this special attack takes away. */
	static int drain(String weapon, DrainedNpc t, int damage, boolean miss)
	{
		String w = weapon.toLowerCase(Locale.ROOT);
		if (miss)
		{
			// A missed hammer or maul special still takes 5% on Tekton.
			return t.tekton && isHammerOrMaul(weapon) ? t.defence.current * 5 / 100 : 0;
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
		if (w.startsWith("accursed sceptre"))
		{
			// The Wiki calculator rounds the remaining 85% down.
			return t.defence.current - t.base * 17 / 20;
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

	/** Bloat stomps, Sotetseg mazes and Vasa's crystals restore Defence without undoing unrelated drains. */
	public void restoreDefence(String key)
	{
		DrainedNpc t = byKey.get(key);
		if (t != null)
		{
			t.defence.current = t.base;
			t.defence.restoreTick = -1;
			t.drains.removeIf(d -> d.stat == Stat.DEFENCE);
		}
	}

	public void sotetsegMaze()
	{
		byKey.forEach((key, target) ->
		{
			if ("Sotetseg".equals(target.name))
			{
				restoreDefence(key);
			}
		});
	}

	public void zulrahDive(String key, int tick, boolean diving)
	{
		DrainedNpc t = byKey.get(key);
		if (t != null && "Zulrah".equals(t.name))
		{
			t.diveTick = diving ? tick : -1;
		}
	}

	/** The lowered defence of this NPC, or null when no special attack lowered it. */
	public DrainedNpc get(String targetKey)
	{
		return byKey.get(targetKey);
	}

	/**
	 * Recover drained levels at the monster's rate and forget fully restored targets.
	 * Call each game tick.
	 */
	public void restore(int tick)
	{
		for (Iterator<Map.Entry<String, DrainedNpc>> it = byKey.entrySet().iterator(); it.hasNext(); )
		{
			Map.Entry<String, DrainedNpc> entry = it.next();
			DrainedNpc t = entry.getValue();
			// Pause recovery underwater. Limit the pause if the emerge animation was missed.
			if (t.diveTick >= 0 && tick - t.diveTick < 10)
			{
				for (DrainedNpc.Level level : t.levels())
				{
					if (level.restoreTick >= 0)
					{
						level.restoreTick++;
					}
				}
			}
			else
			{
				t.levels().forEach(level -> level.restore(tick));
			}
			boolean restored = t.levels().stream().allMatch(level -> level.current >= level.base)
				&& t.bonusReduction == 0;
			if (restored)
			{
				it.remove();
				if (!enraged.containsKey(entry.getKey()) && !hammerUsed.contains(entry.getKey()))
				{
					outOfView.remove(entry.getKey());
				}
			}
		}
		outOfView.entrySet().removeIf(entry ->
		{
			if (tick - entry.getValue() <= KEEP_OUT_OF_VIEW_TICKS)
			{
				return false;
			}
			hammerUsed.remove(entry.getKey());
			enraged.remove(entry.getKey());
			byKey.remove(entry.getKey());
			return true;
		});
	}

	/** The NPC walked out of view, alive: it keeps its drains for a while, as it may come back. */
	public void outOfView(int tick, String targetKey)
	{
		if (byKey.containsKey(targetKey) || enraged.containsKey(targetKey) || hammerUsed.contains(targetKey))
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
		hammerUsed.remove(targetKey);
		enraged.remove(targetKey);
		byKey.remove(targetKey);
		outOfView.remove(targetKey);
	}

	public void clear()
	{
		hammerUsed.clear();
		enraged.clear();
		byKey.clear();
		outOfView.clear();
	}

	/** Every NPC with lowered defence, by target key. */
	public Map<String, DrainedNpc> all()
	{
		return Collections.unmodifiableMap(byKey);
	}
}
