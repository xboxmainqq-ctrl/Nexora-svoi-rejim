package ru.nexora.survival;

import cn.nukkit.Player;
import cn.nukkit.command.CommandSender;
import cn.nukkit.event.EventHandler;
import cn.nukkit.event.Listener;
import cn.nukkit.event.entity.EntityDamageByEntityEvent;
import cn.nukkit.event.player.PlayerDeathEvent;
import cn.nukkit.event.player.PlayerQuitEvent;
import java.io.File;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

final class CombatModule implements Listener {
    private static final long COMBAT_MILLIS = 15_000L;
    private final NEXORASurvival plugin;
    private final Store store;
    private final Map<UUID, Long> taggedUntil = new HashMap<>();
    private final Map<UUID, UUID> lastDamager = new HashMap<>();

    CombatModule(NEXORASurvival plugin) {
        this.plugin = plugin;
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
        long until = System.currentTimeMillis() + COMBAT_MILLIS;
        this.taggedUntil.put(attacker.getUniqueId(), until);
        this.taggedUntil.put(victim.getUniqueId(), until);
        this.lastDamager.put(victim.getUniqueId(), attacker.getUniqueId());
        attacker.sendTip("§c⚔ БОЕВОЙ РЕЖИМ §8| §f15 сек. не выходи!");
        victim.sendTip("§c⚔ БОЕВОЙ РЕЖИМ §8| §f15 сек. не выходи!");
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent event) {
        Player victim = event.getEntity();
        UUID victimId = victim.getUniqueId();
        UUID attackerId = this.lastDamager.remove(victimId);
        this.increment(victimId, "deaths");
        if (attackerId != null && !attackerId.equals(victimId)) {
            this.increment(attackerId, "kills");
            Player attacker = this.plugin.getServer().getPlayer(attackerId);
            if (attacker != null) {
                attacker.sendMessage(NEXORASurvival.PREFIX + "§aУбийство засчитано. §7Всего: §f" + this.stat(attackerId, "kills"));
            }
        }
        this.taggedUntil.remove(victimId);
        this.store.touch();
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        UUID id = player.getUniqueId();
        if (this.isTagged(id)) {
            this.increment(id, "deaths");
            UUID attackerId = this.lastDamager.remove(id);
            if (attackerId != null && !attackerId.equals(id)) {
                this.increment(attackerId, "kills");
                Player attacker = this.plugin.getServer().getPlayer(attackerId);
                if (attacker != null) {
                    attacker.sendMessage(NEXORASurvival.PREFIX + "§a" + player.getName() + " §7вышел во время боя. Убийство засчитано.");
                }
            }
            this.plugin.getServer().broadcastMessage(NEXORASurvival.PREFIX + "§c" + player.getName() + " §7вышел во время боя и получил смерть.");
            this.store.touch();
        }
        this.taggedUntil.remove(id);
        this.lastDamager.remove(id);
    }

    void tick() {
        long now = System.currentTimeMillis();
        for (Map.Entry<UUID, Long> entry : this.taggedUntil.entrySet().toArray(new Map.Entry[0])) {
            UUID id = entry.getKey();
            long remaining = entry.getValue() - now;
            Player player = this.plugin.getServer().getPlayer(id);
            if (remaining <= 0L) {
                this.taggedUntil.remove(id);
                this.lastDamager.remove(id);
                if (player != null) {
                    player.sendTip("§a✓ Боевой режим завершён");
                }
            } else if (player != null) {
                player.sendTip("§c⚔ БОЕВОЙ РЕЖИМ §8| §f" + ((remaining + 999L) / 1000L) + " сек.");
            }
        }
    }

    boolean handle(CommandSender sender, String command, String[] args) {
        if (!command.equals("combat") && !command.equals("pvpstats")) {
            return false;
        }
        Player target;
        if (args.length > 0) {
            target = this.plugin.getServer().getPlayerExact(args[0]);
            if (target == null) {
                sender.sendMessage(NEXORASurvival.PREFIX + "§cИгрок должен быть в сети.");
                return true;
            }
        } else if (sender instanceof Player player) {
            target = player;
        } else {
            sender.sendMessage(NEXORASurvival.PREFIX + "§eИспользование: /pvpstats <игрок>");
            return true;
        }
        UUID id = target.getUniqueId();
        long remaining = Math.max(0L, this.taggedUntil.getOrDefault(id, 0L) - System.currentTimeMillis());
        sender.sendMessage("§6§lNEXORA §8| §fPvP-статистика §8— §e" + target.getName());
        sender.sendMessage("§7Убийства: §a" + this.stat(id, "kills") + " §8| §7Смерти: §c" + this.stat(id, "deaths"));
        sender.sendMessage("§7K/D: §f" + this.ratio(id));
        sender.sendMessage(remaining > 0L ? "§c⚔ В бою ещё " + ((remaining + 999L) / 1000L) + " сек." : "§a✓ Не в бою");
        return true;
    }

    private boolean isTagged(UUID id) {
        return this.taggedUntil.getOrDefault(id, 0L) > System.currentTimeMillis();
    }

    private void increment(UUID id, String key) {
        String path = "players." + id + "." + key;
        this.store.cfg.set(path, this.store.cfg.getInt(path, 0) + 1);
        this.store.touch();
    }

    private int stat(UUID id, String key) {
        return this.store.cfg.getInt("players." + id + "." + key, 0);
    }

    private String ratio(UUID id) {
        int kills = this.stat(id, "kills");
        int deaths = this.stat(id, "deaths");
        return String.format(Locale.ROOT, "%.2f", (double) kills / (double) Math.max(1, deaths));
    }
}
