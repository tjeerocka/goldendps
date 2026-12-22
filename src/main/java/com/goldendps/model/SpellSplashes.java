package com.goldendps.model;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * A spell that misses shows a splash on the monster instead of a hitsplat. A splash is yours when it is on a
 * monster you cast at shortly before, and your hitsplat of that cast has not come.
 */
public class SpellSplashes
{
	/** Fallback matching window. The failed-spell graphic does not identify the caster. */
	public static final int LANDS_WITHIN_TICKS = 5;

	/** Your casts that have not landed or splashed yet, oldest first. */
	private final List<Cast> casts = new ArrayList<>();

	// ProjectileMoved repeats, so count each competing caster only once per target.
	private final Map<String, Map<Integer, Integer>> contestedUntil = new HashMap<>();

	public void otherSpell(String key, int caster, int untilTick)
	{
		contestedUntil.computeIfAbsent(key, k -> new HashMap<>()).merge(caster, untilTick, Math::max);
	}

	public void expire(int tick)
	{
		casts.removeIf(c -> tick - c.tick > LANDS_WITHIN_TICKS);
		contestedUntil.values().removeIf(casters ->
		{
			casters.values().removeIf(until -> until < tick);
			return casters.isEmpty();
		});
	}

	private static final class Cast
	{
		final int tick;
		final String targetKey;
		/** It is known to have missed: a splash on the monster is yours, whoever else casts. */
		boolean missed;

		Cast(int tick, String targetKey)
		{
			this.tick = tick;
			this.targetKey = targetKey;
		}
	}

	/** @param targetKeys the monster you cast at, and the ones around it for a burst or barrage */
	public void cast(int tick, Collection<String> targetKeys)
	{
		for (String key : targetKeys)
		{
			casts.add(new Cast(tick, key));
		}
	}

	/**
	 * The end of the tick you cast a burst or barrage.
	 * @param dealtDamage it hit at least one monster
	 */
	public void areaCastDone(int tick, boolean dealtDamage)
	{
		for (Cast cast : casts)
		{
			cast.missed |= cast.tick == tick && !dealtDamage;
		}
	}

	/** Your spell of this tick at the monster has a projectile, which tells its misses by itself. */
	public void forgetCast(int tick, String targetKey)
	{
		casts.removeIf(c -> c.tick == tick && c.targetKey.equals(targetKey));
	}

	/** A hitsplat of yours came on the monster: your oldest cast at it landed. */
	public void landed(int tick, String targetKey)
	{
		takeOldest(tick, targetKey);
	}

	/**
	 * Splashes showed on the monster: true when one of them is the miss of a cast of yours.
	 * @param graphics how many splashes started on it this tick
	 */
	public boolean splashed(int tick, String targetKey, int graphics)
	{
		if (casts.removeIf(c -> c.missed && c.targetKey.equals(targetKey)))
		{
			return true;
		}
		Map<Integer, Integer> others = contestedUntil.get(targetKey);
		// If there is a graphic for every competing caster plus ours, count one miss.
		return graphics == 1 + (others == null ? 0 : others.size()) && takeOldest(tick, targetKey);
	}

	/** A new NPC can reuse this index before the old cast window expires. */
	public void forget(String targetKey)
	{
		casts.removeIf(c -> c.targetKey.equals(targetKey));
		contestedUntil.remove(targetKey);
	}

	public void clear()
	{
		casts.clear();
		contestedUntil.clear();
	}

	private boolean takeOldest(int tick, String targetKey)
	{
		casts.removeIf(c -> tick - c.tick > LANDS_WITHIN_TICKS);
		for (Iterator<Cast> it = casts.iterator(); it.hasNext(); )
		{
			if (it.next().targetKey.equals(targetKey))
			{
				it.remove();
				return true;
			}
		}
		return false;
	}
}
