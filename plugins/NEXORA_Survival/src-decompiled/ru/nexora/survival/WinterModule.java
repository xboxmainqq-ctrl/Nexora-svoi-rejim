package ru.nexora.survival;

import cn.nukkit.Player;
import cn.nukkit.command.CommandSender;
import cn.nukkit.event.EventHandler;
import cn.nukkit.event.Listener;
import cn.nukkit.event.player.PlayerJoinEvent;
import cn.nukkit.event.player.PlayerQuitEvent;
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

/** Per-player winter ambience. All world effects are emitted on the server thread. */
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

    WinterModule(NEXORASurvival plugin) {
        this.plugin = plugin;
        this.store = new Store(new File(plugin.getDataFolder(), "winter.yml"));
        plugin.getServer().getScheduler().scheduleRepeatingTask((Plugin) plugin, this::tick, 10);
    }

    boolean handle(CommandSender sender, String command, String[] args) {
        if (!command.equalsIgnoreCase("music") && !command.equalsIgnoreCase("snow")) return false;
        if (!(sender instanceof Player player)) {
            sender.sendMessage("§cЭта команда доступна только игроку.");
            return true;
        }
        if (args.length != 1 || !(args[0].equalsIgnoreCase("on") || args[0].equalsIgnoreCase("off"))) {
            player.sendMessage(NEXORASurvival.PREFIX + "§e/" + command + " on §7или §e/" + command + " off");
            return true;
        }

        boolean enabled = args[0].equalsIgnoreCase("on");
        String setting = command.equalsIgnoreCase("music") ? "music" : "snow";
        String path = "players." + player.getUniqueId() + "." + setting;
        store.cfg.set(path, enabled);
        store.touch();
        store.flush();

        if (setting.equals("music")) {
            if (enabled) {
                playMusic(player);
                nextMusic.put(player.getUniqueId(), System.currentTimeMillis() + MUSIC_LENGTH_MS);
                player.sendMessage(NEXORASurvival.PREFIX + "§aТихая новогодняя музыка включена.");
            } else {
                nextMusic.remove(player.getUniqueId());
                stopSound(player, MUSIC_SOUND, true);
                player.sendMessage(NEXORASurvival.PREFIX + "§eМузыка выключена.");
            }
        } else {
            if (enabled) {
                nextSnowSound.put(player.getUniqueId(), 0L);
                player.sendMessage(NEXORASurvival.PREFIX + "§bПлавный снег включён. §7Чтобы отключить: §e/snow off");
            } else {
                nextSnowSound.remove(player.getUniqueId());
                stopSound(player, SNOW_SOUND, false);
                player.sendMessage(NEXORASurvival.PREFIX + "§eСнег выключен.");
            }
        }
        return true;
    }

    private boolean enabled(Player player, String setting) {
        return store.cfg.getBoolean("players." + player.getUniqueId() + "." + setting, false);
    }

    private void tick() {
        long now = System.currentTimeMillis();
        for (Player player : plugin.getServer().getOnlinePlayers().values()) {
            UUID id = player.getUniqueId();

            if (enabled(player, "music") && now >= nextMusic.getOrDefault(id, 0L)) {
                playMusic(player);
                nextMusic.put(id, now + MUSIC_LENGTH_MS);
            }

            if (enabled(player, "snow")) {
                spawnSnow(player);
                if (now >= nextSnowSound.getOrDefault(id, 0L)) {
                    playSound(player, SNOW_SOUND, 0.65f, 0.9f);
                    nextSnowSound.put(id, now + SNOW_SOUND_LENGTH_MS);
                }
            }
        }
    }

    private void spawnSnow(Player player) {
        // 5 light particles every half second, only for this player; no blocks or chunk updates.
        for (int i = 0; i < 5; i++) {
            double x = player.getX() + (random.nextDouble() - 0.5) * 13.0;
            double z = player.getZ() + (random.nextDouble() - 0.5) * 13.0;
            double y = player.getY() + 3.0 + random.nextDouble() * 6.0;
            player.getLevel().addParticle(
                    new GenericParticle(new Vector3(x, y, z), Particle.TYPE_SNOWFLAKE),
                    player
            );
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
        if (enabled(player, "music")) {
            nextMusic.put(id, System.currentTimeMillis() + MUSIC_LENGTH_MS);
            playMusic(player);
        }
        if (enabled(player, "snow")) {
            nextSnowSound.put(id, 0L);
        }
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
