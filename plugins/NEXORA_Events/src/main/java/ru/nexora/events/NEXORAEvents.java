package ru.nexora.events;

import cn.nukkit.Player;
import cn.nukkit.block.Block;
import cn.nukkit.command.Command;
import cn.nukkit.command.CommandSender;
import cn.nukkit.event.EventHandler;
import cn.nukkit.event.Listener;
import cn.nukkit.event.block.BlockBreakEvent;
import cn.nukkit.event.player.PlayerInteractEvent;
import cn.nukkit.level.Level;
import cn.nukkit.math.Vector3;
import cn.nukkit.plugin.PluginBase;
import cn.nukkit.utils.Config;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

public final class NEXORAEvents extends PluginBase implements Listener {
    private static final String PREFIX = "§6✦ NEXORA EVENTS §8» §r";
    private final Map<String, BlockSnapshot> placedBlocks = new HashMap<>();
    private Config config;
    private Level eventLevel;
    private int eventX;
    private int eventZ;
    private int countdown;
    private int remaining;
    private int autoStartIn;
    private boolean countdownActive;
    private boolean meteorFlying;
    private int meteorY;
    private int targetY;
    private boolean eventActive;
    private boolean rewardClaimed;
    private int coreX;
    private int coreY;
    private int coreZ;

    @Override
    public void onEnable() {
        if (!getDataFolder().exists() && !getDataFolder().mkdirs()) {
            getLogger().error("Не удалось создать папку NEXORA_Events.");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        saveDefaultConfig();
        config = new Config(new File(getDataFolder(), "config.yml"), Config.YAML);
        // Migrate the previous default NexCoin reward to the server's regular coin economy.
        List<String> rewards = config.getStringList("meteor.reward-commands");
        boolean migratedReward = false;
        for (int i = 0; i < rewards.size(); i++) {
            if (rewards.get(i).trim().equalsIgnoreCase("nexcoin give %player% 250")) {
                rewards.set(i, "eco give %player% 100000");
                migratedReward = true;
            }
        }
        if (migratedReward) {
            config.set("meteor.reward-commands", rewards);
            config.save();
            getLogger().info("Награда метеорита обновлена: 100000 обычных монет вместо NexCoin.");
        }
        autoStartIn = Math.max(60, config.getInt("auto-start.interval-minutes", 60) * 60);
        getServer().getPluginManager().registerEvents(this, this);
        getServer().getScheduler().scheduleRepeatingTask(this, this::tick, 20);
        getLogger().info("NEXORA_Events включён. Метеоритный ивент готов.");
    }

    @Override
    public void onDisable() {
        restoreMeteorBlocks();
        countdownActive = false;
        meteorFlying = false;
        eventActive = false;
    }

    private void tick() {
        if (!countdownActive && !meteorFlying && !eventActive) {
            if (config.getBoolean("auto-start.enabled", true)) {
                autoStartIn--;
                if (autoStartIn <= 0) {
                    autoStartIn = Math.max(60, config.getInt("auto-start.interval-minutes", 60) * 60);
                    startRandomMeteor();
                }
            }
            return;
        }
        if (meteorFlying) {
            advanceMeteorFall();
            return;
        }
        if (countdownActive) {
            countdown--;
            if (countdown == 60 || countdown == 30 || countdown == 10 || countdown == 5 || countdown == 3 || countdown == 2 || countdown == 1) {
                getServer().broadcastMessage(PREFIX + "§eМетеорит упадёт через §f" + countdown + " §eсек.! Примерная зона: §f" + eventX + " " + eventZ);
            }
            if (countdown <= 0) beginMeteorFall();
            return;
        }
        if (eventActive) {
            remaining--;
            if (remaining <= 0) {
                getServer().broadcastMessage(PREFIX + "§7Метеоритный ивент завершён. Ядро исчезло.");
                finishEvent();
            }
        }
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!command.getName().equalsIgnoreCase("meteor")) return false;
        if (args.length == 0 || args[0].equalsIgnoreCase("status")) {
            if (countdownActive) sender.sendMessage(PREFIX + "§eМетеорит падает через §f" + countdown + " §eсек. Зона: §f" + eventX + " " + eventZ);
            else if (meteorFlying) sender.sendMessage(PREFIX + "§cМетеорит летит к земле! Координаты: §f" + eventX + " " + eventZ);
            else if (eventActive) sender.sendMessage(PREFIX + "§aМетеорит уже упал! Координаты ядра: §f" + coreX + " " + coreY + " " + coreZ + " §7• осталось " + remaining + " сек.");
            else sender.sendMessage(PREFIX + "§7Сейчас метеоритного ивента нет. Следующий автоивент примерно через §f" + autoStartIn + " §7сек.");
            return true;
        }
        if (!sender.isOp() && !sender.hasPermission("nexora.events.admin")) {
            sender.sendMessage(PREFIX + "§cНедостаточно прав.");
            return true;
        }
        String action = args[0].toLowerCase(Locale.ROOT);
        if (action.equals("start")) {
            if (countdownActive || meteorFlying || eventActive) {
                sender.sendMessage(PREFIX + "§cМетеоритный ивент уже запущен.");
                return true;
            }
            if (args.length == 3) {
                try {
                    startMeteor(Integer.parseInt(args[1]), Integer.parseInt(args[2]));
                } catch (NumberFormatException ex) {
                    sender.sendMessage(PREFIX + "§cКоординаты должны быть целыми числами: /meteor start <x> <z>");
                    return true;
                }
            } else if (args.length == 1) {
                startRandomMeteor();
            } else {
                sender.sendMessage(PREFIX + "§eИспользование: /meteor start [x z]");
                return true;
            }
            autoStartIn = Math.max(60, config.getInt("auto-start.interval-minutes", 60) * 60);
            sender.sendMessage(PREFIX + "§aМетеоритный ивент запущен.");
            return true;
        }
        if (action.equals("stop")) {
            if (!countdownActive && !meteorFlying && !eventActive) {
                sender.sendMessage(PREFIX + "§7Сейчас нет активного метеоритного ивента.");
                return true;
            }
            finishEvent();
            getServer().broadcastMessage(PREFIX + "§cМетеоритный ивент остановлен администрацией.");
            sender.sendMessage(PREFIX + "§aИвент остановлен, временные блоки убраны.");
            return true;
        }
        sender.sendMessage(PREFIX + "§eКоманды: /meteor status, /meteor start [x z], /meteor stop");
        return true;
    }

