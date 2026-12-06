package com.namatsuri.discordlink.mixin;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.namatsuri.discordlink.config.DiscordLinkConfig;
import com.namatsuri.discordlink.start.PlayerJoinTracker;
import com.namatsuri.discordlink.welcome.WelcomeMessageService;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.players.PlayerList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 初参加判定（playerdata生成前の検知）とバニラ標準の入室メッセージ抑制を行う Mixin。
 */
@Mixin(PlayerList.class)
public final class PlayerListMixin {

    @Inject(method = "placeNewPlayer", at = @At("HEAD"))
    private void namatsuri$onPrePlaceNewPlayer(Connection connection, ServerPlayer player, CommonListenerCookie cookie, CallbackInfo ci) {
        if (player != null) {
            PlayerList self = (PlayerList) (Object) this;
            PlayerJoinTracker.getInstance().onPrePlaceNewPlayer(self.getServer(), player.getUUID());
        }
    }

    @WrapWithCondition(
            method = "placeNewPlayer",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/server/players/PlayerList;broadcastSystemMessage(Lnet/minecraft/network/chat/Component;Z)V"
            )
    )
    private boolean namatsuri$shouldBroadcastVanillaJoin(PlayerList instance, Component message, boolean bypassHiddenChat) {
        if (DiscordLinkConfig.SPEC.isLoaded()
                && DiscordLinkConfig.INSTANCE.welcomeSuppressVanillaJoinLeave.get()
                && WelcomeMessageService.isVanillaJoinMessage(message)) {
            return false;
        }
        return true;
    }
}
