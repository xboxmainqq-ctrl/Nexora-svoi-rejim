package ru.nexora.artifacts;

import cn.nukkit.Player;
import cn.nukkit.command.Command;
import cn.nukkit.command.CommandSender;
import cn.nukkit.entity.Entity;
import cn.nukkit.event.EventHandler;
import cn.nukkit.event.EventPriority;
import cn.nukkit.event.Listener;
import cn.nukkit.event.entity.EntityDamageByEntityEvent;
import cn.nukkit.event.entity.EntityDamageEvent;
import cn.nukkit.event.player.PlayerInteractEvent;
import cn.nukkit.event.player.PlayerQuitEvent;
import cn.nukkit.form.element.ElementButton;
import cn.nukkit.form.element.ElementButtonImageData;
import cn.nukkit.form.handler.FormResponseHandler;
import cn.nukkit.form.window.FormWindow;
import cn.nukkit.form.window.FormWindowModal;
import cn.nukkit.form.window.FormWindowSimple;
import cn.nukkit.item.Item;
import cn.nukkit.plugin.Plugin;
import cn.nukkit.plugin.PluginBase;
import cn.nukkit.potion.Effect;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * NEXORA_Artifacts: the new donate shop. Own spheres (left hand), talismans (anywhere in the inventory) and
 * potions (right click). Everything is bought for NexCoins in the /donshop menu.
 */
public final class NEXORAArtifacts extends PluginBase implements Listener {
    private Wallet wallet;
    private final Map<UUID, Long> lastUse = new HashMap<>();
    private double lifesteal;
    private double dodgeChance;
    private int igniteSeconds;
    private long useCooldownMs;

    @Override
    public void onLoad() {
        // custom items have to be known before the first player joins
        for (Catalog.Def def : Catalog.all()) {
            try {
                if (!Item.registerCustomItem(def.cls).ok()) {
                    getLogger().warning("Не удалось зарегистрировать предмет " + def.namespaceId());
                }
            } catch (RuntimeException e) {
                getLogger().warning("Предмет " + def.namespaceId() + ": " + e);
            }
        }
    }

    @Override
    public void onEnable() {
        saveDefaultConfig();
        loadSettings();
        wallet = new Wallet(this);
        getServer().getPluginManager().registerEvents(this, (Plugin) this);
        int interval = Math.max(5, getConfig().getInt("effect-interval-ticks", 10));
        getServer().getScheduler().scheduleRepeatingTask((Plugin) this, this::tick, interval);
        getLogger().info("NEXORA_Artifacts включён: " + Catalog.all().size() + " предметов, кошелёк NexCoin: "
                + (wallet.available() ? "найден" : "не найден (покупки выключены, /donshop give работает)"));
    }

    private void loadSettings() {
        reloadConfig();
        lifesteal = getConfig().getDouble("vampire-lifesteal", 0.25);
        dodgeChance = getConfig().getDouble("shadow-dodge-chance", 0.12);
        igniteSeconds = getConfig().getInt("magma-ignite-seconds", 4);
        useCooldownMs = Math.max(0, getConfig().getInt("use-cooldown-ms", 400));
    }

    // ------------------------------------------------------------------------------------------ items
    private int price(Catalog.Def def) {
        return Math.max(0, getConfig().getInt("prices." + def.id, def.price));
    }

    /** a fresh stack of the item, or null when the server does not know it (items were not registered) */
    private Item make(Catalog.Def def, int count) {
        Item item = Item.fromString(def.namespaceId());
        if (item == null || item.isNull()) {
            return null;
        }
        item = item.clone();
        item.setCount(Math.max(1, count));
        String[] lines = new String[def.lore.length + 2];
        lines[0] = "§8" + def.kind.single + " NEXORA";
        System.arraycopy(def.lore, 0, lines, 1, def.lore.length);
        lines[lines.length - 1] = def.kind == Catalog.Kind.SPHERE ? "§8ПКМ — взять в левую руку"
                : def.kind == Catalog.Kind.TALISMAN ? "§8Действует, пока лежит в инвентаре" : "§8ПКМ — выпить";
        item.setLore(lines);
        return item;
    }

