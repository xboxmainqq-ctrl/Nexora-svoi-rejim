package ru.nexora.survival;

import cn.nukkit.Player;
import cn.nukkit.command.CommandSender;
import cn.nukkit.item.Item;
import cn.nukkit.item.enchantment.Enchantment;
import cn.nukkit.math.Vector3;
import cn.nukkit.potion.Effect;
import cn.nukkit.utils.ConfigSection;
import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * NEXORA kits: /kit opens a form with every kit (ready ones first), a kit opens a screen with its
 * contents and a "take" button. The only owner of /kit (the old copy in SocialModule is removed).
 *
 * Kit data lives in config.yml under "kits": name, cooldown-hours (0 = once per player), items
 * (itemId:meta:count[:enchantId:level...]) and perk-effects (effectId:seconds[:amplifier]).
 * Claims are stored in kits.yml as players.&lt;uuid&gt;.&lt;kit&gt; = time of the last claim, the same
 * format as before, so existing cooldowns and the "got the start kit" mark keep working.
 */
final class KitModule {
    private static final String TITLE = "§l§0✦ NEXORA · КИТЫ";
    private static final String LINE = "§8━━━━━━━━━━━━━━━━━━━━";

    private static final String[] ITEM_NAME_LIST = {
        "4=Булыжник", "5=Доски", "45=Кирпичи", "49=Обсидиан", "50=Факел",
        "256=Железная лопата", "257=Железная кирка", "258=Железный топор", "259=Огниво", "260=Яблоко",
        "261=Лук", "262=Стрела", "267=Железный меч",
        "272=Каменный меч", "273=Каменная лопата", "274=Каменная кирка", "275=Каменный топор",
        "276=Алмазный меч", "277=Алмазная лопата", "278=Алмазная кирка", "279=Алмазный топор",
        "292=Железная мотыга", "293=Алмазная мотыга",
        "306=Железный шлем", "307=Железный нагрудник", "308=Железные поножи", "309=Железные ботинки",
        "310=Алмазный шлем", "311=Алмазный нагрудник", "312=Алмазные поножи", "313=Алмазные ботинки",
        "322=Золотое яблоко", "346=Удочка", "359=Ножницы", "364=Стейк", "368=Жемчуг Края",
        "450=Тотем бессмертия"
    };
    private static final Map<Integer, String> ITEM_NAMES = new HashMap<>();
    private static final Map<Integer, String> ENCHANT_NAMES = Map.of(
        0, "Защита", 9, "Острота", 13, "Заговор огня", 15, "Эффективность",
        17, "Прочность", 18, "Удача", 19, "Сила", 22, "Бесконечность");
    private static final Map<Integer, String> EFFECT_NAMES = Map.of(
        1, "Скорость", 3, "Спешка", 5, "Сила", 11, "Сопротивление", 12, "Огнестойкость");

    static {
        for (String pair : ITEM_NAME_LIST) {
            int split = pair.indexOf('=');
            ITEM_NAMES.put(Integer.parseInt(pair.substring(0, split)), pair.substring(split + 1));
        }
    }

    /** An item of a kit together with its line in the contents list. */
    private record Entry(Item item, String text) {
    }

    private final NEXORASurvival plugin;
    private final Store store;

    KitModule(NEXORASurvival plugin) {
        this.plugin = plugin;
        this.store = new Store(new File(plugin.getDataFolder(), "kits.yml"));
        migrateDonateKitContents();
    }

