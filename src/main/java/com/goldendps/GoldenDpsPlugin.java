package com.goldendps;

import com.goldendps.model.DefenceDrains;
import com.goldendps.model.Fight;
import com.goldendps.model.FightTracker;
import com.goldendps.model.GameTimes;
import com.goldendps.model.HealType;
import com.goldendps.model.HealthWatcher;
import com.goldendps.model.HistoryStore;
import com.goldendps.model.KillCounts;
import com.goldendps.model.LogoutTimer;
import com.goldendps.model.MeterMode;
import com.goldendps.model.NpcStats;
import com.goldendps.model.PlayerKind;
import com.goldendps.model.RaidPoints;
import com.goldendps.model.RaidScaling;
import com.goldendps.model.TargetMatcher;
import com.goldendps.model.WeaponStyles;
import com.google.gson.Gson;
import com.google.inject.Provides;
import java.io.IOException;
import java.util.ConcurrentModificationException;
import java.util.List;
import java.util.concurrent.Future;
import java.util.concurrent.ScheduledExecutorService;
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
import net.runelite.api.events.FakeXpDrop;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.GameTick;
import net.runelite.api.events.GraphicChanged;
import net.runelite.api.events.HitsplatApplied;
import net.runelite.api.events.ItemContainerChanged;
import net.runelite.api.events.MenuOptionClicked;
import net.runelite.api.events.NpcChanged;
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

	private final LogoutTimer logoutTimer = new LogoutTimer();
	private final FightTracker tracker = new FightTracker();
	private final Bosses bosses = new Bosses();
	private final TargetMatcher matcher = new TargetMatcher();
	private volatile FunHeadLabels funHeadLabels;
	private HitsplatColours hitsplatColours;
	/** Kept over plugin restarts, like the game chat it is read from. */
	private final KillCounts killCounts = new KillCounts();
	private final RaidPoints raidPoints = new RaidPoints();

	// made in startUp, when the injected fields are set
	private FightStorage storage;
	private PartyUpdates partyUpdates;
	private CombatEvents combat;
	private BossPhases phases;
	private HelperHits helpers;
	private YourSpells spells;
	private RaidFights raids;
	private PartyReports reports;
	private MeterViews views;
	private DefenceDrains defence;
	private final RaidScaling raidScaling = new RaidScaling();
	private TargetHitChance hitChance;

	private GoldenDpsPanel panel;
	private volatile DisplayCache display;
	private NavigationButton navButton;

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
		PanelTheme.use(config.panelTheme());
		panel = new GoldenDpsPanel(this);
		display = new DisplayCache(client, config, gson, tracker, views, hitChance, panel);

		overlayManager.add(overlay);
		overlayManager.add(headIconOverlay);
		overlayManager.add(defenceOverlay);
		clientThread.invoke(hitsplatColours::apply);
		wsClient.registerMessage(GoldenDpsUpdate.class);
		wsClient.registerMessage(GoldenDpsPartyMessage.class);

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
		// Keep the file queue across restarts so the next load waits for the shutdown save.
		if (storage == null)
		{
			HistoryStore store = new HistoryStore(gson, getPluginDirectory());
			storage = new FightStorage(tracker, store, executor, clientThread, () -> display.refreshAll());
		}
		NpcStats npcStats = NpcStats.load();
		defence = new DefenceDrains(npcStats, raidScaling);
		partyUpdates = new PartyUpdates(client, partyService, party, config, tracker, bosses, matcher, defence);
		helpers = new HelperHits(client);
		spells = new YourSpells(client);
		WeaponStyles weaponStyles = WeaponStyles.load();
		combat = new CombatEvents(client, partyService, config, tracker, bosses, matcher, healing, barrows, party,
			partyUpdates, defence, helpers, weaponStyles, spells);
		phases = new BossPhases(client, defence);
		hitChance = new TargetHitChance(client, itemManager, slayer, weaponStyles, defence,
			combat, phases, spells, bosses);
		raids = new RaidFights(client, chat, tracker);
		reports = new PartyReports(config, partyService, party, chat, killCounts, raidPoints);
		FunEffects fun = new FunEffects();
		funHeadLabels = new FunHeadLabels(client, config, fun);
		hitsplatColours = new HitsplatColours(client, config);
		views = new MeterViews(config, tracker, storage, new BossHealth(client), barrows, party, fun, defence);
	}

	@Override
	protected void shutDown()
	{
		logoutTimer.cancel();
		// Startup can replace these fields before the client thread runs this cleanup.
		HitsplatColours oldColours = hitsplatColours;
		DisplayCache oldDisplay = display;
		DefenceDrains oldDefence = defence;
		PartyReports oldReports = reports;
		FunHeadLabels oldFunHeadLabels = funHeadLabels;
		CombatEvents oldCombat = combat;
		BossPhases oldPhases = phases;
		HelperHits oldHelpers = helpers;
		YourSpells oldSpells = spells;
		PartyUpdates oldUpdates = partyUpdates;
		clientThread.invoke(() ->
		{
			oldColours.remove();
			long now = System.currentTimeMillis();
			tracker.endRaid(now, "Plugin turned off");
			tracker.endNow(now, "Plugin turned off");
			matcher.clear();
			storage.save();
			storage.unload();
			tracker.clearHistory();
			oldDisplay.clear();
			oldDefence.clear();
			oldReports.clear();
			healing.reset();
			oldFunHeadLabels.clear();
			oldCombat.reset();
			oldPhases.reset();
			oldHelpers.reset();
			oldSpells.reset();
			oldUpdates.clear();
			party.pluginStopped();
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
				display.refreshAll();
				if ("chatColor".equals(e.getKey()))
				{
					chat.recolorOldMessages();
				}
				if (isHitsplatKey(e.getKey()))
				{
					hitsplatColours.apply();
				}
			});
		}
	}

	private static boolean isHitsplatKey(String key)
	{
		return GoldenDpsConfig.RECOLOUR_HITSPLATS_KEY.equals(key) || GoldenDpsConfig.HITSPLAT_COLOUR_KEY.equals(key)
			|| GoldenDpsConfig.MAX_HIT_COLOUR_KEY.equals(key);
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
		combat.graphicChanged(e.getActor());
		phases.graphicChanged(e.getActor());
	}

	@Subscribe
	public void onProjectileMoved(ProjectileMoved e)
	{
		helpers.projectileMoved(e.getProjectile());
		combat.projectileMoved(e.getProjectile());
	}

	@Subscribe
	public void onAnimationChanged(AnimationChanged e)
	{
		helpers.animationChanged(e.getActor());
		combat.animationChanged(e.getActor());
		phases.animationChanged(e.getActor());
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
	public void onFakeXpDrop(FakeXpDrop e)
	{
		combat.fakeXpDrop(e.getSkill());
	}

	@Subscribe
	public void onMenuOptionClicked(MenuOptionClicked e)
	{
		String option = Names.clean(e.getMenuOption());
		int tick = client.getTickCount();
		if ("Eat".equals(option) || "Drink".equals(option) || "Quaff".equals(option))
		{
			healing.eatClicked(e.getItemId(), tick);
		}
		else if ("Cast".equals(option))
		{
			String target = Names.clean(e.getMenuTarget());
			if (target == null)
			{
				return;
			}
			if (target.startsWith("Heal Other"))
			{
				healing.healOtherCast(tick);
				return;
			}
			if (target.startsWith("Heal Group"))
			{
				healing.healOtherCast(tick);
			}
			else if (target.startsWith("Resurrect"))
			{
				helpers.thrallCast(tick, target);
			}
			combat.spellCastClicked(tick, target);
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
		funHeadLabels.overheadTextChanged(e.getActor());
	}

	@Subscribe
	public void onNpcChanged(NpcChanged e)
	{
		phases.npcChanged(e.getNpc());
	}

	@Subscribe
	public void onNpcDespawned(NpcDespawned e)
	{
		NPC npc = e.getNpc();
		combat.despawned(npc);
		phases.despawned(npc);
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
		phases.tick();
		defence.restore(tick);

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
		display.tick();
		funHeadLabels.tick();
	}

	private void addOwnHeal(long now, HealthWatcher.Heal heal)
	{
		if (heal.type == HealType.RECEIVED)
		{
			return;
		}
		tracker.heal(now, Names.localName(client), PlayerKind.LOCAL, heal.type, heal.amount, heal.overheal);
		partyUpdates.addHeal(heal);
	}

	@Subscribe
	public void onGameStateChanged(GameStateChanged e)
	{
		GameState state = e.getGameState();
		if (state == GameState.LOGGED_IN)
		{
			logoutTimer.cancel();
			hitsplatColours.apply();
			storage.loadAccount(client.getAccountHash());
			barrows.loggedIn();
		}
		else if (state == GameState.LOGIN_SCREEN || state == GameState.HOPPING)
		{
			// the party first: an error in the clean-up below must not keep you in the party
			party.loggedOut(state == GameState.LOGIN_SCREEN);
			if (state == GameState.LOGIN_SCREEN)
			{
				logoutTimer.schedule(executor, PartyManager.LEAVE_AFTER_LOGOUT_MS, party::leaveIfStillLoggedOut);
			}
			long now = System.currentTimeMillis();
			String reason = state == GameState.HOPPING ? "World hop" : "Logged out";
			healing.reset();
			funHeadLabels.clear();
			combat.reset();
			phases.reset();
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
			display.refreshOverlays();
		}
	}

	@Subscribe
	public void onClientShutdown(ClientShutdown e)
	{
		logoutTimer.cancel();
		// not on the client thread, but the game loop has stopped by now
		try
		{
			long now = System.currentTimeMillis();
			party.clientClosed();
			barrows.clientClosed(now);
			tracker.endRaid(now, "Client closed");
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
	public void lateHit(Fight fight)
	{
		storage.lateHit(fight);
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
			display.showPanel(false);
		});
	}

	@Subscribe
	public void onUserPart(UserPart e)
	{
		clientThread.invokeLater(() -> party.onMemberLeft(e.getMemberId()));
	}

	// ---- overlay and panel ----

	DisplayCache display()
	{
		return display;
	}

	FunHeadLabels funHeadLabels()
	{
		return funHeadLabels;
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

	// ---- actions from the overlay menu and the panel (Swing thread) ----

	void joinParty(String name)
	{
		runAndRefresh(() -> party.join(name));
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
		runAndRefresh(party::rejoin);
	}

	void leaveParty()
	{
		runAndRefresh(party::leave);
	}

	void kickFromParty(long memberId, String name)
	{
		runAndRefresh(() -> party.kick(memberId, name));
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
			boolean session = GoldenDpsPanel.SESSION_CHOICE.equals(selected);
			reports.sendByHand(views.panelFight(selected, now), kind, session, now);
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
		clientThread.invoke(() -> display.showPanel(false));
	}

	/** Runs a change on the client thread and shows the result. */
	private void runAndRefresh(Runnable action)
	{
		clientThread.invoke(() ->
		{
			action.run();
			display.refreshAll();
		});
	}
}
