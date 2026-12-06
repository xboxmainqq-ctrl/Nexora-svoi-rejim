# NEXORA_Dungeons for Endstone

Endstone-native port of the legacy wave-based mine dungeon.

## Player commands
- `/dungeon` — choose Easy, Normal or Challenge difficulty.
- `/dungeon leave` — leave the current run without rewards.

## Administrator commands
- `/dungeon buildmine` — build the abandoned mine at your current position and set the entrance.
- `/dungeon setspawn` — save the dungeon entrance.
- `/dungeon setexit` — save the return point.

## Difficulties
- Easy: 3 waves, 2 base mobs, 80 XP, 3 gold ingots, boss health 80.
- Normal: 5 waves, 3 base mobs, 160 XP, 7 gold ingots, boss health 120.
- Challenge: 7 waves, 4 base mobs, 300 XP, 15 gold ingots, boss health 180.

Normal waves mix zombies, skeletons and spiders. The final wave is the Dungeon Lord iron golem. Runs are tracked per player and mobs are removed on leave, disconnect or plugin shutdown.

Legacy `config.yml` spawn/exit coordinates are imported to JSON when the new position store is empty; the old file is not modified.
