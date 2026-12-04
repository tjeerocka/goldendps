package com.goldendps.model;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import org.junit.Test;

public class LandingHitsTest
{
	private final LandingHits cannon = new LandingHits();

	@Test
	public void aHitWhenTheBallLandsIsTheCannon()
	{
		cannon.lands("1:5", 102);
		assertFalse("too early", cannon.isLanding("1:5", 100));
		assertTrue(cannon.isLanding("1:5", 102));
		assertFalse("each ball counts once", cannon.isLanding("1:5", 102));
	}

	@Test
	public void aTickEarlyOrLateStillCounts()
	{
		cannon.lands("1:5", 102);
		cannon.lands("1:5", 106);
		assertTrue(cannon.isLanding("1:5", 103));
		assertTrue(cannon.isLanding("1:5", 105));
	}

	@Test
	public void otherMonstersAndOldBallsDoNotCount()
	{
		cannon.lands("1:5", 102);
		assertFalse(cannon.isLanding("1:6", 102));
		assertFalse("the ball's hitsplat never came", cannon.isLanding("1:5", 110));
		cannon.lands("1:5", 120);
		cannon.clear();
		assertFalse(cannon.isLanding("1:5", 120));
	}
}
