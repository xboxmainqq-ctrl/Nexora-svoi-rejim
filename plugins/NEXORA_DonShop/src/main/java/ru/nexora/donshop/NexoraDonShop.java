package ru.nexora.donshop;

import cn.nukkit.Player;
import cn.nukkit.command.Command;
import cn.nukkit.command.CommandSender;
import cn.nukkit.item.Item;
import cn.nukkit.nbt.tag.CompoundTag;
import cn.nukkit.plugin.PluginBase;
import cn.nukkit.utils.Config;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * /donshop: the donate shop as a 54-slot chest window. Goods are paid with NEXCoins (the wallet of NEXORA_Donate):
 * talismans, swords, armor sets and orbs. What the items do is in Catalog (data) and Buffs (logic).
 */
public final class NexoraDonShop extends PluginBase {
    private static final String PREFIX = "§8[§b✦ §lNEXORA§8] ";
    private static final String CURRENCY = "NEXCoins";
    /** Where the four categories stand on the main page. */
    private static final int[] CATEGORY_SPOTS = {11, 12, 13, 14, 15};

    /** What a window shows: the main page (category null), a category, or one good. */
    private static final class View {
        Catalog.Category category;
        Catalog.Good good;
    }

    private ChestService service;
    private Wallet wallet;
    private Buffs buffs;

    @Override
    public void onLoad() {
        saveDefaultConfig();
        if (getConfig().getBoolean("custom-items", true)) {
            CustomItems.register(this);
            if (getConfig().getBoolean("install-pack", true)) {
                CustomItems.installPack(this);
            }
        }
    }

    @Override
    public void onEnable() {
        saveDefaultConfig();
        Config config = getConfig();
        wallet = new Wallet(this);
        service = new ChestService(this,
                config.getString("menu.title", "§l§dДОНАТ-МАГАЗИН"),
                config.getInt("menu.open-delay-ticks", 12),
                config.getBoolean("menu.swap-halves", false),
                config.getBoolean("menu.debug", false),
                this::draw);
        service.register();
        buffs = new Buffs(this);
        buffs.start();
        getLogger().info("NEXORA_DonShop включён: /donshop, товаров " + Catalog.all().size() + ", валюта " + CURRENCY);
    }

    @Override
    public void onDisable() {
        if (service != null) {
            service.shutdown();
        }
        if (buffs != null) {
            buffs.shutdown();
        }
    }

