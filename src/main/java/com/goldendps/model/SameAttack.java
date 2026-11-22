package com.goldendps.model;

import java.util.Objects;

/**
 * Hitsplats from one weapon on one target in the same tick come from one attack: a scythe hits a big
 * monster up to 3 times per swing. Accuracy counts the attack once.
 */
public class SameAttack
{
	private int tick = Integer.MIN_VALUE;
	private String targetKey;
	private String source;

	/** True if this hitsplat belongs to the attack of the hitsplat before. */
	public boolean belongsToLastAttack(int tick, String targetKey, String source)
	{
		boolean same = tick == this.tick && targetKey.equals(this.targetKey) && Objects.equals(source, this.source);
		this.tick = tick;
		this.targetKey = targetKey;
		this.source = source;
		return same;
	}
}
