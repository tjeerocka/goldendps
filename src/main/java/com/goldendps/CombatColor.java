package com.goldendps;

import com.goldendps.model.AttackSource;
import com.goldendps.model.DefenceDrains;
import java.awt.Color;

/**
 * Colors by attack style, above monsters and in the panel: lowered defence like melee, lowered magic defence
 * like magic, and thralls by how they attack. The theme picks the actual colors.
 */
enum CombatColor
{
	PLAIN,
	MELEE,
	MAGIC,
	RANGED,
	HIT_CHANCE;

	private static final Color YELLOW = new Color(255, 255, 0);

	/** Null for PLAIN: the normal color of the place it is drawn. */
	Color color()
	{
		PanelTheme theme = PanelTheme.current();
		switch (this)
		{
			case MELEE:
				return theme.melee;
			case MAGIC:
				return theme.magic;
			case RANGED:
				return theme.ranged;
			case HIT_CHANCE:
				return YELLOW;
			default:
				return null;
		}
	}

	static CombatColor of(DefenceDrains.Stat stat)
	{
		return stat.isMagic() ? MAGIC : MELEE;
	}

	/** Thralls by how they attack: ghosts with magic, skeletons with ranged, zombies in melee. */
	static CombatColor ofSource(String source)
	{
		if (AttackSource.GHOSTLY_THRALL.equals(source))
		{
			return MAGIC;
		}
		if (AttackSource.SKELETAL_THRALL.equals(source))
		{
			return RANGED;
		}
		return AttackSource.ZOMBIFIED_THRALL.equals(source) ? MELEE : PLAIN;
	}
}
