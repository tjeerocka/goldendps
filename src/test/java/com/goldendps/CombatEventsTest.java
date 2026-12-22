package com.goldendps;

import static com.goldendps.FakeGame.fake;
import static org.junit.Assert.assertEquals;
import com.goldendps.model.DefenceDrains;
import com.goldendps.model.FightTracker;
import com.goldendps.model.NpcStats;
import com.goldendps.model.RaidScaling;
import com.goldendps.model.TargetDamage;
import com.goldendps.model.TargetMatcher;
import com.goldendps.model.WeaponStyles;
import com.google.common.collect.ImmutableMap;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import net.runelite.api.ActorSpotAnim;
import net.runelite.api.Client;
import net.runelite.api.Hitsplat;
import net.runelite.api.HitsplatID;
import net.runelite.api.Item;
import net.runelite.api.ItemComposition;
import net.runelite.api.ItemContainer;
import net.runelite.api.NPC;
import net.runelite.api.NPCComposition;
import net.runelite.api.Player;
import net.runelite.api.Projectile;
import net.runelite.api.gameval.SpotanimID;
import org.junit.Before;
import org.junit.Test;

/** Attacks with a Lava battlestaff, from the game events to the lines of the breakdown. */
public class CombatEventsTest
{
	private static final int WEAPON_SLOT = 3;
	private static final int LAVA_BATTLESTAFF = 3053;
	private static final int AUTOCAST_SLOT = 4;
	private static final int FIRE_WAVE = 16;
	private static final int FLIGHT_TICKS = 3;

	private int tick = 100;
	private int hitpointsXp = 1000;
	private int magicXp = 1000;
	private int styleSlot = AUTOCAST_SLOT;
	private final List<ActorSpotAnim> graphics = new ArrayList<>();
	private final NPC cow = fake(NPC.class, ImmutableMap.of(
		"getIndex", () -> 7,
		"getName", () -> "Cow",
		"getComposition", () -> fake(NPCComposition.class, ImmutableMap.of()),
		"hasSpotAnim", () -> !graphics.isEmpty(),
		"getSpotAnims", () -> FakeGame.graphics(graphics)));
	private final Player you = fake(Player.class, ImmutableMap.of(
		"getName", () -> "Me",
		"getAnimation", () -> 1167,
		"getInteracting", () -> cow));
	private final Player friend = fake(Player.class, ImmutableMap.of("getId", () -> 2));
	private final FightTracker tracker = new FightTracker();
	private CombatEvents combat;

	@Before
	public void holdTheStaff() throws Exception
	{
		Item[] worn = new Item[WEAPON_SLOT + 1];
		worn[WEAPON_SLOT] = new Item(LAVA_BATTLESTAFF, 1);
		ItemContainer container = fake(ItemContainer.class, ImmutableMap.of("getItems", () -> worn));
		ItemComposition staff = fake(ItemComposition.class, ImmutableMap.of("getName", () -> "Lava battlestaff"));
		Client client = fake(Client.class, ImmutableMap.<String, Supplier<Object>>builder()
			.put("getLocalPlayer", () -> you)
			.put("getTickCount", () -> tick)
			.put("getSkillExperience[HITPOINTS]", () -> hitpointsXp)
			.put("getSkillExperience[MAGIC]", () -> magicXp)
			.put("getItemContainer", () -> container)
			.put("getItemDefinition", () -> staff)
			// every variable gives the same number here: the style slot is also "special attack off" (not 1)
			.put("getVarpValue", () -> styleSlot)
			.put("getVarbitValue", () -> FIRE_WAVE)
			.build());
		LocalHealing healing = new LocalHealing(client);
		DefenceDrains defence = new DefenceDrains(NpcStats.load(), new RaidScaling());
		TargetMatcher matcher = new TargetMatcher();
		PartyUpdates updates = new PartyUpdates(client, null, null, null, tracker, new Bosses(), matcher, defence);
		combat = new CombatEvents(client, null, null, tracker, new Bosses(), matcher, healing,
			new BarrowsTracker(null, null), null, updates, defence, new HelperHits(client), WeaponStyles.load(),
			new YourSpells(client));
	}

	@Test
	public void autocastHitsAndSplashesShowUnderTheSpell()
	{
		endTick();
		autocast(true);
		endTicks(FLIGHT_TICKS);
		hit(12);
		endTicks(2);
		autocast(false);
		splash();
		endTicks(6);
		assertEquals("[Fire Wave]", lines().keySet().toString());
		TargetDamage fireWave = lines().get("Fire Wave").values().iterator().next();
		assertEquals(12, fireWave.damage);
		assertEquals(1, fireWave.hits);
		assertEquals(1, fireWave.misses);
	}

