package com.goldendps;

import com.goldendps.model.DefenceDrains;
import com.goldendps.model.DrainedNpc;
import com.goldendps.model.HitChance;
import com.goldendps.model.NpcStats;
import com.goldendps.model.PlayerState;
import com.goldendps.model.PuzzleNpcs;
import com.goldendps.model.RecentTarget;
import com.goldendps.model.TargetMatcher;
import com.goldendps.model.WeaponStyles;
import java.util.Arrays;
import net.runelite.api.Actor;
import net.runelite.api.Client;
import net.runelite.api.EquipmentInventorySlot;
import net.runelite.api.Item;
import net.runelite.api.ItemContainer;
import net.runelite.api.NPC;
import net.runelite.api.NPCComposition;
import net.runelite.api.Player;
import net.runelite.api.Prayer;
import net.runelite.api.Skill;
import net.runelite.api.WorldView;
import net.runelite.api.gameval.AnimationID;
import net.runelite.api.gameval.InventoryID;
import net.runelite.api.gameval.NpcID;
import net.runelite.api.gameval.VarPlayerID;
import net.runelite.api.gameval.VarbitID;
import net.runelite.client.game.ItemEquipmentStats;
import net.runelite.client.game.ItemManager;
import net.runelite.client.game.ItemStats;
import net.runelite.client.plugins.slayer.SlayerPluginService;

/** Your hit chance on the monster you attack, from your levels, prayers, gear and style. Client thread only. */
class TargetHitChance
{
	/** The hit chance on one monster. */
	static final class Result
	{
		final String targetKey;
		final String name;
		/** For your special attack. */
		final boolean spec;
		/** With its defence now. */
		final double now;
		/** With its full defence, before any special attack lowered it. */
		final double before;

		Result(String targetKey, String name, boolean spec, double now, double before)
		{
			this.targetKey = targetKey;
			this.name = name;
			this.spec = spec;
			this.now = now;
			this.before = before;
		}
	}

	private final Client client;
	private final ItemManager itemManager;
	private final SlayerPluginService slayer;
	private final WeaponStyles weaponStyles;
	private final DefenceDrains defence;
	private final CombatEvents combat;
	private final BossPhases phases;
	private final YourSpells spells;
	private final Bosses bosses;
	private final RecentTarget<NPC> recentTarget = new RecentTarget<>();

	TargetHitChance(Client client, ItemManager itemManager, SlayerPluginService slayer,
		WeaponStyles weaponStyles, DefenceDrains defence, CombatEvents combat, BossPhases phases, YourSpells spells,
		Bosses bosses)
	{
		this.client = client;
		this.itemManager = itemManager;
		this.slayer = slayer;
		this.weaponStyles = weaponStyles;
		this.defence = defence;
		this.combat = combat;
		this.phases = phases;
		this.spells = spells;
		this.bosses = bosses;
	}

	/** The hit chance on the monster you attack now, or null (no target, unknown monster or weapon). */
	Result now()
	{
		NPC npc = target();
		if (npc == null)
		{
			return null;
		}
		String name = Names.clean(npc.getName());
		int baseHp = BossHealth.barBaseHp(client, npc);
		String key = TargetMatcher.key(client.getWorld(), npc.getIndex());
		NpcStats.Npc stats = defence.currentStats(key, npc.getId(), name, baseHp);
		PlayerState state = readPlayer();
		// RuneLite's Slayer plugin knows the monsters of your task (none when that plugin is off)
		state.onTask = slayer.getTargets().contains(npc);
		// the health bar is in steps (often 30), so near a quarter this is a close guess
		state.targetBelowQuarterHealth = npc.getHealthRatio() >= 0 && npc.getHealthScale() > 0
			&& npc.getHealthRatio() * 4 < npc.getHealthScale();
		state.specialAttack = client.getVarpValue(VarPlayerID.SA_ATTACK) == 1;
		state.clickedSpell = combat.clickedSpell();
		state.autocastElement = spells.autocastElement();
		state.autocastDemonbane = spells.autocastDemonbane();
		state.markOfDarkness = spells.markOfDarkness();
		state.soulreaperStacks = client.getVarpValue(VarPlayerID.SOULREAPER_STACKS);
		state.inWilderness = client.getVarbitValue(VarbitID.INSIDE_WILDERNESS) == 1;
		state.standardSpellbook = client.getVarbitValue(VarbitID.SPELLBOOK) == 0;
		WeaponStyles.Style style = weaponStyles.style(state.weaponId, state.weaponName, state.styleSlot);
		if (style == null && state.clickedSpell == null)
		{
			return null;
		}
		WeaponStyles.Type type = state.clickedSpell == null ? style.type : WeaponStyles.Type.MAGIC;
		if (npc.getId() == NpcID.DOM_BOSS_SHIELDED)
		{
			double chance = HitChance.demonbane(state, type) ? 1 : 0;
			return new Result(key, name, state.specialAttack, chance, chance);
		}
		if (npc.getId() == NpcID.DOM_BOSS_BURROWED || phases.isUnshieldedDemon(npc)
			|| (type.isMelee() && guaranteedMelee(npc)))
		{
			return new Result(key, name, state.specialAttack, 1, 1);
		}
		if (stats == null)
		{
			return null;
		}
		DrainedNpc lowered = defence.get(key);
		if (npc.getId() == NpcID.YAMA)
		{
			// Another tank's selected attack style is not exposed by the client.
			Player local = client.getLocalPlayer();
			Boolean magic = null;
			if (local != null && npc.getInteracting() == local)
			{
				magic = state.clickedSpell != null || style.type == WeaponStyles.Type.MAGIC;
			}
			stats = stats.yamaPhase(npc.getHealthRatio(), npc.getHealthScale(), magic);
			if (lowered != null)
			{
				lowered.updateMagicBonus(stats.magic);
			}
		}
		int baseDefence = stats.defenceAtHealth(BossHealth.barHp(client, npc), baseHp,
			npc.getHealthRatio(), npc.getHealthScale());
		int defenceNow = lowered == null || stats.hasRule("no-defence-drain") ? baseDefence : lowered.getCurrent();
		int magicNow = lowered == null ? stats.magicLevel : lowered.getMagicCurrent();
		if (state.specialAttack && state.clickedSpell == null
			&& defence.tektonSpecSurelyHits(stats, state.weaponName, key))
		{
			return new Result(key, name, true, 1, 1);
		}
		NpcStats.Npc statsNow = lowered == null ? stats : stats.withMagicBonus(lowered.getMagicBonusCurrent());
		return new Result(key, name, state.specialAttack, HitChance.of(state, style, statsNow, defenceNow, magicNow),
			HitChance.of(state, style, stats, baseDefence, stats.magicLevel));
	}

