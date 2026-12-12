package ru.nexora.cases;

import cn.nukkit.Player;
import cn.nukkit.block.Block;
import cn.nukkit.event.EventHandler;
import cn.nukkit.event.Listener;
import cn.nukkit.event.player.PlayerInteractEvent;
import cn.nukkit.command.Command;
import cn.nukkit.command.CommandSender;
import cn.nukkit.form.element.ElementButton;
import cn.nukkit.form.handler.FormResponseHandler;
import cn.nukkit.form.window.FormWindow;
import cn.nukkit.form.window.FormWindowSimple;
import cn.nukkit.plugin.Plugin;
import cn.nukkit.plugin.PluginBase;
import cn.nukkit.math.Vector3;
import cn.nukkit.scheduler.Task;
import cn.nukkit.utils.Config;

import java.io.File;
import java.lang.reflect.Method;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

public final class NEXORACases extends PluginBase {
    private static final String[] CASES = {"donate", "donate_items", "nexcoin", "coins", "kits"};
    private static final Map<String, String> TITLES = Map.of(
        "donate", "§e§lКЕЙС ДОНАТА", "donate_items", "§d§lКЕЙС ДОНАТ-ПРЕДМЕТОВ",
        "nexcoin", "§6§lКЕЙС NEXCOIN", "coins", "§a§lКЕЙС МОНЕТ", "kits", "§b§lКЕЙС КИТОВ"
    );
    private Config keys;
    private Config history;
    private Config caseBlocks;
    private final Map<UUID, String> pendingChestAction = new HashMap<>();
    private final Map<String, String> registeredChests = new HashMap<>();
    private final Set<UUID> opening = new HashSet<>();
    private final Map<UUID, Vector3> openingCenters = new HashMap<>();
    private final Random random = new Random();
    private Roulette roulette;
    private ChestService chest;

    @Override
    public void onEnable() {
        if (!getDataFolder().exists()) getDataFolder().mkdirs();
        saveDefaultConfig();
        ensureCaseDefaults();
        keys = new Config(new File(getDataFolder(), "keys.yml"), Config.YAML);
        migrateLegacyKeys();
        history = new Config(new File(getDataFolder(), "history.yml"), Config.YAML);
        caseBlocks = new Config(new File(getDataFolder(), "case-blocks.yml"), Config.YAML);
        loadCaseBlocks();
        roulette = new Roulette(this);
        chest = new ChestService(this, "§l§dОТКРЫТИЕ КЕЙСА",
            getConfig().getInt("roulette.open-delay-ticks", 6),
            getConfig().getBoolean("roulette.swap-halves", false),
            getConfig().getBoolean("roulette.debug", false),
            roulette::draw);
        roulette.bind(chest);
        chest.register();
        getServer().getPluginManager().registerEvents(new Listener() {
            @EventHandler
            public void onChestInteract(PlayerInteractEvent event) {
                if (event.getAction() != PlayerInteractEvent.Action.RIGHT_CLICK_BLOCK) return;
                Player player = event.getPlayer();
                Block block = event.getBlock();
                if (block == null || (block.getId() != 54 && block.getId() != 146)) return;
                String location = chestKey(block);
                String pending = pendingChestAction.get(player.getUniqueId());
                if (pending != null) {
                    event.setCancelled(true);
                    pendingChestAction.remove(player.getUniqueId());
                    if ("remove".equals(pending)) {
                        if (registeredChests.remove(location) != null) {
                            saveCaseBlocks();
                            player.sendMessage("§aКейс-сундук удалён. Теперь это обычный сундук.");
                        } else player.sendMessage("§cНа этом сундуке кейс не установлен.");
                    } else {
                        registeredChests.put(location, pending);
                        saveCaseBlocks();
                        player.sendMessage("§aСундук успешно превращён в " + TITLES.get(pending) + "§a!");
                        player.sendMessage("§7Теперь игроки могут нажать на него, чтобы открыть кейс.");
                    }
                    return;
                }
                String caseId = registeredChests.get(location);
                if (caseId != null) {
                    event.setCancelled(true);
                    openingCenters.put(player.getUniqueId(), new Vector3(block.getX() + 0.5, block.getY() + 1.0, block.getZ() + 0.5));
                    openCase(player, caseId);
                }
            }
        }, this);
        getLogger().info("NEXORA Cases включён: пять отдельных кейсов — донат, донат-предметы, NexCoin, монеты и PvP-киты.");
    }

    @Override
    public void onDisable() {
        if (chest != null) chest.shutdown();
        if (keys != null) keys.save();
        if (history != null) history.save();
        if (caseBlocks != null) caseBlocks.save();
        opening.clear();
        openingCenters.clear();
        pendingChestAction.clear();
    }

