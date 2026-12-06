package com.namatsuri.discordlink.start.hud;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.time.Instant;
import java.util.Collection;

/**
 * イベントHUD（タイトル・常時表示HUD）の描画方式を抽象化するインターフェース。
 * バニラ互換のサーバーHUDとクライアント側ビジュアルMOD連携を疎結合に保ちます。
 */
public interface EventHudPresenter {
    void showStartTitle(Collection<ServerPlayer> targets);

    void startEventHud(MinecraftServer server, Instant startedAt);

    void updateEventHud(MinecraftServer server, Instant startedAt);

    void stopEventHud(MinecraftServer server);

    void onPlayerJoin(ServerPlayer player, boolean eventActive);

    void onPlayerLeave(ServerPlayer player);

    void onConfigReloaded(MinecraftServer server, boolean eventActive, Instant startedAt);

    boolean isHudActive();
}
