package ru.nexora.survival;

import cn.nukkit.Player;
import cn.nukkit.event.EventHandler;
import cn.nukkit.event.Listener;
import cn.nukkit.event.player.PlayerQuitEvent;
import cn.nukkit.network.protocol.types.DisplaySlot;
import cn.nukkit.network.protocol.types.SortOrder;
import cn.nukkit.scoreboard.scorer.FakeScorer;
import cn.nukkit.scoreboard.scoreboard.Scoreboard;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

final class HudModule implements Listener {
    private static final String OBJECTIVE_PREFIX = "nexora_";
    private final NEXORASurvival plugin;
    private final Map<UUID, Scoreboard> boards = new HashMap<>();
    private final Map<UUID, String[]> previousLines = new HashMap<>();

    HudModule(NEXORASurvival plugin) {
        this.plugin = plugin;
    }

    void tick() {
        for (Player player : this.plugin.getServer().getOnlinePlayers().values()) {
            this.update(player);
        }
    }

    private void update(Player player) {
        UUID id = player.getUniqueId();
        Scoreboard board = this.boards.get(id);
        if (board == null) {
            String objective = OBJECTIVE_PREFIX + id.toString().replace("-", "").substring(0, 12);
            board = new Scoreboard(objective, "§l§6✦ NEXORA", "dummy", SortOrder.ASCENDING);
            this.boards.put(id, board);
            board.addViewer(player, DisplaySlot.SIDEBAR);
        }

        CombatModule combat = this.plugin.combat();
        int combatSeconds = combat.combatSeconds(id);
        String pvp = combatSeconds > 0 ? "§c⚔ " + combatSeconds + "с" : "§a✓ Нет";
        String[] lines = new String[] {
                "§8§m-----------------",
                "§fНик: §e" + player.getName(),
                "§fРанг: " + this.plugin.rankBridge().prefix(id),
                "§fМонеты: §6" + this.plugin.getBalance(id),
                "§fNexCoins: §8нет API",
                "§aУбийства: §f" + combat.kills(id),
                "§cСмерти: §f" + combat.deaths(id),
                "§fОнлайн: §a" + this.plugin.getServer().getOnlinePlayers().size(),
                "§fPvP: " + pvp,
                "§8§m------------------",
                "§7ГРИФ §8• §cPVP"
        };

        String[] old = this.previousLines.get(id);
        for (int i = 0; i < lines.length; i++) {
            if (old != null && old[i].equals(lines[i])) {
                continue;
            }
            if (old != null) {
                board.removeLine(new FakeScorer(old[i]));
            }
            board.addLine(lines[i], i + 1);
        }
        this.previousLines.put(id, lines);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        Scoreboard board = this.boards.remove(id);
        this.previousLines.remove(id);
        if (board != null) {
            board.removeViewer(event.getPlayer(), DisplaySlot.SIDEBAR);
        }
    }

    void close() {
        for (Map.Entry<UUID, Scoreboard> entry : this.boards.entrySet()) {
            Player player = this.plugin.getServer().getPlayer(entry.getKey()).orElse(null);
            if (player != null) {
                entry.getValue().removeViewer(player, DisplaySlot.SIDEBAR);
            }
        }
        this.boards.clear();
        this.previousLines.clear();
    }
}
