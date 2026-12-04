package com.goldendps.model;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import org.junit.Test;

public class PuzzleNpcsTest
{
	@Test
	public void theCoxCrabsArePuzzleNpcs()
	{
		assertTrue(PuzzleNpcs.is("Jewelled Crab"));
		assertFalse(PuzzleNpcs.is("Gemstone Crab"));
		assertFalse(PuzzleNpcs.is(null));
	}
}
