package com.goldendps.model;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * Your cannon's and thrall's hits look like your own hits, so this remembers when each of their attacks lands on
 * a monster: a hit of yours on that monster at that moment is theirs. Client thread only.
 */
public class LandingHits
{
	/** An attack and its hitsplat can be a tick apart. */
	static final int TICKS_EARLY_OR_LATE = 1;

	/** Target key to the ticks the attacks land on it. */
	private final Map<String, List<Integer>> landing = new HashMap<>();

	/** An attack on this monster lands at this tick. */
	public void lands(String targetKey, int landTick)
	{
		landing.computeIfAbsent(targetKey, k -> new ArrayList<>()).add(landTick);
	}

	/** A hit of yours on this monster now: true when it is one of these attacks (each counts once). */
	public boolean isLanding(String targetKey, int tick)
	{
		List<Integer> ticks = landing.get(targetKey);
		if (ticks == null)
		{
			return false;
		}
		boolean found = false;
		for (Iterator<Integer> it = ticks.iterator(); it.hasNext(); )
		{
			int land = it.next();
			if (land < tick - TICKS_EARLY_OR_LATE)
			{
				// missed its hitsplat, for example when the monster died first
				it.remove();
			}
			else if (!found && land <= tick + TICKS_EARLY_OR_LATE)
			{
				it.remove();
				found = true;
			}
		}
		if (ticks.isEmpty())
		{
			landing.remove(targetKey);
		}
		return found;
	}

	public void clear()
	{
		landing.clear();
	}
}
