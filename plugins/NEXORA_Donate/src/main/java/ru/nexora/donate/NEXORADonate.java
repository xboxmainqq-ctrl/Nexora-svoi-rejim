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
        getLogger().info("NEXORA Donate 2.1 loaded.");
    }

    /**
     * Merge required rank entries into an already-installed config.
     * Older servers may have config-version 2 while still carrying legacy rank IDs.
     * Fill only missing keys so server owners keep their custom descriptions and prices.
     */
    private void ensureRankDefaults() {
        String[] ids = {"nova", "pulse", "vortex", "eclipse", "astral", "phantom", "sovereign", "infinity"};
        String[] oldLabels = {"§aNova", "§bPulse", "§3Vortex", "§5Eclipse", "§dAstral", "§8Phantom", "§6Sovereign", "§cInfinity", "§a§lNova", "§b§lPulse", "§3§lVortex", "§5§lEclipse", "§d§lAstral", "§7§lPhantom", "§6§lSovereign", "§c§lInfinity"};
        String[] labels = {" §a§lNOVA", " §b§lPULSE", " §3§lVORTEX", " §5§lECLIPSE", " §d§lASTRAL", " §7§lPHANTOM", " §6§lSOVEREIGN", " §c§lINFINITY"};
        int[] homes = {4, 5, 6, 7, 8, 10, 12, 16};
        boolean changed = false;
        for (int i = 0; i < ids.length; i++) {
            String base = "privileges." + ids[i];
            String currentLabel = getConfig().getString(base + ".label", "");
            if (currentLabel.isEmpty() || currentLabel.equals(oldLabels[i])) {
                if (!currentLabel.equals(labels[i])) {
                    getConfig().set(base + ".label", labels[i]);
                    changed = true;
                }
            }
            if (!getConfig().exists(base + ".homes")) {
                getConfig().set(base + ".homes", homes[i]);
                changed = true;
            }
            if (!getConfig().exists(base + ".kits")) {
                getConfig().set(base + ".kits", List.of("start", "daily", "vip"));
                changed = true;
            }
        }
        List<String> order = getConfig().getStringList("display-order");
        if (order.isEmpty() || !order.contains("nova") || !order.contains("infinity")) {
            getConfig().set("display-order", List.of(ids));
            changed = true;
        }
        if (getConfig().getInt("config-version", 0) < 6) {
            getConfig().set("config-version", 6);
            changed = true;
        }
        if (changed) {
            saveConfig();
            getLogger().info("Оформление донат-рангов обновлено до версии 6 без удаления пользовательских настроек.");
        }
    }

    @Override
    public void onDisable() {
        if (ranks != null) ranks.save();
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (command.getName().equalsIgnoreCase("cosmetics")) {
            if (!(sender instanceof Player player)) {
                sender.sendMessage("§cКоманда доступна только игроку.");
                return true;
            }
            openCosmetics(player);
            return true;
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
            sender.sendMessage("§e/donaterank <игрок> <nova|pulse|vortex|eclipse|astral|phantom|sovereign|infinity|remove>");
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

    private void openCosmetics(Player player) {
        String rank = getRankId(player.getUniqueId());
        if (rank.isEmpty()) {
            player.sendMessage("§cЦвет привилегии доступен только обладателям донат-ранга.");
            return;
        }
        String[] codes = {"§a", "§b", "§3", "§e", "§6", "§c", "§d", "§5", "§f"};
        String[] names = {"§aЗелёный", "§bГолубой", "§3Бирюзовый", "§eЖёлтый", "§6Золотой", "§cКрасный", "§dРозовый", "§5Фиолетовый", "§fБелый"};
        FormWindowSimple form = new FormWindowSimple("§l§0ЦВЕТ ПРИВИЛЕГИИ", "§7Выбери цвет своего ранга. Изменение сразу отобразится в чате и над персонажем.");
        for (String name : names) form.addButton(new ElementButton(name));
        form.addButton(new ElementButton("§cСбросить цвет"));
        form.addHandler(FormResponseHandler.withoutPlayer(ignored -> {
            if (form.wasClosed() || !player.isOnline()) return;
            int selected = form.getResponse().getClickedButtonId();
            String path = "cosmetics." + player.getUniqueId() + ".color";
            if (selected >= 0 && selected < codes.length) {
                ranks.set(path, codes[selected]);
                ranks.save();
                refreshOnlinePlayer(player.getUniqueId());
                player.sendMessage("§aЦвет привилегии изменён на " + names[selected] + "§a.");
            } else if (selected == codes.length) {
                ranks.remove(path);
                ranks.save();
                refreshOnlinePlayer(player.getUniqueId());
                player.sendMessage("§aСтандартный цвет привилегии восстановлен.");
            }
        }));
        player.showFormWindow((FormWindow) form);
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
