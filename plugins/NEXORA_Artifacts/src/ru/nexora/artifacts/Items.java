package ru.nexora.artifacts;

import cn.nukkit.item.customitem.CustomItemDefinition;
import cn.nukkit.item.customitem.ItemCustom;
import cn.nukkit.network.protocol.types.inventory.creative.CreativeItemCategory;

/**
 * The 18 custom items. Every item is its own class with an empty constructor, because the server creates
 * custom items from the class. Names and textures come from {@link Catalog}.
 */
final class Items {
    private Items() {
    }

    abstract static class Art extends ItemCustom {
        final String artId;

        Art(String id) {
            super("nexora:" + id, Catalog.get(id).name, "nexora_" + id);
            this.artId = id;
        }

        @Override
        public CustomItemDefinition getDefinition() {
            return CustomItemDefinition.simpleBuilder(this, CreativeItemCategory.ITEMS)
                    .allowOffHand(true)
                    .foil(artId == null || !artId.startsWith("pot_"))
                    .build();
        }

        @Override
        public int getMaxStackSize() {
            return artId != null && artId.startsWith("pot_") ? 16 : 1;
        }
    }

    static final class SphGale extends Art { SphGale() { super("sph_gale"); } }
    static final class SphMagma extends Art { SphMagma() { super("sph_magma"); } }
    static final class SphLunar extends Art { SphLunar() { super("sph_lunar"); } }
    static final class SphShadow extends Art { SphShadow() { super("sph_shadow"); } }
    static final class SphVampire extends Art { SphVampire() { super("sph_vampire"); } }
    static final class SphTitan extends Art { SphTitan() { super("sph_titan"); } }

    static final class TalHawk extends Art { TalHawk() { super("tal_hawk"); } }
    static final class TalAqua extends Art { TalAqua() { super("tal_aqua"); } }
    static final class TalMiner extends Art { TalMiner() { super("tal_miner"); } }
    static final class TalSatiety extends Art { TalSatiety() { super("tal_satiety"); } }
    static final class TalAegis extends Art { TalAegis() { super("tal_aegis"); } }
    static final class TalWarlord extends Art { TalWarlord() { super("tal_warlord"); } }

    static final class PotRage extends Art { PotRage() { super("pot_rage"); } }
    static final class PotSwift extends Art { PotSwift() { super("pot_swift"); } }
    static final class PotStone extends Art { PotStone() { super("pot_stone"); } }
    static final class PotHeal extends Art { PotHeal() { super("pot_heal"); } }
    static final class PotDive extends Art { PotDive() { super("pot_dive"); } }
    static final class PotFire extends Art { PotFire() { super("pot_fire"); } }
}
