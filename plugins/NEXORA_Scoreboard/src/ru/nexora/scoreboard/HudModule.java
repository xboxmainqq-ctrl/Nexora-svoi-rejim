package ru.nexora.scoreboard;

import cn.nukkit.Player;
import cn.nukkit.event.EventHandler;
import cn.nukkit.event.Listener;
import cn.nukkit.event.player.PlayerJoinEvent;
import cn.nukkit.event.player.PlayerQuitEvent;
import cn.nukkit.network.protocol.types.DisplaySlot;
import cn.nukkit.network.protocol.types.SortOrder;
import cn.nukkit.plugin.Plugin;
import cn.nukkit.scoreboard.scoreboard.IScoreboard;
import cn.nukkit.scoreboard.scoreboard.Scoreboard;
import cn.nukkit.utils.Config;
import cn.nukkit.utils.ConfigSection;

import java.io.File;
import java.lang.reflect.Method;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

final class HudModule implements Listener {
    // Plain Unicode symbols: Bedrock draws them itself, no client resource pack is needed.
    // Every icon can be replaced in config.yml (section "icons").
    private static final Map<String, String> DEFAULT_ICONS = Map.ofEntries(
            Map.entry("player", "&f☺"),
            Map.entry("mode", "&6★"),
            Map.entry("date", "&7■"),
            Map.entry("ping", "&a▲"),
            Map.entry("online", "&a☻"),
            Map.entry("world", "&9♦"),
            Map.entry("rank", "&e♛"),
            Map.entry("clan", "&c♠"),
            Map.entry("level", "&a♣"),
            Map.entry("kills", "&c⚔"),
            Map.entry("deaths", "&7☠"),
            Map.entry("combat", "&4⚡"),
            Map.entry("opponent", "&c♥"),
            Map.entry("coins", "&6$"),
            Map.entry("nexcoins", "&b◆")
    );

    private static final String[] MONTHS = {
            "Янв", "Фев", "Мар", "Апр", "Май", "Июн", "Июл", "Авг", "Сен", "Окт", "Ноя", "Дек"
    };

    private static final List<String> DEFAULT_GRADIENT = List.of("&b", "&3", "&9", "&d", "&5");

    /** Colours of the moving title, in the order they flow through the letters (a rainbow loop). */
    private static final List<String> DEFAULT_WAVE = List.of("&c", "&6", "&e", "&a", "&b", "&9", "&d");

    private final NEXORAScoreboard plugin;
    private final Map<UUID, IScoreboard> boards = new HashMap<>();
    /** Title each player's board was created with; the board is rebuilt when the title changes. */
    private final Map<UUID, String> titles = new HashMap<>();
    /** Last rows sent to each player, so the moving title can rebuild the board without asking other plugins again. */
    private final Map<UUID, List<String>> lastLines = new HashMap<>();
    /** Animation frame of the moving title. */
    private long frame;
    /** NEXORA_Survival's clans.yml, reloaded when the file changes. */
    private Config clans;
    private long clansStamp = -1L;

    HudModule(NEXORAScoreboard plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        show(event.getPlayer());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        hide(event.getPlayer());
    }

    void refreshAll() {
        for (Player player : plugin.getServer().getOnlinePlayers().values()) {
            show(player);
        }
    }

