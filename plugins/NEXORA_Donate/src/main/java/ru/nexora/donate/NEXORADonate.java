package ru.nexora.donate;

import cn.nukkit.Player;
import cn.nukkit.command.Command;
import cn.nukkit.command.CommandSender;
import cn.nukkit.form.element.ElementButton;
import cn.nukkit.form.handler.FormResponseHandler;
import cn.nukkit.form.window.FormWindow;
import cn.nukkit.form.window.FormWindowSimple;
import cn.nukkit.plugin.Plugin;
import cn.nukkit.plugin.PluginBase;
import cn.nukkit.utils.Config;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/** Lightweight donation-rank catalogue for Nukkit-MOT. */
public final class NEXORADonate extends PluginBase {
    private Config ranks;
    private NexCoinsModule nexCoins;

    @Override
    public void onEnable() {
        if (!getDataFolder().exists()) getDataFolder().mkdirs();
        File configFile = new File(getDataFolder(), "config.yml");
        if (!configFile.exists()) {
            saveDefaultConfig();
        } else {
            Config installed = new Config(configFile, Config.YAML);
            if (installed.getInt("config-version", 0) < 2) {
                File backup = new File(getDataFolder(), "config.yml.old");
                try {
                    Files.copy(configFile.toPath(), backup.toPath(), StandardCopyOption.REPLACE_EXISTING);
                } catch (IOException exception) {
                    getLogger().warning("Не удалось сохранить старый config.yml: " + exception.getMessage());
                }
                saveResource("config.yml", true);
                getLogger().info("Старая конфигурация привилегий обновлена. Резервная копия: config.yml.old");
            }
        }
        ensureRankDefaults();
        ranks = new Config(new File(getDataFolder(), "ranks.yml"), Config.YAML);
        migrateLegacyRanks();
        nexCoins = new NexCoinsModule(this);
        getServer().getPluginManager().registerEvents(nexCoins, this);
        getLogger().info("NEXORA Donate 2.3 loaded with NEXCoins wallet.");
    }

