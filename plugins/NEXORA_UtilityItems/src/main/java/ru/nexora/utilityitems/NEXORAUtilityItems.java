package ru.nexora.utilityitems;

import cn.nukkit.Player;
import cn.nukkit.block.Block;
import cn.nukkit.command.Command;
import cn.nukkit.command.CommandSender;
import cn.nukkit.event.EventHandler;
import cn.nukkit.event.Listener;
import cn.nukkit.event.block.BlockGrowEvent;
import cn.nukkit.event.player.PlayerInteractEvent;
import cn.nukkit.item.Item;
import cn.nukkit.inventory.ContainerInventory;
import cn.nukkit.inventory.InventoryType;
import cn.nukkit.event.inventory.InventoryClickEvent;
import cn.nukkit.event.inventory.InventoryTransactionEvent;
import cn.nukkit.inventory.transaction.action.InventoryAction;
import cn.nukkit.inventory.transaction.action.SlotChangeAction;
import cn.nukkit.plugin.PluginBase;

import java.util.Locale;

public final class NEXORAUtilityItems extends PluginBase implements Listener {
    private static final String PREFIX = "§6✦ NEXORA §8» ";
    private static final String HOE = "§aМотыга земледельца";
    private static final String CAN = "§bВолшебная лейка";
    private static final String FERT = "§eЭлитное удобрение";
    private static final String SICKLE = "§6Серп жатвы";
    private static final String SEEDS = "§dСемена быстрого роста";

    @Override public void onEnable() {
        saveDefaultConfig();
        getServer().getPluginManager().registerEvents(this, this);
        getLogger().info("NEXORA_UtilityItems включён.");
    }

    @Override public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!command.getName().equalsIgnoreCase("farmitems") && !command.getName().equalsIgnoreCase("farm")) return false;
        if (!(sender instanceof Player player)) {
            sender.sendMessage(PREFIX + "§cКоманда доступна только в игре.");
            return true;
        }
        if (!sender.isOp() && !sender.hasPermission("nexora.utilityitems.admin")) {
            sender.sendMessage(PREFIX + "§cКоманда доступна только администрации.");
            return true;
        }
        if (args.length == 0 || args[0].equalsIgnoreCase("menu")) {
            openMenu(player);
            return true;
        }
        if (args[0].equalsIgnoreCase("give")) {
            if (args.length != 3) {
                sender.sendMessage(PREFIX + "§f/farmitems give <игрок> <hoe|can|fertilizer|sickle|seeds>");
                return true;
            }
            Player target = getServer().getPlayer(args[1]);
            if (target == null) { sender.sendMessage(PREFIX + "§cИгрок не найден."); return true; }
            Item item = createItem(args[2]);
            if (item == null) { sender.sendMessage(PREFIX + "§cНеизвестный предмет."); return true; }
            target.getInventory().addItem(item);
            sender.sendMessage(PREFIX + "§aВыдано игроку §f" + target.getName() + "§a: " + item.getCustomName());
            target.sendMessage(PREFIX + "§aТебе выдан предмет: " + item.getCustomName());
            return true;
        }
        sender.sendMessage(PREFIX + "§f/farmitems §7— меню предметов; §f/farmitems give <игрок> <тип>");
        return true;
    }

    private void openMenu(Player player) {
        FarmMenu menu = new FarmMenu();
        String[] types = {"hoe", "can", "fertilizer", "sickle", "seeds"};
        String[] descriptions = {
            "§7Обрабатывает землю в области 3×3",
            "§7Ускоряет рост культур вокруг",
            "§7Продвигает рост выбранной культуры",
            "§7Собирает зрелую пшеницу, морковь, картофель и свёклу",
            "§7Ускоряет рост пшеницы, корнеплодов, арбузов и тыкв"
        };
        for (int i = 0; i < types.length; i++) {
            final String type = types[i];
            Item icon = createItem(type);
            icon.setLore(descriptions[i], "§aНажми, чтобы получить предмет");
            menu.setItem(i + 10, icon);
        }
        menu.setItem(22, named(399, 0, "§6§lПРЕДМЕТЫ ДЛЯ ФЕРМЫ", "§7Выбери предмет ниже"));
        menu.setItem(40, named( barrierId(), 0, "§cЗакрыть", "§7Закрыть это меню"));
        menu.setDefaultName("§l§6NEXORA §8| §aPvE предметы");
        if (player.addWindow(menu) == -1) player.sendMessage(PREFIX + "§cНе удалось открыть меню.");
    }

    private int barrierId() { return 166; }

    private final class FarmMenu extends ContainerInventory {
        FarmMenu() { super(null, InventoryType.DOUBLE_CHEST); }
        @Override public String getTitle() { return "§l§6NEXORA §8| §aPvE предметы"; }
    }

    @EventHandler public void onMenuClick(InventoryClickEvent event) {
        if (!(event.getInventory() instanceof FarmMenu)) return;
        event.setCancelled();
        Player player = event.getPlayer();
        int slot = event.getSlot();
        String[] types = {"hoe", "can", "fertilizer", "sickle", "seeds"};
        if (slot >= 10 && slot <= 14) {
            Item item = createItem(types[slot - 10]);
            if (item != null) {
                if (player.getInventory().canAddItem(item)) {
                    player.getInventory().addItem(item);
                    player.sendMessage(PREFIX + "§aПолучен предмет: " + item.getCustomName());
                } else player.sendMessage(PREFIX + "§cОсвободи место в инвентаре.");
            }
            player.removeWindow(event.getInventory());
        } else if (slot == 40) {
            player.removeWindow(event.getInventory());
        }
    }

    @EventHandler public void onMenuTransaction(InventoryTransactionEvent event) {
        for (InventoryAction action : event.getTransaction().getActionList()) {
            if (action instanceof SlotChangeAction change && change.getInventory() instanceof FarmMenu) {
                event.setCancelled();
                Player player = event.getTransaction().getSource();
                if (player != null) {
                    int slot = change.getSlot();
                    if (slot >= 10 && slot <= 14) {
                        String[] types = {"hoe", "can", "fertilizer", "sickle", "seeds"};
                        Item item = createItem(types[slot - 10]);
                        if (player.getInventory().canAddItem(item)) {
                            player.getInventory().addItem(item);
                            player.sendMessage(PREFIX + "§aПолучен предмет: " + item.getCustomName());
                        } else player.sendMessage(PREFIX + "§cОсвободи место в инвентаре.");
                    }
                    player.removeWindow(change.getInventory());
                }
                return;
            }
        }
    }
}