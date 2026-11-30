package ru.nexora.menus;

import cn.nukkit.Player;
import cn.nukkit.command.Command;
import cn.nukkit.command.CommandSender;
import cn.nukkit.command.PluginCommand;
import cn.nukkit.event.EventHandler;
import cn.nukkit.event.Listener;
import cn.nukkit.event.inventory.InventoryTransactionEvent;
import cn.nukkit.inventory.transaction.action.InventoryAction;
import cn.nukkit.inventory.transaction.action.SlotChangeAction;
import cn.nukkit.plugin.PluginBase;

public final class NexoraMenus extends PluginBase implements Listener {
    @Override
    @SuppressWarnings("unchecked")
    public void onEnable() {
        getServer().getPluginManager().registerEvents(this, this);

        PluginCommand<NexoraMenus> menuCommand =
                (PluginCommand<NexoraMenus>) getCommand("menu");
        if (menuCommand == null) {
            getLogger().error("Команда /menu не найдена в plugin.yml! Проверь содержимое JAR.");
        } else {
            menuCommand.setExecutor(this);
            getLogger().info("Команда /menu успешно зарегистрирована.");
        }

        getLogger().info("NEXORA_Menus 1.0.1 enabled.");
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!command.getName().equalsIgnoreCase("menu")
                && !label.equalsIgnoreCase("menu")
                && !label.equalsIgnoreCase("menus")) {
            return false;
        }

        if (!(sender instanceof Player player)) {
            sender.sendMessage("§cЭта команда доступна только игроку.");
            return true;
        }

        sender.sendMessage("§aОткрываю меню NEXORA...");
        try {
            MenuInventory menu = new MenuInventory("§8✦ §6NEXORA §8| §0Меню");
            int windowId = player.addWindow(menu);
            if (windowId == -1) {
                sender.sendMessage("§cНе удалось открыть меню: сервер отклонил окно инвентаря.");
                getLogger().warning("Не удалось открыть меню для игрока " + player.getName());
            } else {
                getLogger().info("Меню открыто для игрока " + player.getName() + ", windowId=" + windowId);
            }
        } catch (Throwable error) {
            sender.sendMessage("§cОшибка при открытии меню. Подробности записаны в консоль.");
            getLogger().error("Ошибка открытия меню для " + player.getName(), error);
        }
        return true;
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