    /**
     * Merge required rank entries into an already-installed config.
     * Older servers may have config-version 2 while still carrying legacy rank IDs.
     * Fill only missing keys so server owners keep their custom descriptions and prices.
     */
    private void ensureRankDefaults() {
        String[] ids = {"creator", "magister", "griefer", "phoenix", "king", "creative", "premium", "vip"};
        String[] labels = {
            "§8[§c§lСоздатель§8]", "§8[§6§lМагистр§8]", "§8[§4§lГрифер§8]", "§8[§d§lФеникс§8]",
            "§8[§e§lКороль§8]", "§8[§b§lКреатив§8]", "§8[§a§lПремиум§8]", "§8[§7§lВИП§8]"
        };
        int[] homes = {16, 12, 10, 8, 7, 6, 5, 4};
        String[][] legacy = {
            {"infinity", "nexorion"}, {"sovereign", "eclyra"}, {"phantom", "solvex"},
            {"astral", "nymeris"}, {"eclipse", "kryon"}, {"vortex", "veloria"},
            {"pulse", "zyreth"}, {"nova", "aurvex"}
        };
        boolean changed = false;
        for (int i = 0; i < ids.length; i++) {
            String target = "privileges." + ids[i];
            String source = "";
            if (!getConfig().exists(target + ".label")) {
                for (String oldId : legacy[i]) {
                    if (getConfig().exists("privileges." + oldId + ".label")) {
                        source = "privileges." + oldId;
                        break;
                    }
                }
            }
            if (!source.isEmpty()) {
                for (String key : new String[]{"homes", "kits", "short", "price", "description", "benefits"}) {
                    if (getConfig().exists(source + "." + key) && !getConfig().exists(target + "." + key)) {
                        Object value = switch (key) {
                            case "homes" -> getConfig().getInt(source + "." + key);
                            case "kits", "benefits" -> getConfig().getStringList(source + "." + key);
                            default -> getConfig().getString(source + "." + key, "");
                        };
                        getConfig().set(target + "." + key, value);
                        changed = true;
                    }
                }
            }
            String currentLabel = getConfig().getString(target + ".label", "");
            if (currentLabel.isEmpty() || currentLabel.matches("(?i).*\\b(nova|pulse|vortex|eclipse|astral|phantom|sovereign|infinity)\\b.*")) {
                getConfig().set(target + ".label", labels[i]);
                changed = true;
            }
            if (!getConfig().exists(target + ".homes")) {
                getConfig().set(target + ".homes", homes[i]);
                changed = true;
            }
            if (!getConfig().exists(target + ".kits")) {
                getConfig().set(target + ".kits", List.of("start", "daily", "kit_" + ids[i]));
                changed = true;
            }
            // Higher ranks inherit every lower-rank PvP kit.
            List<String> rankKits = new ArrayList<>();
            rankKits.add("start");
            rankKits.add("daily");
            for (int lower = ids.length - 1; lower >= i; lower--) {
                rankKits.add("kit_" + ids[lower]);
            }
            if (!getConfig().getStringList(target + ".kits").equals(rankKits)) {
                getConfig().set(target + ".kits", rankKits);
                changed = true;
            }
        }
        for (String oldId : new String[]{"nova", "pulse", "vortex", "eclipse", "astral", "phantom", "sovereign", "infinity", "aurvex", "zyreth", "veloria", "kryon", "nymeris", "solvex", "eclyra", "nexorion"}) {
            if (getConfig().exists("privileges." + oldId)) {
                getConfig().remove("privileges." + oldId);
                changed = true;
            }
        }
        List<String> order = List.of("vip", "premium", "creative", "king", "phoenix", "griefer", "magister", "creator");
        if (!getConfig().getStringList("display-order").equals(order)) {
            getConfig().set("display-order", order);
            changed = true;
        }
        if (getConfig().getInt("config-version", 0) < 7) {
            getConfig().set("config-version", 7);
            changed = true;
        }
        if (changed) {
            saveConfig();
            getLogger().info("Донат-привилегии переведены на новую линейку NEXORA.");
        }
    }

    private void migrateLegacyRanks() {
        var players = ranks.getSection("players");
        boolean changed = false;
        for (String uuid : players.getKeys(false)) {
            String old = players.getString(uuid, "").toLowerCase(Locale.ROOT);
            String current = switch (old) {
                case "nova", "aurvex" -> "vip";
                case "pulse", "zyreth" -> "premium";
                case "vortex", "veloria" -> "creative";
                case "eclipse", "kryon" -> "king";
                case "astral", "nymeris" -> "phoenix";
                case "phantom", "solvex", "elite" -> "griefer";
                case "sovereign", "eclyra" -> "magister";
                case "infinity", "nexorion", "legend" -> "creator";
                default -> old;
            };
            if (!current.equals(old)) {
                ranks.set("players." + uuid, current);
                changed = true;
            }
        }
        if (changed) {
            ranks.save();
            getLogger().info("Старые назначения донат-рангов перенесены на новую линейку.");
        }
    }

