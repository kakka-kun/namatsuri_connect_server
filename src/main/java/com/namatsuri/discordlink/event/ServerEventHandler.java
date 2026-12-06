package com.namatsuri.discordlink.event;

import com.namatsuri.discordlink.analytics.AnalyticsCollector;
import com.namatsuri.discordlink.analytics.AnalyticsWebServer;
import com.namatsuri.discordlink.bridge.DiscordBridgeManager;
import com.namatsuri.discordlink.chest.PrivateChestManager;
import com.namatsuri.discordlink.command.DiscordLinkCommand;
import com.namatsuri.discordlink.command.HomeCommand;
import com.namatsuri.discordlink.command.ImeCommand;
import com.namatsuri.discordlink.command.SleepVoteCommand;
import com.namatsuri.discordlink.command.StartCommand;
import com.namatsuri.discordlink.compat.MowziesCompatHandler;
import com.namatsuri.discordlink.config.ConfigMigrationService;
import com.namatsuri.discordlink.config.DiscordLinkConfig;
import com.namatsuri.discordlink.config.StateStore;
import com.namatsuri.discordlink.gameplay.SitManager;
import com.namatsuri.discordlink.ime.ChatImeManager;
import com.namatsuri.discordlink.sleep.SleepVoteManager;
import com.namatsuri.discordlink.spawn.SpawnLocationManager;
import com.namatsuri.discordlink.start.CheckpointManager;
import com.namatsuri.discordlink.start.EventStartManager;
import com.namatsuri.discordlink.start.PlayerJoinTracker;
import com.namatsuri.discordlink.start.PlayerModeManager;
import com.namatsuri.discordlink.start.boss.BossConfigInputManager;
import com.namatsuri.discordlink.start.boss.BossDoorWandHandler;
import com.namatsuri.discordlink.start.boss.BossEventManager;
import com.namatsuri.discordlink.start.ui.AdminConfigInputManager;
import com.namatsuri.discordlink.start.wand.TpWandHandler;
import com.namatsuri.discordlink.tab.TabListManager;
import com.namatsuri.discordlink.welcome.WelcomeMessageService;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.ServerChatEvent;
import net.neoforged.neoforge.event.entity.EntityMountEvent;
import net.neoforged.neoforge.event.entity.item.ItemTossEvent;
import net.neoforged.neoforge.event.entity.living.LivingChangeTargetEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * NeoForge ゲームイベントを各マネージャーへ橋渡しするハンドラ。
 */
public final class ServerEventHandler {

    @SubscribeEvent
    public void onServerStarted(ServerStartedEvent event) {
        StateStore.getInstance().load();
        ConfigMigrationService.getInstance().onServerStarted(event.getServer());
        PlayerJoinTracker.getInstance().onServerStarted(event.getServer());
        SleepVoteManager.getInstance().onServerStarted();
        ChatImeManager.getInstance().onServerStarted();
        DiscordBridgeManager.getInstance().onServerStarted(event.getServer());
        EventStartManager.getInstance().onServerStarted(event.getServer());
        BossEventManager.getInstance().onServerStarted(event.getServer());
        TabListManager.getInstance().onServerStarted(event.getServer());
        AnalyticsCollector.getInstance().onServerStarted(event.getServer());
        AnalyticsWebServer.getInstance().start();
    }

    @SubscribeEvent
    public void onServerStopping(ServerStoppingEvent event) {
        AnalyticsWebServer.getInstance().stop();
        AnalyticsCollector.getInstance().onServerStopping();
        SitManager.getInstance().onServerStopping();
        SleepVoteManager.getInstance().onServerStopping();
        BossEventManager.getInstance().onServerStopping(event.getServer());
        EventStartManager.getInstance().onServerStopping(event.getServer());
        TabListManager.getInstance().onServerStopping(event.getServer());
        DiscordBridgeManager.getInstance().onServerStopping(event.getServer());
        ChatImeManager.getInstance().onServerStopping();
    }

    @SubscribeEvent
    public void onServerTick(ServerTickEvent.Post event) {
        PlayerModeManager.getInstance().onServerTick(event.getServer());
        EventStartManager.getInstance().onServerTick(event.getServer());
        BossEventManager.getInstance().onServerTick(event.getServer());
        CheckpointManager.getInstance().onServerTick(event.getServer());
        PrivateChestManager.onServerTick(event.getServer());
        SleepVoteManager.getInstance().onServerTick(event.getServer());
        TabListManager.getInstance().onServerTick(event.getServer());
        AnalyticsCollector.getInstance().onServerTick(event.getServer());
    }

    @SubscribeEvent
    public void onServerChat(ServerChatEvent event) {
        if (BossConfigInputManager.getInstance().handleChatInput(event)) {
            return;
        }
        if (AdminConfigInputManager.getInstance().handleChatInput(event)) {
            return;
        }
        ChatImeManager.getInstance().onServerChat(event);
    }

