package com.goldendps;

import com.goldendps.model.BossRecords;
import com.goldendps.model.Fight;
import com.goldendps.model.FightTracker;
import com.goldendps.model.HistoryStore;
import com.goldendps.model.MonsterStats;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import lombok.extern.slf4j.Slf4j;
import net.runelite.client.callback.ClientThread;

/**
 * Loads and saves the fight history, personal bests and monster stats of the logged-in account.
 * State is changed on the client thread; files are written on the executor from copies. Everything is saved
 * every 30 seconds while it changes, when a fight ends and when you log out.
 */
@Slf4j
class FightStorage
{
	private static final long SAVE_EVERY_MS = 30_000;

	private final FightTracker tracker;
	private final HistoryStore store;
	private final ExecutorService executor;
	private final ClientThread clientThread;
	private final Runnable onLoaded;

	/** Order reads and writes even when the injected executor has multiple workers. */
	private CompletableFuture<Void> fileWork = CompletableFuture.completedFuture(null);
	private final Object saveLock = new Object();
	private PendingSave pendingSave;
	private int loadId;
	private long retryLoadAt;

	private static final class PendingSave
	{
		List<Fight> fights;
		BossRecords records;
		MonsterStats monsters;
	}

	private long account = -1;
	/** The fight history changed since the last save. */
	private boolean dirty;
	/**
	 * The personal bests or monster stats changed since the last save. They change with every kill, a barrage
	 * kills several monsters a tick, so they wait for the next save.
	 */
	private boolean statsDirty;
	private long lastSaveMs;
	private BossRecords records = new BossRecords();
	private MonsterStats monsters = new MonsterStats();
	/** Built only after the stats changed: the panel asks for them every refresh. */
	private List<MonsterStats.Entry> monsterEntries;
	/** Personal bests and monster stats are loaded. */
	private boolean statsLoaded;
	/** Keep only totals during retries, never references to evicted fights. */
	private final Set<String> resetNames = new HashSet<>();
	private boolean resetAll;

	FightStorage(FightTracker tracker, HistoryStore store, ExecutorService executor, ClientThread clientThread,
		Runnable onLoaded)
	{
		this.tracker = tracker;
		this.store = store;
		this.executor = executor;
		this.clientThread = clientThread;
		this.onLoaded = onLoaded;
	}

	/** Switches to this account and loads its data (once per account). */
	void loadAccount(long hash)
	{
		if (hash == -1 || hash == account)
		{
			return;
		}
		if (account != -1)
		{
			save();
		}
		tracker.endNow(System.currentTimeMillis(), "Account changed");
		tracker.clearHistory();
		account = hash;
		dirty = false;
		statsDirty = false;
		records = new BossRecords();
		monsters = new MonsterStats();
		monsterEntries = null;
		statsLoaded = false;
		resetNames.clear();
		resetAll = false;
		queueLoad(hash);
	}

	private void queueLoad(long hash)
	{
		retryLoadAt = 0;
		int request = ++loadId;
		synchronized (saveLock)
		{
			// A save for the next account must never replace work before this load.
			pendingSave = null;
		}
		queueFileWork(() ->
		{
			try
			{
				List<Fight> loaded = store.load(hash);
				BossRecords saved = store.loadRecords(hash);
				MonsterStats savedMonsters = store.loadMonsters(hash);
				clientThread.invokeLater(() -> loaded(request, hash, loaded, saved, savedMonsters));
			}
			catch (Exception ex)
			{
				log.warn("Could not load fight history", ex);
				clientThread.invokeLater(() ->
				{
					if (request == loadId && account == hash)
					{
						retryLoadAt = System.currentTimeMillis() + SAVE_EVERY_MS;
					}
				});
			}
		});
	}

	/** After the file work before it, also when that failed: one failure must not stop all later saves. */
	private void queueFileWork(Runnable work)
	{
		fileWork = fileWork.exceptionally(failed ->
		{
			log.warn("Saving or loading failed", failed);
			return null;
		}).thenRunAsync(work, executor);
	}