    @Override
    public void onDisable() {
        if (ranks != null) ranks.save();
        if (nexCoins != null) nexCoins.flush();
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String commandName = command.getName().toLowerCase(Locale.ROOT);
        if (commandName.equals("nexcoins") || commandName.equals("nexcoin")) {
            return nexCoins != null && nexCoins.handle(sender, commandName, args);
        }
        if (command.getName().equalsIgnoreCase("donate")) {
            if (!(sender instanceof Player player)) {
                sender.sendMessage("Команда доступна только игроку.");
                return true;
            }
            openCatalog(player);
            return true;
        }
        if (!command.getName().equalsIgnoreCase("donaterank")) return false;
        if (!sender.isOp() && !sender.hasPermission("nexora.donate.manage")) {
            sender.sendMessage("§cНедостаточно прав.");
            return true;
        }
        if (args.length < 2) {
            sender.sendMessage("§e/donaterank <игрок> <creator|magister|griefer|phoenix|king|creative|premium|vip|remove>");
            return true;
        }
        Player target = getServer().getPlayer(args[0]);
        if (target == null) {
            sender.sendMessage("§cИгрок должен быть онлайн.");
            return true;
        }
        String rank = args[1].toLowerCase(Locale.ROOT);
        if (rank.equals("remove") || rank.equals("none")) {
            removeRank(target.getUniqueId());
            sender.sendMessage("§aПривилегия снята с " + target.getName() + ".");
            target.sendMessage("§7Твоя донат-привилегия снята.");
            return true;
        }
        if (!getConfig().exists("privileges." + rank + ".label")) {
            sender.sendMessage("§cНеизвестный ранг. Используй /donaterank для подсказки.");
            return true;
        }
        setRank(target.getUniqueId(), rank);
        String display = getConfig().getString("privileges." + rank + ".label", rank);
        sender.sendMessage("§aВыдана привилегия " + display + " §aигроку " + target.getName() + ".");
        target.sendMessage("§aТебе выдана привилегия " + display + "§a.");
        return true;
    }

    private List<String> privilegeIds() {
        List<String> ids = new ArrayList<>();
        for (String id : getConfig().getStringList("display-order")) {
            if (getConfig().exists("privileges." + id + ".label")) ids.add(id);
        }
        return ids;
    }

    private void openCatalog(Player player) {
        List<String> ids = privilegeIds();
        if (ids.isEmpty()) {
            player.sendMessage("§cКаталог привилегий пока пуст.");
            return;
        }
        FormWindowSimple form = new FormWindowSimple(
            getConfig().getString("title", "§l§0NEXORA"),
            getConfig().getString("subtitle", "§7Выбери привилегию")
        );
        for (String id : ids) {
            String path = "privileges." + id;
            String name = getConfig().getString(path + ".label", id);
            String shortInfo = getConfig().getString(path + ".short", "");
            form.addButton(new ElementButton(name + (shortInfo.isEmpty() ? "" : "\n§7" + shortInfo)));
        }
        form.addButton(new ElementButton("§cЗакрыть"));
        form.addHandler(FormResponseHandler.withoutPlayer(ignored -> {
            if (form.wasClosed() || !player.isOnline()) return;
            int selected = form.getResponse().getClickedButtonId();
            if (selected >= 0 && selected < ids.size()) openDetails(player, ids.get(selected));
        }));
        player.showFormWindow((FormWindow) form);
    }

    private void openDetails(Player player, String id) {
        String path = "privileges." + id;
        if (!getConfig().exists(path + ".label")) {
            openCatalog(player);
            return;
        }
        StringBuilder text = new StringBuilder();
        text.append(getConfig().getString(path + ".description", "§7Описание скоро появится.")).append("\n\n");
        text.append("§l§fВОЗМОЖНОСТИ\n");
        for (String benefit : getConfig().getStringList(path + ".benefits")) text.append(benefit).append("\n");
        text.append("\n§l§fСТОИМОСТЬ\n").append(getConfig().getString(path + ".price", "§eСкоро на сайте"));
        if (!getConfig().getBoolean("purchase-enabled", false)) {
            text.append("\n\n§8Покупка появится после запуска сайта NEXORA.");
        }
        FormWindowSimple form = new FormWindowSimple(
            getConfig().getString(path + ".label", id),
            text.toString()
        );
        form.addButton(new ElementButton("§aНазад к привилегиям"));
        form.addButton(new ElementButton("§cЗакрыть"));
        form.addHandler(FormResponseHandler.withoutPlayer(ignored -> {
            if (form.wasClosed() || !player.isOnline()) return;
            if (form.getResponse().getClickedButtonId() == 0) openCatalog(player);
        }));
        player.showFormWindow((FormWindow) form);
    }

