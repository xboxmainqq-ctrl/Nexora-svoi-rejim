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
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Виртуальный сундук для Bedrock-клиента.
 * Последовательность открытия повторяет проверенную реализацию FakeInventoriesMOT:
 * сначала фейковый блок, затем через 5 тиков пакет открытия контейнера,
 * регистрация viewer и содержимое инвентаря.
 */
final class MenuInventory extends BaseInventory {
    private final NexoraMenus plugin;
    private final String title;
    private final Map<Player, Vector3> fakeChestPositions = new ConcurrentHashMap<>();

    MenuInventory(NexoraMenus plugin, String title) {
        super(null, InventoryType.CHEST);
        this.plugin = plugin;
        this.title = title;
        decorate();
    }

    @Override
    public String getTitle() {
        return title;
    }

    @Override
    public void onOpen(Player player) {
        plugin.getLogger().info("MenuInventory.onOpen вызван для " + player.getName());
        Vector3 position = getFakeChestPosition(player);
        fakeChestPositions.put(player, position);
        plugin.getLogger().info("Фейковый сундук подготовлен для " + player.getName()
                + " по координатам " + position.getFloorX() + ","
                + position.getFloorY() + "," + position.getFloorZ());

        UpdateBlockPacket block = new UpdateBlockPacket();
        block.blockRuntimeId = GlobalBlockPalette.getOrCreateRuntimeId(
                player.protocol, BlockID.CHEST, 0);
        block.flags = UpdateBlockPacket.FLAG_ALL_PRIORITY;
        block.x = position.getFloorX();
        block.y = position.getFloorY();
        block.z = position.getFloorZ();
        player.dataPacket(block);

        BlockEntityDataPacket blockEntity = new BlockEntityDataPacket();
        blockEntity.x = position.getFloorX();
        blockEntity.y = position.getFloorY();
        blockEntity.z = position.getFloorZ();
        try {
            blockEntity.namedTag = NBTIO.write(new CompoundTag()
                    .putString("id", BlockEntity.CHEST)
                    .putInt("x", position.getFloorX())
                    .putInt("y", position.getFloorY())
                    .putInt("z", position.getFloorZ())
                    .putString("CustomName", title), ByteOrder.LITTLE_ENDIAN, true);
        } catch (IOException exception) {
            plugin.getLogger().error("Не удалось создать данные виртуального сундука", exception);
            fakeChestPositions.remove(player);
            return;
        }
        player.dataPacket(blockEntity);

        // Важно: клиенту нужно дать время обработать фейковый блок.
        // Именно такой порядок использует FakeInventoriesMOT для Nukkit-MOT.
        plugin.getLogger().info("Пакеты сундука отправлены; планирую открытие окна через 5 тиков для "
                + player.getName());
        plugin.getServer().getScheduler().scheduleDelayedTask(plugin, () -> {
            plugin.getLogger().info("Отложенная задача открытия меню запущена для " + player.getName());
            if (!player.isOnline()) {
                plugin.getLogger().warning("Открытие меню отменено: игрок уже не в сети.");
                return;
            }
            if (!fakeChestPositions.containsKey(player)) {
                plugin.getLogger().warning("Открытие меню отменено: позиция фейкового сундука уже удалена для "
                        + player.getName());
                return;
            }

            ContainerOpenPacket open = new ContainerOpenPacket();
            open.windowId = player.getWindowId(this);
            plugin.getLogger().info("Отправляю ContainerOpenPacket игроку " + player.getName()
                    + ", windowId=" + open.windowId);
            open.type = getType().getNetworkType();
            open.x = position.getFloorX();
            open.y = position.getFloorY();
            open.z = position.getFloorZ();
            player.dataPacket(open);

            super.onOpen(player);
            sendContents(player);
            plugin.getLogger().info("Окно меню зарегистрировано, содержимое отправлено для "
                    + player.getName());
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
        if (position == null) {
            return;
        }

        plugin.getServer().getScheduler().scheduleDelayedTask(plugin, () -> {
            if (!player.isOnline()) {
                return;
            }
            UpdateBlockPacket restore = new UpdateBlockPacket();
            restore.blockRuntimeId = GlobalBlockPalette.getOrCreateRuntimeId(
                    player.protocol, player.getLevel().getBlock(position).getFullId());
            restore.flags = UpdateBlockPacket.FLAG_ALL_PRIORITY;
            restore.x = position.getFloorX();
            restore.y = position.getFloorY();
            restore.z = position.getFloorZ();
            player.dataPacket(restore);
        }, 5);
    }

    private Vector3 getFakeChestPosition(Player player) {
        // Современная реализация FakeInventories для Nukkit-MOT ставит
        // виртуальный сундук над игроком, а не в направлении его взгляда.
        // Так он не попадает в соседний реальный сундук/эндер-сундук.
        Vector3 position = new Vector3(
                player.getPosition().getFloorX(),
                player.getPosition().getFloorY() + 2,
                player.getPosition().getFloorZ()
        );
        int y = position.getFloorY();
        if (y < player.getLevel().getDimensionData().getMinHeight()
                || y >= player.getLevel().getDimensionData().getMaxHeight()) {
            position.y = Math.max(player.getLevel().getDimensionData().getMinHeight(),
                    Math.min(player.getLevel().getDimensionData().getMaxHeight() - 1,
                            player.getPosition().getFloorY()));
        }
        return position;
    }

    private void decorate() {
        Item frame = Item.get(160, 7, 1).setCustomName("§8✦");
        for (int slot = 0; slot < 27; slot++) {
            if (slot < 9 || slot > 17 || slot % 9 == 0 || slot % 9 == 8) {
                setItem(slot, frame.clone());
            }
        }
        setItem(4, named(399, "§6§lNEXORA", "§7Меню игрового режима", "§8Выбери нужный раздел"));
        setItem(10, named(276, "§c§lPvP и арена", "§7Перейти на арену", "§eНажми, чтобы открыть варпы"));
        setItem(12, named(388, "§a§lМагазин", "§7Покупка предметов за монеты", "§eНажми, чтобы открыть магазин"));
        setItem(14, named(311, "§b§lКланы", "§7Создание и управление кланом", "§eНажми, чтобы открыть кланы"));
        setItem(16, named(339, "§d§lТелепорты", "§7Точка спавна и варпы", "§eНажми, чтобы открыть варпы"));
        setItem(19, named(54, "§6§lМои дома", "§7Сохранённые точки", "§eНажми, чтобы открыть дома"));
        setItem(21, named(298, "§e§lНаборы", "§7Стартовые и игровые наборы", "§eНажми, чтобы открыть наборы"));
        setItem(23, named(266, "§6§lБаланс", "§7Твой баланс монет", "§eНажми, чтобы посмотреть"));
        setItem(22, named(145, "§8Закрыть", "§7Закрой меню кнопкой выхода", "§8Приятной игры!"));
    }

    private static Item named(int id, String name, String... lore) {
        return Item.get(id, 0, 1).setCustomName(name).setLore(lore);
    }
}
