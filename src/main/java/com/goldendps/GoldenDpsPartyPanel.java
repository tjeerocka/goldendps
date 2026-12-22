package com.goldendps;

import static com.goldendps.PanelWidgets.bold;
import static com.goldendps.PanelWidgets.button;
import static com.goldendps.PanelWidgets.column;
import static com.goldendps.PanelWidgets.heading;
import static com.goldendps.PanelWidgets.row;
import static com.goldendps.PanelWidgets.section;
import static com.goldendps.PanelWidgets.separator;
import static com.goldendps.PanelWidgets.small;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridLayout;
import java.awt.RenderingHints;
import java.awt.Toolkit;
import java.awt.datatransfer.StringSelection;
import java.util.ArrayList;
import java.util.List;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;
import javax.swing.Timer;
import net.runelite.client.ui.ColorScheme;

/** The party tab of the side panel. Swing thread only. */
class GoldenDpsPartyPanel extends JPanel
{
	static class Member
	{
		long id;
		String name;
		boolean online;
		boolean you;
		boolean leader;
		boolean hasPlugin;
	}

	/** Everything the tab shows, built on the client thread. */
	static class View
	{
		boolean inParty;
		String code;
		boolean youLead;
		/** "Raid party" or "Own party" when GoldenDPS joined it, else null. */
		String autoLabel;
		/** The last party you were in, for Rejoin, or null. */
		String lastParty;
		List<Member> members = new ArrayList<>();
	}

	private static final Color ONLINE = new Color(90, 200, 90);
	private static final Color OFFLINE = new Color(110, 110, 110);
	private static final Color KICK = new Color(255, 92, 92);
	/** Kick needs a second click within this time. */
	private static final int KICK_CONFIRM_MS = 4000;

	private final GoldenDpsPlugin plugin;
	private final JTextField nameField = new JTextField();
	private final JButton rejoinButton;
	/** Not in a party. It is not built again, so you can keep typing while the panel refreshes. */
	private final JPanel joinCard = section(4);
	private final JPanel rejoinPart = column(4);
	/** In a party: its name, Copy, Leave and the members. */
	private final JPanel joined = column(4);
	private View lastView = new View();
	private long confirmKickId = -1;
	private long confirmUntil;

	GoldenDpsPartyPanel(GoldenDpsPlugin plugin)
	{
		this.plugin = plugin;
		rejoinButton = button("Rejoin", null, plugin::rejoinParty);
		setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
		setOpaque(false);
		buildJoinCard();
		add(joinCard);
		add(joined);
		update(new View());
	}

	private void buildJoinCard()
	{
		PanelTheme theme = PanelTheme.current();
		nameField.setBackground(theme.control);
		nameField.setToolTipText("Type a party name (spaces are fine), or press Random name");
		nameField.putClientProperty("JTextField.placeholderText", "Party name...");
		nameField.addActionListener(e -> join());
		JButton join = button("Join", "Join (or start) the party with this name", this::join);
		join.setBackground(ColorScheme.BRAND_ORANGE);
		join.setForeground(Color.WHITE);
		rejoinPart.add(separator());
		rejoinPart.add(rejoinButton);

		JPanel fields = column(4);
		fields.add(row(bold("Join a party", theme.heading), small("not in a party", theme.label)));
		fields.add(nameField);
		fields.add(buttonRow(join, button("Random name", "Fill in a random party name", plugin::randomPartyName)));
		fields.add(small("Everyone who joins with the same name", theme.label));
		fields.add(small("is in the same party.", theme.label));
		joinCard.setLayout(new BorderLayout());
		joinCard.add(fields, BorderLayout.CENTER);
		joinCard.add(rejoinPart, BorderLayout.SOUTH);
	}

	private static JPanel buttonRow(JButton left, JButton right)
	{
		JPanel buttons = new JPanel(new GridLayout(1, 2, 4, 0));
		buttons.setOpaque(false);
		buttons.add(left);
		buttons.add(right);
		return buttons;
	}

	void setPartyName(String name)
	{
		nameField.setText(name);
		nameField.requestFocusInWindow();
	}

