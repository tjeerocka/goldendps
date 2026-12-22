package com.goldendps.model;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import java.util.Arrays;
import java.util.Collections;
import org.junit.Test;

public class SpellSplashesTest
{
	private final SpellSplashes splashes = new SpellSplashes();

	@Test
	public void simultaneousMissesRequireDistinctGraphics()
	{
		splashes.cast(10, Collections.singletonList("a"));
		splashes.otherSpell("a", 7, 12);
		splashes.otherSpell("a", 7, 12);
		assertFalse(splashes.splashed(12, "a", 1));
		assertTrue(splashes.splashed(12, "a", 2));
		assertFalse(splashes.splashed(12, "a", 2));
	}

	@Test
	public void otherPlayersSplashBeforeMyHitIsIgnored()
	{
		splashes.cast(10, Collections.singletonList("301:5"));
		splashes.otherSpell("301:5", 5, 11);
		assertFalse(splashes.splashed(11, "301:5", 1));
		splashes.landed(13, "301:5");
		splashes.expire(14);
		assertFalse(splashes.splashed(14, "301:5", 1));
		splashes.cast(15, Collections.singletonList("301:5"));
		assertTrue(splashes.splashed(16, "301:5", 1));
	}

	@Test
	public void aSplashOnTheMonsterYouCastAtIsYourMiss()
	{
		splashes.cast(10, Collections.singletonList("301:5"));
		assertTrue(splashes.splashed(12, "301:5", 1));
		assertFalse("one cast, one miss", splashes.splashed(12, "301:5", 1));
	}

	@Test
	public void aSplashOnAnotherMonsterIsNotYours()
	{
		splashes.cast(10, Collections.singletonList("301:5"));
		assertFalse(splashes.splashed(12, "301:6", 1));
	}

	@Test
	public void aCastThatLandedCannotSplashAnyMore()
	{
		splashes.cast(10, Collections.singletonList("301:5"));
		splashes.landed(12, "301:5");
		assertFalse("another player's splash", splashes.splashed(12, "301:5", 1));
	}

	@Test
	public void aSplashLongAfterTheCastIsNotYours()
	{
		splashes.cast(10, Collections.singletonList("301:5"));
		assertFalse(splashes.splashed(10 + SpellSplashes.LANDS_WITHIN_TICKS + 1, "301:5", 1));
	}

	@Test
	public void aBarrageCanSplashOnEveryMonsterItHits()
	{
		splashes.cast(10, Arrays.asList("301:5", "301:6", "301:7"));
		splashes.landed(12, "301:5");
		assertTrue(splashes.splashed(12, "301:6", 1));
		assertTrue(splashes.splashed(12, "301:7", 1));
	}

	@Test
	public void theNextCastLandingDoesNotHideItsSplash()
	{
		// from far away, the first cast lands in the same tick the second one splashes
		splashes.cast(10, Collections.singletonList("301:5"));
		splashes.cast(14, Collections.singletonList("301:5"));
		splashes.landed(14, "301:5");
		assertTrue(splashes.splashed(14, "301:5", 1));
	}

	@Test
	public void despawningClearsOnlyThatTargetsCastsAndContests()
	{
		splashes.cast(10, Arrays.asList("301:5", "301:6"));
		splashes.otherSpell("301:5", 5, 15);
		splashes.forget("301:5");
		assertFalse(splashes.splashed(11, "301:5", 1));
		assertTrue(splashes.splashed(11, "301:6", 1));
		splashes.cast(12, Collections.singletonList("301:5"));
		assertTrue(splashes.splashed(13, "301:5", 1));
	}
}
