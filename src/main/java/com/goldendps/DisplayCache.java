package com.goldendps;

import com.goldendps.model.Fight;
import com.goldendps.model.FightReport;
import com.goldendps.model.FightTracker;
import com.goldendps.model.MonsterStats;
import com.goldendps.model.TargetMatcher;
import com.google.gson.Gson;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import javax.swing.SwingUtilities;
import net.runelite.api.Client;
import net.runelite.api.NPC;
import net.runelite.api.WorldView;

/**
 * What the overlays and the side panel show. It is built on the client thread: the overlays draw the last
 * build, and the panel gets a new one on the Swing thread, only when something in it changed.
 */
class DisplayCache
{
	private static final int PANEL_EVERY_TICKS = 2;

	private final Client client;
	private final GoldenDpsConfig config;
	private final Gson gson;
	private final FightTracker tracker;
	private final MeterViews views;
	private final TargetHitChance hitChance;
	private final GoldenDpsPanel panel;

	private volatile FightReport meter;
	private volatile BossMeter bossMeter;
	/** Only NPCs with visible labels, replaced as a whole each tick. */
	private volatile Map<NPC, DefenceLabel> defenceLabels = Collections.emptyMap();
	/** Your hit chance on the monster you attack, null when unknown; the panel shows it too. */
	private volatile TargetHitChance.Result yourHitChance;
	/** Worked out once a tick: the overlay draws every frame and must not go through the fight history. */
	private volatile boolean fightRunning;
	private volatile boolean fightPaused;
	private int ticks;
	/** The panel data last shown, as JSON, to skip rebuilding the panel when nothing changed. */
	private String shownPanelData;
	/** One waiting rebuild at most, even if Swing is busy. */
	private final AtomicReference<Runnable> pendingPanel = new AtomicReference<>();
	/** Left out of that JSON: the same list comes back until the monster stats change. */
	private List<MonsterStats.Entry> shownMonsters;

	DisplayCache(Client client, GoldenDpsConfig config, Gson gson, FightTracker tracker, MeterViews views,
		TargetHitChance hitChance, GoldenDpsPanel panel)
	{
		this.client = client;
		this.config = config;
		this.gson = gson;
		this.tracker = tracker;
		this.views = views;
		this.hitChance = hitChance;
		this.panel = panel;
	}

	/** The overlays every tick, the open panel every second tick when it changed. Client thread. */
	void tick()
	{
		refreshOverlays();
		if (++ticks % PANEL_EVERY_TICKS == 0)
		{
			showPanel(true);
		}
	}

	/** Builds what the overlays show. Client thread. */
	void refreshOverlays()
	{
		long now = System.currentTimeMillis();
		meter = views.overlayReport(now);
		fightRunning = tracker.isOverallGoingOn(now);
		// between two fights of the overall meter, or no hits for a while in the running fight
		Fight running = tracker.getCurrent();
		fightPaused = running != null ? running.isPaused(now) : fightRunning;
		views.updateFun(now);
		bossMeter = views.bossMeter(now);
		yourHitChance = config.showHitChance() ? hitChance.now() : null;
		defenceLabels = visibleLabels(views.defenceLabels(config.showDefence(), yourHitChance));
	}

	private Map<NPC, DefenceLabel> visibleLabels(Map<String, DefenceLabel> labels)
	{
		WorldView view = client.getTopLevelWorldView();
		if (labels.isEmpty() || view == null)
		{
			return Collections.emptyMap();
		}
		Map<NPC, DefenceLabel> visible = new IdentityHashMap<>();
		int world = client.getWorld();
		for (NPC npc : view.npcs())
		{
			DefenceLabel label = npc == null ? null : labels.get(TargetMatcher.key(world, npc.getIndex()));
			if (label != null)
			{
				visible.put(npc, label);
				if (visible.size() == labels.size())
				{
					break;
				}
			}
		}
		return visible;
	}

	/** Builds what the overlays show and the panel data, now. Client thread. */
	void refreshAll()
	{
		refreshOverlays();
		showPanel(false);
	}

	/**
	 * @param onlyIfChanged for the regular refresh: rebuilding the panel runs on the Swing thread, which also
	 *                      handles the game's mouse, so needless rebuilds make turning the camera stutter
	 */
	void showPanel(boolean onlyIfChanged)
	{
		if (!panel.isPanelOpen())
		{
			return;
		}
		String selection = panel.getSelectedId();
		GoldenDpsPanel.Data data = views.panelData(selection, Names.localName(client),
			System.currentTimeMillis(), yourHitChance);
		// The panel displays one decimal. Smaller rate changes should not rebuild Swing components.
		data.killRates.forEach(rate -> rate.perHour = Math.round(rate.perHour * 10) / 10.0);
		String json = gson.toJson(data);
		if (onlyIfChanged && json.equals(shownPanelData) && data.monsters == shownMonsters)
		{
			return;
		}
		shownPanelData = json;
		shownMonsters = data.monsters;
		Runnable update = () ->
		{
			if (panel.isPanelOpen() && selection.equals(panel.getSelectedId()))
			{
				panel.update(data);
			}
		};
		if (pendingPanel.getAndSet(update) == null)
		{
			SwingUtilities.invokeLater(() ->
			{
				Runnable latest = pendingPanel.getAndSet(null);
				if (latest != null)
				{
					latest.run();
				}
			});
		}
	}

	/** The plugin was turned off: nothing to draw. */
	void clear()
	{
		pendingPanel.set(null);
		shownPanelData = null;
		shownMonsters = null;
		meter = null;
		bossMeter = null;
		yourHitChance = null;
		defenceLabels = Collections.emptyMap();
	}

	/** The main meter, or null. */
	FightReport meter()
	{
		return meter;
	}

	/** The boss meter, or null. */
	BossMeter bossMeter()
	{
		return bossMeter;
	}

	/** A fight runs, or the overall meter still adds up the last fights. */
	boolean isFightRunning()
	{
		return fightRunning;
	}

	boolean isFightPaused()
	{
		return fightPaused;
	}

	Map<NPC, DefenceLabel> defenceLabels()
	{
		return defenceLabels;
	}
}
