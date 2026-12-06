package com.namatsuri.discordlink.start.wand;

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
 * コマンド (/start wand) でのみ入手できるランダムTP範囲指定用の専用金の斧。
 * クラフトや金床改名で作成した通常の金の斧には反応しません。
 */
public final class TpWandItem {
    public static final String NBT_TAG_KEY = "namatsuri_tp_wand";

    private TpWandItem() {
    }

    public static ItemStack createWand() {
        ItemStack stack = new ItemStack(Items.GOLDEN_AXE);

        CompoundTag tag = new CompoundTag();
        tag.putBoolean(NBT_TAG_KEY, true);
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));

        stack.set(
                DataComponents.CUSTOM_NAME,
                Component.literal("交流会 TP範囲指定ワンド")
                        .withStyle(style -> style.withColor(ChatFormatting.GOLD).withBold(true).withItalic(false))
        );

        stack.set(DataComponents.LORE, new ItemLore(List.of(
                Component.literal("左クリック: Pos1 (始点) を設定").withStyle(s -> s.withColor(ChatFormatting.YELLOW).withItalic(false)),
                Component.literal("右クリック: Pos2 (終点) を設定").withStyle(s -> s.withColor(ChatFormatting.AQUA).withItalic(false)),
                Component.literal("スニーク+右クリック: 現在の範囲を確認").withStyle(s -> s.withColor(ChatFormatting.GRAY).withItalic(false))
        )));

        stack.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
        stack.set(DataComponents.UNBREAKABLE, new Unbreakable(false));
        return stack;
    }

    public static boolean isTpWand(ItemStack stack) {
        if (stack == null || stack.isEmpty() || !stack.is(Items.GOLDEN_AXE)) {
            return false;
        }
        CustomData customData = stack.get(DataComponents.CUSTOM_DATA);
        if (customData == null) {
            return false;
        }
        return customData.copyTag().getBoolean(NBT_TAG_KEY);
    }
}