    private boolean hasCasesAdminPermission(CommandSender sender) {
        // Nukkit/Bedrock permission metadata can fail to expose plugin nodes to OP players;
        // explicitly trust server operators while retaining the permission node for delegated admins.
        return sender.isOp() || sender.hasPermission("nexora.cases.admin");
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String cmd = command.getName().toLowerCase(Locale.ROOT);
        if (cmd.equals("cases")) {
            if (!(sender instanceof Player player)) {
                sender.sendMessage("Команда доступна игроку.");
                return true;
            }
            openMenu(player);
            return true;
        }
        if (cmd.equals("casecreate")) {
            if (!(sender instanceof Player player)) {
                sender.sendMessage("§cЭту команду нужно выполнить в игре.");
                return true;
            }
            if (!hasCasesAdminPermission(sender)) {
                sender.sendMessage("§cНедостаточно прав.");
                return true;
            }
            if (args.length != 1) {
                sender.sendMessage("§eИспользование: /casecreate <donate|donate_items|nexcoin|coins|kits|remove|cancel>");
                sender.sendMessage("§7После команды нажми ПКМ по обычному или ловушечному сундуку.");
                return true;
            }
            String requested = args[0].toLowerCase(Locale.ROOT);
            if (requested.equals("cancel") || requested.equals("отмена")) {
                pendingChestAction.remove(player.getUniqueId());
                sender.sendMessage("§7Создание кейса отменено.");
                return true;
            }
            String action = requested.equals("remove") || requested.equals("удалить")
                ? "remove" : normalizeCase(requested);
            if (action == null) {
                sender.sendMessage("§cТип: donate, donate_items, nexcoin, coins, kits или remove.");
                return true;
            }
            pendingChestAction.put(player.getUniqueId(), action);
            sender.sendMessage(action.equals("remove")
                ? "§eНажми ПКМ по сундуку с кейсом, чтобы убрать привязку."
                : "§aВыбран " + TITLES.get(action) + "§a. Нажми ПКМ по сундуку, чтобы превратить его в кейс.");
            sender.sendMessage("§7Отмена: §f/casecreate cancel");
            return true;
        }
        if (cmd.equals("casekey")) {
            if (!sender.hasPermission("nexora.cases.admin")) {
                sender.sendMessage("§cНедостаточно прав.");
                return true;
            }
            if (args.length < 3) {
                sender.sendMessage("§eИспользование: /casekey give|take|set <игрок> <donate|donate_items|nexcoin|coins|kits> [количество]");
                return true;
            }
            String action = args[0].toLowerCase(Locale.ROOT);
            Player target = getServer().getPlayer(args[1]);
            String caseId = normalizeCase(args[2]);
            if (target == null || caseId == null) {
                sender.sendMessage("§cИгрок должен быть онлайн, а тип кейса: donate, donate_items, nexcoin, coins или kits.");
                return true;
            }
            int amount = 1;
            if (args.length >= 4) {
                try { amount = Math.max(1, Integer.parseInt(args[3])); }
                catch (NumberFormatException ex) { sender.sendMessage("§cКоличество должно быть числом."); return true; }
            }
            String path = "players." + target.getUniqueId() + "." + caseId;
            int current = keys.getInt(path, 0);
            if (action.equals("give")) keys.set(path, current + amount);
            else if (action.equals("take")) keys.set(path, Math.max(0, current - amount));
            else if (action.equals("set")) keys.set(path, amount);
            else { sender.sendMessage("§cДействие: give, take или set."); return true; }
            keys.save();
            sender.sendMessage("§aКлючи кейса " + caseId + " обновлены. Теперь: " + keys.getInt(path, 0));
            target.sendMessage("§aТвои ключи кейса " + TITLES.get(caseId) + "§a: " + keys.getInt(path, 0));
            return true;
        }
        return false;
    }


