package com.goldendps;

import com.goldendps.model.DefenceDrains;
import com.goldendps.model.Fight;
import com.goldendps.model.FightReport;
import com.goldendps.model.FightTracker;
import com.goldendps.model.GameTimes;
import com.goldendps.model.HealType;
import com.goldendps.model.HealthWatcher;
import com.goldendps.model.HistoryStore;
import com.goldendps.model.KillCounts;
import com.goldendps.model.MeterMode;
import com.goldendps.model.MonsterStats;
import com.goldendps.model.NpcStats;
import com.goldendps.model.PlayerKind;
import com.goldendps.model.RaidPoints;
import com.goldendps.model.RaidScaling;
import com.goldendps.model.TargetMatcher;
import com.goldendps.model.WeaponStyles;
import com.google.gson.Gson;
import com.google.inject.Provides;
import java.io.IOException;
import java.util.Collections;
import java.util.ConcurrentModificationException;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Future;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import javax.inject.Inject;
import javax.swing.SwingUtilities;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.ChatMessageType;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.NPC;
import net.runelite.api.Player;
import net.runelite.api.Skill;
import net.runelite.api.events.AnimationChanged;
import net.runelite.api.events.ChatMessage;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.GameTick;
import net.runelite.api.events.GraphicChanged;
import net.runelite.api.events.HitsplatApplied;
import net.runelite.api.events.ItemContainerChanged;
import net.runelite.api.events.MenuOptionClicked;
import net.runelite.api.events.NpcDespawned;
import net.runelite.api.events.NpcSpawned;
import net.runelite.api.events.OverheadTextChanged;
import net.runelite.api.events.ProjectileMoved;
import net.runelite.api.events.StatChanged;
import net.runelite.api.gameval.InventoryID;
import net.runelite.api.gameval.VarbitID;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.events.ClientShutdown;
import net.runelite.client.events.ConfigChanged;
import net.runelite.client.game.ItemManager;
import net.runelite.client.party.PartyService;
import net.runelite.client.party.WSClient;
import net.runelite.client.party.events.UserPart;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDependency;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.plugins.slayer.SlayerPlugin;
import net.runelite.client.plugins.slayer.SlayerPluginService;
import net.runelite.client.ui.ClientToolbar;
import net.runelite.client.ui.NavigationButton;
import net.runelite.client.ui.overlay.OverlayManager;
import net.runelite.client.util.ImageUtil;
import net.runelite.client.util.Text;

/**
 * Damage and healing meter. Game data is read and counted on the client thread; party messages
 * are moved there from the websocket thread, and the panel receives finished reports on the
 * Swing thread.
 */
@Slf4j
@PluginDescriptor(
	name = "GoldenDPS",
	description = "DPS, damage and healing meter for groups and individuals",
	tags = {"dps", "damage", "meter", "party", "healing", "boss", "pvm", "raid"},
	internalName = "goldendps",
	// fights and personal bests used to be saved in .runelite/goldendps
	legacyDataDirectory = "goldendps"
)
// the hit chance counts the slayer helmet on the task that RuneLite's Slayer plugin knows
@PluginDependency(SlayerPlugin.class)
public class GoldenDpsPlugin extends Plugin implements FightTracker.Listener
{
	private static final int PANEL_EVERY_TICKS = 2;
	/** NPCs further away than this left your view (the game shows about 15 tiles around you). */
	private static final int OUT_OF_VIEW_TILES = 12;
	private static final String PANEL_TOGGLES_KEY = "panelToggles";

	@Inject
	private Client client;

	@Inject
	private ClientThread clientThread;

	@Inject
	private ConfigManager configManager;

	@Inject
	private GoldenDpsConfig config;

	@Inject
	private OverlayManager overlayManager;

	@Inject
	private GoldenDpsOverlay overlay;

	@Inject
	private HeadIconOverlay headIconOverlay;

	@Inject
	private DefenceOverlay defenceOverlay;

	@Inject
	private ItemManager itemManager;

	@Inject
	private SlayerPluginService slayer;

	@Inject
	private ClientToolbar clientToolbar;

	@Inject
	private PartyService partyService;

	@Inject
	private WSClient wsClient;

