package com.goldendps;

import com.goldendps.model.AttackSource;
import com.goldendps.model.DefenceDrains;
import com.goldendps.model.Fight;
import com.goldendps.model.FightTracker;
import com.goldendps.model.HitAttributor;
import com.goldendps.model.PlayerKind;
import com.goldendps.model.PuzzleNpcs;
import com.goldendps.model.SameAttack;
import com.goldendps.model.TargetMatcher;
import com.goldendps.model.WeaponStyles;
import java.util.Map;
import java.util.WeakHashMap;
import net.runelite.api.Actor;
import net.runelite.api.Client;
import net.runelite.api.Hitsplat;
import net.runelite.api.HitsplatID;
import net.runelite.api.NPC;
import net.runelite.api.Player;
import net.runelite.api.Projectile;
import net.runelite.api.Skill;
import net.runelite.api.WorldView;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.gameval.VarPlayerID;
import net.runelite.client.party.PartyService;

/**
 * Turns hitsplats and the splashes of your spells into damage for the fight, and attacks (animations, spell
 * casts, special attacks) into the source of your hits and the owner of other players' hits. Client thread only.
 */
class CombatEvents
{
	private static final int EAT_ANIMATION = 829;

	private final Client client;
	private final PartyService partyService;
	private final GoldenDpsConfig config;
	private final FightTracker tracker;
	private final Bosses bosses;
	private final TargetMatcher matcher;
	private final LocalHealing healing;
	private final BarrowsTracker barrows;
	private final PartyManager party;
	private final PartyUpdates partyUpdates;
	private final DefenceDrains defence;
	private final HelperHits helpers;
	private final WeaponStyles weaponStyles;
	private final YourSpells spells;

	private final HitAttributor attributor = new HitAttributor();
	private final AttackSource attackSource = new AttackSource();
	private int lastSpecEnergy = -1;
	private final SameAttack yourAttacks = new SameAttack();
	/** The spec orb at the last tick: it turns off when the spec is done. */
	private boolean specOrbOn;
	/** Your projectiles seen so far: ProjectileMoved comes again while one flies. */
	private final Map<Projectile, Boolean> launched = new WeakHashMap<>();
	private final YourSplashes splashes;
	private final YourSpellDrains spellDrains;

	CombatEvents(Client client, PartyService partyService, GoldenDpsConfig config, FightTracker tracker, Bosses bosses,
		TargetMatcher matcher, LocalHealing healing, BarrowsTracker barrows, PartyManager party,
		PartyUpdates partyUpdates, DefenceDrains defence, HelperHits helpers, WeaponStyles weaponStyles,
		YourSpells spells)
	{
		this.client = client;
		this.partyService = partyService;
		this.config = config;
		this.tracker = tracker;
		this.bosses = bosses;
		this.matcher = matcher;
		this.healing = healing;
		this.barrows = barrows;
		this.party = party;
		this.partyUpdates = partyUpdates;
		this.defence = defence;
		this.helpers = helpers;
		this.weaponStyles = weaponStyles;
		this.spells = spells;
		splashes = new YourSplashes(client);
		spellDrains = new YourSpellDrains(client, defence, partyUpdates, healing);
	}

	void hitsplatApplied(Actor actor, Hitsplat hitsplat)
	{
		long now = System.currentTimeMillis();
		if (actor instanceof NPC)
		{
			npcHit((NPC) actor, hitsplat, now);
		}
		else if (actor == client.getLocalPlayer())
		{
			localPlayerHit(hitsplat, now);
		}
		else if (actor instanceof Player && config.estimateOthers() && isGroupMode())
		{
			otherPlayerHit((Player) actor, hitsplat, now);
		}
	}

	private void npcHit(NPC npc, Hitsplat hitsplat, long now)
	{
		int type = hitsplat.getHitsplatType();
		int amount = hitsplat.getAmount();
		String key = TargetMatcher.key(client.getWorld(), npc.getIndex());
		String name = Names.clean(npc.getName());
		if (PuzzleNpcs.is(name))
		{
			return;
		}
		boolean boss = bosses.isBoss(npc.getId(), name);
		WorldPoint pos = npc.getWorldLocation();
		if (pos != null)
		{
			matcher.seen(key, pos.getX(), pos.getY(), pos.getPlane());
		}

		if (hitsplat.isMine())
		{
			int tick = client.getTickCount();
			boolean miss = type == HitsplatID.BLOCK_ME || amount <= 0;
			// your cannon's and thrall's hits look like yours, but they are not your attacks
			String helper = helpers.sourceOf(key, tick);
			String source = helper != null ? helper : yourAttackSource(npc, tick);
			if (helper == null)
			{
				splashes.hitLanded(tick, npc, source);
			}
			yourHit(npc, key, name, boss, amount, miss, source, yourAttacks.belongsToLastAttack(tick, key, source), now);
			if (!miss && helper == null)
			{
				spellDrains.yourHitLanded(npc, tick);
				healing.youHit(npc, amount, tick);
			}
		}
		else if (hitsplat.isOthers() && config.estimateOthers() && isGroupMode())
		{
			// party members send their own hits; without this setting other players are left out entirely
			tracker.seenHit(now, key, npc.getId(), name, boss, amount);
			String who = attributor.assign(client.getTickCount(), key);
			if (who != null && !party.isReporter(who, now) && !who.equals(Names.localName(client)))
			{
				tracker.estimateHit(now, who, key, amount, type == HitsplatID.BLOCK_OTHER || amount <= 0);
			}
		}
		else if (isEffect(type))
		{
			tracker.effectHit(now, key, npc.getId(), name, boss, amount);
		}
	}