    private void ensureCaseDefaults() {
        boolean changed = false;
        String[] rankIds = {"nova", "pulse", "vortex", "eclipse", "astral", "phantom", "sovereign", "infinity"};
        String[] rankNames = {"ВИП", "ПРЕМИУМ", "КРЕАТИВ", "КОРОЛЬ", "ФЕНИКС", "ГРИФЕР", "МАГИСТР", "СОЗДАТЕЛЬ"};
        List<Map> donateRewards = getConfig().getMapList("cases.donate.rewards");
        if (donateRewards.isEmpty()) {
            for (Map reward : getConfig().getMapList("cases.keys.rewards"))
                if ("donate_rank".equalsIgnoreCase(String.valueOf(reward.get("type")))) donateRewards.add(reward);
            if (donateRewards.isEmpty()) {
                int[] weights = {24,20,16,12,9,7,5,2};
                for(int i=0;i<rankIds.length;i++){Map<String,Object> r=new LinkedHashMap<>();r.put("name","Привилегия "+rankNames[i]);r.put("weight",weights[i]);r.put("type","donate_rank");r.put("rank",rankIds[i]);donateRewards.add(r);}
            }
            getConfig().set("cases.donate.rewards",donateRewards);changed=true;
        }
        List<Map> donorItems = getConfig().getMapList("cases.donate_items.rewards");
        boolean legacyItems = donorItems.isEmpty();
        if (!legacyItems) {
            for (Map reward : donorItems) {
                Object commands = reward.get("commands");
                if (commands != null && (commands.toString().contains("t_deep") || commands.toString().contains("o_abyss")
                        || commands.toString().contains("s_frost") || commands.toString().contains("a_shadow"))) {
                    legacyItems = true;
                    break;
                }
            }
        }
        if (legacyItems) {
            donorItems = itemRewards();
            getConfig().set("cases.donate_items.rewards", donorItems);
            changed = true;
        }
        if(getConfig().getMapList("cases.nexcoin.rewards").isEmpty()){
            List<Map> rewards=new ArrayList<>();int[] amounts={10,25,50,100,200,350,500,750,1000,1500,2500,5000};int[] weights={20,18,16,14,10,8,6,4,3,2,1,1};
            for(int i=0;i<amounts.length;i++){Map<String,Object> r=new LinkedHashMap<>();r.put("name",amounts[i]+" NEXCoins");r.put("weight",weights[i]);r.put("type","nexcoins");r.put("amount",amounts[i]);r.put("icon","minecraft:gold_ingot");rewards.add(r);}
            getConfig().set("cases.nexcoin.rewards",rewards);changed=true;
        }
        if(getConfig().getMapList("cases.coins.rewards").isEmpty()){
            List<Map> rewards=new ArrayList<>();int[] amounts={100,250,500,1000,2500,5000,10000};int[] weights={24,20,16,12,8,5,2};
            for(int i=0;i<amounts.length;i++){Map<String,Object> r=new LinkedHashMap<>();r.put("name",amounts[i]+" монет");r.put("weight",weights[i]);r.put("type","coins");r.put("amount",amounts[i]);r.put("icon","minecraft:gold_nugget");rewards.add(r);}
            getConfig().set("cases.coins.rewards",rewards);changed=true;
        }
        if(getConfig().getMapList("cases.kits.rewards").isEmpty()){
            String[] ids={"start","daily","nova","pulse","vortex","eclipse","astral","phantom","sovereign","infinity"};
            String[] names={"Стартовый кит","Ежедневный кит","Кит ВИП","Кит ПРЕМИУМ","Кит КРЕАТИВ","Кит КОРОЛЬ","Кит ФЕНИКС","Кит ГРИФЕР","Кит МАГИСТР","Кит СОЗДАТЕЛЬ"};
            int[] weights={24,22,16,12,9,7,5,3,2,1};List<Map> rewards=new ArrayList<>();
            for(int i=0;i<ids.length;i++){Map<String,Object> r=new LinkedHashMap<>();r.put("name",names[i]);r.put("weight",weights[i]);r.put("type","pvp_kit");r.put("kit",ids[i]);r.put("icon","minecraft:chest");rewards.add(r);}
            getConfig().set("cases.kits.rewards",rewards);changed=true;
        }
        getConfig().set("cases.keys",null);getConfig().set("cases.items",null);getConfig().set("cases.nexcoins",null);getConfig().set("cases.auras",null);
        if(changed)saveConfig();
    }

    private void migrateLegacyKeys() {
        cn.nukkit.utils.ConfigSection players = keys.getSection("players");
        if (players == null) return;

        boolean changed = false;
        for (String id : players.getKeys(false)) {
            String base = "players." + id + ".";

            // Config#getInt(path, default) in some Nukkit builds can still
            // dereference a null ConfigSection value for absent nested keys.
            // Read raw values and parse them defensively instead.
            int donate = safeKeyCount(base + "donate") + safeKeyCount(base + "keys");
            int items = safeKeyCount(base + "donate_items") + safeKeyCount(base + "items");
            int nexcoin = safeKeyCount(base + "nexcoin") + safeKeyCount(base + "nexcoins");

            if (keys.exists(base + "keys") || keys.exists(base + "items") || keys.exists(base + "nexcoins")) {
                changed = true;
            }
            if (donate > 0) keys.set(base + "donate", donate);
            if (items > 0) keys.set(base + "donate_items", items);
            if (nexcoin > 0) keys.set(base + "nexcoin", nexcoin);

            keys.set(base + "keys", null);
            keys.set(base + "items", null);
            keys.set(base + "nexcoins", null);
        }
        if (changed) keys.save();
    }

