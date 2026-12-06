package ru.nexora.donshop;

import cn.nukkit.Player;
import cn.nukkit.entity.Entity;
import cn.nukkit.event.EventHandler;
import cn.nukkit.event.EventPriority;
import cn.nukkit.event.Listener;
import cn.nukkit.event.entity.EntityDamageByEntityEvent;
import cn.nukkit.event.entity.EntityDamageEvent;
import cn.nukkit.event.player.PlayerInteractEvent;
import cn.nukkit.event.player.PlayerQuitEvent;
import cn.nukkit.level.Sound;
import cn.nukkit.item.Item;
import cn.nukkit.plugin.PluginBase;
import cn.nukkit.potion.Effect;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/**
 * What the donate items do: potion effects of talismans, orbs and armor sets (refreshed once a second; levels of the same effect from
 * different items add up, so armor, talismans and the orb all work together), the
 * damage cut of a full armor set, the special hits of the swords, the immortality seal and fall immunity.
 */
final class Buffs implements Listener {
    private static final int TICK_PERIOD = 20;
    private static final int SHORT_EFFECT = 100;
    /** Health boost heals when it is added again, so it is given for a long time and renewed rarely. */
    private static final int LONG_EFFECT = 12_000;
    private static final int LONG_RENEW_BELOW = 2_400;
    private static final long SEAL_COOLDOWN_MS = 10 * 60_000L;

    private final PluginBase plugin;
    private final Random random = new Random();
    private final Map<UUID, Long> sealUntil = new HashMap<>();
    /** Long effects given by the items, per player: they are taken away when the item is not there any more. */
    private final Map<UUID, Set<Integer>> longEffects = new HashMap<>();
    private final Map<UUID, Integer> sphereBaseMaxHealth = new HashMap<>();

    Buffs(PluginBase plugin) {
        this.plugin = plugin;
    }

    void start() {
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
        plugin.getServer().getScheduler().scheduleRepeatingTask(plugin, this::tick, TICK_PERIOD);
    }

    // ------------------------------------------------------------------ elixirs

    private final Map<UUID, Long> lastDrink = new HashMap<>();

    /** Right click with an elixir in the hand drinks one bottle. */
    @EventHandler(priority = EventPriority.HIGH)
    public void onDrink(PlayerInteractEvent event) {
        PlayerInteractEvent.Action action = event.getAction();
        if (action != PlayerInteractEvent.Action.RIGHT_CLICK_AIR && action != PlayerInteractEvent.Action.RIGHT_CLICK_BLOCK) {
            return;
        }
        String id = Catalog.idOf(event.getItem());
        if (id == null || !Catalog.POTION_FX.containsKey(id)) {
            return;
        }
        // the elixir is never thrown or placed
        event.setCancelled(true);
        Player player = event.getPlayer();
        long now = System.currentTimeMillis();
        Long last = lastDrink.get(player.getUniqueId());
        if (last != null && now - last < 600) {
            return;
        }
        lastDrink.put(player.getUniqueId(), now);
        Item hand = player.getInventory().getItemInHand();
        if (!id.equals(Catalog.idOf(hand))) {
            return;
        }
        if (hand.getCount() <= 1) {
            player.getInventory().setItemInHand(Item.get(0));
        } else {
            hand.setCount(hand.getCount() - 1);
            player.getInventory().setItemInHand(hand);
        }
        for (Catalog.Brew brew : Catalog.POTION_FX.get(id)) {
            player.addEffect(Effect.getEffect(brew.effect()).setDuration(brew.seconds() * 20)
                    .setAmplifier(brew.amp()).setVisible(true));
        }
        if (id.equals("p_phoenix")) {
            player.setHealth(player.getMaxHealth());
        }
        if (player.getLevel() != null) {
            player.getLevel().addSound(player, Sound.RANDOM_DRINK, 1f, 1f, new Player[]{player});
        }
        Catalog.Good good = Catalog.find(id);
        player.sendTip("§d✦ §fВыпито: " + (good == null ? id : good.name()));
    }

    // ------------------------------------------------------------------ effects

    private void tick() {
        for (Player player : plugin.getServer().getOnlinePlayers().values()) {
            if (player.isOnline() && player.isAlive()) {
                try {
                    apply(player);
                } catch (RuntimeException error) {
                    plugin.getLogger().warning("Баффы не применились для " + player.getName() + ": " + error);
                }
            }
        }
    }

