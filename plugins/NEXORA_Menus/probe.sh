#!/bin/bash
J=$(find ~/.m2 -name 'nukkit-mot-1.26.60-R1.jar' | head -1)
echo PROBE_JAR=$J
p() { echo "PROBE_CLASS $1"; javap -public -protected -cp $J $1 2>&1 | head -${2:-80}; }
p cn.nukkit.inventory.FakeBlockMenu
p cn.nukkit.inventory.FakeBlockUIComponent
p cn.nukkit.inventory.DoubleChestInventory
p cn.nukkit.inventory.ChestInventory
p cn.nukkit.inventory.ContainerInventory
p cn.nukkit.inventory.BaseInventory 120
p cn.nukkit.network.protocol.ContainerOpenPacket
p cn.nukkit.network.protocol.ContainerClosePacket
p cn.nukkit.network.protocol.BlockEntityDataPacket
p cn.nukkit.network.protocol.UpdateBlockPacket
p cn.nukkit.event.inventory.InventoryTransactionEvent
echo PROBE_PLAYER; javap -public -cp $J cn.nukkit.Player | grep -iE "window|closing|showForm|getInventory\(|getCursorInventory|sendAllInventories|removeAllWindows|getOpenInventory"
echo PROBE_PAIR_STRINGS; javap -c -p -constants -cp $J cn.nukkit.blockentity.BlockEntityChest | grep -iE "String (pair|Custom|Items)|// String" | sort -u | head -30
echo PROBE_ITEM; javap -public -cp $J cn.nukkit.item.Item | grep -iE "setCustomName|setLore|getLore|addEnchantment|static .* get\(|fromString|setCompoundTag|clone|getCustomName|setDamage|getName\(|setNamedTag|hasCustomName|isNull|setCount"
echo PROBE_IDS; for c in cn.nukkit.block.BlockID cn.nukkit.item.ItemID; do echo "-- $c"; javap -constants -public -cp $J $c | grep -E " (CHEST|BARRIER|STAINED_GLASS_PANE|GLASS_PANE|STAINED_GLASS|ENDER_CHEST|ANVIL|COMPASS|EMERALD|GOLD_INGOT|NETHER_STAR|PAPER|BED|ENDER_PEARL|DIAMOND_SWORD|IRON_SWORD|BOOK|ARROW|REDSTONE|CLOCK|NAME_TAG|MAP|HOPPER|BANNER|BEACON|DIAMOND|OAK_DOOR|IRON_DOOR|WOODEN_DOOR|TNT|CHAIN_COMMAND_BLOCK|BLACK_STAINED_GLASS_PANE|GRAY_STAINED_GLASS_PANE|SKULL|GOLDEN_APPLE|SHULKER_SHELL|TOTEM|BED_BLOCK|OAK_SIGN|SIGN|COMPARATOR|REPEATER|FILLED_MAP|EMPTY_MAP|WRITABLE_BOOK|ENCHANTED_BOOK|EXPERIENCE_BOTTLE|ELYTRA|TRIDENT|SPYGLASS) =" ; done