    /** Public API used by NEXORA_DonShop and NEXORA_Cases. */
    public long getNexCoins(UUID uuid) { return nexCoins == null ? 0L : nexCoins.balance(uuid); }
    public boolean addNexCoins(UUID uuid, long amount) { return nexCoins != null && nexCoins.deposit(uuid, amount); }
    public boolean takeNexCoins(UUID uuid, long amount) { return nexCoins != null && nexCoins.withdraw(uuid, amount); }

    public String getRankId(UUID uuid) {
        String rank = ranks.getString("players." + uuid, "").toLowerCase(Locale.ROOT);
        return getConfig().exists("privileges." + rank + ".label") ? rank : "";
    }

    public void setRank(UUID uuid, String rank) {
        ranks.set("players." + uuid, rank.toLowerCase(Locale.ROOT));
        ranks.save();
        refreshOnlinePlayer(uuid);
    }

    public void removeRank(UUID uuid) {
        ranks.remove("players." + uuid);
        ranks.save();
        refreshOnlinePlayer(uuid);
    }

    private void refreshOnlinePlayer(UUID uuid) {
        Player player = getServer().getPlayer(uuid).orElse(null);
        Plugin survival = getServer().getPluginManager().getPlugin("NEXORA_Survival");
        if (player == null || survival == null || !survival.isEnabled()) return;
        try {
            survival.getClass().getMethod("refreshRankDisplay", Player.class).invoke(survival, player);
        } catch (ReflectiveOperationException exception) {
            getLogger().warning("Не удалось обновить отображение ранга: " + exception.getMessage());
        }
    }

    /**
     * API for NEXORA_Cases: grants a rank only when it is higher than the player's current rank.
     * Legacy case IDs are mapped to the current NEXORA rank ladder.
     */
    public boolean grantRankIfHigher(UUID uuid, String requestedRank) {
        if (uuid == null || requestedRank == null) return false;
        String target = switch (requestedRank.toLowerCase(Locale.ROOT)) {
            case "nova", "aurvex" -> "vip";
            case "pulse", "zyreth" -> "premium";
            case "vortex", "veloria" -> "creative";
            case "eclipse", "kryon" -> "king";
            case "astral", "nymeris" -> "phoenix";
            case "phantom", "solvex", "elite" -> "griefer";
            case "sovereign", "eclyra" -> "magister";
            case "infinity", "nexorion", "legend" -> "creator";
            default -> requestedRank.toLowerCase(Locale.ROOT);
        };
        List<String> order = List.of("vip", "premium", "creative", "king", "phoenix", "griefer", "magister", "creator");
        int targetLevel = order.indexOf(target);
        if (targetLevel < 0 || !getConfig().exists("privileges." + target + ".label")) return false;
        String current = getRankId(uuid);
        int currentLevel = order.indexOf(current);
        if (currentLevel >= targetLevel) return false;
        setRank(uuid, target);
        return true;
    }

    public String getPrefix(UUID uuid) {
        String rank = getRankId(uuid);
        if (rank.isEmpty()) return "";
        String label = getConfig().getString("privileges." + rank + ".label", "");
        String color = ranks.getString("cosmetics." + uuid + ".color", "");
        if (color.matches("§[0-9a-f]")) label = label.replaceAll("§[0-9a-f]", color);
        return label;
    }

    public int getHomesLimit(UUID uuid) {
        String rank = getRankId(uuid);
        return rank.isEmpty() ? -1 : getConfig().getInt("privileges." + rank + ".homes", 3);
    }

    public boolean hasKit(UUID uuid, String kit) {
        String rank = getRankId(uuid);
        return !rank.isEmpty() && getConfig().getStringList("privileges." + rank + ".kits").contains(kit);
    }
}
