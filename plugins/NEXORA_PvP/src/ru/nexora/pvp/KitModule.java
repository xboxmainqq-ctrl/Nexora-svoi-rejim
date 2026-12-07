package ru.nexora.pvp;

import cn.nukkit.Player;
import cn.nukkit.command.CommandSender;
import cn.nukkit.form.element.ElementButton;
import cn.nukkit.form.handler.FormResponseHandler;
import cn.nukkit.form.window.FormWindow;
import cn.nukkit.form.window.FormWindowSimple;
import cn.nukkit.item.Item;
import cn.nukkit.plugin.Plugin;
import cn.nukkit.utils.Config;

import java.io.File;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/** Privilege-aware PvP kits with persistent per-player cooldowns. */
final class KitModule {
    private static final String[] KIT_ORDER = {
        "start", "daily", "nova", "pulse", "vortex", "eclipse",
        "astral", "phantom", "sovereign", "infinity"
    };

    private final NEXORAPvP plugin;
    private final Config claims;

    KitModule(NEXORAPvP plugin) {
        this.plugin = plugin;
        this.claims = new Config(new File(plugin.getDataFolder(), "kit-claims.yml"), Config.YAML);
        migrateKitDefaults();
    }

    private static final String[] RANK_KITS = {"nova", "pulse", "vortex", "eclipse", "astral", "phantom", "sovereign", "infinity"};

    // legacy item ids: helmet, chestplate, leggings, boots
    private static final int[][] ARMOR = {
        {306, 307, 308, 309},      // iron
        {310, 311, 312, 313},      // diamond
        {748, 749, 750, 751}       // netherite
    };
    private static final int[][] TOOLS = {   // sword, pickaxe, axe, shovel
        {267, 257, 258, 256},      // iron
        {276, 278, 279, 277},      // diamond
        {743, 745, 746, 744}       // netherite
    };

    /** Per rank: material (0 iron, 1 diamond, 2 netherite), protection, sharpness, unbreaking, efficiency, mending, power. */
    private static final int[][] TIER = {
        {0, 1, 1, 1, 1, 0, 1},   // nova
        {0, 2, 2, 2, 2, 0, 2},   // pulse
        {1, 1, 2, 2, 3, 0, 2},   // vortex
        {1, 2, 3, 2, 3, 0, 3},   // eclipse
        {1, 3, 3, 3, 4, 1, 3},   // astral
        {1, 4, 4, 3, 5, 1, 4},   // phantom
        {2, 3, 4, 3, 5, 1, 4},   // sovereign
        {2, 4, 5, 3, 5, 1, 5}    // infinity
    };

    private static String ench(String... pairs) {
        StringBuilder sb = new StringBuilder();
        for (String pair : pairs) {
            if (pair == null) continue;
            if (sb.length() > 0) sb.append(',');
            sb.append(pair);
        }
        return sb.toString();
    }

    /** One complete PvP kit for a rank: armor, weapons, tools, blocks and consumables. */
    private static List<String> fullKit(int rank) {
        int[] t = TIER[rank];
        int mat = t[0], prot = t[1], sharp = t[2], unb = t[3], eff = t[4], mend = t[5], power = t[6];
        String mending = mend > 0 ? "26=1" : null;
        List<String> out = new ArrayList<>();
        for (int piece = 0; piece < 4; piece++) {
            out.add(ARMOR[mat][piece] + ":0:1:" + ench("0=" + prot, "17=" + unb, mending, piece == 3 ? "2=" + Math.min(4, prot) : null));
        }
        out.add(TOOLS[mat][0] + ":0:1:" + ench("9=" + sharp, "17=" + unb, mending, rank >= 4 ? "13=1" : null, rank >= 6 ? "12=1" : null));
        out.add("261:0:1:" + ench("19=" + power, "17=" + unb, rank >= 3 ? "20=1" : null, rank >= 5 ? "21=1" : null));
        out.add(TOOLS[mat][1] + ":0:1:" + ench("15=" + eff, "17=" + unb, mending));
        out.add(TOOLS[mat][2] + ":0:1:" + ench("15=" + eff, "17=" + unb, mending));
        out.add(TOOLS[mat][3] + ":0:1:" + ench("15=" + eff, "17=" + unb));
        out.add("262:0:" + Math.min(64, 32 + rank * 4));
        out.add("4:0:64");
        out.add("5:0:64");
        out.add("49:0:" + Math.min(64, 8 + rank * 8));
        out.add("30:0:" + (8 + rank * 2));
        out.add("325:0:1");
        out.add("364:0:" + Math.min(64, 24 + rank * 6));
        out.add("322:0:" + (4 + rank * 2));
        if (rank >= 3) out.add("466:0:" + (rank - 2));
        out.add("368:0:" + (4 + rank));
        out.add("50:0:16");
        return out;
    }

