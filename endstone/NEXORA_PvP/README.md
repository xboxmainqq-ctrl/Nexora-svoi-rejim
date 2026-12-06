# NEXORA PvP — Endstone

Port of the old NEXORA PvP plugin for Endstone 0.11.16.

## Features
- 30-second combat tag with a personal boss bar and countdown tip.
- Kill/death statistics stored by UUID and exposed to the Scoreboard plugin.
- Combat-logout death and opponent kill credit.
- 15-second ender-pearl cooldown.
- The original ten kits and their item lists, donor rank tiers, enchantment levels and 24-hour cooldowns.
- Native ActionForm kit menu for Bedrock clients.
- Imports old `pvp.yml` and `kit-claims.yml` records without modifying source files.

## Commands
- `/kit`, `/kits` — open the kit menu.
- `/pvpkit <name>` — claim a specific PvP kit.
- `/pvpstats [player]` — view PvP statistics.

## Compatibility notes
The old Nukkit virtual chest menu and DummyBossBar classes are replaced by Endstone's supported ActionForm and BossBar APIs. Combat logout records a death and awards the opponent a kill; Endstone's public quit event does not expose the original Nukkit death/drop pipeline, so this first port does not forcibly clear or drop the quitting player's inventory.

No live-server gameplay test has been performed.
