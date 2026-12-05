/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  cn.nukkit.Player
 *  cn.nukkit.command.CommandSender
 *  cn.nukkit.event.EventHandler
 *  cn.nukkit.event.Listener
 *  cn.nukkit.event.player.PlayerChatEvent
 *  cn.nukkit.event.player.PlayerJoinEvent
 *  cn.nukkit.event.player.PlayerQuitEvent
 *  cn.nukkit.item.Item
 *  cn.nukkit.math.Vector3
 *  cn.nukkit.plugin.Plugin
 *  cn.nukkit.utils.ConfigSection
 */
package ru.nexora.survival;

import cn.nukkit.Player;
import cn.nukkit.command.CommandSender;
import cn.nukkit.event.EventHandler;
import cn.nukkit.event.Listener;
import cn.nukkit.event.player.PlayerChatEvent;
import cn.nukkit.event.player.PlayerJoinEvent;
import cn.nukkit.event.player.PlayerQuitEvent;
import cn.nukkit.item.Item;
import cn.nukkit.item.enchantment.Enchantment;
import cn.nukkit.math.Vector3;
import cn.nukkit.plugin.Plugin;
import cn.nukkit.utils.ConfigSection;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import ru.nexora.survival.NEXORASurvival;
import ru.nexora.survival.Store;

