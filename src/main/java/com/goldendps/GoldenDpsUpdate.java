package com.goldendps;

import com.google.gson.annotations.SerializedName;
import java.util.ArrayList;
import java.util.List;
import net.runelite.api.coords.WorldPoint;
import net.runelite.client.party.messages.PartyMemberMessage;

/**
 * Everything one player did in a game tick, sent to the party. Sent every tick, so the JSON
 * field names are kept short. The party server identifies messages by class name, which must
 * therefore never change.
 */
public class GoldenDpsUpdate extends PartyMemberMessage
{
	public static class Hit
	{
		/** The same on every client in the same world or instance. */
		@SerializedName("i")
		public int npcIndex;
		@SerializedName("id")
		public int npcId;
		@SerializedName("nm")
		public String npcName;
		@SerializedName("a")
		public int amount;
		public boolean miss;
		public boolean boss;
		/** NPC position; instances have their own coordinates, which tells instances apart. */
		public int x;
		public int y;
		@SerializedName("p")
		public int plane;
		/** Weapon, special attack or spell; null from older versions. */
		@SerializedName("s")
		public String source;

		public Hit()
		{
		}

		Hit(int npcIndex, int npcId, String npcName, int amount, boolean miss, boolean boss, WorldPoint pos)
		{
			this.npcIndex = npcIndex;
			this.npcId = npcId;
			this.npcName = npcName;
			this.amount = amount;
			this.miss = miss;
			this.boss = boss;
			if (pos != null)
			{
				x = pos.getX();
				y = pos.getY();
				plane = pos.getPlane();
			}
		}
	}

	@SerializedName("v")
	public int version = 3;
	@SerializedName("w")
	public int world;
	@SerializedName("n")
	public String name;
	@SerializedName("h")
	public List<Hit> hits = new ArrayList<>();
	/** Optional v3 extension. Older messages omit it and older clients ignore it. Never count these as hits. */
	@SerializedName("sd")
	public List<Hit> spellDrains;
	public int taken;
	public int food;
	@SerializedName("life")
	public int lifesteal;
	public int regen;
	@SerializedName("other")
	public int healOther;
	@SerializedName("of")
	public int foodOverheal;
	@SerializedName("ol")
	public int lifestealOverheal;

	private static boolean validAmount(int amount)
	{
		return amount >= 0 && amount <= 65535;
	}

	boolean validAmounts()
	{
		if (!validAmount(taken) || !validAmount(food) || !validAmount(lifesteal) || !validAmount(regen)
			|| !validAmount(healOther) || !validAmount(foodOverheal) || !validAmount(lifestealOverheal)
			|| (spellDrains != null && spellDrains.size() > 64))
		{
			return false;
		}
		int total = 0;
		if (hits != null)
		{
			if (hits.size() > 256)
			{
				return false;
			}
			for (Hit hit : hits)
			{
				if (hit == null || !validAmount(hit.amount) || (hit.miss && hit.amount != 0)
					|| hit.npcIndex < 0 || hit.npcId < 0)
				{
					return false;
				}
				total += hit.amount;
			}
		}
		return validAmount(total);
	}

	boolean isEmpty()
	{
		return (spellDrains == null || spellDrains.isEmpty()) && hits.isEmpty() && taken == 0
			&& food == 0 && lifesteal == 0 && regen == 0 && healOther == 0
			&& foodOverheal == 0 && lifestealOverheal == 0;
	}
}
