package com.goldendps;

import com.goldendps.model.AttackSource;
import com.goldendps.model.LandingHits;
import com.goldendps.model.TargetMatcher;
import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;
import net.runelite.api.Actor;
import net.runelite.api.Client;
import net.runelite.api.NPC;
import net.runelite.api.Player;
import net.runelite.api.Projectile;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.gameval.SpotanimID;
import net.runelite.api.gameval.VarPlayerID;

/**
 * Your cannon and your thrall hit for you, and their hitsplats look like your own. This remembers when their
 * attacks land, so those hits get their own source. Client thread only.
 */
class HelperHits
{
	/** DROPCANNON value while your cannon stands. */
	private static final int CANNON_SET_UP = 4;
	/** Client cycles (20 ms) per game tick. */
	private static final int CYCLES_PER_TICK = 30;
	/** A thrall appears within this many ticks of the cast, next to you. */
	private static final int THRALL_SPAWN_TICKS = 3;
	private static final int THRALL_SPAWN_TILES = 2;

	private final Client client;
	private final LandingHits cannon = new LandingHits();
	private final LandingHits thrallHits = new LandingHits();
	/** Projectiles already seen: a projectile moves many times. */
	private final Set<Projectile> seenProjectiles = Collections.newSetFromMap(new WeakHashMap<>());
	private NPC yourThrall;
	/** Kept after the thrall leaves: its last hit can still land. */
	private String yourThrallSource;
	private int thrallCastTick = -1;
	private String thrallCastSource;

	HelperHits(Client client)
	{
		this.client = client;
	}

	/** The cannon's or thrall's source for a hit of yours on this monster now, or null for your own attack. */
	String sourceOf(String targetKey, int tick)
	{
		if (cannon.isLanding(targetKey, tick))
		{
			return AttackSource.CANNON;
		}
		return thrallHits.isLanding(targetKey, tick) ? yourThrallSource : null;
	}

	/**
	 * You clicked a Resurrect spell: the NPC that appears next to you now is your thrall. Its kind comes from the
	 * spell, as a cosmetic override (the Leagues' impish whistle) can change how the thrall looks.
	 */
	void thrallCast(int tick, String spell)
	{
		thrallCastTick = tick;
		thrallCastSource = AttackSource.thrall(spell);
	}

	void npcSpawned(NPC npc)
	{
		Player you = client.getLocalPlayer();
		if (thrallCastTick >= 0 && client.getTickCount() - thrallCastTick <= THRALL_SPAWN_TICKS && you != null
			&& npc.getWorldLocation().distanceTo(you.getWorldLocation()) <= THRALL_SPAWN_TILES)
		{
			yourThrall = npc;
			yourThrallSource = thrallCastSource;
			thrallCastTick = -1;
		}
	}

	void npcDespawned(NPC npc)
	{
		if (npc == yourThrall)
		{
			yourThrall = null;
		}
	}

	/** The zombie thrall hits in melee: no projectile, the hit lands as it swings. */
	void animationChanged(Actor actor)
	{
		if (actor != null && actor == yourThrall && actor.getAnimation() != -1
			&& actor.getInteracting() instanceof NPC && AttackSource.ZOMBIFIED_THRALL.equals(yourThrallSource))
		{
			thrallHits.lands(key((NPC) actor.getInteracting()), client.getTickCount());
		}
	}

	/** A projectile from your thrall or your cannon: remember when it lands. */
	void projectileMoved(Projectile p)
	{
		if (!(p.getTargetActor() instanceof NPC) || seenProjectiles.contains(p))
		{
			return;
		}
		String target = key((NPC) p.getTargetActor());
		if (yourThrall != null && p.getSourceActor() == yourThrall)
		{
			seenProjectiles.add(p);
			thrallHits.lands(target, landTick(client, p));
		}
		else if (isCannonball(p.getId()) && isFromYourCannon(p))
		{
			seenProjectiles.add(p);
			cannon.lands(target, landTick(client, p));
		}
	}

	void reset()
	{
		cannon.clear();
		thrallHits.clear();
		seenProjectiles.clear();
		yourThrall = null;
		thrallCastTick = -1;
	}

	/** Other players' cannons fire the same balls; yours stands on the 3x3 tiles from this corner. */
	private boolean isFromYourCannon(Projectile p)
	{
		if (client.getVarpValue(VarPlayerID.DROPCANNON) != CANNON_SET_UP)
		{
			return false;
		}
		WorldPoint corner = WorldPoint.fromCoord(client.getVarpValue(VarPlayerID.OWNEDMCANNON));
		WorldPoint from = p.getSourcePoint();
		return from != null && from.getPlane() == corner.getPlane()
			&& from.getX() - corner.getX() >= 0 && from.getX() - corner.getX() <= 2
			&& from.getY() - corner.getY() >= 0 && from.getY() - corner.getY() <= 2;
	}

	private String key(NPC npc)
	{
		return TargetMatcher.key(client.getWorld(), npc.getIndex());
	}

	/** The tick the projectile lands. */
	static int landTick(Client client, Projectile p)
	{
		return client.getTickCount() + (p.getRemainingCycles() + CYCLES_PER_TICK - 1) / CYCLES_PER_TICK;
	}

	private static boolean isCannonball(int projectileId)
	{
		return projectileId == SpotanimID.CANNONBALL_TRAVEL || projectileId == SpotanimID.CANNONBALL_TRAVEL_GRANITE
			|| projectileId == SpotanimID.CANNONBALL_TRAVEL_LEAGUE
			|| projectileId == SpotanimID.CANNONBALL_TRAVEL_GRANITE_LEAGUE;
	}
}
