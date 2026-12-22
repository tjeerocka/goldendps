package com.goldendps;

import com.goldendps.model.DefenceDrains;
import com.goldendps.model.SpellSplashes;
import com.goldendps.model.TargetMatcher;
import net.runelite.api.Actor;
import net.runelite.api.ActorSpotAnim;
import net.runelite.api.Client;
import net.runelite.api.EquipmentInventorySlot;
import net.runelite.api.Item;
import net.runelite.api.ItemContainer;
import net.runelite.api.NPC;
import net.runelite.api.Projectile;
import net.runelite.api.gameval.InventoryID;
import net.runelite.api.gameval.ItemID;
import net.runelite.api.gameval.SpotanimID;

/**
 * Defence your spells lower: Curse and Vulnerability, and Shadow spells cast with the Shadow ancient sceptre.
 * A drain counts only when its impact graphic shows, as a splash lowers nothing; it is shared with the party.
 * Client thread only.
 */
class YourSpellDrains
{
	private static final int CYCLES_PER_TICK = 30;

	private final Client client;
	private final DefenceDrains defence;
	private final PartyUpdates partyUpdates;
	private final LocalHealing healing;

	/** Curse, Vulnerability, Shadow Rush or Blitz on its way, until its impact shows. */
	private Projectile drainProjectile;
	private int drainImpact;
	private String drainSpell;
	/** Shadow spells drain only when they hit: both their impact and your hitsplat must come. */
	private NPC shadowTarget;
	private int shadowCastTick;
	private int shadowHitTick = -1;
	private int shadowImpactTick = -1;
	private String shadowSpell;

	YourSpellDrains(Client client, DefenceDrains defence, PartyUpdates partyUpdates, LocalHealing healing)
	{
		this.client = client;
		this.defence = defence;
		this.partyUpdates = partyUpdates;
		this.healing = healing;
	}

	/** A new projectile of yours on an NPC. */
	void yourProjectile(Projectile p)
	{
		int id = p.getId();
		if (id == SpotanimID.VULNERABILITY_TRAVEL || id == SpotanimID.CURSE_TRAVEL)
		{
			drainProjectile = p;
			boolean curse = id == SpotanimID.CURSE_TRAVEL;
			drainImpact = curse ? SpotanimID.CURSE_IMPACT : SpotanimID.VULNERABILITY_IMPACT;
			drainSpell = (curse ? "Curse" : "Vulnerability") + (wearsTomeOfWater() ? " (tome)" : "");
		}
		else if ((id == SpotanimID.SHADOW_RUSH_TRAVEL || id == SpotanimID.SHADOW_BLITZ_TRAVEL) && shadowSceptre())
		{
			drainProjectile = p;
			boolean rush = id == SpotanimID.SHADOW_RUSH_TRAVEL;
			drainImpact = rush ? SpotanimID.SHADOW_RUSH_IMPACT : SpotanimID.SHADOW_BLITZ_IMPACT;
			drainSpell = rush ? "Shadow Rush" : "Shadow Blitz";
			shadowCast((NPC) p.getTargetActor());
		}
	}

	/** You cast a burst or barrage: they have no projectile. */
	void yourAreaCast(NPC target)
	{
		if (shadowSceptre())
		{
			shadowCast(target);
		}
		else
		{
			shadowTarget = null;
		}
	}

	void yourHitLanded(NPC npc, int tick)
	{
		if (npc == shadowTarget)
		{
			shadowHitTick = tick;
		}
	}

	void graphicChanged(Actor actor)
	{
		if (actor == shadowTarget)
		{
			for (ActorSpotAnim spot : actor.getSpotAnims())
			{
				if (spot.getId() == SpotanimID.SHADOW_BARRAGE_IMPACT)
				{
					shadowImpact("Shadow Barrage", spot);
				}
				else if (spot.getId() == SpotanimID.SHADOW_BURST_IMPACT)
				{
					shadowImpact("Shadow Burst", spot);
				}
			}
		}
		if (drainProjectile == null || drainProjectile.getTargetActor() != actor || !actor.hasSpotAnim(drainImpact))
		{
			return;
		}
		for (ActorSpotAnim spot : actor.getSpotAnims())
		{
			// the impact of this projectile, not an older one
			if (spot.getId() == drainImpact
				&& Math.abs(spot.getStartCycle() - drainProjectile.getEndCycle()) <= CYCLES_PER_TICK)
			{
				if (drainSpell.startsWith("Shadow"))
				{
					shadowImpact(drainSpell, spot);
				}
				else
				{
					apply((NPC) actor, drainSpell);
				}
				drainProjectile = null;
				return;
			}
		}
	}

	/** At the end of the tick: the impact and your hitsplat can come in either order. */
	void tick(int tick)
	{
		if (drainProjectile != null && client.getGameCycle() > drainProjectile.getEndCycle() + CYCLES_PER_TICK)
		{
			drainProjectile = null;
		}
		if (shadowTarget != null && Math.abs(shadowHitTick - shadowImpactTick) <= 1 && shadowHitTick >= shadowCastTick
			&& shadowHitTick <= shadowCastTick + SpellSplashes.LANDS_WITHIN_TICKS)
		{
			apply(shadowTarget, shadowSpell);
			shadowTarget = null;
		}
		if (tick > shadowCastTick + SpellSplashes.LANDS_WITHIN_TICKS)
		{
			shadowTarget = null;
		}
	}

	void despawned(NPC npc)
	{
		if (npc == shadowTarget)
		{
			shadowTarget = null;
		}
		if (drainProjectile != null && drainProjectile.getTargetActor() == npc)
		{
			drainProjectile = null;
		}
	}

	void reset()
	{
		drainProjectile = null;
		shadowTarget = null;
	}

	private void shadowCast(NPC target)
	{
		shadowTarget = target;
		shadowCastTick = client.getTickCount();
		shadowHitTick = -1;
		shadowImpactTick = -1;
	}

	/** The game can send the impact when the spell is cast, to show it when the spell lands. */
	private void shadowImpact(String spell, ActorSpotAnim impact)
	{
		int cyclesUntilShown = impact.getStartCycle() - client.getGameCycle();
		int shownTick = client.getTickCount() + Math.floorDiv(cyclesUntilShown + CYCLES_PER_TICK - 1, CYCLES_PER_TICK);
		if (shownTick >= shadowCastTick)
		{
			shadowSpell = spell;
			shadowImpactTick = shownTick;
		}
	}

	private void apply(NPC npc, String spell)
	{
		String key = TargetMatcher.key(client.getWorld(), npc.getIndex());
		defence.spellDrain(client.getTickCount(), key, npc.getId(), Names.clean(npc.getName()),
			BossHealth.barBaseHp(client, npc), Names.localName(client), spell);
		partyUpdates.addSpellDrain(npc, spell);
	}

	private boolean shadowSceptre()
	{
		int id = healing.weaponId();
		return id == ItemID.ANCIENT_SCEPTRE_SHADOW || id == ItemID.ANCIENT_SCEPTRE_SHADOW_TROUVER;
	}

	private boolean wearsTomeOfWater()
	{
		ItemContainer worn = client.getItemContainer(InventoryID.WORN);
		Item shield = worn == null ? null : worn.getItem(EquipmentInventorySlot.SHIELD.getSlotIdx());
		return shield != null && shield.getId() == ItemID.TOME_OF_WATER;
	}
}
