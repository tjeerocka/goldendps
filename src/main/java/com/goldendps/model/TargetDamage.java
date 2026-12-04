package com.goldendps.model;

/** One player's damage on one target. */
public class TargetDamage
{
	public long damage;
	public int hits;
	public int misses;
	public int biggestHit;
	/** The last attack missed so far; another hitsplat of it can still make it a hit. */
	private transient boolean lastAttackMissed;

	public void add(int amount, boolean miss)
	{
		add(amount, miss, false);
	}

	/**
	 * @param sameAttack another hitsplat of the attack before: a scythe hits a big monster up to 3 times in one
	 *                   swing, which is one attack for accuracy
	 */
	public void add(int amount, boolean miss, boolean sameAttack)
	{
		boolean hit = !miss && amount > 0;
		if (!sameAttack)
		{
			countAttack(hit);
		}
		else if (hit && lastAttackMissed)
		{
			misses--;
			countAttack(true);
		}
		if (hit)
		{
			damage += amount;
			biggestHit = Math.max(biggestHit, amount);
		}
	}

	/** Damage that is not one of your attacks (your thrall): not counted for accuracy or biggest hit. */
	public void addPassiveDamage(int amount)
	{
		damage += Math.max(0, amount);
	}

	private void countAttack(boolean hit)
	{
		if (hit)
		{
			hits++;
		}
		else
		{
			misses++;
		}
		lastAttackMissed = !hit;
	}

	public void merge(TargetDamage o)
	{
		damage += o.damage;
		hits += o.hits;
		misses += o.misses;
		biggestHit = Math.max(biggestHit, o.biggestHit);
	}

	public TargetDamage copy()
	{
		TargetDamage c = new TargetDamage();
		c.merge(this);
		return c;
	}
}
