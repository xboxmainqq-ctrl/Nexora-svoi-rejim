# NEXORA_Raids for Endstone

Endstone-native port of the legacy solo raid instance.

## Player commands
- `/raid` — choose Story, Hero or Nightmare difficulty.
- `/raid leave` — abandon the current run without rewards.

## Administrator commands
- `/raid build` — build the circular Ancient Guardian hall at your current position and set the raid start point.
- `/raid setspawn` — save the raid start position.
- `/raid setexit` — save the return position.

## Difficulties
- Story: 100 HP guardian, 250 XP, 2 diamonds, 2 adds.
- Hero: 180 HP guardian, 500 XP, 4 diamonds, 3 adds.
- Nightmare: 300 HP guardian, 900 XP, 8 diamonds, 4 adds.

Each run has three stages: zombie/skeleton wave, Ruins Keeper with spiders, and Ancient Guardian. Bosses periodically summon additional mobs. A run is isolated per player; mobs are tracked and removed when the player leaves or disconnects.

Raid coordinates are stored in JSON. Legacy `config.yml` spawn/exit coordinates are imported when the new position store is empty; the old file is not modified.
