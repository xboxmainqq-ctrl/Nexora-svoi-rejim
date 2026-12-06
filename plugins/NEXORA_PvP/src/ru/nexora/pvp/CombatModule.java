package ru.nexora.pvp;

import cn.nukkit.Player;
import cn.nukkit.event.EventHandler;
import cn.nukkit.event.Listener;
import cn.nukkit.event.entity.EntityDamageByEntityEvent;
import cn.nukkit.event.player.PlayerDeathEvent;
import cn.nukkit.event.player.PlayerQuitEvent;
import cn.nukkit.utils.BossBarColor;
import cn.nukkit.utils.DummyBossBar;
import java.io.File;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

final class CombatModule implements Listener {
    private final long combatMillis;
    // Reads like "Режим боя закончится через 17 секунд"; the number is added in updateCombatBar.
    private static final String BAR_TITLE = "§fРежим §6боя §fзакончится через §e";
    private final NEXORAPvP plugin;
    private final Store store;
    private final Map<UUID, Long> taggedUntil = new HashMap<>();
    private final Map<UUID, UUID> lastDamager = new HashMap<>();
    private final Map<UUID, UUID> combatOpponent = new HashMap<>();
    private final Map<UUID, DummyBossBar> bossBars = new HashMap<>();
    private final Map<UUID, Integer> bossBarTicks = new HashMap<>();

    CombatModule(NEXORAPvP plugin) {
        this.plugin = plugin;
        this.combatMillis = Math.max(1, plugin.getConfig().getInt("combat.duration-seconds", 30)) * 1000L;
        this.store = new Store(new File(plugin.getDataFolder(), "pvp.yml"));
    }

    void flush() {
        this.store.flush();
    }

    @EventHandler
    public void onDamage(EntityDamageByEntityEvent event) {
        if (!(event.getEntity() instanceof Player victim) || !(event.getDamager() instanceof Player attacker)) {
            return;
        }
        if (event.isCancelled() || attacker.getUniqueId().equals(victim.getUniqueId())) {
            return;
        }
        long until = System.currentTimeMillis() + this.combatMillis;
        this.taggedUntil.put(attacker.getUniqueId(), until);
        this.taggedUntil.put(victim.getUniqueId(), until);
        this.lastDamager.put(victim.getUniqueId(), attacker.getUniqueId());
        this.combatOpponent.put(attacker.getUniqueId(), victim.getUniqueId());
        this.combatOpponent.put(victim.getUniqueId(), attacker.getUniqueId());
        this.updateCombatBar(attacker, until);
        this.updateCombatBar(victim, until);
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent event) {
        Player victim = event.getEntity();
        UUID victimId = victim.getUniqueId();
        UUID attackerId = this.lastDamager.remove(victimId);
        this.increment(victimId, "deaths");
        if (attackerId != null && !attackerId.equals(victimId)) {
            this.increment(attackerId, "kills");
            Player attacker = this.plugin.getServer().getPlayer(attackerId).orElse(null);
            if (attacker != null) {
                attacker.sendMessage(NEXORAPvP.PREFIX + "§aУбийство засчитано. §7Всего: §f" + this.stat(attackerId, "kills"));
            }
        }
        UUID opponentId = this.combatOpponent.remove(victimId);
        if (opponentId != null && victimId.equals(this.combatOpponent.get(opponentId))) {
            this.combatOpponent.remove(opponentId);
        }
        this.taggedUntil.remove(victimId);
        this.lastDamager.remove(victimId);
        this.hideCombatBar(victimId);
        this.store.touch();
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        UUID id = player.getUniqueId();
        if (this.isTagged(id)) {
            this.increment(id, "deaths");
            UUID opponentId = this.combatOpponent.get(id);
            if (opponentId != null && !opponentId.equals(id)) {
                this.increment(opponentId, "kills");
                Player opponent = this.plugin.getServer().getPlayer(opponentId).orElse(null);
                if (opponent != null) {
                    opponent.sendMessage(NEXORAPvP.PREFIX + "§a" + player.getName() + " §7вышел во время боя. Убийство засчитано.");
                }
            }
            this.plugin.getServer().broadcastMessage(NEXORAPvP.PREFIX + "§c" + player.getName() + " §7вышел во время боя и получил смерть.");
            this.store.touch();
        }
        UUID opponentId = this.combatOpponent.remove(id);
        if (opponentId != null && id.equals(this.combatOpponent.get(opponentId))) {
            this.combatOpponent.remove(opponentId);
        }
        this.taggedUntil.remove(id);
        this.lastDamager.remove(id);
        this.hideCombatBar(id);
    }