    /**
     * Upgrade existing installations as well as fresh configs. Each donor tier gets
     * Protection/Sharpness matching its level, plus the requested utility supplies.
     */
    private void migrateDonateKitContents() {
        if (plugin.getConfig().getInt("kits.schema-version", 0) >= 8) return;

        String[] ids = {"nova", "pulse", "vortex", "eclipse", "phantom", "sovereign", "infinity"};
        for (int tier = 1; tier <= ids.length; tier++) {
            String path = "kits." + ids[tier - 1] + ".items";
            List<String> upgraded = new ArrayList<>();
            for (String raw : plugin.getConfig().getStringList(path)) {
                try {
                    String[] parts = raw.trim().split(":");
                    int itemId = Integer.parseInt(parts[0]);
                    boolean armor = (itemId >= 306 && itemId <= 309) || (itemId >= 310 && itemId <= 313);
                    boolean sword = itemId == 267 || itemId == 276;
                    if (armor || sword) {
                        List<String> values = new ArrayList<>();
                        values.add(parts[0]);
                        values.add(parts.length > 1 ? parts[1] : "0");
                        values.add(parts.length > 2 ? parts[2] : "1");
                        int wantedEnchant = armor ? 0 : 9;
                        boolean inserted = false;
                        for (int i = 3; i + 1 < parts.length; i += 2) {
                            int enchantId = Integer.parseInt(parts[i]);
                            if (enchantId == wantedEnchant) {
                                if (!inserted) {
                                    values.add(String.valueOf(wantedEnchant));
                                    values.add(String.valueOf(tier));
                                    inserted = true;
                                }
                            } else {
                                values.add(parts[i]);
                                values.add(parts[i + 1]);
                            }
                        }
                        if (!inserted) {
                            values.add(String.valueOf(wantedEnchant));
                            values.add(String.valueOf(tier));
                        }
                        raw = String.join(":", values);
                    }
                } catch (RuntimeException ignored) {
                    // Keep unrelated or legacy entries unchanged; normal parser reports invalid entries.
                }
                upgraded.add(raw);
            }
            setKitItem(upgraded, "368:0:16");
            setKitItem(upgraded, "130:0:1");
            setKitItem(upgraded, "396:0:64");
            setKitItem(upgraded, "45:0:64");
            setKitItem(upgraded, "322:1:" + enchantedAppleCount(tier));
            plugin.getConfig().set(path, upgraded);
        }
        // Restore the original cooldowns for regular players. Operators/admins bypass these in bypass().
        plugin.getConfig().set("kits.start.cooldown-hours", 0);
        plugin.getConfig().set("kits.daily.cooldown-hours", 24);
        for (String id : ids) {
            plugin.getConfig().set("kits." + id + ".cooldown-hours", 48);
        }
        plugin.getConfig().remove("kits.astral");
        plugin.getConfig().set("kits.schema-version", 8);
        plugin.saveConfig();
        plugin.getLogger().info("Донат-киты обновлены: 7 привилегий, предметы и уровни чар по рангу.");
    }

    private int enchantedAppleCount(int tier) {
        return switch (tier) {
            case 1, 2 -> 1;
            case 3, 4 -> 2;
            case 5, 6 -> 3;
            case 7 -> 4;
            default -> 5;
        };
    }

    private void setKitItem(List<String> items, String item) {
        String[] wanted = item.split(":", 3);
        String itemId = wanted[0];
        String itemMeta = wanted.length > 1 ? wanted[1] : "0";
        items.removeIf(existing -> {
            String[] current = existing.trim().split(":", 3);
            return current.length >= 2 && current[0].equals(itemId) && current[1].equals(itemMeta);
        });
        items.add(item);
    }

    /** The server may clamp enchantments to the vanilla maximum; the kits need the exact level (Protection 8 ...). */
    private static Enchantment forceLevel(Enchantment enchantment, int level) {
        if (enchantment.getLevel() == level) return enchantment;
        try {
            java.lang.reflect.Field field = Enchantment.class.getDeclaredField("level");
            field.setAccessible(true);
            field.setInt(enchantment, level);
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            // the clamped level is better than no enchantment
        }
        return enchantment;
    }

    /** The claims file, shared with SocialModule (first-join mark and flushing). */
    Store store() {
        return store;
    }

