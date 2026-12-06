package com.namatsuri.discordlink.home;

import com.mojang.authlib.GameProfile;
import com.namatsuri.discordlink.config.StateStore;
import com.namatsuri.discordlink.util.TextFormatUtil;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.item.component.ResolvableProfile;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * 共有拠点 (/home) のプレイヤーヘッド一覧チェストGUI。
 */
public final class HomeChestMenu extends ChestMenu {
    private static final int PAGE_SIZE = 45;
    private static final int SLOT_PREV_PAGE = 45;
    private static final int SLOT_INFO = 49;
    private static final int SLOT_NEXT_PAGE = 53;

    private final ServerPlayer viewer;
    private final int page;
    private final int totalPages;
    private final List<StateStore.HomeEntry> pageEntries;

    private HomeChestMenu(
            int containerId,
            Inventory playerInventory,
            ServerPlayer viewer,
            SimpleContainer container,
            int page,
            int totalPages,
            List<StateStore.HomeEntry> pageEntries
    ) {
        super(MenuType.GENERIC_9x6, containerId, playerInventory, container, 6);
        this.viewer = viewer;
        this.page = page;
        this.totalPages = totalPages;
        this.pageEntries = pageEntries;
        populateItems(container);
    }

    public static void open(ServerPlayer player, int requestedPage) {
        if (player == null) {
            return;
        }
        List<StateStore.HomeEntry> all = new ArrayList<>(StateStore.getInstance().getHomes().values());
        int totalPages = Math.max(1, (all.size() + PAGE_SIZE - 1) / PAGE_SIZE);
        int page = Math.clamp(requestedPage, 0, totalPages - 1);
        int from = page * PAGE_SIZE;
        int to = Math.min(all.size(), from + PAGE_SIZE);
        List<StateStore.HomeEntry> slice = all.subList(from, to);

        Component title = TextFormatUtil.parse(String.format("&6&l共有拠点一覧 &7(%d/%d)", page + 1, totalPages));
        player.openMenu(new SimpleMenuProvider(
                (containerId, playerInventory, p) -> new HomeChestMenu(
                        containerId, playerInventory, player, new SimpleContainer(54), page, totalPages, slice
                ),
                title
        ));
    }

    private void populateItems(SimpleContainer container) {
        for (int i = 0; i < pageEntries.size(); i++) {
            container.setItem(i, createHomeHeadItem(pageEntries.get(i)));
        }

        ItemStack filler = createButton(Items.GRAY_STAINED_GLASS_PANE, "&8 ", List.of());
        for (int i = 45; i < 54; i++) {
            container.setItem(i, filler.copy());
        }

        if (page > 0) {
            container.setItem(SLOT_PREV_PAGE, createButton(
                    Items.ARROW,
                    "&e&l◀ 前のページ",
                    List.of("&7ページ " + page + " へ戻る")
            ));
        }

        container.setItem(SLOT_INFO, createButton(
                Items.BOOK,
                "&b&l共有拠点について",
                List.of(
                        "&f登録数: &e" + StateStore.getInstance().getHomes().size() + "件",
                        "&a/home create <名前> &7で現在地を登録",
                        "&eクリック &7でその拠点へテレポート",
                        "&cShift+右クリック &7で自分の拠点を削除"
                )
        ));

        if (page + 1 < totalPages) {
            container.setItem(SLOT_NEXT_PAGE, createButton(
                    Items.ARROW,
                    "&e&l次のページ ▶",
                    List.of("&7ページ " + (page + 2) + " へ進む")
            ));
        }
    }

