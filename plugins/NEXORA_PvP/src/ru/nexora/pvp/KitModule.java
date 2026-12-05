package ru.nexora.pvp;

import cn.nukkit.Player;
import cn.nukkit.command.CommandSender;
import cn.nukkit.form.element.ElementButton;
import cn.nukkit.form.handler.FormResponseHandler;
import cn.nukkit.form.window.FormWindow;
import cn.nukkit.form.window.FormWindowSimple;
import cn.nukkit.item.Item;
import cn.nukkit.item.enchantment.Enchantment;
import cn.nukkit.math.Vector3;
import cn.nukkit.plugin.Plugin;
import cn.nukkit.potion.Effect;
import cn.nukkit.utils.Config;
import cn.nukkit.utils.ConfigSection;

import java.io.File;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

final class KitModule {
    private final NEXORAPvP plugin;
    private final Config cooldowns;

    KitModule(NEXORAPvP plugin) {
        this.plugin = plugin;
        migrateKitConfig();
        File file = new File(plugin.getDataFolder(), "kit-cooldowns.yml");
        migrateCooldowns(file);
        this.cooldowns = new Config(file, Config.YAML);
    }


    private void migrateKitConfig() {
        Plugin survival = plugin.getServer().getPluginManager().getPlugin("NEXORA_Survival");
        if (survival == null || !survival.isEnabled()) return;
        File oldConfigFile = new File(survival.getDataFolder(), "config.yml");
        if (!oldConfigFile.isFile()) return;
        try {
            Config oldConfig = new Config(oldConfigFile, Config.YAML);
            ConfigSection oldKits = oldConfig.getSection("kits");
            ConfigSection currentKits = plugin.getConfig().getSection("kits");
            boolean changed = false;
            for (String id : oldKits.getKeys(false)) {
                if (currentKits.get(id) == null) {
                    plugin.getConfig().set("kits." + id, oldKits.get(id));
                    changed = true;
                }
            }
            if (changed) {
                plugin.saveConfig();
                plugin.getLogger().info("Перенесены настройки китов из старого конфига NEXORA_Survival.");
            }
        } catch (RuntimeException exception) {
            plugin.getLogger().warning("Не удалось перенести настройки китов: " + exception.getMessage());
        }
    }

    private void migrateCooldowns(File destination) {
        if (destination.exists()) return;
        Plugin survival = plugin.getServer().getPluginManager().getPlugin("NEXORA_Survival");
        if (survival == null) return;
        File old = new File(survival.getDataFolder(), "kit-cooldowns.yml");
        if (!old.isFile()) return;
        try {
            Files.copy(old.toPath(), destination.toPath(), StandardCopyOption.COPY_ATTRIBUTES);
            plugin.getLogger().info("Перенесены старые перезарядки китов из NEXORA_Survival.");
        } catch (Exception e) {
            plugin.getLogger().warning("Не удалось перенести старые перезарядки китов: " + e.getMessage());
        }
    }

    boolean handle(CommandSender sender, String command, String[] args) {
        if (!command.equalsIgnoreCase("kit") && !command.equalsIgnoreCase("kits")) return false;
        if (!(sender instanceof Player player)) {
            sender.sendMessage("§cКоманда доступна только игроку.");
            return true;
        }
        if (args.length == 0) {
            openMenu(player);
            return true;
        }
        String id = args[0].toLowerCase(Locale.ROOT);
        if (!plugin.getConfig().exists("kits." + id + ".items")
                && plugin.getConfig().exists("kits.kit_" + id + ".items")) id = "kit_" + id;
        claim(player, id);
        return true;
    }

    private List<String> kitIds() {
        ConfigSection section = plugin.getConfig().getSection("kits");
        return new ArrayList<>(section.getKeys(false));
    }

    private boolean canUse(Player player, String id) {
        if (player.isOp() || id.equals("start") || id.equals("daily")) return true;
        UUID uuid = player.getUniqueId();
        return hasKitOn("NEXORA_AdminRanks", uuid, id) || hasKitOn("NEXORA_Donate", uuid, id);
    }

    private boolean hasKitOn(String name, UUID uuid, String id) {
        Plugin target = plugin.getServer().getPluginManager().getPlugin(name);
        if (target == null || !target.isEnabled()) return false;
        try {
            Method method = target.getClass().getMethod("hasKit", UUID.class, String.class);
            return Boolean.TRUE.equals(method.invoke(target, uuid, id));
        } catch (ReflectiveOperationException ignored) {
            return false;
        }
    }