    /** Schema 4: every rank gets ONE complete kit (armor, weapons, tools, blocks, consumables). */
    private void migrateKitDefaults() {
        if (this.plugin.getConfig().getInt("kits.schema-version", 0) >= 4) return;
        for (int rank = 0; rank < RANK_KITS.length; rank++) {
            this.plugin.getConfig().set("kits." + RANK_KITS[rank] + ".items", fullKit(rank));
            this.plugin.getConfig().set("kits." + RANK_KITS[rank] + ".cooldown-seconds", 86400);
        }
        this.plugin.getConfig().set("kits.schema-version", 4);
        this.plugin.saveConfig();
        this.plugin.getLogger().info("PvP-киты: у каждой привилегии теперь один полный набор (схема 4).");
    }

    /** The highest rank kit the player owns, or null. */
    private String ownKit(Player player) {
        for (int i = RANK_KITS.length - 1; i >= 0; i--) {
            if (hasAccess(player, RANK_KITS[i])) return RANK_KITS[i];
        }
        return null;
    }

    /** Kits shown to the player: the one kit of the privilege; without a privilege the two free kits. Operators see all. */
    private List<String> visibleKits(Player player) {
        List<String> list = new ArrayList<>();
        if (player.isOp()) {
            for (String id : KIT_ORDER) list.add(id);
            return list;
        }
        String own = ownKit(player);
        if (own != null) {
            list.add(own);
        } else {
            list.add("start");
            list.add("daily");
        }
        return list;
    }

