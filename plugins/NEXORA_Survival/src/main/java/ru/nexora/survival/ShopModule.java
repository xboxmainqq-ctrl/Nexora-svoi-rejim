package ru.nexora.survival;

import cn.nukkit.Player;
import cn.nukkit.command.CommandSender;
import cn.nukkit.item.Item;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

import static ru.nexora.survival.NEXORASurvival.PREFIX;

/**
 * The /shop command: a form-based store (works on every Bedrock device).
 *
 * Nothing here is an inventory window, so nothing can be dragged out of it;
 * goods are handed over only after the payment went through.
 */
final class ShopModule {
    /** The shop never sells an item cheaper than 1.5x what the buyer (/sell) pays for it. */
    private static final double MIN_MARKUP = 1.5;
    /** How many packs a player can buy with one button press. */
    private static final int[] PACK_OPTIONS = {1, 2, 5};
    private static final String LINE = "§8━━━━━━━━━━━━━━━━━━━━\n";

    /** One thing that can be bought. {@code count} is the pack size shown to the player. */
    private record Good(String name, String description, int price, int count, boolean single,
                        Supplier<List<Item>> factory) { }

    private record Section(String title, String hint, List<Good> goods) { }

    private final NEXORASurvival plugin;
    private final List<Section> sections = new ArrayList<>();

    ShopModule(NEXORASurvival plugin) {
        this.plugin = plugin;
        buildCatalog();
    }

    boolean handle(CommandSender sender, String command, String[] args) {
        if (!command.equals("shop")) return false;
        if (!(sender instanceof Player player)) {
            sender.sendMessage(PREFIX + "§cКоманда доступна только игроку.");
            return true;
        }
        openRoot(player);
        return true;
    }

    // ---- Catalog ----

    private void buildCatalog() {
        sections.add(new Section("§6ЕДА", "Хлеб, мясо, яблоки и другое", List.of(
                item("§6Хлеб", "Еда на каждый день", 297, 0, 16, 72),
                item("§6Яблоки", "Быстрый перекус", 260, 0, 16, 48),
                item("§6Стейк", "Сытная еда", 364, 0, 16, 144),
                item("§6Жареная свинина", "Сытная еда", 320, 0, 16, 120),
                item("§6Жареная рыба", "Еда для путешествий", 350, 0, 16, 96),
                item("§6Печёный картофель", "Простой запас еды", 393, 0, 16, 72),
                item("§6Золотое яблоко", "Редкая еда для PvP", 322, 0, 2, 180),
                item("§6Тыквенный пирог", "Сладкий запас еды", 400, 0, 8, 84))));
        sections.add(new Section("§cОРУЖИЕ", "Мечи, топоры, луки и особое оружие",
                gearGoods(GearModule.WEAPONS)));
        sections.add(new Section("§bБРОНЯ", "Комплекты защиты из 4 частей",
                gearGoods(GearModule.ARMOR)));
        sections.add(new Section("§7ИНСТРУМЕНТЫ", "Кирки, топоры, лопаты и другое",
                gearGoods(GearModule.tools())));
        sections.add(new Section("§6БЛОКИ", "Строительные блоки и укрепления", List.of(
                item("§7Булыжник", "Строительный блок", 4, 0, 64, 96),
                item("§7Камень", "Строительный блок", 1, 0, 64, 96),
                item("§6Дубовые доски", "Для строительства и крафта", 5, 0, 64, 96),
                item("§6Дубовые брёвна", "Материал для строительства", 17, 0, 32, 96),
                item("§fСтекло", "Для окон и декора", 20, 0, 32, 70),
                item("§eПесок", "Строительство и плавка", 12, 0, 64, 96),
                item("§7Гравий", "Строительный материал", 13, 0, 64, 96),
                item("§5Обсидиан", "Прочный блок для баз", 49, 0, 16, 220),
                item("§cНезерак", "Блок Нижнего мира", 87, 0, 32, 70),
                item("§bБлок железа", "Хранение ресурсов", 42, 0, 4, 240))));
        sections.add(new Section("§aФЕРМА", "Семена, растения и инвентарь", List.of(
                item("§aСемена пшеницы", "Посадка пшеницы", 295, 0, 16, 24),
                item("§aСемена тыквы", "Посадка тыквы", 361, 0, 8, 25),
                item("§aСемена арбуза", "Посадка арбуза", 362, 0, 8, 25),
                item("§aМорковь", "Для посадки и еды", 391, 0, 16, 30),
                item("§aКартофель", "Для посадки и еды", 392, 0, 16, 30),
                item("§aСахарный тростник", "Для фермы и крафта", 338, 0, 16, 35),
                item("§aТыква", "Для фермы", 86, 0, 8, 36),
                item("§aАрбуз", "Для фермы", 103, 0, 8, 48),
                item("§aКостная мука", "Ускоряет рост растений", 351, 15, 16, 45),
                item("§aВедро воды", "Для полива и ферм", 325, 8, 1, 90))));
        sections.add(new Section("§dРЕСУРСЫ", "Руды и материалы для крафта", List.of(
                item("§fЖелезный слиток", "Материал для крафта", 265, 0, 16, 144),
                item("§6Золотой слиток", "Материал для крафта", 266, 0, 8, 100),
                item("§bАлмаз", "Ценный ресурс", 264, 0, 4, 300),
                item("§aИзумруд", "Ценный ресурс", 388, 0, 4, 180),
                item("§8Уголь", "Топливо для печи", 263, 0, 32, 96),
                item("§cРедстоун", "Для механизмов", 331, 0, 32, 75),
                item("§fНить", "Для крафта", 287, 0, 16, 48),
                item("§cПорох", "Для крафта", 289, 0, 16, 72),
                item("§fКожа", "Для крафта", 334, 0, 16, 72),
                item("§aСлизь", "Для механизмов", 341, 0, 8, 90))));
    }

