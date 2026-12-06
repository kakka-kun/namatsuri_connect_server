package com.namatsuri.discordlink.start.boss;

import com.namatsuri.discordlink.util.TextFormatUtil;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemLore;

import java.util.List;

/**
 * ボスイベント途中参加者が通常参加へ離脱するための専用アイテム。
 */
public final class BossLeaveItem {
    public static final String NBT_TAG_KEY = "namatsuri_boss_leave";

    private BossLeaveItem() {
    }

    public static ItemStack createLeaveItem() {
        ItemStack stack = new ItemStack(Items.RECOVERY_COMPASS);
        CompoundTag tag = new CompoundTag();
        tag.putBoolean(NBT_TAG_KEY, true);
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        stack.set(
                DataComponents.CUSTOM_NAME,
                TextFormatUtil.parse("&e&l観戦を終了して通常参加する").withStyle(s -> s.withItalic(false))
        );
        stack.set(DataComponents.LORE, new ItemLore(List.of(
                TextFormatUtil.parse("&f右クリックで使用すると観戦を終了し").withStyle(s -> s.withItalic(false)),
                TextFormatUtil.parse("&fランダムTPして通常参加を開始します").withStyle(s -> s.withItalic(false)),
                TextFormatUtil.parse("&7（スペクテイター視点中はチャットのボタンからも離脱可能）").withStyle(s -> s.withItalic(false))
        )));
        stack.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
        return stack;
    }

    public static boolean isLeaveItem(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return false;
        }
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        return data != null && data.copyTag().getBoolean(NBT_TAG_KEY);
    }

    public static void removeLeaveItems(ServerPlayer player) {
        if (player == null) {
            return;
        }
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            ItemStack stack = player.getInventory().getItem(i);
            if (isLeaveItem(stack)) {
                player.getInventory().setItem(i, ItemStack.EMPTY);
            }
        }
        player.getInventory().setChanged();
    }
}