	@Test
	public void meleeWithTheStaffShowsUnderTheStaff()
	{
		styleSlot = 0;
		combat.animationChanged(you);
		hit(5);
		endTick();
		assertEquals("[Lava battlestaff]", lines().keySet().toString());
	}

	@Test
	public void aSpecialAttackWhileAutocastingShowsUnderTheWeapon()
	{
		styleSlot = 1; // read as "special attack on" at the end of the tick
		endTick();
		styleSlot = AUTOCAST_SLOT;
		autocast(true);
		endTicks(FLIGHT_TICKS);
		hit(40);
		assertEquals("[Lava battlestaff]", lines().keySet().toString());
	}

	@Test
	public void aSplashHiddenByAnotherMageCounts()
	{
		endTick();
		autocastNextToAnotherMage(false);
		endTicks(7);
		assertHitsAndMisses(0, 1);
	}

	@Test
	public void aHiddenSplashCountsNextToALaterOne()
	{
		endTick();
		autocastNextToAnotherMage(false);
		endTicks(6);
		autocast(false);
		splash();
		endTicks(7);
		assertHitsAndMisses(0, 2);
	}

	@Test
	public void aHiddenSplashStaysWithTheSpellAfterAWeaponSwitch()
	{
		endTick();
		autocastNextToAnotherMage(false);
		endTicks(4);
		styleSlot = 0;
		combat.animationChanged(you);
		hit(5);
		endTicks(3);
		assertEquals(1, lines().get("Fire Wave").values().iterator().next().misses);
	}

	@Test
	public void anotherMagesSplashIsNotYoursWhenYouHit()
	{
		endTick();
		autocastNextToAnotherMage(true);
		splash();
		endTicks(FLIGHT_TICKS);
		hit(12);
		endTicks(7);
		assertHitsAndMisses(1, 0);
	}

	@Test
	public void aHitOnAMonsterThatGivesNoHitpointsXpIsNoMiss()
	{
		endTick();
		autocastNextToAnotherMage(false);
		endTicks(FLIGHT_TICKS);
		hit(12);
		endTicks(7);
		assertHitsAndMisses(1, 0);
	}

	private void assertHitsAndMisses(int hits, int misses)
	{
		TargetDamage fireWave = lines().get("Fire Wave").values().iterator().next();
		assertEquals("hits", hits, fireWave.hits);
		assertEquals("misses", misses, fireWave.misses);
	}

	private Map<String, Map<String, TargetDamage>> lines()
	{
		return tracker.getCurrent().players.get("Me").bySource;
	}

	private void autocast(boolean hits)
	{
		combat.animationChanged(you);
		combat.projectileMoved(fireWaveOf(you));
		getXp(hits);
	}

	/** As seen in a video: your splash does not show, and the plugin does not see that the projectile is yours. */
	private void autocastNextToAnotherMage(boolean hits)
	{
		combat.animationChanged(you);
		combat.projectileMoved(fireWaveOf(null));
		combat.projectileMoved(fireWaveOf(friend));
		getXp(hits);
	}

	private void getXp(boolean hits)
	{
		magicXp += hits ? 66 : 42;
		hitpointsXp += hits ? 16 : 0;
	}

	private Projectile fireWaveOf(Player caster)
	{
		return fake(Projectile.class, ImmutableMap.of(
			"getId", () -> SpotanimID.FIREWAVE_TRAVEL,
			"getSourceActor", () -> caster,
			"getTargetActor", () -> cow,
			"getRemainingCycles", () -> FLIGHT_TICKS * 30));
	}

	private void splash()
	{
		graphics.add(fake(ActorSpotAnim.class, ImmutableMap.of("getId", () -> SpotanimID.FAILEDSPELL_IMPACT)));
		combat.graphicChanged(cow);
	}

	private void hit(int damage)
	{
		combat.hitsplatApplied(cow, fake(Hitsplat.class, ImmutableMap.of(
			"getHitsplatType", () -> HitsplatID.DAMAGE_ME,
			"getAmount", () -> damage,
			"isMine", () -> true)));
	}

	private void endTicks(int ticks)
	{
		for (int i = 0; i < ticks; i++)
		{
			endTick();
		}
	}

	private void endTick()
	{
		combat.tick(tick);
		tick++;
	}
}
