# NEXORA_Quests for Endstone

RPG quest guild for Endstone 0.11.16 / Bedrock 1.26.65.

## Player features

- `/quests` opens the guild journal.
- Three permanent quest-giver chains: Miner, Lumberjack and Hunter, with five sequential quests each.
- The next quest unlocks only after the current quest is completed and turned in.
- Multi-objective quests, live progress bars, manual turn-in, increasing token/XP rewards and trader reputation ranks.
- Quest progress and unlocked stages are saved per player UUID and do not reset daily.
- Daily and weekly side challenges remain available as a separate journal section.
- Existing legacy `players.yml` daily/weekly progress and token balances remain importable; new trader progress is stored alongside it.

## NPC setup

Operators can bind an in-world NPC or other actor to a quest giver:

- `/quests admin bind miner`
- `/quests admin bind lumberjack`
- `/quests admin bind hunter`

After the command, click the desired NPC/actor once. Its name tag is marked as a NEXORA quest giver; players can then right-click it to open that trader's quest chain. This uses Endstone's `PlayerInteractActorEvent` and actor name-tag API.

## Admin command

- `/quests admin tokens <player> <amount>` — grant quest tokens.

## Regression checks

- CI exercises all three trader chains, checks that only the current quest receives progress, and verifies block, log and mob objective increments.
- CI resolves the real Endstone event-handler annotations, including actor interaction for NPC quest givers.

## Compatibility and test status

The quest system preserves the existing token balance and daily/weekly stores. New trader progress is additive and stored in `players.json`. The plugin is built against Endstone 0.11.16. CI verifies Python compilation, API imports, event-handler annotations and wheel packaging. NPC interaction and gameplay progress still require a copied-world in-game test; no production world should be used for first testing.
