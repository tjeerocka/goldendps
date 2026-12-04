package com.goldendps;

import com.goldendps.model.TargetMatcher;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.util.Map;
import java.util.StringJoiner;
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
	/** Above the health bar. */
	private static final int ABOVE_HEAD = 60;
	private static final int LINE_HEIGHT = 14;
	private static final String GAP = "  ";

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
		Map<String, DefenceLabel> labels = plugin.defenceLabels();
		WorldView wv = client.getTopLevelWorldView();
		if (labels.isEmpty() || wv == null)
		{
			return null;
		}
		g.setFont(FontManager.getRunescapeSmallFont());
		for (NPC npc : wv.npcs())
		{
			DefenceLabel label = npc == null ? null : labels.get(TargetMatcher.key(client.getWorld(), npc.getIndex()));
			if (label != null)
			{
				draw(g, npc, label);
			}
		}
		return null;
	}

	/** The colored parts on the top line, the drains in white below them, both centered over the NPC. */
	private void draw(Graphics2D g, NPC npc, DefenceLabel label)
	{
		int height = npc.getLogicalHeight() + ABOVE_HEAD;
		StringJoiner topLine = new StringJoiner(GAP);
		label.top.forEach(part -> topLine.add(part.text));
		Point top = npc.getCanvasTextLocation(g, topLine.toString(), height);
		if (top == null)
		{
			return;
		}
		int x = top.getX();
		for (DefenceLabel.Part part : label.top)
		{
			OverlayUtil.renderTextLocation(g, new Point(x, top.getY()), part.text, part.color.color());
			x += g.getFontMetrics().stringWidth(part.text + GAP);
		}
		if (label.drains != null)
		{
			Point centered = npc.getCanvasTextLocation(g, label.drains, height);
			if (centered != null)
			{
				OverlayUtil.renderTextLocation(g, new Point(centered.getX(), top.getY() + LINE_HEIGHT), label.drains,
					Color.WHITE);
			}
		}
	}
}
