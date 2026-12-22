package com.goldendps;

import java.awt.Dimension;
import java.awt.Graphics;
import javax.swing.JComponent;

/** A thin bar with a player's share of the damage. */
class DamageBar extends JComponent
{
	private final double percent;
	private final boolean you;

	/** @param percent 0..100 */
	DamageBar(double percent, boolean you)
	{
		this.percent = percent;
		this.you = you;
		setPreferredSize(new Dimension(0, 5));
	}

	@Override
	protected void paintComponent(Graphics g)
	{
		PanelTheme theme = PanelTheme.current();
		g.setColor(theme.control);
		g.fillRect(0, 0, getWidth(), getHeight());
		g.setColor(you ? theme.heading : theme.label.darker());
		g.fillRect(0, 0, (int) Math.round(getWidth() * percent / 100), getHeight());
	}
}
