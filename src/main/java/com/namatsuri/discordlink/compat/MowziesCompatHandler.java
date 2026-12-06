package com.namatsuri.discordlink.compat;

import com.namatsuri.discordlink.config.DiscordLinkConfig;
import com.namatsuri.discordlink.start.boss.BossEventManager;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.advancements.AdvancementProgress;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.PlayerAdvancements;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.event.entity.living.LivingChangeTargetEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;

import java.util.List;
import java.util.Map;

/**
 * Mowzie's Mobs 連携ハンドラ:
 * 1) umvuthana_mask_misery 関連（仮面装備・召喚従者）のプレイヤー攻撃を完全無効化し敵対MOBのみに反応させる。
 * 2) ボス（および実績対応モブ）討伐時に、周辺プレイヤーへも同時に実績を解除する。
 */
public final class MowziesCompatHandler {
    private static final String MOD_ID = "mowziesmobs";
    private static final ResourceLocation MASK_MISERY_ID = ResourceLocation.fromNamespaceAndPath(MOD_ID, "umvuthana_mask_misery");
    private static final ResourceLocation ROOT_ADVANCEMENT = ResourceLocation.fromNamespaceAndPath(MOD_ID, "root");

    private static final Map<ResourceLocation, ResourceLocation> ENTITY_TO_KILL_ADVANCEMENT = Map.of(
            ResourceLocation.fromNamespaceAndPath(MOD_ID, "ferrous_wroughtnaut"), ResourceLocation.fromNamespaceAndPath(MOD_ID, "kill_ferrous_wroughtnaut"),
            ResourceLocation.fromNamespaceAndPath(MOD_ID, "frostmaw"), ResourceLocation.fromNamespaceAndPath(MOD_ID, "kill_frostmaw"),
            ResourceLocation.fromNamespaceAndPath(MOD_ID, "umvuthi"), ResourceLocation.fromNamespaceAndPath(MOD_ID, "kill_umvuthi"),
            ResourceLocation.fromNamespaceAndPath(MOD_ID, "naga"), ResourceLocation.fromNamespaceAndPath(MOD_ID, "kill_naga"),
            ResourceLocation.fromNamespaceAndPath(MOD_ID, "bluff"), ResourceLocation.fromNamespaceAndPath(MOD_ID, "kill_bluff"),
            ResourceLocation.fromNamespaceAndPath(MOD_ID, "elokosa_howler"), ResourceLocation.fromNamespaceAndPath(MOD_ID, "kill_elokosa_howler"),
            ResourceLocation.fromNamespaceAndPath(MOD_ID, "foliaath"), ResourceLocation.fromNamespaceAndPath(MOD_ID, "kill_foliaath"),
            ResourceLocation.fromNamespaceAndPath(MOD_ID, "umvuthana_raptor"), ResourceLocation.fromNamespaceAndPath(MOD_ID, "kill_umvuthana_raptor"),
            ResourceLocation.fromNamespaceAndPath(MOD_ID, "grottol"), ResourceLocation.fromNamespaceAndPath(MOD_ID, "kill_grottol")
    );

    private MowziesCompatHandler() {
    }

    public static void onLivingChangeTarget(LivingChangeTargetEvent event) {
        if (!DiscordLinkConfig.SPEC.isLoaded() || !DiscordLinkConfig.INSTANCE.mowziesDisableMaskPlayerAttack.get()) {
            return;
        }
        LivingEntity attacker = event.getEntity();
        if (attacker == null || attacker.level().isClientSide() || !isMaskMiseryProtectedEntity(attacker)) {
            return;
        }
        LivingEntity newTarget = event.getNewAboutToBeSetTarget();
        if (newTarget == null) {
            return;
        }
        // プレイヤーは完全対象外、さらに敵対MOB (Enemy) 以外への反応もブロックする
        if (newTarget instanceof Player || !(newTarget instanceof Enemy)) {
            event.setCanceled(true);
            if (attacker instanceof Mob mob && mob.getTarget() == newTarget) {
                mob.setTarget(null);
            }
        }
    }

