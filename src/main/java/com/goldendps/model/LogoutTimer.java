package com.goldendps.model;

import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

/** Only the latest logout can leave the party. Login and plugin shutdown cancel it. */
public final class LogoutTimer
{
	private ScheduledFuture<?> pending;
	private long generation;

	public synchronized void schedule(ScheduledExecutorService executor, long delayMs, Runnable leave)
	{
		cancel();
		long logout = generation;
		pending = executor.schedule(() -> leaveIfCurrent(logout, leave), delayMs, TimeUnit.MILLISECONDS);
	}

	public synchronized void cancel()
	{
		generation++;
		if (pending != null)
		{
			pending.cancel(false);
			pending = null;
		}
	}

	private synchronized void leaveIfCurrent(long logout, Runnable leave)
	{
		// cancel(false) cannot stop a callback that the executor has already started.
		if (logout == generation && pending != null)
		{
			pending = null;
			leave.run();
		}
	}
}
