package com.goldendps;

import com.goldendps.model.HitChance;
import com.google.common.collect.ImmutableSet;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import net.runelite.api.Client;
import net.runelite.api.Projectile;
import net.runelite.api.gameval.SpotanimID;
import net.runelite.api.gameval.VarPlayerID;
import net.runelite.api.gameval.VarbitID;

/** Your autocast spell and Mark of Darkness, and which projectiles are combat spells. Client thread only. */
class YourSpells
{
	/** The style slot of autocast in the combat tab. */
	private static final int AUTOCAST_SLOT = 4;
	/** By the game's number of the autocast spell (OSRS Wiki, RuneScape:Varbit/276). */
	private static final Map<Integer, String> AUTOCAST_SPELLS = new HashMap<>();
	/** The projectiles of the elemental strike, bolt, blast, wave and surge spells. */
	private static final Set<Integer> ELEMENTAL_PROJECTILES = ImmutableSet.of(
		SpotanimID.WINDSTRIKE_TRAVEL, SpotanimID.WINDBOLT_TRAVEL, SpotanimID.WINDBLAST_TRAVEL,
		SpotanimID.WINDWAVE_TRAVEL, SpotanimID.WINDSURGE_TRAVEL,
		SpotanimID.WATERSTRIKE_TRAVEL, SpotanimID.WATERBOLT_TRAVEL, SpotanimID.WATERBLAST_TRAVEL,
		SpotanimID.WATERWAVE_TRAVEL, SpotanimID.WATERSURGE_TRAVEL,
		SpotanimID.EARTHSTRIKE_TRAVEL, SpotanimID.EARTHBOLT_TRAVEL, SpotanimID.EARTHBLAST_TRAVEL,
		SpotanimID.EARTHWAVE_TRAVEL, SpotanimID.EARTHSURGE_TRAVEL,
		SpotanimID.FIRESTRIKE_TRAVEL, SpotanimID.FIREBOLT_TRAVEL, SpotanimID.FIREBLAST_TRAVEL,
		SpotanimID.FIREWAVE_TRAVEL, SpotanimID.FIRESURGE_TRAVEL);

	static
	{
		addAutocast(1, "Wind Strike", "Water Strike", "Earth Strike", "Fire Strike",
			"Wind Bolt", "Water Bolt", "Earth Bolt", "Fire Bolt",
			"Wind Blast", "Water Blast", "Earth Blast", "Fire Blast",
			"Wind Wave", "Water Wave", "Earth Wave", "Fire Wave",
			"Crumble Undead", "Magic Dart", "Claws of Guthix", "Flames of Zamorak");
		addAutocast(31, "Smoke Rush", "Shadow Rush", "Blood Rush", "Ice Rush",
			"Smoke Burst", "Shadow Burst", "Blood Burst", "Ice Burst",
			"Smoke Blitz", "Shadow Blitz", "Blood Blitz", "Ice Blitz",
			"Smoke Barrage", "Shadow Barrage", "Blood Barrage", "Ice Barrage",
			"Iban Blast",
			"Wind Surge", "Water Surge", "Earth Surge", "Fire Surge",
			"Saradomin Strike", "Inferior Demonbane", "Superior Demonbane", "Dark Demonbane",
			"Ghostly Grasp", "Skeletal Grasp", "Undead Grasp");
	}

	private static void addAutocast(int firstNumber, String... spells)
	{
		for (int i = 0; i < spells.length; i++)
		{
			AUTOCAST_SPELLS.put(firstNumber + i, spells[i]);
		}
	}

	private final Client client;
	private boolean markOfDarkness;

	YourSpells(Client client)
	{
		this.client = client;
	}

	/** Include non-elemental projectiles when ruling out another player's splash. */
	static boolean canSplash(Projectile p)
	{
		switch (p.getId())
		{
			case SpotanimID.ICE_RUSH_TRAVEL:
			case SpotanimID.ICE_BLITZ_TRAVEL:
			case SpotanimID.BLOOD_RUSH_TRAVEL:
			case SpotanimID.BLOOD_BLITZ_TRAVEL:
			case SpotanimID.SHADOW_RUSH_TRAVEL:
			case SpotanimID.SHADOW_BLITZ_TRAVEL:
			case SpotanimID.SMOKE_RUSH_TRAVEL:
			case SpotanimID.SMOKE_BLITZ_TRAVEL:
			case SpotanimID.VULNERABILITY_TRAVEL:
			case SpotanimID.CURSE_TRAVEL:
			case SpotanimID.IBANBLAST_TRAVEL:
			case SpotanimID.SLAYER_TOTS_PROJECTILE:
			case SpotanimID.TOXIC_TOTS_PROJECTILE:
			case SpotanimID.SANGUINESTI_STAFF_TRAVEL:
			case SpotanimID.SANGUINESTI_STAFF_TRAVEL_JUSTICIAR:
			case SpotanimID.TUMEKENS_SHADOW_TRAVEL:
			case SpotanimID.VFX_WARPED_SCEPTRE_PROJECTILE_PROJECTILE:
			case SpotanimID.SPELLS_THAMMARON01_TRAVEL01:
			case SpotanimID.VFX_AYAK_NORMAL_PROJECTILE:
			case SpotanimID.VFX_LITHIC_SCEPTRE_PROJANIM_01:
				return true;
			default:
				return ELEMENTAL_PROJECTILES.contains(p.getId());
		}
	}

	/** Curse and Vulnerability only lower stats: no hitsplat and no Hitpoints XP, also when they work. */
	static boolean dealsDamage(Projectile p)
	{
		return canSplash(p) && p.getId() != SpotanimID.CURSE_TRAVEL && p.getId() != SpotanimID.VULNERABILITY_TRAVEL;
	}

	/** A spell of the autocast list: they all deal damage. False for a weapon. */
	static boolean dealsDamage(String spell)
	{
		return AUTOCAST_SPELLS.containsValue(spell);
	}

	/** Mark of Darkness starts and ends with a game message. */
	void gameMessage(String message)
	{
		if (message.startsWith("You have placed a Mark of Darkness upon yourself"))
		{
			markOfDarkness = true;
		}
		else if (message.startsWith("Your Mark of Darkness has"))
		{
			markOfDarkness = false;
		}
	}

	/** Mark of Darkness is on: demonbane spells hit demons better. */
	boolean markOfDarkness()
	{
		return markOfDarkness;
	}

	/** "Fire Wave" while you autocast it, else null (also for a spell newer than this list). */
	String autocastSpell()
	{
		return client.getVarpValue(VarPlayerID.COM_MODE) == AUTOCAST_SLOT
			? AUTOCAST_SPELLS.get(client.getVarbitValue(VarbitID.AUTOCAST_SPELL)) : null;
	}

	/** "fire", "water", "earth" or "air" while you autocast that element, else null. */
	String autocastElement()
	{
		String spell = autocastSpell();
		return spell == null ? null : HitChance.elementOf(spell);
	}

	/** You autocast a demonbane spell. */
	boolean autocastDemonbane()
	{
		String spell = autocastSpell();
		return spell != null && spell.contains("Demonbane");
	}

	void reset()
	{
		markOfDarkness = false;
	}
}
