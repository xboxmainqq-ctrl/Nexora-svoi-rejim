#!/bin/bash
J=$(find ~/.m2 -name 'nukkit-mot-1.26.60-R1.jar' | head -1)
echo PROBE_JAR=$J
echo PROBE_BE_CHEST; javap -c -p -constants -cp $J cn.nukkit.blockentity.BlockEntityChest | sed -n '1,400p'
echo PROBE_DOUBLE_INV; javap -c -p -cp $J cn.nukkit.inventory.DoubleChestInventory | sed -n '1,120p'
echo PROBE_CHEST_INV_OPEN; javap -c -p -cp $J cn.nukkit.inventory.ContainerInventory | sed -n '1,140p'
