package com.namatsuri.discordlink.start.boss;

import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.item.component.Unbreakable;

import java.util.List;

/**
 * ボス部屋の扉（破壊対象ブロック範囲）を指定するための専用ネザライト剣ワンド。
 */
public final class BossDoorWandItem {
    public static final String NBT_TAG_KEY = "namatsuri_boss_door_wand";

    private BossDoorWandItem() {
    }

    public static ItemStack createWand() {
        ItemStack stack = new ItemStack(Items.NETHERITE_SWORD);

        CompoundTag tag = new CompoundTag();
        tag.putBoolean(NBT_TAG_KEY, true);
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));

        stack.set(
                DataComponents.CUSTOM_NAME,
                Component.literal("ボス扉 範囲指定ワンド")
                        .withStyle(style -> style.withColor(ChatFormatting.DARK_RED).withBold(true).withItalic(false))
        );

        stack.set(DataComponents.LORE, new ItemLore(List.of(
                Component.literal("左クリック: 扉 Pos1 (始点) を設定").withStyle(s -> s.withColor(ChatFormatting.YELLOW).withItalic(false)),
                Component.literal("右クリック: 扉 Pos2 (終点) を設定").withStyle(s -> s.withColor(ChatFormatting.AQUA).withItalic(false)),
                Component.literal("スニーク+右クリック: 現在の扉範囲を確認").withStyle(s -> s.withColor(ChatFormatting.GRAY).withItalic(false))
        )));

        stack.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
        stack.set(DataComponents.UNBREAKABLE, new Unbreakable(false));
        return stack;
    }

    public static boolean isDoorWand(ItemStack stack) {
        if (stack == null || stack.isEmpty() || !stack.is(Items.NETHERITE_SWORD)) {
            return false;
        }
        CustomData customData = stack.get(DataComponents.CUSTOM_DATA);
        return customData != null && customData.copyTag().getBoolean(NBT_TAG_KEY);
    }
}
