# NEXORA Scoreboard port notes

The original Nukkit HUD implementation was reviewed from `feature/nexora-menus-v2`.

The Endstone implementation uses the supported per-player Scoreboard API and keeps the original title gradient/wave, row icons, rank, balance, NexCoins bridge, PvP statistics and online count. Rows are refreshed without retaining obsolete entries. Missing optional plugin APIs are omitted instead of displaying placeholder values.

Related integrations:
- NEXORA_Core supplies rank/custom-prefix display.
- NEXORA_Survival supplies the economy balance.
- NEXORA_PvP will supply combat statistics when its Endstone port is added.

No live-server gameplay test has been performed.
