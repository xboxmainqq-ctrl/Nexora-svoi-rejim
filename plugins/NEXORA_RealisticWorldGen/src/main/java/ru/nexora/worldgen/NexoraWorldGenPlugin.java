package ru.nexora.worldgen;

import cn.nukkit.Player;
import cn.nukkit.command.Command;
import cn.nukkit.command.CommandSender;
import cn.nukkit.level.Level;
import cn.nukkit.level.generator.Generator;
import cn.nukkit.plugin.PluginBase;

import java.io.IOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.HashMap;

public final class NexoraWorldGenPlugin extends PluginBase {

    @Override
    public void onEnable() {
        getServer().getPluginManager().registerEvents(new StructureLootListener(this), this);
        if (!Generator.addGenerator(NexoraGenerator.class, "nexora", Generator.TYPE_INFINITE)) {
            getLogger().warning("Generator name 'nexora' is already registered; keeping the existing registration.");
        }
        getServer().getCommandMap().register("nexora", new Command("worldgen", "Manage NEXORA worlds", "/worldgen create <name> [seed] | /worldgen tp <name> | /worldgen delete <name> confirm") {
            {
                setPermission("nexora.worldgen.create");
            }

            @Override
            public boolean execute(CommandSender sender, String label, String[] args) {
                if (!sender.hasPermission("nexora.worldgen.create")) {
                    sender.sendMessage("§cYou do not have permission.");
                    return true;
                }

                if (args.length >= 2 && args[0].equalsIgnoreCase("delete")) {
                    String worldName = args[1].trim();
                    if (!worldName.matches("[A-Za-z0-9_-]{1,32}")) {
                        sender.sendMessage("§cInvalid world name.");
                        return true;
                    }
                    if (args.length < 3 || !args[2].equalsIgnoreCase("confirm")) {
                        sender.sendMessage("§eThis permanently deletes world §f" + worldName + "§e.");
                        sender.sendMessage("§eRepeat the command to confirm: §f/worldgen delete " + worldName + " confirm");
                        return true;
                    }
                    deleteWorld(sender, worldName);
                    return true;
                }

                if (args.length >= 2 && args[0].equalsIgnoreCase("tp")) {
                    if (!(sender instanceof Player player)) {
                        sender.sendMessage("§cThis command can only be used in-game.");
                        return true;
                    }

                    String worldName = args[1].trim();
                    if (!worldName.matches("[A-Za-z0-9_\\-]{1,32}")) {
                        sender.sendMessage("§cInvalid world name.");
                        return true;
                    }
                    if (!getServer().isLevelGenerated(worldName)) {
                        sender.sendMessage("§cWorld '" + worldName + "' does not exist.");
                        return true;
                    }
                    if (!getServer().isLevelLoaded(worldName) && !getServer().loadLevel(worldName)) {
                        sender.sendMessage("§cCould not load world '" + worldName + "'. Check the console.");
                        return true;
                    }

                    Level target = getServer().getLevelByName(worldName);
                    if (target == null) {
                        sender.sendMessage("§cWorld '" + worldName + "' is unavailable.");
                        return true;
                    }

                    player.teleport(target.getSafeSpawn());
                    sender.sendMessage("§aTeleported to NEXORA world: §f" + worldName);
                    return true;
                }

                if (args.length < 2 || !args[0].equalsIgnoreCase("create")) {
                    sender.sendMessage("§eUsage: /worldgen create <name> [seed]");
                    sender.sendMessage("§eUsage: /worldgen tp <name>");
                    sender.sendMessage("§eUsage: /worldgen delete <name> confirm");
                    return true;
                }

                String worldName = args[1].trim();
                if (!worldName.matches("[A-Za-z0-9_\\-]{1,32}")) {
                    sender.sendMessage("§cWorld name may contain only English letters, numbers, _ and - (max 32).");
                    return true;
                }
                if (getServer().isLevelGenerated(worldName)) {
                    sender.sendMessage("§cA world with this name already exists.");
                    return true;
                }

                long seed = System.currentTimeMillis();
                if (args.length >= 3) {
                    try {
                        seed = Long.parseLong(args[2]);
                    } catch (NumberFormatException exception) {
                        sender.sendMessage("§cSeed must be a whole number.");
                        return true;
                    }
                }

                HashMap<String, Object> options = new HashMap<>();
                boolean created = getServer().generateLevel(worldName, seed, Generator.getGenerator("nexora"), options);
                if (created) {
                    sender.sendMessage("§aNEXORA world created: §f" + worldName + " §7(seed " + seed + ")");
                    getLogger().info("Created NEXORA world '" + worldName + "' with seed " + seed);
                } else {
                    sender.sendMessage("§cCould not create world. Check the server console.");
                }
                return true;
            }
        });
        getLogger().info("NEXORA Realistic WorldGen enabled. Generator: nexora");
    }