    private void startRandomMeteor() {
        Level level = resolveLevel();
        if (level == null) {
            getLogger().warning("Метеорит не запущен: основной мир не найден.");
            return;
        }
        Vector3 spawn = level.getSpawnLocation();
        int radius = Math.max(100, config.getInt("meteor.search-radius", 1200));
        int minDistance = Math.max(0, Math.min(radius, config.getInt("meteor.minimum-distance-from-spawn", 250)));
        int distance = ThreadLocalRandom.current().nextInt(minDistance, radius + 1);
        double angle = ThreadLocalRandom.current().nextDouble(0, Math.PI * 2);
        int x = spawn.getFloorX() + (int) Math.round(Math.cos(angle) * distance);
        int z = spawn.getFloorZ() + (int) Math.round(Math.sin(angle) * distance);
        startMeteor(x, z);
    }

    private void startMeteor(int x, int z) {
        if (countdownActive || meteorFlying || eventActive) return;
        eventLevel = resolveLevel();
        if (eventLevel == null) {
            getLogger().warning("Не найден мир для метеоритного ивента.");
            return;
        }
        eventX = x;
        eventZ = z;
        countdown = Math.max(5, config.getInt("meteor.countdown-seconds", 60));
        countdownActive = true;
        rewardClaimed = false;
        getServer().broadcastMessage(PREFIX + "§6Обнаружен метеорит! §eПримерная зона падения: §f" + eventX + " " + eventZ);
        getServer().broadcastMessage(PREFIX + "§7До падения: §f" + countdown + " сек. §7Найдите место и приготовьтесь!");
    }

    private Level resolveLevel() {
        String worldName = config.getString("meteor.world", "").trim();
        if (!worldName.isEmpty()) {
            Level named = getServer().getLevelByName(worldName);
            if (named != null) return named;
        }
        return getServer().getDefaultLevel();
    }

    private void beginMeteorFall() {
        if (eventLevel == null) {
            finishEvent();
            return;
        }
        targetY = eventLevel.getHighestBlockAt(eventX, eventZ) + 1;
        meteorY = Math.min(eventLevel.getDimensionData().getMaxHeight() - 2, targetY + 30);
        if (targetY <= 0 || meteorY <= targetY || eventLevel.getBlock(eventX, meteorY, eventZ).getId() != 0) {
            getServer().broadcastMessage(PREFIX + "§cМетеорит не смог войти в атмосферу в этой точке. Ивент отменён.");
            finishEvent();
            return;
        }
        meteorFlying = true;
        rememberAndPlace(eventX, meteorY, eventZ, config.getInt("meteor.debris-block-id", 152));
        getServer().broadcastMessage(PREFIX + "§c☄ Метеорит входит в атмосферу! Смотрите в небо!");
    }

    private void advanceMeteorFall() {
        restoreAt(eventX, meteorY, eventZ);
        meteorY -= 3;
        if (meteorY <= targetY) {
            meteorFlying = false;
            landMeteor();
            return;
        }
        if (eventLevel.getBlock(eventX, meteorY, eventZ).getId() == 0) {
            rememberAndPlace(eventX, meteorY, eventZ, config.getInt("meteor.debris-block-id", 152));
        }
    }