    private Good item(String name, String description, int id, int meta, int count, int price) {
        int sell = plugin.getConfig().getInt("economy.sell-prices." + id + ".price", 0);
        int floor = (int) Math.ceil(sell * (double) count * MIN_MARKUP);
        int finalPrice = Math.max(price, floor);
        if (finalPrice != price) {
            plugin.getLogger().warning("Магазин: цена '" + clean(name) + "' поднята с " + price + " до "
                    + finalPrice + ", иначе её можно было бы купить дешевле, чем продать скупщику.");
        }
        return new Good(name, description, finalPrice, count, false,
                () -> List.of(Item.get(id, meta, count)));
    }

    private List<Good> gearGoods(List<GearModule.Gear> gear) {
        List<Good> goods = new ArrayList<>();
        for (GearModule.Gear entry : gear) {
            int pieces = entry.armorSet() ? 4 : 1;
            goods.add(new Good(entry.name(), entry.description(), entry.price(), pieces, true,
                    () -> GearModule.createItems(entry)));
        }
        return goods;
    }

    private static String clean(String text) {
        return text.replaceAll("§.", "");
    }

    // ---- Screens ----

    private void openRoot(Player player) {
        List<String> labels = new ArrayList<>();
        for (Section section : sections) {
            labels.add(section.title() + "\n§8" + section.hint());
        }
        labels.add("§8Закрыть");
        String body = LINE + "§7Выбери раздел и купи нужное за монеты.\n"
                + "§7Лишнее можно продать скупщиком: §e/sell\n" + LINE
                + "§eБаланс: §f" + balance(player) + " " + currency();
        NEXORASurvival.choose(player, "§l§0✦ NEXORA · МАГАЗИН", body, labels, index -> {
            if (index < sections.size()) openSection(player, sections.get(index));
        });
    }

    private void openSection(Player player, Section section) {
        List<String> labels = new ArrayList<>();
        long balance = balance(player);
        for (Good good : section.goods()) {
            labels.add(good.name() + "\n§8" + sizeText(good) + " · " + (balance >= good.price() ? "§e" : "§c")
                    + good.price() + " " + currency());
        }
        labels.add("§e← Назад в магазин");
        String body = "§8" + section.hint() + "\n§eБаланс: §f" + balance + " " + currency()
                + "\n\n§7Выбери товар:";
        NEXORASurvival.choose(player, "§l§0МАГАЗИН · " + section.title(), body, labels, index -> {
            if (index < section.goods().size()) openGood(player, section, section.goods().get(index));
            else openRoot(player);
        });
    }

