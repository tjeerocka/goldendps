package com.goldendps;

import java.util.HashMap;
import java.util.Map;
import net.runelite.api.Actor;
import net.runelite.api.Client;
import net.runelite.api.Projectile;
import net.runelite.api.gameval.SpotanimID;
import net.runelite.api.gameval.VarbitID;

/**
 * What the hit chance needs to know about your spells: the element or demonbane spell you autocast, and Mark of
 * Darkness. Client thread only.
 */
class YourSpells
{
	private static final String DEMONBANE = "demonbane";
	/** The flying graphics of the elemental strike, bolt, blast, wave and surge spells. */
	private static final Map<Integer, String> ELEMENT_OF_PROJECTILE = new HashMap<>();

	static
	{
		int[][] byElement = {
			{SpotanimID.WINDSTRIKE_TRAVEL, SpotanimID.WINDBOLT_TRAVEL, SpotanimID.WINDBLAST_TRAVEL,
				SpotanimID.WINDWAVE_TRAVEL, SpotanimID.WINDSURGE_TRAVEL},
			{SpotanimID.WATERSTRIKE_TRAVEL, SpotanimID.WATERBOLT_TRAVEL, SpotanimID.WATERBLAST_TRAVEL,
				SpotanimID.WATERWAVE_TRAVEL, SpotanimID.WATERSURGE_TRAVEL},
			{SpotanimID.EARTHSTRIKE_TRAVEL, SpotanimID.EARTHBOLT_TRAVEL, SpotanimID.EARTHBLAST_TRAVEL,
				SpotanimID.EARTHWAVE_TRAVEL, SpotanimID.EARTHSURGE_TRAVEL},
			{SpotanimID.FIRESTRIKE_TRAVEL, SpotanimID.FIREBOLT_TRAVEL, SpotanimID.FIREBLAST_TRAVEL,
				SpotanimID.FIREWAVE_TRAVEL, SpotanimID.FIRESURGE_TRAVEL}};
		String[] elements = {"air", "water", "earth", "fire"};
		for (int i = 0; i < elements.length; i++)
		{
			for (int id : byElement[i])
			{
				ELEMENT_OF_PROJECTILE.put(id, elements[i]);
			}
		}
	}

	private final Client client;
	/** Your last autocast spell: its element, or "demonbane"; and the autocast spell you had then. */
	private String spellElement;
	private int spellElementAutocast;
	private boolean markOfDarkness;

	YourSpells(Client client)
	{
		this.client = client;
	}

	/** An elemental spell of yours flies: remember its element. */
	void projectileMoved(Projectile p)
	{
		String element = ELEMENT_OF_PROJECTILE.get(p.getId());
		if (element != null && p.getSourceActor() == client.getLocalPlayer())
		{
			remember(element);
		}
	}

	/** Demonbane spells fly no projectile: the cast graphic on you shows them. */
	void graphicChanged(Actor actor)
	{
		if (actor == client.getLocalPlayer() && (actor.hasSpotAnim(SpotanimID.INFERIOR_DEMONBANE_CAST_SPOTANIM)
			|| actor.hasSpotAnim(SpotanimID.SUPERIOR_DEMONBANE_CAST_SPOTANIM)
			|| actor.hasSpotAnim(SpotanimID.DARK_DEMONBANE_CAST_SPOTANIM)))
		{
			remember(DEMONBANE);
		}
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

	/** "fire", "water", "earth" or "air" while you autocast that element, else null. */
	String autocastElement()
	{
		String spell = autocastSpell();
		return DEMONBANE.equals(spell) ? null : spell;
	}

	/** You autocast a demonbane spell. */
	boolean autocastDemonbane()
	{
		return DEMONBANE.equals(autocastSpell());
	}

	void reset()
	{
		spellElement = null;
		markOfDarkness = false;
	}

	private void remember(String spell)
	{
		spellElement = spell;
		spellElementAutocast = client.getVarbitValue(VarbitID.AUTOCAST_SPELL);
	}

	/** Only while you still autocast the spell you had when it was seen. */
	private String autocastSpell()
	{
		int autocast = client.getVarbitValue(VarbitID.AUTOCAST_SPELL);
		return autocast != 0 && autocast == spellElementAutocast ? spellElement : null;
	}
}
