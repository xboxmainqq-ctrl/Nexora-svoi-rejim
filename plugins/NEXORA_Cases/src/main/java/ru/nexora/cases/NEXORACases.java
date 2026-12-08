package ru.nexora.cases;

import cn.nukkit.Player;
import cn.nukkit.block.Block;
import cn.nukkit.event.EventHandler;
import cn.nukkit.event.Listener;
import cn.nukkit.event.player.PlayerInteractEvent;
import cn.nukkit.event.player.PlayerJoinEvent;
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
    private static final String[] CASES = {"keys", "nexcoins", "donate", "items"};
    private static final Map<String, String> TITLES = Map.of(
        "keys", "§bКЕЙС КЛЮЧЕЙ", "nexcoins", "§6КЕЙС NEXCOINS", "donate", "§6КЕЙС ДОНАТА",
        "items", "§dКЕЙС ДОНАТ-ПРЕДМЕТОВ"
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
        getServer().getPluginManager().registerEvents(new Listener() {
            @EventHandler
            public void onJoin(PlayerJoinEvent event) {
                getServer().getScheduler().scheduleDelayedTask(NEXORACases.this,
                    () -> deliverAllPending(event.getPlayer()), 20);
            }
        }, this);
        getLogger().info("NEXORA Cases включён. У каждого кейса отдельный ключ; незавершённые награды сохраняются.");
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
            if (!sender.hasPermission("nexora.cases.admin")) {
                sender.sendMessage("§cНедостаточно прав.");
                return true;
            }
            if (args.length != 1) {
                sender.sendMessage("§eИспользование: /casecreate <keys|nexcoins|donate|items|remove|cancel>");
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
                sender.sendMessage("§cТип: keys, nexcoins, donate, items или remove.");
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
                sender.sendMessage("§eИспользование: /casekey give|take|set <игрок> <keys|nexcoins|donate|items> [количество]");
                return true;
            }
            String action = args[0].toLowerCase(Locale.ROOT);
            Player target = getServer().getPlayer(args[1]);
            String caseId = normalizeCase(args[2]);
            if (target == null || caseId == null) {
                sender.sendMessage("§cИгрок должен быть онлайн, а тип кейса: keys, nexcoins, donate или items.");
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

        List<Map> coinRewards = new ArrayList<>();
        int[] amounts = {10, 25, 50, 100, 200, 350, 500, 750, 1000, 1500, 2500, 5000};
        int[] weights = {20, 18, 16, 14, 10, 8, 6, 4, 3, 2, 1, 1};
        for (int i = 0; i < amounts.length; i++) {
            coinRewards.add(commandReward(amounts[i] + " NEXCoins", "", weights[i],
                "nexcoin give %player% " + amounts[i]));
        }
        List<Map> existingCoins = getConfig().getMapList("cases.nexcoins.rewards");
        if (existingCoins.size() <= 3) {
            getConfig().set("cases.nexcoins.rewards", coinRewards);
            changed = true;
        }

        List<Map> donateRewards = new ArrayList<>();
        int[] donateWeights = {24, 20, 16, 12, 9, 7, 5, 2};
        for (int i = 0; i < rankIds.length; i++) {
            Map<String, Object> reward = new LinkedHashMap<>();
            reward.put("name", "Привилегия " + rankNames[i]);
            reward.put("weight", donateWeights[i]);
            reward.put("type", "donate_rank");
            reward.put("rank", rankIds[i]);
            donateRewards.add(reward);
        }
        List<Map> existingKeys = getConfig().getMapList("cases.keys.rewards");
        boolean keysHaveDonate = existingKeys.stream().anyMatch(reward -> "donate_rank".equalsIgnoreCase(String.valueOf(reward.get("type"))));
        if (!keysHaveDonate) {
            getConfig().set("cases.keys.rewards", new ArrayList<>(donateRewards));
            changed = true;
        }

        List<Map> existingDonate = getConfig().getMapList("cases.donate.rewards");
        boolean migrateDonate = existingDonate.isEmpty();
        if (!migrateDonate) {
            for (Map reward : existingDonate) {
                if (!"donate_rank".equalsIgnoreCase(String.valueOf(reward.get("type")))) {
                    migrateDonate = true;
                    break;
                }
            }
        }
        if (migrateDonate) {
            getConfig().set("cases.donate.rewards", donateRewards);
            changed = true;
        }

        if (getConfig().getMapList("cases.items.rewards").isEmpty()) {
            getConfig().set("cases.items.rewards", itemRewards());
            changed = true;
        }
        if (!getConfig().getBoolean("migrations.items-potions", false)) {
            List<Map> current = new ArrayList<>(getConfig().getMapList("cases.items.rewards"));
            boolean hasPotions = current.stream().anyMatch(reward -> {
                Object commands = reward.get("commands");
                return commands != null && commands.toString().contains(" p_");
            });
            if (!hasPotions) {
                for (Map reward : itemRewards()) {
                    if (String.valueOf(reward.get("commands")).contains(" p_")) current.add(reward);
                }
                getConfig().set("cases.items.rewards", current);
            }
            getConfig().set("migrations.items-potions", true);
            changed = true;
        }
        if (!getConfig().getBoolean("migrations.items-key", false)) {
            List<Map> keyRewards = new ArrayList<>(getConfig().getMapList("cases.keys.rewards"));
            boolean hasItemsKey = keyRewards.stream().anyMatch(reward ->
                "case_key".equalsIgnoreCase(String.valueOf(reward.get("type")))
                    && "items".equalsIgnoreCase(String.valueOf(reward.get("case"))));
            if (!hasItemsKey) {
                Map<String, Object> key = new LinkedHashMap<>();
                key.put("name", "Ключ от кейса ДОНАТ-ПРЕДМЕТОВ");
                key.put("weight", 14);
                key.put("type", "case_key");
                key.put("case", "items");
                key.put("amount", 1);
                key.put("icon", "minecraft:tripwire_hook");
                keyRewards.add(key);
                getConfig().set("cases.keys.rewards", keyRewards);
            }
            getConfig().set("migrations.items-key", true);
            changed = true;
        }

        getConfig().set("cases.kits", null);
        getConfig().set("cases.auras", null);
        changed = true;
        for (String caseId : CASES) {
            List<Map> rewards = getConfig().getMapList("cases." + caseId + ".rewards");
            boolean stripped = false;
            for (Map reward : rewards) {
                if (reward.remove("rarity") != null) stripped = true;
                Object rawName = reward.get("name");
                if (rawName != null) {
                    String name = String.valueOf(rawName);
                    String clean = name.replace("Обычная аура", "Аура искр")
                        .replace("Редкая аура", "Аура душ")
                        .replace("Абсолютная аура", "Аура абсолютного сияния");
                    if (!clean.equals(name)) {
                        reward.put("name", clean);
                        stripped = true;
                    }
                }
            }
            if (stripped) {
                getConfig().set("cases." + caseId + ".rewards", rewards);
                changed = true;
            }
        }

        if (changed) saveConfig();
    }

    /** The prizes of the donate items case: id in the donate shop, name, weight, icon. */
    private List<Map> itemRewards() {
        Object[][] table = {
            {"t_deep", "§3§lТалисман Глубин", 30, "nexora:t_deep"},
            {"t_wind", "§b§lТалисман Ветра", 26, "nexora:t_wind"},
            {"o_abyss", "§9§lСфера Бездны", 22, "nexora:o_abyss"},
            {"o_life", "§c§lСфера Жизни", 22, "nexora:o_life"},
            {"t_phoenix", "§6§lТалисман Феникса", 18, "nexora:t_phoenix"},
            {"o_storm", "§f§lСфера Бури", 18, "nexora:o_storm"},
            {"t_titan", "§c§lТалисман Титана", 16, "nexora:t_titan"},
            {"o_fury", "§6§lСфера Ярости", 14, "nexora:o_fury"},
            {"s_frost", "§b§lЛедяной Клык", 10, "minecraft:iron_sword"},
            {"s_dawn", "§6§lКлинок Рассвета", 9, "minecraft:golden_sword"},
            {"s_storm", "§e§lГромовой Раскол", 8, "minecraft:diamond_sword"},
            {"s_abyss", "§5§lКлинок Бездны", 6, "minecraft:netherite_sword"},
            {"a_shadow", "§8§lТеневая Кольчуга (комплект)", 6, "minecraft:chainmail_chestplate"},
            {"a_titan", "§b§lБроня Титана (комплект)", 4, "minecraft:diamond_chestplate"},
            {"a_dragon", "§5§lДоспех Дракона (комплект)", 3, "minecraft:netherite_chestplate"},
            {"t_immortal", "§d§lПечать Бессмертия", 3, "nexora:t_immortal"},
            {"p_cheetah", "§e§lЭликсир Гепарда ×3", 14, "nexora:p_cheetah"},
            {"p_miner", "§7§lГномий Самогон ×3", 14, "nexora:p_miner"},
            {"p_berserk", "§c§lНектар Берсерка ×3", 10, "nexora:p_berserk"},
            {"p_ghost", "§f§lЭктоплазма Призрака ×3", 9, "nexora:p_ghost"},
            {"p_dragon", "§5§lДыхание Дракона ×3", 7, "nexora:p_dragon"},
            {"p_phoenix", "§6§lСлеза Феникса ×3", 6, "nexora:p_phoenix"},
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
            case "keys", "key", "ключи", "ключей" -> "keys";
            case "nexcoins", "nexcoin", "nex", "некскоины" -> "nexcoins";
            case "donate", "донат", "привилегия", "привилегии" -> "donate";
            case "items", "item", "предметы", "донатпредметы", "донат-предметы" -> "items";
            default -> null;
        };
    }

    private void openMenu(Player player) {
        deliverAllPending(player);
        FormWindowSimple form = new FormWindowSimple("§l§0NEXORA §8| §fКЕЙСЫ",
            "§7У каждого кейса собственный ключ. Ключи не взаимозаменяемы.\n§7В кейсе ключей можно выиграть привилегии и ключ от кейса донат-предметов.");
        for (String id : CASES) {
            int amount = keys.getInt("players." + player.getUniqueId() + "." + id, 0);
            form.addButton(new ElementButton(TITLES.get(id) + "\n§7Твои ключи: §f" + amount));
        }
        form.addButton(new ElementButton("§eИСТОРИЯ ОТКРЫТИЙ\n§7Последние 30 наград"));
        form.addButton(new ElementButton("§cЗакрыть"));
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
        FormWindowSimple confirm = new FormWindowSimple(TITLES.get(caseId),
            "§7Ключей: §f" + amount + "\n§7Нажми «Открыть», чтобы запустить рулетку.\n§8Ключ спишется один раз перед началом анимации.");
        confirm.addButton(new ElementButton("§aОТКРЫТЬ КЕЙС"));
        confirm.addButton(new ElementButton("§7Назад"));
        confirm.addHandler(FormResponseHandler.withoutPlayer(ignored -> {
            if (confirm.wasClosed() || !player.isOnline()) return;
            if (confirm.getResponse().getClickedButtonId() == 0) startOpening(player, caseId);
            else openMenu(player);
        }));
        player.showFormWindow((FormWindow) confirm);
    }

    private void startOpening(Player player, String caseId) {
        UUID uuid = player.getUniqueId();
        if (!opening.add(uuid)) { player.sendMessage("§cКейс уже открывается."); return; }
        openingCenters.putIfAbsent(uuid, new Vector3(player.getX(), player.getY() + 1.0, player.getZ()));
        String keyPath = "players." + uuid + "." + caseId;
        int amount = keys.getInt(keyPath, 0);
        if (amount <= 0) {
            opening.remove(uuid); openingCenters.remove(uuid);
            player.sendMessage("§cУ тебя больше нет ключа от этого кейса."); return;
        }
        List<Map> rewards = getConfig().getMapList("cases." + caseId + ".rewards");
        if (needsDonShop(rewards)) {
            opening.remove(uuid); openingCenters.remove(uuid);
            player.sendMessage("§cКейс донат-предметов временно недоступен (плагин NEXORA_DonShop не запущен). Ключ не потрачен."); return;
        }
        Map reward = chooseReward(rewards);
        if (reward == null) {
            opening.remove(uuid); openingCenters.remove(uuid);
            player.sendMessage("§cНе удалось выбрать награду. Попробуй позже."); return;
        }
        String pendingId = UUID.randomUUID().toString().replace("-", "");
        String rewardName = String.valueOf(reward.getOrDefault("name", "Сюрприз"));
        try {
            // Key debit and prize journal are saved together in keys.yml.
            keys.set(keyPath, amount - 1);
            storePendingReward(uuid, pendingId, caseId, reward, rewardName);
            keys.save();
        } catch (RuntimeException error) {
            keys.set(keyPath, amount); keys.set("pending." + uuid + "." + pendingId, null); keys.save();
            opening.remove(uuid); openingCenters.remove(uuid);
            player.sendMessage("§cНе удалось сохранить открытие. Ключ не потрачен.");
            getLogger().warning("Не удалось сохранить приз кейса для " + player.getName() + ": " + error); return;
        }
        try {
            roulette.start(player, TITLES.get(caseId), rewards, reward, openingCenters.get(uuid),
                () -> {
                    if (deliverPendingReward(player, pendingId)) {
                        if (player.isOnline()) player.sendMessage("§8[§dNEXORA§8] §aТвоя награда: §f" + rewardName);
                    } else if (player.isOnline()) {
                        player.sendMessage("§cНаграда сохранена и ожидает выдачи. Перезайди или открой /cases позже.");
                    }
                },
                () -> { opening.remove(uuid); openingCenters.remove(uuid); });
        } catch (RuntimeException error) {
            getLogger().warning("Не удалось запустить анимацию кейса для " + player.getName() + ": " + error);
            deliverPendingReward(player, pendingId);
            opening.remove(uuid); openingCenters.remove(uuid);
            player.sendMessage("§eАнимация не запустилась. Награда сохранена; повторно ключ не списывается.");
        }
    }

    private String pendingPath(UUID uuid, String id) { return "pending." + uuid + "." + id; }

    private void storePendingReward(UUID uuid, String id, String caseId, Map reward, String rewardName) {
        String base = pendingPath(uuid, id);
        keys.set(base + ".case", caseId);
        keys.set(base + ".name", rewardName);
        keys.set(base + ".type", String.valueOf(reward.getOrDefault("type", "command")));
        keys.set(base + ".rank", String.valueOf(reward.getOrDefault("rank", "")));
        keys.set(base + ".target-case", String.valueOf(reward.getOrDefault("case", "keys")));
        keys.set(base + ".amount", number(reward.get("amount"), 1));
        keys.set(base + ".tier", number(reward.get("tier"), 0));
        keys.set(base + ".command", String.valueOf(reward.getOrDefault("command", "")));
        List<String> commands = new ArrayList<>();
        Object raw = reward.get("commands");
        if (raw instanceof List<?> list) for (Object command : list) commands.add(String.valueOf(command));
        keys.set(base + ".commands", commands);
        keys.set(base + ".command-index", 0);
    }

    private Map loadPendingReward(String base) {
        Map reward = new LinkedHashMap();
        reward.put("name", keys.getString(base + ".name", "Сюрприз"));
        reward.put("type", keys.getString(base + ".type", "command"));
        reward.put("rank", keys.getString(base + ".rank", ""));
        reward.put("case", keys.getString(base + ".target-case", "keys"));
        reward.put("amount", keys.getInt(base + ".amount", 1));
        reward.put("tier", keys.getInt(base + ".tier", 0));
        reward.put("command", keys.getString(base + ".command", ""));
        List<String> commands = keys.getStringList(base + ".commands");
        if (!commands.isEmpty()) reward.put("commands", commands);
        return reward;
    }

    private boolean deliverPendingReward(Player player, String id) {
        UUID uuid = player.getUniqueId();
        String base = pendingPath(uuid, id);
        if (!keys.exists(base + ".type")) return false;
        String caseId = keys.getString(base + ".case", "keys");
        String rewardName = keys.getString(base + ".name", "Сюрприз");
        Map reward = loadPendingReward(base);
        String type = String.valueOf(reward.get("type")).toLowerCase(Locale.ROOT);
        if (type.equals("command")) {
            List<String> commands = new ArrayList<>((List<String>) reward.getOrDefault("commands", List.of()));
            if (commands.isEmpty()) {
                String single = String.valueOf(reward.getOrDefault("command", ""));
                if (!single.isBlank()) commands.add(single);
            }
            int index = keys.getInt(base + ".command-index", 0);
            while (index < commands.size()) {
                String command = commands.get(index).replace("%player%", player.getName());
                if (command.isBlank() || !getServer().dispatchCommand(getServer().getConsoleSender(), command)) {
                    getLogger().warning("Награда кейса ожидает повторной выдачи: " + rewardName + " игроку " + uuid + ", команда: " + command);
                    return false;
                }
                keys.set(base + ".command-index", ++index);
                keys.save();
            }
            if (commands.isEmpty()) return false;
        } else if (!grantReward(player, caseId, reward, id)) return false;
        List<Map> configured = getConfig().getMapList("cases." + caseId + ".rewards");
        Map selected = configured.stream()
            .filter(entry -> rewardName.equals(String.valueOf(entry.getOrDefault("name", "Сюрприз"))))
            .findFirst().orElse(reward);
        saveHistory(player, caseId, rewardName);
        announce(player, caseId, configured, selected, rewardName);
        keys.set(base, null); keys.save();
        return true;
    }

    private void deliverAllPending(Player player) {
        if (player == null || !player.isOnline()) return;
        String root = "pending." + player.getUniqueId();
        if (!keys.exists(root)) return;
        List<String> ids = new ArrayList<>(keys.getSection(root).getKeys(false));
        for (String id : ids) {
            String name = keys.getString(root + "." + id + ".name", "Сюрприз");
            if (deliverPendingReward(player, id)) player.sendMessage("§8[§dNEXORA§8] §aСохранённая награда выдана: §f" + name);
        }
    }

    /** True when a reward needs the donate shop plugin but it is not running (the key must not be spent then). */
    private boolean needsDonShop(List<Map> rewards) {
        Plugin shop = getServer().getPluginManager().getPlugin("NEXORA_DonShop");
        if (shop != null && shop.isEnabled()) return false;
        for (Map reward : rewards) {
            Object commands = reward.get("commands");
            if (commands instanceof List<?> list) {
                for (Object raw : list) if (String.valueOf(raw).startsWith("donshop ")) return true;
            }
        }
        return false;
    }

    /** Tells everyone about a legendary prize (the "broadcast-rare" switches of the config). */
    private void announce(Player player, String caseId, List<Map> rewards, Map reward, String rewardName) {
        if (!getConfig().getBoolean("broadcast-rare.enabled", true) || !getConfig().getBoolean("broadcast-rare." + caseId, true)) return;
        long total = 0;
        for (Map each : rewards) total += Math.max(0, number(each.get("weight"), 1));
        Roulette.Rarity rarity = Roulette.rarityOf(Math.max(0, number(reward.get("weight"), 1)), total);
        if (rarity != Roulette.Rarity.LEGENDARY) return;
        getServer().broadcastMessage("§8[§dNEXORA§8] §f" + player.getName() + " §7выбил §6легендарную §7награду §f"
            + rewardName + " §7из §f" + TITLES.get(caseId) + "§7!");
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

    private boolean grantReward(Player player, String caseId, Map reward, String pendingId) {
        String type = String.valueOf(reward.getOrDefault("type", "command")).toLowerCase(Locale.ROOT);
        if (type.equals("case_key")) {
            String targetCase = normalizeCase(String.valueOf(reward.getOrDefault("case", "keys")));
            int amount = Math.max(1, number(reward.get("amount"), 1));
            if (targetCase == null) return false;
            String marker = "granted." + player.getUniqueId() + "." + pendingId;
            if (keys.exists(marker)) return true;
            String path = "players." + player.getUniqueId() + "." + targetCase;
            int current = keys.getInt(path, 0);
            if (amount > Integer.MAX_VALUE - current) return false;
            keys.set(path, current + amount); keys.set(marker, true); keys.save();
            player.sendMessage("§aПолучено ключей кейса " + TITLES.get(targetCase) + "§a: +" + amount);
            return true;
        }
        if (type.equals("donate_rank")) {
            String rank = String.valueOf(reward.getOrDefault("rank", ""));
            Plugin donate = getServer().getPluginManager().getPlugin("NEXORA_Donate");
            if (donate != null && donate.isEnabled()) {
                try {
                    Object result = donate.getClass().getMethod("grantRankIfHigher", UUID.class, String.class)
                            .invoke(donate, player.getUniqueId(), rank);
                    if (Boolean.TRUE.equals(result)) player.sendMessage("§6✦ Поздравляем! Тебе повышена привилегия: §f" + reward.getOrDefault("name", rank));
                    else if (result instanceof Boolean) player.sendMessage("§eЭта привилегия не выше твоей текущей. Ранг сохранён без изменений.");
                    else return false;
                    return true;
                } catch (ReflectiveOperationException | RuntimeException error) {
                    getLogger().warning("Не удалось выдать донат-ранг: " + error.getMessage());
                }
            }
            player.sendMessage("§cNEXORA_Donate недоступен. Награда сохранена и будет выдана позже.");
            return false;
        }
        if (type.equals("aura")) {
            int tier = Math.max(0, Math.min(9, number(reward.get("tier"), 0)));
            Plugin cosmetics = getServer().getPluginManager().getPlugin("NEXORA_Cosmetics");
            if (cosmetics != null && cosmetics.isEnabled()) {
                try {
                    Object result = cosmetics.getClass().getMethod("grantAuraTier", UUID.class, int.class)
                            .invoke(cosmetics, player.getUniqueId(), tier);
                    if (Boolean.TRUE.equals(result)) return true;
                } catch (ReflectiveOperationException | RuntimeException error) {
                    getLogger().warning("Не удалось выдать ауру через NEXORA_Cosmetics: " + error.getMessage());
                }
            }
            player.sendMessage("§cNEXORA_Cosmetics не найден или не поддерживает выдачу аур. Награда сохранена и будет выдана позже.");
            return false;
        }
        return false;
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
