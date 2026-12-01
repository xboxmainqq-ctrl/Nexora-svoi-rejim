#!/bin/bash
J=$(find ~/.m2 -name 'nukkit-mot-1.26.60-R1.jar' | head -1)
echo PROBE_JAR=$J
D=$(mktemp -d); cd $D; unzip -q -o $J 'cn/nukkit/*'
echo REFS_CLICK; grep -rl "InventoryClickEvent" cn | head -20
echo REFS_TX; grep -rl "InventoryTransactionEvent" cn | head -20
echo REFS_AUTH; grep -rl "serverAuthoritativeInventory\|server-authoritative-inventory" cn | head -20
echo REFS_STACKREQ; ls cn/nukkit/inventory/request 2>/dev/null | head -60
for c in $(grep -rl "InventoryClickEvent" cn | grep -v "event/inventory" | head -4 | sed 's/\.class//;s#/#.#g'); do echo "PROBE_CLICK_USER $c"; javap -c -p -cp $D $c | grep -n -B30 -A12 "InventoryClickEvent.\"<init>\"" | cut -c1-150 | head -90; done