    private Catalog.Def defOf(Item item) {
        if (item == null || item.isNull()) {
            return null;
        }
        if (item instanceof Items.Art) {
            return Catalog.get(((Items.Art) item).artId);
        }
        return Catalog.byNamespace(item.getNamespaceId());
    }

    private Catalog.Def sphereOf(Player player) {
        Catalog.Def def = defOf(player.getOffhandInventory().getItem(0));
        return def != null && def.kind == Catalog.Kind.SPHERE ? def : null;
    }

    private boolean hasSphere(Player player, String id) {
        Catalog.Def def = sphereOf(player);
        return def != null && def.id.equals(id);
    }

    private boolean ownsTalisman(Player player, String id) {
        for (Item item : player.getInventory().getContents().values()) {
            Catalog.Def def = defOf(item);
            if (def != null && def.id.equals(id)) {
                return true;
            }
        }
        return false;
    }

    // --------------------------------------------------------------------------------------- effects
    private void tick() {
        for (Player player : getServer().getOnlinePlayers().values()) {
            if (player == null || !player.isOnline() || !player.isAlive()) {
                continue;
            }
            Catalog.Def sphere = sphereOf(player);
            if (sphere != null) {
                applyAll(player, sphere);
            }
            Set<String> seen = new HashSet<>();
            for (Item item : player.getInventory().getContents().values()) {
                Catalog.Def def = defOf(item);
                if (def != null && def.kind == Catalog.Kind.TALISMAN && seen.add(def.id)) {
                    applyAll(player, def);
                }
            }
        }
    }

