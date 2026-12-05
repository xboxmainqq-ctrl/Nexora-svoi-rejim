package ru.nexora.worldgen;

import cn.nukkit.Player;
import cn.nukkit.command.Command;
import cn.nukkit.command.CommandSender;
import cn.nukkit.level.Level;
import cn.nukkit.level.Position;
import cn.nukkit.level.generator.Generator;
import cn.nukkit.math.Vector3;
import cn.nukkit.plugin.PluginBase;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

/**
 * /worldgen create <name> [seed] | /worldgen tp <name>
 *
 * The command is handled in {@link #onCommand}: it is declared in plugin.yml, and Nukkit gives that
 * declaration the plain "/worldgen" name. A second command registered from onEnable under the same
 * name is only reachable as "/nexora:worldgen", so the plain command used to just print its usage.
 */
public final class NexoraWorldGenPlugin extends PluginBase {
    private static final String PREFIX = "§6✦ NEXORA §8» ";
    private static final String PERMISSION = "nexora.worldgen.create";
    private static final String NAME_PATTERN = "[A-Za-z0-9_\\-]{1,32}";

    /** Block ids a player must not be put on: liquids, leaves, logs, ice, cactus, fire, lily pad. */
    private static final Set<Integer> UNSAFE_TOP = Set.of(8, 9, 10, 11, 17, 18, 51, 79, 81, 111, 161, 162);

    private static final int STEP_TICKS = 5;
    /** One chunk may take this long to generate and populate before we give up (about 20 s). */
    private static final int CHUNK_TIMEOUT_STEPS = 80;
    /** Candidate points are every 2 chunks around 0,0; at most this many are inspected. */
    private static final int MAX_CANDIDATES = 60;
    private static final int SEARCH_RADIUS_CHUNKS = 14;

