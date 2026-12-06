package com.namatsuri.discordlink.mixin;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.namatsuri.discordlink.config.DiscordLinkConfig;
import com.namatsuri.discordlink.welcome.WelcomeMessageService;
import net.minecraft.network.chat.Component;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.server.players.PlayerList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * バニラ標準の退出メッセージ (multiplayer.player.left) を抑制する Mixin。
 */
@Mixin(ServerGamePacketListenerImpl.class)
public final class ServerGamePacketListenerImplMixin {

    @WrapWithCondition(
            method = "removePlayerFromWorld",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/server/players/PlayerList;broadcastSystemMessage(Lnet/minecraft/network/chat/Component;Z)V"
            )
    )
    private boolean namatsuri$shouldBroadcastVanillaLeave(PlayerList instance, Component message, boolean bypassHiddenChat) {
        if (DiscordLinkConfig.SPEC.isLoaded()
                && DiscordLinkConfig.INSTANCE.welcomeSuppressVanillaJoinLeave.get()
                && WelcomeMessageService.isVanillaLeaveMessage(message)) {
            return false;
        }
        return true;
    }
}
