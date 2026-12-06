# NEXORA → Endstone migration status

Working branch: endstone-port
Target: Endstone for Minecraft Bedrock 1.26.60–1.26.65, Python 3.12.

## Migration rules

- Keep the existing Nukkit-MOT projects and JARs unchanged on main.
- Reimplement plugin behaviour against the Endstone Python API; do not rename Java JARs or copy Nukkit classes.
- Preserve existing command names, visible rank names, donor IDs, economy values, kit IDs, and player data semantics wherever the old files provide them.
- Use UUIDs for player-owned data. Add explicit import/migration code before reusing old YAML data.
- Build every Python plugin as a wheel and run CI before asking the server owner to install it.
- Treat a successful wheel build as a packaging check, not proof of in-game runtime correctness.

## Existing repository inventory

The repository currently contains these 12 Nukkit-MOT plugin projects/artifact folders:

| Old plugin | Existing reference material | Endstone status |
|---|---|---|
| NEXORA_AdminRanks | JAR, plugin.yml, config.yml, decompiled Java | Partially consolidated into NEXORA_Core 0.1.0 |
| NEXORA_Donate | JAR, plugin.yml, config.yml, decompiled Java | Partially consolidated into NEXORA_Core 0.1.0 |
| NEXORA_Survival | JAR, config.yml, plugin.yml, decompiled Java modules | In progress: Endstone 0.1.0 first slice committed |
| NEXORA_Seller | JAR, config.yml, plugin.yml, decompiled Java | Not ported |
| NEXORA_Regions | JAR, config.yml, plugin.yml, decompiled Java modules | Not ported |
| NEXORA_Quests | JAR, plugin.yml, decompiled Java | Not ported |
| NEXORA_Raids | JAR, plugin.yml, decompiled Java | Not ported |
| NEXORA_Dungeons | JAR, plugin.yml, decompiled Java | Not ported |
| NEXORA_Beasts | JAR, config.yml, plugin.yml, decompiled Java/entities | Not ported |
| NEXORA_MapBuilder | Maven Java project and decompiled reference | Not ported |
| NEXORA_PluginManager | Maven Java project and decompiled reference | Not ported |
| NEXORA_RealisticWorldGen | Maven Java project and decompiled reference | Not ported |

Some folders contain decompiled Java rather than original authoring source. Those files are behavioural references; they must be reviewed and rewritten in Python, not mechanically translated.

## Implemented: NEXORA_Core 0.1.0

- Staff-rank assignment and removal commands.
- Donor-rank assignment and removal commands.
- Bedrock ActionForm donor catalogue.
- Chat format using staff/donor prefixes.
- UUID-keyed JSON persistence with atomic writes.
- GitHub Actions wheel build and Endstone API import check.

Commands:
- /adminrank <player> <rank>
- /donaterank <player> <rank>
- /donate
- /nexora

## Endstone NEXORA_Survival 0.1.0 — first migration slice

Added as a separate Python wheel project in `endstone/NEXORA_Survival`.

Ported in this slice:
- Economy: balance, transfers, baltop, admin balance changes, selling held items.
- Homes, spawn, warps and player-to-player teleport requests.
- Starter, daily and donor kits with the legacy item lists and cooldowns.
- Reports with a one-minute player cooldown and staff visibility.
- Kick, ban, mute, unban and unmute with persistent JSON records.
- UUID-based storage with atomic writes; original Nukkit files remain untouched.

Still to port from the original Survival project:
- Full clan system and clan chat/formatting.
- Full category shop and its item/gear catalogue.
- Custom weapons, armor sets, damage/defense perks and gear delivery.
- One-time import of legacy YAML data, including economy, homes, warps, kits, reports, bans and mutes.
- Review command syntax and runtime behaviour on the actual MCPEHost server.

The first slice is a migration milestone, not a claim that Survival is complete or game-tested.

## Next migration order

1. Complete Core: permissions, staff rank integration, legacy data import.
2. NEXORA_Survival: economy, homes/warps/spawn, TPA, kits, chat/clans, moderation, reports, shop and custom gear.
3. NEXORA_Seller and NEXORA_Regions.
4. NEXORA_Quests, NEXORA_Raids and NEXORA_Dungeons.
5. NEXORA_Beasts.
6. NEXORA_MapBuilder, NEXORA_PluginManager and NEXORA_RealisticWorldGen.

## Test status

A successful GitHub Actions wheel build verifies Python packaging and import compatibility against the pinned Endstone version. Each plugin still requires a real server test on a copied world before production use.
