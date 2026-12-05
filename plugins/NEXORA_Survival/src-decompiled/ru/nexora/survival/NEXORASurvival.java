/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  cn.nukkit.Player
 *  cn.nukkit.command.Command
 *  cn.nukkit.command.CommandSender
 *  cn.nukkit.event.Listener
 *  cn.nukkit.form.element.ElementButton
 *  cn.nukkit.form.handler.FormResponseHandler
 *  cn.nukkit.form.window.FormWindow
 *  cn.nukkit.form.window.FormWindowSimple
 *  cn.nukkit.plugin.Plugin
 *  cn.nukkit.plugin.PluginBase
 */
package ru.nexora.survival;

import cn.nukkit.Player;
import cn.nukkit.command.Command;
import cn.nukkit.command.CommandSender;
import cn.nukkit.event.EventHandler;
import cn.nukkit.event.Listener;
import cn.nukkit.event.player.PlayerCommandPreprocessEvent;
import cn.nukkit.form.element.ElementButton;
import cn.nukkit.form.handler.FormResponseHandler;
import cn.nukkit.form.window.FormWindow;
import cn.nukkit.form.window.FormWindowSimple;
import cn.nukkit.plugin.Plugin;
import cn.nukkit.plugin.PluginBase;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.function.IntConsumer;
import ru.nexora.survival.ClanModule;
import ru.nexora.survival.EconomyModule;
import ru.nexora.survival.GearModule;
import ru.nexora.survival.ModerationModule;
import ru.nexora.survival.RankBridge;
import ru.nexora.survival.ReportModule;
import ru.nexora.survival.ShopModule;
import ru.nexora.survival.SocialModule;
import ru.nexora.survival.TeleportModule;
import ru.nexora.survival.UtilityModule;

