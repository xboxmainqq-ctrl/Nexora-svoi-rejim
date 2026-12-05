package ru.nexora.survival;

import cn.nukkit.Player;
import cn.nukkit.command.CommandSender;
import cn.nukkit.event.EventHandler;
import cn.nukkit.event.Listener;
import cn.nukkit.event.inventory.InventoryTransactionEvent;
import cn.nukkit.event.player.PlayerQuitEvent;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

final class InvseeModule implements Listener {
    private final NEXORASurvival plugin;
    private final Map<UUID, UUID> viewing = new HashMap<>();

    InvseeModule(NEXORASurvival plugin) {
        this.plugin = plugin;
    }

    boolean handle(CommandSender sender, String command, String[] args) {
        if (!command.equals("invsee")) return false;
        if (!(sender instanceof Player viewer)) {
            sender.sendMessage("§cКоманда доступна только игроку.");
            return true;
        }
        if (!NEXORASurvival.isAdmin(sender) && !plugin.rankBridge().hasPrivilegeAtLeast(viewer.getUniqueId(), "griefer")) {
            viewer.sendMessage(NEXORASurvival.PREFIX + "§cДоступно с привилегии ГРИФЕР.");
            return true;
        }
        if (args.length != 1) {
            viewer.sendMessage("§e/invsee <игрок|off>");
            return true;
        }
        if (args[0].equalsIgnoreCase("off") || args[0].equalsIgnoreCase("close")) {
            closeView(viewer.getUniqueId());
            viewer.sendMessage(NEXORASurvival.PREFIX + "§aПросмотр инвентаря закрыт.");
            return true;
        }
        closeView(viewer.getUniqueId());
        Player target = plugin.getServer().getPlayerExact(args[0]);
        if (target == null || !target.isOnline()) {
            viewer.sendMessage(NEXORASurvival.PREFIX + "§cИгрок должен быть в сети.");
            return true;
        }
        if (target.getUniqueId().equals(viewer.getUniqueId())) {
            viewer.sendMessage(NEXORASurvival.PREFIX + "§cНельзя открыть собственный инвентарь через /invsee.");
            return true;
        }
        int window = viewer.addWindow(target.getInventory());
        if (window < 0) {
            viewer.sendMessage(NEXORASurvival.PREFIX + "§cНе удалось открыть инвентарь игрока.");
            return true;
        }
        viewing.put(viewer.getUniqueId(), target.getUniqueId());
        viewer.sendMessage(NEXORASurvival.PREFIX + "§aОткрыт инвентарь §f" + target.getName() + "§a. §7Просмотр только для чтения.");
        return true;
    }

    @EventHandler
    public void onInventoryTransaction(InventoryTransactionEvent event) {
        Player viewer = event.getTransaction().getSource();
        UUID targetId = viewing.get(viewer.getUniqueId());
        if (targetId == null) return;
        Player target = plugin.getServer().getPlayer(targetId).orElse(null);
        if (target != null && event.getTransaction().getInventories().contains(target.getInventory())) {
            event.setCancelled();
        }
    }

    private void closeView(UUID viewerId) {
        UUID targetId = viewing.remove(viewerId);
        if (targetId == null) return;
        Player viewer = plugin.getServer().getPlayer(viewerId).orElse(null);
        Player target = plugin.getServer().getPlayer(targetId).orElse(null);
        if (viewer != null && target != null) viewer.removeWindow(target.getInventory());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        closeView(id);
        for (Map.Entry<UUID, UUID> entry : new HashMap<>(viewing).entrySet()) {
            if (entry.getValue().equals(id)) {
                Player viewer = plugin.getServer().getPlayer(entry.getKey()).orElse(null);
                if (viewer != null) viewer.removeWindow(event.getPlayer().getInventory());
                viewing.remove(entry.getKey());
            }
        }
    }

    void shutdown() {
        for (UUID id : new HashMap<>(viewing).keySet()) closeView(id);
        viewing.clear();
    }
}