    private void openGood(Player player, Section section, Good good) {
        long balance = balance(player);
        int[] packs = good.single() ? new int[]{1} : PACK_OPTIONS;
        List<String> labels = new ArrayList<>();
        for (int pack : packs) {
            long total = (long) good.price() * pack;
            String what = good.single() ? "Купить" : "Купить ×" + pack + " (" + (long) good.count() * pack + " шт.)";
            labels.add((balance >= total ? "§a" : "§c") + what + "\n§8" + total + " " + currency()
                    + (balance >= total ? "" : " · не хватает"));
        }
        labels.add("§e← Назад к разделу");
        String body = LINE + good.name() + "\n§7" + good.description() + "\n" + LINE
                + "§fВ наборе: §e" + sizeText(good) + "\n§fЦена набора: §e" + good.price() + " " + currency()
                + "\n§fТвой баланс: §e" + balance + " " + currency();
        NEXORASurvival.choose(player, "§l§0ТОВАР", body, labels, index -> {
            if (index < packs.length) buy(player, good, packs[index]);
            openGoodOrSection(player, section, good, index < packs.length);
        });
    }

    private void openGoodOrSection(Player player, Section section, Good good, boolean stayOnGood) {
        if (stayOnGood) openGood(player, section, good);
        else openSection(player, section);
    }

    // ---- Purchase ----

    private void buy(Player player, Good good, int packs) {
        long total = (long) good.price() * packs;
        long balance = balance(player);
        if (balance < total) {
            player.sendMessage(PREFIX + "§cНе хватает монет. Нужно §e" + total + "§c, у тебя §e" + balance + "§c.");
            return;
        }
        List<Item> stacks = new ArrayList<>();
        for (int i = 0; i < packs; i++) {
            for (Item item : good.factory().get()) stacks.addAll(split(item));
        }
        if (!fits(player, stacks)) {
            player.sendMessage(PREFIX + "§cНе хватает места в инвентаре. Монеты не списаны.");
            return;
        }
        if (!plugin.economy().withdraw(player.getUniqueId(), total)) {
            player.sendMessage(PREFIX + "§cПокупка не прошла: баланс изменился. Монеты не списаны.");
            return;
        }
        for (Item stack : stacks) player.getInventory().addItem(stack);
        player.sendMessage(PREFIX + "§aКуплено: " + good.name() + (good.single() ? "" : " §7×" + (long) good.count() * packs)
                + " §8за §e" + total + " " + currency() + "§a.");
        if (good.single() && good.count() > 1) {
            player.sendMessage(PREFIX + "§7Полный комплект выдан. Бонус действует при ношении всех 4 частей.");
        }
    }

    /** Cuts a big stack into stacks that are allowed by the item's own stack limit. */
    private static List<Item> split(Item item) {
        List<Item> result = new ArrayList<>();
        int left = item.getCount();
        int max = Math.max(1, item.getMaxStackSize());
        while (left > 0) {
            Item part = item.clone();
            part.setCount(Math.min(max, left));
            result.add(part);
            left -= part.getCount();
        }
        return result;
    }

    /** Dry run: would all the stacks fit into the inventory right now? Nothing is changed. */
    private static boolean fits(Player player, List<Item> stacks) {
        int size = player.getInventory().getSize();
        Item[] slots = new Item[size];
        for (int i = 0; i < size; i++) {
            Item current = player.getInventory().getItem(i);
            slots[i] = current == null ? Item.get(0, 0, 0) : current.clone();
        }
        for (Item stack : stacks) {
            int left = stack.getCount();
            int max = Math.max(1, stack.getMaxStackSize());
            for (int i = 0; i < size && left > 0; i++) {
                Item slot = slots[i];
                if (slot.isNull() || !slot.equals(stack, true, true) || slot.getCount() >= max) continue;
                int moved = Math.min(max - slot.getCount(), left);
                slot.setCount(slot.getCount() + moved);
                left -= moved;
            }
            for (int i = 0; i < size && left > 0; i++) {
                if (!slots[i].isNull()) continue;
                Item placed = stack.clone();
                placed.setCount(Math.min(max, left));
                slots[i] = placed;
                left -= placed.getCount();
            }
            if (left > 0) return false;
        }
        return true;
    }

    // ---- Helpers ----

    private long balance(Player player) {
        return plugin.economy().balance(player.getUniqueId());
    }

    private String currency() {
        return plugin.getConfig().getString("economy.currency", "монет");
    }

    private static String sizeText(Good good) {
        if (good.single()) return good.count() > 1 ? "комплект из " + good.count() + " частей" : "1 шт.";
        return good.count() + " шт.";
    }
}
