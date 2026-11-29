# NEXORA distribution

The `dist/` directory contains built plugin JARs. Resource packs are kept in `resource-packs/` and mirrored to `dist/resource-packs/` by the publish workflow.

- `NEXORA_PvP.jar` — standalone PvP combat system
- `NEXORA_Scoreboard.jar` — standalone scoreboard
- `NEXORA_Survival.jar` — survival, economy and related gameplay features

The GitHub Actions workflow **Publish NEXORA plugins and resource packs** rebuilds all three plugins and commits the resulting JARs to this directory whenever their sources or resource packs change.
