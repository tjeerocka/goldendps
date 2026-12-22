package com.goldendps;

import com.goldendps.model.SpellSplashes;
import com.goldendps.model.TargetMatcher;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.runelite.api.Actor;
import net.runelite.api.ActorSpotAnim;
import net.runelite.api.Client;
import net.runelite.api.NPC;
import net.runelite.api.Player;
import net.runelite.api.Projectile;
import net.runelite.api.Skill;
import net.runelite.api.WorldView;
import net.runelite.api.coords.WorldArea;
import net.runelite.api.gameval.AnimationID;
import net.runelite.api.gameval.SpotanimID;

/**
 * A spell that misses shows a splash on the monster instead of a hitsplat. This finds the misses of your spells,
 * also when others cast at the same monster. The game does not say whose splash it is, but your damage gives
 * Hitpoints XP on the tick you cast: a spell of yours without it splashed. When a burst or barrage hit only some of
 * its monsters, the splash itself is needed: it is yours when nobody else can have made it, see
 * {@link SpellSplashes}. Client thread only.
 */
class YourSplashes
{
	/** Burst and barrage: they hit the monsters next to the target too. */
	static final int AREA_SPELL_ANIMATION = AnimationID.ZAROS_VERTICAL_CASTING;
	/** The game casts a spell without a target within this many ticks after the click. */
	private static final int UTILITY_SPELL_TICKS = 2;

	private final Client client;
	private final SpellSplashes splashes = new SpellSplashes();
	/** An older splash can still show when another graphic changes: each one counts once. */
	private final Map<ActorSpotAnim, Integer> splashStarts = new WeakHashMap<>();
	/** New splashes per monster. The game sends them when the spell is cast, not when it lands. */
	private final Map<NPC, Integer> splashesThisTick = new LinkedHashMap<>();
	private final List<FlyingSpell> flyingSpells = new ArrayList<>();
	/** The damage spell you cast this tick, or null. */
	private FlyingSpell castThisTick;
	private int areaCastTick = -1;
	private int utilitySpellTick = -UTILITY_SPELL_TICKS - 1;
	private final XpGain hitpointsXp;
	private final XpGain magicXp;

	/** A spell of yours, until its hitsplat comes or it turns out to be a miss. */
	private static final class FlyingSpell
	{
		final NPC target;
		/** Null when only its projectile is known. */
		final String name;
		final int castTick;
		final int firstLandTick;
		final int lastLandTick;
		boolean hits;

		FlyingSpell(NPC target, String name, int castTick, int firstLandTick, int lastLandTick)
		{
			this.target = target;
			this.name = name;
			this.castTick = castTick;
			this.firstLandTick = firstLandTick;
			this.lastLandTick = lastLandTick;
		}
	}

	/** A monster your spell missed. */
	static final class Miss
	{
		final NPC npc;
		/** Null when it is not known. */
		final String spell;

		Miss(NPC npc, String spell)
		{
			this.npc = npc;
			this.spell = spell;
		}
	}

	YourSplashes(Client client)
	{
		this.client = client;
		hitpointsXp = new XpGain(client, Skill.HITPOINTS);
		magicXp = new XpGain(client, Skill.MAGIC);
	}

	/** A new projectile of yours on a monster. */
	void yourProjectile(Projectile p)
	{
		if (YourSpells.dealsDamage(p))
		{
			int landTick = HelperHits.landTick(client, p);
			flyingSpells.add(new FlyingSpell((NPC) p.getTargetActor(), null, client.getTickCount(),
				landTick - 1, landTick));
		}
	}

	/** A spell of another player: its splash may look like the one of your burst or barrage. */
	void otherProjectile(Projectile p)
	{
		if (p.getSourceActor() instanceof Player && p.getTargetActor() instanceof NPC && YourSpells.canSplash(p))
		{
			splashes.otherSpell(key((NPC) p.getTargetActor()), ((Player) p.getSourceActor()).getId(),
				HelperHits.landTick(client, p));
		}
	}

	void graphicChanged(Actor actor)
	{
		if (!(actor instanceof NPC) || !actor.hasSpotAnim(SpotanimID.FAILEDSPELL_IMPACT))
		{
			return;
		}
		for (ActorSpotAnim spot : actor.getSpotAnims())
		{
			if (spot.getId() == SpotanimID.FAILEDSPELL_IMPACT)
			{
				int start = spot.getStartCycle();
				Integer previous = splashStarts.put(spot, start);
				if (previous == null || previous != start)
				{
					splashesThisTick.merge((NPC) actor, 1, Integer::sum);
				}
			}
		}
	}

	/** You clicked a spell without a target, such as Vengeance: it gives Magic XP too, but it never splashes. */
	void utilitySpellClicked(int tick)
	{
		utilitySpellTick = tick;
	}

	/**
	 * You cast a spell at this monster.
	 * @param damageSpell its name when it is a known spell that deals damage, else null
	 */
	void yourCast(int tick, NPC target, int animation, String damageSpell)
	{
		splashes.cast(tick, spellTargets(target, animation));
		if (damageSpell != null && tick - utilitySpellTick > UTILITY_SPELL_TICKS)
		{
			castThisTick = new FlyingSpell(target, damageSpell, tick, tick + 1,
				tick + SpellSplashes.LANDS_WITHIN_TICKS);
		}
		if (animation == AREA_SPELL_ANIMATION)
		{
			areaCastTick = tick;
		}
	}