    private int safeKeyCount(String path) {
        return number(keys.get(path), 0);
    }

    /** Rewards from the current NEXORA_Artifacts catalog. */
    private List<Map> itemRewards() {
        Object[][] table = {
            {"sph_gale", "§b§lСфера Вихря", 30, "nexora:sph_gale"},
            {"sph_magma", "§6§lСфера Магмы", 22, "nexora:sph_magma"},
            {"sph_lunar", "§f§lЛунная сфера", 20, "nexora:sph_lunar"},
            {"sph_shadow", "§5§lСфера Тени", 14, "nexora:sph_shadow"},
            {"sph_vampire", "§c§lСфера Вампира", 8, "nexora:sph_vampire"},
            {"sph_titan", "§6§lСфера Титана", 5, "nexora:sph_titan"},
            {"tal_hawk", "§b§lТалисман Ястреба", 28, "nexora:tal_hawk"},
            {"tal_aqua", "§3§lТалисман Водолаза", 24, "nexora:tal_aqua"},
            {"tal_miner", "§6§lТалисман Шахтёра", 20, "nexora:tal_miner"},
            {"tal_satiety", "§e§lТалисман Сытости", 20, "nexora:tal_satiety"},
            {"tal_aegis", "§9§lТалисман Эгиды", 12, "nexora:tal_aegis"},
            {"tal_warlord", "§c§lТалисман Воителя", 8, "nexora:tal_warlord"},
            {"pot_rage", "§c§lЗелье Ярости", 40, "nexora:pot_rage"},
            {"pot_swift", "§b§lЗелье Стремительности", 38, "nexora:pot_swift"},
            {"pot_stone", "§7§lЗелье Каменной кожи", 35, "nexora:pot_stone"},
            {"pot_heal", "§d§lЭликсир Жизни", 30, "nexora:pot_heal"},
            {"pot_dive", "§9§lЗелье Глубины", 25, "nexora:pot_dive"},
            {"pot_fire", "§6§lОгненная душа", 22, "nexora:pot_fire"},
            {"swd_rage", "§c§lМеч Ярости", 10, "minecraft:netherite_sword"},
            {"swd_frost", "§b§lЛедяной клинок", 8, "minecraft:netherite_sword"},
            {"swd_shadow", "§5§lМеч Теней", 7, "minecraft:netherite_sword"},
            {"swd_thunder", "§e§lКлинок Грома", 5, "minecraft:netherite_sword"},
            {"swd_netherite", "§8§lНезеритовый меч", 3, "minecraft:netherite_sword"},
            {"arm_dragon_chest", "§c§lДраконий нагрудник", 8, "minecraft:netherite_chestplate"},
            {"arm_frost_chest", "§b§lЛедяной нагрудник", 7, "minecraft:netherite_chestplate"},
            {"arm_shadow_chest", "§5§lТеневой нагрудник", 5, "minecraft:netherite_chestplate"},
            {"arm_royal_chest", "§6§lКоролевский нагрудник", 3, "minecraft:netherite_chestplate"},
            {"arm_netherite_chest", "§8§lНезеритовый нагрудник", 2, "minecraft:netherite_chestplate"}
        };
        List<Map> list = new ArrayList<>();
        for (Object[] row : table) {
            Map<String, Object> reward = new LinkedHashMap<>();
            reward.put("name", row[1]);
            reward.put("weight", row[2]);
            reward.put("type", "command");
            reward.put("commands", List.of("donshop give %player% " + row[0]));
            reward.put("icon", row[3]);
            list.add(reward);
        }
        return list;
    }

    private Map<String, Object> commandReward(String name, String rarity, int weight, String command) {
        Map<String, Object> reward = new LinkedHashMap<>();
        reward.put("name", name);
        reward.put("rarity", rarity);
        reward.put("weight", weight);
        reward.put("type", "command");
        reward.put("commands", List.of(command));
        return reward;
    }

    private String chestKey(Block block) {
        return block.getLevel().getName() + "|" + block.getX() + "|" + block.getY() + "|" + block.getZ();
    }

    private void loadCaseBlocks() {
        registeredChests.clear();
        for (String entry : caseBlocks.getStringList("locations")) {
            String[] parts = entry.split("\\|", 5);
            if (parts.length != 5) continue;
            String caseId = normalizeCase(parts[4]);
            if (caseId != null) registeredChests.put(parts[0] + "|" + parts[1] + "|" + parts[2] + "|" + parts[3], caseId);
        }
    }

