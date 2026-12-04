package com.goldendps;

import net.runelite.api.Actor;
import net.runelite.api.Client;
import net.runelite.api.Player;
import net.runelite.api.WorldView;

/** While GoldenDPS shows a fun line over a player, their typed chat only shows in the chatbox. */
class FunLineChat
{
	private final Client client;
	private final GoldenDpsConfig config;
	private final FunEffects fun;

	FunLineChat(Client client, GoldenDpsConfig config, FunEffects fun)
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

	/** Hides chat that was already over a head when a fun line starts. */
	void tick()
	{
		WorldView wv = client.getTopLevelWorldView();
		if (wv == null || !fun.anyone())
		{
			return;
		}
		for (Player p : wv.players())
		{
			String text = p == null ? null : p.getOverheadText();
			if (text != null && !text.isEmpty() && hasFunLine(p))
			{
				p.setOverheadText("");
			}
		}
	}

	private boolean hasFunLine(Player p)
	{
		String name = Names.clean(p.getName());
		return name != null && config.healerSnack() && fun.line(name, System.currentTimeMillis()) != null;
	}
}