	@Inject
	private Gson gson;

	@Inject
	private ScheduledExecutorService executor;

	@Inject
	private ChatNotifier chat;

	@Inject
	private PartyManager party;

	@Inject
	private LocalHealing healing;

	@Inject
	private BarrowsTracker barrows;

	private final FightTracker tracker = new FightTracker();
	private final Bosses bosses = new Bosses();
	private final TargetMatcher matcher = new TargetMatcher();
	private final FunEffects fun = new FunEffects();
	private FunLineChat funLineChat;
	/** Kept over plugin restarts, like the game chat it is read from. */
	private final KillCounts killCounts = new KillCounts();
	private final RaidPoints raidPoints = new RaidPoints();

	// made in startUp, when the injected fields are set
	private FightStorage storage;
	private PartyUpdates partyUpdates;
	private CombatEvents combat;
	private HelperHits helpers;
	private YourSpells spells;
	private RaidFights raids;
	private PartyReports reports;
	private MeterViews views;
	private DefenceDrains defence;
	private final RaidScaling raidScaling = new RaidScaling();
	private TargetHitChance hitChance;
	/** Your hit chance on the monster you attack, null when unknown; read by the panel. */
	private volatile TargetHitChance.Result hitChanceCache;

	private GoldenDpsPanel panel;
	private NavigationButton navButton;
	private int ticks;
	/** The panel data last shown, as JSON, to skip rebuilding the panel when nothing changed. */
	private String shownPanelData;
	/** Left out of that JSON: the same list comes back until the monster stats change. */
	private List<MonsterStats.Entry> shownMonsters;
	private volatile FightReport overlayCache;
	private volatile BossMeter bossCache;
	/** Target key to the lines above that NPC. */
	private volatile Map<String, DefenceLabel> defenceCache = Collections.emptyMap();
	/** Worked out on the client thread: the overlay must not read the fight history. */
	private volatile boolean overallGoingOn;
	private volatile boolean overallPaused;

	@Provides
	GoldenDpsConfig provideConfig(ConfigManager configManager)
	{
		return configManager.getConfig(GoldenDpsConfig.class);
	}

	@Override
	protected void startUp() throws IOException
	{
		createParts();
		tracker.setListener(this);

		overlayManager.add(overlay);
		overlayManager.add(headIconOverlay);
		overlayManager.add(defenceOverlay);
		wsClient.registerMessage(GoldenDpsUpdate.class);
		wsClient.registerMessage(GoldenDpsPartyMessage.class);

		PanelTheme.use(config.panelTheme());
		panel = new GoldenDpsPanel(this);
		navButton = NavigationButton.builder()
			.tooltip("GoldenDPS")
			.icon(ImageUtil.loadImageResource(GoldenDpsPlugin.class, "icon.png"))
			.priority(7)
			.panel(panel)
			.build();
		clientToolbar.addNavigation(navButton);

		clientThread.invoke(() ->
		{
			if (client.getGameState() == GameState.LOGGED_IN)
			{
				storage.loadAccount(client.getAccountHash());
			}
		});
	}

	private void createParts() throws IOException
	{
		HistoryStore store = new HistoryStore(gson, getPluginDirectory());
		storage = new FightStorage(tracker, store, executor, clientThread, () ->
		{
			refreshOverlay();
			updatePanel();
		});
		NpcStats npcStats = NpcStats.load();
		defence = new DefenceDrains(npcStats, raidScaling);
		partyUpdates = new PartyUpdates(client, partyService, party, config, tracker, bosses, matcher, defence);
		helpers = new HelperHits(client);
		spells = new YourSpells(client);
		combat = new CombatEvents(client, partyService, config, tracker, bosses, matcher, healing, barrows, party,
			partyUpdates, defence, helpers);
		hitChance = new TargetHitChance(client, itemManager, slayer, npcStats, WeaponStyles.load(), defence,
			raidScaling, combat, spells, bosses);
		raids = new RaidFights(client, chat, tracker);
		reports = new PartyReports(config, partyService, party, chat, storage, killCounts, raidPoints);
		funLineChat = new FunLineChat(client, config, fun);
		views = new MeterViews(config, tracker, storage, new BossHealth(client), barrows, party, fun, defence);
	}

