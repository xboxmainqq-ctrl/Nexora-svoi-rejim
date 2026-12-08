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
import cn.nukkit.Server;
import cn.nukkit.command.Command;
import cn.nukkit.command.CommandSender;
import cn.nukkit.event.Listener;
import cn.nukkit.form.element.ElementButton;
import cn.nukkit.form.handler.FormResponseHandler;
import cn.nukkit.form.window.FormWindow;
import cn.nukkit.form.window.FormWindowSimple;
import cn.nukkit.plugin.Plugin;
import cn.nukkit.plugin.PluginBase;
import java.util.List;
import java.lang.reflect.Method;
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

public final class NEXORASurvival
extends PluginBase {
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
    private KitModule kits;
    private UtilityModule utilities;
    private WinterModule winter;

    public void onEnable() {
        if (!this.getDataFolder().exists() && !this.getDataFolder().mkdirs()) {
            this.getLogger().error("\u041d\u0435 \u0443\u0434\u0430\u043b\u043e\u0441\u044c \u0441\u043e\u0437\u0434\u0430\u0442\u044c \u043f\u0430\u043f\u043a\u0443 NEXORA_Survival.");
            this.getServer().getPluginManager().disablePlugin((Plugin)this);
            return;
        }
        this.saveDefaultConfig();
        // Donate kits intentionally use over-level enchantments (Protection VII/VIII, Sharpness VII/VIII).
        // Nukkit-MOT's safety flag otherwise silently clamps every enchantment to vanilla maximums.
        this.getServer().forcedSafetyEnchant = false;
        this.ensureDonateKit();
        this.ensureSellPrices();
        this.rankBridge = new RankBridge(this);
        this.kits = new KitModule(this);
        this.economy = new EconomyModule(this);
        this.teleports = new TeleportModule(this);
        this.social = new SocialModule(this);
        this.gear = new GearModule(this);
        this.shop = new ShopModule(this);
        this.clans = new ClanModule(this);
        this.reports = new ReportModule(this);
        this.moderation = new ModerationModule(this);
        this.utilities = new UtilityModule(this);
        this.winter = new WinterModule(this);
        this.rankBridge.migrateLegacy();
        for (Listener listener : new Listener[]{this.economy, this.teleports, this.social, this.gear, this.clans, this.moderation, this.utilities, this.winter}) {
            this.getServer().getPluginManager().registerEvents(listener, (Plugin)this);
        }
        this.getServer().getScheduler().scheduleRepeatingTask((Plugin)this, this::flushAll, 1200);
        this.getLogger().info("NEXORA_Survival \u0432\u043a\u043b\u044e\u0447\u0451\u043d: \u044d\u043a\u043e\u043d\u043e\u043c\u0438\u043a\u0430, \u0442\u0435\u043b\u0435\u043f\u043e\u0440\u0442\u044b, \u043a\u043b\u0430\u043d\u044b, \u0447\u0430\u0442, \u043a\u0438\u0442\u044b \u0438 \u0430\u0440\u0441\u0435\u043d\u0430\u043b. \u0420\u0430\u043d\u0433\u0438 \u043f\u043e\u0434\u043a\u043b\u044e\u0447\u0435\u043d\u044b \u0438\u0437 \u043e\u0442\u0434\u0435\u043b\u044c\u043d\u044b\u0445 \u043f\u043b\u0430\u0433\u0438\u043d\u043e\u0432.");
    }

    /**
     * Version 3: increase the version-2 sell prices by 2.5x once. The seller follows these caps,
     * and the shop recalculates its minimum markup from the updated values.
     */
    private void ensureSellPrices() {
        if (this.getConfig().getInt("economy.sell-prices-version", 1) >= 3) {
            return;
        }
        int[][] prices = {
            {263, 4}, {265, 12}, {266, 16}, {264, 100}, {388, 60}, {331, 2}, {296, 3}, {391, 3},
            {392, 3}, {338, 3}, {287, 4}, {289, 6}, {352, 2}, {260, 4}, {297, 6}, {320, 10},
            {363, 4}, {364, 12}, {349, 4}, {350, 8}, {393, 6}, {400, 14}, {1, 2}, {4, 2},
            {5, 2}, {12, 2}, {13, 2}, {17, 4}, {45, 8}, {49, 16}, {82, 4}, {87, 2},
            {121, 8}, {295, 3}, {360, 3}, {361, 2}, {362, 2}, {86, 9}, {103, 12}, {288, 4},
            {334, 6}, {341, 8}, {367, 2}, {375, 6}
        };
        for (int[] price : prices) {
            this.getConfig().set("economy.sell-prices." + price[0] + ".price", (int) Math.round(price[1] * 2.5d));
        }
        this.getConfig().set("economy.sell-prices-version", 3);
        this.saveConfig();
        this.getLogger().info("Цены скупки повышены в 2,5 раза (версия 3).");
    }

    private void ensureDonateKit() {
        // Keep stable internal kit IDs, but always refresh the player-facing names.
        String[] ids = {"nova", "pulse", "vortex", "eclipse", "astral", "phantom", "sovereign", "infinity"};
        String[] names = {
            "§aВИП §8| §fPvP", "§bПРЕМИУМ §8| §fPvP", "§dКРЕАТИВ §8| §fPvP",
            "§6КОРОЛЬ §8| §fPvP", "§cФЕНИКС §8| §fPvP", "§4ГРИФЕР §8| §fPvP",
            "§5МАГИСТР §8| §fPvP", "§eСОЗДАТЕЛЬ §8| §fPvP"
        };
        boolean changed = false;
        for (int i = 0; i < ids.length; i++) {
            String path = "kits." + ids[i] + ".name";
            if (!names[i].equals(getConfig().getString(path, ""))) {
                getConfig().set(path, names[i]);
                changed = true;
            }
        }
        if (changed) {
            saveConfig();
            getLogger().info("Названия донат-китов обновлены под новые привилегии.");
        }
    }

    public void onDisable() {
        if (this.shop != null) {
            this.shop.shutdown();
        }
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
        if (this.winter != null) {
            this.winter.flush();
        }
    }

    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String name = command.getName().toLowerCase(Locale.ROOT);
        if (sender instanceof Player player && !isAdmin(sender)
                && !this.rankBridge.hasCommand(player.getUniqueId(), name)
                && !(name.equals("fly") && player.hasPermission("nexora.survival.fly"))
                && !name.equals("rtp") && !name.equals("vrtp") && !name.equals("music") && !name.equals("snow")
                && !name.equals("god") && !name.equals("v") && !name.equals("vanish")) {
            player.sendMessage(PREFIX + "§cЭта команда недоступна для твоей привилегии.");
            return true;
        }
        return this.winter.handle(sender, name, args) || this.economy.handle(sender, name, args) || this.teleports.handle(sender, name, args) || this.social.handle(sender, name, args) || this.clans.handle(sender, name, args) || this.reports.handle(sender, name, args) || this.moderation.handle(sender, name, args) || this.utilities.handle(sender, name, args) || this.shop.handle(sender, name, args) || this.gear.handle(sender, name, args) || this.kits.handle(sender, name, args);
    }

    /** API for NEXORA_Cases: grants a kit without rank/cooldown restrictions. */
    public boolean giveCaseKit(Player player, String id) {
        return player != null && this.kits != null && this.kits.giveFromCase(player, id);
    }

    public long getBalance(UUID id) {
        return this.economy.balance(id);
    }

    public void deposit(UUID id, long amount) {
        this.economy.deposit(id, amount);
    }

    /** Idempotent payout API for NEXORA plugins. */
    public boolean depositOnce(UUID id, String transactionId, long amount) {
        return this.economy.depositOnce(id, transactionId, amount);
    }

    public boolean withdraw(UUID id, long amount) {
        return this.economy.withdraw(id, amount);
    }

    /** Opens the existing Survival shop directly for NEXORA_Menus without dispatching a chat command. */
    public boolean menuOpenShop(Player player) {
        return player != null && this.shop != null && this.shop.handle(player, "shop", new String[0]);
    }

    // ---- API for NEXORA_Menus. It is called by reflection, so keep these names and signatures. ----

    public List<java.util.Map<String, Object>> menuKits(Player player) {
        return this.kits.menuRows(player);
    }

    public List<cn.nukkit.item.Item> menuKitItems(String id) {
        return this.kits.menuItems(id);
    }

    public boolean menuClaimKit(Player player, String id) {
        return this.kits.claim(player, id, false);
    }

    public List<String> menuHomes(Player player) {
        return this.teleports.homeNames(player);
    }

    public int menuHomesLimit(Player player) {
        return this.social.homesLimit(player);
    }

    public List<String> menuWarps() {
        return this.teleports.warpNames();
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

    KitModule kits() {
        return this.kits;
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
        if (sender.isOp() || sender.hasPermission("nexora.survival.admin")) {
            return true;
        }
        if (!(sender instanceof Player player)) {
            return false;
        }
        Plugin donate = player.getServer().getPluginManager().getPlugin("NEXORA_Donate");
        if (donate == null || !donate.isEnabled()) {
            return false;
        }
        try {
            Method method = donate.getClass().getMethod("hasPermission", UUID.class, String.class);
            Object allowed = method.invoke(donate, player.getUniqueId(), "nexora.survival.admin");
            return Boolean.TRUE.equals(allowed);
        } catch (ReflectiveOperationException ignored) {
            return false;
        }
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