    private void openMenu(Player player) {
        List<String> ids = kitIds();
        FormWindowSimple form = new FormWindowSimple("§l§0NEXORA §8| §fPvP-КИТЫ",
                "§7Выбери набор. §aЗелёный — доступен, §cкрасный — нет.");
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
            player.sendMessage(NEXORAPvP.PREFIX + "§cТакого набора нет. Используй /kit.");
            return;
        }
        if (!canUse(player, id)) {
            player.sendMessage(NEXORAPvP.PREFIX + "§cЭтот набор недоступен для твоей привилегии.");
            return;
        }
        long left = remaining(player.getUniqueId(), id);
        if (left > 0) {
            player.sendMessage(NEXORAPvP.PREFIX + "§eНабор будет доступен через §f" + format(left) + "§e.");
            return;
        }
        int given = 0;
        for (String entry : plugin.getConfig().getStringList(path + ".items")) {
            if (entry == null || entry.isBlank()) continue;
            if (entry.startsWith("gear:")) {
                String[] parts = entry.split(":");
                if (parts.length >= 2) for (Item item : customGear(parts[1])) {
                    give(player, item);
                    given++;
                }
                continue;
            }
            Item item = parseItem(entry);
            if (item != null && !item.isNull()) {
                give(player, item);
                given++;
            }
        }
        if (given == 0) {
            player.sendMessage(NEXORAPvP.PREFIX + "§cВ наборе нет корректных предметов. Сообщи администрации.");
            return;
        }
        int hours = Math.max(0, plugin.getConfig().getInt(path + ".cooldown-hours", 48));
        if (hours > 0) {
            cooldowns.set("players." + player.getUniqueId() + "." + id,
                    System.currentTimeMillis() + hours * 3_600_000L);
            cooldowns.save();
        }
        for (String perk : plugin.getConfig().getStringList(path + ".perk-effects")) {
            try {
                String[] values = perk.split(":");
                int effectId = Integer.parseInt(values[0]);
                int seconds = Integer.parseInt(values[1]);
                int amplifier = values.length > 2 ? Integer.parseInt(values[2]) : 0;
                Effect effect = Effect.getEffect(effectId);
                if (effect != null && seconds > 0 && amplifier >= 0)
                    player.addEffect(effect.setDuration(seconds * 20).setAmplifier(amplifier));
            } catch (RuntimeException e) {
                plugin.getLogger().warning("Пропущен некорректный PvP-перк: " + perk);
            }
        }
        String name = plugin.getConfig().getString(path + ".name", id.toUpperCase(Locale.ROOT));
        player.sendMessage(NEXORAPvP.PREFIX + "§aТы получил набор §f" + name + "§a. Предметов: §f" + given + "§a.");
    }

    private void give(Player player, Item item) {
        if (player.getInventory().canAddItem(item)) player.getInventory().addItem(item);
        else player.getLevel().dropItem((Vector3) player, item);
    }

    @SuppressWarnings("unchecked")
    private List<Item> customGear(String id) {
        try {
            Class<?> type = Class.forName("ru.nexora.survival.GearModule");
            Method method = type.getDeclaredMethod("createItemsById", String.class);
            method.setAccessible(true);
            Object result = method.invoke(null, id);
            return result instanceof List<?> list ? (List<Item>) list : List.of();
        } catch (ReflectiveOperationException e) {
            plugin.getLogger().warning("Не удалось создать предмет экипировки " + id + ": " + e.getMessage());
            return List.of();
        }
    }

    private Item parseItem(String raw) {
        try {
            String[] parts = raw.trim().split(":");
            if (parts.length < 3) return null;
            int id = Integer.parseInt(parts[0]), meta = Integer.parseInt(parts[1]), count = Integer.parseInt(parts[2]);
            if (id <= 0 || count <= 0) return null;
            Item item = Item.get(id, meta, count);
            for (int i = 3; i < parts.length; i++) {
                String token = parts[i];
                for (String enchant : token.split(",")) {
                    String[] pair = enchant.trim().split("=", 2);
                    if (pair.length != 2) {
                        if (i + 1 < parts.length && parts[i + 1].matches("\\d+"))
                            pair = new String[]{token, parts[++i]};
                        else continue;
                    }
                    int enchantId = enchantmentId(pair[0]);
                    int level = Integer.parseInt(pair[1]);
                    Enchantment value = Enchantment.getEnchantment(enchantId);
                    if (value != null && level > 0) item.addEnchantment(value.setLevel(level));
                }
            }
            return item;
        } catch (RuntimeException e) {
            plugin.getLogger().warning("Пропущен некорректный предмет кита: " + raw);
            return null;
        }
    }

    private int enchantmentId(String value) {
        return switch (value.trim().toLowerCase(Locale.ROOT)) {
            case "protection" -> 0; case "fire_protection" -> 1; case "feather_falling" -> 2;
            case "blast_protection" -> 3; case "projectile_protection" -> 4; case "thorns" -> 7;
            case "sharpness" -> 9; case "smite" -> 10; case "bane_of_arthropods" -> 11;
            case "knockback" -> 12; case "fire_aspect" -> 13; case "looting" -> 14;
            case "efficiency" -> 15; case "silk_touch" -> 16; case "unbreaking" -> 17;
            case "fortune" -> 18; case "power" -> 19; case "punch" -> 20;
            case "flame" -> 21; case "infinity" -> 22;
            default -> Integer.parseInt(value.trim());
        };
    }

    private long remaining(UUID id, String kit) {
        return Math.max(0L, cooldowns.getLong("players." + id + "." + kit, 0L) - System.currentTimeMillis());
    }

    private String format(long millis) {
        long minutes = (millis + 59_999L) / 60_000L;
        long days = minutes / 1440L, hours = minutes % 1440L / 60L, rest = minutes % 60L;
        if (days > 0) return days + "д. " + hours + "ч.";
        if (hours > 0) return hours + "ч. " + rest + "м.";
        return rest + "м.";
    }

    void flush() { cooldowns.save(); }
}