    boolean handle(CommandSender sender, String command, String[] args) {
        if (!command.equals("kit")) return false;
        if (args.length > 0 && args[0].equalsIgnoreCase("preview")) {
            if (!(sender instanceof Player player)) { sender.sendMessage("§cКоманда доступна только игроку."); return true; }
            if (args.length < 2) { player.sendMessage(NEXORASurvival.PREFIX + "§e/kit preview <название>"); return true; }
            preview(player, args[1].toLowerCase(Locale.ROOT));
            return true;
        }
        if (args.length > 0 && args[0].equalsIgnoreCase("give")) {
            give(sender, args);
            return true;
        }
        if (!(sender instanceof Player player)) {
            sender.sendMessage("§cСписок и получение китов доступны только игроку. Выдать кит: /kit give <игрок> <кит>");
            return true;
        }
        if (args.length == 0) {
            openList(player);
        } else {
            claim(player, args[0].toLowerCase(Locale.ROOT), false);
        }
        return true;
    }

    /** Opens the existing kit detail screen without claiming the kit. */
    boolean preview(Player player, String id) {
        if (!plugin.getConfig().exists("kits." + id + ".items")) {
            player.sendMessage(NEXORASurvival.PREFIX + "§cТакого набора нет. Список: §e/kit");
            return false;
        }
        openKit(player, id);
        return true;
    }

    // ---------------------------------------------------------------- API for NEXORA_Menus

    /**
     * One row per kit for the chest menu, ready kits first: id, name, state (0 ready, 1 cooling down,
     * 2 already taken, 3 no privilege), status, hours, perks (effect texts), contents (item texts)
     * and icon (a copy of the first item of the kit).
     */
    List<Map<String, Object>> menuRows(Player player) {
        List<String> ids = kitIds();
        ids.sort(Comparator.comparingInt(id -> state(player, id)));
        List<Map<String, Object>> rows = new ArrayList<>();
        for (String id : ids) {
            Map<String, Object> row = new HashMap<>();
            row.put("id", id);
            row.put("name", displayName(id));
            row.put("state", state(player, id));
            row.put("status", status(player, id));
            row.put("hours", plugin.getConfig().getInt("kits." + id + ".cooldown-hours", 24));
            List<String> perks = new ArrayList<>();
            for (String perk : plugin.getConfig().getStringList("kits." + id + ".perk-effects")) {
                String text = describeEffect(perk);
                if (text != null) perks.add(text);
            }
            row.put("perks", perks);
            List<String> contents = new ArrayList<>();
            Item icon = null;
            for (String raw : plugin.getConfig().getStringList("kits." + id + ".items")) {
                Entry entry = parse(raw, true);
                if (entry == null) continue;
                contents.add(entry.text());
                if (icon == null) icon = entry.item();
            }
            row.put("contents", contents);
            row.put("icon", icon == null ? null : icon.clone());
            rows.add(row);
        }
        return rows;
    }

    /** The real items of a kit (with enchantments) for the preview window. */
    List<Item> menuItems(String id) {
        List<Item> items = new ArrayList<>();
        for (String raw : plugin.getConfig().getStringList("kits." + id + ".items")) {
            Entry entry = parse(raw, true);
            if (entry != null) items.add(entry.item());
        }
        return items;
    }

    // ---------------------------------------------------------------- state

    private List<String> kitIds() {
        List<String> ids = new ArrayList<>();
        ConfigSection section = plugin.getConfig().getSection("kits");
        for (String key : section.getKeys(false)) {
            if (plugin.getConfig().exists("kits." + key + ".items")) ids.add(key);
        }
        return ids;
    }

    private boolean canUse(Player player, String id) {
        return NEXORASurvival.isAdmin(player) || plugin.rankBridge().hasKit(player.getUniqueId(), id);
    }

