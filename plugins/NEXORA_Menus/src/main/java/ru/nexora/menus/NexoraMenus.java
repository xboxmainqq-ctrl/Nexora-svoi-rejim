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
            getLogger().error("Команда /menu не найдена в plugin.yml!");
        } else {
            menuCommand.setExecutor(this);
            getLogger().info("Команда /menu успешно зарегистрирована.");
        }
        getLogger().info("NEXORA_Menus 1.0.7 enabled.");
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!command.getName().equalsIgnoreCase("menu")
                && !label.equalsIgnoreCase("menu")
                && !label.equalsIgnoreCase("menus")) return false;
        if (!(sender instanceof Player player)) {
            sender.sendMessage("§cЭта команда доступна только игроку.");
            return true;
        }
        player.sendMessage("§aМеню NEXORA откроется через секунду...");
        getServer().getScheduler().scheduleDelayedTask(this, () -> {
            if (player.isOnline()) openMenu(player, MenuInventory.Page.MAIN);
        }, 15);
        return true;
    }

    void openMenu(Player player, MenuInventory.Page page) {
        if (!player.isOnline()) return;
        try {
            MenuInventory inventory = new MenuInventory(this, page);
            int windowId = player.addWindow(inventory);
            if (windowId == -1) {
                player.sendMessage("§cНе удалось открыть меню. Попробуй ещё раз.");
                getLogger().warning("Не удалось открыть страницу " + page + " для " + player.getName());
            } else {
                getLogger().info("Открыта страница " + page + " для " + player.getName()
                        + ", windowId=" + windowId);
            }
        } catch (Throwable error) {
            player.sendMessage("§cОшибка открытия меню. Подробности в консоли.");
            getLogger().error("Ошибка открытия страницы " + page + " для " + player.getName(), error);
        }
    }

    @EventHandler
    public void onMenuClick(InventoryTransactionEvent event) {
        for (InventoryAction action : event.getTransaction().getActionList()) {
            if (!(action instanceof SlotChangeAction slotAction)
                    || !(slotAction.getInventory() instanceof MenuInventory menu)) continue;

            event.setCancelled();
            Player player = event.getTransaction().getSource();
            if (player == null) return;

            MenuInventory.Entry entry = menu.getEntry(slotAction.getSlot());
            if (entry == null) return;

            player.removeWindow(menu);
            getServer().getScheduler().scheduleDelayedTask(this, () -> {
                if (!player.isOnline()) return;
                if ("__close".equals(entry.command())) return;\n                if (entry.page() != null) {
                    openMenu(player, entry.page());
                } else if (entry.command() != null && !entry.command().isBlank()) {
                    getServer().dispatchCommand(player, entry.command());
                }
            }, 7);
            return;
        }
    }
}