	/** Another player cast a burst or barrage: its splashes may look like yours. */
	void otherCast(Player caster, NPC target, int animation)
	{
		if (animation == AREA_SPELL_ANIMATION)
		{
			for (String key : spellTargets(target, animation))
			{
				splashes.otherSpell(key, caster.getId(), client.getTickCount() + SpellSplashes.LANDS_WITHIN_TICKS);
			}
		}
	}

	/**
	 * A hitsplat of your attack came on the monster.
	 * @param source the weapon or spell that made it
	 */
	void hitLanded(int tick, NPC npc, String source)
	{
		splashes.landed(tick, key(npc));
		FlyingSpell landed = null;
		for (FlyingSpell spell : flyingSpells)
		{
			// the hitsplat belongs to a spell that gave XP before one that did not
			if (spell.target == npc && tick >= spell.firstLandTick && tick <= spell.lastLandTick + 1
				&& (spell.name == null || spell.name.equals(source))
				&& (landed == null || spell.hits && !landed.hits))
			{
				landed = spell;
			}
		}
		flyingSpells.remove(landed);
	}

	/** See {@link XpGain#fakeDrop}. */
	void fakeXpDrop(Skill skill)
	{
		hitpointsXp.fakeDrop(skill);
		magicXp.fakeDrop(skill);
	}

	/** At the end of the tick: the monsters your spells turned out to miss. */
	List<Miss> yourSplashes(int tick)
	{
		boolean dealtDamage = hitpointsXp.gainedThisTick();
		if (magicXp.gainedThisTick())
		{
			addCastWithoutProjectile(tick, dealtDamage);
		}
		castThisTick = null;
		List<Miss> missed = missedSpells(tick, dealtDamage);
		if (areaCastTick == tick)
		{
			splashes.areaCastDone(tick, dealtDamage);
		}
		splashes.expire(tick);
		splashesThisTick.forEach((npc, count) ->
		{
			if (splashes.splashed(tick, key(npc), count))
			{
				missed.add(new Miss(npc, null));
			}
		});
		splashesThisTick.clear();
		return missed;
	}

	/**
	 * With another mage casting on the same tick, the plugin can miss both your splash and that the projectile is
	 * yours (seen in a video). Magic XP shows that you did cast.
	 */
	private void addCastWithoutProjectile(int tick, boolean dealtDamage)
	{
		// the damage of a burst or barrage can be on another monster than the target
		boolean unclear = dealtDamage && areaCastTick == tick;
		if (castThisTick != null && !unclear
			&& flyingSpells.stream().noneMatch(s -> s.castTick == tick && s.target == castThisTick.target))
		{
			flyingSpells.add(castThisTick);
		}
	}

	/**
	 * Without XP and with a splash, a spell is a miss right away. Without the splash (another spell can hide it) it
	 * is one when no hitsplat came: a few monsters give no XP.
	 */
	private List<Miss> missedSpells(int tick, boolean dealtDamage)
	{
		List<Miss> missed = new ArrayList<>();
		for (Iterator<FlyingSpell> it = flyingSpells.iterator(); it.hasNext(); )
		{
			FlyingSpell spell = it.next();
			boolean castNow = spell.castTick == tick;
			if (castNow)
			{
				spell.hits = dealtDamage;
				splashes.forgetCast(tick, key(spell.target));
			}
			boolean landed = tick > spell.lastLandTick;
			boolean miss = !spell.hits && (landed || castNow && splashesThisTick.containsKey(spell.target));
			if (miss && !spell.target.isDead())
			{
				missed.add(new Miss(spell.target, spell.name));
			}
			if (miss || landed)
			{
				it.remove();
			}
		}
		return missed;
	}

	void despawned(NPC npc)
	{
		splashes.forget(key(npc));
		splashesThisTick.remove(npc);
		flyingSpells.removeIf(spell -> spell.target == npc);
		if (castThisTick != null && castThisTick.target == npc)
		{
			castThisTick = null;
		}
	}

	void reset()
	{
		splashes.clear();
		splashStarts.clear();
		splashesThisTick.clear();
		flyingSpells.clear();
		castThisTick = null;
		hitpointsXp.reset();
		magicXp.reset();
	}

	/** The monster cast at, and for a burst or barrage the monsters next to it. */
	private List<String> spellTargets(NPC target, int animation)
	{
		List<String> keys = new ArrayList<>();
		keys.add(key(target));
		WorldArea area = target.getWorldArea();
		WorldView wv = client.getTopLevelWorldView();
		if (animation != AREA_SPELL_ANIMATION || area == null || wv == null)
		{
			return keys;
		}
		for (NPC npc : wv.npcs())
		{
			WorldArea other = npc.getWorldArea();
			if (npc != target && other != null && area.distanceTo(other) <= 1)
			{
				keys.add(key(npc));
			}
		}
		return keys;
	}

	private String key(NPC npc)
	{
		return TargetMatcher.key(client.getWorld(), npc.getIndex());
	}
}