    private void applyAll(Player player, Catalog.Def def) {
        for (Catalog.Fx fx : def.fx) {
            Effect current = player.getEffect(fx.id);
            if (current != null) {
                if (current.getAmplifier() > fx.amp && current.getDuration() > 40) {
                    continue;
                }
                if (current.getAmplifier() == fx.amp && current.getDuration() >= fx.min) {
                    continue;
                }
            }
            player.addEffect(Effect.getEffect(fx.id).setDuration(fx.dur).setAmplifier(fx.amp).setVisible(false));
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDamage(EntityDamageEvent event) {
        Entity victim = event.getEntity();
        if (!(victim instanceof Player)) {
            return;
        }
        Player player = (Player) victim;
        if (event.getCause() == EntityDamageEvent.DamageCause.FALL && hasSphere(player, "sph_gale")) {
            event.setCancelled(true);
            return;
        }
        if (!(event instanceof EntityDamageByEntityEvent)) {
            return;
        }
        Entity attacker = ((EntityDamageByEntityEvent) event).getDamager();
        if (hasSphere(player, "sph_shadow") && Math.random() < dodgeChance) {
            event.setCancelled(true);
            player.sendTip("§5Вы уклонились от удара!");
            return;
        }
        if (hasSphere(player, "sph_magma") && attacker != null && attacker != player && igniteSeconds > 0) {
            attacker.setOnFire(igniteSeconds);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent event) {
        Entity attacker = event.getDamager();
        if (!(attacker instanceof Player) || lifesteal <= 0 || !hasSphere((Player) attacker, "sph_vampire")) {
            return;
        }
        float heal = (float) (event.getFinalDamage() * lifesteal);
        if (heal > 0) {
            attacker.heal(heal);
        }
    }

    // ------------------------------------------------------------------- right click: sphere / potion
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onInteract(PlayerInteractEvent event) {
        PlayerInteractEvent.Action action = event.getAction();
        if (action != PlayerInteractEvent.Action.RIGHT_CLICK_AIR
                && action != PlayerInteractEvent.Action.RIGHT_CLICK_BLOCK) {
            return;
        }
        Player player = event.getPlayer();
        Item inHand = player.getInventory().getItemInHand();
        Catalog.Def def = defOf(inHand);
        if (def == null || def.kind == Catalog.Kind.TALISMAN) {
            return;
        }
        event.setCancelled(true);
        long now = System.currentTimeMillis();
        Long last = lastUse.get(player.getUniqueId());
        if (last != null && now - last < useCooldownMs) {
            return;
        }
        lastUse.put(player.getUniqueId(), now);
        if (def.kind == Catalog.Kind.SPHERE) {
            equipSphere(player, inHand);
        } else {
            drink(player, def, inHand);
        }
    }

    private void equipSphere(Player player, Item inHand) {
        Item offhand = player.getOffhandInventory().getItem(0);
        int slot = player.getInventory().getHeldItemIndex();
        player.getOffhandInventory().setItem(0, inHand.clone());
        if (offhand == null || offhand.isNull()) {
            player.getInventory().clear(slot);
        } else {
            player.getInventory().setItem(slot, offhand.clone());
        }
        player.sendTip("§b✦ §fСфера в левой руке");
    }

    private void drink(Player player, Catalog.Def def, Item inHand) {
        int slot = player.getInventory().getHeldItemIndex();
        if (inHand.getCount() <= 1) {
            player.getInventory().clear(slot);
        } else {
            Item rest = inHand.clone();
            rest.setCount(inHand.getCount() - 1);
            player.getInventory().setItem(slot, rest);
        }
        for (Catalog.Fx fx : def.fx) {
            player.addEffect(Effect.getEffect(fx.id).setDuration(fx.dur).setAmplifier(fx.amp).setVisible(true));
        }
        if (def.id.equals("pot_heal")) {
            player.setHealth(player.getMaxHealth());
        }
        player.sendMessage("§a✔ §fВыпито: " + def.name);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        lastUse.remove(event.getPlayer().getUniqueId());
    }

    // ------------------------------------------------------------------------------------------ menu
    private String coins(Player player) {
        long balance = wallet.balance(player.getUniqueId());
        return balance < 0 ? "§cнедоступен" : "§e" + String.format(Locale.ROOT, "%,d", balance).replace(',', ' ');
    }

    private void openMain(Player player) {
        FormWindowSimple form = new FormWindowSimple("§l§0✦ NEXORA · ДОНАТ-МАГАЗИН",
                "§8━━━━━━━━━━━━━━━━━━\n§7Баланс NexCoin: " + coins(player) + "\n§8━━━━━━━━━━━━━━━━━━\n§7Выбери раздел:");
        form.addButton(new ElementButton("§l§bСФЕРЫ\n§8Эффекты в левой руке"));
        form.addButton(new ElementButton("§l§6ТАЛИСМАНЫ\n§8Работают в инвентаре"));
        form.addButton(new ElementButton("§l§dЗЕЛЬЯ\n§8Выпить по ПКМ"));
        form.addButton(new ElementButton("§l§7ЗАКРЫТЬ"));
        form.addHandler(FormResponseHandler.withoutPlayer(ignored -> {
            if (form.wasClosed()) {
                return;
            }
            switch (form.getResponse().getClickedButtonId()) {
                case 0:
                    openCategory(player, Catalog.Kind.SPHERE);
                    break;
                case 1:
                    openCategory(player, Catalog.Kind.TALISMAN);
                    break;
                case 2:
                    openCategory(player, Catalog.Kind.POTION);
                    break;
                default:
                    break;
            }
        }));
        player.showFormWindow((FormWindow) form);
    }

    private void openCategory(Player player, Catalog.Kind kind) {
        List<Catalog.Def> defs = Catalog.of(kind);
        FormWindowSimple form = new FormWindowSimple("§l§0" + kind.title.toUpperCase(Locale.ROOT),
                "§7Баланс NexCoin: " + coins(player) + "\n§8Выбери предмет, чтобы посмотреть и купить.");
        for (Catalog.Def def : defs) {
            form.addButton(new ElementButton(def.name + "\n§8" + price(def) + " NexCoin",
                    new ElementButtonImageData("path", "textures/items/nexora_" + def.id)));
        }
        form.addButton(new ElementButton("§l§7← НАЗАД"));
        form.addHandler(FormResponseHandler.withoutPlayer(ignored -> {
            if (form.wasClosed()) {
                return;
            }
            int index = form.getResponse().getClickedButtonId();
            if (index >= 0 && index < defs.size()) {
                openItem(player, defs.get(index));
            } else {
                openMain(player);
            }
        }));
        player.showFormWindow((FormWindow) form);
    }

    private void openItem(Player player, Catalog.Def def) {
        StringBuilder text = new StringBuilder();
        for (String line : def.lore) {
            text.append(line).append('\n');
        }
        text.append("\n§7Цена: §e").append(price(def)).append(" NexCoin");
        text.append("\n§7Баланс: ").append(coins(player));
        if (!wallet.available()) {
            text.append("\n§cКошелёк NexCoin сейчас недоступен.");
        }
        FormWindowModal form = new FormWindowModal(def.name, text.toString(), "§a§lКУПИТЬ", "§7← Назад");
        form.addHandler(FormResponseHandler.withoutPlayer(ignored -> {
            if (form.wasClosed()) {
                return;
            }
            if (form.getResponse().getClickedButtonId() == 0) {
                buy(player, def);
                openItem(player, def);
            } else {
                openCategory(player, def.kind);
            }
        }));
        player.showFormWindow((FormWindow) form);
    }

    private void buy(Player player, Catalog.Def def) {
        if (!wallet.available()) {
            player.sendMessage("§c✖ §fКошелёк NexCoin недоступен, покупка невозможна.");
            return;
        }
        if (def.kind == Catalog.Kind.TALISMAN && ownsTalisman(player, def.id)) {
            player.sendMessage("§c✖ §fТалисман уже лежит у тебя в инвентаре.");
            return;
        }
        Item item = make(def, 1);
        if (item == null) {
            player.sendMessage("§c✖ §fПредмет не загружен на сервере. Сообщи администрации.");
            return;
        }
        if (!player.getInventory().canAddItem(item)) {
            player.sendMessage("§c✖ §fНет места в инвентаре.");
            return;
        }
        long cost = price(def);
        if (wallet.balance(player.getUniqueId()) < cost) {
            player.sendMessage("§c✖ §fНе хватает NexCoin. Нужно: §e" + cost);
            return;
        }
        if (!wallet.take(player.getUniqueId(), cost)) {
            player.sendMessage("§c✖ §fНе удалось списать NexCoin.");
            return;
        }
        player.getInventory().addItem(item);
        player.sendMessage("§a✔ §fКуплено: " + def.name + " §7за §e" + cost + " §7NexCoin");
    }

    // ---------------------------------------------------------------------------------------- command
    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) {
            if (sender instanceof Player) {
                openMain((Player) sender);
            } else {
                sender.sendMessage("Команда для игрока. Для консоли: /donshop list | give <игрок> <id> [кол-во] | reload");
            }
            return true;
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        boolean admin = sender.hasPermission("nexora.artifacts.admin");
        if (sub.equals("list")) {
            StringBuilder out = new StringBuilder("§bПредметы NEXORA:");
            for (Catalog.Def def : Catalog.all()) {
                out.append("\n§7").append(def.id).append(" §8— ").append(def.name).append(" §e").append(price(def));
            }
            sender.sendMessage(out.toString());
            return true;
        }
        if (!admin) {
            sender.sendMessage("§cНет прав.");
            return true;
        }
        if (sub.equals("reload")) {
            loadSettings();
            sender.sendMessage("§aНастройки перечитаны.");
            return true;
        }
        if (sub.equals("give") && args.length >= 3) {
            Player target = getServer().getPlayer(args[1]);
            Catalog.Def def = Catalog.get(args[2].toLowerCase(Locale.ROOT));
            if (target == null || def == null) {
                sender.sendMessage("§cИгрок не найден или неверный id. /donshop list");
                return true;
            }
            int count = 1;
            if (args.length >= 4) {
                try {
                    count = Math.max(1, Math.min(64, Integer.parseInt(args[3])));
                } catch (NumberFormatException e) {
                    sender.sendMessage("§cКоличество — число.");
                    return true;
                }
            }
            Item item = make(def, def.kind == Catalog.Kind.POTION ? count : 1);
            if (item == null) {
                sender.sendMessage("§cПредмет не загружен на сервере.");
                return true;
            }
            target.getInventory().addItem(item);
            sender.sendMessage("§aВыдано: " + def.name + " §7игроку " + target.getName());
            return true;
        }
        sender.sendMessage("§e/donshop §7— меню, §e/donshop list§7, §e/donshop give <игрок> <id> [кол-во]§7, §e/donshop reload");
        return true;
    }
}