	private void loaded(int request, long hash, List<Fight> loaded, BossRecords saved, MonsterStats savedMonsters)
	{
		if (request != loadId || account != hash)
		{
			return;
		}
		if (saved == null)
		{
			saved = new BossRecords();
			saved.seed(loaded);
		}
		if (!resetAll)
		{
			for (String name : resetNames)
			{
				savedMonsters.remove(name);
				saved.remove(name, false);
				saved.remove(name, true);
			}
			for (Fight fight : tracker.getHistory())
			{
				saved.includePriorRecords(fight.comparison);
			}
			records.mergeEarlier(saved);
			monsters.mergeEarlier(savedMonsters);
		}
		statsLoaded = true;
		resetNames.clear();
		statsChanged();

		// fights that ended while loading are newer than the loaded ones
		List<Fight> all = new ArrayList<>(tracker.getHistory());
		all.addAll(loaded);
		tracker.setHistory(all);
		if (dirty)
		{
			save();
		}
		onLoaded.run();
	}

	void unload()
	{
		account = -1;
		retryLoadAt = 0;
		resetNames.clear();
	}

	void fightEnded(Fight fight)
	{
		dirty = true;
		save();
		if (account == -1)
		{
			return;
		}
		addRecord(fight);
		statsChanged();
	}

	/** A monster died in this fight: it shows in the monster stats right away. */
	void monsterDied(Fight fight, String targetKey)
	{
		if (account != -1)
		{
			monsters.addKill(fight, targetKey);
			statsChanged();
		}
	}

	private void addRecord(Fight fight)
	{
		BossRecords.Kill kill = BossRecords.record(fight);
		if (kill != null)
		{
			kill.fightId = fight.id;
			fight.comparison = records.add(kill);
		}
	}

	void lateHit(Fight fight)
	{
		dirty = true;
		if (fight.comparison != null && !fight.comparison.kill.party)
		{
			BossRecords.Kill updated = BossRecords.record(fight);
			if (updated != null && updated.party)
			{
				fight.comparison = records.reclassify(fight.comparison, updated);
				statsChanged();
			}
		}
	}

	/** The game told the real time of a fight that already ended: its personal best gets that time. */
	void gameTimeChanged(Fight fight)
	{
		dirty = true;
		if (account != -1)
		{
			retimeRecord(fight);
			statsChanged();
		}
	}

	private void retimeRecord(Fight fight)
	{
		BossRecords.Compare compare = fight.comparison;
		BossRecords.Kill kill = BossRecords.record(fight);
		if (compare != null && kill != null)
		{
			records.retime(compare, kill.timeMs, kill.myDps);
		}
	}

	/** Saves a running fight and new stats now and then, so a crash loses little. */
	void tick(long now)
	{
		if (retryLoadAt != 0 && now >= retryLoadAt)
		{
			queueLoad(account);
		}
		if (tracker.getCurrent() != null)
		{
			dirty = true;
		}
		if ((dirty || statsDirty) && now - lastSaveMs >= SAVE_EVERY_MS)
		{
			save();
		}
	}

	void save()
	{
		if (account == -1)
		{
			return;
		}
		// Never replace disk history with the partial list seen during login.
		if (!statsLoaded)
		{
			dirty = true;
			return;
		}

		long acc = account;
		List<Fight> fights = snapshot();
		BossRecords recordsCopy = statsDirty ? records.copy() : null;
		MonsterStats monstersCopy = statsDirty ? monsters.copy() : null;
		dirty = false;
		statsDirty = false;
		lastSaveMs = System.currentTimeMillis();

		PendingSave batch;
		boolean schedule;
		synchronized (saveLock)
		{
			schedule = pendingSave == null;
			if (schedule)
			{
				pendingSave = new PendingSave();
			}
			batch = pendingSave;
			batch.fights = fights;
			// A history-only save must keep stats from an earlier request in this batch.
			if (recordsCopy != null)
			{
				batch.records = recordsCopy;
				batch.monsters = monstersCopy;
			}
		}
		if (schedule)
		{
			queueFileWork(() -> writeBatch(acc, batch));
		}
	}

