# NEXORA_Regions for Endstone

Endstone-native port of the legacy NEXORA_Regions plugin.

## Commands
- `/rg` — open the full region management menu with claim actions, access management, co-owners, expansion, protection flags and transfer.
- `/rg wand` — get the wooden selection axe (left-click point 1, right-click point 2).
- `/rg pos1` and `/rg pos2` — set points at your current position.
- `/rg create [name]` or `/rg claim [name]` — create a rectangular claim.
- `/rg unclaim`, `/rg info`, `/rg list`.
- `/rg trust <player>`, `/rg untrust <player>`.
- `/rg coowner <add|remove|list> [player]`.
- `/rg expand <north|south|east|west> <blocks>`.
- `/rg transfer <player>`.
- `/rg flag [pvp|explosions|fire|mob-grief] [allow|deny]`.

## Menus
The `/rg` menu now includes dedicated ActionForms for trusted players, co-owners, region expansion, protection flags and transfer. Player selection uses known/online player names; the existing command permission checks remain authoritative when an action is selected. Expansion presets are 5, 10 or 20 blocks per direction; the command still accepts a custom amount.

## Protection
- Block breaking, placing and block/entity interaction.
- PvP, explosion block damage, fire spread, mob explosions and liquid flow.
- Piston movement is conservatively stopped near claim/spawn boundaries. Endstone's piston events do not expose facing direction, so the first port checks a 12-block envelope; this can be made more precise after server testing.
- Spawn protection is centred on the NEXORA_Survival spawn when available, otherwise on the configured spawn coordinates.
- Default limits: 3 claims per player, 100 for administrators; 256×256 maximum claim bounds.

## Data
Claims and trusted-player lists use atomic JSON stores. The importer reads the original `plugins/NEXORA_Survival/claims.yml` (where the Nukkit RegionsModule stored both `claims` and `trust`) and optional `trust.yml` from the legacy Regions folder. It converts chunk claims and rectangular bounds, co-owners, flags, owner/trusted-player names and trust lists. Existing JSON records win while missing claims and trusted players are merged, including partially populated stores. Original YAML files are left untouched. Claim fees and refunds use the shared NEXORA_Survival economy bridge when configured.

## Build
```bash
python -m pip install build endstone==0.11.16
python -m compileall -q src
python -m build --wheel
```
