package com.goldendps;

import static com.goldendps.FakeGame.fake;
import static org.junit.Assert.assertEquals;
import com.goldendps.model.DefenceDrains;
import com.goldendps.model.NpcStats;
import com.goldendps.model.RaidScaling;
import com.google.common.collect.ImmutableMap;
import java.util.ArrayList;
import java.util.List;
import net.runelite.api.ActorSpotAnim;
import net.runelite.api.Client;
import net.runelite.api.Item;
import net.runelite.api.ItemContainer;
import net.runelite.api.NPC;
import net.runelite.api.NPCComposition;
import net.runelite.api.gameval.ItemID;
import net.runelite.api.gameval.SpotanimID;
import org.junit.Before;
import org.junit.Test;

/** Shadow Barrage with the Shadow ancient sceptre, cast at tick 100 (game cycle 3000). */
public class YourSpellDrainsTest
{
	private static final int WEAPON_SLOT = 3;

	private int tick = 100;
	private final List<ActorSpotAnim> graphics = new ArrayList<>();
	private final NPC graardor = fake(NPC.class, ImmutableMap.of(
		"getId", () -> 2215,
		"getName", () -> "General Graardor",
		"getComposition", () -> fake(NPCComposition.class, ImmutableMap.of()),
		"getSpotAnims", () -> FakeGame.graphics(graphics)));
	private DefenceDrains defence;
	private YourSpellDrains drains;

	@Before
	public void wearTheShadowSceptre() throws Exception
	{
		Item[] worn = new Item[WEAPON_SLOT + 1];
		worn[WEAPON_SLOT] = new Item(ItemID.ANCIENT_SCEPTRE_SHADOW, 1);
		ItemContainer container = fake(ItemContainer.class, ImmutableMap.of("getItems", () -> worn));
		Client client = fake(Client.class, ImmutableMap.of(
			"getTickCount", () -> tick,
			"getGameCycle", () -> tick * 30,
			"getItemContainer", () -> container));
		defence = new DefenceDrains(NpcStats.load(), new RaidScaling());
		drains = new YourSpellDrains(client, defence,
			new PartyUpdates(client, null, null, null, null, null, null, defence), new LocalHealing(client));
	}

	@Test
	public void aBarrageDrainsWhenItsImpactIsSentWithTheCast()
	{
		drains.yourAreaCast(graardor);
		impact(2);
		waitTicks(2);
		drains.yourHitLanded(graardor, tick);
		waitTicks(1);
		assertEquals(1, defence.all().size());
	}

	@Test
	public void aBarrageDrainsWhenItsImpactIsSentAsItLands()
	{
		drains.yourAreaCast(graardor);
		waitTicks(2);
		impact(0);
		drains.yourHitLanded(graardor, tick);
		waitTicks(1);
		assertEquals(1, defence.all().size());
	}

	@Test
	public void aBarrageThatMissesDrainsNothing()
	{
		drains.yourAreaCast(graardor);
		impact(2);
		waitTicks(8);
		assertEquals(0, defence.all().size());
	}

	private void impact(int ticksUntilShown)
	{
		int start = (tick + ticksUntilShown) * 30;
		graphics.add(fake(ActorSpotAnim.class, ImmutableMap.of(
			"getId", () -> SpotanimID.SHADOW_BARRAGE_IMPACT,
			"getStartCycle", () -> start)));
		drains.graphicChanged(graardor);
	}

	private void waitTicks(int ticks)
	{
		for (int i = 0; i < ticks; i++)
		{
			drains.tick(tick);
			tick++;
		}
	}
}
