package ru.nexora.disks;

import cn.nukkit.Player;
import cn.nukkit.Server;
import cn.nukkit.command.Command;
import cn.nukkit.command.CommandSender;
import cn.nukkit.entity.Entity;
import cn.nukkit.event.EventHandler;
import cn.nukkit.event.Listener;
import cn.nukkit.event.entity.EntityDamageByEntityEvent;
import cn.nukkit.event.player.PlayerQuitEvent;
import cn.nukkit.item.Item;
import cn.nukkit.level.Level;
import cn.nukkit.math.Vector3;
import cn.nukkit.plugin.PluginBase;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

public final class NEXORADisks extends PluginBase implements Listener {
    private static final double ORBIT_RADIUS = 1.15;
    private static final double ORBIT_HEIGHT = 1.15;
    private static final double DAMAGE = 4.0;
    private static final long HIT_COOLDOWN_MS = 850L;
    private final Set<UUID> active = ConcurrentHashMap.newKeySet();
    private final Map<UUID, Long> lastHit = new ConcurrentHashMap<>();
    private final Map<UUID, Integer> targetSequence = new ConcurrentHashMap<>();
    private int tick;

    @Override
    public void onEnable() {
        getServer().getPluginManager().registerEvents(this, this);
        getServer().getScheduler().scheduleRepeatingTask(this, this::tickDisks, 2);
        getLogger().info("NEXORA Disks включён.");
    }

