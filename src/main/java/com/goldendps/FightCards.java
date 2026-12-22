package com.goldendps;

import static com.goldendps.PanelWidgets.bold;
import static com.goldendps.PanelWidgets.column;
import static com.goldendps.PanelWidgets.line;
import static com.goldendps.PanelWidgets.row;
import static com.goldendps.PanelWidgets.section;
import static com.goldendps.PanelWidgets.separator;
import static com.goldendps.PanelWidgets.small;
import static com.goldendps.SourceLines.amountAndPercent;
import com.goldendps.model.AttackSource;
import com.goldendps.model.FightReport;
import com.goldendps.model.Format;
import com.goldendps.model.PlayerKind;
import com.goldendps.model.TargetDamage;
import java.awt.BorderLayout;
import java.awt.Color;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import net.runelite.client.ui.FontManager;

/** The cards of the Fight tab: the summary, one per player and one per target. Swing thread only. */
final class FightCards
{
	private static final DateTimeFormatter STARTED = DateTimeFormatter.ofPattern("dd MMM HH:mm");
	/** Twice the size the game font is drawn for, so its pixels stay sharp. */
	private static final float BIG_FONT_SIZE = 32;

	private FightCards()
	{
	}

	/** The time of the running Barrows run. */
	static JPanel barrowsRun(GoldenDpsPanel.Data d)
	{
		JPanel card = section(1);
		card.add(line("Barrows run", (d.barrowsRunPaused ? "paused " : "") + d.barrowsRunTime,
			d.barrowsRunPaused ? Color.YELLOW : PanelTheme.current().heading));
		return card;
	}

	/** A raid's bosses with their times and how each compares with its PB. */
	static JPanel bossTimes(List<String[]> bossTimes)
	{
		JPanel card = section(1);
		for (String[] boss : bossTimes)
		{
			String tag = boss[2];
			Color highlight = tag.startsWith("NEW") ? PanelTheme.current().heading : null;
			card.add(line(boss[0], boss[1] + (tag.isEmpty() ? "" : "  " + tag), highlight));
		}
		return card;
	}

	/** The main numbers of the fight. "More" opens the ones you need less often. */
	static JPanel summary(GoldenDpsPanel.Data d, boolean moreOpen, Runnable toggleMore)
	{
		FightReport r = d.report;
		JPanel card = section(1);
		card.add(row(bold(r.getTitle(), PanelTheme.current().heading), small(state(d), PanelTheme.current().label)));
		card.add(mainNumbers(r));
		card.add(separator());
		FightReport.PlayerRow topHit = r.topHit();
		if (topHit != null)
		{
			card.add(line("Max hit", topHit.biggestHit + (r.isSolo() ? "" : " (" + topHit.name + ")")));
		}
		for (GoldenDpsPanel.DefenceLine l : d.defence)
		{
			card.add(line(l.label, l.value, l.color.color()));
		}
		for (String[] killLine : d.killLines)
		{
			String value = killLine[1];
			card.add(line(killLine[0], value, value.contains("NEW") ? PanelTheme.current().heading : null));
		}
		card.add(PanelWidgets.toggleRow(small("More", PanelTheme.current().label), moreOpen, toggleMore));
		if (moreOpen)
		{
			addMore(card, d);
		}
		return card;
	}

	private static String state(GoldenDpsPanel.Data d)
	{
		if (d.fights > 0)
		{
			return d.fights + (d.fights == 1 ? " fight" : " fights");
		}
		return d.paused ? "paused" : d.running ? "live" : "ended";
	}

	/** DPS in big, with the damage and the time next to it. */
	private static JComponent mainNumbers(FightReport r)
	{
		PanelTheme theme = PanelTheme.current();
		JLabel dps = bold(Format.dps(r.getGroupDps()), theme.value);
		dps.setFont(dps.getFont().deriveFont(BIG_FONT_SIZE));
		JPanel left = column(0);
		left.add(dps);
		left.add(small(r.isSolo() ? "DPS" : "Group DPS", theme.label));
		JPanel right = column(2);
		right.add(row(small("Damage", theme.label), mainNumber(Format.amount(r.getTotalDamage()))));
		right.add(row(small("Time", theme.label), mainNumber(Format.preciseDuration(r.getDurationMs()))));
		JPanel numbers = new JPanel(new BorderLayout(16, 0));
		numbers.setOpaque(false);
		numbers.add(left, BorderLayout.WEST);
		numbers.add(right, BorderLayout.CENTER);
		return numbers;
	}

	/** Not in bold: that font leaves a gap in times ("1:47.4 0"). */
	private static JLabel mainNumber(String text)
	{
		JLabel l = small(text, PanelTheme.current().value);
		l.setFont(FontManager.getRunescapeFont());
		return l;
	}

	private static void addMore(JPanel card, GoldenDpsPanel.Data d)
	{
		card.add(line("Started", STARTED.format(Instant.ofEpochMilli(d.startMs).atZone(ZoneId.systemDefault()))));
		if (d.endReason != null && d.fights == 0)
		{
			card.add(line("Ended", d.endReason));
		}
		if (bossDiffers(d))
		{
			card.add(line("Boss time", Format.preciseDuration(d.bossReport.getDurationMs())));
			card.add(line("Boss damage", Format.amount(d.bossReport.getTotalDamage())));
			card.add(line("Boss DPS", Format.dps(d.bossReport.getGroupDps())));
		}
	}