    /** 0 = can be taken now, -1 = a one-time kit that was already taken, otherwise milliseconds left. */
    private long left(UUID uuid, String id) {
        int hours = plugin.getConfig().getInt("kits." + id + ".cooldown-hours", 24);
        long last = store.cfg.getLong("players." + uuid + "." + id, 0L);
        if (last <= 0L) return 0L;
        if (hours <= 0) return -1L;
        return Math.max(0L, last + hours * 3_600_000L - System.currentTimeMillis());
    }

    /** Admins take any kit at any time: no cooldown, no "one time only", and nothing is recorded for them. */
    private boolean bypass(Player player) {
        if (player == null) return false;
        // Check the server operator list directly as well as Player.isOp()/plugin permissions.
        // Some Nukkit-MOT permission providers do not reflect the operator flag consistently.
        return player.isOp()
                || player.getServer().isOp(player.getName())
                || player.hasPermission("*")
                || player.hasPermission("nukkit.command.*")
                || player.hasPermission("nexora.survival.admin")
                || NEXORASurvival.isAdmin(player);
    }

    /** State as it would be for an ordinary player: 0 ready, 1 cooling down, 2 already taken, 3 no privilege. */
    private int realState(Player player, String id) {
        if (!canUse(player, id)) return 3;
        long left = left(player.getUniqueId(), id);
        if (left < 0L) return 2;
        return left > 0L ? 1 : 0;
    }

    /** Sort order of the list: 0 ready, 1 cooling down, 2 already taken, 3 not available to the player. */
    private int state(Player player, String id) {
        return bypass(player) ? 0 : realState(player, id);
    }

    private String status(Player player, String id) {
        if (bypass(player)) {
            return realState(player, id) == 0 ? "§aМожно забрать" : "§aМожно забрать §7(админ, без КД)";
        }
        switch (realState(player, id)) {
            case 3:
                return "§8Нужна привилегия";
            case 2:
                return "§7Уже получен";
            case 1:
                return "§eЧерез " + format(left(player.getUniqueId(), id));
            default:
                return "§aМожно забрать";
        }
    }

    private String displayName(String id) {
        return plugin.getConfig().getString("kits." + id + ".name", id.toUpperCase(Locale.ROOT));
    }

    private static String plain(String text) {
        return text.replaceAll("§.", "");
    }

    // ---------------------------------------------------------------- forms

    private void openList(Player player) {
        List<String> ids = kitIds();
        if (ids.isEmpty()) {
            player.sendMessage(NEXORASurvival.PREFIX + "§7Наборов пока нет.");
            return;
        }
        ids.sort(Comparator.comparingInt(id -> state(player, id)));
        List<String> labels = new ArrayList<>();
        int ready = 0;
        for (String id : ids) {
            int state = state(player, id);
            if (state == 0) ready++;
            String name = displayName(id);
            labels.add((state == 3 ? "§8§l" + plain(name) : "§l" + name) + "\n" + status(player, id));
        }
        labels.add("§8Закрыть");
        String body = LINE + "\n§7Выбери набор, чтобы посмотреть, что внутри.\n§7Можно забрать сейчас: §a"
            + ready + "§7 из §f" + ids.size() + "\n" + LINE;
        NEXORASurvival.choose(player, TITLE, body, labels, index -> {
            if (index < ids.size()) openKit(player, ids.get(index));
        });
    }

