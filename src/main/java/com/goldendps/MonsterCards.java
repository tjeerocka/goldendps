package com.goldendps;

import static com.goldendps.PanelWidgets.column;
import static com.goldendps.PanelWidgets.line;
import static com.goldendps.PanelWidgets.small;
import com.goldendps.model.BossRecords;
import com.goldendps.model.FightReport;
import com.goldendps.model.Format;
import com.goldendps.model.MonsterStats;
import java.util.Set;
import java.util.function.Consumer;
import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JPanel;

/** A monster, raid or Barrows run in the Stats tab: its line in the list and its open card. Swing thread only. */
final class MonsterCards
{
	private MonsterCards()
	{
	}

	/** The list line: "Vorkath    143 kills  90%". */
	static JComponent row(MonsterStats.Entry e, boolean open, Runnable toggle)
	{
		PanelTheme theme = PanelTheme.current();
		return PanelWidgets.toggleLine(small(e.name, open ? theme.heading : theme.value),
			small(killsAndAccuracy(e), theme.label), open, toggle);
	}

	private static String killsAndAccuracy(MonsterStats.Entry e)
	{
		MonsterStats.Monster m = e.stats;
		String accuracy = m == null || m.attacks.hits + m.attacks.misses == 0 ? ""
			: "  " + Format.percent(100.0 * m.attacks.hits / (m.attacks.hits + m.attacks.misses));
		return e.kills() + (e.kills() == 1 ? " kill" : " kills") + accuracy;
	}

	/** Personal bests, then your stats over all kills. */
	static JPanel stats(MonsterStats.Entry e, Set<String> openSources, Consumer<String> toggleSource, Runnable reset)
	{
		JPanel card = column(1);
		addBest(card, "Solo", e.solo);
		addBest(card, "Party", e.party);
		MonsterStats.Monster m = e.stats;
		if (m != null)
		{
			if (e.solo == null && e.party == null && m.fastestMs > 0)
			{
				card.add(line("Best time", Format.preciseDuration(m.fastestMs)));
			}
			if (m.averageMs() > 0)
			{
				card.add(line("Average time", Format.preciseDuration(m.averageMs())));
			}
			card.add(line("Biggest hit", String.valueOf(m.attacks.biggestHit)));
			card.add(line("Damage per kill", Format.amount(m.attacks.damage / m.kills)));
			card.add(line("Accuracy", Format.accuracy(m.attacks.hits, m.attacks.misses)));
			SourceLines.add(card, e.name, FightReport.sourceRows(m.weapons, m.attacks.damage), openSources,
				toggleSource);
		}
		JComponent resetLine = PanelWidgets.row(small("", null), small("reset", PanelTheme.current().label));
		resetLine.setToolTipText("Delete the personal bests and stats of " + e.name);
		PanelWidgets.clickable(resetLine, reset);
		card.add(resetLine);
		card.setBorder(BorderFactory.createEmptyBorder(0, 0, 6, 0));
		return card;
	}

	/** "Solo PB  1:21 (5.2 DPS)"; a boss on a fixed timer has most damage instead of a time. */
	private static void addBest(JPanel card, String label, BossRecords.Record rec)
	{
		if (rec == null)
		{
			return;
		}
		String best = BossRecords.isTimed(rec.boss) ? Format.amount(rec.mostDamage) + " damage"
			: Format.preciseDuration(rec.fastestMs);
		card.add(line(label + " PB", best + (rec.bestDps > 0 ? " (" + Format.dps(rec.bestDps) + " DPS)" : "")));
	}
}