    @SubscribeEvent
    public void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            DiscordBridgeManager.getInstance().onPlayerJoin(player);
            boolean isFirstJoin = WelcomeMessageService.onPlayerJoin(player);
            if (isFirstJoin) {
                SpawnLocationManager.getInstance().onFirstJoinSpawn(player);
            }
            PlayerModeManager.getInstance().onPlayerJoin(player);
            BossEventManager.getInstance().onPlayerJoin(player);
            EventStartManager.getInstance().onPlayerJoin(player, isFirstJoin);
            TabListManager.getInstance().onPlayerJoin(player);
            AnalyticsCollector.getInstance().onPlayerJoin(player);
        }
    }

    @SubscribeEvent
    public void onPlayerRespawn(PlayerEvent.PlayerRespawnEvent event) {
        SpawnLocationManager.getInstance().onPlayerRespawn(event);
    }

    @SubscribeEvent
    public void onLivingDrops(LivingDropsEvent event) {
        BossEventManager.getInstance().onLivingDrops(event);
    }

    @SubscribeEvent
    public void onLivingChangeTarget(LivingChangeTargetEvent event) {
        MowziesCompatHandler.onLivingChangeTarget(event);
    }

    @SubscribeEvent
    public void onLivingIncomingDamage(LivingIncomingDamageEvent event) {
        MowziesCompatHandler.onLivingIncomingDamage(event);
    }

    @SubscribeEvent
    public void onLivingDeath(LivingDeathEvent event) {
        MowziesCompatHandler.onLivingDeath(event);
    }

    @SubscribeEvent
    public void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            DiscordBridgeManager.getInstance().onPlayerLeave(player);
            WelcomeMessageService.onPlayerLeave(player);
            PlayerModeManager.getInstance().onPlayerLeave(player);
            BossEventManager.getInstance().onPlayerLeave(player);
            BossConfigInputManager.getInstance().onPlayerLeave(player);
            AdminConfigInputManager.getInstance().onPlayerLeave(player);
            EventStartManager.getInstance().onPlayerLeave(player);
            SitManager.getInstance().onPlayerLeave(player);
            TabListManager.getInstance().onPlayerLeave(player);
            AnalyticsCollector.getInstance().onPlayerLeave(player);
        }
    }

    @SubscribeEvent
    public void onTabListNameFormat(PlayerEvent.TabListNameFormat event) {
        TabListManager.getInstance().onTabListNameFormat(event);
    }

    @SubscribeEvent
    public void onLeftClickBlock(PlayerInteractEvent.LeftClickBlock event) {
        TpWandHandler.onLeftClickBlock(event);
        BossDoorWandHandler.onLeftClickBlock(event);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        PrivateChestManager.onRightClickBlock(event);
        if (event.isCanceled()) {
            return;
        }
        TpWandHandler.onRightClickBlock(event);
        BossDoorWandHandler.onRightClickBlock(event);
        BossEventManager.getInstance().onRightClickBlock(event);
        if (!event.isCanceled()) {
            SitManager.getInstance().onRightClickBlock(event);
        }
    }

    @SubscribeEvent
    public void onEntityMount(EntityMountEvent event) {
        SitManager.getInstance().onEntityMount(event);
    }

    @SubscribeEvent
    public void onFarmlandTrample(BlockEvent.FarmlandTrampleEvent event) {
        if (DiscordLinkConfig.SPEC.isLoaded() && DiscordLinkConfig.INSTANCE.preventFarmlandTrample.get()) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public void onRightClickItem(PlayerInteractEvent.RightClickItem event) {
        TpWandHandler.onRightClickItem(event);
        BossDoorWandHandler.onRightClickItem(event);
        BossEventManager.getInstance().onRightClickItem(event);
    }

    @SubscribeEvent
    public void onItemToss(ItemTossEvent event) {
        BossEventManager.getInstance().onItemToss(event);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void onBlockBreak(BlockEvent.BreakEvent event) {
        PrivateChestManager.onBlockBreak(event);
        if (event.isCanceled()) {
            return;
        }
        TpWandHandler.onBlockBreak(event);
        BossDoorWandHandler.onBlockBreak(event);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void onBlockPlace(BlockEvent.EntityPlaceEvent event) {
        PrivateChestManager.onBlockPlace(event);
    }

    @SubscribeEvent
    public void onExplosionDetonate(ExplosionEvent.Detonate event) {
        PrivateChestManager.onExplosionDetonate(event);
    }

    @SubscribeEvent
    public void onRegisterCommands(RegisterCommandsEvent event) {
        DiscordLinkCommand.register(event.getDispatcher());
        StartCommand.register(event.getDispatcher());
        ImeCommand.register(event.getDispatcher());
        HomeCommand.register(event.getDispatcher());
        SleepVoteCommand.register(event.getDispatcher());
    }
}