    private void landMeteor() {
        countdownActive = false;
        if (eventLevel == null) {
            finishEvent();
            return;
        }
        int radius = 2;
        int coreId = config.getInt("meteor.core-block-id", 133);
        int ringId = config.getInt("meteor.ring-block-id", 49);
        int debrisId = config.getInt("meteor.debris-block-id", 152);
        boolean corePlaced = false;
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                if (Math.abs(dx) != radius && Math.abs(dz) != radius && (dx != 0 || dz != 0)) continue;
                int x = eventX + dx;
                int z = eventZ + dz;
                int y = eventLevel.getHighestBlockAt(x, z) + 1;
                if (y <= 0 || y >= eventLevel.getDimensionData().getMaxHeight()) continue;
                Block old = eventLevel.getBlock(x, y, z);
                if (old.getId() != 0) continue;
                int id = (dx == 0 && dz == 0) ? coreId : ((Math.abs(dx) == radius || Math.abs(dz) == radius) ? ringId : debrisId);
                if (dx == 0 && dz == 0) {
                    coreX = x; coreY = y; coreZ = z;
                    corePlaced = true;
                }
                rememberAndPlace(x, y, z, id);
            }
        }
        if (!corePlaced) {
            getServer().broadcastMessage(PREFIX + "§cМетеорит не смог приземлиться: место занято или недоступно.");
            finishEvent();
            return;
        }
        eventActive = true;
        remaining = Math.max(30, config.getInt("meteor.duration-seconds", 300));
        getServer().broadcastMessage(PREFIX + "§c☄ МЕТЕОРИТ УПАЛ! §eЯдро находится по координатам: §f" + coreX + " " + coreY + " " + coreZ);
        getServer().broadcastMessage(PREFIX + "§7Сломайте изумрудное ядро первым и заберите награду! §8(§f" + remaining + " сек.§8)");
    }

    private void rememberAndPlace(int x, int y, int z, int blockId) {
        String key = blockKey(x, y, z);
        Block old = eventLevel.getBlock(x, y, z);
        placedBlocks.put(key, new BlockSnapshot(x, y, z, old.getId(), old.getDamage(), blockId));
        eventLevel.setBlock(new Vector3(x, y, z), Block.get(blockId, 0), true, true);
    }

    @EventHandler
    public void onMeteorBreak(BlockBreakEvent event) {
        if (!eventActive || event.getBlock().getLevel() != eventLevel) return;
        Block block = event.getBlock();
        if (block.getFloorX() != coreX || block.getFloorY() != coreY || block.getFloorZ() != coreZ) return;
        event.setCancelled(true);
        claimReward(event.getPlayer());
    }

    @EventHandler
    public void onMeteorInteract(PlayerInteractEvent event) {
        if (!eventActive || event.getAction() != PlayerInteractEvent.Action.RIGHT_CLICK_BLOCK || event.getBlock() == null) return;
        Block block = event.getBlock();
        if (block.getLevel() != eventLevel || block.getFloorX() != coreX || block.getFloorY() != coreY || block.getFloorZ() != coreZ) return;
        event.setCancelled(true);
        claimReward(event.getPlayer());
    }

    private void claimReward(Player player) {
        if (rewardClaimed) {
            player.sendMessage(PREFIX + "§cЯдро уже забрал другой игрок.");
            return;
        }
        rewardClaimed = true;
        player.sendMessage(PREFIX + "§aТы первым добрался до метеоритного ядра! Награда начисляется.");
        getServer().broadcastMessage(PREFIX + "§6" + player.getName() + " §fзабрал метеоритное ядро!");
        List<String> commands = config.getStringList("meteor.reward-commands");
        for (String raw : commands) {
            String cmd = raw.replace("%player%", player.getName()).trim();
            if (!cmd.isEmpty()) getServer().dispatchCommand(getServer().getConsoleSender(), cmd);
        }
        finishEvent();
    }

    private void finishEvent() {
        countdownActive = false;
        meteorFlying = false;
        eventActive = false;
        countdown = 0;
        remaining = 0;
        restoreMeteorBlocks();
        eventLevel = null;
    }

    private void restoreAt(int x, int y, int z) {
        BlockSnapshot snapshot = placedBlocks.get(blockKey(x, y, z));
        if (snapshot == null || eventLevel == null) return;
        Block current = eventLevel.getBlock(x, y, z);
        if (current.getId() == snapshot.placedId) {
            eventLevel.setBlock(new Vector3(x, y, z), Block.get(snapshot.oldId, snapshot.oldMeta), true, true);
        }
    }

    private void restoreMeteorBlocks() {
        if (eventLevel == null || placedBlocks.isEmpty()) {
            placedBlocks.clear();
            return;
        }
        for (BlockSnapshot snapshot : new ArrayList<>(placedBlocks.values())) {
            Block current = eventLevel.getBlock(snapshot.x, snapshot.y, snapshot.z);
            if (current.getId() == snapshot.placedId) {
                eventLevel.setBlock(new Vector3(snapshot.x, snapshot.y, snapshot.z),
                    Block.get(snapshot.oldId, snapshot.oldMeta), true, true);
            }
        }
        placedBlocks.clear();
    }

    private String blockKey(int x, int y, int z) {
        return x + ":" + y + ":" + z;
    }

    private record BlockSnapshot(int x, int y, int z, int oldId, int oldMeta, int placedId) { }
}
