package ru.nexora.survival;

import cn.nukkit.Player;
import cn.nukkit.command.CommandSender;
import cn.nukkit.event.EventHandler;
import cn.nukkit.event.Listener;
import cn.nukkit.event.player.PlayerChatEvent;
import cn.nukkit.event.player.PlayerDeathEvent;
import cn.nukkit.event.player.PlayerMoveEvent;
import cn.nukkit.event.player.PlayerQuitEvent;
import cn.nukkit.event.player.PlayerTeleportEvent;
import cn.nukkit.level.Location;

import java.io.File;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Everyday player utilities: private messages, ignore, AFK, heal/feed and /back. */
final class UtilityModule implements Listener {
    private static final String PREFIX = NEXORASurvival.PREFIX;
    private final NEXORASurvival plugin;
    private final Store store;
    private final Map<UUID, UUID> replies = new HashMap<>();
    private final Map<UUID, Location> lastLocations = new HashMap<>();
    private final Set<UUID> afk = new HashSet<>();
    private final Set<UUID> skipBackCapture = new HashSet<>();

    UtilityModule(NEXORASurvival plugin) {
        this.plugin = plugin;
        this.store = new Store(new File(plugin.getDataFolder(), "utilities.yml"));
    }

    void flush() {
        store.flush();
    }

    boolean handle(CommandSender sender, String command, String[] args) {
        switch (command.toLowerCase(Locale.ROOT)) {
            case "msg":
            case "tell":
            case "w":
            case "whisper":
                privateMessage(sender, args);
                return true;
            case "reply":
            case "r":
                reply(sender, args);
                return true;
            case "ignore":
                ignore(sender, args);
                return true;
            case "afk":
                toggleAfk(sender);
                return true;
            case "back":
                back(sender);
                return true;
            case "heal":
                heal(sender, args);
                return true;
            case "feed":
                feed(sender, args);
                return true;
            default:
                return false;
        }
    }

    private Player player(CommandSender sender) {
        if (sender instanceof Player p) return p;
        sender.sendMessage("§cЭта команда доступна только игроку.");
        return null;
    }

    private Player find(String name) {
        if (name == null) return null;
        for (Player online : plugin.getServer().getOnlinePlayers().values()) {
            if (online.getName().equalsIgnoreCase(name)) return online;
        }
        return null;
    }

    private void privateMessage(CommandSender sender, String[] args) {
        Player from = player(sender);
        if (from == null) return;
        if (args.length < 2) {
            from.sendMessage(PREFIX + "§e/msg <игрок> <сообщение>");
            return;
        }
        Player target = find(args[0]);
        if (target == null || !target.isOnline()) {
            from.sendMessage(PREFIX + "§cИгрок не найден или не в сети.");
            return;
        }
        if (target.getUniqueId().equals(from.getUniqueId())) {
            from.sendMessage(PREFIX + "§cНельзя отправить сообщение самому себе.");
            return;
        }
        if (isIgnoring(target, from.getUniqueId())) {
            from.sendMessage(PREFIX + "§cЭтот игрок отключил личные сообщения от тебя.");
            return;
        }
        String message = NEXORASurvival.clean(String.join(" ", Arrays.copyOfRange(args, 1, args.length)));
        if (message.isEmpty()) return;
        from.sendMessage("§8[§dЯ §7→ §f" + target.getName() + "§8] §f" + message);
        target.sendMessage("§8[§f" + from.getName() + " §7→ §dТебе§8] §f" + message);
        replies.put(from.getUniqueId(), target.getUniqueId());
        replies.put(target.getUniqueId(), from.getUniqueId());
        resetAfk(from);
        resetAfk(target);
    }

    private void reply(CommandSender sender, String[] args) {
        Player from = player(sender);
        if (from == null) return;
        UUID targetId = replies.get(from.getUniqueId());
        if (targetId == null) {
            from.sendMessage(PREFIX + "§cНекому отвечать. Используй §e/msg <игрок> <сообщение>§c.");
            return;
        }
        Player target = null;
        for (Player online : plugin.getServer().getOnlinePlayers().values()) {
            if (online.getUniqueId().equals(targetId)) {
                target = online;
                break;
            }
        }
        if (target == null || !target.isOnline()) {
            from.sendMessage(PREFIX + "§cИгрок уже вышел с сервера.");
            replies.remove(from.getUniqueId());
            return;
        }
        if (args.length == 0) {
            from.sendMessage(PREFIX + "§e/r <сообщение>");
            return;
        }
        if (isIgnoring(target, from.getUniqueId())) {
            from.sendMessage(PREFIX + "§cЭтот игрок отключил личные сообщения от тебя.");
            return;
        }
        String message = NEXORASurvival.clean(String.join(" ", args));
        if (message.isEmpty()) return;
        from.sendMessage("§8[§dЯ §7→ §f" + target.getName() + "§8] §f" + message);
        target.sendMessage("§8[§f" + from.getName() + " §7→ §dТебе§8] §f" + message);
        replies.put(from.getUniqueId(), target.getUniqueId());
        replies.put(target.getUniqueId(), from.getUniqueId());
        resetAfk(from);
        resetAfk(target);
    }