	/** Boss lines only when they say something else than the fight lines (other targets were hit too). */
	private static boolean bossDiffers(GoldenDpsPanel.Data d)
	{
		return d.bossReport != null && (d.bossReport.getTotalDamage() != d.report.getTotalDamage()
			|| d.bossReport.getDurationMs() != d.report.getDurationMs());
	}

	/**
	 * One player: damage, DPS, accuracy and max hit. A click opens the weapons, healing and damage taken.
	 * @param bossRow the player's damage on bosses, or null
	 */
	static JPanel player(FightReport.PlayerRow row, FightReport.PlayerRow bossRow, boolean open, Runnable toggle,
		Set<String> openSources, Consumer<String> toggleSource)
	{
		PanelTheme theme = PanelTheme.current();
		boolean you = row.kind == PlayerKind.LOCAL;
		JLabel name = small((row.isEstimate() ? "~" : "") + row.name + (you ? " (you)" : row.isEstimate() ? " (guess)"
			: ""), you ? theme.heading : row.kind == PlayerKind.PARTY ? theme.value : theme.label);
		JLabel damage = small(amountAndPercent(row.damage, row.percent), theme.value);
		JPanel card = section(3);
		card.add(row.isPlayer() ? PanelWidgets.toggleLine(name, damage, open, toggle) : row(name, damage));
		card.add(new DamageBar(row.percent, you));
		if (!row.isPlayer())
		{
			card.add(small(row.kind == PlayerKind.UNKNOWN ? "Hits nobody could be matched to" : "Owner not known",
				theme.label));
			return card;
		}
		JPanel numbers = new JPanel(new BorderLayout());
		numbers.setOpaque(false);
		numbers.add(small(Format.dps(row.dps) + " DPS", theme.value), BorderLayout.WEST);
		JLabel accuracy = small(accuracy(row) + " hit", theme.value);
		accuracy.setHorizontalAlignment(JLabel.CENTER);
		numbers.add(accuracy, BorderLayout.CENTER);
		numbers.add(small("max " + row.biggestHit, theme.value), BorderLayout.EAST);
		PanelWidgets.clickable(numbers, toggle);
		card.add(numbers);
		if (open)
		{
			card.add(separator());
			card.add(playerDetails(row, bossRow, openSources, toggleSource));
		}
		return card;
	}

	private static String accuracy(FightReport.PlayerRow row)
	{
		int attacks = row.hits + row.misses;
		return attacks == 0 ? "-" : Format.percent(100.0 * row.hits / attacks);
	}

	private static JPanel playerDetails(FightReport.PlayerRow row, FightReport.PlayerRow bossRow,
		Set<String> openSources, Consumer<String> toggleSource)
	{
		JPanel details = column(1);
		if (row.isEstimate())
		{
			details.add(small("No GoldenDPS: damage is a guess", PanelTheme.current().label));
		}
		if (bossRow != null && bossRow.damage > 0 && bossRow.damage != row.damage)
		{
			details.add(line("Boss damage", amountAndPercent(bossRow.damage, bossRow.percent)));
			details.add(line("Boss DPS", Format.dps(bossRow.dps)));
		}
		SourceLines.add(details, row.name, row.sources, openSources, toggleSource);
		boolean thralls = row.sources.stream().anyMatch(source -> AttackSource.isThrall(source.name));
		details.add(line(thralls ? "Hits (without thralls)" : "Hits", row.hits + " of " + (row.hits + row.misses)));
		if (!row.isEstimate())
		{
			addHealing(details, row);
		}
		details.add(line("Damage taken", Format.amount(row.damageTaken)));
		return details;
	}

	private static void addHealing(JPanel card, FightReport.PlayerRow row)
	{
		card.add(line("Healing", Format.amount(row.healing)));
		addIfAny(card, "  Food/potions", row.healFood);
		addIfAny(card, "  Lifesteal", row.healLifesteal);
		addIfAny(card, "  On others", row.healOther);
		if (row.overheal > 0)
		{
			String overheal = Format.percent(row.overhealPercent()) + "  (" + Format.amount(row.overheal) + ")";
			card.add(line("Overhealing", overheal));
		}
	}

	private static void addIfAny(JPanel card, String label, long amount)
	{
		if (amount > 0)
		{
			card.add(line(label, Format.amount(amount)));
		}
	}

	static JPanel target(FightReport.TargetRow target)
	{
		JPanel card = section(1);
		String tags = (target.boss ? " [boss]" : "") + (target.died ? " [dead]" : "");
		card.add(bold(target.name + tags, PanelTheme.current().value));
		card.add(line("Total", Format.amount(target.total)));
		for (Map.Entry<String, Long> byPlayer : target.byPlayer.entrySet())
		{
			double percent = target.total == 0 ? 0 : 100.0 * byPlayer.getValue() / target.total;
			card.add(line("  " + byPlayer.getKey(), amountAndPercent(byPlayer.getValue(), percent)));
			TargetDamage attacks = target.attacksByPlayer.get(byPlayer.getKey());
			if (attacks != null)
			{
				card.add(line("    Accuracy", Format.accuracy(attacks.hits, attacks.misses)));
			}
		}
		return card;
	}
}