    @Override
    public void onEnable() {
        if (!Generator.addGenerator(NexoraGenerator.class, "nexora", Generator.TYPE_INFINITE)) {
            getLogger().warning("Generator name 'nexora' is already registered; keeping the existing registration.");
        }
        getLogger().info("NEXORA Realistic WorldGen enabled. Generator: nexora");
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!command.getName().equalsIgnoreCase("worldgen")) {
            return false;
        }
        if (!sender.hasPermission(PERMISSION)) {
            sender.sendMessage(PREFIX + "§cНедостаточно прав.");
            return true;
        }
        if (args.length >= 2 && args[0].equalsIgnoreCase("create")) {
            create(sender, args);
        } else if (args.length >= 2 && args[0].equalsIgnoreCase("tp")) {
            teleport(sender, args[1].trim());
        } else {
            sender.sendMessage(PREFIX + "§e/worldgen create <имя> [seed] §7— создать мир");
            sender.sendMessage(PREFIX + "§e/worldgen tp <имя> §7— телепортироваться в мир");
        }
        return true;
    }

    // ---- create ----

    private void create(CommandSender sender, String[] args) {
        String worldName = args[1].trim();
        if (!worldName.matches(NAME_PATTERN)) {
            sender.sendMessage(PREFIX + "§cИмя мира: только английские буквы, цифры, _ и - (до 32 символов).");
            return;
        }
        if (getServer().isLevelGenerated(worldName)) {
            sender.sendMessage(PREFIX + "§cМир с таким именем уже существует. Зайти: §e/worldgen tp " + worldName);
            return;
        }

        long seed = System.currentTimeMillis();
        if (args.length >= 3) {
            try {
                seed = Long.parseLong(args[2]);
            } catch (NumberFormatException exception) {
                sender.sendMessage(PREFIX + "§cSeed должен быть целым числом.");
                return;
            }
        }

        boolean created = getServer().generateLevel(worldName, seed, Generator.getGenerator("nexora"), new HashMap<>());
        Level level = created ? getServer().getLevelByName(worldName) : null;
        if (level == null) {
            sender.sendMessage(PREFIX + "§cНе удалось создать мир. Подробности в консоли сервера.");
            return;
        }
        getLogger().info("Created NEXORA world '" + worldName + "' with seed " + seed);
        sender.sendMessage(PREFIX + "§aМир создан: §f" + worldName + " §7(seed " + seed + ")§a. Готовлю точку входа...");

        // A new world has no generated chunks yet; find dry land and make it the world spawn.
        findSpawn(level, spawn -> {
            level.setSpawnLocation(new Vector3(spawn.x, spawn.y, spawn.z));
            sender.sendMessage(PREFIX + "§aМир готов. Зайти: §e/worldgen tp " + worldName);
        }, problem -> sender.sendMessage(PREFIX + "§c" + problem));
    }

    // ---- tp ----

    private void teleport(CommandSender sender, String worldName) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(PREFIX + "§cКоманда доступна только игроку.");
            return;
        }
        if (!worldName.matches(NAME_PATTERN)) {
            sender.sendMessage(PREFIX + "§cНеверное имя мира.");
            return;
        }
        if (!getServer().isLevelGenerated(worldName)) {
            sender.sendMessage(PREFIX + "§cМира '" + worldName + "' не существует. Создать: §e/worldgen create " + worldName);
            return;
        }
        if (!getServer().isLevelLoaded(worldName) && !getServer().loadLevel(worldName)) {
            sender.sendMessage(PREFIX + "§cНе удалось загрузить мир '" + worldName + "'. Смотри консоль сервера.");
            return;
        }
        Level level = getServer().getLevelByName(worldName);
        if (level == null) {
            sender.sendMessage(PREFIX + "§cМир '" + worldName + "' недоступен.");
            return;
        }

        // Existing worlds keep their saved spawn. Never run a fresh random spawn search
        // when a player merely uses /worldgen tp.
        if (level.getSpawnLocation().getY() < 255) {
            if (player.teleport(level.getSafeSpawn())) {
                player.sendMessage(PREFIX + "§aТелепорт к сохранённому спавну мира: §f" + worldName);
            } else {
                player.sendMessage(PREFIX + "§cТелепорт отменён (его мог заблокировать другой плагин).");
                getLogger().warning("Teleport of " + player.getName() + " to '" + worldName + "' was refused by the server or a plugin.");
            }
            return;
        }

        // Only worlds without a valid saved spawn need the safe-surface search.
        player.sendMessage(PREFIX + "§7Готовлю безопасную точку входа в мир §f" + worldName + "§7...");
        findSpawn(level, spawn -> {
            if (!player.isOnline()) return;
            level.setSpawnLocation(new Vector3(spawn.x, spawn.y, spawn.z));
            if (player.teleport(spawn)) {
                player.sendMessage(PREFIX + "§aСпавн мира создан, телепорт выполнен: §f" + worldName);
            } else {
                player.sendMessage(PREFIX + "§cТелепорт отменён (его мог заблокировать другой плагин).");
                getLogger().warning("Teleport of " + player.getName() + " to '" + worldName + "' was refused by the server or a plugin.");
            }
        }, problem -> {
            if (player.isOnline()) player.sendMessage(PREFIX + "§c" + problem);
        });
    }

    // ---- safe spawn search ----

    /**
     * Looks for dry land near 0,0 without blocking the server: it asks the level to generate and populate
     * a chunk, checks again a few ticks later, and only then inspects the column.
     */
    private void findSpawn(Level level, Consumer<Position> found, Consumer<String> failed) {
        List<int[]> candidates = new ArrayList<>();
        for (int cx = -SEARCH_RADIUS_CHUNKS; cx <= SEARCH_RADIUS_CHUNKS; cx += 2) {
            for (int cz = -SEARCH_RADIUS_CHUNKS; cz <= SEARCH_RADIUS_CHUNKS; cz += 2) {
                candidates.add(new int[]{cx, cz});
            }
        }
        candidates.sort(Comparator.comparingInt(c -> c[0] * c[0] + c[1] * c[1]));
        if (candidates.size() > MAX_CANDIDATES) {
            candidates = new ArrayList<>(candidates.subList(0, MAX_CANDIDATES));
        }
        new SpawnSearch(level, candidates, found, failed).step();
    }

    private final class SpawnSearch {
        private final Level level;
        private final List<int[]> candidates;
        private final Consumer<Position> found;
        private final Consumer<String> failed;
        private int index;
        private int waited;
        private Position firstSurface; // fallback if the whole area is water

        SpawnSearch(Level level, List<int[]> candidates, Consumer<Position> found, Consumer<String> failed) {
            this.level = level;
            this.candidates = candidates;
            this.found = found;
            this.failed = failed;
        }

        void step() {
            try {
                if (!getServer().isLevelLoaded(level.getFolderName())) {
                    failed.accept("Мир был выгружен, пока готовилась точка входа.");
                    return;
                }
                if (index >= candidates.size()) {
                    finishWithoutLand();
                    return;
                }
                int[] chunk = candidates.get(index);
                // true only when the chunk and its neighbours are generated and populated.
                if (!level.populateChunk(chunk[0], chunk[1], true)) {
                    if (++waited > CHUNK_TIMEOUT_STEPS) {
                        getLogger().error("Chunk " + chunk[0] + "," + chunk[1] + " of '" + level.getFolderName()
                                + "' did not generate in time. Check the console for generator errors above.");
                        failed.accept("Чанки мира не сгенерировались вовремя. Смотри ошибки генератора в консоли сервера.");
                        return;
                    }
                    getServer().getScheduler().scheduleDelayedTask(NexoraWorldGenPlugin.this, this::step, STEP_TICKS);
                    return;
                }
                waited = 0;
                index++;

                Position top = surfaceAt(chunk[0] * 16 + 8, chunk[1] * 16 + 8);
                if (top != null) {
                    if (firstSurface == null) {
                        firstSurface = top;
                    }
                    if (isDry(chunk[0] * 16 + 8, top, chunk[1] * 16 + 8)) {
                        found.accept(top);
                        return;
                    }
                }
                getServer().getScheduler().scheduleDelayedTask(NexoraWorldGenPlugin.this, this::step, 1);
            } catch (RuntimeException exception) {
                getLogger().error("Spawn search failed in '" + level.getFolderName() + "'", exception);
                failed.accept("Ошибка при поиске точки входа: " + exception.getMessage());
            }
        }

        private void finishWithoutLand() {
            if (firstSurface != null) {
                getLogger().warning("No dry land found near 0,0 in '" + level.getFolderName() + "'; using the centre.");
                found.accept(firstSurface);
            } else {
                failed.accept("Не нашёл поверхность в мире — генератор вернул пустые чанки. Смотри консоль.");
            }
        }

        /** The block above the highest non-air block of this column, or null if the column is empty. */
        private Position surfaceAt(int x, int z) {
            int min = level.getMinBlockY();
            for (int y = level.getMaxBlockY(); y > min; y--) {
                if (level.getBlockIdAt(x, y, z) != 0) {
                    return new Position(x + 0.5, y + 1.0, z + 0.5, level);
                }
            }
            return null;
        }

        private boolean isDry(int x, Position spawn, int z) {
            int groundId = level.getBlockIdAt(x, (int) spawn.y - 1, z);
            return !UNSAFE_TOP.contains(groundId);
        }
    }
}
