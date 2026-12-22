package com.goldendps;

import com.goldendps.model.FightReport;
import com.goldendps.model.KillRates;
import com.goldendps.model.MonsterStats;
import java.awt.BorderLayout;
import java.awt.GridLayout;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.border.EmptyBorder;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.ui.FontManager;
import net.runelite.client.ui.PluginPanel;

/** The side panel: its tabs, of which only the open one is kept up to date. Swing thread only. */
class GoldenDpsPanel extends PluginPanel
{
	/** Your hit chance, or a monster with lowered defence and the special attacks that did it. */
	static final class DefenceLine
	{
		final String label;
		final String value;
		final CombatColor color;

		DefenceLine(String label, String value, CombatColor color)
		{
			this.label = label;
			this.value = value;
			this.color = color;
		}
	}

	/** Everything the panel shows, built on the client thread. */
	static class Data
	{
		List<FightChooser.Choice> choices = new ArrayList<>();
		FightReport report;
		boolean running;
		boolean paused;
		boolean bossOnly;
		String endReason;
		int fights;
		long startMs;
		GoldenDpsPartyPanel.View party = new GoldenDpsPartyPanel.View();
		/** Boss damage over the boss time; null without a boss or in boss-only mode. */
		FightReport bossReport;
		/** {label, value} lines comparing a boss kill with the personal bests. */
		List<String[]> killLines = new ArrayList<>();
		/** In a raid: {boss, time, "PB 1:50" / "NEW PB!" / ""} for every boss so far. */
		List<String[]> bossTimes = new ArrayList<>();
		/** Your hit chance and the monsters whose defence special attacks lowered; empty for an older fight. */
		List<DefenceLine> defence = new ArrayList<>();
		/**
		 * Every monster, raid and Barrows run with its personal bests and stats, last kill first. Transient: the
		 * plugin compares the rest as JSON and this list by reference.
		 */
		transient List<MonsterStats.Entry> monsters = new ArrayList<>();
		List<KillRates.Rate> killRates = new ArrayList<>();
		/** The live Barrows run time, or null without a run. */
		String barrowsRunTime;
		boolean barrowsRunPaused;
	}

	private enum Tab
	{
		FIGHT("Fight"),
		STATS("Stats"),
		PARTY("Party");

		private final String title;

		Tab(String title)
		{
			this.title = title;
		}
	}

	private final GoldenDpsPlugin plugin;
	private final FightTab fightTab;
	private final StatsTab statsTab;
	private final GoldenDpsPartyPanel partyTab;
	private final Map<Tab, JComponent> tabs = new EnumMap<>(Tab.class);
	private final Map<Tab, JButton> tabButtons = new EnumMap<>(Tab.class);
	private Tab openTab;
	private volatile boolean active;

	GoldenDpsPanel(GoldenDpsPlugin plugin)
	{
		this.plugin = plugin;
		OpenSections sections = new OpenSections(plugin.panelToggles(), plugin::savePanelToggles);
		fightTab = new FightTab(plugin, sections);
		statsTab = new StatsTab(plugin, sections);
		partyTab = new GoldenDpsPartyPanel(plugin);
		tabs.put(Tab.FIGHT, fightTab);
		tabs.put(Tab.STATS, statsTab);
		tabs.put(Tab.PARTY, partyTab);

		setBorder(new EmptyBorder(8, 8, 8, 8));
		fillBackground();
		setLayout(new BorderLayout(0, 8));
		// not a CardLayout: that makes every tab as tall as the tallest one
		JPanel content = new JPanel();
		content.setLayout(new BoxLayout(content, BoxLayout.Y_AXIS));
		content.setOpaque(false);
		tabs.values().forEach(content::add);
		add(tabBar(), BorderLayout.NORTH);
		add(content, BorderLayout.CENTER);
		show(Tab.FIGHT);
	}

	/** RuneLite's panel around this one also takes the color: it shows under a tab that is shorter than the window. */
	private void fillBackground()
	{
		setBackground(PanelTheme.current().background);
		getParent().setBackground(PanelTheme.current().background);
	}

	private JComponent tabBar()
	{
		JPanel bar = new JPanel(new GridLayout(1, 0));
		bar.setOpaque(false);
		for (Tab tab : Tab.values())
		{
			JButton b = new JButton(tab.title);
			b.setFocusable(false);
			b.setContentAreaFilled(false);
			b.setFont(FontManager.getRunescapeBoldFont());
			b.addActionListener(e ->
			{
				show(tab);
				plugin.requestPanelUpdate();
			});
			tabButtons.put(tab, b);
			bar.add(b);
		}
		return bar;
	}

	private void show(Tab tab)
	{
		openTab = tab;
		tabs.forEach((t, content) -> content.setVisible(t == tab));
		styleTabs();
	}

	private void styleTabs()
	{
		PanelTheme theme = PanelTheme.current();
		tabButtons.forEach((tab, b) ->
		{
			boolean open = tab == openTab;
			b.setForeground(open ? theme.heading : theme.label);
			b.setBorder(BorderFactory.createCompoundBorder(
				BorderFactory.createMatteBorder(0, 0, 2, 0, open ? theme.heading : ColorScheme.MEDIUM_GRAY_COLOR),
				BorderFactory.createEmptyBorder(4, 0, 4, 0)));
		});
	}

	@Override
	public void onActivate()
	{
		active = true;
		plugin.requestPanelUpdate();
	}

	@Override
	public void onDeactivate()
	{
		active = false;
	}

	/** Safe to call from any thread. */
	boolean isPanelOpen()
	{
		return active;
	}

	/** The fight you picked. Safe to call from any thread. */
	String getSelectedId()
	{
		return fightTab.selectedId();
	}

	void setPartyName(String name)
	{
		partyTab.setPartyName(name);
	}

	void update(Data d)
	{
		switch (openTab)
		{
			case FIGHT:
				fightTab.update(d);
				break;
			case STATS:
				statsTab.update(d);
				break;
			case PARTY:
				partyTab.update(d.party);
				break;
		}
	}

	/** A new theme: what is built so far takes its colors, and the monster stats are built again. */
	void recolor(PanelTheme from, PanelTheme to)
	{
		PanelWidgets.recolor(this, from, to);
		fillBackground();
		styleTabs();
		statsTab.showMonsters();
		repaint();
	}
}
