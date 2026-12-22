package com.goldendps;

import static com.goldendps.PanelWidgets.line;
import static com.goldendps.PanelWidgets.small;
import com.goldendps.model.FightReport;
import com.goldendps.model.Format;
import java.awt.Color;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;

/** The breakdown in the cards: damage per weapon, special attack or spell. Swing thread only. */
final class SourceLines
{
	private SourceLines()
	{
	}

	/**
	 * A click on a weapon shows its accuracy and biggest hit under it.
	 * @param owner the player or monster, so the same weapon opens on its own in every card
	 * @param open weapons that show their accuracy, as {@link #key}
	 * @param toggle a click on a weapon opens or closes it
	 */
	static void add(JPanel card, String owner, List<FightReport.SourceRow> sources, Set<String> open,
		Consumer<String> toggle)
	{
		for (FightReport.SourceRow source : sources)
		{
			String key = key(owner, source.name);
			Color style = CombatColor.ofSource(source.name).color();
			Color color = style != null ? style : PanelTheme.current().value;
			JLabel name = small(source.name, color);
			JComponent line = PanelWidgets.toggleLine(name, small(amountAndPercent(source.damage, source.percent), color),
				open.contains(key), () -> toggle.accept(key));
			name.setToolTipText(String.format("%s: %d hits, %d misses, biggest %d, average %.1f per attack."
				+ " Click for accuracy.", source.name, source.hits, source.misses, source.biggestHit,
				source.average()));
			card.add(line);
			if (open.contains(key))
			{
				card.add(line("    Accuracy", Format.accuracy(source.hits, source.misses)));
				card.add(line("    Biggest hit", String.valueOf(source.biggestHit)));
			}
		}
	}

	private static String key(String owner, String source)
	{
		return owner + "|" + source;
	}

	/** "194 (83%)" */
	static String amountAndPercent(long amount, double percent)
	{
		return Format.amount(amount) + " (" + Format.percent(percent) + ")";
	}
}
