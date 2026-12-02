# NEXORA_Regions

Standalone region protection and management plugin for Nukkit-MOT.

## Build

Run from this directory:

```bash
mvn clean package
```

The build targets Java 21 and Nukkit-MOT `1.26.60-R1`. The plugin descriptor and default config are packaged from `runtime/`.

## Source recovery status

The available Java source was reconstructed from the plugin's distributed class files using CFR 0.152. Two methods that CFR could not decompile (`PlayerInteractEvent` handling and the `/rg` command dispatcher) have been reimplemented from the surrounding plugin behavior and its existing helper methods.

This is a recovered source tree, not the original developer source. Review and test it on a staging server before replacing a live plugin. Existing region data remains in `plugins/NEXORA_Regions/regions.yml`; this change does not migrate or rewrite region records.

## Commands

- `/rg` — open the region menu
- `/rg wand` — get the wooden-axe selection tool
- `/rg pos1`, `/rg pos2` — set selection points at the player's position
- `/rg claim [name]` / `/rg create [name]` — create a selected region
- `/rg unclaim`, `/rg list`, `/rg info`
- `/rg trust <player>`, `/rg untrust <player>`
- `/rg flag [flag] [allow|deny]`
- `/rg expand <north|south|east|west> <blocks>`
- `/rg transfer <player>`
- `/rg coowner <add|remove|list> [player]`

## CI

GitHub Actions workflow: `.github/workflows/nexora-regions-build.yml`. It compiles the plugin and publishes the JAR as the `NEXORA_Regions` workflow artifact.
