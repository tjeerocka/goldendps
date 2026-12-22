package com.goldendps;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import com.goldendps.model.BossRecords;
import com.goldendps.model.Fight;
import com.goldendps.model.FightReport;
import com.goldendps.model.MonsterStats;
import com.goldendps.model.PlayerKind;
import java.awt.Component;
import java.awt.Container;
import java.awt.event.MouseEvent;
import java.awt.event.MouseListener;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;
import javax.swing.AbstractButton;
import javax.swing.JLabel;
import org.junit.Before;
import org.junit.Test;

/** What the side panel shows for a fight, the stats and a party. */
public class GoldenDpsPanelTest
{
	private static final long START = 1_000_000;
	private static final long END = START + 60_000;

	private final GoldenDpsPanel.Data data = new GoldenDpsPanel.Data();
	private GoldenDpsPanel panel;

	@Before
	public void setUp()
	{
		panel = new GoldenDpsPanel(new GoldenDpsPlugin()
		{
			@Override
			String panelToggles()
			{
				return "";
			}

			@Override
			void savePanelToggles(String toggles)
			{
				// nothing is saved in a test
			}

			@Override
			void requestPanelUpdate()
			{
				panel.update(data);
			}
		});
	}

	@Test
	public void onlyYourOwnWeaponsAreOpenUntilYouClickAPlayer()
	{
		showGroupFight();
		assertEquals(List.of("Alice", "You (you)", "Fire Wave"), shown("Alice", "Wind Wave", "You (you)", "Fire Wave"));
		click("Alice");
		assertEquals(List.of("Alice", "Wind Wave", "You (you)", "Fire Wave"),
			shown("Alice", "Wind Wave", "You (you)", "Fire Wave"));
		click("You (you)");
		assertEquals(List.of("Alice", "Wind Wave", "You (you)"), shown("Alice", "Wind Wave", "You (you)", "Fire Wave"));
	}

	@Test
	public void moreOpensTheTimesOfTheFight()
	{
		showGroupFight();
		assertTrue(shown("Started", "Ended").isEmpty());
		click("More");
		assertEquals(List.of("Started", "Ended"), shown("Started", "Ended"));
	}

	@Test
	public void everyTabShowsOnlyItsOwnThings()
	{
		showGroupFight();
		data.monsters = monsters("Vorkath", "Zulrah");
		assertEquals(List.of("Players (2)"), shown("Players (2)", "Monster stats (2)", "Join a party"));
		press("Stats");
		assertEquals(List.of("Monster stats (2)"), shown("Players (2)", "Monster stats (2)", "Join a party"));
		press("Party");
		assertEquals(List.of("Join a party"), shown("Players (2)", "Monster stats (2)", "Join a party"));
	}

	@Test
	public void aMonsterOpensWithItsPersonalBest()
	{
		data.monsters = monsters("Vorkath", "Zulrah");
		press("Stats");
		assertTrue(shown("Solo PB").isEmpty());
		click("Vorkath");
		assertEquals(List.of("Vorkath", "Solo PB", "Zulrah"), shown("Vorkath", "Solo PB", "Zulrah"));
	}

	@Test
	public void searchFindsAPartOfTheNameInAnyCase()
	{
		List<MonsterStats.Entry> monsters = monsters("Vorkath", "Zulrah", "Abyssal demon");
		assertEquals(List.of("Vorkath"), names(StatsTab.matching(monsters, " VORK ")));
		assertEquals(List.of("Zulrah", "Abyssal demon"), names(StatsTab.matching(monsters, "l")));
		assertEquals(3, StatsTab.matching(monsters, "").size());
	}

	@Test
	public void thePartyTabShowsOnlyWhatYouCanUse()
	{
		press("Party");
		assertTrue(isShown("Join"));
		assertFalse(isShown("Leave"));
		data.party.inParty = true;
		data.party.code = "monster";
		panel.update(data);
		assertFalse(isShown("Join"));
		assertTrue(isShown("Leave"));
	}

	@Test
	public void anAutomaticPartyShowsItsKindAboveItsLongName()
	{
		press("Party");
		data.party.inParty = true;
		data.party.code = "goldendps own zamorak key crunchy crab";
		data.party.autoLabel = "Own party";
		panel.update(data);
		assertEquals(List.of("Own party", data.party.code), shown("Own party", data.party.code));
	}

	@Test
	public void theThemeAlsoFillsTheSpaceUnderAShortTab()
	{
		PanelTheme before = PanelTheme.current();
		assertEquals(before.background, panel.getParent().getBackground());
		try
		{
			PanelTheme.use(PanelTheme.MIDNIGHT);
			panel.recolor(before, PanelTheme.MIDNIGHT);
			assertEquals(PanelTheme.MIDNIGHT.background, panel.getParent().getBackground());
		}
		finally
		{
			PanelTheme.use(before);
		}
	}

	private void showGroupFight()
	{
		Fight fight = new Fight("id", "session", START);
		fight.target("crab", 1, "Gemstone Crab", true).hitAt(START);
		fight.player("Alice", PlayerKind.PARTY).addHit("crab", 30, false, "Wind Wave", false);
		fight.player("You", PlayerKind.LOCAL).addHit("crab", 10, false, "Fire Wave", false);
		fight.finish(END, "Ended by you");
		data.report = FightReport.of(fight, false, END);
		data.endReason = fight.endReason;
		data.startMs = fight.startMs;
		panel.update(data);
	}

	private static List<MonsterStats.Entry> monsters(String... names)
	{
		List<MonsterStats.Entry> monsters = new ArrayList<>();
		for (String name : names)
		{
			MonsterStats.Entry e = new MonsterStats.Entry();
			e.name = name;
			e.solo = new BossRecords.Record();
			e.solo.boss = name;
			e.solo.kills = 1;
			monsters.add(e);
		}
		return monsters;
	}

	private static List<String> names(List<MonsterStats.Entry> monsters)
	{
		return monsters.stream().map(m -> m.name).collect(Collectors.toList());
	}

	/** Which of these texts the open tab shows, from top to bottom. */
	private List<String> shown(String... texts)
	{
		return visible(panel).stream().map(GoldenDpsPanelTest::text).filter(Arrays.asList(texts)::contains)
			.collect(Collectors.toList());
	}

	private boolean isShown(String text)
	{
		return !shown(text).isEmpty();
	}

	private void press(String button)
	{
		((AbstractButton) find(button)).doClick();
	}

	private void click(String label)
	{
		Component c = find(label);
		MouseEvent click = new MouseEvent(c, MouseEvent.MOUSE_CLICKED, 0,
			0, 1, 1, 1, false, MouseEvent.BUTTON1);
		for (MouseListener listener : c.getMouseListeners())
		{
			listener.mouseClicked(click);
		}
	}

	private Component find(String text)
	{
		return visible(panel).stream().filter(c -> text.equals(text(c))).findFirst().orElseThrow();
	}

	private static String text(Component c)
	{
		return c instanceof JLabel ? ((JLabel) c).getText()
			: c instanceof AbstractButton ? ((AbstractButton) c).getText() : null;
	}

	private static List<Component> visible(Container parent)
	{
		List<Component> found = new ArrayList<>();
		for (Component c : parent.getComponents())
		{
			if (c.isVisible())
			{
				found.add(c);
				if (c instanceof Container)
				{
					found.addAll(visible((Container) c));
				}
			}
		}
		return found;
	}
}
