package com.goldendps.model;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Works out what made each of your hits: the weapon, a special attack or a spell you clicked.
 * Used for the damage breakdown per weapon, special attack and spell.
 * <ul>
 * <li>An attack animation saves the weapon you hold (or the spell you clicked just before).</li>
 * <li>Spec energy going down marks the next hits on your target (that tick and the one after, for claws)
 * as "(spec)".</li>
 * <li>Projectile hits use the weapon at launch. Other hits use the last attack or your current weapon.</li>
 * </ul>
 */
public class AttackSource
{
	public static final String UNARMED = "Unarmed";
	public static final String CANNON = "Dwarf multicannon";
	public static final String GHOSTLY_THRALL = "Ghostly thrall";
	public static final String SKELETAL_THRALL = "Skeletal thrall";
	public static final String ZOMBIFIED_THRALL = "Zombified thrall";
	/** A clicked spell counts for an attack that starts within this many ticks (you may walk first). */
	static final int SPELL_TICKS = 20;
	/** A hit belongs to the last attack when it lands within this many ticks. */
	static final int ATTACK_TICKS = 10;
	/** Spec hits land within this many ticks after the spec (dark bow, ballista). */
	static final int SPEC_TICKS = 6;

	private static final class Shot
	{
		final int target;
		final int fired;
		final int lands;
		final String source;

		Shot(int target, int fired, int lands, String source)
		{
			this.target = target;
			this.fired = fired;
			this.lands = lands;
			this.source = source;
		}
	}

	private final List<Shot> shots = new ArrayList<>();
	private String spell;
	private int spellTick = -1;
	private String lastAttack;
	private boolean lastAttackWasSpell;
	private int attackTick = -1;
	private String specWeapon;
	private int specTick = -1;
	private int specHitTick = -1;

	/** You clicked Cast with this spell on an NPC. */
	public void castClicked(int tick, String spellName)
	{
		spell = clean(spellName);
		spellTick = tick;
	}

	/**
	 * Your attack animation started.
	 * @param weapon the weapon you hold, or the spell you autocast with it
	 */
	public void attack(int tick, String weapon)
	{
		lastAttackWasSpell = spell != null && tick - spellTick <= SPELL_TICKS && tick >= spellTick;
		lastAttack = lastAttackWasSpell ? spell : weaponName(weapon);
		spell = null;
		attackTick = tick;
	}

	/**
	 * The spell you cast by clicking it: the one you just clicked, or the one of your last attack while you
	 * keep casting; null when you attack with your weapon (or autocast).
	 */
	public String clickedSpell(int tick)
	{
		if (spell != null && tick - spellTick <= SPELL_TICKS && tick >= spellTick)
		{
			return spell;
		}
		return lastAttackWasSpell && tick - attackTick <= ATTACK_TICKS ? lastAttack : null;
	}

	/** Remember the weapon before a switch or another attack replaces it. */
	public void fired(int target, int tick, int lands, String weapon)
	{
		String clicked = clickedSpell(tick);
		String source = clicked != null ? clicked : attackTick == tick ? lastAttack : weaponName(weapon);
		shots.add(new Shot(target, tick, lands, source));
	}

	public void expire(int tick)
	{
		shots.removeIf(s -> tick > s.lands + 1 || tick - s.fired > ATTACK_TICKS);
	}

	public void forget(int target)
	{
		shots.removeIf(s -> s.target == target);
	}

	public String sourceForHit(int target, int tick, String weapon, boolean onYourTarget)
	{
		for (int i = 0; i < shots.size(); i++)
		{
			Shot shot = shots.get(i);
			if (shot.target == target && Math.abs(shot.lands - tick) <= 1)
			{
				shots.remove(i);
				if (specTick >= 0 && Math.abs(specTick - shot.fired) <= 1 && specWeapon.equals(shot.source))
				{
					specHitTick = tick;
					return shot.source + " (spec)";
				}
				return shot.source;
			}
		}
		return sourceForHit(tick, weapon, onYourTarget);
	}

	/** Your spec energy went down. */
	public void specUsed(int tick, String weapon)
	{
		specWeapon = lastAttack != null && !lastAttackWasSpell && tick >= attackTick && tick - attackTick <= 1
			? lastAttack : weaponName(weapon);
		specTick = tick;
		specHitTick = -1;
	}

	/**
	 * The source of a hitsplat of yours that shows now.
	 * @param onYourTarget false for a hit on another NPC (your cannon, thrall or chinchompa splash): never the spec
	 */
	public String sourceForHit(int tick, String weaponNow, boolean onYourTarget)
	{
		if (specTick >= 0 && onYourTarget)
		{
			int since = tick - specTick;
			if (since >= 0 && since <= SPEC_TICKS && (specHitTick < 0 || tick <= specHitTick + 1))
			{
				if (specHitTick < 0)
				{
					specHitTick = tick;
				}
				return specWeapon + " (spec)";
			}
			if (since > SPEC_TICKS || specHitTick >= 0)
			{
				specTick = -1;
			}
		}
		if (lastAttack != null && tick - attackTick >= 0 && tick - attackTick <= ATTACK_TICKS)
		{
			return lastAttack;
		}
		return weaponName(weaponNow);
	}

	/**
	 * The source of a thrall's hits, by its spell ("Resurrect Greater Ghost" gives "Ghostly thrall"); each kind
	 * shows on its own line.
	 */
	public static String thrall(String spell)
	{
		String name = spell.toLowerCase(Locale.ROOT);
		if (name.contains("ghost"))
		{
			return GHOSTLY_THRALL;
		}
		return name.contains("skelet") ? SKELETAL_THRALL : ZOMBIFIED_THRALL;
	}

	/** Thralls fight on their own: their damage counts, but not for your accuracy. */
	public static boolean isThrall(String source)
	{
		return GHOSTLY_THRALL.equals(source) || SKELETAL_THRALL.equals(source) || ZOMBIFIED_THRALL.equals(source);
	}

	public void reset()
	{
		shots.clear();
		spell = null;
		spellTick = -1;
		lastAttack = null;
		attackTick = -1;
		specWeapon = null;
		specTick = -1;
		specHitTick = -1;
	}

	private static String weaponName(String weapon)
	{
		String name = clean(weapon);
		return name == null ? UNARMED : name;
	}

	/** "Ice Barrage -> Vorkath  (level-732)" gives "Ice Barrage". */
	static String clean(String text)
	{
		if (text == null)
		{
			return null;
		}
		int arrow = text.indexOf("->");
		String name = ChatText.plainSpaces(arrow >= 0 ? text.substring(0, arrow) : text).trim();
		return name.isEmpty() ? null : name;
	}
}