	@Override
	protected void shutDown()
	{
		clientThread.invoke(() ->
		{
			tracker.endNow(System.currentTimeMillis(), "Plugin turned off");
			storage.save();
			storage.unload();
			tracker.clearHistory();
			overlayCache = null;
			bossCache = null;
			hitChanceCache = null;
			defence.clear();
			defenceCache = Collections.emptyMap();
			reports.clear();
			healing.reset();
			partyUpdates.clear();
		});
		wsClient.unregisterMessage(GoldenDpsUpdate.class);
		wsClient.unregisterMessage(GoldenDpsPartyMessage.class);
		overlayManager.remove(overlay);
		overlayManager.remove(headIconOverlay);
		overlayManager.remove(defenceOverlay);
		clientToolbar.removeNavigation(navButton);
		panel = null;
		navButton = null;
	}

	@Subscribe
	public void onConfigChanged(ConfigChanged e)
	{
		if (GoldenDpsConfig.GROUP.equals(e.getGroup()))
		{
			if (GoldenDpsConfig.THEME_KEY.equals(e.getKey()))
			{
				useTheme();
			}
			clientThread.invoke(() ->
			{
				refreshOverlay();
				updatePanel();
				if ("chatColor".equals(e.getKey()))
				{
					chat.recolorOldMessages();
				}
			});
		}
	}

	/** The panel keeps what it built so far, so it takes the new colors in place. */
	private void useTheme()
	{
		PanelTheme old = PanelTheme.current();
		PanelTheme.use(config.panelTheme());
		GoldenDpsPanel p = panel;
		if (p != null)
		{
			SwingUtilities.invokeLater(() -> p.recolor(old, PanelTheme.current()));
		}
	}

	// ---- game events ----

	@Subscribe
	public void onHitsplatApplied(HitsplatApplied e)
	{
		combat.hitsplatApplied(e.getActor(), e.getHitsplat());
	}

	@Subscribe
	public void onGraphicChanged(GraphicChanged e)
	{
		spells.graphicChanged(e.getActor());
	}

	@Subscribe
	public void onProjectileMoved(ProjectileMoved e)
	{
		helpers.projectileMoved(e.getProjectile());
		spells.projectileMoved(e.getProjectile());
	}

	@Subscribe
	public void onAnimationChanged(AnimationChanged e)
	{
		helpers.animationChanged(e.getActor());
		combat.animationChanged(e.getActor());
	}

	@Subscribe
	public void onStatChanged(StatChanged e)
	{
		if (e.getSkill() == Skill.HITPOINTS)
		{
			healing.hpChanged(e.getLevel(), e.getBoostedLevel());
		}
	}

	@Subscribe
	public void onMenuOptionClicked(MenuOptionClicked e)
	{
		String option = Text.removeTags(e.getMenuOption());
		if (option == null)
		{
			return;
		}
		int tick = client.getTickCount();
		if (option.equals("Eat") || option.equals("Drink") || option.equals("Quaff"))
		{
			healing.eatClicked(e.getItemId(), tick);
		}
		else if (option.equals("Cast"))
		{
			String target = Text.removeTags(e.getMenuTarget());
			if (target == null)
			{
				return;
			}
			if (target.startsWith("Heal Other") || target.startsWith("Heal Group"))
			{
				healing.healOtherCast(tick);
			}
			else if (target.startsWith("Resurrect"))
			{
				helpers.thrallCast(tick, target);
			}
			else if (target.contains("->"))
			{
				combat.spellCastClicked(tick, target);
			}
		}
	}

	@Subscribe
	public void onItemContainerChanged(ItemContainerChanged e)
	{
		if (e.getContainerId() == InventoryID.INV)
		{
			healing.inventoryChanged(e.getItemContainer(), client.getTickCount());
		}
	}

	@Subscribe
	public void onOverheadTextChanged(OverheadTextChanged e)
	{
		funLineChat.overheadTextChanged(e.getActor());
	}

