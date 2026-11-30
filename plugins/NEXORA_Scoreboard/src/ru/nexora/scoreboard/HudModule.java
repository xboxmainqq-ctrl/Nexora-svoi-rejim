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

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

final class HudModule implements Listener {
    // Plain Unicode symbols: Bedrock draws them itself, no client resource pack is needed.
    // Every icon can be replaced in config.yml (section "icons").
    private static final Map<String, String> DEFAULT_ICONS = Map.of(
            "player", "&f☺",
            "rank", "&e♛",
            "coins", "&6$",
            "nexcoins", "&b◆",
            "kills", "&c⚔",
            "deaths", "&7☠",
            "combat", "&4⚡",
            "online", "&a☻"
    );

    /** First of the six NEXORA title glyphs (N E X O R A) in the NEXORA_Beasts_RP resource pack. */
    private static final int TITLE_GLYPH_BASE = 0xF7F0;
    private static final int TITLE_GLYPH_COUNT = 6;

    private static final List<String> DEFAULT_GRADIENT = List.of("&b", "&3", "&9", "&d", "&5");

    private final NEXORAScoreboard plugin;
    private final Map<UUID, IScoreboard> boards = new HashMap<>();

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
        IScoreboard board = boards.get(id);
        if (board == null) {
            String objective = "nexora_" + id.toString().replace("-", "");
            board = new Scoreboard(objective, buildTitle(), "dummy", SortOrder.DESCENDING);
            boards.put(id, board);
            board.addViewer(player, DisplaySlot.SIDEBAR);
        }

        int combatSeconds = number(callPlugin("NEXORA_PvP", "getCombatSeconds", id), 0);
        int kills = number(callPlugin("NEXORA_PvP", "getKills", id), 0);
        int deaths = number(callPlugin("NEXORA_PvP", "getDeaths", id), 0);
        long coins = longNumber(callPlugin("NEXORA_Survival", "getBalance", id), -1L);
        String nexCoins = readNexCoins(id);
        String rank = readRank(id);
        int online = plugin.getServer().getOnlinePlayers().size();

        // Every row starts with a small icon that matches its meaning.
        List<String> lines = new ArrayList<>();
        lines.add(color(cfg().getString("divider", "&8━━━━━━━━━━━━━━")));
        lines.add("§r" + icon("player") + " §7Ник §f" + player.getName());
        lines.add("§r" + icon("rank") + " §7Ранг " + rank);
        lines.add("§r" + icon("coins") + " §7Монеты §6" + formatCompact(coins));
        lines.add("§r" + icon("nexcoins") + " §7NexCoins §b" + nexCoins);
        lines.add("§r" + icon("kills") + " §7Убийства §c" + kills);
        lines.add("§r" + icon("deaths") + " §7Смерти §7" + deaths);
        if (combatSeconds > 0) {
            lines.add("§r" + icon("combat") + " §7Бой §c" + combatSeconds + "с");
        }
        lines.add("§r" + icon("online") + " §7Онлайн §a" + online);
        java.util.Collections.reverse(lines);
        board.setLines(lines);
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
     * Scoreboard title. Two styles, chosen by "title-style" in config.yml:
     * "glyph" (default) - the NEXORA wordmark with a smooth RGB gradient, bold like the rank and clan
     * prefixes. It is six glyphs U+F7F0..U+F7F5 (N E X O R A) from the NEXORA_Beasts_RP resource
     * pack (version 1.0.6 or newer, generator make_hud_title_font.py), the same pack that already
     * draws the ranks and clans;
     * "text" - the server name painted letter by letter with the 16 standard colour codes, works
     * without any pack (Bedrock text has no hex colours).
     */
    private String buildTitle() {
        if (!"text".equalsIgnoreCase(cfg().getString("title-style", "glyph"))) {
            StringBuilder glyphTitle = new StringBuilder("§r");
            glyphTitle.append(color(cfg().getString("title-decor-left", "&b◆ ")));
            for (int i = 0; i < TITLE_GLYPH_COUNT; i++) {
                glyphTitle.appendCodePoint(TITLE_GLYPH_BASE + i);
            }
            glyphTitle.append(color(cfg().getString("title-decor-right", " &d◆")));
            return glyphTitle.toString();
        }
        String name = cfg().getString("server-name", "NEXORA");
        List<String> palette = cfg().getStringList("title-gradient");
        if (palette == null || palette.isEmpty()) {
            palette = DEFAULT_GRADIENT;
        }
        StringBuilder title = new StringBuilder("§r");
        title.append(color(cfg().getString("title-decor-left", "&b◆ ")));
        int length = name.length();
        for (int i = 0; i < length; i++) {
            int index = length <= 1 ? 0 : Math.round(i * (palette.size() - 1) / (float) (length - 1));
            title.append(color(palette.get(index))).append(name.charAt(i));
        }
        title.append(color(cfg().getString("title-decor-right", " &d◆")));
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
        String[] plugins = {"NEXORA_NexCoins", "NEXORA_Nexcoins", "NexCoins"};
        String[] methods = {"getBalance", "getNexCoins", "getCoins"};
        for (String pluginName : plugins) {
            for (String method : methods) {
                Object value = callPlugin(pluginName, method, id);
                if (value instanceof Number number) {
                    return formatCompact(number.longValue());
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
    }
}
