package ru.nexora.events;

import cn.nukkit.Player;
import cn.nukkit.block.Block;
import cn.nukkit.blockentity.BlockEntity;
import cn.nukkit.blockentity.BlockEntityChest;
import cn.nukkit.command.Command;
import cn.nukkit.command.CommandSender;
import cn.nukkit.event.EventHandler;
import cn.nukkit.event.Listener;
import cn.nukkit.event.block.BlockBreakEvent;
import cn.nukkit.event.player.PlayerInteractEvent;
import cn.nukkit.event.player.PlayerJoinEvent;
import cn.nukkit.event.player.PlayerQuitEvent;
import cn.nukkit.item.Item;
import cn.nukkit.level.Level;
import cn.nukkit.math.Vector3;
import cn.nukkit.nbt.tag.CompoundTag;
import cn.nukkit.nbt.tag.ListTag;
import cn.nukkit.plugin.PluginBase;
import cn.nukkit.utils.BossBarColor;
import cn.nukkit.utils.DummyBossBar;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

public final class NEXORAEvents extends PluginBase implements Listener {
    private static final String PREFIX = "§6✦ NEXORA §8» §r";
    private static final int CHEST_ID = 54;
    private static final int MAGMA_ID = 213;
    private static final int OBSIDIAN_ID = 49;
    private static final int NETHERRACK_ID = 87;
    private static final int REDSTONE_BLOCK_ID = 152;

    private final Random random = new Random();
    private final Set<String> protectedBlocks = new HashSet<>();
    private final Map<UUID, DummyBossBar> bossBars = new HashMap<>();

