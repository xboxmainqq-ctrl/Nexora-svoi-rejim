# NEXORA_Survival for Endstone

Python port of the legacy NEXORA_Survival plugin for Endstone 0.11 / Minecraft Bedrock 1.26.60–1.26.65.

## Included in this first migration slice

- Economy: /balance, /pay, /baltop, /eco (item selling is provided by the separate NEXORA_Seller plugin)
- Homes and teleport points: /sethome, /home, /homes, /delhome, /spawn, /setspawn, /warp, /setwarp, /delwarp
- Player teleport requests: /tpa, /tpaccept, /tpdeny
- Kits: /kit with the legacy start/daily/vip item lists and cooldowns
- Reports: /report and /reports
- Moderation: /nexorakick (/nkick), /nexoraban (/nban), /mute, /nexoraunban (/nunban), /unmute. Vanilla /kick, /ban and /unban are left to the server to avoid command-name collisions.
- Clans: create/invite/accept/deny/leave/disband/kick/promote/demote/transfer/info/list, clan chat, solid colors and preset styles
- Category shop UI: food, blocks, farming, resources, weapons, armor and tools
- Legacy custom gear catalogue and item delivery, with original item IDs, labels, prices and descriptions
- UUID-based JSON persistence, atomic writes and guarded legacy YAML import

## Runtime compatibility fixes

- Event-handler annotations are evaluated at runtime, as required by Endstone 0.11.16; chat, damage, join and quit listeners can now be registered.
- Custom moderation commands use NEXORA-specific names and no longer collide with Bedrock/Endstone built-in `/kick`, `/ban` and `/unban`.

## Still being ported

The remaining work is exact RGB clan-tag rendering and the original color-selection form behaviour, plus migration validation against a copy of the real Nukkit data files. These are tracked in PORTING_STATUS.md and will be completed before server testing.

## Data

Data is stored in this plugin's own folder as JSON. If the old Nukkit folder is copied beside the Endstone plugin folder as `NEXORA_Survival/` (or placed in this plugin's `legacy/` subfolder), the plugin attempts a one-time import of the old YAML stores. It imports only into empty JSON stores, keeps every source YAML file unchanged, and logs any files it cannot parse. Keep the old Nukkit world and plugin data until migration and verification are complete.

## Build

```bash
python -m pip install build endstone==0.11.16
python -m compileall -q src
python -m build --wheel
```