	private static boolean guaranteedMelee(NPC npc)
	{
		if (npc.getId() == NpcID.PMOON_BOSS_ECLIPSE_CLONE)
		{
			return true;
		}
		if (npc.getId() != NpcID.TFA_BORK)
		{
			return false;
		}
		int animation = npc.getAnimation();
		return animation == AnimationID.BORK_STUNNED || animation == AnimationID.NPC_BORK_STUN01
			|| animation == AnimationID.NPC_BORK_12_CYCLE_STUN01 || animation == AnimationID.NPC_BORK_14_CYCLE_STUN01;
	}

	/** The monster you attack, or the one you attacked shortly before while it is still there. */
	private NPC target()
	{
		Player me = client.getLocalPlayer();
		Actor interacting = me == null ? null : me.getInteracting();
		NPC now = interacting instanceof NPC && canAttack((NPC) interacting) ? (NPC) interacting : null;
		boolean boss = now != null && bosses.isBoss(now.getId(), Names.clean(now.getName()));
		NPC kept = recentTarget.kept();
		return recentTarget.get(client.getTickCount(), now, boss, kept != null && !kept.isDead() && isNearby(kept));
	}

	/** Talking to an NPC also makes it the one you interact with, so only NPCs you can fight count. */
	private static boolean canAttack(NPC npc)
	{
		if (PuzzleNpcs.is(Names.clean(npc.getName())))
		{
			return false;
		}
		NPCComposition composition = npc.getTransformedComposition();
		return composition != null && Arrays.asList(composition.getActions()).contains("Attack");
	}

	private boolean isNearby(NPC npc)
	{
		WorldView wv = client.getTopLevelWorldView();
		if (wv == null)
		{
			return false;
		}
		for (NPC near : wv.npcs())
		{
			if (near == npc)
			{
				return true;
			}
		}
		return false;
	}

	private PlayerState readPlayer()
	{
		PlayerState p = new PlayerState();
		p.attack = client.getBoostedSkillLevel(Skill.ATTACK);
		p.ranged = client.getBoostedSkillLevel(Skill.RANGED);
		p.magic = client.getBoostedSkillLevel(Skill.MAGIC);
		p.styleSlot = client.getVarpValue(VarPlayerID.COM_MODE);
		for (Prayer prayer : Prayer.values())
		{
			if (client.isPrayerActive(prayer))
			{
				p.prayers.add(prayer.name());
			}
		}
		ItemContainer worn = client.getItemContainer(InventoryID.WORN);
		Item[] items = worn == null ? new Item[0] : worn.getItems();
		for (int slot = 0; slot < items.length; slot++)
		{
			int id = items[slot].getId();
			if (id <= 0)
			{
				continue;
			}
			String itemName = client.getItemDefinition(id).getName();
			p.worn.add(itemName);
			ItemStats stats = itemManager.getItemStats(id);
			if (slot == EquipmentInventorySlot.WEAPON.getSlotIdx())
			{
				p.weaponId = id;
				p.weaponName = itemName;
				p.twoHanded = stats != null && stats.getEquipment() != null && stats.getEquipment().isTwoHanded();
			}
			else if (slot == EquipmentInventorySlot.AMMO.getSlotIdx())
			{
				p.ammoId = id;
			}
			else if (slot == EquipmentInventorySlot.CAPE.getSlotIdx() && itemName.contains("Dizana's")
				&& !itemName.contains("(broken)") && !itemName.contains("(mangled)"))
			{
				ItemContainer quiver = client.getItemContainer(InventoryID.DIZANAS_QUIVER_AMMO);
				Item ammo = quiver == null ? null : quiver.getItem(0);
				p.quiverAmmoId = ammo == null ? 0 : ammo.getId();
			}
			addBonuses(p, stats);
		}
		return p;
	}

	private static void addBonuses(PlayerState p, ItemStats stats)
	{
		ItemEquipmentStats e = stats == null ? null : stats.getEquipment();
		if (e == null)
		{
			return;
		}
		p.stabBonus += e.getAstab();
		p.slashBonus += e.getAslash();
		p.crushBonus += e.getAcrush();
		p.magicBonus += e.getAmagic();
		p.rangedBonus += e.getArange();
	}
}