	@Subscribe
	public void onNpcDespawned(NpcDespawned e)
	{
		NPC npc = e.getNpc();
		helpers.npcDespawned(npc);
		String key = TargetMatcher.key(client.getWorld(), npc.getIndex());
		if (npc.isDead() || !isOutOfView(npc))
		{
			defence.remove(key);
		}
		else
		{
			defence.outOfView(client.getTickCount(), key);
		}
		if (npc.isDead())
		{
			// the fight may end with this death, so take it before
			Fight fight = tracker.getCurrent();
			tracker.npcDied(System.currentTimeMillis(), key, bosses.isBoss(npc.getId(), Names.clean(npc.getName())));
			if (fight != null)
			{
				storage.monsterDied(fight, key);
			}
			barrows.died(System.currentTimeMillis(), Names.clean(npc.getName()));
		}
		else
		{
			tracker.npcGone(System.currentTimeMillis(), key);
		}
	}

	@Subscribe
	public void onNpcSpawned(NpcSpawned e)
	{
		defence.inView(TargetMatcher.key(client.getWorld(), e.getNpc().getIndex()));
		helpers.npcSpawned(e.getNpc());
	}

	/**
	 * Far from you, so it walked out of view and may come back. An NPC that disappears close by (a new phase of
	 * the Great Olm, for example) starts fresh.
	 */
	private boolean isOutOfView(NPC npc)
	{
		Player you = client.getLocalPlayer();
		return you != null && npc.getWorldLocation().distanceTo(you.getWorldLocation()) > OUT_OF_VIEW_TILES;
	}

	@Subscribe
	public void onChatMessage(ChatMessage e)
	{
		if (e.getType() == ChatMessageType.GAMEMESSAGE)
		{
			long now = System.currentTimeMillis();
			killCounts.message(now, e.getMessage());
			raidPoints.message(now, e.getMessage());
			raids.gameMessage(now, e.getMessage());
			barrows.gameMessage(now, e.getMessage(), tracker);
			takeGameTime(now, e.getMessage());
			spells.gameMessage(e.getMessage());
		}
	}

	private void takeGameTime(long now, String message)
	{
		GameTimes.Time time = GameTimes.parse(message);
		Fight ended = time == null ? null : tracker.gameTime(now, time);
		if (ended != null)
		{
			storage.gameTimeChanged(ended);
		}
	}

	@Subscribe
	public void onGameTick(GameTick e)
	{
		long now = System.currentTimeMillis();
		int tick = client.getTickCount();

		updateRaidScaling();
		combat.tick(tick);

		List<HealthWatcher.Heal> heals = healing.endTick(tick);
		if (tracker.getCurrent() != null)
		{
			heals.forEach(heal -> addOwnHeal(now, heal));
		}

		tracker.tick(now);
		barrows.tick(now, tick);
		partyUpdates.send();
		reports.sendDue(tick);
		storage.tick(now);
		raids.tick(now);
		party.tick(now, raids.isInsideRaid());
		refreshOverlay();
		funLineChat.tick();
		if (++ticks % PANEL_EVERY_TICKS == 0)
		{
			showPanel(true);
		}
	}

	private void addOwnHeal(long now, HealthWatcher.Heal heal)
	{
		if (heal.type == HealType.RECEIVED)
		{
			return;
		}
		tracker.heal(now, localName(), PlayerKind.LOCAL, heal.type, heal.amount, heal.overheal);
		partyUpdates.addHeal(heal);
	}

	@Subscribe
	public void onGameStateChanged(GameStateChanged e)
	{
		GameState state = e.getGameState();
		if (state == GameState.LOGGED_IN)
		{
			storage.loadAccount(client.getAccountHash());
			barrows.loggedIn();
		}
		else if (state == GameState.LOGIN_SCREEN || state == GameState.HOPPING)
		{
			// the party first: an error in the clean-up below must not keep you in the party
			party.loggedOut(state == GameState.LOGIN_SCREEN);
			if (state == GameState.LOGIN_SCREEN)
			{
				executor.schedule(party::leaveIfStillLoggedOut, PartyManager.LEAVE_AFTER_LOGOUT_MS,
					TimeUnit.MILLISECONDS);
			}
			long now = System.currentTimeMillis();
			String reason = state == GameState.HOPPING ? "World hop" : "Logged out";
			healing.reset();
			combat.reset();
			helpers.reset();
			spells.reset();
			matcher.clear();
			defence.clear();
			raids.reset();
			barrows.loggedOut(now);
			partyUpdates.clear();
			tracker.endRaid(now, reason);
			tracker.endNow(now, reason);
			storage.save();
			refreshOverlay();
		}
	}