    private Level eventLevel;
    private int eventX;
    private int eventY;
    private int eventZ;
    private int chestY;
    private int openDelay;
    private int remainingToOpen;
    private int activeRemaining;
    private int openNoticeRemaining;
    private int autoStartIn;
    private boolean eventActive;
    private boolean opened;
    private boolean rewardClaimed;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        openDelay = Math.max(1, getConfig().getInt("meteor.open-delay-seconds", 150));
        autoStartIn = Math.max(1, getConfig().getInt("auto-start.interval-minutes", 60)) * 60;
        getServer().getPluginManager().registerEvents(this, this);
        getServer().getScheduler().scheduleRepeatingTask(this, this::tick, 20);
        getLogger().info("NEXORA Events включён: метеорит появляется структурой и открывается по таймеру.");
    }

    @Override
    public void onDisable() {
        hideAllBossBars();
        eventActive = false;
        protectedBlocks.clear();
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!command.getName().equalsIgnoreCase("meteor")) return false;
        if (!sender.hasPermission("nexora.events.admin")) {
            sender.sendMessage(PREFIX + "§cНедостаточно прав.");
            return true;
        }
        String action = args.length == 0 ? "status" : args[0].toLowerCase(Locale.ROOT);
        switch (action) {
            case "start" -> {
                if (eventActive) {
                    sender.sendMessage(PREFIX + "§eМетеоритное событие уже идёт.");
                } else if (spawnRandomStructure()) {
                    sender.sendMessage(PREFIX + "§aМетеорит создан. До открытия: " + formatTime(remainingToOpen));
                } else {
                    sender.sendMessage(PREFIX + "§cНе удалось найти подходящее место для метеорита.");
                }
            }
            case "stop" -> {
                if (!eventActive) {
                    sender.sendMessage(PREFIX + "§eСейчас нет активного метеоритного события.");
                } else {
                    eventActive = false;
                    hideAllBossBars();
                    protectedBlocks.clear();
                    autoStartIn = Math.max(1, getConfig().getInt("auto-start.interval-minutes", 60)) * 60;
                    getServer().broadcastMessage(PREFIX + "§cМетеоритное событие остановлено администрацией.");
                }
            }
            case "status" -> {
                if (!eventActive) sender.sendMessage(PREFIX + "§7Событие не активно.");
                else if (!opened) sender.sendMessage(PREFIX + "§eМетеорит закроет доступ ещё на §6" + formatTime(remainingToOpen) + "§e.");
                else sender.sendMessage(PREFIX + "§aМетеорит открыт! Координаты: §f" + eventX + " " + chestY + " " + eventZ);
            }
            default -> sender.sendMessage(PREFIX + "§eИспользование: /meteor <start|stop|status>");
        }
        return true;
    }

    private void tick() {
        if (!eventActive) {
            if (getConfig().getBoolean("auto-start.enabled", true)) {
                autoStartIn--;
                if (autoStartIn <= 0) {
                    autoStartIn = Math.max(1, getConfig().getInt("auto-start.interval-minutes", 60)) * 60;
                    spawnRandomStructure();
                }
            }
            return;
        }

        if (!opened) {
            remainingToOpen--;
            updateBossBars();
            if (remainingToOpen <= 0) unlockMeteor();
            return;
        }

        if (openNoticeRemaining > 0) {
            openNoticeRemaining--;
            if (openNoticeRemaining == 0) hideAllBossBars();
        }
        activeRemaining--;
        if (activeRemaining <= 0) finishEvent();
    }

    private boolean spawnRandomStructure() {
        Level level = resolveLevel();
        if (level == null) return false;

        Vector3 spawn = level.getSpawnLocation();
        int radius = Math.max(100, Math.min(10000, getConfig().getInt("meteor.search-radius", 1200)));
        int minDistance = Math.max(0, Math.min(radius, getConfig().getInt("meteor.minimum-distance-from-spawn", 250)));
        int x = spawn.getFloorX();
        int z = spawn.getFloorZ();

        boolean foundLocation = false;
        int surfaceY = -1;
        // Выбираем только подходящие координаты и заранее загружаем чанк:
        // getHighestBlockAt() на незагруженном чанке часто возвращает 0.
        for (int attempt = 0; attempt < 64; attempt++) {
            int dx = random.nextInt(radius * 2 + 1) - radius;
            int dz = random.nextInt(radius * 2 + 1) - radius;
            if ((long) dx * dx + (long) dz * dz < (long) minDistance * minDistance) continue;

            int candidateX = spawn.getFloorX() + dx;
            int candidateZ = spawn.getFloorZ() + dz;
            if (!level.loadChunk(candidateX >> 4, candidateZ >> 4)) continue;

            int candidateY = level.getHighestBlockAt(candidateX, candidateZ);
            if (candidateY <= 0 || !isSafeMeteorSite(level, candidateX, candidateY, candidateZ)) continue;

            x = candidateX;
            z = candidateZ;
            surfaceY = candidateY;
            foundLocation = true;
            break;
        }
        if (!foundLocation) {
            // Резервный поиск ближе к спавну, где чанки обычно уже загружены.
            for (int dx = -64; dx <= 64 && !foundLocation; dx += 32) {
                for (int dz = -64; dz <= 64; dz += 32) {
                    int candidateX = spawn.getFloorX() + dx;
                    int candidateZ = spawn.getFloorZ() + dz;
                    if (!level.loadChunk(candidateX >> 4, candidateZ >> 4)) continue;
                    int candidateY = level.getHighestBlockAt(candidateX, candidateZ);
                    if (candidateY <= 0 || !isSafeMeteorSite(level, candidateX, candidateY, candidateZ)) continue;
                    x = candidateX;
                    z = candidateZ;
                    surfaceY = candidateY;
                    foundLocation = true;
                    break;
                }
            }
        }
        if (!foundLocation) return false;

        eventLevel = level;
        eventX = x;
        eventY = surfaceY + 1;
        eventZ = z;
        chestY = eventY + 1;
        openDelay = Math.max(1, getConfig().getInt("meteor.open-delay-seconds", 150));
        remainingToOpen = openDelay;
        activeRemaining = Math.max(60, getConfig().getInt("meteor.duration-after-open-seconds", 300));
        openNoticeRemaining = 0;
        opened = false;
        rewardClaimed = false;
        eventActive = true;
        protectedBlocks.clear();

        buildStructure();
        createLootChest();
        showBossBars();

        getServer().broadcastMessage(PREFIX + "§6В мире появился метеорит!");
        getServer().broadcastMessage(PREFIX + "§eКоординаты: §f" + eventX + " " + chestY + " " + eventZ);
        getServer().broadcastMessage(PREFIX + "§eСундук откроется через §6" + formatTime(remainingToOpen) + "§e!");
        return true;
    }

    private boolean isSafeMeteorSite(Level level, int x, int surfaceY, int z) {
        // Не ставим структуру в воду/лаву и не врезаем её в блоки над поверхностью.
        int surfaceId = level.getBlock(new Vector3(x, surfaceY, z)).getId();
        if (surfaceId == 0 || surfaceId == 8 || surfaceId == 9 || surfaceId == 10 || surfaceId == 11) return false;
        if (level.getBlock(new Vector3(x, surfaceY + 1, z)).getId() != 0) return false;
        return level.getBlock(new Vector3(x, surfaceY + 2, z)).getId() == 0;
    }

    private Level resolveLevel() {
        String worldName = getConfig().getString("meteor.world");
        if (worldName != null && !worldName.isBlank()) {
            Level level = getServer().getLevelByName(worldName);
            if (level == null) {
                getServer().loadLevel(worldName);
                level = getServer().getLevelByName(worldName);
            }
            if (level != null) return level;
        }
        return getServer().getDefaultLevel();
    }

    private void buildStructure() {
        for (int dx = -4; dx <= 4; dx++) {
            for (int dz = -4; dz <= 4; dz++) {
                int distanceSquared = dx * dx + dz * dz;
                if (distanceSquared > 20) continue;
                int id = distanceSquared >= 10 ? OBSIDIAN_ID : NETHERRACK_ID;
                if (distanceSquared <= 2) id = MAGMA_ID;
                placeProtected(eventX + dx, eventY, eventZ + dz, id);
            }
        }

        int[][] shards = {
            {2, 1, 0}, {-2, 1, 0}, {0, 1, 2}, {0, 1, -2},
            {3, 0, 2}, {-3, 0, -2}, {2, 0, -3}, {-2, 0, 3}
        };
        for (int[] shard : shards) {
            placeProtected(eventX + shard[0], eventY + shard[1], eventZ + shard[2],
                    shard[1] == 1 ? MAGMA_ID : REDSTONE_BLOCK_ID);
        }
        placeProtected(eventX, chestY, eventZ, CHEST_ID);
    }

    private void placeProtected(int x, int y, int z, int blockId) {
        eventLevel.setBlock(new Vector3(x, y, z), Block.get(blockId), true, true);
        protectedBlocks.add(key(x, y, z));
    }

    private void createLootChest() {
        Vector3 position = new Vector3(eventX, chestY, eventZ);
        BlockEntity blockEntity = eventLevel.getBlockEntity(position);
        if (!(blockEntity instanceof BlockEntityChest)) {
            CompoundTag nbt = new CompoundTag("")
                    .putList(new ListTag<>("Items"))
                    .putString("id", BlockEntity.CHEST)
                    .putInt("x", eventX)
                    .putInt("y", chestY)
                    .putInt("z", eventZ);
            blockEntity = BlockEntity.createBlockEntity(
                    BlockEntity.CHEST,
                    eventLevel.getChunk(eventX >> 4, eventZ >> 4),
                    nbt
            );
        }
        if (blockEntity instanceof BlockEntityChest chest) {
            chest.setName("§6Метеоритный тайник");
            chest.getInventory().clearAll();
            chest.getInventory().addItem(
                    Item.get(264, 0, 8),
                    Item.get(388, 0, 12),
                    Item.get(266, 0, 16),
                    Item.get(265, 0, 24),
                    Item.get(322, 0, 2),
                    Item.get( obsidianItemId(), 0, 16)
            );
            chest.spawnToAll();
        } else {
            getLogger().warning("Не удалось создать сундук с лутом в точке метеорита.");
        }
    }

    private int obsidianItemId() {
        return 49;
    }

    private void showBossBars() {
        for (Player player : getServer().getOnlinePlayers().values()) showBossBar(player);
    }

    private void showBossBar(Player player) {
        if (!eventActive || opened || !player.isOnline()) return;
        DummyBossBar old = bossBars.remove(player.getUniqueId());
        if (old != null) old.destroy();
        String title = "§6Метеорит откроется через §f" + formatTime(remainingToOpen);
        DummyBossBar bar = new DummyBossBar.Builder(player)
                .text(title)
                .length(100)
                .color(BossBarColor.YELLOW)
                .build();
        bossBars.put(player.getUniqueId(), bar);
        bar.create();
    }

    private void updateBossBars() {
        float progress = Math.max(0, Math.min(100, 100f * remainingToOpen / Math.max(1, openDelay)));
        String title = "§6Метеорит откроется через §f" + formatTime(remainingToOpen);
        for (DummyBossBar bar : bossBars.values()) {
            bar.setText(title);
            bar.setLength(progress);
        }
    }

    private void unlockMeteor() {
        opened = true;
        remainingToOpen = 0;
        openNoticeRemaining = 5;
        getServer().broadcastMessage(PREFIX + "§aМетеорит открыт! Сундук с наградой теперь доступен.");
        for (DummyBossBar bar : bossBars.values()) {
            bar.setText("§aМЕТЕОРИТ ОТКРЫТ! §fЗабирайте добычу");
            bar.setLength(100);
        }
    }

    @EventHandler
    public void onMeteorInteract(PlayerInteractEvent event) {
        if (!eventActive || event.getBlock() == null || event.getAction() != PlayerInteractEvent.Action.RIGHT_CLICK_BLOCK) return;
        Block block = event.getBlock();
        if (block.getFloorX() != eventX || block.getFloorY() != chestY || block.getFloorZ() != eventZ) return;
        if (!opened) {
            event.setCancelled(true);
            event.getPlayer().sendMessage(PREFIX + "§cМетеорит ещё закрыт! Откроется через §6" + formatTime(remainingToOpen) + "§c.");
            return;
        }
        if (!rewardClaimed) {
            rewardClaimed = true;
            for (String raw : getConfig().getStringList("meteor.reward-commands")) {
                if (raw == null || raw.isBlank()) continue;
                String command = raw.replace("%player%", event.getPlayer().getName());
                getServer().dispatchCommand(getServer().getConsoleSender(), command);
            }
            event.getPlayer().sendMessage(PREFIX + "§aТы первым добрался до метеоритного тайника!");
        }
    }

    @EventHandler
    public void onMeteorBreak(BlockBreakEvent event) {
        if (!eventActive) return;
        Block block = event.getBlock();
        if (protectedBlocks.contains(key(block.getFloorX(), block.getFloorY(), block.getFloorZ()))) {
            event.setCancelled(true);
            event.getPlayer().sendMessage(PREFIX + "§cНельзя разрушать метеорит во время события.");
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        if (eventActive && !opened) showBossBar(event.getPlayer());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        DummyBossBar bar = bossBars.remove(event.getPlayer().getUniqueId());
        if (bar != null) bar.destroy();
    }

    private void finishEvent() {
        eventActive = false;
        hideAllBossBars();
        protectedBlocks.clear();
        autoStartIn = Math.max(1, getConfig().getInt("auto-start.interval-minutes", 60)) * 60;
        getServer().broadcastMessage(PREFIX + "§7Метеоритное событие завершено.");
    }

    private void hideAllBossBars() {
        for (DummyBossBar bar : new ArrayList<>(bossBars.values())) {
            try { bar.destroy(); } catch (RuntimeException ignored) { }
        }
        bossBars.clear();
    }

    private String key(int x, int y, int z) {
        return x + ":" + y + ":" + z;
    }

    private String formatTime(int seconds) {
        int safe = Math.max(0, seconds);
        return String.format(Locale.ROOT, "%02d:%02d", safe / 60, safe % 60);
    }
}
