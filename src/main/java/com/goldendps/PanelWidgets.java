package com.goldendps;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Container;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Insets;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.Collections;
import javax.swing.AbstractButton;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JMenuItem;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.SwingUtilities;
import net.runelite.client.ui.DynamicGridLayout;
import net.runelite.client.ui.FontManager;

/** The small Swing pieces the panel's tabs are built from. Swing thread only. */
final class PanelWidgets
{
	private PanelWidgets()
	{
	}

	static JButton button(String text, String tip, Runnable action)
	{
		JButton b = new JButton(text);
		styleButton(b, tip);
		b.addActionListener(e -> action.run());
		return b;
	}

	static void styleButton(AbstractButton b, String tip)
	{
		b.setToolTipText(tip);
		b.setFocusable(false);
		b.setMargin(new Insets(2, 2, 2, 2));
		b.setFont(FontManager.getRunescapeSmallFont());
		b.setBackground(PanelTheme.current().control);
		b.setForeground(PanelTheme.current().value);
	}

	/** A button that opens a menu under it. */
	static JButton menuButton(String text, String tip, JPopupMenu menu)
	{
		JButton b = new JButton(text);
		styleButton(b, tip);
		b.addActionListener(e -> menu.show(b, 0, b.getHeight()));
		return b;
	}

	/** For the colors that RuneLite's look and feel does not take from setBackground and setForeground. */
	static void lookAndFeelColor(JComponent c, String key, Color color)
	{
		c.putClientProperty("FlatLaf.style", Collections.singletonMap(key, color));
	}

	static JMenuItem menuItem(String text, String tip, Runnable action)
	{
		JMenuItem item = new JMenuItem(text);
		item.setToolTipText(tip);
		item.addActionListener(e -> action.run());
		return item;
	}

	static JLabel small(String text, Color color)
	{
		JLabel l = new JLabel(text);
		l.setFont(FontManager.getRunescapeSmallFont());
		l.setForeground(color);
		return l;
	}

	static JLabel bold(String text, Color color)
	{
		JLabel l = new JLabel(text);
		l.setFont(FontManager.getRunescapeBoldFont());
		l.setForeground(color);
		return l;
	}

	/** A gray hint in the default font. */
	static JLabel note(String text)
	{
		JLabel l = new JLabel(text);
		l.setForeground(PanelTheme.current().label);
		return l;
	}

	/** The title above one or more cards. */
	static JLabel heading(String text)
	{
		JLabel l = bold(text, PanelTheme.current().heading);
		l.setBorder(BorderFactory.createEmptyBorder(6, 0, 0, 0));
		return l;
	}

	/** A heading that opens and closes what is under it. */
	static JComponent toggleHeading(String text, boolean open, Runnable onClick)
	{
		JComponent row = toggleRow(bold(text, PanelTheme.current().heading), open, onClick);
		row.setBorder(BorderFactory.createEmptyBorder(6, 0, 0, 0));
		return row;
	}

	/** Components under each other over the full width, each as tall as it needs. */
	static JPanel column(int gap)
	{
		JPanel p = new JPanel(new DynamicGridLayout(0, 1, 0, gap));
		p.setOpaque(false);
		return p;
	}

	/** A dark card with components under each other. */
	static JPanel section(int gap)
	{
		JPanel p = column(gap);
		p.setOpaque(true);
		p.setBackground(PanelTheme.current().card);
		p.setBorder(BorderFactory.createEmptyBorder(5, 6, 5, 6));
		return p;
	}

	/** A thin line with some room around it, to divide a card. */
	static JComponent separator()
	{
		JPanel p = new JPanel(new BorderLayout());
		p.setOpaque(false);
		p.setBorder(BorderFactory.createEmptyBorder(4, 0, 4, 0));
		JPanel line = new JPanel(null);
		line.setBackground(PanelTheme.current().control);
		line.setPreferredSize(new Dimension(0, 1));
		p.add(line);
		return p;
	}

