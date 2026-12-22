package com.goldendps;

import com.goldendps.model.DefenceDrains;
import com.goldendps.model.TargetMatcher;
import java.util.HashSet;
import java.util.Set;
import net.runelite.api.Actor;
import net.runelite.api.Client;
import net.runelite.api.NPC;
import net.runelite.api.gameval.AnimationID;
import net.runelite.api.gameval.NpcID;
import net.runelite.api.gameval.SpotanimID;
import net.runelite.api.gameval.VarbitID;

/**
 * Boss moments that change lowered Defence or how a boss is hit: Bloat, Sotetseg, Vasa, Vanguards and Kephri
 * get their Defence back, Zulrah recovers nothing while it dives, the Wardens and Araxxor enrage, and Tormented
 * demons drop their shield. Client thread only.
 */
class BossPhases
{
	private final Client client;
	private final DefenceDrains defence;

	private NPC sleepingBloat;
	private NPC healingVasa;
	private boolean inMaze;
	private final Set<NPC> unshieldedDemons = new HashSet<>();

	BossPhases(Client client, DefenceDrains defence)
	{
		this.client = client;
		this.defence = defence;
	}

	void animationChanged(Actor actor)
	{
		if (!(actor instanceof NPC))
		{
			return;
		}
		NPC npc = (NPC) actor;
		int animation = npc.getAnimation();
		if (animation == AnimationID.TOB_BLOAT_SLEEP)
		{
			sleepingBloat = npc;
		}
		else if (animation == AnimationID.SNAKEBOSS_SINKFAST || animation == AnimationID.SNAKEBOSS_EMERGEFAST)
		{
			defence.zulrahDive(key(npc), client.getTickCount(), animation == AnimationID.SNAKEBOSS_SINKFAST);
		}
		else if (animation == AnimationID.NPC_WARDENS_ENRAGING01 || animation == AnimationID.NPC_WARDENS_ENRAGED01
			|| animation == AnimationID.NPC_ARAXXOR_01_ENRAGE_TRANSITION_01
			|| animation == AnimationID.NPC_ARAXXOR_01_ENRAGE_TRANSITION_02
			|| animation == AnimationID.NPC_ARAXXOR_01_ATTACK_MELEE_ENRAGED_01)
		{
			defence.enrage(key(npc), npc.getId());
		}
	}

	/** The shield of a Tormented demon. A missing shield graphic alone is not proof that the shield dropped. */
	void graphicChanged(Actor actor)
	{
		if (!(actor instanceof NPC))
		{
			return;
		}
		NPC npc = (NPC) actor;
		if (npc.getId() != NpcID.TORMENTED_DEMON_1 && npc.getId() != NpcID.TORMENTED_DEMON_2)
		{
			return;
		}
		if (npc.hasSpotAnim(SpotanimID.LUC2_UNDEAD_DEMON_SHIELD_RESTORE_SPOT)
			|| npc.hasSpotAnim(SpotanimID.LUC2_UNDEAD_DEMON_SHIELD_RESTORE_SPOT_BIG)
			|| npc.hasSpotAnim(SpotanimID.LUC2_UNDEAD_DEMON_SHIELD_SPOT))
		{
			unshieldedDemons.remove(npc);
		}
		else if (npc.hasSpotAnim(SpotanimID.LUC2_UNDEAD_DEMON_SHIELD_DEPLETE_SPOT))
		{
			unshieldedDemons.add(npc);
		}
	}

	/**
	 * Vasa has all its Defence back when it leaves a crystal (OSRS Wiki, User:Orion/Regen). Vanguards that walk
	 * and Kephri when she enrages start again with their full Defence.
	 */
	void npcChanged(NPC npc)
	{
		if (npc.getId() == NpcID.RAIDS_VASANISTIRIO_HEALING)
		{
			healingVasa = npc;
		}
		else if (npc == healingVasa)
		{
			healingVasa = null;
			defence.restoreDefence(key(npc));
		}
		if (npc.getId() == NpcID.RAIDS_VANGUARD_WALKING || npc.getId() == NpcID.TOA_KEPHRI_BOSS_ENRAGE)
		{
			defence.remove(key(npc));
		}
	}

	/** Sotetseg's maze and Bloat waking up restore their Defence. */
	void tick()
	{
		boolean maze = client.getVarbitValue(VarbitID.TOB_CLIENT_WAVEPROGRESS_TYPE) == 2;
		if (maze && !inMaze)
		{
			defence.sotetsegMaze();
		}
		inMaze = maze;
		if (sleepingBloat != null && sleepingBloat.getAnimation() != AnimationID.TOB_BLOAT_SLEEP)
		{
			defence.restoreDefence(key(sleepingBloat));
			sleepingBloat = null;
		}
	}

	boolean isUnshieldedDemon(NPC npc)
	{
		return unshieldedDemons.contains(npc);
	}

	void despawned(NPC npc)
	{
		unshieldedDemons.remove(npc);
		if (npc == healingVasa)
		{
			healingVasa = null;
		}
		if (npc == sleepingBloat)
		{
			sleepingBloat = null;
		}
	}

	void reset()
	{
		sleepingBloat = null;
		healingVasa = null;
		inMaze = false;
		unshieldedDemons.clear();
	}

	private String key(NPC npc)
	{
		return TargetMatcher.key(client.getWorld(), npc.getIndex());
	}
}
