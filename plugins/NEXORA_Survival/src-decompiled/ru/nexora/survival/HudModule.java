package ru.nexora.survival;

import cn.nukkit.Player;
import cn.nukkit.event.EventHandler;
import cn.nukkit.event.Listener;
import cn.nukkit.event.player.PlayerQuitEvent;
import cn.nukkit.network.protocol.types.DisplaySlot;
import cn.nukkit.network.protocol.types.SortOrder;
import cn.nukkit.scoreboard.scorer.FakeScorer;
import cn.nukkit.scoreboard.scoreboard.IScoreboardLine;
import cn.nukkit.scoreboard.scoreboard.Scoreboard;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

final class HudModule implements Listener {
    private static final String OBJECTIVE_PREFIX = "nexora_";
    private final NEXORASurvival plugin;
    private final Map<UUID, Scoreboard> boards = new HashMap<>();
    private final Map<UUID, String[]> previousLines = new HashMap<>();
    private final Map<UUID, Boolean> previousCombatState = new HashMap<>();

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
        CombatModule combat = this.plugin.combat();
        int combatSeconds = combat.combatSeconds(id);
        boolean inCombat = combatSeconds > 0;

        Scoreboard board = this.boards.get(id);
        Boolean oldCombatState = this.previousCombatState.get(id);
        if (board == null || oldCombatState == null || oldCombatState != inCombat) {
            if (board != null) {
                board.removeViewer(player, DisplaySlot.SIDEBAR);
            }
            String objective = OBJECTIVE_PREFIX + id.toString().replace("-", "").substring(0, 12);
            String title = inCombat ? "§l§c⚔ NEXORA • PvP" : "§l§6✦ NEXORA";
            board = new Scoreboard(objective, title, "dummy", SortOrder.ASCENDING);
            this.boards.put(id, board);
            this.previousLines.remove(id);
            this.previousCombatState.put(id, inCombat);
            board.addViewer(player, DisplaySlot.SIDEBAR);
        }

        String[] lines;
        if (inCombat) {
            lines = new String[] {
                    "§8§m-----------------",
                    "§fНик: §e" + player.getName(),
                    "§fРанг: " + this.plugin.rankBridge().prefix(id),
                    "§fМонеты: §6" + this.plugin.getBalance(id),
                    "§fNexCoins: §8нет API",
                    "§aУбийства: §f" + combat.kills(id),
                    "§cСмерти: §f" + combat.deaths(id),
                    "§fОнлайн: §a" + this.plugin.getServer().getOnlinePlayers().size(),
                    "§c⚔ БОЕВОЙ РЕЖИМ: §f" + combatSeconds + "с",
                    "§8§m------------------",
                    "§7NEXORA §8• §cPVP"
            };
        } else {
            lines = new String[] {
                    "§8§m-----------------",
                    "§fНик: §e" + player.getName(),
                    "§fРанг: " + this.plugin.rankBridge().prefix(id),
                    "§fМонеты: §6" + this.plugin.getBalance(id),
                    "§fNexCoins: §8нет API",
                    "§aУбийства: §f" + combat.kills(id),
                    "§cСмерти: §f" + combat.deaths(id),
                    "§fОнлайн: §a" + this.plugin.getServer().getOnlinePlayers().size(),
                    "§8§m------------------",
                    "§7NEXORA §8• §6SURVIVAL"
            };
        }

        String[] old = this.previousLines.get(id);
        if (old != null) {
            for (String oldLine : old) {
                if (!Arrays.asList(lines).contains(oldLine)) {
                    board.removeLine(new FakeScorer(oldLine));
                }
            }
        }
        for (int i = 0; i < lines.length; i++) {
            FakeScorer scorer = new FakeScorer(lines[i]);
            IScoreboardLine existing = board.getLine(scorer);
            if (existing == null) {
                board.addLine(lines[i], i + 1);
            } else if (existing.getScore() != i + 1) {
                existing.setScore(i + 1);
            }
        }
        this.previousLines.put(id, lines);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        Scoreboard board = this.boards.remove(id);
        this.previousLines.remove(id);
        this.previousCombatState.remove(id);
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
        this.previousCombatState.clear();
    }
}
