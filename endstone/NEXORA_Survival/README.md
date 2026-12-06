# NEXORA_Survival for Endstone

Python port of the legacy NEXORA_Survival plugin for Endstone 0.11 / Minecraft Bedrock 1.26.60–1.26.65.

## Included in this first migration slice

- Economy: /balance, /pay, /baltop, /eco, /sell
- Homes and teleport points: /sethome, /home, /homes, /delhome, /spawn, /setspawn, /warp, /setwarp, /delwarp
- Player teleport requests: /tpa, /tpaccept, /tpdeny
- Kits: /kit with the legacy start/daily/vip item lists and cooldowns
- Reports: /report and /reports
- Moderation: /kick, /ban, /mute, /unban, /unmute
- UUID-based JSON persistence and atomic writes

## Still being ported

The remaining legacy Survival features are clan management/chat, the complete category-based shop UI, custom weapons/armor perks, and complete migration of old YAML records. These are tracked in PORTING_STATUS.md and will be added before server testing.

## Data

Data is stored in this plugin's own folder as JSON. Existing Nukkit YAML files are not modified. The old Nukkit world and plugin data must be retained until migration and verification are complete.

## Build

```bash
python -m pip install build endstone==0.11.16
python -m compileall -q src
python -m build --wheel
```
