#!/bin/bash
J=$(find ~/.m2 -name 'nukkit-mot-1.26.60-R1.jar' | head -1)
echo PROBE_JAR=$J
p() { echo "PROBE_CLASS $1"; javap -protected -cp $J $1 2>&1 | head -${2:-80}; }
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
echo PROBE_FAKEBLOCK; javap -c -p -constants -cp $J cn.nukkit.inventory.FakeBlockMenu | grep -iE "^  [a-z].*\(|// (String|Method|Field)" | head -80
echo PROBE_EVENTS; javap -protected -cp $J cn.nukkit.event.inventory.InventoryEvent