    public static void onLivingIncomingDamage(LivingIncomingDamageEvent event) {
        if (!DiscordLinkConfig.SPEC.isLoaded() || !DiscordLinkConfig.INSTANCE.mowziesDisableMaskPlayerAttack.get()) {
            return;
        }
        if (!(event.getEntity() instanceof Player)) {
            return;
        }
        Entity direct = event.getSource().getDirectEntity();
        Entity sourceEntity = event.getSource().getEntity();
        if (isMaskMiseryProtectedEntity(sourceEntity) || isMaskMiseryProtectedEntity(direct)) {
            event.setCanceled(true);
        }
    }

    private static boolean isMaskMiseryProtectedEntity(Entity entity) {
        if (entity == null) {
            return false;
        }
        ResourceLocation typeId = BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType());
        if (typeId == null || !MOD_ID.equals(typeId.getNamespace())) {
            return false;
        }
        String path = typeId.getPath();
        // プレイヤー側の召喚従者（umvuthana_follower_player / umvuthana_crane_player）
        if ("umvuthana_follower_player".equals(path) || "umvuthana_crane_player".equals(path)) {
            return true;
        }
        // umvuthana_mask_misery を装備・所持しているモブ
        if (entity instanceof LivingEntity living) {
            if (isMiseryMaskStack(living.getItemBySlot(EquipmentSlot.HEAD))
                    || isMiseryMaskStack(living.getMainHandItem())
                    || isMiseryMaskStack(living.getOffhandItem())) {
                return true;
            }
        }
        return false;
    }

    private static boolean isMiseryMaskStack(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return false;
        }
        ResourceLocation itemId = BuiltInRegistries.ITEM.getKey(stack.getItem());
        return MASK_MISERY_ID.equals(itemId);
    }

    public static void onLivingDeath(LivingDeathEvent event) {
        if (!DiscordLinkConfig.SPEC.isLoaded() || !DiscordLinkConfig.INSTANCE.mowziesShareBossAdvancements.get()) {
            return;
        }
        LivingEntity dead = event.getEntity();
        if (dead == null || dead.level().isClientSide() || !(dead.level() instanceof ServerLevel serverLevel)) {
            return;
        }
        ResourceLocation typeId = BuiltInRegistries.ENTITY_TYPE.getKey(dead.getType());
        if (typeId == null || !MOD_ID.equals(typeId.getNamespace())) {
            return;
        }

        MinecraftServer server = serverLevel.getServer();
        ResourceLocation advId = ENTITY_TO_KILL_ADVANCEMENT.get(typeId);
        if (advId == null) {
            ResourceLocation guessed = ResourceLocation.fromNamespaceAndPath(MOD_ID, "kill_" + typeId.getPath());
            if (server.getAdvancements().get(guessed) != null) {
                advId = guessed;
            }
        }
        if (advId == null) {
            return;
        }

        AdvancementHolder targetAdv = server.getAdvancements().get(advId);
        if (targetAdv == null) {
            return;
        }
        AdvancementHolder rootAdv = server.getAdvancements().get(ROOT_ADVANCEMENT);

        int radius = DiscordLinkConfig.INSTANCE.mowziesAdvancementShareRadius.get();
        double radiusSq = (double) radius * (double) radius;
        boolean bossEventActive = BossEventManager.getInstance().isBossEventActive();

        List<ServerPlayer> players = bossEventActive
                ? server.getPlayerList().getPlayers()
                : serverLevel.players();

        for (ServerPlayer player : players) {
            if (!bossEventActive && player.distanceToSqr(dead) > radiusSq) {
                continue;
            }
            if (rootAdv != null) {
                awardAllCriteria(player, rootAdv);
            }
            awardAllCriteria(player, targetAdv);
        }
    }

    private static void awardAllCriteria(ServerPlayer player, AdvancementHolder holder) {
        PlayerAdvancements advancements = player.getAdvancements();
        AdvancementProgress progress = advancements.getOrStartProgress(holder);
        if (progress.isDone()) {
            return;
        }
        for (String criterion : progress.getRemainingCriteria()) {
            advancements.award(holder, criterion);
        }
    }
}