	/** A hit of yours, your cannon's or your thrall's; a miss is a blocked hitsplat or a splash. */
	private void yourHit(NPC npc, String key, String name, boolean boss, int amount, boolean miss, String source,
		boolean sameAttack, long now)
	{
		int tick = client.getTickCount();
		// playerHit before seenHit, so the first hit of a fight is also seen
		tracker.playerHit(now, Names.localName(client), PlayerKind.LOCAL, key, npc.getId(), name, boss, amount, miss,
			source, sameAttack);
		tracker.seenHit(now, key, npc.getId(), name, boss, amount);
		defence.hit(tick, key, npc.getId(), name, Names.localName(client), source, amount, miss,
			BossHealth.barBaseHp(client, npc));
		barrows.hit(now, name);
		if (boss)
		{
			party.bossHit();
		}
		GoldenDpsUpdate.Hit sent = new GoldenDpsUpdate.Hit(npc.getIndex(), npc.getId(), name, amount, miss, boss,
			npc.getWorldLocation());
		sent.source = source;
		partyUpdates.addHit(sent);
	}

	void graphicChanged(Actor actor)
	{
		spellDrains.graphicChanged(actor);
		splashes.graphicChanged(actor);
	}

	/** XP past 200M, see {@link XpGain#fakeDrop}. */
	void fakeXpDrop(Skill skill)
	{
		splashes.fakeXpDrop(skill);
	}

	private void yourSplash(YourSplashes.Miss miss, int tick)
	{
		NPC npc = miss.npc;
		String name = Names.clean(npc.getName());
		if (!PuzzleNpcs.is(name))
		{
			String source = miss.spell != null ? miss.spell : yourAttackSource(npc, tick);
			// never part of the attack before: a miss can be found on the tick another spell lands or splashes
			yourHit(npc, TargetMatcher.key(client.getWorld(), npc.getIndex()), name, bosses.isBoss(npc.getId(), name),
				0, true, source, false, System.currentTimeMillis());
		}
	}

	private void localPlayerHit(Hitsplat hitsplat, long now)
	{
		int amount = hitsplat.getAmount();
		if (amount <= 0 || !isDamageOnPlayer(hitsplat))
		{
			return;
		}
		healing.damageOnYou(amount);
		if (tracker.getCurrent() != null)
		{
			tracker.damageTaken(now, Names.localName(client), PlayerKind.LOCAL, amount);
			partyUpdates.addDamageTaken(amount);
		}
	}

	/** Damage on players without GoldenDPS, seen from your client. */
	private void otherPlayerHit(Player player, Hitsplat hitsplat, long now)
	{
		String who = Names.clean(player.getName());
		if (who != null && hitsplat.getAmount() > 0 && isDamageOnPlayer(hitsplat) && !party.isReporter(who, now))
		{
			tracker.seenDamageTaken(now, who, hitsplat.getAmount());
		}
	}

	/** What you attacked with: your weapon, its special attack or a spell. */
	private String yourAttackSource(NPC npc, int tick)
	{
		Player you = client.getLocalPlayer();
		boolean onYourTarget = you != null && you.getInteracting() == npc;
		return attackSource.sourceForHit(npc.getIndex(), tick, attackName(), onYourTarget);
	}

	/** Your autocast spell, or your weapon. A special attack is the weapon's, also while you autocast. */
	private String attackName()
	{
		String spell = spells.autocastSpell();
		return spell == null || isSpecOn() ? healing.weaponName() : spell;
	}

	private boolean isSpecOn()
	{
		return specOrbOn || client.getVarpValue(VarPlayerID.SA_ATTACK) == 1;
	}

	void projectileMoved(Projectile p)
	{
		if (p.getSourceActor() == null || p.getSourceActor() != client.getLocalPlayer())
		{
			splashes.otherProjectile(p);
		}
		else if (p.getTargetActor() instanceof NPC && launched.put(p, Boolean.TRUE) == null)
		{
			attackSource.fired(((NPC) p.getTargetActor()).getIndex(), client.getTickCount(),
				HelperHits.landTick(client, p), attackName());
			splashes.yourProjectile(p);
			spellDrains.yourProjectile(p);
		}
	}