    private void openKit(Player player, String id) {
        String path = "kits." + id;
        int state = state(player, id);
        int hours = plugin.getConfig().getInt(path + ".cooldown-hours", 24);

        StringBuilder body = new StringBuilder(LINE);
        body.append("\n§7Статус: ").append(status(player, id));
        body.append("\n§7Повтор: §f").append(hours <= 0 ? "один раз" : "раз в " + hours + " ч.");
        List<String> perks = plugin.getConfig().getStringList(path + ".perk-effects");
        StringBuilder effects = new StringBuilder();
        for (String perk : perks) {
            String text = describeEffect(perk);
            if (text != null) effects.append(effects.length() == 0 ? "" : "§7, §f").append(text);
        }
        if (effects.length() > 0) body.append("\n§7Эффекты: §f").append(effects);
        body.append("\n\n§7Что внутри:");
        for (String raw : plugin.getConfig().getStringList(path + ".items")) {
            Entry entry = parse(raw, true);
            if (entry != null) body.append("\n").append(entry.text());
        }
        body.append("\n").append(LINE);

        boolean claimable = state == 0;
        List<String> labels = new ArrayList<>();
        if (claimable) labels.add("§a§lЗабрать набор");
        labels.add("§e← К списку наборов");
        NEXORASurvival.choose(player, "§l§0" + plain(displayName(id)), body.toString(), labels, index -> {
            if (claimable && index == 0) {
                claim(player, id, false);
            } else {
                openList(player);
            }
        });
    }

    // ---------------------------------------------------------------- claiming

    /** What a delivery put into the player's hands. */
    private record Delivery(int items, int dropped) {
    }

    /**
     * Puts the items of a kit into the inventory (what does not fit drops at the player's feet) and applies
     * its effects. Returns null if the kit has no valid items. Cooldowns are not touched here.
     */
    private Delivery deliver(Player target, String id) {
        String path = "kits." + id;
        List<Item> items = new ArrayList<>();
        for (String raw : plugin.getConfig().getStringList(path + ".items")) {
            Entry entry = parse(raw, false);
            if (entry != null) items.add(entry.item());
        }
        if (items.isEmpty()) return null;

        int dropped = 0;
        for (Item item : items) {
            for (Item leftover : target.getInventory().addItem(new Item[]{item})) {
                target.getLevel().dropItem((Vector3) target, leftover);
                dropped += leftover.getCount();
            }
        }
        for (String perk : plugin.getConfig().getStringList(path + ".perk-effects")) {
            try {
                String[] values = perk.split(":");
                int effectId = Integer.parseInt(values[0].trim());
                int seconds = Integer.parseInt(values[1].trim());
                int amplifier = values.length > 2 ? Integer.parseInt(values[2].trim()) : 0;
                Effect effect = Effect.getEffect(effectId);
                if (effect != null && seconds > 0 && amplifier >= 0) {
                    target.addEffect(effect.setDuration(seconds * 20).setAmplifier(amplifier));
                }
            } catch (RuntimeException exception) {
                plugin.getLogger().warning("Пропущен некорректный эффект набора " + id + ": " + perk);
            }
        }
        return new Delivery(items.size(), dropped);
    }

    /**
     * A player takes a kit. With force the privilege check is skipped (used for the start kit on the first
     * join). Admins skip the cooldown too, and their claims are not recorded. Returns true if given.
     */
    boolean claim(Player player, String id, boolean force) {
        if (!plugin.getConfig().exists("kits." + id + ".items")) {
            player.sendMessage(NEXORASurvival.PREFIX + "§cТакого набора нет. Список: §e/kit");
            return false;
        }
        boolean free = !force && bypass(player);
        if (!free) {
            if (!force && !canUse(player, id)) {
                player.sendMessage(NEXORASurvival.PREFIX + "§cЭтот набор доступен только обладателям соответствующей привилегии.");
                return false;
            }
            long left = left(player.getUniqueId(), id);
            if (left < 0L) {
                player.sendMessage(NEXORASurvival.PREFIX + "§7Этот набор можно получить только один раз, ты его уже забрал.");
                return false;
            }
            if (left > 0L) {
                player.sendMessage(NEXORASurvival.PREFIX + "§eНабор будет доступен через §f" + format(left) + "§e.");
                return false;
            }
        }

        Delivery delivery = deliver(player, id);
        if (delivery == null) {
            player.sendMessage(NEXORASurvival.PREFIX + "§cВ наборе нет корректных предметов. Сообщи администрации.");
            return false;
        }
        if (!free) {
            store.cfg.set("players." + player.getUniqueId() + "." + id, System.currentTimeMillis());
            store.touch();
            store.flush();
        }

        player.sendMessage(NEXORASurvival.PREFIX + "§aТы получил набор §f" + displayName(id) + "§a. Предметов: §f" + delivery.items() + "§a.");
        if (delivery.dropped() > 0) {
            player.sendMessage(NEXORASurvival.PREFIX + "§eИнвентарь был полон, часть предметов (§f" + delivery.dropped() + "§e) лежит у твоих ног.");
        }
        return true;
    }

