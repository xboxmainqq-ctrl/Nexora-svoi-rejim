package ru.nexora.survival;

import cn.nukkit.Player;
import cn.nukkit.command.CommandSender;
import cn.nukkit.item.enchantment.Enchantment;
import cn.nukkit.form.element.ElementButton;
import cn.nukkit.form.handler.FormResponseHandler;
import cn.nukkit.form.window.FormWindow;
import cn.nukkit.form.window.FormWindowSimple;
import cn.nukkit.item.Item;
import cn.nukkit.math.Vector3;
import cn.nukkit.potion.Effect;
import cn.nukkit.utils.Config;
import cn.nukkit.utils.ConfigSection;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/** Rank-gated PvP kits for the NEXORA privilege ladder. */
final class KitModule {
    private final NEXORASurvival plugin;
    private final Config cooldowns;

    KitModule(NEXORASurvival plugin) {
        this.plugin = plugin;
        this.cooldowns = new Config(new File(plugin.getDataFolder(), "kit-cooldowns.yml"), Config.YAML);
    }

    boolean handle(CommandSender sender, String command, String[] args) {
        if (!command.equals("kit") && !command.equals("kits")) return false;
        if (!(sender instanceof Player player)) {
            sender.sendMessage("§cКоманда доступна только игроку.");
            return true;
        }
        if (args.length == 0) {
            openMenu(player);
            return true;
        }
        claim(player, args[0].toLowerCase(Locale.ROOT));
        return true;
    }

    private List<String> kitIds() {
        ConfigSection section = plugin.getConfig().getSection("kits");
        List<String> ids = new ArrayList<>(section.getKeys(false));
        return ids;
    }

    private boolean canUse(Player player, String id) {
        return NEXORASurvival.isAdmin(player) || plugin.rankBridge().hasKit(player.getUniqueId(), id);
    }

    private void openMenu(Player player) {
        List<String> ids = kitIds();
        FormWindowSimple form = new FormWindowSimple("§l§0NEXORA §8| §fPvP-КИТЫ",
            "§7Выбери набор своей привилегии.\n§8Доступные наборы отмечены зелёным цветом.");
        List<String> selectable = new ArrayList<>();
        for (String id : ids) {
            String path = "kits." + id;
            String name = plugin.getConfig().getString(path + ".name", id.toUpperCase(Locale.ROOT));
            boolean allowed = canUse(player, id);
            long left = remaining(player.getUniqueId(), id);
            String state = !allowed ? "§cНедоступен" : left > 0 ? "§eПерезарядка: " + format(left) : "§aДоступен";
            form.addButton(new ElementButton((allowed ? "§a" : "§8") + name + "\n§7" + state));
            selectable.add(id);
        }
        form.addButton(new ElementButton("§cЗакрыть"));
        form.addHandler(FormResponseHandler.withoutPlayer(ignored -> {
            if (form.wasClosed() || !player.isOnline()) return;
            int index = form.getResponse().getClickedButtonId();
            if (index >= 0 && index < selectable.size()) claim(player, selectable.get(index));
        }));
        player.showFormWindow((FormWindow) form);
    }