    @Override
    public void onDisable() {
        active.clear();
        lastHit.clear();
        targetSequence.clear();
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("Команда доступна только игроку.");
            return true;
        }
        if (!player.hasPermission("nexora.disks.use") && !player.isOp()) {
            player.sendMessage("§cУ тебя нет прав на использование дисков.");
            return true;
        }
        if (args.length > 0 && (args[0].equalsIgnoreCase("off") || args[0].equalsIgnoreCase("выкл"))) {
            active.remove(player.getUniqueId());
            lastHit.remove(player.getUniqueId());
            targetSequence.remove(player.getUniqueId());
            player.sendMessage("§8✦ §dЭнергетические диски убраны.");
            return true;
        }
        if (active.add(player.getUniqueId())) {
            player.sendMessage("§8✦ §dЭнергетические диски активированы!");
            player.sendMessage("§7Ударь рукой по цели — диски атакуют её по очереди.");
        } else {
            active.remove(player.getUniqueId());
            player.sendMessage("§8✦ §7Энергетические диски отключены.");
        }
        return true;
    }

    @EventHandler
    public void onEntityDamage(EntityDamageByEntityEvent event) {
        if (!(event.getDamager() instanceof Player player)) return;
        UUID id = player.getUniqueId();
        if (!active.contains(id)) return;
        if (!(event.getEntity() instanceof Entity target)) return;
        if (target == player || !target.isAlive()) return;

        // A sword in any inventory slot disables the disk combat for this hit.
        if (hasSword(player)) return;

        long now = System.currentTimeMillis();
        Long previous = lastHit.get(id);
        if (previous != null && now - previous < HIT_COOLDOWN_MS) return;
        lastHit.put(id, now);

        // Only a hand hit triggers the discs; ordinary weapons never activate them.
        Item hand = player.getInventory().getItemInHand();
        if (isSword(hand)) return;

        event.setCancelled(true);
        int sequence = targetSequence.merge(id, 1, Integer::sum);
        double diskDamage = DAMAGE + ((sequence - 1) % 3 == 0 ? 1.0 : 0.0);
        getServer().getScheduler().scheduleDelayedTask(this, () -> {
            if (player.isOnline() && target.isAlive() && target.getLevel() == player.getLevel()) {
                applyDamage(player, target, diskDamage);
                showImpact(target);
            }
        }, 1);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        active.remove(id);
        lastHit.remove(id);
        targetSequence.remove(id);
    }

    private void tickDisks() {
        tick += 2;
        for (UUID id : new HashSet<>(active)) {
            Player player = Server.getInstance().getPlayer(id);
            if (player == null || !player.isOnline()) {
                active.remove(id);
                continue;
            }
            if (hasSword(player)) continue;
            // Three orbiting purple portal particles form the visible discs.
            for (int i = 0; i < 3; i++) {
                double angle = Math.toRadians(tick * 7.0 + i * 120.0);
                double x = player.getX() + Math.cos(angle) * ORBIT_RADIUS;
                double z = player.getZ() + Math.sin(angle) * ORBIT_RADIUS;
                double y = player.getY() + ORBIT_HEIGHT + Math.sin(angle * 1.7) * 0.12;
                showPortalParticle(player.getLevel(), new Vector3(x, y, z));
            }
        }
    }

    private boolean hasSword(Player player) {
        for (int slot = 0; slot < player.getInventory().getSize(); slot++) {
            if (isSword(player.getInventory().getItem(slot))) return true;
        }
        return false;
    }

    private boolean isSword(Item item) {
        if (item == null || item.isNull()) return false;
        String name = item.getName();
        return name != null && name.toLowerCase(Locale.ROOT).contains("sword");
    }

    private void applyDamage(Player attacker, Entity target, double damage) {
        try {
            Class<?> eventClass = Class.forName("cn.nukkit.event.entity.EntityDamageByEntityEvent");
            Class<?> causeClass = Class.forName("cn.nukkit.event.entity.EntityDamageEvent$DamageCause");
            Object cause = Enum.valueOf((Class<Enum>) causeClass.asSubclass(Enum.class), "ENTITY_ATTACK");
            Object damageEvent = null;
            for (Constructor<?> constructor : eventClass.getConstructors()) {
                Class<?>[] p = constructor.getParameterTypes();
                if (p.length == 4 && p[0].isAssignableFrom(attacker.getClass())
                        && p[1].isAssignableFrom(target.getClass()) && p[2].isAssignableFrom(causeClass)
                        && (p[3] == float.class || p[3] == double.class)) {
                    damageEvent = constructor.newInstance(attacker, target, cause,
                            p[3] == float.class ? (float) damage : damage);
                    break;
                }
            }
            if (damageEvent == null) throw new NoSuchMethodException("EntityDamageByEntityEvent constructor");
            for (Method method : target.getClass().getMethods()) {
                if (method.getName().equals("attack") && method.getParameterCount() == 1
                        && method.getParameterTypes()[0].isAssignableFrom(eventClass)) {
                    method.invoke(target, damageEvent);
                    return;
                }
            }
            throw new NoSuchMethodException("Entity.attack(EntityDamageEvent)");
        } catch (ReflectiveOperationException error) {
            getLogger().warning("Не удалось нанести урон диском: " + error.getMessage());
        }
    }

    private void showPortalParticle(Level level, Vector3 pos) {
        try {
            Class<?> particleClass = Class.forName("cn.nukkit.level.particle.PortalParticle");
            Object particle = particleClass.getConstructor(Vector3.class).newInstance(pos);
            for (Method method : level.getClass().getMethods()) {
                if (method.getName().equals("addParticle") && method.getParameterCount() == 1
                        && method.getParameterTypes()[0].isAssignableFrom(particleClass)) {
                    method.invoke(level, particle);
                    return;
                }
            }
        } catch (ReflectiveOperationException ignored) {
            // Particle class differs between Nukkit builds; combat remains functional.
        }
    }

    private void showImpact(Entity target) {
        for (int i = 0; i < 5; i++) {
            double angle = Math.PI * 2 * i / 5.0;
            showPortalParticle(target.getLevel(), new Vector3(
                    target.getX() + Math.cos(angle) * 0.55,
                    target.getY() + 1.0,
                    target.getZ() + Math.sin(angle) * 0.55));
        }
    }
}
