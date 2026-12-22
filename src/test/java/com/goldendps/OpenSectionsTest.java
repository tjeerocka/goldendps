package com.goldendps;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import com.goldendps.OpenSections.Section;
import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

public class OpenSectionsTest
{
	private final List<String> saved = new ArrayList<>();

	@Test
	public void startsWithTheDefaults()
	{
		OpenSections sections = new OpenSections("", saved::add);
		assertTrue(sections.isOpen(Section.BOSSES));
		assertFalse(sections.isOpen(Section.MONSTERS));
	}

	@Test
	public void savesOnlyWhatDiffersFromTheDefault()
	{
		OpenSections sections = new OpenSections("", saved::add);
		sections.toggle(Section.MONSTERS);
		assertTrue(sections.isOpen(Section.MONSTERS));
		sections.toggle(Section.MONSTERS);
		assertFalse(sections.isOpen(Section.MONSTERS));
		assertEquals(List.of("MONSTERS", ""), saved);
	}

	@Test
	public void readsWhatTheOldPanelSavedAndSkipsSectionsThatAreGone()
	{
		OpenSections sections = new OpenSections("PER_HOUR,RAIDS,PLAYERS,TARGETS,MONSTER_STATS", saved::add);
		assertFalse(sections.isOpen(Section.RAIDS));
		assertTrue(sections.isOpen(Section.TARGETS));
		sections.toggle(Section.RAIDS);
		assertEquals(List.of("TARGETS"), saved);
	}
}
