package com.goldendps;

import java.util.Objects;
import javax.inject.Inject;
import net.runelite.client.config.ConfigManager;

/**
 * Party names kept over a client restart: the last party you were in, for the Rejoin button, and the raid party
 * of the raid you are in, so a restart in the middle of a long raid finds the team again. Client thread only.
 */
class SavedParties
{
	/** A saved raid party is used for this long (a long CoX raid). */
	private static final long RAID_PARTY_MS = 2 * 60 * 60_000;
	private static final String RAID_PARTY_KEY = "raidParty";
	private static final String LAST_PARTY_KEY = "lastParty";

	private final ConfigManager configManager;
	private String lastParty;
	private boolean lastPartyLoaded;
	/** The raid party as saved, to write it only when it changes. */
	private String savedRaidParty;

	@Inject
	SavedParties(ConfigManager configManager)
	{
		this.configManager = configManager;
	}

	/** The last party you were in, or null. */
	String lastParty()
	{
		if (!lastPartyLoaded)
		{
			lastPartyLoaded = true;
			lastParty = configManager.getConfiguration(GoldenDpsConfig.STATE_GROUP, LAST_PARTY_KEY);
		}
		return lastParty;
	}

	void setLastParty(String name)
	{
		if (!name.equals(lastParty()))
		{
			lastParty = name;
			configManager.setConfiguration(GoldenDpsConfig.STATE_GROUP, LAST_PARTY_KEY, name);
		}
	}

	/** The raid party saved less than two hours ago, or null. */
	String raidParty()
	{
		String saved = configManager.getConfiguration(GoldenDpsConfig.STATE_GROUP, RAID_PARTY_KEY);
		int split = saved == null ? -1 : saved.lastIndexOf('|');
		savedRaidParty = null;
		if (split > 0)
		{
			try
			{
				long savedAtMs = Long.parseLong(saved.substring(split + 1));
				if (System.currentTimeMillis() - savedAtMs <= RAID_PARTY_MS)
				{
					savedRaidParty = saved.substring(0, split);
				}
			}
			catch (NumberFormatException ignored)
			{
				// an unreadable value is the same as none
			}
		}
		return savedRaidParty;
	}

	/** @param name the raid party to keep, or null for none */
	void setRaidParty(String name)
	{
		if (Objects.equals(name, savedRaidParty))
		{
			return;
		}
		savedRaidParty = name;
		if (name == null)
		{
			configManager.unsetConfiguration(GoldenDpsConfig.STATE_GROUP, RAID_PARTY_KEY);
		}
		else
		{
			configManager.setConfiguration(GoldenDpsConfig.STATE_GROUP, RAID_PARTY_KEY,
				name + "|" + System.currentTimeMillis());
		}
	}
}
