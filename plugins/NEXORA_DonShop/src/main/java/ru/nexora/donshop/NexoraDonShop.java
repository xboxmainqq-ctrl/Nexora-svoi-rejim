package ru.nexora.donshop;

import cn.nukkit.Player;
import cn.nukkit.command.Command;
import cn.nukkit.command.CommandSender;
import cn.nukkit.plugin.PluginBase;
import cn.nukkit.utils.Config;

/**
 * /donshop: donate shop as a 54-slot chest window. The shop has no goods yet; the window shows an
 * information page and a close button, goods are added later.
 */
public final class NexoraDonShop extends PluginBase {
    private ChestService service;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        Config config = getConfig();
        service = new ChestService(this,
                config.getString("menu.title", "§l§dДОНАТ-МАГАЗИН"),
                config.getInt("menu.open-delay-ticks", 12),
                config.getBoolean("menu.swap-halves", false),
                config.getBoolean("menu.debug", false),
                this::draw);
        service.register();
        getLogger().info("NEXORA_DonShop включён: /donshop");
    }

    @Override
    public void onDisable() {
        if (service != null) {
            service.shutdown();
        }
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!command.getName().equalsIgnoreCase("donshop")) {
            return false;
        }
        if (!(sender instanceof Player player)) {
            sender.sendMessage("Команда только для игроков.");
            return true;
        }
        service.open(player, null);
        return true;
    }

    /** The only page: a title plate, a note that the goods are coming, and the close button. */
    private void draw(Player player, ChestWindow window) {
        window.set(13, ChestIcons.make(ChestIcons.named("minecraft:nether_star", 399, 0),
                "§l§dДОНАТ-МАГАЗИН",
                "§7Здесь появятся донат-товары.",
                "§7Следи за обновлениями!"), null);
        window.set(22, ChestIcons.make(ChestIcons.paper(),
                "§eСкоро в продаже",
                "§7Магазин пока пуст."), null);
        window.set(49, ChestIcons.make(ChestIcons.barrier(), "§cЗакрыть"), p -> service.close(p));
    }
}