    private void saveCaseBlocks() {
        List<String> entries = new ArrayList<>();
        for (Map.Entry<String, String> entry : registeredChests.entrySet()) {
            entries.add(entry.getKey() + "|" + entry.getValue());
        }
        caseBlocks.set("locations", entries);
        caseBlocks.save();
        Plugin floating = getServer().getPluginManager().getPlugin("NEXORA_FloatingText");
        if (floating != null && floating.isEnabled()) {
            try { floating.getClass().getMethod("refreshCaseHolograms").invoke(floating); }
            catch (ReflectiveOperationException ignored) { }
        }
    }

    private String normalizeCase(String value) {
        String v = value.toLowerCase(Locale.ROOT);
        return switch (v) {
            case "donate", "keys", "key", "ключи", "ключей", "донат", "привилегия", "привилегии" -> "donate";
            case "nexcoins", "nexcoin", "nex", "некскоины" -> "nexcoin";
            case "items", "item", "предметы", "донатпредметы", "донат-предметы", "donate_items" -> "donate_items";
            case "coins", "монеты", "монет" -> "coins";
            case "kits", "kit", "киты", "кит" -> "kits";
            default -> null;
        };
    }

    private void openMenu(Player player) {
        FormWindowSimple form = new FormWindowSimple("§l§0NEXORA §8| §dКЕЙСЫ",
            "§8━━━━━━━━━━━━━━━━━━\n§d✦ §lNEXORA CASES\n§7Выбирай кейс и испытай удачу!\n\n"
                + "§fУ каждого кейса свой ключ.\n§7Ключи разных типов не смешиваются.\n"
                + "§8━━━━━━━━━━━━━━━━━━\n§7Выбери кейс ниже:");
        String[] subtitles = {"§7Донат-привилегии разных уровней","§7Предметы из донат-магазина","§7От 10 до 5 000 NEXCoins","§7Обычная игровая валюта","§7Наборы из NEXORA_PvP"};
        for (int i = 0; i < CASES.length; i++) {
            String id = CASES[i];
            int amount = keys.getInt("players." + player.getUniqueId() + "." + id, 0);
            form.addButton(new ElementButton(TITLES.get(id) + "\n" + subtitles[i] + "\n§f✦ Ключей: §a" + amount));
        }
        form.addButton(new ElementButton("§e§lИСТОРИЯ ОТКРЫТИЙ\n§7Твои последние 30 наград"));
        form.addButton(new ElementButton("§8Закрыть меню"));
        form.addHandler(FormResponseHandler.withoutPlayer(ignored -> {
            if (form.wasClosed() || !player.isOnline()) return;
            int choice = form.getResponse().getClickedButtonId();
            if (choice >= 0 && choice < CASES.length) openCase(player, CASES[choice]);
            else if (choice == CASES.length) openHistory(player);
        }));
        player.showFormWindow((FormWindow) form);
    }

    private void openHistory(Player player) {
        List<String> entries = history.getStringList("players." + player.getUniqueId());
        StringBuilder body = new StringBuilder("§7Последние открытия кейсов:\n\n");
        if (entries.isEmpty()) body.append("§8История пока пуста.");
        else {
            for (String entry : entries) body.append("§f").append(entry).append("\n");
        }
        FormWindowSimple form = new FormWindowSimple("§l§0NEXORA §8| §fИСТОРИЯ", body.toString());
        form.addButton(new ElementButton("§7Назад к кейсам"));
        form.addHandler(FormResponseHandler.withoutPlayer(ignored -> {
            if (!form.wasClosed() && player.isOnline()) openMenu(player);
        }));
        player.showFormWindow((FormWindow) form);
    }