    void show(Player player) {
        UUID id = player.getUniqueId();
        IScoreboard board = ensureBoard(player, buildTitle());

        int combatSeconds = number(callPlugin("NEXORA_PvP", "getCombatSeconds", id), 0);
        boolean inCombat = combatSeconds > 0;
        int kills = number(callPlugin("NEXORA_PvP", "getKills", id), 0);
        int deaths = number(callPlugin("NEXORA_PvP", "getDeaths", id), 0);
        long coins = longNumber(callPlugin("NEXORA_Survival", "getBalance", id), -1L);
        String rank = readRank(id);
        String clan = readClan(id);
        int ping = Math.max(0, player.getPing());
        int online = plugin.getServer().getOnlinePlayers().size();
        int maxPlayers = plugin.getServer().getMaxPlayers();

        // Compact by default: short rows, no empty rows. The date, the world and the empty rows between
        // blocks can be switched on in config.yml (show-date, show-world, spacers). Bedrock shows at
        // most 15 rows, so during a fight the online and world rows give way to the fight rows.
        boolean gaps = cfg().getBoolean("spacers", false);
        List<String> lines = new ArrayList<>();
        lines.add(row("mode", "Режим", inCombat
                ? color(cfg().getString("mode-pvp", "&4&lPvP"))
                : color(cfg().getString("mode-name", "&c&lГриф"))));
        if (cfg().getBoolean("show-date", false)) {
            lines.add(row("date", null, "§7" + today()));
        }
        if (gaps) {
            lines.add(spacer(0));
        }
        lines.add(row("ping", "Пинг", color(pingColor(ping)) + ping + " мс"));
        if (!inCombat) {
            lines.add(row("online", "Онлайн", "§a" + online + "§7/§a" + maxPlayers));
            if (cfg().getBoolean("show-world", false)) {
                lines.add(row("world", "Мир", worldName(player)));
            }
        }
        if (gaps) {
            lines.add(spacer(1));
        }
        lines.add(row("rank", "Ранг", rank));
        lines.add(row("clan", "Клан", clan == null
                ? "§7нет"
                : color(cfg().getString("clan-color", "&c")) + clan));
        lines.add(row("level", "Уровень", "§7(§a" + player.getExperienceLevel() + "§7)"));
        lines.add(row("kills", "Убийств", "§c" + kills + " §8| §7" + icon("deaths") + " §7" + deaths));
        if (inCombat) {
            if (gaps) {
                lines.add(spacer(2));
            }
            lines.add(row("combat", "Бой", "§c" + combatSeconds + " сек"));
            String opponent = callPlugin("NEXORA_PvP", "getOpponentName", id) instanceof String name ? name : "";
            if (!opponent.isEmpty()) {
                int opponentHealth = number(callPlugin("NEXORA_PvP", "getOpponentHealth", id), 0);
                lines.add(row("opponent", "Противник", "§e" + opponent + " §c" + opponentHealth + "♥"));
            }
        }
        if (gaps) {
            lines.add(spacer(3));
        }
        lines.add(row("coins", "Баланс", "§6" + money(coins)));
        lines.add(row("nexcoins", "NexCoin", "§b" + readNexCoins(id)));
        java.util.Collections.reverse(lines);
        lastLines.put(id, lines);
        board.setLines(lines);
    }

    /** One row: [icon] Label: value. A null label gives a row with just the value. */
    private String row(String iconKey, String label, String value) {
        StringBuilder text = new StringBuilder("§r");
        if (cfg().getBoolean("show-icons", true)) {
            text.append(icon(iconKey)).append(' ');
        }
        if (label != null) {
            text.append("§f").append(label).append(": ");
        }
        return text.append(value).toString();
    }

    /** An empty row. Every empty row needs different text, because Bedrock merges identical rows. */
    private static String spacer(int index) {
        return "§r§" + "0123456789abcdef".charAt(Math.floorMod(index, 16));
    }

    private String pingColor(int ping) {
        if (ping <= 80) {
            return "&a";
        }
        return ping <= 150 ? "&e" : "&c";
    }

    /** Today's date like "05 Янв 2026", in the time zone from config.yml. */
    private String today() {
        ZoneId zone;
        try {
            zone = ZoneId.of(cfg().getString("timezone", "Europe/Moscow"));
        } catch (RuntimeException e) {
            zone = ZoneId.of("Europe/Moscow");
        }
        LocalDate date = LocalDate.now(zone);
        return String.format("%02d %s %d", date.getDayOfMonth(), MONTHS[date.getMonthValue() - 1], date.getYear());
    }

    /** World name shown to the player; section "world-names" in config.yml renames worlds ("world" -> Спавн). */
    private String worldName(Player player) {
        String raw = player.getLevel() == null ? "—" : player.getLevel().getName();
        return color(cfg().getString("world-names." + raw, "&b" + raw));
    }