	static JPanel row(JLabel left, JLabel right)
	{
		JPanel p = new JPanel(new BorderLayout(6, 0));
		p.setOpaque(false);
		// in the center the left text gets what the right leaves and ends with "..." instead of overlapping it
		left.setToolTipText(left.getText());
		p.add(left, BorderLayout.CENTER);
		p.add(right, BorderLayout.EAST);
		return p;
	}

	static JComponent line(String key, String value)
	{
		return line(key, value, null);
	}

	/** @param highlight the color of the value, or null for the normal one */
	static JComponent line(String key, String value, Color highlight)
	{
		return row(small(key, PanelTheme.current().label),
			small(value, highlight != null ? highlight : PanelTheme.current().value));
	}

	/** A title with an arrow on the right; a click opens or closes what is under it. */
	static JComponent toggleRow(JLabel title, boolean open, Runnable onClick)
	{
		JLabel arrow = new JLabel(new ArrowIcon(open));
		arrow.setForeground(PanelTheme.current().label);
		JPanel row = row(title, arrow);
		clickToToggle(row, title, open, onClick);
		return row;
	}

	/** Like {@link #toggleRow}, but with a value on the right and the arrow before the name. */
	static JPanel toggleLine(JLabel name, JLabel value, boolean open, Runnable onClick)
	{
		name.setIcon(new ArrowIcon(open));
		JPanel row = row(name, value);
		clickToToggle(row, name, open, onClick);
		return row;
	}

	private static void clickToToggle(JComponent row, JLabel label, boolean open, Runnable onClick)
	{
		label.setToolTipText(label.getText() + (open ? ": click to close" : ": click to open"));
		clickable(row, onClick);
	}

	/** A right-click menu with one item, on the component and everything in it. */
	static void rightClickMenu(JComponent c, String item, Runnable onClick)
	{
		JPopupMenu menu = new JPopupMenu();
		menu.add(menuItem(item, null, onClick));
		c.setComponentPopupMenu(menu);
		inheritMenu(c);
	}

	private static void inheritMenu(Container c)
	{
		for (Component child : c.getComponents())
		{
			if (child instanceof JComponent)
			{
				((JComponent) child).setInheritsPopupMenu(true);
			}
			if (child instanceof Container)
			{
				inheritMenu((Container) child);
			}
		}
	}

	/** A hand cursor, and a left click runs {@code onClick}. Labels with a tooltip catch clicks, so they get it too. */
	static void clickable(Component c, Runnable onClick)
	{
		c.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
		c.addMouseListener(new MouseAdapter()
		{
			@Override
			public void mouseClicked(MouseEvent e)
			{
				// a right click opens a menu, if there is one; it should not also open or close a section
				if (SwingUtilities.isLeftMouseButton(e))
				{
					onClick.run();
				}
			}
		});
		if (c instanceof Container)
		{
			for (Component child : ((Container) c).getComponents())
			{
				clickable(child, onClick);
			}
		}
	}

	static boolean askYes(Component parent, String question)
	{
		return JOptionPane.showConfirmDialog(parent, question, "GoldenDPS", JOptionPane.YES_NO_OPTION)
			== JOptionPane.YES_OPTION;
	}

	/** Gives a component and everything in it the new theme's colors in place of the old theme's. */
	static void recolor(Component component, PanelTheme from, PanelTheme to)
	{
		component.setBackground(swap(component.getBackground(), from, to));
		component.setForeground(swap(component.getForeground(), from, to));
		if (component instanceof Container)
		{
			for (Component child : ((Container) component).getComponents())
			{
				recolor(child, from, to);
			}
		}
	}

	private static Color swap(Color color, PanelTheme from, PanelTheme to)
	{
		if (color == null)
		{
			return null;
		}
		if (color.equals(from.background))
		{
			return to.background;
		}
		if (color.equals(from.card))
		{
			return to.card;
		}
		if (color.equals(from.control))
		{
			return to.control;
		}
		if (color.equals(from.heading))
		{
			return to.heading;
		}
		if (color.equals(from.label))
		{
			return to.label;
		}
		return color.equals(from.value) ? to.value : color;
	}
}