    private void claim(Player player, String id) {
        String path = "kits." + id;
        if (!plugin.getConfig().exists(path + ".items")) {
            player.sendMessage(NEXORASurvival.PREFIX + "§cТакого набора нет.");
            return;
        }
        if (!canUse(player, id)) {
            player.sendMessage(NEXORASurvival.PREFIX + "§cЭтот набор доступен только обладателям соответствующей привилегии.");
            return;
        }
        long left = remaining(player.getUniqueId(), id);
        if (left > 0) {
            player.sendMessage(NEXORASurvival.PREFIX + "§eНабор будет доступен через §f" + format(left) + "§e.");
            return;
        }
        List<String> entries = plugin.getConfig().getStringList(path + ".items");
        int given = 0;
        for (String entry : entries) {
            Item item = parseItem(entry);
            if (item == null || item.isNull()) continue;
            if (player.getInventory().canAddItem(item)) {
                player.getInventory().addItem(new Item[]{item});
            } else {
                player.getLevel().dropItem((Vector3) player, item);
            }
            given++;
        }
        if (given == 0) {
            player.sendMessage(NEXORASurvival.PREFIX + "§cВ наборе нет корректных предметов. Сообщи администрации.");
            return;
        }
        int hours = Math.max(0, plugin.getConfig().getInt(path + ".cooldown-hours", 48));
        if (hours > 0) {
            cooldowns.set("players." + player.getUniqueId() + "." + id,
                System.currentTimeMillis() + hours * 60_000L * 60L);
            cooldowns.save();
        }
        for (String perk : plugin.getConfig().getStringList(path + ".perk-effects")) {
            try {
                String[] values = perk.split(":");
                int effectId = Integer.parseInt(values[0]);
                int seconds = Integer.parseInt(values[1]);
                int amplifier = values.length > 2 ? Integer.parseInt(values[2]) : 0;
                Effect effect = Effect.getEffect(effectId);
                if (effect != null && seconds > 0 && amplifier >= 0) {
                    player.addEffect(effect.setDuration(seconds * 20).setAmplifier(amplifier));
                }
            } catch (RuntimeException exception) {
                plugin.getLogger().warning("Пропущен некорректный PvP-перк: " + perk);
            }
        }
        String name = plugin.getConfig().getString(path + ".name", id.toUpperCase(Locale.ROOT));
        player.sendMessage(NEXORASurvival.PREFIX + "§aТы получил набор §f" + name + "§a. Предметов: §f" + given + "§a.");
    }

    /** Format: itemId:meta:count[:enchantmentId:level[:enchantmentId:level...]] */
    private Item parseItem(String raw) {
        try {
            String[] parts = raw.trim().split(":");
            if (parts.length < 3) return null;
            int id = Integer.parseInt(parts[0]);
            int meta = Integer.parseInt(parts[1]);
            int count = Integer.parseInt(parts[2]);
            if (id <= 0 || count <= 0) return null;
            Item item = Item.get(id, meta, count);
            for (int i = 3; i < parts.length; i++) {
                String token = parts[i];
                for (String rawEnchant : token.split(",")) {
                    String[] pair = rawEnchant.trim().split("[=]", 2);
                    if (pair.length != 2) {
                        // Legacy format also accepts enchantmentId:level pairs.
                        if (i + 1 < parts.length && parts[i + 1].matches("\\d+")) {
                            pair = new String[]{token, parts[++i]};
                        } else {
                            continue;
                        }
                    }
                    int enchantId = enchantmentId(pair[0]);
                    int level = Integer.parseInt(pair[1]);
                    Enchantment enchantment = Enchantment.getEnchantment(enchantId);
                    if (enchantment != null && level > 0) item.addEnchantment(enchantment.setLevel(level));
                }
            }
            return item;
        } catch (RuntimeException exception) {
            plugin.getLogger().warning("Пропущен некорректный предмет кита: " + raw);
            return null;
        }
    }

    private int enchantmentId(String value) {
        return switch (value.trim().toLowerCase(Locale.ROOT)) {
            case "protection" -> 0;
            case "fire_protection" -> 1;
            case "feather_falling" -> 2;
            case "blast_protection" -> 3;
            case "projectile_protection" -> 4;
            case "thorns" -> 7;
            case "sharpness" -> 9;
            case "smite" -> 10;
            case "bane_of_arthropods" -> 11;
            case "knockback" -> 12;
            case "fire_aspect" -> 13;
            case "looting" -> 14;
            case "efficiency" -> 15;
            case "silk_touch" -> 16;
            case "unbreaking" -> 17;
            case "fortune" -> 18;
            case "power" -> 19;
            case "punch" -> 20;
            case "flame" -> 21;
            case "infinity" -> 22;
            default -> Integer.parseInt(value.trim());
        };
    }

    private long remaining(UUID uuid, String id) {
        long until = cooldowns.getLong("players." + uuid + "." + id, 0L);
        return Math.max(0L, until - System.currentTimeMillis());
    }

    private String format(long millis) {
        long totalMinutes = (millis + 59_999L) / 60_000L;
        long days = totalMinutes / 1440L;
        long hours = (totalMinutes % 1440L) / 60L;
        long minutes = totalMinutes % 60L;
        if (days > 0) return days + "д. " + hours + "ч.";
        if (hours > 0) return hours + "ч. " + minutes + "м.";
        return minutes + "м.";
    }
}
