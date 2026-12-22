package com.goldendps;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.assertFalse;
import com.goldendps.model.Fight;
import com.goldendps.model.FightTracker;
import com.goldendps.model.HistoryStore;
import com.goldendps.model.PlayerKind;
import com.google.gson.Gson;
import java.nio.file.Files;
import java.nio.file.Path;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.AbstractExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.util.Filepath;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class FightStorageTest
{
	private static final long ACCOUNT = 5L;

	@Rule
	public TemporaryFolder folder = new TemporaryFolder();

	private final FightTracker tracker = new FightTracker();
	private final HeldWrites writes = new HeldWrites();
	private HistoryStore store;
	private FightStorage storage;

	/** Keeps the file work until the test runs it, so the test can count it. */
	private static final class HeldWrites extends AbstractExecutorService
	{
		final List<Runnable> tasks = new ArrayList<>();

		@Override
		public void execute(Runnable task)
		{
			tasks.add(task);
		}

		void runAll()
		{
			List<Runnable> now = new ArrayList<>(tasks);
			tasks.clear();
			now.forEach(Runnable::run);
		}

		@Override
		public void shutdown()
		{
		}

		@Override
		public List<Runnable> shutdownNow()
		{
			return new ArrayList<>();
		}

		@Override
		public boolean isShutdown()
		{
			return false;
		}

		@Override
		public boolean isTerminated()
		{
			return false;
		}

		@Override
		public boolean awaitTermination(long timeout, TimeUnit unit)
		{
			return true;
		}
	}

	@Before
	public void setUp()
	{
		store = new HistoryStore(new Gson(), Filepath.Unchecked.getRooted(folder.getRoot().toPath()));
		ClientThread clientThread = new ClientThread()
		{
			@Override
			public void invokeLater(Runnable r)
			{
				r.run();
			}
		};
		storage = new FightStorage(tracker, store, writes, clientThread, () ->
		{
		});
		tracker.setListener(storage::fightEnded);
		storage.loadAccount(ACCOUNT);
		writes.runAll();
	}

	/** Like the plugin: your hit, then the death, which counts the kill before the fight may end. */
	private void kill(long now, String key)
	{
		tracker.playerHit(now, "Me", PlayerKind.LOCAL, key, 1, "Dust devil", false, 30, false, "Ice Barrage", false);
		tracker.seenHit(now, key, 1, "Dust devil", false, 30);
		Fight fight = tracker.getCurrent();
		tracker.npcDied(now, key, false);
		storage.monsterDied(fight, key);
	}

	@Test
	public void resetsDuringLoginKeepOnlyLaterKills() throws Exception
	{
		for (boolean all : new boolean[]{false, true})
		{
			kill(1000, "301:1");
			tracker.endNow(2000, "Done");
			writes.runAll();
			storage.unload();
			storage.loadAccount(ACCOUNT);
			kill(3000, "301:2");
			if (all)
			{
				storage.resetAllMonsters();
			}
			else
			{
				storage.resetMonster("Dust devil");
			}
			kill(4000, "301:3");
			tracker.endNow(5000, "Done");
			writes.runAll();
			writes.runAll();
			assertEquals(1, store.loadMonsters(ACCOUNT).byName.get("Dust devil").kills);
		}
	}

	@Test
	public void lateDamageRestoresPreviousSoloBest() throws Exception
	{
		tracker.setListener(new FightTracker.Listener()
		{
			public void fightEnded(Fight fight)
			{
				storage.fightEnded(fight);
			}

			public void lateHit(Fight fight)
			{
				storage.lateHit(fight);
			}
		});
		for (int i = 1; i <= 2; i++)
		{
			tracker.playerHit(i * 10000, "Me", PlayerKind.LOCAL, "301:1", 1, "Vorkath", true, 50 * i, false, null, false);
			tracker.npcDied(i * 10000 + 1000, "301:1", true);
		}
		tracker.playerHit(21100, "Alfa", PlayerKind.PARTY, "301:1", 1, "Vorkath", true, 10, false, null, false);
		storage.save();
		writes.runAll();
		assertEquals(50, store.loadRecords(ACCOUNT).get("Vorkath", false).mostDamage);
		assertEquals(100, store.loadRecords(ACCOUNT).get("Vorkath", true).mostDamage);
	}

	@Test
	public void failedHistoryWriteRetriesWithNoPendingStats() throws Exception
	{
		Path history = Files.createDirectory(folder.getRoot().toPath().resolve(ACCOUNT + ".json.tmp"));
		kill(1000, "301:1");
		tracker.endNow(2000, "Done");
		writes.runAll();
		assertTrue(store.load(ACCOUNT).isEmpty());
		Files.delete(history);
		storage.tick(System.currentTimeMillis() + 31_000);
		writes.runAll();
		assertEquals(1, store.load(ACCOUNT).size());
	}

	@Test
	public void failedWritesRetryEvenAfterCombatStops() throws Exception
	{
		Path dir = folder.getRoot().toPath();
		Path stats = Files.createDirectory(dir.resolve(ACCOUNT + ".monsters.json.tmp"));
		kill(1000, "301:1");
		tracker.endNow(2000, "Done");
		writes.runAll();
		assertEquals(1, store.load(ACCOUNT).size());
		assertTrue(store.loadMonsters(ACCOUNT).byName.isEmpty());
		Files.delete(stats);
		storage.tick(System.currentTimeMillis());
		assertTrue(writes.tasks.isEmpty());
		storage.tick(System.currentTimeMillis() + 31_000);
		writes.runAll();
		assertEquals(1, store.load(ACCOUNT).size());
		assertEquals(1, store.loadMonsters(ACCOUNT).byName.get("Dust devil").kills);
	}

	@Test
	public void comparisonsFollowHistoryAndAreNeverSaved() throws Exception
	{
		for (int i = 0; i < 250; i++)
		{
			long start = 1000L + i * 60_000L;
			tracker.playerHit(start, "Me", PlayerKind.LOCAL, "301:1", 1, "Vorkath", true, 50, false, null, false);
			tracker.npcDied(start + 1000, "301:1", true);
		}
		assertEquals("only one history snapshot waiting", 1, writes.tasks.size());
		assertEquals(200, tracker.getHistory().size());
		assertTrue(tracker.getHistory().stream().allMatch(f -> f.comparison != null));
		storage.save();
		writes.runAll();
		assertTrue(store.load(ACCOUNT).stream().allMatch(f -> f.comparison == null));
		storage.resetAllMonsters();
		assertTrue(tracker.getHistory().stream().allMatch(f -> f.comparison == null));
	}

	@Test
	public void savingDuringLoginWaitsForExistingHistory() throws Exception
	{
		kill(1000, "301:1");
		tracker.endNow(2000, "Done");
		writes.runAll();
		storage.unload();
		storage.loadAccount(ACCOUNT);
		kill(3000, "301:2");
		tracker.endNow(4000, "Done");
		assertTrue(storage.saveNow() == null);
		assertEquals("only the load is queued", 1, writes.tasks.size());
		writes.runAll();
		writes.runAll();
		assertEquals(2, store.load(ACCOUNT).size());
	}

	@Test
	public void killsWaitForTheNextSave() throws Exception
	{
		writes.tasks.clear();
		for (int i = 0; i < 9; i++)
		{
			kill(1000, "301:" + i);
		}
		assertTrue("a barrage of kills writes nothing yet", writes.tasks.isEmpty());

		storage.save();
		assertEquals("one write for the fights and all the stats", 1, writes.tasks.size());
		writes.runAll();
		assertEquals(9, store.loadMonsters(ACCOUNT).byName.get("Dust devil").kills);
	}

	@Test
	public void newStatsAreSavedWithinHalfAMinute() throws Exception
	{
		storage.save();
		writes.runAll();
		kill(1000, "301:1");
		storage.tick(System.currentTimeMillis());
		assertTrue("not right after the last save", writes.tasks.isEmpty());

		storage.tick(System.currentTimeMillis() + 30_000);
		writes.runAll();
		assertEquals(1, store.loadMonsters(ACCOUNT).byName.get("Dust devil").kills);
	}

	@Test
	public void savedFightsLoadWithTheSameDamage() throws Exception
	{
		for (int i = 0; i < 20; i++)
		{
			long start = i * 60_000L;
			tracker.playerHit(start, "Me", PlayerKind.LOCAL, "301:1", 1, "Vorkath", true, 40 + i, false, null, false);
			tracker.npcDied(start + 1000, "301:1", true);
		}
		storage.save();
		writes.runAll();

		List<Fight> loaded = store.load(ACCOUNT);
		assertEquals(20, loaded.size());
		for (int i = 0; i < loaded.size(); i++)
		{
			assertEquals(tracker.getHistory().get(i).knownDamage(), loaded.get(i).knownDamage());
		}
	}

	@Test
	public void shutdownWaitsForMergedHistoryAndStats() throws Exception
	{
		kill(1000, "301:1");
		storage.save();
		kill(2000, "301:2");
		storage.save();
		Future<?> last = storage.saveNow();
		assertEquals(1, writes.tasks.size());
		assertFalse(last.isDone());
		writes.runAll();
		assertTrue(last.isDone());
		assertEquals(60, store.load(ACCOUNT).get(0).knownDamage());
		assertEquals(2, store.loadMonsters(ACCOUNT).byName.get("Dust devil").kills);
	}

	@Test
	public void switchingAccountsKeepsWritesBeforeTheNewLoad() throws Exception
	{
		kill(1000, "301:1");
		tracker.endNow(2000, "Done");
		storage.loadAccount(ACCOUNT + 1);
		assertEquals("load waits for the save", 1, writes.tasks.size());
		writes.runAll();
		assertEquals(1, store.load(ACCOUNT).size());
		writes.runAll();
		kill(3000, "301:2");
		storage.save();
		writes.runAll();
		assertEquals(1, store.loadMonsters(ACCOUNT).byName.get("Dust devil").kills);
		assertEquals(1, store.loadMonsters(ACCOUNT + 1).byName.get("Dust devil").kills);
	}

	@Test
	public void temporaryLoadFailureRetriesWithoutDroppingNewKills() throws Exception
	{
		kill(1000, "301:1");
		tracker.endNow(2000, "Done");
		writes.runAll();
		storage.unload();
		Path history = folder.getRoot().toPath().resolve(ACCOUNT + ".json");
		Path moved = Files.move(history, history.resolveSibling("original.json"));
		Files.createDirectory(history);
		storage.loadAccount(ACCOUNT);
		writes.runAll();
		kill(3000, "301:2");
		tracker.endNow(4000, "Done");
		storage.tick(System.currentTimeMillis());
		assertTrue(writes.tasks.isEmpty());
		Files.delete(history);
		Files.move(moved, history);
		storage.tick(System.currentTimeMillis() + 31_000);
		writes.runAll();
		writes.runAll();
		assertEquals(2, store.load(ACCOUNT).size());
		assertEquals(2, store.loadMonsters(ACCOUNT).byName.get("Dust devil").kills);
	}

	@Test
	public void oneFailedWriteDoesNotStopLaterSaves() throws Exception
	{
		HistoryStore failsOnce = new HistoryStore(new Gson(), Filepath.Unchecked.getRooted(folder.getRoot().toPath()))
		{
			private boolean failed;

			@Override
			public void save(long accountHash, List<Fight> fights, long now) throws IOException
			{
				if (!failed)
				{
					failed = true;
					throw new AssertionError("the disk is gone");
				}
				super.save(accountHash, fights, now);
			}
		};
		ClientThread clientThread = new ClientThread()
		{
			@Override
			public void invokeLater(Runnable r)
			{
				r.run();
			}
		};
		FightStorage storage = new FightStorage(tracker, failsOnce, writes, clientThread, () ->
		{
		});
		tracker.setListener(storage::fightEnded);
		storage.loadAccount(7L);
		writes.runAll();

		tracker.playerHit(1000, "Me", PlayerKind.LOCAL, "301:1", 1, "Vorkath", true, 40, false, null, false);
		tracker.npcDied(2000, "301:1", true);
		writes.runAll();
		tracker.playerHit(9000, "Me", PlayerKind.LOCAL, "301:1", 1, "Vorkath", true, 50, false, null, false);
		tracker.npcDied(10_000, "301:1", true);
		writes.runAll();

		assertEquals("the second save still writes both fights", 2, failsOnce.load(7L).size());
	}
}
