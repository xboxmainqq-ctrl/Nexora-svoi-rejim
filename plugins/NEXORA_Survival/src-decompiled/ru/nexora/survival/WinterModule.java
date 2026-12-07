package ru.nexora.survival;

import cn.nukkit.Player;
import cn.nukkit.command.CommandSender;
import cn.nukkit.event.EventHandler;
import cn.nukkit.event.Listener;
import cn.nukkit.event.player.PlayerJoinEvent;
import cn.nukkit.event.player.PlayerQuitEvent;
import cn.nukkit.level.Level;
import cn.nukkit.level.format.FullChunk;
import cn.nukkit.level.particle.GenericParticle;
import cn.nukkit.level.particle.Particle;
import cn.nukkit.math.Vector3;
import cn.nukkit.network.protocol.PlaySoundPacket;
import cn.nukkit.network.protocol.StopSoundPacket;
import cn.nukkit.plugin.Plugin;
import java.io.File;
import java.util.HashMap;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

/** Winter ambience with world-wide snowfall in all currently loaded chunks. */
final class WinterModule implements Listener {
    private static final String MUSIC_SOUND = "music.nexora.winter";
    private static final String SNOW_SOUND = "ambient.nexora.snowfall";
    private static final long MUSIC_LENGTH_MS = 31_500L;
    private static final long SNOW_SOUND_LENGTH_MS = 8_500L;

    private final NEXORASurvival plugin;
    private final Store store;
    private final Random random = new Random();
    private final Map<UUID, Long> nextMusic = new HashMap<>();
    private final Map<UUID, Long> nextSnowSound = new HashMap<>();
    private boolean worldSnowEnabled;

    WinterModule(NEXORASurvival plugin) {
        this.plugin = plugin;
        this.store = new Store(new File(plugin.getDataFolder(), "winter.yml"));
        this.worldSnowEnabled = store.cfg.getBoolean("snow.enabled", false);
        plugin.getServer().getScheduler().scheduleRepeatingTask((Plugin) plugin, this::tick, 10);
    }

    boolean handle(CommandSender sender, String command, String[] args) {
        if (!command.equalsIgnoreCase("music") && !command.equalsIgnoreCase("snow")) return false;
        if (args.length != 1 || !(args[0].equalsIgnoreCase("on") || args[0].equalsIgnoreCase("off"))) {
            sender.sendMessage(NEXORASurvival.PREFIX + "§e/" + command + " on §7или §e/" + command + " off");
            return true;
        }

        boolean enabled = args[0].equalsIgnoreCase("on");
        if (command.equalsIgnoreCase("snow")) {
            worldSnowEnabled = enabled;
            store.cfg.set("snow.enabled", enabled);
            store.touch();
            store.flush();
            if (enabled) {
                for (Player online : plugin.getServer().getOnlinePlayers().values()) {
                    nextSnowSound.put(online.getUniqueId(), 0L);
                }
                sender.sendMessage(NEXORASurvival.PREFIX + "§bСнегопад включён во всём мире.");
            } else {
                nextSnowSound.clear();
                sender.sendMessage(NEXORASurvival.PREFIX + "§eСнегопад во всём мире выключен.");
            }
            return true;
        }

        if (!(sender instanceof Player player)) {
            sender.sendMessage("§cМузыку можно включить только в игре.");
            return true;
        }
        store.cfg.set("players." + player.getUniqueId() + ".music", enabled);
        store.touch();
        store.flush();
        if (enabled) {
            playMusic(player);
            nextMusic.put(player.getUniqueId(), System.currentTimeMillis() + MUSIC_LENGTH_MS);
            player.sendMessage(NEXORASurvival.PREFIX + "§aТихая новогодняя музыка включена.");
        } else {
            nextMusic.remove(player.getUniqueId());
            stopSound(player, MUSIC_SOUND, true);
            player.sendMessage(NEXORASurvival.PREFIX + "§eМузыка выключена.");
        }
        return true;
    }

    private boolean musicEnabled(Player player) {
        return store.cfg.getBoolean("players." + player.getUniqueId() + ".music", false);
    }

    private void tick() {
        long now = System.currentTimeMillis();
        for (Player player : plugin.getServer().getOnlinePlayers().values()) {
            UUID id = player.getUniqueId();
            if (musicEnabled(player) && now >= nextMusic.getOrDefault(id, 0L)) {
                playMusic(player);
                nextMusic.put(id, now + MUSIC_LENGTH_MS);
            }
            if (worldSnowEnabled && now >= nextSnowSound.getOrDefault(id, 0L)) {
                playSound(player, SNOW_SOUND, 0.45f, 0.9f);
                nextSnowSound.put(id, now + SNOW_SOUND_LENGTH_MS);
            }
        }

        // Every second, scatter a small number of flakes through every loaded chunk.
        if (worldSnowEnabled && now % 1000L < 500L) {
            spawnWorldSnow();
        }
    }

    private void spawnWorldSnow() {
        // Level.addParticle broadcasts to clients watching the particle's chunk.
        // Thus the effect exists throughout the loaded world, not in a player-centered radius.
        for (Level level : plugin.getServer().getLevels().values()) {
            for (FullChunk chunk : level.getChunks().values()) {
                for (int i = 0; i < 3; i++) {
                    int localX = random.nextInt(16);
                    int localZ = random.nextInt(16);
                    int x = (chunk.getX() << 4) + localX;
                    int z = (chunk.getZ() << 4) + localZ;
                    int surfaceY = chunk.getHighestBlockAt(localX, localZ);
                    int y = Math.min(level.getMaxBlockY() - 1,
                            Math.max(level.getMinBlockY() + 2, surfaceY + 3 + random.nextInt(8)));
                    level.addParticle(new GenericParticle(
                            new Vector3(x + 0.5, y, z + 0.5), Particle.TYPE_SNOWFLAKE));
                }
            }
        }
    }

    private void playMusic(Player player) {
        playSound(player, MUSIC_SOUND, 0.9f, 1.0f);
    }

    private void playSound(Player player, String sound, float volume, float pitch) {
        PlaySoundPacket packet = new PlaySoundPacket();
        packet.name = sound;
        packet.x = (int) Math.floor(player.getX());
        packet.y = (int) Math.floor(player.getY());
        packet.z = (int) Math.floor(player.getZ());
        packet.volume = volume;
        packet.pitch = pitch;
        player.dataPacket(packet);
    }

    private void stopSound(Player player, String sound, boolean music) {
        StopSoundPacket packet = new StopSoundPacket();
        packet.name = sound;
        packet.stopAll = false;
        packet.stopMusicLegacy = music;
        player.dataPacket(packet);
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        UUID id = player.getUniqueId();
        if (musicEnabled(player)) {
            nextMusic.put(id, System.currentTimeMillis() + MUSIC_LENGTH_MS);
            playMusic(player);
        }
        if (worldSnowEnabled) nextSnowSound.put(id, 0L);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        nextMusic.remove(id);
        nextSnowSound.remove(id);
    }

    void flush() {
        store.flush();
    }
}