	@Subscribe
	public void onClientShutdown(ClientShutdown e)
	{
		// not on the client thread, but the game loop has stopped by now
		try
		{
			long now = System.currentTimeMillis();
			party.clientClosed();
			barrows.clientClosed(now);
			tracker.endNow(now, "Client closed");
			Future<?> write = storage.saveNow();
			if (write != null)
			{
				e.waitFor(write);
			}
		}
		catch (ConcurrentModificationException ex)
		{
			log.warn("Could not save on shutdown", ex);
		}
	}

	@Override
	public void fightEnded(Fight fight)
	{
		storage.fightEnded(fight);
		reports.fightEnded(fight, client.getTickCount());
	}

	// ---- party ----

	@Subscribe
	public void onGoldenDpsUpdate(GoldenDpsUpdate update)
	{
		clientThread.invokeLater(() -> partyUpdates.receive(update));
	}

	@Subscribe
	public void onGoldenDpsPartyMessage(GoldenDpsPartyMessage message)
	{
		clientThread.invokeLater(() ->
		{
			party.onMessage(message);
			updatePanel();
		});
	}

	@Subscribe
	public void onUserPart(UserPart e)
	{
		clientThread.invokeLater(() -> party.onMemberLeft(e.getMemberId()));
	}

	// ---- overlay and panel ----

	FightReport overlayReport()
	{
		return overlayCache;
	}

	BossMeter bossMeter()
	{
		return bossCache;
	}

	boolean isFightRunning()
	{
		return overallGoingOn;
	}

	boolean isFightPaused()
	{
		return overallPaused;
	}

	String barrowsRunTime()
	{
		return barrows.liveTime();
	}

	boolean isBarrowsRunPaused()
	{
		return barrows.isPaused();
	}

	/** The overlays draw on their own thread, so what they show is built here on the client thread. */
	private void refreshOverlay()
	{
		long now = System.currentTimeMillis();
		overlayCache = views.overlayReport(now);
		overallGoingOn = tracker.isOverallGoingOn(now);
		// between two fights of the overall meter, or no hits for a while in the running fight
		Fight running = tracker.getCurrent();
		overallPaused = running != null ? running.isPaused(now) : overallGoingOn;
		views.updateFun(now);
		bossCache = views.bossMeter(now);
		hitChanceCache = config.showHitChance() ? hitChance.now() : null;
		defenceCache = views.defenceLabels(config.showDefence(), hitChanceCache);
	}

	/**
	 * What the raid scales its monsters by. The highest Hitpoints level in the party is not shown by the game,
	 * so your own is used.
	 */
	private void updateRaidScaling()
	{
		raidScaling.update(tracker.getRaid(), client.getVarbitValue(VarbitID.RAIDS_CLIENT_PARTYSIZE),
			client.getVarbitValue(VarbitID.RAIDS_CHALLENGE_MODE) == 1, client.getRealSkillLevel(Skill.HITPOINTS),
			client.getVarbitValue(VarbitID.TOA_CLIENT_RAID_LEVEL));
	}

	/** Target key to the text above that NPC; read by the defence overlay. */
	Map<String, DefenceLabel> defenceLabels()
	{
		return defenceCache;
	}

	FunEffects fun()
	{
		return fun;
	}

	/** Builds the panel data on the client thread and hands it to Swing. */
	void updatePanel()
	{
		showPanel(false);
	}

	/**
	 * @param onlyIfChanged for the regular refresh: rebuilding the panel runs on the Swing thread, which also
	 *                      handles the game's mouse, so needless rebuilds make turning the camera stutter
	 */
	private void showPanel(boolean onlyIfChanged)
	{
		GoldenDpsPanel p = panel;
		if (p == null || !p.isPanelOpen())
		{
			return;
		}
		GoldenDpsPanel.Data data = views.panelData(p.getSelectedId(), localName(), System.currentTimeMillis(),
			hitChanceCache);
		String json = gson.toJson(data);
		if (onlyIfChanged && json.equals(shownPanelData) && data.monsters == shownMonsters)
		{
			return;
		}
		shownPanelData = json;
		shownMonsters = data.monsters;
		SwingUtilities.invokeLater(() -> p.update(data));
	}

