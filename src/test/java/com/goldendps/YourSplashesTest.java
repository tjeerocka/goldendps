package com.goldendps;

import static com.goldendps.FakeGame.fake;
import static org.junit.Assert.assertEquals;
import com.google.common.collect.ImmutableMap;
import java.util.ArrayList;
import java.util.List;
import net.runelite.api.ActorSpotAnim;
import net.runelite.api.Client;
import net.runelite.api.NPC;
import net.runelite.api.Player;
import net.runelite.api.Projectile;
import net.runelite.api.Skill;
import net.runelite.api.gameval.SpotanimID;
import org.junit.Test;

/**
 * Which casts count as your misses. As in the game, the XP and the splash come on the tick of the cast, and a
 * spell with a projectile lands 3 ticks later.
 */
public class YourSplashesTest
{
	private static final int FLIGHT_TICKS = 3;
	private static final int STAFF_ANIMATION = 1;

	private int tick = 100;
	private int hitpointsXp = 1000;
	private int magicXp = 1000;
	private boolean dead;
	private int misses;
	private final List<ActorSpotAnim> graphics = new ArrayList<>();
	private final Player you = fake(Player.class, ImmutableMap.of("getId", () -> 1));
	private final Player friend = fake(Player.class, ImmutableMap.of("getId", () -> 2));
	private final NPC monster = fake(NPC.class, ImmutableMap.of(
		"getIndex", () -> 7,
		"isDead", () -> dead,
		"hasSpotAnim", () -> !graphics.isEmpty(),
		"getSpotAnims", () -> FakeGame.graphics(graphics)));
	private final YourSplashes splashes = new YourSplashes(fake(Client.class, ImmutableMap.of(
		"getLocalPlayer", () -> you,
		"getTickCount", () -> tick,
		"getSkillExperience[HITPOINTS]", () -> hitpointsXp,
		"getSkillExperience[MAGIC]", () -> magicXp)));

	@Test
	public void yourSplashCountsOnce()
	{
		waitTicks(1);
		castFireWave(false);
		splash();
		waitTicks(1);
		assertEquals(1, misses);
		waitTicks(6);
		assertEquals(1, misses);
	}

	@Test
	public void yourSplashCountsWhenAFriendCastsOnTheSameTick()
	{
		// both on one tile: the two spells look the same to the game
		waitTicks(1);
		castFireWave(false);
		friendsProjectile();
		splash();
		waitTicks(6);
		assertEquals(1, misses);
	}

	@Test
	public void yourSplashCountsWhenAFriendsSpellHidesIt()
	{
		waitTicks(1);
		castFireWave(false);
		friendsProjectile();
		waitTicks(6);
		assertEquals(1, misses);
	}

	@Test
	public void aFriendsSplashIsNotYoursWhenYouHit()
	{
		waitTicks(1);
		castFireWave(true);
		friendsProjectile();
		splash();
		waitTicks(FLIGHT_TICKS);
		splashes.hitLanded(tick, monster, "Fire Wave");
		friendsBarrage();
		splash();
		waitTicks(6);
		assertEquals(0, misses);
	}

	@Test
	public void aHitWithoutXpIsNoMiss()
	{
		waitTicks(1);
		castFireWave(false);
		waitTicks(FLIGHT_TICKS);
		splashes.hitLanded(tick, monster, "Fire Wave");
		waitTicks(6);
		assertEquals(0, misses);
	}

	@Test
	public void aHitPast200mHitpointsXpIsNoMiss()
	{
		hitpointsXp = 200_000_000;
		waitTicks(1);
		castFireWave(false);
		splashes.fakeXpDrop(Skill.HITPOINTS);
		friendsProjectile();
		splash();
		waitTicks(6);
		assertEquals(0, misses);
	}

	@Test
	public void aSpellOnAMonsterThatDiedFirstIsNoMiss()
	{
		waitTicks(1);
		castFireWave(false);
		waitTicks(2);
		dead = true;
		waitTicks(6);
		assertEquals(0, misses);
	}

	@Test
	public void yourBarrageSplashCountsNextToAFriendsSpell()
	{
		waitTicks(1);
		castBarrage(false);
		friendsProjectile();
		splash();
		waitTicks(6);
		assertEquals(1, misses);
	}

	@Test
	public void yourBarrageMissCountsOnceWhenItsSplashIsHidden()
	{
		waitTicks(1);
		castBarrage(false);
		friendsProjectile();
		waitTicks(7);
		assertEquals(1, misses);
	}

	@Test
	public void aSpellWithoutATargetIsNoMiss()
	{
		// Vengeance gives Magic XP and has an animation, also while you autocast at a monster
		waitTicks(1);
		splashes.utilitySpellClicked(tick);
		waitTicks(1);
		splashes.yourCast(tick, monster, STAFF_ANIMATION, "Fire Wave");
		magicXp += 112;
		waitTicks(7);
		assertEquals(0, misses);
	}

	@Test
	public void anAnimationWithoutMagicXpIsNoMiss()
	{
		// you block a hit of the monster with your staff in hand
		waitTicks(1);
		splashes.yourCast(tick, monster, STAFF_ANIMATION, "Fire Wave");
		waitTicks(7);
		assertEquals(0, misses);
	}

	@Test
	public void aFriendsSplashIsNotYoursWhenYourBarrageHits()
	{
		waitTicks(1);
		castBarrage(true);
		friendsProjectile();
		splash();
		waitTicks(6);
		assertEquals(0, misses);
	}

	private void castFireWave(boolean hits)
	{
		splashes.yourCast(tick, monster, STAFF_ANIMATION, "Fire Wave");
		splashes.yourProjectile(fireWaveOf(you));
		magicXp += 42;
		hitpointsXp += hits ? 8 : 0;
	}

	private void castBarrage(boolean hits)
	{
		splashes.yourCast(tick, monster, YourSplashes.AREA_SPELL_ANIMATION, "Ice Barrage");
		magicXp += 52;
		hitpointsXp += hits ? 30 : 0;
	}

	private void friendsProjectile()
	{
		splashes.otherProjectile(fireWaveOf(friend));
	}

	private void friendsBarrage()
	{
		splashes.otherCast(friend, monster, YourSplashes.AREA_SPELL_ANIMATION);
	}

	private void splash()
	{
		int start = tick;
		graphics.add(fake(ActorSpotAnim.class, ImmutableMap.of(
			"getId", () -> SpotanimID.FAILEDSPELL_IMPACT,
			"getStartCycle", () -> start)));
		splashes.graphicChanged(monster);
	}

	private void waitTicks(int ticks)
	{
		for (int i = 0; i < ticks; i++)
		{
			misses += splashes.yourSplashes(tick).size();
			tick++;
		}
	}

	private Projectile fireWaveOf(Player caster)
	{
		return fake(Projectile.class, ImmutableMap.of(
			"getId", () -> SpotanimID.FIREWAVE_TRAVEL,
			"getSourceActor", () -> caster,
			"getTargetActor", () -> monster,
			"getRemainingCycles", () -> FLIGHT_TICKS * 30));
	}
}
