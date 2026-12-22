package com.goldendps;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import net.runelite.api.Actor;
import net.runelite.api.Client;
import net.runelite.api.Player;
import net.runelite.api.WorldView;

/**
 * The fun icons and lines over players' heads, worked out each tick for the overlay. While a fun line shows over a
 * player, their typed chat only shows in the chatbox.
 */
class FunHeadLabels
{
	static final class Label
	{
		final Player player;
		final boolean burger;
		final boolean fries;
		final boolean crown;
		final String line;

		Label(Player player, boolean burger, boolean fries, boolean crown, String line)
		{
			this.player = player;
			this.burger = burger;
			this.fries = fries;
			this.crown = crown;
			this.line = line;
		}
	}

	private volatile List<Label> labels = Collections.emptyList();
	private final Client client;
	private final GoldenDpsConfig config;
	private final FunEffects fun;

	FunHeadLabels(Client client, GoldenDpsConfig config, FunEffects fun)
	{
		this.client = client;
		this.config = config;
		this.fun = fun;
	}

	/** A player typed something: keep it off their head while their fun line shows. */
	void overheadTextChanged(Actor actor)
	{
		if (actor instanceof Player && hasFunLine((Player) actor))
		{
			actor.setOverheadText("");
		}
	}

	List<Label> labels()
	{
		return labels;
	}

	void clear()
	{
		labels = Collections.emptyList();
	}

	/** Resolve players and advance speech timers once on the client thread. */
	void tick()
	{
		WorldView wv = client.getTopLevelWorldView();
		boolean snacks = config.healerSnack();
		boolean crowns = config.mvpCrown();
		if (wv == null || !fun.anyone() || (!snacks && !crowns))
		{
			clear();
			return;
		}
		long now = System.currentTimeMillis();
		List<Label> next = new ArrayList<>();
		for (Player p : wv.players())
		{
			String name = p == null ? null : Names.clean(p.getName());
			if (name == null)
			{
				continue;
			}
			boolean burger = snacks && fun.hasBurger(name);
			boolean fries = snacks && fun.hasFries(name);
			boolean crown = crowns && fun.hasCrown(name);
			String line = snacks ? fun.line(name, now) : null;
			if (burger || fries || crown || line != null)
			{
				next.add(new Label(p, burger, fries, crown, line));
			}
			if (line != null && p.getOverheadText() != null && !p.getOverheadText().isEmpty())
			{
				p.setOverheadText("");
			}
		}
		labels = next;
	}

	private boolean hasFunLine(Player p)
	{
		for (Label label : labels)
		{
			if (label.player == p && label.line != null)
			{
				return true;
			}
		}
		return false;
	}
}
