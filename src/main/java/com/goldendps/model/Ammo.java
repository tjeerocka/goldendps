package com.goldendps.model;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** Which ammunition each ranged weapon fires, from ranged_ammo.tsv (made from the OSRS Wiki DPS calculator). */
final class Ammo
{
	private static final Map<Integer, Set<Integer>> AMMO_BY_WEAPON = read();

	private Ammo()
	{
	}

	/** The weapon fires this ammunition. False for weapons without ammunition, like the blowpipe. */
	static boolean fires(int weapon, int ammo)
	{
		return AMMO_BY_WEAPON.getOrDefault(weapon, Collections.emptySet()).contains(ammo);
	}

	private static Map<Integer, Set<Integer>> read()
	{
		Map<Integer, Set<Integer>> ammoByWeapon = new HashMap<>();
		try
		{
			for (String[] cells : DataFile.rows(DataFile.lines("ranged_ammo.tsv")))
			{
				Set<Integer> ammo = new HashSet<>();
				for (String id : cells[2].split(","))
				{
					ammo.add(Integer.parseInt(id));
				}
				ammoByWeapon.put(Integer.parseInt(cells[0]), ammo);
			}
		}
		catch (IOException e)
		{
			throw new UncheckedIOException(e);
		}
		return ammoByWeapon;
	}
}
