package ru.nexora.donshop;

import cn.nukkit.item.Item;
import cn.nukkit.item.customitem.CustomItem;
import cn.nukkit.item.customitem.CustomItemDefinition;
import cn.nukkit.item.customitem.ItemCustom;
import cn.nukkit.network.protocol.types.inventory.creative.CreativeItemCategory;
import cn.nukkit.plugin.PluginBase;

import java.io.File;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Own items with own textures: five totems (talismans) and four mob heads (orbs). They are registered as custom
 * items "nexora:<id>"; the pictures come from the resource pack NEXORA_DonShop_Items.mcpack, which the plugin copies
 * into resource_packs. When registration fails, or the config switches it off, the catalog falls back to the plain
 * vanilla icons, so the shop always works.
 */
final class CustomItems {
    static final String NAMESPACE = "nexora:";
    static final String PACK_FILE = "NEXORA_DonShop_Items.mcpack";

    private static final Set<String> REGISTERED = new HashSet<>();

    /** Base of all donate items: one in a stack, glint, may be held in the left hand. */
    abstract static class Don extends ItemCustom {
        Don(String id, String name, String texture) {
            super(NAMESPACE + id, name, texture);
        }

        @Override
        public CustomItemDefinition getDefinition() {
            return CustomItemDefinition.simpleBuilder(this, CreativeItemCategory.ITEMS)
                    .allowOffHand(true)
                    .foil(true)
                    .build();
        }

        @Override
        public int getMaxStackSize() {
            return 1;
        }
    }

    /** Elixirs stack by sixteen. */
    abstract static class Brew extends Don {
        Brew(String id, String name, String texture) {
            super(id, name, texture);
        }

        @Override
        public int getMaxStackSize() {
            return 16;
        }
    }

    static final class PBerserk extends Brew {
        PBerserk() {
            super("p_berserk", "Нектар Берсерка", "nexora_p_berserk");
        }
    }

    static final class PCheetah extends Brew {
        PCheetah() {
            super("p_cheetah", "Эликсир Гепарда", "nexora_p_cheetah");
        }
    }

    static final class PPhoenix extends Brew {
        PPhoenix() {
            super("p_phoenix", "Слеза Феникса", "nexora_p_phoenix");
        }
    }

    static final class PMiner extends Brew {
        PMiner() {
            super("p_miner", "Гномий Самогон", "nexora_p_miner");
        }
    }

    static final class PDragon extends Brew {
        PDragon() {
            super("p_dragon", "Дыхание Дракона", "nexora_p_dragon");
        }
    }

    static final class PGhost extends Brew {
        PGhost() {
            super("p_ghost", "Эктоплазма Призрака", "nexora_p_ghost");
        }
    }

    static final class TPhoenix extends Don {
        TPhoenix() {
            super("t_phoenix", "Талисман Феникса", "nexora_t_phoenix");
        }
    }

    static final class TWind extends Don {
        TWind() {
            super("t_wind", "Талисман Ветра", "nexora_t_wind");
        }
    }

    static final class TTitan extends Don {
        TTitan() {
            super("t_titan", "Талисман Титана", "nexora_t_titan");
        }
    }

    static final class TDeep extends Don {
        TDeep() {
            super("t_deep", "Талисман Глубин", "nexora_t_deep");
        }
    }

    static final class TImmortal extends Don {
        TImmortal() {
            super("t_immortal", "Печать Бессмертия", "nexora_t_immortal");
        }
    }

    static final class OLife extends Don {
        OLife() {
            super("o_life", "Сфера Жизни", "nexora_o_life");
        }
    }

    static final class OStorm extends Don {
        OStorm() {
            super("o_storm", "Сфера Бури", "nexora_o_storm");
        }
    }

    static final class OFury extends Don {
        OFury() {
            super("o_fury", "Сфера Ярости", "nexora_o_fury");
        }
    }

    static final class OAbyss extends Don {
        OAbyss() {
            super("o_abyss", "Сфера Бездны", "nexora_o_abyss");
        }
    }