    private void openCase(Player player, String caseId) {
        String keyPath = "players." + player.getUniqueId() + "." + caseId;
        int amount = keys.getInt(keyPath, 0);
        if (amount <= 0) {
            player.sendMessage("§cУ тебя нет ключа от этого кейса.");
            openMenu(player);
            return;
        }
        List<Map> rewards = getConfig().getMapList("cases." + caseId + ".rewards");
        if (rewards.isEmpty()) {
            player.sendMessage("§cВ этом кейсе пока нет наград. Сообщи администрации.");
            return;
        }
        String description = switch (caseId) {
            case "donate" -> "§7Донат-привилегии от ВИП до СОЗДАТЕЛЯ.\n§7Редкие ранги выпадают значительно реже.";
            case "donate_items" -> "§7Предметы из донат-магазина: артефакты,\n§7талисманы, оружие, броня и эликсиры.";
            case "nexcoin" -> "§7Премиальная валюта NEXORA.\n§7Главный приз — §65 000 NEXCoins§7.";
            case "coins" -> "§7Обычные монеты сервера.\n§7Можно получить крупную сумму на баланс.";
            case "kits" -> "§7PvP-наборы из NEXORA_PvP.\n§7Выигранный кит выдаётся сразу, без ожидания КД.";
            default -> "§7Открой кейс и испытай удачу!";
        };
        FormWindowSimple confirm = new FormWindowSimple(TITLES.get(caseId),
            "§8━━━━━━━━━━━━━━━━━━\n" + description + "\n\n"
                + "§fТвои ключи: §a" + amount + "\n"
                + "§7Наград в кейсе: §f" + rewards.size() + "\n"
                + "§8Ключ спишется один раз при запуске рулетки.");
        confirm.addButton(new ElementButton("§a§lОТКРЫТЬ КЕЙС\n§7Запустить анимацию"));
        confirm.addButton(new ElementButton("§bПосмотреть все награды\n§7Шансы и редкости"));
        confirm.addButton(new ElementButton("§7Назад к кейсам"));
        confirm.addHandler(FormResponseHandler.withoutPlayer(ignored -> {
            if (confirm.wasClosed() || !player.isOnline()) return;
            int choice = confirm.getResponse().getClickedButtonId();
            if (choice == 0) startOpening(player, caseId);
            else if (choice == 1) openRewardPreview(player, caseId);
            else openMenu(player);
        }));
        player.showFormWindow((FormWindow) confirm);
    }

    private void openRewardPreview(Player player, String caseId) {
        List<Map> rewards = getConfig().getMapList("cases." + caseId + ".rewards");
        long totalWeight = 0;
        for (Map reward : rewards) totalWeight += Math.max(0, number(reward.get("weight"), 1));
        StringBuilder body = new StringBuilder("§7Все возможные награды и их примерные шансы:\n\n");
        for (Map reward : rewards) {
            int weight = Math.max(0, number(reward.get("weight"), 1));
            double chance = totalWeight <= 0 ? 0.0 : (double) weight * 100.0 / totalWeight;
            Roulette.Rarity rarity = Roulette.rarityOf(weight, totalWeight);
            String name = String.valueOf(reward.getOrDefault("name", "Сюрприз"));
            body.append(rarity.color).append("✦ ").append(name)
                .append("\n§8Редкость: ").append(rarity.color).append(rarity.title)
                .append(" §8| §7Шанс: §f")
                .append(String.format(Locale.US, "%.2f", chance)).append("%\n\n");
        }
        FormWindowSimple preview = new FormWindowSimple("§l§0NEXORA §8| §fНАГРАДЫ", body.toString());
        preview.addButton(new ElementButton("§7Назад к кейсу"));
        preview.addHandler(FormResponseHandler.withoutPlayer(ignored -> {
            if (!preview.wasClosed() && player.isOnline()) openCase(player, caseId);
        }));
        player.showFormWindow((FormWindow) preview);
    }

    private void startOpening(Player player, String caseId) {
        UUID uuid = player.getUniqueId();
        if (!opening.add(uuid)) {
            player.sendMessage("§cКейс уже открывается.");
            return;
        }
        openingCenters.putIfAbsent(uuid, new Vector3(player.getX(), player.getY() + 1.0, player.getZ()));
        String keyPath = "players." + uuid + "." + caseId;
        int amount = keys.getInt(keyPath, 0);
        if (amount <= 0) {
            opening.remove(uuid);
            openingCenters.remove(uuid);
            player.sendMessage("§cУ тебя больше нет ключа от этого кейса.");
            return;
        }
        List<Map> rewards = getConfig().getMapList("cases." + caseId + ".rewards");
        String missingProvider = missingRewardProvider(rewards);
        if (missingProvider != null) {
            opening.remove(uuid);
            openingCenters.remove(uuid);
            player.sendMessage("§cНаграды этого кейса временно недоступны: " + missingProvider + ". Ключ не потрачен.");
            return;
        }
        Map reward = chooseReward(rewards);
        if (reward == null) {
            opening.remove(uuid);
            openingCenters.remove(uuid);
            player.sendMessage("§cНе удалось выбрать награду. Попробуй позже.");
            return;
        }
        keys.set(keyPath, amount - 1);
        keys.save();
        String rewardName = String.valueOf(reward.getOrDefault("name", "Сюрприз"));
        Vector3 center = openingCenters.get(uuid);
        roulette.start(player, TITLES.get(caseId), rewards, reward, center,
            () -> {
                try {
                    grantReward(player, caseId, reward);
                    saveHistory(player, caseId, rewardName);
                    announce(player, caseId, rewards, reward, rewardName);
                    if (player.isOnline()) player.sendMessage("§8[§dNEXORA§8] §aТвоя награда: §f" + rewardName);
                } catch (RuntimeException error) {
                    getLogger().warning("Ошибка выдачи награды " + rewardName + " игроку " + player.getName() + ": " + error.getMessage());
                }
            },
            () -> {
                opening.remove(uuid);
                openingCenters.remove(uuid);
            });
    }

