# NEXORA Menus — Endstone

Port of the old NEXORA menu hub for Endstone 0.11.16.

## Sections
Main hub, Survival/PvP kits, shop/DonShop, balance/NEXCoins, homes, warps, teleport requests, online players, utilities, clans, donate, Cases, Quests, PvP and Regions. Utility commands include `/ping`, `/rules`, `/near`, `/playtime` and manual `/afk`.

## Commands
- `/menu` — open the main hub.
- `/menu <section>` — open a section directly.
- `/menus` — alias.

## UI note
The old Nukkit plugin constructed a fake 54-slot chest by sending raw Bedrock packets and restoring client blocks. Endstone's supported public Python API does not expose that Nukkit packet/window implementation. This port uses native ActionForms so it works with Bedrock clients without fake blocks or packet manipulation.

The old menu's destinations are preserved as command actions, with PvP and Cases added to the hub. Survival keeps ownership of `/kit`; PvP uses `/pvpkit` to avoid command collisions.

No live-server gameplay test has been performed.