	void animationChanged(Actor actor)
	{
		if (actor == null)
		{
			return;
		}
		int animation = actor.getAnimation();
		Actor target = actor.getInteracting();
		if (animation == -1 || animation == EAT_ANIMATION || !(target instanceof NPC))
		{
			return;
		}
		if (actor == client.getLocalPlayer())
		{
			int tick = client.getTickCount();
			String weapon = healing.weaponName();
			if (animation == YourSplashes.AREA_SPELL_ANIMATION)
			{
				spellDrains.yourAreaCast((NPC) target);
			}
			attackSource.attack(tick, attackName());
			if (castsSpell(tick, weapon))
			{
				splashes.yourCast(tick, (NPC) target, animation, damageSpell(tick));
			}
			if (isSpecOn() && weapon != null && weapon.startsWith("Soulreaper axe"))
			{
				// its spec costs no energy, so the energy drop below does not see it
				attackSource.specUsed(tick, weapon);
			}
		}
		else if (actor instanceof Player)
		{
			splashes.otherCast((Player) actor, (NPC) target, animation);
			if (!config.estimateOthers() || !isGroupMode())
			{
				return;
			}
			String who = Names.clean(actor.getName());
			if (who != null)
			{
				String targetKey = TargetMatcher.key(client.getWorld(), ((NPC) target).getIndex());
				attributor.attack(client.getTickCount(), who, targetKey);
			}
		}
	}

	/** Your attack is a spell: clicked, autocast, or from a powered staff. */
	private boolean castsSpell(int tick, String weapon)
	{
		if (attackSource.clickedSpell(tick) != null)
		{
			return true;
		}
		WeaponStyles.Style style = weaponStyles.style(healing.weaponId(), weapon,
			client.getVarpValue(VarPlayerID.COM_MODE));
		return style != null && style.type == WeaponStyles.Type.MAGIC;
	}

	/** The spell you attack with, or null when it is not known to deal damage. */
	private String damageSpell(int tick)
	{
		String clicked = attackSource.clickedSpell(tick);
		String attack = clicked != null ? clicked : attackName();
		return YourSpells.dealsDamage(attack) ? attack : null;
	}

	/** A "Cast" menu click, such as "Ice Barrage -> Vorkath" or "Vengeance". */
	void spellCastClicked(int tick, String target)
	{
		if (target.contains("->"))
		{
			attackSource.castClicked(tick, target);
		}
		else
		{
			splashes.utilitySpellClicked(tick);
		}
	}

	void despawned(NPC npc)
	{
		attributor.forget(TargetMatcher.key(client.getWorld(), npc.getIndex()));
		attackSource.forget(npc.getIndex());
		splashes.despawned(npc);
		spellDrains.despawned(npc);
	}

	/** At the end of the tick: your splashes and spell drains, and a drop in special attack energy. */
	void tick(int tick)
	{
		spellDrains.tick(tick);
		attributor.expire(tick);
		attackSource.expire(tick);
		for (YourSplashes.Miss miss : splashes.yourSplashes(tick))
		{
			yourSplash(miss, tick);
		}
		specOrbOn = client.getVarpValue(VarPlayerID.SA_ATTACK) == 1;
		int spec = client.getVarpValue(VarPlayerID.SA_ENERGY);
		if (lastSpecEnergy >= 0 && spec < lastSpecEnergy)
		{
			attackSource.specUsed(tick, healing.weaponName());
		}
		lastSpecEnergy = spec;
	}

	void reset()
	{
		attributor.clear();
		attackSource.reset();
		launched.clear();
		splashes.reset();
		spellDrains.reset();
		lastSpecEnergy = -1;
	}

	/** The spell you cast by clicking it, or null when you attack with your weapon or autocast. */
	String clickedSpell()
	{
		return attackSource.clickedSpell(client.getTickCount());
	}

	/**
	 * Other players count in an instance, and in a party while you fight a boss
	 * (or always in a party when "others only when together" is off).
	 */
	private boolean isGroupMode()
	{
		WorldView wv = client.getTopLevelWorldView();
		if (wv != null && wv.isInstance())
		{
			return true;
		}
		if (!partyService.isInParty())
		{
			return false;
		}
		Fight current = tracker.getCurrent();
		return !config.othersOnlyTogether() || (current != null && current.hasBossTarget());
	}

	/** Damage over time; the game does not say who caused it. */
	private static boolean isEffect(int type)
	{
		return type == HitsplatID.POISON || type == HitsplatID.VENOM || type == HitsplatID.DISEASE
			|| type == HitsplatID.BURN || type == HitsplatID.BLEED;
	}

	private static boolean isDamageOnPlayer(Hitsplat hitsplat)
	{
		int type = hitsplat.getHitsplatType();
		return hitsplat.isMine() || hitsplat.isOthers() || isEffect(type) || type == HitsplatID.DOOM;
	}
}
