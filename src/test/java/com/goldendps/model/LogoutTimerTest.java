package com.goldendps.model;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import org.junit.Test;

public class LogoutTimerTest
{
	@Test
	public void loginShutdownAndAnotherLogoutInvalidateOldCallbacks()
	{
		List<Runnable> callbacks = new ArrayList<>();
		ScheduledThreadPoolExecutor executor = new ScheduledThreadPoolExecutor(1)
		{
			@Override
			public ScheduledFuture<?> schedule(Runnable command, long delay, TimeUnit unit)
			{
				callbacks.add(command);
				return super.schedule(command, 1, TimeUnit.DAYS);
			}
		};
		try
		{
			LogoutTimer timer = new LogoutTimer();
			List<String> left = new ArrayList<>();
			timer.schedule(executor, 10000, () -> left.add("first"));
			timer.cancel();
			callbacks.get(0).run();
			assertTrue(left.isEmpty());
			timer.schedule(executor, 10000, () -> left.add("second"));
			timer.schedule(executor, 10000, () -> left.add("third"));
			callbacks.get(1).run();
			callbacks.get(2).run();
			assertEquals(List.of("third"), left);
		}
		finally
		{
			executor.shutdownNow();
		}
	}
}
