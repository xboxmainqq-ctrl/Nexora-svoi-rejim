package ru.nexora.menus;

import cn.nukkit.Player;
import cn.nukkit.command.Command;
import cn.nukkit.command.CommandSender;
import cn.nukkit.event.EventHandler;
import cn.nukkit.event.Listener;
import cn.nukkit.event.inventory.InventoryTransactionEvent;
import cn.nukkit.inventory.transaction.action.InventoryAction;
import cn.nukkit.inventory.transaction.action.SlotChangeAction;
import cn.nukkit.plugin.PluginBase;

public final class NexoraMenus extends PluginBase implements Listener {
    @Override
    public void onEnable() {
        getServer().getPluginManager().registerEvents(this, this);
        getLogger().info("NEXORA_Menus 1.0.0 enabled. Chest menu: /menu");
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!command.getName().equalsIgnoreCase("menu")) return false;
        if (!(sender instanceof Player player)) {
            sender.sendMessage("§cЭта команда доступна только игроку.");
            return true;
        }
        openMain(player);
        return true;
    }

    private void openMain(Player player) {
        MenuInventory menu = new MenuInventory("§8✦ §6NEXORA §8| §0Меню");
        if (player.addWindow(menu) == -1) player.sendMessage("§cНе удалось открыть меню. Попробуй ещё раз.");
    }

    @EventHandler
    public void onMenuClick(InventoryTransactionEvent event) {
        for (InventoryAction action : event.getTransaction().getActionList()) {
            if (!(action instanceof SlotChangeAction slotAction)) continue;
            if (!(slotAction.getInventory() instanceof MenuInventory)) continue;
            event.setCancelled();
            Player player = event.getTransaction().getSource();
            String command = commandForSlot(slotAction.getSlot());
            if (command != null && player != null) {
                getServer().dispatchCommand(player, command);
            }
            return;
        }
    }

    private String commandForSlot(int slot) {
        return switch (slot) {
            case 10 -> "warps";
            case 12 -> "shop";
            case 14 -> "clan";
            case 16 -> "warps";
            case 19 -> "homes";
            case 21 -> "kit";
            case 23 -> "balance";
            default -> null;
        };
    }
}