package com.goldendps;

import static com.goldendps.PanelWidgets.bold;
import static com.goldendps.PanelWidgets.column;
import static com.goldendps.PanelWidgets.heading;
import static com.goldendps.PanelWidgets.line;
import static com.goldendps.PanelWidgets.note;
import static com.goldendps.PanelWidgets.section;
import static com.goldendps.PanelWidgets.toggleRow;
import com.goldendps.OpenSections.Section;
import com.goldendps.model.Format;
import com.goldendps.model.KillRates;
import com.goldendps.model.MonsterStats;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import net.runelite.client.ui.DynamicGridLayout;

/** The Stats tab: kills per hour, and your bests and stats per monster. Swing thread only. */
class StatsTab extends JPanel
{
	private final GoldenDpsPlugin plugin;
	private final OpenSections sections;
	private final JPanel rates = column(4);
	private final JLabel monstersHeading = heading("");
	private final JTextField search = new JTextField();
	/**
	 * Built again only for new stats, or after you searched, opened or closed something: the panel runs on the
	 * Swing thread, which also handles the game's mouse, so needless work makes turning the camera stutter.
	 */
	private final JPanel monsterList = column(4);
	private List<MonsterStats.Entry> monsters = new ArrayList<>();
	/** Monsters that show their card, and weapons that show their accuracy (this session only). */
	private final Set<String> openMonsters = new HashSet<>();
	private final Set<String> openSources = new HashSet<>();

	StatsTab(GoldenDpsPlugin plugin, OpenSections sections)
	{
		this.plugin = plugin;
		this.sections = sections;
		setLayout(new DynamicGridLayout(0, 1, 0, 4));
		setOpaque(false);
		search.setBackground(PanelTheme.current().control);
		search.setToolTipText("Type a part of a monster's name");
		search.putClientProperty("JTextField.placeholderText", "Search a monster...");
		search.getDocument().addDocumentListener(new DocumentListener()
		{
			@Override
			public void insertUpdate(DocumentEvent e)
			{
				showMonsters();
			}

			@Override
			public void removeUpdate(DocumentEvent e)
			{
				showMonsters();
			}

			@Override
			public void changedUpdate(DocumentEvent e)
			{
				// only for text with a style
			}
		});
		add(rates);
		add(monstersHeading);
		add(search);
		add(monsterList);
		showMonsters();
	}

	void update(GoldenDpsPanel.Data d)
	{
		showRates(d.killRates);
		if (d.monsters != monsters)
		{
			monsters = d.monsters;
			showMonsters();
		}
	}

	private void showRates(List<KillRates.Rate> killRates)
	{
		rates.removeAll();
		rates.add(heading("Per hour (this session)"));
		if (killRates.isEmpty())
		{
			rates.add(note("No kills yet."));
		}
		addRates("Chests", killRates, KillRates.Kind.RUN, Section.CHESTS);
		addRates("Raids", killRates, KillRates.Kind.RAID, Section.RAIDS);
		addRates("Bosses", killRates, KillRates.Kind.BOSS, Section.BOSSES);
		addRates("Monsters", killRates, KillRates.Kind.MONSTER, Section.MONSTERS);
		rates.revalidate();
		rates.repaint();
	}

	/** One card per kind: "Vorkath    12 kc  18.5/hr". */
	private void addRates(String title, List<KillRates.Rate> killRates, KillRates.Kind kind, Section section)
	{
		List<KillRates.Rate> shown = killRates.stream().filter(r -> r.kind == kind).collect(Collectors.toList());
		if (shown.isEmpty())
		{
			return;
		}
		boolean open = sections.isOpen(section);
		JPanel card = section(1);
		card.add(toggleRow(bold(title + " (" + shown.size() + ")", PanelTheme.current().value), open, () ->
		{
			sections.toggle(section);
			plugin.requestPanelUpdate();
		}));
		if (open)
		{
			shown.forEach(rate -> card.add(rateLine(rate)));
		}
		rates.add(card);
	}

	private static JComponent rateLine(KillRates.Rate rate)
	{
		JComponent line = line(rate.name, rate.kills + " kc  " + String.format("%.1f/hr", rate.perHour));
		String counted = rate.kind == KillRates.Kind.RAID ? " completions"
			: rate.kind == KillRates.Kind.RUN ? " chests"
			: " kills";
		line.setToolTipText(rate.name + ": " + rate.kills + counted + ", average " + Format.duration(rate.averageMs));
		return line;
	}

	/** Every monster you killed that fits the search; a click opens its personal bests and stats. */
	void showMonsters()
	{
		monstersHeading.setText("Monster stats (" + monsters.size() + ")");
		monsterList.removeAll();
		List<MonsterStats.Entry> found = matching(monsters, search.getText());
		if (found.isEmpty())
		{
			monsterList.add(note(monsters.isEmpty() ? "No kills yet." : "No monster with that name."));
		}
		else
		{
			JPanel card = section(3);
			for (MonsterStats.Entry e : found)
			{
				boolean open = openMonsters.contains(e.name);
				card.add(MonsterCards.row(e, open, () -> toggle(openMonsters, e.name)));
				if (open)
				{
					card.add(MonsterCards.stats(e, openSources, source -> toggle(openSources, source),
						() -> confirmReset(e.name)));
				}
			}
			monsterList.add(card);
			PanelWidgets.rightClickMenu(monsterList, "Reset all monster stats", this::confirmResetAll);
		}
		monsterList.revalidate();
		monsterList.repaint();
	}

	/** The monsters with this text in their name, in any case. */
	static List<MonsterStats.Entry> matching(List<MonsterStats.Entry> monsters, String text)
	{
		String wanted = text.trim().toLowerCase(Locale.ROOT);
		return monsters.stream()
			.filter(m -> m.name.toLowerCase(Locale.ROOT).contains(wanted))
			.collect(Collectors.toList());
	}

	private void toggle(Set<String> names, String name)
	{
		if (!names.remove(name))
		{
			names.add(name);
		}
		showMonsters();
	}

	private void confirmReset(String name)
	{
		if (PanelWidgets.askYes(this, "Delete the personal bests and stats of " + name + "?"))
		{
			plugin.resetMonster(name);
		}
	}

	/** Asked twice: it deletes every personal best, and that cannot be undone. */
	private void confirmResetAll()
	{
		if (PanelWidgets.askYes(this, "Delete the personal bests and stats of every monster, raid and Barrows run?")
			&& PanelWidgets.askYes(this, "Are you sure? This cannot be undone."))
		{
			plugin.resetAllMonsters();
		}
	}
}