    private ItemStack createHomeHeadItem(StateStore.HomeEntry entry) {
        ItemStack head = new ItemStack(Items.PLAYER_HEAD);
        GameProfile profile = resolveProfile(entry);
        if (profile != null) {
            head.set(DataComponents.PROFILE, new ResolvableProfile(profile));
        }
        boolean isMain = HomeManager.normalizeKey(entry.name).equals(StateStore.getInstance().getMainHomeKey());
        String displayName = (isMain ? "&6&l[主拠点] &e&l" : "&e&l") + entry.name;
        head.set(DataComponents.CUSTOM_NAME, TextFormatUtil.parse(displayName).withStyle(s -> s.withItalic(false)));
        if (isMain) {
            head.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
        }

        boolean canDelete = viewer.hasPermissions(2) || viewer.getUUID().toString().equals(entry.ownerUuid);
        List<String> lore = new ArrayList<>();
        lore.add("&7作成者: &f" + entry.ownerName);
        lore.add("&7ワールド: &b" + HomeManager.formatDimensionName(entry.dimension));
        lore.add(String.format("&7座標: &f%.1f, %.1f, %.1f", entry.x, entry.y, entry.z));
        lore.add("&a▶ 左クリックでテレポート");
        if (viewer.hasPermissions(2) && !isMain) {
            lore.add("&6▶ 右クリックで主拠点に設定");
        }
        if (canDelete) {
            lore.add("&c▶ Shift+右クリックで削除");
        }

        List<Component> loreComps = lore.stream()
                .<Component>map(line -> TextFormatUtil.parse(line).withStyle(s -> s.withItalic(false)))
                .toList();
        head.set(DataComponents.LORE, new ItemLore(loreComps));
        return head;
    }

    private GameProfile resolveProfile(StateStore.HomeEntry entry) {
        UUID ownerUuid = null;
        try {
            if (entry.ownerUuid != null && !entry.ownerUuid.isBlank()) {
                ownerUuid = UUID.fromString(entry.ownerUuid);
            }
        } catch (IllegalArgumentException ignored) {
        }
        MinecraftServer server = viewer.getServer();
        if (server != null && ownerUuid != null) {
            ServerPlayer online = server.getPlayerList().getPlayer(ownerUuid);
            if (online != null) {
                return online.getGameProfile();
            }
            if (server.getProfileCache() != null) {
                var cached = server.getProfileCache().get(ownerUuid);
                if (cached.isPresent()) {
                    return cached.get();
                }
            }
        }
        if (ownerUuid != null) {
            String fallbackName = (entry.ownerName == null || entry.ownerName.isBlank()) ? "Player" : entry.ownerName;
            return new GameProfile(ownerUuid, fallbackName);
        }
        return null;
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        return ItemStack.EMPTY;
    }

    @Override
    public void clicked(int slotId, int button, ClickType clickType, Player player) {
        if (slotId >= 0 && slotId < 54 && (clickType == ClickType.PICKUP || clickType == ClickType.QUICK_MOVE)) {
            handleClick(slotId, button, clickType);
        }
        broadcastFullState();
    }

    private void handleClick(int slotId, int button, ClickType clickType) {
        if (slotId == SLOT_PREV_PAGE && page > 0) {
            viewer.playNotifySound(SoundEvents.UI_BUTTON_CLICK.value(), SoundSource.MASTER, 0.7f, 1.0f);
            open(viewer, page - 1);
            return;
        }
        if (slotId == SLOT_NEXT_PAGE && page + 1 < totalPages) {
            viewer.playNotifySound(SoundEvents.UI_BUTTON_CLICK.value(), SoundSource.MASTER, 0.7f, 1.0f);
            open(viewer, page + 1);
            return;
        }
        if (slotId >= 0 && slotId < pageEntries.size()) {
            StateStore.HomeEntry entry = pageEntries.get(slotId);
            if (clickType == ClickType.QUICK_MOVE && button == 1) {
                if (HomeManager.getInstance().deleteHome(viewer, entry.name)) {
                    open(viewer, page);
                }
                return;
            }
            if (clickType == ClickType.PICKUP && button == 1 && viewer.hasPermissions(2)) {
                if (HomeManager.getInstance().setMainHome(viewer, entry.name)) {
                    open(viewer, page);
                }
                return;
            }
            viewer.closeContainer();
            HomeManager.getInstance().teleportToHome(viewer, entry.name);
        }
    }

    private static ItemStack createButton(Item item, String name, List<String> loreLines) {
        ItemStack stack = new ItemStack(item);
        stack.set(DataComponents.CUSTOM_NAME, TextFormatUtil.parse(name).withStyle(s -> s.withItalic(false)));
        if (!loreLines.isEmpty()) {
            List<Component> lore = loreLines.stream()
                    .<Component>map(line -> TextFormatUtil.parse(line).withStyle(s -> s.withItalic(false)))
                    .toList();
            stack.set(DataComponents.LORE, new ItemLore(lore));
        }
        return stack;
    }
}
