package com.goldendps;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.util.List;
import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.api.Player;
import net.runelite.api.Point;
import net.runelite.api.WorldView;
import net.runelite.client.ui.FontManager;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayLayer;
import net.runelite.client.ui.overlay.OverlayPosition;

/** Draws the crown over the MVP and the snacks with hungry lines over the top healers. */
class HeadIconOverlay extends Overlay
{
	/** Above the head, clear of overhead prayers and skulls. */
	private static final int ABOVE_HEAD = 90;
	/** Height of one icon in the stack above a head. */
	private static final int ICON_STEP = 22;
	private static final Color TALK_COLOR = new Color(255, 255, 0);

	private final Client client;
	private final GoldenDpsPlugin plugin;

	@Inject
	HeadIconOverlay(Client client, GoldenDpsPlugin plugin)
	{
		this.client = client;
		this.plugin = plugin;
		setPosition(OverlayPosition.DYNAMIC);
		setLayer(OverlayLayer.ABOVE_SCENE);
	}

	@Override
	public Dimension render(Graphics2D g)
	{
		List<FunHeadLabels.Label> labels = plugin.funHeadLabels().labels();
		WorldView wv = client.getTopLevelWorldView();
		if (wv == null || labels.isEmpty())
		{
			return null;
		}
		g.setFont(FontManager.getRunescapeBoldFont());
		for (FunHeadLabels.Label label : labels)
		{
			Player p = label.player;
			if (wv.players().byIndex(p.getId()) == p)
			{
				drawAbove(g, p, label);
			}
		}
		return null;
	}

	/** Stacks the icons upwards from the head: burger, fries, crown, then what the player says. */
	private void drawAbove(Graphics2D g, Player p, FunHeadLabels.Label label)
	{
		int height = p.getLogicalHeight() + ABOVE_HEAD;
		if (label.burger)
		{
			drawIcon(g, p, FunIcons.BURGER, height);
			height += ICON_STEP;
		}
		if (label.fries)
		{
			drawIcon(g, p, FunIcons.FRIES, height);
			height += ICON_STEP;
		}
		if (label.crown)
		{
			drawIcon(g, p, FunIcons.CROWN, height);
			height += ICON_STEP;
		}
		String line = label.line;
		if (line != null)
		{
			drawText(g, p, line, height + 8);
		}
	}

	private static void drawIcon(Graphics2D g, Player p, BufferedImage icon, int height)
	{
		Point at = p.getCanvasImageLocation(icon, height);
		if (at != null)
		{
			g.drawImage(icon, at.getX(), at.getY(), null);
		}
	}

	private static void drawText(Graphics2D g, Player p, String text, int height)
	{
		Point at = p.getCanvasTextLocation(g, text, height);
		if (at != null)
		{
			g.setColor(Color.BLACK);
			g.drawString(text, at.getX() + 1, at.getY() + 1);
			g.setColor(TALK_COLOR);
			g.drawString(text, at.getX(), at.getY());
		}
	}
}
