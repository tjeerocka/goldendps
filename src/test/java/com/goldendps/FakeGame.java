package com.goldendps;

import java.lang.reflect.Proxy;
import java.util.Arrays;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import net.runelite.api.ActorSpotAnim;
import net.runelite.api.IterableHashTable;

/** Stand-ins for the game's objects in tests. */
final class FakeGame
{
	private FakeGame()
	{
	}

	/**
	 * A game object that answers only these methods; the others give 0, false or null. "getSkillExperience[MAGIC]"
	 * answers only for that argument.
	 */
	static <T> T fake(Class<T> type, Map<String, Supplier<Object>> answers)
	{
		return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, (self, method, args) ->
		{
			switch (method.getName())
			{
				case "equals":
					return self == args[0];
				case "hashCode":
					return System.identityHashCode(self);
				default:
					Supplier<Object> answer = answers.getOrDefault(method.getName() + Arrays.toString(args),
						answers.get(method.getName()));
					return answer != null ? answer.get() : nothing(method.getReturnType());
			}
		}));
	}

	private static Object nothing(Class<?> type)
	{
		if (type == boolean.class)
		{
			return false;
		}
		return type == int.class ? (Object) 0 : null;
	}

	/** The graphics on a monster or player, as the game gives them. */
	static IterableHashTable<ActorSpotAnim> graphics(List<ActorSpotAnim> graphics)
	{
		return new IterableHashTable<ActorSpotAnim>()
		{
			@Override
			public ActorSpotAnim get(long hash)
			{
				return null;
			}

			@Override
			public void put(ActorSpotAnim node, long hash)
			{
			}

			@Override
			public Iterator<ActorSpotAnim> iterator()
			{
				return graphics.iterator();
			}
		};
	}
}
