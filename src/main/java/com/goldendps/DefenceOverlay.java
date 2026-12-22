package com.goldendps;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.util.Map;
import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.api.NPC;
import net.runelite.api.Point;
import net.runelite.api.WorldView;
import net.runelite.client.ui.FontManager;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayLayer;
import net.runelite.client.ui.overlay.OverlayPosition;
import net.runelite.client.ui.overlay.OverlayUtil;

/** Draws above monsters their defence after special attacks lowered it, and your hit chance. */
class DefenceOverlay extends Overlay
{
	/** Where RuneLite's NPC Indicators plugin draws the monster's name. */
	private static final int NAME_HEIGHT = 40;
	private static final int LINE_HEIGHT = 14;

	private final Client client;
	private final GoldenDpsPlugin plugin;

	@Inject
	DefenceOverlay(Client client, GoldenDpsPlugin plugin)
	{
		this.client = client;
		this.plugin = plugin;
		setPosition(OverlayPosition.DYNAMIC);
		setLayer(OverlayLayer.ABOVE_SCENE);
	}

	@Override
	public Dimension render(Graphics2D g)
	{
		Map<NPC, DefenceLabel> labels = plugin.display().defenceLabels();
		WorldView wv = client.getTopLevelWorldView();
		if (labels.isEmpty() || wv == null)
		{
			return null;
		}
		g.setFont(FontManager.getRunescapeSmallFont());
		for (Map.Entry<NPC, DefenceLabel> entry : labels.entrySet())
		{
			NPC npc = entry.getKey();
			// A despawn can free the index before the next cache refresh.
			if (wv.npcs().byIndex(npc.getIndex()) == npc)
			{
				draw(g, npc, entry.getValue());
			}
		}
		return null;
	}

	/**
	 * The drains in white above the monster's name, the colored parts on the line above that. The lines are a fixed
	 * number of pixels apart: a height difference in the game world gets smaller when you zoom out, until the texts
	 * overlap.
	 */
	static void draw(Graphics2D g, NPC npc, DefenceLabel label)
	{
		int height = npc.getLogicalHeight() + NAME_HEIGHT;
		Point top = npc.getCanvasTextLocation(g, label.topLine, height);
		if (top == null)
		{
			return;
		}
		int lineY = top.getY() - LINE_HEIGHT;
		if (label.drains != null)
		{
			Point drains = npc.getCanvasTextLocation(g, label.drains, height);
			if (drains != null)
			{
				OverlayUtil.renderTextLocation(g, new Point(drains.getX(), lineY), label.drains, Color.WHITE);
			}
			lineY -= LINE_HEIGHT;
		}
		int x = top.getX();
		for (DefenceLabel.Part part : label.top)
		{
			OverlayUtil.renderTextLocation(g, new Point(x, lineY), part.text, part.color.color());
			x += g.getFontMetrics().stringWidth(part.text + DefenceLabel.GAP);
		}
	}
}
