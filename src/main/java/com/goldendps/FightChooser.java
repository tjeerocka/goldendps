package com.goldendps;

import com.goldendps.model.Fight;
import com.goldendps.model.Format;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import javax.swing.ComboBoxModel;
import javax.swing.DefaultComboBoxModel;
import javax.swing.JComboBox;

/** The list where you pick the fight the panel shows. Swing thread only, except {@link #selectedId()}. */
class FightChooser extends JComboBox<FightChooser.Choice>
{
	/** Ids of the two choices that are not a saved fight. */
	static final String LIVE = "live";
	static final String SESSION = "session";

	/** Made once, as the list is built every refresh. */
	private static final DateTimeFormatter START_TIME = DateTimeFormatter.ofPattern("HH:mm");

	static class Choice
	{
		final String id;
		final String label;

		Choice(String id, String label)
		{
			this.id = id;
			this.label = label;
		}

		@Override
		public String toString()
		{
			return label;
		}
	}

	private volatile String selectedId = LIVE;
	/** A new list is being filled in, so a change is not a pick of yours. */
	private boolean updating;

	FightChooser(Runnable onPick)
	{
		setFocusable(false);
		addActionListener(e ->
		{
			if (updating)
			{
				return;
			}
			Choice picked = (Choice) getSelectedItem();
			selectedId = picked == null ? LIVE : picked.id;
			onPick.run();
		});
	}

	/** Safe to call from any thread. */
	String selectedId()
	{
		return selectedId;
	}

	/** "12:05  Vorkath  1:21.60" */
	static String label(Fight f, long now)
	{
		String time = START_TIME.format(Instant.ofEpochMilli(f.startMs).atZone(ZoneId.systemDefault()));
		// bosses inside a raid are listed under the raid
		String raidMark = f.partOf != null ? "> " : "";
		return time + "  " + raidMark + f.title() + "  " + Format.preciseDuration(f.durationMs(now));
	}

	void showChoices(List<Choice> choices)
	{
		if (isPopupVisible() || showsAlready(choices))
		{
			// a new list would close the open list under your mouse, and costs time when nothing changed
			return;
		}
		DefaultComboBoxModel<Choice> model = new DefaultComboBoxModel<>();
		Choice select = null;
		for (Choice c : choices)
		{
			model.addElement(c);
			if (c.id.equals(selectedId))
			{
				select = c;
			}
		}
		if (select == null && !choices.isEmpty())
		{
			// the selected fight is gone: fall back to the live view
			select = choices.get(0);
			selectedId = select.id;
		}
		updating = true;
		try
		{
			setModel(model);
			if (select != null)
			{
				setSelectedItem(select);
			}
		}
		finally
		{
			updating = false;
		}
	}

	private boolean showsAlready(List<Choice> choices)
	{
		ComboBoxModel<Choice> model = getModel();
		if (model.getSize() != choices.size())
		{
			return false;
		}
		for (int i = 0; i < choices.size(); i++)
		{
			Choice shown = model.getElementAt(i);
			if (!shown.id.equals(choices.get(i).id) || !shown.label.equals(choices.get(i).label))
			{
				return false;
			}
		}
		return true;
	}
}