    private String missingRewardProvider(List<Map> rewards) {
        for (Map reward : rewards) {
            String type = String.valueOf(reward.getOrDefault("type", "command")).toLowerCase(Locale.ROOT);
            String provider = switch(type) {
                case "donate_rank", "nexcoins" -> "NEXORA_Donate";
                case "coins" -> "NEXORA_Survival";
                case "pvp_kit" -> "NEXORA_PvP";
                default -> null;
            };
            if(provider!=null){Plugin plugin=getServer().getPluginManager().getPlugin(provider);if(plugin==null||!plugin.isEnabled())return provider;}
            Object commands=reward.get("commands");
            if(commands instanceof List<?> list)for(Object raw:list)if(String.valueOf(raw).startsWith("donshop ")){
                Plugin shop=getServer().getPluginManager().getPlugin("NEXORA_Artifacts");if(shop==null||!shop.isEnabled())return "NEXORA_Artifacts";
            }
        }return null;
    }

    /** Announces epic and legendary prizes to everyone; each case and rarity can be toggled in config. */
    private void announce(Player player, String caseId, List<Map> rewards, Map reward, String rewardName) {
        if (!getConfig().getBoolean("broadcast-rare.enabled", true)
                || !getConfig().getBoolean("broadcast-rare." + caseId, true)) return;
        long total = 0;
        for (Map each : rewards) total += Math.max(0, number(each.get("weight"), 1));
        Roulette.Rarity rarity = Roulette.rarityOf(Math.max(0, number(reward.get("weight"), 1)), total);
        if (rarity == Roulette.Rarity.LEGENDARY) {
            getServer().broadcastMessage("§8[§dNEXORA§8] §f" + player.getName()
                + " §7выбил §6§lЛЕГЕНДАРНУЮ §7награду §f" + rewardName
                + " §7из §f" + TITLES.get(caseId) + "§7!");
        } else if (rarity == Roulette.Rarity.EPIC && getConfig().getBoolean("broadcast-rare.epic", true)) {
            getServer().broadcastMessage("§8[§dNEXORA§8] §f" + player.getName()
                + " §7выбил §d§lЭПИЧЕСКУЮ §7награду §f" + rewardName
                + " §7из §f" + TITLES.get(caseId) + "§7!");
        }
    }

    private Map chooseReward(List<Map> rewards) {
        long total = 0;
        for (Map reward : rewards) total += Math.max(0, number(reward.get("weight"), 1));
        if (total <= 0) return null;
        long roll = ThreadLocalRandom.current().nextLong(total);
        for (Map reward : rewards) {
            roll -= Math.max(0, number(reward.get("weight"), 1));
            if (roll < 0) return reward;
        }
        return rewards.get(rewards.size() - 1);
    }

    private int number(Object value, int fallback) {
        if (value instanceof Number n) return n.intValue();
        try { return Integer.parseInt(String.valueOf(value)); }
        catch (Exception ignored) { return fallback; }
    }

