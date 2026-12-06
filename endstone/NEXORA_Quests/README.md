# NEXORA_Quests for Endstone

Endstone-native port of the legacy NEXORA_Quests plugin.

## Commands
- `/quests` — open the quest journal.
- `/quests admin tokens <player> <amount>` — grant quest tokens (operator/permission only).

## Daily quests
- Stone: mine 32 stone blocks — 15 tokens and 30 XP.
- Wood: chop 16 logs — 15 tokens and 30 XP.
- Hunt: defeat 5 mobs — 25 tokens and 45 XP.
- Play: spend 30 minutes online — 20 tokens and 45 XP.

## Weekly quests
- Miner: mine 250 stone blocks — 100 tokens and 150 XP.
- Hunter: defeat 50 mobs — 150 tokens and 200 XP.
- Adventurer: spend 180 minutes online — 120 tokens and 175 XP.

Progress resets at local midnight and at the ISO week boundary. Legacy `players.yml` progress and token balances are imported into JSON when the new store is empty; the old file is not modified.
