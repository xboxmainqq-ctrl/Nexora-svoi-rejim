package ru.nexora.menus;

import cn.nukkit.inventory.ContainerInventory;
import cn.nukkit.inventory.InventoryType;
import cn.nukkit.item.Item;

final class MenuInventory extends ContainerInventory {
    MenuInventory(String title) {
        this(new MenuHolder(), title);
    }
    private MenuInventory(MenuHolder holder, String title) {
        super(holder, InventoryType.CHEST, java.util.Map.of(), 27, title);
        holder.attach(this);
        decorate();
    }
    private void decorate() {
        Item frame = Item.get(160, 7, 1).setCustomName("§8✦");
        for (int slot = 0; slot < 27; slot++) {
            if (slot < 9 || slot > 17 || slot % 9 == 0 || slot % 9 == 8) setItem(slot, frame.clone(), false);
        }
        setItem(4, named(399, "§6§lNEXORA", "§7Меню игрового режима", "§8Выбери нужный раздел"), false);
        setItem(10, named(276, "§c§lPvP и арена", "§7Перейти на арену", "§eНажми, чтобы открыть варпы"), false);
        setItem(12, named( emerald(), "§a§lМагазин", "§7Покупка предметов за монеты", "§eНажми, чтобы открыть магазин"), false);
        setItem(14, named( diamondChestplate(), "§b§lКланы", "§7Создание и управление кланом", "§eНажми, чтобы открыть кланы"), false);
        setItem(16, named(339, "§d§lТелепорты", "§7Точка спавна и варпы", "§eНажми, чтобы открыть варпы"), false);
        setItem(19, named(54, "§6§lМои дома", "§7Сохранённые точки", "§eНажми, чтобы открыть дома"), false);
        setItem(21, named(298, "§e§lНаборы", "§7Стартовые и игровые наборы", "§eНажми, чтобы открыть наборы"), false);
        setItem(23, named( goldIngot(), "§6§lБаланс", "§7Твой баланс монет", "§eНажми, чтобы посмотреть"), false);
        setItem(22, named(145, "§8Закрыть", "§7Закрой меню кнопкой выхода", "§8Приятной игры!"), false);
    }
    private static Item named(int id, String name, String... lore) {
        return Item.get(id, 0, 1).setCustomName(name).setLore(lore);
    }
    private static int emerald() { return 388; }
    private static int diamondChestplate() { return  diamondChestplateId(); }
    private static int diamondChestplateId() { return  diamondChestplateLegacyId(); }
    private static int diamondChestplateLegacyId() { return 311; }
    private static int goldIngot() { return 266; }
}