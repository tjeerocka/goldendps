package com.goldendps;

import static com.goldendps.PanelWidgets.button;
import static com.goldendps.PanelWidgets.column;
import static com.goldendps.PanelWidgets.heading;
import static com.goldendps.PanelWidgets.menuButton;
import static com.goldendps.PanelWidgets.menuItem;
import static com.goldendps.PanelWidgets.note;
import static com.goldendps.PanelWidgets.toggleHeading;
import com.goldendps.OpenSections.Section;
import com.goldendps.model.FightReport;
import com.goldendps.model.PlayerKind;
import java.awt.BorderLayout;
import java.awt.GridLayout;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JMenuItem;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JToggleButton;
import javax.swing.SwingConstants;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.ui.DynamicGridLayout;
import net.runelite.client.ui.FontManager;

/** The Fight tab: one fight with its players, and the buttons for it. Swing thread only. */
class FightTab extends JPanel
{
	private final GoldenDpsPlugin plugin;
	private final OpenSections sections;
	private final FightChooser chooser;
	private final JToggleButton bossOnly = new JToggleButton("Boss only");
	private final JPanel summary = column(4);
	private final JPanel details = column(4);
	/** Players that are open or closed against the default, which is only you open (this session only). */
	private final Set<String> toggledPlayers = new HashSet<>();
	/** Weapons that show their accuracy (this session only). */
	private final Set<String> openSources = new HashSet<>();

	FightTab(GoldenDpsPlugin plugin, OpenSections sections)
	{
		this.plugin = plugin;
		this.sections = sections;
		chooser = new FightChooser(plugin::requestPanelUpdate);
		chooser.setBackground(PanelTheme.current().control);
		// before the buttons get their font: the first color puts back the default one
		useThemeColors();
		setLayout(new DynamicGridLayout(0, 1, 0, 8));
		setOpaque(false);
		add(chooserRow());
		add(summary);
		add(buttons());
		add(details);
		summary.add(note("No fights yet. Hit something!"));
	}

	private void useThemeColors()
	{
		PanelWidgets.lookAndFeelColor(bossOnly, "selectedForeground", PanelTheme.current().heading);
		PanelWidgets.lookAndFeelColor(chooser, "buttonBackground", PanelTheme.current().control);
	}

	private JComponent chooserRow()
	{
		JMenuItem delete = menuItem("Delete all saved fights...", "Your personal bests and monster stats stay",
			this::confirmClearHistory);
		delete.setForeground(ColorScheme.PROGRESS_ERROR_COLOR);
		JPopupMenu menu = new JPopupMenu();
		menu.add(menuItem("New session", "Start a new session total", plugin::resetSession));
		menu.add(delete);
		JPanel row = new JPanel(new BorderLayout(4, 0));
		row.setOpaque(false);
		row.add(chooser, BorderLayout.CENTER);
		JButton menuButton = menuButton("...", "New session or delete the saved fights", menu);
		menuButton.setFont(FontManager.getRunescapeBoldFont());
		row.add(menuButton, BorderLayout.EAST);
		return row;
	}

	private JComponent buttons()
	{
		PanelWidgets.styleButton(bossOnly, "Count only the damage on bosses");
		bossOnly.addActionListener(e -> plugin.setBossOnly(bossOnly.isSelected()));
		JPopupMenu report = new JPopupMenu();
		for (ReportKind kind : ReportKind.values())
		{
			String tooltip = "Send the top 5 (" + kind.label.toLowerCase() + ") of the shown fight to your party chat";
			report.add(menuItem(kind.label, tooltip, () -> plugin.reportPanelToParty(kind)));
		}
		JPanel row = new JPanel(new GridLayout(1, 3, 4, 0));
		row.setOpaque(false);
		row.add(bossOnly);
		row.add(button("End fight", "End the running fight now", plugin::endFight));
		JButton reportButton = menuButton("Report", "Send this fight to your party chat", report);
		reportButton.setIcon(new ArrowIcon(true));
		reportButton.setHorizontalTextPosition(SwingConstants.LEADING);
		row.add(reportButton);
		return row;
	}

	private void confirmClearHistory()
	{
		if (PanelWidgets.askYes(this, "Delete all saved fights for this account?"))
		{
			plugin.clearHistory();
		}
	}

	/** Safe to call from any thread. */
	String selectedId()
	{
		return chooser.selectedId();
	}

	void update(GoldenDpsPanel.Data d)
	{
		chooser.showChoices(d.choices);
		bossOnly.setSelected(d.bossOnly);
		useThemeColors();
		summary.removeAll();
		details.removeAll();
		if (d.barrowsRunTime != null)
		{
			summary.add(FightCards.barrowsRun(d));
		}
		if (d.report == null)
		{
			summary.add(note(FightChooser.SESSION.equals(selectedId()) ? "No fights in this session yet."
				: "No fights yet. Hit something!"));
		}
		else
		{
			summary.add(FightCards.summary(d, sections.isOpen(Section.FIGHT_MORE), () -> toggle(Section.FIGHT_MORE)));
			addBossTimes(d.bossTimes);
			addPlayers(d);
			addTargets(d.report.getTargets());
		}
		revalidate();
		repaint();
	}

	private void addBossTimes(List<String[]> bossTimes)
	{
		if (!bossTimes.isEmpty() && addToggleHeading("Boss times", bossTimes.size(), Section.BOSS_TIMES))
		{
			details.add(FightCards.bossTimes(bossTimes));
		}
	}

	private void addPlayers(GoldenDpsPanel.Data d)
	{
		List<FightReport.PlayerRow> rows = new ArrayList<>(d.report.getRows());
		if (rows.isEmpty())
		{
			return;
		}
		rows.sort((a, b) -> Long.compare(b.damage, a.damage));
		details.add(heading(d.report.isSolo() ? "Details" : "Players (" + rows.size() + ")"));
		for (FightReport.PlayerRow row : rows)
		{
			boolean open = (row.kind == PlayerKind.LOCAL) != toggledPlayers.contains(row.name);
			FightReport.PlayerRow bossRow = d.bossReport == null ? null : d.bossReport.row(row.name);
			details.add(FightCards.player(row, bossRow, open, () -> toggle(toggledPlayers, row.name),
				openSources, source -> toggle(openSources, source)));
		}
	}

	private void addTargets(List<FightReport.TargetRow> targets)
	{
		if (!targets.isEmpty() && addToggleHeading("Damage per target", targets.size(), Section.TARGETS))
		{
			targets.forEach(target -> details.add(FightCards.target(target)));
		}
	}

	/** @return true when the section is open */
	private boolean addToggleHeading(String title, int count, Section section)
	{
		boolean open = sections.isOpen(section);
		details.add(toggleHeading(title + " (" + count + ")", open, () -> toggle(section)));
		return open;
	}

	private void toggle(Section section)
	{
		sections.toggle(section);
		plugin.requestPanelUpdate();
	}

	private void toggle(Set<String> names, String name)
	{
		if (!names.remove(name))
		{
			names.add(name);
		}
		plugin.requestPanelUpdate();
	}
}