	void update(View v)
	{
		lastView = v;
		joinCard.setVisible(!v.inParty);
		joined.setVisible(v.inParty);
		rejoinPart.setVisible(v.lastParty != null);
		rejoinButton.setText("Rejoin \"" + v.lastParty + "\"");
		rejoinButton.setToolTipText("Join your last party \"" + v.lastParty + "\" again");
		joined.removeAll();
		if (v.inParty)
		{
			joined.add(partyCard(v));
			joined.add(heading(v.youLead ? "Members - you lead" : "Members"));
			JPanel members = section(2);
			v.members.forEach(m -> members.add(memberRow(m, v.youLead)));
			joined.add(members);
		}
		revalidate();
		repaint();
	}

	private JPanel partyCard(View v)
	{
		PanelTheme theme = PanelTheme.current();
		long online = v.members.stream().filter(m -> m.online).count();
		JPanel card = section(4);
		String title = v.autoLabel != null ? v.autoLabel : v.code == null ? "Party" : v.code;
		card.add(row(bold(title, theme.heading), small(online + " online", ONLINE)));
		if (v.autoLabel != null)
		{
			JLabel name = small(v.code, theme.label);
			name.setToolTipText(v.code);
			card.add(name);
		}
		card.add(buttonRow(button("Copy name", "Copy the party name to send to your friends", () -> copy(v.code)),
			button("Leave", "Leave the party", plugin::leaveParty)));
		return card;
	}

	private JComponent memberRow(Member m, boolean youLead)
	{
		PanelTheme theme = PanelTheme.current();
		JPanel row = new JPanel(new BorderLayout(6, 0));
		row.setOpaque(false);
		row.add(new Dot(m.online ? ONLINE : OFFLINE), BorderLayout.WEST);

		JPanel names = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 3));
		names.setOpaque(false);
		JLabel name = small((m.leader ? "★ " : "") + m.name,
			m.leader ? theme.heading : m.online ? theme.value : OFFLINE);
		name.setToolTipText(m.leader ? "Party leader" : null);
		names.add(name);
		if (m.you)
		{
			names.add(small("(you)", theme.label));
		}
		else if (!m.hasPlugin)
		{
			JLabel noPlugin = small("no GoldenDPS", OFFLINE);
			noPlugin.setToolTipText("Uses only the Party plugin: their damage is a guess, and they can't be kicked");
			names.add(noPlugin);
		}
		row.add(names, BorderLayout.CENTER);

		if (youLead && !m.you && m.hasPlugin)
		{
			boolean sure = confirmKickId == m.id && System.currentTimeMillis() < confirmUntil;
			JButton kick = button(sure ? "Sure?" : "Kick", sure ? "Click again to remove " + m.name
				: "Remove " + m.name + " from the party (click twice)", () -> kickClicked(m));
			kick.setForeground(KICK);
			row.add(kick, BorderLayout.EAST);
		}
		return row;
	}

	private void kickClicked(Member m)
	{
		long now = System.currentTimeMillis();
		if (confirmKickId == m.id && now < confirmUntil)
		{
			confirmKickId = -1;
			plugin.kickFromParty(m.id, m.name);
			return;
		}
		confirmKickId = m.id;
		confirmUntil = now + KICK_CONFIRM_MS;
		update(lastView);
		Timer reset = new Timer(KICK_CONFIRM_MS + 50, e -> update(lastView));
		reset.setRepeats(false);
		reset.start();
	}

	private void join()
	{
		String name = nameField.getText().trim().replaceAll("\\s+", " ");
		if (!name.isEmpty())
		{
			plugin.joinParty(name);
		}
	}

	private static void copy(String name)
	{
		if (name != null)
		{
			Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(name), null);
		}
	}

	/** Online / offline dot. */
	private static class Dot extends JComponent
	{
		private final Color color;

		Dot(Color color)
		{
			this.color = color;
			setPreferredSize(new Dimension(10, 16));
		}

		@Override
		protected void paintComponent(Graphics g)
		{
			Graphics2D g2 = (Graphics2D) g.create();
			g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
			g2.setColor(color);
			int d = 8;
			g2.fillOval((getWidth() - d) / 2, (getHeight() - d) / 2, d, d);
			g2.dispose();
		}
	}
}