final class SocialModule
implements Listener {
    private final NEXORASurvival plugin;
    private final Store kits;
    private final Store cosmetics;

    SocialModule(NEXORASurvival plugin) {
        this.plugin = plugin;
        this.kits = new Store(new File(plugin.getDataFolder(), "kits.yml"));
        this.cosmetics = new Store(new File(plugin.getDataFolder(), "cosmetics.yml"));
    }

    void flush() {
        this.kits.flush();
        this.cosmetics.flush();
    }

    String rankId(UUID id) {
        return this.plugin.rankBridge().rankId(id);
    }

    String prefix(Player player) {
        return this.plugin.rankBridge().prefix(player.getUniqueId());
    }

    int homesLimit(Player player) {
        if (NEXORASurvival.isAdmin((CommandSender)player)) {
            return 100;
        }
        return this.plugin.rankBridge().homesLimit(player.getUniqueId());
    }

    private String cosmeticColor(Player player, String key, String fallback) {
        return this.cosmetics.cfg.getString("players." + player.getUniqueId() + "." + key, fallback);
    }

    private String coloredRank(Player player) {
        String raw = this.prefix(player);
        if (raw == null || raw.isEmpty()) raw = "\u00a77Игрок";
        raw = raw.replaceAll("(?i)\\u00a7(?:[0-9a-fk-or]|x(?:\\u00a7[0-9a-f]){6})", "");
        return this.cosmeticColor(player, "rank", "\u00a7f") + raw;
    }

    private String customPrefix(Player player) {
        String value = this.cosmetics.cfg.getString("players." + player.getUniqueId() + ".custom-prefix", "");
        return value.isEmpty() ? "" : " §8[§r" + value + "§8]";
    }

    private void applyDisplay(Player player) {
        String rankTag = "\u00a78[" + this.coloredRank(player) + "\u00a78]";
        String custom = this.customPrefix(player);
        String nick = this.cosmeticColor(player, "nick", "\u00a7f") + player.getName();
        player.setDisplayName(rankTag + custom + " " + nick);
        String clanTag = this.plugin.clans().tag(player);
        player.setNameTag(rankTag + custom + (clanTag.isEmpty() ? "" : " " + clanTag) + " " + nick);
    }

    private void setCustomPrefix(Player player, String[] args) {
        if (!NEXORASurvival.isAdmin((CommandSender)player)
                && !this.plugin.rankBridge().hasPrivilegeAtLeast(player.getUniqueId(), "king")) {
            player.sendMessage(NEXORASurvival.PREFIX + "§cКоманда /prefix доступна с привилегии Король.");
            return;
        }
        if (args.length == 0) {
            player.sendMessage(NEXORASurvival.PREFIX + "§eИспользуй: §f/prefix §aКрутой");
            player.sendMessage(NEXORASurvival.PREFIX + "§7Сбросить: §f/prefix reset");
            return;
        }
        String value = String.join(" ", args).replace('&', '§').trim();
        if (value.equalsIgnoreCase("reset") || value.equalsIgnoreCase("off")) {
            this.cosmetics.cfg.remove("players." + player.getUniqueId() + ".custom-prefix");
            this.cosmetics.touch();
            this.cosmetics.flush();
            this.applyDisplay(player);
            player.sendMessage(NEXORASurvival.PREFIX + "§aТвой дополнительный префикс сброшен.");
            return;
        }
        value = value.replace("\\n", " ").replace("\\r", " ");
        String visible = value.replaceAll("(?i)§(?:[0-9a-fk-or])", "").replaceAll("§x(?:§[0-9a-f]){6}", "");
        if (visible.isBlank() || visible.length() > 16 || value.length() > 48) {
            player.sendMessage(NEXORASurvival.PREFIX + "§cПрефикс должен содержать от 1 до 16 видимых символов.");
            return;
        }
        if (value.contains("§k") || value.contains("§K")) {
            player.sendMessage(NEXORASurvival.PREFIX + "§cСкрытый текст в префиксе запрещён.");
            return;
        }
        this.cosmetics.cfg.set("players." + player.getUniqueId() + ".custom-prefix", value);
        this.cosmetics.touch();
        this.cosmetics.flush();
        this.applyDisplay(player);
        player.sendMessage(NEXORASurvival.PREFIX + "§aТвой префикс установлен: §r§8[§r" + value + "§8]");
    }

    void openCosmetics(Player player) {
        if (player != null && player.isOnline()) {
            this.cosmeticsMenu(player);
        }
    }

    private void cosmeticsMenu(Player player) {
        List<String> labels = List.of(
            "\u00a7bЦвет ника\n\u00a77Изменить отображаемое имя",
            "\u00a7bЦвет чата\n\u00a77Изменить цвет сообщений",
            "\u00a7bЦвет привилегии\n\u00a77Изменить цвет названия ранга"
        );
        NEXORASurvival.choose(player, "\u00a70КОСМЕТИКА", "\u00a77Выбери, что хочешь настроить:", labels, index -> {
            String key = switch (index) {
                case 0 -> "nick";
                case 1 -> "chat";
                default -> "rank";
            };
            this.cosmeticColorMenu(player, key);
        });
    }

    private void cosmeticColorMenu(Player player, String key) {
        String title = switch (key) {
            case "nick" -> "ЦВЕТ НИКА";
            case "chat" -> "ЦВЕТ ЧАТА";
            default -> "ЦВЕТ ПРИВИЛЕГИИ";
        };
        String[] codes = {"§0","§1","§2","§3","§4","§5","§6","§7","§8","§9","§a","§b","§c","§d","§e","§f"};
        String[] names = {"Чёрный","Тёмно-синий","Тёмно-зелёный","Тёмно-бирюзовый","Тёмно-красный","Тёмно-фиолетовый","Золотой","Серый","Тёмно-серый","Синий","Зелёный","Бирюзовый","Красный","Розовый","Жёлтый","Белый"};
        List<String> labels = new ArrayList<>();
        for (int i = 0; i < codes.length; i++) labels.add(codes[i] + names[i]);
        labels.add("§r§fСбросить цвет");
        NEXORASurvival.choose(player, "§0" + title, "§7Выбери цвет:", labels, index -> {
            String value = index == codes.length ? "§f" : codes[index];
            this.cosmetics.cfg.set("players." + player.getUniqueId() + "." + key, value);
            this.cosmetics.touch();
            this.cosmetics.flush();
            this.applyDisplay(player);
            player.sendMessage(NEXORASurvival.PREFIX + "§aНастройка сохранена.");
            this.cosmeticsMenu(player);
        });
    }

    void refreshDisplay(Player player) {
        this.applyDisplay(player);
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        boolean firstJoin;
        Player player = event.getPlayer();
        this.applyDisplay(player);
        event.setJoinMessage("\u00a78[\u00a7a+\u00a78] " + this.coloredRank(player) + this.customPrefix(player) + " " + this.cosmeticColor(player, "nick", "\u00a7f") + player.getName());
        boolean bl = firstJoin = !this.kits.cfg.exists("players." + String.valueOf(player.getUniqueId()) + ".start");
        if (firstJoin && this.plugin.getConfig().getBoolean("start-kit-on-first-join", true) && this.plugin.getConfig().exists("kits.start.items")) {
            this.plugin.getServer().getScheduler().scheduleDelayedTask((Plugin)this.plugin, () -> {
                if (!player.isOnline()) {
                    return;
                }
                this.plugin.teleports().sendToSpawn(player);
                this.giveKit(player, "start");
            }, 20);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        event.setQuitMessage("\u00a78[\u00a7c-\u00a78] " + this.coloredRank(player) + this.customPrefix(player) + " " + this.cosmeticColor(player, "nick", "\u00a7f") + player.getName());
    }

    @EventHandler(ignoreCancelled=true)
    public void onChat(PlayerChatEvent event) {
        if (!this.plugin.getConfig().getBoolean("chat.enabled", true)) {
            return;
        }
        event.setCancelled(true);
        Player player = event.getPlayer();
        String message = NEXORASurvival.clean(event.getMessage());
        if (message.isEmpty()) {
            return;
        }
        String rankTag = "\u00a78[" + this.coloredRank(player) + "\u00a78]";
        String clanTag = this.plugin.clans().tag(player);
        String nick = this.cosmeticColor(player, "nick", "\u00a7f") + player.getName();
        String line = rankTag + this.customPrefix(player) + (clanTag.isEmpty() ? "" : " " + clanTag) + " " + nick + "\u00a77: " + this.cosmeticColor(player, "chat", "\u00a7f") + message;
        this.plugin.getServer().broadcastMessage(line);
    }

    boolean handle(CommandSender sender, String cmd, String[] args) {
        switch (cmd) {
            case "cosmetics": {
                if (!(sender instanceof Player)) {
                    sender.sendMessage("\u00a7cКоманда доступна только игроку.");
                    return true;
                }
                this.cosmeticsMenu((Player)sender);
                break;
            }
            case "prefix": {
                if (!(sender instanceof Player)) {
                    sender.sendMessage("§cКоманда доступна только игроку.");
                    return true;
                }
                this.setCustomPrefix((Player)sender, args);
                break;
            }
            case "kit": {
                if (!(sender instanceof Player)) {
                    sender.sendMessage("\u00a7c\u041a\u043e\u043c\u0430\u043d\u0434\u0430 \u0434\u043e\u0441\u0442\u0443\u043f\u043d\u0430 \u0442\u043e\u043b\u044c\u043a\u043e \u0438\u0433\u0440\u043e\u043a\u0443.");
                    return true;
                }
                Player player = (Player)sender;
                this.kitCommand(player, args);
                break;
            }
            default: {
                return false;
            }
        }
        return true;
    }

    private boolean kitAllowed(Player player, String kit) {
        if (NEXORASurvival.isAdmin((CommandSender)player)) {
            return true;
        }
        return this.plugin.rankBridge().hasKit(player.getUniqueId(), kit);
    }

    private boolean kitReady(Player player, String kit) {
        int hours = this.plugin.getConfig().getInt("kits." + kit + ".cooldown-hours", 24);
        long last = this.kits.cfg.getLong("players." + String.valueOf(player.getUniqueId()) + "." + kit, 0L);
        if (last <= 0L) {
            return true;
        }
        if (hours <= 0) {
            return false;
        }
        return System.currentTimeMillis() >= last + (long)hours * 3600000L;
    }

    private String kitStatus(Player player, String kit) {
        int hours = this.plugin.getConfig().getInt("kits." + kit + ".cooldown-hours", 24);
        long last = this.kits.cfg.getLong("players." + String.valueOf(player.getUniqueId()) + "." + kit, 0L);
        if (last <= 0L) {
            return "\u00a7a\u0433\u043e\u0442\u043e\u0432";
        }
        if (hours <= 0) {
            return "\u00a77\u0443\u0436\u0435 \u043f\u043e\u043b\u0443\u0447\u0435\u043d";
        }
        long left = last + (long)hours * 3600000L - System.currentTimeMillis();
        if (left <= 0L) {
            return "\u00a7a\u0433\u043e\u0442\u043e\u0432";
        }
        long minutes = left / 60000L + 1L;
        return "\u00a7e\u0447\u0435\u0440\u0435\u0437 " + minutes / 60L + " \u0447 " + minutes % 60L + " \u043c\u0438\u043d";
    }

    private void kitCommand(Player player, String[] args) {
        ArrayList<String> names = new ArrayList<String>();
        ConfigSection all = this.plugin.getConfig().getSection("kits");
        for (String kit : all.getKeys(false)) {
            if (!this.plugin.getConfig().exists("kits." + kit + ".items") || !this.kitAllowed(player, kit)) continue;
            names.add(kit);
        }
        if (args.length > 0) {
            String kit = args[0].toLowerCase(Locale.ROOT);
            if (!names.contains(kit)) {
                player.sendMessage("\u00a76\u2726 NEXORA \u00a78\u00bb \u00a7c\u0422\u0430\u043a\u043e\u0433\u043e \u043d\u0430\u0431\u043e\u0440\u0430 \u043d\u0435\u0442 \u0438\u043b\u0438 \u043e\u043d \u0442\u0435\u0431\u0435 \u043d\u0435\u0434\u043e\u0441\u0442\u0443\u043f\u0435\u043d. \u0421\u043f\u0438\u0441\u043e\u043a: \u00a7e/kit");
                return;
            }
            this.giveKit(player, kit);
            return;
        }
        if (names.isEmpty()) {
            player.sendMessage("\u00a76\u2726 NEXORA \u00a78\u00bb \u00a77\u0422\u0435\u0431\u0435 \u043f\u043e\u043a\u0430 \u043d\u0435\u0434\u043e\u0441\u0442\u0443\u043f\u043d\u044b \u043d\u0430\u0431\u043e\u0440\u044b.");
            return;
        }
        ArrayList<String> labels = new ArrayList<String>();
        for (String kit : names) {
            labels.add("\u00a7l" + this.plugin.getConfig().getString("kits." + kit + ".name", kit) + "\n\u00a78" + this.kitStatus(player, kit));
        }
        NEXORASurvival.choose(player, "\u00a7l\u00a70\u041d\u0410\u0411\u041e\u0420\u042b", "\u00a77\u0412\u044b\u0431\u0435\u0440\u0438 \u043d\u0430\u0431\u043e\u0440:", labels, index -> this.giveKit(player, (String)names.get(index)));
    }

    private void giveKit(Player player, String kit) {
        String base = "kits." + kit;
        List<String> items = this.plugin.getConfig().getStringList(base + ".items");
        if (items.isEmpty()) {
            player.sendMessage("\u00a76\u2726 NEXORA \u00a78\u00bb \u00a7c\u041d\u0430\u0431\u043e\u0440 \u043d\u0435 \u043d\u0430\u0439\u0434\u0435\u043d.");
            return;
        }
        if (!this.kitReady(player, kit)) {
            player.sendMessage("\u00a76\u2726 NEXORA \u00a78\u00bb \u00a7c\u041d\u0430\u0431\u043e\u0440 \u043f\u043e\u043a\u0430 \u043d\u0435\u0434\u043e\u0441\u0442\u0443\u043f\u0435\u043d: " + this.kitStatus(player, kit));
            return;
        }
        for (String spec : items) {
            if (spec.startsWith("gear:")) {
                String[] gearSpec = spec.substring("gear:".length()).split(":", 2);
                String gearId = gearSpec[0].trim();
                int level = 0;
                if (gearSpec.length == 2) {
                    try {
                        level = Integer.parseInt(gearSpec[1].trim());
                    } catch (NumberFormatException ex) {
                        this.plugin.getLogger().warning("Набор " + kit + ": неверный уровень зачарования в «" + spec + "».");
                        continue;
                    }
                    if (level < 1 || level > 8) continue;
                }
                List<Item> perkItems = GearModule.createItemsById(gearId);
                if (perkItems.isEmpty()) {
                    this.plugin.getLogger().warning("Набор " + kit + ": неизвестный предмет экипировки «" + spec + "».");
                    continue;
                }
                if (level > 0) {
                    boolean armor = List.of("scout", "guard", "knight", "raider", "dragon").contains(gearId);
                    Enchantment enchantment = Enchantment.getEnchantment(armor ? Enchantment.ID_PROTECTION_ALL : Enchantment.ID_DAMAGE_ALL);
                    enchantment.setLevel(level, false);
                    for (Item perkItem : perkItems) perkItem.addEnchantment(enchantment);
                }
                for (Item perkItem : perkItems) {
                    for (Item leftover : player.getInventory().addItem(new Item[]{perkItem})) {
                        player.getLevel().dropItem((Vector3)player, leftover);
                    }
                }
                continue;
            }
            Item item = this.parseItem(spec);
            if (item == null) {
                this.plugin.getLogger().warning("Набор " + kit + ": неверный предмет «" + spec + "», ожидается id:meta:count[:protection=уровень,sharpness=уровень] или gear:id");
                continue;
            }
            for (Item leftover : player.getInventory().addItem(new Item[]{item})) {
                player.getLevel().dropItem((Vector3)player, leftover);
            }
        }
        this.kits.cfg.set("players." + String.valueOf(player.getUniqueId()) + "." + kit, (Object)System.currentTimeMillis());
        this.kits.touch();
        this.kits.flush();
        player.sendMessage("\u00a76\u2726 NEXORA \u00a78\u00bb \u00a7a\u0422\u044b \u043f\u043e\u043b\u0443\u0447\u0438\u043b \u043d\u0430\u0431\u043e\u0440 \u00a7f" + this.plugin.getConfig().getString(base + ".name", kit) + "\u00a7a.");
    }

    // Supports standard item specs, overlevel enchantments, and rank-specific gear perks.
    private Item parseItem(String spec) {
        String[] parts = spec.split(":", 4);
        if (parts.length < 3) return null;
        try {
            int id = Integer.parseInt(parts[0].trim());
            int meta = Integer.parseInt(parts[1].trim());
            int count = Integer.parseInt(parts[2].trim());
            if (id <= 0 || count <= 0 || count > 64) return null;
            Item item = Item.get(id, meta, count);
            if (parts.length == 4 && !parts[3].trim().isEmpty()) {
                for (String token : parts[3].split(",")) {
                    String[] enchant = token.trim().split("=", 2);
                    if (enchant.length != 2) return null;
                    String type = enchant[0].trim().toLowerCase(Locale.ROOT);
                    int enchantId = switch (type) {
                        case "protection" -> Enchantment.ID_PROTECTION_ALL;
                        case "sharpness" -> Enchantment.ID_DAMAGE_ALL;
                        default -> Integer.parseInt(type);
                    };
                    int level = Integer.parseInt(enchant[1].trim());
                    if (level < 1 || level > 8) return null;
                    Enchantment value = Enchantment.getEnchantment(enchantId);
                    if (value == null) return null;
                    value.setLevel(level, false);
                    item.addEnchantment(value);
                }
            }
            return item;
        } catch (NumberFormatException ex) {
            return null;
        }
    }
}