	// ---- actions from the overlay menu and the panel (Swing thread) ----

	void joinParty(String name)
	{
		clientThread.invoke(() ->
		{
			party.join(name);
			updatePanel();
		});
	}

	void randomPartyName()
	{
		clientThread.invoke(() ->
		{
			String name = party.randomName();
			GoldenDpsPanel p = panel;
			if (name != null && p != null)
			{
				SwingUtilities.invokeLater(() -> p.setPartyName(name));
			}
		});
	}

	void rejoinParty()
	{
		clientThread.invoke(() ->
		{
			party.rejoin();
			updatePanel();
		});
	}

	void leaveParty()
	{
		clientThread.invoke(() ->
		{
			party.leave();
			updatePanel();
		});
	}

	void kickFromParty(long memberId, String name)
	{
		clientThread.invoke(() ->
		{
			party.kick(memberId, name);
			updatePanel();
		});
	}

	/** Reports what the overlay shows: the fight (or session), or the boss of the boss meter. */
	void reportOverlayToParty(ReportKind kind)
	{
		clientThread.invoke(() ->
		{
			long now = System.currentTimeMillis();
			reports.sendByHand(views.overlayFight(kind, now), kind, views.isSessionOverlay(), now);
		});
	}

	/** Reports the fight picked in the panel. */
	void reportPanelToParty(ReportKind kind)
	{
		GoldenDpsPanel p = panel;
		String selected = p == null ? null : p.getSelectedId();
		clientThread.invoke(() ->
		{
			long now = System.currentTimeMillis();
			reports.sendByHand(views.panelFight(selected, now), kind, GoldenDpsPanel.SESSION_CHOICE.equals(selected), now);
		});
	}

	void setMode(MeterMode mode)
	{
		configManager.setConfiguration(GoldenDpsConfig.GROUP, GoldenDpsConfig.MODE_KEY, mode);
	}

	void setBossOnly(boolean bossOnly)
	{
		configManager.setConfiguration(GoldenDpsConfig.GROUP, GoldenDpsConfig.BOSS_ONLY_KEY, bossOnly);
	}

	void setScope(GoldenDpsConfig.Scope scope)
	{
		configManager.setConfiguration(GoldenDpsConfig.GROUP, GoldenDpsConfig.SCOPE_KEY, scope);
	}

	void resetSession()
	{
		runAndRefresh(() ->
		{
			tracker.resetSession(System.currentTimeMillis());
			storage.save();
		});
	}

	void endFight()
	{
		runAndRefresh(() -> tracker.endNow(System.currentTimeMillis(), "Ended by you"));
	}

	void resetMonster(String name)
	{
		runAndRefresh(() -> storage.resetMonster(name));
	}

	void resetAllMonsters()
	{
		runAndRefresh(storage::resetAllMonsters);
	}

	void clearHistory()
	{
		runAndRefresh(() ->
		{
			tracker.clearHistory();
			storage.save();
		});
	}

	/** The panel sections that are shown or hidden against their default, comma separated. */
	String panelToggles()
	{
		String toggles = configManager.getConfiguration(GoldenDpsConfig.STATE_GROUP, PANEL_TOGGLES_KEY);
		return toggles == null ? "" : toggles;
	}

	void savePanelToggles(String toggles)
	{
		configManager.setConfiguration(GoldenDpsConfig.STATE_GROUP, PANEL_TOGGLES_KEY, toggles);
	}

	void requestPanelUpdate()
	{
		clientThread.invoke(this::updatePanel);
	}

	/** Runs a change to the fights on the client thread and shows the result. */
	private void runAndRefresh(Runnable action)
	{
		clientThread.invoke(() ->
		{
			action.run();
			refreshOverlay();
			updatePanel();
		});
	}

	private String localName()
	{
		return Names.localName(client);
	}
}
