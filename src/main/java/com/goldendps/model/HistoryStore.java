package com.goldendps.model;

import com.google.gson.Gson;
import com.google.gson.JsonIOException;
import com.google.gson.JsonParseException;
import com.google.gson.stream.MalformedJsonException;
import java.io.EOFException;
import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.runelite.client.util.Filepath;

/** Fight history, personal bests and monster stats as JSON, one file of each per account. */
public class HistoryStore
{
	public static final int VERSION = 1;

	public static class SaveFile
	{
		public int version = VERSION;
		public long accountHash;
		public long savedAt;
		/** Newest first. */
		public List<Fight> fights = new ArrayList<>();
	}

	private final Gson gson;
	private final Filepath dir;

	/** @param dir the plugin's data folder (Plugin.getPluginDirectory) */
	public HistoryStore(Gson gson, Filepath dir)
	{
		this.gson = gson;
		this.dir = dir;
	}

	public Filepath fileFor(long accountHash)
	{
		return dir.joinSegment(accountHash + ".json");
	}

	public void save(long accountHash, List<Fight> fights, long now) throws IOException
	{
		SaveFile data = new SaveFile();
		data.accountHash = accountHash;
		data.savedAt = now;
		data.fights = new ArrayList<>(fights);
		write(fileFor(accountHash), data);
	}

	/** Personal bests have their own file, so they outlive the fights they came from. */
	public void saveRecords(long accountHash, BossRecords records) throws IOException
	{
		write(recordsFile(accountHash), records);
	}

	private Filepath recordsFile(long accountHash)
	{
		return dir.joinSegment(accountHash + ".records.json");
	}

	/** Monster stats have no limit, so they live apart from the fight history too. */
	public void saveMonsters(long accountHash, MonsterStats monsters) throws IOException
	{
		write(monstersFile(accountHash), monsters);
	}

	private Filepath monstersFile(long accountHash)
	{
		return dir.joinSegment(accountHash + ".monsters.json");
	}

	/** Writes to a temporary file first, so a crash never leaves a half-written file. */
	private void write(Filepath target, Object data) throws IOException
	{
		dir.createDirectories();
		Filepath tmp = dir.joinSegment(target.getFileName() + ".tmp");
		try (Writer w = tmp.openBufferedWriter())
		{
			gson.toJson(data, w);
		}
		try
		{
			tmp.moveTo(target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
		}
		catch (AtomicMoveNotSupportedException e)
		{
			tmp.moveTo(target, StandardCopyOption.REPLACE_EXISTING);
		}
	}

	/** Saved personal bests, or null when there are none or the file is broken. */
	public BossRecords loadRecords(long accountHash) throws IOException
	{
		Filepath file = recordsFile(accountHash);
		BossRecords data = read(file, BossRecords.class);
		if (data == null)
		{
			return null;
		}
		if (data.byBoss == null)
		{
			file.moveTo(backup(file));
			return null;
		}
		if (data.byBoss.values().removeIf(x -> x == null || x.boss == null))
		{
			repair(file, data);
		}
		return data;
	}

	/** Saved monster stats; empty when there are none yet or the file is broken. */
	public MonsterStats loadMonsters(long accountHash) throws IOException
	{
		Filepath file = monstersFile(accountHash);
		MonsterStats data = read(file, MonsterStats.class);
		if (data == null)
		{
			return new MonsterStats();
		}
		if (data.byName == null)
		{
			file.moveTo(backup(file));
			return new MonsterStats();
		}
		if (data.byName.values().removeIf(m -> m == null || m.name == null || m.kills <= 0 || m.attacks == null
			|| invalidDamage(m.weapons)))
		{
			repair(file, data);
		}
		return data;
	}

	/** Saved fights, newest first; empty when there are none yet or the file is broken. */
	public List<Fight> load(long accountHash) throws IOException
	{
		Filepath file = fileFor(accountHash);
		SaveFile data = read(file, SaveFile.class);
		List<Fight> out = new ArrayList<>();
		if (data == null)
		{
			return out;
		}
		if (data.fights != null)
		{
			for (Fight f : data.fights)
			{
				if (validFight(f))
				{
					out.add(f);
				}
			}
		}
		if (data.fights == null || out.size() != data.fights.size())
		{
			data.fights = out;
			repair(file, data);
		}
		return out;
	}

	private static boolean validFight(Fight f)
	{
		if (f == null || f.id == null || f.players == null || f.targets == null || f.targets.containsValue(null)
			|| f.pauses == null || f.pauses.stream().anyMatch(p -> p == null || p.length < 2))
		{
			return false;
		}
		for (PlayerStats player : f.players.values())
		{
			if (player == null || player.name == null || player.kind == null || invalidDamage(player.byTarget)
				|| invalidDamage(player.estByTarget)
				|| (player.bySource != null && player.bySource.values().stream().anyMatch(HistoryStore::invalidDamage)))
			{
				return false;
			}
		}
		return true;
	}

	private static boolean invalidDamage(Map<String, TargetDamage> damage)
	{
		return damage == null || damage.containsValue(null);
	}

	/** Keep the original until the backup and the atomic replacement have both succeeded. */
	private void repair(Filepath file, Object data) throws IOException
	{
		file.copyTo(backup(file));
		write(file, data);
	}

	private Filepath backup(Filepath file)
	{
		String name = file.getFileName().replaceFirst("\\.json$", "");
		return dir.joinSegment(name + ".broken-" + System.currentTimeMillis() + ".json");
	}

	/**
	 * The file as {@code type}, or null when it is missing or broken. A broken file is kept aside (as
	 * "name.broken-time.json"), so the next save does not overwrite what could still be rescued by hand.
	 */
	private <T> T read(Filepath file, Class<T> type) throws IOException
	{
		if (!file.exists())
		{
			return null;
		}
		try (Reader r = file.openBufferedReader())
		{
			T data = gson.fromJson(r, type);
			if (data == null)
			{
				throw new JsonParseException("Empty save file");
			}
			return data;
		}
		catch (JsonIOException e)
		{
			throw new IOException("Could not read " + file.getFileName(), e);
		}
		catch (JsonParseException e)
		{
			// Gson can wrap a failed disk read in JsonSyntaxException. Keep the original for retry.
			Throwable cause = e.getCause();
			if (cause instanceof IOException && !(cause instanceof MalformedJsonException)
				&& !(cause instanceof EOFException))
			{
				throw new IOException("Could not read " + file.getFileName(), e);
			}
			file.moveTo(backup(file));
			return null;
		}
	}
}