    private String money(long value) {
        if (value < 0) {
            return "—";
        }
        if (cfg().getBoolean("compact-money", false)) {
            return formatCompact(value);
        }
        // 45644 -> "45 644"
        String digits = Long.toString(value);
        StringBuilder grouped = new StringBuilder();
        for (int i = 0; i < digits.length(); i++) {
            if (i > 0 && (digits.length() - i) % 3 == 0) {
                grouped.append(' ');
            }
            grouped.append(digits.charAt(i));
        }
        return grouped.toString();
    }

    /**
     * Clan name of the player. NEXORA_Survival keeps its clans in clans.yml and has no public method
     * for it, so the file is read directly (and reloaded only when it changes).
     */
    private String readClan(UUID id) {
        try {
            File file = new File(plugin.getDataFolder().getParentFile(), "NEXORA_Survival/clans.yml");
            if (!file.isFile()) {
                return null;
            }
            long stamp = file.lastModified();
            if (clans == null || stamp != clansStamp) {
                clans = new Config(file, Config.YAML);
                clansStamp = stamp;
            }
            ConfigSection all = clans.getSection("clans");
            String uuid = id.toString();
            for (String clanId : all.getKeys(false)) {
                if (clans.getString("clans." + clanId + ".leader", "").equals(uuid)
                        || clans.getStringList("clans." + clanId + ".members").contains(uuid)) {
                    return clans.getString("clans." + clanId + ".name", clanId);
                }
            }
        } catch (RuntimeException ignored) {
            // A half-written file is simply tried again on the next refresh.
        }
        return null;
    }

    /**
     * Returns the player's board, creating it, or rebuilding it when the title changed. Nukkit's
     * Scoreboard has no way to rename an existing board, so a new title means a new board.
     */
    private IScoreboard ensureBoard(Player player, String title) {
        UUID id = player.getUniqueId();
        IScoreboard board = boards.get(id);
        if (board != null && title.equals(titles.get(id))) {
            return board;
        }
        if (board != null) {
            board.removeViewer(player, DisplaySlot.SIDEBAR);
        }
        String objective = "nexora_" + id.toString().replace("-", "");
        board = new Scoreboard(objective, title, "dummy", SortOrder.DESCENDING);
        boards.put(id, board);
        titles.put(id, title);
        board.addViewer(player, DisplaySlot.SIDEBAR);
        return board;
    }

    /** One step of the moving title: shifts the colours and rebuilds the boards whose title changed. */
    void animateTitles() {
        frame++;
        String title = buildTitle();
        for (Player player : plugin.getServer().getOnlinePlayers().values()) {
            UUID id = player.getUniqueId();
            List<String> lines = lastLines.get(id);
            if (lines == null || !boards.containsKey(id) || title.equals(titles.get(id))) {
                continue;
            }
            ensureBoard(player, title).setLines(lines);
        }
    }

    private Config cfg() {
        return plugin.getConfig();
    }

    /** Converts '&' colour codes from config.yml into section-sign codes. */
    private static String color(String text) {
        return text == null ? "" : text.replace('&', '§');
    }

    private String icon(String key) {
        return color(cfg().getString("icons." + key, DEFAULT_ICONS.getOrDefault(key, "&7•")));
    }

    /**
     * Scoreboard title, chosen by "title-style" in config.yml:
     * "wave" (default) - bold NEXORA whose letters change colour all the time, so a rainbow seems to
     * flow through the name; the colours rotate every "title-wave-ticks" ticks (see animateTitles);
     * "text" - the same name with a fixed colour per letter ("title-gradient").
     * Bedrock text has no hex colours, so both use the 16 standard colour codes.
     */
    private String buildTitle() {
        boolean animated = !"text".equalsIgnoreCase(cfg().getString("title-style", "wave"));
        List<String> palette = cfg().getStringList(animated ? "title-wave" : "title-gradient");
        if (palette == null || palette.isEmpty()) {
            palette = animated ? DEFAULT_WAVE : DEFAULT_GRADIENT;
        }
        String bold = cfg().getBoolean("title-bold", true) ? "§l" : "";
        String name = cfg().getString("server-name", "NEXORA");
        StringBuilder title = new StringBuilder("§r");
        title.append(color(cfg().getString("title-decor-left", "&b◆ ")));
        int length = name.length();
        for (int i = 0; i < length; i++) {
            int index;
            if (animated) {
                // The colour of a letter moves one step along the palette with every frame.
                index = (int) Math.floorMod((long) i - frame, (long) palette.size());
            } else {
                index = length <= 1 ? 0 : Math.round(i * (palette.size() - 1) / (float) (length - 1));
            }
            title.append(color(palette.get(index))).append(bold).append(name.charAt(i));
        }
        title.append("§r").append(color(cfg().getString("title-decor-right", " &d◆")));
        return title.toString();
    }

