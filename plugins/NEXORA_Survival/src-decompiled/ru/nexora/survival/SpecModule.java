package ru.nexora.survival;

import cn.nukkit.Player;
import cn.nukkit.command.CommandSender;
import cn.nukkit.event.EventHandler;
import cn.nukkit.event.Listener;
import cn.nukkit.event.player.PlayerQuitEvent;
import cn.nukkit.level.Location;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

final class SpecModule implements Listener {
    private final NEXORASurvival plugin;
    private final Map<UUID, Session> sessions = new HashMap<>();

    SpecModule(NEXORASurvival plugin) {
        this.plugin = plugin;
    }

    boolean handle(CommandSender sender, String command, String[] args) {
        if (!command.equals("spec")) return false;
        if (!(sender instanceof Player viewer)) {
            sender.sendMessage("§cКоманда доступна только игроку.");
            return true;
        }
        if (!NEXORASurvival.isAdmin(sender) && !plugin.rankBridge().hasStaffRankAtLeast(viewer.getUniqueId(), 1)) {
            viewer.sendMessage(NEXORASurvival.PREFIX + "§cДоступно с должности МЛ. ХЕЛПЕР.");
            return true;
        }
        if (args.length == 0 || args[0].equalsIgnoreCase("off") || args[0].equalsIgnoreCase("stop")) {
            if (!stop(viewer.getUniqueId(), true)) {
                viewer.sendMessage(NEXORASurvival.PREFIX + "§eТы сейчас не следишь за игроком.");
            }
            return true;
        }
        Player target = plugin.getServer().getPlayerExact(args[0]);
        if (target == null || !target.isOnline()) {
            viewer.sendMessage(NEXORASurvival.PREFIX + "§cИгрок должен быть в сети.");
            return true;
        }
        if (target.getUniqueId().equals(viewer.getUniqueId())) {
            viewer.sendMessage(NEXORASurvival.PREFIX + "§cНельзя следить за самим собой.");
            return true;
        }
        stop(viewer.getUniqueId(), true);
        Location original = viewer.getLocation();
        int oldGamemode = viewer.getGamemode();
        sessions.put(viewer.getUniqueId(), new Session(target.getUniqueId(), original, oldGamemode));
        viewer.setGamemode(3);
        viewer.teleport(target.getLocation().add(2.0, 1.0, 2.0));
        viewer.sendMessage(NEXORASurvival.PREFIX + "§aНаблюдение за §f" + target.getName() + "§a включено. §7/spec off — выйти.");
        return true;
    }

    private boolean stop(UUID viewerId, boolean restore) {
        Session session = sessions.remove(viewerId);
        if (session == null) return false;
        Player viewer = plugin.getServer().getPlayer(viewerId).orElse(null);
        if (restore && viewer != null && viewer.isOnline()) {
            viewer.setGamemode(session.gamemode);
            viewer.teleport(session.location);
            viewer.sendMessage(NEXORASurvival.PREFIX + "§aНаблюдение завершено.");
        }
        return true;
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        sessions.remove(id);
        for (Map.Entry<UUID, Session> entry : new java.util.ArrayList<>(sessions.entrySet())) {
            if (entry.getValue().target.equals(id)) {
                stop(entry.getKey(), true);
            }
        }
    }

    void shutdown() {
        for (UUID id : new java.util.ArrayList<>(sessions.keySet())) stop(id, true);
    }

    private static final class Session {
        final UUID target;
        final Location location;
        final int gamemode;
        Session(UUID target, Location location, int gamemode) {
            this.target = target;
            this.location = location;
            this.gamemode = gamemode;
        }
    }
}
