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
    private static final String[] CASES = {"keys", "nexcoins", "kits", "auras", "donate"};
    private static final Map<String, String> TITLES = Map.of(
        "keys", "§bКЕЙС КЛЮЧЕЙ", "nexcoins", "§6КЕЙС NEXCOINS",
        "kits", "§aКЕЙС КИТОВ", "auras", "§dКЕЙС АУР", "donate", "§6КЕЙС ДОНАТА"
    );
    private Config keys;
    private Config history;
    private Config caseBlocks;
    private final Map<UUID, String> pendingChestAction = new HashMap<>();
    private final Map<String, String> registeredChests = new HashMap<>();
    private final Set<UUID> opening = new HashSet<>();
    private final Map<UUID, Vector3> openingCenters = new HashMap<>();
    private final Random random = new Random();

    @Override
    public void onEnable() {
        if (!getDataFolder().exists()) getDataFolder().mkdirs();
        saveDefaultConfig();
        ensureCaseDefaults();
        keys = new Config(new File(getDataFolder(), "keys.yml"), Config.YAML);
        history = new Config(new File(getDataFolder(), "history.yml"), Config.YAML);
        caseBlocks = new Config(new File(getDataFolder(), "case-blocks.yml"), Config.YAML);
        loadCaseBlocks();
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
        getLogger().info("NEXORA Cases включён. У каждого кейса отдельный ключ.");
    }

    @Override
    public void onDisable() {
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
                sender.sendMessage("§eИспользование: /casecreate <keys|nexcoins|kits|auras|donate|remove|cancel>");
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
                sender.sendMessage("§cТип: keys, nexcoins, kits, auras, donate или remove.");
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
                sender.sendMessage("§eИспользование: /casekey give|take|set <игрок> <keys|nexcoins|kits|auras|donate> [количество]");
                return true;
            }
            String action = args[0].toLowerCase(Locale.ROOT);
            Player target = getServer().getPlayer(args[1]);
            String caseId = normalizeCase(args[2]);
            if (target == null || caseId == null) {
                sender.sendMessage("§cИгрок должен быть онлайн, а тип кейса: keys, nexcoins, kits, auras или donate.");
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

        List<Map> kitRewards = getConfig().getMapList("cases.kits.rewards");
        boolean kitsChanged = false;
        for (Map reward : kitRewards) {
            Object rawCommands = reward.get("commands");
            if (!(rawCommands instanceof List<?> commands)) continue;
            for (Object raw : commands) {
                String value = String.valueOf(raw).trim();
                String prefix = "kit give %player% ";
                if (value.toLowerCase(Locale.ROOT).startsWith(prefix)) {
                    String kitId = value.substring(prefix.length()).trim();
                    if (!kitId.isEmpty() && !kitId.contains(" ")) {
                        reward.put("type", "kit");
                        reward.put("kit", kitId.toLowerCase(Locale.ROOT));
                        reward.remove("commands");
                        kitsChanged = true;
                    }
                    break;
                }
            }
        }
        if (kitsChanged) {
            getConfig().set("cases.kits.rewards", kitRewards);
            changed = true;
        }
        if (changed) saveConfig();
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
    }

    private String normalizeCase(String value) {
        String v = value.toLowerCase(Locale.ROOT);
        return switch (v) {
            case "keys", "key", "ключи", "ключей" -> "keys";
            case "nexcoins", "nexcoin", "nex", "некскоины" -> "nexcoins";
            case "kits", "kit", "киты", "китов" -> "kits";
            case "auras", "aura", "ауры", "аур" -> "auras";
            case "donate", "донат", "привилегия", "привилегии" -> "donate";
            default -> null;
        };
    }

    private void openMenu(Player player) {
        FormWindowSimple form = new FormWindowSimple("§l§0NEXORA §8| §fКЕЙСЫ",
            "§7У каждого кейса собственный ключ. Ключи не взаимозаменяемы.\n§7В кейсе ключей и кейсе доната можно выиграть привилегии.");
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
        if (!opening.add(uuid)) {
            player.sendMessage("§cКейс уже открывается.");
            return;
        }
        openingCenters.putIfAbsent(uuid, new Vector3(player.getX(), player.getY() + 1.0, player.getZ()));
        String keyPath = "players." + uuid + "." + caseId;
        int amount = keys.getInt(keyPath, 0);
        if (amount <= 0) {
            opening.remove(uuid);
            player.sendMessage("§cУ тебя больше нет ключа от этого кейса.");
            return;
        }
        List<Map> rewards = getConfig().getMapList("cases." + caseId + ".rewards");
        Map reward = chooseReward(rewards);
        if (reward == null) {
            opening.remove(uuid);
            player.sendMessage("§cНе удалось выбрать награду. Попробуй позже.");
            return;
        }
        keys.set(keyPath, amount - 1);
        keys.save();
        String rewardName = String.valueOf(reward.getOrDefault("name", "Сюрприз"));
        player.sendMessage("§8[§dNEXORA§8] §7Запускаем твою рулетку...");
        final int[] frame = {0};
        final int totalFrames = 28;
        final String[][] reels = {
            {"§b✦", "§3✧", "§f✦", "§b✧", "§3✦"},
            {"§6◆", "§e◇", "§f◆", "§6◇", "§e◆"},
            {"§a▰▱▱▱▱", "§a▰▰▱▱▱", "§a▰▰▰▱▱", "§a▰▰▰▰▱", "§a▰▰▰▰▰"},
            {"§d✧", "§5✦", "§d✦", "§f✧", "§5✧"},
            {"§6✦ §eДОНАТ §6✦", "§e✧ ПРИВИЛЕГИЯ ✧", "§6◆ NEXORA ◆", "§e✦ ТВОЙ РАНГ ✦"}
        };
        final String[] reel = reels[Math.min(4, Math.max(0, Arrays.asList(CASES).indexOf(caseId)))];
        getServer().getScheduler().scheduleRepeatingTask(new Task() {
            @Override
            public void onRun(int currentTick) {
                int current = frame[0]++;
                if (player.isOnline()) {
                    int delay = current < 12 ? 0 : current < 20 ? 1 : 2;
                    String shown = reel[(current + random.nextInt(reel.length)) % reel.length];
                    spawnCaseParticles(player, caseId, current);
                    String title = switch (caseId) {
                        case "keys" -> "§l§b✦ §3KEY DROP §b✦";
                        case "nexcoins" -> "§l§6◆ NEXCOINS ◆";
                        case "kits" -> "§l§a▰ KIT ROULETTE ▰";
                        case "auras" -> "§l§d✧ AURA SPIN ✧";
                        default -> "§l§6✦ DONATE DROP ✦";
                    };
                    String pulse = current % 2 == 0 ? "§f" : "§7";
                    player.sendTitle(title, pulse + shown, 0, 3 + delay, 0);
                    if (current == 0 || current == 10 || current == 19 || current == 25) {
                        String status = current == 0 ? "Запуск..." : current == 10 ? "Прокрутка..." : current == 19 ? "Замедление..." : "Почти готово...";
                        player.sendMessage("§8» §d" + status);
                    }
                }
                if (current >= totalFrames) {
                    cancel();
                    try {
                        grantReward(player, caseId, reward);
                        saveHistory(player, caseId, rewardName);
                        if (player.isOnline()) {
                            player.sendTitle("§l§d✦ NEXORA ✦", "§f" + rewardName, 5, 55, 10);
                            player.sendMessage("§8[§dNEXORA§8] §aТвоя награда: §f" + rewardName);
                        }
                    } catch (RuntimeException error) {
                        getLogger().warning("Ошибка выдачи награды " + rewardName + " игроку " + player.getName() + ": " + error.getMessage());
                    } finally {
                        opening.remove(uuid);
                        openingCenters.remove(uuid);
                    }
                }
            }
        }, 3, false);
    }

    /** Custom particle orbit around the physical case chest. */
    private void spawnCaseParticles(Player player, String caseId, int frame) {
        Vector3 center = openingCenters.get(player.getUniqueId());
        if (center == null) return;
        String[] classes = switch (caseId) {
            case "keys" -> new String[]{"cn.nukkit.level.particle.FlameParticle", "cn.nukkit.level.particle.CriticalParticle"};
            case "nexcoins" -> new String[]{"cn.nukkit.level.particle.EnchantmentTableParticle", "cn.nukkit.level.particle.HappyVillagerParticle"};
            case "kits" -> new String[]{"cn.nukkit.level.particle.SmokeParticle", "cn.nukkit.level.particle.FlameParticle"};
            case "auras" -> new String[]{"cn.nukkit.level.particle.PortalParticle", "cn.nukkit.level.particle.EnchantmentTableParticle"};
            default -> new String[]{"cn.nukkit.level.particle.HeartParticle", "cn.nukkit.level.particle.HappyVillagerParticle"};
        };
        double rotation = frame * 0.32;
        for (int i = 0; i < 10; i++) {
            double angle = rotation + Math.PI * 2.0 * i / 10.0;
            double radius = 0.85 + 0.12 * Math.sin(frame * 0.45 + i);
            Vector3 position = new Vector3(center.x + Math.cos(angle) * radius,
                center.y + 0.25 + 0.45 * Math.sin(frame * 0.28 + i * 0.7),
                center.z + Math.sin(angle) * radius);
            try {
                Class<?> type = Class.forName(classes[(i + frame / 3) % classes.length]);
                Object particle = type.getConstructor(Vector3.class).newInstance(position);
                for (java.lang.reflect.Method method : player.getLevel().getClass().getMethods()) {
                    if (method.getName().equals("addParticle") && method.getParameterCount() == 1
                            && method.getParameterTypes()[0].isInstance(particle)) {
                        method.invoke(player.getLevel(), particle);
                        break;
                    }
                }
            } catch (ReflectiveOperationException ignored) {
                // Optional particle classes must never block reward delivery.
            }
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
            player.sendMessage("§aПолучено ключей кейса " + targetCase + ": +" + amount);
            return;
        }
        if (type.equals("kit")) {
            String kitId = String.valueOf(reward.getOrDefault("kit", ""));
            Plugin survival = getServer().getPluginManager().getPlugin("NEXORA_Survival");
            if (survival != null && survival.isEnabled()) {
                try {
                    Method method = survival.getClass().getMethod("giveCaseKit", Player.class, String.class);
                    if (Boolean.TRUE.equals(method.invoke(survival, player, kitId))) return;
                } catch (ReflectiveOperationException | RuntimeException error) {
                    getLogger().warning("Не удалось выдать кит из кейса: " + error.getMessage());
                }
            }
            player.sendMessage("§cНе удалось выдать кит. Проверь NEXORA_Survival и название набора.");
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
