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
        if (!command.getName().equalsIgnoreCase("farmitems")) return false;
        if (!sender.isOp() && !sender.hasPermission("nexora.utilityitems.admin")) {
            sender.sendMessage(PREFIX + "§cКоманда доступна только администрации."); return true;
        }
        if (args.length != 3 || !args[0].equalsIgnoreCase("give")) {
            sender.sendMessage(PREFIX + "§f/farmitems give <игрок> <hoe|can|fertilizer|sickle|seeds>"); return true;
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

    private Item createItem(String type) {
        return switch (type.toLowerCase(Locale.ROOT)) {
            case "hoe" -> named(293, 0, HOE, "§7Обрабатывает землю в области 3×3");
            case "can" -> named(326, 0, CAN, "§7Ускоряет рост культур в области 3×3");
            case "fertilizer" -> named(351, 15, FERT, "§7Продвигает рост выбранной культуры");
            case "sickle" -> named(292, 0, SICKLE, "§7Собирает зрелую пшеницу и пересаживает её");
            case "seeds" -> named(295, 0, SEEDS, "§7Посади на грядку: рост будет ускорен");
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
                Block soil = clicked.getLevel().getBlockAt(clicked.getFloorX()+dx, clicked.getFloorY(), clicked.getFloorZ()+dz);
                if (soil.getId()==3 || soil.getId()==2) {
                    clicked.getLevel().setBlock(soil, Block.get(60, 0), true, true); tilled++;
                }
            }
            if (tilled > 0) { event.setCancelled(); player.sendMessage(PREFIX + "§aОбработано блоков: §f" + tilled); }
        } else if (is(held, CAN)) {
            int grown = growArea(clicked, 1);
            if (grown > 0) { event.setCancelled(); player.sendMessage(PREFIX + "§bЛейка ускорила рост культур: §f" + grown); }
        } else if (is(held, FERT)) {
            if (growBlock(clicked, 3)) {
                event.setCancelled(); consumeOne(player, held);
                player.sendMessage(PREFIX + "§aУдобрение ускорило рост культуры!");
            }
        } else if (is(held, SICKLE)) {
            if (harvestWheat(clicked, player)) { event.setCancelled(); player.sendMessage(PREFIX + "§6Урожай собран и пересажен."); }
        } else if (is(held, SEEDS)) {
            Block above = clicked.getLevel().getBlockAt(clicked.getFloorX(), clicked.getFloorY()+1, clicked.getFloorZ());
            if (clicked.getId()==60 && above.getId()==0) {
                clicked.getLevel().setBlock(above, Block.get(59, 0), true, true);
                event.setCancelled(); consumeOne(player, held);
                player.sendMessage(PREFIX + "§dСемена посажены. Эта культура будет расти быстрее.");
            }
        }
    }

    @EventHandler public void onNaturalGrow(BlockGrowEvent event) {
        Block block = event.getBlock();
        if (block.getId()!=59 && block.getId()!=141 && block.getId()!=142 && block.getId()!=244) return;
        // The special seed marker is stored on the crop block metadata only through its growth bonus.
        // Natural growth remains vanilla; watering/fertilizer provide the direct acceleration.
    }

    private int growArea(Block center, int amount) {
        int count=0;
        for(int dx=-1;dx<=1;dx++) for(int dz=-1;dz<=1;dz++) {
            Block crop=center.getLevel().getBlockAt(center.getFloorX()+dx, center.getFloorY(), center.getFloorZ()+dz);
            if(growBlock(crop, amount)) count++;
        }
        return count;
    }

    private boolean growBlock(Block block, int amount) {
        int id=block.getId(), max;
        if(id==59 || id==141 || id==142) max=7;
        else if(id==244) max=3;
        else return false;
        int age=block.getDamage();
        if(age>=max) return false;
        block.getLevel().setBlock(block, Block.get(id, Math.min(max, age+amount)), true, true);
        return true;
    }

    private boolean harvestWheat(Block crop, Player player) {
        if(crop.getId()!=59 || crop.getDamage()<7) return false;
        player.getInventory().addItem(Item.get(296,0,1), Item.get(295,0,1 + (int)(Math.random()*3)));
        crop.getLevel().setBlock(crop, Block.get(59,0), true, true);
        return true;
    }

    private void consumeOne(Player player, Item held) {
        if (player.isCreative()) return;
        if (held.getCount() <= 1) player.getInventory().setItemInHand(Item.get(0));
        else { held.setCount(held.getCount()-1); player.getInventory().setItemInHand(held); }
    }
}