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
import cn.nukkit.item.Item;
import cn.nukkit.nbt.tag.CompoundTag;
import cn.nukkit.plugin.Plugin;
import cn.nukkit.plugin.PluginBase;
import cn.nukkit.potion.Effect;

import java.util.ArrayList;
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
    private ChestService chest;
    private final Map<UUID, Long> lastUse = new HashMap<>();
    private final Map<UUID, Long> abilityCooldown = new HashMap<>();
    private double lifesteal;
    private double dodgeChance;
    private int igniteSeconds;
    private long useCooldownMs;
    private double hawkDodgeChance;
    private double aegisReduction;
    private double warlordCritChance;
    private double warlordCritBonus;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        loadSettings();
        wallet = new Wallet(this);
        chest = new ChestService(this,
                getConfig().getString("menu.title", "§l§dДОНАТ-МАГАЗИН"),
                Math.max(30, getConfig().getInt("menu.open-delay-ticks", 30)),
                getConfig().getBoolean("menu.swap-halves", false),
                getConfig().getBoolean("menu.debug", false),
                this::drawPage);
        chest.register();
        getServer().getPluginManager().registerEvents(this, (Plugin) this);
        int interval = Math.max(5, getConfig().getInt("effect-interval-ticks", 10));
        getServer().getScheduler().scheduleRepeatingTask((Plugin) this, this::tick, interval);
        getLogger().info("NEXORA_Artifacts включён: " + Catalog.all().size() + " предметов, кошелёк NexCoin: "
                + (wallet.available() ? "найден" : "не найден (покупки выключены, /donshop give работает)"));
    }

    @Override
    public void onDisable() {
        if (chest != null) {
            chest.shutdown();
        }
    }

    private void loadSettings() {
        reloadConfig();
        lifesteal = getConfig().getDouble("vampire-lifesteal", 0.25);
        dodgeChance = getConfig().getDouble("shadow-dodge-chance", 0.12);
        igniteSeconds = getConfig().getInt("magma-ignite-seconds", 4);
        useCooldownMs = Math.max(0, getConfig().getInt("use-cooldown-ms", 400));
        hawkDodgeChance = clampChance(getConfig().getDouble("hawk-dodge-chance", 0.08));
        aegisReduction = Math.max(0.0, Math.min(0.75, getConfig().getDouble("aegis-damage-reduction", 0.15)));
        warlordCritChance = clampChance(getConfig().getDouble("warlord-crit-chance", 0.15));
        warlordCritBonus = Math.max(0.0, Math.min(20.0, getConfig().getDouble("warlord-crit-bonus", 3.0)));
    }

    private static double clampChance(double value) {
        return Math.max(0.0, Math.min(1.0, value));
    }

    // ------------------------------------------------------------------------------------------ items
    private int price(Catalog.Def def) {
        return Math.max(0, getConfig().getInt("prices." + def.id, def.price));
    }

    private static final String TAG = "nxid";

    /** a fresh stack of the item: a plain vanilla item with a name, a lore and a hidden id tag */
    private Item make(Catalog.Def def, int count) {
        Item item = Item.fromString(def.vanilla);
        if (item == null || item.isNull()) {
            return null;
        }
        item = item.clone();
        item.setCount(Math.max(1, count));
        item.setCustomName("§r" + def.name);
        String[] lines = new String[def.lore.length + 3];
        lines[0] = "§8" + def.kind.single + " NEXORA";
        lines[1] = def.rarityLine();
        System.arraycopy(def.lore, 0, lines, 2, def.lore.length);
        lines[lines.length - 1] = def.kind == Catalog.Kind.SPHERE ? "§8ПКМ — взять в левую руку"
                : def.kind == Catalog.Kind.TALISMAN ? "§8Действует, пока лежит в инвентаре"
                : def.kind == Catalog.Kind.POTION ? "§8ПКМ — выпить"
                : def.kind == Catalog.Kind.SWORD ? "§8Эффект срабатывает при ударе" : "§8Бонус за полный комплект";
        item.setLore(lines);
        CompoundTag tag = item.hasCompoundTag() ? item.getNamedTag() : new CompoundTag();
        tag.putString(TAG, def.id);
        item.setNamedTag(tag);
        return item;
    }

    private Catalog.Def defOf(Item item) {
        if (item == null || item.isNull() || !item.hasCompoundTag() || ChestIcons.isMarked(item)) {
            return null;
        }
        CompoundTag tag = item.getNamedTag();
        return tag.contains(TAG) ? Catalog.get(tag.getString(TAG)) : null;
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
            if (def != null && def.kind == Catalog.Kind.TALISMAN && def.id.equals(id)) {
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
            applySetBonus(player);
            Set<String> seen = new HashSet<>();
            for (Item item : player.getInventory().getContents().values()) {
                Catalog.Def def = defOf(item);
                if (def != null && def.kind == Catalog.Kind.TALISMAN && seen.add(def.id)) {
                    applyAll(player, def);
                }
            }
        }
    }

    private void applySetBonus(Player player) {
        Item[] worn = {player.getInventory().getHelmet(), player.getInventory().getChestplate(),
                player.getInventory().getLeggings(), player.getInventory().getBoots()};
        String set = null;
        for (int slot = 0; slot < 4; slot++) {
            Catalog.Def def = defOf(worn[slot]);
            if (def == null || def.kind != Catalog.Kind.ARMOR || def.slot != slot
                    || (set != null && !set.equals(def.set))) {
                return;
            }
            set = def.set;
        }
        Catalog.ArmorSet armorSet = set == null ? null : Catalog.set(set);
        if (armorSet != null) {
            applyAll(player, armorSet.bonus);
        }
    }

    private void applyAll(Player player, Catalog.Def def) {
        applyAll(player, def.fx);
    }

    private void applyAll(Player player, Catalog.Fx[] effects) {
        for (Catalog.Fx fx : effects) {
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
        if (event instanceof EntityDamageByEntityEvent && ((EntityDamageByEntityEvent) event).getDamager() instanceof Player) {
            swordHit((EntityDamageByEntityEvent) event, (Player) ((EntityDamageByEntityEvent) event).getDamager());
        }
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
        if (ownsTalisman(player, "tal_hawk") && Math.random() < hawkDodgeChance) {
            event.setCancelled(true);
            player.sendTip("§b✦ Талисман Ястреба уклонил вас от удара!");
            return;
        }
        if (ownsTalisman(player, "tal_aegis") && aegisReduction > 0) {
            event.setDamage((float) (event.getDamage() * (1.0 - aegisReduction)));
        }
        if (hasSphere(player, "sph_shadow") && Math.random() < dodgeChance) {
            event.setCancelled(true);
            player.sendTip("§5Вы уклонились от удара!");
            return;
        }
        if (hasSphere(player, "sph_magma") && attacker != null && attacker != player && igniteSeconds > 0) {
            attacker.setOnFire(igniteSeconds);
        }
    }

    private void swordHit(EntityDamageByEntityEvent event, Player attacker) {
        Catalog.Def def = defOf(attacker.getInventory().getItemInHand());
        if (ownsTalisman(attacker, "tal_warlord") && warlordCritChance > 0
                && Math.random() < warlordCritChance) {
            event.setDamage(event.getDamage() + (float) warlordCritBonus);
            attacker.sendTip("§c✦ Критический удар талисмана Воителя!");
        }
        if (def == null || def.kind != Catalog.Kind.SWORD) {
            return;
        }
        Entity target = event.getEntity();
        switch (def.id) {
            case "swd_rage":
                target.setOnFire(4);
                break;
            case "swd_frost":
                target.addEffect(Effect.getEffect(Catalog.SLOWNESS).setDuration(60).setAmplifier(1));
                break;
            case "swd_shadow":
                attacker.addEffect(Effect.getEffect(Catalog.SPEED).setDuration(60).setAmplifier(1));
                if (Math.random() < 0.15) {
                    target.addEffect(Effect.getEffect(15).setDuration(40).setAmplifier(0));
                }
                break;
            case "swd_netherite":
                if (Math.random() < 0.25) {
                    target.addEffect(Effect.getEffect(20).setDuration(60).setAmplifier(0));
                }
                break;
            case "swd_thunder":
                if (Math.random() < 0.20) {
                    event.setDamage(event.getDamage() + 4);
                    attacker.sendTip("§e⚡ Удар молнии!");
                }
                break;
            default:
                break;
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
        if (def == null || (def.kind != Catalog.Kind.SPHERE && def.kind != Catalog.Kind.POTION)) {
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
        abilityCooldown.remove(event.getPlayer().getUniqueId());
    }

    // ------------------------------------------------------------------------------------ chest menu
    /** What the chest window shows now. */
    private record Page(String type, String arg) {
        static final Page MAIN = new Page("main", "");
    }

    private String coins(Player player) {
        long balance = wallet.balance(player.getUniqueId());
        return balance < 0 ? "§cнедоступен" : "§e" + String.format(Locale.ROOT, "%,d", balance).replace(',', ' ');
    }

    private Item icon(Catalog.Def def, Item fallback) {
        Item item = make(def, 1);
        return item != null ? item : fallback;
    }

    private void go(Player player, Page page) {
        ChestWindow window = chest.window(player);
        if (window == null) {
            return;
        }
        window.state = page;
        chest.redraw(player);
    }

    private void drawPage(Player player, ChestWindow window) {
        Page page = window.state instanceof Page ? (Page) window.state : Page.MAIN;
        window.set(4, ChestIcons.make(ChestIcons.gold(), "§l§eБаланс NexCoin", "§f" + coins(player)), null);
        window.set(49, ChestIcons.make(ChestIcons.barrier(), "§cЗакрыть"), p -> chest.close(p));
        switch (page.type()) {
            case "cat":
                drawCategory(player, window, Catalog.Kind.valueOf(page.arg()));
                break;
            case "sets":
                drawSets(player, window);
                break;
            case "set":
                drawSet(player, window, page.arg());
                break;
            case "buy":
                drawConfirm(player, window, page.arg());
                break;
            default:
                drawMain(player, window);
                break;
        }
    }

    private void drawMain(Player player, ChestWindow window) {
        window.set(13, ChestIcons.make(ChestIcons.named("minecraft:nether_star", 399, 0), "§l§dДОНАТ-МАГАЗИН NEXORA",
                "§7Сферы, талисманы, зелья,", "§7мечи и броня за NexCoin.", "", "§8Выбери раздел ниже."), null);
        section(window, 20, "sph_titan", "§l§bСФЕРЫ", "§7Эффекты в левой руке", Catalog.Kind.SPHERE);
        section(window, 22, "tal_aegis", "§l§6ТАЛИСМАНЫ", "§7Работают, пока лежат в инвентаре", Catalog.Kind.TALISMAN);
        section(window, 24, "pot_heal", "§l§dЗЕЛЬЯ", "§7Выпить по ПКМ", Catalog.Kind.POTION);
        section(window, 30, "swd_rage", "§l§cМЕЧИ", "§7Особый эффект при ударе", Catalog.Kind.SWORD);
        window.set(32, ChestIcons.make(icon(Catalog.get("arm_dragon_chest"), ChestIcons.paper()), "§l§9БРОНЯ",
                "§75 комплектов по 4 части", "§7Бонус за полный комплект"), p -> go(p, new Page("sets", "")));
    }

    private void section(ChestWindow window, int slot, String itemId, String name, String note, Catalog.Kind kind) {
        window.set(slot, ChestIcons.make(icon(Catalog.get(itemId), ChestIcons.paper()), name, note, "",
                "§8Предметов: §f" + Catalog.of(kind).size()), p -> go(p, new Page("cat", kind.name())));
    }

    private void backTo(ChestWindow window, Page page) {
        window.set(45, ChestIcons.make(ChestIcons.arrow(), "§l§7← Назад"), p -> go(p, page));
    }

    private static final int[] GRID = {11, 13, 15, 29, 31, 33};

    private void drawCategory(Player player, ChestWindow window, Catalog.Kind kind) {
        List<Catalog.Def> defs = Catalog.of(kind);
        for (int i = 0; i < defs.size() && i < GRID.length; i++) {
            Catalog.Def def = defs.get(i);
            window.set(GRID[i], itemButton(def), p -> go(p, new Page("buy", def.id)));
        }
        backTo(window, Page.MAIN);
    }

    private Item itemButton(Catalog.Def def) {
        Item base = icon(def, ChestIcons.paper());
        List<String> lore = new ArrayList<>();
        for (String line : def.lore) {
            lore.add(line);
        }
        lore.add("");
        lore.add(def.rarityLine());
        lore.add("§7Цена: §e" + price(def) + " NexCoin");
        lore.add("§aНажми, чтобы купить");
        return ChestIcons.make(base, def.name, lore.toArray(new String[0]));
    }

    private void drawSets(Player player, ChestWindow window) {
        int[] slots = {11, 13, 15, 29, 31};
        List<Catalog.ArmorSet> sets = Catalog.sets();
        for (int i = 0; i < sets.size() && i < slots.length; i++) {
            Catalog.ArmorSet set = sets.get(i);
            int total = 0;
            for (Catalog.Def piece : Catalog.piecesOf(set.id)) {
                total += price(piece);
            }
            List<String> lore = new ArrayList<>();
            lore.add("§7Бонус полного комплекта:");
            for (String line : set.bonusLines) {
                lore.add(line);
            }
            lore.add("");
            lore.add("§7Комплект: §e" + setPrice(set.id) + " NexCoin §8(по частям " + total + ")");
            lore.add("§aНажми, чтобы открыть");
            Catalog.Def chestPiece = Catalog.piecesOf(set.id).get(1);
            window.set(slots[i], ChestIcons.make(icon(chestPiece, ChestIcons.paper()),
                    "§l" + set.color + "Комплект «" + set.adjMasc + "»", lore.toArray(new String[0])),
                    p -> go(p, new Page("set", set.id)));
        }
        backTo(window, Page.MAIN);
    }

    private int setPrice(String setId) {
        int total = 0;
        for (Catalog.Def piece : Catalog.piecesOf(setId)) {
            total += price(piece);
        }
        double discount = Math.max(0, Math.min(0.9, getConfig().getDouble("set-discount", 0.10)));
        return (int) Math.round(total * (1.0 - discount));
    }

    private void drawSet(Player player, ChestWindow window, String setId) {
        Catalog.ArmorSet set = Catalog.set(setId);
        if (set == null) {
            drawMain(player, window);
            return;
        }
        int[] slots = {19, 21, 23, 25};
        List<Catalog.Def> pieces = Catalog.piecesOf(setId);
        for (int i = 0; i < pieces.size() && i < slots.length; i++) {
            Catalog.Def piece = pieces.get(i);
            window.set(slots[i], itemButton(piece), p -> go(p, new Page("buy", piece.id)));
        }
        List<String> lore = new ArrayList<>();
        lore.add("§7Бонус полного комплекта:");
        for (String line : set.bonusLines) {
            lore.add(line);
        }
        window.set(13, ChestIcons.make(ChestIcons.named("minecraft:nether_star", 399, 0),
                "§l" + set.color + "Комплект «" + set.adjMasc + "»", lore.toArray(new String[0])), null);
        window.set(40, ChestIcons.make(ChestIcons.emeraldBlock(), "§a§lКупить весь комплект",
                "§7Цена: §e" + setPrice(setId) + " NexCoin", "§8Скидка за комплект"),
                p -> go(p, new Page("buy", "set:" + setId)));
        backTo(window, new Page("sets", ""));
    }

    private Page backOf(String arg) {
        if (arg.startsWith("set:")) {
            return new Page("set", arg.substring(4));
        }
        Catalog.Def def = Catalog.get(arg);
        if (def == null) {
            return Page.MAIN;
        }
        return def.kind == Catalog.Kind.ARMOR ? new Page("set", def.set) : new Page("cat", def.kind.name());
    }

    private void drawConfirm(Player player, ChestWindow window, String arg) {
        List<Catalog.Def> items = new ArrayList<>();
        long cost;
        String title;
        if (arg.startsWith("set:")) {
            items.addAll(Catalog.piecesOf(arg.substring(4)));
            cost = setPrice(arg.substring(4));
            Catalog.ArmorSet set = Catalog.set(arg.substring(4));
            title = set == null ? "Комплект" : "§l" + set.color + "Комплект «" + set.adjMasc + "»";
        } else {
            Catalog.Def def = Catalog.get(arg);
            if (def == null) {
                drawMain(player, window);
                return;
            }
            items.add(def);
            cost = price(def);
            title = def.name;
        }
        if (items.size() == 1) {
            window.set(22, itemButton(items.get(0)), null);
        } else {
            int[] slots = {19, 21, 23, 25};
            for (int i = 0; i < items.size() && i < slots.length; i++) {
                window.set(slots[i], ChestIcons.make(icon(items.get(i), ChestIcons.paper()), items.get(i).name), null);
            }
        }
        long balance = wallet.balance(player.getUniqueId());
        String state = !wallet.available() ? "§cКошелёк NexCoin недоступен"
                : balance >= cost ? "§7После покупки останется: §e" + (balance - cost) : "§cНе хватает: §e" + (cost - balance);
        window.set(38, ChestIcons.make(ChestIcons.emeraldBlock(), "§a§lКУПИТЬ", title, "§7Цена: §e" + cost + " NexCoin", state),
                p -> purchase(p, items, cost));
        window.set(42, ChestIcons.make(ChestIcons.redPane(), "§c§lОТМЕНА", "§7Вернуться назад"), p -> go(p, backOf(arg)));
        backTo(window, backOf(arg));
    }

    /** Takes the money and gives the items; the window stays open on the same page. */
    private void purchase(Player player, List<Catalog.Def> defs, long cost) {
        if (!wallet.available()) {
            player.sendMessage("§c✖ §fКошелёк NexCoin недоступен, покупка невозможна.");
            return;
        }
        List<Item> stacks = new ArrayList<>();
        for (Catalog.Def def : defs) {
            if (def.kind == Catalog.Kind.TALISMAN && ownsTalisman(player, def.id)) {
                player.sendMessage("§c✖ §fТалисман уже лежит у тебя в инвентаре.");
                return;
            }
            Item item = make(def, 1);
            if (item == null) {
                player.sendMessage("§c✖ §fПредмет не загружен на сервере. Сообщи администрации.");
                return;
            }
            stacks.add(item);
        }
        boolean room = stacks.size() == 1 ? player.getInventory().canAddItem(stacks.get(0))
                : player.getInventory().getSize() - player.getInventory().getContents().size() >= stacks.size();
        if (!room) {
            player.sendMessage("§c✖ §fНет места в инвентаре.");
            return;
        }
        if (wallet.balance(player.getUniqueId()) < cost) {
            player.sendMessage("§c✖ §fНе хватает NexCoin. Нужно: §e" + cost);
            return;
        }
        if (!wallet.take(player.getUniqueId(), cost)) {
            player.sendMessage("§c✖ §fНе удалось списать NexCoin.");
            return;
        }
        for (Item item : stacks) {
            player.getInventory().addItem(item);
        }
        player.sendMessage("§a✔ §fКуплено: " + (defs.size() == 1 ? defs.get(0).name : "комплект") + " §7за §e" + cost + " §7NexCoin");
        chest.redraw(player);
    }

    /**
     * Active skills are cast from the sphere held in the offhand.
     * Each skill has its own 60-second cooldown per player.
     */
    private void activateSphereAbility(Player player) {
        Catalog.Def sphere = sphereOf(player);
        if (sphere == null) {
            player.sendMessage("§cНадень сферу NEXORA в левую руку, чтобы использовать способность.");
            return;
        }
        long now = System.currentTimeMillis();
        Long until = abilityCooldown.get(player.getUniqueId());
        if (until != null && until > now) {
            long seconds = Math.max(1, (until - now + 999) / 1000);
            player.sendMessage("§e✦ Способность перезаряжается: §f" + seconds + " сек.");
            return;
        }

        switch (sphere.id) {
            case "sph_gale":
                player.addEffect(Effect.getEffect(Catalog.SPEED).setDuration(120).setAmplifier(2).setVisible(true));
                player.addEffect(Effect.getEffect(Catalog.JUMP).setDuration(120).setAmplifier(2).setVisible(true));
                break;
            case "sph_magma":
                player.addEffect(Effect.getEffect(Catalog.STRENGTH).setDuration(160).setAmplifier(1).setVisible(true));
                player.addEffect(Effect.getEffect(Catalog.FIRE_RES).setDuration(160).setAmplifier(0).setVisible(true));
                break;
            case "sph_lunar":
                player.addEffect(Effect.getEffect(Catalog.REGEN).setDuration(160).setAmplifier(2).setVisible(true));
                player.addEffect(Effect.getEffect(Catalog.ABSORPTION).setDuration(200).setAmplifier(1).setVisible(true));
                break;
            case "sph_shadow":
                player.addEffect(Effect.getEffect(14).setDuration(100).setAmplifier(0).setVisible(true));
                player.addEffect(Effect.getEffect(Catalog.SPEED).setDuration(120).setAmplifier(2).setVisible(true));
                break;
            case "sph_vampire":
                player.heal(6f);
                player.addEffect(Effect.getEffect(Catalog.STRENGTH).setDuration(120).setAmplifier(1).setVisible(true));
                break;
            case "sph_titan":
                player.addEffect(Effect.getEffect(Catalog.RESISTANCE).setDuration(160).setAmplifier(2).setVisible(true));
                player.addEffect(Effect.getEffect(Catalog.STRENGTH).setDuration(120).setAmplifier(1).setVisible(true));
                break;
            default:
                player.sendMessage("§cУ этой сферы пока нет активной способности.");
                return;
        }
        abilityCooldown.put(player.getUniqueId(), now + 60000L);
        player.sendMessage("§d✦ §fСпособность " + sphere.name + " §aактивирована! §7Перезарядка: 60 сек.");
    }

    // ---------------------------------------------------------------------------------------- command
    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) {
            if (sender instanceof Player) {
                chest.open((Player) sender, Page.MAIN);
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
                out.append("\n").append(def.rarityColor()).append(def.rarityName()).append(" §7")
                        .append(def.id).append(" §8— ").append(def.name).append(" §e").append(price(def));
            }
            sender.sendMessage(out.toString());
            return true;
        }
        if (sub.equals("ability") || sub.equals("skill")) {
            if (!(sender instanceof Player)) {
                sender.sendMessage("Команда доступна только игроку.");
                return true;
            }
            activateSphereAbility((Player) sender);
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
        sender.sendMessage("§e/donshop §7— меню, §e/donshop list§7, §e/donshop ability §7— способность сферы, §e/donshop give <игрок> <id> [кол-во]§7, §e/donshop reload");
        return true;
    }
}
