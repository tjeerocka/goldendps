package com.goldendps;

import com.goldendps.model.ChatText;
import net.runelite.api.Client;
import net.runelite.api.Player;

final class Names
{
	private Names()
	{
	}

	/**
	 * Player or NPC name without tags (CoX colors "<col=00ffff>Guardian</col>") and non-breaking spaces, or null
	 * when it is unknown (the game's "<unknown>" is a tag too).
	 */
	static String clean(String name)
	{
		if (name == null)
		{
			return null;
		}
		String n = ChatText.plainSpaces(ChatText.withoutTags(name)).trim();
		return n.isEmpty() ? null : n;
	}

	/** Your own name, or "You" before the game knows it. Client thread only. */
	static String localName(Client client)
	{
		Player me = client.getLocalPlayer();
		String name = me == null ? null : clean(me.getName());
		return name == null ? "You" : name;
	}
}