    private void deleteWorld(CommandSender sender, String worldName) {
        Level defaultLevel = getServer().getDefaultLevel();
        if (defaultLevel != null && defaultLevel.getFolderName().equalsIgnoreCase(worldName)) {
            sender.sendMessage("§cThe default world cannot be deleted while the server is running.");
            return;
        }

        Path worldsRoot = Paths.get(getServer().getDataPath(), "worlds").toAbsolutePath().normalize();
        Path worldPath = worldsRoot.resolve(worldName).normalize();
        if (!worldPath.getParent().equals(worldsRoot) || Files.isSymbolicLink(worldPath)
                || !Files.isDirectory(worldPath)) {
            sender.sendMessage("§cUnsafe or invalid world folder. Nothing was deleted.");
            return;
        }

        try {
            Path realRoot = worldsRoot.toRealPath();
            Path realWorld = worldPath.toRealPath();
            if (!realWorld.getParent().equals(realRoot)) {
                sender.sendMessage("§cWorld folder is outside the worlds directory. Nothing was deleted.");
                return;
            }

            Level loaded = getServer().getLevelByName(worldName);
            if (loaded != null) {
                if (defaultLevel == null) {
                    sender.sendMessage("§cDefault world is unavailable. Nothing was deleted.");
                    return;
                }

                // Nukkit refuses to unload a level while players are still inside it.
                // Move everyone to the default world's safe spawn before unloading.
                // Teleporting removes a player from the source level's player map.
                // Iterate over a snapshot to avoid ConcurrentModificationException.
                for (Player player : new ArrayList<>(loaded.getPlayers().values())) {
                    if (!player.teleport(defaultLevel.getSafeSpawn())) {
                        sender.sendMessage("§cCould not move all players out of the world. Nothing was deleted.");
                        return;
                    }
                }
                if (!loaded.getPlayers().isEmpty()) {
                    sender.sendMessage("§cThe world is still occupied. Nothing was deleted.");
                    return;
                }

                if (!loaded.save(true)) {
                    sender.sendMessage("§cCould not save the world. Nothing was deleted.");
                    return;
                }
                if (!getServer().unloadLevel(loaded)) {
                    sender.sendMessage("§cCould not unload the world (another plugin may have cancelled it).");
                    return;
                }
            }

            deleteDirectory(realWorld);
            sender.sendMessage("§aWorld §f" + worldName + " §ahas been deleted.");
            getLogger().info("Deleted world '" + worldName + "' from " + realWorld);
        } catch (IOException | RuntimeException exception) {
            sender.sendMessage("§cCould not delete world '" + worldName + "'. Check the console.");
            getLogger().error("Failed to delete world '" + worldName + "'", exception);
        }
    }

    private static void deleteDirectory(Path directory) throws IOException {
        Files.walkFileTree(directory, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) throws IOException {
                Files.delete(file);
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult postVisitDirectory(Path dir, IOException exception) throws IOException {
                if (exception != null) throw exception;
                Files.delete(dir);
                return FileVisitResult.CONTINUE;
            }
        });
    }
}