    private void grantReward(Player player, String caseId, Map reward) {
        String type = String.valueOf(reward.getOrDefault("type", "command")).toLowerCase(Locale.ROOT);
        if (type.equals("nexcoins")) {
            Plugin donate=getServer().getPluginManager().getPlugin("NEXORA_Donate");long amount=Math.max(1L,number(reward.get("amount"),1));
            try{Object result=donate.getClass().getMethod("addNexCoins",UUID.class,long.class).invoke(donate,player.getUniqueId(),amount);
                if(Boolean.TRUE.equals(result))player.sendMessage("§6✦ Получено "+amount+" NEXCoins!");else player.sendMessage("§cНе удалось зачислить NEXCoins. Обратись к администрации.");
            }catch(ReflectiveOperationException error){getLogger().warning("NEXORA_Donate addNexCoins API error: "+error.getMessage());player.sendMessage("§cНе удалось зачислить NEXCoins. Обратись к администрации.");}return;
        }
        if (type.equals("coins")) {
            Plugin survival=getServer().getPluginManager().getPlugin("NEXORA_Survival");long amount=Math.max(1L,number(reward.get("amount"),1));
            try{survival.getClass().getMethod("deposit",UUID.class,long.class).invoke(survival,player.getUniqueId(),amount);player.sendMessage("§a✦ Получено "+amount+" монет на баланс!");}
            catch(ReflectiveOperationException error){getLogger().warning("NEXORA_Survival deposit API error: "+error.getMessage());player.sendMessage("§cНе удалось зачислить монеты. Обратись к администрации.");}return;
        }
        if (type.equals("pvp_kit")) {
            Plugin pvpPlugin=getServer().getPluginManager().getPlugin("NEXORA_PvP");String kitId=String.valueOf(reward.getOrDefault("kit",""));
            try{Object result=pvpPlugin.getClass().getMethod("grantCaseKit",Player.class,String.class).invoke(pvpPlugin,player,kitId);
                if(!Boolean.TRUE.equals(result))player.sendMessage("§cНе удалось выдать кит "+kitId+". Обратись к администрации.");}
            catch(ReflectiveOperationException error){getLogger().warning("NEXORA_PvP grantCaseKit API error: "+error.getMessage());player.sendMessage("§cНе удалось выдать кит. Обратись к администрации.");}return;
        }
        if (type.equals("case_key")) {
            String targetCase = normalizeCase(String.valueOf(reward.getOrDefault("case", "keys")));
            int amount = Math.max(1, number(reward.get("amount"), 1));
            if (targetCase == null) {
                player.sendMessage("§cНеверно настроена награда-ключ.");
                return;
            }
            String path = "players." + player.getUniqueId() + "." + targetCase;
            keys.set(path, keys.getInt(path, 0) + amount);
            keys.save();
            player.sendMessage("§aПолучено ключей кейса " + TITLES.get(targetCase) + "§a: +" + amount);
            return;
        }
        if (type.equals("donate_rank")) {
            String rank = String.valueOf(reward.getOrDefault("rank", ""));
            Plugin donate = getServer().getPluginManager().getPlugin("NEXORA_Donate");
            if (donate != null && donate.isEnabled()) {
                try {
                    Method method = donate.getClass().getMethod("grantRankIfHigher", UUID.class, String.class);
                    Object result = method.invoke(donate, player.getUniqueId(), rank);
                    if (Boolean.TRUE.equals(result)) {
                        player.sendMessage("§6✦ Поздравляем! Тебе повышена привилегия: §f" + reward.getOrDefault("name", rank));
                    } else {
                        player.sendMessage("§eЭта привилегия не выше твоей текущей. Ранг сохранён без изменений.");
                    }
                    return;
                } catch (ReflectiveOperationException | RuntimeException error) {
                    getLogger().warning("Не удалось проверить донат-ранг: " + error.getMessage());
                }
            }
            player.sendMessage("§cNEXORA_Donate недоступен. Награда не применена; сообщи администрации.");
            return;
        }
        if (type.equals("aura")) {
            int tier = Math.max(0, Math.min(9, number(reward.get("tier"), 0)));
            Plugin cosmetics = getServer().getPluginManager().getPlugin("NEXORA_Cosmetics");
            if (cosmetics != null && cosmetics.isEnabled()) {
                try {
                    Method method = cosmetics.getClass().getMethod("grantAuraTier", UUID.class, int.class);
                    Object result = method.invoke(cosmetics, player.getUniqueId(), tier);
                    if (Boolean.TRUE.equals(result)) return;
                    getLogger().warning("NEXORA_Cosmetics отклонил выдачу aura tier=" + tier
                        + " для " + player.getName());
                } catch (ReflectiveOperationException | RuntimeException error) {
                    getLogger().warning("Не удалось выдать ауру через NEXORA_Cosmetics: " + error.getMessage());
                }
            }
            player.sendMessage("§cNEXORA_Cosmetics не найден или не поддерживает выдачу аур. Награда не потеряна: сообщи администрации.");
            getLogger().warning("Aura reward not delivered for " + player.getName() + ", tier=" + tier);
            return;
        }
        Object commands = reward.get("commands");
        if (commands instanceof List<?> list) {
            for (Object raw : list) {
                String value = String.valueOf(raw).replace("%player%", player.getName());
                if (!value.isBlank()) getServer().dispatchCommand(getServer().getConsoleSender(), value);
            }
        } else {
            String value = String.valueOf(reward.getOrDefault("command", "")).replace("%player%", player.getName());
            if (!value.isBlank()) getServer().dispatchCommand(getServer().getConsoleSender(), value);
        }
    }

    private void saveHistory(Player player, String caseId, String name) {
        String path = "players." + player.getUniqueId();
        List<String> entries = history.getStringList(path);
        entries.add(0, new Date().toString() + " | " + caseId + " | " + name);
        while (entries.size() > 30) entries.remove(entries.size() - 1);
        history.set(path, entries);
        history.save();
    }

}
