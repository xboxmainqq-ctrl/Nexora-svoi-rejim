package ru.nexora.worldgen;

import cn.nukkit.plugin.PluginBase;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Loads validated Blender-exported voxel blueprints from the plugin data folder. */
final class StructureBlueprintRegistry {
    private static volatile List<Blueprint> blueprints = List.of();

    private StructureBlueprintRegistry() {}

    static void load(PluginBase plugin) {
        Path directory = plugin.getDataFolder().toPath().resolve("structures");
        try {
            Files.createDirectories(directory);
            plugin.saveResource("structures/sample_cottage.json", false);
            List<Blueprint> loaded = new ArrayList<>();
            try (var files = Files.list(directory)) {
                for (Path file : files.filter(p -> p.getFileName().toString().endsWith(".json"))
                        .sorted(Comparator.comparing(p -> p.getFileName().toString())).toList()) {
                    try {
                        Blueprint blueprint = parse(Files.readString(file, StandardCharsets.UTF_8));
                        loaded.add(blueprint);
                        plugin.getLogger().info("Loaded voxel blueprint '" + blueprint.name
                                + "' (" + blueprint.sizeX + "x" + blueprint.sizeY + "x" + blueprint.sizeZ + ")");
                    } catch (Exception exception) {
                        plugin.getLogger().warning("Ignoring invalid structure blueprint " + file.getFileName()
                                + ": " + exception.getMessage());
                    }
                }
            }
            blueprints = List.copyOf(loaded);
            plugin.getLogger().info("Loaded " + blueprints.size() + " custom voxel blueprint(s).");
        } catch (IOException exception) {
            blueprints = List.of();
            plugin.getLogger().error("Could not load custom structure blueprints.", exception);
        }
    }

    static List<Blueprint> all() { return blueprints; }

    private static Blueprint parse(String json) {
        JsonObject root = JsonParser.parseString(json).getAsJsonObject();
        if (!"nexora-voxel-structure".equals(root.get("format").getAsString())
                || root.get("version").getAsInt() != 1) {
            throw new IllegalArgumentException("unsupported blueprint format/version");
        }
        String name = root.get("name").getAsString().replaceAll("[^A-Za-z0-9_-]", "_");
        int[] size = triple(root.getAsJsonArray("size"), "size");
        int[] origin = triple(root.getAsJsonArray("origin"), "origin");
        for (int dimension : size) if (dimension < 1 || dimension > 16)
            throw new IllegalArgumentException("each dimension must be between 1 and 16 blocks");
        for (int axis = 0; axis < 3; axis++)
            if (origin[axis] < 0 || origin[axis] >= size[axis])
                throw new IllegalArgumentException("origin is outside blueprint bounds");

        JsonArray blocksJson = root.getAsJsonArray("blocks");
        if (blocksJson == null || blocksJson.isEmpty() || blocksJson.size() > 4096)
            throw new IllegalArgumentException("blocks must contain 1..4096 entries");
        List<Block> blocks = new ArrayList<>(blocksJson.size());
        boolean[][][] occupied = new boolean[size[0]][size[1]][size[2]];
        for (JsonElement element : blocksJson) {
            JsonArray tuple = element.getAsJsonArray();
            if (tuple.size() != 4) throw new IllegalArgumentException("each block must be [x,y,z,id]");
            int x=tuple.get(0).getAsInt(), y=tuple.get(1).getAsInt();
            int z=tuple.get(2).getAsInt(), id=tuple.get(3).getAsInt();
            if (x<0||x>=size[0]||y<0||y>=size[1]||z<0||z>=size[2])
                throw new IllegalArgumentException("block coordinate outside blueprint bounds");
            if (id<0||id>255) throw new IllegalArgumentException("block ID must be 0..255 for this Nukkit target");
            if (occupied[x][y][z]) throw new IllegalArgumentException("duplicate block coordinate");
            occupied[x][y][z]=true;
            blocks.add(new Block(x,y,z,id));
        }
        return new Blueprint(name,size[0],size[1],size[2],origin[0],origin[1],origin[2],List.copyOf(blocks));
    }

    private static int[] triple(JsonArray array, String label) {
        if (array == null || array.size()!=3) throw new IllegalArgumentException(label+" must have 3 integers");
        return new int[]{array.get(0).getAsInt(),array.get(1).getAsInt(),array.get(2).getAsInt()};
    }

    static final class Blueprint {
        final String name;
        final int sizeX,sizeY,sizeZ,originX,originY,originZ;
        final List<Block> blocks;
        Blueprint(String name,int sx,int sy,int sz,int ox,int oy,int oz,List<Block> blocks) {
            this.name=name; sizeX=sx; sizeY=sy; sizeZ=sz;
            originX=ox; originY=oy; originZ=oz; this.blocks=blocks;
        }
    }
    static final class Block {
        final int x,y,z,id;
        Block(int x,int y,int z,int id){this.x=x;this.y=y;this.z=z;this.id=id;}
    }
}
