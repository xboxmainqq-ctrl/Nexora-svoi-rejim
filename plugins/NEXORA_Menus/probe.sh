#!/bin/bash
J=$(find ~/.m2 -name 'nukkit-mot-1.26.60-R1.jar' | head -1)
echo PROBE_JAR=$J
D=$(mktemp -d); cd $D; unzip -q -o $J 'cn/nukkit/*'
R=cn.nukkit.network.protocol.types.request
echo EVENT_DIRS; ls cn/nukkit/event/inventory cn/nukkit/event/entity | grep -iE "item|inventory|pickup|drop" | tr '\n' ' '; echo
ls cn/nukkit/event/player | grep -iE "drop|item|inventory" | tr '\n' ' '; echo
for c in cn.nukkit.inventory.request.TransferItemActionProcessor 'cn.nukkit.inventory.request.TransferItemActionProcessor$EventOnlyInventoryTransaction' cn.nukkit.inventory.request.DropActionProcessor cn.nukkit.inventory.request.SwapActionProcessor; do
  echo "PROBE_CLASS $c"; javap -c -p -cp $D "$c" | grep -E "^  [a-z].*\(|invoke(virtual|static|special|interface)" | sed 's#// ##' | cut -c1-190 | head -90
done
