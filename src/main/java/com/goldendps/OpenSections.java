package com.goldendps;

import java.util.EnumSet;
import java.util.Set;
import java.util.function.Consumer;

/** Which sections of the panel are open. Only what differs from the default is saved. */
class OpenSections
{
	/** The names are saved: do not rename them. */
	enum Section
	{
		CHESTS(true),
		RAIDS(true),
		BOSSES(true),
		MONSTERS(false),
		FIGHT_MORE(false),
		BOSS_TIMES(true),
		TARGETS(false);

		private final boolean openByDefault;

		Section(boolean openByDefault)
		{
			this.openByDefault = openByDefault;
		}
	}

	private final Set<Section> toggled = EnumSet.noneOf(Section.class);
	private final Consumer<String> save;

	/**
	 * @param saved section names, comma separated; names of sections that no longer exist are skipped
	 * @param save  gets the new names after every change
	 */
	OpenSections(String saved, Consumer<String> save)
	{
		this.save = save;
		for (String name : saved.split(","))
		{
			for (Section section : Section.values())
			{
				if (section.name().equals(name))
				{
					toggled.add(section);
				}
			}
		}
	}

	boolean isOpen(Section section)
	{
		return section.openByDefault != toggled.contains(section);
	}

	void toggle(Section section)
	{
		if (!toggled.remove(section))
		{
			toggled.add(section);
		}
		StringBuilder names = new StringBuilder();
		for (Section s : toggled)
		{
			names.append(names.length() > 0 ? "," : "").append(s.name());
		}
		save.accept(names.toString());
	}
}