    private void apply(Player player) {
        Map<Integer, Integer> levels = new HashMap<>();
        Set<String> seen = new HashSet<>();
        for (Item item : player.getInventory().getContents().values()) {
            String id = Catalog.idOf(item);
            if (id != null && Catalog.TALISMAN_FX.containsKey(id) && seen.add(id)) {
                merge(levels, Catalog.TALISMAN_FX.get(id));
            }
        }
        String orb = Catalog.idOf(player.getOffhandInventory().getItem(0));
        if (orb != null && Catalog.ORB_FX.containsKey(orb)) {
            merge(levels, Catalog.ORB_FX.get(orb));
        }
        applyOrbHealthPenalty(player, orb);
        for (String setId : Catalog.SET_FX.keySet()) {
            if (wearsFullSet(player, setId)) {
                merge(levels, Catalog.SET_FX.get(setId));
            }
        }
        Map<Integer, Integer> want = new HashMap<>();
        for (Map.Entry<Integer, Integer> entry : levels.entrySet()) {
            want.put(entry.getKey(), Math.min(cap(entry.getKey()), entry.getValue() - 1));
        }
        Set<Integer> owned = longEffects.computeIfAbsent(player.getUniqueId(), id -> new HashSet<>());
        for (Map.Entry<Integer, Integer> entry : want.entrySet()) {
            ensure(player, entry.getKey(), entry.getValue(), owned);
        }
        for (Integer effect : new HashSet<>(owned)) {
            if (!want.containsKey(effect)) {
                owned.remove(effect);
                player.removeEffect(effect);
            }
        }
    }

    /** Levels of the same effect from different items add up (amplifier + 1 per source), up to a cap. */
    private static void merge(Map<Integer, Integer> levels, List<Catalog.Fx> effects) {
        for (Catalog.Fx fx : effects) {
            levels.merge(fx.effect(), fx.amp() + 1, Integer::sum);
        }
    }

    private static int cap(int effect) {
        return switch (effect) {
            case Effect.SPEED, Effect.JUMP -> 3;
            case Effect.STRENGTH, Effect.HASTE, Effect.REGENERATION, Effect.RESISTANCE,
                    Effect.SLOWNESS, Effect.WEAKNESS -> 2;
            case Effect.HEALTH_BOOST -> 4;
            default -> 0;
        };
    }

    /** Guardian sphere: stronger defense, but a smaller maximum-health pool. */
    private void applyOrbHealthPenalty(Player player, String orb) {
        UUID uuid = player.getUniqueId();
        int penalty = orb == null ? 0 : Catalog.ORB_HEALTH_PENALTY.getOrDefault(orb, 0);
        if (penalty <= 0) {
            Integer base = sphereBaseMaxHealth.remove(uuid);
            if (base != null) {
                player.setMaxHealth(base);
                // Force the client health bar to refresh after the maximum-health penalty is removed.
                player.setHealth(Math.min(player.getHealth(), player.getMaxHealth()));
            }
            return;
        }

        Effect healthBoost = player.getEffect(Effect.HEALTH_BOOST);
        int healthBoostBonus = healthBoost == null ? 0 : (healthBoost.getAmplifier() + 1) * 4;
        int base = sphereBaseMaxHealth.computeIfAbsent(uuid,
                ignored -> Math.max(2, player.getMaxHealth() - healthBoostBonus));
        int target = Math.max(2, base - penalty);
        int currentBaseMax = player.getMaxHealth() - healthBoostBonus;
        if (currentBaseMax != target) {
            player.setMaxHealth(target);
            player.setHealth(Math.min(player.getHealth(), player.getMaxHealth()));
        }
    }

    private void restoreSphereHealth(Player player) {
        Integer base = sphereBaseMaxHealth.remove(player.getUniqueId());
        if (base != null) {
            player.setMaxHealth(base);
            player.setHealth(Math.min(player.getHealth(), player.getMaxHealth()));
        }
    }

    void shutdown() {
        for (Player player : plugin.getServer().getOnlinePlayers().values()) {
            restoreSphereHealth(player);
        }
        sphereBaseMaxHealth.clear();
    }

    private void ensure(Player player, int id, int amp, Set<Integer> owned) {
        boolean lasting = id == Effect.HEALTH_BOOST;
        Effect current = player.getEffect(id);
        if (lasting) {
            if (current != null && owned.contains(id) && current.getAmplifier() != amp) {
                player.removeEffect(id);
                current = null;
            }
            if (current != null && current.getAmplifier() >= amp && current.getDuration() > LONG_RENEW_BELOW) {
                return;
            }
            owned.add(id);
        } else if (current != null && current.getAmplifier() >= amp && current.getDuration() > TICK_PERIOD * 2) {
            return;
        }
        Effect effect = Effect.getEffect(id);
        if (effect == null) {
            return;
        }
        player.addEffect(effect.setAmplifier(amp).setDuration(lasting ? LONG_EFFECT : SHORT_EFFECT).setVisible(false));
    }

    private static boolean wearsFullSet(Player player, String setId) {
        int count = 0;
        for (Item piece : player.getInventory().getArmorContents()) {
            if (setId.equals(Catalog.idOf(piece))) {
                count++;
            }
        }
        return count == 4;
    }

    private static boolean hasTalisman(Player player, String id) {
        for (Item item : player.getInventory().getContents().values()) {
            if (id.equals(Catalog.idOf(item))) {
                return true;
            }
        }
        return false;
    }