    // ------------------------------------------------------------------ commands

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!command.getName().equalsIgnoreCase("donshop")) {
            return false;
        }
        if (args.length > 0 && !args[0].equalsIgnoreCase("open")) {
            return admin(sender, args);
        }
        if (!(sender instanceof Player player)) {
            sender.sendMessage("Команда только для игроков.");
            return true;
        }
        service.open(player, new View());
        return true;
    }

    /** /donshop list and /donshop give <player> <id> for administrators. */
    private boolean admin(CommandSender sender, String[] args) {
        String sub = args[0].toLowerCase(Locale.ROOT);
        if (sub.equals("offhand") || sub.equals("sphere")) {
            if (!(sender instanceof Player player)) {
                sender.sendMessage(PREFIX + "§cЭту команду можно использовать только в игре.");
                return true;
            }
            Item held = player.getInventory().getItemInHand();
            String heldId = Catalog.idOf(held);
            if (heldId == null || !Catalog.ORB_FX.containsKey(heldId)) {
                player.sendMessage(PREFIX + "§cВозьми сферу в основную руку, затем используй §e/donshop offhand§c.");
                return true;
            }
            Item offhand = player.getOffhandInventory().getItem(0);
            player.getOffhandInventory().setItem(0, held.clone());
            player.getInventory().setItemInHand(offhand == null ? Item.get(0) : offhand);
            player.sendMessage(PREFIX + "§aСфера помещена в левую руку. §7Баффы даёт только сфера в левой руке.");
            return true;
        }
        if (sub.equals("upgrade")) {
            if (!(sender instanceof Player player)) {
                sender.sendMessage(PREFIX + "§cУлучшать предмет можно только в игре.");
                return true;
            }
            return upgrade(player);
        }
        if (sub.equals("list")) {
            for (Catalog.Good good : Catalog.all()) {
                sender.sendMessage("§7" + good.id() + " §8- §f" + good.name() + " §8(§b" + priceOf(good) + "§8)");
            }
            return true;
        }
        if (!sub.equals("give") || !(sender.isOp() || sender.hasPermission("nexora.donshop.admin"))) {
            sender.sendMessage(PREFIX + "§e/donshop §7- открыть магазин\n§e/donshop upgrade §7- улучшить предмет в руке"
                    + (sender.isOp() || sender.hasPermission("nexora.donshop.admin")
                    ? "\n§e/donshop list §7- id товаров\n§e/donshop give <игрок> <id> §7- выдать товар бесплатно" : ""));
            return true;
        }
        if (args.length < 3) {
            sender.sendMessage(PREFIX + "§e/donshop give <игрок> <id>");
            return true;
        }
        Player target = getServer().getPlayer(args[1]);
        Catalog.Good good = Catalog.find(args[2]);
        if (target == null || good == null) {
            sender.sendMessage(PREFIX + "§cИгрок должен быть онлайн, id смотри в /donshop list.");
            return true;
        }
        hand(target, good.factory().get());
        sender.sendMessage(PREFIX + "§aВыдано: §f" + good.name() + " §aигроку " + target.getName());
        return true;
    }

    /**
     * Balanced item progression: a held donor sword or armor piece can be upgraded with NEXCoins.
     * Sharpness and custom Protection stop at X; each step has an explicit rising price.
     */
    private boolean upgrade(Player player) {
        Item item = player.getInventory().getItemInHand();
        String id = Catalog.idOf(item);
        if (id == null || (!id.startsWith("s_") && !id.startsWith("a_"))) {
            player.sendMessage(PREFIX + "§cВозьми в руку донатный меч или часть донат-брони.");
            return true;
        }
        if (!wallet.available()) {
            player.sendMessage(PREFIX + "§cКошелёк NEXCoins сейчас недоступен.");
            return true;
        }
        CompoundTag tag = item.hasCompoundTag() ? item.getNamedTag() : new CompoundTag();
        boolean sword = id.startsWith("s_");
        String key = sword ? "nexora_ce_sharpness" : "nexora_ce_protection";
        int current = tag.getInt(key);
        if (current <= 0) {
            current = sword ? 5 : 4;
        }
        if (current >= 10) {
            player.sendMessage(PREFIX + "§aУ этого предмета уже максимальный уровень X.");
            return true;
        }
        int base = getConfig().getInt(sword ? "upgrade.sword-base-cost" : "upgrade.armor-base-cost",
                sword ? 350 : 300);
        int step = getConfig().getInt("upgrade.step-cost", 100);
        int price = Math.max(1, base + (current - (sword ? 5 : 4)) * step);
        long balance = wallet.balance(player.getUniqueId());
        if (balance < price) {
            player.sendMessage(PREFIX + "§cНе хватает NEXCoins: нужно §b" + price + "§c, у тебя §b" + balance + "§c.");
            return true;
        }
        if (!wallet.take(player.getUniqueId(), price)) {
            player.sendMessage(PREFIX + "§cНе удалось списать NEXCoins. Улучшение отменено.");
            return true;
        }
        int next = current + 1;
        tag.putInt(key, next);
        item.setNamedTag(tag);
        String[] lore = item.getLore();
        for (int i = 0; i < lore.length; i++) {
            if (sword && lore[i].contains("Острота ")) {
                lore[i] = lore[i].replaceAll("Острота [IVX]+", "Острота " + roman(next));
            } else if (!sword && lore[i].startsWith("§b✦ Кастомная защита ")) {
                lore[i] = "§b✦ Кастомная защита " + next;
            }
        }
        item.setLore(lore);
        player.getInventory().setItemInHand(item);
        player.sendMessage(PREFIX + "§aУлучшение успешно! §f" + (sword ? "Острота " : "Защита ")
                + roman(next) + " §7— списано §b" + price + " NEXCoins.");
        return true;
    }

    private static String roman(int value) {
        return switch (value) {
            case 1 -> "I"; case 2 -> "II"; case 3 -> "III"; case 4 -> "IV"; case 5 -> "V";
            case 6 -> "VI"; case 7 -> "VII"; case 8 -> "VIII"; case 9 -> "IX"; default -> "X";
        };
    }

    // ------------------------------------------------------------------ pages

    private void draw(Player player, ChestWindow window) {
        View view = window.state instanceof View v ? v : new View();
        window.state = view;
        if (view.category == null) {
            drawMain(player, window);
        } else if (view.good == null) {
            drawCategory(player, window, view.category);
        } else {
            drawGood(player, window, view.good);
        }
    }

    private void drawMain(Player player, ChestWindow window) {
        window.set(4, balanceItem(player), null);
        Catalog.Category[] categories = Catalog.Category.values();
        for (int i = 0; i < categories.length && i < CATEGORY_SPOTS.length; i++) {
            Catalog.Category category = categories[i];
            Item item = ChestIcons.make(category.icon(), category.title,
                    "§7" + category.hint,
                    "§8Товаров: §7" + Catalog.of(category).size(),
                    "",
                    "§e▶ Открыть");
            window.set(CATEGORY_SPOTS[i], item, p -> go(p, category, null));
        }
        window.set(31, ChestIcons.make(ChestIcons.paper(), "§bО магазине",
                "§7Всё здесь покупается за §b" + CURRENCY + "§7,",
                "§7баланс смотри командой §e/nexcoins§7.",
                "§7Предметы работают сами: талисманы",
                "§7в инвентаре, сферы только в левой руке,",
                "§7броня и мечи, когда ты их носишь,",
                "§7сферу можно положить командой /donshop offhand.",
                "§7зелья пьются правым кликом."), null);
        if (!wallet.available()) {
            window.set(40, ChestIcons.make(ChestIcons.redPane(), "§cКошелёк недоступен",
                    "§7Плагин NEXORA_Donate не запущен,", "§7покупки временно отключены."), null);
        }
        window.set(49, ChestIcons.make(ChestIcons.barrier(), "§cЗакрыть"), service::close);
    }

    private void drawCategory(Player player, ChestWindow window, Catalog.Category category) {
        window.set(4, balanceItem(player), null);
        List<Catalog.Good> goods = Catalog.of(category);
        long balance = wallet.available() ? wallet.balance(player.getUniqueId()) : 0L;
        int first = 9 + (9 - goods.size()) / 2;
        int[] sphereSlots = {10, 13, 16, 19, 22, 25, 28, 31, 34};
        for (int i = 0; i < goods.size() && i < 9; i++) {
            Catalog.Good good = goods.get(i);
            int slot = category == Catalog.Category.ORB ? sphereSlots[i] : first + i;
            int price = priceOf(good);
            boolean afford = balance >= price;
            List<String> lore = new ArrayList<>();
            lore.add("§7" + good.summary());
            lore.add("");
            lore.addAll(good.buffs());
            lore.add("");
            lore.add("§7Цена: " + (afford ? "§b" : "§c") + price + " §3" + CURRENCY);
            lore.add("§e▶ Нажми, чтобы посмотреть");
            window.set(slot, ChestIcons.make(good.icon(), good.name(), lore.toArray(new String[0])), p -> go(p, category, good));
        }
        window.set(45, ChestIcons.make(ChestIcons.arrow(), "§e← В магазин"), p -> go(p, null, null));
        window.set(49, ChestIcons.make(category.icon(), category.title, "§7" + category.hint), null);
        window.set(53, ChestIcons.make(ChestIcons.barrier(), "§cЗакрыть"), service::close);
    }

    private void drawGood(Player player, ChestWindow window, Catalog.Good good) {
        Catalog.Category category = good.category();
        long balance = wallet.available() ? wallet.balance(player.getUniqueId()) : 0L;
        int price = priceOf(good);
        boolean afford = balance >= price;
        window.set(4, balanceItem(player), null);
        List<String> lore = new ArrayList<>();
        lore.add("§7" + good.summary());
        lore.add("");
        lore.addAll(good.buffs());
        window.set(22, ChestIcons.make(good.icon(), good.name(), lore.toArray(new String[0])), null);
        List<Item> pieces = good.factory().get();
        if (pieces.size() > 1) {
            int[] spots = {19, 20, 24, 25};
            for (int i = 0; i < pieces.size() && i < spots.length; i++) {
                Item piece = pieces.get(i);
                window.set(spots[i], ChestIcons.make(piece, piece.getCustomName()), null);
            }
        }
        Item buy = ChestIcons.make(afford ? ChestIcons.greenPane() : ChestIcons.redPane(),
                (afford ? "§a§l" : "§c§l") + "Купить",
                "§7Цена: " + (afford ? "§b" : "§c") + price + " §3" + CURRENCY,
                "§7Твой баланс: §f" + balance + " §3" + CURRENCY,
                afford ? "§7Останется: §f" + (balance - price) : "§cНе хватает: " + (price - balance),
                pieces.size() > 1 ? "§7Ты получишь все " + pieces.size() + " части" : "§7Ты получишь 1 предмет",
                "",
                afford ? "§a▶ Нажми, чтобы купить" : "§8Не хватает " + CURRENCY);
        window.set(31, buy, p -> buy(p, good));
        window.set(45, ChestIcons.make(ChestIcons.arrow(), "§e← Назад", "§7" + clean(category.title)), p -> go(p, category, null));
        window.set(53, ChestIcons.make(ChestIcons.barrier(), "§cЗакрыть"), service::close);
    }

    private Item balanceItem(Player player) {
        String text = wallet.available() ? "§b" + wallet.balance(player.getUniqueId()) + " §3" + CURRENCY : "§cнедоступен";
        return ChestIcons.make(ChestIcons.named("minecraft:diamond", 264, 0), "§bТвой баланс: " + text,
                "§7Проверить: §e/nexcoins");
    }

    private void go(Player player, Catalog.Category category, Catalog.Good good) {
        ChestWindow window = service.window(player);
        if (window == null || !(window.state instanceof View view)) {
            return;
        }
        view.category = category;
        view.good = good;
        service.redraw(player);
    }

    // ------------------------------------------------------------------ buying

    private void buy(Player player, Catalog.Good good) {
        if (!wallet.available()) {
            player.sendMessage(PREFIX + "§cКошелёк NEXCoins сейчас недоступен.");
            return;
        }
        List<Item> items = good.factory().get();
        if (freeSlots(player) < items.size()) {
            player.sendMessage(PREFIX + "§cНужно свободных слотов в инвентаре: §e" + items.size() + "§c. Освободи место.");
            service.redraw(player);
            return;
        }
        int price = priceOf(good);
        long balance = wallet.balance(player.getUniqueId());
        if (balance < price) {
            player.sendMessage(PREFIX + "§cНе хватает " + CURRENCY + ": нужно §b" + price + "§c, у тебя §b" + balance + "§c.");
            service.redraw(player);
            return;
        }
        if (!wallet.take(player.getUniqueId(), price)) {
            player.sendMessage(PREFIX + "§cНе удалось списать " + CURRENCY + ". Ничего не куплено.");
            return;
        }
        hand(player, items);
        player.sendMessage(PREFIX + "§aТы купил: §f" + good.name() + " §7за §b" + price + " " + CURRENCY);
        service.redraw(player);
    }

    /** Puts the items into the inventory; what does not fit drops at the feet of the player. */
    private void hand(Player player, List<Item> items) {
        for (Item item : items) {
            for (Item left : player.getInventory().addItem(item.clone())) {
                player.getLevel().dropItem(player, left);
            }
        }
    }

    private static int freeSlots(Player player) {
        int free = 0;
        for (int slot = 0; slot < player.getInventory().getSize(); slot++) {
            if (player.getInventory().getItem(slot).isNull()) {
                free++;
            }
        }
        return free;
    }

    private int priceOf(Catalog.Good good) {
        return Math.max(1, getConfig().getInt("prices." + good.id(), good.price()));
    }

    private static String clean(String text) {
        return text.replaceAll("§.", "");
    }
}
