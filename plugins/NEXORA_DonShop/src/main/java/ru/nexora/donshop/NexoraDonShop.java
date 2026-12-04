package ru.nexora.donshop;

import cn.nukkit.Player;
import cn.nukkit.command.Command;
import cn.nukkit.command.CommandSender;
import cn.nukkit.item.Item;
import cn.nukkit.nbt.tag.CompoundTag;
import cn.nukkit.plugin.PluginBase;
import cn.nukkit.utils.Config;

import java.util.LinkedHashMap;
import java.util.Map;

/** NEXORA DonShop plus admin delivery of resource-pack-ready spheres and talismans. */
public final class NexoraDonShop extends PluginBase {
    private ChestService service;

    private record Artifact(String id, String material, String display, String kind, String rarity) {}
    private static final Map<String, Artifact> ARTIFACTS = new LinkedHashMap<>();
    static {
        add("sphere_common", "amethyst_shard", "§fОбычная сфера", "Сфера", "Обычная");
        add("sphere_uncommon", "prismarine_crystals", "§aНеобычная сфера", "Сфера", "Необычная");
        add("sphere_rare", "heart_of_the_sea", "§bРедкая сфера", "Сфера", "Редкая");
        add("sphere_epic", "echo_shard", "§dЭпическая сфера", "Сфера", "Эпическая");
        add("sphere_legendary", "nether_star", "§6Легендарная сфера", "Сфера", "Легендарная");
        add("sphere_mythic", "dragon_egg", "§cМифическая сфера", "Сфера", "Мифическая");

        add("talisman_vitality", "nautilus_shell", "§bТалисман жизни", "Талисман", "Редкий");
        add("talisman_fortune", "gold_nugget", "§6Талисман удачи", "Талисман", "Необычный");
        add("talisman_frost", "ice", "§bЛедяной талисман", "Талисман", "Редкий");
        add("talisman_flame", "magma_cream", "§cОгненный талисман", "Талисман", "Эпический");
        add("talisman_shadow", "phantom_membrane", "§5Теневой талисман", "Талисман", "Эпический");
        add("talisman_storm", "lightning_rod", "§eТалисман бури", "Талисман", "Легендарный");
        add("talisman_void", "ender_eye", "§dТалисман пустоты", "Талисман", "Мифический");
    }

    private static void add(String id, String material, String display, String kind, String rarity) {
        ARTIFACTS.put(id, new Artifact(id, material, display, kind, rarity));
    }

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
        getLogger().info("NEXORA_DonShop включён: /donshop; артефактов: " + ARTIFACTS.size());
    }

    @Override
    public void onDisable() {
        if (service != null) service.shutdown();
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!command.getName().equalsIgnoreCase("donshop")) return false;

        if (args.length > 0) {
            if (!sender.isOp()) {
                sender.sendMessage("§cНедостаточно прав.");
                return true;
            }
            if (args[0].equalsIgnoreCase("list")) {
                sender.sendMessage("§6§lNEXORA §8» §fСферы и талисманы:");
                for (Artifact a : ARTIFACTS.values()) {
                    sender.sendMessage("§7• §f" + a.id() + " §8— " + a.display());
                }
                sender.sendMessage("§7Выдача: §f/donshop give <игрок> <id>");
                return true;
            }
            if (args[0].equalsIgnoreCase("give")) {
                if (args.length < 3) {
                    sender.sendMessage("§eИспользование: /donshop give <игрок> <id>");
                    sender.sendMessage("§7Список: /donshop list");
                    return true;
                }
                Player target = findOnline(args[1]);
                if (target == null) {
                    sender.sendMessage("§cИгрок не найден или не в сети.");
                    return true;
                }
                Artifact artifact = ARTIFACTS.get(args[2].toLowerCase());
                if (artifact == null) {
                    sender.sendMessage("§cНеизвестный предмет. Список: /donshop list");
                    return true;
                }
                Item item;
                try {
                    item = Item.fromString("minecraft:" + artifact.material());
                } catch (RuntimeException error) {
                    item = null;
                }
                if (item == null || item.isNull()) {
                    sender.sendMessage("§cНе удалось создать базовый предмет: " + artifact.material());
                    return true;
                }
                item = item.clone();
                item.setCount(1);
                item.setCustomName("§r" + artifact.display());
                item.setLore(new String[]{
                        "§8NEXORA " + artifact.kind(),
                        "§7Редкость: " + artifact.rarity(),
                        "§7Текстура: §aNEXORA Spheres & Talismans RP"
                });
                CompoundTag tag = item.hasCompoundTag() ? item.getNamedTag() : new CompoundTag();
                tag.putByte("nexora_artifact", 1);
                tag.putString("nexora_artifact_id", artifact.id());
                item.setNamedTag(tag);
                Item[] leftovers = target.getInventory().addItem(item);
                if (leftovers != null && leftovers.length > 0) {
                    sender.sendMessage("§eИнвентарь игрока заполнен: часть предметов не выдана.");
                } else {
                    sender.sendMessage("§aВыдано: " + artifact.display() + " §7игроку §f" + target.getName());
                }
                target.sendMessage("§6✦ NEXORA §8» §fПолучен предмет: " + artifact.display());
                return true;
            }
            sender.sendMessage("§eКоманды: /donshop, /donshop list, /donshop give <игрок> <id>");
            return true;
        }

        if (!(sender instanceof Player player)) {
            sender.sendMessage("Команда открытия магазина доступна только игроку.");
            return true;
        }
        service.open(player, null);
        return true;
    }

    private Player findOnline(String name) {
        for (Player online : getServer().getOnlinePlayers().values()) {
            if (online.getName().equalsIgnoreCase(name)) return online;
        }
        return null;
    }

    private void draw(Player player, ChestWindow window) {
        window.set(13, ChestIcons.make(ChestIcons.named("minecraft:nether_star", 399, 0),
                "§l§dДОНАТ-МАГАЗИН",
                "§7Витрина NEXORA готовится.",
                "§7Сферы и талисманы доступны",
                "§7администрации для тестовой выдачи."), null);
        window.set(22, ChestIcons.make(ChestIcons.paper(),
                "§e13 новых артефактов",
                "§76 сфер разных уровней",
                "§77 талисманов стихий",
                "§8Выдача: /donshop give <игрок> <id>"), null);
        window.set(49, ChestIcons.make(ChestIcons.barrier(), "§cЗакрыть"), p -> service.close(p));
    }
}