    // New shop spheres are registered as genuine custom items. Bedrock only permits
    // items whose definition has allow_off_hand=true in the shield/totem slot.
    static final class OPower1 extends Don {
        OPower1() { super("o_power_1", "Сфера Берсерка I", "nexora_o_fury"); }
    }
    static final class OPower2 extends Don {
        OPower2() { super("o_power_2", "Сфера Берсерка II", "nexora_o_fury"); }
    }
    static final class OPower3 extends Don {
        OPower3() { super("o_power_3", "Сфера Берсерка III", "nexora_o_fury"); }
    }
    static final class OGuard1 extends Don {
        OGuard1() { super("o_guard_1", "Сфера Стража I", "nexora_o_abyss"); }
    }
    static final class OGuard2 extends Don {
        OGuard2() { super("o_guard_2", "Сфера Стража II", "nexora_o_abyss"); }
    }
    static final class OGuard3 extends Don {
        OGuard3() { super("o_guard_3", "Сфера Стража III", "nexora_o_abyss"); }
    }
    static final class OVital1 extends Don {
        OVital1() { super("o_vital_1", "Сфера Живучести I", "nexora_o_life"); }
    }
    static final class OVital2 extends Don {
        OVital2() { super("o_vital_2", "Сфера Живучести II", "nexora_o_life"); }
    }
    static final class OVital3 extends Don {
        OVital3() { super("o_vital_3", "Сфера Живучести III", "nexora_o_life"); }
    }

    private CustomItems() {
    }

    /** Registers the items. Must run before players join, so the plugin calls it from onLoad. */
    static void register(PluginBase plugin) {
        List<Class<? extends CustomItem>> classes = List.of(TPhoenix.class, TWind.class, TTitan.class, TDeep.class,
                TImmortal.class, OLife.class, OStorm.class, OFury.class, OAbyss.class,
                OPower1.class, OPower2.class, OPower3.class,
                OGuard1.class, OGuard2.class, OGuard3.class,
                OVital1.class, OVital2.class, OVital3.class,
                PBerserk.class, PCheetah.class, PPhoenix.class, PMiner.class, PDragon.class, PGhost.class);
        for (Class<? extends CustomItem> type : classes) {
            try {
                var result = Item.registerCustomItem(type);
                if (result.ok()) {
                    REGISTERED.add(idOf(type));
                } else {
                    plugin.getLogger().warning("Предмет " + type.getSimpleName() + " не зарегистрирован: " + result);
                }
            } catch (Throwable error) {
                plugin.getLogger().warning("Предмет " + type.getSimpleName() + " не зарегистрирован: " + error);
            }
        }
        plugin.getLogger().info("Своих предметов с текстурами: " + REGISTERED.size() + " из " + classes.size());
    }

    private static String idOf(Class<? extends CustomItem> type) {
        // the ids follow the class names: TPhoenix -> t_phoenix
        String name = type.getSimpleName();
        StringBuilder id = new StringBuilder();
        for (int i = 0; i < name.length(); i++) {
            char c = name.charAt(i);
            if (i == 1) {
                id.append('_');
            }
            id.append(Character.toLowerCase(c));
        }
        return id.toString();
    }

    static boolean has(String id) {
        return REGISTERED.contains(id);
    }

    /** A fresh custom item with this donate id, or null when it is not registered. */
    static Item create(String id) {
        if (!REGISTERED.contains(id)) {
            return null;
        }
        try {
            Item item = Item.fromString(NAMESPACE + id);
            return item == null || item.isNull() ? null : item.clone();
        } catch (Throwable error) {
            return null;
        }
    }

    /** Copies the bundled resource pack into the server's resource_packs folder when it is missing or different. */
    static void installPack(PluginBase plugin) {
        try (InputStream in = plugin.getResource(PACK_FILE)) {
            if (in == null) {
                return;
            }
            File folder = new File(plugin.getServer().getDataPath(), "resource_packs");
            if (!folder.isDirectory() && !folder.mkdirs()) {
                return;
            }
            byte[] bundled = in.readAllBytes();
            File target = new File(folder, PACK_FILE);
            if (target.isFile() && target.length() == bundled.length
                    && java.util.Arrays.equals(Files.readAllBytes(target.toPath()), bundled)) {
                return;
            }
            Files.copy(new java.io.ByteArrayInputStream(bundled), target.toPath(), StandardCopyOption.REPLACE_EXISTING);
            plugin.getLogger().warning("Ресурспак " + PACK_FILE + " скопирован в resource_packs. "
                    + "ПЕРЕЗАПУСТИ сервер, чтобы клиенты получили текстуры тотемов и голов.");
        } catch (Exception error) {
            plugin.getLogger().warning("Не удалось положить ресурспак в resource_packs: " + error);
        }
    }

    static List<String> ids() {
        return new ArrayList<>(REGISTERED);
    }
}
