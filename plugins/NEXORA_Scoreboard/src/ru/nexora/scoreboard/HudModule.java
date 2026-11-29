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

import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

final class HudModule implements Listener {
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
            board = new Scoreboard(objective, "§r\uE208 §l§fNEXORA", "dummy", SortOrder.DESCENDING);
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

        // Compact rows with matching custom glyphs from the NEXORA Bedrock resource pack.
        List<String> lines = new java.util.ArrayList<>(List.of(
                "§r\uE200 §7Ник §f" + player.getName(),
                "§r\uE201 §7Ранг " + rank,
                "§r\uE202 §7Монеты §6" + formatCompact(coins),
                "§r\uE203 §7NexCoins §b" + nexCoins,
                "§r\uE204 §7Убийства §c" + kills,
                "§r\uE205 §7Смерти §7" + deaths
        ));
        if (combatSeconds > 0) {
            lines.add("§r\uE206 §7Бой §c" + combatSeconds + "с");
        }
        lines.add("§r\uE207 §7Онлайн §a" + online);
        java.util.Collections.reverse(lines);
        board.setLines(lines);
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
