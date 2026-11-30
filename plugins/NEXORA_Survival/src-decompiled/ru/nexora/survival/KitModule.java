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
    }

    /** The claims file, shared with SocialModule (first-join mark and flushing). */
    Store store() {
        return store;
    }

    boolean handle(CommandSender sender, String command, String[] args) {
        if (!command.equals("kit")) return false;
        if (!(sender instanceof Player player)) {
            sender.sendMessage("§cКоманда доступна только игроку.");
            return true;
        }
        if (args.length == 0) {
            openList(player);
        } else {
            claim(player, args[0].toLowerCase(Locale.ROOT), false);
        }
        return true;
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

    /** Sort order of the list: 0 ready, 1 cooling down, 2 already taken, 3 not available to the player. */
    private int state(Player player, String id) {
        if (!canUse(player, id)) return 3;
        long left = left(player.getUniqueId(), id);
        if (left < 0L) return 2;
        return left > 0L ? 1 : 0;
    }

    private String status(Player player, String id) {
        switch (state(player, id)) {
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

    /**
     * Gives a kit. With force the privilege check is skipped (used for the start kit on the first join).
     * Returns true if the kit was given.
     */
    boolean claim(Player player, String id, boolean force) {
        String path = "kits." + id;
        if (!plugin.getConfig().exists(path + ".items")) {
            player.sendMessage(NEXORASurvival.PREFIX + "§cТакого набора нет. Список: §e/kit");
            return false;
        }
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

        List<Item> items = new ArrayList<>();
        for (String raw : plugin.getConfig().getStringList(path + ".items")) {
            Entry entry = parse(raw, false);
            if (entry != null) items.add(entry.item());
        }
        if (items.isEmpty()) {
            player.sendMessage(NEXORASurvival.PREFIX + "§cВ наборе нет корректных предметов. Сообщи администрации.");
            return false;
        }

        int dropped = 0;
        for (Item item : items) {
            for (Item leftover : player.getInventory().addItem(new Item[]{item})) {
                player.getLevel().dropItem((Vector3) player, leftover);
                dropped += leftover.getCount();
            }
        }
        store.cfg.set("players." + player.getUniqueId() + "." + id, System.currentTimeMillis());
        store.touch();
        store.flush();

        for (String perk : plugin.getConfig().getStringList(path + ".perk-effects")) {
            try {
                String[] values = perk.split(":");
                int effectId = Integer.parseInt(values[0].trim());
                int seconds = Integer.parseInt(values[1].trim());
                int amplifier = values.length > 2 ? Integer.parseInt(values[2].trim()) : 0;
                Effect effect = Effect.getEffect(effectId);
                if (effect != null && seconds > 0 && amplifier >= 0) {
                    player.addEffect(effect.setDuration(seconds * 20).setAmplifier(amplifier));
                }
            } catch (RuntimeException exception) {
                plugin.getLogger().warning("Пропущен некорректный эффект набора " + id + ": " + perk);
            }
        }

        player.sendMessage(NEXORASurvival.PREFIX + "§aТы получил набор §f" + displayName(id) + "§a. Предметов: §f" + items.size() + "§a.");
        if (dropped > 0) {
            player.sendMessage(NEXORASurvival.PREFIX + "§eИнвентарь был полон, часть предметов (§f" + dropped + "§e) лежит у твоих ног.");
        }
        return true;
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
                    item.addEnchantment(enchantment.setLevel(level));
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