public final class NEXORASurvival
extends PluginBase implements Listener {
    static final String PREFIX = "\u00a76\u2726 NEXORA \u00a78\u00bb ";
    private static final long MAX_AMOUNT = 1000000000L;
    private EconomyModule economy;
    private TeleportModule teleports;
    private SocialModule social;
    private GearModule gear;
    private ShopModule shop;
    private ClanModule clans;
    private ReportModule reports;
    private ModerationModule moderation;
    private RankBridge rankBridge;
    private UtilityModule utilities;
    private SpecModule spec;
    private KitModule kits;

    public void onEnable() {
        if (!this.getDataFolder().exists() && !this.getDataFolder().mkdirs()) {
            this.getLogger().error("\u041d\u0435 \u0443\u0434\u0430\u043b\u043e\u0441\u044c \u0441\u043e\u0437\u0434\u0430\u0442\u044c \u043f\u0430\u043f\u043a\u0443 NEXORA_Survival.");
            this.getServer().getPluginManager().disablePlugin((Plugin)this);
            return;
        }
        this.saveDefaultConfig();
        this.ensureDonateKits();
        this.rankBridge = new RankBridge(this);
        this.economy = new EconomyModule(this);
        this.teleports = new TeleportModule(this);
        this.social = new SocialModule(this);
        this.gear = new GearModule(this);
        this.shop = new ShopModule(this);
        this.clans = new ClanModule(this);
        this.reports = new ReportModule(this);
        this.moderation = new ModerationModule(this);
        this.utilities = new UtilityModule(this);
        this.spec = new SpecModule(this);
        this.kits = new KitModule(this);
        this.rankBridge.migrateLegacy();
        this.getServer().getPluginManager().registerEvents(this, (Plugin)this);
        for (Listener listener : new Listener[]{this.economy, this.teleports, this.social, this.gear, this.clans, this.moderation, this.utilities, this.spec}) {
            this.getServer().getPluginManager().registerEvents(listener, (Plugin)this);
        }
        this.getServer().getScheduler().scheduleRepeatingTask((Plugin)this, this::flushAll, 1200);
        this.getLogger().info("NEXORA_Survival \u0432\u043a\u043b\u044e\u0447\u0451\u043d: \u044d\u043a\u043e\u043d\u043e\u043c\u0438\u043a\u0430, \u0442\u0435\u043b\u0435\u043f\u043e\u0440\u0442\u044b, \u043a\u043b\u0430\u043d\u044b, \u0447\u0430\u0442, \u043a\u0438\u0442\u044b \u0438 \u0430\u0440\u0441\u0435\u043d\u0430\u043b. \u0420\u0430\u043d\u0433\u0438 \u043f\u043e\u0434\u043a\u043b\u044e\u0447\u0435\u043d\u044b \u0438\u0437 \u043e\u0442\u0434\u0435\u043b\u044c\u043d\u044b\u0445 \u043f\u043b\u0430\u0433\u0438\u043d\u043e\u0432.");
    }

    private void ensureDonateKits() {
        String[] ids = {"creator", "magister", "griefer", "phoenix", "king", "creative", "premium", "vip"};
        String[] names = {"Набор Создателя", "Набор Магистра", "Набор Грифера", "Набор Феникса", "Набор Короля", "Набор Креатива", "Набор Премиум", "Набор ВИП"};
        String[] weapons = {"arcane_staff", "war_axe", "diamond_edge", "hunter_bow", "iron_fang", "gold_dagger", "stone_cleaver", "rust_blade"};
        String[] armorSets = {"dragon", "raider", "knight", "knight", "guard", "guard", "scout", "scout"};
        for (int i = 0; i < ids.length; i++) {
            String path = "kits.kit_" + ids[i];
            int level = 8 - i;
            List<String> items = new java.util.ArrayList<>(this.getConfig().getStringList(path + ".items"));
            if (items.isEmpty()) {
                items = new java.util.ArrayList<>(List.of(
                    "306:0:1:protection=" + level,
                    "307:0:1:protection=" + level,
                    "308:0:1:protection=" + level,
                    "309:0:1:protection=" + level,
                    "267:0:1:sharpness=" + level,
                    "261:0:1", "262:0:32", "364:0:24", "5:0:48", "4:0:48", "50:0:16"
                ));
            }
            String weapon = "gear:" + weapons[i] + ":" + level;
            String armor = "gear:" + armorSets[i] + ":" + level;
            if (!items.contains(weapon)) items.add(weapon);
            if (!items.contains(armor)) items.add(armor);
            this.getConfig().set(path + ".name", names[i]);
            this.getConfig().set(path + ".cooldown-hours", 48);
            this.getConfig().set(path + ".items", items);
        }
        // Keep the original VIP kit contents while migrating to the new privilege IDs.
        List<String> vipItems = new java.util.ArrayList<>(this.getConfig().getStringList("kits.kit_vip.items"));
        for (String legacyItem : List.of("298:0:1", "299:0:1", "300:0:1", "301:0:1", "272:0:1")) {
            if (!vipItems.contains(legacyItem)) {
                vipItems.add(legacyItem);
            }
        }
        this.getConfig().set("kits.kit_vip.items", vipItems);
        this.saveConfig();
    }

    public void onDisable() {
        if (this.shop != null) {
            this.shop.shutdown();
        }
        if (this.spec != null) this.spec.shutdown();
        this.flushAll();
    }

    private void flushAll() {
        if (this.economy != null) {
            this.economy.flush();
        }
        if (this.teleports != null) {
            this.teleports.flush();
        }
        if (this.social != null) {
            this.social.flush();
        }
        if (this.clans != null) {
            this.clans.flush();
        }
        if (this.reports != null) {
            this.reports.flush();
        }
        if (this.moderation != null) {
            this.moderation.flush();
        }
        if (this.utilities != null) {
            this.utilities.flush();
        }
    }

    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String name = command.getName().toLowerCase(Locale.ROOT);
        if (name.equals("ec") || name.equals("enderchest")) {
            if (!(sender instanceof Player player)) {
                sender.sendMessage("§cКоманда доступна только игроку.");
                return true;
            }
            this.openEnderChest(player);
            return true;
        }
        if (name.equals("cosmetics") || name.equals("cosmetic")) {
            if (!(sender instanceof Player player)) {
                sender.sendMessage("§cКоманда доступна только игроку.");
                return true;
            }
            this.social.openCosmetics(player);
            return true;
        }
        return this.kits.handle(sender, name, args) || this.spec.handle(sender, name, args) || this.economy.handle(sender, name, args) || this.teleports.handle(sender, name, args) || this.social.handle(sender, name, args) || this.clans.handle(sender, name, args) || this.reports.handle(sender, name, args) || this.moderation.handle(sender, name, args) || this.utilities.handle(sender, name, args) || this.shop.handle(sender, name, args) || this.gear.handle(sender, name, args);
    }

    @EventHandler
    public void onEnderChestCommand(PlayerCommandPreprocessEvent event) {
        String message = event.getMessage();
        if (message == null || message.isBlank()) {
            return;
        }
        String[] parts = message.trim().split("\\s+", 2);
        String label = parts[0].toLowerCase(Locale.ROOT);
        if (label.equals("/cosmetics") || label.equals("/cosmetic")) {
            event.setCancelled(true);
            Player player = event.getPlayer();
            this.getServer().getScheduler().scheduleDelayedTask(this, () -> {
                if (player.isOnline() && this.social != null) {
                    this.social.openCosmetics(player);
                }
            }, 2);
            return;
        }
        if (!label.equals("/ec") && !label.equals("/enderchest")) {
            return;
        }
        event.setCancelled(true);
        this.openEnderChest(event.getPlayer());
    }

    private final java.util.Map<UUID, int[]> enderSpots = new java.util.HashMap<>();

    private void openEnderChest(Player player) {
        if (player == null || !player.isOnline()) return;
        this.getServer().getScheduler().scheduleDelayedTask(this, () -> {
            if (!player.isOnline()) return;
            try {
                cn.nukkit.inventory.Inventory inventory = player.getEnderChestInventory();
                if (player.getWindowId(inventory) > 0) player.removeWindow(inventory);
                cn.nukkit.level.Level level = player.getLevel();
                removeEnderSpot(player.getUniqueId(), level);

                int x = player.getFloorX();
                int z = player.getFloorZ();
                cn.nukkit.math.Vector3 spot = null;
                for (int up = 3; up <= 7 && spot == null; up++) {
                    int y = player.getFloorY() + up;
                    if (y > 250) break;
                    cn.nukkit.math.Vector3 candidate = new cn.nukkit.math.Vector3(x, y, z);
                    if (level.getBlock(candidate).getId() == cn.nukkit.block.BlockID.AIR) spot = candidate;
                }
                for (int down = 2; down <= 4 && spot == null; down++) {
                    int y = player.getFloorY() - down;
                    if (y < -60) break;
                    cn.nukkit.math.Vector3 candidate = new cn.nukkit.math.Vector3(x, y, z);
                    if (level.getBlock(candidate).getId() == cn.nukkit.block.BlockID.AIR) spot = candidate;
                }
                if (spot == null) {
                    player.sendMessage(PREFIX + "§cЗдесь нет места для сундука Края. Отойди на открытое место.");
                    return;
                }
                level.setBlock(spot, new cn.nukkit.block.BlockEnderChest(), true, false);
                enderSpots.put(player.getUniqueId(), new int[]{spot.getFloorX(), spot.getFloorY(), spot.getFloorZ()});
                cn.nukkit.math.Vector3 openAt = spot;
                this.getServer().getScheduler().scheduleDelayedTask(this, () -> {
                    if (!player.isOnline()) {
                        removeEnderSpot(player.getUniqueId(), level);
                        return;
                    }
                    if (level.getBlock(openAt) instanceof cn.nukkit.block.BlockEnderChest chest) {
                        player.setViewingEnderChest(chest);
                    }
                    int windowId = player.addWindow(inventory);
                    if (windowId < 0) {
                        removeEnderSpot(player.getUniqueId(), level);
                        player.sendMessage(PREFIX + "§cНе удалось открыть эндер-сундук. Закрой открытое окно и повтори /ec.");
                        return;
                    }
                    player.sendMessage(PREFIX + "§aЭндер-сундук открыт.");
                }, 4);
            } catch (RuntimeException error) {
                this.getLogger().warning("/ec не открылся у " + player.getName() + ": " + error);
                player.sendMessage(PREFIX + "§cНе удалось открыть эндер-сундук. Попробуй ещё раз.");
            }
        }, 2);
    }

    private void removeEnderSpot(UUID id, cn.nukkit.level.Level level) {
        int[] spot = enderSpots.remove(id);
        if (spot == null || level == null) return;
        cn.nukkit.math.Vector3 where = new cn.nukkit.math.Vector3(spot[0], spot[1], spot[2]);
        if (level.getBlock(where).getId() == cn.nukkit.block.BlockID.ENDER_CHEST) {
            level.setBlock(where, cn.nukkit.block.Block.get(cn.nukkit.block.BlockID.AIR), true, false);
        }
    }

    @EventHandler
    public void onEnderChestClose(cn.nukkit.event.inventory.InventoryCloseEvent event) {
        if (!(event.getInventory() instanceof cn.nukkit.inventory.PlayerEnderChestInventory)) return;
        Player player = event.getPlayer();
        cn.nukkit.level.Level level = player.getLevel();
        this.getServer().getScheduler().scheduleDelayedTask(this,
                () -> removeEnderSpot(player.getUniqueId(), level), 3);
    }

    public long getBalance(UUID id) {
        return this.economy.balance(id);
    }

    public void deposit(UUID id, long amount) {
        this.economy.deposit(id, amount);
    }

    EconomyModule economy() {
        return this.economy;
    }

    TeleportModule teleports() {
        return this.teleports;
    }

    SocialModule social() {
        return this.social;
    }

    RankBridge rankBridge() {
        return this.rankBridge;
    }

    ClanModule clans() {
        return this.clans;
    }

    public void refreshRankDisplay(Player player) {
        if (player != null && this.social != null && this.clans != null) {
            this.social.refreshDisplay(player);
        }
    }

    static boolean isAdmin(CommandSender sender) {
        return sender.isOp() || sender.hasPermission("nexora.survival.admin");
    }

    static String clean(String text) {
        if (text == null) {
            return "";
        }
        return text.replace("\u00a7", "").replaceAll("\\p{Cntrl}", "").trim();
    }

    static long parseAmount(String text, boolean allowZero) {
        try {
            long value = Long.parseLong(text.trim());
            if (value < 0L || value > 1000000000L || value == 0L && !allowZero) {
                return -1L;
            }
            return value;
        }
        catch (NumberFormatException ex) {
            return -1L;
        }
    }

    static void choose(Player player, String title, String body, List<String> labels, IntConsumer onPick) {
        FormWindowSimple form = new FormWindowSimple(title, body);
        for (String label : labels) {
            form.addButton(new ElementButton(label));
        }
        form.addHandler(FormResponseHandler.withoutPlayer(ignored -> {
            if (form.wasClosed()) {
                return;
            }
            int index = form.getResponse().getClickedButtonId();
            if (index >= 0 && index < labels.size()) {
                onPick.accept(index);
            }
        }));
        player.showFormWindow((FormWindow)form);
    }
}

