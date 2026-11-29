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
            board = new Scoreboard(objective, "§d✦ NEXORA", "dummy", SortOrder.DESCENDING);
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
        String serverName = plugin.getConfig().getString("server-name", "NEXORA");

        List<String> lines;
        if (combatSeconds > 0) {
            lines = List.of(
                    "§8§m----------------",
                    "§d§l" + serverName,
                    "§c⚔ §lPVP §8┃ §fБОЙ",
                    "§7Ник: §f" + player.getName(),
                    "§7Ранг: " + rank,
                    "§7До конца: §c" + combatSeconds + " сек.",
                    "§7Убийства: §a" + kills,
                    "§7Смерти: §c" + deaths,
                    "§7Монеты: §e" + format(coins),
                    "§7Онлайн: §b" + online,
                    "§8§m----------------"
            );
        } else {
            lines = List.of(
                    "§8§m----------------",
                    "§d§l✦ " + serverName,
                    "§7Ник: §f" + player.getName(),
                    "§7Ранг: " + rank,
                    "§7Монеты: §e" + format(coins),
                    "§7NexCoins: §d" + nexCoins,
                    "§7Убийства: §a" + kills,
                    "§7Смерти: §c" + deaths,
                    "§7Онлайн: §b" + online,
                    "§8Режим: §fGRIF",
                    "§8§m----------------"
            );
        }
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
                    return String.valueOf(number.longValue());
                }
            }
        }
        return "—";
    }

    private Object callPlugin(String pluginName, String methodName, UUID id) {
        Plugin target = plugin.getServer().getPluginManager().getPlugin(pluginName);
        if (target == null || !target.isEnabled()) {
            return null;
        }
        try {
            Method method = target.getClass().getMethod(methodName, UUID.class);
            return method.invoke(target, id);
        } catch (ReflectiveOperationException ignored) {
            return null;
        }
    }

    private int number(Object value, int fallback) {
        return value instanceof Number number ? number.intValue() : fallback;
    }

    private long longNumber(Object value, long fallback) {
        return value instanceof Number number ? number.longValue() : fallback;
    }

    private String format(long value) {
        return value < 0 ? "—" : String.format("%,d", value).replace(',', ' ');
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
