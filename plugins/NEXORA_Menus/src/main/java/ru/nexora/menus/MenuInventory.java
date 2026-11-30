package ru.nexora.menus;

import cn.nukkit.Player;
import cn.nukkit.block.BlockID;
import cn.nukkit.blockentity.BlockEntity;
import cn.nukkit.inventory.BaseInventory;
import cn.nukkit.inventory.InventoryType;
import cn.nukkit.item.Item;
import cn.nukkit.level.GlobalBlockPalette;
import cn.nukkit.math.Vector3;
import cn.nukkit.nbt.NBTIO;
import cn.nukkit.nbt.tag.CompoundTag;
import cn.nukkit.network.protocol.BlockEntityDataPacket;
import cn.nukkit.network.protocol.ContainerClosePacket;
import cn.nukkit.network.protocol.ContainerOpenPacket;
import cn.nukkit.network.protocol.UpdateBlockPacket;

import java.io.IOException;
import java.nio.ByteOrder;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

final class MenuInventory extends BaseInventory {
    enum Page { MAIN, KITS, WARPS, HOMES, SHOP, CLANS, TELEPORTS, BALANCE }

    record Entry(Page page, String command) {
        static Entry page(Page page) { return new Entry(page, null); }
        static Entry command(String command) { return new Entry(null, command); }
    }

    private final NexoraMenus plugin;
    private final Page page;
    private final Map<Integer, Entry> entries = new HashMap<>();
    private final Map<Player, Vector3> fakeChestPositions = new ConcurrentHashMap<>();

    MenuInventory(NexoraMenus plugin, Page page) {
        super(null, InventoryType.DOUBLE_CHEST);
        this.plugin = plugin;
        this.page = page;
        decorate();
        buildPage();
    }

    Entry getEntry(int slot) { return entries.get(slot); }

    @Override
    public String getTitle() {
        return switch (page) {
            case MAIN -> "§8✦ §6NEXORA §8| §0Меню";
            case KITS -> "§8✦ §6NEXORA §8| §0Наборы";
            case WARPS -> "§8✦ §6NEXORA §8| §0Варпы";
            case HOMES -> "§8✦ §6NEXORA §8| §0Мои дома";
            case SHOP -> "§8✦ §6NEXORA §8| §0Магазин";
            case CLANS -> "§8✦ §6NEXORA §8| §0Кланы";
            case TELEPORTS -> "§8✦ §6NEXORA §8| §0Телепорты";
            case BALANCE -> "§8✦ §6NEXORA §8| §0Баланс";
        };
    }

    private void buildPage() {
        switch (page) {
            case MAIN -> {
                addPage(10, 276, "§c§lPvP и арена", "§7Список доступных варпов", Page.WARPS);
                addPage(12, 388, "§a§lМагазин", "§7Разделы магазина", Page.SHOP);
                addPage(14, 311, "§b§lКланы", "§7Управление кланом", Page.CLANS);
                addPage(16,  enderPearl(), "§d§lТелепорты", "§7Спавн и другие варпы", Page.TELEPORTS);
                addPage(19, 54, "§6§lМои дома", "§7Список и создание домов", Page.HOMES);
                addPage(21, 298, "§e§lНаборы", "§7Донатный и ежедневный наборы", Page.KITS);
                addPage(23, 266, "§6§lБаланс", "§7Монеты и перевод", Page.BALANCE);
                add(49, named(145, "§8Закрыть", "§7Закрыть меню"), Entry.command("__close"));
            }
            case KITS -> {
                addCommand(10, 399, "§6§lДонат-набор", "§7Получить донат-набор", "kit donate");
                addCommand(12, 266, "§e§lЕжедневный набор", "§7Получить ежедневную награду", "kit daily");
                addCommand(14,  chest(), "§a§lСписок наборов", "§7Открыть список наборов плагина", "kit");
                addInfo(16,  paper(), "§7Наборы", "§8Если набор недоступен, проверь его имя в плагине Kit");
            }
            case WARPS -> {
                addCommand(12,  enderPearl(), "§d§lСписок варпов", "§7Открыть доступные точки", "warps");
                addInfo(14,  paper(), "§7Варпы", "§8Список формируется плагином варпов");
            }
            case HOMES -> {
                addCommand(10,  bed(), "§a§lМои дома", "§7Показать сохранённые дома", "homes");
                addCommand(12,  chest(), "§e§lСоздать дом", "§7Сохранить текущую точку", "sethome");
                addInfo(14,  paper(), "§7Подсказка", "§8После создания дома обнови список");
            }
            case SHOP -> {
                addCommand(12,  emerald(), "§a§lОткрыть магазин", "§7Перейти к товарам и категориям", "shop");
                addInfo(14,  paper(), "§7Магазин", "§8Категории товаров предоставляет плагин магазина");
            }
            case CLANS -> {
                addCommand(12,  banner(), "§b§lУправление кланом", "§7Открыть меню команд клана", "clan");
                addInfo(14,  paper(), "§7Кланы", "§8Создание и список кланов доступны через плагин кланов");
            }
            case TELEPORTS -> {
                addCommand(10,  enderPearl(), "§d§lВарпы", "§7Список точек телепортации", "warps");
                addCommand(12,  compass(), "§a§lСпавн", "§7Вернуться на спавн", "spawn");
                addInfo(14,  paper(), "§7Телепорты", "§8Другие точки появятся здесь, если они настроены на сервере");
            }
            case BALANCE -> {
                addCommand(12,  gold(), "§6§lМой баланс", "§7Показать количество монет", "balance");
                addInfo(14,  paper(), "§7Монеты", "§8Перевод средств зависит от установленного плагина экономики");
            }
        }

        if (page != Page.MAIN) {
            add(49, named(262, "§e← Назад", "§7Вернуться в главное меню"), Entry.page(Page.MAIN));
        }
    }

