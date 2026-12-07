package ru.nexora.artifacts;

import cn.nukkit.item.customitem.ArmorSlot;
import cn.nukkit.item.customitem.CustomItemDefinition;
import cn.nukkit.item.customitem.ItemCustomArmor;
import cn.nukkit.item.customitem.ItemCustomTool;
import cn.nukkit.item.customitem.ToolType;
import cn.nukkit.item.customitem.ItemCustom;
import cn.nukkit.network.protocol.types.inventory.creative.CreativeItemCategory;

/**
 * The 18 custom items. Every item is its own class with an empty constructor, because the server creates
 * custom items from the class. Names and textures come from {@link Catalog}.
 */
final class Items {
    private Items() {
    }

    /** every item of the shop knows its id in the catalog */
    interface ArtItem {
        String artId();
    }

    private static Catalog.Def lookup(String namespaceId, String artId) {
        Catalog.Def d = Catalog.byNamespace(namespaceId);
        return d != null ? d : (artId == null ? null : Catalog.get(artId));
    }

    abstract static class ArtSword extends ItemCustomTool implements ArtItem {
        final String artId;

        ArtSword(String id) {
            super("nexora:" + id, Catalog.get(id).name, "nexora_" + id);
            this.artId = id;
        }

        @Override
        public String artId() {
            return artId;
        }

        @Override
        public CustomItemDefinition getDefinition() {
            Catalog.Def d = lookup(getNamespaceId(), artId);
            return CustomItemDefinition.toolBuilder(this, CreativeItemCategory.EQUIPMENT)
                    .toolType(ToolType.SWORD)
                    .attackDamage(d.damage)
                    .maxDurability(d.durability)
                    .tier(d.tier)
                    .speed(4)
                    .isWeapon()
                    .handEquipped(true)
                    .build();
        }
    }

    abstract static class ArtArmor extends ItemCustomArmor implements ArtItem {
        final String artId;

        ArtArmor(String id) {
            super("nexora:" + id, Catalog.get(id).name, "nexora_" + id);
            this.artId = id;
        }

        @Override
        public String artId() {
            return artId;
        }

        @Override
        public CustomItemDefinition getDefinition() {
            Catalog.Def d = lookup(getNamespaceId(), artId);
            ArmorSlot[] slots = {ArmorSlot.HEAD, ArmorSlot.CHEST, ArmorSlot.LEGS, ArmorSlot.FEET};
            return CustomItemDefinition.armorBuilder(this, CreativeItemCategory.EQUIPMENT)
                    .slot(slots[d.slot])
                    .armorPoints(d.armor)
                    .toughness(d.toughness)
                    .tier(d.tier)
                    .maxDurability(d.durability)
                    .build();
        }
    }

    abstract static class Art extends ItemCustom implements ArtItem {
        final String artId;

        @Override
        public String artId() {
            return artId;
        }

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

    static final class SwdRage extends ArtSword { SwdRage() { super("swd_rage"); } }
    static final class SwdFrost extends ArtSword { SwdFrost() { super("swd_frost"); } }
    static final class SwdShadow extends ArtSword { SwdShadow() { super("swd_shadow"); } }
    static final class SwdThunder extends ArtSword { SwdThunder() { super("swd_thunder"); } }

    static final class ArmDragonHelmet extends ArtArmor { ArmDragonHelmet() { super("arm_dragon_helmet"); } }
    static final class ArmDragonChest extends ArtArmor { ArmDragonChest() { super("arm_dragon_chest"); } }
    static final class ArmDragonLegs extends ArtArmor { ArmDragonLegs() { super("arm_dragon_legs"); } }
    static final class ArmDragonBoots extends ArtArmor { ArmDragonBoots() { super("arm_dragon_boots"); } }
    static final class ArmFrostHelmet extends ArtArmor { ArmFrostHelmet() { super("arm_frost_helmet"); } }
    static final class ArmFrostChest extends ArtArmor { ArmFrostChest() { super("arm_frost_chest"); } }
    static final class ArmFrostLegs extends ArtArmor { ArmFrostLegs() { super("arm_frost_legs"); } }
    static final class ArmFrostBoots extends ArtArmor { ArmFrostBoots() { super("arm_frost_boots"); } }
    static final class ArmShadowHelmet extends ArtArmor { ArmShadowHelmet() { super("arm_shadow_helmet"); } }
    static final class ArmShadowChest extends ArtArmor { ArmShadowChest() { super("arm_shadow_chest"); } }
    static final class ArmShadowLegs extends ArtArmor { ArmShadowLegs() { super("arm_shadow_legs"); } }
    static final class ArmShadowBoots extends ArtArmor { ArmShadowBoots() { super("arm_shadow_boots"); } }
    static final class ArmRoyalHelmet extends ArtArmor { ArmRoyalHelmet() { super("arm_royal_helmet"); } }
    static final class ArmRoyalChest extends ArtArmor { ArmRoyalChest() { super("arm_royal_chest"); } }
    static final class ArmRoyalLegs extends ArtArmor { ArmRoyalLegs() { super("arm_royal_legs"); } }
    static final class ArmRoyalBoots extends ArtArmor { ArmRoyalBoots() { super("arm_royal_boots"); } }
    static final class SwdNetherite extends ArtSword { SwdNetherite() { super("swd_netherite"); } }
    static final class ArmNetheriteHelmet extends ArtArmor { ArmNetheriteHelmet() { super("arm_netherite_helmet"); } }
    static final class ArmNetheriteChest extends ArtArmor { ArmNetheriteChest() { super("arm_netherite_chest"); } }
    static final class ArmNetheriteLegs extends ArtArmor { ArmNetheriteLegs() { super("arm_netherite_legs"); } }
    static final class ArmNetheriteBoots extends ArtArmor { ArmNetheriteBoots() { super("arm_netherite_boots"); } }
}
