package com.goldendps.model;

/** NPCs you hit to solve a puzzle, not to fight: they count for nothing, not even your accuracy. */
public final class PuzzleNpcs
{
	/** The Chambers of Xeric crab room: hits change the crab's colour or stun it. */
	private static final String JEWELLED_CRAB = "Jewelled Crab";

	private PuzzleNpcs()
	{
	}

	public static boolean is(String npcName)
	{
		return JEWELLED_CRAB.equalsIgnoreCase(npcName);
	}
}
