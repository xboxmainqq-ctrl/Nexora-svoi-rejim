# NEXORA_Survival for Endstone

Python port of the legacy NEXORA_Survival plugin for Endstone 0.11 / Minecraft Bedrock 1.26.60–1.26.65.

## Included in this first migration slice

- Economy: /balance, /pay, /baltop, /eco (item selling is provided by the separate NEXORA_Seller plugin)
- Homes and teleport points: /sethome, /home, /homes, /delhome, /spawn, /setspawn, /warp, /setwarp, /delwarp
- Player teleport requests: /tpa, /tpaccept, /tpdeny
- Kits: /kit with the legacy start/daily/vip item lists and cooldowns
- Reports: /report and /reports
- Moderation: /nexorakick (/nkick), /nexoraban (/nban), /mute, /nexoraunban (/nunban), /unmute. Vanilla /kick, /ban and /unban are left to the server to avoid command-name collisions.
- Clans: create/invite/accept/deny/leave/disband/kick/promote/demote/transfer/info/list, clan chat, 16 exact RGB solid colors and four per-character RGB gradients; leaders select the style in an ActionForm and the selected name is rendered in chat and above players
- New version 3 `/shop` catalogue from `feature/nexora-menus-v2`: food, blocks, farm, resources, tools, weapons and miscellaneous goods; 100+ entries with the original names, pack sizes and prices
- Shop detail and purchase screens with ×1/×5/×10 packs, live balance, inventory-space checks, full refund if delivery unexpectedly fails, and configurable `shop.yml`
- Special gear from the new catalogue, including the weapon effects and armor-set bonuses; item prices follow the newer source GearModule
- Old `shop.yml` is backed up as `shop-old.yml` before the v3 catalogue is installed; the old file is not silently discarded
- UUID-based JSON persistence, atomic writes and guarded legacy YAML import
- Exact parity with the original Survival YAML config: teleport timings, spawn-protection radius, chat format, first-join kit toggle, all three kit definitions and the full 44-entry named sell-price table
- `vip` remains only the internal legacy kit key for cooldown/data compatibility; its displayed name remains `Донат-набор`.

## Shop UI compatibility

The source Nukkit shop uses a custom 54-slot fake-chest window. Endstone 0.11.16 does not expose a supported public API for opening that Nukkit-style virtual chest, so the migrated `/shop` keeps the full catalogue and purchase flow in native ActionForms. It does not use packet injection or an unverified inventory library. `/donshop` remains a separate premium shop and is not merged into `/shop`.

## Runtime compatibility fixes

- Event-handler annotations are evaluated at runtime, as required by Endstone 0.11.16; chat, damage, join and quit listeners can now be registered.
- Custom moderation commands use NEXORA-specific names and no longer collide with Bedrock/Endstone built-in `/kick`, `/ban` and `/unban`.

## Still being ported

The clan color system now keeps the original 16 RGB presets and four gradient palettes, with a leader-only ActionForm selector. Solid and gradient clan names are rendered with per-character Bedrock RGB formatting in chat and name tags. Remaining validation: compare the full original clan GUI and imported clan data against a copy of the real Nukkit data folder before any live server test.

## Data

Data is stored in this plugin's own folder as JSON. Copy the old Nukkit `NEXORA_Survival` data folder beside the Endstone plugin folders, or place its YAML files in this plugin's `legacy/` subfolder. On startup the importer reads the original `economy.yml`, `homes.yml`, `warps.yml`, `kits.yml`, `moderation.yml`, `reports.yml` and `clans.yml` layouts. Economy balances and names are merged by UUID; homes, warps, kit cooldowns, punishments, reports, clan membership, colors, invitations and player names are recursively merged. Existing JSON values always take precedence, while missing records are imported even if the JSON store is only partially populated. Millisecond timestamps are converted to Unix seconds where the Endstone runtime uses seconds. Repeated imports are idempotent. Source YAML files are never modified; malformed records are skipped and parse errors are logged. Keep the old Nukkit world and plugin data until migration and verification are complete.

## Build

```bash
python -m pip install build endstone==0.11.16
python -m compileall -q src
python -m build --wheel
```