    /** Grants a kit from a case without privilege checks or cooldowns. */
    boolean giveFromCase(Player player, String id) {
        id = id == null ? "" : id.toLowerCase(Locale.ROOT);
        if (!plugin.getConfig().exists("kits." + id + ".items")) return false;
        Delivery delivery = deliver(player, id);
        if (delivery == null) return false;
        player.sendMessage(NEXORASurvival.PREFIX + "§aИз кейса получен набор §f" + displayName(id) + "§a. Предметов: §f" + delivery.items() + "§a.");
        if (delivery.dropped() > 0) player.sendMessage(NEXORASurvival.PREFIX + "§eИнвентарь полон, часть предметов упала рядом.");
        return true;
    }

    /**
     * /kit give &lt;player&gt; &lt;kit&gt; - an admin hands a kit to an online player. The privilege and the
     * cooldown of the receiver are ignored and not changed. Gamertags can contain spaces, so everything
     * between "give" and the last word is the nickname.
     */
    private void give(CommandSender sender, String[] args) {
        if (!NEXORASurvival.isAdmin(sender)) {
            sender.sendMessage(NEXORASurvival.PREFIX + "§cВыдавать киты могут только администраторы.");
            return;
        }
        if (args.length < 3) {
            sender.sendMessage(NEXORASurvival.PREFIX + "§e/kit give <игрок> <кит>§7. Киты: §f" + String.join("§7, §f", kitIds()));
            return;
        }
        String id = args[args.length - 1].toLowerCase(Locale.ROOT);
        String nick = String.join(" ", Arrays.copyOfRange(args, 1, args.length - 1));
        Player target = findPlayer(nick);
        if (target == null) {
            sender.sendMessage(NEXORASurvival.PREFIX + "§cИгрок §f" + nick + "§c не найден или не в сети. Укажи ник полностью.");
            return;
        }
        if (!plugin.getConfig().exists("kits." + id + ".items")) {
            sender.sendMessage(NEXORASurvival.PREFIX + "§cТакого набора нет. Киты: §f" + String.join("§7, §f", kitIds()));
            return;
        }
        Delivery delivery = deliver(target, id);
        if (delivery == null) {
            sender.sendMessage(NEXORASurvival.PREFIX + "§cВ наборе нет корректных предметов, проверь config.yml.");
            return;
        }
        sender.sendMessage(NEXORASurvival.PREFIX + "§aНабор §f" + displayName(id) + "§a выдан игроку §f" + target.getName()
            + "§a. Предметов: §f" + delivery.items() + "§a." + (delivery.dropped() > 0 ? " §7Часть упала на землю: инвентарь полон." : ""));
        if (target != sender) {
            target.sendMessage(NEXORASurvival.PREFIX + "§aАдминистратор §f" + sender.getName() + "§a выдал тебе набор §f" + displayName(id) + "§a.");
        }
    }

    /** Online player by nickname: the full name first (any case, "_" counts as a space), then a unique start of it. */
    private Player findPlayer(String nick) {
        String wanted = nick.trim().toLowerCase(Locale.ROOT).replace('_', ' ');
        if (wanted.isEmpty()) return null;
        Player partial = null;
        int partialCount = 0;
        for (Player online : plugin.getServer().getOnlinePlayers().values()) {
            String name = online.getName().toLowerCase(Locale.ROOT).replace('_', ' ');
            if (name.equals(wanted)) return online;
            if (name.startsWith(wanted)) {
                partial = online;
                partialCount++;
            }
        }
        return partialCount == 1 ? partial : null;
    }

