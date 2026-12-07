package ru.nexora.blooddevourer;

import cn.nukkit.Player;
import cn.nukkit.command.Command;
import cn.nukkit.command.CommandSender;
import cn.nukkit.entity.Entity;
import cn.nukkit.entity.EntityLiving;
import cn.nukkit.entity.custom.CustomEntity;
import cn.nukkit.event.EventHandler;
import cn.nukkit.event.Listener;
import cn.nukkit.event.entity.EntityDamageByEntityEvent;
import cn.nukkit.event.entity.EntityDamageEvent;
import cn.nukkit.event.entity.EntityDeathEvent;
import cn.nukkit.level.Level;
import cn.nukkit.level.Position;
import cn.nukkit.plugin.PluginBase;
import cn.nukkit.utils.Config;
import ru.nexora.blooddevourer.entity.BloodDevourerEntity;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

public final class BloodDevourerPlugin extends PluginBase implements Listener {
    private static final long SECOND = 1000L;
    private Entity boss;
    private long spawnedAt;
    private long nextClawAt;
    private long nextSlamAt;
    private long nextSpawnAt;
    private Config state;
    private int tick;
    private String lastKiller;
    private long slamSequence;
    private long nextDefenseAt;
    private long defenseUntil;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        state = new Config(new File(getDataFolder(), "state.yml"), Config.YAML);
        try {
            BloodDevourerEntity.register();
            getLogger().info("Custom entity registered: " + BloodDevourerEntity.IDENTIFIER);
        } catch (RuntimeException ex) {
            getLogger().warning("Custom entity registration failed: " + ex.getMessage());
        }
        getServer().getPluginManager().registerEvents(this, this);
        nextSpawnAt = state.getLong("next-spawn-at", 0L);
        if (nextSpawnAt <= 0L) {
            scheduleNextSpawn();
        }
        getServer().getScheduler().scheduleRepeatingTask(this, this::tickBoss, 10);
        getLogger().info("NEXORA Blood Devourer enabled. Next event: " + nextSpawnAt);
    }

    @Override
    public void onDisable() {
        despawnBoss("plugin shutdown");
        if (state != null) {
            state.set("next-spawn-at", nextSpawnAt);
            state.save();
        }
    }

    private void scheduleNextSpawn() {
        int min = Math.max(1, getConfig().getInt("boss.spawn-min-hours", 6));
        int max = Math.max(min, getConfig().getInt("boss.spawn-max-hours", 12));
        long hours = ThreadLocalRandom.current().nextLong(min, max + 1L);
        nextSpawnAt = System.currentTimeMillis() + hours * 60L * 60L * 1000L;
        if (state != null) {
            state.set("next-spawn-at", nextSpawnAt);
            state.save();
        }
    }

    private void tickBoss() {
        tick += 10;
        if (boss == null || boss.isClosed()) {
            boss = null;
            if (System.currentTimeMillis() >= nextSpawnAt) {
                spawnBoss();
            }
            return;
        }
        int lifetime = Math.max(60, getConfig().getInt("boss.fight-time-seconds", 900));
        if (System.currentTimeMillis() - spawnedAt >= lifetime * SECOND) {
            getServer().broadcastMessage("§cКровавый пожиратель не был побеждён и исчез с арены!");
            despawnBoss("time limit");
            scheduleNextSpawn();
            return;
        }
        if (!(boss instanceof EntityLiving)) return;
        long now = System.currentTimeMillis();
        if (now >= nextDefenseAt) {
            int duration = Math.max(1, getConfig().getInt("boss.defense.duration-seconds", 4));
            defenseUntil = now + duration * SECOND;
            nextDefenseAt = now + Math.max(duration + 1,
                getConfig().getInt("boss.defense.cooldown-seconds", 18)) * SECOND;
            boss.getLevel().addSound(boss, cn.nukkit.level.Sound.BLOCK_ANVIL_LAND);
            getServer().broadcastMessage("§5☠ Кровавый пожиратель поднял кровавый щит! §dЕго защита усилена.");
        }
        Player target = findTarget();
        if (target == null) return;

        double dx = target.x - boss.x;
        double dz = target.z - boss.z;
        double distance = Math.sqrt(dx * dx + dz * dz);
        if (distance > 0.001 && distance > 2.4) {
            double speed = Math.max(0.05, getConfig().getDouble("boss.move-speed", 0.22));
            boss.move(dx / distance * speed, 0, dz / distance * speed);
            boss.updateMovement();
        }

        if (distance <= getConfig().getDouble("boss.claw.range", 3.2) && now >= nextClawAt) {
            // Sweeping strike damages every player close to the boss.
            double cleaveRadius = getConfig().getDouble("boss.claw.multi-target-radius", 3.6);
            float clawDamage = (float) getConfig().getDouble("boss.claw.damage", 8);
            for (Player player : getServer().getOnlinePlayers().values()) {
                if (player.isOnline() && player.getLevel() == boss.getLevel()
                        && boss.distanceSquared(player) <= cleaveRadius * cleaveRadius) {
                    damagePlayer(player, clawDamage);
                    player.sendMessage("§4Кровавый пожиратель рассёк вас когтями!");
                }
            }
            nextClawAt = now + Math.max(1, getConfig().getInt("boss.claw.cooldown-seconds", 2)) * SECOND;
        } else if (now >= nextSlamAt && distance <= getConfig().getDouble("boss.slam.range", 7)) {
            slamAttack();
            nextSlamAt = now + Math.max(3, getConfig().getInt("boss.slam.cooldown-seconds", 12)) * SECOND;
        }
    }

    private Player findTarget() {
        Player nearest = null;
        double best = Math.pow(getConfig().getInt("boss.target-range", 48), 2);
        for (Player player : getServer().getOnlinePlayers().values()) {
            if (!player.isOnline() || player.getLevel() != boss.getLevel()) continue;
            double distance = boss.distanceSquared(player);
            if (distance < best) {
                best = distance;
                nearest = player;
            }
        }
        return nearest;
    }

    private void damagePlayer(Player player, float damage) {
        player.attack(new EntityDamageByEntityEvent(boss, player,
            EntityDamageEvent.DamageCause.ENTITY_ATTACK, damage));
    }

    private void slamAttack() {
        boss.setNameTag("§4§lКРОВАВЫЙ ПОЖИРАТЕЛЬ §c☠");
        boss.getLevel().addSound(boss, cn.nukkit.level.Sound.BLOCK_BELL_HIT);
        double radius = getConfig().getDouble("boss.slam.range", 7);
        float damage = (float) getConfig().getDouble("boss.slam.damage", 14);
        for (Player player : getServer().getOnlinePlayers().values()) {
            if (player.getLevel() == boss.getLevel() && boss.distanceSquared(player) <= radius * radius) {
                damagePlayer(player, damage);
                player.sendMessage("§4Ударная волна разрывает землю под ногами!");
            }
        }
        final Entity source = boss;
        final long sequence = ++slamSequence;
        final double centerX = boss.x, centerY = boss.y, centerZ = boss.z;
        final double[] rings = {
            getConfig().getDouble("boss.slam.wave-one-radius", 2.4),
            getConfig().getDouble("boss.slam.wave-two-radius", 4.5),
            getConfig().getDouble("boss.slam.wave-three-radius", 6.5)
        };
        final float waveDamage = (float) getConfig().getDouble("boss.slam.wave-damage", 5.0);
        for (int i = 0; i < rings.length; i++) {
            final double ringRadius = rings[i];
            getServer().getScheduler().scheduleDelayedTask(this, () -> {
                if (boss != source || source.isClosed() || sequence != slamSequence) return;
                source.getLevel().addSound(source, cn.nukkit.level.Sound.BLOCK_BELL_HIT);
                for (Player player : getServer().getOnlinePlayers().values()) {
                    if (!player.isOnline() || player.getLevel() != source.getLevel()) continue;
                    double dx = player.x - centerX, dz = player.z - centerZ;
                    double distance = Math.sqrt(dx * dx + dz * dz);
                    if (Math.abs(distance - ringRadius) <= 1.35 && Math.abs(player.y - centerY) <= 3.0) {
                        damagePlayer(player, waveDamage);
                        player.sendMessage("§c☠ Кровавый разлом задел вас! §4-" + (int) waveDamage + " HP");
                    }
                }
            }, (i + 1) * 9);
        }
    }

    private boolean spawnBoss() {
        String worldName = getConfig().getString("arena.world", "");
        Level level = worldName.isEmpty() ? null : getServer().getLevelByName(worldName);
        if (level == null) {
            getLogger().warning("Arena spawn is not configured. Use /bloodboss setspawn.");
            scheduleNextSpawn();
            return false;
        }
        double x = getConfig().getDouble("arena.x");
        double y = getConfig().getDouble("arena.y");
        double z = getConfig().getDouble("arena.z");
        Position spawn = new Position(x, y, z, level);
        Entity created;
        try {
            created = Entity.createEntity(BloodDevourerEntity.IDENTIFIER, spawn, new Object[0]);
        } catch (RuntimeException ex) {
            getLogger().warning("Custom boss entity could not be created: " + ex.getMessage());
            scheduleNextSpawn();
            return false;
        }
        if (created == null) {
            getLogger().warning("Nukkit returned null while creating Blood Devourer.");
            scheduleNextSpawn();
            return false;
        }
        boss = created;
        int health = Math.max(100, getConfig().getInt("boss.max-health", 5000));
        if (boss instanceof EntityLiving living) {
            living.setMaxHealth(health);
            living.setHealth(health);
        }
        boss.setNameTag(getConfig().getString("boss.display-name", "§4§lКРОВАВЫЙ ПОЖИРАТЕЛЬ")
            + " §c❤ " + health + "/" + health);
        boss.setNameTagVisible(true);
        boss.setNameTagAlwaysVisible(true);
        boss.spawnToAll();
        spawnedAt = System.currentTimeMillis();
        nextClawAt = spawnedAt + 2 * SECOND;
        nextSlamAt = spawnedAt + 8 * SECOND;
        nextDefenseAt = spawnedAt + Math.max(5, getConfig().getInt("boss.defense.cooldown-seconds", 18)) * SECOND;
        defenseUntil = 0L;
        getServer().broadcastMessage("§4☠ §lКРОВАВЫЙ ПОЖИРАТЕЛЬ §r§cпоявился на арене! У вас есть 15 минут!");
        scheduleNextSpawn();
        return true;
    }

    private void despawnBoss(String reason) {
        slamSequence++;
        defenseUntil = 0L;
        if (boss != null && !boss.isClosed()) boss.close();
        boss = null;
    }

    @EventHandler
    public void onBossDamaged(EntityDamageByEntityEvent event) {
        if (boss == null || event.getEntity() != boss || !(boss instanceof EntityLiving living)) return;
        if (event.getDamager() instanceof Player player) {
            lastKiller = player.getName();
        }
        if (System.currentTimeMillis() < defenseUntil) {
            double reduction = Math.max(0.0, Math.min(0.9,
                getConfig().getDouble("boss.defense.damage-reduction", 0.55)));
            event.setDamage((float) (event.getDamage() * (1.0 - reduction)));
        }
        getServer().getScheduler().scheduleDelayedTask(this, () -> {
            if (boss == null || boss.isClosed() || !(boss instanceof EntityLiving current)) return;
            int hp = Math.max(0, (int) current.getHealth());
            int max = Math.max(1, (int) current.getMaxHealth());
            boss.setNameTag("§4§lКРОВАВЫЙ ПОЖИРАТЕЛЬ §c❤ " + hp + "/" + max);
        }, 1);
    }

    @EventHandler
    public void onBossDeath(EntityDeathEvent event) {
        if (boss == null || event.getEntity() != boss) return;
        String killer = lastKiller;
        getServer().broadcastMessage("§6Кровавый пожиратель повержен!");
        if (killer != null) {
            List<String> rewards = getConfig().getStringList("boss.rewards.commands");
            for (String reward : rewards) {
                getServer().dispatchCommand(getServer().getConsoleSender(),
                    reward.replace("{player}", killer));
            }
            getServer().broadcastMessage("§aНаграда за победу выдана игроку " + killer + "!");
        }
        boss = null;
        lastKiller = null;
        scheduleNextSpawn();
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!command.getName().equalsIgnoreCase("bloodboss")) return false;
        if (!sender.hasPermission("nexora.bloodboss.admin")) {
            sender.sendMessage("§cНедостаточно прав.");
            return true;
        }
        String sub = args.length == 0 ? "status" : args[0].toLowerCase();
        switch (sub) {
            case "setspawn" -> {
                if (!(sender instanceof Player player)) {
                    sender.sendMessage("§cЭту команду можно выполнить только в игре.");
                    return true;
                }
                getConfig().set("arena.world", player.getLevel().getName());
                getConfig().set("arena.x", player.x);
                getConfig().set("arena.y", player.y);
                getConfig().set("arena.z", player.z);
                saveConfig();
                sender.sendMessage("§aТочка появления Кровавого пожирателя сохранена.");
            }
            case "spawn" -> {
                if (boss != null && !boss.isClosed()) sender.sendMessage("§cБосс уже находится на арене.");
                else if (spawnBoss()) sender.sendMessage("§aКровавый пожиратель призван.");
                else sender.sendMessage("§cНе удалось призвать босса. Проверьте точку появления и консоль.");
            }
            case "stop" -> {
                if (boss == null || boss.isClosed()) sender.sendMessage("§eАктивного босса нет.");
                else {
                    despawnBoss("admin command");
                    scheduleNextSpawn();
                    sender.sendMessage("§aБосс удалён с арены.");
                }
            }
            case "status" -> {
                sender.sendMessage("§4Кровавый пожиратель: " + (boss != null && !boss.isClosed() ? "§aактивен" : "§eне активен"));
                sender.sendMessage("§7Следующее появление: §f" + new java.util.Date(nextSpawnAt));
            }
            default -> sender.sendMessage("§e/bloodboss setspawn | spawn | stop | status");
        }
        return true;
    }
}