    private void addPage(int slot, int id, String name, String lore, Page target) {
        add(slot, named(id, name, lore, "§eНажми, чтобы открыть"), Entry.page(target));
    }

    private void addCommand(int slot, int id, String name, String lore, String command) {
        add(slot, named(id, name, lore, "§eНажми, чтобы продолжить"), Entry.command(command));
    }

    private void addInfo(int slot, int id, String name, String lore) {
        setItem(slot, named(id, name, lore));
    }

    private void add(int slot, Item item, Entry entry) {
        setItem(slot, item);
        if (entry != null) entries.put(slot, entry);
    }

    private void decorate() {
        Item frame = Item.get(160, 7, 1).setCustomName("§8✦");
        for (int slot = 0; slot < 54; slot++) {
            if (slot < 9 || slot >= 45 || slot % 9 == 0 || slot % 9 == 8) {
                setItem(slot, frame.clone());
            }
        }
        setItem(4, named(399, "§6§lNEXORA", "§7" + pageLabel(), "§8Выбери нужный пункт"));
    }

    private String pageLabel() {
        return switch (page) {
            case MAIN -> "Главное меню";
            case KITS -> "Наборы";
            case WARPS -> "Варпы";
            case HOMES -> "Мои дома";
            case SHOP -> "Магазин";
            case CLANS -> "Кланы";
            case TELEPORTS -> "Телепорты";
            case BALANCE -> "Баланс";
        };
    }

    private static Item named(int id, String name, String... lore) {
        return Item.get(id, 0, 1).setCustomName(name).setLore(lore);
    }

    private static int enderPearl() { return 368; }
    private static int chest() { return 54; }
    private static int paper() { return 339; }
    private static int bed() { return 355; }
    private static int emerald() { return  emeraldId(); }
    private static int emeraldId() { return 388; }
    private static int banner() { return 425; }
    private static int compass() { return 345; }
    private static int gold() { return 266; }

    @Override
    public void onOpen(Player player) {
        Vector3 position = new Vector3(player.getPosition().getFloorX(),
                player.getPosition().getFloorY() + 2, player.getPosition().getFloorZ());
        int y = position.getFloorY();
        if (y < player.getLevel().getDimensionData().getMinHeight()
                || y >= player.getLevel().getDimensionData().getMaxHeight()) {
            position.y = Math.max(player.getLevel().getDimensionData().getMinHeight(),
                    Math.min(player.getLevel().getDimensionData().getMaxHeight() - 1,
                            player.getPosition().getFloorY()));
        }
        fakeChestPositions.put(player, position);

        UpdateBlockPacket block = new UpdateBlockPacket();
        block.blockRuntimeId = GlobalBlockPalette.getOrCreateRuntimeId(player.protocol, BlockID.CHEST, 0);
        block.flags = UpdateBlockPacket.FLAG_ALL_PRIORITY;
        block.x = position.getFloorX(); block.y = position.getFloorY(); block.z = position.getFloorZ();
        player.dataPacket(block);

        BlockEntityDataPacket blockEntity = new BlockEntityDataPacket();
        blockEntity.x = position.getFloorX(); blockEntity.y = position.getFloorY(); blockEntity.z = position.getFloorZ();
        try {
            blockEntity.namedTag = NBTIO.write(new CompoundTag().putString("id", BlockEntity.CHEST)
                    .putInt("x", position.getFloorX()).putInt("y", position.getFloorY())
                    .putInt("z", position.getFloorZ()).putString("CustomName", getTitle()),
                    ByteOrder.LITTLE_ENDIAN, true);
        } catch (IOException exception) {
            plugin.getLogger().error("Не удалось создать данные виртуального сундука", exception);
            fakeChestPositions.remove(player);
            return;
        }
        player.dataPacket(blockEntity);

        plugin.getServer().getScheduler().scheduleDelayedTask(plugin, () -> {
            if (!player.isOnline() || !fakeChestPositions.containsKey(player)) return;
            ContainerOpenPacket open = new ContainerOpenPacket();
            open.windowId = player.getWindowId(this);
            open.type = getType().getNetworkType();
            open.x = position.getFloorX(); open.y = position.getFloorY(); open.z = position.getFloorZ();
            player.dataPacket(open);
            super.onOpen(player);
            sendContents(player);
        }, 5);
    }

    @Override
    public void onClose(Player player) {
        ContainerClosePacket close = new ContainerClosePacket();
        close.windowId = player.getWindowId(this);
        close.wasServerInitiated = player.getClosingWindowId() != close.windowId;
        player.dataPacket(close);
        super.onClose(player);

        Vector3 position = fakeChestPositions.remove(player);
        if (position == null) return;
        plugin.getServer().getScheduler().scheduleDelayedTask(plugin, () -> {
            if (!player.isOnline()) return;
            UpdateBlockPacket restore = new UpdateBlockPacket();
            restore.blockRuntimeId = GlobalBlockPalette.getOrCreateRuntimeId(
                    player.protocol, player.getLevel().getBlock(position).getFullId());
            restore.flags = UpdateBlockPacket.FLAG_ALL_PRIORITY;
            restore.x = position.getFloorX(); restore.y = position.getFloorY(); restore.z = position.getFloorZ();
            player.dataPacket(restore);
        }, 5);
    }
}
