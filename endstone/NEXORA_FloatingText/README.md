# NEXORA FloatingText — Endstone

Port of the old NEXORA FloatingText plugin for Endstone 0.11.16.

## Features
- Welcome text at the configured Survival spawn.
- Top coins, playtime, kills and clans.
- Case labels above bound case chests.
- `/floattext welcome`, `/floattext top <coins|online|kills|clans>`, `/floattext refresh`, `/floattext remove <id>`.
- Imports legacy `stats.yml` and `holograms.yml` additively without editing old files.
- Exposes `get_playtime(UUID or Player)` for the central Menus `/playtime` command.
- Reads the shared Survival, PvP and Cases JSON stores; no duplicate currency or kill counter.

## Display compatibility
The original Nukkit plugin used the custom `FloatingTextParticle` class. Endstone's public Python API does not expose that Nukkit particle type. This port uses supported actor name tags on armor-stand markers, positioned below the text anchor so their labels float above the saved location. Exact visual alignment and marker visibility still require an in-game check on the target Bedrock client.

No live-server gameplay test has been performed.