    private void ignore(CommandSender sender, String[] args) {
        Player from = player(sender);
        if (from == null) return;
        if (args.length == 0) {
            from.sendMessage(PREFIX + "§e/ignore <игрок>");
            return;
        }
        Player target = find(args[0]);
        UUID targetId = target == null ? null : target.getUniqueId();
        if (targetId == null) {
            for (Player online : plugin.getServer().getOnlinePlayers().values()) {
                if (online.getName().equalsIgnoreCase(args[0])) {
                    targetId = online.getUniqueId();
                    break;
                }
            }
        }
        if (targetId == null) {
            from.sendMessage(PREFIX + "§cУкажи игрока, который сейчас в сети.");
            return;
        }
        if (targetId.equals(from.getUniqueId())) {
            from.sendMessage(PREFIX + "§cНельзя игнорировать самого себя.");
            return;
        }
        String path = "ignored." + from.getUniqueId() + "." + targetId;
        boolean nowIgnored = !store.cfg.getBoolean(path, false);
        store.cfg.set(path, nowIgnored);
        store.touch();
        store.flush();
        from.sendMessage(PREFIX + (nowIgnored
                ? "§aЛичные сообщения игрока §f" + args[0] + " §aтеперь скрыты."
                : "§aИгрок §f" + args[0] + " §aбольше не игнорируется."));
    }

    private boolean isIgnoring(Player target, UUID sender) {
        return store.cfg.getBoolean("ignored." + target.getUniqueId() + "." + sender, false);
    }

    private void toggleAfk(CommandSender sender) {
        Player p = player(sender);
        if (p == null) return;
        UUID id = p.getUniqueId();
        if (afk.remove(id)) {
            p.sendMessage(PREFIX + "§aТы больше не AFK.");
            plugin.getServer().broadcastMessage("§8[§aAFK§8] §f" + p.getName() + " §7вернулся.");
        } else {
            afk.add(id);
            p.sendMessage(PREFIX + "§eТы отмечен как AFK.");
            plugin.getServer().broadcastMessage("§8[§eAFK§8] §f" + p.getName() + " §7сейчас отошёл.");
        }
    }

    private void resetAfk(Player p) {
        if (afk.remove(p.getUniqueId())) {
            plugin.getServer().broadcastMessage("§8[§aAFK§8] §f" + p.getName() + " §7вернулся.");
        }
    }

    private void back(CommandSender sender) {
        Player p = player(sender);
        if (p == null) return;
        Location destination = lastLocations.remove(p.getUniqueId());
        if (destination == null || destination.getLevel() == null) {
            p.sendMessage(PREFIX + "§cНет сохранённой точки возврата.");
            return;
        }
        skipBackCapture.add(p.getUniqueId());
        if (!p.teleport(destination)) {
            skipBackCapture.remove(p.getUniqueId());
            lastLocations.put(p.getUniqueId(), destination);
            p.sendMessage(PREFIX + "§cНе удалось вернуться в прошлую точку.");
            return;
        }
        p.sendMessage(PREFIX + "§aТы вернулся в предыдущую точку.");
    }

    private void heal(CommandSender sender, String[] args) {
        Player target;
        if (args.length == 0) {
            target = player(sender);
        } else {
            if (!NEXORASurvival.isAdmin(sender)) {
                sender.sendMessage(PREFIX + "§cНужно право администратора, чтобы лечить других игроков.");
                return;
            }
            target = find(args[0]);
            if (target == null) {
                sender.sendMessage(PREFIX + "§cИгрок не найден.");
                return;
            }
        }
        if (target == null) return;
        target.setHealth(target.getMaxHealth());
        target.sendMessage(PREFIX + "§aЗдоровье восстановлено.");
        if (!target.equals(sender)) sender.sendMessage(PREFIX + "§aТы восстановил здоровье игроку §f" + target.getName() + "§a.");
    }

    private void feed(CommandSender sender, String[] args) {
        Player target;
        if (args.length == 0) {
            target = player(sender);
        } else {
            if (!NEXORASurvival.isAdmin(sender)) {
                sender.sendMessage(PREFIX + "§cНужно право администратора, чтобы кормить других игроков.");
                return;
            }
            target = find(args[0]);
            if (target == null) {
                sender.sendMessage(PREFIX + "§cИгрок не найден.");
                return;
            }
        }
        if (target == null) return;
        target.getFoodData().setLevel(20, 20);
        target.sendMessage(PREFIX + "§aГолод восстановлен.");
        if (!target.equals(sender)) sender.sendMessage(PREFIX + "§aТы восстановил сытость игроку §f" + target.getName() + "§a.");
    }

    private Location copy(Location location) {
        return new Location(location.getX(), location.getY(), location.getZ(),
                location.getYaw(), location.getPitch(), location.getLevel());
    }

    @EventHandler
    public void onTeleport(PlayerTeleportEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        if (skipBackCapture.remove(id)) return;
        if (event.getFrom() != null && event.getFrom().getLevel() != null) {
            lastLocations.put(id, copy(event.getFrom()));
        }
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent event) {
        Player p = event.getEntity();
        lastLocations.put(p.getUniqueId(), new Location(p.getX(), p.getY(), p.getZ(),
                p.getYaw(), p.getPitch(), p.getLevel()));
    }

    @EventHandler
    public void onMove(PlayerMoveEvent event) {
        if (event.getFrom().getFloorX() != event.getTo().getFloorX()
                || event.getFrom().getFloorY() != event.getTo().getFloorY()
                || event.getFrom().getFloorZ() != event.getTo().getFloorZ()) {
            resetAfk(event.getPlayer());
        }
    }

    @EventHandler
    public void onChat(PlayerChatEvent event) {
        resetAfk(event.getPlayer());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        afk.remove(id);
        replies.remove(id);
        skipBackCapture.remove(id);
    }
}
