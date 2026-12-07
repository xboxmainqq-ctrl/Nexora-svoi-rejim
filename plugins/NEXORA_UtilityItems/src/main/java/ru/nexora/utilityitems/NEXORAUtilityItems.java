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
        if (args.length == 0 || args[0].equalsIgnoreCase("menu")) {
            openMenu(player);
            return true;
        }
        if (args[0].equalsIgnoreCase("give")) {
            if (!sender.isOp() && !sender.hasPermission("nexora.utilityitems.admin")) {
                sender.sendMessage(PREFIX + "§cВыдавать предметы может только администрация.");
                return true;
            }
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

    private Item createItem(String type) {
        return switch (type.toLowerCase(Locale.ROOT)) {
            case "hoe" -> named(293, 0, HOE, "§7Обрабатывает землю в области 3×3");
            case "can" -> named(326, 0, CAN, "§7Ускоряет рост культур в области 3×3");
            case "fertilizer" -> named(351, 15, FERT, "§7Продвигает рост выбранной культуры");
            case "sickle" -> named(292, 0, SICKLE, "§7Собирает пшеницу, морковь, картофель и свёклу");
            case "seeds" -> named(295, 0, SEEDS, "§7Ускоряет рост пшеницы, моркови, картофеля, свёклы, арбузов и тыкв");
            default -> null;
        };
    }

    private Item named(int id, int meta, String name, String lore) {
        Item item = Item.get(id, meta, 1);
        item.setCustomName(name);
        item.setLore(lore, "§8NEXORA • Farming");
        return item;
    }

    private boolean is(Item item, String name) {
        return item != null && item.getCustomName() != null && item.getCustomName().equals(name);
    }

    @EventHandler public void onInteract(PlayerInteractEvent event) {
        if (event.getAction() != PlayerInteractEvent.Action.RIGHT_CLICK_BLOCK) return;
        Player player = event.getPlayer();
        Item held = event.getItem();
        Block clicked = event.getBlock();
        if (clicked == null || held == null) return;

        if (is(held, HOE)) {
            int tilled = 0;
            for (int dx=-1; dx<=1; dx++) for (int dz=-1; dz<=1; dz++) {
                Block soil = clicked.getLevel().getBlock(clicked.getFloorX()+dx, clicked.getFloorY(), clicked.getFloorZ()+dz);
                if (soil.getId()==3 || soil.getId()==2) {
                    clicked.getLevel().setBlock(soil, Block.get(60, 0), true, true); tilled++;
                }
            }
            if (tilled > 0) { event.setCancelled(); player.sendMessage(PREFIX + "§aОбработано блоков: §f" + tilled); }
        } else if (is(held, CAN)) {
            int grown = growArea(clicked, 1);
            if (grown > 0) { event.setCancelled(); player.sendMessage(PREFIX + "§bЛейка ускорила рост культур: §f" + grown); }
        } else if (is(held, FERT) || is(held, SEEDS)) {
            if (growBlock(clicked, 3)) {
                event.setCancelled();
                consumeOne(player, held);
                player.sendMessage(PREFIX + (is(held, FERT) ? "§aУдобрение ускорило рост культуры!" : "§dРост культуры ускорен!"));
            }
        } else if (is(held, SICKLE)) {
            if (harvestWheat(clicked, player)) { event.setCancelled(); player.sendMessage(PREFIX + "§6Урожай собран и пересажен."); }
        }
    }

    @EventHandler public void onNaturalGrow(BlockGrowEvent event) {
        // Vanilla crop growth is intentionally unchanged.
    }

    private int growArea(Block center, int amount) {
        int count=0;
        for(int dx=-1;dx<=1;dx++) for(int dz=-1;dz<=1;dz++) {
            Block crop=center.getLevel().getBlock(center.getFloorX()+dx, center.getFloorY(), center.getFloorZ()+dz);
            if(growBlock(crop, amount)) count++;
        }
        return count;
    }

    private boolean growBlock(Block block, int amount) {
        int id=block.getId(), max;
        if(id==59 || id==141 || id==142 || id==104 || id==105) max=7;
        else if(id==244 || id==115) max=3;
        else if(id==127) max=2;
        else return false;
        int age=block.getDamage();
        if(age>=max) return false;
        block.getLevel().setBlock(block, Block.get(id, Math.min(max, age+amount)), true, true);
        return true;
    }

    private boolean harvestWheat(Block crop, Player player) {
        int id = crop.getId();
        if ((id != 59 && id != 141 && id != 142 && id != 244) || crop.getDamage() < (id == 244 ? 3 : 7)) return false;
        Item[] drops = crop.getDrops(Item.get(0));
        if (drops != null && drops.length > 0) player.getInventory().addItem(drops);
        crop.getLevel().setBlock(crop, Block.get(id, 0), true, true);
        return true;
    }

    private void consumeOne(Player player, Item held) {
        if (player.isCreative()) return;
        if (held.getCount() <= 1) player.getInventory().setItemInHand(Item.get(0));
        else { held.setCount(held.getCount()-1); player.getInventory().setItemInHand(held); }
    }
}