    boolean handleCommand(CommandSender sender, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("§cЭта команда доступна только игроку.");
            return true;
        }
        if (args.length == 0) {
            openMenu(player);
            return true;
        }
        String id = args[0].toLowerCase(Locale.ROOT);
        if (id.equals("list") || id.equals("список")) {
            openMenu(player);
            return true;
        }
        return claim(player, id);
    }

    private void openMenu(Player player) {
        List<String> available = new ArrayList<>();
        List<String> labels = new ArrayList<>();
        for (String id : visibleKits(player)) {
            if (!hasAccess(player, id)) continue;
            available.add(id);
            String name = this.plugin.getConfig().getString("kits." + id + ".name", id.toUpperCase(Locale.ROOT));
            long remaining = player.isOp() ? 0L : remaining(player.getUniqueId(), id);
            labels.add(name + (remaining > 0L ? "\n§7Повторно через " + formatTime(remaining) : "\n§aДоступен к получению"));
        }
        if (available.isEmpty()) {
            player.sendMessage(NEXORAPvP.PREFIX + "§cНет доступных китов. Проверь привилегию.");
            return;
        }
        FormWindowSimple form = new FormWindowSimple("§l§d⚔ PvP-КИТЫ", "§7Выбери боевой набор. §8Киты имеют перезарядку.");
        for (String label : labels) form.addButton(new ElementButton(label));
        form.addButton(new ElementButton("§cЗакрыть"));
        form.addHandler(FormResponseHandler.withoutPlayer(ignored -> {
            if (form.wasClosed() || !player.isOnline()) return;
            int selected = form.getResponse().getClickedButtonId();
            if (selected >= 0 && selected < available.size()) claim(player, available.get(selected));
        }));
        player.showFormWindow((FormWindow) form);
    }

    private boolean claim(Player player, String id) {
        if (!this.plugin.getConfig().exists("kits." + id + ".items")) {
            player.sendMessage(NEXORAPvP.PREFIX + "§cТакого кита нет. Используй §f/kit§c.");
            return true;
        }
        if (!hasAccess(player, id) || !visibleKits(player).contains(id)) {
            player.sendMessage(NEXORAPvP.PREFIX + "§cЭтот кит тебе недоступен. Твой набор: §f/kit§c.");
            return true;
        }
        long remaining = player.isOp() ? 0L : remaining(player.getUniqueId(), id);
        if (remaining > 0L) {
            player.sendMessage(NEXORAPvP.PREFIX + "§cКит ещё перезаряжается: §f" + formatTime(remaining));
            return true;
        }

        List<String> entries = this.plugin.getConfig().getStringList("kits." + id + ".items");
        if (entries.isEmpty()) {
            player.sendMessage(NEXORAPvP.PREFIX + "§cВ этом наборе пока нет предметов.");
            return true;
        }
        List<Item> rewards = new ArrayList<>();
        for (String entry : entries) {
            try {
                String[] parts = entry.split(":", 4);
                int itemId = Integer.parseInt(parts[0]);
                int meta = parts.length > 1 ? Integer.parseInt(parts[1]) : 0;
                int count = parts.length > 2 ? Integer.parseInt(parts[2]) : 1;
                if (itemId <= 0 || count <= 0) throw new IllegalArgumentException("invalid item");
                Item item = Item.get(itemId, meta, count);
                if (parts.length > 3 && !parts[3].isBlank()) {
                    applyEnchantments(item, parts[3]);
                }
                rewards.add(item);
            } catch (ReflectiveOperationException | RuntimeException error) {
                this.plugin.getLogger().warning("Пропущен неверный предмет/эффект в kits." + id + ".items: " + entry + " (" + error.getMessage() + ")");
            }
        }
        if (rewards.isEmpty()) {
            player.sendMessage(NEXORAPvP.PREFIX + "§cНабор настроен неверно. Сообщи администрации.");
            return true;
        }

        for (Item item : rewards) {
            Item[] leftovers = player.getInventory().addItem(item);
            for (Item leftover : leftovers) {
                if (leftover != null && !leftover.isNull()) {
                    player.getLevel().dropItem(player, leftover, null, true, 40);
                }
            }
        }

        int cooldown = Math.max(0, this.plugin.getConfig().getInt("kits." + id + ".cooldown-seconds", 86400));
        if (cooldown > 0 && !player.isOp()) {
            String path = claimPath(player.getUniqueId(), id);
            this.claims.set(path, Long.toString(System.currentTimeMillis() + cooldown * 1000L));
            this.claims.save();
        }
        String name = this.plugin.getConfig().getString("kits." + id + ".name", id.toUpperCase(Locale.ROOT));
        player.sendMessage(NEXORAPvP.PREFIX + "§aТы получил набор " + name + "§a!");
        return true;
    }

    /**
     * Config format: itemId:meta:amount:enchantmentId=level,enchantmentId=level.
     * Reflection keeps compatibility with the Nukkit-MOT enchantment API variants.
     */
    private void applyEnchantments(Item item, String specification) throws ReflectiveOperationException {
        Class<?> enchantmentClass = Class.forName("cn.nukkit.item.enchantment.Enchantment");
        Method factory = null;
        for (String name : new String[]{"getEnchantment", "get"}) {
            try {
                factory = enchantmentClass.getMethod(name, int.class);
                if ((factory.getModifiers() & java.lang.reflect.Modifier.STATIC) != 0) break;
                factory = null;
            } catch (NoSuchMethodException ignored) {
                factory = null;
            }
        }
        if (factory == null) throw new NoSuchMethodException("Enchantment factory");
        List<Object> enchantments = new ArrayList<>();
        for (String part : specification.split(",")) {
            String[] pair = part.trim().split("=", 2);
            if (pair.length != 2) throw new IllegalArgumentException("bad enchantment: " + part);
            int enchantmentId = Integer.parseInt(pair[0]);
            int level = Integer.parseInt(pair[1]);
            Object enchantment = factory.invoke(null, enchantmentId);
            if (enchantment == null || level < 1) throw new IllegalArgumentException("bad enchantment level");
            Method setLevel;
            try {
                setLevel = enchantmentClass.getMethod("setLevel", int.class, boolean.class);
                setLevel.invoke(enchantment, level, false);
            } catch (NoSuchMethodException ignored) {
                setLevel = enchantmentClass.getMethod("setLevel", int.class);
                setLevel.invoke(enchantment, level);
            }
            if (level > 0) {
                try {
                    java.lang.reflect.Field field = enchantmentClass.getDeclaredField("level");
                    field.setAccessible(true);
                    field.setInt(enchantment, level);
                } catch (ReflectiveOperationException | RuntimeException ignored) {
                    // keep the level the server allowed
                }
            }
            enchantments.add(enchantment);
        }
        Object array = java.lang.reflect.Array.newInstance(enchantmentClass, enchantments.size());
        for (int i = 0; i < enchantments.size(); i++) {
            java.lang.reflect.Array.set(array, i, enchantments.get(i));
        }
        Method add = item.getClass().getMethod("addEnchantment", array.getClass());
        add.invoke(item, array);
    }

    private boolean hasAccess(Player player, String kit) {
        if (kit.equals("start") || kit.equals("daily") || player.isOp()) return true;
        Plugin donate = this.plugin.getServer().getPluginManager().getPlugin("NEXORA_Donate");
        if (donate == null || !donate.isEnabled()) return false;
        try {
            Method method = donate.getClass().getMethod("hasKit", UUID.class, String.class);
            return Boolean.TRUE.equals(method.invoke(donate, player.getUniqueId(), kit));
        } catch (ReflectiveOperationException | RuntimeException error) {
            this.plugin.getLogger().warning("Не удалось проверить доступ к киту " + kit + ": " + error.getMessage());
            return false;
        }
    }

    private long remaining(UUID playerId, String kit) {
        long until;
        try {
            until = Long.parseLong(this.claims.getString(claimPath(playerId, kit), "0"));
        } catch (NumberFormatException ignored) {
            until = 0L;
        }
        return Math.max(0L, until - System.currentTimeMillis());
    }

    private String claimPath(UUID playerId, String kit) {
        return "players." + playerId + "." + kit;
    }

    private String formatTime(long millis) {
        long seconds = (millis + 999L) / 1000L;
        long hours = seconds / 3600L;
        long minutes = (seconds % 3600L) / 60L;
        long rest = seconds % 60L;
        if (hours > 0L) return hours + "ч " + minutes + "м";
        if (minutes > 0L) return minutes + "м " + rest + "с";
        return rest + "с";
    }

    void close() {
        this.claims.save();
    }
}