	/** Wait for the latest snapshot and any older writes ahead of it. */
	Future<?> saveNow()
	{
		if (account == -1 || !statsLoaded)
		{
			return null;
		}
		save();
		return fileWork;
	}

	private void writeBatch(long acc, PendingSave batch)
	{
		synchronized (saveLock)
		{
			if (pendingSave == batch)
			{
				pendingSave = null;
			}
		}
		// Once detached, only this worker can access the batch. Never lock around disk I/O.
		write(acc, batch.fights);
		if (batch.records != null)
		{
			writeStats(acc, batch.records, batch.monsters);
		}
	}

	BossRecords.Record record(String boss, boolean party)
	{
		return records.get(boss, party);
	}

	/**
	 * Every monster, raid and Barrows run with its stats and personal bests, last kill first. The same list
	 * comes back until the stats change.
	 */
	List<MonsterStats.Entry> monsterEntries()
	{
		if (monsterEntries == null)
		{
			monsterEntries = monsters.entries(records.list());
		}
		return monsterEntries;
	}

	/** Deletes the stats and personal bests of one monster, raid or Barrows run. */
	void resetMonster(String name)
	{
		if (!statsLoaded && !resetAll)
		{
			resetNames.add(name);
			dirty = true;
		}
		monsters.remove(name);
		records.remove(name, false);
		records.remove(name, true);
		for (Fight fight : tracker.getHistory())
		{
			if (fight.comparison != null && name.equals(fight.comparison.kill.boss))
			{
				fight.comparison = null;
			}
		}
		statsChanged();
	}

	/** Deletes the stats and personal bests of everything. */
	void resetAllMonsters()
	{
		resetAll = !statsLoaded;
		dirty |= resetAll;
		resetNames.clear();
		monsters = new MonsterStats();
		records = new BossRecords();
		for (Fight fight : tracker.getHistory())
		{
			fight.comparison = null;
		}
		statsChanged();
	}

	/** Every change to the stats ends here: the panel list is built again, the files written with the next save. */
	private void statsChanged()
	{
		monsterEntries = null;
		statsDirty = true;
	}

	/**
	 * The fights to save, newest first. Fights that can still change are copied, as they are written on another
	 * thread: the running fight, and fights that ended so recently that late party hits can still come in.
	 */
	private List<Fight> snapshot()
	{
		long now = System.currentTimeMillis();
		List<Fight> out = new ArrayList<>();
		Fight current = tracker.getCurrent();
		if (current != null && current.knownDamage() > 0)
		{
			Fight unfinished = current.copy();
			unfinished.endMs = Math.max(unfinished.startMs, unfinished.lastActivityMs);
			unfinished.endReason = "Not finished (saved)";
			out.add(unfinished);
		}
		for (Fight f : tracker.getHistory())
		{
			out.add(FightTracker.isSettled(f, now) ? f : f.copy());
		}
		return out;
	}

	private void write(long acc, List<Fight> fights)
	{
		try
		{
			store.save(acc, fights, System.currentTimeMillis());
		}
		catch (Exception ex)
		{
			log.warn("Could not save fight history", ex);
			retryOnNextSave(acc, false);
		}
	}

	private void writeStats(long acc, BossRecords recordsCopy, MonsterStats monstersCopy)
	{
		try
		{
			store.saveRecords(acc, recordsCopy);
			store.saveMonsters(acc, monstersCopy);
		}
		catch (Exception ex)
		{
			log.warn("Could not save personal bests and monster stats", ex);
			retryOnNextSave(acc, true);
		}
	}

	/** Retry with fresh data on the regular timer, without replaying an old snapshot. */
	private void retryOnNextSave(long acc, boolean stats)
	{
		clientThread.invokeLater(() ->
		{
			if (account == acc)
			{
				dirty |= !stats;
				statsDirty |= stats;
			}
		});
	}
}
