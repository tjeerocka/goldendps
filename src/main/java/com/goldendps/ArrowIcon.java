package com.goldendps;

import java.awt.Component;
import java.awt.Graphics;
import javax.swing.Icon;

/** A small triangle in the text color: down when something is open (or opens a menu), right when it is closed. */
class ArrowIcon implements Icon
{
	private static final int SIZE = 7;

	private final boolean open;

	ArrowIcon(boolean open)
	{
		this.open = open;
	}

	@Override
	public void paintIcon(Component c, Graphics g, int x, int y)
	{
		g.setColor(c.getForeground());
		for (int i = 0; i <= SIZE / 2; i++)
		{
			int end = SIZE - 1 - i;
			if (open)
			{
				g.drawLine(x + i, y + i + 2, x + end, y + i + 2);
			}
			else
			{
				g.drawLine(x + i + 1, y + i, x + i + 1, y + end);
			}
		}
	}

	@Override
	public int getIconWidth()
	{
		return SIZE;
	}

	@Override
	public int getIconHeight()
	{
		return SIZE;
	}
}