    // ------------------------------------------------------------------ damage taken

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDamaged(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player player)) {
            return;
        }
        if (event.getCause() == EntityDamageEvent.DamageCause.FALL && hasTalisman(player, "t_wind")) {
            event.setCancelled();
            return;
        }
        if (!event.canBeReducedByArmor()) {
            return;
        }
        double cut = 0;
        for (Map.Entry<String, Double> entry : Catalog.SET_CUT.entrySet()) {
            if (wearsFullSet(player, entry.getKey())) {
                cut = Math.max(cut, entry.getValue());
            }
        }
        String orb = Catalog.idOf(player.getOffhandInventory().getItem(0));
        if (orb != null) {
            cut = Math.max(cut, Catalog.ORB_DEFENSE_CUT.getOrDefault(orb, 0.0));
        }
        float remaining = event.getFinalDamage();
        if (cut > 0 && remaining > 0) {
            // The cut is taken from what is left after the armor, so the damage can never drop below zero.
            event.setDamage(event.getDamage(EntityDamageEvent.DamageModifier.ARMOR) - (float) (remaining * cut),
                    EntityDamageEvent.DamageModifier.ARMOR);
        }
    }

    /** The seal of immortality: a lethal hit is cancelled once in ten minutes. */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onLethal(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player player)
                || event.getCause() == EntityDamageEvent.DamageCause.VOID
                || event.getCause() == EntityDamageEvent.DamageCause.SUICIDE
                || event.getFinalDamage() < player.getHealth()
                || !hasTalisman(player, "t_immortal")) {
            return;
        }
        long now = System.currentTimeMillis();
        Long until = sealUntil.get(player.getUniqueId());
        if (until != null && until > now) {
            return;
        }
        sealUntil.put(player.getUniqueId(), now + SEAL_COOLDOWN_MS);
        event.setCancelled();
        player.setHealth(player.getMaxHealth() * 0.5f);
        player.addEffect(Effect.getEffect(Effect.REGENERATION).setAmplifier(1).setDuration(100));
        player.addEffect(Effect.getEffect(Effect.RESISTANCE).setAmplifier(2).setDuration(60));
        player.sendMessage("§d✦ Печать Бессмертия спасла тебя от смерти! §7Перезарядка: 10 минут.");
    }

    // ------------------------------------------------------------------ sword hits

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent event) {
        if (!(event.getDamager() instanceof Player player) || event.getCause() != EntityDamageEvent.DamageCause.ENTITY_ATTACK) {
            return;
        }
        String id = Catalog.idOf(player.getInventory().getItemInHand());
        if (id == null) {
            return;
        }
        Entity target = event.getEntity();
        switch (id) {
            case "s_abyss" -> {
                if (random.nextDouble() < 0.30) {
                    target.addEffect(Effect.getEffect(Effect.WITHER).setAmplifier(0).setDuration(60));
                }
                heal(player, event.getFinalDamage() * 0.15f);
            }
            case "s_storm" -> {
                if (random.nextDouble() < 0.20) {
                    event.setDamage(event.getDamage() + 4f);
                    target.addEffect(Effect.getEffect(Effect.SLOWNESS).setAmplifier(1).setDuration(40));
                    player.sendPopup("§e⚡ Раскат!");
                }
            }
            case "s_frost" -> {
                target.addEffect(Effect.getEffect(Effect.SLOWNESS).setAmplifier(0).setDuration(60));
                if (random.nextDouble() < 0.25) {
                    target.addEffect(Effect.getEffect(Effect.SLOWNESS).setAmplifier(3).setDuration(30));
                    player.sendPopup("§b❄ Ледяной плен!");
                }
            }
            case "s_dawn" -> {
                heal(player, 1f);
                if (random.nextDouble() < 0.15) {
                    player.addEffect(Effect.getEffect(Effect.REGENERATION).setAmplifier(1).setDuration(80));
                    player.addEffect(Effect.getEffect(Effect.SPEED).setAmplifier(0).setDuration(80));
                    player.sendPopup("§6☀ Рассвет!");
                }
            }
            case "s_nova" -> {
                if (random.nextDouble() < 0.18) {
                    event.setDamage(event.getDamage() + 3f);
                    target.addEffect(Effect.getEffect(Effect.WEAKNESS).setAmplifier(0).setDuration(40));
                    player.sendPopup("§d✦ Импульс Новы!");
                }
            }
            default -> {
            }
        }
    }

    private static void heal(Player player, float amount) {
        if (amount > 0 && player.isAlive()) {
            player.setHealth(Math.min(player.getMaxHealth(), player.getHealth() + amount));
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        restoreSphereHealth(event.getPlayer());
        sealUntil.remove(event.getPlayer().getUniqueId());
        longEffects.remove(event.getPlayer().getUniqueId());
        lastDrink.remove(event.getPlayer().getUniqueId());
    }
}