    void tick() {
        long now = System.currentTimeMillis();
        for (Map.Entry<UUID, Long> entry : this.taggedUntil.entrySet().toArray(new Map.Entry[0])) {
            UUID id = entry.getKey();
            long remaining = entry.getValue() - now;
            Player player = this.plugin.getServer().getPlayer(id).orElse(null);
            if (remaining <= 0L) {
                this.taggedUntil.remove(id);
                this.lastDamager.remove(id);
                UUID opponentId = this.combatOpponent.remove(id);
                if (opponentId != null && id.equals(this.combatOpponent.get(opponentId))) {
                    this.combatOpponent.remove(opponentId);
                }
                this.hideCombatBar(id);
                if (player != null) {
                    player.sendTip("§a✓ Боевой режим завершён");
                }
            } else if (player != null) {
                this.updateCombatBar(player, entry.getValue());
                int barTicks = this.bossBarTicks.getOrDefault(id, 0) + 1;
                if (barTicks >= 5) {
                    DummyBossBar bar = this.bossBars.get(id);
                    if (bar != null) {
                        bar.updateBossEntityPosition();
                    }
                    barTicks = 0;
                }
                this.bossBarTicks.put(id, barTicks);
            }
        }
    }

    private void updateCombatBar(Player player, long until) {
        UUID id = player.getUniqueId();
        long remaining = Math.max(0L, until - System.currentTimeMillis());
        int seconds = (int) ((remaining + 999L) / 1000L);
        float progress = Math.max(0.0f, Math.min(100.0f, remaining * 100.0f / this.combatMillis));
        String title = BAR_TITLE + seconds + " §f" + secondsWord(seconds);
        DummyBossBar bar = this.bossBars.get(id);
        if (bar == null) {
            bar = new DummyBossBar.Builder(player)
                    .text(title)
                    .length(progress)
                    .color(BossBarColor.PURPLE)
                    .build();
            this.bossBars.put(id, bar);
            this.bossBarTicks.put(id, 0);
            bar.create();
        } else {
            bar.setText(title);
            bar.setLength(progress);
        }
    }

    private void hideCombatBar(UUID id) {
        DummyBossBar bar = this.bossBars.remove(id);
        this.bossBarTicks.remove(id);
        if (bar != null) {
            bar.destroy();
        }
    }

    private boolean isTagged(UUID id) {
        return this.taggedUntil.getOrDefault(id, 0L) > System.currentTimeMillis();
    }

    private void increment(UUID id, String key) {
        String path = "players." + id + "." + key;
        this.store.cfg.set(path, this.store.cfg.getInt(path, 0) + 1);
        this.store.touch();
    }

    int kills(UUID id) {
        return this.stat(id, "kills");
    }

    int deaths(UUID id) {
        return this.stat(id, "deaths");
    }

    int combatSeconds(UUID id) {
        long remaining = this.taggedUntil.getOrDefault(id, 0L) - System.currentTimeMillis();
        return remaining <= 0L ? 0 : (int) ((remaining + 999L) / 1000L);
    }

    private Player opponentOf(UUID id) {
        UUID opponentId = this.combatOpponent.get(id);
        if (opponentId == null || !this.isTagged(id)) {
            return null;
        }
        return this.plugin.getServer().getPlayer(opponentId).orElse(null);
    }

    String opponentName(UUID id) {
        Player opponent = this.opponentOf(id);
        return opponent == null ? "" : opponent.getName();
    }

    int opponentHealth(UUID id) {
        Player opponent = this.opponentOf(id);
        return opponent == null ? 0 : (int) Math.ceil(opponent.getHealth());
    }

    /** "секунду", "секунды" or "секунд" for the number, so the bar reads like normal Russian. */
    private static String secondsWord(int n) {
        int lastTwo = n % 100;
        int last = n % 10;
        if (lastTwo >= 11 && lastTwo <= 14) {
            return "секунд";
        }
        if (last == 1) {
            return "секунду";
        }
        return last >= 2 && last <= 4 ? "секунды" : "секунд";
    }

    void close() {
        for (UUID id : this.bossBars.keySet().toArray(new UUID[0])) {
            this.hideCombatBar(id);
        }
    }

    private int stat(UUID id, String key) {
        return this.store.cfg.getInt("players." + id + "." + key, 0);
    }
}