    // ---------------------------------------------------------------- parsing

    /**
     * Format: itemId:meta:count[:enchantmentId:level[:enchantmentId:level...]].
     * With quiet set a bad entry is skipped without a log line (used when only drawing the form).
     */
    private Entry parse(String raw, boolean quiet) {
        try {
            String[] parts = raw.trim().split(":");
            if (parts.length < 3 || (parts.length - 3) % 2 != 0) {
                if (!quiet) plugin.getLogger().warning("Пропущен некорректный предмет кита: " + raw);
                return null;
            }
            int id = Integer.parseInt(parts[0].trim());
            int meta = Integer.parseInt(parts[1].trim());
            int count = Integer.parseInt(parts[2].trim());
            if (id <= 0 || count <= 0) {
                if (!quiet) plugin.getLogger().warning("Пропущен некорректный предмет кита: " + raw);
                return null;
            }
            Item item = Item.get(id, meta, count);
            if (item == null || item.isNull()) {
                if (!quiet) plugin.getLogger().warning("Пропущен неизвестный предмет кита: " + raw);
                return null;
            }
            List<String> enchants = new ArrayList<>();
            for (int i = 3; i + 1 < parts.length; i += 2) {
                int enchantId = Integer.parseInt(parts[i].trim());
                int level = Integer.parseInt(parts[i + 1].trim());
                Enchantment enchantment = Enchantment.getEnchantment(enchantId);
                if (enchantment != null && level > 0) {
                    item.addEnchantment(forceLevel(enchantment.setLevel(level, false), level));
                    enchants.add(ENCHANT_NAMES.getOrDefault(enchantId, "Чар " + enchantId) + " " + roman(level));
                }
            }
            String name = id == 322 && meta == 1 ? "Зачарованное золотое яблоко" : ITEM_NAMES.getOrDefault(id, item.getName());
            String text = "§8• §f" + count + "× " + name + (enchants.isEmpty() ? "" : " §7(" + String.join(", ", enchants) + ")");
            return new Entry(item, text);
        } catch (RuntimeException exception) {
            if (!quiet) plugin.getLogger().warning("Пропущен некорректный предмет кита: " + raw);
            return null;
        }
    }

    /** effectId:seconds[:amplifier] as "Скорость II (3:00)". */
    private String describeEffect(String perk) {
        try {
            String[] values = perk.split(":");
            int effectId = Integer.parseInt(values[0].trim());
            int seconds = Integer.parseInt(values[1].trim());
            int amplifier = values.length > 2 ? Integer.parseInt(values[2].trim()) : 0;
            String name = EFFECT_NAMES.getOrDefault(effectId, "Эффект " + effectId);
            return name + " " + roman(amplifier + 1) + " (" + seconds / 60 + ":" + (seconds % 60 < 10 ? "0" : "") + seconds % 60 + ")";
        } catch (RuntimeException exception) {
            return null;
        }
    }

    private static String roman(int number) {
        switch (number) {
            case 1: return "I";
            case 2: return "II";
            case 3: return "III";
            case 4: return "IV";
            case 5: return "V";
            default: return String.valueOf(number);
        }
    }

    private String format(long millis) {
        long totalMinutes = (millis + 59_999L) / 60_000L;
        long days = totalMinutes / 1440L;
        long hours = (totalMinutes % 1440L) / 60L;
        long minutes = totalMinutes % 60L;
        if (days > 0) return days + "д." + (hours > 0 ? " " + hours + "ч." : "");
        if (hours > 0) return hours + "ч. " + minutes + "м.";
        return minutes + "м.";
    }
}