    private String readRank(UUID id) {
        Object staff = callPlugin("NEXORA_AdminRanks", "getPrefix", id);
        if (staff instanceof String value && !value.isBlank()) {
            return value;
        }
        Object donate = callPlugin("NEXORA_Donate", "getPrefix", id);
        if (donate instanceof String value && !value.isBlank()) {
            return value;
        }
        return "§7Игрок";
    }

    private String readNexCoins(UUID id) {
        String[] plugins = {"NEXORA_Donate", "NEXORA_NexCoins", "NEXORA_Nexcoins", "NexCoins"};
        String[] methods = {"getBalance", "getNexCoins", "getCoins"};
        for (String pluginName : plugins) {
            for (String method : methods) {
                Object value = callPlugin(pluginName, method, id);
                if (value instanceof Number number) {
                    return money(number.longValue());
                }
            }
        }
        return "—";
    }

    private Object callPlugin(String pluginName, String methodName, UUID id) {
        Plugin target = plugin.getServer().getPluginManager().getPlugin(pluginName);
        if (target == null) {
            // PluginManager names can be case-sensitive; resolve the loaded plugin by its descriptor too.
            for (Plugin candidate : plugin.getServer().getPluginManager().getPlugins().values()) {
                if (candidate.getName().equalsIgnoreCase(pluginName)
                        || candidate.getClass().getSimpleName().equalsIgnoreCase(pluginName)) {
                    target = candidate;
                    break;
                }
            }
        }
        if (target == null || !target.isEnabled()) {
            return null;
        }
        try {
            Method method = target.getClass().getMethod(methodName, UUID.class);
            return method.invoke(target, id);
        } catch (ReflectiveOperationException ignored) {
            try {
                Method method = target.getClass().getMethod(methodName, String.class);
                return method.invoke(target, id.toString());
            } catch (ReflectiveOperationException ignoredAgain) {
                return null;
            }
        }
    }

    private int number(Object value, int fallback) {
        return value instanceof Number number ? number.intValue() : fallback;
    }

    private long longNumber(Object value, long fallback) {
        return value instanceof Number number ? number.longValue() : fallback;
    }

    private String formatCompact(long value) {
        if (value < 0) {
            return "—";
        }
        if (value < 1_000L) {
            return String.valueOf(value);
        }
        String[] suffixes = {"к", "м", "млрд", "трлн"};
        double compact = value;
        int suffix = -1;
        while (compact >= 1_000d && suffix < suffixes.length - 1) {
            compact /= 1_000d;
            suffix++;
        }
        java.math.BigDecimal rounded = java.math.BigDecimal.valueOf(compact)
                .setScale(compact >= 100 ? 0 : 1, java.math.RoundingMode.HALF_UP)
                .stripTrailingZeros();
        return rounded.toPlainString().replace('.', ',') + suffixes[suffix];
    }

    private void hide(Player player) {
        titles.remove(player.getUniqueId());
        lastLines.remove(player.getUniqueId());
        IScoreboard board = boards.remove(player.getUniqueId());
        if (board != null) {
            board.removeViewer(player, DisplaySlot.SIDEBAR);
        }
    }

    void close() {
        for (Player player : plugin.getServer().getOnlinePlayers().values()) {
            hide(player);
        }
        boards.clear();
        titles.clear();
        lastLines.clear();
    }
}
